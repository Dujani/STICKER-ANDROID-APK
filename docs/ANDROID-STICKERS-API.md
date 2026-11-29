# API oficial de packs de stickers de WhatsApp

Documento técnico de la integración de **Laboratorio de Stickers 2.47.0**.
Fecha de verificación: 29 de noviembre de 2026.
Dispositivo: nubia NX789J, Android 16 (API 36), ARM64.

## 1. Diagnóstico

### 1.1 API oficial de packs convencionales

Sí existe y es pública. Está documentada en
<https://github.com/WhatsApp/stickers> (`Android/README.md`) y su licencia es
BSD-style (Meta Platforms). El contrato es:

| URI | Contenido |
| --- | --- |
| `<authority>/metadata` | Todos los packs |
| `<authority>/metadata/<identifier>` | Un pack |
| `<authority>/stickers/<identifier>` | Stickers del pack |
| `<authority>/stickers_asset/<identifier>/<archivo>` | Bytes del WebP o PNG |

Columnas oficiales usadas, sin inventar nombres:

- `sticker_pack_identifier`
- `sticker_pack_name`
- `sticker_pack_publisher`
- `sticker_pack_icon`
- `android_play_store_link`
- `ios_app_download_link`
- `sticker_pack_publisher_email`
- `sticker_pack_publisher_website`
- `sticker_pack_privacy_policy_website`
- `sticker_pack_license_agreement_website`
- `image_data_version`
- `whatsapp_will_not_cache_stickers`
- `animated_sticker_pack`
- `sticker_file_name`
- `sticker_emoji`
- `sticker_accessibility_text`

Intent oficial:

```java
Intent intent = new Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK");
intent.putExtra("sticker_pack_id", identifier);
intent.putExtra("sticker_pack_authority", authority);
intent.putExtra("sticker_pack_name", packName);
```

Provider declarado con `android:exported="true"` y
`android:readPermission="com.whatsapp.sticker.READ"`.

La única verificación pública de incorporación es el provider de whitelist:

```
content://com.whatsapp.provider.sticker_whitelist_check/is_whitelisted
content://com.whatsapp.w4b.provider.sticker_whitelist_check/is_whitelisted
```

con los parámetros `authority` e `identifier` y la columna `result` (`1`
añadido, `0` no añadido). La app no declara éxito sin consultar este provider.

### 1.2 API oficial de stickers sonoros

**No existe.** El issue oficial
<https://github.com/WhatsApp/stickers/issues/1163> sigue abierto. Un
mantenedor de WhatsApp respondió el 24 de noviembre de 2026:

> "This API isn't available yet for third party stickers, but it's on our
> roadmap. We'll post an update here with details and requirements once it's
> ready."

No hay campo, ContentProvider, intent, columna, códec ni límite publicado para
`audioStickerMessage`. Por tanto:

- no se implementa envío nativo de audio;
- no se presenta un MP4 como sticker sonoro nativo;
- el adaptador `AudioStickerProviderAdapter.Unavailable` devuelve siempre
  `ok=false`, `officialApi=false` y el motivo real;
- cuando Meta publique la API se registra otra implementación y la UI la usará
  sin cambiar packs ni motor.

Referencias estudiadas, sin copiar código incompatible:

- `Shirtep/WA-audio-stickers`: PolyForm Noncommercial 1.0.0. Usa módulos
  internos de WhatsApp Web (`WAWebMediaPrep`, `WAWebUploadManager`,
  `WAWebSoundStickerGating`, AB props) y el protobuf privado
  `audioStickerMessage(134)`. No es reutilizable en una APK normal ni bajo esa
  licencia.
- `SilverFeit/StikSound`: MIT OR Apache-2.0. Genera MP4 H.264/AAC desde
  imagen/GIF + audio. Su documentación confirma que el MP4 como sticker sonoro
  depende de WhatsApp Android Beta y del despliegue por cuenta. Se adaptó el
  concepto, no se copió código.

## 2. Arquitectura implementada

Se reutiliza el motor existente. **No hay un segundo motor multimedia.**

| Clase | Responsabilidad |
| --- | --- |
| `StickerPackProvider` | Contrato oficial: metadata, stickers, assets, `openAssetFile` |
| `WhatsAppStickerApi` | Intent oficial, destinos y verificación por whitelist |
| `StickerPackBuilder` | Packs WebP, versión `image_data_version`, persistencia |
| `PackValidator` | 3–30, 512×512, ≤100/500 KB, animado ≤10 s, portada 96×96 |
| `AudioStickerProviderAdapter` | Interfaz futura y adaptador "no disponible" honesto |
| `StickerTranscoder` | MP4 H.264 + AAC sincronizado (modalidad B) |
| `SoundStickerWriter` / `OpusEncoder` | Par WebP + Ogg/Opus (modalidad C experimental) |
| `MainActivity` / `PackSendController` | Selector de modalidad A/B/C y destino |

### Modalidades de la UI

1. **A · Sticker nativo convencional**: pack WebP por la API oficial.
   WhatsApp reproduce la animación; el audio no forma parte del pack.
2. **B · Vídeo audiovisual**: MP4 H.264/AAC compartido como vídeo.
3. **C · Sticker sonoro nativo**: deshabilitado y explicado; sólo se activará
   con una API oficial documentada.

La opción **AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO)** se conserva. Su
comportamiento real es:

1. Ofrecer el pack visual por la API oficial (sin audio).
2. Ofrecer el MP4 audiovisual como vídeo.
3. Mostrar que el sticker sonoro nativo no está disponible.
4. Verificar la incorporación con whitelist antes de afirmar éxito.

## 3. Pruebas reales

### 3.1 Contrato del provider

Prueba `official_contract_test`, ejecutada en el dispositivo:

```text
pack=com.dujani.soundsticker.pack.file.1795992277774 stickers=3 animated=false
metadata rows=5
metadata/id rows=1
asset sticker_1.webp bytes=32282 mime=image/webp size=512x512 OK
asset sticker_2.webp bytes=32282 mime=image/webp size=512x512 OK
asset sticker_3.webp bytes=32282 mime=image/webp size=512x512 OK
tray bytes=1778 mime=image/png size=96x96
RESULT provider=OK
```

WhatsApp abrió `AddThirdPartyStickerPackActivity` y mostró el pack con nombre,
publicador y los 3 stickers renderizados desde el provider. Eso demuestra
lectura real de metadata, stickers y assets, no un mensaje de éxito de la app.

### 3.2 Incorporación verificada

| Pack | Destino | Resultado |
| --- | --- | --- |
| Estático 3 stickers | WhatsApp Messenger 2.26.47.10 | `whitelist=1` |
| Animado 3×5 s | WhatsApp Messenger 2.26.47.10 | `whitelist=1` |
| Estático 3 stickers | WhatsApp Business 2.26.47.7 | `whitelist=1` |

Ejemplo de verificación:

```text
OFFICIAL VERIFY
pack=com.dujani.soundsticker.pack.anim.1795992516710
com.whatsapp WhatsApp whitelist=1 (AÑADIDO Y VERIFICADO)
com.whatsapp.w4b WhatsApp Business whitelist=0 (NO AÑADIDO)
```

La app sólo muestra **AÑADIDO Y VERIFICADO** cuando el provider responde `1`.
Si responde `0` muestra **NO CONFIRMADO**; si no hay provider muestra **SIN
VERIFICACIÓN PÚBLICA**.

### 3.3 Animación

El pack animado se construyó con 3 WebP de 512×512, 5 s cada uno, 50 frames de
100 ms, 463 KB por sticker (límite 500 KB). WhatsApp lo incorporó y verificó.
La vista previa de WhatsApp mostró los tres stickers y el publicador.

### 3.4 Actualización de contenido

`StickerPackBuilder.bumpImageDataVersion()` incrementa
`image_data_version`, guarda el pack y relanza la incorporación para que
WhatsApp vuelva a leer el provider. La UI ofrece esta acción cuando el pack ya
está verificado.

### 3.5 MP4 audiovisual

Prueba de la versión 2.44.0, conservada:

```text
sound_sticker_10s_1_...mp4
  video/avc  duration=10.000 s  samples=300  firstUs=0
  audio/mp4a duration=10.027 s  samples=470  firstUs=0

sound_sticker_5s_2_...mp4
  video/avc  duration=5.000 s   samples=150  firstUs=0
  audio/mp4a duration=5.013 s   samples=235  firstUs=0
```

`ffprobe`: H.264 y AAC con `start_time=0`.

### 3.6 Regresiones comprobadas

- Compilación manual con `bash build.sh -i`.
- Instalación en Android 16.
- Creación de pack estático y animado.
- Apertura del provider por WhatsApp.
- SELECTOR de destino Messenger/Business.
- Sin crashes nuevos en `logcat`/Dropbox durante las pruebas.

## 4. Shizuku y ADB

- **ADB** se usó sólo para instalar, lanzar tests, volcar la UI
  (`uiautomator dump`), pulsar el botón visible de WhatsApp y consultar el
  provider público de whitelist. No se leyó ninguna base de datos privada.
- **Shizuku** no es necesario para esta integración. La API oficial de packs no
  requiere privilegios especiais. Shizuku tampoco concede acceso a clases
  privadas, memoria de WhatsApp, claves ni mensajes internos, y no se usa para
  eso.
- No se implementó hooking, inyección, modificación de memoria, extracción de
  claves ni falsificación de mensajes.

## 5. Limitaciones reales

1. **Audio nativo**: no hay API pública. El adaptador está preparado, pero
   devuelve no disponible. No se declara sticker sonoro nativo.
2. **WhatsApp Business**: la actividad de incorporación puede cerrarse sola en
   algunas versiones; la incorporación se verifica por whitelist. En la prueba
   real el pack estático quedó `whitelist=1` en Business 2.26.47.7.
3. **Segundo dispositivo**: no se dispone de un segundo teléfono en el entorno
   para probar recepción; la incorporación y lectura local sí están verificadas.
4. **Kotlin/Compose**: el proyecto sigue en Java + Views con build manual. El
   entorno Termux no tiene `kotlinc`, Gradle ni AndroidX Compose; migrar 8.000
   líneas de `MainActivity` sin toolchain rompería la app. Se documenta el plan
   en `docs/KOTLIN-COMPOSE-MIGRATION.md`; no se afirma que la migración esté
   hecha.
5. **Audio por sticker**: el motor conserva un MP4 y un par WebP+Ogg por pack;
   la asociación individual de 20 audios distintos no está implementada.
6. **Entrada imagen/GIF/WebP + audio externo**: el motor parte de vídeo con su
   audio; no se añadió un segundo pipeline.

## 6. Fuentes

- WhatsApp Stickers (contrato Android):
  <https://github.com/WhatsApp/stickers>
- Issue oficial de audio stickers:
  <https://github.com/WhatsApp/stickers/issues/1163>
- Documentación Android ContentProvider:
  <https://developer.android.com/guide/topics/providers/content-providers>
- Documentación Android `FileProvider` y permisos URI:
  <https://developer.android.com/reference/androidx/core/content/FileProvider>
- WA-audio-stickers (referencia, no reutilizada):
  <https://github.com/Shirtep/WA-audio-stickers>
- StikSound (referencia, no reutilizada):
  <https://github.com/SilverFeit/StikSound>
