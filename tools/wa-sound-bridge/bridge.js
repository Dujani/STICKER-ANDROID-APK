#!/usr/bin/env node
/**
 * Puente opcional para enviar un sound sticker NATIVO de WhatsApp usando
 * Baileys + wa-sound-sticker. La app Android genera el ZIP con:
 *   sound_sticker.webp  (EXIF 0x5741 + sound-sha256)
 *   sound_sticker.ogg   (Ogg/Opus 48 kHz mono)
 *
 * Requisitos en Termux:
 *   pkg install nodejs-lts unzip
 *   cd tools/wa-sound-bridge && npm install
 *
 * Uso:
 *   node bridge.js --zip /ruta/STK_PK-20261128-WA0009.zip --to 5215555555555
 *
 * La primera vez muestra un QR: escanéalo desde WhatsApp > Dispositivos
 * vinculados. La sesión se guarda en .auth/.
 */
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import makeWASocket, {
  useMultiFileAuthState,
  DisconnectReason,
} from '@whiskeysockets/baileys';
import { sendSoundSticker } from 'wa-sound-sticker';
import qrcode from 'qrcode-terminal';

const args = process.argv.slice(2);
const get = (name, fallback = '') => {
  const index = args.indexOf(name);
  return index >= 0 && args[index + 1] ? args[index + 1] : fallback;
};

const zipPath = get('--zip');
const to = get('--to');
if (!zipPath || !to) {
  console.error('Uso: node bridge.js --zip archivo.zip --to 5215555555555');
  process.exit(1);
}
if (!fs.existsSync(zipPath)) {
  console.error('No existe el ZIP:', zipPath);
  process.exit(1);
}

const jid = to.includes('@') ? to : `${to.replace(/[^0-9]/g, '')}@s.whatsapp.net`;
const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'wa-sound-'));
execFileSync('unzip', ['-o', zipPath, '-d', temp], { stdio: 'ignore' });
const webpPath = path.join(temp, 'sound_sticker.webp');
const oggPath = path.join(temp, 'sound_sticker.ogg');
if (!fs.existsSync(webpPath) || !fs.existsSync(oggPath)) {
  console.error('El ZIP no contiene sound_sticker.webp + sound_sticker.ogg');
  process.exit(1);
}
const manifest = JSON.parse(fs.readFileSync(path.join(temp, 'manifest.json'), 'utf8'));
const webpBuffer = fs.readFileSync(webpPath);
const audioBuffer = fs.readFileSync(oggPath);

async function main() {
  const { state, saveCreds } = await useMultiFileAuthState(
    path.join(process.cwd(), '.auth'));
  const sock = makeWASocket({ auth: state, printQRInTerminal: false });
  sock.ev.on('creds.update', saveCreds);

  let sent = false;
  sock.ev.on('connection.update', async (update) => {
    const { connection, lastDisconnect, qr } = update;
    if (qr) {
      console.log('Escanea este QR desde WhatsApp > Dispositivos vinculados:');
      qrcode.generate(qr, { small: true });
    }
    if (connection === 'open' && !sent) {
      sent = true;
      try {
        const result = await sendSoundSticker(sock, jid, {
          webpBuffer,
          audioBuffer,
          isAnimated: true,
          emojis: ['🔊'],
          packName: manifest.name || 'Sticker con audio',
          publisher: manifest.publisher || 'Stickers para WhatsApp',
          packId: manifest.identifier || undefined,
        });
        console.log('Sound sticker enviado:', JSON.stringify({
          messageId: result.messageId,
          hasAudio: result.hasAudio,
          isAnimated: result.isAnimated,
          webpBytes: result.webpBytes,
          audioBytes: result.audioBytes,
        }, null, 2));
        setTimeout(() => process.exit(0), 1500);
      } catch (e) {
        console.error('Error enviando:', e);
        process.exit(1);
      }
    }
    if (connection === 'close') {
      const code = lastDisconnect?.error?.output?.statusCode;
      if (code === DisconnectReason.loggedOut) {
        console.error('Sesión cerrada. Borra .auth y vuelve a escanear.');
        process.exit(1);
      }
      console.error('Conexión cerrada, código:', code);
    }
  });
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
