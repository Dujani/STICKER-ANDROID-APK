# Terminal integrada — auditoría, licencias y plan por etapas

Documento de trabajo de la etapa 1 (v2.59.0). Todo lo que aparece como
«verificado» se ejecutó en el dispositivo `emulator-5554` (Android 16, API 36,
arm64-v8a, modelo NX789J) con la app instalada.

---

## 1. Estado del proyecto auditado

| Métrica | Valor |
| --- | --- |
| Java en `app/src/main/java` | 63 (42 propios + 21 vendorizados de Termux) |
| Kotlin en `app/src/main/java` | 24 |
| Clases de prueba instrumentadas | 25 (86 pruebas) |
| `compileSdk` / `targetSdk` / `minSdk` | 36 / 36 / 31 |
| APK debug con Node.js | 70 MB |
| Motor ZIP/STK | `UniversalZip`, `PackImporter`, `PackValidator` |
| Motores existentes | `StickerEngine`, `VideoStickerEngine`, `AudioStickerEngine`, `MediaEngine`, `PackManager`, `DiagnosticEngine` (Java) |
| Termux instalado como dependencia | **No** |

Antes de escribir código se verificó que no existiera ya una terminal, JNI o
`jniLibs`: no había directorios `jni`, `jniLibs` ni `cpp`, y las únicas
menciones a Termux eran textos de ayuda de Baileys.

---

## 2. Hallazgos de plataforma (con evidencia)

### 2.1 Android 16 bloquea `execve` en el directorio privado

Se copió `/system/bin/toybox` a `filesDir` y se intentó ejecutar mediante una
prueba instrumentada:

```
java.io.IOException: Cannot run program
  "/data/user/0/com.dujani.soundsticker/files/exec-probe":
  error=13, Permission denied
```

Consecuencia: **no se puede extraer un binario a `filesDir` y ejecutarlo**,
que es precisamente lo que hace Termux (porque declara `targetSdk 28`).
Cualquier diseño que copie Node.js/FFmpeg a almacenamiento privado y los
ejecute fallará con `targetSdk 36`.

### 2.2 `nativeLibraryDir` sí es ejecutable

Se empaquetó un ELF PIE como `jniLibs/arm64-v8a/libexecprobe.so` con
`jniLibs.useLegacyPackaging = true`:

```
EXEC_OK uid=10958 arg=desde-native-lib
Tests 1/1 completed (0 failed)
```

Salida real del binario, ejecutado desde
`/data/app/~~…/com.dujani.soundsticker-…/lib/arm64/libexecprobe.so`.

### 2.3 El cargador resuelve dependencias hermanas con `$ORIGIN`

Dos librerías, `libprober.so` → `libdep.so`, con `DT_RUNPATH = $ORIGIN`:

```
ORIGIN_OK dep=42
Tests 1/1 completed (0 failed)
```

Esto permite empaquetar Node.js y FFmpeg con sus dependencias en el mismo
directorio `lib/arm64`, sin rutas absolutas ni depender de Termux.

### 2.4 Node.js ARM64 real dentro del APK

Se copió el `node` de Termux (`nodejs-lts 24.22.3`), se renombró a
`libnode.so`, se reescribieron sus `DT_NEEDED` y su `DT_RUNPATH`, y se
empaquetaron 9 dependencias. Resultado de las pruebas instrumentadas:

```
NODE_OK v24.22.3 arm64 android
INTL_OK 1.234.567,89          (ICU completo)
CRYPTO_OK 6f1e… 10958         (OpenSSL + fs + uid real)
Tests 3/3 completed (0 failed)
```

### 2.5 Tamaños reales medidos

| Componente | Tamaño |
| --- | --- |
| `node` (Termux, ICU completo) | 46,3 MB + 48,1 MB de dependencias = **94,4 MB** |
| `ffmpeg` (Termux) | 98,7 MB (100 dependencias) |
| `ffprobe` (Termux) | 98,5 MB (comparte closure con ffmpeg) |
| `libtermux.so` (JNI, compilado aquí) | 11 KB |

El cierre de FFmpeg incluye `libx265` (GPLv3), `libaom`, `libSvtAv1Enc`,
`librav1e`, `libjxl`, `libopenmpt`, `libglslang`, `libvpx`.

### 2.6 Modelo de ejecución de scripts

Como `filesDir` no es ejecutable, los guiones se interpretan:

- `sticker` es una **función de shell** definida en `profile.sh` y cargada
  mediante `$ENV` en la sesión interactiva (verificado con `sh -i`).
- La función invoca `/system/bin/sh "$STICKER_HOME/bin/sticker.sh" "$@"`.

Pruebas: `CliExecutionModelTest` 2/2.

---

## 3. Evaluación de Termux

| Aspecto | Dato verificado |
| --- | --- |
| Repositorio | `https://github.com/termux/termux-app` |
| Versión estable usada | `v0.118.3` (2025-05-22); existen betas `v0.119.0-beta.*` que **no** se usan |
| Licencia del repositorio | GPLv3 **con excepciones**: `terminal-view` y `terminal-emulator` son Apache 2.0 |
| Módulos usados | `terminal-emulator` (14 clases) y `terminal-view` (7 clases + 2 drawables) |
| Módulos descartados | `app`, `termux-shared`, `termux-bootstrap`, `termux-packages` |
| JNI | `termux.c` (openpty/fork/execve), compilado localmente: 11 KB |

### Por qué no se incrusta Termux completo

Termux es una app GPLv3 que asume `targetSdk 28` para poder ejecutar su
bootstrap desde `filesDir`. Incrustarla obligaría a bajar el `targetSdk`,
rompería los requisitos de Android 16 y convertiría todo el producto en
GPLv3. Se reutilizan **solo** las dos bibliotecas Apache 2.0 y se aporta un
entorno propio.

### Modificación realizada al código vendorizado

`TextSelectionCursorController.java` y `TextSelectionHandleView.java`
importaban `com.termux.view.R` (la clase `R` de su módulo de biblioteca). Al
integrarse como código fuente en este APK, `R` es
`com.dujani.soundsticker.R`; se cambió únicamente esa línea de importación.
No se alteró ninguna otra lógica. Las cadenas del menú de selección se
tradujeron al español en `res/values/strings_terminal.xml`.

---

## 4. Arquitectura (capas A–D)

```
┌──────────────────────────────────────────────────────────────┐
│ A. UI  TerminalActivity.kt                                   │
│    LabLegacyBackground + LabHeader + LabCard + LabAction     │
│    AndroidView(TerminalView)  ← paleta del tema aplicada     │
├──────────────────────────────────────────────────────────────┤
│ B. Sesiones  com.termux.terminal.TerminalSession             │
│    PTY, stdin/stdout/stderr, resize, señales, ciclo de vida   │
│    JNI libtermux.so (fork/execve/openpty/waitpid)             │
├──────────────────────────────────────────────────────────────┤
│ C. Entorno  TerminalEnvironment.kt + assets/terminal/         │
│    HOME/PATH/TMPDIR/ENV privados, CLI sticker, tareas, logs   │
│    Binarios en nativeLibraryDir (node, futuros ffmpeg/ffprobe)│
├──────────────────────────────────────────────────────────────┤
│ D. Integración  (etapa 3) StickerCliBridge + motores Kotlin   │
│    StickerEngine, VideoStickerEngine, AudioStickerEngine,     │
│    MediaEngine, PackManager, DiagnosticEngine, Baileys        │
└──────────────────────────────────────────────────────────────┘
```

### Ficheros nuevos de la etapa 1

| Fichero | Función |
| --- | --- |
| `TerminalActivity.kt` | Pantalla Compose con la identidad visual del panel |
| `TerminalEnvironment.kt` | Prepara directorios, variables y guiones |
| `assets/terminal/sticker.sh` | CLI en español (~600 líneas) |
| `assets/terminal/profile.sh` | Función `sticker`, prompt y `PATH` |
| `com/termux/terminal/*.java` | Emulador y sesión (Apache 2.0) |
| `com/termux/view/*.java` | Vista de terminal (Apache 2.0) |
| `jniLibs/arm64-v8a/libtermux.so` | Puente JNI compilado aquí |
| `tools/build-terminal-jni.sh` | Compilación reproducible del JNI |
| `res/values/strings_terminal.xml` | Menú de selección en español |

---

## 5. CLI en español: estado real de cada comando

| Comando | Estado | Motor |
| --- | --- | --- |
| `sticker ayuda [audio\|video\|enviar\|diagnostico]` | **Funcional** | Guion |
| `sticker diagnostico` | **Funcional** (ejecuta Node real) | Guion + libnode.so |
| `sticker audio estado` | **Funcional** | Registro de tareas |
| `sticker audio registros [--lineas N]` | **Funcional** | `registros/actividad.log` |
| `sticker audio cancelar <id>` | **Funcional** (TERM → KILL) | `kill(2)` |
| `sticker audio analizar` | Implementado, **bloqueado** por FFprobe | FFprobe |
| `sticker video analizar` | Implementado, **bloqueado** por FFprobe | FFprobe |
| `sticker audio extraer/convertir/crear` | Implementado, **bloqueado** por FFmpeg | FFmpeg |
| `sticker video convertir` | Implementado, **bloqueado** por FFmpeg | FFmpeg |
| `sticker audio previsualizar/validar/informe-calidad` | Error honesto: no hay resultado | — |
| `sticker audio enviar` | Error honesto: sin sesión Baileys | Baileys |

Ningún comando imprime resultados inventados: cuando falta una dependencia
devuelve código 3 y el mensaje `ERROR: FFmpeg no está disponible.`

Códigos de salida: `0` correcto, `1` uso, `2` archivo, `3` dependencia,
`4` operación, `5` cancelada.

---

## 6. Licencias y atribuciones

| Componente | Versión | Licencia | Uso |
| --- | --- | --- | --- |
| termux-app `terminal-emulator` | v0.118.3 | Apache 2.0 (excepción del repo) | Código fuente vendorizado |
| termux-app `terminal-view` | v0.118.3 | Apache 2.0 (excepción del repo) | Código fuente vendorizado |
| `termux.c` (JNI) | v0.118.3 | Apache 2.0 | Compilado como `libtermux.so` |
| Node.js | 24.22.3 | MIT | `libnode.so` |
| ICU | 79 | Unicode-3.0 | `libicu*.so` |
| OpenSSL | 3.x | Apache 2.0 | `libcrypto/libssl` renombrados |
| c-ares | 1.x | MIT | `libcares.so` |
| SQLite | 3.x | Dominio público | `libsqlite3.so` |
| zlib | 1.3 | zlib | `libztermux.so` |
| libc++ | NDK r30 | Apache 2.0 con excepción LLVM | `libc++_shared.so` |

### FFmpeg: decisión pendiente (bloquea la etapa 2)

El binario de Termux está compilado con `--enable-gpl --enable-version3`:
es **GPLv3** y arrastra `libx265` (GPLv3). Empaquetarlo obligaría a licenciar
toda la aplicación como GPLv3.

Opciones:

1. **Compilar FFmpeg propio en modo LGPL** (`--disable-gpl`, sin x265) con
   solo `libwebp`, `libopus`, `libmp3lame` y los demuxers necesarios
   (~8–12 MB). Mantiene la app fuera de GPL. **Recomendada.**
2. Aceptar GPLv3 para toda la app y reutilizar el binario de Termux
   (98,7 MB, sin trabajo de compilación).

Hasta que se decida, `libffmpeg.so`/`libffprobe.so` no se empaquetan y la CLI
lo informa.

---

## 7. Plan por etapas

### Etapa 1 — Terminal y CLI (completada en v2.59.0)

- UI Compose con identidad del panel, PTY real, sesión local.
- CLI en español con comandos de entorno reales.
- Node.js ARM64 ejecutándose desde `lib/`.
- Pruebas: 13 de CLI + 1 de PTY + 3 de Node + 2 de modelo de ejecución.

Criterio de aceptación cumplido: escribir `sticker ayuda` en la terminal
muestra la ayuda en español y `sticker diagnostico` ejecuta Node de verdad.

### Etapa 2 — FFprobe y FFmpeg (siguiente)

1. Decidir licencia (§6).
2. Compilar FFmpeg LGPL mínimo para `arm64-v8a` con `clang 21` y
   `ndk-sysroot 30`; empaquetar como `libffprobe.so` / `libffmpeg.so` con
   `$ORIGIN`.
3. Activar `analizar`, `extraer`, `convertir`, `crear` y las tareas con PID
   real; registrar cada tarea en `tareas/<id>/`.
4. Pruebas con archivos reales (MP4 H.264/AAC, MP3, OGG) y comparación de
   duración/resolución con `ffprobe`.

### Etapa 3 — Integración tipada con motores

- `TerminalBridge`: comandos de la CLI → interfaces Kotlin
  (`StickerEngine`, `VideoStickerEngine`, `AudioStickerEngine`,
  `MediaEngine`, `PackManager`, `DiagnosticEngine`).
- Sin dependencias circulares: la terminal depende de interfaces, no al revés.
- `sticker audio validar | informe-calidad | previsualizar` con resultados
  reales del motor.

### Etapa 4 — Baileys y WhatsApp

- `NodeRuntime` + `BaileysManager` sobre `libnode.so`.
- QR en Compose con el mismo lenguaje visual.
- `sticker audio enviar` real, con confirmación y registro.
- Criterio estricto de audio nativo: solo se declarará compatible si se
  verifica recepción y reproducción como un único sticker con audio en otro
  dispositivo. Si el protocolo no lo admite, se informará la incompatibilidad.

### Etapa 5 — Endurecimiento

- Límites de CPU/memoria por tarea, cancelación segura, limpieza de huérfanos.
- Cifrado de credenciales, validación de argumentos, auditoría de comandos.
- Reducción del APK (Node con `small-icu`) y alineación a páginas de 16 KB.

---

## 8. Seguridad

- La terminal solo puede acceder al sandbox de la app (UID propio); no hay
  root, Shizuku, ADB ni acceso a datos de Termux.
- `PATH` apunta a directorios privados y del sistema; no se hereda el entorno
  de Termux ni sus credenciales.
- Las operaciones destructivas exigen `--sobrescribir`/`--forzar` explícitos.
- Las tareas se cancelan con TERM y, si no responden, KILL, dejando estado
  `cancelada` en el registro.
- Los mensajes de error no incluyen credenciales.
- Nada se ejecuta automáticamente: ni comandos de IA, ni contenido de
  archivos, ni mensajes de WhatsApp.

---

## 9. Pruebas ejecutadas (etapa 1)

```
NativeLibExecTest ............... 1/1   exec desde nativeLibraryDir
NativeLibOriginTest ............. 1/1   $ORIGIN resuelve dependencias
NodeRuntimeExecTest ............. 3/3   versión, ICU, crypto
CliExecutionModelTest ........... 2/2   script + función ENV
StickerCliTest .................. 13/13 ayuda, diagnóstico, errores, códigos
TerminalSessionPtyTest .......... 1/1   JNI + PTY + CLI completa
```

Capturas: `terminal-01.png` (sesión), `terminal-02.png` (`sticker ayuda`),
`terminal-03.png` (reinicio de sesión).

---

## 10. Riesgos abiertos

| Riesgo | Mitigación |
| --- | --- |
| Licencia GPLv3 de FFmpeg de Termux | Compilar FFmpeg propio LGPL |
| APK de 70 MB por ICU completo | Node con `small-icu` en etapa 5 |
| `$ORIGIN` depende del enlace del lanzador | Verificado en dispositivo; se prueba en cada build |
| Renombrado de `.so` altera `DT_NEEDED` | Script de empaquetado con `patchelf` y verificación `readelf` |
| Páginas de 16 KB en Android 15+ | Recompilar libs con alineación de 16 KB antes de publicar |
| Termux sube `targetSdk` en el futuro | Se vendoriza una versión fija (v0.118.3) |
