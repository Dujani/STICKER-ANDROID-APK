# Android 17 (API 37) — revisión y adaptación (2.65.112)

`targetSdk` sube de 36 a 37. `compileSdk` sigue en 37.1 y `minSdk` en
31, así que en Android 16 (RedMagic 10 Pro, ARM64) la app se comporta
como antes salvo las pausas de vista previa al perder el foco y los
`configChanges` añadidos, que también evitan recreaciones allí.

Fuentes oficiales revisadas (developer.android.com):
«Behavior changes: Apps targeting Android 17 or higher»,
«Behavior changes: all apps» y «Local network permission».

## Cambios que SÍ aplicaban y se adaptaron

1. **Permiso de red local (`ACCESS_LOCAL_NETWORK`)**. En Android 17 la
   LAN queda bloqueada por defecto para apps que apuntan a 37. La app
   en sí rechaza enlaces a LAN/localhost (`PackImporter`,
   `EnlaceSeguro`), pero la terminal integrada es un shell general y
   perdería ssh/ping/curl a equipos de la red de casa. Se declara el
   permiso en el manifiesto y solo se pide en Android 17+ desde el
   panel PERMISOS (`PermisosApp.redLocal`, incluido en los permisos
   básicos solo con SDK >= 37). En Android 16 el permiso no existe y
   no se muestra ni se pide.
2. **Audio en segundo plano endurecido**. Reproducir, pedir foco de
   audio o cambiar volumen en segundo plano exige servicio en primer
   plano con capacidad while-in-use (o alarma exacta). Las vistas
   previas de esta app son de primer plano y no deben sonar detrás de
   otra app: `MainActivityControlador.onPause` ahora pausa el
   reproductor MP4, el vídeo de fragmento y el de ENTREGA (antes solo
   se pausaba en `onStop`), y `NativeVideoPlayer` se pausa al
   desacoplarse de la ventana. No se pide foco de audio ni se toca el
   volumen en ningún sitio (revisado: sin `requestAudioFocus` ni
   `adjustStreamVolume`). El servicio de WhatsApp en segundo plano ya
   es un servicio en primer plano (`remoteMessaging`) y no reproduce
   audio.
3. **Pantallas grandes (sw >= 600 dp)**: desaparece la exclusión que
   permitía bloquear orientación, redimensión y proporción. La app no
   declaraba `screenOrientation`, `resizeableActivity` ni
   proporciones en ninguna actividad (revisado), así que no había
   bloqueo que retirar. Sí se completaron los `configChanges`
   (`smallestScreenSize|screenLayout` en principal y terminal, y
   orientación/tamaño en las actividades Compose que no los tenían)
   para que girar o redimensionar en pantalla grande, ventana libre o
   pantalla dividida recomponga sin recrear la actividad ni perder el
   estado en memoria. Esto también cubre el cambio de «la visibilidad
   del teclado no se restaura tras girar si la app no maneja el cambio
   de configuración».
4. **CT (Certificate Transparency) activado por defecto y ECH
   (Encrypted Client Hello)** para apps que apuntan a 37. No hizo
   falta código: todas las conexiones propias son HTTPS públicas
   (actualizaciones, fuentes, enlaces validados con IP fijada y
   verificación de host en `EnlaceSeguro`, sin `TrustManager` ni
   verificadores propios que salten la validación) y no hay
   configuración de seguridad de red que lo desactive. Si un servidor
   no soporta ECH, la negociación cae al modo GREASE sin romper la
   conexión. Queda por comprobar en un Android 17 real que ningún
   endpoint usado quede rechazado por CT.
5. **Grants implícitos de URI** (`ACTION_SEND`/`SEND_MULTIPLE`/
   `ACTION_IMAGE_CAPTURE` dejan de conceder lectura automáticamente en
   Android 18; Android 17 lo anuncia). Revisado: todo archivo que sale
   pasa por `WhatsAppIntegrationManager.prepareIntent`, que añade
   `FLAG_GRANT_READ_URI_PERMISSION` y `ClipData`, con grant explícito
   al paquete destino. Los `ACTION_SEND` de texto (informe de
   diagnóstico, compartir texto) no llevan URI. No se usa
   `ACTION_IMAGE_CAPTURE`.

## Cambios revisados que NO aplican a esta app

- **Límite de memoria de widgets (`RemoteViews`)**: no hay widgets.
- **`MessageQueue` sin bloqueos**: no se refleja sobre sus campos.
- **`static final` inmutables**: la única reflexión sobre campos es
  leer el `pid` de instancia de un `Process` (`SoundStickerSendFlow`),
  no modificar ningún `static final`.
- **Accesibilidad IME/CJKV**: sin `InputConnection` propio; los campos
  estándar lo activan solos.
- **Ocultar contraseñas con teclado físico**: lo aplica el sistema a
  los campos de contraseña; sin código propio que ajustar.
- **OTP por SMS (retraso de 3 h)**: la app no lee SMS.
- **BAL / `IntentSender`**: no se usa
  `MODE_BACKGROUND_ACTIVITY_START_ALLOWED`; los `PendingIntent` de la
  notificación son inmutables y de actividad/servicio propios.
- **Carga dinámica nativa segura (DCL)**: el único `System.load` es
  `System.loadLibrary("termux")` desde `jniLibs` (solo lectura dentro
  del APK). Node/FFmpeg se ejecutan como procesos, no se cargan con
  `System.load`. Pendiente de comprobar en Android 17 real que los
  módulos nativos que Node carga por `dlopen` desde el entorno
  extraído siguen cargando.
- **Contactos CP2 (columnas PII y SQL estricto)**: solo se leen
  `DISPLAY_NAME`, `NUMBER` y `NORMALIZED_NUMBER` de
  `CommonDataKinds.Phone` con `READ_CONTACTS`; no se usan
  `ACCOUNT_NAME`/`ACCOUNT_TYPE` ni se consulta `Data` sin permiso.
- **`setContentCaptureEnabled` obsoleto**: no se usa. No se añade
  `FLAG_SECURE` porque bloquearía las capturas que el usuario usa
  para reportar fallos.
- **Bluetooth RFCOMM `read()` devuelve -1**: no se usa Bluetooth.
- **Límites de memoria por app (todas las apps)**: sin código que
  cambiar; si el sistema mata el proceso por memoria en Android 17,
  quedará en `ApplicationExitInfo` (`MemoryLimiter:AnonSwap`).
- **Límite de claves Keystore (50 000 apuntando a 37)**: la bóveda usa
  un único alias (`soundsticker_boveda_v1`).
- **Loopback entre perfiles bloqueado**: no se usa loopback entre
  perfiles; tampoco hay servidores locales (`createServer`/`listen`)
  en los scripts de la terminal.
- **`usesCleartextTraffic` en vías de obsolescencia**: no se declara;
  el tráfico en claro ya está bloqueado por defecto y los enlaces se
  exigen HTTPS.
- **Touchpad con captura de puntero / re-emparejamiento Bluetooth**:
  no se usa captura de puntero ni Bluetooth.

## Pendiente de comprobación en dispositivo

Sin un Android 17 real o emulador separado demostrado no se declara
verificado en dispositivo. En el RedMagic (Android 16) toca comprobar
que la actualización se detecta al abrir, que las vistas previas se
pausan al salir de la app y se reanudan con REPRODUCIR, que girar en
las pantallas Compose no pierde lo escrito/elegido y que el panel
PERMISOS no muestra «Red local» en Android 16.

## Verificación en emulador (2.65.112)

Ejecutado en GitHub Actions, emulador API 37.1 (Android 17)
google_apis_ps16k x86_64 con KVM, workflow
`.github/workflows/pruebas-emulador.yml` con permisos de solo
lectura y sin secretos. `Android17AdaptacionTest` pasó 3/3:
permiso de red local solo desde SDK 37, arranque y giro sin
recrear la actividad, y pausa de la vista previa al desacoplarse.

Pendiente en un Android 17 físico: que ningún endpoint usado
quede rechazado por Certificate Transparency/ECH, que los
módulos nativos que Node carga por `dlopen` sigan cargando, y la
comprobación de Dujani en su RedMagic (Android 16): detección de
la actualización al abrir, pausa de vistas previas al salir,
giro sin perder estado y ausencia de «Red local» en PERMISOS.

La suite instrumentada completa (391 pruebas) se ejecutó por
primera vez en ese emulador: ver `docs/PRUEBAS-EMULADOR.md` para
el resultado y la clasificación de fallos.
