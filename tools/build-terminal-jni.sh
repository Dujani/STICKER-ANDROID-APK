#!/data/data/com.termux/files/usr/bin/bash
# Compila el puente JNI de terminal-emulator (Apache 2.0, proyecto Termux)
# para arm64-v8a usando el clang de Termux solo como herramienta de compilación.
# El APK resultante NO depende de Termux: libtermux.so se empaqueta en jniLibs.
set -euo pipefail
cd "$(dirname "$0")/.."

CC="${CC:-clang}"
OUT="app/src/main/jniLibs/arm64-v8a/libtermux.so"
SRC="tools/termux-jni/termux.c"

"$CC" --target=aarch64-linux-android24 -shared -fPIC -O2 \
    -fno-stack-protector -Wl,--gc-sections \
    -I"${PREFIX:-/data/data/com.termux/files/usr}/include" \
    -o "$OUT" "$SRC" -llog

file "$OUT"
sha256sum "$OUT"
