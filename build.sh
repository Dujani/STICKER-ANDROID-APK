#!/data/data/com.termux/files/usr/bin/bash
#
# Compila SoundStickerStudio como APK de depuración sin Android Studio.
#
#   ./build.sh                 compila y deja el APK en out/ y en Descargas
#   ./build.sh -i              compila e instala por adb
#   ./build.sh -i -l           compila, instala y abre la app
#   ./build.sh -c -i -l        limpia, compila, instala y abre
#   ./build.sh --no-copy       no copia el APK a /sdcard/Download
#
# Variables opcionales: ANDROID_SDK_ROOT, ADB_SERIAL, ANDROID_PLATFORM.
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
SDK="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
PLATFORM="${ANDROID_PLATFORM:-android-37.0}"
ANDROID_JAR="$SDK/platforms/$PLATFORM/android.jar"
BUILD="$ROOT/build"
OUT="$ROOT/out"
DOWNLOAD_DIR="${DOWNLOAD_DIR:-/storage/emulated/0/Download}"

PKG="com.dujani.soundsticker"
VERSION_CODE=65
VERSION_NAME="2.36.1"
MIN_SDK=31
TARGET_SDK=37
APK_NAME="SoundStickerStudio-debug.apk"

DO_INSTALL=0
DO_LAUNCH=0
DO_CLEAN=0
DO_COPY=1
DO_LOG=0

usage() {
    sed -n '2,15p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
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

command -v javac >/dev/null || fail "Falta el JDK. Instala con: pkg install openjdk-21"
command -v aapt  >/dev/null || fail "Falta aapt. Instala con: pkg install aapt"
command -v d8    >/dev/null || fail "Falta d8. Instala con: pkg install d8"
command -v apksigner >/dev/null || fail "Falta apksigner. Instala con: pkg install apksigner"
[[ -f "$ANDROID_JAR" ]] || fail "No existe $ANDROID_JAR
Descarga la plataforma con:
  mkdir -p $SDK/platforms && cd $SDK
  curl -L -o platform.zip https://dl.google.com/android/repository/platform-36_r02.zip
  unzip -q platform.zip -d platforms"

if [[ $DO_CLEAN -eq 1 ]]; then
    step "Limpiando build/"
    rm -rf "$BUILD"
fi
rm -rf "$BUILD"

step "Preparando directorios"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$OUT"

# Bibliotecas locales (ExoPlayer/Media3 y sus dependencias).
LIBS_DIR="$ROOT/app/libs"
LIB_CP=""
if [[ -d "$LIBS_DIR" ]]; then
    LIB_CP=$(find "$LIBS_DIR" -name '*.jar' -print | sort | tr '\n' ':')
fi

# aapt clásico exige el atributo package= en el manifiesto; AGP 8 usa namespace.
step "Generando manifiesto para aapt"
python3 - "$ROOT/app/src/main/AndroidManifest.xml" "$BUILD/AndroidManifest.xml" "$PKG" <<'PY'
import sys
src, dst, pkg = sys.argv[1:4]
text = open(src, encoding="utf-8").read()
marker = '<manifest '
if marker not in text:
    raise SystemExit("manifiesto inválido")
text = text.replace(marker, marker + 'package="%s" ' % pkg, 1)
# Build de depuración: habilita run-as, logs y los atajos de prueba.
text = text.replace('<application\n', '<application\n        android:debuggable="true"\n', 1)
open(dst, "w", encoding="utf-8").write(text)
PY

step "Empaquetando recursos (aapt)"
# Fusiona los recursos propios con los textos de ExoPlayer (R.string.exo_*).
rm -rf "$BUILD/res"
cp -R "$ROOT/app/src/main/res" "$BUILD/res"
if [[ -f "$LIBS_DIR/media3-exoplayer.jar" && -f "$ROOT/app/libs/media3-exoplayer-res-values.xml" ]]; then
    cp "$ROOT/app/libs/media3-exoplayer-res-values.xml" \
        "$BUILD/res/values/media3_exoplayer_strings.xml"
fi
aapt package -f -m \
    -J "$BUILD/gen" \
    -M "$BUILD/AndroidManifest.xml" \
    -S "$BUILD/res" \
    -I "$ANDROID_JAR" \
    -F "$BUILD/base.apk" \
    --min-sdk-version "$MIN_SDK" \
    --target-sdk-version "$TARGET_SDK" \
    --version-code "$VERSION_CODE" \
    --version-name "$VERSION_NAME"

step "Generando R de ExoPlayer"
python3 - "$BUILD/gen/com/dujani/soundsticker/R.java" \
    "$BUILD/gen/androidx/media3/exoplayer/R.java" <<'PYGEN'
import os
import re
import sys

src, dst = sys.argv[1], sys.argv[2]
if not os.path.exists(src):
    raise SystemExit("No se generó R.java")
text = open(src, encoding="utf-8").read()
match = re.search(r"public static final class string \{(.*?)\}", text, re.S)
entries = []
if match:
    entries = re.findall(
        r"public static final int (\w+)\s*=\s*(0x[0-9a-fA-F]+);",
        match.group(1))
os.makedirs(os.path.dirname(dst), exist_ok=True)
with open(dst, "w", encoding="utf-8") as out:
    out.write("package androidx.media3.exoplayer;\n")
    out.write("public final class R {\n")
    out.write("    public static final class string {\n")
    for name, value in entries:
        out.write("        public static final int %s = %s;\n" % (name, value))
    out.write("    }\n")
    out.write("}\n")
PYGEN

step "Compilando Java"
find "$BUILD/gen" "$ROOT/app/src/main/java" -name '*.java' > "$BUILD/sources.txt"
javac --release 17 \
    -classpath "$ANDROID_JAR:$LIB_CP" \
    -d "$BUILD/classes" \
    @"$BUILD/sources.txt"

step "Generando classes.dex (d8)"
# shellcheck disable=SC2046
# d8 necesita las clases de las bibliotecas y las propias.
LIB_CLASSES=$(find "$LIBS_DIR" -name '*.jar' -print 2>/dev/null | sort | tr '\n' ' ')
# shellcheck disable=SC2086
d8 --min-api "$MIN_SDK" --lib "$ANDROID_JAR" \
    --output "$BUILD/dex" \
    $LIB_CLASSES \
    $(find "$BUILD/classes" -name '*.class')

step "Empaquetando classes.dex"
cp "$BUILD/base.apk" "$BUILD/unaligned.apk"
( cd "$BUILD/dex" && zip -q -X "$BUILD/unaligned.apk" classes.dex )

step "Alineando APK"
python3 "$ROOT/tools/zipalign.py" "$BUILD/unaligned.apk" "$BUILD/aligned.apk"

KS="$HOME/.android/debug.keystore"
if [[ ! -f "$KS" ]]; then
    step "Creando keystore de depuración"
    mkdir -p "$(dirname "$KS")"
    keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US" -noprompt >/dev/null
fi

step "Firmando APK (debug)"
apksigner sign \
    --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --ks-key-alias androiddebugkey --min-sdk-version "$MIN_SDK" \
    --out "$OUT/$APK_NAME" "$BUILD/aligned.apk"

apksigner verify --min-sdk-version "$MIN_SDK" "$OUT/$APK_NAME" \
    || fail "La firma del APK no es válida"

SIZE=$(du -h "$OUT/$APK_NAME" | cut -f1)
step "APK listo: $OUT/$APK_NAME ($SIZE)"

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
