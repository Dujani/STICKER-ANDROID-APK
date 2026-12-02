# Componentes de terceros y atribuciones

Versión del producto: 2.61.6 (`versionCode` 108).

## 1. Bibliotecas de terminal (Termux)

- Origen: `https://github.com/termux/termux-app`, etiqueta `v0.118.3`
  (22 de mayo de 2025).
- Módulos reutilizados:
  - `terminal-emulator` — `com.termux.terminal.*` (14 clases).
  - `terminal-view` — `com.termux.view.*` (7 clases, 2 drawables).
  - `terminal-emulator/src/main/jni/termux.c` — puente JNI.
- Licencia: **Apache License 2.0**, según la excepción que el propio
  repositorio documenta en `LICENSE.md` para estas dos bibliotecas (el resto
  de termux-app es GPLv3 y **no** se utiliza).
- Texto íntegro: `https://www.apache.org/licenses/LICENSE-2.0`.
- El código de base de estas bibliotecas procede de
  [Android-Terminal-Emulator](https://github.com/jackpal/Android-Terminal-Emulator),
  también Apache 2.0.

### Modificaciones respecto al código original

1. Se integran como código fuente del módulo `:app` en lugar de como
   bibliotecas AAR independientes.
2. En `TextSelectionCursorController.java` y `TextSelectionHandleView.java`
   se sustituye `import com.termux.view.R;` por
   `import com.dujani.soundsticker.R;` porque el APK usa su propio `R`.
3. Las cadenas del menú de selección (`copy_text`, `paste_text`,
   `text_selection_more`) se traducen al español en
   `res/values/strings_terminal.xml`.
4. `termux.c` se compila con clang 21.1.8 para `aarch64-linux-android24`
   mediante `tools/build-terminal-jni.sh` y se empaqueta como
   `libtermux.so` (11 KB, SHA-256 `1b3672d0dbf91647…`).

No se ha modificado la lógica de emulación, sesiones, PTY ni selección.

## 2. Node.js ARM64

- Versión: **24.22.3** (`nodejs-lts` de Termux, compilado con NDK r30).
- Licencia: **MIT** (`https://github.com/nodejs/node/blob/main/LICENSE`).
- Empaquetado como `libnode.so` (59 MB) con sus dependencias renombradas a
  `lib*.so` para poder residir en `jniLibs/arm64-v8a`.
- Los nombres se reescribieron con `patchelf` (`DT_SONAME`, `DT_NEEDED`,
  `DT_RUNPATH=$ORIGIN`). El binario no se modificó en su lógica.

| Librería | Licencia |
| --- | --- |
| `libicudata.so`, `libicuuc.so`, `libicui18n.so` (ICU 79) | Unicode License 3.0 |
| `libcrypto`/`libssl` (OpenSSL 3) | Apache License 2.0 |
| `libcares.so` (c-ares) | MIT |
| `libsqlite3.so` (SQLite 3) | Dominio público |
| `libztermux.so` (zlib 1.3) | zlib License |
| `libc++_shared.so` (NDK r30) | Apache 2.0 con excepción LLVM |

## 3. FFmpeg y FFprobe

Se compiló **FFmpeg 9.1** propio para `arm64-v8a` con:

```
--disable-gpl --disable-nonfree --disable-version3
--enable-shared --disable-static --disable-programs
```

Es **LGPL-2.1+** y no arrastra `libx265` ni ningún componente GPL. Se
empaqueta como `libffmpeg.so` y `libffprobe.so` junto a `libavcodec`,
`libavformat`, `libavutil`, `libavfilter`, `libavdevice`, `libswresample`,
`libswscale`, `libopus`, `libwebp`, `libwebpmux` y `libsharpyuv`
(8,7 MB, alineación de 16 KB). El empaquetado es reproducible con
`tools/package-ffmpeg-runtime.sh`.

Códecs y formatos incluidos: H.264, AAC, MP3, Opus, Vorbis, WebP animado,
PCM, MP4/MOV, MP3, OGG/Opus, WebP y WAV. El filtro `apad` rellena con
silencio el audio más corto que la animación, de modo que el par WebP+OGG
tiene la misma duración. Las pruebas de etapa 2 verificaron con archivos
reales que el WebP sale `webp_anim` 512×512 a 15 fps y el OGG sale `opus`
48 kHz mono.

## 3.1 Baileys (WhatsApp)

- Versión: **7.0.0** (`@whiskeysockets/baileys`), licencia **MIT**.
- Dependencias principales: `qrcode-terminal` (Apache 2.0), `pino` (MIT),
  `whatsapp-rust-bridge` y `libsignal` (WASM, sin binarios nativos).
- Se eligió la 7.0.0 porque la 6.7.18 dependía de un paquete Git y compilación
  nativa incompatible con bionic.
- Se empaqueta comprimido en `assets/terminal/node.zip` (5,9 MB, 1 936
  archivos) y se extrae al almacén privado en el primer arranque. El código
  fuente del motor está en `tools/terminal/whatsapp.mjs` y se regenera con
  `tools/package-whatsapp-runtime.sh`.
- La vinculación crea un **dispositivo secundario** revocable, como WhatsApp
  Web. Las credenciales se guardan en `files/terminal/whatsapp/auth` y no se
  copian de Termux ni de otra aplicación.
- **Sound sticker nativo**: `node/sound-sticker.mjs` añade en tiempo de
  ejecución el campo 134 (`audioStickerMessage`) y
  `StickerMessage.audioMessage`, que Baileys 7.0.0 no incluye. El WebP
  animado y el OGG/Opus viajan dentro del mismo mensaje; no se usa ZIP. La
  recepción en otro dispositivo debe verificarse aparte.

### 3.2 wa-sound-sticker (códec del campo 134)

- Origen: `https://github.com/alkhrzmy/wa-sound-sticker`, versión 1.0.0.
- Autor: Gymnastiar Al K (@alkhrzmy).
- Licencia: **MIT**.
- Uso: base del códec `tools/terminal/sound-sticker.mjs`, adaptado para
  aceptar el paquete Baileys ya importado por la app y para validar que el
  WebP y el OGG son reales antes de enviar. No se usa `sharp` ni ninguna
  dependencia nativa: la generación la hace el FFmpeg interno.
- Texto de la licencia: `https://opensource.org/license/mit`.

## 4. Herramientas usadas solo en tiempo de compilación

| Herramienta | Versión | Uso |
| --- | --- | --- |
| clang (Termux) | 21.1.8 | Compilar `libtermux.so` para Android 24 |
| ndk-sysroot (Termux) | 30 | Cabeceras de Android y `jni.h` |
| patchelf | 0.18 | Renombrar `DT_NEEDED`/`DT_SONAME` y fijar `$ORIGIN` |
| Gradle / AGP | 8.14.3 / 8.x | Compilación del APK |

Ninguna de estas herramientas forma parte del APK ni se requiere en el
dispositivo del usuario.

## 5. Aviso sobre marcas

WhatsApp es una marca de Meta Platforms, Inc. Este proyecto no está
afiliado ni respaldado por Meta. Termux es un proyecto independiente y este
producto no está afiliado a él.
