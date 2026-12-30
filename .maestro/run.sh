#!/bin/bash
# Runs the flows on a connected phone or TV, launching the app through its launcher entry.
# usage: run.sh [flow.yaml ...]   env: ENGINE=host:port CODE=pairing-code KEEP=1 (keep the app's data)
cd "$(dirname "$0")" || exit 1
ADB=${ADB:-$(command -v adb || echo "$HOME/Android/Sdk/platform-tools/adb")}; MAESTRO=${MAESTRO:-$(command -v maestro || echo "$HOME/.maestro/bin/maestro")}
OUT=${OUT:-/tmp/torrential-maestro}; mkdir -p "$OUT"; bad=0
[ $# -gt 0 ] || set -- [0-9]*.yaml
for flow; do flow=$(basename "$flow")
  "$ADB" shell am force-stop dev.torrential.tv
  [ -n "$KEEP" ] || "$ADB" shell pm clear dev.torrential.tv > /dev/null
  "$ADB" shell monkey -p dev.torrential.tv -c android.intent.category.LAUNCHER 1 > /dev/null
  if (cd "$OUT" && timeout "${LIMIT:-240}" "$MAESTRO" test -e ENGINE="$ENGINE" -e CODE="$CODE" -e FILM="${FILM:-Sintel}" --test-output-dir "$OUT" "$OLDPWD/$flow") > "$OUT/$flow.log" 2>&1
  then echo "ok    $flow"; else echo "FAIL  $flow"; grep -E 'FAILED|Assertion' "$OUT/$flow.log" | head -3; bad=1; fi
done
exit $bad
