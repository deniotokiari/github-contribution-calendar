"""v17 Play Store screenshots for Commit Grid Widget.

Frames the raw captures in screens/raw/ with captions from screens/captions.json, using the v16
frame (design/v16/assets.py), so both releases share one look. Icon and feature graphic are
unchanged since v16 and stay in design/v16/out/.

Usage:  ../../v16/.venv/bin/python store.py
"""
import json
import sys
from pathlib import Path

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE.parent.parent / "v16"))

from assets import frame_screenshot  # noqa: E402

OUT = HERE / "out"


def build_screens() -> None:
    OUT.mkdir(exist_ok=True)
    entries = json.loads((HERE / "screens/captions.json").read_text())
    for i, e in enumerate(entries, start=1):
        frame_screenshot(HERE / "screens" / e["file"], e["caption"]).save(OUT / f"screenshot-{i}.png")


if __name__ == "__main__":
    build_screens()
