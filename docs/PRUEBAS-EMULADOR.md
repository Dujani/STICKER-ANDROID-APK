# Pruebas instrumentadas en emulador

Workflow `.github/workflows/pruebas-emulador.yml` (GitHub Actions,
KVM, API 37.1 google_apis_ps16k x86_64, permisos `contents: read`,
sin secretos, acciones fijadas por SHA). Cada prueba corre en su
proceso (orquestador) con datos limpios; el runner deja el modo
ONLINE elegido, notificaciones concedidas y el consentimiento de
informes rechazado para que los diálogos de primer arranque no
tapen la UI ni salgan informes del emulador.

## Resultado de la primera ejecución completa

391 pruebas: 258 pasaron, 127 fallaron, 6 omitidas. Tras las
correcciones de esa corrida (crash de instalación limpia por modo
sin elegir, guarda JNI sin librería nativa, pruebas de
actualización y Android 17 corregidas, supuesto de ABI primaria y
entorno determinista), el subconjunto no nativo de 90 pruebas pasó
de 52 a 56 en verde. La suite aún no está en verde.

## Clasificación final (auditoría ARM64 / omitidas / entorno)

De las 391 pruebas, en el emulador x86_64 de CI:

- **Se ejecutan: 239.** Todo lo que no ejecuta binarios ARM64:
  lógica, UI Compose, MediaCodec/MediaMuxer del sistema (p. ej.
  `OpusEncoder`, `StickerTranscoder`, `AudioPairPipelineTest`,
  `MotorAudioDefinitivoTest`, `NombreAleatorioAudioPackTest`),
  `/system/bin/sh` con guiones sintéticos (`CliExecutionModelTest`)
  y las 2 de `WhatsAppFondoTest` que no necesitan sesión (abajo).
  Que se ejecuten no significa que pasen: los fallos de UI
  desactualizada y los posibles fallos reales de la lista de abajo
  siguen siendo fallos visibles, no omisiones.
- **Se omiten por ARM64: 148** en 26 clases con
  `EntornoPrueba.requiereArm64()` como primera línea del único
  `@Before` (el orden entre varios `@Before` no está garantizado;
  `TerminalBotonesTest` usa regla Compose vacía y lanza
  `TerminalActivity` tras la guarda, porque
  `createAndroidComposeRule` la lanzaría antes del `@Before`):
  Audio120Individual (4), AudioCentradoSerie (5),
  AudioQuintoDiagnostico (2), Centrado512Exportacion (7),
  DuracionExacta (1), EnvioResumenUi (1), FfmpegStage2 (7),
  MotorBench (1), NativeLibExec (1), NativeLibOrigin (1),
  NodeRuntimeExec (3), P0VideoReal (1), P1Correcciones (3),
  SoundStickerCli (12), SoundStickerSendFlow (15), StickerCli
  (14), TerminalBotones (16), TerminalPanels (1, añadida en esta
  auditoría: lanzaba `sticker.sh` → Node sin guarda),
  TerminalScriptManager (10), TerminalSessionPty (1), TextosCli
  (7), VideoReal120 (4), WebpOptimizer (2), WhatsAppCli (9),
  WhatsAppLink (12) y WhatsAppSegundoPlanoCli (8). Node, FFmpeg,
  el JNI de la terminal (`libtermux.so`) y la CLI de WhatsApp solo
  existen para arm64-v8a, el destino real; algunas clases de la
  lista ejercitan además la ruta completa de generación y su
  guarda es conservadora: no se retira sin una corrida que lo
  pruebe en la otra ABI. El puente de traducción del emulador
  anuncia arm64-v8a en SUPPORTED_ABIS, por eso el supuesto mira la
  ABI primaria. Auditado sin guarda a propósito:
  `UniversalMainUiTest.laFamiliaElegidaSeAplicaTambienEnLaTerminal`
  solo lee la tipografía de la vista; la creación de sesión PTY
  falla de forma controlada sin `libtermux.so` (guarda JNI) y la
  prueba puede pasar en x86_64.
- **Se omiten por sesión real: 4** de `WhatsAppFondoTest`
  (servicio en primer plano, proceso Node real, DETENER completo
  y pausa cooperativa). Exigen `whatsapp/auth/creds.json` con
  `registered=true` y, tras esa causa, también ARM64. No se
  simula una sesión ni se inventa un «conectado». Las otras 2 de
  la clase ya se ejecutan en CI sin sesión:
  `autoIniciarRespetaLaDesactivacion` (la desactivación expresa
  se registra antes de mirar la sesión; se comprueba
  `deseado=false` antes y después de `autoIniciar`) y
  `elEstadoViejoNoSeMuestraAlEmpezarDeNuevo` (solo archivos de
  estado).
- **Vídeo real ausente**: `P0VideoRealTest`, `DuracionExactaTest`
  y `VideoReal120Test` son sobre el vídeo real de Dujani
  (`/sdcard/Download/p0_gollum.mp4`, HE-AAC 44,1 kHz, no va al
  repo). Sustituirlo por sintético debilitaría la prueba, así que
  sin el archivo se omiten con causa exacta (`assumeTrue`), ya
  sea en ARM64 sin material o tras la guarda ARM64 en x86_64; con
  el archivo en el dispositivo se ejecutan como antes. La
  cobertura sintética equivalente ya existe en assets
  (`audio_segmentos_12x5/30x5.mp4`, `centrado_*_36s.mp4`).
  `P0RegresionTest.oggGranuleConPreSkipYValidadorEstricto` sí
  era convertible (solo MediaCodec): ahora usa el asset
  `audio_segmentos_12x5.mp4` y se ejecuta en CI; antes retornaba
  en silencio si faltaba el vídeo real (verde sin probar nada).
- **Red real**: FontDownload depende de Google Fonts; en CI la
  descarga fue rechazada (respuesta -1). Se deja fallando con el
  motivo real: convertir un rechazo del servidor en omisión
  ocultaría un fallo verdadero de la descarga.
- **Pruebas de UI desactualizadas** frente a la interfaz Compose
  actual (menús, textos, barras de progreso, tarjetas): fallan
  buscando nodos/campos que ya no existen. No son fallos de la
  app en el teléfono, pero quedan por actualizar una a una.
- **Posibles fallos reales por revisar**: LastStickerStore
  (par de audio resuelto como estático y audio perdido que no
  devuelve null), PackValidator (centrado/duración al rechazar),
  PackImporter (zip con menos de 3), ShareContract (nombre
  .wastickers con sufijo), FileNaming (sobrescritura) y
  BackgroundEngine (archivo de estado para la CLI). Quedan
  documentados aquí, no ocultos ni marcados como correctos.

## ¿Job ARM64 en CI? No añadido, causa exacta

No se añade un job ARM64 porque hoy no es viable de verdad sin
debilitar protecciones ni publicar un job roto sin verificar:

- Los runners ARM de GitHub (`ubuntu-24.04-arm`) no exponen
  `/dev/kvm` ni virtualización anidada, así que el emulador SDK
  no acelera ahí (la virtualización anidada queda en x86_64).
- Redroid ARM64 (imágenes Android 16) no necesita KVM, pero exige
  en el runner los módulos de kernel `binder_linux`/`ashmem_linux`
  (o memfd) cargables con `modprobe`, contenedor `--privileged`,
  imagen fijada por digest (no por etiqueta móvil) y ADB contra
  el contenedor. Nada de eso está verificado en el kernel del
  runner ARM de GitHub (si `linux-modules-extra` no casa con ese
  kernel, el contenedor muere al arrancar), Redroid no es la
  imagen google_apis_ps16k API 37.1 de la suite (sin servicios de
  Google, GPU por software) y `--privileged` amplía la superficie
  del job aunque se mantengan `contents: read` y sin secretos.

Alternativa honesta: ejecutar las 148 omitidas por ARM64 (y las 4
de sesión, con la cuenta vinculada) en un dispositivo ARM64 real
—el RedMagic, solo cuando Dujani lo autorice— o en un runner
ARM64 con KVM/binder verificado (self-hosted o proveedor con
virtualización anidada ARM). Antes de añadir el job habría que
probar en un spike manual: `modprobe binder_linux
devices="binder,hwbinder,vndbinder"` y `ashmem_linux` (o
`androidboot.use_memfd=true`), arranque de la imagen Redroid 16
fijada por digest, `adb connect` estable y una clase ARM64 en
verde; solo entonces, job manual con las mismas protecciones.

Nada de esto se ejecutó contra el teléfono de Dujani.

## Estado final 2.65.113 (2026-12-16)

Corrida completa final en emulador API 37.1:
https://github.com/Dujani/STICKER-ANDROID-APK/actions/runs/49777879337

- **392 pruebas: 239 pasaron, 0 fallaron, 153 omitidas.**
- Antes (2.65.112): 391 pruebas, 258 pasaron, 127 fallaron,
  6 omitidas. Las 127 fallidas quedaron corregidas o convertidas
  en omisión explícita con causa (ARM64/vídeo real/sesión); ninguna
  se ocultó con asserts vacíos.
- Omitidas por causa: binarios ARM64 (Node/FFmpeg/terminal) en
  emulador x86_64, 4 de WhatsAppFondoTest que exigen sesión real
  vinculada (las otras 2 de las 6 omitidas originales ahora se
  ejecutan sin sesión) y vídeo real ausente en CI. El detalle por
  clase está en el artefacto de la corrida.
- La clasificación anterior de este documento queda como historial:
  las pruebas de UI se actualizaron a la interfaz Compose actual,
  los posibles fallos reales se revisaron y corrigieron (entre
  otros LastStickerStore, PackValidator, BackgroundEngine,
  FontDownload/EnlaceSeguro, selector de destinatarios y plazo de
  drenaje AAC) y FontDownload ya no devuelve -1 ante fallos de red.
