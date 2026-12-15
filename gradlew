#!/bin/sh
set -eu

APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
GRADLE_VERSION="8.11.1"
GRADLE_SHA256="f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6"
CACHE_DIR="$APP_HOME/.gradle-dist"
DIST_DIR="$CACHE_DIR/gradle-$GRADLE_VERSION"
ZIP_FILE="$CACHE_DIR/gradle-$GRADLE_VERSION-bin.zip"
DIST_NAME="gradle-$GRADLE_VERSION-bin.zip"

verify_zip() {
  if command -v sha256sum >/dev/null 2>&1; then
    printf '%s  %s\n' "$GRADLE_SHA256" "$1" | sha256sum -c -
  elif command -v shasum >/dev/null 2>&1; then
    printf '%s  %s\n' "$GRADLE_SHA256" "$1" | shasum -a 256 -c -
  else
    echo "Erreur : vérificateur SHA-256 requis." >&2
    return 1
  fi
}

fetch_zip() {
  if command -v curl >/dev/null 2>&1; then
    curl -fL --proto '=https' --proto-redir '=https' --connect-timeout 20 --max-time 180 --retry 2 --retry-delay 2 "$1" -o "$2"
  elif command -v wget >/dev/null 2>&1; then
    wget --https-only --timeout=45 --tries=2 -O "$2" "$1"
  else
    echo "Erreur : curl ou wget est nécessaire." >&2
    return 1
  fi
}

if [ ! -x "$DIST_DIR/bin/gradle" ]; then
  mkdir -p "$CACHE_DIR"
  if [ ! -f "$ZIP_FILE" ] || ! verify_zip "$ZIP_FILE"; then
    echo "Téléchargement de Gradle $GRADLE_VERSION (SHA-256 obligatoire)..."
    TMP_FILE=$(mktemp "$CACHE_DIR/.gradle-download.XXXXXX")
    trap 'rm -f "$TMP_FILE"' EXIT HUP INT TERM
    OK=0
    for HOST in services.gradle.org downloads.gradle.org; do
      if fetch_zip "https://$HOST/distributions/$DIST_NAME" "$TMP_FILE" && verify_zip "$TMP_FILE"; then
        mv -f "$TMP_FILE" "$ZIP_FILE"
        OK=1
        break
      fi
      echo "Échec de téléchargement ou intégrité Gradle sur $HOST." >&2
      : > "$TMP_FILE"
    done
    [ "$OK" -eq 1 ] || exit 1
    trap - EXIT HUP INT TERM
  fi
  verify_zip "$ZIP_FILE"

  command -v unzip >/dev/null 2>&1 || {
    echo "Erreur : unzip est nécessaire." >&2
    exit 1
  }
  rm -rf "$DIST_DIR"
  unzip -q "$ZIP_FILE" -d "$CACHE_DIR"
fi

exec "$DIST_DIR/bin/gradle" "$@"
