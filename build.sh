#!/data/data/com.termux/files/usr/bin/bash
#
# Compila Laboratorio de Stickers con Gradle + Kotlin + Jetpack Compose.
#
#   ./build.sh                 compila y deja el APK en out/ y en Descargas
#   ./build.sh -i              compila e instala por adb
#   ./build.sh -i -l           compila, instala y abre la app
#   ./build.sh -c -i -l        limpia, compila, instala y abre
#   ./build.sh --no-copy       no copia el APK a /sdcard/Download
#   ./build.sh -L              muestra el log de la app
#
# Requiere haber ejecutado una vez: ./tools/setup-gradle-termux.sh
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
SDK="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
OUT="$ROOT/out"
DOWNLOAD_DIR="${DOWNLOAD_DIR:-/storage/emulated/0/Download}"
PKG="com.dujani.soundsticker"
APK_NAME="SoundStickerStudio-release.apk"
GRADLE_APK="$ROOT/app/build/outputs/apk/release/app-release.apk"

DO_INSTALL=0
DO_LAUNCH=0
DO_CLEAN=0
DO_COPY=1
DO_LOG=0

usage() {
    sed -n '2,16p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
    exit "${1:-0}"
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        -i|--install) DO_INSTALL=1 ;;
        -l|--launch)  DO_LAUNCH=1 ;;
        -c|--clean)   DO_CLEAN=1 ;;
        -L|--log)     DO_LOG=1 ;;
        --no-copy)    DO_COPY=0 ;;
        -h|--help)    usage 0 ;;
        *) echo "Opción desconocida: $1" >&2; usage 1 ;;
    esac
    shift
done

step() { printf '\n\033[1;36m==> %s\033[0m\n' "$*"; }
fail() { printf '\n\033[1;31mERROR: %s\033[0m\n' "$*" >&2; exit 1; }

[[ -x "$ROOT/gradlew" ]] || fail "Falta gradlew"
[[ -x "$HOME/gradle-8.14.3/bin/gradle" ]] || \
    fail "Falta Gradle. Ejecuta: ./tools/setup-gradle-termux.sh"
[[ -x "$HOME/android-sdk/aapt2-qemu/aapt2" ]] || \
    fail "Falta el aapt2 de Termux. Ejecuta: ./tools/setup-gradle-termux.sh"

export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"

if [[ $DO_CLEAN -eq 1 ]]; then
    step "Limpiando build de Gradle"
    "$ROOT/gradlew" clean
fi

step "Compilando con Gradle + Kotlin + Compose"
"$ROOT/gradlew" :app:assembleRelease

[[ -f "$GRADLE_APK" ]] || fail "Gradle no generó $GRADLE_APK"
mkdir -p "$OUT"
cp -f "$GRADLE_APK" "$OUT/$APK_NAME"

VERSION_NAME=$(sed -n 's/.*versionName = "\(.*\)"/\1/p' "$ROOT/app/build.gradle.kts" | head -1)
VERSION_CODE=$(sed -n 's/.*versionCode = \([0-9]*\)/\1/p' "$ROOT/app/build.gradle.kts" | head -1)
SIZE=$(du -h "$OUT/$APK_NAME" | cut -f1)

step "APK listo: $OUT/$APK_NAME ($SIZE)"
echo "Versión: ${VERSION_NAME:-?} (versionCode ${VERSION_CODE:-?})"

if [[ $DO_COPY -eq 1 && -d "$DOWNLOAD_DIR" ]]; then
    cp -f "$OUT/$APK_NAME" "$DOWNLOAD_DIR/$APK_NAME"
    echo "Copiado a $DOWNLOAD_DIR/$APK_NAME"
fi

ADB=(adb)
[[ -n "${ADB_SERIAL:-}" ]] && ADB=(adb -s "$ADB_SERIAL")

if [[ $DO_INSTALL -eq 1 ]]; then
    step "Instalando por adb"
    if ! "${ADB[@]}" get-state >/dev/null 2>&1; then
        fail "No hay dispositivo adb conectado. Activa Depuración USB o usa ADB_SERIAL=..."
    fi
    "${ADB[@]}" install -r -g -t "$OUT/$APK_NAME"

    if [[ $DO_LAUNCH -eq 1 ]]; then
        step "Abriendo la app"
        "${ADB[@]}" shell am start -W -n "$PKG/.MainActivity" >/dev/null
        echo "Abierta $PKG"
    fi
fi

if [[ $DO_LOG -eq 1 ]]; then
    step "Últimos errores / trazas de la app"
    PID=$("${ADB[@]}" shell pidof -s "$PKG" 2>/dev/null | tr -d '\r' || true)
    if [[ -n "$PID" ]]; then
        "${ADB[@]}" logcat -d --pid="$PID" '*:V' | tail -n 120
    else
        "${ADB[@]}" logcat -d -t 300 '*:E' | tail -n 120
    fi
fi
