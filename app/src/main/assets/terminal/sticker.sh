#!/system/bin/sh
# ============================================================================
# sticker — CLI en español del Laboratorio de Stickers
# ----------------------------------------------------------------------------
# Se ejecuta SIEMPRE mediante el intérprete del sistema:
#     /system/bin/sh "$STICKER_HOME/bin/sticker.sh" <comando> [parámetros]
#
# Motivo: Android 16 no permite ejecutar (execve) archivos ubicados en el
# directorio privado de la app. Los binarios nativos (Node.js, FFmpeg) viven
# en lib/ del APK, que sí es ejecutable; los scripts se interpretan.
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

SALIDA_OK=0
SALIDA_USO=1
SALIDA_ARCHIVO=2
SALIDA_DEPENDENCIA=3
SALIDA_OPERACION=4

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

exigir_ffmpeg() {
    FFM="$(ruta_ffmpeg)" || {
        error "FFmpeg no está disponible."
        printf '       El motor multimedia todavía no está empaquetado en esta etapa.\n' >&2
        printf '       Ejecuta «sticker diagnostico» para ver el estado real del entorno.\n' >&2
        return $SALIDA_DEPENDENCIA
    }
}

exigir_ffprobe() {
    FFP="$(ruta_ffprobe)" || {
        error "FFmpeg no está disponible."
        printf '       FFprobe, el analizador multimedia, no está empaquetado.\n' >&2
        return $SALIDA_DEPENDENCIA
    }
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
                                            Extrae la pista de audio original.
  sticker audio convertir <archivo> --formato opus
                                            Convierte audio a Opus (48 kHz).
  sticker video convertir <archivo> --formato webp [--duracion <segundos>]
                                            Genera WebP animado 512×512 a 15 fps.

CREACIÓN
  sticker audio crear <archivo> --duracion <segundos>
  sticker audio crear --video <archivo> --audio <archivo> --duracion <segundos>
  sticker audio previsualizar               Reproduce el último resultado.
  sticker audio validar                     Valida el sticker generado.
  sticker audio informe-calidad             Informe técnico de calidad.

ENVÍO
  sticker audio enviar --chat <contacto>
  sticker audio enviar --grupo <grupo>
                                            Requiere una sesión de WhatsApp
                                            vinculada (Baileys). Sin sesión no
                                            se envía nada.

CONTROL
  sticker audio estado                      Tareas activas del motor de audio.
  sticker audio registros [--lineas <n>]    Historial de actividad.
  sticker audio cancelar <id>               Cancela una tarea en ejecución.

ENTORNO
  sticker diagnostico                       Estado real de dependencias y rutas.
  sticker ayuda [audio|video|enviar|diagnostico]

PARÁMETROS
  --duracion <s>     Duración objetivo en segundos.
  --video <archivo>  Vídeo de origen.
  --audio <archivo>  Audio de origen.
  --formato <f>      Formato de salida (opus, webp, mp4).
  --calidad <perfil> Perfil de calidad (alta, media, baja).
  --resolucion <WxH> Resolución de salida.
  --destino <dir>    Directorio de salida.
  --chat <nombre>    Destinatario individual de WhatsApp.
  --grupo <nombre>   Grupo de WhatsApp.
  --sobrescribir     Autoriza sustituir un archivo existente.
  --forzar           Ejecuta una operación excepcional tras validar riesgos.

CÓDIGOS DE SALIDA
  0  Correcto              2  Archivo ausente o ilegible
  1  Uso incorrecto        3  Dependencia no disponible
  4  Operación fallida     5  Operación cancelada

COMPATIBILIDAD
  Los nombres y opciones de FFmpeg, FFprobe y Node.js no se traducen: solo se
  traduce la interfaz de usuario. Los formatos admitidos por WhatsApp son
  WebP (estático o animado) y el protocolo de sound stickers no está
  documentado públicamente; esta CLI no lo simula.
FIN
}

ayuda_audio() {
    cat <<'FIN'
sticker audio — operaciones de audio

  sticker audio analizar <archivo> [--formato json]
      Motor: FFprobe. Informa duración, códec, frecuencia, canales y pistas.

  sticker audio extraer <archivo> [--destino <dir>]
      Motor: FFmpeg (-vn -c:a copy). Conserva la pista original sin recodificar.

  sticker audio convertir <archivo> --formato opus [--calidad alta|media|baja]
      Motor: FFmpeg (libopus, 48 kHz). Perfil alta = 128 kbps, media = 96,
      baja = 64.

  sticker audio crear <archivo> --duracion <s>
  sticker audio crear --video <v> --audio <a> --duracion <s>
      Motor: FFmpeg + motor de stickers. Recorta y normaliza al máximo de
      WhatsApp. Nunca declara éxito si el resultado no se ha verificado.

  sticker audio previsualizar | validar | informe-calidad
  sticker audio estado | registros [--lineas <n>] | cancelar <id>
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
      bitrate adaptativo) respetando el límite de tamaño de sticker.

  --sobrescribir  Sustituye el destino si ya existe.
  --forzar        Permite continuar tras una advertencia de compatibilidad.
FIN
}

ayuda_enviar() {
    cat <<'FIN'
sticker audio enviar — envío a WhatsApp

  sticker audio enviar --chat <contacto>
  sticker audio enviar --grupo <grupo>

REQUISITOS
  Una sesión de WhatsApp vinculada mediante el motor Baileys (QR).
  Sin sesión activa la CLI devuelve un error y no envía nada.

ADVERTENCIAS
  WhatsApp solo admite un archivo por operación externa.
  El sound sticker nativo (audio dentro del sticker) no dispone de API
  pública: si el protocolo no lo permite, la CLI informa la incompatibilidad
  en lugar de simular el resultado.

  --forzar  Permite reintentar una operación marcada como no admitida, tras
            mostrar el motivo exacto del rechazo.
FIN
}

ayuda_diagnostico() {
    cat <<'FIN'
sticker diagnostico — estado real del entorno

Muestra, sin valores simulados:
  · dispositivo, Android, API y arquitectura;
  · rutas privadas de la aplicación;
  · versión real de Node.js (ejecutándolo);
  · disponibilidad de FFmpeg y FFprobe;
  · estado de la sesión de WhatsApp;
  · tareas registradas en el motor de audio.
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
    printf 'Shell:            %s\n' "$0"
    printf 'Directorio:       %s\n' "$STICKER_HOME"
    printf 'Espacio privado:  %s\n' "$(df -h "$STICKER_HOME" 2>/dev/null | tail -n 1 | awk '{print $4" libres"}')"

    printf '\nMOTORES\n'
    NODO="$(ruta_nodo)"
    if [ -n "$NODO" ]; then
        VERSION="$("$NODO" -v 2>&1)"
        printf 'Node.js:          %s (%s)\n' "$VERSION" "$NODO"
    else
        printf 'Node.js:          NO DISPONIBLE\n'
    fi
    FFMPEG="$(ruta_ffmpeg)"
    if [ -n "$FFMPEG" ]; then
        printf 'FFmpeg:           %s\n' "$FFMPEG"
    else
        printf 'FFmpeg:           NO DISPONIBLE\n'
    fi
    FFPROBE="$(ruta_ffprobe)"
    if [ -n "$FFPROBE" ]; then
        printf 'FFprobe:          %s\n' "$FFPROBE"
    else
        printf 'FFprobe:          NO DISPONIBLE\n'
    fi
    printf 'Baileys:          SIN SESIÓN VINCULADA\n'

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
# Análisis multimedia real (FFprobe)
# ---------------------------------------------------------------------------

analizar() {
    TIPO="$1"
    ARCHIVO="$2"
    FORMATO="$3"
    exigir_archivo "$ARCHIVO" || return $?
    exigir_ffprobe || return $?

    printf 'Analizando archivo multimedia...\n'
    DATOS="$("$FFP" -v error -show_entries \
        format=duration,format_name:stream=codec_type,codec_name,width,height,sample_rate,channels \
        -of default=noprint_wrappers=1 "$ARCHIVO" 2>&1)"
    ESTADO=$?
    if [ $ESTADO -ne 0 ]; then
        error "El archivo no se pudo analizar."
        printf '       Detalle técnico: %s\n' "$DATOS" >&2
        registrar "analizar fallo $ARCHIVO"
        return $SALIDA_OPERACION
    fi

    if [ "$FORMATO" = "json" ]; then
        printf '%s\n' "$DATOS"
        registrar "analizar json $ARCHIVO"
        return $SALIDA_OK
    fi

    printf 'Análisis multimedia completado.\n'
    printf '%s\n' "$DATOS" | awk -F= '
        /^duration=/      { d = $2; if (d != "N/A") printf "Duración: %.0f s\n", d }
        /^format_name=/   { printf "Contenedor: %s\n", $2 }
        /^codec_type=video/ { printf "Pista de vídeo: sí\n" }
        /^codec_type=audio/ { printf "Pista de audio: sí\n" }
        /^codec_name=/    { printf "Códec: %s\n", $2 }
        /^width=/         { printf "Ancho: %s px\n", $2 }
        /^height=/        { printf "Alto: %s px\n", $2 }
        /^sample_rate=/   { printf "Frecuencia de muestreo: %s Hz\n", $2 }
        /^channels=/      { n = $2 + 0; if (n == 1) printf "Canales: 1 (mono)\n"; else if (n == 2) printf "Canales: 2 (estéreo)\n"; else printf "Canales: %s\n", $2 }
    '
    if [ "$TIPO" = "video" ]; then
        printf 'Compatibilidad: se validará al convertir a WebP animado.\n'
    fi
    registrar "analizar $TIPO $ARCHIVO"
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
            --lineas)
                LINEAS="$2"
                shift 2
                ;;
            *)
                error "Parámetro no reconocido: $1"
                return $SALIDA_USO
                ;;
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
    kill -TERM "$PID" 2>/dev/null
    sleep 1
    if kill -0 "$PID" 2>/dev/null; then
        kill -KILL "$PID" 2>/dev/null
        printf 'La tarea no respondió a la señal de terminación; se forzó el cierre.\n'
        registrar "audio cancelar $ID (KILL)"
    else
        printf 'Tarea cancelada.\n'
        registrar "audio cancelar $ID (TERM)"
    fi
    printf 'cancelada\n' > "$DIR/estado"
    return $SALIDA_OK
}

# ---------------------------------------------------------------------------
# Operaciones que dependen de FFmpeg
# ---------------------------------------------------------------------------

operacion_con_ffmpeg() {
    NOMBRE="$1"
    shift
    exigir_ffmpeg || return $?
    printf 'Ejecutando: %s\n' "$NOMBRE"
    printf 'Herramienta: %s\n' "$FFM"
    # La ejecución real se habilitará cuando el binario esté empaquetado.
    # Se mantiene el contrato y se informa el estado exacto.
    error "El motor FFmpeg está empaquetado pero la operación aún no está conectada."
    registrar "operacion pendiente $NOMBRE"
    return $SALIDA_DEPENDENCIA
}

enviar_audio() {
    MODALIDAD="$1"
    DESTINO="$2"
    if [ -z "$DESTINO" ]; then
        error "Indica el destinatario: --chat <contacto> o --grupo <grupo>."
        return $SALIDA_USO
    fi
    error "No se pudo establecer la sesión de WhatsApp."
    printf '       No hay una sesión vinculada (Baileys).\n' >&2
    printf '       Abre «Vinculación mediante QR» en la app para iniciar sesión.\n' >&2
    registrar "enviar $MODALIDAD $DESTINO (sin sesión)"
    return $SALIDA_DEPENDENCIA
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
            diagnostico) ayuda_diagnostico ;;
            *)
                error "No hay ayuda para «$1»."
                printf '       Temas: audio, video, enviar, diagnostico.\n' >&2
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
                ARCHIVO="$1"
                DESTINO="."
                shift 2>/dev/null
                while [ $# -gt 0 ]; do
                    case "$1" in
                        --destino) DESTINO="$2"; shift 2 ;;
                        *) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                    esac
                done
                exigir_archivo "$ARCHIVO" || exit $?
                operacion_con_ffmpeg "extraer pista de audio" "$ARCHIVO"
                exit $?
                ;;
            convertir)
                ARCHIVO="$1"
                shift 2>/dev/null
                FORMATO=""
                while [ $# -gt 0 ]; do
                    case "$1" in
                        --formato) FORMATO="$2"; shift 2 ;;
                        --calidad|--resolucion|--duracion|--destino) shift 2 ;;
                        --sobrescribir|--forzar) shift ;;
                        *) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                    esac
                done
                if [ -z "$FORMATO" ]; then
                    error "Falta --formato (opus para audio, webp para vídeo)."
                    exit $SALIDA_USO
                fi
                case "$COMANDO:$FORMATO" in
                    audio:opus|video:webp) ;;
                    audio:*) error "El formato de audio no es compatible: $FORMATO"; exit $SALIDA_USO ;;
                    video:*) error "El formato de vídeo no es compatible: $FORMATO"; exit $SALIDA_USO ;;
                esac
                exigir_archivo "$ARCHIVO" || exit $?
                operacion_con_ffmpeg "convertir a $FORMATO" "$ARCHIVO"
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
                ARCHIVO=""
                case "$1" in
                    --*) ;;
                    '') ;;
                    *) ARCHIVO="$1"; shift ;;
                esac
                while [ $# -gt 0 ]; do
                    case "$1" in
                        --video) VIDEO="$2"; shift 2 ;;
                        --audio) AUDIO="$2"; shift 2 ;;
                        --duracion) DURACION="$2"; shift 2 ;;
                        --calidad|--destino|--resolucion) shift 2 ;;
                        --sobrescribir|--forzar) shift ;;
                        *) error "Parámetro no reconocido: $1"; exit $SALIDA_USO ;;
                    esac
                done
                [ -n "$VIDEO" ] || VIDEO="$ARCHIVO"
                exigir_archivo "$VIDEO" || exit $?
                if [ -n "$AUDIO" ]; then
                    exigir_archivo "$AUDIO" || exit $?
                fi
                case "$DURACION" in
                    '') error "Falta --duracion <segundos>."; exit $SALIDA_USO ;;
                    *[!0-9]*) error "La duración debe ser un número entero de segundos."; exit $SALIDA_USO ;;
                esac
                operacion_con_ffmpeg "crear sticker de audio" "$VIDEO"
                exit $?
                ;;
            previsualizar)
                error "No hay ningún resultado que previsualizar."
                printf '       Genera primero un sticker con «sticker audio crear».\n' >&2
                exit $SALIDA_OPERACION
                ;;
            validar)
                error "No hay ningún sticker generado que validar."
                exit $SALIDA_OPERACION
                ;;
            informe-calidad)
                error "No hay ningún resultado para el informe de calidad."
                exit $SALIDA_OPERACION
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
            estado)
                audio_estado
                exit $?
                ;;
            registros)
                audio_registros "$@"
                exit $?
                ;;
            cancelar)
                audio_cancelar "$1"
                exit $?
                ;;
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
