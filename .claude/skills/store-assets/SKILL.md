---
name: store-assets
description: Use when creating or changing Play Store assets or texts for Commit Grid Widget (screenshots, captions, feature graphic, store icon, launcher icon, store listing, "What's new"), or when anything user-visible might show GitHub's name, logo, Octocat or github.com.
---

# Store assets and the brand rule

## Brand rule

Nothing users see may use GitHub's name, logo, Octocat, github.com screenshots or Primer UI styling.
That covers the app name, icon, strings, store title, descriptions, graphics and screenshots. The one
exception is the disclaimer line in the long store description. Widget blocks keep the contribution
colors the API returns (user data, not branding). In-app, the owner chose to keep Primer styling in the
v17 redesign, but visible text still follows the rule. Use made-up or consenting usernames in shots.

## Where things live

| Folder | Holds | Generate / check |
|---|---|---|
| `design/v16/` | Launcher icon (adaptive vector, mipmaps, dark background via `values-night`), 512 px store icon, feature graphic, framing code, `store-listing.md` | `.venv/bin/python assets.py all` (or `icon`, `feature`, `screens`), then `.venv/bin/pytest -q` |
| `design/v17/store/` | v17 screenshots and listing; reuses v16's frame, icon and feature graphic | `"$PWD/../../v16/.venv/bin/python" store.py`, then `"$PWD/../../v16/.venv/bin/pytest" -q` |
| `design/v14/`, `design/v15/` | Screenshots of the shipped app (reference only) | |

The virtualenv setup is in `design/v16/README.md`. New work for release 17 goes in `design/v17/`, not
`v16/`.

## Checks

- Run the pytest suite of every folder you touched. It checks sizes, the safe zone, text limits and the
  brand rule. CI never runs it: PRs that change only `design/` or `*.md` skip Gradle, so the four
  required checks pass without looking at your assets.
- Capturing: the emulator has two displays, so pass the main one:
  `adb exec-out screencap -d <display-id> -p > screens/raw/1.png` (find ids with
  `adb shell dumpsys SurfaceFlinger --display-id`).

## Dark theme

The API returns contribution colors from the light palette only. A dark theme maps light levels to dark
ones in code. Don't use the API colors as-is on a dark background.
