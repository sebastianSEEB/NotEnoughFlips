"""Collect finished auction-house sales for a future AH model (GitHub Actions, data-bazaar workflow).

    python tools/ah_sold.py SITE_DIR [max_tags]

Two sources, merged by auction id into SITE_DIR/data/_hist/ah_sold.json.gz (kept 120 days):
  1. Hypixel's auctions_ended (no key): every sale of the last 60 seconds, read twice a minute apart. A small but
     unbiased sample of the whole AH each run.
  2. SkyCofl's recent sales per item for the items that show up most in (1), so popular items get their full history.
     If that endpoint is unavailable the run carries on with (1) only.
Each sale: [end ms, item key, price, bin 0/1, upgrades] where upgrades is a short string (stars, recomb, hot potato
books, enchant count, reforge, pet level) so identical copies can be grouped later. Nothing is sent anywhere else.
"""
from __future__ import annotations

import gzip
import json
import sys
import time
import urllib.request
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from market.hypixel import HypixelClient  # noqa: E402
from market.items import key_from_extra  # noqa: E402
from market.nbt import decode_item_bytes  # noqa: E402

KEEP_DAYS = 120


def upgrades(extra: dict) -> str:
    """Short, stable summary of what makes a copy worth more: s5 r1 h10 e7 m:withered p100."""
    out = []
    stars = extra.get("upgrade_level", extra.get("dungeon_item_level"))
    if stars:
        out.append(f"s{int(stars)}")
    if extra.get("rarity_upgrades"):
        out.append("r1")
    if extra.get("hot_potato_count"):
        out.append(f"h{int(extra['hot_potato_count'])}")
    ench = extra.get("enchantments")
    if isinstance(ench, dict) and ench:
        out.append(f"e{len(ench)}")
    if extra.get("modifier"):
        out.append(f"m:{extra['modifier']}")
    if extra.get("skin"):
        out.append("skin")
    info = extra.get("petInfo")
    if isinstance(info, str):
        try:
            out.append(f"x{int(float(json.loads(info).get('exp') or 0) // 1_000_000)}")   # pet exp in millions
        except (ValueError, AttributeError):
            pass
    return " ".join(out)


def from_hypixel(api: HypixelClient) -> dict[str, list]:
    out = {}
    for k in range(2):
        if k:
            time.sleep(61)
        for a in api.auctions_ended().get("auctions") or []:
            try:
                it = decode_item_bytes(a["item_bytes"])[0]
                extra = (it.get("tag") or {}).get("ExtraAttributes") or {}
                key = key_from_extra(extra)
                if key:
                    out[a["auction_id"]] = [int(a["timestamp"]), key, int(a["price"]), 1 if a.get("bin") else 0, upgrades(extra)]
            except (KeyError, IndexError, ValueError, OSError, TypeError):
                continue
    return out


def from_cofl(tag: str) -> dict[str, list]:
    req = urllib.request.Request(f"https://sky.coflnet.com/api/auctions/tag/{tag}/sold?page=0&pageSize=1000",
                                 headers={"User-Agent": "NotEnoughFlips data"})
    with urllib.request.urlopen(req, timeout=20) as r:
        rows = json.loads(r.read().decode())
    out = {}
    for a in rows or []:
        try:
            uid = a.get("uuid") or a.get("auctionId")
            price = a.get("highestBidAmount") or a.get("price")
            end = a.get("end") or a.get("timestamp")
            if not uid or not price or not end:
                continue
            ts = datetime.fromisoformat(str(end).replace("Z", "")).replace(tzinfo=timezone.utc).timestamp() * 1000
            flat = a.get("flatNbt") or {}
            extra = {k: flat.get(k) for k in ("upgrade_level", "dungeon_item_level", "rarity_upgrades", "hot_potato_count",
                                              "modifier", "skin") if flat.get(k)}
            if isinstance(a.get("enchantments"), list):
                extra["enchantments"] = {e.get("type"): e.get("level") for e in a["enchantments"] if isinstance(e, dict)}
            out[uid.replace("-", "")] = [int(ts), a.get("tag") or tag, int(price), 1 if a.get("bin") else 0, upgrades(extra)]
        except (ValueError, TypeError, AttributeError):
            continue
    return out


def main(site: str, max_tags: str = "120") -> None:
    path = Path(site) / "data" / "_hist" / "ah_sold.json.gz"
    path.parent.mkdir(parents=True, exist_ok=True)
    try:
        with gzip.open(path, "rt", encoding="utf-8") as f:
            store = json.load(f)
    except (OSError, ValueError):
        store = {"sales": {}}
    sales = store["sales"]
    n0 = len(sales)
    api = HypixelClient("https://api.hypixel.net/v2", "NotEnoughFlips data")
    got = from_hypixel(api)
    sales.update({k: v for k, v in got.items() if k not in sales})
    tags = [t for t, _ in Counter(v[1] for v in sales.values()).most_common(int(max_tags))]
    cofl, fails = 0, 0
    for t in tags:
        try:
            rows = from_cofl(t)
        except Exception:                                   # noqa: BLE001 - optional source
            fails += 1
            if fails >= 5 and cofl == 0:
                break                                       # endpoint down or gone: don't hammer it
            continue
        new = {k: v for k, v in rows.items() if k not in sales}
        sales.update(new)
        cofl += len(new)
        time.sleep(0.7)
    cut = (time.time() - KEEP_DAYS * 86400) * 1000
    store["sales"] = {k: v for k, v in sales.items() if v[0] >= cut}
    with gzip.open(path, "wt", encoding="utf-8") as f:
        json.dump(store, f, separators=(",", ":"))
    items = len({v[1] for v in store["sales"].values()})
    print(f"AH sales: +{len(got)} from Hypixel (last minutes), +{cofl} from SkyCofl ({len(tags)} items, {fails} failed) · "
          f"{len(store['sales'])} kept ({len(store['sales']) - n0:+d}) across {items} items")


if __name__ == "__main__":
    main(*sys.argv[1:])
