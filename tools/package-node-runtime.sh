#!/data/data/com.termux/files/usr/bin/bash
# Empaqueta Node.js ARM64 de Termux como librería ejecutable del APK.
#
# Requisitos (solo en el equipo de compilación, nunca en el dispositivo final):
#   · Termux con nodejs-lts, patchelf y python3 instalados.
#   · Android 16 no permite ejecutar binarios desde el directorio privado, así
#     que se renombran a lib*.so, se reescriben DT_SONAME/DT_NEEDED/RUNPATH y se
#     colocan en jniLibs, cuya ruta sí es ejecutable.
#
# Uso:  ./tools/package-node-runtime.sh
set -euo pipefail
cd "$(dirname "$0")/.."

PREFIX="${PREFIX:-/data/data/com.termux/files/usr}"
OUT="app/src/main/jniLibs/arm64-v8a"
mkdir -p "$OUT"

command -v patchelf >/dev/null || { echo "Falta patchelf"; exit 1; }
[ -x "$PREFIX/bin/node" ] || { echo "Falta nodejs-lts en Termux"; exit 1; }

python3 - "$PREFIX" "$OUT" <<'PY'
import os, re, shutil, subprocess, sys

prefix, out = sys.argv[1], sys.argv[2]
mapping = {
    "libz.so.1": "libztermux.so",
    "libcrypto.so.3": "libcryptotermux.so",
    "libssl.so.3": "libssltermux.so",
    "libicui18n.so.79": "libicui18n.so",
    "libicuuc.so.79": "libicuuc.so",
    "libicudata.so.79": "libicudata.so",
}

def needed(path):
    text = subprocess.run(["readelf", "-d", path], capture_output=True, text=True).stdout
    return re.findall(r"Shared library: \[(.+?)\]", text)

seen, stack, files = set(), [f"{prefix}/bin/node"], []
while stack:
    current = stack.pop()
    for name in needed(current):
        if name in seen:
            continue
        path = f"{prefix}/lib/{name}"
        if not os.path.exists(path):
            continue
        seen.add(name)
        files.append((name, path))
        stack.append(path)

final = {}
for name, path in files:
    target = mapping.get(name, name)
    shutil.copy2(path, os.path.join(out, target))
    final[name] = target
shutil.copy2(f"{prefix}/bin/node", os.path.join(out, "libnode.so"))

all_files = [final[n] for n, _ in files] + ["libnode.so"]
for name, _ in files:
    subprocess.run(["patchelf", "--set-soname", final[name], os.path.join(out, final[name])], check=True)
subprocess.run(["patchelf", "--set-soname", "libnode.so", os.path.join(out, "libnode.so")], check=True)

for target in all_files:
    path = os.path.join(out, target)
    for dep in needed(path):
        if dep in final:
            subprocess.run(["patchelf", "--replace-needed", dep, final[dep], path], check=True)
for target in all_files:
    subprocess.run(["patchelf", "--set-rpath", "$ORIGIN", os.path.join(out, target)], check=True)
print(f"Empaquetadas {len(all_files)} librerías")
PY

echo "--- verificación ---"
readelf -d "$OUT/libnode.so" | grep -E "RUNPATH|NEEDED" | head -20
total=$(du -ch "$OUT"/lib*.so | tail -1 | cut -f1)
echo "Tamaño total de librerías: $total"
"$OUT/libnode.so" -v
