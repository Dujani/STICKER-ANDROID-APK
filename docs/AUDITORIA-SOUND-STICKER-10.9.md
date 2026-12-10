# Auditoría 10.9 · audio dentro del sticker en WhatsApp

**Versión auditada:** SoundStickerStudio 2.63.10 (versionCode 135)
**Runtime Baileys:** 55 (`node.zip` reextraído; Baileys 7.0.0)
**Node.js:** 24.22.3 (runtime ARM64 empaquetado)
**WhatsApp del dispositivo:** 2.26.49.1 (versionCode 264900110), Android 16 / ARM64
**Sesión:** `5212821325108:12@s.whatsapp.net` (vinculada)
**Fecha:** 2026-12-07 (cierre 2.63.10; auditoría y medición controlada con runtime 55)

## 1. Objetivo y resultado

Se quería que el destinatario escuchara el audio del sticker **dentro del chat**,
sin ZIP, sin otra aplicación y sin abrir el creador de la APK de WhatsApp. La
directiva 13 añadió una condición: **un único sticker animado con audio
integrado** y confirmación real de entrega/lectura.

Resultado de esta ronda:

- El **formato nativo existe** en el WhatsApp instalado y el árbol de protobuf
  coincide con el que usa su emisor oficial: `Message.audioStickerMessage`
  (campo 134) con `StickerMessage.audioMessage` (campo 26).
- El modo nativo se envió como **un solo mensaje** y WhatsApp confirmó
  **entrega real (código 3)** en un chat individual y en un grupo. En el
  dispositivo emisor el sticker descargado mostró el icono de sonido y pidió
  foco de audio, sin el error «No se pudo reproducir el sonido del sticker».
- La **reproducción física en el receptor** no se pudo verificar de forma
  independiente: no hay un segundo dispositivo receptor y WhatsApp no emite un
  evento que demuestre que el audio sonó. La entrega confirma que el mensaje
  llegó al dispositivo, no que su rollout de sound stickers esté activo.
- El **modo separado garantizado** (sticker animado + nota de voz que cita al
  sticker) también se probó con envíos reales: en el grupo se entregaron los
  **dos** mensajes; en el chat individual se entregó la nota de voz y el
  sticker quedó aceptado por el servidor.
- La máquina de estados y los acuses se corrigieron para que una consulta
  posterior de `whatsapp recibos` **no degrade** un estado ya conocido de
  «entregado» a «aceptado».

## 2. Causa raíz

1. WhatsApp no expone un `Intent` público para crear sound stickers. Compartir
   un WebP solo transfiere la imagen; el audio no viaja.
2. El sound sticker nativo es un `Message.audioStickerMessage` (campo 134) con
   un `StickerMessage` que lleva `audioMessage` (campo 26). No es un sticker
   normal con un archivo adjunto.
3. El receptor decide si reproduce ese campo según el despliegue del servidor.
   En el APK auditado las compuertas están en las props AB 36628 + 36630
   (consumo) y 40190 (envío), todas con valor por defecto `false`; 41423 es un
   entero con valor por defecto 3.
4. Sin root/Shizuku no se pueden leer esas props ni el estado interno de
   WhatsApp, así que **no se puede demostrar desde el emisor** que un
   destinatario concreto reproducirá el audio nativo. La aceptación y la
   entrega sí se pueden medir; la reproducción no.
5. El WebP debe declarar el bloque EXIF en las banderas del chunk `VP8X`
   (bit `0x08`). Los pares anteriores llevaban el EXIF con `sound-sha256`, pero
   el bit estaba apagado (`flags 0x02`), así que un lector estricto podía
   ignorar el metadato y tratar el sticker como mudo. La implementación de
   referencia marca explícitamente `0x02 | 0x08 | alpha`. Se corrigió en
   `SoundStickerWriter.injectExif` y en `withSoundMetadata`, y el EXIF se
   coloca al final, después de `ANIM/ANMF`, como recomienda el contenedor.

## 3. Estructura real del mensaje

Proto confirmado (wppconnect y APK 2.26.49.1):

```proto
message Message {
  ...
  AudioStickerMessage audioStickerMessage = 134;
}

message StickerMessage {
  ...
  uint32 premium = 24;
  repeated string emojis = 25;
  AudioMessage audioMessage = 26;
}
```

Campos que escribe el emisor oficial en el `AudioMessage` del sticker:

`url`, `directPath`, `mediaKey`, `mediaKeyTimestamp`, `fileSha256`,
`fileEncSha256`, `fileLength`, `seconds`, `mimetype`, `waveform`,
`streamingSidecar`. **No fija `ptt`** (queda `false`).

No se inventó ningún campo. La única diferencia que quedaba frente al emisor
oficial era `waveform`; se añadió con 64 barras 0–100 derivadas del tamaño de
las páginas Ogg (VBR). No se afirma que sea una medición exacta de sonoridad;
es el mismo tipo y tamaño que usa WhatsApp.

## 4. Códec y validaciones del receptor

- Formato exigido: **Ogg/Opus mono 48 kHz**, una sola pista medible, ≤ 1 000 000
  bytes.
- Par de prueba de 10 s:
  - `ss10.ogg`: **70 918 bytes**, Opus 48 kHz mono, **9,9865 s**.
  - `ss10.webp`: **418 772 bytes**, 512×512, **149 cuadros**, ~9,98 s.
  - `sound-sha256` del WebP: `ujupexVVFhjXD1BqyuxvYFgeKSvKM1+3FGHQRIpdNe0=`,
    idéntico al SHA-256 del Ogg. El hash del WebP completo es
    `d5cfb314d2df4ee577b0843c821e7dbaa2e6f0ea8c64d0f3c263462df9545c4e`.
  - Decodificación completa sin errores: `ffmpeg -v error -i ss10.ogg -f null -`
    y el WebP animado terminan con código 0.
- El descargador del receptor (`C24336lZ`, `SoundStickerAudioDownloader`) hace:
  - tope de 1 000 000 bytes;
  - decodificación PTT vía Kaleidoscope;
  - comprobación de una sola pista medible;
  - hash del audio contra `fileSha256`;
  - comparación del EXIF `sound-sha256` con `fileSha256`; si no coincide,
    muestra «the sticker names another sound».
- `fileSha256` y `fileEncSha256` están presentes en el mensaje enviado.
- En modo separado se elimina `sound-sha256` del EXIF 0x5741: el WebP pasa de
  418 772 a **418 710 bytes** para no simular un sound sticker que el receptor
  no podría reproducir. Por eso los hashes de ambos modos no son iguales.

## 5. Cambios acumulados (2.63.5, 2.63.6 y 2.63.7)

### 2.63.6 · EXIF, duraciones y perfiles

1. **Bandera EXIF del VP8X** (`0x08`) en `SoundStickerWriter` y en
   `withSoundMetadata`; el EXIF se escribe al final. Verificado comparando el
   SHA-256 del buffer construido con el `sticker.fileSha256` que Baileys subió:
   `MrF+BtssKIu0W8TNrPrKy+Jex8WogQTogEO4tMoJg58=`, idéntico.
2. **Duraciones 1–30 s** con advertencia explícita para 20/30 s. Los clips de
   20/30 s se generan **completos y a 15 fps** (el FPS del par de 10 s): el
   límite de 950 KB se cumple bajando la calidad, no recortando ni bajando los
   FPS. Solo si ni con calidad 9 cupieran se probaría 12/10 fps con aviso
   explícito. Nunca se trunca ni se divide el clip. Se añadió el perfil
   **RÁPIDO** (`--calidad rapido`), además de `equilibrado` (predeterminado),
   `maxima` y `compatibilidad`.
3. **Límite real del sound sticker: 950 KB** (objetivo 500 KB). La
   implementación de referencia documenta 950 KB para WebP con audio; el
   sticker animado sin audio sigue limitado a 500 KB.
4. **Dimensiones reales** en `stickerMessage.width/height`, leídas del `VP8X`
   (384×384 se declara como 384, no como 512).
5. **Directiva 15:** contador `audios` con `wc -l`, IDs de tarea únicos,
   normalización de rutas en `ejecutar_tarea`/`audio cancelar`, duración del
   WebP calculada una sola vez por par y validación de desfase WebP/Ogg.
6. **Fases visibles** `PREPARANDO`, `VALIDADO`, `ENVIANDO`,
   `ACEPTADO_POR_SERVIDOR`, `ENTREGADO`, `LEIDO`, `PENDIENTE_DE_RECIBO`,
   `ERROR`, persistidas en `operaciones.jsonl` y mostradas en la terminal.
7. Runtime **41** y APK **2.63.6 / 131**. La extracción automática de
   `node.zip` se verificó tras actualizar el APK: `.version` pasó de 40 a 41 y
   el `whatsapp.mjs` extraído contiene el nuevo código de acuses.

### Rendimiento medido (Directiva 16)

Medición real en el dispositivo (NX789J, Android 16), mismo vídeo de origen
`motion_30s_20261205_030731.mp4`, par de 10 s, WebP 512×512 + Ogg/Opus:

| Perfil | Intentos de codificación | Tiempo total | WebP final | FPS | Calidad |
|---|---|---|---|---|---|
| RÁPIDO (`rapido`) | 2 | **12 s** | 718 288 B (701.5 KB) | 10 | 59 |
| EQUILIBRADO | 3 | **22 s** | 889 420 B (868.6 KB) | 15 | 54 |

Ambos pares pasaron `audio validar`: Opus 48 kHz mono, 512×512, desfase
≤ 0.0065 s, dentro del límite de 950 KB. El perfil RÁPIDO reduce el tiempo de
generación ~45 % a costa de 10 fps en vez de 15; no altera audio, duración ni
sincronización. No se midieron mejoras de RAM porque FFmpeg se ejecuta en un
único proceso y el muestreo de `/proc` está bloqueado por SELinux para
`run-as`; no se declara ninguna cifra que no se haya medido.

### Motor paralelo, audio solapado y caché (Directiva 17 · 2.63.7)

Se auditó el motor antes de cambiar nada. Hallazgos medidos:

- `libwebp_anim` declara `Threading capabilities: none`; el paralelismo solo
  puede venir de **procesos FFmpeg independientes**, no de hilos internos.
- La escalera anterior codificaba el clip completo **una vez por calidad**, en
  serie. En 10 s eran 3 codificaciones; en 30 s, hasta 9. El audio se generaba
  **después** del WebP, sin solaparse.
- Cada par lanzaba 2–4 `FFprobe` para datos que caben en una sola inspección.

Cambios aplicados en `assets/terminal/sticker.sh`:

1. **Candidatos en oleadas paralelas.** Se codifican hasta 3 candidatos a la
   vez (`STICKER_WEBP_JOBS`, 1–8; por defecto 3). Cada FFmpeg usa
   `-threads 1 -filter_threads 1`. La selección sigue el orden de la escalera:
   se elige el **primer candidato que cabe**, así que el WebP final es byte a
   byte el mismo que el de la ruta secuencial.
2. **Audio en paralelo con el WebP.** El Ogg/Opus se lanza a la vez que la
   animación. Si la animación real dura más de 0.20 s menos que lo solicitado
   (por ejemplo, un vídeo de 4 s con `--duracion 10`), el Ogg se reajusta a la
   duración real con `generar_ogg`; la ruta rápida no se pierde en el caso
   normal.
3. **Caché por SHA-256** en `cache/webp` y `cache/pares`, con huella de FFmpeg,
   `MOTOR_VERSION` y todos los parámetros. Escritura atómica y verificación del
   hash antes de reutilizar. `STICKER_SIN_CACHE=1` la desactiva.
4. **Una sola inspección del contenedor** para tipos de pista y otra para el
   Ogg (códec, frecuencia, canales y duración), en lugar de 2–4 sondeos.
5. **Cancelación limpia.** `audio cancelar` termina todos los FFmpeg hijos; un
   `trap TERM/INT` borra el par a medio escribir. Se verificó que no queda ni
   WebP ni Ogg huérfano.
6. **Progreso real** por oleada y por segmento del lote, con segundos
   transcurridos; ya no se muestra un contador ficticio.

Medición en el dispositivo (NX789J, Android 16), mismo vídeo y perfil
`equilibrado`, 512×512 · 15 fps, con el equipo caliente (CPU 78–81 °C y apps
en segundo plano). Se alternaron referencia y versión optimizada para repartir
la deriva térmica; se usa la mediana:

| Escenario | Referencia (mediana) | Optimizado (mediana) | Aceleración |
|---|---:|---:|---:|
| Sound sticker 10 s | 13 816 ms | 5 943 ms | **2.32×** |
| Sound sticker 20 s | 44 109 ms | 17 930 ms | **2.46×** |
| Sound sticker 30 s | 76 955 ms | 31 002 ms | **2.48×** |
| Pack de 3 sound stickers de 10 s | 28 018 ms | 13 296 ms | **2.11×** |
| Pack variado (3×10 s, audios de 3/5/7 s) | 27 755 ms | 12 485 ms | **2.22×** |
| Repetición idéntica (caché) | 13 816 ms (ref.) | **132 ms** | **104.7×** (24.9× frente a frío) |

Las cifras absolutas varían con la temperatura y la carga; las relativas se
midieron intercaladas. El pack de 3 no acelera más porque cada sticker sigue
siendo una unidad independiente y compiten por los mismos núcleos.

**Stickers animados (sin audio, límite 500 KB).** El motor de referencia no
podía completar 10 s ni 30 s de este vídeo dentro de 500 KB: se quedaba en
868.6 KB a 15 fps/Q54 y fallaba. La versión 2.63.7 amplía la escalera **solo
para el límite de 500 KB**: en 10 s sigue bajando calidad a 15 fps (eligió
Q26, 467.8 KB) y en 30 s llega a 8/6 fps (eligió 6 fps/Q9, 455.3 KB) con aviso
explícito. No se trunca la duración ni se baja la resolución. En el caso que
sí era posible antes (20 s animado), la mejora medida fue **2.31×**
(70.3 s → 30.4 s). Un pack de 3 stickers animados de 10 s generó los tres en
23.4 s (~7.8 s por sticker), con el mismo SHA-256 en los tres; la referencia
no podía generar ninguno dentro de 500 KB, así que no hay comparación de
velocidad posible en ese escenario. La reducción de FPS en 30 s animado es una
consecuencia del límite de 500 KB del formato, no una optimización de
velocidad: los sound stickers de 10/20/30 s conservan 15 fps y el límite de
950 KB.

La extensión de la escalera de 500 KB no toca la ruta de sound stickers: con
límite de 950 KB se mantiene la lista anterior y el primer candidato que cabe
sigue siendo el mismo, por eso los SHA-256 de 10/20/30 s no cambian.

**Calidad verificada.** El WebP elegido tiene el mismo SHA-256 que la
referencia en 10 s, 20 s, 30 s, el animado de 20 s y los tres stickers de los
packs (también el variado):

| Duración | SHA-256 del WebP (referencia = optimizado) | Bytes |
|---|---|---:|
| 10 s | `9ff9c544…f711ad` | 889 420 |
| 20 s | `88cf2d98…c1c4a5` | 806 698 |
| 30 s | `96ea88c8…9353522` | 904 244 |
| Animado 20 s | `17b5e29e…e131a5dd` | 485 510 |

No se redujo resolución (512×512), FPS (15), duración (10/20/30 s completos),
calidad ni bitrate. El Ogg/Opus es el mismo códec, 48 kHz mono y 96 kbps; su
contenedor dura 1 ms más que el de la referencia (10.0065 s frente a
10.0055 s, 20.0065/20.0055 y 30.0065/30.0055), con el mismo tamaño en 20/30 s
y 4 bytes más en 10 s. `audio validar` confirma el par y un desfase ≤ 0.0075 s
frente a la animación real. La diferencia es de contenedor, no de señal.

**Consumo medido.** Durante la generación de 30 s se observaron 3 procesos
`libffmpeg.so` simultáneos, ~36–37 MB RSS cada uno (~110 MB en total), además
del proceso principal. La lectura de `/proc/loadavg` está bloqueada por SELinux
para `run-as`; no se inventan cifras de CPU/RAM que no se puedan leer. La
temperatura de CPU se mantuvo en 78–81 °C, con la carga de fondo del equipo.

**Pruebas.** Las suites instrumentadas del motor
(`SoundStickerSendFlowTest`, `WhatsAppCliTest`, `SoundStickerCliTest`,
`FfmpegStage2Test`, `StickerCliTest`) pasan **54/54** (0 omitidas, 0 fallidas).
`FfmpegStage2Test` ahora fuerza `STICKER_SIN_CACHE=1` para medir generación
real y no una caché de una ejecución anterior. Las pruebas de UI de Compose
(`FileCenterUiTest`, `ThemePresetUiTest`) siguen fallando por datos/estado de
la pantalla, no por el motor; se reportan aparte y no se ocultan.

### Modo separado (predeterminado, garantizado)

`sticker whatsapp enviar-audio|enviar|enviar-lote --modo separado`

1. Envía el **sticker animado** (WebP 512×512, ≤ 499 KB, 10 s o segmento).
2. Envía una **nota de voz** Ogg/Opus (`ptt: true`, `seconds` y `waveform`) que
   **cita al sticker** mediante `contextInfo.quotedMessage`.
3. Antes de enviar, elimina `sound-sha256` del EXIF 0x5741.
4. Si WhatsApp cierra el socket después del sticker, reconecta y reintenta
   **solo el mensaje que faltaba**; nunca reenvía el sticker que ya tiene
   `messageId`.
5. Guarda `operacionId`, orden `['sticker','audio']`, ambos `messageId`, hashes
   y estados en `whatsapp/operaciones.jsonl`.
6. El JSON declara `separado: true`, `audioIntegrado: false`,
   `contenido: "sticker+audio_separado"`, `stickerMessageId` y
   `audioMessageId`. La app no considera éxito si falta uno de los dos.

### Modo nativo (experimental)

`--modo nativo` envía **un solo** `audioStickerMessage` (campo 134) con
`seconds` y `waveform`. El JSON declara `audioIntegrado: true` y advierte que la
reproducción depende del despliegue de Meta.

### Corrección de acuses en 2.63.5

`whatsapp recibos` reconstruía los códigos desde cero. Si una operación ya tenía
el audio entregado (`codigoAudio = 3`) y el sticker seguía aceptado, una
consulta posterior devolvía ambos como «aceptado». Ahora inicializa cada rol con
los códigos ya guardados (`codigoSticker`, `codigoAudio`, `codigoMensaje`) y solo
los eleva con acuses nuevos. Una operación no puede retroceder de ENTREGADO a
ACEPTADO por volver a escuchar.

También se subió el runtime a **39** para que el APK 2.63.5 reextraiga
`node.zip` una vez, sin tocar `whatsapp/auth/` ni la sesión vinculada. En
2.63.6 el runtime es **40** por el nuevo `sound-sticker.mjs` y `whatsapp.mjs`.

### Archivos y funciones

- `tools/terminal/whatsapp.mjs`
  - `enviarAudio`: elige modo `separado`/`nativo`, resuelve el destino y
    escribe el JSON de resultado.
  - `enviarArchivo`: variante de un solo archivo con el mismo bloque nativo.
  - `enviarSoundStickerSeguro` / `enviarSoundStickerConReintento`: construyen y
    envían el `audioStickerMessage`, con reintento de socket sin duplicar.
  - `enviarParSeparado`: sticker + nota de voz citada, reintento solo del
    mensaje que falta y registro de ambos IDs.
  - `esperarRecibo` / `esperarRecibos`: escuchan `messages.update` y
    `message-receipt.update` (estados 3 y 4).
  - `cerrarOperacionNativa`: cierra la operación nativa con el estado real.
  - `recibos`: reescucha acuses sin reenviar; conserva los códigos ya conocidos.
  - `leerOperaciones` / `escribirResultado`: historial y JSON para la UI.
- `tools/terminal/sound-sticker.mjs`: campo 134, `StickerMessage.audioMessage`
  (26), `seconds`, `waveform` de 64 barras y `stripSoundMetadata` para el modo
  separado.
- `app/src/main/assets/terminal/sticker.sh`: `whatsapp_enviar_audio`, opciones
  `--modo`, `--resultado`, `--esperar-entrega` y comando `whatsapp recibos`.
- `app/src/main/java/com/dujani/soundsticker/SoundStickerSendFlow.kt`: modelo
  `Envio`, `Destino.esPropio`, estados legibles y parseo del JSON.
- `app/src/main/java/com/dujani/soundsticker/TerminalActivity.kt`: presenta
  Aceptación, Entrega, Lectura y Reproducción por separado, con los IDs.
- `app/src/main/java/com/dujani/soundsticker/MainActivity.java`: selector de
  destinatarios, advertencia de chat propio y casilla de modo nativo.
- `app/src/main/java/com/dujani/soundsticker/TerminalEnvironment.kt`: runtime
  `VERSION = "39"` para reextraer el motor.
- `app/src/androidTest/java/com/dujani/soundsticker/SoundStickerSendFlowTest.kt`:
  12 pruebas del flujo, modos, IDs y estados.
- `app/src/main/assets/terminal/node.zip`: Baileys 7.0.0 + `whatsapp.mjs`
  actualizado; se regenera con `tools/package-whatsapp-runtime.sh`.

### Interfaz

- Casilla **«Usar sound sticker nativo (experimental)»** en el selector de
  destinatario; desmarcada = garantizado.
- El resultado muestra «Sticker + nota de voz (2 mensajes). El audio no va
  incrustado» o «Sound sticker nativo (1 mensaje)…», nunca ambos a la vez.
- El panel de resultado separa **Aceptación**, **Entrega**, **Lectura** y
  **Reproducción**. La reproducción solo se marca «comprobada» si existe una
  prueba real; WhatsApp no emite un evento que demuestre que el audio sonó.
- Se mantienen: audio por segmento, lotes, selector de chats/grupos,
  destinatarios por Baileys y calidad visual. Duraciones 1–10 s garantizadas y
  20/30 s experimentales; WebP con objetivo de 500 KB y hasta 950 KB cuando el
  sound sticker lo necesita.

### Seguimiento de estados y acuses

Cada operación usa una máquina de estados explícita:

`PREPARANDO → VALIDADO → ENVIANDO → ACEPTADO_POR_SERVIDOR → ENTREGADO → LEIDO`

con `ERROR` y `PENDIENTE_DE_RECIBO` como estados terminales alternativos. El
estado interno sigue siendo el que producen los recibos (`preparando`,
`validado`, `enviando`, `aceptado`, `entregado`, `leido`, `pendiente`,
`error`); la tabla `FASES_ENVIO` solo lo nombra en mayúsculas y la interfaz
muestra «Fase: …». Las reglas son:

1. `ACEPTADO` solo significa que WhatsApp devolvió un `messageId`.
2. `ENTREGADO` exige `messages.update` con estado ≥ 3 **o**
   `message-receipt.update` con `receiptTimestamp`.
3. `LEIDO` exige estado 4 **o** `readTimestamp`/`playedTimestamp`.
4. En el modo separado se esperan **los dos** mensajes con un solo oyente;
   así no se pierden los acuses del audio que llegan mientras se espera el
   sticker.
5. `whatsapp recibos --esperar <s>` vuelve a escuchar los acuses de las
   operaciones pendientes y actualiza `operaciones.jsonl` sin reenviar nada.
6. La reproducción queda como `pendiente_verificacion`: no se convierte en
   éxito por la aceptación del servidor.

Cada línea de `operaciones.jsonl` registra: `operacionId`, modo, JID, tipo de
conversación, fecha, IDs de sticker/audio, hashes, bytes, duración del audio,
versión de Baileys, versión web, estados, entrega, lectura, reproducción y el
error exacto cuando falla.

## 6. Pruebas reales de esta ronda

### Ronda 2.63.6 (2026-12-06)

Pares generados en el dispositivo con el FFmpeg interno, perfil
`equilibrado`, a partir de `motion_30s_20261205_030731.mp4`:

| Duración | WebP | Resolución / FPS | Ogg/Opus | Desfase | Resultado |
|---|---|---|---|---|---|
| 10 s | 889 420 B (868.6 KB) | 512×512 · 15 fps · 150 fotogramas | 143 994 B (9.99 s) | 0.0135 s | válido |
| 20 s | 806 698 B (787.8 KB) | 512×512 · 15 fps · calidad 26 | 230 159 B (20.00 s) | 0.0065 s | válido |
| 30 s | 904 244 B (883.1 KB) | 512×512 · 15 fps · calidad 12 | 232 429 B (30.00 s) | 0.0065 s | válido, experimental |

Los tres pares usan **15 fps**, el mismo FPS que el par de 10 s, y cubren la
duración completa. Para que 20/30 s quepan en 950 KB el perfil equilibrado
baja la calidad (26 y 12 respectivamente); no baja los FPS ni recorta el
vídeo. El fotograma de 30 s se ve con bloques: es el coste real de 30 s a
15 fps dentro del límite. Si el clip no cupiera ni con calidad 9, el script
probaría 12/10 fps con un aviso explícito, pero en esta prueba no hizo falta.

### Ronda 2.63.10 · cierre de validación (2026-12-07)

Sin cambios en el motor ni en el aspecto acordado: se corrigió la convivencia
del fondo animado con las pruebas y con el ajuste «reducir movimiento».

| Comprobación | Resultado real |
|---|---|
| Fondo y accesibilidad | `GlobalAnimatedBackground` observa `animator_duration_scale`; si cambia con la app abierta, pausa o reanuda el bucle sin reiniciar la pantalla |
| Pruebas instrumentadas | `SoundStickerTestRunner` activa `AnimacionesUi.reducirForzado` en el proceso de la app; el fondo dibuja un fotograma fijo y Compose alcanza el estado inactivo |
| Aislamiento de pruebas | `WhatsAppSegundoPlanoCliTest` detiene el servicio antes de simular el reinicio; la primera pasada de 2.63.10 detectó un servicio residual y falló solo esa comprobación |
| Suite final | **226 pruebas · 223 ejecutadas · 3 omitidas · 0 fallos**, en dos pasadas consecutivas (Android 16 / API 36, 1216×2688) |
| Interfaz revisada | Cabecera `SoundStickerStudio`, cinco secciones y reproductor de **180 dp** visibles en capturas del dispositivo |
| APK | `2.63.10 / 135`; SHA-256 `762450be904dc07f7a82485b736e9021309a1600ec1b375458ce167daf8e6e72` |

El runner no cambia ajustes del sistema: el interruptor vive solo en el proceso
de pruebas. La app instalada sigue animando el fondo y respeta el ajuste real
del usuario.

### Ronda 2.63.9 · interfaz de cinco secciones (2026-12-06)

Actualización visual sin reescribir el motor: se conservaron `MainActivity`
programático, `ThemeManager`, `GlobalBackgroundView`, `SeasonCalendar` y
`NativeVideoPlayer`. No se modificaron FFmpeg, WebP, audio ni Baileys.

| Comprobación | Resultado real |
|---|---|
| Dispositivo | nubia **NX789J** (RedMagic 10 Pro), Android **16 / API 36** |
| Pantalla | 1216 × 2688 px; densidad física 520 dpi, override **452 dpi** |
| Secciones | CREAR STICKERS · AÑADIR A WHATSAPP · PREPARAR PACKS · ENTREGA · ARCHIVOS Y HERRAMIENTAS |
| Renombrados | `CREAR VÍDEO MP4`, `REPETIR VÍDEO CORTO`, `ESCUCHAR AUDIO`, `AÑADIR PACK`, `AÑADIR PACK ANIMADO`, `STICKERS CON FOTOGRAMAS`, `STICKER SIN AUDIO`, `STICKER CON AUDIO`, `OPTIMIZAR STICKERS`, `REENVIAR ÚLTIMO STICKER`, `ENVIAR`, `BUSCAR PACKS ZIP / STK`, `ARCHIVOS CREADOS`, `TERMINAL` |
| Progreso animado | `Codificando WebP animado…` → `Creando animación…` (solo texto; sin tocar el codificador) |
| Reproductor ENTREGA | 300 dp → **180 dp** de alto; proporción, centrado, pausa/reanudación y STOP |
| Bordes animados | `AnimatedBorders` + `GlowingBorderDrawable`; fase nueva por apertura, pausa en `onStop`, reanudación en `onResume` |
| Mayúsculas | `UiText` actúa en la capa de presentación (`TransformationMethod`) y restaura la grafía **SoundStickerStudio**; los `EditText` y los datos internos no se transforman |
| Temas automáticos | `SeasonCalendar` valida festividades, estaciones, hemisferio y región; elegir un fondo a mano desactiva la temporada automática |
| Fondos | `BackgroundEngineTest` dibuja cada tema estacional/festivo y comprueba píxeles reales |
| Compilación | `:app:assembleDebug` correcta; APK 2.63.9 / 134 |
| Pruebas instrumentadas | **226 pruebas · 223 ejecutadas · 3 omitidas · 0 fallos** en emulador Android 16 (misma API/ABI) |
| Pruebas corregidas | `DashboardUiTest` espera `SoundStickerStudio`; `ThemePresetUiTest` desplaza la lista antes de buscar `IDIOMA DE LA APP` |

El reproductor se verificó con el vídeo restaurado de la sesión (576×1024,
52 s, con audio). El botón `REPRODUCIR` inicia la reproducción, `PAUSA`
detiene sin reiniciar y `REANUDAR` continúa; al terminar vuelve al primer
fotograma y muestra la portada. En `onStop` se pausa y se libera la superficie.

### Ronda 2.63.8 · Shizuku real (2026-12-06)

Se añadió integración real con **Shizuku 14.0.43-next**
(`moe.shizuku.privileged.api`), sin root y sin simular privilegios. El
dispositivo ya tenía Shizuku instalado y su servicio activo; la app ahora lo
detecta, solicita el permiso con la API oficial y lee datos con el UID real de
Shizuku.

| Comprobación | Resultado real |
|---|---|
| Paquete Shizuku | instalado (`moe.shizuku.privileged.api`, 14.0.43-next) |
| Servicio | activo, API 13 |
| Privilegio | **ADB (UID 2000)**, no root |
| Permiso de la app | **CONCEDIDO** (`checkSelfPermission`) |
| `sticker shizuku props` | `ro.product.model=NX789J`, Android 16 / API 36, `ro.boot.slot_suffix=_a`, `ro.build.ab_update=true` |
| `sticker shizuku logcat 200` | comando real; 0 líneas de WhatsApp en el búfer actual |
| `sticker shizuku prefs` | ajustes global/secure/system y metadatos de WhatsApp; valores sensibles ocultos |
| `sticker shizuku diagnostico` | 1 279 líneas: estado, props, logcat, ajustes, WhatsApp, batería, térmica (CPU 40–43.6 °C) y almacenamiento |
| `sticker shizuku shell "getprop ro.product.model"` | `NX789J` |
| `sticker shizuku shell "reboot"` | rechazado por lista blanca de solo lectura |
| `sticker shizuku shell "rm …"` | rechazado por lista blanca de solo lectura |
| APK 2.63.8 / 133 | SHA-256 `b48c48eb…` |
| `sticker.sh` extraído | idéntico al asset, SHA-256 `c0b7adc6…` |

La terminal no puede usar `content call` con el UID de la app
(`ACCESS_CONTENT_PROVIDERS_EXTERNALLY` es un permiso de shell). Por eso el
puente de la terminal usa un **receptor propio no exportado** al que envía un
broadcast explícito y que escribe la salida en
`registros/shizuku-<método>.txt`; el proveedor exportado queda para ADB y
comprueba `Binder.getCallingUid()` (solo UID propio, 2000 o 0). La pantalla de
permiso (`sticker shizuku pedir|panel`) también se abre desde el proceso de la
app: `am start` desde el UID de la app se rechaza porque el comando se
identifica como `com.android.shell` y no coincide con el UID llamante.

**Límite real de las preferencias internas.** Con Shizuku iniciado por ADB,
`/data/data/com.whatsapp/shared_prefs` sigue siendo inaccesible: el propio
Android se lo niega al UID 2000 (`run-as: package not debuggable`). Sería
falso decir que Shizuku por ADB las lee. La app implementa la ruta de root: si
`Shizuku.getUid()` es 0, muestra los nombres de clave de
`shared_prefs/*.xml`; si es 2000, explica el límite en vez de inventar datos.
Para obtenerlas en este equipo haría falta iniciar Shizuku con root o tener un
segundo dispositivo con root.

**Pruebas.** `ShizukuBridgeTest` añade 6 pruebas instrumentadas (estado,
propiedades/A-B, logcat, ajustes, proveedor y bloqueo de escritura). La suite
del motor más Shizuku pasa **60/60** (0 omitidas, 0 fallidas).

### Ronda 2.63.7 · Directiva 17 (2026-12-06)

El motor optimizado se probó con el APK **2.63.7 / 132** y el runtime **42**
recién instalados. El `sticker.sh` extraído coincide byte a byte con el asset
del APK (SHA-256 `4c1ad26d…c5349d2`).

| Prueba | Resultado |
|---|---|
| Suite instrumentada del motor (5 clases) | **54/54**, 0 omitidas, 0 fallidas |
| `audio crear` 10 s tras instalar el APK | 6.0 s (equipo caliente), WebP idéntico `9ff9c544…`, `audio validar` OK |
| `video convertir` 4 s | WebP 512×512, 15 fps, par válido |
| `audio crear` con entrada solo audio | Ogg/Opus válido, sin WebP, mensaje correcto |
| `audio lote` 2 segmentos | 2 pares WebP+Ogg, tiempos por segmento reales |
| `audio cancelar` a mitad de 30 s | tarea `cancelada`, sin WebP ni Ogg huérfanos |
| Caché (segunda ejecución idéntica) | 132 ms frente a 3 285 ms en frío |
| `whatsapp estado` | sesión **VINCULADA** |
| `whatsapp recibos --esperar 25` | **0 de 18** actualizadas; aparecen errores `Bad MAC` de la sesión |

Los envíos reales de 10/20/30 s de las rondas anteriores siguen **aceptados
por el servidor** sin un acuse de entrega nuevo; no se presentan como
entregados. Los errores `Bad MAC` al escuchar acuses indican un estado de
sesión degradado en el dispositivo secundario, no un fallo del motor de
stickers; se documentan y no se ocultan.

`audio validar [archivo]` confirmó Opus 48 kHz mono, duración sincronizada
(≤ 0.25 s) y 512×512. También se corrigió el despachador: antes descartaba el
archivo indicado y validaba siempre el último generado, así que una validación
de 30 s podía estar midiendo el par de 20 s. Se corrigió además el cálculo de
duración del WebP: libwebp_anim
fusiona fotogramas idénticos y reparte su tiempo, así que `nb_frames / fps`
daba 29.8 s para un clip real de 29.999 s. Ahora se suman las duraciones
reales de paquete, y el audio se alinea a 29.999 s en vez de recortarse.

Envíos nativos reales de esta ronda:

| Operación | Destino | Mensaje | Duración | Estado |
|---|---|---|---|---|
| `ss_mxbctv2m_1e6b3389` | Individual BROTHER O | `3EB0EA575381601BDEBBC9` | 10 s | aceptado por servidor |
| `ss_mxbcvqob_48bc6a28` | Grupo `120363431530305052@g.us` | `3EB05CCEA947C347D29156` | 20 s | aceptado por servidor |
| `ss_mxbcxink_b1df9f8f` | Individual BROTHER O | `3EB0FBF6D7F5965118F64B` | 30 s | aceptado por servidor |
| (envío final) | Individual BROTHER O | `3EB03BA33375E28B298104` | 10 s | aceptado por servidor |
| (30 s · 4 fps, anterior) | Individual BROTHER O | `3EB0046D8AEA43C7273ACA` | 30 s | aceptado por servidor |
| (20 s · 15 fps, final) | Grupo `120363431530305052@g.us` | `3EB02FCE987F3E5545A7B4` | 20 s | aceptado por servidor |
| (30 s · 15 fps, final) | Individual BROTHER O | `3EB06B220F684134A50C69` | 30 s | aceptado por servidor |

El primer envío de 30 s (`3EB0D56F6A7E3D3F007CAC`) declaró 512×512 mientras el
archivo era 384×384; se corrigió `stickerMessage.width/height` leyendo el
`VP8X` y se reenvió como `3EB0FBF6D7F5965118F64B`, ya con 384×384.

Verificación byte a byte del WebP subido en el envío de 10 s:

- SHA-256 del Ogg/Opus: `ojlzNExS12WclzmtvS9HGEIvNIzF2Vs793FJsiohMMI=`.
- `sound-sha256` del EXIF: el mismo valor.
- SHA-256 base64 del buffer con EXIF: `MrF+BtssKIu0W8TNrPrKy+Jex8WogQTogEO4tMoJg58=`,
  idéntico al `sticker.fileSha256` del diagnóstico de Baileys.
- `VP8X flags = 0x1a` (ANIM + EXIF + ALPHA); chunks `VP8X, ANIM, ANMF…, EXIF`.
- `ffprobe`: 512×512, 15 fps, 150 cuadros, sin errores.

La misma comprobación se repitió con el par final de 30 s a 15 fps
(`3EB06B220F684134A50C69`):

- SHA-256 del Ogg: `/rtIudUbvSmvBv1h+CXJLycwY20SwtF4zdPX92Bovfo=`;
  `audioSha256Local` del diagnóstico coincide.
- SHA-256 base64 del buffer con EXIF:
  `WiV/ms5aVRG/6Wiz6v4u6z/sWLu1pnkmvQOQw7bp7JM=`, idéntico al
  `stickerCampos.fileSha256` que subió Baileys.
- `VP8X flags = 0x1a`, 512×512, último chunk `EXIF`, `sound-sha256` correcto.
- 447 bloques `ANMF` que suman **29 999 ms**; el audio dura 30.0055 s y el
  mensaje declara `seconds: 30`. No hay recorte a 10 s en el archivo enviado.

Los acuses de entrega de estos tres envíos seguían pendientes al cierre de la
ronda (`whatsapp recibos --esperar 120`: 0 actualizados). No se presenta como
entregado lo que solo está aceptado.

Un intento previo falló con `EACCES` al abrir
`/data/data/com.termux/files/usr/tmp/...` porque la prueba por `adb shell` no
heredaba `TMPDIR`. Se registró como `ERROR` (`ss_mxbctkz3_d7479aaa`) y se
repitió con `TMPDIR=<app>/files/terminal/tmp`; no es un fallo de la app.

### Envíos nativos (un solo mensaje)

| Operación | Destino | Mensaje | Estado | Entrega |
|---|---|---|---|---|
| `ss_mxa5ntqd_0dbb8ee1` | Individual BROTHER O `5219212226072@s.whatsapp.net` | `3EB03CAA39E683094B9EF3` | entregado (3) | confirmada |
| `ss_mxa5r6eg_78de8d36` | Grupo `120363415675633169@g.us` | `3EB050EE1C850B1FF9B047` | entregado (3) | confirmada |
| `ss_mxa5povu_763139e3` | Grupo `120363431530305052@g.us` | `3EB0E2A86927F014C7EA03` | aceptado (0) | pendiente |

En el chat propio, el sticker nativo `3EB05FEFD84000FEEC2372` (operación
anterior) se descargó, mostró el icono de sonido activo y **solicitó foco de
audio a WhatsApp** (visto en `dumpsys audio`); no apareció el error de
reproducción en las capturas. Es evidencia de reproducción local, no del
receptor.

### Envíos separados (dos mensajes)

| Operación | Destino | Sticker | Audio | Estado |
|---|---|---|---|---|
| `ss_mxa5x2j4_472753db` | Individual BROTHER O | `3EB0F283A7E1256B5D53CF` aceptado (0) | `3EB019FB87A95A026EB638` entregado (3) | aceptado; audio entregado |
| `ss_mxa5z2cy_02b1163e` | Grupo `120363431530305052@g.us` | `3EB0F2DE0EF426A405F61D` entregado (3) | `3EB0374043B6D4C0FCA44B` entregado (3) | entregado (3) |

En el grupo se confirmó la entrega de **ambos** mensajes. En el individual, la
nota de voz se entregó y el sticker quedó aceptado; el estado de la operación
sigue «pendiente» porque la regla exige los dos mensajes.

### Rondas anteriores (contexto)

- Pack `3EB0A204BAF1B9F29E4B74`, animado `3EB07FA5FFDA5C7C163316` y envío a
  BROTHER O `3EB008FD07CDB35899DE58` (entregado, código 3). Fueron envíos de una
  sola pieza; esta ronda se centró en el par con audio.
- Los envíos de esta ronda se hicieron por CLI con la interfaz en segundo plano.
  El mensaje queda en los servidores de WhatsApp y no depende de que la APK
  creadora siga abierta; la reproducción en el receptor no se pudo comprobar.

### Acuses y pruebas instrumentadas

- `whatsapp recibos --esperar 30`: **1 de 10** operaciones actualizada;
  `ss_mxa5r6eg_78de8d36` pasó a entregado. Las demás siguen pendientes de un
  acuse nuevo.
- `whatsapp recibos --operacion ss_mxa5x2j4_472753db --esperar 2`: tras la
  corrección, informa `estadoAudio: entregado` y `estadoSticker:
  aceptado_por_servidor`, sin retroceder el audio.
- Suite instrumentada `SoundStickerSendFlowTest`: **12/12 correcta** (0
  omitidas, 0 fallidas) en el dispositivo NX789J / Android 16.
- Suites de CLI `WhatsAppCliTest` + `SoundStickerCliTest`: **21/21 correcta**
  (0 omitidas, 0 fallidas).
- El APK instalado es **2.63.8 / 133**; el runtime extraído es **42** y la
  sesión sigue `vinculado`.

## 7. Limitaciones

- Sin un **segundo dispositivo receptor** no se puede afirmar que el
  destinatario escuchó el audio; solo se mide aceptación y entrega.
- Con Shizuku por **ADB** ya se leen AB props, `logcat`, `dumpsys`, `settings`
  y `appops` (2.63.8). Las **preferencias internas** de WhatsApp
  (`/data/data/com.whatsapp/shared_prefs`) siguen requiriendo **root**: el UID
  2000 no puede leerlas y Android lo bloquea. La app lo detecta, lo explica y
  muestra los nombres de clave solo si Shizuku corre como root; no se
  inventan valores.
- El modo nativo puede verse como sticker mudo en receptores sin el rollout.
- Los envíos de 10/20/30 s de esta ronda quedaron **aceptados por el servidor**
  sin acuse de entrega durante la ventana de escucha; no se afirma entrega.
- La reproducción de 20/30 s no se pudo probar en el receptor. 30 s se genera
  completo a **512×512 y 15 fps** (mismo FPS que el de 10 s) bajando la
  calidad a 12 para caber en 950 KB; se ve con bloques y el receptor aún
  podría reproducir solo los primeros 10 s por su propio reproductor. El
  archivo enviado contiene 29.999 s y declara 30 s, no está truncado.
- En **sticker animado sin audio** el límite es 500 KB. Con este vídeo, 10 s
  requiere 15 fps/calidad 26 y 30 s requiere 6 fps/calidad 9; es una
  limitación del formato, no una optimización de velocidad. Si se necesita
  más fluidez, hay que acortar el clip o usar el sound sticker de 950 KB.
- `whatsapp recibos --esperar` devolvió **0/18** acuses y errores `Bad MAC`;
  la sesión figura vinculada pero el almacén de señales está degradado. Hace
  falta volver a vincular o reparar la sesión para recibir acuses nuevos.
  **(Superado el 2026-12-07:** la causa era la propiedad del socket y la
  escritura no atómica del almacén; tras `wa-auth.mjs` + `socket.owner` el fondo
  descifró 2 mensajes sin Bad MAC nuevos. Los 5.230 eventos siguen siendo
  históricos y los 18 acuses pendientes no se declaran entregados.)
- Las pruebas de UI `FileCenterUiTest` y `ThemePresetUiTest` fallan por
  ambigüedad de nodos/estado de la pantalla, no por el motor; las 5 clases del
  motor más `ShizukuBridgeTest` pasan 60/60.
- Algunos grupos no devuelven acuse de entrega; la operación queda «aceptada»
  aunque el mensaje haya llegado.
- No se recibió acuse de **lectura** (código 4) en las pruebas; `lectura` sigue
  «pendiente» y no se presenta como confirmada.
- El modo separado son **dos mensajes**. Es honesto y garantizado, pero no es
  «audio dentro del sticker»; se presenta como tal en la UI y en el JSON.
- El `waveform` es una estimación por tamaño de paquete, no una medición de
  loudness.

## 8. Conclusión

El formato nativo está correctamente construido y **ya se demostró entrega real
de un único `audioStickerMessage`** en chat individual y en grupo, además de
reproducción local en el dispositivo emisor. En 2.63.6 se corrigió una causa
concreta y verificable: el WebP ahora marca el bit EXIF del `VP8X` y declara
sus dimensiones reales. El buffer subido coincide byte a byte con el que
declara `sound-sha256`.

Lo que sigue sin poder demostrarse desde el emisor es la reproducción física en
el receptor: depende del rollout de Meta y de un dispositivo de prueba
independiente. Los envíos de 10, 20 y 30 s de esta ronda fueron aceptados por el
servidor; sus acuses de entrega no llegaron en la ventana de escucha.

La Directiva 17 se cumple en los escenarios medidos: **2.32×** en 10 s,
**2.46×** en 20 s, **2.48×** en 30 s, **2.11×** en packs de 3 sound stickers, **2.22×** en un pack variado y
**2.31×** en animado de 20 s (el único animado que la referencia podía
completar con este vídeo). El WebP elegido es byte a byte el mismo (SHA-256
idéntico), sin tocar resolución, FPS de los sound stickers, duración ni
calidad. Los animados de 10/30 s que antes fallaban ahora se generan completos
(15 fps/calidad 26 y 6 fps/calidad 9 respectivamente) con aviso, porque el
límite de 500 KB es del formato. La caché reduce una repetición idéntica a
132 ms.

Para el objetivo «el destinatario escucha el audio hoy», la única vía
**garantizada** sigue siendo el par sticker + nota de voz, y esta ronda confirmó
su entrega completa en un grupo. El modo nativo queda como experimental, con
entrega real verificable y una advertencia explícita. La app no mezcla ambos
resultados ni inventa «reproducción comprobada»: aceptación, entrega, lectura y
reproducción se muestran por separado.

## 9. Predictor de calidad (motor 2026-12-07, encima de 2.63.10)

### 9.1 Problema medido

La escalera probaba las calidades altas primero. En el clip de prueba
`motion_30s_20261204_200349.mp4` (30 s, 576×1024, mucho movimiento), un sound
sticker de 20 s gastaba tres oleadas (14 s cada una) en 82/68/54 (3,8/2,8/2,5 MB)
antes de llegar a algo que cupiera. Lo mismo pasaba a 10 s: la mejor opción
real (15 fps, Q15) se alcanzaba tras 14,6 s y, con el límite de 928 KB, el
motor anterior incluso fallaba porque la escalera de 10 s saltaba de Q9 a
12 fps con Q68/Q54 en vez de bajar la calidad.

### 9.2 Qué se cambió

- `predecir_calidad_webp()`: tres ventanas de 1 s (25/55/85 %), un fotograma
  clave y tres anclas de calidad (base del perfil, mínima y 9). Modelo
  `tamaño ≈ clave + (n-1) · delta medio`, escalado por FPS y por área.
- El candidato estimado y el siguiente escalón se codifican en segundo plano
  (`nice -n 19`) mientras corre la primera oleada; la siguiente oleada ya no
  se lanza si alguno cabe.
- Aborto temprano: si ni el último escalón cabe con 25 % de holgura, se
  informa el tamaño estimado en segundos.
- Escalera de 10 s: se añaden `10:Q_MIN`, `10:9` y `8:9`. Antes un animado de
  10 s y 500 KB fallaba aunque 8 fps/Q9 cupiera (415 KB).
- `MOTOR_VERSION=2026-12-07-predictor-14` invalida la caché SHA-256 anterior.

### 9.3 Medición (3 ejecuciones, mediana, `STICKER_SIN_CACHE=1`)

| Escenario | Antes 2.63.10 | Ahora | Factor | Salida |
| --- | --- | --- | --- | --- |
| sound 5 s | 4,29 s | 2,83 s (rango 2,6–4,6) | sin cambio claro | Q82 · 733,2 KB |
| sound 10 s | falla a 14,63 s | 5,03 s | 2,9× (y ahora completa) | Q15 · 868,3 KB |
| sound 20 s | 54,81 s | 7,60 s | 7,2× | 10 fps · Q9 · 914,3 KB |
| sound 30 s | 78,2 s (falla) | 9,1 s (falla con estimación) | 8,6× | — |
| animado 10 s / 500 KB | falla | ≈6 s | — | 8 fps · Q9 · 415,4 KB |

El tamaño y el SHA-256 del WebP elegido en 5 s y 20 s coinciden con la
referencia: el predictor no degrada la salida cuando la calidad base ya cabía.
En 10 s el WebP (868,3 KB, Q15) es el mismo que habría elegido la escalera
completa, pero en 5 s en vez de 14,6 s. La caché sigue devolviendo el par
completo: dos ejecuciones idénticas dan SHA-256 iguales en `.webp` y `.ogg`.

Perfil de etapas del caso de 10 s (4,9 s en total): 0,28 s de preparación y
audio, 3,35 s de oleada (3 codificaciones en paralelo), 0,35 s de espera del
predictor, 0,16 s de elección y ~0,7 s de validación y copia. El predictor no
añade tiempo porque su codificación termina dentro de la sombra de la oleada.

### 9.4 Límites de esta medición

- Un solo clip de origen. Otro contenido puede desviar la estimación; para eso
  el candidato estimado lleva un respaldo y la escalera completa sigue
  disponible.
- El equipo es compartido: se observaron picos de 30–190 s en ejecuciones
  aisladas por contención de otras apps. Las medianas se tomaron con el equipo
  a 34–38 °C y sin procesos ajenos pesados.
- El motor Java (`WebpOptimizer` + MediaCodec) se midió aparte: transcode
  2,1/3,2/4,8 s para 10/20/30 s, pero la codificación WebP tarda 103/180/428 s
  y a 30 s no cabe en 500 KB. Por eso la ruta rápida sigue siendo FFmpeg y no
  se declara MediaCodec como aceleración del sticker.
- Sigue sin verificarse la reproducción de audio en un dispositivo receptor
  distinto: eso depende de la sesión de WhatsApp y de un segundo equipo.

## 10. Auditoría real de WhatsApp (2026-12-07, runtime 55)

La auditoría se ejecutó en el dispositivo sin borrar credenciales y sin
revincular. Cada etapa se declara por separado y con su propia evidencia; una
etapa no se deduce de otra.

| Etapa | Estado | Evidencia de la ejecución |
|---|---|---|
| `SOCKET_CONECTADO` | CORRECTO | fondo con pid vivo, `conexion.json` en `conectado`, latido de 3 s |
| `SESIÓN_VINCULADA` | CORRECTO | `5212821325108:12@s.whatsapp.net` |
| `CREDENCIALES_PERSISTIDAS` | CORRECTO | 16.860 archivos · 2,5 MB · 1.664 sesiones · 315 claves de emisor · 19 app-state · 0 corruptos · 0 vacíos |
| `DESCIFRADO_FUNCIONAL` | CORRECTO en esa ejecución | el fondo descifró 2 mensajes y `cripto.log` tenía 0 Bad MAC con hora |
| `ENVÍO_CONFIRMADO` | CORRECTO | 5 acuses ≥ 2 (2 aceptados por servidor + 3 entregas históricas); 22 operaciones con identificador |
| `RECIBOS_FUNCIONALES` | ADVERTENCIA | 3 entregas históricas; 18 operaciones actuales sin acuse |
| `RECEPCIÓN_CONFIRMADA` | ADVERTENCIA | 3 entregas de rondas anteriores; las 18 actuales siguen pendientes |
| `REPRODUCCIÓN_VERIFICADA` | NO_VERIFICABLE | requiere un segundo dispositivo autorizado |

**Bad MAC.** Los 5.230 eventos de `fondo.anterior.log` (3.684) y `fondo.log`
(1.546) son registros heredados sin hora. `cripto.log` se creó para anotar solo
los eventos nuevos con fecha y hora; en esta ejecución no contenía ninguno. Por
eso el indicador pasó a CORRECTO **solo para la ejecución con mensajes
descifrados**, no porque los históricos se hayan borrado o reparado. Si se
reinicia el fondo, el contador de mensajes vuelve a cero y el panel muestra
ADVERTENCIA hasta que vuelva a descifrar; así se evita un éxito ficticio.

**Por qué 0/18 no es entrega.** La máquina de estados es
`CREADO → PROCESANDO → ENVIANDO → ACEPTADO_POR_SERVIDOR → ENTREGADO →
REPRODUCCIÓN_VERIFICADA`. Un código 0/1 solo indica que hay un identificador
local; el 2 confirma que el servidor aceptó; el 3 que llegó al dispositivo; el 4
que se abrió. Ninguno de ellos confirma que el audio se haya reproducido. Las
18 operaciones pendientes se muestran como ADVERTENCIA, y `recibos
--diagnostico` imprime para cada una las etapas A–F: archivo, mensaje
serializado, aceptación, recepción, representación y audio. Las etapas E y F
quedan NO_VERIFICABLE desde el emisor.

**Propiedad del socket.** `whatsapp/socket.owner` contiene `{pid, rol}`. El
servicio de fondo lo libera antes de confirmar la pausa y la CLI falla si no lo
obtiene, en vez de abrir un segundo socket sobre el mismo almacén Signal. La
auditoría usa `leerPropietario({limpiar:false})` y no retira el archivo. Los
errores `EACCES` de `link()` y de `process.kill(pid, 0)` en Android se
resolvieron con `openSync(..., 'wx')` + `fsync` y con la comprobación de
`/proc/<pid>`.

**Panel de diagnóstico.** `DiagnosticoActivity` (Compose) y
`DiagnosticoStore` (DataStore) muestran ocho indicadores con estado, hora local,
resultado, evidencia, causa y solución, además del motor Node/FFmpeg, las
salidas de Android (`dumpsys activity exit-info`) y Shizuku. Cada tarjeta tiene
botón para repetir la prueba. La captura del 2026-12-07 07:49 muestra los
estados reales: credenciales CORRECTO, recibos ADVERTENCIA, envío CORRECTO,
recepción ADVERTENCIA y reproducción NO_VERIFICABLE.

## 11. Medición controlada de rendimiento (2026-12-07)

`tools/medir-rendimiento.sh` mide con `STICKER_SIN_CACHE=1` y
`STICKER_PERFIL=1`, 3 repeticiones por escenario, sobre
`motion_30s_20261204_200823.mp4`. Guarda `registro.csv` (una fila por
repetición) y `resumen.json` (mínimo, máximo, media, mediana y p95). El tiempo
usa `/system/bin/date +%s%3N` porque `/proc/uptime` no es legible por el UID de
la app en Android 16; `TMPDIR` se mueve a `cache/` para que los programas del
sistema no intenten escribir en `/data/local`.

| Duración | Reps | Mínimo | Mediana | Media | Máximo | p95 | Salida elegida |
|---|---|---|---|---|---|---|---|
| 10 s | 3 | 4.776 ms | 6.963 ms | 6.252 ms | 7.016 ms | 7.016 ms | 512×512 · 15 fps · Q15 · 815,9 KB |
| 20 s | 3 | 8.900 ms | 12.647 ms | 11.590 ms | 13.223 ms | 13.223 ms | 512×512 · 10 fps · Q9 · 878,3 KB |

Temperatura máxima por zona: 56,4–68,3 °C en 10 s y 56,9–63,3 °C en 20 s, con
la zona más caliente cambiando entre `pmih010x_lite_tz` y `cpu-0-*`. La memoria
disponible se mantuvo en 4,9–5,1 GB. La temperatura de batería y la carga media
aparecen como `N/D` y `no disponible`: `dumpsys battery` y `/proc/loadavg` no
son legibles desde el proceso de la app; no se inventan valores.

Estos tiempos son **más lentos** que los de §9.3 (mediana 5,03 s para 10 s y
7,60 s para 20 s). La diferencia es real y medible: el equipo estaba compartido,
con otras aplicaciones activas y picos térmicos; las 3 repeticiones incluyen
esos picos en el máximo y en el p95. Las cifras de §9.3 se tomaron en una
ventana más tranquila y no deben presentarse como garantía. La medición
controlada sirve para comparar antes/después en las mismas condiciones, no para
prometer un tiempo fijo.

## 12. Estado de la suite instrumentada en esta ronda

La pasada final, con el dispositivo desbloqueado y la pantalla encendida,
ejecutó **224 pruebas: 221 correctas, 3 omitidas, 0 fallos** (21 min 8 s;
Android 16 / API 36, 1216×2688). APK de esa pasada:
`2.63.10 / 135`, SHA-256
`483743b628529ff408347078079b62283e4f3aeb3e2ef136f4804e13e4982d49`.

Después se ajustó `DESCIFRADO_FUNCIONAL` para que no declare CORRECTO cuando el
socket está detenido (aunque el último arranque haya descifrado mensajes): pasa
a ADVERTENCIA. El APK final quedó en SHA-256
`13b38b1f0defac5e2f3c0976c87b4ab46e0ee67540b01e1db85770ebb56f3984`
(runtime 55). Sobre ese build se reejecutaron las tres clases de CLI
(`WhatsAppSegundoPlanoCliTest`, `SoundStickerCliTest` y `StickerCliTest`):
**34/34 correctas**.

En una pasada intermedia aparecieron cuatro fallos que no eran del motor:

- `StickerFinderUiTest.buscarRecorreElAlmacenamientoYListaPaquetes` no encontró
  jerarquía Compose porque la actividad no estaba resumida con la pantalla
  bloqueada.
- `TerminalBotonesTest.salirTerminaLaActividad` esperó la actividad con la
  pantalla bloqueada.
- `MotorBenchTest.medirMotor` recibió `MediaCodec.CodecException` tras más de
  13 minutos de espera bajo contención.
- `WhatsAppSegundoPlanoCliTest.elBotonDetenerDeLaNotificacionDesactivaLaRecuperacion`
  comprobaba `servicioActivo` en cuanto los indicadores persistidos pasaban a
  `false`, antes de que el hilo principal terminara `detenerTodo()`.

Las tres primeras pasaron al repetirlas con el dispositivo desbloqueado (2, 21
y 21 minutos respectivamente). La cuarta era una carrera real de la prueba: se
corrigió para esperar también a que el servicio deje de estar activo (hasta
20 s), sin rebajar ninguna aserción. Además, `detenerTodo()` ahora escala a
`SIGKILL` si el PID registrado de Node sigue vivo después de `SIGTERM`, igual
que hacía el administrador, para que el botón DETENER no deje un proceso
huérfano. Con ambos cambios, `WhatsAppSegundoPlanoCliTest` pasa **8/8** (1
omitida por falta de sesión) y la suite completa queda en **0 fallos**.

## 13. Directivas de edición, progreso y acabado (2026-12-08)

Esta ronda se ejecutó sobre el APK `2.63.10 / 135` con SHA-256
`58a6914d009fe14f9462b27a8615e11f51fbe372885a8bef48b8c677f7ce6b13`, Android
16 / API 36, 1216×2688.

### Historial y editor 512×512

- `EditHistory` guarda instantáneas completas del proyecto (vídeo, duración,
  fragmento, encuadre, claves, fotogramas y sus encuadres, duraciones de
  movimiento, segmento y modo). Los arrastres continuos se agrupan en una sola
  entrada; deshacer y rehacer restauran el estado exacto y actualizan los
  botones. `EditHistoryTest` 6/6 y el bloque de aceptación 34/34.
- El menú del fotograma contiene **una sola** entrada `Centrar imagen`. El
  editor muestra `CENTRAR IMAGEN · 512×512` o `CENTRAR VÍDEO · 512×512`.
- `CropEditorView.stickerRect()` devuelve el cuadrado entero que se dibuja y se
  exporta. Se calcula con un único lado para evitar diferencias de 1 px; las
  pruebas comprueban que es cuadrado, que queda dentro del editor y que
  arrastrar mueve el encuadre en vivo y cierra una sola edición.
- Las claves manuales viven en `videoTrack`, se interpolan con `cropAt()` y se
  guardan/eliminan desde el editor; no existe un seguidor automático que las
  sobrescriba.

### Interfaz

- `UiText` centraliza tamaño `12 sp`, familia `sans-serif-medium` y peso `BOLD`
  para controles, opciones, menús y filas pulsables; los títulos conservan su
  jerarquía.
- La cabecera reutiliza exactamente la clase `EqualizerView` de «Información»
  (misma animación y punto dorado) dentro del contenedor de 48 dp existente.
- «Información» mantiene la ventana transparente y el fondo animado del tema.
- Las opciones de «Enviar pack» usan contornos redondeados visibles con estados
  normal, pulsado, seleccionado y deshabilitado; las filas de selección y el
  botón `VER` recibieron el mismo tratamiento.
- «Sonido de sticker experimental» solo persiste un booleano mediante
  `ExperimentalAudio`. Alternarlo 20 veces, guardarlo y volver a leerlo no
  lanza; el pack animado con audio se creó después de usar la preferencia.

### Progreso único y real

- La única barra es la horizontal bajo «REPETIR VÍDEO CORTO». Se retiraron las
  barras indeterminadas de creación, envío y de la pantalla «Información».
- `StickerProgress` publica solo la operación más reciente, mantiene el
  porcentaje monotónico, pondera las etapas y no llega a 100 sin validación.
  Un error conserva el último valor real y muestra el motivo.
- Evidencia real en el dispositivo:
  - `static_pack_test`: **100 · PACK DE IMÁGENES VALIDADO**, 4 WebP 512×512 de
    30–57 KB.
  - `audio_pack_test`: **100 · PACK CON AUDIO VALIDADO**, 4 WebP animados
    512×512 de 410–426 KB y `STK_PK-2026-12-07-WA0029.zip` de 4,6 MB
    con Ogg/Opus.
  - Exportación con claves: 4 MP4 de 5 s con audio de 5,056 s, hashes y
    fotogramas distintos, y `completado=true`, `error=null`.

### Suite

- Clases de aceptación: **34/34**.
- Suite completa sobre el APK definitivo: **258 pruebas · 0 fallos · 0
  omitidas** (1.627 s ≈ 27 min, dispositivo bajo contención).

### Límites que siguen sin poder declararse

- `RECEPCIÓN_CONFIRMADA` y la reproducción física de audio en un segundo
  dispositivo continúan **NO_VERIFICABLE** sin un receptor real.
- La lectura de logcat sigue limitada en este dispositivo; la evidencia se
  apoya en los informes propios, `dumpsys` y los registros internos.

