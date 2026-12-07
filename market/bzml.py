"""Machine-learned bazaar "worth buying?" model, trained on NEF's own price history.

Data: the long bazaar history the seasonal charts use (data/_hist/season.json.gz: 2-hour bars, ~200 days, ~330
liquid products, backfilled from SkyCofl). For every product and bar the model sees only what was known at that
moment (recent moves, distance from its 7- and 30-day normal, spread, volatility, the whole market's move, time of
day and week, and what the same product did at the same point of the last SkyBlock years) and learns what buying
then returned after tax, 6, 12, 24 and 48 hours later.

The trade it learns is the one the Worth it? tab suggests and the rule backtest uses: a buy order at the top buy
order (filled right away), sold instantly at the end of the hold to the top buy order then, minus the bazaar tax.
No sell-offer premium is assumed, so the numbers are on the cautious side.

It is tested walk-forward: trained on everything before a week, tested on that week, then the week is added and the
next one is tested. The model is only used in the mod when its picks beat buying everything (the baseline) and the
rule signals on the same weeks. Gradient-boosted trees from scikit-learn; numpy for the features.
"""
from __future__ import annotations

import gzip
import json
import math
from dataclasses import dataclass

import numpy as np

TAX = 0.0125
YEAR = 62                                   # 2-hour slots per SkyBlock year (5 days 4 hours)
DAY = 12
HORIZONS = {"6h": 3, "12h": 6, "24h": 12, "48h": 24}
MIN_ROWS = 600                              # products with at least ~50 days of history
FEATURES = ["r1", "r3", "r6", "r12", "r36", "r84", "z84", "z360", "spread", "spread_rel", "vol12", "vol84",
            "dmax84", "dmin84", "lprice", "lvol", "mkt12", "mkt84", "rel12", "rel84", "hour", "dow",
            "ly1", "ly2", "ly_avg", "gap"]


@dataclass
class Panel:
    ids: list[str]
    slot0: int
    buy: np.ndarray                         # [products, slots], NaN where unknown
    sell: np.ndarray
    vol: np.ndarray                         # weekly volume per product (today's)

    @property
    def mid(self) -> np.ndarray:
        return (self.buy + self.sell) / 2


def load(path: str, min_rows: int = MIN_ROWS) -> Panel:
    with gzip.open(path, "rt", encoding="utf-8") as f:
        store = json.load(f)
    return panel(store["items"], store.get("vol") or {}, min_rows)


def panel(items: dict, vol: dict, min_rows: int = MIN_ROWS) -> Panel:
    ids = sorted(p for p, rows in items.items() if len(rows) >= min_rows)
    if not ids:
        return Panel([], 0, np.zeros((0, 0)), np.zeros((0, 0)), np.zeros(0))
    lo = min(items[p][0][0] for p in ids)
    hi = max(items[p][-1][0] for p in ids)
    T = hi - lo + 1
    buy = np.full((len(ids), T), np.nan)
    sell = np.full((len(ids), T), np.nan)
    for i, p in enumerate(ids):
        for s, b, sl in items[p]:
            if b and sl and b > 0 and sl > 0:
                buy[i, s - lo] = max(b, sl)
                sell[i, s - lo] = min(b, sl)
    buy, sell = _ffill(buy, 3), _ffill(sell, 3)
    v = np.array([float(vol.get(p) or 0) for p in ids])
    return Panel(ids, lo, buy, sell, v)


def _ffill(a: np.ndarray, limit: int) -> np.ndarray:
    out = a.copy()
    for k in range(1, limit + 1):
        prev = np.roll(a, k, axis=1)
        prev[:, :k] = np.nan
        m = np.isnan(out) & ~np.isnan(prev)
        out[m] = prev[m]
    return out


def _lag(a: np.ndarray, k: int) -> np.ndarray:
    """a shifted right by k (value k slots ago), NaN padded; negative k looks ahead."""
    out = np.full_like(a, np.nan)
    if k > 0:
        out[:, k:] = a[:, :-k]
    elif k < 0:
        out[:, :k] = a[:, -k:]
    else:
        out[:] = a
    return out


def _rolling(a: np.ndarray, w: int, fn) -> np.ndarray:
    """fn ("median", "std", "max", "min") over the last w slots (inclusive), per product; NaN until 2/3 of the
    window is known. pandas does it in C without copying the windows."""
    import pandas as pd
    df = pd.DataFrame(a.T)
    r = getattr(df.rolling(w, min_periods=(2 * w) // 3), fn)()
    return r.to_numpy().T


def features(pn: Panel, h: int) -> dict[str, np.ndarray]:
    """Every feature as a [products, slots] array, using only data up to each slot."""
    lm = np.log(pn.mid)
    f: dict[str, np.ndarray] = {}
    for k in (1, 3, 6, 12, 36, 84):
        f[f"r{k}"] = lm - _lag(lm, k)
    for w in (84, 360):
        med = _rolling(lm, w, "median")
        mad = _rolling(np.abs(lm - med), w, "median") if w == 84 else _rolling(lm, w, "std") / 1.4826
        f[f"z{w}"] = (lm - med) / (mad * 1.4826 + 1e-4)
    spread = (pn.buy - pn.sell) / pn.mid
    f["spread"] = spread
    f["spread_rel"] = spread / (_rolling(spread, 84, "median") + 1e-4)
    r1 = f["r1"]
    f["vol12"] = _rolling(r1, 12, "std")
    f["vol84"] = _rolling(r1, 84, "std")
    f["dmax84"] = lm - _rolling(lm, 84, "max")
    f["dmin84"] = lm - _rolling(lm, 84, "min")
    f["lprice"] = lm
    f["lvol"] = np.repeat(np.log1p(pn.vol)[:, None], lm.shape[1], axis=1)
    import warnings
    with warnings.catch_warnings():
        warnings.simplefilter("ignore", RuntimeWarning)
        m12 = np.nanmedian(f["r12"], axis=0)
        m84 = np.nanmedian(f["r84"], axis=0)
    f["mkt12"] = np.repeat(m12[None, :], lm.shape[0], axis=0)
    f["mkt84"] = np.repeat(m84[None, :], lm.shape[0], axis=0)
    f["rel12"] = f["r12"] - f["mkt12"]
    f["rel84"] = f["r84"] - f["mkt84"]
    slots = np.arange(lm.shape[1]) + pn.slot0
    f["hour"] = np.repeat((slots % DAY)[None, :].astype(float), lm.shape[0], axis=0)
    f["dow"] = np.repeat(((slots // DAY) % 7)[None, :].astype(float), lm.shape[0], axis=0)
    # what the same product did over the same stretch of the SkyBlock year, one and two years ago (all in the past)
    ly = []
    for y in (1, 2, 3):
        back = y * YEAR
        if h <= back:
            ly.append(_lag(lm, back - h) - _lag(lm, back))
    f["ly1"] = ly[0] if ly else np.full_like(lm, np.nan)
    f["ly2"] = ly[1] if len(ly) > 1 else np.full_like(lm, np.nan)
    with np.errstate(all="ignore"):
        import warnings as _w
        with _w.catch_warnings():
            _w.simplefilter("ignore", RuntimeWarning)
            f["ly_avg"] = np.nanmean(np.stack(ly), axis=0) if ly else np.full_like(lm, np.nan)
    f["gap"] = np.isnan(_lag(lm, 1)).astype(float)
    return f


def label(pn: Panel, h: int) -> np.ndarray:
    """Return after tax of: buy order at the top buy order now, sell instantly h bars later. NaN if unknown."""
    cost = pn.sell + 0.1
    later = _lag(pn.sell, -h)
    r = later * (1 - TAX) / cost - 1
    return np.clip(r, -0.6, 1.5)


def matrix(f: dict[str, np.ndarray], cols: slice) -> np.ndarray:
    """[n_rows, n_features] for the slots in cols, product-major."""
    return np.stack([f[k][:, cols].reshape(-1) for k in FEATURES], axis=1)


ITERS = 250


def _model(kind: str, seed: int = 7):
    from sklearn.ensemble import HistGradientBoostingClassifier, HistGradientBoostingRegressor
    common = dict(max_iter=ITERS, learning_rate=0.05, max_leaf_nodes=31, min_samples_leaf=200, l2_regularization=1.0,
                  random_state=seed)
    if kind == "clf":
        return HistGradientBoostingClassifier(**common)
    return HistGradientBoostingRegressor(loss="absolute_error", **common)       # predicts the median return


def _rows(f, y, cols, mask, max_rows: int, rng) -> tuple[np.ndarray, np.ndarray]:
    X = matrix(f, cols)
    Y = y[:, cols].reshape(-1)
    L = mask[:, cols].reshape(-1)
    ok = ~np.isnan(Y) & L & ~np.isnan(X[:, FEATURES.index("r1")])
    X, Y = X[ok], Y[ok]
    if len(Y) > max_rows:
        k = rng.choice(len(Y), max_rows, replace=False)
        X, Y = X[k], Y[k]
    return X, Y


def liquid(pn: Panel, min_week: float = 50_000) -> np.ndarray:
    return pn.vol >= min_week


MAX_SPREAD = 0.08            # a buy order at the top only fills reliably when sellers are close by
MIN_PRICE = 10.0             # below that, 0.1-coin troll orders make the top buy order meaningless


def tradable(pn: Panel) -> np.ndarray:
    """[products, slots]: where the trade can really be done: a liquid product, a top buy order worth something and
    a tight spread now and over the last week (no troll orders or empty books)."""
    spread = (pn.buy - pn.sell) / pn.mid
    typical = _rolling(spread, 84, "median")
    with np.errstate(invalid="ignore"):
        ok = (pn.sell >= MIN_PRICE) & (spread <= MAX_SPREAD) & (typical <= MAX_SPREAD)
    return ok & liquid(pn)[:, None]


def pick_trades(pred: np.ndarray, prob: np.ndarray, y: np.ndarray, h: int, min_pred: float, min_prob: float,
                per_bar: int = 3) -> list[tuple[int, int, float]]:
    """(product, slot, realised return) of the model's buys: each bar the best few with a good enough prediction, one
    open trade per product at a time (a product that keeps being picked counts once until its hold has passed)."""
    P, T = pred.shape
    busy = np.full(P, -10 ** 9)
    out = []
    for t in range(T):
        s = np.where((pred[:, t] >= min_pred) & (prob[:, t] >= min_prob) & (busy + h <= t) & ~np.isnan(y[:, t]))[0]
        if len(s) == 0:
            continue
        s = s[np.argsort(-pred[s, t])][:per_bar]
        for p in s:
            busy[p] = t
            out.append((int(p), t, float(y[p, t])))
    return out


def summary(rets: list[float]) -> dict:
    if not rets:
        return {"n": 0}
    a = np.array(rets)
    return {"n": int(len(a)), "mean": float(np.mean(a)), "median": float(np.median(a)), "win": float(np.mean(a > 0)),
            "trimmed": float(np.mean(np.sort(a)[int(len(a) * .05): max(int(len(a) * .95), 1)]))}


def walk_forward(pn: Panel, weeks: int = 6, max_rows: int = 250_000, seed: int = 7, log=print, horizons=None) -> dict:
    """Train on everything before each of the last `weeks` weeks, test on that week. Per horizon: the model's picks,
    the baseline (every liquid product every bar) and the thresholds used."""
    rng = np.random.default_rng(seed)
    T = pn.mid.shape[1]
    week = 7 * DAY
    liq = tradable(pn)
    report = {}
    for hname, h in HORIZONS.items():
        if horizons and hname not in horizons:
            continue
        f = features(pn, h)
        y = label(pn, h)
        picks, base, folds = [], [], []
        for k in range(weeks, 0, -1):
            t0, t1 = T - k * week - h, T - (k - 1) * week - h          # test slots [t0, t1); labels need h ahead
            if t0 < 400:
                continue
            tr = slice(0, t0 - h)                                    # embargo: no training label overlaps the test
            X, Y = _rows(f, y, tr, liq, max_rows, rng)
            clf, reg = _model("clf", seed), _model("reg", seed)
            clf.fit(X, Y > 0)
            reg.fit(X, Y)
            te = slice(t0, t1)
            Xt = matrix(f, te)
            shape = (len(pn.ids), t1 - t0)
            pr = reg.predict(np.nan_to_num(Xt, nan=np.nan)).reshape(shape)
            pb = clf.predict_proba(Xt)[:, 1].reshape(shape)
            yt = y[:, te].copy()
            yt[~liq[:, te]] = np.nan
            min_pred, min_prob = _thresholds(clf, reg, f, y, liq, slice(max(0, t0 - h - 2 * week), t0 - h), h)
            tr_picks = pick_trades(pr, pb, yt, h, min_pred, min_prob)
            picks += [r for _, _, r in tr_picks]
            b = yt[~np.isnan(yt)]
            base += b.tolist()
            folds.append({"from_slot": int(pn.slot0 + t0), "to_slot": int(pn.slot0 + t1), "min_pred": min_pred,
                          "min_prob": min_prob, "model": summary([r for _, _, r in tr_picks]), "baseline": summary(b.tolist())})
            log(f"  {hname} week -{k}: model {_fmt(folds[-1]['model'])} | everything {_fmt(folds[-1]['baseline'])}")
        report[hname] = {"model": summary(picks), "baseline": summary(base), "folds": folds}
    return report


def _thresholds(clf, reg, f, y, liq, cols: slice, h: int) -> tuple[float, float]:
    """Pick the cut-offs on the two weeks just before the test week (which the model did train on: in-sample, so
    the grid is coarse and the bar is 'beats taking everything', not the best possible)."""
    if cols.stop - cols.start < 2 * DAY:
        return 0.01, 0.55
    X = matrix(f, cols)
    shape = (f["r1"].shape[0], cols.stop - cols.start)
    pr = reg.predict(X).reshape(shape)
    pb = clf.predict_proba(X)[:, 1].reshape(shape)
    yy = y[:, cols].copy()
    yy[~liq[:, cols]] = np.nan
    best, arg = -1e9, (0.01, 0.55)
    for mp in (0.0, 0.005, 0.01, 0.02, 0.04):
        for pp in (0.5, 0.55, 0.6, 0.65):
            r = [x for _, _, x in pick_trades(pr, pb, yy, h, mp, pp)]
            if len(r) < 10:
                continue
            score = float(np.mean(r)) * math.sqrt(len(r))
            if score > best:
                best, arg = score, (mp, pp)
    return arg


def _fmt(s: dict) -> str:
    if not s.get("n"):
        return "no trades"
    return f"{s['n']:5d} trades, mean {s['mean'] * 100:+6.2f}%, median {s['median'] * 100:+6.2f}%, won {s['win'] * 100:3.0f}%"


def fit_now(pn: Panel, max_rows: int = 400_000, seed: int = 7) -> dict:
    """Train on all history and predict for the latest bar: per product and horizon, the typical return and the chance
    of a profit. Thresholds are picked on the last two weeks."""
    rng = np.random.default_rng(seed)
    T = pn.mid.shape[1]
    liq = tradable(pn)
    out: dict[str, dict] = {p: {} for p in pn.ids}
    cuts = {}
    for hname, h in HORIZONS.items():
        f = features(pn, h)
        y = label(pn, h)
        X, Y = _rows(f, y, slice(0, T - h), liq, max_rows, rng)
        clf, reg = _model("clf", seed), _model("reg", seed)
        clf.fit(X, Y > 0)
        reg.fit(X, Y)
        cuts[hname] = _thresholds(clf, reg, f, y, liq, slice(max(0, T - h - 14 * DAY), T - h), h)
        Xn = matrix(f, slice(T - 1, T))
        pr = reg.predict(Xn)
        pb = clf.predict_proba(Xn)[:, 1]
        for i, p in enumerate(pn.ids):
            if not liq[i, -1] or np.isnan(Xn[i, 0]):
                continue
            out[p][hname] = (float(pr[i]), float(pb[i]))
    return {"pred": {p: v for p, v in out.items() if v}, "cuts": cuts,
            "price": {p: (float(pn.buy[i, -1]), float(pn.sell[i, -1])) for i, p in enumerate(pn.ids)}}
