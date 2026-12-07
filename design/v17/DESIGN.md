# Commit Grid Widget — Design System v17

Target release: v17. Stitch project "Commit Grid Redesign v15" (id 1424461049843746222);
exported screens are in `screens/`.

## 1. Product and scope

"Commit Grid Widget" is an Android app that shows GitHub contribution grids (one colored square per day)
as home-screen widgets. The in-app UI lists the user's widgets, lets them tune each widget's look, and
shows an About page. Style: **clean, GitHub-native, flat**. Content is the grid; chrome stays quiet.

The redesign covers only existing functionality. **Do not add:** bottom navigation, floating action
button, search, avatars, profile details, contribution counts, streaks, stats, charts, month or day
labels on grids, legends, extra menus or icons, settings screens, sign-in, theme toggle, refresh
buttons, delete actions, and **no borders, outlines, cards, background fills or shadows around widgets**.

Visible text never contains "GitHub" or "Octocat"/"octocat" (brand rule in the root `CLAUDE.md`).
Mockups use neutral sample usernames such as "alexdev".

## 2. Colors (GitHub Primer-based)

### Light

| Role | Hex |
|---|---|
| Background (canvas) | #ffffff |
| Surface subtle | #f6f8fa |
| Text primary | #1f2328 |
| Text secondary | #59636e |
| Border / divider (form controls only) | #d1d9e0 |
| Accent (links, focus, sliders, spinners) | #0969da |
| Primary button | #1f883d (label #ffffff) |
| Danger / error | #d1242f |

### Dark

| Role | Hex |
|---|---|
| Background (canvas) | #0d1117 |
| Surface subtle | #151b23 |
| Text primary | #f0f6fc |
| Text secondary | #9198a1 |
| Border / divider (form controls only) | #3d444d |
| Accent (links, focus, sliders, spinners) | #4493f8 |
| Primary button | #238636 (label #ffffff) |
| Danger / error | #f85149 |

### Contribution scale (grid cells, level 0 = no contributions → level 4 = most)

| Level | Light | Dark |
|---|---|---|
| L0 | #ebedf0 | #161b22 |
| L1 | #9be9a8 | #0e4429 |
| L2 | #40c463 | #006d32 |
| L3 | #30a14e | #26a641 |
| L4 | #216e39 | #39d353 |

Green is reserved for grids and the primary button. Interactive controls use the accent blue.

## 3. Typography

Font: **Inter** for all text.

| Token | Size / line height | Weight | Use |
|---|---|---|---|
| title | 20 / 28 | 600 | Top bar title |
| label | 14 / 20 | 600 | Slider labels, username above a grid |
| body | 16 / 24 | 400 | Paragraphs, field text, buttons |
| body-sm | 14 / 20 | 400 | Widget messages |
| caption | 12 / 16 | 400 | Version line |

## 4. Spacing and shape

- Spacing scale (4px base): 4, 8, 12, 16, 24, 32.
- Screen side padding: 16. Gap between widget items on Home: 24. Label-to-grid gap: 8.
- Corner radius: 6px for buttons, text field and dialog. Grid cells: 2px.
- Elevation: flat everywhere; only the setup dialog has a subtle shadow.

## 5. Components

- **Top bar:** start icon button, title (title token), optional end icon button. Same background as
  the screen, no divider, no elevation.
- **Contribution grid:** a rectangle of square cells colored with the contribution scale. No labels,
  axes or legend. Cell size, gap between cells and opacity vary per widget (configurable), so
  different grids on one screen look different: large or small cells, wide or tight gaps, full or faded color.
- **Home widget item:** username (label token, text secondary) above, then the grid filling the
  content width. **No border, no outline, no card, no background fill, no shadow.** Items separated by
  whitespace only. Whole item is tappable.
- **Pull-to-refresh indicator:** small circular indicator, accent color, at top center.
- **Spinner:** circular progress indicator, accent color.
- **Primary button:** green fill, white label, 6px radius, optional leading icon.
- **Text button:** no fill, accent label.
- **Slider:** discrete with small tick marks; active track and thumb in accent, inactive track in
  border color. Label above (label token). No numeric value readout.
- **Text field:** outlined, 6px radius, border color; floating label; accent outline when focused.
- **Dialog:** surface (background color) with 6px radius and subtle shadow over a dimmed backdrop.
  Content, then right-aligned text-button actions.
- **Home-screen widget:** only the grid, drawn directly on the wallpaper, with no frame, background or border.
  States: loading (spinner centered), message text centered (body-sm, text primary of the system theme), e.g.
  "No data for alexdev" and "Reduce widget size".

## 6. Copy (verbatim)

App name "Commit Grid Widget" · "Add widget" · "About" · "Block size" · "Padding" · "Opacity" ·
"Contact via email" · "Username" · "Cancel" · "OK" · "No data for {user}" · "Reduce widget size" ·
"Version {name} ({code})" · About text 1: "Home screen widgets showing developer contribution activity as
colorful blocks." · About text 2: "The app allows for both individual and bulk widget refresh, widget
customization, and provides multiple daily updates for real-time data."
