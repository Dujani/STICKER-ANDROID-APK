# Componentes de terceros y atribuciones

Versión del producto: 2.59.0 (`versionCode` 92).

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

**No empaquetados en esta versión.** El binario disponible en Termux
(`ffmpeg 9.1`) está compilado con `--enable-gpl --enable-version3`, por lo
que es **GPLv3** y arrastraría `libx265` (GPLv3). Empaquetarlo obligaría a
licenciar toda la aplicación como GPLv3.

Decisión pendiente (ver `docs/TERMINAL_PLAN.md` §6). La opción recomendada es
compilar FFmpeg propio con `--disable-gpl` (LGPL-2.1+) y enlazarlo
dinámicamente, conservando solo los códecs necesarios.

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
