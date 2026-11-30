# Migración a Kotlin y Jetpack Compose

Estado: **menú principal, fuente/duración y cuatro secciones en Compose**.
La app 2.50.0 compila, firma e instala con Gradle + Kotlin + Compose. El menú
principal, la fuente/duración, el buscador, el centro de archivos, el resultado
MP4 y los temas ya están en Compose. Los diálogos de recorte, packs y envío
siguen en Views y se abren desde **Herramientas avanzadas**.

## 1. Lo que ya está migrado

| Elemento | Estado |
| --- | --- |
| Gradle 8.14.3 | Funcionando |
| AGP 8.10.1 | Funcionando |
| Kotlin 2.1.21 + Compose compiler | Funcionando |
| AndroidX Compose BOM 2025.05.01 + Material 3 | Funcionando |
| `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts` | Migrados |
| `WhatsAppStickerApi` | Migrado a Kotlin |
| `AudioStickerProviderAdapter` | Migrado a Kotlin |
| `ComposeHubActivity` | Retirada del código, manifiesto y menús |
| `StickerFinderActivity` + ViewModel/StateFlow | Buscador .ZIP/.STK en Compose |
| `FileCenterActivity` + ViewModel | Centro de Archivos en Compose |
| `Mp4ResultActivity` | Resultado MP4 en Compose |
| `ThemePresetActivity` | Selector de 15 temas, fondos y aleatorio |
| `ComposeMainActivity` | Retirada: MainActivity vuelve a ser el launcher |
| `SourceDurationActivity` + ViewModel | Fuente, duración y exportación MP4 |
| `ComposeLabUi.kt` | Tema y 6 fondos animados compartidos |
| `build.sh` + `gradlew` | Usan Gradle |
| APK debug firmado e instalado | Verificado |

Las pantallas Compose nuevas usan ViewModel/StateFlow cuando gestionan estado
(buscador y centro de archivos), SAF y los mismos motores Java. El Centro de
Archivos comparte `ShareableFiles` con la pantalla antigua. La incorporación
oficial y la whitelist siguen funcionando desde la interfaz Java existente.

`ThemeManager` incorpora 15 presets globales, selección aleatoria y 6 fondos
animados. El preset se guarda y `MainActivity.recreate()` vuelve a aplicar el
palette a todas las Views. Las pantallas Compose usan `LabBackground`.

`MainActivity` (Views) es de nuevo el launcher. El menú Compose
(`ComposeMainActivity`) y su prueba `ComposeHomeTest` se eliminaron del código,
del manifiesto y de los tests. `SourceDurationActivity` reutiliza `StickerPlan`
y `StickerTranscoder`, publica los MP4 en galería y abre `Mp4ResultActivity`.

Pruebas instrumentadas: `ZipSlipTest`, 1/1 correcta.

## 2. Toolchain en Termux/ARM64

El `aapt2` nativo de Termux puede fallar por símbolos de protobuf. Para usar el
`aapt2` oficial x86_64 se instala `qemu-user-x86-64` y un rootfs mínimo:

```bash
pkg install openjdk-21 unzip dpkg qemu-user-x86-64
./tools/setup-gradle-termux.sh
./build.sh
```

El script crea:

- `~/gradle-8.14.3`
- `~/android-sdk/build-tools/35.0.0`
- `~/android-sdk/platforms/android-36`
- `~/android-sdk/aapt2-qemu-root` (libc6 + libgcc x86_64)
- `~/android-sdk/aapt2-qemu/aapt2` (wrapper qemu)
- `local.properties`

`gradlew` pasa `-Pandroid.aapt2FromMavenOverride` al wrapper. No se modifica
ningún binario del SDK.

## 3. Arquitectura objetivo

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

## 4. Fases

1. **Toolchain Gradle/Kotlin/Compose** — completado.
2. **Migrar lógica sin tocar UI** — completado para `WhatsAppStickerApi` y
   `AudioStickerProviderAdapter`; pendiente mover más utilidades.
3. **Pantalla Compose de estado/capacidades/whitelist** — retirada por decisión
   del usuario.
4. **Buscador .ZIP/.STK en Compose** — completado e integrado sobre el motor
   existente.
5. **Centro de Archivos en Compose** — completado, con puente temporal a las
   opciones avanzadas antiguas.
6. **Resultado MP4 en Compose** — completado.
7. **15 temas futuristas + aleatorio** — completado y aplicado globalmente a
   las Views mediante `ThemeManager`.
8. **Resto de pantallas Compose** en este orden:
   - selector A/B/C y destino,
   - duración y plan,
   - resultado MP4,
   - centro de archivos,
   - editor de recorte (el más costoso; puede quedarse en View al principio).
9. **Navegación** con `NavHost` y una sola `MainActivity`.
10. **Retirar Views** sólo cuando cada pantalla tenga prueba de regresión.

## 5. Lo que falta y por qué no se hizo de golpe

`MainActivity.java` supera 8.000 líneas y concentra UI, exportación, packs,
audio, galería, SAF, temas y pruebas. Reescribirla entera sin pruebas
instrumentadas rompería funciones que ya están verificadas contra WhatsApp.
La migración correcta es incremental: cada pantalla Compose debe conservar el
mismo provider, los mismos identificadores y la misma verificación.

## 6. Criterios de aceptación

- Mismos packs, identificadores y autoridad.
- `ENABLE_STICKER_PACK` y whitelist funcionando en Messenger y Business.
- MP4 H.264/AAC con PTS desde 0.
- Sin regresiones en SAF, galería, papelera, temas y nombres.
- Pruebas reales en Android 16 antes de publicar.
- La UI completa en Compose sólo se declara terminada cuando se cumplan los
  puntos anteriores en todas las pantallas.
