# Permisos: para qué, cuándo se piden y qué se pierde al retirarlos

Revisión 2.65.112. Regla aplicada: cada permiso se pide solo en su
función, nunca en bloque al abrir la app (salvo notificaciones, una
sola vez en la primera apertura, porque la notificación fija del
segundo plano lo necesita).

| Permiso | Para qué | Cuándo se pide | Si se retira |
|---|---|---|---|
| `POST_NOTIFICATIONS` | Notificación fija del segundo plano y avisos | Una vez en la primera apertura; después solo desde PERMISOS | El segundo plano no puede mostrar su notificación obligatoria en Android 13+ |
| `READ_MEDIA_VIDEO` (+ acceso parcial) | Elegir vídeos para crear stickers | Desde el panel PERMISOS (básicos) | Solo se podrían elegir vídeos con el selector del sistema, sin biblioteca propia |
| `READ_CONTACTS` | Ofrecer contactos individuales como destinatarios | Solo al abrir el selector de destinatarios, una vez; si se deniega se sigue con grupos y chat propio sin re-pedir | No se pueden ofrecer contactos individuales |
| `MANAGE_EXTERNAL_STORAGE` | BUSCAR recorre todas las carpetas buscando .zip/.stk | Solo desde la pantalla del buscador | El buscador solo vería carpetas concedidas por SAF; se pierde el escaneo total pedido |
| `REQUEST_INSTALL_PACKAGES` | Instalar la actualización descargada del repositorio tras aceptar el diálogo | Solo al aceptar una actualización | La actualización automática dejaría de funcionar; instalación manual siempre |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Que el ROM no mate el segundo plano de WhatsApp | Solo desde el panel PERMISOS | En ROM agresivos (Nubia/ZTE) el segundo plano puede morir; es el aviso de lint que queda, intencional |
| `FOREGROUND_SERVICE` + `REMOTE_MESSAGING` | Servicio en primer plano de la sesión vinculada | No se pide: es de instalación | Sin segundo plano de WhatsApp |
| `RECEIVE_BOOT_COMPLETED` | Recuperar la sesión tras reiniciar/actualizar | No se pide: es de instalación | Tras reiniciar habría que abrir la app a mano |
| `ACCESS_LOCAL_NETWORK` (Android 17) | Que la terminal integrada alcance la red local (ssh/ping/curl a equipos de casa) | Solo en SDK >= 37, desde PERMISOS (básicos) | En Android 17 la terminal perdería la red local; la app en sí rechaza enlaces LAN |
| `com.whatsapp.sticker.READ` | Contrato de packs de WhatsApp (añadir pack a la bandeja) | No se pide: lo define el manifiesto con el nivel de WhatsApp | No se podrían añadir packs directamente |
| `INTERNET` | Actualizaciones, fuentes, informes, sesión vinculada | No se pide: es de instalación | Sin red no hay casi ninguna función en línea |

No se retira ninguno en la 2.65.112: todos sostienen funciones
pedidas expresamente. La superficie de riesgo queda limitada porque
cada uno se concede en su contexto y el usuario puede revocarlo en
Ajustes sin que la app insista en cada arranque.
