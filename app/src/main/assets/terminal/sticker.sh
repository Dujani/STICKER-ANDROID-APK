#!/system/bin/sh
# ============================================================================
# sticker — CLI en español del Laboratorio de Stickers
# ----------------------------------------------------------------------------
# Se ejecuta SIEMPRE mediante el intérprete del sistema:
#     /system/bin/sh "$STICKER_HOME/bin/sticker.sh" <comando> [parámetros]
#
# Motivo: Android 16 no permite ejecutar (execve) archivos ubicados en el
# directorio privado de la app. Los binarios nativos (Node.js, FFmpeg,
# FFprobe) viven en lib/ del APK, que sí es ejecutable; los guiones se
# interpretan.
#
# Esta CLI traduce los comandos en español a las herramientas técnicas
# (FFprobe, FFmpeg, Node.js) sin renombrar sus opciones internas.
# ============================================================================

STICKER_HOME="${STICKER_HOME:-$(cd "$(dirname "$0")/.." 2>/dev/null && pwd)}"
NATIVELIB="${STICKER_NATIVELIB:-}"
TAREAS="$STICKER_HOME/tareas"
REGISTROS="$STICKER_HOME/registros"
mkdir -p "$TAREAS" "$REGISTROS" 2>/dev/null
LOG="$REGISTROS/actividad.log"
ERRLOG="$REGISTROS/ffmpeg.err"
ULTIMO="$STICKER_HOME/ultimo"

SALIDA_OK=0
SALIDA_USO=1
SALIDA_ARCHIVO=2
SALIDA_DEPENDENCIA=3
SALIDA_OPERACION=4
SALIDA_CANCELADA=5

registrar() {
    printf '%s  %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >> "$LOG" 2>/dev/null
}

error() {
    printf 'ERROR: %s\n' "$*" >&2
    registrar "ERROR $*"
}

aviso() {
    printf 'AVISO: %s\n' "$*"
    registrar "AVISO $*"
}

# ---------------------------------------------------------------------------
# Detección de dependencias técnicas (nunca se simula su presencia)
# ---------------------------------------------------------------------------

ruta_nodo() {
    if [ -n "$NATIVELIB" ] && [ -x "$NATIVELIB/libnode.so" ]; then
        printf '%s\n' "$NATIVELIB/libnode.so"
        return 0
    fi
    return 1
}

# Configura OpenSSL para el Node empaquetado (procede de Termux y su ruta
# compilada de openssl.cnf no existe en esta app).
preparar_tls() {
    if [ -f "$STICKER_HOME/tls/openssl.cnf" ]; then
        OPENSSL_CONF="${OPENSSL_CONF:-$STICKER_HOME/tls/openssl.cnf}"
        export OPENSSL_CONF
    fi
    if [ -f "$STICKER_HOME/tls/ca.pem" ]; then
        SSL_CERT_FILE="${SSL_CERT_FILE:-$STICKER_HOME/tls/ca.pem}"
        NODE_EXTRA_CA_CERTS="${NODE_EXTRA_CA_CERTS:-$STICKER_HOME/tls/ca.pem}"
        export SSL_CERT_FILE NODE_EXTRA_CA_CERTS
    fi
}

# Ejecuta el motor de WhatsApp (Baileys) con el Node.js empaquetado.
ejecutar_whatsapp() {
    NODO="$(ruta_nodo)" || {
        error "Node.js no está disponible."
        return $SALIDA_DEPENDENCIA
    }
    if [ ! -f "$STICKER_HOME/node/whatsapp.mjs" ]; then
        error "El motor de WhatsApp no está instalado."
        printf '       Reinstala la aplicación para restaurar sus archivos.\n' >&2
        return $SALIDA_DEPENDENCIA
    fi
    preparar_tls
    "$NODO" "$STICKER_HOME/node/whatsapp.mjs" "$@"
}

# Ejecuta el extractor de textos de packs y stickers.
ejecutar_textos() {
    NODO="$(ruta_nodo)" || {
        error "Node.js no está disponible."
        return $SALIDA_DEPENDENCIA
    }
    if [ ! -f "$STICKER_HOME/node/textos.mjs" ]; then
        error "El extractor de textos no está instalado."
        printf '       Reinstala la aplicación para restaurar sus archivos.\n' >&2
        return $SALIDA_DEPENDENCIA
    fi
    preparar_tls
    "$NODO" "$STICKER_HOME/node/textos.mjs" "$@"
}

ruta_ffprobe() {
    if [ -n "$NATIVELIB" ] && [ -x "$NATIVELIB/libffprobe.so" ]; then
        printf '%s\n' "$NATIVELIB/libffprobe.so"
        return 0
    fi
    if command -v ffprobe >/dev/null 2>&1; then
        command -v ffprobe
        return 0
    fi
    return 1
}

ruta_ffmpeg() {
    if [ -n "$NATIVELIB" ] && [ -x "$NATIVELIB/libffmpeg.so" ]; then
        printf '%s\n' "$NATIVELIB/libffmpeg.so"
        return 0
    fi
    if command -v ffmpeg >/dev/null 2>&1; then
        command -v ffmpeg
        return 0
    fi
    return 1
}

cargar_ffmpeg() {    FFM="$(ruta_ffmpeg)" || {
        error "FFmpeg no está disponible."
        printf '       Ejecuta «sticker diagnostico» para ver el estado real.\n' >&2
        return $SALIDA_DEPENDENCIA
    }
    FFP="$(ruta_ffprobe)" || {
        error "FFmpeg no está disponible."
        printf '       FFprobe, el analizador multimedia, no está empaquetado.\n' >&2
        return $SALIDA_DEPENDENCIA
    }
    return 0
}

exigir_archivo() {
    [ -n "$1" ] || {
        error "No se indicó ningún archivo."
        return $SALIDA_USO
    }
    [ -e "$1" ] || {
        error "No se encontró el archivo indicado."
        printf '       Ruta recibida: %s\n' "$1" >&2
        return $SALIDA_ARCHIVO
    }
    [ -f "$1" ] || {
        error "La ruta indicada no es un archivo."
        return $SALIDA_ARCHIVO
    }
    [ -r "$1" ] || {
        error "El archivo existe pero no se puede leer."
        return $SALIDA_ARCHIVO
    }
}

nombre_base() {
    B="${1##*/}"
    printf '%s\n' "${B%.*}"
}

# ---------------------------------------------------------------------------
# Ayuda
# ---------------------------------------------------------------------------

ayuda_general() {
    cat <<'FIN'
sticker — Laboratorio de Stickers · terminal integrada

USO
  sticker <comando> [subcomando] [parámetros]

ANÁLISIS
  sticker audio analizar <archivo>          Analiza pista de audio y contenedor.
  sticker audio analizar <archivo> --formato json
                                            Muestra el análisis como JSON.
  sticker video analizar <archivo>          Analiza pistas de vídeo y audio.

CONVERSIÓN
  sticker audio extraer <archivo> [--destino <directorio>]
                                            Extrae la pista de audio sin recodificar.
  sticker audio convertir <archivo> --formato opus [--calidad alta|media|baja]
                                            Convierte audio a Opus 48 kHz mono.
  sticker video convertir <archivo> --formato webp [--duracion <segundos>]
                                            Genera WebP animado 512×512 a 15 fps.

CREACIÓN
  sticker audio crear <archivo> --duracion <segundos>
  sticker audio crear --video <archivo> --audio <archivo> --duracion <segundos>
                                            Crea el par sound sticker: WebP + OGG/Opus.
  sticker audio lote --video <archivo> --audio-dir <carpeta> \
      --duracion <segundos> [--destino <dir>]
                                            Un audio distinto por sticker del
                                            pack. Genera sticker_01.webp/.ogg,
                                            sticker_02… y los deja listos para
                                            enviar-lote.
  sticker audio previsualizar               Resume el último resultado generado.
  sticker audio validar                     Valida el último sticker (límites reales).
  sticker audio informe-calidad             Informe técnico del último sticker.

ENVÍO
  sticker audio enviar --chat <contacto>
  sticker audio enviar --grupo <grupo>
                                            Requiere una sesión de WhatsApp
                                            vinculada (Baileys). Sin sesión no
                                            se envía nada.

CONTROL
  sticker audio estado                      Tareas del motor de audio.
  sticker audio registros [--lineas <n>]    Historial de actividad.
  sticker audio cancelar <id>               Cancela una tarea en ejecución.

WHATSAPP
  sticker whatsapp iniciar                  Vincula este dispositivo con QR.
  sticker whatsapp iniciar --codigo <tel>   Vincula con un código de 8 caracteres.
  sticker whatsapp estado                   Estado de la sesión vinculada.
  sticker whatsapp segundo-plano <acción>   activar|detener|estado|diag-
                                            nostico|reiniciar, con verificación
                                            real del servicio y del proceso.
  sticker whatsapp grupos                   Grupos disponibles.
  sticker whatsapp destinos [--json]        Chats y grupos con su JID real,
                                            sin pedir números. La app lo usa
                                            para su selector de destinatario.
  sticker whatsapp enviar --chat <número> --archivo <ruta> [--audio <ogg>]
  sticker whatsapp enviar --grupo <nombre> --archivo <ruta> [--audio <ogg>]
  sticker whatsapp enviar --jid <JID> --archivo <ruta> [--audio <ogg>]
                                            Con --audio y un .webp envía un
                                            sound sticker nativo (campo 134).
  sticker whatsapp enviar-audio --video <archivo> [--audio <archivo>] \
      --chat <número> [--duracion <s>]
  sticker whatsapp enviar-audio --webp <archivo> --ogg <archivo> \
      --chat <número> | --grupo <nombre> | --jid <JID>
                                            Genera con FFmpeg el WebP animado
                                            y el OGG/Opus, y los envía como UN
                                            solo sound sticker. No usa ZIP.
  sticker whatsapp enviar-lote --destino <dir> --chat <número>
  sticker whatsapp enviar-lote --destino <dir> --grupo <nombre>
  sticker whatsapp enviar-lote --destino <dir> --jid <JID>
                                            Envía cada par WebP + OGG del
                                            directorio como un sound sticker.
  sticker whatsapp cerrar                   Cierra solo esta sesión.

TEXTOS
  sticker texto extraer <archivo> [--formato texto|json] [--destino <archivo>]
                                            Extrae nombre, editor, emojis y
                                            textos accesibles del pack.
  sticker texto lote <carpeta> [--destino <archivo>]
                                            Extrae los textos de todos los
                                            packs y stickers de una carpeta.

ENTORNO
  sticker diagnostico                       Estado real de dependencias y rutas.
  sticker ayuda [audio|video|enviar|whatsapp|texto|diagnostico]

PARÁMETROS
  --duracion <s>     Duración objetivo en segundos (máximo 10).
  --video <archivo>  Vídeo de origen.
  --audio <archivo>  Audio de origen; al enviar, OGG/Opus del sound sticker.
  --audio-dir <dir>  Carpeta con un audio por sticker para «audio lote».
  --webp <archivo>   WebP animado ya generado.
  --ogg <archivo>    Audio Ogg/Opus ya generado.
  --formato <f>      Formato de salida (opus, webp).
  --calidad <perfil> Perfil de calidad (alta, media, baja).
  --resolucion <WxH> Resolución de salida (por defecto 512x512).
  --destino <dir>    Directorio de salida.
  --chat <número>    Destinatario individual: número internacional con
                     prefijo de país (ej. 5215512345678) o local con
                     --pais <ISO>. «--chat yo» usa tu propio número.
  --grupo <nombre>   Grupo de WhatsApp.
  --sobrescribir     Autoriza sustituir un archivo existente.
  --forzar           Ejecuta una operación excepcional tras validar riesgos.

CÓDIGOS DE SALIDA
  0  Correcto              2  Archivo ausente o ilegible
  1  Uso incorrecto        3  Dependencia no disponible
  4  Operación fallida     5  Operación cancelada

COMPATIBILIDAD
  Los nombres y opciones de FFmpeg, FFprobe y Node.js no se traducen: solo se
  traduce la interfaz de usuario. El sound sticker se envía con el campo 134
  de WhatsApp (audioStickerMessage) mediante Baileys. La app genera el WebP
  animado y el OGG/Opus con su FFmpeg interno; no se usa ningún ZIP.
  La recepción/reproducción en otro dispositivo debe comprobarse aparte: la
  CLI no declara compatible lo que no ha verificado.

EJEMPLOS
  sticker audio analizar /sdcard/Download/video.mp4
  sticker video convertir /sdcard/Download/video.mp4 --formato webp --duracion 5
  sticker audio crear --video /sdcard/Download/video.mp4 --duracion 8
  sticker whatsapp enviar-audio --video /sdcard/Download/video.mp4 \
      --chat 5215512345678 --duracion 8
FIN
}

ayuda_audio() {
    cat <<'FIN'
sticker audio — operaciones de audio

  sticker audio analizar <archivo> [--formato json]
      Motor: FFprobe. Informa duración, códec, frecuencia, canales y pistas.

  sticker audio extraer <archivo> [--destino <dir>]
      Motor: FFmpeg (-vn -c:a copy). Conserva la pista original sin recodificar
      y elige el contenedor según el códec (m4a, mp3, opus, ogg, flac, wav).

  sticker audio convertir <archivo> --formato opus [--calidad alta|media|baja]
      Motor: FFmpeg (libopus, 48 kHz mono). Perfil alta = 128 kbps,
      media = 96 kbps, baja = 64 kbps.

  sticker audio crear <archivo> --duracion <s>
  sticker audio crear --video <v> --audio <a> --duracion <s>
      Genera el par sound sticker:
        · <nombre>.webp  animación 512×512 a 15 fps (≤500 KB, ≤10 s)
        · <nombre>.ogg   Opus 48 kHz mono
      El audio se alinea con la animación real: se rellena con silencio si es
      más corto y se recorta si es más largo. La duración máxima admitida por
      WhatsApp es 10 s.

  sticker audio lote --video <v> [--audio-dir <carpeta>] --duracion <s>
      [--cantidad <n>]
      Asocia un audio distinto a cada sticker del pack. Divide el vídeo en
      segmentos de <s> segundos y usa, por orden alfabético, los audios de la
      carpeta (mp3, m4a, aac, wav, flac, ogg, opus). Genera:
        sticker_01.webp + sticker_01.ogg
        sticker_02.webp + sticker_02.ogg …
      Si hay menos audios que segmentos, los restantes usan el audio del vídeo.
      --cantidad limita los pares al número exacto de stickers del pack.
      Después se envían todos con:
        sticker whatsapp enviar-lote --destino <carpeta> --chat <número>
        sticker whatsapp enviar-lote --destino <carpeta> --jid <JID>

  sticker audio previsualizar
  sticker audio validar
  sticker audio informe-calidad
      Trabajan sobre el último resultado generado.

  sticker audio estado
  sticker audio registros [--lineas <n>]
  sticker audio cancelar <id>
  sticker audio enviar --chat <contacto> | --grupo <grupo>
      Requiere sesión de WhatsApp vinculada. Sin sesión: no se envía nada.

  --sobrescribir  Sustituye el destino si ya existe (si no, se aborta).
  --forzar        Permite continuar tras una advertencia de compatibilidad.
FIN
}

ayuda_video() {
    cat <<'FIN'
sticker video — operaciones de vídeo

  sticker video analizar <archivo> [--formato json]
      Motor: FFprobe. Informa resolución, códec, duración y pista de audio.

  sticker video convertir <archivo> --formato webp [--duracion <s>]
                           [--resolucion 512x512] [--calidad alta|media|baja]
      Motor: FFmpeg. Genera WebP animado para WhatsApp (512×512, 15 fps,
      calidad adaptativa) respetando el límite de 500 KB y 10 s.

  --sobrescribir  Sustituye el destino si ya existe.
  --forzar        Permite continuar tras una advertencia de compatibilidad.
FIN
}

ayuda_enviar() {
    cat <<'FIN'
sticker audio enviar — envío a WhatsApp

  sticker audio enviar --chat <número>
  sticker audio enviar --grupo <grupo>

REQUISITOS
  Una sesión de WhatsApp vinculada mediante el motor Baileys (QR).
  Sin sesión activa la CLI devuelve un error y no envía nada.

  Si el último resultado es un WebP con su OGG/Opus al lado, se envía como
  sound sticker nativo (campo 134): un solo mensaje con movimiento y audio.
  Si solo hay WebP, se envía como sticker normal.

  --chat <número>  Número internacional con prefijo de país, solo dígitos.
                   Ejemplo: 5215512345678 (52 = país, 155… = número).
                   «--chat yo» usa tu propio número vinculado.
FIN
}

ayuda_diagnostico() {
    cat <<'FIN'
sticker diagnostico — estado real del entorno

Muestra, sin valores simulados:
  · dispositivo, Android, API y arquitectura;
  · rutas privadas de la aplicación;
  · versión real de Node.js (ejecutándolo);
  · versión y licencia de FFmpeg/FFprobe (ejecutándolos);
  · estado de la sesión de WhatsApp;
  · tareas registradas en el motor de audio.
FIN
}

ayuda_whatsapp() {
    cat <<'FIN'
sticker whatsapp — sesión de WhatsApp (Baileys)

  sticker whatsapp iniciar
      Vincula ESTE dispositivo como secundario mostrando un código QR.
      La sesión principal del teléfono no se cierra.

  sticker whatsapp iniciar --codigo <telefono> [--pais <ISO|código>]
      Vincula con un código de 8 caracteres (útil si no puedes escanear tu
      propia pantalla). El número debe ser el de la CUENTA PRINCIPAL de
      WhatsApp. Acepta cualquier país:
        · Número completo: --codigo +5212821325108 (o 0052…, con espacios).
        · Número local + país: --codigo 2821325108 --pais MX.
      --pais acepta el ISO (MX), el código (52) o el nombre (México). Se
      quita el 0 de troncal y se aplican las reglas móviles de México
      (52 1…) y Argentina (54 9…). Consulta todos con: whatsapp paises.
      En el teléfono: WhatsApp → Dispositivos vinculados → Vincular un
      dispositivo → «Vincular con número de teléfono».
      Si el código caduca, la CLI solicita otro automáticamente a los 90 s.
      No cierres la terminal mientras introducen el código: al cerrarla se
      cancela la vinculación y el código deja de ser válido.

  sticker whatsapp validar --codigo <telefono> [--pais <ISO|código>]
      Comprueba el número y muestra el E.164 exacto que se usará, sin
      conectarse a WhatsApp.

  sticker whatsapp paises [--buscar <texto>]
      Lista los 250 países y territorios con su prefijo internacional.

  sticker whatsapp perfil
      Muestra el nombre que aparecerá en WhatsApp → Dispositivos vinculados.
      Se aplica al vincular de nuevo; WhatsApp no permite renombrar un
      dispositivo ya vinculado.

  sticker whatsapp perfil --nombre <nombre> [--sistema <sistema>]
      Guarda un perfil personalizado para la próxima vinculación.
      Presets: WhatsApp Web, Android, Linux, Chrome, Ubuntu.
      Ejemplo: sticker whatsapp perfil --nombre "Mi equipo"
      El panel WHATSAPP → PERFIL ofrece los mismos presets.

  sticker whatsapp limpiar
      Limpia la pantalla y los restos de vinculaciones fallidas, canceladas o
      interrumpidas: códigos pendientes, candados obsoletos, credenciales
      incompletas, pausas sin dueño, PIDs huérfanos y extracciones temporales.
      Nunca borra una sesión confirmada ni interrumpe una operación en curso.

  sticker whatsapp estado
      Indica si hay sesión vinculada, qué dispositivo está conectado y si el
      segundo plano está ACTIVO o DETENIDO.
      El segundo plano se activa en el panel WHATSAPP: mantiene una
      notificación fija y la sesión conectada aunque cierres la app. Android
      lo detiene si fuerzas la detención desde Ajustes.

  sticker whatsapp segundo-plano activar|detener|estado|diagnostico|reiniciar
      Controla el segundo plano desde la terminal con operaciones reales.
      «activar» confirma servicio, proceso y conexión antes de decir ACTIVADO;
      «detener» retira la notificación y termina el proceso; «diagnostico»
      muestra permisos, servicio, PID y archivos. El estado se lee del archivo
      que escribe la propia aplicación, nunca se simula.

  sticker whatsapp grupos
      Lista los grupos en los que participas (para --grupo).

  sticker whatsapp destinos [--json] [--resultado <archivo>]
      Lista tu propio chat y los grupos con su JID real, sin pedir números.
      Es la fuente del selector de destinatario de la app.

  sticker whatsapp enviar --chat <número|JID> --archivo <ruta> [--audio <ogg>]
  sticker whatsapp enviar --grupo <nombre> --archivo <ruta> [--audio <ogg>]
  sticker whatsapp enviar --jid <JID> --archivo <ruta> [--audio <ogg>]
      Envía UN archivo por operación, como exige WhatsApp:
        · .webp  → sticker
        · .webp + --audio .ogg → sound sticker nativo (campo 134)
        · .ogg/.opus → nota de voz (no es un sound sticker nativo)
        · .png/.jpg/.jpeg → imagen
        · .mp4 → vídeo
        · otro → documento

  sticker whatsapp enviar-audio --video <archivo> [--audio <audio>] \
      --chat <número> [--duracion <s>] [--calidad alta|media|baja]
  sticker whatsapp enviar-audio --webp <archivo> --ogg <archivo> \
      --chat <número> | --grupo <nombre> | --jid <JID>
      Genera el WebP animado 512×512 y el OGG/Opus con el FFmpeg interno y
      los envía como UN solo sound sticker (movimiento + audio integrado).
      No crea ni envía ningún ZIP. El audio se alinea a la animación.

  sticker whatsapp enviar-lote --destino <dir> --chat <número>
  sticker whatsapp enviar-lote --destino <dir> --grupo <nombre>
  sticker whatsapp enviar-lote --destino <dir> --jid <JID>
      Envía cada par sticker_NN.webp + sticker_NN.ogg del directorio como un
      sound sticker independiente, en orden. WhatsApp no permite varios
      stickers con audio en un solo mensaje; se envían uno a uno.

  --jid <JID>      Identificador real de WhatsApp (contacto o grupo) tal y
                   como lo devuelve «destinos». Evita pedir números.

  --chat <número>  Número internacional con prefijo de país.
                   Ejemplo: 5215512345678 (52 = país, 155… = número).
                   También acepta +, espacios, guiones y paréntesis. Si usas
                   un número local, añade --pais <ISO> (ej. --pais MX).
                   La CLI lo normaliza, comprueba el país y pregunta a
                   WhatsApp si la cuenta existe antes de enviar.
                   «--chat yo» envía a tu propio chat.

  sticker whatsapp cerrar
      Cierra y elimina SOLO la sesión de este dispositivo.

SEGURIDAD
  Las credenciales se guardan en el almacén privado de la app. No se copian
  credenciales de otra aplicación ni de Termux. La vinculación es la misma
  que la de WhatsApp Web: un dispositivo secundario revocable.
  WhatsApp no autoriza clientes no oficiales. Este proyecto no puede
  garantizar que una cuenta no sea limitada: usa un número secundario, no
  envíes mensajes masivos ni a desconocidos y respeta el ritmo de envío.
  La app aplica un intervalo mínimo entre envíos y un límite diario.

SOUND STICKERS
  El campo 134 (audioStickerMessage) no está en Baileys 7.0.0; la app lo
  añade en tiempo de ejecución sin modificar node_modules. El mensaje lleva
  el WebP animado y el OGG/Opus dentro del mismo mensaje. La recepción y
  reproducción en otro dispositivo debe verificarse aparte: esta CLI no
  declara compatible lo que no ha comprobado.
FIN
}

ayuda_texto() {
    cat <<'FIN'
sticker texto — extracción de textos de packs y stickers

  sticker texto extraer <archivo> [--formato texto|json] [--destino <archivo>]
      Lee el pack .zip, el sticker .webp o el pack .stk y muestra los textos
      que contiene de verdad:
        · nombre del pack, editor, identificador y enlaces de tienda;
        · emojis y texto accesible de cada sticker (contents.json);
        · tipo, dimensiones, fotogramas y duración del WebP;
        · sha256 del audio si el sticker lo declara en su EXIF.
      Con --destino guarda el informe en un archivo. No modifica el original.

  sticker texto lote <carpeta> [--formato texto|json] [--destino <archivo>]
      Extrae los textos de todos los .zip, .stk y .webp de una carpeta.

  Formatos:
    .zip  Pack de WhatsApp (contents.json + WebP).
    .webp Sticker suelto (EXIF del pack y del audio).
    .stk  Protobuf sin esquema público: se muestran solo las cadenas
          legibles, sin asignarlas a campos inventados.
FIN
}

# ---------------------------------------------------------------------------
# Diagnóstico
# ---------------------------------------------------------------------------

diagnostico() {
    printf 'DIAGNÓSTICO DEL ENTORNO\n'
    printf '───────────────────────\n'
    printf 'Fecha:            %s\n' "$(date '+%Y-%m-%d %H:%M:%S')"
    printf 'Dispositivo:      %s\n' "$(getprop ro.product.model 2>/dev/null)"
    printf 'Android:          %s (API %s)\n' \
        "$(getprop ro.build.version.release 2>/dev/null)" \
        "$(getprop ro.build.version.sdk 2>/dev/null)"
    printf 'Arquitectura:     %s\n' "$(uname -m 2>/dev/null)"
    printf 'Directorio:       %s\n' "$STICKER_HOME"
    printf 'Espacio privado:  %s\n' "$(df -h "$STICKER_HOME" 2>/dev/null | tail -n 1 | awk '{print $4" libres"}')"

    printf '\nMOTORES\n'
    NODO="$(ruta_nodo)"
    if [ -n "$NODO" ]; then
        printf 'Node.js:          %s (%s)\n' "$("$NODO" -v 2>&1)" "$NODO"
    else
        printf 'Node.js:          NO DISPONIBLE\n'
    fi
    if cargar_ffmpeg >/dev/null 2>&1; then
        printf 'FFmpeg:           %s\n' "$("$FFM" -version 2>/dev/null | head -n 1)"
        LICENCIA="$("$FFM" -L 2>/dev/null | tr '\n' ' ' | grep -oE 'GNU (Lesser )?General Public License' | head -n 1)"
        case "$LICENCIA" in
            *Lesser*) LICENCIA="LGPL" ;;
            *General*) LICENCIA="GPL" ;;
            '') LICENCIA="no declarada" ;;
        esac
        printf 'Licencia FFmpeg:  %s\n' "$LICENCIA"
        printf 'FFprobe:          %s\n' "$FFP"
    else
        printf 'FFmpeg:           NO DISPONIBLE\n'
        printf 'FFprobe:          NO DISPONIBLE\n'
    fi
    if [ -f "$STICKER_HOME/whatsapp/auth/creds.json" ]; then
        printf 'Baileys:          SESIÓN VINCULADA\n'
    else
        printf 'Baileys:          SIN VINCULAR\n'
    fi

    printf '\nTAREAS\n'
    ACTIVAS=0
    for d in "$TAREAS"/*; do
        [ -d "$d" ] || continue
        PID="$(cat "$d/pid" 2>/dev/null)"
        if [ -n "$PID" ] && kill -0 "$PID" 2>/dev/null; then
            printf '  %s  activa  pid=%s\n' "$(basename "$d")" "$PID"
            ACTIVAS=$((ACTIVAS + 1))
        fi
    done
    [ "$ACTIVAS" -eq 0 ] && printf '  Sin tareas activas.\n'

    printf '\nREGISTRO\n'
    printf '  %s\n' "$LOG"
    printf '  %s líneas\n' "$(wc -l < "$LOG" 2>/dev/null || echo 0)"
    registrar "diagnostico"
    return $SALIDA_OK
}

# ---------------------------------------------------------------------------
# Sondeo con FFprobe
# ---------------------------------------------------------------------------

sondeo() {
    "$FFP" -v error "$@" 2>/dev/null | head -n 1
}

dato_formato() {
    sondeo -show_entries "format=$1" -of default=nw=1:nk=1 "$2"
}

dato_stream() {
    sondeo -select_streams "$1" -show_entries "stream=$2" -of default=nw=1:nk=1 "$3"
}

tiene_audio() {
    V="$(sondeo -select_streams a:0 -show_entries stream=codec_type -of default=nw=1:nk=1 "$1")"
    [ "$V" = "audio" ]
}

tiene_video() {
    V="$(sondeo -select_streams v:0 -show_entries stream=codec_type -of default=nw=1:nk=1 "$1")"
    [ "$V" = "video" ]
}

duracion_seg() {
    sondeo -show_entries format=duration -of default=nw=1:nk=1 "$1"
}

# Duración exacta de un WebP animado a partir de sus fotogramas reales.
# Devuelve segundos con tres decimales; falla si no puede contarlos.
duracion_webp_seg() {
    FPS="$(dato_stream v:0 avg_frame_rate "$1")"
    N="$(sondeo -count_frames -select_streams v:0 \
        -show_entries stream=nb_read_frames -of default=nw=1:nk=1 "$1")"
    case "$N" in
        ''|N/A|*[!0-9]*) return 1 ;;
    esac
    case "$FPS" in
        ''|N/A) return 1 ;;
    esac
    awk -v n="$N" -v f="$FPS" 'BEGIN {
        split(f, a, "/")
        if (a[1] + 0 <= 0) exit 1
        printf "%.3f", n * a[2] / a[1]
    }'
}

# El contenedor WebP animado no declara duración: se calcula contando
# fotogramas reales con el decodificador, nunca se inventa el valor.
duracion_mostrar() {
    F="$1"
    D="$(duracion_seg "$F")"
    case "$D" in
        ''|N/A) ;;
        *) printf '%s s' "$D"; return ;;
    esac
    FPS="$(dato_stream v:0 avg_frame_rate "$F")"
    N="$(sondeo -count_frames -select_streams v:0 -show_entries stream=nb_read_frames -of default=nw=1:nk=1 "$F")"
    case "$N" in
        ''|N/A) printf 'no informada'; return ;;
    esac
    case "$FPS" in
        ''|N/A) printf '%s fotogramas' "$N"; return ;;
    esac
    awk -v n="$N" -v f="$FPS" 'BEGIN {
        split(f, a, "/")
        if (a[2] + 0 > 0) printf "%.2f s (%d fotogramas a %s fps)", n * a[2] / a[1], n, f
        else printf "%d fotogramas", n
    }'
}

# ---------------------------------------------------------------------------
# Análisis multimedia real (FFprobe)
# ---------------------------------------------------------------------------

analizar() {
    TIPO="$1"
    ARCHIVO="$2"
    FORMATO="$3"
    exigir_archivo "$ARCHIVO" || return $?
    cargar_ffmpeg || return $?

    printf 'Analizando archivo multimedia...\n'
    if [ "$FORMATO" = "json" ]; then
        "$FFP" -v error -show_format -show_streams -of json "$ARCHIVO"
        EST=$?
        [ $EST -ne 0 ] && { error "El archivo no se pudo analizar."; return $SALIDA_OPERACION; }
        registrar "analizar json $ARCHIVO"
        return $SALIDA_OK
    fi

    CONTENEDOR="$(dato_formato format_name "$ARCHIVO")"
    DURACION="$(duracion_seg "$ARCHIVO")"
    if [ -z "$CONTENEDOR" ] && [ -z "$DURACION" ]; then
        error "El archivo no se pudo analizar."
        printf '       Detalle: %s\n' "$("$FFP" -v error -show_format "$ARCHIVO" 2>&1 | tail -n 2)" >&2
        return $SALIDA_OPERACION
    fi

    printf 'Análisis multimedia completado.\n'
    printf 'Contenedor: %s\n' "$CONTENEDOR"
    if [ -n "$DURACION" ] && [ "$DURACION" != "N/A" ]; then
        printf 'Duración: %.2f s (%s)\n' "$DURACION" "$(printf '%02d:%02d' "$((${DURACION%.*}/60))" "$((${DURACION%.*}%60))")"
    fi

    if tiene_video "$ARCHIVO"; then
        printf '\nPISTA DE VÍDEO\n'
        printf 'Códec: %s\n' "$(dato_stream v:0 codec_name "$ARCHIVO")"
        printf 'Resolución: %s × %s px\n' \
            "$(dato_stream v:0 width "$ARCHIVO")" "$(dato_stream v:0 height "$ARCHIVO")"
        printf 'Fotogramas por segundo: %s\n' "$(dato_stream v:0 r_frame_rate "$ARCHIVO")"
        printf 'Píxeles: %s (%s)\n' \
            "$(dato_stream v:0 pix_fmt "$ARCHIVO")" "$(dato_stream v:0 bit_rate "$ARCHIVO") bps"
    fi

    if tiene_audio "$ARCHIVO"; then
        printf '\nPISTA DE AUDIO\n'
        printf 'Códec: %s\n' "$(dato_stream a:0 codec_name "$ARCHIVO")"
        printf 'Frecuencia de muestreo: %s Hz\n' "$(dato_stream a:0 sample_rate "$ARCHIVO")"
        CANALES="$(dato_stream a:0 channels "$ARCHIVO")"
        case "$CANALES" in
            1) DESCRIPCION="1 (mono)" ;;
            2) DESCRIPCION="2 (estéreo)" ;;
            *) DESCRIPCION="$CANALES" ;;
        esac
        printf 'Canales: %s\n' "$DESCRIPCION"
        printf 'Bitrate: %s bps\n' "$(dato_stream a:0 bit_rate "$ARCHIVO")"
    else
        printf '\nSin pista de audio.\n'
    fi

    if [ "$TIPO" = "video" ]; then
        printf '\nCompatibilidad WhatsApp: se valida al convertir a WebP animado.\n'
    fi
    registrar "analizar $TIPO $ARCHIVO"
    return $SALIDA_OK
}

# ---------------------------------------------------------------------------
# Ejecución de FFmpeg como tarea cancelable
# ---------------------------------------------------------------------------

nueva_tarea() {
    DESCRIPCION="$1"
    ID="t$(date +%s)$$"
    DIR="$TAREAS/$ID"
    mkdir -p "$DIR"
    printf '%s\n' "$DESCRIPCION" > "$DIR/comando"
    printf '%s\n' "en curso" > "$DIR/estado"
    printf '%s\n' "$(date '+%Y-%m-%d %H:%M:%S')" > "$DIR/inicio"
    printf '%s\n' "$ID"
}

ejecutar_tarea() {
    DIR="$TAREAS/$1"
    shift
    "$FFM" -hide_banner -nostdin -y "$@" 2>"$ERRLOG" &
    PID=$!
    printf '%s\n' "$PID" > "$DIR/pid"
    wait "$PID"
    EST=$?
    ESTADO="$(cat "$DIR/estado" 2>/dev/null)"
    if [ "$ESTADO" = "cancelada" ]; then
        printf 'cancelada\n' > "$DIR/estado"
        printf 'Operación cancelada.\n'
        registrar "tarea cancelada $(basename "$DIR")"
        return $SALIDA_CANCELADA
    fi
    if [ $EST -ne 0 ]; then
        printf 'terminada\n' > "$DIR/estado"
        error "FFmpeg no pudo completar la operación (código $EST)."
        printf '       Últimas líneas técnicas:\n' >&2
        tail -n 4 "$ERRLOG" 2>/dev/null | sed 's/^/       /' >&2
        registrar "ffmpeg fallo $EST en $(basename "$DIR")"
        return $SALIDA_OPERACION
    fi
    printf 'completada\n' > "$DIR/estado"
    return $SALIDA_OK
}

comprobar_destino() {
    DESTINO="$1"
    SOBRESCRIBIR="$2"
    if [ -e "$DESTINO" ] && [ "$SOBRESCRIBIR" != "1" ]; then
        error "El archivo de destino ya existe."
        printf '       %s\n' "$DESTINO" >&2
        printf '       Usa --sobrescribir para sustituirlo.\n' >&2
        return $SALIDA_OPERACION
    fi
    return 0
}

recordar_ultimo() {
    printf '%s\n' "$1" > "$ULTIMO" 2>/dev/null
}

# ---------------------------------------------------------------------------
# Extracción de audio (sin recodificar)
# ---------------------------------------------------------------------------

audio_extraer() {
    ARCHIVO="$1"
    DESTINO_DIR="$2"
    SOBRESCRIBIR="$3"
    cargar_ffmpeg || return $?
    exigir_archivo "$ARCHIVO" || return $?
    if ! tiene_audio "$ARCHIVO"; then
        error "El archivo no contiene pista de audio."
        return $SALIDA_OPERACION
    fi

    CODEC="$(dato_stream a:0 codec_name "$ARCHIVO")"
    case "$CODEC" in
        aac) EXT="m4a" ;;
        mp3) EXT="mp3" ;;
        opus) EXT="opus" ;;
        vorbis) EXT="ogg" ;;
        flac) EXT="flac" ;;
        pcm_*) EXT="wav" ;;
        *) EXT="mka" ;;
    esac

    [ -n "$DESTINO_DIR" ] || DESTINO_DIR="$(dirname "$ARCHIVO")"
    mkdir -p "$DESTINO_DIR" 2>/dev/null
    SALIDA="$DESTINO_DIR/$(nombre_base "$ARCHIVO").audio.$EXT"
    comprobar_destino "$SALIDA" "$SOBRESCRIBIR" || return $?

    printf 'Extrayendo pista de audio...\n'
    DIR="$(nueva_tarea "extraer audio de $ARCHIVO")"
    ejecutar_tarea "$DIR" -i "$ARCHIVO" -vn -c:a copy "$SALIDA" || return $?

    if [ ! -s "$SALIDA" ]; then
        error "La extracción no generó un archivo válido."
        return $SALIDA_OPERACION
    fi
    printf 'Audio extraído: %s\n' "$SALIDA"
    printf 'Códec conservado: %s · %.1f KB\n' "$CODEC" "$(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$SALIDA")/1024}")"
    recordar_ultimo "$SALIDA"
    registrar "extraer audio $ARCHIVO -> $SALIDA"
    return $SALIDA_OK
}

# ---------------------------------------------------------------------------
# Conversión de audio a Opus
# ---------------------------------------------------------------------------

audio_convertir() {
    ARCHIVO="$1"
    FORMATO="$2"
    CALIDAD="$3"
    DESTINO_DIR="$4"
    SOBRESCRIBIR="$5"
    cargar_ffmpeg || return $?
    exigir_archivo "$ARCHIVO" || return $?

    [ "$FORMATO" = "opus" ] || {
        error "El formato de audio no es compatible: $FORMATO"
        return $SALIDA_USO
    }
    case "$CALIDAD" in
        alta) BITRATE="128k" ;;
        ''|media) BITRATE="96k" ;;
        baja) BITRATE="64k" ;;
        *) error "Perfil de calidad no válido: $CALIDAD"; return $SALIDA_USO ;;
    esac

    [ -n "$DESTINO_DIR" ] || DESTINO_DIR="$(dirname "$ARCHIVO")"
    mkdir -p "$DESTINO_DIR" 2>/dev/null
    SALIDA="$DESTINO_DIR/$(nombre_base "$ARCHIVO").opus"
    comprobar_destino "$SALIDA" "$SOBRESCRIBIR" || return $?

    printf 'Convirtiendo audio a Opus (%s, 48 kHz mono)...\n' "$BITRATE"
    DIR="$(nueva_tarea "convertir a opus $ARCHIVO")"
    ejecutar_tarea "$DIR" -i "$ARCHIVO" -vn -c:a libopus -b:a "$BITRATE" -ar 48000 -ac 1 -f opus "$SALIDA" || return $?

    if [ ! -s "$SALIDA" ]; then
        error "La conversión no generó un archivo válido."
        return $SALIDA_OPERACION
    fi
    printf 'Audio convertido: %s\n' "$SALIDA"
    printf 'Formato: Opus · %s Hz · 1 canal · %.1f KB\n' \
        "$(dato_stream a:0 sample_rate "$SALIDA")" \
        "$(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$SALIDA")/1024}")"
    recordar_ultimo "$SALIDA"
    registrar "convertir opus $ARCHIVO -> $SALIDA"
    return $SALIDA_OK
}

# ---------------------------------------------------------------------------
# WebP animado (512×512, 15 fps, límite real de WhatsApp)
# ---------------------------------------------------------------------------

MAX_WEBP_BYTES=512000

generar_webp() {
    ENTRADA="$1"
    SALIDA="$2"
    DURACION="$3"
    TAMANO="$4"
    CALIDAD="$5"
    SOBRESCRIBIR="$6"
    INICIO="$7"

    comprobar_destino "$SALIDA" "$SOBRESCRIBIR" || return $?

    case "$CALIDAD" in
        alta) CALIDADES="82 70 58" ;;
        baja) CALIDADES="60 48 38" ;;
        ''|media) CALIDADES="75 62 50" ;;
    esac
    case "$TAMANO" in
        ''|*[!0-9]*) TAMANO=512 ;;
    esac
    FILTRO="fps=15,scale=${TAMANO}:${TAMANO}:force_original_aspect_ratio=increase,crop=${TAMANO}:${TAMANO}"

    printf 'Generando animación WebP %s×%s a 15 fps...\n' "$TAMANO" "$TAMANO"
    DIR="$(nueva_tarea "webp $ENTRADA")"
    for Q in $CALIDADES; do
        if [ -n "$INICIO" ]; then
            ejecutar_tarea "$DIR" -ss "$INICIO" -t "$DURACION" -i "$ENTRADA" \
                -an -vf "$FILTRO" -c:v libwebp_anim -quality "$Q" -loop 0 \
                -f webp "$SALIDA" || return $?
        else
            ejecutar_tarea "$DIR" -t "$DURACION" -i "$ENTRADA" -an -vf "$FILTRO" \
                -c:v libwebp_anim -quality "$Q" -loop 0 -f webp "$SALIDA" || return $?
        fi
        BYTES="$(stat -c %s "$SALIDA" 2>/dev/null || echo 0)"
        printf '  calidad %s → %s KB\n' "$Q" "$(awk "BEGIN{printf \"%.1f\", $BYTES/1024}")"
        if [ "$BYTES" -le "$MAX_WEBP_BYTES" ]; then
            recordar_ultimo "$SALIDA"
            return $SALIDA_OK
        fi
        aviso "El WebP supera 500 KB con calidad $Q; se reintenta con menos calidad."
    done

    rm -f "$SALIDA"
    error "No se pudo generar un WebP dentro del límite de 500 KB."
    printf '       Prueba con menos --duracion o una --resolucion menor.\n' >&2
    return $SALIDA_OPERACION
}

video_convertir() {
    ARCHIVO="$1"
    DURACION="$2"
    TAMANO="$3"
    CALIDAD="$4"
    DESTINO_DIR="$5"
    SOBRESCRIBIR="$6"
    cargar_ffmpeg || return $?
    exigir_archivo "$ARCHIVO" || return $?
    if ! tiene_video "$ARCHIVO"; then
        error "El archivo no contiene pista de vídeo."
        return $SALIDA_OPERACION
    fi
    [ -n "$DURACION" ] || DURACION=5
    validar_duracion "$DURACION" || return $?

    [ -n "$DESTINO_DIR" ] || DESTINO_DIR="$(dirname "$ARCHIVO")"
    mkdir -p "$DESTINO_DIR" 2>/dev/null
    SALIDA="$DESTINO_DIR/$(nombre_base "$ARCHIVO").webp"
    generar_webp "$ARCHIVO" "$SALIDA" "$DURACION" "$TAMANO" "$CALIDAD" "$SOBRESCRIBIR" || return $?
    printf 'WebP generado: %s\n' "$SALIDA"
    imprimir_resumen_webp "$SALIDA"
    registrar "video webp $ARCHIVO -> $SALIDA"
    return $SALIDA_OK
}

validar_duracion() {
    case "$1" in
        ''|*[!0-9]*) error "La duración debe ser un número entero de segundos."; return $SALIDA_USO ;;
    esac
    if [ "$1" -gt 10 ]; then
        error "La duración máxima admitida por WhatsApp es 10 segundos."
        return $SALIDA_USO
    fi
    if [ "$1" -lt 1 ]; then
        error "La duración debe ser al menos 1 segundo."
        return $SALIDA_USO
    fi
    return 0
}

# ---------------------------------------------------------------------------
# Creación del par sound sticker (WebP + OGG/Opus)
# ---------------------------------------------------------------------------

audio_crear() {
    VIDEO="$1"
    AUDIO="$2"
    DURACION="$3"
    DESTINO_DIR="$4"
    SOBRESCRIBIR="$5"
    CALIDAD="$6"
    TAMANO="$7"
    INICIO="$8"
    BASE_SALIDA="$9"
    cargar_ffmpeg || return $?
    exigir_archivo "$VIDEO" || return $?
    [ -n "$AUDIO" ] && { exigir_archivo "$AUDIO" || return $?; }
    validar_duracion "$DURACION" || return $?

    FUENTE_AUDIO="$VIDEO"
    [ -n "$AUDIO" ] && FUENTE_AUDIO="$AUDIO"
    if ! tiene_audio "$FUENTE_AUDIO"; then
        error "El archivo no contiene pista de audio."
        printf '       Indica otra fuente con --audio.\n' >&2
        return $SALIDA_OPERACION
    fi

    [ -n "$DESTINO_DIR" ] || DESTINO_DIR="$(dirname "$VIDEO")"
    mkdir -p "$DESTINO_DIR" 2>/dev/null
    BASE="${BASE_SALIDA:-$(nombre_base "$VIDEO")}"
    WEBP="$DESTINO_DIR/$BASE.webp"
    OGG="$DESTINO_DIR/$BASE.ogg"

    WEBP_OK=0
    if tiene_video "$VIDEO"; then
        generar_webp "$VIDEO" "$WEBP" "$DURACION" "${TAMANO:-512}" "$CALIDAD" \
            "$SOBRESCRIBIR" "$INICIO" || return $?
        WEBP_OK=1
    else
        aviso "La entrada no tiene vídeo: se creará solo el audio Opus."
    fi

    comprobar_destino "$OGG" "$SOBRESCRIBIR" || return $?
    # Política de duración: el audio se ajusta a la animación real. Si el
    # audio es más corto, se rellena con silencio; si es más largo, se recorta.
    # Así el par WebP+OGG dura lo mismo y no queda un final mudo o cortado.
    if [ "$WEBP_OK" = "1" ]; then
        DURACION_AUDIO="$(duracion_webp_seg "$WEBP" 2>/dev/null)"
        case "$DURACION_AUDIO" in
            ''|*[!0-9.]*) DURACION_AUDIO="$DURACION" ;;
        esac
        printf 'Alineando el audio a la animación (%s s)...\n' "$DURACION_AUDIO"
    else
        DURACION_AUDIO="$DURACION"
    fi
    printf 'Extrayendo audio y convirtiendo a Opus 48 kHz mono...\n'
    DIR="$(nueva_tarea "crear audio $VIDEO")"
    if [ -n "$INICIO" ] && [ "$FUENTE_AUDIO" = "$VIDEO" ]; then
        if [ "$WEBP_OK" = "1" ]; then
            ejecutar_tarea "$DIR" -ss "$INICIO" -i "$FUENTE_AUDIO" -vn -af apad \
                -t "$DURACION_AUDIO" -c:a libopus -b:a 96k -ar 48000 -ac 1 \
                -f ogg "$OGG" || return $?
        else
            ejecutar_tarea "$DIR" -ss "$INICIO" -t "$DURACION" -i "$FUENTE_AUDIO" \
                -vn -c:a libopus -b:a 96k -ar 48000 -ac 1 -f ogg "$OGG" || return $?
        fi
    elif [ "$WEBP_OK" = "1" ]; then
        ejecutar_tarea "$DIR" -i "$FUENTE_AUDIO" -vn -af apad -t "$DURACION_AUDIO" \
            -c:a libopus -b:a 96k -ar 48000 -ac 1 -f ogg "$OGG" || return $?
    else
        ejecutar_tarea "$DIR" -t "$DURACION" -i "$FUENTE_AUDIO" -vn -c:a libopus \
            -b:a 96k -ar 48000 -ac 1 -f ogg "$OGG" || return $?
    fi

    printf '\nSOUND STICKER GENERADO\n'
    printf '──────────────────────\n'
    if [ "$WEBP_OK" = "1" ]; then
        printf 'WebP: %s\n' "$WEBP"
        imprimir_resumen_webp "$WEBP"
    fi
    printf 'Audio: %s\n' "$OGG"
    printf '  Códec: %s · %s Hz · %s canal(es) · %.1f KB\n' \
        "$(dato_stream a:0 codec_name "$OGG")" \
        "$(dato_stream a:0 sample_rate "$OGG")" \
        "$(dato_stream a:0 channels "$OGG")" \
        "$(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$OGG")/1024}")"
    printf '\nComprobación: el par WebP + OGG está listo. Para publicarlo como\n'
    printf 'sound sticker nativo (campo 134) usa:\n'
    printf '  sticker whatsapp enviar-audio --webp %s --ogg %s --chat <número>\n' "$WEBP" "$OGG"
    printf 'La recepción y reproducción en otro dispositivo debe verificarse aparte.\n'
    if [ "$WEBP_OK" = "1" ]; then
        recordar_ultimo "$WEBP"
    else
        recordar_ultimo "$OGG"
    fi
    registrar "crear sound sticker $VIDEO -> $WEBP $OGG"
    return $SALIDA_OK
}

imprimir_resumen_webp() {
    F="$1"
    printf '  Tamaño: %.1f KB (límite 500 KB)\n' \
        "$(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$F")/1024}")"
    printf '  Resolución: %s × %s px\n' "$(dato_stream v:0 width "$F")" "$(dato_stream v:0 height "$F")"
    printf '  Duración: %s\n' "$(duracion_mostrar "$F")"
}

# ---------------------------------------------------------------------------
# Validación e informe de calidad
# ---------------------------------------------------------------------------

resultado_actual() {
    [ -f "$ULTIMO" ] || return 1
    RUTA="$(cat "$ULTIMO" 2>/dev/null)"
    [ -n "$RUTA" ] && [ -f "$RUTA" ] || return 1
    printf '%s\n' "$RUTA"
}

audio_validar() {
    cargar_ffmpeg || return $?
    RUTA="$(resultado_actual)" || {
        error "No hay ningún sticker generado que validar."
        printf '       Genera uno con «sticker audio crear».\n' >&2
        return $SALIDA_OPERACION
    }
    printf 'Validando: %s\n\n' "$RUTA"
    FALLOS=0

    case "$RUTA" in
        *.webp)
            BYTES="$(stat -c %s "$RUTA")"
            W="$(dato_stream v:0 width "$RUTA")"
            H="$(dato_stream v:0 height "$RUTA")"
            if [ "$BYTES" -le "$MAX_WEBP_BYTES" ]; then
                printf 'OK   Tamaño %s KB ≤ 500 KB\n' "$(awk "BEGIN{printf \"%.1f\", $BYTES/1024}")"
            else
                printf 'FALLO Tamaño %s KB > 500 KB\n' "$(awk "BEGIN{printf \"%.1f\", $BYTES/1024}")"
                FALLOS=$((FALLOS + 1))
            fi
            if [ "$W" = "512" ] && [ "$H" = "512" ]; then
                printf 'OK   Resolución 512×512\n'
            else
                printf 'FALLO Resolución %s×%s (debe ser 512×512)\n' "$W" "$H"
                FALLOS=$((FALLOS + 1))
            fi
            if [ "$(dato_stream v:0 r_frame_rate "$RUTA")" = "15/1" ]; then
                printf 'OK   15 fps\n'
            else
                printf 'FALLO %s fps (debe ser 15)\n' "$(dato_stream v:0 r_frame_rate "$RUTA")"
                FALLOS=$((FALLOS + 1))
            fi
            # El par sound sticker incluye el OGG junto al WebP.
            HERMANO="${RUTA%.webp}.ogg"
            if [ -f "$HERMANO" ]; then
                printf '\nPISTA DE AUDIO DEL PAR\n'
                validar_opus "$HERMANO"
            fi
            ;;
        *.ogg|*.opus)
            validar_opus "$RUTA"
            ;;
        *)
            error "El último resultado no es un WebP ni un OGG."
            return $SALIDA_OPERACION
            ;;
    esac

    if [ "$FALLOS" -eq 0 ]; then
        printf '\nResultado: válido según los límites conocidos de WhatsApp.\n'
        registrar "validar ok $RUTA"
        return $SALIDA_OK
    fi
    printf '\nResultado: %s comprobación(es) fallida(s).\n' "$FALLOS"
    registrar "validar fallo $RUTA ($FALLOS)"
    return $SALIDA_OPERACION
}

validar_opus() {
    C="$(dato_stream a:0 codec_name "$1")"
    R="$(dato_stream a:0 sample_rate "$1")"
    N="$(dato_stream a:0 channels "$1")"
    [ "$C" = "opus" ] && printf 'OK   Códec Opus\n' || { printf 'FALLO Códec %s (debe ser Opus)\n' "$C"; FALLOS=$((FALLOS + 1)); }
    [ "$R" = "48000" ] && printf 'OK   Frecuencia 48000 Hz\n' || { printf 'FALLO Frecuencia %s Hz\n' "$R"; FALLOS=$((FALLOS + 1)); }
    [ "$N" = "1" ] && printf 'OK   Mono\n' || { printf 'FALLO %s canales (debe ser mono)\n' "$N"; FALLOS=$((FALLOS + 1)); }
}

audio_informe_calidad() {
    cargar_ffmpeg || return $?
    RUTA="$(resultado_actual)" || {
        error "No hay ningún resultado para el informe de calidad."
        return $SALIDA_OPERACION
    }
    printf 'INFORME DE CALIDAD\n'
    printf '──────────────────\n'
    printf 'Archivo: %s\n' "$RUTA"
    printf 'Tamaño: %.1f KB\n' "$(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$RUTA")/1024}")"
    printf 'Contenedor: %s\n' "$(dato_formato format_name "$RUTA")"
    printf 'Duración: %s\n' "$(duracion_mostrar "$RUTA")"
    if tiene_video "$RUTA"; then
        printf 'Vídeo: %s · %s×%s · %s fps\n' \
            "$(dato_stream v:0 codec_name "$RUTA")" \
            "$(dato_stream v:0 width "$RUTA")" "$(dato_stream v:0 height "$RUTA")" \
            "$(dato_stream v:0 r_frame_rate "$RUTA")"
    fi
    if tiene_audio "$RUTA"; then
        printf 'Audio: %s · %s Hz · %s canal(es) · %s bps\n' \
            "$(dato_stream a:0 codec_name "$RUTA")" \
            "$(dato_stream a:0 sample_rate "$RUTA")" \
            "$(dato_stream a:0 channels "$RUTA")" \
            "$(dato_stream a:0 bit_rate "$RUTA")"
    fi
    case "$RUTA" in
        *.webp)
            HERMANO="${RUTA%.webp}.ogg"
            if [ -f "$HERMANO" ]; then
                printf 'Audio del par: %s · %s Hz · %s canal(es) · %.1f KB\n' \
                    "$(dato_stream a:0 codec_name "$HERMANO")" \
                    "$(dato_stream a:0 sample_rate "$HERMANO")" \
                    "$(dato_stream a:0 channels "$HERMANO")" \
                    "$(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$HERMANO")/1024}")"
            fi
            ;;
    esac
    registrar "informe calidad $RUTA"
    return $SALIDA_OK
}

audio_previsualizar() {
    cargar_ffmpeg || return $?
    RUTA="$(resultado_actual)" || {
        error "No hay ningún resultado que previsualizar."
        printf '       Genera primero un sticker con «sticker audio crear».\n' >&2
        return $SALIDA_OPERACION
    }
    printf 'ÚLTIMO RESULTADO\n'
    printf '────────────────\n'
    printf 'Archivo: %s\n' "$RUTA"
    printf 'Duración: %s\n' "$(duracion_mostrar "$RUTA")"
    if tiene_video "$RUTA"; then
        printf 'Resolución: %s × %s, %s fps\n' \
            "$(dato_stream v:0 width "$RUTA")" "$(dato_stream v:0 height "$RUTA")" \
            "$(dato_stream v:0 r_frame_rate "$RUTA")"
    fi
    if tiene_audio "$RUTA"; then
        printf 'Audio: %s · %s Hz · %s canal(es)\n' \
            "$(dato_stream a:0 codec_name "$RUTA")" \
            "$(dato_stream a:0 sample_rate "$RUTA")" \
            "$(dato_stream a:0 channels "$RUTA")"
    fi
    printf '\nLa reproducción visual se realiza en la app (Centro de Archivos).\n'
    printf 'La terminal no abre ventanas de vídeo.\n'
    registrar "previsualizar $RUTA"
    return $SALIDA_OK
}

# ---------------------------------------------------------------------------
# Tareas y registros
# ---------------------------------------------------------------------------

audio_estado() {
    printf 'TAREAS DEL MOTOR DE AUDIO\n'
    printf '────────────────────────\n'
    ACTIVAS=0
    for d in "$TAREAS"/*; do
        [ -d "$d" ] || continue
        ID="$(basename "$d")"
        PID="$(cat "$d/pid" 2>/dev/null)"
        ESTADO="$(cat "$d/estado" 2>/dev/null)"
        if [ -n "$PID" ] && kill -0 "$PID" 2>/dev/null; then
            printf '  %-18s activa   pid=%s  %s\n' "$ID" "$PID" "$ESTADO"
            ACTIVAS=$((ACTIVAS + 1))
        else
            case "$ESTADO" in
                'en curso') ESTADO="interrumpida" ;;
                '') ESTADO="sin estado" ;;
            esac
            printf '  %-18s inactiva %s\n' "$ID" "$ESTADO"
        fi
    done
    if [ "$ACTIVAS" -eq 0 ]; then
        printf '  No hay tareas en ejecución.\n'
    fi
    registrar "audio estado"
    return $SALIDA_OK
}

audio_registros() {
    LINEAS=40
    while [ $# -gt 0 ]; do
        case "$1" in
            --lineas) LINEAS="$2"; shift 2 ;;
            *) error "Parámetro no reconocido: $1"; return $SALIDA_USO ;;
        esac
    done
    case "$LINEAS" in
        ''|*[!0-9]*)
            error "El valor de --lineas debe ser un número entero."
            return $SALIDA_USO
            ;;
    esac
    printf 'REGISTROS (últimas %s líneas)\n' "$LINEAS"
    printf '───────────────────────────────\n'
    if [ -f "$LOG" ]; then
        tail -n "$LINEAS" "$LOG"
    else
        printf '  Todavía no hay registros.\n'
    fi
    return $SALIDA_OK
}

audio_cancelar() {
    ID="$1"
    if [ -z "$ID" ]; then
        error "Indica el identificador de la tarea: sticker audio cancelar <id>"
        return $SALIDA_USO
    fi
    DIR="$TAREAS/$ID"
    if [ ! -d "$DIR" ]; then
        error "No existe la tarea indicada."
        printf '       Identificador: %s\n' "$ID" >&2
        printf '       Consulta «sticker audio estado».\n' >&2
        return $SALIDA_ARCHIVO
    fi
    PID="$(cat "$DIR/pid" 2>/dev/null)"
    if [ -z "$PID" ] || ! kill -0 "$PID" 2>/dev/null; then
        printf 'La tarea %s ya había terminado.\n' "$ID"
        printf 'terminada\n' > "$DIR/estado"
        registrar "audio cancelar $ID (ya terminada)"
        return $SALIDA_OK
    fi
    printf 'Cancelando tarea %s (pid %s)...\n' "$ID" "$PID"
    printf 'cancelada\n' > "$DIR/estado"
    kill -TERM "$PID" 2>/dev/null
    sleep 1
    if kill -0 "$PID" 2>/dev/null; then
        kill -KILL "$PID" 2>/dev/null
        printf 'La tarea no respondió a la terminación; se forzó el cierre.\n'
        registrar "audio cancelar $ID (KILL)"
    else
        printf 'Tarea cancelada.\n'
        registrar "audio cancelar $ID (TERM)"
    fi
    return $SALIDA_OK
}

enviar_audio() {
    MODALIDAD="$1"
    DESTINO="$2"
    if [ -z "$DESTINO" ]; then
        error "Indica el destinatario: --chat <contacto> o --grupo <grupo>."
        return $SALIDA_USO
    fi
    ARCHIVO="$(resultado_actual 2>/dev/null)"
    if [ -z "$ARCHIVO" ]; then
        error "No hay ningún sticker generado para enviar."
        printf '       Genera uno con «sticker audio crear».\n' >&2
        return $SALIDA_OPERACION
    fi
    # Si el WebP tiene su OGG/Opus al lado, se envía como sound sticker nativo.
    OGG=""
    case "$ARCHIVO" in
        *.webp)
            CANDIDATO="${ARCHIVO%.webp}.ogg"
            [ -f "$CANDIDATO" ] && OGG="$CANDIDATO"
            ;;
    esac
    if [ -n "$OGG" ]; then
        printf 'Enviando sound sticker (WebP + audio)…\n'
    else
        printf 'Enviando %s…\n' "$(basename "$ARCHIVO")"
    fi
    if [ "$MODALIDAD" = "grupo" ]; then
        if [ -n "$OGG" ]; then
            ejecutar_whatsapp enviar --grupo "$DESTINO" --archivo "$ARCHIVO" --audio "$OGG"
        else
            ejecutar_whatsapp enviar --grupo "$DESTINO" --archivo "$ARCHIVO"
        fi
    else
        if [ -n "$OGG" ]; then
            ejecutar_whatsapp enviar --chat "$DESTINO" --archivo "$ARCHIVO" --audio "$OGG"
        else
            ejecutar_whatsapp enviar --chat "$DESTINO" --archivo "$ARCHIVO"
        fi
    fi
    EST=$?
    if [ $EST -eq 0 ]; then
        registrar "enviar $MODALIDAD $DESTINO $ARCHIVO"
    else
        registrar "envío fallido $MODALIDAD $DESTINO (código $EST)"
    fi
    return $EST
}

# ---------------------------------------------------------------------------
# Generación + envío de un sound sticker en una sola operación
# ---------------------------------------------------------------------------

whatsapp_enviar_audio() {
    VIDEO=""
    AUDIO=""
    WEBP=""
    OGG=""
    DURACION="5"
    CALIDAD="alta"
    TAMANO="512"
    DESTINO_DIR=""
    SOBRESCRIBIR=0
    MODALIDAD=""
    DESTINO=""
    JID=""
    RESULTADO=""

    while [ $# -gt 0 ]; do
        case "$1" in
            --video) VIDEO="$2"; shift 2 ;;
            --audio) AUDIO="$2"; shift 2 ;;
            --webp) WEBP="$2"; shift 2 ;;
            --ogg) OGG="$2"; shift 2 ;;
            --duracion) DURACION="$2"; shift 2 ;;
            --calidad) CALIDAD="$2"; shift 2 ;;
            --resolucion) TAMANO="${2%%x*}"; shift 2 ;;
            --destino) DESTINO_DIR="$2"; shift 2 ;;
            --chat) MODALIDAD="chat"; DESTINO="$2"; shift 2 ;;
            --grupo) MODALIDAD="grupo"; DESTINO="$2"; shift 2 ;;
            --jid) MODALIDAD="jid"; JID="$2"; shift 2 ;;
            --resultado) RESULTADO="$2"; shift 2 ;;
            --sobrescribir) SOBRESCRIBIR=1; shift ;;
            --forzar) shift ;;
            *) error "Parámetro no reconocido: $1"; return $SALIDA_USO ;;
        esac
    done

    if [ "$MODALIDAD" != "jid" ] && { [ -z "$MODALIDAD" ] || [ -z "$DESTINO" ]; }; then
        error "Indica un destinatario: --chat <número>, --grupo <nombre> o --jid <JID>."
        return $SALIDA_USO
    fi
    if [ "$MODALIDAD" = "jid" ] && [ -z "$JID" ]; then
        error "Falta --jid <JID>."
        return $SALIDA_USO
    fi

    if [ -n "$WEBP" ] || [ -n "$OGG" ]; then
        [ -n "$WEBP" ] && [ -n "$OGG" ] || {
            error "Indica los dos archivos: --webp <ruta> y --ogg <ruta>."
            return $SALIDA_USO
        }
        exigir_archivo "$WEBP" || return $?
        exigir_archivo "$OGG" || return $?
    else
        [ -n "$VIDEO" ] || {
            error "Falta --video <archivo> o el par --webp/--ogg."
            printf '       Ejemplo: sticker whatsapp enviar-audio --video VIDEO.mp4 --chat 5215512345678\n' >&2
            return $SALIDA_USO
        }
        cargar_ffmpeg || return $?
        exigir_archivo "$VIDEO" || return $?
        validar_duracion "$DURACION" || return $?

        if [ -z "$DESTINO_DIR" ]; then
            DESTINO_DIR="$STICKER_HOME/salida/$(date '+%Y%m%d-%H%M%S')"
        fi
        mkdir -p "$DESTINO_DIR" 2>/dev/null || {
            error "No se pudo crear el directorio de salida: $DESTINO_DIR"
            return $SALIDA_ARCHIVO
        }

        printf 'GENERANDO SOUND STICKER CON FFMPEG INTERNO\n'
        printf '──────────────────────────────────────────\n'
        audio_crear "$VIDEO" "$AUDIO" "$DURACION" "$DESTINO_DIR" "$SOBRESCRIBIR" \
            "$CALIDAD" "$TAMANO" || return $?
        BASE="$(nombre_base "$VIDEO")"
        WEBP="$DESTINO_DIR/$BASE.webp"
        OGG="$DESTINO_DIR/$BASE.ogg"
        [ -f "$WEBP" ] && [ -f "$OGG" ] || {
            error "FFmpeg no generó el par WebP + OGG esperado."
            return $SALIDA_OPERACION
        }
        printf '\n'
    fi

    if [ "$MODALIDAD" = "jid" ]; then
        ejecutar_whatsapp enviar-audio --webp "$WEBP" --ogg "$OGG" \
            --jid "$JID" ${RESULTADO:+--resultado "$RESULTADO"}
    elif [ "$MODALIDAD" = "grupo" ]; then
        ejecutar_whatsapp enviar-audio --webp "$WEBP" --ogg "$OGG" \
            --grupo "$DESTINO" ${RESULTADO:+--resultado "$RESULTADO"}
    else
        ejecutar_whatsapp enviar-audio --webp "$WEBP" --ogg "$OGG" \
            --chat "$DESTINO" ${RESULTADO:+--resultado "$RESULTADO"}
    fi
    EST=$?
    if [ $EST -eq 0 ]; then
        recordar_ultimo "$WEBP"
        registrar "whatsapp enviar-audio $MODALIDAD $DESTINO -> $WEBP + $OGG"
    else
        registrar "whatsapp enviar-audio fallido $MODALIDAD $DESTINO (código $EST)"
    fi
    return $EST
}

# ---------------------------------------------------------------------------
# Lote: un audio distinto por cada sticker del pack
# ---------------------------------------------------------------------------

audio_lote() {
    VIDEO=""
    AUDIO_DIR=""
    DURACION="5"
    DESTINO_DIR=""
    CALIDAD="alta"
    TAMANO="512"
    SOBRESCRIBIR=0
    CANTIDAD=""

    while [ $# -gt 0 ]; do
        case "$1" in
            --video) VIDEO="$2"; shift 2 ;;
            --audio-dir) AUDIO_DIR="$2"; shift 2 ;;
            --duracion) DURACION="$2"; shift 2 ;;
            --cantidad) CANTIDAD="$2"; shift 2 ;;
            --calidad) CALIDAD="$2"; shift 2 ;;
            --resolucion) TAMANO="${2%%x*}"; shift 2 ;;
            --destino) DESTINO_DIR="$2"; shift 2 ;;
            --sobrescribir) SOBRESCRIBIR=1; shift ;;
            --forzar) shift ;;
            *) error "Parámetro no reconocido: $1"; return $SALIDA_USO ;;
        esac
    done

    cargar_ffmpeg || return $?
    [ -n "$VIDEO" ] || {
        error "Falta --video <archivo>."
        return $SALIDA_USO
    }
    exigir_archivo "$VIDEO" || return $?
    validar_duracion "$DURACION" || return $?
    if [ -n "$AUDIO_DIR" ]; then
        [ -d "$AUDIO_DIR" ] || {
            error "No existe la carpeta de audios: $AUDIO_DIR"
            return $SALIDA_ARCHIVO
        }
    fi

    TOTAL="$(duracion_seg "$VIDEO")"
    case "$TOTAL" in
        ''|N/A|*[!0-9.]*) error "No se pudo leer la duración del vídeo."; return $SALIDA_OPERACION ;;
    esac
    N="$(awk -v t="$TOTAL" -v d="$DURACION" 'BEGIN { n = int((t + d - 0.001) / d); if (n < 1) n = 1; print n }')"
    if [ "$N" -gt 30 ]; then
        aviso "El vídeo produce $N stickers; WhatsApp admite 30 por pack. Se generan 30."
        N=30
    fi
    if [ -n "$CANTIDAD" ]; then
        case "$CANTIDAD" in
            ''|*[!0-9]*) error "La cantidad debe ser un número entero."; return $SALIDA_USO ;;
        esac
        if [ "$CANTIDAD" -lt 1 ]; then
            error "La cantidad debe ser al menos 1."; return $SALIDA_USO
        fi
        if [ "$CANTIDAD" -lt "$N" ]; then
            N="$CANTIDAD"
        elif [ "$CANTIDAD" -gt "$N" ]; then
            aviso "El vídeo solo alcanza para $N stickers; se generan $N."
        fi
    fi

    [ -n "$DESTINO_DIR" ] || DESTINO_DIR="$(dirname "$VIDEO")/lote-$(date '+%Y%m%d-%H%M%S')"
    mkdir -p "$DESTINO_DIR" 2>/dev/null || {
        error "No se pudo crear el directorio de salida: $DESTINO_DIR"
        return $SALIDA_ARCHIVO
    }

    LISTA="$DESTINO_DIR/.audios.txt"
    : > "$LISTA"
    if [ -n "$AUDIO_DIR" ]; then
        find "$AUDIO_DIR" -maxdepth 1 -type f \
            \( -iname '*.mp3' -o -iname '*.m4a' -o -iname '*.aac' \
               -o -iname '*.wav' -o -iname '*.flac' -o -iname '*.ogg' \
               -o -iname '*.opus' \) 2>/dev/null | sort > "$LISTA"
    fi
    N_AUDIOS="$(grep -c . "$LISTA" 2>/dev/null || echo 0)"
    case "$N_AUDIOS" in ''|*[!0-9]*) N_AUDIOS=0 ;; esac

    if [ "$N_AUDIOS" -eq 0 ] && ! tiene_audio "$VIDEO"; then
        error "El vídeo no tiene audio y no indicaste --audio-dir."
        return $SALIDA_OPERACION
    fi
    if [ "$N_AUDIOS" -gt 0 ] && [ "$N_AUDIOS" -lt "$N" ]; then
        aviso "Hay $N_AUDIOS audios para $N stickers: los restantes usan el audio del vídeo."
    fi
    if [ "$N_AUDIOS" -gt "$N" ]; then
        aviso "Hay $N_AUDIOS audios; se usan los primeros $N para $N stickers."
    fi

    printf 'LOTE DE SOUND STICKERS\n'
    printf '──────────────────────\n'
    printf 'Vídeo: %s (%s s)\n' "$VIDEO" "$TOTAL"
    printf 'Stickers: %s · duración: %s s · audios: %s\n\n' "$N" "$DURACION" "$N_AUDIOS"

    I=1
    while [ "$I" -le "$N" ]; do
        INICIO="$(awk -v i="$I" -v d="$DURACION" 'BEGIN { printf "%.3f", (i - 1) * d }')"
        AUDIO_I="$(sed -n "${I}p" "$LISTA" 2>/dev/null)"
        NUM="$(printf '%02d' "$I")"
        printf '[%s/%s] segmento desde %s s' "$I" "$N" "$INICIO"
        if [ -n "$AUDIO_I" ]; then
            printf ' · audio: %s\n' "$(basename "$AUDIO_I")"
        else
            printf ' · audio del vídeo\n'
        fi

        audio_crear "$VIDEO" "$AUDIO_I" "$DURACION" "$DESTINO_DIR" 1 \
            "$CALIDAD" "$TAMANO" "$INICIO" "sticker_$NUM"
        EST=$?
        if [ $EST -ne 0 ]; then
            rm -f "$LISTA"
            return $EST
        fi
        I=$((I + 1))
    done
    rm -f "$LISTA"

    printf '\nLOTE GENERADO\n'
    printf 'Directorio: %s\n' "$DESTINO_DIR"
    printf 'Pares: %s WebP + %s OGG/Opus\n' "$N" "$N"
    printf 'Para enviarlos a un chat:\n'
    printf '  sticker whatsapp enviar-lote --destino %s --chat <número>\n' "$DESTINO_DIR"
    registrar "audio lote $VIDEO -> $DESTINO_DIR ($N pares)"
    return $SALIDA_OK
}

# ---------------------------------------------------------------------------
# Segundo plano de WhatsApp (control real desde la terminal)
# ---------------------------------------------------------------------------

SP_DIR="$STICKER_HOME/whatsapp"
SP_ESTADO="$SP_DIR/segundo_plano.txt"
SP_DIAGNOSTICO="$SP_DIR/segundo_plano_diagnostico.txt"
SP_TOKEN="$SP_DIR/control.token"
SP_PAQUETE="com.dujani.soundsticker"
SP_RECEPTOR="com.dujani.soundsticker/.WhatsAppFondoReceiver"

sp_token() {
    mkdir -p "$SP_DIR" 2>/dev/null
    if [ -s "$SP_TOKEN" ]; then
        sed -n '1p' "$SP_TOKEN"
        return 0
    fi
    NUEVO="$(cat /proc/sys/kernel/random/uuid 2>/dev/null)"
    [ -n "$NUEVO" ] || NUEVO="$(date +%s)$$"
    printf '%s' "$NUEVO" > "$SP_TOKEN" 2>/dev/null
    printf '%s' "$NUEVO"
}

sp_enviar() {
    ORDEN="$1"
    TOKEN="$(sp_token)"
    if ! command -v am >/dev/null 2>&1; then
        error "El comando «am» de Android no está disponible."
        return $SALIDA_DEPENDENCIA
    fi
    # La terminal corre con el UID de la app. Sin --user explícito, «am»
    # intenta usar el usuario actual (-2) y exige INTERACT_ACROSS_USERS.
    USUARIO=$(( $(id -u) / 100000 ))
    SALIDA_AM="$(am broadcast --user "$USUARIO" -n "$SP_RECEPTOR" \
        -a com.dujani.soundsticker.WHATSAPP_FONDO_CONTROL \
        --es accion "$ORDEN" --es token "$TOKEN" 2>&1)"
    EST=$?
    case "$SALIDA_AM" in
        *"Broadcast completed"*|*"Broadcast queued"*|*result=0*)
            return 0
            ;;
    esac
    printf '%s\n' "$SALIDA_AM" >&2
    if [ $EST -ne 0 ]; then
        error "No se pudo contactar con la aplicación."
        return $SALIDA_OPERACION
    fi
    return 0
}

sp_leer() {
    if [ ! -f "$SP_ESTADO" ]; then
        printf 'Estado: SIN DATOS\n'
        printf 'La aplicación todavía no ha escrito su estado real.\n'
        return 0
    fi
    while IFS= read -r LINEA; do
        case "$LINEA" in
            estado=*) printf 'Estado: %s\n' "${LINEA#estado=}" ;;
            servicio=*) printf 'Servicio: %s\n' "${LINEA#servicio=}" ;;
            notificacion=*) printf 'Notificación: %s\n' "${LINEA#notificacion=}" ;;
            persistencia=*) printf 'Persistencia: %s\n' "${LINEA#persistencia=}" ;;
            recuperacion=*) printf 'Recuperación: %s\n' "${LINEA#recuperacion=}" ;;
            sesion=*) printf 'Sesión: %s\n' "${LINEA#sesion=}" ;;
            pid=*) [ -n "${LINEA#pid=}" ] && printf 'PID: %s\n' "${LINEA#pid=}" ;;
            conexion=*) printf 'Conexión: %s\n' "${LINEA#conexion=}" ;;
            deseado=*) printf 'Deseado por el usuario: %s\n' "${LINEA#deseado=}" ;;
            actualizado=*) printf 'Actualizado: %s\n' "${LINEA#actualizado=}" ;;
            detalle=*) printf 'Detalle: %s\n' "${LINEA#detalle=}" ;;
            error=*) [ -n "${LINEA#error=}" ] && printf 'Último error: %s\n' "${LINEA#error=}" ;;
        esac
    done < "$SP_ESTADO"
    return 0
}

sp_esperar() {
    # Espera a que la app escriba un estado nuevo (máximo 10 s).
    LIMITE=20
    I=0
    PREVIO=""
    [ -f "$SP_ESTADO" ] && PREVIO="$(cat "$SP_ESTADO" 2>/dev/null)"
    while [ "$I" -lt "$LIMITE" ]; do
        sleep 0.5 2>/dev/null || sleep 1
        if [ -f "$SP_ESTADO" ]; then
            ACTUAL="$(cat "$SP_ESTADO" 2>/dev/null)"
            if [ "$ACTUAL" != "$PREVIO" ]; then
                return 0
            fi
        fi
        I=$((I + 1))
    done
    return 1
}

sp_estado_actual() {
    [ -f "$SP_ESTADO" ] || return 0
    grep '^estado=' "$SP_ESTADO" 2>/dev/null | head -n 1 | cut -d= -f2-
}

sp_esperar_final() {
    # Espera un estado terminal real, no solo el primer cambio del archivo.
    # activar/reiniciar: ACTIVADO, o un fallo explícito.
    # detener: DETENIDO, o ERROR.
    OBJETIVO="$1"
    LIMITE=180   # 180 × 0,5 s = 90 s
    I=0
    while [ "$I" -lt "$LIMITE" ]; do
        ACTUAL="$(sp_estado_actual)"
        case "$OBJETIVO:$ACTUAL" in
            activar:ACTIVADO|reiniciar:ACTIVADO|detener:DETENIDO)
                return 0
                ;;
            activar:ERROR|activar:"PENDIENTE DE PERMISOS"|activar:DETENIDO)
                return 1
                ;;
            reiniciar:ERROR|reiniciar:"PENDIENTE DE PERMISOS"|reiniciar:DETENIDO)
                return 1
                ;;
            detener:ERROR)
                return 1
                ;;
        esac
        sleep 0.5 2>/dev/null || sleep 1
        I=$((I + 1))
    done
    return 2
}

whatsapp_segundo_plano() {
    ACCION="${1:-estado}"
    case "$ACCION" in
        activar|detener|estado|diagnostico|reiniciar) ;;
        *)
            error "Acción no válida: $ACCION"
            printf '       Usa: activar | detener | estado | diagnostico | reiniciar\n' >&2
            return $SALIDA_USO
            ;;
    esac

    sp_enviar "$ACCION" || return $?

    case "$ACCION" in
        activar|detener|reiniciar)
            printf 'Orden enviada: %s\n' "$ACCION"
            sp_esperar_final "$ACCION"
            RESULTADO=$?
            printf '\n'
            sp_leer
            ESTADO_VALOR="$(sp_estado_actual)"
            if [ $RESULTADO -eq 2 ]; then
                printf '\nLa aplicación no confirmó un estado final en 90 s.\n' >&2
                return $SALIDA_OPERACION
            fi
            case "$ACCION:$ESTADO_VALOR" in
                activar:ACTIVADO|reiniciar:ACTIVADO|detener:DETENIDO)
                    return $SALIDA_OK
                    ;;
                *)
                    printf '\nLa operación no se completó (%s).\n' "${ESTADO_VALOR:-sin estado}" >&2
                    return $SALIDA_OPERACION
                    ;;
            esac
            ;;
        estado)
            # Dar un instante para que la app responda.
            sp_esperar >/dev/null 2>&1
            sp_leer
            return $SALIDA_OK
            ;;
        diagnostico)
            sp_esperar >/dev/null 2>&1
            if [ -f "$SP_DIAGNOSTICO" ]; then
                cat "$SP_DIAGNOSTICO"
            else
                sp_leer
                printf '\nEl diagnóstico detallado todavía no está disponible.\n'
            fi
            return $SALIDA_OK
            ;;
    esac
    return $SALIDA_OK
}

# ---------------------------------------------------------------------------
# Enrutado
# ---------------------------------------------------------------------------

COMANDO="$1"
[ $# -gt 0 ] && shift

case "$COMANDO" in
    '')
        ayuda_general
        exit $SALIDA_USO
        ;;
    ayuda)
        case "$1" in
            '') ayuda_general ;;
            audio) ayuda_audio ;;
            video) ayuda_video ;;
            enviar) ayuda_enviar ;;
            whatsapp) ayuda_whatsapp ;;
            texto) ayuda_texto ;;
            diagnostico) ayuda_diagnostico ;;
            *)
                error "No hay ayuda para «$1»."
                printf '       Temas: audio, video, enviar, whatsapp, texto, diagnostico.\n' >&2
                exit $SALIDA_USO
                ;;
        esac
        registrar "ayuda ${1:-general}"
        exit $SALIDA_OK
        ;;
    diagnostico)
        diagnostico
        exit $?
        ;;
    whatsapp)
        SUB="$1"
        [ $# -gt 0 ] && shift
        case "$SUB" in            iniciar)
                TELEFONO=""
                PAIS=""
                while [ $# -gt 0 ]; do
                    case "$1" in
                        --codigo) TELEFONO="$2"; shift 2 ;;
                        --pais) PAIS="$2"; shift 2 ;;
                        --forzar) shift ;;
                        *) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                    esac
                done
                if [ -n "$PAIS" ]; then
                    ejecutar_whatsapp iniciar --codigo "$TELEFONO" --pais "$PAIS"
                elif [ -n "$TELEFONO" ]; then
                    ejecutar_whatsapp iniciar --codigo "$TELEFONO"
                else
                    ejecutar_whatsapp iniciar
                fi
                EST=$?
                [ $EST -eq 0 ] && registrar "whatsapp vinculado"
                exit $EST
                ;;
            validar)
                ejecutar_whatsapp validar "$@"
                exit $?
                ;;
            paises)
                ejecutar_whatsapp paises "$@"
                exit $?
                ;;
            perfil)
                ejecutar_whatsapp perfil "$@"
                EST=$?
                [ $EST -eq 0 ] && registrar "whatsapp perfil"
                exit $EST
                ;;
            estado)
                ejecutar_whatsapp estado
                exit $?
                ;;
            segundo-plano)
                whatsapp_segundo_plano "${1:-estado}"
                exit $?
                ;;
            limpiar)
                ejecutar_whatsapp limpiar
                EST=$?
                [ $EST -eq 0 ] && registrar "whatsapp limpiar"
                exit $EST
                ;;
            cerrar)
                ejecutar_whatsapp cerrar
                EST=$?
                [ $EST -eq 0 ] && registrar "whatsapp cerrado"
                exit $EST
                ;;
            grupos)
                ejecutar_whatsapp grupos
                exit $?
                ;;
            destinos)
                ejecutar_whatsapp destinos "$@"
                exit $?
                ;;
            enviar)
                ejecutar_whatsapp enviar "$@"
                EST=$?
                [ $EST -eq 0 ] && registrar "whatsapp enviar"
                exit $EST
                ;;
            enviar-audio)
                whatsapp_enviar_audio "$@"
                exit $?
                ;;
            enviar-lote)
                ejecutar_whatsapp enviar-lote "$@"
                EST=$?
                [ $EST -eq 0 ] && registrar "whatsapp enviar-lote"
                exit $EST
                ;;
            '' )
                error "Falta un subcomando para «whatsapp»."
                printf '       Ejecuta «sticker ayuda whatsapp».\n' >&2
                exit $SALIDA_USO
                ;;
            *)
                error "El subcomando no existe: whatsapp $SUB"
                printf '       Ejecuta «sticker ayuda whatsapp».\n' >&2
                exit $SALIDA_USO
                ;;
        esac
        ;;
    texto)
        SUB="$1"
        [ $# -gt 0 ] && shift
        ARCHIVO=""
        FORMATO="texto"
        DESTINO=""
        while [ $# -gt 0 ]; do
            case "$1" in
                --formato) FORMATO="$2"; shift 2 ;;
                --destino) DESTINO="$2"; shift 2 ;;
                --sobrescribir|--forzar) shift ;;
                --*)
                    error "Parámetro no reconocido: $1"
                    exit $SALIDA_USO
                    ;;
                *)
                    if [ -z "$ARCHIVO" ]; then
                        ARCHIVO="$1"
                    else
                        error "Sobra el argumento: $1"
                        exit $SALIDA_USO
                    fi
                    shift
                    ;;
            esac
        done
        case "$SUB" in
            extraer|analizar)
                [ -n "$ARCHIVO" ] || {
                    error "Falta el archivo: sticker texto extraer <archivo>"
                    exit $SALIDA_USO
                }
                if [ -n "$DESTINO" ]; then
                    ejecutar_textos extraer "$ARCHIVO" --formato "$FORMATO" \
                        --destino "$DESTINO"
                else
                    ejecutar_textos extraer "$ARCHIVO" --formato "$FORMATO"
                fi
                EST=$?
                [ $EST -eq 0 ] && registrar "texto extraer $ARCHIVO"
                exit $EST
                ;;
            lote)
                [ -n "$ARCHIVO" ] || {
                    error "Falta la carpeta: sticker texto lote <carpeta>"
                    exit $SALIDA_USO
                }
                if [ -n "$DESTINO" ]; then
                    ejecutar_textos lote "$ARCHIVO" --formato "$FORMATO" \
                        --destino "$DESTINO"
                else
                    ejecutar_textos lote "$ARCHIVO" --formato "$FORMATO"
                fi
                EST=$?
                [ $EST -eq 0 ] && registrar "texto lote $ARCHIVO"
                exit $EST
                ;;
            '' )
                error "Falta un subcomando para «texto»."
                printf '       Ejecuta «sticker ayuda texto».\n' >&2
                exit $SALIDA_USO
                ;;
            *)
                error "El subcomando no existe: texto $SUB"
                printf '       Ejecuta «sticker ayuda texto».\n' >&2
                exit $SALIDA_USO
                ;;
        esac
        ;;
esac

case "$COMANDO" in
    audio|video)
        SUB="$1"
        [ $# -gt 0 ] && shift
        case "$SUB" in
            analizar)
                FORMATO="texto"
                ARCHIVO="$1"
                shift 2>/dev/null
                while [ $# -gt 0 ]; do
                    case "$1" in
                        --formato) FORMATO="$2"; shift 2 ;;
                        --sobrescribir|--forzar) shift ;;
                        *) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                    esac
                done
                analizar "$COMANDO" "$ARCHIVO" "$FORMATO"
                exit $?
                ;;
            extraer)
                if [ "$COMANDO" = "video" ]; then
                    error "«sticker video extraer» no existe. Usa «sticker audio extraer»."
                    exit $SALIDA_USO
                fi
                ARCHIVO="$1"
                DESTINO=""
                SOBRESCRIBIR=0
                shift 2>/dev/null
                while [ $# -gt 0 ]; do
                    case "$1" in
                        --destino) DESTINO="$2"; shift 2 ;;
                        --sobrescribir) SOBRESCRIBIR=1; shift ;;
                        --forzar) shift ;;
                        *) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                    esac
                done
                audio_extraer "$ARCHIVO" "$DESTINO" "$SOBRESCRIBIR"
                exit $?
                ;;
            convertir)
                ARCHIVO="$1"
                shift 2>/dev/null
                FORMATO=""
                CALIDAD=""
                DURACION=""
                TAMANO=""
                DESTINO=""
                SOBRESCRIBIR=0
                while [ $# -gt 0 ]; do
                    case "$1" in
                        --formato) FORMATO="$2"; shift 2 ;;
                        --calidad) CALIDAD="$2"; shift 2 ;;
                        --duracion) DURACION="$2"; shift 2 ;;
                        --resolucion) TAMANO="${2%%x*}"; shift 2 ;;
                        --destino) DESTINO="$2"; shift 2 ;;
                        --sobrescribir) SOBRESCRIBIR=1; shift ;;
                        --forzar) shift ;;
                        *) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                    esac
                done
                if [ -z "$FORMATO" ]; then
                    if [ "$COMANDO" = "audio" ]; then
                        error "Falta --formato (opus)."
                    else
                        error "Falta --formato (webp)."
                    fi
                    exit $SALIDA_USO
                fi
                if [ "$COMANDO" = "audio" ]; then
                    audio_convertir "$ARCHIVO" "$FORMATO" "$CALIDAD" "$DESTINO" "$SOBRESCRIBIR"
                else
                    [ "$FORMATO" = "webp" ] || {
                        error "El formato de vídeo no es compatible: $FORMATO"
                        exit $SALIDA_USO
                    }
                    video_convertir "$ARCHIVO" "$DURACION" "$TAMANO" "$CALIDAD" "$DESTINO" "$SOBRESCRIBIR"
                fi
                exit $?
                ;;
            crear)
                if [ "$COMANDO" = "video" ]; then
                    error "«sticker video crear» no existe. Usa «sticker video convertir»."
                    exit $SALIDA_USO
                fi
                VIDEO=""
                AUDIO=""
                DURACION=""
                DESTINO=""
                CALIDAD=""
                TAMANO=""
                SOBRESCRIBIR=0
                case "$1" in
                    --*) ;;
                    '') ;;
                    *) VIDEO="$1"; shift ;;
                esac
                while [ $# -gt 0 ]; do
                    case "$1" in
                        --video) VIDEO="$2"; shift 2 ;;
                        --audio) AUDIO="$2"; shift 2 ;;
                        --duracion) DURACION="$2"; shift 2 ;;
                        --calidad) CALIDAD="$2"; shift 2 ;;
                        --resolucion) TAMANO="${2%%x*}"; shift 2 ;;
                        --destino) DESTINO="$2"; shift 2 ;;
                        --sobrescribir) SOBRESCRIBIR=1; shift ;;
                        --forzar) shift ;;
                        *) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                    esac
                done
                if [ -z "$VIDEO" ]; then
                    error "Indica el archivo de origen."
                    printf '       Ejemplo: sticker audio crear --video <archivo> --duracion 8\n' >&2
                    exit $SALIDA_USO
                fi
                if [ -z "$DURACION" ]; then
                    error "Falta --duracion <segundos>."
                    exit $SALIDA_USO
                fi
                audio_crear "$VIDEO" "$AUDIO" "$DURACION" "$DESTINO" "$SOBRESCRIBIR" \
                    "$CALIDAD" "$TAMANO"
                exit $?
                ;;
            previsualizar) audio_previsualizar; exit $? ;;
            validar) audio_validar; exit $? ;;
            informe-calidad) audio_informe_calidad; exit $? ;;
            lote)
                if [ "$COMANDO" = "video" ]; then
                    error "«sticker video lote» no existe. Usa «sticker audio lote»."
                    exit $SALIDA_USO
                fi
                audio_lote "$@"
                exit $?
                ;;
            enviar)
                MODALIDAD=""
                DESTINO=""
                while [ $# -gt 0 ]; do
                    case "$1" in
                        --chat) MODALIDAD="chat"; DESTINO="$2"; shift 2 ;;
                        --grupo) MODALIDAD="grupo"; DESTINO="$2"; shift 2 ;;
                        --forzar) shift ;;
                        *) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                    esac
                done
                enviar_audio "$MODALIDAD" "$DESTINO"
                exit $?
                ;;
            estado) audio_estado; exit $? ;;
            registros) audio_registros "$@"; exit $? ;;
            cancelar) audio_cancelar "$1"; exit $? ;;
            '')
                error "Falta un subcomando para «$COMANDO»."
                printf '       Ejecuta «sticker ayuda %s».\n' "$COMANDO" >&2
                exit $SALIDA_USO
                ;;
            *)
                error "El subcomando no existe: $COMANDO $SUB"
                printf '       Ejecuta «sticker ayuda %s».\n' "$COMANDO" >&2
                exit $SALIDA_USO
                ;;
        esac
        ;;
    *)
        error "El comando no existe: $COMANDO"
        printf '       Ejecuta «sticker ayuda» para ver los comandos disponibles.\n' >&2
        exit $SALIDA_USO
        ;;
esac
