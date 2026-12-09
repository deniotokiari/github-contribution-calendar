---
name: stitch-redesign
description: Use when working on the in-app redesign mockups in Google Stitch (Stitch MCP tools such as generate_screen_from_text, edit_screens, get_screen), the design/v17 DESIGN.md token spec, or exporting screens to design/v17/screens/.
---

# Stitch redesign (design/v17)

- Project: "Commit Grid Redesign v15", id `1424461049843746222`.
- `design/v17/DESIGN.md` is the Light/Dark token spec (Primer-based). `design/v17/screens/` holds the
  exported mockups. New design work for release 17 goes in `design/v17/`.
- Visible text follows the brand rule: no "GitHub", no "Octocat" (see the `store-assets` skill).

## Stitch MCP gotchas

| Want | Do | Not |
|---|---|---|
| Change a screen | Regenerate it with `generate_screen_from_text`, or edit it in the Stitch web UI | `edit_screens`: it reports success but doesn't save the edit |
| Several screens | One call at a time, with a short prompt | Parallel calls or long prompts: they time out |
| Keep the repo in sync | Re-export the changed screen into `design/v17/screens/` | Leave the export stale |

## Turning mockups into code

Token values come from `DESIGN.md`, implemented in `ui/theme/`. Widget blocks keep the API's
contribution colors, mapped light→dark in code for the dark theme. A UI behavior change needs an
instrumented test (see the `ui-test` skill).
