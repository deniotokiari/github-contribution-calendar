# design/v16: Play Store assets for Commit Grid Widget

`assets.py` is the single source for:

- the launcher icon: `app/src/main/res/drawable/ic_launcher_foreground.xml` (adaptive, generated), `values/ic_launcher_background.xml`, `mipmap-*/ic_launcher.png`
- `out/icon-512.png`: the Play Store icon
- `out/feature-graphic.png`: 1024×500, no alpha
- `out/screenshot-N.png`: 1080×1920. Framed from raw captures in `screens/raw/` with captions from `screens/captions.json`

Store texts are in `store-listing.md`.

## Setup

```bash
cd design/v16
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
```

## Generate

```bash
.venv/bin/python assets.py all        # or: icon | feature | screens
.venv/bin/pytest -q                   # sizes, safe zone, text limits, brand rule
```

## Capturing screenshots

The emulator has two displays, so pass the main display id:

```bash
adb shell dumpsys SurfaceFlinger --display-id          # pick EMU_display_0
adb exec-out screencap -d <display-id> -p > screens/raw/1.png
```

Brand rule: no "GitHub" in captions, no GitHub logo or UI in shots. Use your own or consenting usernames.
