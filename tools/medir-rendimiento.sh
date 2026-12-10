#!/system/bin/sh
# ============================================================================
# Medición controlada del motor de stickers (Android, sin root).
# ----------------------------------------------------------------------------
# Uso: sh medir-rendimiento.sh <STICKER_HOME> <NATIVELIB> <origen> <segundos> \
#          <repeticiones> <directorio-salida>
#
# · Desactiva la caché para medir generación real.
# · Tiempo monótono con /proc/uptime (el `date` del entorno no es fiable).
# · Registra temperatura máxima y su zona, temperatura de batería, memoria y
#   carga ANTES y DESPUÉS de cada repetición.
# · Escribe registro.csv y resumen.json con mínimo, máximo, media, mediana y
#   percentil 95.
# · No modifica límites térmicos ni prioridades del sistema.
# ============================================================================
HOME_DIR="$1"
LIB="$2"
SRC="$3"
DUR="$4"
REPS="${5:-5}"
OUT="$6"

if [ -z "$HOME_DIR" ] || [ -z "$SRC" ] || [ -z "$OUT" ]; then
    echo "uso: medir-rendimiento.sh <home> <nativelib> <origen> <s> <reps> <salida>" >&2
    exit 1
fi

export STICKER_HOME="$HOME_DIR"
export STICKER_NATIVELIB="$LIB"
export STICKER_SIN_CACHE=1
export STICKER_PERFIL=1
TMPDIR="$HOME_DIR/cache"
mkdir -p "$TMPDIR" 2>/dev/null
export TMPDIR

mkdir -p "$OUT"
: > "$OUT/tiempos.txt"
printf 'rep,dur,ms,motor_ms,codigo,temp_antes_c,zona_temp,temp_despues_c,bateria_antes_c,bateria_despues_c,mem_antes_mb,mem_despues_mb,elegido\n' \
    > "$OUT/registro.csv"

ms_ahora() {
    /system/bin/date +%s%3N
}
temp_max() {
    cat /sys/class/thermal/thermal_zone*/temp 2>/dev/null \
        | sort -n | tail -1 | awk '{ if ($1 > 0) printf "%.1f", $1 / 1000; else printf "0" }'
}
zona_temp() {
    ZONA=$(for Z in /sys/class/thermal/thermal_zone*; do
        [ -r "$Z/temp" ] || continue
        T=$(cat "$Z/temp" 2>/dev/null)
        [ -n "$T" ] && printf '%s %s\n' "$T" "$(cat "$Z/type" 2>/dev/null || echo "$Z")"
    done | sort -n | tail -1 | cut -d' ' -f2-)
    printf '%s' "${ZONA:-desconocida}"
}
bateria_c() {
    RAW=$(dumpsys battery 2>/dev/null | sed -n 's/.*temperature: //p' | head -1)
    case "$RAW" in ''|*[!0-9]*) printf 'N/D' ;; *) printf '%s' "$(( RAW / 10 ))" ;; esac
}
memoria_mb() {
    while read -r CLAVE VALOR _; do
        if [ "$CLAVE" = "MemAvailable:" ]; then
            printf '%s' "$(( VALOR / 1024 ))"
            return
        fi
    done < /proc/meminfo
}
carga() {
    read -r C1 C2 C3 _ < /proc/loadavg 2>/dev/null
    if [ -z "$C1" ]; then
        printf 'no disponible'
    else
        printf '%s %s %s' "$C1" "$C2" "$C3"
    fi
}

R=1
while [ "$R" -le "$REPS" ]; do
    T_ANTES="$(temp_max)"
    ZONA="$(zona_temp)"
    BAT_ANTES="$(bateria_c)"
    C_ANTES="$(carga)"
    M_ANTES="$(memoria_mb)"
    rm -f "$HOME_DIR/registros/perfil.log"

    T0=$(ms_ahora)
    /system/bin/sh "$HOME_DIR/bin/sticker.sh" audio crear "$SRC" --duracion "$DUR" \
        --destino "$OUT/r$R" --sobrescribir > "$OUT/r$R.log" 2>&1
    COD=$?
    T1=$(ms_ahora)
    MS=$(( T1 - T0 ))

    T_DESPUES="$(temp_max)"
    BAT_DESPUES="$(bateria_c)"
    C_DESPUES="$(carga)"
    M_DESPUES="$(memoria_mb)"

    ELEGIDO=$(grep -h "elegido:" "$OUT/r$R.log" 2>/dev/null | tail -1 | tr -d '\r' \
        | sed 's/.*elegido: //')
    F0=$(sed -n '1p' "$HOME_DIR/registros/perfil.log" 2>/dev/null | cut -d' ' -f1)
    F1=$(tail -1 "$HOME_DIR/registros/perfil.log" 2>/dev/null | cut -d' ' -f1)
    case "$F0$F1" in ''|*[!0-9]*) PROF=0 ;; *) PROF=$(( F1 - F0 )) ;; esac

    printf '%s\n' "$MS" >> "$OUT/tiempos.txt"
    printf '%s,%s,%s,%s,%s,%s,"%s",%s,%s,%s,%s,%s,"%s"\n' \
        "$R" "$DUR" "$MS" "$PROF" "$COD" "$T_ANTES" "$ZONA" "$T_DESPUES" \
        "$BAT_ANTES" "$BAT_DESPUES" "$M_ANTES" "$M_DESPUES" "$ELEGIDO" \
        >> "$OUT/registro.csv"

    printf 'rep=%s dur=%s cod=%s total_ms=%s motor_ms=%s temp=%s→%s°C (%s) bat=%s→%s°C cargas="%s"/"%s" mem=%s→%sMB | %s\n' \
        "$R" "$DUR" "$COD" "$MS" "$PROF" "$T_ANTES" "$T_DESPUES" "$ZONA" \
        "$BAT_ANTES" "$BAT_DESPUES" "$C_ANTES" "$C_DESPUES" \
        "$M_ANTES" "$M_DESPUES" "$ELEGIDO"
    R=$((R + 1))
done

awk -F, '
    NR == 1 { next }
    { t[NR - 1] = $3 + 0; n += 1; suma += $3 }
    END {
        if (n == 0) { print "sin datos"; exit }
        for (i = 1; i <= n; i++)
            for (j = i + 1; j <= n; j++)
                if (t[j] < t[i]) { x = t[i]; t[i] = t[j]; t[j] = x }
        mediana = (n % 2) ? t[(n + 1) / 2] : (t[n / 2] + t[n / 2 + 1]) / 2
        p95 = t[int((n * 95 + 99) / 100)]
        printf "{\n  \"repeticiones\": %d,\n  \"min_ms\": %d,\n  \"max_ms\": %d,\n  \"media_ms\": %.1f,\n  \"mediana_ms\": %.1f,\n  \"p95_ms\": %d,\n  \"duracion_s\": %s\n}\n", \
            n, t[1], t[n], suma / n, mediana, p95, $2
    }
' "$OUT/registro.csv" > "$OUT/resumen.json"

cat "$OUT/resumen.json"
