#!/usr/bin/env bash
set -euo pipefail
if [ -n "${ADEUS_GRADLE_BIN:-}" ]; then exec "$ADEUS_GRADLE_BIN" "$@"; fi
VER="${ADEUS_GRADLE_VERSION:-8.11.1}"
BASE="${GRADLE_USER_HOME:-$HOME/.gradle}/adeus-dist"
DIR="$BASE/gradle-$VER"
if [ ! -x "$DIR/bin/gradle" ]; then
  mkdir -p "$BASE"
  ZIP="$BASE/gradle-$VER-bin.zip"
  URL="https://services.gradle.org/distributions/gradle-$VER-bin.zip"
  if command -v curl >/dev/null 2>&1; then curl -fL --retry 3 -o "$ZIP" "$URL"; else wget -O "$ZIP" "$URL"; fi
  unzip -q -o "$ZIP" -d "$BASE"
  rm -f "$ZIP"
fi
exec "$DIR/bin/gradle" "$@"
