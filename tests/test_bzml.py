"""Tests for market/bzml.py: no look-ahead, the trade it scores, the tradable filter, and that it learns a real pattern."""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from market import bzml  # noqa: E402

bzml.ITERS = 100                                           # small synthetic data: fewer trees, same behaviour


def synth(P=24, T=1100, seed=1, revert=True):
    """Bazaar products whose price snaps back after a dip (if revert): something a model should find."""
    rng = np.random.default_rng(seed)
    items = {}
    for p in range(P):
        lvl = 1000.0 * (1 + p)
        rows = []
        dip = 0
        for t in range(T):
            if dip == 0 and rng.random() < 0.03:
                dip = 6
            shock = -0.10 if dip == 6 else 0.0
            if revert and 0 < dip < 6:
                shock = 0.10 / 5 * 1.3
            dip = max(0, dip - 1)
            lvl *= np.exp(shock + rng.normal(0, 0.004))
            rows.append([10_000 + t, round(lvl * 1.01, 1), round(lvl * 0.99, 1)])
        items[f"P{p}"] = rows
    return bzml.panel(items, {f"P{p}": 1e6 for p in range(P)}, min_rows=100)


def test_label_is_buy_order_now_instant_sell_later():
    pn = synth(P=1, T=200)
    y = bzml.label(pn, 3)
    i, t = 0, 50
    want = pn.sell[i, t + 3] * (1 - bzml.TAX) / (pn.sell[i, t] + 0.1) - 1
    assert abs(y[i, t] - want) < 1e-12
    assert np.isnan(y[0, -1]) and np.isnan(y[0, -3])


def test_features_never_look_ahead():
    pn = synth(P=6, T=700)
    a = bzml.features(pn, 12)
    pn.buy[:, 500:] *= 3                                   # change the future
    pn.sell[:, 500:] *= 3
    b = bzml.features(pn, 12)
    for k in bzml.FEATURES:
        x, z = a[k][:, :500], b[k][:, :500]
        same = np.isclose(x, z, equal_nan=True)
        assert same.all(), k


def test_troll_orders_and_wide_spreads_are_not_tradable():
    items = {"CHEAP": [[s, 8.0, 0.1] for s in range(300)],
             "WIDE": [[s, 1500.0, 1000.0] for s in range(300)],
             "OK": [[s, 1010.0, 1000.0] for s in range(300)]}
    pn = bzml.panel(items, {k: 1e6 for k in items}, min_rows=100)
    m = bzml.tradable(pn)
    got = {p: bool(m[i, -1]) for i, p in enumerate(pn.ids)}
    assert got == {"CHEAP": False, "WIDE": False, "OK": True}, got


def test_learns_a_real_pattern_and_beats_buying_everything():
    pn = synth()
    rep = bzml.walk_forward(pn, weeks=2, log=lambda *_: None, horizons={"12h"})
    h = rep["12h"]
    assert h["model"]["n"] >= 20, h
    assert h["model"]["median"] > h["baseline"]["median"] + 0.02, h
    assert h["model"]["win"] > h["baseline"]["win"] + 0.2, h


def test_no_pattern_no_edge():
    pn = synth(revert=False, seed=3)
    rep = bzml.walk_forward(pn, weeks=2, log=lambda *_: None, horizons={"12h"})
    h = rep["12h"]
    assert h["model"]["n"] == 0 or h["model"]["median"] < 0.02, h


if __name__ == "__main__":
    for name, fn in list(globals().items()):
        if name.startswith("test_"):
            fn()
            print("ok", name)
    print("all bzml tests passed")
