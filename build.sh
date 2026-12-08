#!/usr/bin/env bash
set -euo pipefail

AQUI="$(cd "$(dirname "$0")" && pwd)"
cd "$AQUI"

SALIDA="$AQUI/dist"

MODO_NATIVAS="compilar"
PUBLICAR=0

uso() {
  cat <<AYUDA
Uso: ./build.sh [opciones]

  (sin opciones)     clona libgdx 1.13.1, compila libgdx.so, la copia a jniLibs,
                     compila la app y deja el APK firmado (clave de depuración) en dist/
  --publicar         además sube el APK como release de GitHub (necesita gh autenticado o GH_TOKEN)
  --sin-nativas      no toca las librerías nativas que ya hay en jniLibs
  --nativas-maven    en vez de compilar libgdx, extrae libgdx.so del artefacto oficial de Maven

Todo el trabajo de las nativas vive en app/build.gradle (tareas clonarLibgdx, compilarLibgdx y nativasGdx,
enganchadas a preBuild), así que "./gradlew assembleRelease" por sí solo ya hace lo mismo.
  --ayuda            esta ayuda

Variables: ANDROID_HOME, ANDROID_NDK_HOME, ADEUS_GRADLE_BIN
AYUDA
}

for a in "$@"; do
  case "$a" in
    --publicar) PUBLICAR=1 ;;
    --sin-nativas) MODO_NATIVAS="nada" ;;
    --nativas-maven) MODO_NATIVAS="maven" ;;
    --ayuda|-h|--help) uso; exit 0 ;;
    *) echo "Opción desconocida: $a" >&2; uso; exit 1 ;;
  esac
done

info() { printf '\n==> %s\n' "$*"; }
falla() { printf '\nERROR: %s\n' "$*" >&2; exit 1; }

entorno() {
  if [ -z "${ANDROID_HOME:-}" ]; then
    for c in "${ANDROID_SDK_ROOT:-}" "$HOME/android-sdk" "$HOME/Android/Sdk" "$HOME/Library/Android/sdk"; do
      if [ -n "$c" ] && [ -d "$c" ]; then ANDROID_HOME="$c"; break; fi
    done
  fi
  [ -n "${ANDROID_HOME:-}" ] || falla "No encuentro el SDK de Android. Definí ANDROID_HOME."
  export ANDROID_HOME ANDROID_SDK_ROOT="$ANDROID_HOME"

  if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    if [ -n "${ANDROID_NDK_ROOT:-}" ] && [ -d "$ANDROID_NDK_ROOT" ]; then
      ANDROID_NDK_HOME="$ANDROID_NDK_ROOT"
    elif [ -d "$ANDROID_HOME/ndk" ]; then
      ANDROID_NDK_HOME="$(ls -d "$ANDROID_HOME"/ndk/* 2>/dev/null | sort -V | tail -1 || true)"
    fi
  fi
  [ -z "${ANDROID_NDK_HOME:-}" ] || export ANDROID_NDK_HOME PATH="$ANDROID_NDK_HOME:$PATH"

  if [ -n "${TERMUX_VERSION:-}" ] || [ -d /data/data/com.termux/files/usr ]; then
    [ -d "$HOME/termux-cmake-tools/bin" ] && export PATH="$HOME/termux-cmake-tools/bin:$PATH"
    if [ -x /data/data/com.termux/files/usr/bin/aapt2 ]; then
      GRADLE_EXTRA="-Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2"
    fi
    local g
    g="$(ls -d "$ANDROID_HOME"/gradle/gradle-*/bin/gradle 2>/dev/null | sort -V | tail -1 || true)"
    [ -z "$g" ] || export ADEUS_GRADLE_BIN="${ADEUS_GRADLE_BIN:-$g}"
  fi
  GRADLE_EXTRA="${GRADLE_EXTRA:-}"

  command -v java >/dev/null 2>&1 || falla "Falta Java (JDK 17)."
}

version_app() { sed -n 's/.*versionName *"\([^"]*\)".*/\1/p' app/build.gradle | head -1; }

compilar_app() {
  info "Compilando la app (libgdx, librerías nativas y APK firmado con la clave de depuración)"
  if ! ./gradlew $GRADLE_EXTRA assembleRelease -PnativasModo="$MODO_NATIVAS"; then
    [ "$MODO_NATIVAS" = "compilar" ] || falla "Falló la compilación."
    echo "AVISO: no se pudo compilar libgdx desde el código fuente; se reintenta con la compilación oficial de Maven." >&2
    ./gradlew $GRADLE_EXTRA assembleRelease -PnativasModo=maven
  fi
  local apk="$AQUI/app/build/outputs/apk/release/app-release.apk"
  [ -f "$apk" ] || falla "No se generó $apk"
  mkdir -p "$SALIDA"
  APK="$SALIDA/Adeus-v$(version_app).apk"
  cp -f "$apk" "$APK"
  local as
  as="$(ls -d "$ANDROID_HOME"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)"
  if [ -n "$as" ]; then "$as" verify --print-certs "$APK" | head -3; fi
  info "APK listo: $APK"
}

publicar() {
  command -v gh >/dev/null 2>&1 || falla "Falta la CLI de GitHub (gh) para publicar."
  local tag="v$(version_app)"
  local notas="Adeus $(version_app). APK firmado con la clave de depuración de Android: no es una firma de tienda. Cada compilación puede tener una firma distinta, así que al actualizar entre compilaciones de distinta máquina puede hacer falta desinstalar antes."
  info "Publicando $tag"
  if gh release view "$tag" >/dev/null 2>&1; then
    gh release upload "$tag" "$APK" --clobber
  else
    gh release create "$tag" "$APK" --title "Adeus $(version_app)" --notes "$notas"
  fi
}

entorno
compilar_app
[ "$PUBLICAR" -eq 0 ] || publicar
