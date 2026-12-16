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

## Clasificación de los fallos restantes

- **Binarios ARM64 en emulador x86_64** (la mayoría): Node,
  FFmpeg, terminal JNI y CLI de WhatsApp solo existen para
  arm64-v8a, el destino real. Esas clases llevan
  `EntornoPrueba.requiereArm64()` y se omiten con causa visible
  cuando la ABI primaria no es arm64-v8a. El puente de traducción
  del emulador anuncia arm64-v8a en SUPPORTED_ABIS, por eso el
  supuesto mira la ABI primaria.
- **Vídeo real ausente**: varias pruebas exigen
  `/sdcard/Download/p0_gollum.mp4` u otro material del teléfono;
  en CI no existe y no se simula.
- **Red real**: FontDownload depende de Google Fonts; en CI la
  descarga fue rechazada (respuesta -1).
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

Nada de esto se ejecutó contra el teléfono de Dujani.
