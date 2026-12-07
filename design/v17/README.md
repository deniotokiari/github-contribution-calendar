# design/v17

In-app redesign for release 17.

- `DESIGN.md`: Light/Dark token spec, components and verbatim copy. It is the source of truth for copy.
- `screens/`: mockups exported from the Stitch project "Commit Grid Redesign v15"
  (id `1424461049843746222`), 780px wide (2x of a 390dp phone).

| File | Stitch screen |
|---|---|
| `light-home-content.png` / `dark-home-content.png` | Home – content |
| `light-home-empty.png` / `dark-home-empty.png` | Home – empty |
| `light-home-loading.png` / `dark-home-loading.png` | Home – loading |
| `light-widget-settings.png` / `dark-widget-settings.png` | Widget settings |
| `light-about.png` / `dark-about.png` | About |
| `light-setup-dialog.png` / `dark-setup-dialog.png` | Widget setup dialog |
| `light-homescreen-widgets.png` / `dark-homescreen-widgets.png` | Home screen widgets |
| `light-widget-states.png` / `dark-widget-states.png` | Home screen widget states |

The setup dialog and widget-state screens were regenerated in Stitch with the corrected copy; the
old versions are hidden on the canvas and labeled "OLD", along with duplicates.

The two "Design system board" screens in Stitch still show the old copy ("GitHub username",
"octocat"), so they are not exported. Regenerating them times out; `DESIGN.md` holds every token.

## Store assets

`store/` holds the v17 Play Store screenshots and listing; see `store/README.md`.
