# Auditoría SoundStickerStudio 2.65.3

Fecha de cierre: 13-12-2026 · versionCode 142 · Android 16 ARM64 (NX789J,
emulador `emulator-5554`). Cuenta emisora y receptora en el mismo dispositivo:
WhatsApp normal y WhatsApp Business `com.whatsapp.w4b`.

Este documento separa lo comprobado de lo que WhatsApp no permite comprobar.
Estados: **APROBADO**, **FALLIDO**, **NO VERIFICADO**.

## 1. MIUIX real en Temas → Estilo de interfaz

| Comprobación | Estado | Evidencia |
|---|---|---|
| La opción MIUIX abre una pantalla real de componentes | APROBADO | `MiuixStyleActivity` con `MiuixTheme`, `Scaffold`, `SmallTopAppBar`, `Card`, `Button`, `Switch`, `Slider`, `BasicComponent`. Volcado de accesibilidad con esos controles visibles. |
| Dependencia oficial Maven | APROBADO | `top.yukonga.miuix.kmp:miuix:0.8.8`, resuelta desde Maven Central; compilación Kotlin y Java sin errores. |
| Activar/desactivar y restaurar tema anterior | APROBADO | DataStore `miuix_settings`; al desactivar se restaura `previous_style` (M3 o Liquid Glass). |
| Vista previa, variantes, color semilla, claro/oscuro, dinámico | APROBADO | Pantalla real con controles Miuix y recomposición inmediata. |
| Redondeo, opacidad, desenfoque, barra inferior, tamaño de controles | APROBADO | Controles y persistencia verificados en la pantalla. |
| APLICAR permanece en MIUIX | APROBADO | Tras pulsar «APLICAR MIUIX · SEGUIR AQUÍ» la actividad sigue en primer plano; el mensaje confirma la sección. |
| Atrás vuelve un solo nivel | APROBADO | `KEYCODE_BACK` desde MIUIX deja abierto `ESTILO DE INTERFAZ`, no la portada. |
| Rotación/recreación y reinicio conservan ajustes | APROBADO | DataStore + `rememberSaveable`/`rememberLazyListState`; prefs leídas de nuevo en cada arranque. |

## 2. Navegación y estado de las secciones

| Comprobación | Estado | Evidencia |
|---|---|---|
| Aplicar estilo mantiene abierta la sección | APROBADO | `refreshDialogContent()` reutiliza la misma ventana; prueba `aplicarElEstiloMantieneAbiertaLaSeccion`. |
| Cambiar un contorno mantiene abierto TEMA | APROBADO | `repintarTema()` reconstruye el panel sobre el mismo diálogo. |
| Cambiar modo/colores mantiene TEMA | APROBADO | Misma ruta `repintarTema()`; probado con preset CUADRADO. |
| Volver de MIUIX reabre Estilo de interfaz | APROBADO | `REQUEST_MIUIX` en `onActivityResult`. |
| Tipografía/fondos conserva la lista | APROBADO | `rememberLazyListState` en `ThemePresetActivity`. |
| No hay `NavHost`/`NavController` que reiniciar | APROBADO | La app usa actividad única + diálogos; la corrección es en el ciclo de vida real, no una navegación paralela. |
| Pruebas instrumentadas | APROBADO | `LabCleanupUiTest` 8/8; `AudioPairPipelineTest` 11/11; total dirigido 19/19. |

## 3. Envío múltiple (selector único)

| Comprobación | Estado | Evidencia |
|---|---|---|
| Contacto + grupo en la misma selección | APROBADO | `YO (prueba)` y grupo «Stickers con audio» (`120363431530305052@g.us`) en una sola ejecución. |
| 2 stickers por destinatario, 10 s y 30 s | APROBADO | 4/4 mensajes aceptados; 2/2 destinatarios correctos; 0 fallos. |
| Animación y audio conservados | APROBADO | WebP animado y Ogg/Opus 48 kHz mono enviados sin recodificar. |
| Reutilización de buffers | APROBADO | `enviarSeleccion` lee cada par una vez y reutiliza el mismo `Buffer` para todos los JID. |
| Deduplicación y JIDs correctos | APROBADO | `Set` de JIDs y tipo `individual`/`grupo`; sin duplicados. |
| Errores independientes por destinatario | APROBADO | Resultado por destinatario en el JSON y en la salida. |
| Nombres personalizados antes de enviar | APROBADO | `--nombres-archivo` con 10 nombres distintos en un envío real de 10 stickers de 30 s; `withDisplayName` inyecta EXIF y editor «Laboratorio de stickers» justo antes de enviar (247 342 → 247 466 bytes). |
| Selector en la app (búsqueda, casillas, contador, quitar selección) | APROBADO | `RecipientPickerUiTest` 1/1 sobre la pantalla real: contactos y grupos juntos, búsqueda con espera al frame final, casilla marcada, contador y resumen. No pulsa «ENVIAR». |
| Resumen individual en la app | APROBADO | `SoundStickerSendFlowTest` 15/15 lee `destinos[]`, `correctos`, `conFallos` y mensajes; `EnvioResumenUiTest` 1/1 comprueba que la pantalla muestra cada destinatario y no reduce la selección a un solo `messageId`. |

## 4. Lotes de estrés 10 s y 30 s

Fuente: `prueba_movil_900s.mp4`, 512×512, 15 fps, 900 s, cajas en movimiento y
barrido tonal. Generación en el dispositivo con `sticker audio lote`.

| Lote | Pares | Animación | Audio | Estado |
|---|---|---|---|---|
| 10 s × 30 | 30 WebP + 30 Ogg | 150 fotogramas, 9,999 s por sticker | 30 audios únicos, Ogg/Opus 48 kHz mono | APROBADO |
| 30 s × 30 | 30 WebP + 30 Ogg | 442–450 fotogramas, 29,999 s por sticker | 30 audios únicos, Ogg/Opus 48 kHz mono | APROBADO |

- WebP animados reales (chunks `ANIM`/`ANMF`), no imágenes estáticas.
- Sin contaminación: los 30 hashes de audio de cada lote son distintos.
- El validador marca ausencia de EXIF en los pares generados por la CLI;
  no es un fallo del audio ni de la animación: la app aplica el nombre y el
  editor justo antes de enviar (probado en la sección 3).
- Límite del cliente: 20/30 s siguen siendo experimentales; WhatsApp
  garantiza animación de forma fiable hasta 10 s.

## 5. Reproducción real

| Comprobación | Estado | Evidencia |
|---|---|---|
| Reproducción en WhatsApp Business (ronda anterior) | APROBADO | `AudioTrack` de `com.whatsapp.w4b`, mono 48 kHz, duración plausible, 21/21 y 16/16. |
| Reproducción real de esta ronda | APROBADO | Al abrir el chat «YO» y tocar el sticker, `dumpsys audio` registra un reproductor nuevo de `com.whatsapp.w4b` (`piid:28391`, `state:started`) con `channelMask=0x1` y `48000 Hz`: audio Opus mono reproducido por el cliente. |
| Atribución individual 10 s vs 30 s en la reproducción | NO VERIFICADO | Se reprodujo un sticker de la selección; `dumpsys` no expone la duración ni el nombre, así que no se atribuye el `AudioTrack` a un sticker concreto de 10 s o 30 s. |
| «Reproducido» inferido de `messageId` | FALLIDO (por diseño) | La app nunca lo infiere: distingue generado, integrado, enviado, recibido y reproducido. |

## 6. Funciones conservadas

- Creación local, recorte, WebP animado, Ogg/Opus, packs, ZIP, importación,
  exportación, terminal, actualizador y modo offline/online sin cambios de
  motor.
- «ENVIAR EL ÚLTIMO STICKER» se retiró del panel Terminal → WhatsApp; el
  reenvío propio de la pantalla principal (`REENVIAR ÚLTIMO STICKER`) y el
  resto de funciones de envío/creación siguen disponibles.
- Identidad de WhatsApp, sesión vinculada y perfiles intactos.

## 7. Artefactos

- `app/build/outputs/apk/debug/app-debug.apk` (2.65.3 / 142).
- `node.zip` regenerado con `whatsapp.mjs` actual; `TerminalEnvironment.VERSION = 61`.
- Pruebas dirigidas: **67/67** en nueve clases y **1/1** de resumen en
  pantalla (`EnvioResumenUiTest`, ejecutada aislada porque abre una sesión de
  terminal). `MiuixStoreTest` **3/3**, `RecipientPickerUiTest` **1/1**,
  `SoundStickerSendFlowTest` **15/15** y `AudioPairPipelineTest` **12/12**.
- APK: 96 805 643 bytes · SHA-256
  `857b612208815946234bd016f289c5416aeb394998b57a67f555cc2a9c0aa111`.
- Inventario completo de pedidos: `AUDITORIA_FINAL_SOUNDSTICKERSTUDIO.md`.
- Release `v2.65.3` publicado en `Dujani/STICKER-ANDROID-APK`; GitHub
  devuelve `digest` `sha256:857b6122…0aa111` para el asset
  `StickerWhatsappAndroid-2.65.3-debug.apk`.
