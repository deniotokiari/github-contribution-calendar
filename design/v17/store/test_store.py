import json
import re
from pathlib import Path

from PIL import Image

HERE = Path(__file__).parent
CAPTIONS = json.loads((HERE / "screens/captions.json").read_text())


def listing_section(name: str) -> str:
    text = (HERE / "store-listing.md").read_text()
    m = re.search(rf"## {re.escape(name)}\n+```\n(.*?)\n```", text, re.S)
    assert m, f"section {name!r} missing"
    return m.group(1)


def test_every_caption_has_a_raw_capture():
    for c in CAPTIONS:
        assert Image.open(HERE / "screens" / c["file"]).size == (1080, 2400)


def test_framed_screenshots_match_captions():
    for i in range(1, len(CAPTIONS) + 1):
        img = Image.open(HERE / "out" / f"screenshot-{i}.png")
        assert img.size == (1080, 1920) and img.mode == "RGB"
    assert not (HERE / "out" / f"screenshot-{len(CAPTIONS) + 1}.png").exists()


def test_listing_lengths():
    assert listing_section("Title") == "Commit Grid Widget"
    assert len(listing_section("Short description")) <= 80
    assert len(listing_section("Long description")) <= 4000
    assert len(listing_section("What's new")) <= 500


def test_github_only_in_disclaimer():
    assert "github" not in listing_section("Title").lower()
    assert "github" not in listing_section("Short description").lower()
    assert "github" not in listing_section("What's new").lower()
    long = listing_section("Long description")
    assert long.lower().count("github") == 2
    disclaimer = [p for p in long.split("\n\n") if "github" in p.lower()]
    assert len(disclaimer) == 1 and "not affiliated" in disclaimer[0]
    for c in CAPTIONS:
        assert "github" not in c["caption"].lower()
        assert "octocat" not in c["caption"].lower()
