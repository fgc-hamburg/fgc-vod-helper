#!/usr/bin/env bash
# Runs the packaged app with --check-tools to prove its bundled video tools are found and run.
# Used by `make verify-package` (after `make package`), locally and in CI.
set -euo pipefail

base="app/build/compose/binaries/main/app"

case "$(uname -s)" in
  Darwin) launcher="$base/FGC VOD Helper.app/Contents/MacOS/FGC VOD Helper" ;;
  MINGW* | MSYS* | CYGWIN*) launcher="$base/FGC VOD Helper/FGC VOD Helper.exe" ;;
  *) echo "Unsupported OS: $(uname -s)" >&2; exit 1 ;;
esac

if [ ! -f "$launcher" ]; then
  echo "Packaged app not found: $launcher" >&2
  echo "Run make package first." >&2
  exit 1
fi

case "$(uname -s)" in
  Darwin) release_file="$base/FGC VOD Helper.app/Contents/runtime/Contents/Home/release" ;;
  *) release_file="$base/FGC VOD Helper/runtime/release" ;;
esac

# The installer ships a trimmed Java runtime with only the modules listed in app/build.gradle.kts.
# A module the app's code needs but the list lacks only shows up as a crash when the installed app
# starts (--check-tools exits before that code runs), so compare against what the code uses.
echo "Checking the packaged Java runtime has every module the app needs"
suggested="$(bash ./gradlew -q :app:suggestRuntimeModules | sed -n 's/^modules(\(.*\))$/\1/p' | tr -d '" \r' | tr ',' ' ')"
[ -n "$suggested" ] || { echo "Could not read :app:suggestRuntimeModules" >&2; exit 1; }
shipped=" $(tr -d '\r' < "$release_file" | sed -n 's/^MODULES="\(.*\)"$/\1/p') "
missing=""
for m in $suggested; do
  case "$shipped" in *" $m "*) ;; *) missing="$missing $m" ;; esac
done
if [ -n "$missing" ]; then
  echo "The packaged runtime lacks:$missing" >&2
  echo "Add them to modules(...) in app/build.gradle.kts." >&2
  exit 1
fi
echo "Runtime modules OK: $suggested"

echo "Running packaged app: $launcher --check-tools"
# The Windows launcher is a GUI exe with no stdout, so the app also writes its summary to a file.
report="$(mktemp)"
set +e
output="$("$launcher" --check-tools --check-tools-report="$report" 2>&1)"
code=$?
set -e
# Prefer the report; fall back to whatever the app printed (e.g. a crash before the report was written).
if [ -s "$report" ]; then cat "$report"; else printf '%s\n' "$output"; fi
rm -f "$report"
echo "Exit code: $code"
exit "$code"
