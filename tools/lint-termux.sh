#!/data/data/com.termux/files/usr/bin/bash
# Lint en Termux (falla 137): el lint de AGP 9.5 escanea las
# plataformas del SDK y muere con For input string: "37.0" porque
# android-37.0 declara ApiLevel=37.0. Este guion crea una vista del
# SDK solo con android-37.1 (la plataforma de compileSdk), apunta
# local.properties a ella durante la ejecución y lo restaura al salir.
# Sin línea base: la deuda anterior quedó corregida y cualquier aviso
# nuevo se ve en el informe; un error hace fallar la tarea.
set -euo pipefail
ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
SDK="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
VISTA="$ROOT/build/lint-sdk"
mkdir -p "$VISTA/platforms"
for d in "$SDK"/*; do
    n=$(basename "$d")
    [ "$n" = platforms ] || ln -sfn "$d" "$VISTA/$n"
done
ln -sfn "$SDK/platforms/android-37.1" "$VISTA/platforms/android-37.1"
RESPALDO=""
if [ -f "$ROOT/local.properties" ]; then
    RESPALDO=$(mktemp)
    cp "$ROOT/local.properties" "$RESPALDO"
fi
restaurar() {
    if [ -n "$RESPALDO" ]; then
        cp "$RESPALDO" "$ROOT/local.properties"
        rm -f "$RESPALDO"
    else
        rm -f "$ROOT/local.properties"
    fi
}
trap restaurar EXIT
printf 'sdk.dir=%s\n' "$VISTA" > "$ROOT/local.properties"
cd "$ROOT"
# B4: LINT_TASK=lintRelease|updateLintBaseline para controlar también
# la variante publicada y regenerar la línea base con la misma vista.
TAREA="${LINT_TASK:-lintDebug}"
ANDROID_HOME="$VISTA" ANDROID_SDK_ROOT="$VISTA" ./gradlew ":app:$TAREA" "$@"
