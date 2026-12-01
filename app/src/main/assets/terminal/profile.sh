# Perfil de la terminal integrada del Laboratorio de Stickers.
# Se carga mediante $ENV en la sesión interactiva. Define la función
# «sticker» porque Android 16 no permite ejecutar archivos de filesDir:
# los scripts se interpretan con /system/bin/sh.

sticker() {
    /system/bin/sh "$STICKER_HOME/bin/sticker.sh" "$@"
}

export PS1='sticker> '
export TERM=xterm-256color
export LANG=es_ES.UTF-8
export LC_ALL=es_ES.UTF-8
export PATH="$STICKER_HOME/bin:/system/bin:/system/xbin:$PATH"

printf 'Laboratorio de Stickers · terminal integrada\n'
printf 'Entorno privado: %s\n' "$STICKER_HOME"
printf 'Escribe «sticker ayuda» para ver los comandos.\n\n'
