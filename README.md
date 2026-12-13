# SoundStickerStudio

**SoundStickerStudio** · Aplicación Android para crear packs de stickers de imágenes y de vídeo/movimiento, añadirlos a WhatsApp y compartirlos con un chat o grupo.

- Versión actual: **2.65.5** (versionCode 144)
- APK: `app/build/outputs/apk/debug/app-debug.apk` (build más reciente)
- Compatible con Android 12–17 (API 31–37)
- Compilable desde Termux con Gradle + Kotlin + Jetpack Compose

Proyecto Android para RedMagic 10 Pro / Android 16 / ARM64, compatible con
Android 12–17 (API 31–36), compilable y depurable desde Termux con Gradle, Kotlin y Jetpack Compose.


## Cierre 2.65.3 · MIUIX real, navegación estable y envío múltiple

- **MIUIX real, no una tarjeta decorativa.** `Temas → Estilo de interfaz →
  MIUIX` abre `MiuixStyleActivity`, construida con `MiuixTheme`,
  `SmallTopAppBar`, `Scaffold`, `Card`, `Button`, `Switch`, `Slider`,
  `BasicComponent` e iconos Miuix (`top.yukonga.miuix.kmp:miuix:0.8.8`).
  Incluye activar/desactivar, vista previa en vivo, variantes cromáticas
  (tonal, vibrante, neutra, expresiva), color semilla, color dinámico,
  modo claro/oscuro, redondeo, opacidad, desenfoque, barra inferior,
  esquinas continuas y tamaño de controles.
- **Persistencia real.** Los ajustes MIUIX se guardan en DataStore
  (`miuix_settings`) y se materializan en `ThemeManager`, que sigue siendo
  el único motor de temas. Desactivar MIUIX restaura el estilo anterior
  (Material 3 o Liquid Glass) sin duplicar motores.
- **La navegación ya no se reinicia.** `applyThemeLive()` reconstruía la
  portada y cerraba los diálogos. Ahora cada sección se vuelve a inflar
  sobre la misma ventana (`refreshDialogContent`), así que aplicar tema,
  estilo, color o contorno mantiene al usuario en `TEMA → ESTILO DE
  INTERFAZ`, y `Atrás` sube exactamente un nivel. Volver de MIUIX reabre su
  submenú, nunca la portada. La lista de `Temas y fondos` conserva su
  posición con `rememberLazyListState`.
- **Envío múltiple con selector único.** Un solo selector con búsqueda,
  casillas, contactos y grupos combinados, contador, quitar selección y
  «ENVIAR A SELECCIONADOS». El backend `whatsapp enviar-seleccion` lee cada
  WebP/Ogg una vez, reutiliza los mismos buffers para todos los
  destinatarios, deduplica JIDs, envía en cola con ritmo y escribe el
  resultado individual por destinatario.
- **Evidencia de envío múltiple real.** Prueba ejecutada con un contacto y
  un grupo en la misma selección, dos stickers por destinatario (animado
  con audio de **10 s** y de **30 s**): 2/2 destinatarios correctos, 4/4
  mensajes aceptados, 0 fallos, audio Ogg/Opus 48 kHz mono reutilizado sin
  recodificar. Al tocar un sticker en el chat receptor, `dumpsys audio`
  confirma reproducción real de `com.whatsapp.w4b` (AudioTrack iniciado,
  mono 48 kHz).
- **Lotes de estrés regenerados.** `10 s × 30` y `30 s × 30` desde una
  fuente realmente animada (512×512, 15 fps, 900 s): 30/30 WebP animados
  por lote, duración de animación 9,999 s y 29,999 s, 30 audios únicos por
  lote, sin contaminación. Los nombres visibles se aplican antes de enviar
  (`Prueba 10 s`, `Prueba 30 s`) y el editor es `Laboratorio de stickers`.
- **Límite honesto.** WhatsApp no confirma reproducción; la app distingue
  aceptado por servidor, entregado y leído, y nunca afirma «reproducido»
  por un `messageId`. Los stickers de 20/30 s siguen siendo
  experimentales en el cliente.
- **Auditoría final.** El inventario completo de pedidos, su estado y las
  pruebas de esta ronda están en `AUDITORIA_FINAL_SOUNDSTICKERSTUDIO.md`:
  67/67 pruebas dirigidas, 1/1 de resumen en pantalla y un envío real de
  10 stickers de 30 s con 10 nombres distintos.
- **Release v2.65.3 publicado** en `Dujani/STICKER-ANDROID-APK` con
  `StickerWhatsappAndroid-2.65.3-debug.apk` (96 805 643 bytes). El `digest`
  de GitHub es `sha256:857b6122…0aa111`, idéntico al APK local.

## Cierre 2.65.2 · actualización real desde GitHub Releases

- **Release v2.65.2 estable** publicado en `Dujani/STICKER-ANDROID-APK` con
  el APK ARM64 adjunto (`StickerWhatsappAndroid-2.65.2-debug.apk`).
- **Actualización real completada desde la app.** Una instalación
  **2.65.1 / 140** en el NX789J (Android 16, ARM64) detectó el banner,
  descargó el APK a su caché con el SHA-256 del release, lo verificó y el
  instalador del sistema la actualizó a **2.65.2 / 141**. `firstInstallTime`
  no cambió (29-11-2026) y `lastUpdateTime` quedó en 11-12-2026 21:48:51,
  con `installerPackageName=com.google.android.packageinstaller`.
- **Datos conservados.** Tras actualizar siguieron presentes el modo
  `online`, el almacén `whatsapp_identidad`, la sesión de WhatsApp y los
  archivos de trabajo; no se desinstaló ni se borró nada.
- **Sin tokens en la app.** La consulta usa la API pública de Releases; el
  SHA-256 lo publica GitHub como `digest` del asset y se contrasta con el
  archivo descargado antes de abrir el instalador.
- **APK 2.65.2 / 141** · SHA-256
  `f3df33abd69f4b8b23156cb993e9a4ab3e0afefde850ebe6a0f6534511292681`.
  Detalle en `docs/AUDITORIA-SOUND-STICKER-2.65.1.md`, sección 11.

## Cierre 2.65.1 · audio de sticker reproducible: Ogg conforme

- **Causa raíz confirmada.** El WebP, el EXIF y el protobuf del campo 134 eran
  correctos. El reproductor de WhatsApp rechazaba el contenedor Ogg que
  escribía `MediaMuxer`: la primera página de audio tenía granule `0` y no
  existía página EOS, aunque Android y FFmpeg sí lo decodificaban.
- **Corrección real.** Se conserva `MediaCodec` para codificar Opus y se
  sustituye solo el *muxing* por `OggOpusWriter` (RFC 3533/7845): OpusHead
  mono 48 kHz, OpusTags, CRC-32, 50 paquetes por página, granule acumulado y
  EOS final. Bitrate 32 kbps mono, como la referencia que ya reproducía.
- **Validación previa estricta.** `OggOpusValidator` comprueba CRC, granule,
  OpusHead/OpusTags, primera página de audio y EOS. Se aplica al codificar,
  al integrar cada par del pack, al enviar desde la app y en `enviar-audio` /
  `enviar-lote`. Un sticker sin audio válido se reporta y no se envía.
- **Etapas explícitas.** La terminal distingue GENERADO, AUDIO VÁLIDO,
  INTEGRADO, ENVIADO, RECIBIDO y REPRODUCIDO; el informe del pack escribe
  `AUDIO_VALIDO`, `eos`, `paquetes`, duración y `INTEGRADO_EXIF` por sticker.
- **Evidencia real.** El Ogg de `MediaMuxer` reproduce el error «No se pudo
  reproducir el sonido del sticker»; el nuevo Ogg, con el mismo WebP,
  reproduce audio. Lotes reales de **1, 2, 3, 5 y 10** stickers y entradas
  **MP3, WAV, Ogg/Vorbis y Ogg/Opus** se reprodujeron en WhatsApp Business
  (cuenta distinta de la emisora, mismo dispositivo): 10/10, 7/7 y 4/4
  `AudioTrack` mono de 48 kHz sin diálogo de error.
- **Límite honesto.** No hay un segundo dispositivo físico: la reproducción
  se midió en la cuenta Business del mismo teléfono. El chat propio con
  ráfagas puede mostrar «Esperando mensaje» por sesiones del dispositivo
  vinculado; no se usa para afirmar reproducción.
- **Validación previa verificada.** `AudioProbe` ya no decide solo: en
  codificación, integración, ZIP, STK, terminal y envío final se exige
  `OggOpusValidator`/`validateOggOpus`. El Ogg real de `MediaMuxer` se
  rechaza por granule 0; los pares nuevos y los 4 formatos se aceptan.
- **Sesión del chat propio.** Se retiró el temporal vacío (0 vacíos, 0
  corruptos). Los 579 Bad MAC son históricos: un envío nuevo y un mensaje
  entrante real no generaron ninguno y la auditoría pasó a «descifrado
  funcional correcto». Los «Esperando mensaje» antiguos no se recuperan
  retroactivamente; no se usan como prueba.
- `AudioPairPipelineTest` **11/11** y suite dirigida **59/59**. APK
  **2.65.1 / 140** · SHA-256
  `5e4f2ed029346a2c3f8eea55d4ca072488aac6ca39309396f34a8a581dfe0da4`.
  Detalle en `docs/AUDITORIA-SOUND-STICKER-2.65.1.md`.

## Novedades 2.65.1 · identidad, modo offline/online y actualizaciones

- **Identidad de WhatsApp centralizada.** Terminal → WhatsApp → **Elegir
  perfil** administra la identidad que se envía al vincular: crear, editar,
  duplicar, eliminar, usar, marcar predeterminada y restaurar presets.
  Incluye vista previa, plataforma (`ubuntu`, `windows`, `macOS`, `android`,
  `baileys`), aplicación y versión. La fuente de verdad es DataStore; cada
  cambio materializa `perfil.json` de forma atómica para el motor Node.
- **Tres estados separados.** `sticker whatsapp estado` muestra la identidad
  **configurada**, la **enviada** en la última vinculación (`identidad.json`)
  y aclara que la **confirmada** solo se ve en el teléfono → Dispositivos
  vinculados. No se presenta una como si fuera la otra.
- **QR y código.** El QR usa exactamente la identidad elegida. El código de 8
  caracteres conserva `Chrome (Ubuntu)`, porque WhatsApp rechazó con
  `400 bad-request` identidades no estándar por ese canal; la limitación se
  explica en la pantalla y no se oculta.
- **MODO OFFLINE COMPLETO / ONLINE COMPLETO.** Asistente en el primer
  arranque y selector permanente en la cabecera. Offline mantiene **todos**
  los motores locales y la misma calidad (vídeo, recorte, WebP animado,
  Ogg/Opus, validadores, packs, ZIP, galería); solo vincular/enviar por
  WhatsApp y buscar actualizaciones se marcan como «REQUIERE CONEXIÓN A
  INTERNET». Cambiar de modo conserva sesión, perfiles, packs y ajustes; no
  crea motores ni almacenes duplicados.
- **Actualizaciones desde GitHub Releases.** Repositorio público
  `Dujani/STICKER-ANDROID-APK`, sin tokens. Solo versiones estables más nuevas
  que la instalada; banner con notas, tamaño y fecha; descarga el APK
  compatible con la arquitectura y verifica **SHA-256 publicado por GitHub**,
  **firma idéntica**, paquete, `versionCode` superior y espacio libre antes de
  abrir el instalador. La actualización es normal: conserva los datos.
- **Comprobado contra el release real v2.50.0.** Su APK descargado tiene el
  SHA-256 `60b01173…b3d9b` que anuncia GitHub, pertenece a
  `com.dujani.soundsticker` y está firmado con el mismo certificado que la app
  instalada (`CN=Android Debug`, SHA-256
  `c6d575eee6eb56ffe6d8cb3d36ffee38fc86af9bcbbe50e3935c1e80365727da`).
- **Ronda final de audio 1/2/3/5/10.** 21 stickers enviados en lotes de 1, 2,
  3, 5 y 10: **21/21 integrados, validados y entregados**, 0 fallos. La cuenta
  Business descargó los **10 WebP únicos**; los toques en el receptor crearon
  `AudioTrack` nuevos de **48 kHz mono, 5,1–5,2 s**, incluido el lote de 3.
  Sigue siendo el mismo teléfono con dos cuentas, no un segundo dispositivo
  físico, y Meta puede desactivar la reproducción por despliegue.


## Cierre 2.65.0 · contorno global 0–10, icono único y motor por lotes

- **«Reenviar último sticker» junto al MP4.** La función queda inmediatamente
  debajo de «Crear vídeo MP4 512x512», que a su vez está justo debajo de
  «Centrar fotograma / vídeo». Conserva identificador, listener, tamaño y
  diseño; no se duplica ni se crea un motor de envío nuevo.
- **Descripción «Vídeo MP4 con audio» retirada.** Solo desaparece esa
  descripción. El interruptor de repetición, la barra de progreso, los motores
  de audio y la creación del MP4 siguen intactos.
- **«Temas» con el contorno global.** El acceso usa `buttonContour`, el mismo
  constructor animado que los demás botones: color derivado del tema activo,
  actualización al cambiar de tema y sin colores fijos. No cambia su tamaño,
  posición ni icono.
- **Grosor del contorno 0–10.** Nuevo control dentro de
  «Temas → Contornos globales», con valor numérico, pasos enteros y atajos
  0/1/2/5/10. Se guarda en DataStore (`grosor_contorno`, por defecto 2) y se
  aplica a todos los contornos de vistas y Compose. `0` no dibuja ninguna
  línea; `1` es el mínimo y `10` el máximo. La intensidad 0–100 sigue
  controlando el brillo; cualquiera de los dos controles a 0 oculta el trazo.
- **Un solo icono animado.** La cabecera Compose (`LabHeader`) y la pantalla
  de Información reutilizan exactamente `EqualizerView` en modo neón, la misma
  implementación y el mismo movimiento que la cabecera principal. No hay
  variantes estáticas ni animaciones paralelas; el ciclo de vida lo detiene al
  ocultarse.
- **Motor por lotes.** La selección de fotogramas abre un único
  `MediaMetadataRetriever` para todos los tiempos pedidos y reutiliza el
  primer fotograma ya extraído como portada. La compresión WebP se hace en
  memoria con búsqueda binaria de la máxima calidad que respeta el límite y se
  escribe una sola vez por sticker. Se mantienen el límite de tamaño, la
  calidad, el progreso real 0–100 y la sincronización de audio existentes.
- **Sin cambios ajenos.** No se modifican los ajustes multimedia, los motores
  de audio/MP4, los nombres, las posiciones ni los diseños de elementos no
  mencionados.

#### Evidencia medida (Android 16 / API 36, dispositivo real NX789J)

- **123 pruebas instrumentadas · 0 fallos.** 49 de apariencia, limpieza,
  reenvío, icono y tipografía; 9 de audio y banco de fotogramas; 20 de
  sincronización audio/animación y flujo de envío; 28 de integridad WebP,
  packs y progreso; 17 de tema, humo y tipografía universal.
- **Extracción por lotes.** Sobre un vídeo real de 6 s y 6 fotogramas:
  **596 ms** abriendo el vídeo por fotograma y para la portada, frente a
  **527 ms** con un solo `MediaMetadataRetriever` y portada reutilizada.
  Ahorro medido: **69 ms (1,13×)**; el tiempo exacto depende del códec y del
  dispositivo.
- **Sincronización de audio.** `AudioPairPipelineTest` **8/8**: Opus 48 kHz
  mono, duración completa, relleno de silencio sin truncar, rechazo cuando el
  segmento empieza después del audio y sobrescritura sin acumular. El test de
  alineación de `FfmpegStage2Test` confirma que el par WebP/Opus conserva la
  misma duración que la animación.
- **Integridad del sticker.** `AnimatedQualityTest` **5/5**,
  `PackValidatorTest` **7/7**, `WebpOptimizerTest` **2/2**,
  `PackImporterTest` **4/4** y `PackTypeDetectorTest` **3/3**: 512×512,
  cabeceras WebP válidas, límites de tamaño respetados (estático ≤ 99 000 B;
  animado ≤ 510 976 B) y máxima calidad que cabe.
- **Contornos persistentes.** `AppearanceTest` confirma que el grosor 7 se
  relee de DataStore, que 0 elimina el trazo y que 1/10 se aplican igual a
  todos los elementos. `LabCleanupUiTest` confirma que «TEMAS» usa el
  `GlowingBorderDrawable` global y `ThemePresetUiTest` que la cabecera Compose
  reutiliza el `EqualizerView` neón con el mismo contenido accesible.
- **Compatibilidad.** Los flujos de `SoundStickerSendFlowTest` **13/13**
  conservan audio y movimiento, exigen `messageId` real y no fingen entrega.
  La recepción en un segundo dispositivo y el envío real por WhatsApp/Baileys
  siguen dependiendo de una cuenta vinculada y un receptor externo, por lo que
  no se declaran verificados aquí.
- APK **2.65.0 / 139** · SHA-256
  `c549d1724e9af3a037be2476225213b329c39348f3c95403e32f5a21091d575c`.

## Cierre 2.64.1 · limpieza selectiva y reenvío persistente

- **Retiradas definitivas del Laboratorio.** Desaparecen por completo «Enviar»
  y su descripción «Enviar · elige cualquier chat o grupo», «Sticker sin
  audio», «Stickers con fotogramas» con «Preparar para compartir», «Escuchar
  audio», y el botón pequeño «Centrar» con su miniatura de 72×72 dp. No queda
  espacio vacío: las filas conservan solo sus elementos propios. Las funciones
  internas compartidas (`preparePack`, `createAnimatedPack`, `playSticker`,
  `sharePackToChat`, `showCropEditor`) siguen disponibles para el resto de
  controles y flujos de envío.
- **Tipografía uniforme.** «Repetir vídeo corto» usa la misma etiqueta
  `UiText.DESCRIPCION`, tamaño (`descripcionesSp`), familia, peso y escala que
  las demás descripciones; su texto y su posición no cambian.
- **MP4 renombrado y reubicado.** «Crear vídeo MP4» pasa a «Crear vídeo MP4
  512x512» y se muestra inmediatamente debajo de «Centrar fotograma / vídeo»,
  con el mismo diseño, márgenes, listener y clave de tema (`modevideo`).
- **Reenvío real y persistente.** `LastStickerStore` guarda el último sticker
  creado y validado (estático, animado o con audio) con su pack, WebP, par
  Ogg/Opus y medio de origen. La referencia se escribe solo después de
  comprobar que el archivo existe, se puede leer y tiene cabecera válida; al
  resolver se verifica de nuevo y sobrevive a reinicios. Si el último sticker
  era de audio y su par ya no es válido, no se degrada a un WebP silencioso:
  se informa y no se envía nada. El botón abre los menús existentes
  (`PackSendController` para pack/sticker individual/ZIP/.STK/WebP y el flujo
  de audio de WhatsApp/Baileys), sin duplicar el motor de envío ni afirmar
  éxito sin confirmación.

#### Evidencia medida (Android 16 / API 36, dispositivo real)

- `LabCleanupUiTest` **6/6** y `LastStickerStoreTest` **5/5** sobre el APK
  2.64.1: las funciones retiradas no existen, «CENTRAR FOTOGRAMA / VÍDEO» y
  «CREAR VÍDEO MP4 512x512» son consecutivos, el reenvío abre el diálogo real
  de mecanismos/destinos con un sticker creado en el dispositivo, y la
  referencia de audio real (WebP+Ogg con hash EXIF) persiste y se rechaza si
  el par desaparece.
- `UniversalMainUiTest` **2/2**, `PlayerControlsTest` **1/1** y
  `ThemePresetUiTest` **5/5** sin regresiones de tipografía, reproductor ni
  pantalla de temas.
- APK **2.64.1 / 138** · SHA-256
  `7a0112b13095c125fb1a55bab056f789dc54ac15285d6f1a5548203367c7473b`.

## Cierre 2.64.0 · tipografía universal, icono neón y tema total

- **Tipografía universal sin excepciones.** Familia, peso, estilo, ancho
  (normal/condensada/expandida) y tamaño se publican desde un único proveedor
  (`AppTypographyScope`): `MaterialTheme`, `LocalTextStyle` y `Typography` en
  Compose; un solo `escalar` en Views, que también fija `textScaleX`. Se
  eliminaron los 38 `FontFamily.Monospace` fijos de las pantallas Compose y los
  `Typeface.MONOSPACE` de la interfaz Java. El «Laboratorio de Sticker» ya no
  es una excepción: `UiText.LAB` se conserva solo por compatibilidad.
- **Tamaño que alcanza todo.** Los 84 tamaños/alturas de línea explícitos de
  Compose pasan por `fsp()` (escala global), los estilos Material 3 se
  multiplican por la misma escala y la terminal ajusta su `Paint` con
  `AppearanceStore.fuenteActual` y la escala global. `UniversalMainUiTest`
  recorre la pantalla principal real en 9/16/24 sp y comprueba familia, tamaño,
  proporción y ausencia de elipsis en cada `TextView`.
- **Dos controles independientes.** TEMAS → TIPOGRAFÍA incorpora «Tamaño de
  funciones principales» (8–24 sp, base 12) y «Tamaño de descripciones»
  (7–20 sp, base 10), cada uno con valor numérico, deslizador y restablecer.
  Se guardan en DataStore (`tamano_funciones`, `tamano_descripciones`), se
  combinan multiplicando por la escala global y se aplican a las etiquetas
  `UiText.FUNCION`/`UiText.DESCRIPCION` y a `LabAction`/descripciones Compose.
- **Icono neón multicolor.** `EqualizerView` gana un modo neón usado solo por la
  cabecera de `MainActivity`: cinco barras y el punto cambian de color de forma
  aleatoria e independiente dentro de una paleta neón (cian, azul, violeta,
  morado, magenta, rosa, verde, turquesa, naranja y amarillo fluorescente),
  con interpolación suave y doble halo. La geometría, el tamaño y el movimiento
  vertical no cambian; con animaciones reducidas se muestra la paleta estática.
- **Laboratorio depurado.** Se eliminaron por completo «Portada del sticker»,
  «Añadir sticker», «Añadir pack», «Añadir pack animado», «Movimiento webp
  animado sin audio» y «Agregar a whatsapp», junto con sus vistas, campos,
  listeners y estados exclusivos. «Crear vídeo MP4», «Escuchar audio» y
  «Reenviar último sticker» quedan consecutivos en ENTREGA, con el MP4 y el
  audio inmediatamente encima del reenvío e independientes entre sí. La vista
  previa y su pie desaparecen; la selección múltiple de fotogramas y el envío
  compartido se conservan.
- **Tema al 100 %.** `esquemaTema()` deriva un `ColorScheme` Material 3 del
  `ThemeManager` en cada modo (personalizado, AMOLED, You, claro, oscuro) y
  `LabTheme` lo conserva al anidarse. `ThemeManager.cambio` invalida la paleta
  Compose al instante; al volver de TEMAS, `MainActivity` reconstruye su
  interfaz en vivo (`applyThemeLive`), sin reiniciar. Las barras del sistema,
  Shizuku, los editores de recorte, los diálogos, la terminal y los controles
  usan la paleta activa; los textos sobre acento eligen blanco o negro según
  contraste.

#### Evidencia medida (Android 16 / API 36)

- `AppearanceTest` **11/11**, `UniversalTypographyTest` **2/2**,
  `UniversalThemeTest` **3/3**, `NeonHeaderIconTest` **2/2**,
  `UniversalMainUiTest` **2/2** y `LabCleanupUiTest` **5/5** sobre el APK
  2.64.0.
- `LabCleanupUiTest` recorre la pantalla principal real: las seis funciones
  retiradas no existen en la jerarquía visible, «CREAR VÍDEO MP4» y «ESCUCHAR
  AUDIO» son consecutivos e inmediatamente anteriores a «REENVIAR ÚLTIMO
  STICKER», cada uno conserva su propio manejador y estado, «INFORMACION» usa
  el mismo `RippleDrawable`/tipografía que «ENVIAR» y cambia de color en vivo
  al pasar de tema claro a oscuro sin perder la navegación a `DashboardActivity`.
- Suite instrumentada completa sobre el APK 2.64.0: **298 pruebas · 0 fallos ·
  0 omitidas** (1.088 s ≈ 18 min).
- `UniversalMainUiTest` comprueba la interfaz principal completa en los tres
  tamaños extremos: ninguna vista visible queda con elipsis, todas usan el
  mismo `Typeface` y el mismo ancho (`textScaleX`), y las
  funciones/descripciones conservan su tamaño uniforme e independiente.
- `UniversalTypographyTest` verifica además que la variante
  normal/condensada/expandida se publica en `MaterialTheme` y en
  `LocalTextStyle`, por lo que alcanza también los campos de texto.
- `NeonHeaderIconTest` dibuja el icono real en un bitmap: las cinco barras
  tienen colores distintos y brillantes, cada una pinta su halo y el modo
  normal sigue usando el degradado del tema.
- `UniversalThemeTest` recorre los cinco modos y verifica que
  `primary/background/surface/onBackground/onSurfaceVariant/error/tertiary`
  coinciden con la paleta real y que el texto sobre el acento contrasta.
- APK **2.64.0 / 137** · SHA-256 `4125b966b1a62e49aa8c9c314eaddab521c8b7cb5bb1699a7155603490272362`.

## Cierre 2.63.11 · audio real por sticker y apariencia global

- **Un par WebP + Ogg por sticker.** El pack animado ya no comparte un único
  audio: cada segmento toma su propio tramo del vídeo y genera
  `sound_sticker_N.webp` + `sound_sticker_N.ogg` con su hash en el EXIF
  `0x5741`. El manifiesto del ZIP declara todos los pares en
  `sound_stickers`. Se probaron **1, 3, 5 y 10 stickers**, duraciones mixtas
  (2×10 s + 1×5 s) y un vídeo con audio más corto que la imagen.
- **Política explícita de desajuste de duración.** El audio se recorta si es
  más largo y se completa con **silencio** si termina antes que la animación;
  un segmento que empieza después del final del audio no se declara válido y
  el estado final es `VALIDACIÓN_INCOMPLETA` (nunca un falso positivo).
- **Búsqueda correcta con `seekTo`.** El codificador alimenta el decodificador
  desde el fotograma clave anterior y descarta el PCM previo al corte; antes se
  descartaban paquetes de entrada y los stickers 2+ podían quedar sin audio.
- **Hash EXIF parseado como JSON.** `org.json` escapa `/` como `\/`; comparar
  la cadena cruda marcaba como inválidos los hashes que contenían `/`.
  `sha256Declarado` ahora lee el objeto JSON real y coincide con el Ogg.
- **Envío por lote con los pares validados.** Si el pack tiene más de un par,
  el guion usa `sticker whatsapp enviar-lote --destino <carpeta>` y emite un
  `audioStickerMessage` por WebP+Ogg, sin recodificar el vídeo ni reutilizar un
  audio ajeno.
- **Tipografía global escalada** en `MainActivity`, `DashboardActivity`,
  `ShizukuActivity`, pantallas Compose y diálogos, con el catálogo de más de
  1000 familias. El tamaño y la familia persisten en DataStore y se aplican al
  volver de TEMAS → TIPOGRAFÍA sin reiniciar. No hay excepciones: el
  «Laboratorio de Sticker» y la terminal también heredan la familia y los
  tamaños globales.
- **Contornos 0–100 en todas las pantallas Compose**: los bordes directos de
  MP4, duración de origen, buscador, temas y terminal usan `labBorder`, de modo
  que 0 los oculta por completo y 100 aplica el máximo sin cambiar de pantalla.
- **Fila única del reproductor**: «-5 s», «Reproducir», «Pausar» y «+5 s»
  comparten ancho, alto, separación y área táctil; el comportamiento no cambió.
- **Historial sin botones superiores**: solo existen las entradas
  «Deshacer cambios» y «Rehacer cambios» del menú, con pila completa,
  invalidación de ramas y estados deshabilitados.
- **Estados honestos en el flujo real**: `PROCESANDO_MOVIMIENTO`,
  `PROCESANDO_AUDIO`, `INTEGRANDO_AUDIO`, `VALIDANDO_MULTIMEDIA`,
  `VALIDANDO_MENSAJE`, `LISTO_PARA_ENVIAR`, `ENVIANDO`, `ENVIADO`, `ERROR` y
  `VALIDACIÓN_INCOMPLETA`. Un pack solo llega a `LISTO_PARA_ENVIAR` cuando
  todos sus pares pasaron la validación; si falta uno, se queda en
  `VALIDACIÓN_INCOMPLETA` y no se afirma un envío correcto.
- **Reintentos limpios**: antes de regenerar el audio de un pack se borran los
  pares `sound_sticker_*.webp/.ogg` de la ejecución anterior, de modo que un
  fallo actual nunca reutiliza ni envía el audio viejo.
- **Contornos también en diálogos y paneles Java**: `DashboardActivity`,
  `DashboardTheme`, `DebugActivity`, los diálogos de `MainActivity` y el panel
  de `PackSendController` usan `OutlineIntensity`, y los diálogos escalan con
  la tipografía global (`AppearanceStore.escalar`).

#### Evidencia medida (Android 16 / API 36)

- `AudioPairPipelineTest`: **8/8** (plan 1/3/5/10, mixtas, Opus 48 kHz mono,
  relleno de silencio, segmento sin audio, reintento y hash EXIF con `/`).
- `AppearanceTest` **9/9**, `ThemePresetUiTest` **5/5**,
  `EditingDirectivesTest` **14/14**, `CropSettingsTest` **9/9**,
  `StickerProgressTest` **7/7**, `PlayerControlsTest` **1/1**,
  `SoundStickerSendFlowTest` **13/13**, `SoundStickerCliTest` **12/12**.
- Packs reales: **1/1**, **3/3**, **5/5**, **10/10** y mixto **3/3** pares
  validados con `progress=100`; el pack con audio corto también **3/3** por la
  política de silencio.
- ZIP `STK_PK-2026-12-08-WA0043.zip` (build final): 3
  `sound_sticker_N.webp` + 3 `sound_sticker_N.ogg`; FFprobe confirma
  **Opus 48 000 Hz, mono, 5,02 s** en cada uno, los tres Ogg tienen SHA-256
  distintos (no hay reutilización) y el hash declarado en el EXIF de cada WebP
  coincide en Base64 con su propio Ogg.
- APK **2.63.11 / 136** · SHA-256
  `762c90a335337cfe48d054054fd42aaa28049546108bab266b7df12ef050a911`.

#### Limitaciones verificadas

- La recepción y la reproducción en un **segundo dispositivo** siguen sin
  poder comprobarse desde este entorno: no hay receptor externo. La app no
  declara «recibido» ni «reproducido» sin recibo real de WhatsApp.
- El modo nativo (`audioStickerMessage`, campo 134) depende de que Meta lo
  tenga habilitado en el receptor; el modo separado (sticker + nota de voz)
  sigue siendo la entrega garantizada.
- Logcat no es legible en este equipo; la evidencia se obtiene de archivos
  internos, `dumpsys`, `ApplicationExitInfo`, informes propios y FFprobe.

## Novedades 2.63.9 · interfaz de cinco secciones

- Pantalla principal reorganizada en **CREAR STICKERS**, **AÑADIR A WHATSAPP**,
  **PREPARAR PACKS**, **ENTREGA** y **ARCHIVOS Y HERRAMIENTAS**.
- Renombrados solicitados: `CREAR VÍDEO MP4`, `REPETIR VÍDEO CORTO`,
  `ESCUCHAR AUDIO`, `AÑADIR STICKER`, `AÑADIR PACK`, `AÑADIR PACK ANIMADO`,
  `STICKERS CON FOTOGRAMAS`, `STICKER SIN AUDIO`, `STICKER CON AUDIO`,
  `OPTIMIZAR STICKERS`, `REENVIAR ÚLTIMO STICKER`, `ENVIAR`,
  `BUSCAR PACKS ZIP / STK`, `ARCHIVOS CREADOS` y `TERMINAL`.
- El reproductor de **ENTREGA** pasa de 300 dp a **180 dp** de alto (40 % menos)
  y añade pausa/reanudación en el mismo botón.
- Bordes con color animado continuo, con una fase nueva en cada apertura y
  pausa automática al salir de primer plano.
- Toda la tipografía visible en MAYÚSCULAS (diálogos, avisos, progreso y
  errores), conservando el nombre oficial **SoundStickerStudio**.
- Fondos automáticos por fecha, hemisferio y región; elegir un fondo a mano
  desactiva la temporada automática para respetar la selección manual.

### Cierre 2.63.10 · validación final

- El fondo animado respeta «reducir movimiento» aunque el ajuste cambie con la
  app ya abierta; al desactivarlo se pausa sin reiniciar la pantalla.
- El runner instrumentado pausa el bucle del fondo durante las pruebas para que
  Compose alcance el estado inactivo. No modifica ajustes del sistema ni la app
  instalada.
- `WhatsAppSegundoPlanoCliTest` parte de un servicio detenido, de modo que el
  resultado no depende del orden de ejecución de las pruebas.
- Suite final en el dispositivo: **226 pruebas · 223 ejecutadas · 3 omitidas ·
  0 fallos**, en dos pasadas consecutivas.
- APK **2.63.10 / 135** · SHA-256
  `762450be904dc07f7a82485b736e9021309a1600ec1b375458ce167daf8e6e72`.

### Directivas de edición, progreso y acabado (2026-12-08)

- **Deshacer / rehacer universal** con instantáneas completas
  (`EditHistory`): vídeo de origen, duración, fragmento, encuadre del vídeo,
  claves de seguimiento, encuadre de cada fotograma, fotogramas existentes,
  duraciones de movimiento, duración de segmento y modo activo. Los arrastres
  del visor se agrupan en una sola entrada (`beginEditDrag`/`commitEditDrag`).
  No hay botones ni contadores superiores: solo las entradas «Deshacer cambios»
  y «Rehacer cambios» del menú, que reflejan su disponibilidad real. Las claves
  manuales viven en `videoTrack` y no se mezclan con ningún seguimiento
  automático.
- **«Centrar imagen» único**: el menú del fotograma contiene exactamente una
  entrada `Centrar imagen`; el editor se abre como `CENTRAR IMAGEN · 512×512` y
  el vídeo como `CENTRAR VÍDEO · 512×512`.
- **Recuadro de referencia real de 512×512**: `CropEditorView.stickerRect()`
  devuelve el mismo cuadrado entero que se dibuja sobre el fotograma completo y
  que se exporta. Ancho y alto comparten un único lado redondeado, por lo que no
  hay diferencias de 1 px. Arrastrar mueve el encuadre en vivo, el zoom se
  conserva y la edición se registra en el historial.
- **Tipografía funcional centralizada** en `UiText`: tamaño `12 sp`, familia
  `sans-serif-medium` y peso `BOLD` para botones, opciones, menús, filas
  pulsables y controles. Los títulos e informes conservan su jerarquía.
- **Icono de cabecera idéntico al de «Información»**: se reutiliza la misma
  clase `EqualizerView` (misma animación, colores y punto dorado) dentro del
  contenedor de 48 dp que ya existía, sin mover ni redimensionar la cabecera.
- **Una sola barra de progreso**, la horizontal bajo «REPETIR VÍDEO CORTO».
  `StickerProgress` recibe el avance real de MP4, pack de imágenes, pack
  animado y pack con audio; el porcentaje es monotónico, ponderado por etapas y
  solo llega a 100 cuando el archivo o pack ya se validó. Una operación nueva
  reinicia la barra; un error conserva el último porcentaje real y muestra el
  motivo. Las barras indeterminadas de creación, envío y «Información» se
  retiraron para que no exista un segundo indicador.
- **Contornos propios en «Enviar pack»**: cada opción, submenú y fila de
  selección usa un contorno redondeado visible con estados normal, pulsado,
  seleccionado y deshabilitado, adaptado a los colores del tema.
- **«Sonido de sticker experimental» sin cierres**: la casilla solo lee y
  escribe un booleano en `SharedPreferences` (`ExperimentalAudio`), sin
  inicializar FFmpeg, Baileys ni reproductores. Alternarla 20 veces seguidas,
  persistirla y volver a leerla no lanza; la creación real de un pack animado
  con audio se validó de extremo a extremo.

#### Evidencia medida en dispositivo (Android 16 / API 36, 1216×2688)

- Clases de aceptación `MotionTrackTest`, `EditHistoryTest`,
  `StickerProgressTest`, `ExperimentalAudioTest`, `UiTextTest` y
  `EditingDirectivesTest`: **34/34 correctas** sobre el APK definitivo.
- Suite instrumentada completa sobre ese mismo APK: **258 pruebas · 0 fallos ·
  0 omitidas** (1.627 s ≈ 27 min, con el emulador bajo contención térmica).
- Pack de imágenes real (`static_pack_test`): progreso **100 ·
  PACK DE IMÁGENES VALIDADO**, 4 WebP de 512×512 entre 30 KB y 57 KB.
- Pack animado con audio (`audio_pack_test`): progreso **100 · PACK CON AUDIO
  VALIDADO**, 4 WebP animados de 512×512 entre 410 KB y 426 KB y ZIP
  `STK_PK-2026-12-07-WA0029.zip` de 4,6 MB con Ogg/Opus.
- APK de trabajo (debug): `2.64.0 / 137`, SHA-256 `4125b966b1a62e49aa8c9c314eaddab521c8b7cb5bb1699a7155603490272362`.

### Auditoría de WhatsApp y panel real (2026-12-07, runtime 55)

- **Credenciales atómicas**: `wa-auth.mjs` escribe con `fsync` + `rename`,
  candado entre procesos `.escritura.lock` y conserva los archivos corruptos en
  `whatsapp/corruptos/`. La auditoría real leyó 16.860 archivos (2,5 MB):
  1.664 sesiones, 315 claves de emisor, 19 app-state, 0 corruptos, 0 vacíos.
- **Propiedad exclusiva del socket**: `whatsapp/socket.owner` guarda pid y rol;
  el fondo lo libera antes de confirmar la pausa y la CLI falla si no lo
  obtiene. La auditoría ya no retira el propietario (compara `/data/data` y
  `/data/user/0` correctamente).
- **Bad MAC**: hay 5.230 eventos en registros heredados
  (`fondo.anterior.log` 3.684 y `fondo.log` 1.546) sin hora. `cripto.log`
  registra los nuevos con hora y no contiene ninguno desde que se activó. En la
  ejecución con el fondo descifrando 2 mensajes, `DESCIFRADO_FUNCIONAL` se
  reporta CORRECTO; los históricos no se declaran resueltos.
- **Recibos**: 22 operaciones con identificador, 5 con acuse del servidor
  (código ≥ 2), 3 entregas históricas (código 3), 0 lecturas y 18 pendientes.
  `0/18` se muestra como ADVERTENCIA y nunca como entrega. Sin un segundo
  dispositivo, `RECEPCIÓN_CONFIRMADA` y `REPRODUCCIÓN DE AUDIO` quedan
  NO_VERIFICABLE; no se simulan.
- **Panel DIAGNÓSTICO DEL SISTEMA** (Compose + DataStore): ocho indicadores con
  estado, hora local, evidencia, causa y solución, más Node/FFmpeg, Logcat y
  Shizuku. Cada tarjeta guarda su resultado y permite repetir la prueba.
- **Comandos nuevos**: `sticker whatsapp auditar [--json]`,
  `sticker whatsapp recibos --diagnostico [--operacion ID]` y
  `sticker whatsapp respaldo [--completo]`.
- **Pruebas**: 224 instrumentadas · 221 ejecutadas · 3 omitidas · **0 fallos**
  (21 min). Se corrigió una carrera del test del botón DETENER y el servicio
  ahora escala a `SIGKILL` si el proceso Node no termina con `SIGTERM`.

## Qué hace la app

1. Eliges un vídeo con el selector del sistema (SAF, sin permisos de almacenamiento).
2. La app lo convierte en un **MP4 de sticker con audio integrado**:
   - 512 × 512 píxeles (recorte central, sin deformar).
   - H.264 (vídeo) + AAC 48 kHz mono (audio), ≈ 10 s (9,98 s reales).
   - ~1,5–2 MB por sticker.
   - Rotación del contenedor respetada (90°, 180°, 270°).
   - Se verifica que el MP4 final tenga vídeo **y muestras de audio** antes de darlo por bueno.
3. Publica una copia en la galería (`Movies/SoundStickerStudio`) para que el
   editor de stickers de WhatsApp la vea.
4. Detecta WhatsApp, muestra su versión y lo abre automáticamente al terminar
   (salvo en las pruebas por `adb`).
5. Botón para **reproducir el MP4 dentro de la app** y comprobar el audio.
6. **Fotogramas**: extrae 8 imágenes del vídeo, las muestra y te deja elegir
   cuál usar como sticker fijo o portada del pack.
7. **Modo FOTOGRAMA / VÍDEO**: debajo de los fotogramas eliges si el pack se
   crea con la imagen elegida o con el vídeo completo como sticker animado.
8. **Pack de imágenes**: 3 WebP 512×512 (fotograma + 2) añadidos a la bandeja
   con `ENABLE_STICKER_PACK`, sin creador nativo. Verificado en WhatsApp
   2.26.47.10.
9. **Pack de vídeo (movimiento)**: WebP animados reales (VP8 + RIFF/WebP).
   El selector de ENTREGA ofrece 5, 10, 20 y 30 s: 5 s → 6 stickers, 10 s → 3,
   y 20/30 s se dividen en segmentos de hasta 10 s (mínimo 3) porque WhatsApp
   garantiza stickers animados de hasta 10 s y 500 KB. El envío individual sí
   admite 20/30 s (experimental): el par WebP + Ogg puede llegar a 950 KB.
10. **Fotogramas seleccionables**: toca una imagen o mantén pulsado para abrir un menú con Elegir imagen, Elegir varias imágenes, Eliminar imagen y Eliminar varias imágenes.
11. **AÑADIR STICKER**: añade a WhatsApp solo los fotogramas seleccionados. Si eliges 1 o 2, WhatsApp exige un mínimo de 3 y se completan con stickers transparentes.
12. **Duración persistente**: la opción elegida en `DURACIÓN DE CADA STICKER` (5, 10, 20 o 30 s) se guarda en preferencias y se restaura al cerrar o reiniciar la app.
13. **Temas**: Personalizado (color de fondo, tarjetas, borde, texto, secundario, acento, botones y color de cada sección), Material AMOLED (negro puro) y Material You (colores dinámicos). Incluye paleta aleatoria, guardar el tema en un ZIP propio, restaurarlo y resetearlo con confirmación. Los diálogos y menús usan el tema.
14. **Crear pack para compartir**: botones separados “CREAR PACK IMAGEN PARA COMPARTIR” y “CREAR PACK MOVIMIENTO SIN AUDIO PARA COMPARTIR” encima de “ENVIAR PACK A UN CHAT O GRUPO”. El pack creado (imagen o movimiento) se envía después como `.wastickers`.
15. **Estilos de interfaz**: Material 3, Liquid Glass (tarjetas translúcidas y fondo desenfocado) y MIUIX (esquinas muy redondeadas y sombras suaves), con opacidad y desenfoque.
16. **Fondos de las opciones**: contorno por defecto y personalización por opción con SÓLIDO, DEGRADADO, CONTORNO o SIN FONDO, colores principal/secundario/borde y contorno opcional.
17. **Versión de la app** debajo de la versión de WhatsApp.
18. **Temas claro/oscuro** además de Personalizado, AMOLED y Material You. La barra inferior se eliminó; el acceso a temas está en la cabecera.
19. Opciones con contorno y “?” pequeño dentro de la esquina superior derecha; el fondo se configura en TEMA → FONDOS DE LAS OPCIONES.
15. **Ayuda “?”** en cada tarjeta, botón, interruptor y selector, con un diálogo oscuro tipo panel futurista y guía rápida en la cabecera.
16. Botón para abrir WhatsApp y elegir el chat (WhatsApp bloquea
   `SEND_STICKER` a apps externas sin firma autorizada). La app recuerda el
   último pack creado para indicarte cuál enviar desde la bandeja.
8. Panel de diagnóstico del título y tarjeta **DIAGNÓSTICO DEL SISTEMA** en el
   dashboard: archivos, permisos, últimas entradas de MediaStore, credenciales
   Signal, Bad MAC, socket, recibos, Logcat, Node/FFmpeg y Shizuku.

### Pack directo vs. sticker con sonido

| Función | Audio | Cómo llega a WhatsApp |
| --- | --- | --- |
| MP4 512×512 + AAC | Sí | Creador nativo (stickers → Crear +). Depende del despliegue por cuenta. |
| Pack WebP de imágenes | No | Directo a la bandeja con `ENABLE_STICKER_PACK`. |
| Pack WebP animado (movimiento) | No | Directo a la bandeja con `ENABLE_STICKER_PACK`. |
| Abrir WhatsApp y elegir chat | No | Se envía desde la bandeja del pack. |

El contrato de packs de WhatsApp **no tiene campos de audio** (solo
`sticker_file_name`, `sticker_emoji`, `is_animated_sticker` y
`sticker_accessibility_text`), y `SEND_STICKER` valida únicamente un WebP de
512×512 ≤ 500 000 bytes. El audio de los sound stickers viaja en el campo
interno `StickerMessage.audioMessage`, que no está expuesto a terceros. Por eso
el pack directo es silencioso: es una limitación de WhatsApp, no del códec.

La conversión se hace en el dispositivo: MediaCodec decodifica, OpenGL ES
escala/recorta y MediaCodec vuelve a codificar; el audio se decodifica a PCM,
se mezcla a mono 48 kHz y se codifica en AAC. No se sube nada a Internet.

### Envío automático de sound stickers (2.61.18)

**Corrección 2.61.19 · error «No such file or directory» / código 127.**
La terminal integrada llamaba al JNI con `argv = ["-c", comando]`, sin
anteponer el intérprete. `mksh` tomaba el comando completo como nombre de
archivo, nunca abría el guion y terminaba con código 127 aunque el archivo
existiera. Ahora `argv[0]` es `/system/bin/sh`, y todos los guiones pasan por
`TerminalScriptManager`: escritura atómica con `fsync`, validación de
existencia/tamaño/intérprete antes de lanzar, nombres únicos, conservación
durante la ejecución, limpieza solo de guiones con más de 6 horas y
reclamación de ejecución única para que recrear la pantalla no duplique el
envío.

El botón **AÑADIR CON AUDIO (BAILEYS)** ya no copia comandos ni pide números.
Al pulsarlo la app:

1. comprueba que la sesión Baileys de este teléfono esté vinculada;
2. obtiene los chats y grupos reales con `sticker whatsapp destinos` (por JID,
   sin escribir ningún número);
3. muestra un selector de destino dentro de la app;
4. abre la terminal integrada y ejecuta el envío automáticamente, mostrando
   «Preparando sticker…», «Comprobando conexión con WhatsApp…», «Procesando
   audio y movimiento…», «Preparando contenido para compartir…» y «Esperando
   confirmación de envío…»;
5. solo muestra «Envío completado.» si el JSON real del motor contiene un
   `messageId` de WhatsApp y ningún fallo. Si el socket se cierra tras un envío,
   el motor reconecta y reintenta una vez (el lote no marca ese sticker como
   fallido por perder la conexión).

Para packs animados se generan todos los pares WebP + OGG con el audio de cada
segmento y se envían uno a uno; el pack no se vuelve estático ni pierde el
audio. La sesión de WhatsApp se conserva: el servicio de fondo se pausa durante
la operación y se reanuda al terminar.

Límite real: WhatsApp no ofrece un Intent público para sound stickers nativos
(campo 134). Por eso el destino se elige en la app y el envío usa la sesión
vinculada; no se simula que compartir un vídeo o un archivo sea un sticker
nativo. Abrir WhatsApp después del envío es solo para revisar el chat.

### Selector de destinatarios y verificación real (2.62.0)

El selector ya no usa ningún JID fijo ni preselecciona el número propio.
`sticker whatsapp destinos` devuelve tres listas reales: el chat propio
(`yo`), los contactos individuales (`@s.whatsapp.net`) y los grupos
(`@g.us`). La app cruza esos datos con la agenda del teléfono (`READ_CONTACTS`),
valida cada número con `onWhatsApp` y permite:

- buscar por nombre o por número;
- distinguir **CHAT** de **GRUPO** en cada fila;
- ver el nombre y el JID exactos antes de enviar;
- cambiar de destinatario y reenviar sin volver a codificar el sticker.

El envío registra nombre, tipo de conversación, JID pedido, JID realmente
usado, `messageId`, tipo de contenido y estado. Se distinguen tres niveles:
**generado** (el motor preparó el mensaje), **aceptado por el servidor**
(`relayMessage` devolvió `messageId`) y **entregado** (llega `messages.update`
con estado ≥ 3). El `messageId` por sí solo no se presenta como entrega. Si
WhatsApp devuelve un JID distinto al elegido, el envío se considera fallido.

### Dos modos de entrega con audio (2.63.6)

El envío con Baileys acepta `--modo separado|nativo`. La app lo elige con una
casilla en el selector de destinatario; **desmarcada = garantizado**.

- **separado (predeterminado, garantizado).** Envía **dos mensajes**: primero
  el sticker animado y después una **nota de voz Ogg/Opus** (`ptt: true`) que
  cita al sticker (`contextInfo.quotedMessage`). El audio suena con los
  controles normales de WhatsApp aunque el receptor no tenga habilitados los
  sound stickers. Antes de enviar se quita `sound-sha256` del EXIF 0x5741 para
  no simular un sound sticker que el receptor no puede reproducir. El
  resultado declara `separado: true`, `audioIntegrado: false`, ambos
  `messageId` y un `operacionId` interno; el par queda registrado en
  `whatsapp/operaciones.jsonl`.
- **nativo (experimental).** Envía **un** `audioStickerMessage` (campo 134) con
  el WebP animado y el Ogg/Opus incrustados. Incluye `seconds` y `waveform`
  (64 barras 0–100) como el emisor oficial. El WebP marca el bit EXIF (`0x08`)
  en `VP8X`, escribe el EXIF al final y declara su tamaño real; sin eso un
  lector estricto puede ignorar `sound-sha256` y mostrar el sticker mudo. En
  las pruebas reales se confirmó **entrega (código 3)** de un solo mensaje en
  chat individual y en grupo; en el dispositivo emisor el sticker mostró el
  icono de sonido y pidió foco de audio. La reproducción en el receptor sigue
  dependiendo del despliegue de Meta (`sound_stickers_consumption_enabled`),
  que no se puede leer sin root ni verificar sin un segundo dispositivo.
  Duraciones de 20/30 s son experimentales y se generan completas al mismo
  FPS que el par de 10 s (15 fps), bajando la calidad para caber en el límite
  real de 950 KB por par; el WebP enviado cubre 29.999/30 s y el audio 30 s.

### Motor rápido y caché (2.63.7)

El motor de la terminal genera la animación y el audio **a la vez** y prueba
hasta 3 calidades **en paralelo** (`STICKER_WEBP_JOBS`, 1–8). La selección
conserva el orden de la escalera, así que el WebP final es **byte a byte el
mismo** que el de la ruta secuencial: no se cambia resolución (512×512), FPS
(15), duración ni calidad para acelerar. Si el vídeo es más corto que la
duración pedida, el Ogg se reajusta a la animación real.

Medido en el dispositivo con el equipo caliente (78–81 °C), alternando
referencia y versión nueva: **2.32×** en 10 s, **2.46×** en 20 s, **2.48×** en
30 s, **2.11×** en un pack de 3 sound stickers de 10 s y **2.22×** en un
pack variado con audios de 3/5/7 s. La repetición exacta
de un par ya generado baja de ~13.8 s a **132 ms** gracias a la caché SHA-256
(`cache/webp` y `cache/pares`). `STICKER_SIN_CACHE=1` desactiva la caché para
forzar una generación real. El Ogg/Opus es el mismo códec y bitrate; su
contenedor dura 1 ms más, sin cambiar la señal.

En stickers **animados sin audio** el límite es 500 KB (no 950 KB). 2.63.7
amplía la escalera solo para ese límite: 10 s puede bajar calidad a 15 fps y
30 s puede llegar a 8/6 fps con aviso, siempre sin truncar ni cambiar la
resolución. Los sound stickers de 10/20/30 s mantienen 15 fps.

### Predictor de calidad (motor 2026-12-07)

Probar la escalera a ciegas gastaba oleadas completas en calidades que nunca
iban a caber (82/68/54 en un clip de 20 s ocupan 2–4 MB). El motor ahora
**estima el tamaño antes de codificar el clip entero**:

1. Codifica tres ventanas de 1 s (25 %, 55 % y 85 % del segmento) y un
   fotograma clave en tres calidades ancla: la base del perfil, la mínima y 9.
2. Con el modelo `clave + (n-1) · delta medio` estima el tamaño del WebP
   completo y lo escala por FPS y por área del lienzo, así también predice los
   escalones de 12 y 10 fps sin codificarlos.
3. Elige el primer candidato de la escalera cuya estimación quepa (margen
   +10 %) y, en segundo plano, codifica ese candidato **y el siguiente
   escalón** mientras corre la primera oleada. Si el estimado no cabe, el
   respaldo ya está listo; si cabe, no se gasta ninguna oleada extra.
4. Si ni el último escalón cabe según la estimación (con 25 % de holgura),
   aborta en segundos e informa el tamaño estimado, en vez de encadenar
   oleadas condenadas a fallar.

`STICKER_SIN_PREDICTOR=1` lo desactiva y vuelve a la escalera pura. Solo se
aplica a los perfiles EQUILIBRADO, MÁXIMA y COMPATIBILIDAD, y a clips de 8 s
o más; RÁPIDO y los clips cortos conservan su ruta.

Medición real en el RedMagic 10 Pro (mismo clip de 30 s, sound sticker con
límite 950 KB, 3 ejecuciones, mediana, caché desactivada):

| Caso | Antes (2.63.10) | Ahora | Salida |
| --- | --- | --- | --- |
| 5 s | 4,29 s | 2,8–4,6 s (sin cambio claro) | Q82 · 733,2 KB, idéntica |
| 10 s | falla a los 14,6 s | **5,03 s** | Q15 · 868,3 KB (antes no había archivo) |
| 20 s | 54,8 s | **7,60 s** (7,2×) | 10 fps · Q9 · 914,3 KB, idéntica |
| 30 s | 78,2 s hasta fallar | **9,1 s** hasta fallar, con estimación | — |
| 10 s animado 500 KB | falla (la escalera saltaba a 12 fps con Q54) | **≈6 s** | 8 fps · Q9 · 415,4 KB |

El WebP elegido es byte a byte el mismo que producía la escalera: el predictor
no cambia resolución, FPS ni calidad cuando esos ya cabían. Las cifras de
tiempo varían con el uso del equipo; las de tamaño, no. La validación completa
(224 pruebas instrumentadas) pasa tras el cambio.

### Shizuku: diagnóstico sin root (2.63.8)

La app detecta **Shizuku** (`moe.shizuku.privileged.api`), comprueba si el
servicio está activo, muestra el privilegio real (**ADB UID 2000** o **root
UID 0**) y solicita el permiso con la API oficial. Con el permiso concedido:

```
sticker shizuku estado       # servicio, privilegio y permiso
sticker shizuku pedir        # abre el diálogo de permiso de Shizuku
sticker shizuku panel        # pantalla con botones de diagnóstico
sticker shizuku props        # propiedades del sistema y A/B
sticker shizuku logcat 500   # logcat real de WhatsApp
sticker shizuku prefs        # ajustes y metadatos; claves sensibles ocultas
sticker shizuku diagnostico  # informe completo en registros/
sticker shizuku shell "getprop ro.product.model"  # solo lectura
```

En este equipo, Shizuku corre como ADB (UID 2000): se leen props, `logcat`,
`dumpsys`, `settings` y `appops`. Las **preferencias internas** de WhatsApp en
`/data/data/com.whatsapp/shared_prefs` **no** son accesibles con ADB; solo se
muestran si Shizuku se inicia con root. La app indica ese límite en lugar de
inventar datos. La terminal usa un receptor propio no exportado porque el UID
de la app no puede usar `content` para proveedores externos, y la pantalla de
Shizuku se abre desde el propio proceso (el comando `am` no puede hacerlo con
el UID de la app).

Ningún modo usa ZIP ni apps externas. En modo separado el resultado nunca se
presenta como «audio integrado»: la UI muestra explícitamente «2 mensajes».
`whatsapp recibos` conserva los acuses ya conocidos: una consulta posterior no
degrada una operación de entregada a aceptada.

Perfiles de generación (`--calidad`): **RÁPIDO** (2 intentos, prioriza
terminar), **EQUILIBRADO** (predeterminado), **MÁXIMA CALIDAD** y
**COMPATIBILIDAD**. Medición real con un par de 10 s: RÁPIDO 12 s / 701 KB a
10 fps; EQUILIBRADO 22 s / 868 KB a 15 fps. Ambos válidos, con Opus 48 kHz
mono y desfase ≤ 0.01 s.

### Optimizador WebP animado 9.3 (2.62.0)

El codificador animado ya no prueba solo bitrates. `WebpOptimizer` aplica
niveles en este orden y se detiene en el primero que alcanza la calidad mínima:

1. codificación (bitrate VBR);
2. paleta de color (8 → 7 → 6 bits);
3. FPS (15 → 12 → 10);
4. cuadros diferenciales;
5. resolución interna (512 → 448 → 384).

Objetivos en bytes decimales: **499, 450, 400, 350 y 300 KB** (siempre por
debajo de `MAX_BYTES = 500 000`), además de un modo personalizado con KB y
calidad mínima libres. La calidad se mide sobre los fotogramas ya decodificados
del WebP: **SSIM**, **MS-SSIM** y un **VMAF estimado** a partir de MS-SSIM. Se
conservan todos los candidatos que caben en el objetivo y se elige el de mayor
calidad, sin borrar el archivo antes de decidir. Cada ejecución deja un informe
comparativo en `files/terminal/informes/` (`webp-93-*.json` y `ultimo.json`),
visible desde **OPTIMIZADOR WEBP 9.3 · CALIDAD Y TAMAÑO** en la pantalla
principal.

## Qué NO puede hacer (y por qué)

- **No inserta el sticker *con sonido* directamente en la bandeja de WhatsApp.**
  No existe API pública para ello. Se verificó en el APK instalado
  (WhatsApp 2.26.47.10): `SEND_STICKER` acepta **solo WebP de 512×512
  ≤ 500 000 bytes, sin audio**, y el contrato de packs
  (`ENABLE_STICKER_PACK`) no contempla audio. El audio de los sound stickers
  viaja como `StickerMessage.audioMessage`, un campo del protocolo interno.
  - El pack directo (WebP) **sí** se añade a la bandeja, pero es silencioso.
  - El MP4 con audio **sí** conserva el sonido, pero debe importarse desde el
    creador nativo de WhatsApp.
  - La vía garantizada sin ZIP es el **modo separado**: sticker animado + nota
    de voz que cita al sticker (dos mensajes) desde el selector de destinatario.
- **No puede activar los stickers con sonido.** Meta los despliega por cuenta
  desde el servidor (`StickerSoundCreationGating`). Si tu cuenta aún no los
  tiene, WhatsApp creará el sticker sin sonido aunque el MP4 sí lleve audio.
- Compartir el MP4 en un chat lo envía como vídeo normal, no como sticker.

Flujo con audio en el teléfono: WhatsApp → chat → icono de stickers → **Crear (+)**
→ elegir el MP4 de `Movies/SoundStickerStudio`. En las cuentas con la función
activada, WhatsApp conserva el audio del vídeo. Si tu cuenta no la tiene, el
sticker saldrá sin sonido; no hay forma de forzarlo desde una app externa.

## Provider de packs

- Autoridad: `com.dujani.soundsticker.stickercontentprovider`
- `readPermission`: `com.whatsapp.sticker.READ`
- URIs: `/metadata`, `/metadata/<id>`, `/stickers/<id>`,
  `/stickers_asset/<id>/<archivo>`
- Archivos: `files/stickerpacks/<id>/` (`sticker_1.webp`, `sticker_2.webp`,
  `sticker_3.webp`, `tray.png`)
- Intents: `ENABLE_STICKER_PACK` (startActivityForResult, extras
  `sticker_pack_id`, `sticker_pack_authority`, `sticker_pack_name`) y
  `SEND_STICKER` (data `content://…/stickers_asset/…`, tipo `image/webp`).
- Se guardan como máximo 5 packs; los antiguos se borran al crear uno nuevo.
- Cada WebP se valida antes de añadirlo al pack: 512×512, ≤500 KB y decodifica
  con `BitmapFactory`/`ImageDecoder`. Esto evita el error de WhatsApp
  `handleStickerPackPreviewResult/failed` que aparecía con WebP animados
  mal formados (faltaba el frame tag de VP8) o de más de 500 KB.

## Orden de la tarjeta ENTREGA

1. PROBAR AUDIO
2. AÑADIR PACK DE IMÁGENES
3. AÑADIR PACK DE MOVIMIENTO (con selector 5/10 s)
4. ENVIAR PACK A UN CHAT O GRUPO (al final)

Cada acción tiene su propio “?” con la explicación detallada.

## Límites de WhatsApp (comprobados)

- Sticker animado: 512×512, ≤500 KB y ≤10 s por sticker.
- Pack: entre 3 y 30 stickers, todos animados o todos estáticos.
- Sonido: solo en el creador nativo (campo interno `StickerMessage.audioMessage`).
- `SEND_STICKER` comprueba una lista de confianza de firma; una app externa
  recibe “the calling package is not trusted”. Por eso el botón abre WhatsApp
  para que elijas el chat y envíes el sticker desde la bandeja.

## Compilar en Termux (Gradle + Kotlin + Compose)

El proyecto ya usa **Gradle 8.14.3**, **Kotlin 2.1.21** y **AndroidX Compose**
(BOM 2025.05.01, Material 3). `build.sh` es ahora un envoltorio de Gradle.

Preparación única del toolchain en Termux/ARM64:

```bash
pkg install openjdk-21 unzip dpkg qemu-user-x86-64
./tools/setup-gradle-termux.sh
```

El script descarga Gradle, build-tools 35, la plataforma 36, un rootfs mínimo
x86_64 para ejecutar el `aapt2` oficial con `qemu-x86_64`, crea el wrapper
`~/android-sdk/aapt2-qemu/aapt2`, acepta licencias y genera `local.properties`.
En Android/ARM64 el `aapt2` nativo de Termux puede fallar por símbolos de
protobuf; por eso se usa el binario oficial bajo emulación.

```bash
./build.sh            # Gradle :app:assembleDebug + copia a out/ y Download
./build.sh -i         # compila e instala por adb
./build.sh -i -l      # compila, instala y abre
./build.sh -c -i -l   # limpia, compila, instala y abre
./build.sh -L         # muestra los últimos logs del proceso
./gradlew tasks       # tareas Gradle directas
```

El APK Gradle queda en `app/build/outputs/apk/debug/app-debug.apk`. La firma
de depuración usa `~/.android/debug.keystore` (alias `androiddebugkey`,
contraseña `android`) para conservar las actualizaciones sobre la app ya
instalada.

### Estado de la migración

- **Toolchain**: Gradle, Kotlin y Compose compilan y firman el APK.
- **Kotlin**: `WhatsAppStickerApi` y `AudioStickerProviderAdapter` ya están
  migrados a Kotlin.
- **Compose**: `StickerFinderActivity` es una pantalla funcional en Compose con
  ViewModel/StateFlow para buscar e importar ZIP/.STK. La antigua pantalla
  “Centro Kotlin / Compose” se retiró.
- **Pendiente**: migrar **fuente y duración** y el resto de diálogos de
  `MainActivity` a Compose, además del rediseño futurista completo de todas las
  pantallas, fondos animados configurables y personalización de densidad. El
  idioma ya funciona en el buscador y en Temas (12 locales + RTL); falta
  extraer el resto de textos. La app sigue siendo mixta Java + Kotlin + Compose
  para no romper el motor ni las funciones ya verificadas. Ver
  `docs/KOTLIN-COMPOSE-MIGRATION.md`.

## Probar sin tocar la pantalla

La build de depuración acepta extras para probar desde Termux:

```bash
adb shell am start -n com.dujani.soundsticker/.MainActivity \
    --es test_path /sdcard/Android/data/com.dujani.soundsticker/files/video.mp4 \
    --ez auto_export true
```

- `test_path`: ruta local legible por la app.
- `auto_export`: lanza la conversión inmediatamente (no abre WhatsApp).
- `auto_pack`: tras exportar, crea el pack WebP y abre el diálogo de WhatsApp
  para añadirlo a la bandeja.
- `auto_animated`: tras exportar, crea el pack de movimiento y abre el
  diálogo de WhatsApp para añadirlo.
- `install_pack`: instala un pack ya generado:
  `adb shell am start -n com.dujani.soundsticker/.MainActivity --es install_pack <id>`.
- La traza se escribe en
  `/sdcard/Android/data/com.dujani.soundsticker/files/debug.log`
  (útil en ROMs con `logcat` desactivado) y muestra pistas, rotación,
  muestras de vídeo/audio y errores.

## Estructura

```
app/src/main/java/com/dujani/soundsticker/
  MainActivity.java        UI, selector, MediaStore, apertura de WhatsApp
  StickerTranscoder.java   decodificación/codificación 512×512 + AAC (EGL/GLES)
  FrameExtractor.java      extrae y recorta fotogramas del vídeo
  StickerPackBuilder.java  packs WebP (imágenes y animados), tray y metadatos
  AnimatedWebpEncoder.java VP8 + contenedor RIFF/WebP animado
  StickerPackProvider.java ContentProvider del contrato de packs de WhatsApp
  WhatsAppStickerApi.kt    intent oficial y verificación por whitelist (Kotlin)
  AudioStickerProviderAdapter.kt  adaptador futuro de audio (Kotlin)
  StickerFinderActivity.kt buscador .ZIP/.STK en Jetpack Compose
  StickerFinderViewModel.kt SAF, MediaStore, filtros, duplicados e importación
  DebugActivity.java       panel de diagnóstico (pulsación larga en el título)
build.gradle.kts           build raíz con AGP 8.10.1 y Kotlin 2.1.21
app/build.gradle.kts       Android + Compose + dependencias
settings.gradle.kts        repositorios y módulo :app
gradlew                    atajo Gradle para Termux
tools/setup-gradle-termux.sh  prepara Gradle, aapt2/qemu y licencias
build.sh                   compilación/firma/instalación con Gradle
```

## Correcciones incluidas

- El remux anterior podía producir un MP4 de 0 s: algunos extractores no
  entregan muestras sin `seekTo(0)` y otros empiezan con PTS negativos
  (priming de audio). Ahora se normaliza el primer PTS y se valida el resultado.
- Rotación doble: en decodificadores que ya aplican la rotación en la textura,
  girar otra vez dejaba el sticker de lado. Se detecta la matriz de
  `SurfaceTexture` y solo se gira cuando hace falta.
- Corte estricto por debajo de 10 s para no chocar con el límite de WhatsApp.
- Publicación en MediaStore con `IS_PENDING` y limpieza si falla la copia.
- Permiso de almacenamiento solo en Android 8/9; en Android 10+ no se necesita.
- Estado (vídeo elegido, sticker generado) persistente entre reinicios.
- Manejo de errores de audio ausente, códec no soportado y buffer de muestra pequeño.
- Repetición del vídeo (bucle) hasta llenar ~10 s cuando el origen es más corto.
- Detección de WhatsApp con `<queries>` (sin ella, Android 11+ no ve el paquete).
- Corregido StackOverflowError al abrir TEMA (recursión en `showDialogWindow`); el tema se aplica sin cerrar la app.
- Tema aplicado a toda la interfaz: fondo con degradado, tarjetas, textos, botones, chips, barra de progreso, interruptor, diálogos de ayuda/tema/color, menú de fotogramas, panel de diagnóstico y barras del sistema (iconos claros/oscuros según luminancia).
- Personalización completa: fondo, tarjetas, borde, texto, secundario, acento, botones verde/ámbar/rojo y color de cada sección 01–04.
- Fotogramas con borde ROJO cuando están seleccionados y VERDE cuando no lo están (con relleno interior para que el borde se vea).
- Selector de duración: 5 s → 6 stickers, 10 s → 3, 20/30 s → 3 segmentos de 10 s (con repetición si hace falta). WhatsApp limita cada sticker animado a 10 s y 500 KB; el pack exige mínimo 3.
- Ayuda “?” reducida un 50 % y colocada dentro de cada opción en la esquina superior derecha.
- Optimizado el encoder animado: cada segmento hace seek a su inicio y deja de decodificar al terminar, para que 15 stickers no tarden minutos.
- Menú de fotogramas convertido en diálogo temático futurista con miniatura, iconos y colores por acción.
- Compatibilidad fijada a Android 12–17 (minSdk 31, targetSdk 37, compileSdk 37).
- Verificación del MP4 final: pista de vídeo, muestras de audio y pico de audio.
- WebP animado con frame tag VP8 completo (antes se recortaba y WhatsApp lo
  rechazaba con `handleStickerPackPreviewResult/failed`).
- Ajuste automático de bitrate y 6 stickers de 5 s para no superar los 500 KB
  (el primer intento generaba 718496 bytes y WhatsApp rechazaba el pack).
- Selector de duración del movimiento: 5 s (6), 10 s (3), 20 s (3 × 10 s) y 30 s (3 × 10 s).
- Modo FOTOGRAMA/VÍDEO y ayuda contextual con “?”.

## Idioma real: 12 locales, RTL y detección del sistema (2.58.0)

- `LocaleManager` + `AppLanguage` añaden **12 idiomas**: español, inglés,
  portugués, francés, alemán, italiano, ruso, hindi, árabe, chino simplificado,
  japonés y coreano. El idioma se guarda en `app_locale` y se aplica con
  `attachBaseContext` en las 8 activities, por lo que `getString`,
  `stringResource`, los formatos de fecha y la dirección **RTL** cambian de
  verdad, no solo la etiqueta del menú.
- **Detección del sistema**: sin preferencia guardada se usa el idioma de
  Android si está entre los 12; si no, se mantiene el español. La opción
  **SISTEMA** vuelve a ese comportamiento automático.
- **Pantalla Temas y fondos**: texto completo traducido y nueva tarjeta
  **04 · IDIOMA DE LA APP** con los 12 idiomas y SISTEMA; al elegir se recrea
  la pantalla conservando el tema.
- **Buscador ZIP/.STK**: títulos, filtros, orden, progreso, selección,
  importación y mensajes de error/éxito traducidos en los 12 idiomas.
- **Pruebas nuevas**: `LocaleManagerTest` (6), `LanguageSwitchUiTest` (2) y
  `FinderLocaleUiTest` (1). Suite completa **65/65** en el dispositivo,
  incluida la comprobación de `LAYOUT_DIRECTION_RTL` en árabe.
- **Pendiente honesto**: la pantalla principal (Views) y las demás pantallas
  aún conservan textos en español; se extraerán por módulos. No se declara la
  app completamente traducida.

## ThemeManager en Kotlin (2.57.0)

- `ThemeManager` migrado de Java (538 líneas) a un objeto Kotlin conservando
  **todo** el contrato estático: modos (`MODE_CUSTOM/AMOLED/YOU/LIGHT/DARK`),
  fondos, estilos de UI y opciones, claves `custom_*`, colores públicos,
  `SWATCHES`, `OPTIONS`, `BG_NAMES`, `Palette` y `OptionStyle` siguen
  accesibles desde Java sin cambios.
- Se mantienen las paletas clara/oscura/AMOLED/You, el personalizado,
  `randomTheme()`, el redondeo de esquinas y los overrides por opción
  (`optionStyle`, `clearOptionOverrides`). Los 15 presets y `MODE_PRESET` se
  eliminaron en 2.61.9; el modo aleatorio ya no depende de una lista fija.
- Pruebas nuevas: `ThemeManagerTest` con restauración de preferencias para no
  contaminar el tema del dispositivo.
- Verificado en dispositivo: la app arranca con el tema guardado y los
  cambios de tema siguen aplicándose en vivo.

## MediaItem, CropSettings y MediaTrace en Kotlin (2.56.0)

- `MediaItem` migrado a Kotlin con sus dos constructores (vídeo y sonido),
  campos públicos `@JvmField` (`file`, `name`, `mime`, `durationMs`,
  `hasAudio`, `audioFile`, `soundSticker`) y sin cambios para los llamadores
  Java (`MediaImporter`, `UniversalZip`, `MainActivity`).
- `CropSettings` migrado con `centerX`/`centerY`/`zoom` públicos, `center()`,
  `copy()`, `isDefault()`, `clampFor()` y `sourceRect()` idénticos; el recorte
  sigue siendo cuadrado y nunca sale de la imagen.
- `MediaTrace` migrado como objeto Kotlin con `log()` y `path()` estáticos;
  mantiene el límite de 512 KB del registro y acepta contexto nulo.
- Pruebas nuevas: `CropSettingsTest` (7), `MediaItemTest` (2) y
  `MediaTraceTest` (3). La suite completa pasa **46/46** en el dispositivo.

## Compartición corregida y movimiento en HD (2.55.0)

- **Causa real de los fallos de pack**: WhatsApp solo acepta **un archivo** por
  envío externo. Con 3 WebP respondía «No se puede compartir más de 1
  archivo». Ahora el pack completo o la selección salen como un único
  `.wastickers` (portada, manifest y los stickers elegidos) y el destinatario
  lo abre con la app.
- **WebP + OGG**: tampoco se pueden enviar juntos. Se separaron en
  «ENVIAR STICKER WEBP A UN CHAT (SIN AUDIO)» y «ENVIAR SOLO AUDIO (OGG) A UN
  CHAT».
- **Vídeo individual**: se detecta el MIME real con `MediaMetadataRetriever`
  y la firma `ftyp`. Ya no se anuncia `video/mp4` para un MKV/WebM renombrado;
  si no es compatible se muestra un error claro.
- **Movimiento HD (con y sin audio)**: los WebP animados se codifican a
  **512×512 y 15 fps** (antes 10 fps) y el bitrate se calcula según la
  duración para llenar hasta el 95 % de los 500 KB de WhatsApp. Un sticker de
  10 s usa ~380 kbps y uno de 5 s ~760 kbps, en vez del tope fijo de 400 kbps
  que desperdiciaba casi la mitad del presupuesto. Verificado en dispositivo:
  150 fotogramas/10 s, 512×512, ~373–382 KB por sticker.
- **Pruebas nuevas**: `ShareContractTest` (4) y `AnimatedQualityTest` (5). La
  suite completa pasa **34/34** en el dispositivo.
- Verificado en WhatsApp real: el selector muestra «1 seleccionado» con el
  `.wastickers`, sin el error de varios archivos.

## Módulos de validación y nombres en Kotlin (2.54.0)

- `PackValidator`, `PackTypeDetector` y `FileNaming` migrados de Java a
  Kotlin con el mismo comportamiento y contrato para los llamadores Java:
  constantes públicas, `Result.ok`/`Result.message`, `isAnimatedWebp()`,
  `animationDurationMs()`, `reserve()`, `Reservation.file`, `commit()` y
  `rollback()` siguen disponibles sin cambios.
- `PackValidator` conserva las reglas de WhatsApp (3–30 stickers, 512×512,
  100/500 KB, 10 s, portada 96×96 ≤50 KB, rechazo de packs mixtos) y la
  lectura de chunks RIFF/WebP.
- `FileNaming` conserva los cuatro contadores independientes
  (`ZIP`, `STK_PACKAGE`, `STK_SINGLE`, `WEBP_SINGLE`), el formato
  `STK_PK-AAAA-MM-DD-WA0001.zip` y el rollback del número.
- Pruebas nuevas con archivos reales: `PackValidatorTest` (7),
  `FileNamingTest` (5) y `PackTypeDetectorTest` (3). La suite completa pasa
  **25/25** en el dispositivo.

## Migración a Kotlin y auditoría (2.53.0)

- Auditoría completa y plan por fases en [`docs/MIGRATION.md`](docs/MIGRATION.md).
- `PackImporter` migrado de Java a Kotlin conservando el contrato
  `@JvmStatic` para los llamadores Java: importación de `.wastickers` desde
  URL/ZIP, límites 3–30 stickers, 512×512, 100/500 KB, portada 96×96 y
  protección contra ZIP Slip.
- Pruebas nuevas `PackImporterTest` con ZIP reales: pack válido, rutas
  `../../` neutralizadas, manifest ausente y pack con menos de 3 stickers.
- La opción del panel principal se llama **BUSCAR ARCHIVOS ZIP / .STK** y
  sigue situada justo encima de **ABRIR CENTRO DE ARCHIVOS**.

## Aplicar temas sin cerrar la aplicación (2.52.1)

- `MainActivity.applyThemeLive()` reconstruye la interfaz con la nueva paleta
  dentro de la **misma actividad**: ya no se usa `recreate()` al cambiar de
  tema, así que la app no se cierra ni se reinicia.
- Se conserva el estado visible: registro, posición de desplazamiento, modo
  FOTOGRAMA/VÍDEO, fotogramas extraídos y el fotograma seleccionado.
- Todos los puntos de tema (presets futuristas, aleatorio, colores
  personalizados, redondeo de contornos, estilo de interfaz, fondos de las
  opciones y el regreso de «Presets futuristas») aplican en vivo.
- Prueba `MainActivityThemeTest`: aplica un tema y verifica que la instancia de
  `MainActivity` sigue viva (sin `finish`, sin `isDestroyed`) y que el cambio
  se refleja al instante.

## Contornos en toda la interfaz (2.52.0)

- Todas las tarjetas, opciones, chips seleccionados, botones rellenos, menús,
  submenús, diálogos, cierres y la pantalla principal mantienen un **contorno
  visible**. No se elimina al cambiar de tema.
- El color del contorno se calcula con la paleta aplicada (`ACCENT`, `TEXT`,
  `STROKE`) y no con blanco fijo, de modo que se adapta a cada tema.
- En Compose, `rememberLabPalette()` (LabUi.kt) recarga la paleta al volver a
  primer plano; la usan Centro de Archivos, Buscador, Temas, MP4 y Duración.
- En Views, `action()` dibuja contorno incluso en modo transparente o si el
  usuario desactiva «Contorno»; los chips seleccionados usan
  `selectedOption()` y los cierres «×» tienen borde propio.

## Opciones avanzadas dentro del Centro de Archivos (2.52.0)

- La tarjeta **04 · OPCIONES AVANZADAS** está desplegada dentro del propio
  Centro de Archivos, con el mismo diseño; ya no abre el diálogo clásico de
  `MainActivity`.
- Incluye **EXPORTAR CON FORMATO… (ZIP / STK / WEBP)** con exportación real
  mediante `UniversalZip` y resultado para compartir o guardar con SAF.
- **AÑADIR ÚLTIMO PACK A WHATSAPP (API OFICIAL)** con validación, estado de
  whitelist y apertura del intent oficial.
- **LIMPIAR CENTRO** con selección múltiple y envío real a la papelera.
- **PAPELERA DE RECICLAJE** con restaurar seleccionados/todos, eliminar
  permanentemente y vaciar.
- Pruebas instrumentadas: `FileCenterUiTest` cubre tarjetas 01–04, listado
  real, filtros, limpiar y papelera.

## Buscador: BUSCAR vs ELEGIR CARPETA

- **BUSCAR** recorre todas las carpetas del almacenamiento (interno y SD) y
  lista los `.zip` y `.stk` encontrados. En Android 11+ requiere el permiso
  especial **Acceso a todos los archivos**; la pantalla lo explica y ofrece el
  botón **CONCEDER ACCESO**. Solo se usa para leer paquetes en local.
- **ELEGIR CARPETA** abre el selector SAF y, al confirmar, escanea únicamente
  esa carpeta (incluidas sus subcarpetas) y muestra sus `.zip`/`.stk` al
  instante. Los chips **TODOS / ZIP / .STK** del apartado FILTROS Y ORDEN
  deciden qué se muestra.
- La lista conserva orden, duplicados, selección múltiple e importación con el
  motor existente.
- Pruebas instrumentadas nuevas: `StickerFinderUiTest` (BUSCAR real sobre el
  almacenamiento), `ThemePresetUiTest` (selección de preset) y
  `DashboardUiTest` (INFORMACIÓN con datos reales). Resultado: 4/4.

## Fuente/Duración, Navigation y fondos (2.50.0)

- **La interfaz principal vuelve a ser la de siempre** (`MainActivity`, Views):
  es de nuevo el launcher. El menú Compose (`ComposeMainActivity`) y su prueba
  `ComposeHomeTest` se retiraron del código y del manifiesto.
- **Fuente y duración migradas a Compose** (`SourceDurationActivity` +
  `SourceDurationViewModel`):
  - selector SAF de vídeo,
  - duración y plan de segmentos con `StickerPlan`,
  - exportación con el mismo `StickerTranscoder`,
  - un MP4 por segmento, H.264/AAC, 512×512, PTS desde 0,
  - publicación en galería y resultado en `Mp4ResultActivity`.
- **Fondos animados configurables**: Malla, Partículas, Matrix, Galaxia,
  Nebulosa y Circuitos, dibujados en un único `Canvas` compartido.
- **Pruebas instrumentadas**:
  - `ZipSlipTest`: rutas `../../` y `../` no escapan de la carpeta del pack.
  - Resultado: `1/1 tests completed. (0 failed)`.
- **Exportación real verificada** con un vídeo de 29 s y plan 2×10 s + 1×5 s:
  - 3 MP4 generados,
  - H.264 + AAC verificados por `StickerTranscoder`,
  - audio y vídeo con timestamps desde 0.

La pantalla de Views es de nuevo la **interfaz principal** y conserva recorte
fino, fotogramas, packs y envío. Las pantallas Compose añadidas (buscador,
centro de archivos, temas, fuente/duración y MP4) siguen accesibles desde sus
opciones del menú. Faltan los diálogos antiguos migrados, completar la
traducción del panel principal y las pantallas restantes, la personalización
completa de densidad/tarjetas/navegación y el rediseño de todas las pantallas
restantes. No se declara la migración total.

## Buscador .ZIP / .STK en Kotlin + Compose (2.48.0)

Nueva opción **BUSCAR ARCHIVO .ZIP / .STK**, situada exactamente encima de
**ABRIR CENTRO DE ARCHIVOS** en la sección de compartir.

- Pantalla `StickerFinderActivity` en **Kotlin + Jetpack Compose**.
- Escaneo de carpetas mediante **Storage Access Framework (SAF)**, sin permisos
  amplios de almacenamiento.
- Búsqueda en **Descargas** mediante MediaStore, con mensaje claro y fallback a
  SAF cuando Android no permite el acceso directo.
- Escaneo recursivo con progreso, contador, archivo actual y cancelación.
- Filtro **TODOS / ZIP / .STK**, orden por **nombre, fecha o tamaño**.
- Detección de duplicados por nombre + tamaño.
- Selección múltiple, seleccionar todo, limpiar selección.
- Importación múltiple con el motor existente `MediaImporter` /
  `UniversalZip` / `PackImporter`; no se duplica el motor.
- Resultado real por archivo: pack válido, medios importados o error
  (ZIP dañado, sin manifest, no compatible).
- Desde un pack importado se puede lanzar la incorporación oficial a
  WhatsApp Messenger o Business.
- La pantalla usa el fondo futurista compartido y los colores del tema activo.
- **Centro de Archivos** migrado a Compose: lista los archivos reales, filtra por
  ZIP/STK/WEBP/MP4/PNG/OGG, ordena, comparte, abre, guarda con SAF y mueve a la
  papelera. Conserva un puente a las opciones avanzadas antiguas.
- **Resultado MP4** migrado a Compose: lista los MP4 generados, comparte
  individual o todos, abre el archivo y abre WhatsApp.
- **15 temas futuristas** globales en `ThemeManager`: Cyberpunk Neon, Matrix
  Green, Holographic Blue, Purple Quantum, Red Plasma, Electric Cyan, Aurora,
  Deep Space, Dark Glass, Titanium, Digital Core, Synthwave, Neon Minimal,
  Quantum Violet y Futuristic White. Incluye selección aleatoria sin repetir el
  anterior y pantalla Compose de selección.
- El tema elegido se guarda y se aplica a las pantallas de Views mediante
  `ThemeManager.load()`, además de a las pantallas Compose.

### Pruebas reales

```text
SAF: /sdcard/Download/StickerSearchTest
  pack_a.zip          9 B
  sub/pack_a.zip      9 B   → marcados como DUPLICADO
  paquete_b.STK       9 B
  valid_pack.zip      29.2 KB
  valid_pack.stk      29.6 KB
  nota.txt            ignorado

Filtro ZIP: 3 resultados
Importar valid_pack.zip:
  "Pack válido: 3 stickers, estáticos, portada 96×96."
  Botones WHATSAPP / BUSINESS disponibles.
Importar pack_a.zip:
  "zip END header not found" (error real, sin ocultarlo)
```

## API oficial de packs y adaptador de audio (2.45.0)

- **API oficial de packs**: se auditó y verificó el contrato de
  <https://github.com/WhatsApp/stickers> sin inventar autoridades, columnas ni
  extras.
- `StickerPackProvider` implementa `metadata`, `metadata/<id>`,
  `stickers/<id>`, `stickers_assets` y `openAssetFile`, con las columnas
  oficiales y `com.whatsapp.sticker.READ`.
- `WhatsAppStickerApi` construye el intent oficial y **verifica la
  incorporación real** con el provider público
  `sticker_whitelist_check` de Messenger y Business.
- La UI muestra **AÑADIDO Y VERIFICADO** sólo si whitelist responde `1`.
  Si no, muestra **NO CONFIRMADO** o **SIN VERIFICACIÓN PÚBLICA**.
- Nuevo selector de modalidades **A · pack WebP oficial**, **B · MP4
  audiovisual**, **C · sticker sonoro nativo (no disponible)**.
- `AudioStickerProviderAdapter` queda como punto único para la futura API de
  audio; hoy devuelve siempre no disponible y explica por qué.
- `image_data_version` se puede incrementar y reincorporar el pack para que
  WhatsApp relea el contenido.
- Nuevo acceso desde el centro de archivos y desde los submenús de envío.

### Pruebas reales

```text
Contrato: metadata 5 packs, metadata/id 1 fila, 3 WebP 512×512,
          portada PNG 96×96, RESULT provider=OK

Estático 3 stickers  → Messenger 2.26.47.10  whitelist=1
Animado 3×5 s        → Messenger 2.26.47.10  whitelist=1
Estático 3 stickers  → Business 2.26.47.7    whitelist=1
```

WhatsApp abrió su actividad oficial y renderizó los stickers desde el
provider. No se declara audio nativo: el issue oficial 1163 sigue abierto y
WhatsApp confirmó que la API de audio para terceros todavía no existe.

Documentación completa: `docs/ANDROID-STICKERS-API.md`.
Plan y estado Kotlin/Compose: `docs/KOTLIN-COMPOSE-MIGRATION.md`.

## MP4 múltiples según Duración de stickers (2.44.0)

- **GENERAR MP4 CON AUDIO** ya no usa una duración adaptativa única.
- Usa el mismo `StickerPlan` de la sección **Duración de stickers**.
- Genera **un MP4 por segmento**, con:
  - inicio exacto del segmento,
  - duración seleccionada,
  - recorte/centro actual,
  - vídeo H.264,
  - audio AAC,
  - PTS de vídeo y audio desde 0.
- Si se seleccionan 10 s y 5 s, se crean dos MP4: uno de 10 s y otro de 5 s.
- Los archivos se guardan en `Movies/SoundStickerStudio` y en la carpeta externa de la app.
- Se muestra un diálogo con todos los MP4 generados, con **COMPARTIR**, **ABRIR** y **COMPARTIR TODOS LOS MP4**.
- `PROBAR AUDIO` reproduce el primer MP4; los demás están en la lista.
- Se conserva cada archivo como máster individual; no se recodifica dos veces el mismo segmento.

### Prueba real
Vídeo de 16 s, selección 10 s + 5 s:

```text
sound_sticker_10s_1_...mp4
  video/avc  duration=10.000 s  samples=300  firstUs=0
  audio/mp4a duration=10.027 s  samples=470  firstUs=0

sound_sticker_5s_2_...mp4
  video/avc  duration=5.000 s   samples=150  firstUs=0
  audio/mp4a duration=5.013 s   samples=235  firstUs=0
```

`ffprobe` del MP4 de 10 s: H.264 y AAC, ambos `start_time=0`.

## Stickers con sonido: referencias, capacidades y MP4 (2.43.0)

### Auditoría de las referencias
Se clonaron y revisaron las fuentes reales:

- **WA-audio-stickers** (`Shirtep`), licencia **PolyForm Noncommercial 1.0.0**.
  - Usa módulos internos de WhatsApp Web (`window.require`, `WAWebMediaPrep`,
    `WAWebUploadManager`, `WAWebSoundStickerGating`, AB props).
  - El mensaje nativo es `audioStickerMessage(134) → stickerMessage.audioMessage(26)`.
  - El hash `sound-sha256` va en EXIF, pero **no fusiona ni envía** el mensaje.
  - No se copió código por licencia y por depender de APIs privadas de WhatsApp Web.
- **StikSound** (`SilverFeit`), licencias **MIT OR Apache-2.0**.
  - Genera un MP4 H.264/AAC con imagen/GIF + audio.
  - Su propio README confirma que subir el MP4 como sticker sonoro solo funciona
    en WhatsApp Android Beta y depende del despliegue por cuenta; no existe API pública.
  - No se copió código; se adaptó el concepto al motor Android existente.

### Estado real de compatibilidad
Se añadió `WhatsAppCapabilities`:
- Detecta Messenger y Business, versión, código, habilitación y soporte de packs WebP.
- No afirma que un sticker sonoro nativo esté disponible: no hay API pública.
- Estrategia mostrada al usuario:
  1. Sticker sonoro nativo: no disponible desde una APK normal.
  2. MP4 → creador de stickers de WhatsApp Android (Beta/cuenta habilitada).
  3. Compartir MP4 como vídeo con audio.
  4. WebP animado + OGG/Opus asociados, sin presentarlo como nativo.

### Nuevas acciones
- **AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO)** en los dos submenús.
- **GUARDAR MP4 EN GALERÍA Y ABRIR WHATSAPP** para que el usuario complete
  la creación desde el creador nativo si su cuenta lo permite.
- **COMPARTIR MP4 CON AUDIO**, **COMPARTIR WEBP** y **COMPARTIR OGG/OPUS**.
- Selección de Messenger o Business al añadir el pack silencioso.

### Modelos implementados
- **Modelo B**: MP4 único con H.264 + AAC, sincronizado y verificado.
- **Modelo A**: WebP animado + OGG/Opus, EXIF `sound-sha256`, ZIP universal y
  asociación de archivos. No se declara mensaje nativo.
- El MP4 fusionado se conserva como máster en `files/motion`.

### Pruebas reales
- Capabilities:
  - WhatsApp 2.26.47.10, Business 2.26.47.7, ambos habilitados,
  - packs WebP compatibles,
  - sonido nativo no verificable.
- Fusión: H.264 90 muestras + AAC 142 muestras, ambos PTS desde 0, duración 3 s.
- ZIP con audio: `video_1.mp4` H.264 5 s + AAC 5.034 s; Ogg 4.98 s.
- Validador: pack de 3 stickers 10/5/10 s válido; pack de 2 rechazado.
- Sin crashes nuevos.

### Pendientes
- Envío/recepción de `audioStickerMessage` nativo: requiere WhatsApp Web interno
  o una API oficial; no se implementa con APIs privadas. La terminal envía el
  WebP como sticker y el OGG como nota de voz mediante Baileys, sin simular el
  mensaje nativo de sound sticker.
- Asociación de audio **por cada sticker** de un pack: el motor actual conserva
  un par de audio por pack y el MP4; no se declara completada la asociación
  individual de 20 audios distintos.
- Formatos imagen/GIF/WebP + audio externo en un MP4: no implementado; el motor
  actual parte de vídeo con su audio.
- Pruebas dentro de WhatsApp no ejecutadas para no modificar la cuenta.
- Kotlin/Compose: el toolchain Gradle/Kotlin/Compose, dos clases core y una pantalla Compose ya están migrados; queda el resto de la UI en Views.

## Diagnóstico y reparación del motor de fusión (2.42.0)

### Causa raíz encontrada
En `StickerTranscoder`, el timestamp que se entregaba a `EGLExt.eglPresentationTimeANDROID`
usaba el PTS absoluto del vídeo de origen:

```java
EGLExt.eglPresentationTimeANDROID(..., info.presentationTimeUs * 1000L);
```

Cuando el fragmento empezaba después del segundo 0 (recorte), el vídeo se escribía
con PTS de, por ejemplo, 25 s, mientras el audio se normalizaba a 0. El MP4 quedaba
desincronizado: el audio podía parecer ausente o adelantado, y el vídeo empezaba tarde.

### Reparación
- El timestamp de superficie ahora usa el tiempo relativo al primer frame:
  `presentationUs = info.presentationTimeUs - firstPts`.
- `result.lastPtsUs` usa el mismo tiempo relativo.
- El motor existente `StickerTranscoder` se reutilizó; no se creó un segundo motor.
- Se añadió `MediaTrace` con ID de operación, entrada, salida, pistas, muestras,
  duración, bytes, verificación y URI de compartir.
- Se conserva el MP4 fusionado como máster en `files/motion` y se incluye en el ZIP.

### Prueba real de fusión
Vídeo de 6 s con audio, recorte desde 2 s, salida 3 s:

```text
video/avc   samples=90   firstUs=0  lastUs=2966666
audio/mp4a  samples=142  firstUs=0  lastUs=3008000
verify OK
```

`ffprobe`:

```text
h264   start_time=0.000000  duration=3.000000  frames=90
aac    start_time=0.000000  duration=3.029333  frames=142
```

Audio decodificado sin error.

### Prueba del pack con audio
ZIP generado con `video_1.mp4`:

```text
H.264  5.000 s  start 0
AAC    5.034 s  start 0  236 muestras
Ogg    4.980 s
```

El MP4 fusionado contiene ambas pistas y se conserva para vista previa, historial y envío.

### Otras correcciones
- La opción **AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO)** está en los dos submenús.
- Validación de duración animada ≤10 s y mínimo 3 antes de `ENABLE_STICKER_PACK`.
- Selección de WhatsApp Messenger/Business en el nuevo flujo.
- No se declara que WhatsApp acepte audio dentro de un pack nativo: el pack va
  silencioso y el audio se comparte como MP4/WebP/OGG.

### Pruebas no ejecutadas
- Aceptación final dentro de WhatsApp para no modificar la cuenta del usuario.
- Migración a Kotlin/Compose: toolchain y pantalla Compose listos; el resto de la UI sigue en Views.

## Pack animado con audio e importación (2.41.0)

### Nueva opción en los dos submenús
- **AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO)** en:
  - resultado de «Crear pack movimiento con audio para compartir»,
  - «Enviar pack a un chat o grupo»,
  - opciones completas de pack animado.
- Ambos usan el mismo método `addAnimatedPackWithAudio`.
- Permite elegir WhatsApp Messenger o WhatsApp Business si están instalados.
- Si el pack es válido, se añade el pack animado silencioso al panel nativo.
- El audio se conserva y se puede compartir aparte como **MP4**, **WebP** u **OGG/Opus**.
- Se mantiene la opción anterior de añadir pack animado sin audio.

### Limitación real de WhatsApp
El contrato público de packs no admite audio dentro del WebP. La opción no falsea eso:
- añade el pack animado (silencioso) al panel,
- conserva el audio en el MP4/sound sticker,
- ofrece compartirlo como archivo multimedia.

### Corrección de importación animada
- `PackValidator` ahora comprueba la **duración real de cada WebP animado** (≤10 s), además de 3–30 stickers, 512×512, ≤500 KB y portada 96×96.
- `launchAddPack` y `addPackToWhatsApp` validan antes de lanzar `ENABLE_STICKER_PACK`.
- Ya no se envía a WhatsApp un pack de 1–2 stickers o con segmentos de 20/30 s: se muestra el error exacto y la alternativa de compartir el MP4.
- Se verificó un pack animado de 3 stickers (10 s + 5 s + 10 s) con `result=true`; un pack de 2 se rechaza correctamente.
- El provider, metadatos y assets se mantienen con la autoridad y permisos existentes.

### Pruebas
- Validador: pack de 2 → rechazado por mínimo; pack de 3 (10/5/10 s) → válido.
- Duración WebP leída de los chunks ANMF: 10000 ms y 5000 ms.
- Ambas opciones nuevas presentes en el código de los dos submenús.
- Sin crashes nuevos.
- No se ejecutó la aceptación final dentro de WhatsApp para no modificar la cuenta del usuario; se validó el contrato y el Intent.

### Limitación de arquitectura
El motor nuevo usa las mismas APIs nativas y el mismo almacenamiento. La app es mixta: el build ya es Gradle + Kotlin + Compose, pero la mayor parte de la UI antigua sigue en Views para no romper el motor.

## Carga automática y botón MP4 (2.40.1)

- Eliminado el botón **CARGAR VIDEO** de FUENTE.
- Al elegir un vídeo, se carga y activa automáticamente:
  - duración real,
  - fotogramas y fotograma central,
  - ENTREGA y guía de recorte,
  - duración de stickers y vista previa,
  - packs, movimiento, audio y compartir.
- La generación real del MP4 se movió a STICKERS como **GENERAR MP4 CON AUDIO**, junto a:
  - repetir si el vídeo es corto,
  - progreso,
  - **PROBAR AUDIO**.
- `ELEGIR VÍDEO` solicita permiso persistente para conservar el acceso.
- También se cargan automáticamente los vídeos abiertos/compartidos con la app.

### Prueba de carga automática
Vídeo de 6 s:

```text
selected=true
duration=6000
frames=12
selectedFrame=6
export=true
addPack=true
addSticker=true
motionShare=true
motionAudio=true
animated=true
```

Sin crashes nuevos.

## Duración de stickers: multiselección y segmentación (2.40.0)

### Duración real
- `MediaExtractor` y `MediaMetadataRetriever` para la duración real del archivo.
- Se usa la mayor lectura válida dentro del mismo vídeo; al cargar otro vídeo se reinician duración, recorte y plan.
- Si la duración es desconocida o menor de 5 s, el plan muestra 0 stickers.

### Selección múltiple
- Las tarjetas 5 s, 10 s, 20 s y 30 s ahora son independientes y se pueden combinar.
- Al menos una duración debe quedar seleccionada.
- La selección se guarda y se restaura al abrir la app.

### Plan de segmentación
- `StickerPlan` calcula con la duración efectiva del recorte:
  - máxima cobertura con las duraciones seleccionadas,
  - mínimo número de segmentos,
  - prioridad a duraciones mayores en empates,
  - segmentos consecutivos, sin solapamientos ni duplicados,
  - máximo 30 stickers,
  - tiempo usado y sobrante.
- La vista previa muestra: original, recorte, efectiva, selección, total, combinación, usado, sobrante e intervalos.

### Sincronización con generación
- `createAnimatedPack` usa exactamente `plan.segments` y transcribe solo el tiempo usado.
- `StickerPackBuilder.buildAnimatedSegments` crea un WebP por segmento con su duración individual (sin repetir).
- Las imágenes usan un fotograma por segmento (o el fotograma manual más cercano dentro del segmento).
- El pack de imágenes usa los mismos intervalos y completa con relleno si WhatsApp exige 3.
- Si el plan genera menos de 3, se avisa; para añadir a WhatsApp se exige mínimo 3.

### Pruebas realizadas
- Matriz sintética de 5 vídeos/recortes × 8 selecciones (40 casos).
- 60 s: 30→2, 20→3, 10→6, 5→12.
- 70 s: 30+10→2×30+1×10; 30+20→1×30+2×20; 10→7×10; 5→14×5.
- 31 s: 30→1×30; 20+10→1×20+1×10; 10→3×10; 5→6×5.
- 120 s con recorte 25–95 s: usa 70 s efectivos, no 120 s.
- 4 s: 0 stickers.
- Pack animado real 10 s + 5 s: dos WebP con 100 y 50 fotogramas (10000 ms y 5000 ms).
- Pack de imágenes: intervalos [5000, 12500] ms usados; 3 elementos finales (2 del plan + 1 relleno de WhatsApp).
- Sin crashes nuevos.

Nota: para 70 s con 20+10, la regla de minimizar segmentos produce **3×20 + 1×10** (4 segmentos). El ejemplo del enunciado mostraba 2×20+3×10 (5 segmentos), que usa más segmentos; se aplicó la regla explícita de minimizar.

## Centrado libre de fotogramas y vídeo (2.38.0)

### Editor CENTRAR
- Nuevo botón visible **CENTRAR FOTOGRAMA / VÍDEO** en FOTOGRAMAS.
- También en el menú de cada imagen: **Centrar imagen**.
- También en el menú del vídeo: **Centrar vídeo**.
- El editor muestra un cuadrado 512×512 con guías de tercios:
  - arrastrar para centrar libremente,
  - zoom de 1.0× a 3.0×,
  - **CENTRAR (AUTO)** para volver al centro,
  - **APLICAR A ESTA IMAGEN** / **APLICAR AL VÍDEO**,
  - **APLICAR A TODO (FOTOGRAMAS + VÍDEO)**.

### Efecto real
- **Fotogramas**: el recorte se aplica a la extracción de la imagen, a la portada y al pack WebP.
- **Vídeo**: el centro/zoom se aplica al transcodificador 512×512; el MP4, el WebP animado y el audio usan el mismo encuadre.
- **Aplicar a todo** copia el mismo centro/zoom a todos los fotogramas y al vídeo.
- Los thumbnails se regeneran con el nuevo encuadre.

### ENTREGA
- Se añadió una vista previa del **FOTOGRAMA ELEGIDO** debajo del reproductor.
- El vídeo muestra una **guía 512×512** con máscara fuera del recorte y guías de tercios.
- La etiqueta indica:
  - tiempo del fotograma,
  - centro X/Y y zoom de la imagen,
  - centro X/Y y zoom del vídeo.
- Así se puede comparar el fotograma y el vídeo antes de generar el pack.

### Pruebas
- Recorte de fotograma: centro por defecto vs. centro 30 %/35 % + zoom 1.5× → **hash distinto**, el recorte se aplica.
- Transcodificación con recorte personalizado: **512×512**, duración **2048 ms**, archivo válido.
- Editor abierto en pantalla y verificado.
- Sin crashes nuevos.

## Temas aplicados al dashboard y pantalla principal (2.37.0)

### Pantalla principal
- Eliminado el chip **WhatsApp** que estaba encima de TEMAS.
- Eliminada la información redundante de dispositivo/Android/APP/GUÍA RÁPIDA.
- Eliminado el texto **VIDEO A STICKER**.
- **◐ TEMAS** aparece centrado.
- Debajo, centrado y a ancho completo: **INFORMACION**.
- El botón abre el StickerTech Dashboard.

### Tema aplicado al dashboard completo
El dashboard ahora toma de `ThemeManager`:

- Colores de fondo, tarjetas, borde, texto, texto secundario, acento, verde, ámbar y rojo.
- Temas: **personalizado, AMOLED, Material You, claro y oscuro**.
- Estilos: **M3, Glass y MIUIx**.
- **CONTORNOS**: redondeo de tarjetas, botones, píldoras e iconos.
- **Opacidad de tarjeta**: M3 sólido; Glass/MIUIx translúcido según el ajuste.
- El fondo, la rejilla, las partículas, el ecualizador, las insignias y los estados cambian con el tema.
- El icono de estado de WhatsApp usa el color verde/ámbar/rojo del tema.
- Al volver al dashboard se recrea si el tema cambió, para aplicar todo.
- Barra de estado/navegación con iconos claros u oscuros según el fondo.

### Pruebas
- Matriz de **5 temas × 3 estilos = 15 combinaciones** con colores, opacidad y contorno distintos.
- Tema Material You + MIUIx + CONTORNOS 15 % verificado en pantalla.
- CONTORNOS 100 % verificado (tarjetas tipo píldora) y restaurado.
- Sin crashes nuevos.

## Pantalla principal y contornos (2.36.1)

- Eliminada de la pantalla principal la información redundante:
  - «GUÍA RÁPIDA»,
  - fabricante/modelo (nubia NX789J),
  - «Android 16 · API 36»,
  - «APP: v2.36.0»,
  - «Android 12–17».
- Se conservan **◐ TEMA** y **◈ ABRIR STICKERTECH DASHBOARD**.
- El ajuste **CONTORNOS** de la sección TEMAS ahora también se aplica a:
  - el botón del dashboard en la pantalla principal,
  - todas las tarjetas del dashboard,
  - la cabecera, píldoras de estado, botones y paneles internos del dashboard.
- El redondeo se recalcula al volver al dashboard y al cambiar el tema.
- Probado con CONTORNOS al **100 %** (tarjetas tipo píldora) y restaurado a **50 %**.

## StickerTech Dashboard (2.36.0)

Módulo de diagnóstico integrado en la app, accesible con **◈ ABRIR STICKERTECH DASHBOARD**.

### Datos reales
- **Dispositivo**: `Build.MANUFACTURER`, `MODEL`, `BRAND`, `DEVICE`, `VERSION.RELEASE`, `SDK_INT`.
- **App**: `PackageInfo` real (versión, código, DEBUG/RELEASE); sin versiones manuales.
- **WhatsApp**: `com.whatsapp` y `com.whatsapp.w4b` con `PackageManager`:
  - instalado, habilitado, `versionName`, `longVersionCode`,
  - respuesta real al Intent `com.whatsapp.intent.action.ENABLE_STICKER_PACK`.
  - Estados: **LISTO** (verde), **NO INSTALADO** (rojo), **INCOMPATIBLE** (ámbar), **ERROR** (rojo).
- **Compatibilidad**: `minSdkVersion` y `targetSdkVersion` reales; `deviceSdk >= minSdk` para compatibilidad. `targetSdk` no se trata como máximo.
- **Tema**: `Configuration.UI_MODE_NIGHT_MASK`, actualizado al cambiar el sistema.
- **API Level → Android**: mapper 19–37 y salida genérica para desconocidos.

### Interfaz
- Estética Dark Tech / Glassmorphism con fondo `#071214 → #0A191E`.
- Encabezado con icono teal/navy, 5 barras animadas, punto dorado pulsante, título y subtítulo.
- Tarjetas de WhatsApp con insignia, versión, estado, pulso de 2.5 s y shimmer.
- Cuadrícula de 4 tarjetas: Dispositivo, Android/API, Versión de la app y Compatibilidad.
- Aparición escalonada de 100 ms, elevación al tocar y adaptación a 1/2 columnas.
- Fondo con rejilla 3D, circuitos, partículas cian/esmeralda y barridos diagonales.
- Pie con tema real, aviso de datos locales y hora de última lectura.
- Respeta animaciones reducidas del sistema.

### Integración y privacidad
- No reemplaza ninguna función existente.
- Sin permisos nuevos; visibilidad de WhatsApp mediante `<queries>`.
- Sin `QUERY_ALL_PACKAGES`, sin red, sin ADB, sin acceder a conversaciones.
- Si WhatsApp no está, crear/guardar stickers sigue funcionando.
- Actualización al volver a la app, al cambiar paquetes y con **ACTUALIZAR**.

### Pruebas reales en el dispositivo
- Dispositivo: nubia NX789J, Android 16 / API 36.
- App: Laboratorio de Stickers v2.35.0 (código 63, DEBUG).
- WhatsApp Messenger 2.26.47.10: **LISTO**.
- WhatsApp Business 2.26.47.7: **LISTO**.
- Compatibilidad: min API 31, target API 37, dispositivo API 36 → **COMPATIBLE**; target superior no bloquea.
- Tema claro/oscuro: `dark=false` / `dark=true` detectados correctamente.
- API mapper: 21→Android 5.0, 26→8.0, 31→12, 36→16, 99→Android API 99.
- Sin crashes nuevos.

### Limitación de arquitectura
Histórico: el dashboard se implementó en Views nativas sobre el proyecto Java. El build ya migró a Gradle + Kotlin + Jetpack Compose, pero la pantalla Compose se retiró a petición del usuario; queda migrar el resto de pantallas de Views de forma incremental para no romper el motor.

## Centro de archivos, papelera y formatos (2.35.0)

### Limpiar centro de archivos
- Botón rojo **LIMPIAR CENTRO DE ARCHIVOS** en el Centro de archivos.
- Abre una selección múltiple con el mismo estilo del apartado FOTOGRAMAS:
  - seleccionar/deseleccionar cada archivo,
  - SELECCIONAR TODOS,
  - DESELECCIONAR TODOS,
  - contador de seleccionados,
  - confirmación antes de mover a la papelera.
- Los archivos se mueven a una **papelera persistente**; no se borran al instante.
- El Centro se actualiza y muestra un aviso con el resultado.

### Papelera de reciclaje
- Apartado independiente accesible desde el Centro de archivos.
- Muestra nombre, formato, tamaño y fecha de eliminación.
- Restaurar individual, múltiple o todos.
- Eliminar permanentemente individual, múltiple o vaciar toda la papelera.
- Confirmaciones antes de restaurar, eliminar o vaciar.
- Conflictos de nombre: **CONSERVAR AMBOS (renombrar)** o **REEMPLAZAR**.
- La papelera persiste en `files/trash/trash.json` tras cerrar y reabrir.
- Solo se gestionan archivos generados (`shared`, `stickerpacks`, `motion`).
  Los originales importados (`imported_media`) y archivos externos quedan protegidos.

### Formatos de exportación
- Selector **EXPORTAR CON FORMATO…** en el Centro de archivos y en el diálogo de envío:
  - **ZIP**: `STK_PK-AAAA-MM-DD-WA0001.zip`
  - **STK comprimido**: `STK_PK-AAAA-MM-DD-WA0001.stk`
  - **STK individual**: `STK-AAAA-MM-DD-WA0001.stk`
  - **WebP individual**: `STK-AAAA-MM-DD-WA0001.webp`
- STK real con `stk.json` + `manifest.json` + compresión; no es un ZIP renombrado.
- El selector muestra solo formatos compatibles: con varios stickers solo ZIP/STK comprimido; con uno, también STK/WebP individual.
- El archivo exportado se puede compartir, guardar con SAF, abrir o enviar a la papelera.
- La importación acepta STK real y también .stk antiguos.

### Fechas y contadores
- Fecha automática `AAAA-MM-DD` en cada archivo nuevo.
- Cuatro contadores persistentes e independientes:
  - `ZIP_COUNTER`
  - `STK_PACKAGE_COUNTER`
  - `STK_SINGLE_COUNTER`
  - `WEBP_SINGLE_COUNTER`
- No se incrementan al copiar, compartir, restaurar o volver a exportar el mismo archivo.
- No se reutilizan números de archivos eliminados.
- Operaciones atómicas con reserva/rollback si falla la escritura.

### Pruebas realizadas
- Papelera: mover → listar → restaurar → eliminar permanente: **OK**.
- Integridad: 131072 bytes → 131072 bytes; contenido restaurado: **OK**.
- Persistencia tras reiniciar: **1 entrada conservada: OK**.
- Conflicto de nombres: original y `(restaurado 1)` conservados: **OK**.
- Vaciar papelera: **1 eliminado, 0 restantes**.
- Formatos: ZIP, STK comprimido, STK individual y WebP individual generados y reimportados: **OK**.
- Contadores independientes: ZIP=4, STK_PACKAGE=4, STK_SINGLE=4, WEBP=4 tras varias exportaciones.
- Sin crashes nuevos.

## Compartir con otras aplicaciones (2.34.0)

- Sustituido el proveedor propio por **AndroidX FileProvider** (`com.dujani.soundsticker.files`) con `res/xml/file_paths.xml`.
- Todos los archivos generados (ZIP, .STK, .wastickers, WebP, MP4, OGG) se comparten con URI `content://` y permiso temporal de lectura (`FLAG_GRANT_READ_URI_PERMISSION` + `ClipData`).
- Se concede lectura temporal a las apps que resuelven el intent para evitar fallos en exploradores de fabricantes.
- Nuevo **CENTRO DE ARCHIVOS** en la sección STICKERS:
  - COMPARTIR con cualquier app.
  - GUARDAR en la carpeta elegida con el selector SAF de Android.
  - ABRIR con un explorador o visor externo.
- `GUARDAR COMO…` usa `ACTION_CREATE_DOCUMENT` (SAF) y verifica que la copia tenga el mismo tamaño que el original.
- Si no hay selector de carpetas, se guarda en `Download/StickerWhatsApp/`.
- Se validan existencia, tamaño, legibilidad, MIME y nombre antes de compartir.
- Se corrigió el cierre `BadTokenException` cuando un ZIP termina en segundo plano.
- Probado:
  - FileProvider: **80 archivos, 80 OK**, lectura completa y MIME correcto.
  - Copia SAF: **262144 bytes → 262144 bytes OK**.
  - Nombres largos, espacios y caracteres especiales incluidos.
  - Archivos desde 516 B hasta 5.4 MB.

## Opciones con el vídeo y el fragmento (2.33.0)

- Las últimas opciones usan directamente el vídeo cargado, sin exigir exportar antes un MP4.
- `AÑADIR STICKER` y `AÑADIR PACK DE STICKERS` detectan el apartado activo:
  - FOTOGRAMAS: crean stickers estáticos.
  - VÍDEO: crean stickers animados del fragmento.
- **FOTOGRAMAS / imágenes sin movimiento**:
  - `AÑADIR STICKER`, `AÑADIR PACK DE STICKERS` y `CREAR PACK IMAGEN PARA COMPARTIR` usan los fotogramas seleccionados.
  - Si hay un fragmento INICIO–FIN, solo se usan fotogramas dentro de ese fragmento.
  - Si no hay fotograma dentro, se usa el inicio del fragmento.
- **VÍDEO / movimiento**:
  - `AÑADIR PACK DE MOVIMIENTO`, `CREAR PACK MOVIMIENTO SIN AUDIO` y `CREAR PACK MOVIMIENTO CON AUDIO` transcriben el fragmento elegido.
  - Se respeta INICIO/FIN y el vídeo recortado.
  - Un vídeo de 6 s con sticker de 5 s genera 3 stickers completos de 5 s (mínimo de WhatsApp), no un sticker corto de 1 s.
- **ENVIAR PACK A UN CHAT O GRUPO**:
  - Si ya existe un pack, lo envía.
  - Si no existe, crea el pack de imagen con los fotogramas del fragmento y abre el envío.
- **Movimiento con audio**:
  - Genera el MP4 con audio del fragmento, el WebP animado y el Ogg/Opus.
  - La duración del audio coincide con la duración real del sticker.

## Reproductor nativo ExoPlayer (2.33.0)

- Sustituido `VideoView` por **ExoPlayer/Media3 1.4.1** con `SurfaceView`.
- Reproduce el archivo original sin recodificar ni reducir calidad.
- Compatible con cualquier formato que el teléfono pueda decodificar:
  - MP4/H.264/AAC
  - WebM/VP8/VP9 + Opus/Vorbis
  - MKV/H.264/HEVC/AAC
  - AVI/MPEG-4/MP3
  - MOV/M4V/3GP/TS y otros contenedores habituales
- Probado en el dispositivo:
  - MP4 854×480
  - WebM VP9 720×1280
  - MKV H.264 1280×720
  - AVI MPEG-4 640×480
- Vídeo vertical: centrado y escalado a su proporción real.
- Vídeo horizontal: ocupa el ancho de ENTREGA y ajusta el alto a su proporción.
- Sin controles superpuestos; PLAY/STOP al centro y -5/+5 a los lados.
- Si el formato no se puede abrir, muestra el error y conserva el póster.
- Se cargan automáticamente los vídeos abiertos o compartidos con la app.

## Duración adaptada al vídeo (2.32.0)

- El sticker usa la mayor duración disponible que quepa en el vídeo: 5, 10, 20 o 30 s.
- Verificado:
  - 6 s → sticker de **5 s**.
  - 30 s → sticker de **30 s**.
  - 31 s → sticker de **30 s**.
  - 10 s → **10 s**; 20 s → **20 s**.
- La duración del vídeo se toma con `MediaMetadataRetriever`/extractor y se conserva la mayor lectura entre ambos.
- El MP4 y el pack de movimiento usan esa duración efectiva.
- El nombre del MP4 refleja la duración adaptada.

## Reproducción y escala del vídeo (2.31.0)

- El vídeo de ENTREGA se reproduce realmente; verificado con `pos` avanzando y duración del archivo.
- Vídeo **vertical**: se muestra centrado, a altura limitada, sin deformarse.
- Vídeo **horizontal**: ocupa el ancho del apartado ENTREGA y ajusta su alto a la escala real del vídeo.
- El póster también respeta la escala.
- Se cargan automáticamente como fuente los vídeos abiertos con la app (`ACTION_VIEW`) o compartidos con ella (`ACTION_SEND` / `SEND_MULTIPLE`).
- Al cargar el vídeo se activan FOTOGRAMAS, packs, duración y envío.

## Reproductor sin controles superpuestos (2.30.0)

- El vídeo de ENTREGA se muestra con póster en HD (768) y el reproductor usa el archivo original, sin recodificar.
- Sin `MediaController`: no aparecen controles encima del vídeo.
- Controles debajo, en orden: **⏪ -5 s**, **▶ PLAY**, **■ STOP**, **+5 s ⏩**.
- PLAY/STOP quedan en el centro; retroceder a la izquierda y adelantar a la derecha.
- El reproductor empieza en INICIO, se detiene en FIN y no se queda en bucle.
- Poster HD para que el vídeo se vea antes de pulsar PLAY; se oculta al reproducir.

## Secciones simplificadas y reproductor (2.29.0)

- Eliminada la tarjeta **PROCESO** de la pantalla.
- `CARGAR VIDEO`, el interruptor de repetición y el progreso pasan a **FUENTE**.
- **ENTREGA** queda solo para reproducir el vídeo/fragmento seleccionado o cortado, con:
  - **▶ PLAY**
  - **■ STOP**
  - **⏪ -5 s**
  - **+5 s ⏩**
- El reproductor empieza en INICIO y se detiene al llegar a FIN.
- Los packs, duración y envío pasan a la sección **STICKERS**.

## Contador exacto por duración (2.28.0)

- El cálculo usa milisegundos reales del vídeo/fragmento: `floor(duración_ms / (segundos × 1000))`.
- Las tarjetas y la creación usan el mismo número; ya no se generan stickers de más por redondear segundos.
- Verificado:
  - 60 s → 5 s: 12 · 10 s: 6 · 20 s: 3 · 30 s: 3 (mínimo).
  - 59 s → 5 s: 11 · 10 s: 5 · 20 s: 3 · 30 s: 3.
  - 120 s → 5 s: 24 · 10 s: 12 · 20 s: 6 · 30 s: 4.
- Máximo 30 stickers; si el cálculo da menos de 3 se completa y se marca `(mín.)`.

## CARGAR VIDEO y pack de stickers de imagen (2.27.0)

- El botón `GENERAR STICKER` ahora se llama **CARGAR VIDEO**
- El botón **AÑADIR PACK DE STICKERS** toma los fotogramas seleccionados y los añade como WebP de imagen, no como vídeo.
- Ya no exige haber generado el MP4: si hay fotogramas seleccionados, el pack de imágenes se puede añadir.
- Si eliges menos de 3 fotogramas, se completa con relleno transparente.
- Se eliminó el texto dinámico que convertía el botón en “AÑADIR PACK DE VÍDEO (MOVIMIENTO)”.

## Cantidad de stickers según la duración (2.25.0)

- El número de stickers se calcula con la duración real del vídeo o del fragmento elegido:
  - 60 s / 30 s → 2 (la app genera 3 por el mínimo de WhatsApp).
  - 60 s / 20 s → 3.
  - 60 s / 10 s → 6.
  - 60 s / 5 s → 12.
- Las tarjetas de duración muestran el número calculado y se actualizan en tiempo real al mover INICIO/FIN, al cortar el vídeo o al cargar/eliminar un vídeo.
- Sin vídeo, la cantidad es **0 stickers** y no se puede generar el pack.
- Máximo 30 stickers por pack (límite de WhatsApp). Si el cálculo da menos de 3, se completa con repeticiones y se indica `(mín.)`.
- El vídeo intermedio se genera con la duración del fragmento, no con 30 s fijos.

## Sin vista previa y corte exacto (2.24.0)

- Se quitó el reproductor de vista previa de la sección de fragmento; la selección se hace con la línea de tiempo, las miniaturas y los marcadores rojos.
- `CORTAR VÍDEO` reemplaza el vídeo de trabajo por **solo el fragmento seleccionado**. Lo que estaba fuera de INICIO/FIN no queda en el proyecto.
- El corte se genera primero en 512×512 con audio para garantizar que sea reproducible; si el vídeo no tiene audio se usa el corte directo sin recodificar.
- El archivo original del teléfono no se borra; solo cambia el vídeo de trabajo de la app.

## Sección unificada y marcadores táctiles (2.23.0)

- En FOTOGRAMAS solo se muestra una cosa: si eliges FOTOGRAMA aparecen los fotogramas; si eliges VÍDEO aparece el reproductor y el fragmento.
- Los marcadores rojos de inicio/fin se arrastran con el dedo; también se pueden ajustar con las barras rojas.
- El reproductor repite solo el fragmento seleccionado.
- El menú táctil del vídeo tiene el mismo formato que el menú de un fotograma: miniatura, título, acciones y cancelar.
- `CORTAR VÍDEO` usa el fragmento seleccionado y conserva la calidad original.

## Marcadores rojos arrastrables (2.22.0)

- Los marcadores rojos de **INICIO** y **FIN** se pueden arrastrar directamente con el dedo sobre la línea de tiempo.
- El reproductor muestra y repite solo el fragmento seleccionado.
- En modo VÍDEO se oculta la fila de fotogramas y se muestra el reproductor dentro de la misma tarjeta FOTOGRAMAS, sin crear otro apartado.
- Al tocar la línea de tiempo se abre el menú con seleccionar fragmento, cortar y eliminar.

## Reproductor y corte de vídeo (2.21.0)

- En modo **VÍDEO** aparece un reproductor del vídeo completo con controles.
- Al tocar o mantener pulsada la línea de tiempo o el reproductor se abre el menú:
  - **SELECCIONAR FRAGMENTO**: diálogo con inicio y final rojos y vista del fragmento.
  - **CORTAR VÍDEO**: corta el fragmento sin recodificar, conservando la calidad, y lo guarda en la galería como nuevo vídeo de trabajo.
  - **ELIMINAR VÍDEO**: quita el vídeo seleccionado.
- El fragmento elegido se usa en el MP4 y en el pack de movimiento; se puede ajustar ilimitadamente.

## Fotogramas completos y fragmento de vídeo (2.20.0)

- **FOTOGRAMAS** extrae 2 fotogramas por segundo (máximo 120) de todo el vídeo, no solo 8.
- En modo **VÍDEO** aparece una línea de tiempo con el vídeo completo y dos marcadores rojos de **INICIO** y **FIN**.
- El fragmento elegido se usa para el MP4 y para el pack de movimiento; se puede ajustar sin límite de veces.
- Al tocar o mantener pulsada la línea de tiempo se abre el menú **SELECCIONAR FRAGMENTO / ELIMINAR VÍDEO**.
- **ELIMINAR VÍDEO** borra la selección y deja la app lista para elegir otro.
- Las tarjetas de duración muestran **30 stickers** para 5, 10, 20 y 30 s; los stickers repetidos se copian sin recodificar para que el proceso sea más rápido.
- Nota: WhatsApp solo admite 10 s por sticker animado; las opciones 20/30 s pueden ser rechazadas por WhatsApp.

## Interfaz limpia y MP4 hasta 30 s (2.19.0)

- Eliminados los iconos **?** y las descripciones largas de las tarjetas; quedan títulos, datos y botones.
- `GUÍA RÁPIDA` ya no lleva el signo de interrogación.
- El MP4 con audio puede usar **hasta 30 s** desde el fotograma elegido; el creador nativo de WhatsApp puede recortarlo a 10 s.
- Se mantienen los datos técnicos de salida y los estados dinámicos.

## Fuente sin límite de duración (2.18.0)

- El vídeo de origen puede durar cualquier tiempo: no se rechaza ni se corta al importar.
- El MP4 del sticker usa hasta 10 s **desde el fotograma elegido**; si el fotograma está al final, se usa el segmento disponible.
- El pack de movimiento usa hasta 30 s desde ese mismo punto y reparte en stickers de 5 o 10 s.
- El límite de 10 s por sticker sigue siendo de WhatsApp, no de la fuente.

## Lista de datos del dispositivo (2.17.2)

Encima de `◐ TEMA` se muestra una lista:

- Texto en la misma tipografía monoespaciada, tamaño 10 y mayúsculas que `GUÍA RÁPIDA`.
- Fabricante y modelo (`NUBIA NX789J`).
- Versión de Android y API (`ANDROID 16 · API 36`).
- **APP**: solo la versión (`V2.17.2`).
- `ANDROID 12–17` (compatibilidad, sin etiqueta).

Se eliminó la línea duplicada de versión debajo del chip de WhatsApp.

## Calidad HD (2.16.0)

- WebP estático: intenta **sin pérdida**; si supera 99 KB baja la calidad lossy desde 100 hasta 30 manteniendo el máximo posible bajo 100 KB.
- WebP animado: bitrate inicial **400 kbps** y escalones hasta 60 kbps; se queda con el mayor que quepa en 500 KB.
- MP4: vídeo **2,5 Mbps** y audio **96 kbps**; Ogg/Opus del sound sticker a **64 kbps**.
- Los ZIP se guardan **sin recompresión** (`Deflater.NO_COMPRESSION`), conservando los bytes originales de WebP/MP4/Ogg.
- La pantalla principal muestra, encima de `◐ TEMA`, el **modelo del teléfono** y **Android/API** (`nubia NX789J · Android 16 · API 36`).
- Límites reales de WhatsApp: 512×512, 100 KB estático y 500 KB animado; la calidad HD se aplica dentro de esos límites.

## Contornos ajustables (2.15.0)

- En **TEMA → CONTORNOS** hay un control del **1% al 100%** para el redondeo de todos los contornos.
- Presets: **CUADRADO 1%**, **SUAVE 25%**, **REDONDEADO 50%**, **PÍLDORA 100%**.
- Se aplica a tarjetas, botones, diálogos, menús, vista previa de packs y opciones de envío.
- Se guarda en `theme` (`corner_percent`) y se restaura al reiniciar.

## Compartir WebP con otras apps y duración persistente (2.14.0)

- `ENVIAR SELECCIONADOS A WHATSAPP` mantiene el envío directo.
- `COMPARTIR SELECCIONADOS CON OTRA APP` abre el selector del sistema con todas las apps instaladas.
- `ENVIAR TODOS LOS STICKERS .WEBP A WHATSAPP` y `COMPARTIR TODOS LOS .WEBP CON OTRA APP` hacen lo mismo para el pack completo.
- `COMPARTIR TODOS LOS WEBP ANIMADOS` también ofrece la variante para cualquier app.
- La **duración de cada sticker** (5/10/20/30 s) se guarda en `sound_sticker` y se restaura al reiniciar; ya no vuelve a 5 s.
- Se eliminó por completo la opción **AÑADIR VIDEO CON AUDIO** y su menú.

## Enviar pack de vídeo con audio y temas (2.12.0)

- **ENVIAR PACK A CHAT O GRUPO** muestra para packs animados `ENVIAR PACK DE VÍDEO CON AUDIO`, que crea el pack, el MP4 y el sound sticker, y abre la vista previa con todas las acciones: enlace, ZIP, .STK, WebP animados para cualquier app, explorador, añadir a WhatsApp, guardar y Baileys.
- `AÑADIR PACK ANIMADO A WHATSAPP (SIN AUDIO)` avisa antes: el contrato público de packs no admite audio. Para audio nativo se usa `AÑADIR CON AUDIO (BAILEYS)` o el creador de WhatsApp.
- Los diálogos de **enviar pack** ahora aplican el tema global y los fondos de opción (`TEMA → FONDOS DE LAS OPCIONES`), radio MIUIX y desenfoque GLASS, igual que el resto de la interfaz.
- El audio Ogg/Opus se ajusta a la duración real del primer sticker (5 s o 10 s).

## Vista previa con audio del pack de vídeo (2.11.0)

- `AÑADIR VIDEO CON AUDIO` abre el menú de añadir (pack animado, ZIP con audio o vídeo con audio) y `CREAR PACK MOVIMIENTO CON AUDIO PARA COMPARTIR…` abre la vista previa real: WebP animado + botón `REPRODUCIR STICKER + AUDIO`.
- El Ogg/Opus se recorta a la duración real del primer sticker (5 s o 10 s), no a 10 s fijos; así el audio coincide con la animación.
- Se muestra el nombre del ZIP, tamaño del audio, hash y todas las acciones: enviar ZIP, enviar .STK, añadir pack animado, guardar en Descargas, comando Baileys y opciones completas.
- El pack que WhatsApp añade con `ENABLE_STICKER_PACK` es animado y silencioso; el audio pertenece al sound sticker WebP+Ogg y al MP4 del ZIP. La app lo indica en la vista previa para no confundir.

## WebP + Ogg + protobuf y envío nativo (2.10.0)

- El ZIP de `CREAR PACK MOVIMIENTO CON AUDIO PARA COMPARTIR…` incluye:
  - `sound_sticker.webp` con EXIF `0x5741` y `sound-sha256`.
  - `sound_sticker.ogg` Ogg/Opus 48 kHz mono.
  - `sound_sticker.json` con hashes y el descriptor del campo `134`.
  - `sound_sticker.proto` con el esquema `audioStickerMessage → message → stickerMessage.audioMessage`.
- La app **no puede enviar** el mensaje nativo por intents públicos: WhatsApp exige una sesión cifrada y el protobuf privado. Para el envío nativo real se incluye `tools/wa-sound-bridge/bridge.js` (Baileys + `wa-sound-sticker`), que lee el ZIP y envía el par WebP+Ogg como sound sticker nativo.
- En el resultado de movimiento con audio: `GUARDAR ZIP EN DESCARGAS` y `COPIAR COMANDO BAILEYS`; el comando queda listo para Termux.

## Opciones individuales, explorador y movimiento con audio (2.9.0)

- **Enviar sticker individual** ahora tiene las mismas funciones que el pack completo: además de `ENVIAR SELECCIONADOS`, el botón `MÁS OPCIONES: PACK/ENLACE/ZIP/.STK` crea un pack con los stickers marcados (1 o varios) y abre enlace App Link, ZIP, .STK, añadir a WhatsApp y envío de todos los .webp.
- **Explorador de archivos** (`ACTION_OPEN_DOCUMENT`) en el menú principal de envío, en `ENVIAR STICKER INDIVIDUAL`, en `PACK COMPLETO` y al abrir un ZIP importado. Busca `.zip` y `.stk` en el teléfono; al elegirlos se descomprimen, detectan por bytes y muestran la vista previa y la selección.
- **CREAR PACK MOVIMIENTO CON AUDIO PARA COMPARTIR…** en `PREPARAR PARA COMPARTIR`: genera el pack WebP animado, el MP4 con audio y el par sound sticker (WebP con EXIF 0x5741 + Ogg/Opus 48 kHz), y deja un ZIP listo con botones para enviar ZIP, enviar .STK, añadir el pack o ver todas las opciones.
- El ZIP resultante se llama `STK_PK-AAAAMMDD-WA####.zip`; el contador y la fecha se actualizan.

## Abrir ZIP/.stk y seleccionar stickers (2.8.0)

- Al abrir un ZIP desde WhatsApp, la app lo descomprime y muestra la vista previa del pack, una lista de todos los stickers con casilla y botón `VER`, y `AÑADIR SELECCIONADOS`: crea un pack nuevo solo con los elegidos (mínimo 3, repite si hace falta) y abre `ENABLE_STICKER_PACK`.
- También se listan los MP4 y los sound stickers (`WebP + Ogg`) incluidos; se pueden reproducir, guardar, enviar o abrir el creador.
- La app se registra para `application/zip`, `.zip`, `application/octet-stream` y `.stk`, y detecta el contenido real por los bytes (ZIP, WebP, PNG/JPEG, MP4), sin depender del nombre.
- Formato exclusivo `.stk`: mismo ZIP universal, pero solo lo abre esta app; al compartirlo en WhatsApp se abre directamente con vista previa.
- La app se ofrece para **cualquier archivo** compartido (`content://` + `*/*`), además de ZIP, `.stk`, WebP, imágenes y MP4.
- Primera vez: si Android muestra «Abrir con», elige **Laboratorio de Stickers** y **Siempre** para que los próximos archivos, ZIP y `.stk` se abran solos. Android no permite a una app autoasignarse como predeterminada sin esa confirmación del usuario.

## ZIP universal, multi-envío y sonido (2.7.0)

- **Vista previa real** antes de enviar: portada, nombre, autor, número de stickers y miniaturas. Los WebP animados se reproducen con `ImageDecoder`/`AnimatedImageDrawable`; los estáticos muestran su transparencia.
- **Sticker individual**: al elegir uno se abre una vista previa grande con reproducción. Desde ahí:
  - `ACTION_SEND` con `image/webp` y URI de contenido con permiso temporal.
  - `CREAR ENLACE DE PACK DE 1 STICKER`: crea 3 copias del sticker (mínimo de WhatsApp), las sube y comparte un App Link para que el destinatario las añada con `ENABLE_STICKER_PACK`.
- **Pack completo**: vista previa, enlace App Link, `AÑADIR A MI BANDEJA DE WHATSAPP` y `ENVIAR TODOS LOS STICKERS .WEBP` (los archivos salientes son WebP reales, no un ZIP).
- **Validación previa** (`PackValidator`): 3–30 stickers, 512×512, WebP estático ≤100 KB, animado ≤500 KB, sin mezclar tipos, portada PNG 96×96 ≤50 KB. Si algo no cumple, se explica y no se envía.
- **Importación**: normaliza la portada a 96×96, comprueba tamaños/dimensiones y detecta el tipo real por los chunks RIFF/WebP. El pack importado muestra la misma vista previa y el botón `AÑADIR A MI BANDEJA DE WHATSAPP`.
- **ZIP universal**: `STK_PK-AAAAMMDD-WA####.zip` con contador persistente (WA0001, WA0002…) y fecha actual en cada envío con MIME `application/zip` y nombre de archivo visible. Contiene el pack WebP, el MP4 con audio, el par sound sticker (`sound_sticker.webp` con EXIF 0x5741 + `sound_sticker.ogg` Opus 48 kHz) y `README.txt`. Se comparte con ACTION_SEND; el destinatario lo abre con la app.
- **Multi-envío**: en «ENVIAR PACK» puedes marcar varios stickers WebP y enviarlos a la vez con ACTION_SEND_MULTIPLE, además del envío individual.
- **Archivos sueltos**: la app acepta WebP (crea pack de 3 copias), PNG/JPG (convierte a WebP 512×512) y MP4 (guardar, enviar o abrir el creador de WhatsApp).
- **20/30 s**: las tarjetas muestran 2 y 1 stickers como las demás opciones; internamente se dividen en segmentos de 10 s porque WhatsApp rechaza stickers animados mayores.

## Terminal integrada y CLI en español (2.59.0 – 2.61.6)

- **Terminal real** con PTY dentro de la app: se reutilizan `terminal-emulator` y
  `terminal-view` de Termux (v0.118.3, Apache 2.0) adaptados a Compose con
  `AndroidView`. **No requiere Termux instalado**, ni root, ni Shizuku, ni ADB.
- **Conserva la identidad visual del panel**: mismo fondo degradado, cabecera,
  tarjeta numerada, botones con contorno y espaciados; solo el contenido de la
  consola es monoespaciado. La letra se ajusta entre 7 y 18 sp con `−`/`+`.
- **Android 16 / targetSdk 36**: el sistema bloquea `execve` en el directorio
  privado (comprobado: `EACCES`). Por eso los binarios viven en `lib/` del APK
  (ejecutable) y los guiones se interpretan con `/system/bin/sh`.
- **Node.js 24.22.3 ARM64 real** empaquetado como `libnode.so` y ejecutado en
  el dispositivo: `NODE_OK v24.22.3 arm64 android`, ICU completo
  (`INTL_OK 1.234.567,89`) y OpenSSL (`CRYPTO_OK`), verificado por pruebas.
- **FFmpeg/FFprobe 9.1 LGPL-2.1+** compilados para arm64 y empaquetados
  (`libffmpeg.so`, `libffprobe.so` + `libav*`/`libsw*`, 8,8 MB). Sin GPL, sin
  `libx265` y sin red. `analizar`, `extraer`, `convertir`, `crear`,
  `previsualizar`, `validar` e `informe-calidad` funcionan con medios reales.
- **Par sound sticker**: WebP animado 512×512 a 15 fps (≤500 KB, ≤10 s) + OGG
  Opus 48 kHz mono. El audio se alinea con la animación real: se rellena con
  silencio si es más corto y se recorta si es más largo.
- **CLI `sticker` en español**: `sticker ayuda`, `sticker diagnostico`,
  `sticker audio ...`, `sticker video ...` y `sticker whatsapp ...`, con
  parámetros `--duracion`, `--video`, `--audio`, `--formato`, `--calidad`,
  `--resolucion`, `--destino`, `--chat`, `--grupo`, `--pais`,
  `--sobrescribir`, `--forzar`. Los errores son honestos y usan códigos
  documentados (0–5).
- **WhatsApp con Baileys 7.0.0**: `sticker whatsapp iniciar` vincula este
  dispositivo como **secundario** mostrando un QR real (o un código de 8
  dígitos con `--codigo <teléfono>`). La sesión principal del teléfono no se
  cierra. También `estado`, `perfil`, `validar`, `paises`, `limpiar`, `grupos`,
  `enviar` y `cerrar`.
- **Sound sticker nativo, sin ZIP**: `sticker whatsapp enviar-audio` genera el
  WebP animado y el OGG/Opus con el FFmpeg interno y los envía como **un solo
  mensaje** `audioStickerMessage` (campo 134). No hay ZIP ni dos adjuntos
  sueltos. `--chat` es el número internacional con prefijo de país y solo
  dígitos (ej. `5215512345678` = 52 México + 15512345678) o local con
  `--pais MX`; se normalizan `+`, espacios, guiones y paréntesis, y se
  comprueba con WhatsApp que la cuenta exista. `--chat yo` envía a tu propio
  chat, sin escribir el número.
- **Asociación de audio por sticker del pack**: `sticker audio lote --video
  VIDEO.mp4 --audio-dir CARPETA --duracion 5` divide el vídeo en segmentos y
  asigna un audio distinto a cada sticker (`sticker_01.webp/.ogg`,
  `sticker_02…`). `sticker whatsapp enviar-lote --destino CARPETA --chat
  NUMERO` los envía uno a uno, cada uno como sound sticker nativo.
- **Protocolo verificado sin red**: Baileys 7.0.0 no conoce el campo 134 ni
  `StickerMessage.audioMessage`; la app parchea `proto.Message.encode/decode`
  en tiempo de ejecución sin modificar `node_modules`. Una prueba con socket
  simulado comprueba que el mensaje contiene el campo 134, el WebP animado
  512×512 y el `audioMessage` con su URL. La recepción/reproducción real en
  otro dispositivo sigue pendiente de verificación y no se declara compatible
  por adelantado.
- **Extracción de textos real**: `sticker texto extraer <archivo>` y
  `sticker texto lote <carpeta>` leen el ZIP (`contents.json`), el WebP
  (JSON del chunk EXIF) y el `.stk` (protobuf genérico) sin modificar el
  original. Devuelven nombre, editor, identificador, enlaces, emojis, texto
  accesible, tipo, dimensiones, fotogramas, duración y `sound-sha256` cuando
  existe. Salida legible o JSON con `--formato json` y `--destino`.
- **Vinculación robusta**: la versión del cliente se toma de la misma fuente
  que WhatsApp Web (`sw.js`) y se cachea 24 h; se usa el perfil
  `Chrome (Ubuntu)`, se reconecta de forma acotada ante `restartRequired`
  (515) y se guardan las credenciales antes de cerrar. El código de 8
  caracteres se solicita al recibir el primer QR, se guarda en
  `whatsapp/codigo.json`, se muestra como `ABCD-EFGH` y se refresca a los
  90 s. Un QR cancelado nunca cuenta como sesión: solo `registered: true`
  con `creds.me.id` se considera vinculado.
- **Buenas prácticas, sin promesas falsas**: la app evita operaciones
  concurrentes, aplica un intervalo mínimo entre envíos y un cupo diario
  configurable. WhatsApp no autoriza clientes no oficiales: ningún método
  garantiza inmunidad frente a limitaciones. Usa un número secundario y no
  envíes mensajes masivos ni a desconocidos.
- **Paneles visuales «COMANDOS» y «WHATSAPP»** en la terminal: reutilizan los
  botones y secciones del panel. Cian = se ejecuta al tocar; blanco = se
  escribe en la consola para completar la ruta o el destino. El panel de
  WhatsApp incluye vincular con QR, generar código, estado, grupos y cancelar.
- **Control de la sesión**: botón `CTRL+C` (y «Cancelar vinculación» en el
  panel de WhatsApp) envía la interrupción real al PTY, de modo que cancela el
  QR o una tarea en curso sin cerrar la terminal.
- **Cualquier país, sin adivinar**: la interfaz y la CLI comparten los 250
  países y territorios de `assets/terminal/paises.json` con su prefijo. Se
  acepta el número completo (`+5212821325108`, `0052…`, con espacios) o el
  número local junto a `--pais MX` / `--pais 52` / `--pais México`. Se quita
  el 0 de troncal y se aplican las reglas móviles de México (`52 1…`) y
  Argentina (`54 9…`). Un número local sin país se rechaza con un mensaje
  claro; no se inventa un prefijo. `sticker whatsapp validar` muestra el
  E.164 exacto sin conectarse y `sticker whatsapp paises` lista todos.
- **Perfil visible del dispositivo**: `sticker whatsapp perfil` y el panel
  WHATSAPP → PERFIL permiten elegir WhatsApp Web, Android, Linux, Chrome,
  Ubuntu o un nombre personalizado (1–40 caracteres) para Dispositivos
  vinculados. Se guarda en `whatsapp/perfil.json` y se aplica en la próxima
  vinculación; WhatsApp no permite renombrar un dispositivo ya vinculado y la
  app no simula que lo haya hecho.
- **LIMPIAR limpia de verdad**: además de la pantalla y el scrollback, borra
  los restos de vinculaciones fallidas o canceladas: código pendiente,
  candado de operación obsoleto, petición de pausa sin dueño, credenciales
  incompletas o no confirmadas (nunca una sesión con `registered: true`), PID
  huérfano del segundo plano, conexión/estado de intentos fallidos y
  extracciones `node.tmp-*`. Conserva el perfil, el cupo diario, los
  stickers, las tareas y los registros. Si hay una operación en curso se
  niega y pide usar `CTRL+C`.
- **Varias sesiones y botones uniformes**: `NUEVA SESIÓN` crea otro PTY sin
  cerrar el anterior; los chips `S1`, `S2`… alternan entre sesiones y cada una
  conserva su historial. `CERRAR` cierra solo la sesión actual y `SALIR` (o
  ✕) cierra la actividad. Las opciones están en una cuadrícula 3×4 con
  separación uniforme: AYUDA, DIAGNÓSTICO, ESTADO AUDIO, COMANDOS,
  WHATSAPP, ESTADO, NUEVA SESIÓN, PERMISOS, LIMPIAR, CTRL+C, CERRAR, SALIR.
- **Segundo plano persistente**: `whatsapp.mjs fondo` mantiene la sesión con
  un proceso Node propio, latido cada 15 s, reconexión acotada y una
  notificación fija (`whatsapp_fondo`, id 4201) del servicio en primer plano.
  `stopWithTask=false`: cerrar la pantalla no lo detiene. La pausa
  cooperativa (`whatsapp/pausa.req`) cede el socket a la CLI y lo recupera al
  terminar; DETENER usa una acción segura que respeta el plazo de Android 16.
- Las credenciales se guardan solo en el almacén privado de la app
  (`files/terminal/whatsapp/auth`); no se copian de Termux ni de otra app.
- Auditoría, licencias y plan por etapas: `docs/TERMINAL_PLAN.md` y
  `docs/THIRD_PARTY.md`.



- `https://dujani.github.io/sticker-pack/?url=<archivo.wastickers>` es un App Link verificado con `assetlinks.json` en `https://dujani.github.io/.well-known/assetlinks.json`.
- El remitente crea el enlace desde «ENVIAR PACK COMPLETO»: el `.wastickers` se sube a un alojamiento público temporal y se comparte el enlace por WhatsApp.
- El destinatario abre el enlace, la app descarga e importa el pack, y le ofrece **AÑADIR A MI BANDEJA DE WHATSAPP** mediante `ENABLE_STICKER_PACK`.
- También se acepta el esquema de respaldo `stickerapp://pack?url=...` y archivos `.wastickers` abiertos desde WhatsApp.
- El sticker individual se envía con `ACTION_SEND` (`image/webp` + URI con permiso temporal). WhatsApp decide si lo muestra como imagen o sticker; no existe un intent público para forzar un mensaje de sticker individual. Por eso se ofrece también el pack de 1 sticker (3 copias) con App Link + `ENABLE_STICKER_PACK`.
- Formatos: WebP 512×512; estático ≤100 KB; animado ≤500 KB y ≤10 s; 3–30 stickers por pack; portada PNG 96×96 ≤50 KB; sin mezclar estáticos y animados.
- **Sound stickers**: el par WebP (EXIF 0x5741 con `sound-sha256`) + Ogg/Opus 48 kHz mono es el formato correcto. WhatsApp los envía con el protobuf privado `audioStickerMessage` (campo 134). Una app sin sesión de WhatsApp no puede publicarlo; con una sesión secundaria vinculada por Baileys, la terminal interna sí lo envía como un solo mensaje (`sticker whatsapp enviar-audio`). El ZIP y los dos adjuntos sueltos quedan como compatibilidad, no como flujo principal.
- Alternativas reales: Sticker Maker y Sticker.ly usan `.wastickers` + `ENABLE_STICKER_PACK`; ninguna app externa puede enviar el mensaje nativo de pack ni `SEND_STICKER` sin firma autorizada.

## Temas aleatorios infinitos (2.61.9)

- Se eliminaron por completo los 15 temas predefinidos (`PRESET_NAMES`,
  `PRESET_COLORS`, `MODE_PRESET`, `getPreset/setPreset/randomPreset/preset`) y
  la lista de presets de la pantalla de temas.
- `ThemeManager.randomTheme()` crea una combinación nueva sin lista fija:
  paleta de 13 colores calculada en HSV con armonías monocromática,
  complementaria, tríada, análoga y complementaria dividida; elige entre los
  6 fondos animados, los 3 estilos de interfaz, redondeo de 1–100 % y
  opacidad de tarjetas de 170–235. Dos combinaciones consecutivas nunca son
  iguales.
- La pantalla TEMAS Y FONDOS conserva **ALEATORIO · ∞**, el fondo animado y el
  idioma. `ThemePresetUiTest` comprueba que no quede ningún preset y que el
  botón aplique una combinación nueva; `ThemeManagerTest` verifica el rango de
  cada valor y que dos toques seguidos cambien el tema.
- `ThemeManager.randomize()` se conserva como alias compatible.
- El diálogo de temas ofrece **ALEATORIO · COMBINACIÓN INFINITA** y
  **TEMAS Y FONDOS**; el tema se aplica en vivo sin reiniciar la app.

## Archivo del tema: guardar, restaurar y resetear (2.61.11)

- **Guardar tema** abre el selector del sistema y crea un ZIP propio de la app
  con `tema.json` y `LEEME.txt`. El ZIP contiene solo las preferencias del
  tema: colores personalizados, fondo, estilo de interfaz, contornos,
  opacidad, desenfoque y estilos de las opciones. El idioma (`app_locale`) no
  forma parte del tema.
- **Restaurar tema** valida el ZIP antes de tocar nada: formato
  `laboratorio-stickers-tema`, versión admitida, `tema.json` presente, JSON
  válido y valores dentro de rango. Las claves desconocidas se ignoran y, si no
  queda ningún ajuste compatible, se rechaza. Un ZIP ajeno, corrupto o de una
  versión más nueva deja el tema actual intacto.
- **Resetear tema** pide confirmación y borra solo las preferencias `theme`;
  vuelve a Personalizado con los colores por defecto, fondo Malla, contornos
  50 %, Material 3 y opacidad estándar. No toca stickers ni sesiones de
  WhatsApp.
- La pantalla TEMAS Y FONDOS muestra el resultado real de cada operación, sea
  correcto o un error, sin simular éxito.
- **Contornos uniformes**: CUADRADO 1 %, SUAVE 25 %, REDONDO 50 % y PÍLDORA
  100 % se muestran en una cuadrícula 2×2 de celdas iguales, con el porcentaje
  en una segunda línea centrada; ningún nombre largo desplaza a los demás.
- Pruebas: `ThemeArchiveTest` (8) comprueba ida y vuelta exacta, reset,
  rechazo de ZIP ajeno/sin tema/versión futura/claves incompatibles sin
  modificar el tema; `ThemePresetUiTest` comprueba que las tres acciones están
  visibles, traducidas y que RESETEAR TEMA pide confirmación antes de borrar.

## Vinculación por código (2.61.10)

- **Causa raíz**: al añadir PERFIL, el socket de vinculación usaba el perfil
  elegido (`Android (Android)`) también para el código. WhatsApp valida
  `companion_platform_display` y rechaza esos identificadores no canónicos con
  `400 bad-request`; Baileys devolvía un código de 8 caracteres igualmente, pero
  el teléfono mostraba «no se pudo vincular el dispositivo». Antes de PERFIL el
  flujo usaba siempre `Browsers.ubuntu('Chrome')`.
- **Corrección**: el flujo `--codigo` usa siempre el navegador canónico
  `Chrome (Ubuntu)`; el perfil elegido se conserva para la vinculación con QR.
  El panel muestra el navegador real y advierte que el perfil no se aplica al
  código.
- **Códigos muertos**: si el servidor cierra con `400`, la CLI ya no imprime ni
  guarda el código; explica el rechazo y no reintenta con códigos inválidos.
  Tampoco muestra el código si la conexión se cerró en el margen de
  confirmación.
- **Evidencia**: `WhatsAppLinkTest` (12 pruebas) ejecuta una solicitud real:
  con perfil `Android (Android)` el encabezado anuncia
  `Código: Chrome (Ubuntu)` y el servidor devuelve un código (`CODIGO=YYYY-…`)
  sin `400`, quedando a la espera de la confirmación del teléfono. La aceptación
  final en WhatsApp requiere el teléfono del usuario.

## MIME real al compartir (2.61.15)

- **Causa raíz**: los `.mp3`, `.m4a`, `.wav`, `.aac`, `.flac` y `.pdf` caían en
  `application/octet-stream`; además, los `.stk` se anunciaban como binario
  aunque su formato es conocido. Un archivo renombrado (por ejemplo, un PNG
  llamado `.mp4`) podía anunciarse como `video/mp4` y WhatsApp lo mostraba como
  BIN o lo rechazaba.
- **Corrección**: `MediaMime` es la única tabla de tipos de la app. Resuelve por
  extensión y comprueba la firma binaria de WebP, PNG, JPEG, GIF, OGG/Opus,
  MP3, MP4/M4A, WebM, WAV, FLAC, ZIP/STK/WASTICKERS y PDF. Si el contenido
  contradice al tipo declarado, la compartición se detiene con un mensaje claro
  en lugar de enviar un archivo irreproducible.
- **Alcance**: `StickerPackShare`, `SharedFileProvider`, `WhatsAppIntegrationManager`
  y `PackSendController` usan la misma tabla. La CLI de Baileys (`mime.mjs`)
  aplica la misma validación antes de `sock.sendMessage`, de modo que un MP3 se
  envía como `audio/mpeg` y un `.stk` como `application/x-sticker-whatsapp`.
- **Límite real**: el MIME correcto no garantiza que WhatsApp acepte el envío ni
  sustituye la prueba en un chat con un dispositivo destinatario. `application/octet-stream`
  solo queda para archivos cuyo formato no se puede identificar.

## Controlador de envío (2.1.0)

- `PackSendController`: diálogo dinámico según el tipo de pack.
- `PackTypeDetector`: usa el metadato `animated`, no nombres de archivo.
- `WhatsAppIntegrationManager`: WhatsApp / WhatsApp Business, `ENABLE_STICKER_PACK`, `ACTION_SEND` y `ACTION_SEND_MULTIPLE`.
- `PackSendController` + `StickerPackShare`: URIs temporales con permiso de lectura.
- Límites reales: WhatsApp no expone un intent público para enviar un pack nativo a un chat ni para `SEND_STICKER` a apps sin firma autorizada. El pack completo se comparte como `.wastickers` (Sticker Maker) o se añade a la bandeja con `ENABLE_STICKER_PACK`. Los packs de movimiento son WebP animados sin audio.

## Requisitos

- Android 12+ (API 31). Probado en Android 16 (API 36); objetivo Android 17 (API 37).
- JDK 17+ para compilar.
- Para compilar contra API 37: plataforma `android-37` en el SDK.
