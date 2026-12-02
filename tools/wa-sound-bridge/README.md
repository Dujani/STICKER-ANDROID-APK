# Puente para sound stickers nativos

Envía un **sticker con audio** de WhatsApp como **un solo mensaje** nativo:
WebP animado + Ogg/Opus dentro del campo 134 (`audioStickerMessage`). No usa
ZIP en el flujo nuevo.

La app Android ya lo hace desde su terminal interna:

```bash
sticker whatsapp enviar-audio --video /sdcard/Download/video.mp4 \
    --chat 5215512345678 --duracion 8
```

Este puente sirve para probar el mismo protocolo desde Termux.

## Instalación

```bash
cd ~/src/SoundStickerStudio/tools/wa-sound-bridge
npm install
```

Solo instala Baileys 7.0.0 y `qrcode-terminal`. El códec del campo 134 está
vendorizado en `../terminal/sound-sticker.mjs` (MIT, basado en
`wa-sound-sticker` de @alkhrzmy).

## Uso

```bash
# Genera el WebP 512×512 a 15 fps y el OGG/Opus con el ffmpeg del sistema
node bridge.js --video /ruta/video.mp4 --audio /ruta/audio.mp3 --to 5215512345678

# Envía un par ya generado por la app Android
node bridge.js --webp sticker.webp --ogg sticker.ogg --to 5215512345678

# Grupo por nombre
node bridge.js --webp sticker.webp --ogg sticker.ogg --grupo "Mi grupo"

# A tu propio chat, sin escribir el número
node bridge.js --webp sticker.webp --ogg sticker.ogg --to yo

# Compatibilidad con ZIP antiguos
node bridge.js --zip STK_PK-....zip --to 5215512345678
```

## Qué significa `--to <NUMERO>`

Es el **número internacional del destinatario, con prefijo de país y solo
dígitos**:

| País | Prefijo | Ejemplo |
|---|---|---|
| México | 52 | `5215512345678` |
| Estados Unidos / Canadá | 1 | `14155551234` |
| España | 34 | `34612345678` |
| Colombia | 57 | `573001234567` |
| Argentina | 54 | `5491123456789` |

- `52` es el país y `15512345678` el número: juntos forman `5215512345678`.
- Se aceptan `+`, espacios y guiones; el script los elimina.
- También se acepta un JID completo: `5215512345678@s.whatsapp.net`.
- `--to yo` envía a **tu propio chat** usando el número de la sesión
  vinculada; no hay que escribir ningún número. Sirve para probar sin molestar
  a otra persona.
- Antes de enviar se comprueba con `onWhatsApp` que la cuenta exista.

La primera vez muestra un QR: escanéalo desde WhatsApp → Dispositivos
vinculados. La sesión se guarda en `.auth/`.

## Limitaciones honestas

- El destinatario debe tener una versión de WhatsApp que admita sound
  stickers. La recepción/reproducción debe verificarse en otro dispositivo;
  el script no puede simular esa comprobación.
- WhatsApp puede cambiar el protocolo. Si el campo 134 deja de aceptarse, el
  script fallará con el error real del servidor, no con un falso «enviado».
- El audio se recorta a 10 s como máximo y se alinea con la animación.
