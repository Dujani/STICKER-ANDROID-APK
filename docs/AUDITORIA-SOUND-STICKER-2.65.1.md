# Cierre 2.65.1 · causa raíz del audio de sticker y contenedor Ogg conforme

**Versión:** SoundStickerStudio 2.65.1 (versionCode 140)
**Runtime de terminal:** 58 (`node.zip` reextraído; Baileys 7.0.0 sin cambios)
**Dispositivo de prueba:** NX789J, Android 16 / API 36, ARM64
**Fecha:** 2026-12-11
**APK:** `app/build/outputs/apk/debug/app-debug.apk`
**SHA-256 del APK:** `5e4f2ed029346a2c3f8eea55d4ca072488aac6ca39309396f34a8a581dfe0da4`

## 1. Resultado

El error **«No se puede reproducir el audio del sticker»** no lo causaba el
WebP, el EXIF ni el protobuf. Lo causaba el **contenedor Ogg que producía
`MediaMuxer`**: WhatsApp lo rechaza aunque Android y FFmpeg lo decodifiquen.

Se sustituyó únicamente el *muxing* Ogg por un escritor propio conforme a
RFC 3533 / RFC 7845. `MediaCodec` sigue codificando Opus y toda la interfaz
pública (`OpusEncoder.encode(...)`) se conserva.

Verificación real en el dispositivo:

- El Ogg de `MediaMuxer` (par real `pack1.webp` + `pack1.ogg`) reproduce el
  diálogo **«No se pudo reproducir el sonido del sticker»**.
- El mismo WebP con un Ogg generado por el nuevo escritor reproduce el audio:
  WhatsApp crea un `AudioTrack` mono de 48 000 Hz, sin diálogo de error, y el
  icono pasa a **«Sonido del sticker activado»**.
- La reproducción se comprobó en la cuenta **WhatsApp Business**
  (+52 55 6666 0107, `com.whatsapp.w4b`), distinta de la cuenta emisora
  (+52 1 282 132 5108), en el mismo dispositivo físico.

## 2. Causa raíz medida

Análisis del Ogg que fallaba (`pack1.ogg`, 30 348 bytes, 5,02 s):

| Propiedad | `MediaMuxer` (falla) | FFmpeg de referencia (reproduce) | Escritor 2.65.1 |
|---|---|---|---|
| Páginas Ogg | 254 | 8 | 8 |
| Paquetes por página | 1 | ~50 | 50 |
| Granule de la 1.ª página de audio | **0** | 48 000 | 48 000 |
| Granule final | 240 960 | 241 920 | 241 200 (5,025 s exactos) |
| Página EOS | **No** | Sí | Sí |
| OpusHead / OpusTags | Sí / Sí | Sí / Sí | Sí / Sí |

La página de datos con granule `0` indica «ningún paquete completo» y la
ausencia de EOS deja el flujo sin cierre. El reproductor de WhatsApp valida
esas condiciones; Android y FFmpeg son más tolerantes. También se confirmó
que `AudioProbe` (MediaExtractor) aceptaba el archivo inválido, por lo que la
validación previa al envío no lo detectaba.

## 3. Corrección

### 3.1 Nuevo escritor Ogg/Opus

`app/src/main/java/com/dujani/soundsticker/OggOpusWriter.java`

- Página BOS con `OpusHead` (mono, 48 kHz, pre-skip 312, familia 0).
- Página `OpusTags` (vendor `SoundStickerStudio`, sin comentarios).
- 50 paquetes por página (máximo 250 segmentos y 60 000 bytes de cuerpo).
- Granule acumulado real por página; la última página lleva la bandera EOS y
  el granule exacto de muestras solicitadas para recortar el padding.
- CRC-32 Ogg con polinomio `0x04C11DB7`, sin reflejar y sin XOR final.

`OpusEncoder` mantiene `MediaCodec` para decodificar y codificar; se eliminó
`android.media.MediaMuxer` y se bajó el bitrate de 64 a **32 kbps mono**, el
mismo régimen de la implementación de referencia que sí reproduce.

### 3.2 Validador estricto

`app/src/main/java/com/dujani/soundsticker/OggOpusValidator.java`

Comprueba firma y versión Ogg, banderas reservadas, CRC de cada página,
`OpusHead` mono, `OpusTags`, granule monotónico, primera página de audio con
granule mayor que 0, paquetes completos, página EOS y que no haya datos
después de EOS. Devuelve un motivo en español.

Se aplica en:

- `OpusEncoder` antes de declarar válido el archivo.
- `MainActivity.prepareMotionAudioZip` por cada sticker; si falla, el par no
  se integra y el estado final es **VALIDACIÓN INCOMPLETA**, nunca éxito.
- `PackSendController` e `ImportTestReceiver`.
- Terminal: `enviar-audio` y `enviar-lote` rechazan el par antes de tocar la
  red y lo reportan como **SIN AUDIO VÁLIDO**.

### 3.3 Registro de etapas

La terminal imprime, por sticker:

```
1. GENERADO
2. AUDIO VÁLIDO (OpusHead/OpusTags, CRC, granule y EOS)
3. INTEGRADO (audioMessage dentro de audioStickerMessage, campo 134)
4. ENVIADO
5. RECIBIDO (acuse real, si llega)
6. REPRODUCIDO (pendiente hasta comprobarlo en el receptor)
```

El informe de la app (`files/audio_pack_test.txt`) escribe por sticker
`GENERADO`, `AUDIO_VALIDO`, `motivo`, `codec`, `sr`, `canales`, `paquetes`,
`paginas`, `eos`, `dur_audio_ms`, `dur_webp_ms`, `recorre`, `animado`,
`INTEGRADO_EXIF` y `estado=LISTO_PARA_ENVIAR` o `SIN_AUDIO_VALIDO`.

## 4. Archivos modificados

- `app/src/main/java/com/dujani/soundsticker/OggOpusWriter.java` (nuevo)
- `app/src/main/java/com/dujani/soundsticker/OggOpusValidator.java` (nuevo)
- `app/src/main/java/com/dujani/soundsticker/OpusEncoder.java`
- `app/src/main/java/com/dujani/soundsticker/MainActivity.java`
- `app/src/main/java/com/dujani/soundsticker/PackSendController.java`
- `app/src/main/java/com/dujani/soundsticker/ImportTestReceiver.java`
- `app/src/main/java/com/dujani/soundsticker/TerminalEnvironment.kt` (runtime 58)
- `tools/terminal/sound-sticker.mjs` (`validateOggOpus`, EXIF/hash y dump)
- `tools/terminal/whatsapp.mjs` (validación individual, etapas y auditoría)
- `tools/terminal/wa-auth.mjs` (temporales atómicos y último Bad MAC)
- `app/src/main/assets/terminal/node.zip` (runtime reempaquetado)
- `app/src/androidTest/java/com/dujani/soundsticker/AudioPairPipelineTest.kt`
- `app/src/androidTest/assets/entrada.*` y `mediamuxer_invalido.ogg`
- `app/build.gradle.kts` (2.65.1 / 140)

**Dependencias:** ninguna nueva ni eliminada. Se conservan Baileys 7.0.0,
Node.js embebido, FFmpeg, MediaCodec y el parche de protobuf del campo 134.

## 5. Pruebas ejecutadas

### 5.1 Instrumentadas (dispositivo real)

`AudioPairPipelineTest` **11/11**, incluido:

- Plan de 1, 3, 5 y 10 stickers y duraciones mixtas.
- Opus 48 kHz mono, relleno de silencio, segmento sin audio y reintento.
- **MP3, WAV, Ogg/Vorbis y Ogg/Opus** de entrada → Ogg/Opus válido, EOS,
  granule y duración 5,000 s ± 100 ms.
- El validador **rechaza** el Ogg real de `MediaMuxer` por granule 0 y EOS.
- Hash EXIF con `/` y lectura del JSON real.

Suite dirigida completa: **59/59** (ocho clases: `AudioPairPipelineTest`,
`SoundStickerSendFlowTest`, `AnimatedQualityTest`, `PackValidatorTest`,
`WebpOptimizerTest`, `PackImporterTest`, `PackTypeDetectorTest`,
`EditingDirectivesTest`). Re-ejecutada al cierre con el **APK final**
SHA-256 `5e4f2ed0…fe0da4` sobre `emulator-5554`: **59/59, 0 omitidas,
0 fallos**.

### 5.2 Generación real desde la app

Prueba `audio_pack_test` con un vídeo de 52 s (audio AAC, tono distinto cada
5 s) y diez segmentos:

```
pack=Movimiento 10 · 10×5 s · audio_video_52s  animated=true stickers=10
pares_validados=10/10
sticker_1..10: GENERADO=true AUDIO_VALIDO=true codec=audio/opus
  sr=48000 canales=1 paquetes=252 paginas=8 eos=true
  dur_audio_ms=5018 dur_webp_ms=5025 recorre=true animado=true
  INTEGRADO_EXIF=true estado=LISTO_PARA_ENVIAR
```

Validación externa con FFprobe: los 10 Ogg dan **5,025 s**, Opus 48 kHz mono,
252 paquetes, 8 páginas, EOS y granule final 241 200. `volumedetect`:
`mean_volume` entre −10,0 y −10,0 dB (ningún sticker mudo).

### 5.3 Envíos reales

Todos con `--modo nativo` (un solo mensaje, campo 134):

| Lote | Destino | Mensajes | Resultado |
|---|---|---|---|
| 1 | WhatsApp Business | `3EB08D11375AB1C171A5F7` | aceptado; el mismo par se reprodujo en el lote de 10 |
| 2 | WhatsApp Business | `3EB0357FFDBC43ED89C33F`, `3EB059522CB5676516DF54` | aceptados; 2/2 reproducidos |
| 5 | WhatsApp Business | `3EB08CE22281F054D592A0`, `3EB0800345EC785C2791E0`, `3EB076147B46231446BED2`, `3EB088121714E734EFC9EA`, `3EB0FD5412ABFFDB77153A` | aceptados; 5/5 reproducidos |
| 10 | WhatsApp Business | `3EB023FEEE478BF3963D2B`, `3EB02ECCB61DA8A25C5F76`, `3EB0592E60C64B5EB797F7`, `3EB0694943892021924DF1`, `3EB00DE15BD1206324D3B3`, `3EB0F93E2203C31ACD8C03`, `3EB05917957C5545EFB9DE`, `3EB03B2545D578A643299D`, `3EB089F0CA4B9A36BAC7DF`, `3EB025F6A7594C71092506` | aceptados; 10/10 reproducidos |
| 4 formatos | WhatsApp Business | `3EB05E0890145B37061941` (MP3), `3EB0B03E868B010313CAD6` (WAV), `3EB0F103E933388CE9EFA0` (Vorbis), `3EB0BD314D07CFF9B4F2CD` (Opus) | aceptados; 4/4 reproducidos |

Reproducción medida con `dumpsys audio` en `com.whatsapp.w4b`:

- Lote de 10: diez `AudioTrack` nuevos, `piid:10215` a `piid:10287`.
- Lotes 2 y 5: siete `AudioTrack` nuevos, `piid:10359` a `piid:10439`.
- Formatos: cuatro `AudioTrack` nuevos, `piid:10495` a `piid:10519`.
- Ejemplo de formato: `event:started`,
  `FormatInfo{channelMask=0x1, sampleRate=48000}`, duración ~5 s.
- En cada pulsación se comprobó que **no** aparecía el texto
  «No se pudo reproducir el sonido del sticker» y el icono cambiaba a
  «Sonido del sticker activado».

También se enviaron lotes de 1, 2, 5 y 10 al chat propio. El servidor los
aceptó, pero en ese chat aparecieron marcadores **«Esperando mensaje»** para
varios mensajes del ráfaga. Es un problema de sesión/entrega del chat propio
con dispositivo vinculado, independiente del contenedor. No es un fallo del
audio: la auditoría de la sesión de terminal reporta **5849 Bad MAC**, **314
descifrados fallidos** y **un archivo de claves vacío** en `whatsapp/`, además
de 579 Bad MAC recientes en `cripto.log`. Los mismos pares se descifraron y
reprodujeron correctamente al enviarlos a la cuenta Business. No se usa ese
chat para afirmar reproducción; queda como incidencia aparte (ver «Pendiente /
no demostrado»).

## 6. Verificación de los dos errores señalados

### 6.1 `AudioProbe` aceptaba el Ogg inválido

Resuelto en todas las rutas reales: `AudioProbe` sigue midiendo códec,
canales, frecuencia y duración, pero **ninguna** decide con él sola. Se exige
además `OggOpusValidator` en:

| Ruta | Comprobación |
|---|---|
| Codificación (`OpusEncoder`) | El archivo se borra y `encode` devuelve `false` si no cumple. |
| Integración del pack (`MainActivity`) | Cada par se marca `SIN_AUDIO_VALIDO` y no se integra. |
| Empaquetado (`PackSendController`) | Si el Ogg no cumple, no se crea el ZIP y se informa el motivo. |
| Importación STK (`ImportTestReceiver`) | No declara audio integrado sin validador. |
| Terminal (`enviar-audio`, `enviar-lote`) | `validateOggOpus` rechaza antes de abrir el socket. |
| Última barrera (`sendSoundSticker`) | Vuelve a validar el búfer antes de subirlo. |

Evidencia fuera de Android con los archivos reales:

```
nuevo 1            OK · 5.025 s · 252 paq · 8 pág · eos=true
nuevo 10           OK · 5.025 s · 252 paq · 8 pág · eos=true
mp3/wav/vorbis/opus OK · 5.000 s · 250 paq · 7 pág · eos=true
MediaMuxer real    RECHAZADO · la primera página de audio tiene granule 0
asset invalido     RECHAZADO · la primera página de audio tiene granule 0
```

Y en el dispositivo, `AudioPairPipelineTest` **11/11**, incluido el test que
exige que el Ogg real de `MediaMuxer` sea rechazado.

### 6.2 «Esperando mensaje» y Bad MAC en el chat propio

Se separaron las dos causas:

- **Archivo de claves vacío.** Era un temporal de escritura atómica
  (`sender-key-…json.tmp-…`, 0 bytes, del 9 de diciembre). Se movió a
  `whatsapp/corruptos/` y la auditoría ahora informa **0 corruptos y 0
  vacíos**. Además, los temporales `.tmp-` ya no se cuentan como credenciales
  vacías.
- **Bad MAC histórico.** `cripto.log` conserva **579** eventos, el último a
  las `2026-12-11T12:23:33Z`, anteriores al arranque del fondo actual. Tras
  limpiar el temporal se verificó con actividad real:
  - Envío nuevo `3EB071C2B50A95DD2C82E8`: **0 Bad MAC nuevos**.
  - Texto entrante real desde WhatsApp Business: `conexion.json` pasó a
    `mensajes=1` con `ultimoDescifrado` actualizado y **0 Bad MAC nuevos**;
    la auditoría pasó a `DESCIFRADO_FUNCIONAL: CORRECTO`, con la evidencia
    «579 con hora, anteriores al arranque; 0 en los últimos 10 min».
- **Marcadores antiguos del chat propio.** Los «Esperando mensaje» ya
  escritos corresponden a mensajes que no se pudieron descifrar antes de
  limpiar el temporal; WhatsApp no los recupera retroactivamente. No se
  declaran resueltos ni se usan como prueba. El descifrado actual sí está
  verificado con mensajes entrantes nuevos.

La auditoría ahora distingue **activo** (últimos 10 minutos o posterior al
arranque) de **histórico**, para no ocultar el pasado ni marcar como error lo
que ya no se reproduce.

## 7. Qué está confirmado y qué queda pendiente

**Confirmado en dispositivo real**

- Defecto concreto y reproducible del Ogg de `MediaMuxer` (granule 0, sin EOS)
  y rechazo por WhatsApp.
- El nuevo contenedor cumple estructura, CRC, granule, EOS y duración.
- Los 10 audios distintos, los 4 formatos de entrada y los lotes 1/2/3/5/10 se
  reproducen en WhatsApp Business, con `AudioTrack` mono de 48 kHz y sin error.
- La validación previa detecta y bloquea el contenedor inválido; un sticker
  sin audio válido se reporta como tal y no se envía como si tuviera sonido.
- El temporal de clave vacío se retiró y la auditoría quedó en **0 vacíos / 0
  corruptos**. Un envío nuevo y un mensaje entrante real no generaron Bad MAC;
  la auditoría pasó a **DESCIFRADO_FUNCIONAL: CORRECTO** con 1 mensaje
  descifrado desde el arranque.

**Pendiente / no demostrado**

- Reproducción en un **segundo dispositivo físico**. La cuenta receptora es
  distinta, pero reside en el mismo teléfono.
- Cuentas receptoras con el despliegue de sound stickers desactivado: el
  mensaje puede aceptarse y no ofrecer reproducción por decisión de Meta.
- El chat propio conserva **«Esperando mensaje» antiguos** de mensajes que no
  se pudieron descifrar antes de limpiar el temporal; WhatsApp no los recupera
  retroactivamente. No se declaran recibidos ni reproducidos, y no se usan
  como prueba. El descifrado **nuevo** sí está verificado.
- Los **579 Bad MAC con hora** (y los heredados de `fondo.log`) siguen en el
  historial. No se reproducen con la sesión actual, pero no se borran ni se
  ocultan: la auditoría los marca como históricos y volverá a ERROR si
  aparecen en los últimos 10 minutos. Reparar la historia exigiría re-vincular
  la sesión; no es necesario para enviar ni para el audio del sticker.

## 8. Identidad de WhatsApp centralizada (ronda 2.65.1)

**Qué se implementó**

- `WhatsAppIdentidad.kt`: almacén DataStore `whatsapp_identidad` con modelo
  `tipo`, `nombre`, `sistema`, `version`, `aplicacion`, `dispositivo`; cinco
  presets (`ubuntu`, `windows`, `macOS`, `android`, `baileys`), validación,
  creación/edición/duplicado/eliminación/selección/predeterminada/restauración
  y vista previa.
- Materialización **atómica** de `files/terminal/whatsapp/perfil.json` para el
  motor Node. `WhatsAppPerfil.kt` sigue siendo la capa de compatibilidad que
  lee el motor; no se cambió el almacén de credenciales de Baileys.
- Terminal → WhatsApp → **Elegir perfil** administra la identidad; el QR la
  aplica antes de `sticker whatsapp iniciar`. El código de 8 caracteres
  conserva `Chrome (Ubuntu)` porque WhatsApp devolvió `400 bad-request` con
  identidades no estándar por ese canal.
- `tools/terminal/whatsapp.mjs`: `perfilActual()`, `navegadorPerfil()`,
  `registrarIdentidadEnviada()` e `identidad.json`; `estado` separa
  **configurada**, **enviada** y **confirmada**.

**Evidencia en dispositivo**

- Se creó una identidad `Android (Android)` de tipo `android`, se aplicó y
  `perfil.json` quedó con:
  `{"nombre":"Android","sistema":"Android","version":"","tipo":"android",
  "plataforma":"android","aplicacion":"Android","dispositivo":"Android"}`.
- `sticker whatsapp estado` mostró:
  `Identidad: Android (Android) · tipo android (se aplica en la PRÓXIMA
  vinculación)` y `Confirmada: solo visible en el teléfono → Dispositivos
  vinculados`, sin presentar la configurada como confirmada.
- **Límite real:** la vinculación nueva (QR o código) y el nombre exacto en
  Dispositivos vinculados requieren escanear con el teléfono; no se hicieron
  en esta ronda y no se afirman como verificados.

## 9. Modo offline/online y actualizaciones (ronda 2.65.1)

**Modo**

- `ModoOperacion.kt` guarda `offline`/`online` en DataStore
  `modo_operacion`. El primer arranque muestra el asistente
  **OFFLINE COMPLETO / ONLINE COMPLETO**; después se cambia desde **MODO** en
  la cabecera.
- Offline no oculta ni sustituye motores: vídeo, recorte, fotogramas, WebP
  animado, Ogg/Opus 32 kbps, validadores, packs, ZIP y galería usan el mismo
  código y la misma calidad. Solo vincular/enviar y buscar actualizaciones se
  marcan como «REQUIERE CONEXIÓN A INTERNET». Cambiar de modo conserva
  sesión, perfiles, packs y ajustes; no hay un segundo motor.
- Evidencia: el archivo `modo_operacion.preferences_pb` se creó al elegir el
  modo y la cabecera mostró `MODO: OFFLINE` sin reconstruir la app.

**Actualizaciones**

- `Actualizaciones.kt` consulta solo Releases públicos de
  `Dujani/STICKER-ANDROID-APK` (sin token), descarta `draft`/`prerelease` y
  versiones no superiores. Antes de instalar exige SHA-256 publicado por
  GitHub, mismo paquete, `versionCode` superior, firma idéntica, arquitectura
  compatible y espacio libre.
- **Release real v2.50.0 comprobado:** el APK
  `StickerWhatsappAndroid-2.50.0-debug.apk` descargado tiene SHA-256
  `60b01173d22d3a7a0735a8b2fe0e33257c607ca1bf994e17b5ed7aa9fb4b3d9b`,
  idéntico al `digest` de la API; el manifiesto declara
  `com.dujani.soundsticker` y `2.50.0`; la firma es
  `CN=Android Debug`, SHA-256
  `c6d575eee6eb56ffe6d8cb3d36ffee38fc86af9bcbbe50e3935c1e80365727da`,
  la misma de la app instalada. El APK incluye `lib/arm64-v8a`.
- No se probó una instalación de actualización real porque no existe un
  release público con versión superior a la instalada (2.65.1). La app no
  convierte ese caso en «al día»: el error de red se muestra con su mensaje.

## 10. Ronda 1/2/3/5/10 y reproducción en el receptor

**Envío**

| Lote | Stickers | Integrados/validados | Entregados/leídos | Fallidos |
|---|---:|---:|---:|---:|
| 1 | 1 | 1 | 1 | 0 |
| 2 | 2 | 2 | 2 | 0 |
| 3 | 3 | 3 | 3 | 0 |
| 5 | 5 | 5 | 5 | 0 |
| 10 | 10 | 10 | 10 | 0 |
| **Total** | **21** | **21** | **21** | **0** |

Cada par se validó antes de enviar: **252 paquetes, 5,03 s, EOS presente**.
El modo fue `nativo`; los 21 IDs de mensaje se registraron, pero no se usan
como prueba de reproducción.

**Receptor**

- WhatsApp Business descargó **10 WebP únicos** en
  `Android/media/com.whatsapp.w4b/.../WhatsApp Business Stickers/` con los
  mismos tamaños que los pares generados (los lotes 1/2/3/5 reutilizan los
  mismos contenidos y WhatsApp los deduplica).
- Al tocar los stickers recibidos, `dumpsys audio` mostró reproductores
  **nuevos** de `com.whatsapp.w4b`, `type=android.media.AudioTrack`,
  `channelMask=0x1`, `sampleRate=48000` y duración de **5,1–5,2 s** (algunos
  cortes de 2,8–3,0 s al encadenar la hoja del sticker). Se registraron 21
  toques en la ronda final; los 8 stickers más recientes se repitieron en dos
  pantallas para comprobar consistencia.
- El lote de **3** es el caso crítico del informe («desde el tercer sticker
  consecutivo»): sus tres stickers están entre los más recientes y los tres
  produjeron audio real.
- La etiqueta «Sonido del sticker desactivado» es un aviso del cliente, no
  prueba de pérdida: al tocar, WhatsApp Business inicia igualmente el
  `AudioTrack` de 48 kHz. No se usa la etiqueta como evidencia de audio.

**Límites que no se ocultan**

- El receptor es otra cuenta en el **mismo teléfono**, no un segundo
  dispositivo físico.
- La atribución por lote se apoya en la hora del chat (9:03–9:06) y en el
  orden de envío; el cliente no expone el índice del lote.
- Meta puede desactivar la reproducción de sound stickers por despliegue
  (`sound_stickers_consumption_enabled`) aunque el archivo sea correcto.

## 11. Actualización real publicada y verificada (2.65.2)

**Publicación**

- Release estable `v2.65.2` en `Dujani/STICKER-ANDROID-APK`, sin `draft` ni
  `prerelease`, con el asset `StickerWhatsappAndroid-2.65.2-debug.apk`
  (84 813 289 bytes). GitHub publica como `digest` el SHA-256
  `f3df33abd69f4b8b23156cb993e9a4ab3e0afefde850ebe6a0f6534511292681`,
  idéntico al APK compilado y firmado con el mismo certificado
  `CN=Android Debug` (`c6d575ee…65727da`).
- `versionCode` 141 y `versionName` `2.65.2`, para que una instalación
  2.65.1/140 pueda recibir una actualización normal.

**Prueba de punta a punta en el dispositivo**

| Etapa | Evidencia medida |
|---|---|
| Antes | `versionName=2.65.1`, `versionCode=140`, `firstInstallTime=2026-11-29 17:19:11` |
| Detección | La app mostró `ACTUALIZACIÓN V2.65.2`, notas del release, tamaño 80,9 MB y el SHA-256 publicado |
| Descarga | `cache/actualizaciones/StickerWhatsappAndroid-2.65.2-debug.apk`, 84 813 289 bytes, SHA-256 `f3df33ab…1292681` |
| Verificación | Pasaron SHA-256, paquete, `versionCode` 141 > 140, firma y arquitectura; de lo contrario no se abre el instalador |
| Instalación | `versionName=2.65.2`, `versionCode=141`, `lastUpdateTime=2026-12-11 21:48:51`, `installerPackageName=com.google.android.packageinstaller`, `firstInstallTime` sin cambios |
| Datos | `modo=online`, `whatsapp_identidad.preferences_pb` y la sesión de WhatsApp siguen presentes |

El instalador usado es el del **sistema** (`com.google.android.packageinstaller`),
no `adb install`; es la ruta que abre la app tras verificar el archivo. No se
desinstaló la aplicación y `firstInstallTime` demuestra que se trató de una
actualización in situ.

**Límite:** la instalación se hizo en el mismo NX789J (Android 16, ARM64) que
ya tenía la 2.65.1; no se usó un segundo dispositivo físico. La app no
incluye tokens: consulta la API pública y exige el SHA-256 que publica GitHub.
