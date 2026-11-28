# Puente para sound stickers nativos

La app Android **no puede enviar** el mensaje nativo `audioStickerMessage`
(campo 134) porque WhatsApp exige una sesión cifrada y un protobuf privado.
Este puente opcional usa Baileys desde Termux para enviarlo con el par
`sound_sticker.webp` + `sound_sticker.ogg` que genera la app.

## Instalación en Termux

```bash
pkg install nodejs-lts unzip
cd ~/src/SoundStickerStudio/tools/wa-sound-bridge
npm install
```

## Uso

1. Genera el ZIP desde la app: **CREAR PACK MOVIMIENTO CON AUDIO**.
2. Copia la ruta del ZIP (por ejemplo `STK_PK-20261128-WA0009.zip`).
3. Ejecuta:

```bash
node bridge.js --zip /ruta/STK_PK-20261128-WA0009.zip --to 5215555555555
```

4. Escanea el QR en WhatsApp > Dispositivos vinculados.
5. El script envía el sound sticker nativo al chat indicado.

La sesión se guarda en `.auth/`. Para cerrar sesión, borra esa carpeta.

## Limitaciones

- Requiere Node.js y una sesión de WhatsApp Web vinculada.
- El destinatario debe tener el despliegue de sound stickers activo.
- El WebP debe ser animado y el Ogg/Opus 48 kHz mono; la app ya los genera.
- No se envía nada sin que el usuario escanee el QR.
