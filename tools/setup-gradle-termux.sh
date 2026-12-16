#!/data/data/com.termux/files/usr/bin/bash
#
# Prepara el toolchain Gradle + Kotlin + Compose en Termux/ARM64.
#
#   ./tools/setup-gradle-termux.sh
#
# Instala/verifica:
#   - Gradle 9.9.4 en $HOME/gradle-9.9.4
#   - qemu-user-x86-64 (para ejecutar el aapt2 x86_64 de build-tools)
#   - rootfs mínimo x86_64 (libc6 + libgcc_s) en $ANDROID_SDK/aapt2-qemu-root
#   - wrapper aapt2 en $ANDROID_SDK/aapt2-qemu/aapt2
#   - licencias y local.properties
#
# El APK se compila después con: ./build.sh
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
SDK="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
GRADLE_VERSION="9.9.4"
GRADLE_DIR="$HOME/gradle-$GRADLE_VERSION"
QEMU_ROOT="$SDK/aapt2-qemu-root"
QEMU_WRAPPER="$SDK/aapt2-qemu/aapt2"
BUILD_TOOLS="$SDK/build-tools/37.0.0"
DEBIAN_MIRROR="https://deb.debian.org/debian/pool/main"

step() { printf '\n\033[1;36m==> %s\033[0m\n' "$*"; }
fail() { printf '\n\033[1;31mERROR: %s\033[0m\n' "$*" >&2; exit 1; }

step "Comprobando JDK, unzip y dpkg"
command -v java >/dev/null || fail "Falta Java: pkg install openjdk-21"
command -v unzip >/dev/null || fail "Falta unzip: pkg install unzip"
command -v dpkg-deb >/dev/null || fail "Falta dpkg-deb: pkg install dpkg"

step "Instalando Gradle $GRADLE_VERSION"
if [[ ! -x "$GRADLE_DIR/bin/gradle" ]]; then
    TMP=$(mktemp -d)
    curl -L -o "$TMP/gradle.zip" \
        "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
    unzip -q "$TMP/gradle.zip" -d "$HOME"
    rm -rf "$TMP"
fi
"$GRADLE_DIR/bin/gradle" --version | head -5

step "Comprobando build-tools 37 y plataforma 37"
if [[ ! -f "$BUILD_TOOLS/aapt2" ]]; then
    TMP=$(mktemp -d)
    curl -L -o "$TMP/bt.zip"         "https://dl.google.com/android/repository/build-tools_r37_linux.zip"
    unzip -q "$TMP/bt.zip" -d "$TMP/bt"
    mkdir -p "$SDK/build-tools"
    mv "$TMP/bt/android-37.0" "$BUILD_TOOLS"
    rm -rf "$TMP"
fi
if [[ ! -f "$SDK/platforms/android-37.1/android.jar" ]]; then
    TMP=$(mktemp -d)
    curl -L -o "$TMP/platform.zip"         "https://dl.google.com/android/repository/platform-37.1_r01.zip"
    mkdir -p "$SDK/platforms"
    unzip -q "$TMP/platform.zip" -d "$SDK/platforms"
    rm -rf "$TMP"
fi

step "Comprobando qemu-x86_64"
if ! command -v qemu-x86_64 >/dev/null; then
    pkg install -y qemu-user-x86-64 || fail "No se pudo instalar qemu-user-x86-64"
fi

step "Preparando rootfs x86_64 para aapt2"
mkdir -p "$QEMU_ROOT"
cd "$QEMU_ROOT"
if [[ ! -f "usr/lib/x86_64-linux-gnu/libc.so.6" ]]; then
    curl -sO "$DEBIAN_MIRROR/g/glibc/libc6_2.43-8_amd64.deb"
    curl -sO "$DEBIAN_MIRROR/g/gcc-14/libgcc-s1_14.2.0-19_amd64.deb"
    dpkg-deb -x libc6_2.43-8_amd64.deb .
    dpkg-deb -x libgcc-s1_14.2.0-19_amd64.deb .
    rm -f ./*.deb
fi
mkdir -p lib64 lib
ln -sf ../usr/lib64/ld-linux-x86-64.so.2 lib64/ld-linux-x86-64.so.2
ln -sf ../usr/lib/x86_64-linux-gnu/libc.so.6 lib/libc.so.6

step "Creando wrapper aapt2"
mkdir -p "$(dirname "$QEMU_WRAPPER")"
cat > "$QEMU_WRAPPER" <<EOF
#!/data/data/com.termux/files/usr/bin/bash
exec /data/data/com.termux/files/usr/bin/qemu-x86_64 \\
  -L "$QEMU_ROOT" \\
  "$BUILD_TOOLS/aapt2" "\$@"
EOF
chmod +x "$QEMU_WRAPPER"
"$QEMU_WRAPPER" version

step "Aceptando licencias y generando local.properties"
mkdir -p "$SDK/licenses"
printf '\n24333f8a63b6825ea9c5514f83c2829b004d1fee\n' \
    > "$SDK/licenses/android-sdk-license"
printf '\n84831b9409646a918e30573bab4c9c91346d8abd\n' \
    > "$SDK/licenses/android-sdk-preview-license"
printf 'sdk.dir=%s\n' "$SDK" > "$ROOT/local.properties"

cat <<EOF

Toolchain listo.
  Gradle:  $GRADLE_DIR/bin/gradle
  aapt2:   $QEMU_WRAPPER
  SDK:     $SDK

Compila con:
  ./build.sh
  ./build.sh -i -l
EOF
