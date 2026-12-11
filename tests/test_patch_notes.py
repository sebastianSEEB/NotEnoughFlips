"""Tests for tools/patch_notes.py: RSS parsing and first-post text extraction."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from tools.patch_notes import post_text, rss_items  # noqa: E402

RSS = """<rss><channel>
<item><title><![CDATA[[December 7th] SkyBlock Patch Notes]]></title><link>https://hypixel.net/threads/x.1/</link>
<pubDate>Mon, 07 Dec 2026 19:11:43 +0000</pubDate></item>
<item><title>Bed Wars update</title><link>https://hypixel.net/threads/y.2/</link><pubDate>Sun, 06 Dec 2026 10:00:00 +0000</pubDate></item>
</channel></rss>"""

PAGE = """<html><article class="message"><div class="bbWrapper">Hello.<br/>
<table><tr><th>Item</th><th>New Obtainment</th></tr><tr><td>Growth VII</td><td>Safari Essence Shop (10,000 &amp; 16x Helixis)</td></tr></table>
<ul><li>Enchanted Sponge: 160x Sponge</li></ul><script>var x=1;</script></div></article><article>second post</article></html>"""


def test_rss():
    items = rss_items(RSS)
    assert items[0]["title"] == "[December 7th] SkyBlock Patch Notes"
    assert items[0]["url"] == "https://hypixel.net/threads/x.1/"
    assert items[0]["ts"] == 1796670703000


def test_post_text():
    t = post_text(PAGE)
    assert "Growth VII | Safari Essence Shop (10,000 & 16x Helixis)" in t, t
    assert "- Enchanted Sponge: 160x Sponge" in t
    assert "second post" not in t and "var x" not in t


if __name__ == "__main__":
    test_rss()
    test_post_text()
    print("all patch_notes tests passed")
