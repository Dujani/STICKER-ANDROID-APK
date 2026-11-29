#!/data/data/com.termux/files/usr/bin/bash
#
# Atajo de Gradle para Termux/ARM64.
# Ejecuta tools/setup-gradle-termux.sh si falta el toolchain.
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
GRADLE_BIN="${GRADLE_BIN:-$HOME/gradle-8.14.3/bin/gradle}"
AAPT2="${AAPT2_QEMU:-$HOME/android-sdk/aapt2-qemu/aapt2}"
SDK="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"

if [[ ! -x "$GRADLE_BIN" ]]; then
    echo "Falta Gradle. Ejecuta: ./tools/setup-gradle-termux.sh" >&2
    exit 1
fi
if [[ ! -x "$AAPT2" ]]; then
    echo "Falta el wrapper aapt2. Ejecuta: ./tools/setup-gradle-termux.sh" >&2
    exit 1
fi

export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"
exec "$GRADLE_BIN" -p "$ROOT" \
    -Pandroid.aapt2FromMavenOverride="$AAPT2" "$@"
