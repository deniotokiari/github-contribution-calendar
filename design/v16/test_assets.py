import json
import re
from pathlib import Path

from PIL import Image

from assets import (
    PALETTE,
    frame_screenshot,
    icon_cells_dp,
    render_feature_graphic,
    render_icon,
)

HERE = Path(__file__).parent


# --- Task 3: icon -----------------------------------------------------------

def test_store_icon_spec():
    img = render_icon(512, rounded_mask=False)
    assert img.size == (512, 512) and img.mode == "RGBA"


def test_foreground_inside_safe_zone():
    for x, y, w, h, _ in icon_cells_dp():
        for cx, cy in [(x, y), (x + w, y), (x, y + h), (x + w, y + h)]:
            assert ((cx - 54) ** 2 + (cy - 54) ** 2) ** 0.5 <= 33


def test_icon_uses_only_palette_colors():
    assert {lvl for *_, lvl in icon_cells_dp()} <= set(range(len(PALETTE)))


def test_palette_is_contribution_green():
    assert PALETTE == ["#ebedf0", "#9be9a8", "#40c463", "#30a14e", "#216e39"]


# --- Task 4: feature graphic ------------------------------------------------

def test_feature_graphic_spec():
    img = render_feature_graphic()
    assert img.size == (1024, 500) and img.mode == "RGB"


# --- Task 5: screenshot frame -----------------------------------------------

def test_frame_spec(tmp_path):
    src = tmp_path / "s.png"
    Image.new("RGB", (1080, 2400), "white").save(src)
    img = frame_screenshot(src, "Your activity at a glance")
    assert img.size == (1080, 1920) and img.mode == "RGB"


# --- Task 6: store listing texts --------------------------------------------

def listing_section(name: str) -> str:
    text = (HERE / "store-listing.md").read_text()
    m = re.search(rf"## {re.escape(name)}\n+```\n(.*?)\n```", text, re.S)
    assert m, f"section {name!r} missing"
    return m.group(1)


def test_listing_lengths():
    assert listing_section("Title") == "Commit Grid Widget"
    assert len(listing_section("Title")) <= 30
    assert len(listing_section("Short description")) <= 80
    assert len(listing_section("Long description")) <= 4000


def test_github_only_in_disclaimer():
    assert "github" not in listing_section("Title").lower()
    assert "github" not in listing_section("Short description").lower()
    long = listing_section("Long description")
    # "public GitHub profiles" + "GitHub, Inc.", both in the disclaimer paragraph
    assert long.lower().count("github") == 2
    disclaimer = [p for p in long.split("\n\n") if "github" in p.lower()]
    assert len(disclaimer) == 1 and "not affiliated" in disclaimer[0]
    for c in json.loads((HERE / "screens/captions.json").read_text()):
        assert "github" not in c["caption"].lower()


# --- Launcher icon background follows light/dark theme ----------------------

def test_launcher_background_light_and_night(tmp_path):
    from assets import ICON_BACKGROUND_LIGHT, ICON_BACKGROUND_DARK, write_background_colors
    write_background_colors(tmp_path)
    day = (tmp_path / "values/ic_launcher_background.xml").read_text()
    night = (tmp_path / "values-night/ic_launcher_background.xml").read_text()
    assert ICON_BACKGROUND_LIGHT.upper() in day
    assert ICON_BACKGROUND_DARK.upper() in night
    assert ICON_BACKGROUND_LIGHT != ICON_BACKGROUND_DARK
