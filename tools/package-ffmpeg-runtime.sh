#!/data/data/com.termux/files/usr/bin/bash
# Empaqueta el FFmpeg LGPL compilado para ARM64 dentro de jniLibs.
#
# Requisitos (solo equipo de compilación): Termux con clang, patchelf y la
# fuente de FFmpeg ya compilada. Ver docs/TERMINAL_PLAN.md §6.
#
# Uso:
#   ./tools/package-ffmpeg-runtime.sh <directorio-install-de-ffmpeg>
set -euo pipefail
cd "$(dirname "$0")/.."

SRC="${1:-$HOME/.opencode-v2/tmp/opencode/ffsrc/ffmpeg-9.1/install}"
PREFIX="${PREFIX:-/data/data/com.termux/files/usr}"
OUT="app/src/main/jniLibs/arm64-v8a"

[ -x "$SRC/bin/ffmpeg" ] || { echo "Falta $SRC/bin/ffmpeg"; exit 1; }
command -v patchelf >/dev/null || { echo "Falta patchelf"; exit 1; }
mkdir -p "$OUT"

cp "$SRC/bin/ffmpeg" "$OUT/libffmpeg.so"
cp "$SRC/bin/ffprobe" "$OUT/libffprobe.so"
for lib in libavcodec libavdevice libavfilter libavformat libavutil libswresample libswscale; do
    cp "$SRC/lib/$lib.so" "$OUT/$lib.so"
done
for lib in libopus libwebp libwebpmux libsharpyuv; do
    cp "$PREFIX/lib/$lib.so" "$OUT/$lib.so"
done

# Ningún componente puede apuntar a las rutas de Termux: todo se resuelve
# junto, en el mismo directorio lib/ del APK.
for file in "$OUT"/libffmpeg.so "$OUT"/libffprobe.so "$OUT"/libav*.so "$OUT"/libsw*.so \
            "$OUT"/libopus.so "$OUT"/libwebp.so "$OUT"/libwebpmux.so "$OUT"/libsharpyuv.so; do
    patchelf --set-rpath '$ORIGIN' "$file"
done

echo "--- licencia del binario ---"
"$OUT/libffmpeg.so" -version 2>&1 | head -2
echo "--- tamaño ---"
du -ch "$OUT"/libffmpeg.so "$OUT"/libffprobe.so "$OUT"/libav*.so "$OUT"/libsw*.so \
      "$OUT"/libopus.so "$OUT"/libwebp.so "$OUT"/libwebpmux.so "$OUT"/libsharpyuv.so | tail -1
