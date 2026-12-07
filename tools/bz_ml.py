"""Train the bazaar ML model and publish its picks (GitHub Actions, data-signals workflow).

    python tools/bz_ml.py SITE_DIR [OUT_DIR]

SITE_DIR is a checkout of the gh-pages branch (it has the long history in data/_hist/season.json.gz). OUT_DIR
defaults to SITE_DIR/data. If OUT_DIR has backtest_trades.json (the rule signals of the last week, from
tools/backtest_signals.py) they are scored with the same trade as the model, so the two can be compared.

Writes OUT_DIR/bz_ml.json:
  horizons: per hold time, the walk-forward test (model's picks vs buying everything vs the rule signals), the
            cut-offs, and "use": true only when the model beat both on weeks it never trained on
  items:    per product the model's typical return and chance of a profit for each hold time, right now
The walk-forward test (a few minutes) is redone once a day; the predictions every run.
"""
from __future__ import annotations

import json
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from market import bzml  # noqa: E402

TEST_EVERY_S = 24 * 3600
EPOCH_S = 1_560_275_700
SLOT_S = 7200


def score_rules(pn: bzml.Panel, trades_path: Path) -> dict:
    """The rule signals' buys of the last week, scored as the model's trade (buy order now, instant sell at the end)."""
    if not trades_path.exists():
        return {}
    import numpy as np
    trades = json.loads(trades_path.read_text(encoding="utf-8"))
    mask = bzml.tradable(pn)
    idx = {p: i for i, p in enumerate(pn.ids)}
    out = {}
    for hname, h in bzml.HORIZONS.items():
        y = bzml.label(pn, h)
        rets = []
        for t in trades:
            if t.get("action") != "buy" or t["id"] not in idx:
                continue
            slot = int((t["t"] / 1000 - EPOCH_S) // SLOT_S) - pn.slot0
            i = idx[t["id"]]
            if 0 <= slot < y.shape[1] and mask[i, slot] and not np.isnan(y[i, slot]):
                rets.append(float(y[i, slot]))
        out[hname] = bzml.summary(rets)
    return out


def use(h: dict) -> bool:
    m, b, r = h["model"], h["baseline"], h.get("rules") or {}
    if m.get("n", 0) < 30 or not b.get("n"):
        return False
    beats_all = m["median"] > 0 and m["trimmed"] > 0 and m["median"] > b["median"] and m["win"] >= b["win"] + 0.15 and m["trimmed"] > b["trimmed"]
    beats_rules = r.get("n", 0) < 20 or (m["median"] >= r["median"] and m["win"] >= r["win"])
    return beats_all and beats_rules


def main(site: str, out: str | None = None) -> None:
    site_p = Path(site)
    out_p = Path(out) if out else site_p / "data"
    out_p.mkdir(parents=True, exist_ok=True)
    t0 = time.time()
    pn = bzml.load(str(site_p / "data" / "_hist" / "season.json.gz"))
    if not pn.ids:
        print("no history yet")
        return
    print(f"history: {len(pn.ids)} products × {pn.buy.shape[1]} two-hour bars ({pn.buy.shape[1] / 12:.0f} days)")

    old = {}
    prev = out_p / "bz_ml.json"
    if not prev.exists():
        prev = site_p / "data" / "bz_ml.json"
    try:
        old = json.loads(prev.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        pass
    if old.get("tested_at", 0) / 1000 > time.time() - TEST_EVERY_S and old.get("test"):
        test = old["test"]
        print("walk-forward test: kept from", time.strftime("%Y-%m-%d %H:%M", time.gmtime(old["tested_at"] / 1000)))
        tested_at = old["tested_at"]
    else:
        print("walk-forward test (train on the past, test on each of the last 6 weeks):")
        test = bzml.walk_forward(pn, weeks=6)
        tested_at = int(time.time() * 1000)
    rules = score_rules(pn, out_p / "backtest_trades.json")

    now = bzml.fit_now(pn)
    horizons = {}
    for hname in bzml.HORIZONS:
        h = {"model": test[hname]["model"], "baseline": test[hname]["baseline"], "rules": rules.get(hname),
             "min_pred": now["cuts"][hname][0], "min_prob": now["cuts"][hname][1]}
        h["use"] = use(h)
        horizons[hname] = h
    items = {}
    for pid, hs in now["pred"].items():
        buy, sell = now["price"][pid]
        row = {"buy": round(buy, 1), "sell": round(sell, 1), "h": {k: [round(v[0], 4), round(v[1], 3)] for k, v in hs.items()}}
        passing = [k for k, (pr, pb) in hs.items()
                   if horizons[k]["use"] and pr >= horizons[k]["min_pred"] and pb >= horizons[k]["min_prob"]]
        if passing:
            row["best"] = max(passing, key=lambda k: (hs[k][0], -bzml.HORIZONS[k]))
        items[pid] = row
    doc = {"generated": int(time.time() * 1000), "tested_at": tested_at, "tax": bzml.TAX,
           "trained_on": {"products": len(pn.ids), "days": round(pn.buy.shape[1] / 12)},
           "trade": "buy order at the top buy order, sold instantly at the end of the hold, after tax",
           "horizons": horizons, "test": test, "items": items}
    (out_p / "bz_ml.json").write_text(json.dumps(doc, separators=(",", ":")), encoding="utf-8")

    print(f"\n| hold | model picks | buy everything | rule signals | used |\n|---|---|---|---|---|")
    for k, h in horizons.items():
        print(f"| {k} | {bzml._fmt(h['model'])} | {bzml._fmt(h['baseline'])} | {bzml._fmt(h['rules'] or {})} | {'yes' if h['use'] else 'no'} |")
    picks = sorted(((p, r["best"], r["h"][r["best"]]) for p, r in items.items() if "best" in r), key=lambda x: -x[2][0])
    print(f"\n{len(items)} products predicted, {len(picks)} worth buying now" + "".join(
        f"\n  {p}: hold {b}, typical {v[0] * 100:+.1f}%, {v[1] * 100:.0f}% chance of profit" for p, b, v in picks[:15]))
    print(f"took {time.time() - t0:.0f} s")


if __name__ == "__main__":
    main(*sys.argv[1:])
