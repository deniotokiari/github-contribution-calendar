#!/usr/bin/env bash
# Re-records golden screenshots on the pixel6Api34 managed device with swiftshader, the same
# rendering CI uses, and copies them into app/src/androidTest/assets/goldens/.
#
# Usage: scripts/record-goldens.sh [test class or package]
#   default: every golden test (package pl.deniotokiari.githubcontributioncalendar.ui.golden)
#   e.g.     scripts/record-goldens.sh pl.deniotokiari.githubcontributioncalendar.ui.golden.WidgetGoldenTest
#
# Review the new PNGs (they are what CI will enforce) before committing them.
set -euo pipefail

cd "$(dirname "$0")/.."

target="${1:-pl.deniotokiari.githubcontributioncalendar.ui.golden}"
# A last segment starting with an upper-case letter is a class; anything else is a package.
if [[ "${target##*.}" =~ ^[A-Z] ]]; then
  filter="class"
else
  filter="package"
fi

output="app/build/outputs/managed_device_android_test_additional_output/debug/pixel6Api34/goldens"
goldens="app/src/androidTest/assets/goldens"

# Stale images from an earlier run must not be copied.
rm -rf "$output"

./gradlew pixel6Api34DebugAndroidTest \
  -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect \
  -Pandroid.testInstrumentationRunnerArguments.goldens=record \
  "-Pandroid.testInstrumentationRunnerArguments.$filter=$target"

shopt -s nullglob
recorded=("$output"/*_actual.png)
if [[ ${#recorded[@]} -eq 0 ]]; then
  echo "No golden was recorded (looked in $output)." >&2
  exit 1
fi

mkdir -p "$goldens"
for file in "${recorded[@]}"; do
  name="$(basename "$file" _actual.png)"
  cp "$file" "$goldens/$name.png"
done

echo "Recorded ${#recorded[@]} golden(s):"
git status --short "$goldens"
