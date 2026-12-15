#!/data/data/com.termux/files/usr/bin/bash
# Empaqueta el motor de WhatsApp (Baileys) como un único asset comprimido.
#
# El APK no puede permitirse casi 2 000 archivos sueltos en assets, así que el
# motor se guarda en app/src/main/assets/terminal/node.zip y se extrae al
# almacén privado en el primer arranque (ver TerminalEnvironment.kt).
#
# Requisitos (solo equipo de compilación, nunca en el dispositivo final):
#   · Node.js + npm en Termux.
#   · Un directorio con `node_modules` instalado desde tools/terminal/package.json.
#
# Uso:
#   ./tools/package-whatsapp-runtime.sh [directorio-con-node_modules]
#
# Por defecto usa ~/.opencode-v2/tmp/opencode/waproject, donde se probó Baileys
# 7.0.0 contra los servidores reales de WhatsApp.
set -euo pipefail
cd "$(dirname "$0")/.."

SRC="${1:-$HOME/.opencode-v2/tmp/opencode/waproject}"
OUT="app/src/main/assets/terminal/node.zip"
FUENTE="tools/terminal"

[ -f "$FUENTE/whatsapp.mjs" ] || { echo "Falta $FUENTE/whatsapp.mjs"; exit 1; }
[ -f "$FUENTE/package.json" ] || { echo "Falta $FUENTE/package.json"; exit 1; }
[ -d "$SRC/node_modules" ] || {
    echo "Falta $SRC/node_modules. Instálalo con:"
    echo "  mkdir -p $SRC && cp $FUENTE/package.json $SRC/"
    echo "  (cd $SRC && npm install)"
    exit 1
}

python3 - "$SRC" "$OUT" "$FUENTE" <<'PY'
import os
import sys
import zipfile

src, out, fuente = sys.argv[1], sys.argv[2], sys.argv[3]
total = 0

with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    # El código propio se toma del repositorio, no del directorio temporal.
    for nombre in ("whatsapp.mjs", "wa-auth.mjs", "sound-sticker.mjs", "textos.mjs", "mime.mjs", "package.json"):
        z.write(os.path.join(fuente, nombre), nombre)
        total += 1

    # La interfaz y la CLI comparten este catálogo (assets/terminal/paises.json).
    paises = os.path.join("app", "src", "main", "assets", "terminal", "paises.json")
    z.write(paises, "paises.json")
    total += 1

    for root, dirs, files in os.walk(os.path.join(src, "node_modules")):
        dirs[:] = [d for d in dirs if d != ".bin"]
        for archivo in files:
            ruta = os.path.join(root, archivo)
            if os.path.islink(ruta):
                continue
            destino = os.path.relpath(ruta, src)
            if destino.endswith(
                "baileys/lib/Utils/validate-connection.js"
            ):
                # Parche de identidad: de serie Baileys ignora
                # browser[2] al vincular (deviceProps.version fija
                # 10.15.7 y userAgent.osVersion 0.1). Con el parche
                # viaja la versión elegida en la identidad.
                texto = open(ruta, encoding="utf-8").read()
                texto = texto.replace(
                    "        osVersion: '0.1',",
                    "        osVersion: config.browser[2] || '0.1',",
                )
                texto = texto.replace(
                    "        version: {\n"
                    "            primary: 10,\n"
                    "            secondary: 15,\n"
                    "            tertiary: 7\n"
                    "        }",
                    "        version: (() => {\n"
                    "            const partes = String(config.browser[2] || '')"
                    ".split('.')\n"
                    "                .map(n => parseInt(n, 10));\n"
                    "            return partes.some(Number.isFinite)\n"
                    "                ? { primary: partes[0] || 0,"
                    " secondary: partes[1] || 0,"
                    " tertiary: partes[2] || 0 }\n"
                    "                : { primary: 10, secondary: 15,"
                    " tertiary: 7 };\n"
                    "        })()",
                )
                assert "config.browser[2]" in texto, "parche no aplicado"
                z.writestr(destino, texto)
            else:
                z.write(ruta, destino)
            total += 1

print(f"archivos: {total}")
PY

ls -lh "$OUT"
echo "Recuerda subir TerminalEnvironment.VERSION para forzar la reextracción."