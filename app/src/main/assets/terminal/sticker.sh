#!/system/bin/sh
# ============================================================================
# sticker — CLI en español del SoundStickerStudio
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
mkdir -p "$TAREAS" "$REGISTROS" "$STICKER_HOME/cache" 2>/dev/null
# El entorno de la app no puede escribir en /data/local: los programas del
# sistema crean archivos temporales ahí si TMPDIR apunta fuera del sandbox.
TMPDIR="$STICKER_HOME/cache"
export TMPDIR
LOG="$REGISTROS/actividad.log"
ERRLOG="$REGISTROS/ffmpeg.err"
ULTIMO="$STICKER_HOME/ultimo"

# Motor de creación: versión lógica para invalidar cachés cuando cambia el
# algoritmo. Súbela al modificar la escalera, los filtros o la sincronización.
MOTOR_VERSION="2026-12-07-predictor-14"
CACHE="$STICKER_HOME/cache"
CACHE_PARES="$CACHE/pares"
CACHE_WEBP="$CACHE/webp"

# Marca de tiempo monótona en milisegundos (toybox date soporta %3N).
marca_ms() {
    /system/bin/date +%s%3N 2>/dev/null || date +%s%3N
}

# Progreso real: solo se imprime lo que ya terminó, con el tiempo transcurrido.
progreso() {
    [ -n "${T_INICIO:-}" ] || T_INICIO="$(marca_ms)"
    printf '  [%ss] %s\n' "$(( ($(marca_ms) - T_INICIO) / 1000 ))" "$*"
}

# Perfilado opt-in (STICKER_PERFIL=1). Escribe marcas reales en
# registros/perfil.log sin afectar al usuario normal.
perfil_marca() {
    [ -n "${STICKER_PERFIL:-}" ] || return 0
    printf '%s %s\n' "$(marca_ms)" "$*" >> "$REGISTROS/perfil.log" 2>/dev/null
}

nucleos_disponibles() {
    local N
    N="$(getconf _NPROCESSORS_ONLN 2>/dev/null)"
    case "$N" in
        ''|*[!0-9]*) N=4 ;;
    esac
    printf '%s' "$N"
}

# Número de codificaciones WebP simultáneas. Libwebp_anim no usa hilos, así
# que cada candidato aprovecha un núcleo. Se limita para no saturar memoria,
# térmica ni el resto del teléfono. STICKER_WEBP_JOBS lo fuerza (1-8).
trabajos_webp() {
    local N J M
    if [ -n "${STICKER_WEBP_JOBS:-}" ]; then
        case "$STICKER_WEBP_JOBS" in
            ''|*[!0-9]*) : ;;
            *) [ "$STICKER_WEBP_JOBS" -ge 1 ] && [ "$STICKER_WEBP_JOBS" -le 8 ] && {
                printf '%s' "$STICKER_WEBP_JOBS"; return 0;
            } ;;
        esac
    fi
    N="$(nucleos_disponibles)"
    case "$N" in
        1) J=1 ;;
        2|3) J=2 ;;
        4|5) J=2 ;;
        *) J=3 ;;
    esac
    # Con memoria disponible suficiente se mantienen 3 encodes a la vez. En
    # el RedMagic 10 Pro esta cifra evita swap y contención de memoria.
    M="$(awk '/MemAvailable/ {print int($2 / 1024)}' /proc/meminfo 2>/dev/null)"
    case "$M" in
        ''|*[!0-9]*) : ;;
        *) [ "$M" -gt 4096 ] && J=3 ;;
    esac
    printf '%s' "$J"
}

sha256_archivo() {
    [ -f "$1" ] || return 1
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$1" 2>/dev/null | awk '{print $1}'
    else
        cksum "$1" 2>/dev/null | awk '{print $1 "-" $2}'
    fi
}

huella_ffmpeg() {
    stat -c '%s:%Y' "$FFM" 2>/dev/null
}

clave_cache_webp() {
    local ENTRADA DUR TAM PERFIL INI LIM H
    ENTRADA="$1"; DUR="$2"; TAM="$3"; PERFIL="$4"; INI="$5"; LIM="$6"
    H="$(sha256_archivo "$ENTRADA")" || return 1
    [ -n "$H" ] || return 1
    printf '%s|%s|%s|%s|%s|%s|%s|%s' "$MOTOR_VERSION" \
        "$(huella_ffmpeg)" "$H" "$DUR" "$TAM" "$PERFIL" "$INI" "$LIM" \
        | sha256sum 2>/dev/null | awk '{print $1}'
}

clave_cache_par() {
    local VIDEO FUENTE DUR CAL TAM INI LIM H1 H2
    VIDEO="$1"; FUENTE="$2"; DUR="$3"; CAL="$4"; TAM="$5"; INI="$6"; LIM="$7"
    H1="$(sha256_archivo "$FUENTE")" || return 1
    [ -n "$H1" ] || return 1
    H2=""
    if [ "$VIDEO" != "$FUENTE" ]; then
        H2="$(sha256_archivo "$VIDEO")" || return 1
    fi
    printf '%s|%s|%s|%s|%s|%s|%s|%s|%s' "$MOTOR_VERSION" \
        "$(huella_ffmpeg)" "$H1" "$H2" "$DUR" "$(perfil_webp "$CAL")" \
        "$TAM" "$INI" "$LIM" | sha256sum 2>/dev/null | awk '{print $1}'
}

cache_webp_recuperar() {
    local CLAVE DESTINO CW CM WS WB
    CLAVE="$1"; DESTINO="$2"
    CW="$CACHE_WEBP/$CLAVE.webp"
    CM="$CACHE_WEBP/$CLAVE.txt"
    [ -s "$CW" ] && [ -s "$CM" ] || return 1
    read -r WS WB < "$CM" 2>/dev/null || return 1
    [ -n "$WS" ] && [ -n "$WB" ] || return 1
    [ "$(stat -c %s "$CW" 2>/dev/null)" = "$WB" ] || return 1
    [ "$(sha256_archivo "$CW")" = "$WS" ] || return 1
    cp -f "$CW" "$DESTINO.tmp.$$" 2>/dev/null &&
        mv -f "$DESTINO.tmp.$$" "$DESTINO" 2>/dev/null
}

cache_webp_guardar() {
    local CLAVE ORIGEN WS WB
    CLAVE="$1"; ORIGEN="$2"
    [ -s "$ORIGEN" ] || return 1
    mkdir -p "$CACHE_WEBP" 2>/dev/null || return 1
    WS="$(sha256_archivo "$ORIGEN")" || return 1
    [ -n "$WS" ] || return 1
    WB="$(stat -c %s "$ORIGEN" 2>/dev/null)"
    cp -f "$ORIGEN" "$CACHE_WEBP/$CLAVE.webp.tmp.$$" 2>/dev/null &&
        mv -f "$CACHE_WEBP/$CLAVE.webp.tmp.$$" "$CACHE_WEBP/$CLAVE.webp" 2>/dev/null &&
        printf '%s %s\n' "$WS" "$WB" > "$CACHE_WEBP/$CLAVE.txt.tmp.$$" 2>/dev/null &&
        mv -f "$CACHE_WEBP/$CLAVE.txt.tmp.$$" "$CACHE_WEBP/$CLAVE.txt" 2>/dev/null
}

cache_par_recuperar() {
    local CLAVE WEBP_DEST OGG_DEST CW CO CM WS OS WB OB
    CLAVE="$1"; WEBP_DEST="$2"; OGG_DEST="$3"
    CW="$CACHE_PARES/$CLAVE.webp"
    CO="$CACHE_PARES/$CLAVE.ogg"
    CM="$CACHE_PARES/$CLAVE.txt"
    [ -s "$CW" ] && [ -s "$CO" ] && [ -s "$CM" ] || return 1
    read -r WS OS WB OB < "$CM" 2>/dev/null || return 1
    [ -n "$WS" ] && [ -n "$OS" ] && [ -n "$WB" ] && [ -n "$OB" ] || return 1
    [ "$(stat -c %s "$CW" 2>/dev/null)" = "$WB" ] || return 1
    [ "$(stat -c %s "$CO" 2>/dev/null)" = "$OB" ] || return 1
    [ "$(sha256_archivo "$CW")" = "$WS" ] || return 1
    [ "$(sha256_archivo "$CO")" = "$OS" ] || return 1
    cp -f "$CW" "$WEBP_DEST.tmp.$$" 2>/dev/null &&
        mv -f "$WEBP_DEST.tmp.$$" "$WEBP_DEST" 2>/dev/null || return 1
    if ! { cp -f "$CO" "$OGG_DEST.tmp.$$" 2>/dev/null &&
        mv -f "$OGG_DEST.tmp.$$" "$OGG_DEST" 2>/dev/null; }; then
        rm -f "$WEBP_DEST" "$OGG_DEST.tmp.$$" 2>/dev/null
        return 1
    fi
}

cache_par_guardar() {
    local CLAVE WEBP_SRC OGG_SRC WS OS WB OB
    CLAVE="$1"; WEBP_SRC="$2"; OGG_SRC="$3"
    [ -s "$WEBP_SRC" ] && [ -s "$OGG_SRC" ] || return 1
    mkdir -p "$CACHE_PARES" 2>/dev/null || return 1
    WS="$(sha256_archivo "$WEBP_SRC")" || return 1
    OS="$(sha256_archivo "$OGG_SRC")" || return 1
    [ -n "$WS" ] && [ -n "$OS" ] || return 1
    WB="$(stat -c %s "$WEBP_SRC" 2>/dev/null)"
    OB="$(stat -c %s "$OGG_SRC" 2>/dev/null)"
    cp -f "$WEBP_SRC" "$CACHE_PARES/$CLAVE.webp.tmp.$$" 2>/dev/null &&
        mv -f "$CACHE_PARES/$CLAVE.webp.tmp.$$" "$CACHE_PARES/$CLAVE.webp" 2>/dev/null || return 1
    cp -f "$OGG_SRC" "$CACHE_PARES/$CLAVE.ogg.tmp.$$" 2>/dev/null &&
        mv -f "$CACHE_PARES/$CLAVE.ogg.tmp.$$" "$CACHE_PARES/$CLAVE.ogg" 2>/dev/null || return 1
    printf '%s %s %s %s\n' "$WS" "$OS" "$WB" "$OB" \
        > "$CACHE_PARES/$CLAVE.txt.tmp.$$" 2>/dev/null &&
        mv -f "$CACHE_PARES/$CLAVE.txt.tmp.$$" "$CACHE_PARES/$CLAVE.txt" 2>/dev/null
    cache_limpiar
}

cache_descartar() {
    local CLAVE
    CLAVE="$1"
    rm -f "$CACHE_PARES/$CLAVE.webp" "$CACHE_PARES/$CLAVE.ogg" \
        "$CACHE_PARES/$CLAVE.txt" "$CACHE_WEBP/$CLAVE.webp" \
        "$CACHE_WEBP/$CLAVE.txt" 2>/dev/null
}

cache_limpiar() {
    local D MAX CUENTA F B
    # Límite blando: 20 pares y 40 WebP por subcarpeta. Se ejecuta solo tras
    # guardar, nunca en la ruta crítica de una caché acertada.
    for D in "$CACHE_PARES" "$CACHE_WEBP"; do
        [ -d "$D" ] || continue
        case "$D" in
            *pares) MAX=20 ;;
            *) MAX=40 ;;
        esac
        CUENTA="$(ls -1 "$D"/*.webp 2>/dev/null | wc -l | tr -d ' ')"
        case "$CUENTA" in ''|*[!0-9]*) continue ;; esac
        [ "$CUENTA" -gt "$MAX" ] || continue
        ls -1t "$D"/*.webp 2>/dev/null | tail -n +$((MAX + 1)) |
            while IFS= read -r F; do
                B="${F%.webp}"
                rm -f "$F" "$B.ogg" "$B.txt" 2>/dev/null
            done
    done
}

SALIDA_OK=0
SALIDA_USO=1
SALIDA_ARCHIVO=2
SALIDA_DEPENDENCIA=3
SALIDA_OPERACION=4
SALIDA_CANCELADA=5

# Rutas del par que se está creando. Si «audio cancelar» termina el proceso
# principal, se borran los archivos a medio escribir para no dejar un Ogg o un
# WebP huérfano. Se limpia al completar el par para no tocar nada después.
LIMPIAR_AL_CANCELAR=""
limpiar_al_cancelar() {
    local F
    for F in $LIMPIAR_AL_CANCELAR; do
        rm -f "$F" 2>/dev/null
    done
    LIMPIAR_AL_CANCELAR=""
}
trap 'limpiar_al_cancelar; exit 143' TERM INT

registrar() {
    printf '%s  %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >> "$LOG" 2>/dev/null
}

# Rechaza argumentos sobrantes (89): «whatsapp cerrar --help» ya no
# ejecuta el cierre ignorando el --help.
sin_argumentos() {
    if [ $# -gt 0 ]; then
        error "Argumento no reconocido: $1"
        printf '       Este comando no acepta argumentos.\n' >&2
        exit $SALIDA_USO
    fi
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
    local B
    B="${1##*/}"
    printf '%s\n' "${B%.*}"
}

# ---------------------------------------------------------------------------
# Ayuda
# ---------------------------------------------------------------------------

ayuda_general() {
    cat <<'FIN'
LABORATORIO DE STICKERS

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
                                            Genera WebP animado 512×512 con FPS adaptativo.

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
  sticker audio validar [archivo]           Valida un sticker concreto o el último generado.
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
                                            Con --audio y un .webp usa el modo
                                            elegido con --modo (ver abajo).
  sticker whatsapp enviar-audio --video <archivo> [--audio <archivo>] \
      --chat <número> [--duracion <s>] [--modo separado|nativo]
  sticker whatsapp enviar-audio --webp <archivo> --ogg <archivo> \
      --chat <número> | --grupo <nombre> | --jid <JID> [--modo ...]
                                            nativo (predeterminado): UN mensaje
                                            audioStickerMessage (campo 134) con
                                            el audio integrado; la reproducción
                                            la decide el cliente receptor.
                                            separado (alternativa): sticker
                                            animado + nota de voz Ogg/Opus que
                                            cita al sticker. Son DOS mensajes,
                                            sin ZIP.
  sticker whatsapp enviar-lote --destino <dir> --chat <número> [--modo ...]
  sticker whatsapp enviar-lote --destino <dir> --grupo <nombre> [--modo ...]
  sticker whatsapp enviar-lote --destino <dir> --jid <JID> [--modo ...]
                      [--nombres "Nombre 1|Nombre 2|..."]
                                            Un nombre visible por sticker, en
                                            el mismo orden que los pares.
      Envía cada par sticker_NN.webp + sticker_NN.ogg del directorio en el
      modo elegido, en orden numérico. En modo separado cada par produce un
      sticker y una nota de voz citándolo.
  sticker whatsapp enviar-seleccion --destinos <archivo.json>
                      (--pares <dir> | --webp <archivo|dir> [--ogg <archivo>])
                      [--nombres-archivo <archivo.json>] [--modo ...]
                                            Envía la misma selección a varios
                                            contactos y grupos, en serie y con
                                            un resultado por destinatario.
  sticker whatsapp recibos [--operacion <id>] [--esperar <segundos>] [--json]
                                            Escucha los acuses reales de
                                            entrega y lectura; no reenvía nada.
      --diagnostico                         Explica cada operación con las
                                            etapas A–F: archivo, mensaje,
                                            aceptación, recepción,
                                            representación y audio. Un código
                                            0 no es «entregado».
  sticker whatsapp auditar [--json]         Credenciales, claves Signal,
                                            Bad MAC, socket y recibos.
  sticker whatsapp respaldo [--completo]    Copia de seguridad con SHA-256;
                                            no borra ni mueve el original.

  sticker whatsapp cerrar                   Cierra y elimina solo esta sesión.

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
  --duracion <s>     Duración objetivo en segundos (1–30). 20/30 s es
                     experimental: WhatsApp puede reproducir solo 10 s.
  --video <archivo>  Vídeo de origen.
  --audio <archivo>  Audio de origen; al enviar, OGG/Opus del sound sticker.
  --audio-dir <dir>  Carpeta con un audio por sticker para «audio lote».
  --webp <archivo>   WebP animado ya generado.
  --ogg <archivo>    Audio Ogg/Opus ya generado.
  --formato <f>      Formato de salida (opus, webp).
  --calidad <perfil> rapido | equilibrado (predeterminado) | maxima | compatibilidad
                     (también acepta rápido/alta/media/baja como alias).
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
        · <nombre>.webp  animación cuadrada (512×512), máximo 499 KB
                         (510976 bytes). Duraciones exactas de 5, 10, 20
                         o 30 s; 20/30 s se generan completos bajando la
                         calidad si hace falta.
        · <nombre>.ogg   Opus 48 kHz mono, con la misma duración exacta
                         que el WebP.
      Nunca se inventa silencio: si el audio de origen no cubre un tramo,
      se informa del tramo sin cobertura en vez de rellenarlo. 20/30 s se
      envían completos (sin truncar a 10 s) pero deben probarse en el
      receptor.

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
  sticker audio validar [archivo]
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
                           [--resolucion 512x512]
                           [--calidad rapido|equilibrado|maxima|compatibilidad]
      Motor: FFmpeg. Genera WebP animado para WhatsApp (512×512, FPS y
      calidad adaptativos) respetando el límite de 499 KB y 1–30 s.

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
        · Número completo: --codigo +5215500000000 (o 0052…, con espacios).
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
        · .webp + --audio .ogg → par sticker + audio (según --modo)
        · .ogg/.opus → nota de voz (no es un sound sticker nativo)
        · .png/.jpg/.jpeg → imagen
        · .mp4 → vídeo
        · otro → documento

  sticker whatsapp enviar-audio --video <archivo> [--audio <audio>] \
      --chat <número> [--duracion <s>] \
      [--calidad rapido|equilibrado|maxima|compatibilidad] \
      [--modo separado|nativo]
  sticker whatsapp enviar-audio --webp <archivo> --ogg <archivo> \
      --chat <número> | --grupo <nombre> | --jid <JID> [--modo ...]
      Genera el WebP animado 512×512 y el OGG/Opus con el FFmpeg interno.
      No crea ni envía ningún ZIP. El audio se alinea a la animación.

      --modo nativo (predeterminado · audio integrado):
        envía UN mensaje audioStickerMessage (campo 134) con el audio
        incrustado y su duración completa. Meta despliega esta función desde
        el servidor; si el receptor no la tiene, el sticker puede verse sin
        sonido. El resultado declara «audioIntegrado: true».

      --modo separado (alternativa garantizada):
        envía DOS mensajes: el sticker animado y una nota de voz Ogg/Opus
        que cita al sticker. La nota suena con los controles normales de
        WhatsApp aunque el receptor no tenga habilitados los sound stickers.
        El resultado declara «separado: true» y el identificador de operación.

  sticker whatsapp enviar-lote --destino <dir> --chat <número> [--modo ...]
  sticker whatsapp enviar-lote --destino <dir> --grupo <nombre> [--modo ...]
  sticker whatsapp enviar-lote --destino <dir> --jid <JID> [--modo ...]
                      [--nombres "Nombre 1|Nombre 2|..."]
                                            Un nombre visible por sticker, en
                                            el mismo orden que los pares.
  sticker whatsapp enviar-seleccion --destinos <archivo.json>
                      (--pares <dir> | --webp <archivo|dir> [--ogg <archivo>])
                      [--nombres-archivo <archivo.json>] [--modo ...]
                                            Envía la misma selección a varios
                                            contactos y grupos, en serie y con
                                            un resultado por destinatario.
  sticker whatsapp recibos [--operacion <id>] [--esperar <segundos>] [--json]
                                            Escucha los acuses reales de
                                            entrega y lectura; no reenvía nada.
      --diagnostico                         Explica cada operación con las
                                            etapas A–F: archivo, mensaje,
                                            aceptación, recepción,
                                            representación y audio. Un código
                                            0 no es «entregado».
  sticker whatsapp auditar [--json]         Credenciales, claves Signal,
                                            Bad MAC, socket y recibos.
  sticker whatsapp respaldo [--completo]    Copia de seguridad con SHA-256;
                                            no borra ni mueve el original.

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
    local V
    V="$(sondeo -select_streams a:0 -show_entries stream=codec_type -of default=nw=1:nk=1 "$1")"
    [ "$V" = "audio" ]
}

tiene_video() {
    local V
    V="$(sondeo -select_streams v:0 -show_entries stream=codec_type -of default=nw=1:nk=1 "$1")"
    [ "$V" = "video" ]
}

duracion_seg() {
    sondeo -show_entries format=duration -of default=nw=1:nk=1 "$1"
}

# Duración exacta de un WebP animado.
# libwebp_anim puede fusionar fotogramas idénticos y repartir su tiempo entre
# menos paquetes: por eso se suman las duraciones reales de paquete y no se
# usa nb_frames / fps (que acortaba un clip de 30 s a 29.8 s).
duracion_webp_seg() {
    D="$("$FFP" -v error -select_streams v:0 \
        -show_entries packet=duration_time -of default=nw=1:nk=1 "$1" 2>/dev/null \
        | awk 'NF { s += $1; n++ } END { if (n > 0 && s > 0) printf "%.3f", s }')"
    if [ -n "$D" ]; then
        printf '%s\n' "$D"
        return 0
    fi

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

# Reescribe las duraciones ANMF de un WebP animado para que sumen
# exactamente el objetivo en ms, repartiendo con fronteras acumuladas
# proporcionales a las duraciones originales. Mismo tamaño de archivo.
# Si la suma original dista 1 s o más del objetivo (fuente más corta que
# el segmento), no toca nada: ese segmento corto es real y se reporta.
ajustar_duracion_exacta_webp() {
    local ARCHIVO OBJETIVO_MS NODO
    ARCHIVO="$1"; OBJETIVO_MS="$2"
    NODO="$(ruta_nodo)" || return 1
    "$NODO" -e '
const fs = require("fs");
const [archivo, objetivo] = [process.argv[1], Number(process.argv[2])];
const d = fs.readFileSync(archivo);
if (d.toString("ascii", 0, 4) !== "RIFF" || d.toString("ascii", 8, 12) !== "WEBP") process.exit(1);
const anmf = [];
let i = 12;
while (i + 8 <= d.length) {
  const tipo = d.toString("ascii", i, i + 4);
  const tam = d.readUInt32LE(i + 4);
  if (tipo === "ANMF" && tam >= 16) anmf.push(i + 8 + 12);
  i += 8 + tam + (tam & 1);
}
if (!anmf.length) process.exit(1);
const leer24 = (o) => d[o] | (d[o + 1] << 8) | (d[o + 2] << 16);
const originales = anmf.map(leer24);
const total = originales.reduce((a, b) => a + b, 0);
if (total <= 0 || Math.abs(total - objetivo) >= 1000) process.exit(2);
let acumulado = 0, fronteraAnterior = 0;
for (let k = 0; k < anmf.length; k++) {
  acumulado += originales[k];
  const frontera = k === anmf.length - 1 ? objetivo
    : Math.round(acumulado * objetivo / total);
  const dur = Math.max(1, frontera - fronteraAnterior);
  fronteraAnterior = frontera;
  d[anmf[k]] = dur & 0xff;
  d[anmf[k] + 1] = (dur >> 8) & 0xff;
  d[anmf[k] + 2] = (dur >> 16) & 0xff;
}
fs.writeFileSync(archivo, d);
' "$ARCHIVO" "$OBJETIVO_MS" 2>/dev/null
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
    local DESCRIPCION BASE ID N DIR
    DESCRIPCION="$1"
    # date +%s y el PID pueden repetirse en dos tareas del mismo segundo; el
    # sufijo evita que WebP y audio compartan carpeta y se pisen el pid/estado.
    BASE="t$(date +%s)$$"
    ID="$BASE"
    N=1
    while [ -e "$TAREAS/$ID" ]; do
        N=$((N + 1))
        ID="$BASE$N"
    done
    DIR="$TAREAS/$ID"
    mkdir -p "$DIR"
    printf '%s\n' "$DESCRIPCION" > "$DIR/comando"
    printf '%s\n' "en curso" > "$DIR/estado"
    printf '%s\n' "$(date '+%Y-%m-%d %H:%M:%S')" > "$DIR/inicio"
    printf '%s\n' "$ID"
}

ejecutar_tarea() {
    local ID_TAREA DIR PID EST ESTADO
    # El identificador puede llegar como id (t…) o, por error de una interfaz
    # antigua, como ruta completa. Se normaliza para no duplicar TAREAS.
    ID_TAREA="$(printf '%s' "$1" | sed 's#.*/##')"
    DIR="$TAREAS/$ID_TAREA"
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
    local DESTINO SOBRESCRIBIR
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
# WebP animado (512×512, FPS adaptativo, objetivo 500 KB)
# ---------------------------------------------------------------------------

MAX_WEBP_BYTES=510976
# Límite estricto único: 499 KiB = 510976 bytes, también para sound
# stickers. Antes esta ruta admitía 950000 y podía generar pares que la
# validación de envío (510976) rechazaba después.
MAX_WEBP_SOUND_BYTES=510976

# Perfiles de velocidad/calidad solicitados por la interfaz o la CLI:
#   rapido / rápido         → prioriza terminar cuanto antes (menos intentos)
#   maxima / alta           → conserva el detalle; solo baja si es imprescindible
#   equilibrado / media     → perfil predeterminado
#   compatibilidad / baja   → prioriza que quepa en el límite
perfil_webp() {
    case "$1" in
        rapido|rápido|rapida|rápida|fast) printf 'rapido' ;;
        maxima|máxima|maxima|alta) printf 'maxima' ;;
        compatibilidad|compat|baja) printf 'compatibilidad' ;;
        ''|equilibrado|media) printf 'equilibrado' ;;
        *) printf 'equilibrado' ;;
    esac
}

# Predicción barata de la calidad WebP.
#
# Codifica dos ventanas de 1 s (al 60 % y al 80 % del clip) y un fotograma
# clave por cada calidad base. Con el modelo «clave + delta medio × (n-1)»
# estima el tamaño del clip completo y devuelve la calidad más alta que
# debería caber con un margen del 7 %. La escalera normal sigue disponible:
# si la estimación se queda corta, el candidato real se comprueba y se baja
# de calidad como siempre. STICKER_SIN_PREDICTOR=1 la desactiva.
predecir_calidad_webp() {
    local ENTRADA DURACION TAMANO INICIO LIMITE DIR Q_BASE Q_MED Q_MIN
    local O1 O2 O3 NFRAMES PROBE Q FILTRO_P S1 S2 S3 KS PRED Q_PRED PRED_BYTES
    local DUR_REAL DISP ESCALERA
    ENTRADA="$1"; DURACION="$2"; TAMANO="$3"; INICIO="$4"; LIMITE="$5"
    DIR="$6"; Q_BASE="$7"; Q_MED="$8"; Q_MIN="$9"
    ESCALERA="${10:-}"
    [ -z "${STICKER_SIN_PREDICTOR:-}" ] || return 1
    [ "$DURACION" -ge 3 ] || return 1
    [ "$LIMITE" -gt 0 ] || return 1
    # Si la fuente (o el segmento desde --inicio) dura menos que lo pedido,
    # la animación real es más corta. El predictor debe usar esa duración:
    # si no, sobreestima el tamaño y elige una calidad más baja de la necesaria.
    DUR_REAL="$(duracion_seg "$ENTRADA" 2>/dev/null)"
    case "$DUR_REAL" in ''|*[!0-9.]*) DUR_REAL=0 ;; esac
    if [ "$(awk -v d="$DUR_REAL" 'BEGIN{print (d>0)?1:0}')" = "1" ]; then
        if [ -n "$INICIO" ]; then
            DISP="$(awk -v a="$DUR_REAL" -v b="$INICIO" \
                'BEGIN{ d=a-b; if(d<0)d=0; printf "%.3f", d }')"
        else
            DISP="$DUR_REAL"
        fi
        if awk -v a="$DISP" -v b="$DURACION" 'BEGIN{exit !(a>0 && a<b)}'; then
            DURACION="$(awk -v a="$DISP" 'BEGIN{ n=int(a); if(n<1)n=1; print n }')"
        fi
    fi
    # Tres ventanas dentro del segmento (25 %, 55 % y 85 %). Así la muestra
    # no se sesga hacia el principio ni hacia el final del clip.
    O1=$(( DURACION / 4 ));          [ "$O1" -lt 1 ] && O1=1
    O2=$(( DURACION * 11 / 20 ));    [ "$O2" -le "$O1" ] && O2=$(( O1 + 1 ))
    O3=$(( DURACION * 17 / 20 ));    [ "$O3" -le "$O2" ] && O3=$(( O2 + 1 ))
    [ "$O1" -ge "$DURACION" ] && O1=$(( DURACION - 1 ))
    [ "$O2" -ge "$DURACION" ] && O2=$(( DURACION - 1 ))
    [ "$O3" -ge "$DURACION" ] && O3=$(( DURACION - 1 ))
    NFRAMES=$(( DURACION * 15 ))
    FILTRO_P="fps=15,scale=$TAMANO:$TAMANO:force_original_aspect_ratio=increase,crop=$TAMANO:$TAMANO"
    PROBE="$DIR/probe"
    mkdir -p "$PROBE" 2>/dev/null || return 1
    : > "$PROBE/predicciones"
    # Anclas: la calidad base, la mínima del perfil y 9 (el suelo de la
    # escalera). Así la recta baja 54→9 no se extrapola desde 54/68, que
    # sobreestimaba el tamaño y hacía que el predictor no eligiera nada.
    for Q in "$Q_BASE" "$Q_MIN" 9; do
        [ -n "$Q" ] || continue
        (
            for PAR in 1 2 3; do
                case "$PAR" in
                    1) OFF="$O1" ;;
                    2) OFF="$O2" ;;
                    *) OFF="$O3" ;;
                esac
                if [ -n "$INICIO" ]; then
                    nice -n 19 "$FFM" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
                        -ss "$((INICIO + OFF))" -t 1 -i "$ENTRADA" -an -vf "$FILTRO_P" \
                        -c:v libwebp_anim -quality "$Q" -loop 0 -f webp \
                        "$PROBE/q$Q.s$PAR.webp" >/dev/null 2>&1
                else
                    nice -n 19 "$FFM" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
                        -ss "$OFF" -t 1 -i "$ENTRADA" -an -vf "$FILTRO_P" \
                        -c:v libwebp_anim -quality "$Q" -loop 0 -f webp \
                        "$PROBE/q$Q.s$PAR.webp" >/dev/null 2>&1
                fi
            done
            if [ -n "$INICIO" ]; then
                nice -n 19 "$FFM" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
                    -ss "$INICIO" -i "$ENTRADA" -frames:v 1 -an -vf "$FILTRO_P" \
                    -c:v libwebp -quality "$Q" -f webp \
                    "$PROBE/q$Q.key.webp" >/dev/null 2>&1
            else
                nice -n 19 "$FFM" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
                    -i "$ENTRADA" -frames:v 1 -an -vf "$FILTRO_P" \
                    -c:v libwebp -quality "$Q" -f webp \
                    "$PROBE/q$Q.key.webp" >/dev/null 2>&1
            fi
        ) &
    done
    wait
    for Q in "$Q_BASE" "$Q_MIN" 9; do
        [ -n "$Q" ] || continue
        S1="$(stat -c %s "$PROBE/q$Q.s1.webp" 2>/dev/null || echo 0)"
        S2="$(stat -c %s "$PROBE/q$Q.s2.webp" 2>/dev/null || echo 0)"
        S3="$(stat -c %s "$PROBE/q$Q.s3.webp" 2>/dev/null || echo 0)"
        KS="$(stat -c %s "$PROBE/q$Q.key.webp" 2>/dev/null || echo 0)"
        case "$S1$S2$S3$KS" in *[!0-9]*|'') continue ;; esac
        [ "$S1" -gt 0 ] && [ "$S2" -gt 0 ] && [ "$S3" -gt 0 ] && [ "$KS" -gt 0 ] || continue
        PRED="$(awk -v s1="$S1" -v s2="$S2" -v s3="$S3" -v k="$KS" -v n="$NFRAMES" \
            'BEGIN {
                d1 = (s1 - k) / 14; d2 = (s2 - k) / 14; d3 = (s3 - k) / 14;
                if (d1 < 0) d1 = 0;
                if (d2 < 0) d2 = 0;
                if (d3 < 0) d3 = 0;
                d = (d1 + d2 + d3) / 3;
                printf "%d", k + (n - 1) * d
            }')"
        case "$PRED" in ''|*[!0-9]*) continue ;; esac
        [ "$PRED" -gt 0 ] && printf '%s %s\n' "$Q" "$PRED" >> "$PROBE/predicciones"
        [ -n "${STICKER_PERFIL:-}" ] && printf '%s Q=%s s1=%s s2=%s s3=%s key=%s pred=%s\n' \
            "$(date +%H:%M:%S)" "$Q" "$S1" "$S2" "$S3" "$KS" "$PRED" \
            >> "$REGISTROS/predictor.log" 2>/dev/null
    done
    # Elige el primer candidato de la escalera (en su orden de preferencia)
    # cuya estimación cabe. La calidad se interpola entre las anclas y el
    # tamaño se escala linealmente con los FPS y con el área del lienzo, lo
    # que permite predecir los escalones de 12/10 fps sin codificarlos.
    Q_PRED="$(awk -v lim="$LIMITE" -v esc="$ESCALERA" -v tam="$TAMANO" '
        { Q[++n] = $1; P[++m] = $2 }
        END {
            if (n == 0) exit
            for (i = 2; i <= n; i++) {
                q = Q[i]; p = P[i]; j = i - 1
                while (j >= 1 && Q[j] > q) { Q[j+1] = Q[j]; P[j+1] = P[j]; j-- }
                Q[j+1] = q; P[j+1] = p
            }
            target = lim * 1.10
            k = split(esc, C, " ")
            for (i = 1; i <= k; i++) {
                if (C[i] == "") continue
                split(C[i], D, ":")
                side = D[1] + 0; fps = D[2] + 0; q = D[3] + 0
                if (q <= Q[1]) {
                    q1 = Q[1]; p1 = P[1]
                    q2 = (n > 1 ? Q[2] : Q[1]); p2 = (n > 1 ? P[2] : P[1])
                } else if (q >= Q[n]) {
                    q1 = (n > 1 ? Q[n-1] : Q[n]); p1 = (n > 1 ? P[n-1] : P[n])
                    q2 = Q[n]; p2 = P[n]
                } else {
                    for (j = 1; j < n; j++)
                        if (q >= Q[j] && q <= Q[j+1]) {
                            q1 = Q[j]; p1 = P[j]; q2 = Q[j+1]; p2 = P[j+1]; break
                        }
                }
                if (q2 == q1) pr = p1
                else pr = p1 + (p2 - p1) * (q - q1) / (q2 - q1)
                if (side > 0 && fps > 0)
                    pr = pr * (fps / 15) * (side / tam) * (side / tam)
                if (pr > 0) lastp = pr
                if (best == "" && pr > 0 && pr <= target) {
                    best = C[i]; bestp = pr
                }
            }
            if (best != "") printf "%s %d %d", best, bestp, lastp
            else printf "none 0 %d", lastp
        }' "$PROBE/predicciones" 2>/dev/null)"
    [ -n "${STICKER_PERFIL:-}" ] && printf '%s elegido=%s limite=%s objetivo=%s\n' \
        "$(date +%H:%M:%S)" "${Q_PRED:-ninguno}" "$LIMITE" \
        "$(awk "BEGIN{printf \"%.0f\", $LIMITE*1.10}")" \
        >> "$REGISTROS/predictor.log" 2>/dev/null
    [ -n "$Q_PRED" ] || return 1
    printf '%s\n' "$Q_PRED"
    return 0
}

generar_webp() {
    local ENTRADA SALIDA DURACION TAMANO CALIDAD SOBRESCRIBIR INICIO
    local LIMITE PERFIL Q_BASE Q_MIN Q_MED DURACION_N CANDIDATOS
    local CLAVE_WEBP DIR TOTAL_CAND JOBS I ELEGIDO PRIMERO W PIDS
    local CAND SIDE RESTO FPS Q FILTRO P FPID J META EST BYTES F T_INICIO
    local Q_PRED PRED_BYTES PREDICCION NUEVO PRED_FILE PRED_DIR PRED_PID
    local PRED_USADA PIDS_PRED PID J_PRED NOFIT_PRED LAST_PRED
    local CAND_PRED PSIDE PFPS PREST EST_PRED BYTES_PRED NUEVA N ENCONTRADO
    ENTRADA="$1"
    SALIDA="$2"
    DURACION="$3"
    TAMANO="$4"
    CALIDAD="$5"
    SOBRESCRIBIR="$6"
    INICIO="$7"

    perfil_marca "generar_webp inicio"
    comprobar_destino "$SALIDA" "$SOBRESCRIBIR" || return $?

    case "$TAMANO" in
        ''|*[!0-9]*) TAMANO=512 ;;
    esac
    LIMITE="${LIMITE_WEBP_BYTES:-$MAX_WEBP_BYTES}"
    case "$LIMITE" in
        ''|*[!0-9]*) LIMITE=$MAX_WEBP_BYTES ;;
    esac
    PERFIL="$(perfil_webp "$CALIDAD")"
    case "$PERFIL" in
        rapido)         Q_BASE=72; Q_MIN=46 ;;
        maxima)         Q_BASE=88; Q_MIN=64 ;;
        compatibilidad) Q_BASE=74; Q_MIN=42 ;;
        *)              Q_BASE=82; Q_MIN=54 ;;
    esac
    Q_MED=$(( (Q_BASE + Q_MIN) / 2 ))

    case "$DURACION" in
        ''|*[!0-9]*) DURACION_N=10 ;;
        *) DURACION_N="$DURACION" ;;
    esac

    # Escalera de candidatos. En 1–10 s se mantiene 15 fps y se baja la
    # calidad; en 20/30 s también se mantiene 15 fps y se baja la calidad
    # (hasta 9) para enviar el clip completo. Solo si ni así cupiera se
    # probaría 12/10 fps, con aviso explícito. Nunca se trunca ni se divide.
    CANDIDATOS=""
    if [ "$DURACION_N" -le 10 ]; then
        if [ "$PERFIL" = "rapido" ]; then
            # Perfil RÁPIDO: pocos intentos, empezando en 12 fps. Si no cabe,
            # se agota antes y se informa; nunca se trunca el clip.
            CANDIDATOS=" $TAMANO:12:$Q_BASE $TAMANO:10:$Q_MED"
            CANDIDATOS="$CANDIDATOS $TAMANO:8:$Q_MIN $TAMANO:6:$Q_MIN"
        else
            for Q in "$Q_BASE" "$Q_MED" "$Q_MIN"; do
                CANDIDATOS="$CANDIDATOS $TAMANO:15:$Q"
            done
            # Si las tres calidades base no caben, se sigue bajando la calidad
            # a 15 fps antes de sacrificar fotogramas por segundo. Esto vale
            # tanto para el sticker animado sin audio (500 KB) como para el
            # sound sticker (hasta 950 KB): antes, un clip de mucho movimiento
            # podía fallar aunque una calidad menor a 15 fps sí cupiera.
            for Q in 44 34 26 20 15 12 9; do
                [ "$Q" -lt "$Q_MIN" ] && CANDIDATOS="$CANDIDATOS $TAMANO:15:$Q"
            done
            # Últimos recursos: menos FPS antes que truncar el clip. A 10 s
            # y 500 KB un vídeo de mucho movimiento puede necesitar 8 fps;
            # sin estos escalones el motor se rendía aunque sí cupiera.
            CANDIDATOS="$CANDIDATOS $TAMANO:12:$Q_MED $TAMANO:12:$Q_MIN"
            CANDIDATOS="$CANDIDATOS $TAMANO:10:$Q_MIN $TAMANO:10:9 $TAMANO:8:9"
        fi
        printf 'Generando animación WebP %s×%s · perfil %s · %s s\n' \
            "$TAMANO" "$TAMANO" "$PERFIL" "$DURACION_N"
    elif [ "$PERFIL" = "rapido" ]; then
        if [ "$DURACION_N" -gt 20 ]; then
            FPS_BASE=6; FPS_ALT=5
        else
            FPS_BASE=8; FPS_ALT=6
        fi
        CANDIDATOS=" $TAMANO:$FPS_BASE:$Q_BASE $TAMANO:$FPS_ALT:$Q_MED"
        if [ "$TAMANO" -ge 448 ]; then
            CANDIDATOS="$CANDIDATOS 448:$FPS_ALT:$Q_MIN"
        fi
        if [ "$TAMANO" -ge 384 ]; then
            CANDIDATOS="$CANDIDATOS 384:$FPS_ALT:$Q_MIN"
        fi
        printf 'Generando animación WebP · perfil %s · %s s · límite %.0f KB\n' \
            "$PERFIL" "$DURACION_N" "$(awk "BEGIN{print $LIMITE/1024}")"
    else
        # 20/30 s con el MISMO FPS que el par de 10 s (15 fps). El clip se
        # envía completo: el límite de tamaño se cumple bajando la calidad,
        # no los FPS ni la resolución. La escalera llega hasta calidad 9; si
        # aun así no cupiera, se prueba 12/10 fps con aviso explícito (nunca
        # se trunca ni se divide el vídeo).
        case "$PERFIL" in
            maxima)         CALIDADES="88 76 64 52 40 30 22 16 12 9" ;;
            compatibilidad) CALIDADES="74 60 46 34 26 20 15 12 9" ;;
            *)              CALIDADES="82 68 54 44 34 26 20 15 12 9" ;;
        esac
        for Q in $CALIDADES; do
            CANDIDATOS="$CANDIDATOS $TAMANO:15:$Q"
        done
        CANDIDATOS="$CANDIDATOS $TAMANO:12:9 $TAMANO:10:9"
        # Solo para el sticker animado sin audio (500 KB): 30 s completos a
        # 512×512 pueden exigir 8/6 fps. Se avisa al usuario; nunca se trunca.
        if [ "$LIMITE" -le "$MAX_WEBP_BYTES" ]; then
            CANDIDATOS="$CANDIDATOS $TAMANO:8:9 $TAMANO:6:9"
        fi
        printf 'Generando animación WebP · perfil %s · %s s · 15 fps · límite %.0f KB\n' \
            "$PERFIL" "$DURACION_N" "$(awk "BEGIN{print $LIMITE/1024}")"
    fi

    # Caché de WebP: misma entrada, duración, resolución, perfil, inicio y
    # límite. Se verifica el SHA-256 antes de reutilizar. STICKER_SIN_CACHE=1
    # desactiva esta ruta para forzar una generación real.
    CLAVE_WEBP=""
    if [ -z "${STICKER_SIN_CACHE:-}" ]; then
        CLAVE_WEBP="$(clave_cache_webp "$ENTRADA" "$DURACION" "$TAMANO" \
            "$PERFIL" "${INICIO:-}" "$LIMITE" 2>/dev/null)"
        if [ -n "$CLAVE_WEBP" ] && cache_webp_recuperar "$CLAVE_WEBP" "$SALIDA"; then
            printf '  WebP reutilizado de caché (%s).\n' "$CLAVE_WEBP"
            recordar_ultimo "$SALIDA"
            registrar "webp cache $ENTRADA -> $SALIDA"
            return $SALIDA_OK
        fi
    fi

    perfil_marca "generar_webp antes_tarea"
    DIR="$TAREAS/$(nueva_tarea "webp $ENTRADA")"
    printf '%s\n' "$$" > "$DIR/pid"
    : > "$DIR/pids"
    printf '%s\n' $CANDIDATOS > "$DIR/candidatos"
    TOTAL_CAND="$(wc -l < "$DIR/candidatos" 2>/dev/null | tr -d ' ')"
    case "$TOTAL_CAND" in ''|*[!0-9]*) TOTAL_CAND=0 ;; esac
    [ "$TOTAL_CAND" -gt 0 ] || {
        error "No hay candidatos de codificación."
        return $SALIDA_OPERACION
    }
    JOBS="$(trabajos_webp)"
    [ "$JOBS" -gt "$TOTAL_CAND" ] && JOBS="$TOTAL_CAND"
    [ "$JOBS" -lt 1 ] && JOBS=1
    TOTAL_OLEADAS=$(( (TOTAL_CAND + JOBS - 1) / JOBS ))
    T_INICIO="$(marca_ms)"
    perfil_marca "generar_webp wave_inicio $TOTAL_CAND/$JOBS"
    printf '  %s candidato(s) · hasta %s en paralelo\n' "$TOTAL_CAND" "$JOBS"

    # Predictor. Sondea 1 s en tres puntos del clip para estimar el tamaño
    # del WebP completo y, en segundo plano, codifica el candidato estimado
    # y el siguiente escalón (respaldo si la estimación se queda corta).
    # Corre a la vez que la primera oleada:
    # si esa ya cabe, no cuesta tiempo; si no cabe, la siguiente oleada no
    # se ejecuta y se usa directamente el candidato que haya cabido.
    PRED_FILE="$DIR/prediccion.txt"
    PRED_DIR="$DIR/prediccion"
    PRED_PID=""
    PRED_USADA=0
    : > "$PRED_FILE"
    : > "$PRED_DIR.lista"
    if [ "$PERFIL" != "rapido" ] && [ "$DURACION_N" -ge 8 ]; then
        (
            PREDICCION="$(predecir_calidad_webp "$ENTRADA" "$DURACION_N" \
                "$TAMANO" "${INICIO:-}" "$LIMITE" "$DIR" \
                "$Q_BASE" "$Q_MED" "$Q_MIN" "$CANDIDATOS" 2>/dev/null)"
            printf '%s\n' "$PREDICCION" > "$PRED_FILE"
            CAND_PRED="$(printf '%s\n' "$PREDICCION" | awk '{print $1}')"
            LAST_PRED="$(printf '%s\n' "$PREDICCION" | awk '{print $3}')"
            case "$LAST_PRED" in ''|*[!0-9]*) LAST_PRED=0 ;; esac
            # Si ni el candidato más permisivo de la escalera cabe según la
            # estimación (con un 25 % de holgura), no tiene sentido gastar
            # una oleada completa: se marca para abortar en la siguiente.
            if [ "$CAND_PRED" = "none" ] && [ "$LAST_PRED" -gt 0 ] && \
               [ "$LAST_PRED" -gt "$((LIMITE * 5 / 4))" ]; then
                printf '%s\n' "$LAST_PRED" > "$DIR/nofit"
            fi
            case "$CAND_PRED" in ''|*[!0-9:]*) exit 0 ;; esac
            # Candidato estimado y el siguiente escalón de la escalera.
            N=0
            ENCONTRADO=0
            for CAND in $CANDIDATOS; do
                if [ "$CAND" = "$CAND_PRED" ]; then ENCONTRADO=1; fi
                if [ "$ENCONTRADO" = "1" ] && [ "$N" -lt 2 ]; then
                    printf '%s\n' "$CAND" >> "$PRED_DIR.lista"
                    N=$((N + 1))
                fi
            done
            if [ "$ENCONTRADO" = "0" ]; then
                printf '%s\n' "$CAND_PRED" >> "$PRED_DIR.lista"
            fi
            N="$(wc -l < "$PRED_DIR.lista" 2>/dev/null | tr -d ' ')"
            case "$N" in ''|*[!0-9]*) N=0 ;; esac
            J=0
            while IFS= read -r CAND; do
                [ -n "$CAND" ] || continue
                PSIDE="${CAND%%:*}"; PREST="${CAND#*:}"
                PFPS="${PREST%%:*}"; PQ="${PREST#*:}"
                P_FILTRO="fps=$PFPS,scale=$PSIDE:$PSIDE:force_original_aspect_ratio=increase,crop=$PSIDE:$PSIDE"
                if [ -n "$INICIO" ]; then
                    nice -n 19 "$FFM" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
                        -ss "$INICIO" -t "$DURACION" -i "$ENTRADA" -an -vf "$P_FILTRO" \
                        -c:v libwebp_anim -quality "$PQ" -loop 0 -f webp \
                        "$PRED_DIR.$J.webp" >/dev/null 2>&1 &
                else
                    nice -n 19 "$FFM" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
                        -t "$DURACION" -i "$ENTRADA" -an -vf "$P_FILTRO" \
                        -c:v libwebp_anim -quality "$PQ" -loop 0 -f webp \
                        "$PRED_DIR.$J.webp" >/dev/null 2>&1 &
                fi
                echo $! >> "$PRED_DIR.pids"
                J=$((J + 1))
            done < "$PRED_DIR.lista"
            # Espera a las codificaciones previstas y guarda su estado.
            J=0
            while [ "$J" -lt "$N" ]; do
                PID="$(sed -n "$((J + 1))p" "$PRED_DIR.pids" 2>/dev/null)"
                if [ -n "$PID" ]; then
                    wait "$PID" 2>/dev/null
                    echo "$?" > "$PRED_DIR.$J.status"
                fi
                J=$((J + 1))
            done
            printf 'listo\n' > "$PRED_DIR.fin"
        ) >/dev/null 2>&1 &
        PRED_PID=$!
    fi

    I=0
    ELEGIDO=""
    NOFIT_PRED=""
    while [ "$I" -lt "$TOTAL_CAND" ] && [ -z "$ELEGIDO" ]; do
        # El predictor puede haber concluido que ni el último escalón cabe.
        # En ese caso no se gasta otra oleada: se aborta con el motivo.
        if [ -z "$NOFIT_PRED" ] && [ -f "$DIR/nofit" ]; then
            NOFIT_PRED="$(cat "$DIR/nofit" 2>/dev/null)"
            case "$NOFIT_PRED" in ''|*[!0-9]*) NOFIT_PRED=0 ;; esac
            if [ "$NOFIT_PRED" -gt 0 ]; then
                break
            fi
        fi
        PRIMERO=$((I + 1))
        W=0
        PIDS=""
        while [ "$W" -lt "$JOBS" ] && [ "$I" -lt "$TOTAL_CAND" ]; do
            I=$((I + 1))
            CAND="$(sed -n "${I}p" "$DIR/candidatos")"
            SIDE="${CAND%%:*}"
            RESTO="${CAND#*:}"
            FPS="${RESTO%%:*}"
            Q="${RESTO#*:}"
            printf '%s %s %s\n' "$SIDE" "$FPS" "$Q" > "$DIR/cand.$I.meta"
            FILTRO="fps=$FPS,scale=${SIDE}:${SIDE}:force_original_aspect_ratio=increase,crop=${SIDE}:${SIDE}"
            (
                # Libwebp_anim no usa hilos. Se limita el decodificador y el
                # grafo de filtros para que varios candidatos no se peleen por
                # los mismos núcleos: el paralelismo real viene de los procesos.
                if [ -n "$INICIO" ]; then
                    "$FFM" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
                        -ss "$INICIO" -t "$DURACION" -i "$ENTRADA" -an -vf "$FILTRO" \
                        -c:v libwebp_anim -quality "$Q" -loop 0 -f webp \
                        "$DIR/cand.$I.webp" 2>"$DIR/cand.$I.err" &
                else
                    "$FFM" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
                        -t "$DURACION" -i "$ENTRADA" -an -vf "$FILTRO" \
                        -c:v libwebp_anim -quality "$Q" -loop 0 -f webp \
                        "$DIR/cand.$I.webp" 2>"$DIR/cand.$I.err" &
                fi
                FPID=$!
                printf '%s\n' "$FPID" >> "$DIR/pids"
                wait "$FPID"
                printf '%s\n' "$?" > "$DIR/cand.$I.status"
            ) &
            P=$!
            PIDS="$PIDS $P"
            W=$((W + 1))
        done

        for P in $PIDS; do
            wait "$P"
        done
        OLEADA=$(( (PRIMERO + JOBS - 1) / JOBS ))
        printf '  [%ss] oleada %s/%s completada\n' \
            "$(( ($(marca_ms) - T_INICIO) / 1000 ))" "$OLEADA" "$TOTAL_OLEADAS"
        perfil_marca "generar_webp wave_fin"
        if [ "$(cat "$DIR/estado" 2>/dev/null)" = "cancelada" ]; then
            for P in $PIDS; do
                kill -TERM "$P" 2>/dev/null
            done
            printf 'cancelada\n' > "$DIR/estado"
            rm -f "$DIR"/cand.*.webp "$DIR"/cand.*.err 2>/dev/null
            rm -rf "$DIR/probe" 2>/dev/null
            printf 'Operación cancelada.\n'
            registrar "tarea cancelada $(basename "$DIR")"
            return $SALIDA_CANCELADA
        fi

        J="$PRIMERO"
        while [ "$J" -le "$I" ]; do
            META="$(cat "$DIR/cand.$J.meta" 2>/dev/null)"
            SIDE="${META%% *}"
            RESTO="${META#* }"
            FPS="${RESTO%% *}"
            Q="${RESTO#* }"
            EST="$(cat "$DIR/cand.$J.status" 2>/dev/null)"
            BYTES="$(stat -c %s "$DIR/cand.$J.webp" 2>/dev/null || echo 0)"
            printf '  [%ss] intento %s/%s: %s×%s · %s fps · calidad %s → %s KB\n' \
                "$(( ($(marca_ms) - T_INICIO) / 1000 ))" "$J" "$TOTAL_CAND" \
                "$SIDE" "$SIDE" "$FPS" "$Q" \
                "$(awk "BEGIN{printf \"%.1f\", $BYTES/1024}")"
            if [ "$EST" = "0" ] && [ "$BYTES" -gt 0 ] && [ "$BYTES" -le "$LIMITE" ]; then
                ELEGIDO="$J"
                break
            fi
            if [ "$EST" != "0" ]; then
                aviso "El intento con calidad $Q falló (código ${EST:-?})."
                tail -n 3 "$DIR/cand.$J.err" 2>/dev/null | sed 's/^/       /' >&2
            else
                aviso "El WebP supera el límite con $SIDE×$SIDE, $FPS fps y calidad $Q."
            fi
            J=$((J + 1))
        done

        # Ninguna calidad de esta oleada cupo: usa el predictor (que llevaba
        # codificando en paralelo) antes de gastar otra oleada completa.
        # Solo se intenta una vez y solo si quedan candidatos por probar.
        if [ -z "$ELEGIDO" ] && [ "$PRED_USADA" = "0" ] && \
           [ "$I" -lt "$TOTAL_CAND" ] && [ -n "$PRED_PID" ]; then
            PRED_USADA=1
            wait "$PRED_PID" 2>/dev/null
            if [ -f "$PRED_DIR.fin" ]; then
                PRED_BYTES="$(awk '{print $2}' "$PRED_FILE" 2>/dev/null)"
                case "$PRED_BYTES" in ''|*[!0-9]*) PRED_BYTES=0 ;; esac
                J=0
                while IFS= read -r CAND_PRED; do
                    [ -n "$CAND_PRED" ] || { J=$((J + 1)); continue; }
                    EST_PRED="$(cat "$PRED_DIR.$J.status" 2>/dev/null)"
                    BYTES_PRED="$(stat -c %s "$PRED_DIR.$J.webp" 2>/dev/null || echo 0)"
                    if [ "$EST_PRED" = "0" ] && [ "$BYTES_PRED" -gt 0 ] && \
                       [ "$BYTES_PRED" -le "$LIMITE" ]; then
                        I=$((I + 1))
                        TOTAL_CAND=$I
                        mv -f "$PRED_DIR.$J.webp" "$DIR/cand.$I.webp" 2>/dev/null
                        PSIDE="${CAND_PRED%%:*}"; PREST="${CAND_PRED#*:}"
                        PFPS="${PREST%%:*}"; Q_PRED="${PREST#*:}"
                        printf '%s %s %s\n' "$PSIDE" "$PFPS" "$Q_PRED" > "$DIR/cand.$I.meta"
                        printf '0\n' > "$DIR/cand.$I.status"
                        ELEGIDO="$I"
                        printf '  [%ss] predictor: %s×%s · %s fps · calidad %s → %s KB\n' \
                            "$(( ($(marca_ms) - T_INICIO) / 1000 ))" \
                            "$PSIDE" "$PSIDE" "$PFPS" "$Q_PRED" \
                            "$(awk "BEGIN{printf \"%.1f\", $BYTES_PRED/1024}")"
                        perfil_marca "generar_webp predictor $CAND_PRED pred=$PRED_BYTES real=$BYTES_PRED"
                        break
                    fi
                    aviso "La estimación $CAND_PRED no cupo ($(awk "BEGIN{printf \"%.1f\", $BYTES_PRED/1024}") KB)."
                    J=$((J + 1))
                done < "$PRED_DIR.lista"
            fi
        fi
    done

    if [ -z "$ELEGIDO" ]; then
        rm -f "$SALIDA"
        printf 'terminada\n' > "$DIR/estado"
        rm -f "$DIR"/cand.*.webp "$DIR"/cand.*.err "$DIR"/prediccion.*.webp 2>/dev/null
        rm -rf "$DIR/probe" 2>/dev/null
        error "No se pudo generar un WebP de ${DURACION_N} s dentro del límite ($(awk "BEGIN{printf \"%.0f\", $LIMITE/1024}") KB)."
        if [ -n "$NOFIT_PRED" ] && [ "$NOFIT_PRED" -gt 0 ]; then
            printf '       Estimación: ni el escalón más bajo cabe (%s KB para %s s).\n' \
                "$(awk "BEGIN{printf \"%.0f\", $NOFIT_PRED/1024}")" "$DURACION_N" >&2
        fi
        printf '       Prueba los perfiles «rapido» o «compatibilidad», un clip más corto o menos --duracion.\n' >&2
        return $SALIDA_OPERACION
    fi

    META="$(cat "$DIR/cand.$ELEGIDO.meta" 2>/dev/null)"
    SIDE="${META%% *}"
    RESTO="${META#* }"
    FPS="${RESTO%% *}"
    Q="${RESTO#* }"
    BYTES="$(stat -c %s "$DIR/cand.$ELEGIDO.webp" 2>/dev/null || echo 0)"
    mv -f "$DIR/cand.$ELEGIDO.webp" "$SALIDA" 2>/dev/null || {
        error "No se pudo mover el WebP elegido a su destino."
        printf '       %s\n' "$SALIDA" >&2
        return $SALIDA_OPERACION
    }
    printf '  elegido: %s×%s · %s fps · calidad %s · %s KB\n' \
        "$SIDE" "$SIDE" "$FPS" "$Q" "$(awk "BEGIN{printf \"%.1f\", $BYTES/1024}")"
    # Duración exacta: reescribir las duraciones ANMF con fronteras
    # acumuladas hasta el objetivo nominal (libwebp truncaba por
    # fotograma y un sticker de 5 s podía sumar 4950 ms). Solo si la
    # fuente cubría el segmento (suma a menos de 1 s del objetivo); un
    # segmento final realmente corto conserva su duración real.
    ajustar_duracion_exacta_webp "$SALIDA" $((DURACION_N * 1000)) || true
    BYTES="$(stat -c %s "$SALIDA" 2>/dev/null || echo "$BYTES")"
    if [ "$DURACION_N" -gt 10 ] && [ "$FPS" != "15" ]; then
        aviso "No cupo a 15 fps dentro del límite; se usa $FPS fps para enviar los ${DURACION_N} s completos sin truncar."
    fi
    if [ "$Q" -lt 30 ]; then
        aviso "Calidad $Q: ${DURACION_N} s a ${FPS} fps exigen compresión alta para caber en el límite; el movimiento se conserva completo, la nitidez baja."
    fi
    recordar_ultimo "$SALIDA"
    printf 'completada\n' > "$DIR/estado"
    perfil_marca "generar_webp elegido $BYTES Q$Q $FPS"
    rm -f "$DIR"/cand.*.webp "$DIR"/cand.*.err "$DIR"/prediccion.*.webp 2>/dev/null
    rm -rf "$DIR/probe" 2>/dev/null
    if [ -n "$CLAVE_WEBP" ]; then
        cache_webp_guardar "$CLAVE_WEBP" "$SALIDA" >/dev/null 2>&1
        cache_limpiar >/dev/null 2>&1
    fi
    registrar "webp $ENTRADA -> $SALIDA ($BYTES bytes, $FPS fps, Q$Q)"
    return $SALIDA_OK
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
    if [ "$1" -gt 30 ]; then
        error "La duración máxima admitida es 30 segundos."
        return $SALIDA_USO
    fi
    if [ "$1" -lt 1 ]; then
        error "La duración debe ser al menos 1 segundo."
        return $SALIDA_USO
    fi
    if [ "$1" -gt 10 ]; then
        aviso "Duración de $1 s: 20/30 s es un modo EXPERIMENTAL. WhatsApp puede reproducir solo los primeros 10 s o rechazar el sonido; se probará el archivo completo antes de darlo por válido."
    fi
    return 0
}

# ---------------------------------------------------------------------------
# Creación del par sound sticker (WebP + OGG/Opus)
# ---------------------------------------------------------------------------

# Codifica el Ogg/Opus del par. La duración puede ser la solicitada (ruta
# paralela) o la duración real de la animación (reajuste final). Escribe el PID
# de FFmpeg para que «audio cancelar» pueda terminar también este proceso.
generar_ogg() {
    local DESTINO DUR INI FUENTE VID BIN TDIR A
    DESTINO="$1"; DUR="$2"; INI="$3"; FUENTE="$4"; VID="$5"; BIN="$6"; TDIR="$7"
    if [ -n "$INI" ] && [ "$FUENTE" = "$VID" ]; then
        "$BIN" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
            -ss "$INI" -i "$FUENTE" -vn -map 0:a:0 -af apad \
            -t "$DUR" -c:a libopus -b:a 96k -ar 48000 -ac 1 \
            -f ogg "$DESTINO" 2>"$TDIR/err" &
    else
        "$BIN" -hide_banner -nostdin -y -threads 1 -filter_threads 1 \
            -i "$FUENTE" -vn -map 0:a:0 -af apad \
            -t "$DUR" -c:a libopus -b:a 96k -ar 48000 -ac 1 \
            -f ogg "$DESTINO" 2>"$TDIR/err" &
    fi
    A=$!
    printf '%s\n' "$A" > "$TDIR/pids"
    wait "$A"
    return $?
}

audio_crear() {
    local VIDEO AUDIO DURACION DESTINO_DIR SOBRESCRIBIR CALIDAD TAMANO INICIO BASE_SALIDA
    local FUENTE_AUDIO TIPOS_VIDEO TIENE_VIDEO TIENE_AUDIO_FUENTE TIPOS_AUDIO
    local BASE WEBP OGG CLAVE_PAR AUDIO_TAREA AUDIO_PID APID WEBP_OK EST_WEBP
    local LIMITE_ANTERIOR EST_AUDIO DURACION_AUDIO INFO_OGG CODEC_AUDIO SR_AUDIO
    local CANALES_AUDIO DURACION_OGG DESFASE TMP_OGG
    VIDEO="$1"
    AUDIO="$2"
    DURACION="$3"
    DESTINO_DIR="$4"
    SOBRESCRIBIR="$5"
    CALIDAD="$6"
    TAMANO="$7"
    INICIO="$8"
    BASE_SALIDA="$9"
    perfil_marca "audio_crear inicio"
    cargar_ffmpeg || return $?
    perfil_marca "audio_crear ffmpeg"
    exigir_archivo "$VIDEO" || return $?
    [ -n "$AUDIO" ] && { exigir_archivo "$AUDIO" || return $?; }
    validar_duracion "$DURACION" || return $?

    FUENTE_AUDIO="$VIDEO"
    [ -n "$AUDIO" ] && FUENTE_AUDIO="$AUDIO"

    # Una sola inspección del contenedor: tipos de pista del vídeo y presencia
    # de audio en la fuente elegida. Antes se lanzaban dos FFprobe separados.
    TIPOS_VIDEO="$("$FFP" -v error -show_entries stream=codec_type         -of default=nw=1:nk=1 "$VIDEO" 2>/dev/null)"
    TIENE_VIDEO=0
    case "$TIPOS_VIDEO" in *video*) TIENE_VIDEO=1 ;; esac
    TIENE_AUDIO_FUENTE=0
    if [ "$FUENTE_AUDIO" = "$VIDEO" ]; then
        case "$TIPOS_VIDEO" in *audio*) TIENE_AUDIO_FUENTE=1 ;; esac
    else
        TIPOS_AUDIO="$("$FFP" -v error -show_entries stream=codec_type             -of default=nw=1:nk=1 "$FUENTE_AUDIO" 2>/dev/null)"
        case "$TIPOS_AUDIO" in *audio*) TIENE_AUDIO_FUENTE=1 ;; esac
    fi
    if [ "$TIENE_AUDIO_FUENTE" != "1" ]; then
        error "El archivo no contiene pista de audio."
        printf '       Indica otra fuente con --audio.\n' >&2
        return $SALIDA_OPERACION
    fi

    # Política de duración EXPLÍCITA: el par siempre mide lo mismo que la
    # animación. Si la fuente de audio es más corta se rellena con SILENCIO
    # (nunca se repite); si es más larga se RECORTA. La decisión se anuncia
    # antes de codificar para que nunca sea un ajuste silencioso.
    DUR_FUENTE_AUDIO="$("$FFP" -v error -show_entries format=duration \
        -of default=nw=1:nk=1 "$FUENTE_AUDIO" 2>/dev/null)"
    case "$DUR_FUENTE_AUDIO" in ''|N/A|*[!0-9.]*) DUR_FUENTE_AUDIO="" ;; esac
    if [ -n "$DUR_FUENTE_AUDIO" ]; then
        if [ "$FUENTE_AUDIO" = "$VIDEO" ] && [ -n "$INICIO" ]; then
            DISPONIBLE_AUDIO="$(awk -v t="$DUR_FUENTE_AUDIO" -v i="$INICIO" \
                'BEGIN { d = t - i; if (d < 0) d = 0; printf "%.3f", d }')"
        else
            DISPONIBLE_AUDIO="$DUR_FUENTE_AUDIO"
        fi
        if awk -v d="$DISPONIBLE_AUDIO" -v n="$DURACION" \
            'BEGIN { exit !(d + 0.15 < n) }'; then
            printf 'Política de audio: la fuente dispone de %s s y la animación dura %s s; se rellena con SILENCIO (sin repetir).\n' \
                "$DISPONIBLE_AUDIO" "$DURACION"
        elif awk -v d="$DISPONIBLE_AUDIO" -v n="$DURACION" \
            'BEGIN { exit !(d > n + 0.15) }'; then
            printf 'Política de audio: la fuente dispone de %s s y la animación dura %s s; se RECORTA el excedente.\n' \
                "$DISPONIBLE_AUDIO" "$DURACION"
        else
            printf 'Política de audio: duración de origen y animación coinciden (%s s).\n' \
                "$DURACION"
        fi
    else
        printf 'Política de audio: no se pudo leer la duración de origen; se usa la duración solicitada (%s s).\n' \
            "$DURACION"
    fi
    perfil_marca "audio_crear inspeccion"

    [ -n "$DESTINO_DIR" ] || DESTINO_DIR="$(dirname "$VIDEO")"
    mkdir -p "$DESTINO_DIR" 2>/dev/null
    BASE="${BASE_SALIDA:-$(nombre_base "$VIDEO")}"
    WEBP="$DESTINO_DIR/$BASE.webp"
    OGG="$DESTINO_DIR/$BASE.ogg"
    TAMANO="${TAMANO:-512}"

    perfil_marca "audio_crear tiene_video=$TIENE_VIDEO"

    # Comprobar los dos destinos antes de lanzar trabajo en paralelo: si uno
    # existe y no se pidió sobrescribir, no se desperdicia CPU.
    if [ "$TIENE_VIDEO" = "1" ]; then
        comprobar_destino "$WEBP" "$SOBRESCRIBIR" || return $?
    fi
    comprobar_destino "$OGG" "$SOBRESCRIBIR" || return $?
    LIMPIAR_AL_CANCELAR="$WEBP $OGG"

    # Caché del par completo (WebP + Ogg), verificada por SHA-256. Reutiliza
    # únicamente pares generados y validados por la misma versión del motor y
    # el mismo binario de FFmpeg.
    CLAVE_PAR=""
    if [ -z "${STICKER_SIN_CACHE:-}" ] && [ "$TIENE_VIDEO" = "1" ]; then
        CLAVE_PAR="$(clave_cache_par "$VIDEO" "$FUENTE_AUDIO" "$DURACION" \
            "$CALIDAD" "$TAMANO" "${INICIO:-}" "$MAX_WEBP_SOUND_BYTES" 2>/dev/null)"
        if [ -n "$CLAVE_PAR" ] && cache_par_recuperar "$CLAVE_PAR" "$WEBP" "$OGG"; then
            printf 'Caché reutilizada: %s\n' "$CLAVE_PAR"
            recordar_ultimo "$WEBP"
            registrar "audio cache $VIDEO -> $WEBP $OGG"
            return $SALIDA_OK
        fi
    fi

    # El audio Opus se prepara mientras se codifican los candidatos WebP.
    # La duración solicitada coincide con la de la animación; la diferencia
    # real es de milisegundos y se comprueba después. Si el WebP falla, se
    # cancela el audio para no dejar un Ogg huérfano.
    perfil_marca "audio_crear antes_audio"
    AUDIO_TAREA="$TAREAS/$(nueva_tarea "crear audio $VIDEO")"
    printf '%s\n' "$$" > "$AUDIO_TAREA/pid"
    (
        generar_ogg "$OGG" "$DURACION" "$INICIO" "$FUENTE_AUDIO" \
            "$VIDEO" "$FFM" "$AUDIO_TAREA"
        printf '%s\n' "$?" > "$AUDIO_TAREA/status"
    ) &
    AUDIO_PID=$!
    perfil_marca "audio_crear audio_lanzado"

    WEBP_OK=0
    EST_WEBP=0
    if [ "$TIENE_VIDEO" = "1" ]; then
        printf 'Generando WebP y audio Opus en paralelo...\n'
        # El par WebP+Ogg es un sound sticker: admite hasta 950 KB, aunque se
        # intenta primero el objetivo de 500 KB.
        LIMITE_ANTERIOR="${LIMITE_WEBP_BYTES:-}"
        LIMITE_WEBP_BYTES="${LIMITE_WEBP_BYTES:-$MAX_WEBP_SOUND_BYTES}"
        perfil_marca "audio_crear antes_webp"
        generar_webp "$VIDEO" "$WEBP" "$DURACION" "$TAMANO" "$CALIDAD" \
            "$SOBRESCRIBIR" "$INICIO"
        EST_WEBP=$?
        if [ -n "$LIMITE_ANTERIOR" ]; then
            LIMITE_WEBP_BYTES="$LIMITE_ANTERIOR"
        else
            unset LIMITE_WEBP_BYTES
        fi
        perfil_marca "audio_crear despues_webp=$EST_WEBP"
        if [ $EST_WEBP -eq 0 ]; then
            WEBP_OK=1
        else
            # El WebP no se pudo crear: no tiene sentido esperar al audio.
            APID="$(cat "$AUDIO_TAREA/pids" 2>/dev/null)"
            [ -n "$APID" ] && kill -TERM "$APID" 2>/dev/null
            wait "$AUDIO_PID" 2>/dev/null
            rm -f "$OGG"
            printf 'fallida\n' > "$AUDIO_TAREA/estado"
            return $EST_WEBP
        fi
    else
        aviso "La entrada no tiene vídeo: se creará solo el audio Opus."
    fi

    wait "$AUDIO_PID" 2>/dev/null
    perfil_marca "audio_crear audio_terminado"
    EST_AUDIO="$(cat "$AUDIO_TAREA/status" 2>/dev/null)"
    case "$EST_AUDIO" in
        ''|*[!0-9]*) EST_AUDIO=1 ;;
    esac
    if [ "$EST_AUDIO" -ne 0 ]; then
        error "FFmpeg no pudo crear el audio Opus (código $EST_AUDIO)."
        tail -n 4 "$AUDIO_TAREA/err" 2>/dev/null | sed 's/^/       /' >&2
        if [ "$WEBP_OK" = "1" ]; then
            rm -f "$WEBP"
        fi
        rm -f "$OGG"
        [ -n "$CLAVE_PAR" ] && cache_descartar "$CLAVE_PAR"
        printf 'fallida\n' > "$AUDIO_TAREA/estado"
        return $SALIDA_OPERACION
    fi
    printf 'completada\n' > "$AUDIO_TAREA/estado"

    # Política de duración: el audio se generó con la duración solicitada y
    # se contrasta con la animación real. La tolerancia estricta es 0.20 s.
    DURACION_AUDIO="$DURACION"
    if [ "$WEBP_OK" = "1" ]; then
        DURACION_AUDIO="$(duracion_webp_seg "$WEBP" 2>/dev/null)"
        perfil_marca "audio_crear duracion_webp"
        case "$DURACION_AUDIO" in
            ''|*[!0-9.]*) DURACION_AUDIO="$DURACION" ;;
        esac
        printf 'Audio en paralelo; animación real: %s s. Comprobando sincronización...\n' \
            "$DURACION_AUDIO"
    fi

    # El par sólo es válido si el contenedor es Ogg/Opus real y su duración
    # coincide con la animación. No se declara listo un audio truncado o con
    # una pista de portada incrustada.
    # Una sola llamada a FFprobe para códec, frecuencia, canales y duración
    # del Ogg. Antes se repetían cuatro sondeos para los mismos datos.
    INFO_OGG="$("$FFP" -v error -select_streams a:0 \
        -show_entries stream=codec_name,sample_rate,channels \
        -show_entries format=duration -of default=nw=1 "$OGG" 2>/dev/null)"
    CODEC_AUDIO="$(printf '%s\n' "$INFO_OGG" | sed -n 's/^codec_name=//p' | head -n 1)"
    SR_AUDIO="$(printf '%s\n' "$INFO_OGG" | sed -n 's/^sample_rate=//p' | head -n 1)"
    CANALES_AUDIO="$(printf '%s\n' "$INFO_OGG" | sed -n 's/^channels=//p' | head -n 1)"
    DURACION_OGG="$(printf '%s\n' "$INFO_OGG" | sed -n 's/^duration=//p' | head -n 1)"
    perfil_marca "audio_crear info_ogg"
    if [ "$CODEC_AUDIO" != "opus" ]; then
        error "El audio generado no es Opus real (codec: ${CODEC_AUDIO:-desconocido})."
        [ "$WEBP_OK" = "1" ] && rm -f "$WEBP"
        rm -f "$OGG"
        [ -n "$CLAVE_PAR" ] && cache_descartar "$CLAVE_PAR"
        return $SALIDA_OPERACION
    fi
    case "$DURACION_OGG" in ''|N/A|*[!0-9.]*) DURACION_OGG=0 ;; esac
    case "$DURACION_AUDIO" in ''|*[!0-9.]*) DURACION_AUDIO="$DURACION" ;; esac
    DESFASE="$(awk -v a="$DURACION_AUDIO" -v b="$DURACION_OGG" \
        'BEGIN { d = a - b; if (d < 0) d = -d; printf "%.3f", d }')"
    case "$DESFASE" in ''|*[!0-9.]*) DESFASE=0 ;; esac
    if [ "$WEBP_OK" = "1" ] && awk -v d="$DESFASE" 'BEGIN { exit !(d > 0.20) }'; then
        # La animación real es más corta que lo solicitado (por ejemplo, un
        # vídeo de 4 s con --duracion 10). Se reajusta el Ogg a la duración
        # real para que el par siga sincronizado; la ruta paralela solo se
        # usa cuando ambas duraciones coinciden.
        printf 'Alineando el audio a la animación real (%s s)...\n' "$DURACION_AUDIO"
        TMP_OGG="$OGG.tmp.$$"
        LIMPIAR_AL_CANCELAR="$WEBP $OGG $TMP_OGG"
        if generar_ogg "$TMP_OGG" "$DURACION_AUDIO" "$INICIO" "$FUENTE_AUDIO" \
            "$VIDEO" "$FFM" "$AUDIO_TAREA" && [ -s "$TMP_OGG" ]; then
            mv -f "$TMP_OGG" "$OGG" 2>/dev/null || rm -f "$TMP_OGG"
            DURACION_OGG="$(duracion_seg "$OGG")"
            case "$DURACION_OGG" in ''|N/A|*[!0-9.]*) DURACION_OGG=0 ;; esac
            DESFASE="$(awk -v a="$DURACION_AUDIO" -v b="$DURACION_OGG" \
                'BEGIN { d = a - b; if (d < 0) d = -d; printf "%.3f", d }')"
            case "$DESFASE" in ''|*[!0-9.]*) DESFASE=0 ;; esac
        else
            rm -f "$TMP_OGG"
            aviso "No se pudo reajustar el Ogg; se conserva el archivo anterior."
        fi
        if awk -v d="$DESFASE" 'BEGIN { exit !(d > 0.20) }'; then
            aviso "El Ogg dura $DURACION_OGG s y la animación $DURACION_AUDIO s (desfase ${DESFASE} s)."
            aviso "Se conserva el archivo real; revisa el par antes de enviarlo si el desfase importa."
        fi
    fi

    perfil_marca "audio_crear antes_resumen"
    printf '\nSOUND STICKER GENERADO\n'
    printf '──────────────────────\n'
    if [ "$WEBP_OK" = "1" ]; then
        printf 'WebP: %s\n' "$WEBP"
        imprimir_resumen_webp "$WEBP" "$DURACION_AUDIO"
    fi
    printf 'Audio: %s\n' "$OGG"
    printf '  Códec: %s · %s Hz · %s canal(es) · %.1f KB\n' \
        "${CODEC_AUDIO:-opus}" "${SR_AUDIO:-48000}" "${CANALES_AUDIO:-1}" \
        "$(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$OGG")/1024}")"
    if [ "$WEBP_OK" = "1" ]; then
        printf '\nComprobación: el par WebP + OGG está listo. Para publicarlo como\n'
        printf 'sound sticker nativo (campo 134) usa:\n'
        printf '  sticker whatsapp enviar-audio --webp %s --ogg %s --chat <número>\n' "$WEBP" "$OGG"
        printf 'La recepción y reproducción en otro dispositivo debe verificarse aparte.\n'
    else
        printf '\nAudio Opus listo: %s\n' "$OGG"
        printf 'No hay vídeo en la entrada, así que no se generó WebP.\n'
    fi
    if [ "$WEBP_OK" = "1" ]; then
        recordar_ultimo "$WEBP"
    else
        recordar_ultimo "$OGG"
    fi
    if [ -n "$CLAVE_PAR" ]; then
        cache_par_guardar "$CLAVE_PAR" "$WEBP" "$OGG" >/dev/null 2>&1
        cache_limpiar >/dev/null 2>&1
    fi
    perfil_marca "audio_crear fin"
    LIMPIAR_AL_CANCELAR=""
    registrar "crear sound sticker $VIDEO -> $WEBP $OGG"
    return $SALIDA_OK
}

imprimir_resumen_webp() {
    local F D
    F="$1"
    D="${2:-}"
    printf '  Tamaño: %.1f KB (objetivo 500 KB)\n' \
        "$(awk "BEGIN{printf \"%.1f\", $(stat -c %s "$F")/1024}")"
    printf '  Resolución: %s × %s px\n' "$(dato_stream v:0 width "$F")" "$(dato_stream v:0 height "$F")"
    if [ -n "$D" ]; then
        printf '  Duración: %s s (%s fps)\n' "$D" \
            "$(awk -v f="$(dato_stream v:0 avg_frame_rate "$F")" 'BEGIN { split(f,a,"/"); if (a[2]+0>0) printf "%.1f", a[1]/a[2]; else printf "%s", f }')"
    else
        printf '  Duración: %s\n' "$(duracion_mostrar "$F")"
    fi
}

# ---------------------------------------------------------------------------
# Validación e informe de calidad
# ---------------------------------------------------------------------------

resultado_actual() {
    local RUTA
    [ -f "$ULTIMO" ] || return 1
    RUTA="$(cat "$ULTIMO" 2>/dev/null)"
    [ -n "$RUTA" ] && [ -f "$RUTA" ] || return 1
    printf '%s\n' "$RUTA"
}

audio_validar() {
    cargar_ffmpeg || return $?
    if [ -n "${1:-}" ]; then
        RUTA="$1"
        if [ ! -f "$RUTA" ]; then
            error "No existe el archivo: $RUTA"
            return $SALIDA_ARCHIVO
        fi
    else
        RUTA="$(resultado_actual)" || {
            error "No hay ningún sticker generado que validar."
            printf '       Genera uno con «sticker audio crear».\n' >&2
            return $SALIDA_OPERACION
        }
    fi
    printf 'Validando: %s\n\n' "$RUTA"
    FALLOS=0

    case "$RUTA" in
        *.webp)
            BYTES="$(stat -c %s "$RUTA")"
            LIMITE_VALIDACION="$MAX_WEBP_BYTES"
            [ -f "${RUTA%.webp}.ogg" ] && LIMITE_VALIDACION="$MAX_WEBP_SOUND_BYTES"
            W="$(dato_stream v:0 width "$RUTA")"
            H="$(dato_stream v:0 height "$RUTA")"
            if [ "$BYTES" -le "$LIMITE_VALIDACION" ]; then
                printf 'OK   Tamaño %s KB ≤ %s KB\n' \
                    "$(awk "BEGIN{printf \"%.1f\", $BYTES/1024}")" \
                    "$(awk "BEGIN{printf \"%.0f\", $LIMITE_VALIDACION/1024}")"
            else
                printf 'FALLO Tamaño %s KB > %s KB\n' \
                    "$(awk "BEGIN{printf \"%.1f\", $BYTES/1024}")" \
                    "$(awk "BEGIN{printf \"%.0f\", $LIMITE_VALIDACION/1024}")"
                FALLOS=$((FALLOS + 1))
            fi
            case "$W" in ''|*[!0-9]*) W=0 ;; esac
            case "$H" in ''|*[!0-9]*) H=0 ;; esac
            if [ "$W" = "$H" ] && [ "$W" -ge 384 ] && [ "$W" -le 512 ]; then
                if [ "$W" -eq 512 ]; then
                    printf 'OK   Resolución 512×512\n'
                else
                    printf 'OK   Resolución %s×%s (cuadrada; 448/384 solo para clips experimentales de 20/30 s)\n' "$W" "$H"
                fi
            else
                printf 'FALLO Resolución %s×%s (cuadrada entre 384×384 y 512×512)\n' "$W" "$H"
                FALLOS=$((FALLOS + 1))
            fi
            FPS_RAW="$(dato_stream v:0 avg_frame_rate "$RUTA")"
            FPS_DEC="$(awk -v f="$FPS_RAW" 'BEGIN { split(f,a,"/"); if (a[2]+0>0) printf "%.3f", a[1]/a[2]; else printf "0" }')"
            if awk -v f="$FPS_DEC" 'BEGIN { exit !(f >= 4 && f <= 15) }'; then
                printf 'OK   %.1f fps (4–15 fps adaptativo)\n' "$FPS_DEC"
            else
                printf 'FALLO %s fps (debe estar entre 4 y 15)\n' "${FPS_DEC:-desconocido}"
                FALLOS=$((FALLOS + 1))
            fi
            # El par sound sticker incluye el OGG junto al WebP.
            HERMANO="${RUTA%.webp}.ogg"
            if [ -f "$HERMANO" ]; then
                printf '\nPISTA DE AUDIO DEL PAR\n'
                validar_opus "$HERMANO"
                DW="$(duracion_webp_seg "$RUTA" 2>/dev/null)"
                DO="$(duracion_seg "$HERMANO")"
                case "$DW" in ''|*[!0-9.]*) DW=0 ;; esac
                case "$DO" in ''|N/A|*[!0-9.]*) DO=0 ;; esac
                if [ "$DW" != "0" ] && [ "$DO" != "0" ]; then
                    DESFASE_PAR="$(awk -v a="$DW" -v b="$DO" 'BEGIN { d=a-b; if (d<0) d=-d; printf "%.3f", d }')"
                    if awk -v d="$DESFASE_PAR" 'BEGIN { exit !(d <= 0.25) }'; then
                        printf 'OK   Duración sincronizada: WebP %s s · Ogg %s s\n' "$DW" "$DO"
                    else
                        printf 'FALLO Desfase WebP/Ogg de %s s (máximo 0.25)\n' "$DESFASE_PAR"
                        FALLOS=$((FALLOS + 1))
                    fi
                fi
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
    # Antes cada tarea terminada salía como «inactiva completada» sin
    # encabezados y la lista crecía sin límite (decenas de filas).
    # «Inactiva» solo significaba que el proceso ya no existía, no que
    # hubiera fallado. Ahora: explicación de columnas, resumen con
    # conteos, activas siempre visibles, últimas 10 terminadas y poda
    # de completadas/canceladas antiguas (se conservan las 50 últimas).
    local IDS ID DIR PID ESTADO ACTIVIDAD INICIO COMANDO
    local TOTAL ACTIVAS COMPLETADAS CANCELADAS OTRAS MOSTRADAS PODADAS
    local CONSERVAR=50 MOSTRAR=10
    printf 'TAREAS DEL MOTOR DE AUDIO\n'
    printf '────────────────────────\n'
    printf 'Columnas:\n'
    printf '  ID        Identificador de la tarea (para «sticker audio cancelar <id>»).\n'
    printf '  ACTIVIDAD «en ejecución» si su proceso sigue vivo; «terminada» si ya no existe.\n'
    printf '  ESTADO    Resultado registrado: completada, cancelada, interrumpida…\n'
    printf '  INICIO    Cuándo empezó la tarea.\n'
    printf '  COMANDO   Qué estaba haciendo.\n\n'
    IDS="$(ls -t "$TAREAS" 2>/dev/null)"
    # Poda: solo completadas/canceladas/terminadas más allá de las 50
    # más recientes. Nunca se toca una en ejecución ni una interrumpida.
    PODADAS=0
    MOSTRADAS=0
    for ID in $IDS; do
        case "$ID" in t[0-9]*) ;; *) continue ;; esac
        DIR="$TAREAS/$ID"
        [ -d "$DIR" ] || continue
        ESTADO="$(cat "$DIR/estado" 2>/dev/null)"
        case "$ESTADO" in
            completada|cancelada|terminada)
                MOSTRADAS=$((MOSTRADAS + 1))
                if [ "$MOSTRADAS" -gt "$CONSERVAR" ]; then
                    rm -rf "$DIR" 2>/dev/null && PODADAS=$((PODADAS + 1))
                fi
                ;;
        esac
    done
    TOTAL=0; ACTIVAS=0; COMPLETADAS=0; CANCELADAS=0; OTRAS=0
    for ID in $IDS; do
        case "$ID" in t[0-9]*) ;; *) continue ;; esac
        DIR="$TAREAS/$ID"
        [ -d "$DIR" ] || continue
        TOTAL=$((TOTAL + 1))
        PID="$(cat "$DIR/pid" 2>/dev/null)"
        ESTADO="$(cat "$DIR/estado" 2>/dev/null)"
        case "$PID" in ''|*[!0-9]*) PID="" ;; esac
        if [ "$ESTADO" = "en curso" ] && [ -n "$PID" ] \
                && kill -0 "$PID" 2>/dev/null; then
            ACTIVAS=$((ACTIVAS + 1))
        else
            case "$ESTADO" in
                completada) COMPLETADAS=$((COMPLETADAS + 1)) ;;
                cancelada) CANCELADAS=$((CANCELADAS + 1)) ;;
                *) OTRAS=$((OTRAS + 1)) ;;
            esac
        fi
    done
    printf 'Resumen: %s en ejecución · %s completadas · %s canceladas · %s interrumpidas/otras · %s en total\n' \
        "$ACTIVAS" "$COMPLETADAS" "$CANCELADAS" "$OTRAS" "$TOTAL"
    if [ "$PODADAS" -gt 0 ]; then
        printf 'Se podaron %s tareas terminadas antiguas (se conservan las %s últimas).\n' \
            "$PODADAS" "$CONSERVAR"
    fi
    if [ "$TOTAL" -eq 0 ]; then
        printf '  No hay tareas registradas.\n'
        registrar "audio estado"
        return $SALIDA_OK
    fi
    printf '\n  %-18s %-12s %-13s %-19s %s\n' \
        "ID" "ACTIVIDAD" "ESTADO" "INICIO" "COMANDO"
    MOSTRADAS=0
    for ID in $IDS; do
        case "$ID" in t[0-9]*) ;; *) continue ;; esac
        DIR="$TAREAS/$ID"
        [ -d "$DIR" ] || continue
        PID="$(cat "$DIR/pid" 2>/dev/null)"
        ESTADO="$(cat "$DIR/estado" 2>/dev/null)"
        case "$PID" in ''|*[!0-9]*) PID="" ;; esac
        if [ "$ESTADO" = "en curso" ] && [ -n "$PID" ] \
                && kill -0 "$PID" 2>/dev/null; then
            ACTIVIDAD="en ejecución"
        else
            ACTIVIDAD="terminada"
            case "$ESTADO" in
                'en curso') ESTADO="interrumpida" ;;
                '') ESTADO="sin estado" ;;
            esac
            MOSTRADAS=$((MOSTRADAS + 1))
            [ "$MOSTRADAS" -gt "$MOSTRAR" ] && continue
        fi
        INICIO="$(cat "$DIR/inicio" 2>/dev/null)"
        [ -n "$INICIO" ] || INICIO="-"
        COMANDO="$(cat "$DIR/comando" 2>/dev/null)"
        [ -n "$COMANDO" ] || COMANDO="-"
        if [ "$ACTIVIDAD" = "en ejecución" ]; then
            printf '  %-18s %-12s %-13s %-19s %.40s (pid %s)\n' \
                "$ID" "$ACTIVIDAD" "$ESTADO" "$INICIO" "$COMANDO" "$PID"
        else
            printf '  %-18s %-12s %-13s %-19s %.40s\n' \
                "$ID" "$ACTIVIDAD" "$ESTADO" "$INICIO" "$COMANDO"
        fi
    done
    OTRAS=$((COMPLETADAS + CANCELADAS + OTRAS))
    if [ "$OTRAS" -gt "$MOSTRAR" ]; then
        printf '  … y %s tareas terminadas más (arriba, las %s más recientes; se conservan las %s últimas).\n' \
            "$((OTRAS - MOSTRAR))" "$MOSTRAR" "$CONSERVAR"
    fi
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
    local ID DIR PID HPID
    ID="$1"
    if [ -z "$ID" ]; then
        error "Indica el identificador de la tarea: sticker audio cancelar <id>"
        return $SALIDA_USO
    fi
    # Acepta tanto «t123» como una ruta completa; nunca concatena dos rutas.
    ID="$(printf '%s' "$ID" | sed 's#.*/##')"
    case "$ID" in
        ''|.|..) error "El identificador de tarea no es válido."; return $SALIDA_USO ;;
    esac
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
    # En generación paralela hay varios FFmpeg hijos. Se terminan todos los
    # PIDs registrados y, después, el proceso principal que espera por ellos.
    if [ -s "$DIR/pids" ]; then
        while IFS= read -r HPID; do
            case "$HPID" in
                ''|*[!0-9]*) continue ;;
            esac
            kill -TERM "$HPID" 2>/dev/null
        done < "$DIR/pids"
    fi
    kill -TERM "$PID" 2>/dev/null
    sleep 1
    if [ -s "$DIR/pids" ]; then
        while IFS= read -r HPID; do
            case "$HPID" in
                ''|*[!0-9]*) continue ;;
            esac
            kill -KILL "$HPID" 2>/dev/null
        done < "$DIR/pids"
    fi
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
    CALIDAD="equilibrado"
    TAMANO="512"
    DESTINO_DIR=""
    SOBRESCRIBIR=0
    MODALIDAD=""
    DESTINO=""
    JID=""
    RESULTADO=""
    DESTINO_NOMBRE=""
    DESTINO_TIPO=""
    ESPERAR_ENTREGA=""
    MODO=""

    while [ $# -gt 0 ]; do
        case "$1" in
            --video) VIDEO="$2"; shift 2 ;;
            --audio) AUDIO="$2"; shift 2 ;;
            --webp) WEBP="$2"; shift 2 ;;
            --ogg) OGG="$2"; shift 2 ;;
            --modo) MODO="$2"; shift 2 ;;
            --duracion) DURACION="$2"; shift 2 ;;
            --calidad) CALIDAD="$2"; shift 2 ;;
            --resolucion) TAMANO="${2%%x*}"; shift 2 ;;
            --destino) DESTINO_DIR="$2"; shift 2 ;;
            --chat) MODALIDAD="chat"; DESTINO="$2"; shift 2 ;;
            --grupo) MODALIDAD="grupo"; DESTINO="$2"; shift 2 ;;
            --jid) MODALIDAD="jid"; JID="$2"; shift 2 ;;
            --destino-nombre) DESTINO_NOMBRE="$2"; shift 2 ;;
            --destino-tipo) DESTINO_TIPO="$2"; shift 2 ;;
            --esperar-entrega) ESPERAR_ENTREGA="$2"; shift 2 ;;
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
    case "$MODO" in
        ''|separado|nativo) ;;
        *) error "--modo debe ser separado (garantizado) o nativo (experimental)."; return $SALIDA_USO ;;
    esac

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
            --jid "$JID" \
            ${MODO:+--modo "$MODO"} \
            ${DESTINO_NOMBRE:+--destino-nombre "$DESTINO_NOMBRE"} \
            ${DESTINO_TIPO:+--destino-tipo "$DESTINO_TIPO"} \
            ${ESPERAR_ENTREGA:+--esperar-entrega "$ESPERAR_ENTREGA"} \
            ${RESULTADO:+--resultado "$RESULTADO"}
    elif [ "$MODALIDAD" = "grupo" ]; then
        ejecutar_whatsapp enviar-audio --webp "$WEBP" --ogg "$OGG" \
            --grupo "$DESTINO" \
            ${MODO:+--modo "$MODO"} \
            ${DESTINO_NOMBRE:+--destino-nombre "$DESTINO_NOMBRE"} \
            ${DESTINO_TIPO:+--destino-tipo "$DESTINO_TIPO"} \
            ${ESPERAR_ENTREGA:+--esperar-entrega "$ESPERAR_ENTREGA"} \
            ${RESULTADO:+--resultado "$RESULTADO"}
    else
        ejecutar_whatsapp enviar-audio --webp "$WEBP" --ogg "$OGG" \
            --chat "$DESTINO" \
            ${MODO:+--modo "$MODO"} ${RESULTADO:+--resultado "$RESULTADO"}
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
    local VIDEO AUDIO_DIR DURACION DESTINO_DIR CALIDAD TAMANO SOBRESCRIBIR CANTIDAD
    local TOTAL N LISTA N_AUDIOS I INICIO AUDIO_I NUM T_SEG EST
    VIDEO=""
    AUDIO_DIR=""
    DURACION="5"
    DESTINO_DIR=""
    CALIDAD="equilibrado"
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
    N_AUDIOS="$(wc -l < "$LISTA" 2>/dev/null | tr -d ' ')"
    case "$N_AUDIOS" in ''|*[!0-9]*) N_AUDIOS=0 ;; esac

    if [ "$N_AUDIOS" -eq 0 ] && ! tiene_audio "$VIDEO"; then
        error "El vídeo no tiene audio y no indicaste --audio-dir."
        return $SALIDA_OPERACION
    fi
    if [ "$N_AUDIOS" -gt 0 ] && [ "$N_AUDIOS" -lt "$N" ]; then
        aviso "Hay $N_AUDIOS audios externos para $N stickers: los restantes usan el audio del vídeo."
    fi
    if [ "$N_AUDIOS" -gt "$N" ]; then
        aviso "Hay $N_AUDIOS audios externos; se usan los primeros $N para $N stickers."
    fi

    printf 'LOTE DE SOUND STICKERS\n'
    printf '──────────────────────\n'
    printf 'Vídeo: %s (%s s)\n' "$VIDEO" "$TOTAL"
    printf 'Stickers: %s · duración: %s s · audios externos: %s\n' \
        "$N" "$DURACION" "$N_AUDIOS"
    if [ "$N_AUDIOS" -eq 0 ]; then
        printf 'Fuente de audio: pista del propio vídeo (0 audios externos no significa silencio).\n'
    fi
    printf '\n'
    T_LOTE_INICIO="$(marca_ms)"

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

        T_SEG="$(marca_ms)"
        audio_crear "$VIDEO" "$AUDIO_I" "$DURACION" "$DESTINO_DIR" 1 \
            "$CALIDAD" "$TAMANO" "$INICIO" "sticker_$NUM"
        EST=$?
        if [ $EST -ne 0 ]; then
            rm -f "$LISTA"
            return $EST
        fi
        printf '  segmento %s/%s completado en %ss\n' \
            "$I" "$N" "$(( ($(marca_ms) - T_SEG) / 1000 ))"
        I=$((I + 1))
    done
    rm -f "$LISTA"

    printf '\nLOTE GENERADO\n'
    printf 'Directorio: %s\n' "$DESTINO_DIR"
    printf 'Pares: %s WebP + %s OGG/Opus\n' "$N" "$N"
    printf 'Tiempo total: %ss (%s sticker(s))\n' \
        "$(( ($(marca_ms) - T_LOTE_INICIO) / 1000 ))" "$N"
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

SP_ORDEN_ARCHIVO="$SP_DIR/orden_terminal.txt"

# Vía alternativa sin Binder: la orden se deja en un archivo del almacén
# privado y la app (terminal/servicio vivos) la recoge, la valida con el
# mismo token y escribe el estado con el nonce. Nació porque en Android 16
# «am broadcast» desde el UID de la app puede morir con
# «cmd: Failure calling service activity: Failed transaction (2147483646)»
# aunque los extras sean diminutos: el servicio activity rechaza la
# transacción y el comando quedaba en «No se pudo contactar».
sp_enviar_archivo() {
    ORDEN="$1"
    TOKEN="$(sp_token)"
    mkdir -p "$SP_DIR" 2>/dev/null || return 1
    TMP_ORDEN="$SP_ORDEN_ARCHIVO.tmp.$$"
    {
        printf 'accion=%s\n' "$ORDEN"
        printf 'orden_id=%s\n' "$SP_ORDEN_ID"
        printf 'token=%s\n' "$TOKEN"
        printf 'tiempo=%s\n' "$(date +%s 2>/dev/null)"
    } > "$TMP_ORDEN" 2>/dev/null || return 1
    chmod 600 "$TMP_ORDEN" 2>/dev/null
    mv "$TMP_ORDEN" "$SP_ORDEN_ARCHIVO" 2>/dev/null || return 1
    SP_VIA="archivo"
    return 0
}

# Diagnóstico local y honesto cuando la app no responde a la orden: se lee
# solo estado observable (segundo_plano.txt, conexion.json, daemon.pid),
# nunca credenciales. Dice exactamente qué se sabe y qué no.
sp_diagnostico_local() {
    printf 'DIAGNÓSTICO DEL SEGUNDO PLANO (local)\n'
    printf 'La aplicación no respondió a la orden; esto es lo observable\n'
    printf 'desde la terminal, sin inventar estados:\n\n'
    sp_leer
    PID_FONDO=""
    [ -f "$SP_DIR/daemon.pid" ] && PID_FONDO="$(sed -n '1p' "$SP_DIR/daemon.pid" 2>/dev/null)"
    case "$PID_FONDO" in
        ''|*[!0-9]*)
            printf 'Proceso de fondo: sin PID registrado (detenido)\n'
            PID_FONDO=""
            ;;
        *)
            if [ -d "/proc/$PID_FONDO" ]; then
                printf 'Proceso de fondo: vivo (PID %s)\n' "$PID_FONDO"
            else
                printf 'Proceso de fondo: el PID %s ya no existe (detenido)\n' "$PID_FONDO"
                PID_FONDO=""
            fi
            ;;
    esac
    if [ -f "$SP_DIR/conexion.json" ]; then
        CON_ESTADO="$(sed -n 's/.*"estado"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' "$SP_DIR/conexion.json" | head -n 1)"
        CON_LATIDO="$(sed -n 's/.*"latido"[[:space:]]*:[[:space:]]*\([0-9]*\).*/\1/p' "$SP_DIR/conexion.json" | head -n 1)"
        CON_MENSAJES="$(sed -n 's/.*"mensajes"[[:space:]]*:[[:space:]]*\([0-9]*\).*/\1/p' "$SP_DIR/conexion.json" | head -n 1)"
        printf 'Conexión registrada: %s\n' "${CON_ESTADO:-sin datos}"
        if [ -n "$CON_LATIDO" ] && [ "$CON_LATIDO" -gt 0 ] 2>/dev/null; then
            AHORA_MS=$(( $(date +%s) * 1000 ))
            EDAD_S=$(( (AHORA_MS - CON_LATIDO) / 1000 ))
            [ "$EDAD_S" -lt 0 ] && EDAD_S=0
            printf 'Último latido: hace %s s\n' "$EDAD_S"
            if [ -z "$PID_FONDO" ] && [ "$CON_ESTADO" = "conectado" ]; then
                printf 'Aviso: decía «conectado» sin proceso; es un estado obsoleto\n'
                printf 'y la auditoría lo reconcilia a «detenido» al ejecutarse.\n'
            fi
        fi
        [ -n "$CON_MENSAJES" ] && printf 'Mensajes descifrados en el último arranque: %s\n' "$CON_MENSAJES"
    else
        printf 'Conexión registrada: sin datos (conexion.json no existe)\n'
    fi
    printf '\nPara recuperar: abre la app y usa el panel WHATSAPP →\n'
    printf 'ACTIVAR SEGUNDO PLANO, o repite «sticker whatsapp segundo-plano activar».\n'
    return 0
}

sp_enviar() {
    ORDEN="$1"
    # Nonce de orden (88): el estado válido es el que lleve este id.
    SP_ORDEN_ID="$(cat /proc/sys/kernel/random/uuid 2>/dev/null)"
    [ -n "$SP_ORDEN_ID" ] || SP_ORDEN_ID="$(date +%s)$$"
    TOKEN="$(sp_token)"
    SP_VIA=""
    if command -v am >/dev/null 2>&1; then
        # La terminal corre con el UID de la app. Sin --user explícito, «am»
        # intenta usar el usuario actual (-2) y exige INTERACT_ACROSS_USERS.
        USUARIO=$(( $(id -u) / 100000 ))
        if command -v timeout >/dev/null 2>&1; then
            SALIDA_AM="$(timeout 8 am broadcast --user "$USUARIO" -n "$SP_RECEPTOR" \
                -a com.dujani.soundsticker.WHATSAPP_FONDO_CONTROL \
                --es accion "$ORDEN" --es token "$TOKEN" --es orden_id "$SP_ORDEN_ID" 2>&1)"
        else
            SALIDA_AM="$(am broadcast --user "$USUARIO" -n "$SP_RECEPTOR" \
                -a com.dujani.soundsticker.WHATSAPP_FONDO_CONTROL \
                --es accion "$ORDEN" --es token "$TOKEN" --es orden_id "$SP_ORDEN_ID" 2>&1)"
        fi
        case "$SALIDA_AM" in
            *"Broadcast completed"*|*"Broadcast queued"*|*result=0*)
                SP_VIA="broadcast"
                return 0
                ;;
        esac
        # «Failed transaction (2147483646)» y similares: el servicio
        # activity rechazó la transacción Binder. No es un error final:
        # se cae a la orden por archivo, que no usa Binder.
        printf 'Aviso: «am broadcast» no contactó con la app (%s).\n' \
            "$(printf '%s' "$SALIDA_AM" | head -n 1)" >&2
        printf 'Se usa la vía alternativa por archivo.\n' >&2
    fi
    if sp_enviar_archivo "$ORDEN"; then
        return 0
    fi
    error "No se pudo contactar con la aplicación ni dejar la orden por archivo."
    printf '       Abre la app una vez y repite el comando; si sigue,\n' >&2
    printf '       revisa que el almacén privado sea escribible.\n' >&2
    return $SALIDA_OPERACION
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

sp_orden_actual() {
    [ -f "$SP_ESTADO" ] || return 0
    grep '^orden=' "$SP_ESTADO" 2>/dev/null | head -n 1 | cut -d= -f2-
}

sp_esperar_orden() {
    I=0
    while [ "$I" -lt 20 ]; do
        [ "$(sp_orden_actual)" = "$SP_ORDEN_ID" ] && return 0
        sleep 0.5 2>/dev/null || sleep 1
        I=$((I + 1))
    done
    [ "$(sp_orden_actual)" = "$SP_ORDEN_ID" ]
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
        # Solo cuenta el estado de ESTA orden (88), no uno viejo.
        if [ "$(sp_orden_actual)" != "$SP_ORDEN_ID" ]; then
            sleep 0.5 2>/dev/null || sleep 1
            I=$((I + 1))
            continue
        fi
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
            if ! sp_esperar_orden; then
                printf 'La aplicación no respondió en 10 s; estado observable local:\n\n' >&2
                sp_diagnostico_local
                return $SALIDA_OK
            fi
            sp_leer
            return $SALIDA_OK
            ;;
        diagnostico)
            if ! sp_esperar_orden; then
                sp_diagnostico_local
                return $SALIDA_OK
            fi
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
        sin_argumentos "$@"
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
                sin_argumentos "$@"
                ejecutar_whatsapp estado
                exit $?
                ;;
            segundo-plano)
                if [ $# -gt 1 ]; then
                    error "Argumento no reconocido: $2"
                    exit $SALIDA_USO
                fi
                whatsapp_segundo_plano "${1:-estado}"
                exit $?
                ;;
            limpiar)
                sin_argumentos "$@"
                ejecutar_whatsapp limpiar
                EST=$?
                [ $EST -eq 0 ] && registrar "whatsapp limpiar"
                exit $EST
                ;;
            cerrar)
                sin_argumentos "$@"
                ejecutar_whatsapp cerrar
                EST=$?
                [ $EST -eq 0 ] && registrar "whatsapp cerrado"
                exit $EST
                ;;
            grupos)
                sin_argumentos "$@"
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
            enviar-seleccion)
                ejecutar_whatsapp enviar-seleccion "$@"
                EST=$?
                [ $EST -eq 0 ] && registrar "whatsapp enviar-seleccion"
                exit $EST
                ;;
            recibos)
                ejecutar_whatsapp recibos "$@"
                exit $?
                ;;
            auditar)
                ejecutar_whatsapp auditar "$@"
                exit $?
                ;;
            respaldo)
                ejecutar_whatsapp respaldo "$@"
                exit $?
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
        SOBRESCRIBIR=""
        while [ $# -gt 0 ]; do
            case "$1" in
                --formato) FORMATO="$2"; shift 2 ;;
                --destino) DESTINO="$2"; shift 2 ;;
                --sobrescribir|--forzar) SOBRESCRIBIR="--sobrescribir"; shift ;;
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
                    ejecutar_textos extraer "$ARCHIVO" --formato "$FORMATO" $SOBRESCRIBIR \
                        --destino "$DESTINO" $SOBRESCRIBIR
                else
                    ejecutar_textos extraer "$ARCHIVO" --formato "$FORMATO" $SOBRESCRIBIR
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
                    ejecutar_textos lote "$ARCHIVO" --formato "$FORMATO" $SOBRESCRIBIR \
                        --destino "$DESTINO" $SOBRESCRIBIR
                else
                    ejecutar_textos lote "$ARCHIVO" --formato "$FORMATO" $SOBRESCRIBIR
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
                # Acepta el archivo antes o después de las opciones:
                # «convertir ARCHIVO --formato opus» y
                # «convertir --formato opus ARCHIVO» hacen lo mismo.
                ARCHIVO=""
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
                        --*) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                        *)
                            if [ -n "$ARCHIVO" ]; then
                                error "Solo un archivo: $ARCHIVO y $1"
                                exit $SALIDA_USO
                            fi
                            ARCHIVO="$1"; shift ;;
                    esac
                done
                if [ -z "$ARCHIVO" ]; then
                    error "Falta el archivo: sticker $COMANDO convertir <archivo> --formato ..."
                    exit $SALIDA_USO
                fi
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
            previsualizar) sin_argumentos "$@"; audio_previsualizar; exit $? ;;
            validar) audio_validar "${1:-}"; exit $? ;;
            informe-calidad) sin_argumentos "$@"; audio_informe_calidad; exit $? ;;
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
            estado) sin_argumentos "$@"; audio_estado; exit $? ;;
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
