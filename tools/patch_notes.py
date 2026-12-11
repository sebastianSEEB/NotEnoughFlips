"""Publish the text of recent SkyBlock patch notes for the mod's local-AI update watcher (data-signals workflow).

    python tools/patch_notes.py OUT_JSON [days]

Reads the Hypixel forum RSS feeds (SkyBlock Patch Notes, and News & Announcements threads about SkyBlock), takes the
first post of each thread from the last `days` days (30 by default) and writes it as plain text:
    {"generated": ms, "threads": [{"url", "title", "ts", "text"}]}
No AI runs here: the mod hands the text to Ollama on the player's own PC. If hypixel.net refuses the request, the
previous file is kept as it is.
"""
from __future__ import annotations

import html
import json
import re
import sys
import time
import urllib.request
from email.utils import parsedate_to_datetime
from pathlib import Path

FEEDS = [
    ("https://hypixel.net/forums/skyblock-patch-notes.158/index.rss", False),
    ("https://hypixel.net/forums/news-and-announcements.4/index.rss", True),     # only SkyBlock threads
]
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) NotEnoughFlips-data (github.com/sebastianSEEB/NotEnoughFlips)"
MAX_TEXT = 80_000


def get(url: str) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "text/html,application/rss+xml,*/*"})
    with urllib.request.urlopen(req, timeout=25) as r:
        return r.read().decode("utf-8", "replace")


def rss_items(xml: str) -> list[dict]:
    out = []
    for m in re.finditer(r"<item>(.*?)</item>", xml, re.S):
        block = m.group(1)

        def tag(t):
            x = re.search(rf"<{t}>(.*?)</{t}>", block, re.S)
            return html.unescape(re.sub(r"^<!\[CDATA\[|\]\]>$", "", x.group(1).strip())) if x else ""
        try:
            ts = int(parsedate_to_datetime(tag("pubDate")).timestamp() * 1000)
        except (TypeError, ValueError):
            ts = 0
        out.append({"title": tag("title"), "url": tag("link"), "ts": ts})
    return out


def post_text(page: str) -> str:
    """Plain text of a XenForo thread's first post: tables become 'a | b' lines, lists '- ' lines."""
    i = page.find('class="bbWrapper"')
    if i < 0:
        return ""
    start = page.find(">", i) + 1
    end = page.find("</article>", start)
    body = page[start:end if end > 0 else len(page)]
    body = re.sub(r"(?is)<(script|style)\b.*?</\1>", "", body)
    body = re.sub(r"(?i)<br\s*/?>", "\n", body)
    body = re.sub(r"(?i)</(p|div|li|tr|h[1-6]|blockquote)>", "\n", body)
    body = re.sub(r"(?i)</t[dh]>", " | ", body)
    body = re.sub(r"(?i)<li[^>]*>", "- ", body)
    body = re.sub(r"<[^>]+>", "", body)
    body = html.unescape(body).replace("\xa0", " ")
    lines = [re.sub(r"[ \t]+", " ", ln).strip(" |") for ln in body.splitlines()]
    text = "\n".join(ln for ln in lines if ln)
    return text[:MAX_TEXT]


def main(out: str, days: str = "30") -> None:
    out_p = Path(out)
    try:
        old = json.loads(out_p.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        old = {"threads": []}
    known = {t["url"]: t for t in old.get("threads", [])}
    cutoff = (time.time() - int(days) * 86400) * 1000
    found, failed = [], []
    for feed, skyblock_only in FEEDS:
        try:
            items = rss_items(get(feed))
        except Exception as e:                       # noqa: BLE001 - keep the old file
            failed.append(f"{feed}: {e}")
            continue
        for it in items:
            if it["ts"] < cutoff or (skyblock_only and "skyblock" not in it["title"].lower()):
                continue
            found.append(it)
    threads = []
    for it in sorted(found, key=lambda x: -x["ts"])[:8]:
        if it["url"] in known and known[it["url"]].get("text"):
            threads.append(known[it["url"]])
            continue
        try:
            text = post_text(get(it["url"]))
            time.sleep(1.5)
        except Exception as e:                       # noqa: BLE001
            failed.append(f"{it['url']}: {e}")
            continue
        if text:
            threads.append({**it, "text": text})
    if not threads and old.get("threads"):
        print("no new patch notes read (" + "; ".join(failed)[:300] + "), keeping the previous file")
        return
    out_p.parent.mkdir(parents=True, exist_ok=True)
    out_p.write_text(json.dumps({"generated": int(time.time() * 1000), "threads": threads}, separators=(",", ":")), encoding="utf-8")
    print(f"patch notes: {len(threads)} threads published" + (f" ({len(failed)} failed: {'; '.join(failed)[:300]})" if failed else ""))
    for t in threads:
        print(f"  {time.strftime('%Y-%m-%d', time.gmtime(t['ts'] / 1000))}  {t['title']}  ({len(t['text'])} chars)")


if __name__ == "__main__":
    main(*sys.argv[1:])
