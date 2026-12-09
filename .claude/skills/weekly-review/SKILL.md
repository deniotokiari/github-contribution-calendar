---
name: weekly-review
description: Use when running the weekly project review of the agent loop (weekly-review.yml) - one reviewer angle over the whole project, or the triage that turns the angles' findings into issue bundles for the issue agent.
disable-model-invocation: true
---

# Weekly project review

Six reviewers look at this Android app (Kotlin, Compose, Glance widgets) from one angle each:
correctness, performance, architecture, android, tests, suggestions. A triage step then verifies their
findings and groups them into issues ("bundles") that the autonomous issue agent fixes, one PR per
bundle, verified by CI and an automatic review.

The prompt that sent you here says which part is yours:

- **An angle** (the prompt gives `ANGLE`): read `angle.md` next to this file.
- **Triage** (the prompt gives `FINDINGS`): read `triage.md` next to this file.

Both parts are read-only: don't modify files, push or post anything. The workflow files the issues.
