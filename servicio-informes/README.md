# Servicio intermediario de informes

Recibe informes de diagnóstico de instalaciones de SoundStickerStudio
que no tienen bot propio configurado y los reenvía al chat del
propietario. Las credenciales viven **solo como secretos del
servidor**: nunca en este repositorio ni en la aplicación.

## Seguridad

- Validación estricta de formato, tamaños y gravedad.
- Límite anti-spam por IP y por instalación (20 / 10 min).
- Deduplicación por instalación + claves del informe (24 h; con KV
  enlazado es persistente, sin KV es best-effort en memoria).
- Rechazo de cualquier texto con forma de token.
- Copia privada de los últimos informes en KV (máx. 50, 30 días),
  legible solo con `GET /informes` y cabecera
  `Authorization: Bearer <CLAVE_LECTURA>` (secreto del servidor).
  Sin KV o sin clave, la lectura responde 503; nunca es pública.

Limitación honesta: sin un secreto en la app (que cualquiera podría
extraer del APK) no se puede probar criptográficamente que una
petición viene de la app; los límites y la validación acotan el abuso,
y el propietario puede rotar el token o apagar el servicio en
cualquier momento sin actualizar la app.

## Despliegue (cuenta gratuita, lo hace el propietario)

1. Crea una cuenta gratuita en Cloudflare (workers.dev).
2. Instala Node.js y, en esta carpeta: `npx wrangler login`.
3. `npx wrangler kv namespace create INFORMES_KV` (necesario para
   la copia privada y la deduplicación persistente)
   y descomenta el bloque `[[kv_namespaces]]` de `wrangler.toml` con
   el id devuelto.
4. Pon los secretos **solo en el servidor** (wrangler los pide por
   terminal, no quedan en archivos):
   - `npx wrangler secret put TELEGRAM_BOT_TOKEN`
   - `npx wrangler secret put TELEGRAM_CHAT_ID`
   - `npx wrangler secret put CLAVE_LECTURA` (clave larga generada
     por el propietario; es la que autoriza leer las copias)
5. Despliega: `npx wrangler deploy`.
6. Comprueba: abre `https://soundsticker-informes.<tu-subdominio>.workers.dev/salud`
   (debe responder `{"ok":true,...}`).
7. En la app: Información → Diagnóstico del sistema → Configuración
   de Telegram → «URL del servicio de informes» y pega
   `https://soundsticker-informes.<tu-subdominio>.workers.dev/informe`.
   Esa URL es pública, no es un secreto; en una actualización futura
   puede venir ya puesta por defecto para otras instalaciones.

La instalación del propietario con su bot directo configurado sigue
enviando directo desde su bóveda cifrada; el servicio solo se usa
cuando no hay configuración directa.
