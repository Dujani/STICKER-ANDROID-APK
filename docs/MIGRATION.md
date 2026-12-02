# Auditoría y plan de migración — Laboratorio de Stickers

Fecha: 2026-12-01 · Versión auditada: 2.52.1 → 2.58.0 · Actualizado: 2026-12-02 (2.61.6)
Dispositivo de pruebas: nubia NX789J, Android 16 (API 36), ARM64.

## 1. Estado real del proyecto

| Métrica | Valor |
|---|---|
| Archivos Java | 63 (42 propios + 21 vendorizados de Termux, Apache 2.0) |
| Archivos Kotlin | 24 (≈7 000 líneas) |
| Layouts XML | 0 (toda la UI es programática o Compose) |
| Locales (`res/values-*`) | 12 locales (buscador y temas); resto de pantallas en español |
| Pruebas instrumentadas | 31 clases, 125 pruebas |
| Launcher | `MainActivity` (Views) — referencia visual maestra |

### Arquitectura actual

- **UI principal**: `MainActivity.java` (~9 300 líneas) construye la interfaz con
  Views programáticas (sin XML) y aplica la paleta de `ThemeManager`.
- **Pantallas secundarias en Compose**: Buscador ZIP/.STK, Centro de Archivos,
  Temas y fondos, Duración de origen, Resultado MP4, Dashboard/Información.
- **Design System Compose**: `LabUi.kt` (gradientes, tarjetas numeradas,
  etiquetas monoespaciadas, chips, botones con contorno, diálogos,
  `rememberLabPalette()` que recarga el tema al volver a primer plano).
- **Motor multimedia**: `StickerTranscoder`, `StickerPlan`, `AnimatedWebpEncoder`,
  `OpusEncoder`, `SoundStickerWriter`, `MediaImporter`, `FrameExtractor`,
  `VideoTrimmer`, `NativeVideoPlayer`.
- **Packs**: `StickerPackBuilder`, `PackValidator`, `PackImporter`,
  `StickerPackProvider`, `StickerPackShare`, `PackUploader`, `WhatsAppStickerApi`.
- **Archivos**: `UniversalZip`, `ShareableFiles`, `TrashManager`, `FileNaming`,
  `SharedFileProvider`.
- **Temas**: `ThemeManager` (15 presets, 6 fondos, colores personalizados,
  contornos, estilos de interfaz) + `ThemePresetActivity` (Compose) + diálogos
  de `MainActivity`.
- **Diagnóstico**: `dashboard/*` (Compose + Java), `DebugActivity`, `MediaTrace`.

### Pantallas y estado

| Pantalla | Tecnología | Estado |
|---|---|---|
| Panel principal | Views (Java) | Funcional; se conserva como plantilla visual |
| BUSCAR ARCHIVOS ZIP / .STK | Compose | Funcional, con SAF + acceso a todo el almacenamiento |
| Abrir Centro de Archivos | Compose | Funcional; tarjetas 01–04 con opciones avanzadas |
| Temas y fondos | Compose | Funcional; 15 presets, 6 fondos, aplicación en vivo |
| Duración de origen | Compose | Funcional |
| Resultado MP4 | Compose | Funcional |
| Información / Diagnóstico | Compose + Java | Funcional |
| Diálogos de main (tema, opciones, envío, packs) | Views | Funcionales, con contornos adaptativos |
| Terminal / Node.js / Baileys | Kotlin + Compose + Node.js | **Implementado** (2.59.0–2.61.6); vinculación real pendiente de confirmar con una cuenta |
| Idiomas adicionales | Compose (Buscador y Temas) | 12 locales, RTL y detección del sistema; resto de pantallas pendiente |

## 2. Fase A — Línea base verificada

- Compilación: `./build.sh -c` → APK 2.52.1 instalado.
- `connectedDebugAndroidTest`: 6/6 antes de esta fase
  (Dashboard, Centro de Archivos, Temas, Buscador, ZipSlip, tema en vivo).
- Verificado en dispositivo: aplicación de tema sin cerrar la app (misma
  instancia), exportación real ZIP/STK, papelera, búsqueda e importación.

## 3. Fase B — Módulos migrados

### Internacionalización (2.58.0)

- **Infraestructura**: `LocaleManager` + `AppLanguage` con 12 idiomas, opción
  SISTEMA, detección del idioma de Android y `wrap()` que aplica locale y
  `layoutDirection` al Context de cada Activity (`attachBaseContext` en las 8
  activities).
- **Recursos**: `values` (español) y `values-en/pt/fr/de/it/ru/hi/ar/zh/ja/ko`
  con 62 cadenas del buscador y de Temas, además del array `bg_names`.
- **UI**: tarjeta 04 de idioma en Temas, con recreación inmediata; buscador
  completamente traducido, incluidos mensajes del ViewModel.
- **Pruebas**: `LocaleManagerTest` (6), `LanguageSwitchUiTest` (2) y
  `FinderLocaleUiTest` (1). Se comprueba el texto real, el RTL de árabe y el
  fallback a español para idiomas no admitidos. Suite **65/65**.
- **Pendiente**: extraer las cadenas de `MainActivity`, Centro de Archivos,
  Duración y Resultado MP4; no se declara traducción total.

### `ThemeManager` (Java → Kotlin, 2.57.0)

- **Original**: `ThemeManager.java` (538 líneas).
- **Contrato conservado**: constantes de modo/fondo/estilo/opción/color,
  `KEY_*`, paletas públicas (`load`, `light`, `dark`, `amoled`, `you`,
  `custom`, `preset`), `Palette` y `OptionStyle` con campos públicos,
  `optionStyle`, overrides (`setOptionMode/Color/Outline`,
  `clearOptionOverrides`), esquinas (`cornerScale`), opacidad/blur/estilo
  inferior y `randomize`/`randomPreset`/`resetCustom`.
- **Compatibilidad Java**: constantes `const val` y arrays `@JvmField`;
  los colores grandes usan campos `@JvmField` para seguir siendo estáticos.
- **Pruebas nuevas**: `ThemeManagerTest` (10), con instantánea y restauración
  de `shared_prefs/theme.xml`. Suite completa **56/56**.

### `MediaItem`, `CropSettings`, `MediaTrace` (Java → Kotlin, 2.56.0)

- **Originales**: `MediaItem.java` (32 líneas), `CropSettings.java` (67),
  `MediaTrace.java` (46).
- **Contrato conservado**: constructores de `MediaItem`, campos públicos
  (`@JvmField`), `CropSettings.center()/copy()/isDefault()/clampFor()/
  sourceRect()` y `MediaTrace.log()/path()/newOperation()` con `@JvmStatic`.
- **Pruebas nuevas**: `CropSettingsTest` (7), `MediaItemTest` (2),
  `MediaTraceTest` (3). Suite completa **46/46**.

### Compartición con WhatsApp y calidad de movimiento (2.55.0)

- **Reproducido en dispositivo**: al enviar 3 WebP de un pack, WhatsApp
  muestra «No se puede compartir más de 1 archivo». La misma limitación aplica
  a WebP + OGG.
- **Corrección**: los packs se envían como un único `.wastickers` mediante
  `ACTION_SEND` (URI de FileProvider, `ClipData` y permiso de lectura). La
  selección parcial usa `StickerPackShare.writeSubset` con su propio manifest.
- **Audio**: botones separados para WebP y OGG; nunca se lanzan dos archivos a
  WhatsApp.
- **Vídeo**: `videoMimeFor` valida la pista de vídeo y la firma `ftyp` antes de
  anunciar `video/mp4`; un archivo renombrado ya no se comparte con MIME falso.
- **Calidad**: `AnimatedWebpEncoder` pasa a 15 fps y usa una escalera de
  bitrate calculada con el presupuesto real (500 KB × 95 % / duración), en vez
  de 400 kbps fijos. Medido en dispositivo: 512×512, 15 fps, 150 fotogramas y
  367–382 KB para 5/10 s.
- **Pruebas**: `ShareContractTest` (4) verifica el ZIP único, la selección,
  el ClipData/URI y el MIME de vídeo; `AnimatedQualityTest` (5) fija 512×512,
  15 fps y el aprovechamiento del presupuesto.

### `PackValidator`, `PackTypeDetector`, `FileNaming` (Java → Kotlin, 2.54.0)

- **Originales**: `PackValidator.java` (170 líneas), `PackTypeDetector.java`
  (26), `FileNaming.java` (118).
- **Nuevos objetos Kotlin** en el mismo paquete, con `@JvmStatic` en las
  funciones y `@JvmField` en `PackValidator.Result` y
  `FileNaming.Reservation.file`/`category`; los llamadores Java
  (`MainActivity`, `PackSendController`, `UniversalZip`, `StickerPackBuilder`,
  `MediaImporter`, `ImportTestReceiver`, `WhatsAppIntegrationManager`)
  compilan sin cambios.
- **Comportamiento conservado**: reglas 3–30, 512×512, 100/500 KB, 10 s,
  portada 96×96 ≤50 KB, rechazo de mezcla estático/animado, lectura de chunks
  RIFF/VP8X/ANIM/ANMF; contadores independientes por categoría con formato
  `STK_PK-AAAA-MM-DD-WA0001.ext` y rollback del número.
- **Pruebas nuevas** (archivos reales, 15 en total):
  - `PackValidatorTest` (7): pack válido con WebP 512 reales; tamaño 256
    rechazado con medida; menos de 3; portada 128; sticker ausente; mezcla
    estático+animado usando un WebP 512 real con chunk `ANIM`; parser de
    animación/duración y archivos que no son WebP.
  - `FileNamingTest` (5): numeración consecutiva, rollback, contadores
    independientes, no sobrescribir un nombre existente, fecha ISO.
  - `PackTypeDetectorTest` (3): pack nulo, etiquetas por tipo real, pack vacío.
- **Resultado**: 15/15 nuevas y **25/25** en la suite completa del dispositivo.

### `PackImporter` (Java → Kotlin, 2.53.0)

- **Original**: `PackImporter.java` (262 líneas).
- **Nuevo**: `PackImporter.kt` (objeto Kotlin, mismo paquete).
- **Contrato conservado**: `importFromUrl(Context, String)`,
  `importZip(Context, File, String)` expuestos con `@JvmStatic` y
  `@Throws(Exception::class)`; los llamadores Java (`UniversalZip`,
  `ImportTestReceiver`) compilan sin cambios.
- **Comportamiento conservado**: límite de 20 MB, dos intentos con espera,
  validación de `manifest.json`, límites 3–30 stickers, 512×512, 100/500 KB,
  portada 96×96 ≤50 KB, detección de packs mixtos, saneado de nombres
  (`baseName`/`sanitize`), extracción acotada a 1 MB por entrada.
- **Pruebas nuevas** (`PackImporterTest`, archivos reales):
  - ZIP real con manifest + portada PNG 96×96 + 3 WebP 512×512 → pack válido,
    nombre, publisher, emojis y archivos en disco.
  - Rutas `../../` en `image_file` → se neutralizan; nada se escribe fuera de
    la carpeta del pack.
  - ZIP sin `manifest.json` → `IOException` con mensaje claro.
  - ZIP con 2 stickers → error de límite 3–30.
- **Resultado**: 4/4 pruebas aprobadas.

## 4. Módulos Java pendientes (orden propuesto)

1. **Bajo riesgo, base**: `FileNaming`, `PackTypeDetector`, `PackValidator`,
   `MediaItem`, `CropSettings`, `MediaTrace` y `ThemeManager` ya están en
   Kotlin. Continuar con `UniversalZip`/`TrashManager`.
2. **Archivos**: `TrashManager`, `UniversalZip`, `SharedFileProvider`.
3. **Packs**: `StickerPackBuilder`, `PackSendController`, `PackUploader`,
   `StickerPackShare` (crítico para los 4 errores de compartición).
4. **Multimedia**: `StickerTranscoder`, `AnimatedWebpEncoder`, `OpusEncoder`,
   `FrameExtractor`, `VideoTrimmer`, `SoundStickerWriter`, `NativeVideoPlayer`.
5. **UI**: `MainActivity` al final, cuando todas las pantallas y diálogos estén
   en Compose y el motor esté validado.

Cada módulo debe: compilar, pasar sus pruebas, compararse con el original y
documentarse aquí antes de retirar el archivo Java.

## 5. Diferencias y limitaciones honestas

- **No** se ha completado la migración total a Kotlin/Compose: quedan 42
  archivos Java propios, incluida la pantalla principal.
- **Terminal integrada: sí existe desde 2.59.0** (PTY real con bibliotecas de
  Termux, CLI en español y Node.js 24.22.3 ejecutándose). **Desde 2.60.0**
  también se empaquetan FFmpeg/FFprobe 9.1 LGPL y Baileys 7.0.0, de modo que
  `analizar`, `convertir`, `crear`, `validar` y `whatsapp` funcionan con
  dependencias reales. Ver `docs/TERMINAL_PLAN.md`.
- **Audio sticker nativo desde 2.61.0**: la API pública de WhatsApp no lo
  permite, pero con una sesión secundaria vinculada por Baileys la terminal
  interna envía el par WebP + OGG dentro del campo 134
  (`sticker whatsapp enviar-audio`, `sticker whatsapp enviar-lote`). Sin sesión
  vinculada se informa el código 3 y no se simula el envío. La recepción y
  reproducción en otro dispositivo sigue pendiente de verificación real; no se
  declara compatible por adelantado. `AudioStickerProviderAdapter` sigue sin
  simular nada.
- **Traducción parcial**: el buscador ZIP/.STK y Temas ya usan 12 locales con
  RTL y detección del sistema. `MainActivity`, Centro de Archivos, Duración y
  Resultado MP4 todavía tienen textos en español; se extraerán por módulos.
- La causa de los fallos de compartición de packs (WhatsApp solo acepta un
  archivo) está reproducida y corregida. Queda pendiente verificar la
  recepción real en un segundo dispositivo/cuenta: no se inventan resultados.
  El vídeo con audio comparte el MP4; la validez de códecs se comprueba antes
  de enviarlo, pero la aceptación final depende de WhatsApp.

## 6. Próximos hitos medibles

1. Migrar `UniversalZip`/`TrashManager` y consolidar el Centro de Archivos.
2. Extraer las cadenas de `MainActivity` y del resto de pantallas a
   `strings.xml`, ampliando los 12 locales ya creados.
3. Verificar en un segundo dispositivo la recepción del `.wastickers` y del
   MP4 con audio.
4. ~~Empaquetar FFprobe/FFmpeg (decisión LGPL vs GPLv3) y activar análisis,
   conversión y tareas reales de la CLI.~~ Hecho en 2.60.0 con FFmpeg 9.1
   LGPL-2.1+.
5. ~~Integrar Baileys sobre `libnode.so` con QR.~~ Hecho en 2.60.0 con
   Baileys 7.0.0. Queda el criterio estricto de audio nativo (recepción y
   reproducción en otro dispositivo), que no se puede verificar con una sola
   cuenta.
