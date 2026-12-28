#!/usr/bin/env bash
# Stage the Torrential engine binary as a Tauri sidecar.
#
# Usage:
#   desktop/scripts/stage-engine.sh                 # download the current host's release
#   desktop/scripts/stage-engine.sh ARCHIVE         # .tar.gz / .tgz / .zip engine release archive
#   desktop/scripts/stage-engine.sh /path/to/torrential   # raw engine binary
#
# Environment:
#   TORRENTIAL_TAG     release tag to download (e.g. v0.9.3); default: latest
#   TORRENTIAL_REPO    GitHub owner/repo of engine releases (default: nexxeln/torrential)
#   TORRENTIAL_TARGET  override the detected Tauri target triple
#
# Result: desktop/src-tauri/binaries/torrential-<target-triple>[.exe]

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DESKTOP_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
BIN_DIR="$DESKTOP_DIR/src-tauri/binaries"

die() {
  printf 'stage-engine: error: %s\n' "$*" >&2
  exit 1
}

info() {
  printf 'stage-engine: %s\n' "$*"
}

detect_target() {
  local os arch
  os="$(uname -s)"
  arch="$(uname -m)"
  case "$os" in
    Darwin)
      case "$arch" in
        arm64|aarch64) printf 'aarch64-apple-darwin' ;;
        *) die "unsupported macOS architecture '$arch' (Apple silicon arm64 only)" ;;
      esac
      ;;
    Linux)
      case "$arch" in
        x86_64|amd64) printf 'x86_64-unknown-linux-gnu' ;;
        *) die "unsupported Linux architecture '$arch' (x86_64 only)" ;;
      esac
      ;;
    MINGW*|MSYS*|CYGWIN*|Windows_NT)
      case "$arch" in
        x86_64|amd64) printf 'x86_64-pc-windows-msvc' ;;
        *) die "unsupported Windows architecture '$arch' (x86_64 only)" ;;
      esac
      ;;
    *)
      die "unsupported host OS '$os'"
      ;;
  esac
}

TARGET="${TORRENTIAL_TARGET:-$(detect_target)}"

case "$TARGET" in
  aarch64-apple-darwin)
    ARCHIVE_NAME="torrential-aarch64-apple-darwin.tar.gz"
    ENGINE_MEMBER="torrential"
    EXE_SUFFIX=""
    ;;
  x86_64-unknown-linux-gnu)
    ARCHIVE_NAME="torrential-x86_64-unknown-linux-musl.tar.gz"
    ENGINE_MEMBER="torrential"
    EXE_SUFFIX=""
    ;;
  x86_64-pc-windows-msvc)
    ARCHIVE_NAME="torrential-x86_64-pc-windows-msvc.zip"
    ENGINE_MEMBER="torrential.exe"
    EXE_SUFFIX=".exe"
    ;;
  *)
    die "no engine release mapping for target triple '$TARGET'"
    ;;
esac

SIDECAR_NAME="torrential-${TARGET}${EXE_SUFFIX}"

sha256_of() {
  local file="$1"
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$file" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$file" | awk '{print $1}'
  else
    die "neither sha256sum nor shasum is available to verify checksums"
  fi
}

verify_checksum() {
  local file="$1" checksum_file="$2" expected actual
  [ -f "$checksum_file" ] || die "checksum file not found: $checksum_file"
  expected="$(awk 'NR==1 {print tolower($1)}' "$checksum_file")"
  [ -n "$expected" ] || die "checksum file is empty: $checksum_file"
  actual="$(sha256_of "$file" | tr '[:upper:]' '[:lower:]')"
  if [ "$actual" != "$expected" ]; then
    die "sha256 mismatch for $(basename "$file") (expected $expected, got $actual)"
  fi
  info "sha256 verified for $(basename "$file")"
}

download() {
  local url="$1" dest="$2"
  if command -v curl >/dev/null 2>&1; then
    curl -fL --retry 3 --connect-timeout 20 -o "$dest" "$url"
  elif command -v wget >/dev/null 2>&1; then
    wget -qO "$dest" "$url"
  else
    die "neither curl nor wget is available to download $url"
  fi
}

extract_engine() {
  local archive="$1" dest_dir="$2" found
  mkdir -p "$dest_dir"
  case "$archive" in
    *.tar.gz|*.tgz)
      tar -xzf "$archive" -C "$dest_dir"
      ;;
    *.zip)
      if command -v unzip >/dev/null 2>&1; then
        unzip -q -o "$archive" -d "$dest_dir"
      elif command -v python3 >/dev/null 2>&1; then
        python3 -m zipfile -e "$archive" "$dest_dir"
      else
        die "unzip (or python3) is required to extract $archive"
      fi
      ;;
    *)
      die "unsupported archive type: $archive (expected .tar.gz, .tgz, or .zip)"
      ;;
  esac
  found="$(find "$dest_dir" -type f -name "$ENGINE_MEMBER" -print | head -n 1)"
  [ -n "$found" ] || die "archive $(basename "$archive") does not contain $ENGINE_MEMBER"
  printf '%s' "$found"
}

TMP_DIR=""
cleanup() {
  if [ -n "$TMP_DIR" ] && [ -d "$TMP_DIR" ]; then
    rm -rf "$TMP_DIR"
  fi
}
trap cleanup EXIT

SOURCE="${1:-}"
ENGINE_SOURCE=""

if [ $# -gt 1 ]; then
  die "expected at most one argument (an engine archive or binary path)"
fi

if [ -z "$SOURCE" ]; then
  REPO="${TORRENTIAL_REPO:-nexxeln/torrential}"
  TAG="${TORRENTIAL_TAG:-}"
  if [ -n "$TAG" ]; then
    BASE_URL="https://github.com/${REPO}/releases/download/${TAG}"
  else
    BASE_URL="https://github.com/${REPO}/releases/latest/download"
  fi
  TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/torrential-stage.XXXXXX")"
  ARCHIVE_URL="${BASE_URL}/${ARCHIVE_NAME}"
  info "downloading ${ARCHIVE_URL}"
  if ! download "$ARCHIVE_URL" "$TMP_DIR/$ARCHIVE_NAME"; then
    die "could not download ${ARCHIVE_URL}. Check that a release exists for this platform (set TORRENTIAL_TAG to a published tag), or pass a local archive/binary path."
  fi
  if ! download "${ARCHIVE_URL}.sha256" "$TMP_DIR/${ARCHIVE_NAME}.sha256"; then
    die "could not download the checksum ${ARCHIVE_URL}.sha256 for $ARCHIVE_NAME"
  fi
  verify_checksum "$TMP_DIR/$ARCHIVE_NAME" "$TMP_DIR/${ARCHIVE_NAME}.sha256"
  ENGINE_SOURCE="$(extract_engine "$TMP_DIR/$ARCHIVE_NAME" "$TMP_DIR/extract")"
else
  [ -e "$SOURCE" ] || die "path not found: $SOURCE"
  [ -f "$SOURCE" ] || die "expected a file (engine archive or binary), got: $SOURCE"
  case "$SOURCE" in
    *.tar.gz|*.tgz|*.zip)
      if [ -f "${SOURCE}.sha256" ]; then
        verify_checksum "$SOURCE" "${SOURCE}.sha256"
      else
        info "no ${SOURCE}.sha256 found; skipping checksum verification"
      fi
      TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/torrential-stage.XXXXXX")"
      ENGINE_SOURCE="$(extract_engine "$SOURCE" "$TMP_DIR/extract")"
      ;;
    *)
      ENGINE_SOURCE="$SOURCE"
      ;;
  esac
fi

mkdir -p "$BIN_DIR"
DEST="$BIN_DIR/$SIDECAR_NAME"
cp "$ENGINE_SOURCE" "$DEST.new"
chmod 0755 "$DEST.new"
mv -f "$DEST.new" "$DEST"
info "staged $DEST"
