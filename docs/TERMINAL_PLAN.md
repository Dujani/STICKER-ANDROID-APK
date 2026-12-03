# Terminal integrada — auditoría, licencias y plan por etapas

Documento de trabajo de las etapas 1, 2, 4.1 y 4.2 (v2.61.8). Todo lo que aparece como
«verificado» se ejecutó en el dispositivo `emulator-5554` (Android 16, API 36,
arm64-v8a, modelo NX789J) con la app instalada.

---

## 1. Estado del proyecto auditado

| Métrica | Valor |
| --- | --- |
| Java en `app/src/main/java` | 63 (42 propios + 21 vendorizados de Termux) |
| Kotlin en `app/src/main/java` | 29 |
| Clases de prueba instrumentadas | 33 (153 pruebas; 5 omitidas sin sesión vinculada) |
| `compileSdk` / `targetSdk` / `minSdk` | 36 / 36 / 31 |
| APK debug con Node.js | 84 MB |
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
| `sticker audio analizar` | **Funcional** (FFprobe real) | `libffprobe.so` |
| `sticker video analizar` | **Funcional** (FFprobe real) | `libffprobe.so` |
| `sticker audio extraer/convertir/crear` | **Funcional** (FFmpeg real) | `libffmpeg.so` |
| `sticker video convertir` | **Funcional** (FFmpeg real) | `libffmpeg.so` |
| `sticker audio previsualizar/validar/informe-calidad` | **Funcional** con el último resultado | FFmpeg |
| `sticker whatsapp iniciar\|estado\|grupos\|cerrar` | **Funcional** (Baileys 7.0.0) | `node/whatsapp.mjs` |
| `sticker whatsapp enviar` / `sticker audio enviar` | **Funcional** con sesión vinculada | Baileys |
| `sticker whatsapp enviar-audio` | **Funcional**: WebP + OGG en un solo campo 134 | `sound-sticker.mjs` |
| `sticker audio lote` | **Funcional**: un audio por sticker | FFmpeg + guion |
| `sticker whatsapp enviar-lote` | **Funcional**: envía cada par del lote | `sound-sticker.mjs` |
| `sticker texto extraer` | **Funcional**: ZIP, WebP y `.stk` reales | `textos.mjs` |
| `sticker texto lote` | **Funcional**: recorre una carpeta | `textos.mjs` |
| `sticker ayuda whatsapp\|texto` | **Funcional** | Guion |

Ningún comando imprime resultados inventados: cuando falta una dependencia
devuelve código 3 y el mensaje correspondiente. El envío sin sesión de
WhatsApp también devuelve 3 y nunca imprime `ENVIADO`.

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
| FFmpeg / FFprobe | 9.1 | **LGPL-2.1+** (`--disable-gpl --disable-nonfree --disable-version3`) | `libffmpeg.so`, `libffprobe.so` |
| libwebp / libwebpmux | 1.6 | BSD-3-Clause | `libwebp*.so` |
| libopus | 1.5 | BSD-3-Clause | `libopus.so` |
| sharpyuv | 1.6 | BSD-3-Clause | `libsharpyuv.so` |
| Baileys | 7.0.0 | MIT | `node/node_modules/@whiskeysockets/baileys` |
| wa-sound-sticker (códec campo 134) | 1.0.0 (adaptado) | MIT | `node/sound-sticker.mjs` |
| qrcode-terminal | 0.12 | Apache 2.0 | Dependencia de Baileys |
| pino | 9.x | MIT | Dependencia de Baileys |

### FFmpeg: LGPL propio (decisión ejecutada)

El binario de Termux es GPLv3 (`--enable-gpl --enable-version3`, con
`libx265`). Para no licenciar toda la aplicación como GPLv3 se compiló un
FFmpeg 9.1 propio con `--disable-gpl --disable-nonfree --disable-version3`,
compartido, sin red y con demuxers/muxers/códecs mínimos (H.264, AAC, MP3,
Opus, Vorbis, WebP animado, PCM). El paquete resultante ocupa 8,7 MB y se
genera de forma reproducible con `tools/package-ffmpeg-runtime.sh`.

### Baileys 7.0.0

Se eligió la versión **7.0.0** porque usa `whatsapp-rust-bridge` y `libsignal`
como WASM, sin binarios nativos incompatibles con bionic. La 6.7.18 dependía
de un paquete Git y compilación nativa. `npm install` deja 69 paquetes
(≈32 MB) que se empaquetan comprimidos en `assets/terminal/node.zip` y se
extraen al almacén privado en el primer arranque. Las credenciales de sesión
viven en `files/terminal/whatsapp/auth` y nunca se copian de Termux ni de
otra app.

Baileys 7.0.0 no conoce `Message.audioStickerMessage` (campo 134) ni
`StickerMessage.audioMessage`. `node/sound-sticker.mjs` envuelve
`proto.Message.encode/decode` en tiempo de ejecución —sin tocar
`node_modules`— para escribir y leer ese campo. El mensaje resultante lleva el
WebP animado y el `AudioMessage` con su URL dentro del mismo mensaje. El
código se adaptó de `wa-sound-sticker` (MIT, @alkhrzmy) y se probó con un
socket simulado que intercepta `relayMessage`.

### Sound sticker y lote

- `sticker whatsapp enviar-audio` genera con el FFmpeg interno el WebP
  512×512 a 15 fps y el OGG/Opus 48 kHz mono, y los envía como **un solo**
  mensaje nativo. No crea ni envía ZIP.
- `--chat` exige el número internacional con prefijo de país (solo dígitos);
  se normalizan `+`, espacios y guiones y se comprueba con `onWhatsApp` que la
  cuenta exista antes de enviar. `--grupo` resuelve por nombre.
- `sticker audio lote --video V --audio-dir C --duracion S` divide el vídeo en
  segmentos y asigna un audio distinto a cada sticker. Genera
  `sticker_01.webp/.ogg`, `sticker_02…` y los deja listos para
  `sticker whatsapp enviar-lote`.
- La recepción/reproducción en otro dispositivo sigue siendo el criterio
  estricto pendiente: no se declara compatible hasta verificarla.

---

## 7. Plan por etapas

### Etapa 1 — Terminal y CLI (completada en v2.59.0)

- UI Compose con identidad del panel, PTY real, sesión local.
- CLI en español con comandos de entorno reales.
- Node.js ARM64 ejecutándose desde `lib/`.
- Pruebas: 13 de CLI + 1 de PTY + 3 de Node + 2 de modelo de ejecución.

Criterio de aceptación cumplido: escribir `sticker ayuda` en la terminal
muestra la ayuda en español y `sticker diagnostico` ejecuta Node de verdad.

### Etapa 2 — FFprobe y FFmpeg (completada en v2.60.0)

1. Licencia decidida: FFmpeg 9.1 **LGPL-2.1+** compilado sin GPL ni nonfree.
2. Compilado para `arm64-v8a` con `clang 21` y `ndk-sysroot 30`; empaquetado
   como `libffprobe.so` / `libffmpeg.so` con `$ORIGIN` y alineación de 16 KB.
3. `analizar`, `extraer`, `convertir`, `crear` y las tareas con PID real
   activados; cada tarea se registra en `tareas/<id>/`.
4. Verificado con MP4 H.264/AAC y MP3 reales. El WebP resultante se comprobó
   con un FFmpeg independiente: `webp_anim`, 512×512, 15/1 fps; el OGG:
   `opus`, 48000 Hz, mono.

### Etapa 3 — Integración tipada con motores (pendiente)

- `TerminalBridge`: comandos de la CLI → interfaces Kotlin
  (`StickerEngine`, `VideoStickerEngine`, `AudioStickerEngine`,
  `MediaEngine`, `PackManager`, `DiagnosticEngine`).
- Sin dependencias circulares: la terminal depende de interfaces, no al revés.

### Etapa 4 — Baileys y WhatsApp (integrada en v2.60.0)

- Motor `node/whatsapp.mjs` sobre el Node.js empaquetado. El fuente vive en
  `tools/terminal/whatsapp.mjs` y el ZIP se regenera con
  `tools/package-whatsapp-runtime.sh`.
- `sticker whatsapp iniciar|estado|grupos|cerrar|enviar` en español.
- Vinculación como **dispositivo secundario** (QR o código de 8 caracteres):
  la sesión principal del teléfono no se cierra.
- Paneles visuales «COMANDOS» y «WHATSAPP» en la terminal, con el mismo
  lenguaje visual del panel. Los comandos sin parámetros se ejecutan (cian);
  los que necesitan ruta o destino se escriben en la consola (blanco).
- Botón `CTRL+C` y «Cancelar vinculación»: envían la interrupción real al PTY
  para detener el QR o una tarea sin cerrar la sesión.
- **Sound sticker nativo (v2.61.0)**: `sticker whatsapp enviar-audio` y
  `sticker whatsapp enviar-lote` publican el par WebP + OGG con el campo 134,
  sin ZIP. `sticker audio lote` asocia un audio distinto a cada sticker.
- Criterio estricto de audio nativo: el protocolo y el mensaje se verifican
  sin red (campo 134, WebP animado y `AudioMessage`), pero la recepción y
  reproducción como un único sticker con audio en **otro dispositivo** sigue
  pendiente. Hasta verificarla no se declara compatible; el envío real
  requiere vincular una cuenta y se informa de cualquier rechazo de WhatsApp.

### Etapa 4.1 — Textos y vinculación robusta (v2.61.6)

- **Extracción de textos**: `sticker texto extraer <archivo>` y
  `sticker texto lote <carpeta>` leen el ZIP por su directorio central y
  descomprimen con `zlib`, recorren los chunks RIFF/VP8X/ANMF/EXIF del WebP
  y extraen cadenas legibles del protobuf `.stk`. No modifican el original.
  Los packs reales de WhatsApp/Sticker.ly no traen `contents.json`: el nombre,
  el editor y los enlaces están en el JSON del chunk EXIF. La salida puede ser
  texto o JSON y guardarse con `--destino`.
- **Vinculación**: se consulta la versión real de WhatsApp Web con caché de
  24 h, se usa el perfil `Chrome (Ubuntu)`, se reconecta de forma acotada ante
  `restartRequired` (515), se guardan las credenciales antes de cerrar y se
  rechazan operaciones concurrentes con un archivo de bloqueo.
- **Código de 8 caracteres**: se solicita al recibir el primer QR, se guarda en
  `whatsapp/codigo.json`, se muestra como `ABCD-EFGH` y se refresca a los
  90 s. `sticker whatsapp estado` muestra el código pendiente y su edad. Un
  SIGINT lo marca como `cancelado`; nunca se declara una sesión vinculada sin
  `registered: true` y `creds.me.id`.
- **Ritmo y límites propios**: intervalo mínimo entre envíos (3 s por defecto,
  ajustable con `STICKER_WA_ESPERA_MS`) y cupo diario (200 por defecto,
  ajustable con `STICKER_WA_MAX_DIARIO`). No son reglas de WhatsApp: son una
  salvaguarda para no convertir una cuenta nueva en una fuente de mensajes
  masivos. Ningún método garantiza inmunidad frente a limitaciones.
- **Evidencia real**: `WhatsAppLinkTest` genera un QR real de 50 líneas con
  bloques (392 `▀`, 643 `▄`, 531 `█`), solicita códigos reales
  (`RCKC-JB2D`, `8ACD-4KSX` en dos ejecuciones) y comprueba que la cancelación
  deja `registered: false` y `sin-sesion`. `TextosCliTest` extrae nombre,
  editor, emojis, texto accesible, dimensiones y `sound-sha256` de un ZIP y un
  WebP construidos en el dispositivo.

### Etapa 4.2 — Sesiones, perfil, países y limpieza (v2.61.8)

- **Números de cualquier país**: `tools/terminal/paises.json` contiene los
  250 países y territorios ISO con nombre en español, ISO y prefijo. El mismo
  archivo se empaqueta en `node.zip` y en `assets/terminal/`, así que la
  interfaz y la CLI no pueden divergir. `normalizarTelefono()` acepta `+`,
  `00`, espacios, guiones y paréntesis; con `--pais` interpreta el número como
  local, quita el 0 de troncal y antepone el prefijo. Sin `--pais` exige un
  prefijo reconocido o `+`/`00`: nunca adivina. Reglas móviles: México
  `52 1…` y Argentina `54 9…`. `validar` muestra el E.164 sin red y `paises`
  lista el catálogo; un prefijo inexistente o un número de 8–15 dígitos
  inválido se rechazan antes de conectar.
- **Perfil del dispositivo**: `whatsapp/perfil.json` compartido por el panel y
  `sticker whatsapp perfil`. Presets WhatsApp Web, Android, Linux, Chrome y
  Ubuntu, más nombre/sistema personalizado. Se aplica en la siguiente
  vinculación; no se afirma renombrar uno ya vinculado.
- **LIMPIAR**: la orden `sticker whatsapp limpiar` limpia pantalla y restos
  (código pendiente, candado obsoleto, pausa sin dueño, credenciales
  incompletas, PID huérfano, conexión/estado de intentos fallidos y
  `node.tmp-*`), conserva una sesión `registered: true` y se niega si hay una
  operación viva. Los PIDs se validan contra `/proc/<pid>/cmdline` para no
  confundir un PID reciclado.
- **Varias sesiones PTY**: lista de `TerminalSession`, chips `S1`/`S2`… para
  alternar, `NUEVA SESIÓN` sin cerrar la anterior, `CERRAR` solo la actual y
  `SALIR`/✕ para la actividad. Cuadrícula 3×4 de botones con separación
  uniforme.
- **Pruebas aisladas**: `EntornoPrueba` crea un `STICKER_HOME` temporal con
  enlace al motor Node, y borra sin seguir enlaces simbólicos. Las pruebas de
  CLI y vinculación ya no tocan `whatsapp/auth` real ni matan el demonio de
  fondo. La suite tiene 153 pruebas y 5 omitidas (`WhatsAppFondoTest`)
  porque el almacén de prueba no tiene una cuenta vinculada; se ejecutan al
  vincular una. `WhatsAppLinkTest` pasa 12/12 y genera un código real sin
  `400`. En la última pasada completa, el juego
  `com.activision.callofduty.shooter` arrebató el primer plano y mató el
  proceso de la app durante algunas pruebas de UI; el fallo es del entorno,
  no del código.

### Etapa 4.3 — Reparación de la vinculación por código (v2.61.10)

- **Síntoma**: `sticker whatsapp iniciar --codigo …` imprimía un código de 8
  caracteres, pero WhatsApp mostraba «no se pudo vincular el dispositivo;
  comprueba que el número es correcto».
- **Auditoría comparativa**: en `f53e943` el socket usaba siempre
  `Browsers.ubuntu('Chrome')`; al añadir PERFIL (v2.61.8) pasó a usar
  `navegadorPerfil()`. El dispositivo tenía `perfil.json` con
  `Android (Android)`. Baileys envía ese valor como
  `companion_platform_display`; WhatsApp rechaza los identificadores no
  canónicos con `400 bad-request` y, aun así, `requestPairingCode()` devuelve
  un código (issue #2560 de Baileys). El código nace muerto.
- **Corrección**: `crearSocket(..., canonico)` usa `Chrome (Ubuntu)` solo para
  el flujo `--codigo`; el perfil sigue aplicándose al QR. El panel explica la
  diferencia. Si la conexión cierra con `400`, el código no se imprime ni se
  guarda, y no se reintenta con códigos inválidos. El margen de 1,5 s evita
  mostrar un código si el servidor ya rechazó el dispositivo.
- **Evidencia**: la prueba de regresión escribe un perfil `Android (Android)`,
  ejecuta una solicitud real y comprueba que el encabezado anuncia
  `Código: Chrome (Ubuntu)`; la prueba de código espera `CODIGO=`, verifica el
  formato `ABCD-EFGH`, que `codigo.json` coincide y que no hay `400`. La
  aceptación en el teléfono y la persistencia posterior siguen pendientes de
  una cuenta real; no se declaran resueltas sin esa prueba.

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

## 9. Pruebas ejecutadas (etapas 1 y 2)

```
NativeLibExecTest ............... 1/1   exec desde nativeLibraryDir
NativeLibOriginTest ............. 1/1   $ORIGIN resuelve dependencias
NodeRuntimeExecTest ............. 3/3   versión, ICU, crypto
CliExecutionModelTest ........... 2/2   script + función ENV
StickerCliTest .................. 14/14 ayuda, diagnóstico, errores, códigos
TerminalSessionPtyTest .......... 1/1   JNI + PTY + CLI completa
FfmpegStage2Test ................ 7/7   FFmpeg/FFprobe reales, WebP/OGG, tareas
WhatsAppCliTest ................. 6/6   motor Baileys, estado, validación, envío
TerminalPanelsTest .............. 1/1   comandos del panel documentados en la ayuda
SoundStickerCliTest ............. 10/10   campo 134, generación, lote, errores
TextosCliTest .................... 7/7    ZIP, WebP, EXIF, STK, lote, ayuda
WhatsAppLinkTest ................. 7/7    QR real, código, cancelación, estado
```

Suite completa: **125/125** en `emulator-5554` (0 omitidas, 0 fallidas).

Capturas: `terminal-01.png` (sesión), `terminal-02.png` (`sticker ayuda`),
`terminal-03.png` (reinicio de sesión), `terminal-font.png` (letra mayor),
paneles «COMANDOS» y «WHATSAPP» verificados en el dispositivo, y QR real
generado dentro de la app.

---

## 10. Riesgos abiertos

| Riesgo | Mitigación |
| --- | --- |
| Licencia GPLv3 de FFmpeg de Termux | Resuelto: FFmpeg propio LGPL-2.1+ |
| APK de 78 MB por ICU completo | Node con `small-icu` en etapa 5 |
| TLS del Node de Termux busca rutas de Termux | Almacén `tls/ca.pem` propio + `SSL_CERT_FILE` |
| Sesión de WhatsApp de un solo uso | Se guarda en el almacén privado; `cerrar` solo afecta a este dispositivo |
| Audio más corto que el vídeo (final mudo) | Resuelto: `apad` rellena con silencio hasta la duración real del WebP |
| `$ORIGIN` depende del enlace del lanzador | Verificado en dispositivo; se prueba en cada build |
| Renombrado de `.so` altera `DT_NEEDED` | Script de empaquetado con `patchelf` y verificación `readelf` |
| Páginas de 16 KB en Android 15+ | Recompilar libs con alineación de 16 KB antes de publicar |
| Termux sube `targetSdk` en el futuro | Se vendoriza una versión fija (v0.118.3) |
