#!/bin/bash
# Builds the engine's web app from one engine commit and puts the Android copy in the APK assets.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
ENGINE=${1:-${ENGINE_DIR:-}}
[ -n "$ENGINE" ] && git -C "$ENGINE" rev-parse --git-dir >/dev/null 2>&1 || { echo "usage: bundle-web.sh ENGINE_CHECKOUT" >&2; exit 2; }
COMMIT=$(git -C "$ENGINE" rev-parse HEAD)
COMMIT_FILE="$ROOT/engine/commit"
if [ -f "$COMMIT_FILE" ]; then
  expected=$(tr -d '[:space:]' < "$COMMIT_FILE")
  [ "$expected" = "$COMMIT" ] || { echo "staged engine commit $expected does not match web commit $COMMIT" >&2; exit 1; }
fi
OUT="$ROOT/app/src/main/assets/web"
rm -rf "$OUT"
mkdir -p "$ROOT/app/src/main/assets"
"$ENGINE/pkg/wasm/build.sh" "$OUT"
cat > "$OUT/assets/android-boot.js" <<'JS'
(function(){
  var root = document.documentElement;
  if (!root.dataset.torrentialApp) root.dataset.torrentialApp = 'starting';
  var nativeFetch = window.fetch.bind(window);
  window.fetch = function(input, init){
    var url = typeof input === 'string' ? input : (input && input.url) || '';
    var api = url.indexOf('/api/') === 0 || url.indexOf(location.origin + '/api/') === 0;
    if (!api) return nativeFetch(input, init);
    return new Promise(function(resolve, reject){
      function attempt(){
        var state = document.documentElement.dataset.torrentialApp;
        if (state === 'failed') { reject(new Error('Torrential could not start')); return; }
        if (state !== 'ready') { setTimeout(attempt, 100); return; }
        var call;
        try { call = nativeFetch(input, init); } catch (e) { call = Promise.reject(e); }
        call.then(resolve).catch(reject);
      }
      attempt();
    });
  };
  var playing = new Set();
  function report(){
    var active = false;
    playing.forEach(function(video){ if (!video.paused && !video.ended) active = true; });
    var bridge = window.Torrential;
    if (bridge && bridge.setPlaying) bridge.setPlaying(active);
  }
  // A video taken off the page pauses where its events no longer reach the document.
  var watch = 0;
  function check(){
    playing.forEach(function(video){ if (!video.isConnected || video.paused || video.ended) playing.delete(video); });
    if (!playing.size) { clearInterval(watch); watch = 0; report(); }
  }
  function started(event){
    var video = event.target;
    if (!video || video.tagName !== 'VIDEO') return;
    playing.add(video);
    if (!watch) watch = setInterval(check, 1000);
    report();
  }
  function stopped(event){
    var video = event.target;
    if (!video || video.tagName !== 'VIDEO') return;
    playing.delete(video);
    report();
  }
  document.addEventListener('play', started, true);
  document.addEventListener('playing', started, true);
  document.addEventListener('pause', stopped, true);
  document.addEventListener('ended', stopped, true);
  document.addEventListener('emptied', stopped, true);
})();
JS
python3 - "$OUT/index.html" <<'PY'
import re
import sys
from pathlib import Path
p = Path(sys.argv[1])
s = p.read_text()

def fail(message):
    raise SystemExit(f"bundle-web.sh: {message}")

if 'data-torrential-app="starting"' not in s:
    old = '<html lang="en" class="scheme-only-dark">'
    if s.count(old) != 1:
        fail("could not find the html element to mark as starting")
    s = s.replace(old, '<html lang="en" class="scheme-only-dark" data-torrential-app="starting">', 1)

if 'name="torrential-app"' not in s:
    old = '    <meta name="theme-color" content="#14120f" />'
    if s.count(old) != 1:
        fail("could not find the theme-color meta tag")
    s = s.replace(old, old + '\n    <meta name="torrential-app" content="1" />', 1)

if 'src="/assets/android-boot.js"' not in s:
    boot = re.search(r'^[ \t]*<script type="module" src="/assets/boot(?:-[0-9a-f]+)?\.js"></script>$', s, re.M)
    if not boot:
        fail("could not find the hashed boot script")
    line = boot.group(0)
    indent = line[:len(line) - len(line.lstrip())]
    s = s[:boot.start()] + indent + '<script src="/assets/android-boot.js"></script>\n' + line + s[boot.end():]

p.write_text(s)
PY
echo "$COMMIT" > "$OUT/commit"
echo "bundled web app from $COMMIT into $OUT"
