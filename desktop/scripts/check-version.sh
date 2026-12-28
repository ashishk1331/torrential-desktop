#!/usr/bin/env bash
# Check that the desktop shell versions match the engine version source.
#
# Compares:
#   <engine>/pkg/search/http.blood   (single version source, when available)
#   desktop/src-tauri/Cargo.toml
#   desktop/src-tauri/tauri.conf.json
#
# Usage:
#   desktop/scripts/check-version.sh [ENGINE_DIR]
#   TORRENTIAL_DIR=/path/to/engine desktop/scripts/check-version.sh
#
# ENGINE_DIR defaults to $TORRENTIAL_DIR, then the repository root above desktop/.
# If pkg/search/http.blood is absent, only the desktop files are compared.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DESKTOP_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
REPO_ROOT="$(cd "$DESKTOP_DIR/.." && pwd)"
CARGO_TOML="$DESKTOP_DIR/src-tauri/Cargo.toml"
TAURI_CONF="$DESKTOP_DIR/src-tauri/tauri.conf.json"

die() {
  printf 'check-version: %s\n' "$*" >&2
  exit 1
}

[ -f "$CARGO_TOML" ] || die "missing $CARGO_TOML"
[ -f "$TAURI_CONF" ] || die "missing $TAURI_CONF"

cargo_version="$(awk -F'"' '/^[[:space:]]*version[[:space:]]*=/{print $2; exit}' "$CARGO_TOML")"
[ -n "$cargo_version" ] || die "could not find [package] version in $CARGO_TOML"

tauri_version="$(grep -Eo '"version"[[:space:]]*:[[:space:]]*"[^"]+"' "$TAURI_CONF" | head -n 1 | sed -E 's/.*"([^"]+)"$/\1/')"
[ -n "$tauri_version" ] || die "could not find top-level version in $TAURI_CONF"

engine_dir="${1:-${TORRENTIAL_DIR:-$REPO_ROOT}}"
version_file="$engine_dir/pkg/search/http.blood"

status=0

if [ -f "$version_file" ]; then
  engine_version="$(grep -Ei '(VERSION|version)[^"\n]*"[0-9]+\.[0-9]+\.[0-9]+' "$version_file" | head -n 1 | grep -Eo '[0-9]+\.[0-9]+\.[0-9]+([-+][0-9A-Za-z.-]+)?' | head -n 1 || true)"
  if [ -z "$engine_version" ]; then
    engine_version="$(grep -Eo '"[0-9]+\.[0-9]+\.[0-9]+([-+][0-9A-Za-z.-]+)?"' "$version_file" | head -n 1 | tr -d '"' || true)"
  fi
  if [ -z "$engine_version" ]; then
    die "could not find a version string in $version_file"
  fi
  printf 'engine:          %s  (%s)\n' "$engine_version" "$version_file"
  printf 'Cargo.toml:      %s\n' "$cargo_version"
  printf 'tauri.conf.json: %s\n' "$tauri_version"
  if [ "$cargo_version" != "$engine_version" ]; then
    printf 'check-version: error: Cargo.toml version %s does not match engine version %s\n' "$cargo_version" "$engine_version" >&2
    status=1
  fi
  if [ "$tauri_version" != "$engine_version" ]; then
    printf 'check-version: error: tauri.conf.json version %s does not match engine version %s\n' "$tauri_version" "$engine_version" >&2
    status=1
  fi
else
  printf 'engine:          not found (%s); checking desktop files only\n' "$version_file"
  printf 'Cargo.toml:      %s\n' "$cargo_version"
  printf 'tauri.conf.json: %s\n' "$tauri_version"
  if [ "$cargo_version" != "$tauri_version" ]; then
    printf 'check-version: error: Cargo.toml version %s does not match tauri.conf.json version %s\n' "$cargo_version" "$tauri_version" >&2
    status=1
  fi
fi

if [ "$status" -ne 0 ]; then
  exit "$status"
fi

printf 'Version check passed.\n'
