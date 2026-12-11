"""Every accessory, its rarity and Magical Power, and its upgrade family, for the mod's accessory planner.

    python tools/accessories.py NEU_REPO OUT_JSON

From the NEU item repo: an item is an accessory when its last lore line ends in "ACCESSORY". Families (Talisman →
Ring → Artifact → Relic, Wedding Ring 0-9, ...) come from constants/misc.json talisman_upgrades and
constants/parents.json; ignored_talisman (things that don't count) is left out, and so are Rift accessories.
Writes {"items": {id: {"name", "rarity", "mp", "family", "tier"}}, "families": {family: [ids, lowest tier first]}}.
"""
from __future__ import annotations

import glob
import json
import re
import sys
from pathlib import Path

MP = {"COMMON": 3, "UNCOMMON": 5, "RARE": 8, "EPIC": 12, "LEGENDARY": 16, "MYTHIC": 22, "DIVINE": 22,
      "SPECIAL": 3, "VERY SPECIAL": 5}
SUFFIX = {"TALISMAN": 0, "RING": 1, "ARTIFACT": 2, "RELIC": 3}
RANK = {r: i for i, r in enumerate(["COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC", "DIVINE", "SPECIAL", "VERY SPECIAL"])}


def strip(s: str) -> str:
    return re.sub("§.", "", s or "").strip()


def load(neu: str) -> tuple[dict, dict, set]:
    acc = {}
    for f in glob.glob(f"{neu}/items/*.json"):
        try:
            d = json.load(open(f, encoding="utf-8"))
        except (OSError, ValueError):
            continue
        lore = d.get("lore") or []
        if not lore:
            continue
        last = strip(lore[-1]).replace(" a", "").strip()
        if not last.endswith("ACCESSORY"):
            continue
        rarity = last.replace("DUNGEON", "").replace("ACCESSORY", "").strip()
        acc[d["internalname"]] = {"name": strip(d.get("displayname", "")), "rarity": rarity, "mp": MP.get(rarity, 0)}
    misc = json.load(open(f"{neu}/constants/misc.json", encoding="utf-8"))
    parents = json.load(open(f"{neu}/constants/parents.json", encoding="utf-8"))
    edges = {}                                                      # lower → higher
    for low, ups in (misc.get("talisman_upgrades") or {}).items():
        edges.setdefault(low, set()).update(ups)
    for top, lows in parents.items():
        if top in acc:
            for lo in lows:
                edges.setdefault(lo, set()).add(top)
    ignored = set(misc.get("ignored_talisman") or [])
    return acc, edges, ignored


def families(acc: dict, edges: dict, ignored: set) -> dict:
    """Group connected accessories; order each family lowest first (fewest items below it, then rarity)."""
    keep = {k for k in acc if k not in ignored and "RIFT" not in k}
    parent = {k: k for k in keep}

    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x
    for lo, ups in edges.items():
        for up in ups:
            if lo in keep and up in keep:
                parent[find(lo)] = find(up)
    # the repo misses some links (e.g. Haste Talisman -> Haste Ring): X_TALISMAN / X_RING / X_ARTIFACT / X_RELIC are one family
    by_stem = {}
    for k in keep:
        m = re.match(r"^(.+?)_(TALISMAN|RING|ARTIFACT|RELIC)$", k)
        if m:
            by_stem.setdefault(m.group(1), []).append((SUFFIX[m.group(2)], k))
    for members in by_stem.values():
        if len(members) < 2:
            continue
        members.sort()
        for (_, lo), (_, up) in zip(members, members[1:]):
            parent[find(lo)] = find(up)
            edges.setdefault(lo, set()).add(up)
    groups = {}
    for k in keep:
        groups.setdefault(find(k), []).append(k)
    below = {k: 0 for k in keep}
    for k in keep:                                                  # how many members upgrade into k (directly or not)
        seen, stack = set(), [k]
        while stack:
            x = stack.pop()
            for lo, ups in edges.items():
                if x in ups and lo in keep and lo not in seen:
                    seen.add(lo)
                    stack.append(lo)
        below[k] = len(seen)
    out = {}
    for members in groups.values():
        members.sort(key=lambda k: (below[k], RANK.get(acc[k]["rarity"], 0), k))
        out[members[-1]] = members                                  # named after its top tier
    return out


def main(neu: str, out: str) -> None:
    acc, edges, ignored = load(neu)
    fams = families(acc, edges, ignored)
    items = {}
    for fam, members in fams.items():
        for i, k in enumerate(members):
            items[k] = {**acc[k], "family": fam, "tier": i}
    Path(out).parent.mkdir(parents=True, exist_ok=True)
    Path(out).write_text(json.dumps({"items": items, "families": fams}, separators=(",", ":")), encoding="utf-8")
    multi = sum(1 for m in fams.values() if len(m) > 1)
    print(f"accessories: {len(items)} in {len(fams)} families ({multi} with upgrades), max MP {sum(items[m[-1]]['mp'] for m in fams.values())}")


if __name__ == "__main__":
    main(*sys.argv[1:])
