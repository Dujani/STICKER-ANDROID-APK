# Plan de migración a Kotlin y Jetpack Compose

Estado actual: **no ejecutada**. La app 2.45.0 sigue siendo Java + Views con
build manual (`build.sh`, `aapt`, `javac`, `d8`, `apksigner`). Este documento
explica por qué y cómo hacerla sin romper la integración oficial ya verificada.

## 1. Por qué no se migró en esta entrega

El entorno de compilación es Termux/ARM64 con:

- JDK 21,
- `aapt`, `d8`, `apksigner`,
- `android.jar` API 37,

pero **sin**:

- Gradle,
- Kotlin compiler (`kotlinc`),
- Android Gradle Plugin,
- AndroidX Compose (runtime, compiler plugin, Material 3),
- Android Studio.

`MainActivity.java` tiene más de 8.000 líneas y concentra UI, exportación,
packs, audio, galería, SAF, temas y pruebas. Reescribirla a Compose sin
toolchain y sin poder compilar produciría una regresión segura. Por eso se
priorizó la API oficial, que ya funciona y está verificada.

## 2. Arquitectura objetivo

```text
app/
  core/
    model/          StickerPack, Sticker, SoundAsset, ExportMode
    contract/       StickerContentProvider, WhatsAppStickerApi
    audio/          AudioStickerProviderAdapter (API futura)
    media/          StickerTranscoder, PackValidator (reutilizados)
  data/
    PackRepository  persistencia, image_data_version, whitelist
    MediaRepository MP4, WebP, Ogg, SAF, galería
  ui/
    compose/        pantallas y componentes
    viewmodel/      PackViewModel, ExportViewModel, CapabilitiesViewModel
  app/              MainActivity mínima, navegación, tema
```

Reglas:

- Un solo motor multimedia: `StickerTranscoder` se envuelve, no se duplica.
- El provider y el contrato oficial no cambian al migrar la UI.
- `AudioStickerProviderAdapter` sigue siendo el único punto de audio nativo.
- Los tests de whitelist se mantienen como criterio de aceptación.

## 3. Fases

1. **Preparar Gradle** (fuera de Termux o con Android Studio):
   - AGP compatible con compileSdk 37,
   - Kotlin 2.x,
   - Compose BOM,
   - `androidx.activity:activity-compose`,
   - `androidx.lifecycle:lifecycle-viewmodel-compose`.
2. **Mover lógica sin tocar UI**:
   - `StickerPackBuilder`, `PackValidator`, `StickerTranscoder`,
     `WhatsAppStickerApi`, `StickerPackProvider` a Kotlin o mantener Java
     interoperable.
   - Tests instrumentados del provider y de whitelist.
3. **Pantallas Compose** en este orden:
   - estado/capacidades y whitelist,
   - selector A/B/C,
   - duración y plan,
   - resultado MP4,
   - centro de archivos,
   - editor de recorte (el más costoso; puede quedarse en View al principio).
4. **Navegación** con `NavHost` y una sola `MainActivity`.
5. **Retirar Views** sólo cuando cada pantalla tenga prueba de regresión.

## 4. Criterios de aceptación de la migración

- Mismos packs, mismos identificadores y misma autoridad.
- `ENABLE_STICKER_PACK` y whitelist siguen funcionando en Messenger y Business.
- MP4 H.264/AAC con PTS desde 0.
- Sin regresiones en SAF, galería, papelera, temas y nombres.
- Pruebas reales en Android 16 antes de publicar.

Mientras no se cumpla esto, la app permanece en Java + Views y así se informa.
