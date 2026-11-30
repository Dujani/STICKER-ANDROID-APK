# Auditoría y plan de migración — Laboratorio de Stickers

Fecha: 2026-11-30 · Versión auditada: 2.52.1 → 2.53.0
Dispositivo de pruebas: nubia NX789J, Android 16 (API 36), ARM64.

## 1. Estado real del proyecto

| Métrica | Valor |
|---|---|
| Archivos Java | 46 (≈20 100 líneas) |
| Archivos Kotlin | 17 (≈5 200 líneas) |
| Layouts XML | 0 (toda la UI es programática o Compose) |
| Locales (`res/values-*`) | Solo `values` (textos en español dentro del código) |
| Pruebas instrumentadas | 10 clases, 25 pruebas |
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
| Terminal / Node.js / Baileys | — | **No implementado** |
| Idiomas adicionales | — | **No implementado** |

## 2. Fase A — Línea base verificada

- Compilación: `./build.sh -c` → APK 2.52.1 instalado.
- `connectedDebugAndroidTest`: 6/6 antes de esta fase
  (Dashboard, Centro de Archivos, Temas, Buscador, ZipSlip, tema en vivo).
- Verificado en dispositivo: aplicación de tema sin cerrar la app (misma
  instancia), exportación real ZIP/STK, papelera, búsqueda e importación.

## 3. Fase B — Módulos migrados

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

1. **Bajo riesgo, base**: `MediaItem`, `CropSettings`, `ThemeManager` (con
   pruebas de paleta/presets). `FileNaming`, `PackTypeDetector` y
   `PackValidator` ya están en Kotlin.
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

- **No** se ha completado la migración total a Kotlin/Compose: quedan 46
  archivos Java, incluida la pantalla principal.
- **No** existe terminal integrada, runtime Node.js, FFmpeg/FFprobe ni Baileys.
- **No** hay audio sticker nativo: la API pública de WhatsApp no lo permite;
  `AudioStickerProviderAdapter` lo declara y no simula compatibilidad.
- **No** hay traducciones: todos los textos están en español dentro del código.
  La internacionalización exige extraer cadenas y crear `values-xx`, lo que se
  hará junto a la migración de cada pantalla.
- Los cuatro errores de compartición siguen pendientes de reproducción y
  corrección; no se declaran resueltos.
- No se dispone de un segundo dispositivo/cuenta para verificar recepción real
  de stickers; no se inventan resultados.

## 6. Próximos hitos medibles

1. Migrar `ThemeManager` + `MediaItem` + `CropSettings` con pruebas, y
   continuar con `UniversalZip`/`TrashManager`.
2. Extraer cadenas del panel principal a `strings.xml` (es) y añadir `values-en`.
3. Reproducir y corregir los 4 errores de compartición con matriz de pruebas.
4. Migrar `UniversalZip`/`TrashManager` y consolidar el Centro de Archivos.
5. Evaluar runtime Node.js ARM64 y terminal (requiere binarios y decisión de
   distribución; hoy no está instalado).
