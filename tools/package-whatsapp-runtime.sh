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
                "baileys/lib/Socket/socket.js"
            ):
                # Parche companion_hello: de serie Baileys manda
                # companion_platform_display = "browser[1] (browser[0])"
                # con sendNode() sin esperar respuesta, así que una
                # identidad personalizada («Chrome (Mi equipo)», una
                # aplicación inventada, «Android (…)») recibe
                # <iq type="error"><error code="400"> y el código
                # devuelto nace muerto. El servidor valida ese campo
                # con lista blanca estricta «Navegador (Sistema)» y el
                # companion_platform_id debe corresponder al navegador.
                # Con el parche: display/id canónicos aceptados desde
                # el primer intento (o los que pase la app en
                # companionPlatformDisplay/Id según el tipo elegido),
                # la tupla de registro intacta para Dispositivos
                # vinculados, y query() esperando la respuesta: solo
                # se devuelve el código si llegó <iq type="result">
                # (en este flujo XMPP no hay «200»; el rechazo es el
                # error 400 y la aprobación final pair-success/515).
                texto = open(ruta, encoding="utf-8").read()
                texto = texto.replace(
                    "    const { waWebSocketUrl, connectTimeoutMs, logger, "
                    "keepAliveIntervalMs, browser, auth: authState, "
                    "printQRInTerminal, defaultQueryTimeoutMs, "
                    "transactionOpts, qrTimeout, "
                    "makeSignalRepository } = config;",
                    "    const { waWebSocketUrl, connectTimeoutMs, logger, "
                    "keepAliveIntervalMs, browser, auth: authState, "
                    "printQRInTerminal, defaultQueryTimeoutMs, "
                    "transactionOpts, qrTimeout, makeSignalRepository, "
                    "companionPlatformDisplay, companionPlatformId } "
                    "= config;",
                )
                helper = (
                    "    const derivePairingPlatform = () => {\n"
                    "        if (companionPlatformDisplay && "
                    "companionPlatformId) {\n"
                    "            return { display: companionPlatformDisplay, "
                    "id: String(companionPlatformId) };\n"
                    "        }\n"
                    "        const browsers = { chrome: ['Chrome', '1'], "
                    "edge: ['Edge', '2'], firefox: ['Firefox', '3'], "
                    "opera: ['Opera', '5'], safari: ['Safari', '6'] };\n"
                    "        const systems = { 'mac os': 'Mac OS', "
                    "macos: 'macOS', windows: 'Windows', linux: 'Linux', "
                    "ubuntu: 'Ubuntu', debian: 'Debian', "
                    "fedora: 'Fedora', centos: 'CentOS', "
                    "gentoo: 'Gentoo', manjaro: 'Manjaro', "
                    "'chromium os': 'Chromium OS', android: 'Android', "
                    "ios: 'iOS' };\n"
                    "        const [app, id] = "
                    "browsers[String(browser[1] || '').trim()"
                    ".toLowerCase()] || browsers.chrome;\n"
                    "        const rawOs = String(browser[0] || '').trim();\n"
                    "        let os = systems[rawOs.toLowerCase()];\n"
                    "        if (!os) {\n"
                    "            const hint = rawOs.toLowerCase();\n"
                    "            if (hint.includes('mac') || "
                    "hint.includes('darwin')) os = 'Mac OS';\n"
                    "            else if (hint.includes('win')) "
                    "os = 'Windows';\n"
                    "            else if (hint.includes('android')) "
                    "os = 'Android';\n"
                    "            else if (hint.includes('ios') || "
                    "hint.includes('iphone') || hint.includes('ipad')) "
                    "os = 'iOS';\n"
                    "            else if (hint.includes('ubuntu')) "
                    "os = 'Ubuntu';\n"
                    "            else os = 'Linux';\n"
                    "        }\n"
                    "        return { display: `${app} (${os})`, id };\n"
                    "    };\n"
                )
                texto = texto.replace(
                    "    const requestPairingCode = async "
                    "(phoneNumber, customPairingCode) => {",
                    helper
                    + "    const requestPairingCode = async "
                    "(phoneNumber, customPairingCode) => {",
                )
                texto = texto.replace(
                    "        await sendNode({\n"
                    "            tag: 'iq',",
                    "        const pairingPlatform = "
                    "derivePairingPlatform();\n"
                    "        await query({\n"
                    "            tag: 'iq',",
                )
                texto = texto.replace(
                    "                            content: "
                    "getCompanionPlatformId(browser)",
                    "                            content: pairingPlatform.id",
                )
                texto = texto.replace(
                    "                            content: "
                    "`${browser[1]} (${browser[0]})`",
                    "                            content: "
                    "pairingPlatform.display",
                )
                texto = texto.replace(
                    "        });\n"
                    "        return authState.creds.pairingCode;",
                    "        }, defaultQueryTimeoutMs || 30000);\n"
                    "        return authState.creds.pairingCode;",
                )
                assert "derivePairingPlatform" in texto, \
                    "parche companion_hello no aplicado"
                assert "pairingPlatform.display" in texto, \
                    "display canónico no aplicado"
                assert "await query({" in texto, \
                    "query companion_hello no aplicada"
                z.writestr(destino, texto)
            elif destino.endswith(
                "baileys/lib/Utils/companion-reg-client-utils.js"
            ):
                # Parche QR: de serie Baileys solo distingue
                # navegadores/Electron/UWP y todo icono de
                # dispositivo (iPad, Wear OS, VR…) sale en el QR
                # como 9 (otro cliente web). El teléfono lee el
                # carácter de plataforma del QR con su tabla
                # propia; con el parche cada icono viaja con su
                # carácter real, igual que el platformType del
                # registro, para que icono y nombre se anuncien
                # coherentes en QR y en código.
                texto = open(ruta, encoding="utf-8").read()
                texto = texto.replace(
                    "export const getCompanionPlatformId = (browser) => {\n"
                    "    return getCompanionWebClientType(browser)"
                    ".toString();\n"
                    "};",
                    "const QR_PLATFORM_CHARS = {\n"
                    "    CHROME: '1', EDGE: '2', FIREFOX: '3', IE: '4',\n"
                    "    OPERA: '5', SAFARI: '6', DESKTOP: '7', UWP: '8',\n"
                    "    IPAD: 'a', IOS_PHONE: 'b', IOS_CATALYST: 'c',\n"
                    "    ANDROID_TABLET: 'd', ANDROID_PHONE: 'e',\n"
                    "    ANDROID: 'e', ANDROID_AMBIGUOUS: 'f',\n"
                    "    WEAR_OS: 'g', AR_DEVICE: 'i', VR: 'k',\n"
                    "    SMARTGLASSES: 'l'\n"
                    "};\n"
                    "export const getCompanionPlatformId = (browser) => {\n"
                    "    const tipo = String(browser[1] || '')"
                    ".trim().toUpperCase();\n"
                    "    return QR_PLATFORM_CHARS[tipo] ||\n"
                    "        getCompanionWebClientType(browser).toString();\n"
                    "};",
                )
                assert "QR_PLATFORM_CHARS" in texto, \
                    "parche QR no aplicado"
                z.writestr(destino, texto)
            elif destino.endswith(
                "baileys/lib/Utils/validate-connection.js"
            ):
                # Parche de identidad: de serie Baileys ignora
                # browser[2] al vincular (deviceProps.version fija
                # 10.15.7 y userAgent.osVersion 0.1), anuncia
                # userAgent.platform WEB y device «Desktop» sea cual
                # sea el icono, y webSubPlatform WEB_BROWSER salvo
                # sincronización completa. Así el registro era
                # incoherente (icono Reloj Wear OS con plataforma
                # WEB) y WhatsApp sustituía el nombre personalizado
                # por el genérico del tipo («Wear OS»).
                # Con el parche viajan TODAS las variables de
                # identidad que admite el protocolo, coherentes con
                # el icono elegido y con el nombre personalizado en
                # cada campo de texto disponible:
                # · deviceProps.os = etiqueta tal como se escribió
                # · deviceProps.platformType = icono elegido
                # · deviceProps.version = versión elegida (5 partes)
                # · userAgent.platform = plataforma real del icono
                #   (WEAROS, IPAD, MACOS, WINDOWS, VRDEVICE,
                #   ARDEVICE, AR_WRIST, SMART_GLASSES, CAPI…)
                # · userAgent.device/manufacturer/deviceModelType/
                #   deviceBoard = etiqueta personalizada
                # · userAgent.deviceType = PHONE/TABLET/DESKTOP/
                #   WEARABLE/VR según el icono
                # · userAgent.osVersion/osBuildNumber = versión
                # · webInfo.webSubPlatform/version en clientes web
                #   y de escritorio (DARWIN, WIN_STORE, WIN_HYBRID)
                # pushName NO se toca: es el nombre de perfil de la
                # cuenta, no del dispositivo. companion_hello sigue
                # canónico por su lista blanca (400 si se inventa).
                texto = open(ruta, encoding="utf-8").read()
                texto = texto.replace(
                    "const getUserAgent = (config) => {\n"
                    "    return {\n"
                    "        appVersion: {\n"
                    "            primary: config.version[0],\n"
                    "            secondary: config.version[1],\n"
                    "            tertiary: config.version[2]\n"
                    "        },\n"
                    "        platform: config.browser[1]"
                    ".toLocaleLowerCase().includes('android')\n"
                    "            ? proto.ClientPayload.UserAgent"
                    ".Platform.ANDROID\n"
                    "            : proto.ClientPayload.UserAgent"
                    ".Platform.WEB,\n"
                    "        releaseChannel: proto.ClientPayload"
                    ".UserAgent.ReleaseChannel.RELEASE,\n"
                    "        osVersion: '0.1',\n"
                    "        device: 'Desktop',\n"
                    "        osBuildNumber: '0.1',\n"
                    "        localeLanguageIso6391: 'en',\n"
                    "        mnc: '000',\n"
                    "        mcc: '000',\n"
                    "        localeCountryIso31661Alpha2: "
                    "config.countryCode\n"
                    "    };\n"
                    "};",
                    "const ICON_UA_PLATFORM = {\n"
                    "    CHROME: 'WEB', FIREFOX: 'WEB', IE: 'WEB',"
                    " OPERA: 'WEB',\n"
                    "    SAFARI: 'WEB', EDGE: 'WEB', DESKTOP: 'WEB',"
                    " UNKNOWN: 'WEB',\n"
                    "    OHANA: 'WEB', ALOHA: 'WEB', TCL_TV: 'ANDROID',\n"
                    "    IPAD: 'IPAD', ANDROID_TABLET: 'ANDROID',"
                    " ANDROID: 'ANDROID',\n"
                    "    ANDROID_PHONE: 'ANDROID',"
                    " ANDROID_AMBIGUOUS: 'ANDROID',\n"
                    "    CATALINA: 'MACOS', IOS_CATALYST: 'MACOS',"
                    " IOS_PHONE: 'IOS',\n"
                    "    WEAR_OS: 'WEAROS', AR_WRIST: 'AR_WRIST',"
                    " AR_DEVICE: 'ARDEVICE',\n"
                    "    UWP: 'WINDOWS', VR: 'VRDEVICE',"
                    " CLOUD_API: 'CAPI',\n"
                    "    SMARTGLASSES: 'SMART_GLASSES'\n"
                    "};\n"
                    "const ICON_DEVICE_TYPE = {\n"
                    "    ANDROID_PHONE: 'PHONE', ANDROID: 'PHONE',"
                    " IOS_PHONE: 'PHONE',\n"
                    "    ANDROID_AMBIGUOUS: 'PHONE', IPAD: 'TABLET',"
                    " ANDROID_TABLET: 'TABLET',\n"
                    "    WEAR_OS: 'WEARABLE', AR_WRIST: 'WEARABLE',"
                    " SMARTGLASSES: 'WEARABLE',\n"
                    "    VR: 'VR', AR_DEVICE: 'VR'\n"
                    "};\n"
                    "const iconType = (config) => String(config.browser[1]"
                    " || '')\n"
                    "    .trim().toUpperCase();\n"
                    "const getUserAgent = (config) => {\n"
                    "    const tipo = iconType(config);\n"
                    "    const etiqueta = String(config.browser[0] || '')"
                    ".trim();\n"
                    "    const P = proto.ClientPayload.UserAgent.Platform;\n"
                    "    const D = proto.ClientPayload.UserAgent"
                    ".DeviceType;\n"
                    "    return {\n"
                    "        appVersion: {\n"
                    "            primary: config.version[0],\n"
                    "            secondary: config.version[1],\n"
                    "            tertiary: config.version[2]\n"
                    "        },\n"
                    "        platform: P[ICON_UA_PLATFORM[tipo] || 'WEB']"
                    " ?? P.WEB,\n"
                    "        releaseChannel: proto.ClientPayload.UserAgent"
                    ".ReleaseChannel.RELEASE,\n"
                    "        osVersion: config.browser[2] || '',\n"
                    "        manufacturer: etiqueta,\n"
                    "        device: etiqueta || 'Desktop',\n"
                    "        osBuildNumber: config.browser[2] || '',\n"
                    "        localeLanguageIso6391: 'en',\n"
                    "        mnc: '000',\n"
                    "        mcc: '000',\n"
                    "        localeCountryIso31661Alpha2: "
                    "config.countryCode,\n"
                    "        deviceBoard: etiqueta,\n"
                    "        deviceType: D[ICON_DEVICE_TYPE[tipo] ||"
                    " 'DESKTOP'] ?? D.DESKTOP,\n"
                    "        deviceModelType: etiqueta\n"
                    "    };\n"
                    "};",
                )
                assert "ICON_UA_PLATFORM" in texto, \
                    "parche userAgent no aplicado"
                texto = texto.replace(
                    "const getWebInfo = (config) => {\n"
                    "    let webSubPlatform = proto.ClientPayload.WebInfo"
                    ".WebSubPlatform.WEB_BROWSER;\n"
                    "    if (config.syncFullHistory &&\n"
                    "        PLATFORM_MAP[config.browser[0]] &&\n"
                    "        config.browser[1] === 'Desktop') {\n"
                    "        webSubPlatform = "
                    "PLATFORM_MAP[config.browser[0]];\n"
                    "    }\n"
                    "    return { webSubPlatform };\n"
                    "};",
                    "const getWebInfo = (config) => {\n"
                    "    const W = proto.ClientPayload.WebInfo"
                    ".WebSubPlatform;\n"
                    "    const tipo = iconType(config);\n"
                    "    let webSubPlatform = W.WEB_BROWSER;\n"
                    "    if (tipo === 'CATALINA' ||"
                    " tipo === 'IOS_CATALYST') {\n"
                    "        webSubPlatform = W.DARWIN;\n"
                    "    } else if (tipo === 'UWP') {\n"
                    "        webSubPlatform = W.WIN_STORE;\n"
                    "    } else if (PLATFORM_MAP[config.browser[0]] &&\n"
                    "        config.browser[1] === 'Desktop') {\n"
                    "        webSubPlatform = "
                    "PLATFORM_MAP[config.browser[0]];\n"
                    "    }\n"
                    "    return { version: config.browser[2] || undefined,"
                    " webSubPlatform };\n"
                    "};",
                )
                assert "W.WIN_STORE" in texto, \
                    "parche webInfo no aplicado"
                # webInfo solo en clientes web/escritorio: un
                # compañero de dispositivo (reloj, iPad, VR…) no lo
                # manda, igual que Android ya no lo mandaba.
                texto = texto.replace(
                    "    if (!config.browser[1].toLocaleLowerCase()"
                    ".includes('android')) {\n"
                    "        payload.webInfo = getWebInfo(config);\n"
                    "    }",
                    "    const uaPlatform = ICON_UA_PLATFORM"
                    "[iconType(config)] || 'WEB';\n"
                    "    if (uaPlatform === 'WEB' || uaPlatform === 'MACOS'"
                    " ||\n"
                    "        uaPlatform === 'WINDOWS') {\n"
                    "        payload.webInfo = getWebInfo(config);\n"
                    "    }",
                )
                assert "uaPlatform === 'MACOS'" in texto, \
                    "parche webInfo condicional no aplicado"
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
                    " tertiary: partes[2] || 0,"
                    " quaternary: partes[3] || 0,"
                    " quinary: partes[4] || 0 }\n"
                    "                : undefined;\n"
                    "        })()",
                )
                # UNKNOWN (0) caía en CHROME por el `||` de serie:
                # el icono Desconocido se registraba como Chrome.
                # Con el parche viaja UNKNOWN de verdad.
                texto = texto.replace(
                    "    return (proto.DeviceProps.PlatformType"
                    "[platformType] ||\n"
                    "        proto.DeviceProps.PlatformType.CHROME);",
                    "    const tipo = proto.DeviceProps.PlatformType"
                    "[platformType];\n"
                    "    return tipo === undefined\n"
                    "        ? proto.DeviceProps.PlatformType.CHROME"
                    " : tipo;",
                )
                assert "tipo === undefined" in texto, \
                    "parche UNKNOWN no aplicado"
                assert "config.browser[2]" in texto, "parche no aplicado"
                z.writestr(destino, texto)
            else:
                z.write(ruta, destino)
            total += 1

print(f"archivos: {total}")
PY

ls -lh "$OUT"
echo "Recuerda subir TerminalEnvironment.VERSION para forzar la reextracción."