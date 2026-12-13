# Auditoría final · SoundStickerStudio

**Versión auditada:** 2.65.3 · `versionCode` 142
**Fecha:** 13-12-2026
**Dispositivo:** NX789J · Android 16 / API 36 · ARM64 · `emulator-5554`
**Cuenta emisora/receptora:** WhatsApp normal y WhatsApp Business
`com.whatsapp.w4b`, ambas en el mismo teléfono.
**Commit base:** `74bebe9` (2.65.3). Los cambios de esta auditoría se
commitean después de este documento.
**APK de la auditoría:** `app/build/outputs/apk/debug/app-debug.apk`
· 96 805 643 bytes
· SHA-256 `857b612208815946234bd016f289c5416aeb394998b57a67f555cc2a9c0aa111`

Esta auditoría no da por bueno un pedido porque el código exista, compile, se
haya creado un archivo, un servidor acepte un mensaje o exista un `messageId`.
Cada estado se apoya en una prueba ejecutada o en una medición del dispositivo.
Lo que no se pudo comprobar queda como **NO VERIFICADO**, **BLOQUEADO** o
**PARCIAL**, nunca como éxito.

---

## 1. Método

1. Inventario de los pedidos anteriores a partir del historial del README y de
   `docs/AUDITORIA-SOUND-STICKER-2.65.1.md` /
   `docs/AUDITORIA-SOUND-STICKER-2.65.3.md`.
2. Lectura del código real que implementa cada función.
3. Pruebas instrumentadas nuevas o reejecutadas sobre `emulator-5554`.
4. Pruebas de envío reales contra la sesión Baileys vinculada, con cuenta
   receptora distinta en el mismo dispositivo.
5. Inspección del APK, del DataStore, del EXIF de los WebP y de los JSON de
   resultado que escribe el motor.

Estados usados: **COMPLETADA Y VERIFICADA**, **IMPLEMENTADA PERO NO
VERIFICADA**, **PARCIAL**, **PENDIENTE**, **CON ERRORES**, **BLOQUEADA**.
El único pedido **CANCELADO POR EL USUARIO** se marca aparte y no cuenta como
pendiente.

---

## 2. Estado de la entrega

| Elemento | Estado real |
|---|---|
| Código 2.65.3 | Compila (`assembleDebug` y `compileDebugKotlin` sin errores). |
| APK | Construido con los cambios de esta auditoría; firma debug de siempre. |
| Instalado en el dispositivo | `versionName=2.65.3`, `versionCode=142`, `lastUpdateTime=2026-12-12 20:10:10`. |
| Sesión de WhatsApp | **VINCULADA**; identidad configurada `Android (Android)`; conexión `CONECTADO`. |
| Runtime de terminal | Node embebido v61 y Baileys 7.0.0 operativos; `whatsapp estado` respondió. |
| Release v2.65.3 en GitHub | **PUBLICADO** y verificado: `v2.65.3`, `StickerWhatsappAndroid-2.65.3-debug.apk`, 96 805 643 bytes, digest `sha256:857b6122…0aa111`. |
| Datos del usuario | Conservados: DataStore, perfiles, packs, sesión y archivos de trabajo. |

---

## 3. Inventario de pedidos

| # | Pedido | Estado |
|---:|---|---|
| 1 | MIUIX real en Temas → Estilo de interfaz | COMPLETADA Y VERIFICADA |
| 2 | Persistencia MIUIX y recreación de la pantalla | COMPLETADA Y VERIFICADA |
| 3 | Aplicar tema/estilo sin reiniciar la navegación | COMPLETADA Y VERIFICADA |
| 4 | Selector único de contactos y grupos | COMPLETADA Y VERIFICADA |
| 5 | Backend `whatsapp enviar-seleccion` multi-destino | COMPLETADA Y VERIFICADA |
| 6 | Resumen individual por destinatario en la app | COMPLETADA Y VERIFICADA |
| 7 | Nombre propio por sticker (EXIF) | COMPLETADA Y VERIFICADA |
| 8 | Nombre visible en la hoja de stickers del receptor | IMPLEMENTADA PERO NO VERIFICADA |
| 9 | Lote de estrés 10 s × 30 | COMPLETADA Y VERIFICADA |
| 10 | Lote de estrés 30 s × 30 | COMPLETADA Y VERIFICADA |
| 11 | Fuente animada real de 900 s | COMPLETADA Y VERIFICADA |
| 12 | Ogg/Opus reproducible por WhatsApp | COMPLETADA Y VERIFICADA |
| 13 | Validación estricta antes de enviar | COMPLETADA Y VERIFICADA |
| 14 | Reproducción real en el receptor | COMPLETADA Y VERIFICADA |
| 15 | Identidad de WhatsApp centralizada | COMPLETADA Y VERIFICADA |
| 16 | Confirmación de identidad en Dispositivos vinculados | BLOQUEADA |
| 17 | Modo offline / online completo | COMPLETADA Y VERIFICADA |
| 18 | Actualizador desde GitHub Releases | COMPLETADA Y VERIFICADA |
| 19 | Actualización real 2.65.1 → 2.65.2 | COMPLETADA Y VERIFICADA |
| 20 | Rondas reales 1/2/3/5/10 | COMPLETADA Y VERIFICADA |
| 21 | «Esperando mensaje» y Bad MAC del chat propio | PARCIAL |
| 22 | Contorno global 0–10 de 2.65.0 | COMPLETADA Y VERIFICADA |
| 23 | «Reenviar último sticker» junto al MP4 | COMPLETADA Y VERIFICADA |
| 24 | Retirar «Vídeo MP4 con audio» | COMPLETADA Y VERIFICADA |
| 25 | Un solo icono animado (EqualizerView neón) | COMPLETADA Y VERIFICADA |
| 26 | Motor por lotes de fotogramas | COMPLETADA Y VERIFICADA |
| 27 | Runtime de terminal actualizado | COMPLETADA Y VERIFICADA |
| 28 | Suite completa de 311 pruebas sin bloqueo | BLOQUEADA |
| 29 | Vinculación real por QR/código con teléfono | BLOQUEADA |
| 30 | Publicar release v2.65.3 | COMPLETADA Y VERIFICADA |
| 31 | Restauración de contornos neón | CANCELADA POR EL USUARIO |
| 32 | Documentación y auditoría final | COMPLETADA Y VERIFICADA |
| 33 | Compatibilidad Android 16 ARM64 | COMPLETADA Y VERIFICADA |
| 34 | Conservar identidad visual, temas y motores | COMPLETADA Y VERIFICADA |

---

## 4. Detalle por funcionalidad

| Funcionalidad | Estado anterior | Acción realizada | Prueba | Estado final |
|---|---|---|---|---|
| Pantalla MIUIX real | Tarjeta decorativa | `MiuixStyleActivity` con `MiuixTheme`, `Scaffold`, `SmallTopAppBar`, `Card`, `Button`, `Switch`, `Slider`, `BasicComponent` e iconos Miuix | Volcado de accesibilidad con esos controles y `MiuixStoreTest` 3/3 | COMPLETADA Y VERIFICADA |
| Persistencia MIUIX | Solo memoria | DataStore `miuix_settings` + materialización en `ThemeManager`; desactivar restaura el estilo previo | `MiuixStoreTest`: guardar, releer, materializar, recrear actividad y desactivar | COMPLETADA Y VERIFICADA |
| Navegación al aplicar tema | `applyThemeLive()` reconstruía la portada | `refreshDialogContent()` reutiliza la ventana; `Atrás` sube un nivel | `MainActivityThemeTest` y `LabCleanupUiTest` dentro de 67/67 | COMPLETADA Y VERIFICADA |
| Selector único | Diálogo de un solo chat | Selector con búsqueda, casillas, contactos+grupos, contador y resumen | `RecipientPickerUiTest` 1/1 (sin enviar mensajes) | COMPLETADA Y VERIFICADA |
| Backend multi-destino | Un destinatario por ejecución | `enviar-seleccion` deduplica JIDs, reutiliza buffers, respeta ritmo y escribe resultado por destinatario | Envío real a 1 contacto + 1 grupo: 2/2 correctos, 4/4 mensajes, 0 fallos | COMPLETADA Y VERIFICADA |
| Resumen en la app | Solo un mensaje/`messageId` global | `SoundStickerSendFlow` lee `destinos[]` y la terminal muestra cada destinatario, mensaje, estado y nombre | `SoundStickerSendFlowTest` 15/15; `EnvioResumenUiTest` 1/1 | COMPLETADA Y VERIFICADA |
| Nombre por sticker | Un nombre para todo el pack | `--nombres-archivo`, `withDisplayName` y editor `Laboratorio de stickers`; el nombre interno del archivo no cambia | `AudioPairPipelineTest` verifica EXIF y editor; envío real de 10 stickers de 30 s con 10 nombres distintos | COMPLETADA Y VERIFICADA |
| Nombre en el receptor | No comprobado | Se aplica al búfer antes de enviar | `dumpsys` no expone el nombre en la hoja de stickers; no se tocó la hoja del receptor | IMPLEMENTADA PERO NO VERIFICADA |
| Lote 10 s × 30 | Lotes contaminados/antiguos | Regenerado desde fuente animada; 30 WebP + 30 Ogg únicos | 30/30 animados, 9,999 s, 30 audios distintos | COMPLETADA Y VERIFICADA |
| Lote 30 s × 30 | Experimental | Regenerado desde la misma fuente | 30/30 animados, 29,999 s, 442–450 fotogramas, 30 audios distintos | COMPLETADA Y VERIFICADA |
| Fuente 900 s | No existía | `prueba_movil_900s.mp4` 512×512, 15 fps, 900 s | Animación y audio medidos en ambos lotes | COMPLETADA Y VERIFICADA |
| Ogg/Opus | `MediaMuxer` producía granule 0 y sin EOS | `OggOpusWriter` RFC 3533/7845, 50 paquetes/página, EOS y CRC | Ogg real de `MediaMuxer` rechazado; Ogg nuevo reproducido en WhatsApp Business | COMPLETADA Y VERIFICADA |
| Validación previa | `AudioProbe` aceptaba el Ogg inválido | `OggOpusValidator` en codificación, integración, packs, terminal y último envío | `AudioPairPipelineTest` 12/12, incluido el rechazo del Ogg inválido | COMPLETADA Y VERIFICADA |
| Reproducción en receptor | Diálogo «No se pudo reproducir» | Contenedor conforme y validado | `AudioTrack` nuevo de `com.whatsapp.w4b`, mono 48 kHz, `piid:28391`; rondas 21/21 y 16/16 | COMPLETADA Y VERIFICADA |
| Identidad WhatsApp | Perfil disperso | DataStore `whatsapp_identidad`, presets, `perfil.json` atómico y estados configurada/enviada/confirmada | `whatsapp estado` muestra identidad y sesión vinculada | COMPLETADA Y VERIFICADA |
| Confirmación en el teléfono | Depende del teléfono | No automatizable | Requiere escanear QR/código y mirar Dispositivos vinculados | BLOQUEADA |
| Offline/online | No existía selector | DataStore `modo_operacion`; mismos motores en ambos modos | Archivo DataStore creado y cabecera `MODO: OFFLINE` sin reconstruir | COMPLETADA Y VERIFICADA |
| Actualizador | No existía | Consulta Releases públicos, exige SHA-256, firma, paquete, `versionCode` y arquitectura | Release v2.50.0 contrastado; instalación real 2.65.1 → 2.65.2 | COMPLETADA Y VERIFICADA |
| Actualización real 2.65.2 | Solo código | Release publicado con APK ARM64 | `lastUpdateTime`, `installerPackageName` y `firstInstallTime` sin cambios; datos conservados | COMPLETADA Y VERIFICADA |
| Rondas 1/2/3/5/10 | Fallo de audio | Ogg conforme + validación + envío nativo | 21/21 integrados y 21/21 reproducidos en Business | COMPLETADA Y VERIFICADA |
| Chat propio / Bad MAC | 579 eventos históricos y clave temporal vacía | Temporal retirado; auditoría separa activo de histórico | Envío y mensaje entrante nuevos con 0 Bad MAC; «Esperando mensaje» antiguos no se recuperan | PARCIAL |
| Contorno 0–10 | Sin control de grosor | Control 0–10 persistido; 0 oculta el trazo | `AppearanceTest` 0/1/7/10 y persistencia | COMPLETADA Y VERIFICADA |
| Reenviar último sticker | Lejos del MP4 | Movido justo debajo de «CREAR VÍDEO MP4 512x512» | `LabCleanupUiTest` abre su menú real | COMPLETADA Y VERIFICADA |
| Descripción MP4 | «Vídeo MP4 con audio» visible | Retirada solo esa descripción | Búsqueda en código: no queda el texto en la interfaz | COMPLETADA Y VERIFICADA |
| Icono animado | Variantes paralelas | `EqualizerView` neón compartido por cabecera e Información | `ThemePresetUiTest` y `NeonHeaderIconTest` (ronda 2.65.0) | COMPLETADA Y VERIFICADA |
| Motor por lotes | Un `MediaMetadataRetriever` por fotograma | Un solo abridor, portada reutilizada y compresión en memoria | 596 ms → 527 ms medidos en vídeo real de 6 s | COMPLETADA Y VERIFICADA |
| Runtime terminal | Node/Baileys antiguos | `node.zip` regenerado; `TerminalEnvironment.VERSION = 61` | `whatsapp estado` respondió con la sesión vinculada | COMPLETADA Y VERIFICADA |
| Suite 311 | Se colgaba en 127/311 | Se usan filtros por clase para evitar `LoginActivity` de Facebook | 67/67 + 1/1 dirigidas; la suite completa sigue sin ejecutarse de una vez | BLOQUEADA |
| Vinculación QR/código | No se hizo en esta ronda | No automatizable sin teléfono | Requiere escanear con el teléfono | BLOQUEADA |
| Release 2.65.3 | Sin publicar | Release estable `v2.65.3` con el APK adjunto | GitHub devuelve el asset y su digest `sha256:857b6122…0aa111`, idéntico al APK local | COMPLETADA Y VERIFICADA |
| Contornos neón | Diagnóstico: `grosor_contorno=0` y `ancho()` devuelve 0 | **No se modificó** por cancelación del pedido | Diagnóstico documentado; código intacto | CANCELADA POR EL USUARIO |
| Documentación | Parcial | Este documento + actualización de docs | Lectura y contraste con pruebas | COMPLETADA Y VERIFICADA |
| Android 16 ARM64 | — | Sin dependencias nuevas incompatibles | APK instalado y 68 pruebas ejecutadas en API 36 ARM64 | COMPLETADA Y VERIFICADA |
| Identidad visual y motores | — | No se eliminaron funciones ni se simuló persistencia | Pruebas de temas, audios, packs, terminal y envío | COMPLETADA Y VERIFICADA |

---

## 5. Correcciones y cambios de esta auditoría

### 5.1 Resultado por destinatario en la app

Antes, la terminal reducía una selección múltiple a un único `messageId`.
Ahora `SoundStickerSendFlow` modela:

- `MensajeEnvio`: archivo, nombre, `messageId`, `stickerMessageId`,
  `audioMessageId`, estado, error y audio integrado.
- `DestinoEnvio`: JID, nombre, tipo, `ok`, enviados, fallidos y mensajes.
- `Envio`: añade `destinos[]`, `correctos`, `conFallos` y `totalDestinos`.

La pantalla de resultado muestra «Envío confirmado / parcial», el conteo y
cada destinatario con sus mensajes. Un fallo parcial ya no se presenta como
éxito total ni como fallo global.

Archivos: `SoundStickerSendFlow.kt`, `TerminalActivity.kt`.

### 5.2 Lectura verificable del nombre y editor

`SoundStickerWriter` añade `nombreDeclarado(File)` y `autorDeclarado(File)`,
que leen el EXIF real del WebP. Así se comprueba el nombre visible sin
confundirlo con el nombre interno del archivo.

Archivo: `SoundStickerWriter.java`.

### 5.3 Pruebas nuevas o corregidas

- `SoundStickerSendFlowTest`: +2 pruebas de selección completa y parcial.
- `AudioPairPipelineTest`: +1 prueba de nombre/editor EXIF.
- `RecipientPickerUiTest`: la búsqueda espera el frame final de Compose en vez
  de leer una instantánea intermedia; ya no es intermitente.
- `EnvioResumenUiTest`: nueva prueba de la pantalla real de resultado.
- `MiuixStoreTest`: 3/3 con persistencia, materialización y recreación.

La prueba del selector no pulsa «ENVIAR A SELECCIONADOS»: refleja el método
privado `showDestinosWhatsApp(...)` con paquete/sonido/medio nulos, por lo que
no envía ningún mensaje real.

### 5.4 Infraestructura de prueba

- La ruta de librerías nativas cambia cada vez que se reinstala el APK. Se
  recalcula con `pm path com.dujani.soundsticker` antes de invocar Node.
- `env` interpreta como asignación cualquier ruta que contenga `=`, y la ruta
  del APK contiene `==`. La invocación correcta es ejecutar `libnode.so`
  directamente desde `sh`, no a través de `env`.

---

## 6. Pruebas ejecutadas

### 6.1 Suite dirigida (9 clases)

```
67/67 pruebas · 0 omitidas · 0 fallos
```

Clases: `LabCleanupUiTest`, `AudioPairPipelineTest`,
`MainActivityThemeTest`, `SoundStickerSendFlowTest`, `AppearanceTest`,
`ThemePresetUiTest`, `ThemeManagerTest`, `MiuixStoreTest`,
`RecipientPickerUiTest`.

Comando:

```sh
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.dujani.soundsticker.LabCleanupUiTest,... 
```

### 6.2 Prueba aislada de la pantalla de resultado

```
EnvioResumenUiTest · 1/1 · 0 fallos
```

Se ejecuta sola porque abre una sesión real de terminal y compite por la
ventana activa con las pruebas de UI. En la ejecución conjunta el sistema
devolvió la pantalla de WhatsApp como ventana activa; aislada, la prueba
encuentra el resumen y valida que no se declara éxito sin datos.

### 6.3 Desglose

| Bloque | Pruebas | Resultado |
|---|---:|---|
| `AudioPairPipelineTest` + `SoundStickerSendFlowTest` | 27 | 27/27 |
| `SoundStickerSendFlowTest` solo (tras cambios) | 15 | 15/15 |
| `MiuixStoreTest` + `RecipientPickerUiTest` | 4 | 4/4 |
| Suite dirigida de 9 clases | 67 | 67/67 |
| `EnvioResumenUiTest` aislada | 1 | 1/1 |

---

## 7. Evidencia de envío real y nombres

Envío real a `5212821325108@s.whatsapp.net` (chat propio de prueba) con
10 pares de 30 s y 10 nombres distintos:

```
SELECCIÓN MÚLTIPLE · 1 destinatario · 10 stickers · modo SEPARADO
[1/10] sticker_01 → STICKER 3EB0C9400651A728A4DDA9 + AUDIO 3EB0B4598A21BDD1771793 · aceptado_por_servidor
...
[10/10] sticker_10 → STICKER 3EB01EED45C9997A0D5637 + AUDIO 3EB0C62162BD84FC4C09D3 · aceptado_por_servidor
RESULTADO YO (prueba 30s): 10 enviado(s), 0 fallido(s)
DESTINATARIOS: 1 · correctos: 1 · con fallos: 0
```

El JSON real contiene `nombre` por mensaje (`Prueba 30 s 01` … `Prueba 30 s
10`), `stickerMessageId`, `audioMessageId` y estado independiente.

Los WebP de origen del lote **no** llevan EXIF, y eso es intencional: el
nombre se inyecta en el búfer justo antes de enviar. Comprobado con el mismo
`withDisplayName` sobre los tres primeros/últimos archivos reales:

```
01 bytes 247342 -> 247466 "sticker-pack-name":"Prueba 30 s 01","sticker-pack-publisher":"Laboratorio de stickers"
05 bytes 250488 -> 250612 "sticker-pack-name":"Prueba 30 s 05","sticker-pack-publisher":"Laboratorio de stickers"
10 bytes 248058 -> 248182 "sticker-pack-name":"Prueba 30 s 10","sticker-pack-publisher":"Laboratorio de stickers"
```

Conclusión: el validador que marca «sin EXIF» en los pares generados por la
CLI describe el archivo en reposo, no el mensaje enviado. El nombre y el
editor sí se aplican antes de enviar.

---

## 8. Lotes de estrés

| Lote | Pares | Animación | Audio | Resultado |
|---|---:|---|---|---|
| 10 s × 30 | 30 WebP + 30 Ogg | 150 fotogramas, 9,999 s | 30 Ogg/Opus 48 kHz mono únicos | Válido |
| 30 s × 30 | 30 WebP + 30 Ogg | 442–450 fotogramas, 29,999 s | 30 Ogg/Opus 48 kHz mono únicos | Válido |

- WebP con chunks `ANIM`/`ANMF`, no imágenes estáticas.
- Sin contaminación: los hashes de audio son distintos dentro de cada lote.
- Los pares no llevan EXIF hasta el envío; ver sección 7.
- Límite del cliente: WhatsApp garantiza animación fiable hasta ~10 s. Los
  stickers de 20/30 s son **experimentales** y dependen del cliente.

---

## 9. Pedido cancelado: contornos neón

El pedido de restauración de contornos neón fue **cancelado por el usuario**.
No se modificó el código de contornos ni se rediseñó la interfaz por ese
motivo.

Diagnóstico ya realizado, conservado solo como información:

- DataStore del dispositivo: `grosor_contorno=0`, `intensidad_contorno=70`,
  `tema_estilo_ui=2` (MIUIX).
- `OutlineIntensity.ancho()` devuelve `0f` cuando el grosor es 0.
- Desde 2.65.0, grosor 0 significa «no dibujar ninguna línea», por diseño.
- Por tanto, los contornos están ocultos por configuración, no por un fallo
  de dibujo. **No se cambió nada** porque el pedido está cancelado.

---

## 10. Pendientes, bloqueos y límites externos

### Pendiente

1. **Confirmar el nombre visible en el receptor**: requiere abrir la hoja de
   stickers de WhatsApp Business y leer el nombre. `dumpsys` no lo expone y no
   se automatizó.

### Bloqueado

1. **Vinculación real por QR/código**: necesita el teléfono y escanear; no se
   puede hacer desde el emulador.
2. **Suite completa de 311 pruebas**: se cuelga cuando una prueba lleva a
   `LoginActivity` de Facebook al primer plano. Se sustituyó por filtros por
   clase; no se afirma que las 311 pasen juntas.
3. **Confirmación de identidad en Dispositivos vinculados**: solo visible en
   el teléfono.

### Límites que no son fallos de la app

- WhatsApp no confirma reproducción; la app distingue generado, audio válido,
  integrado, enviado, recibido y reproducido, y no infiere «reproducido» de un
  `messageId`.
- El receptor es otra cuenta en el mismo teléfono, no un segundo dispositivo
  físico.
- Meta puede desactivar la reproducción de sound stickers por despliegue.
- Los stickers de 20/30 s siguen siendo experimentales.
- El chat propio conserva «Esperando mensaje» antiguos y Bad MAC históricos;
  el descifrado nuevo sí está verificado y los históricos no se ocultan.

---

## 11. Archivos de esta auditoría

Modificados:

- `app/src/main/java/com/dujani/soundsticker/SoundStickerSendFlow.kt`
- `app/src/main/java/com/dujani/soundsticker/TerminalActivity.kt`
- `app/src/main/java/com/dujani/soundsticker/SoundStickerWriter.java`
- `app/src/androidTest/java/com/dujani/soundsticker/AudioPairPipelineTest.kt`
- `app/src/androidTest/java/com/dujani/soundsticker/SoundStickerSendFlowTest.kt`
- `README.md` (referencia a esta auditoría)
- `docs/AUDITORIA-SOUND-STICKER-2.65.3.md` (evidencia nueva)

Nuevos:

- `app/src/androidTest/java/com/dujani/soundsticker/MiuixStoreTest.kt`
- `app/src/androidTest/java/com/dujani/soundsticker/RecipientPickerUiTest.kt`
- `app/src/androidTest/java/com/dujani/soundsticker/EnvioResumenUiTest.kt`
- `AUDITORIA_FINAL_SOUNDSTICKERSTUDIO.md` (este documento)

Release publicado:

- `https://github.com/Dujani/STICKER-ANDROID-APK/releases/tag/v2.65.3`
- Asset `StickerWhatsappAndroid-2.65.3-debug.apk`
- `digest` de GitHub: `sha256:857b612208815946234bd016f289c5416aeb394998b57a67f555cc2a9c0aa111`

No se eliminaron funciones, motores ni almacenes. No se introdujo persistencia
simulada ni resultados inventados.

---

## 12. Conclusión

La entrega 2.65.3 queda **funcional y verificada en lo que se puede probar en
este dispositivo**: MIUIX real y persistente, navegación sin reinicio, selector
múltiple, envío real a varios destinatarios, nombres por sticker, resumen
individual, lotes de 10/30 s, Ogg/Opus reproducible y compatibilidad Android 16
ARM64.

El release **v2.65.3** quedó publicado y verificado contra el digest de GitHub.
No se declara verificada la visibilidad del nombre en el receptor; ese punto,
junto con la vinculación por QR y la suite completa de 311, queda
explícitamente como pendiente o bloqueado.
