# Laboratorio de Stickers

Aplicación Android para crear packs de stickers de imagen y de
vídeo/movimiento de 512×512, con audio integrado de duración exacta
(5, 10, 20 o 30 segundos), añadirlos a WhatsApp y enviarlos a chats
y grupos.

## Funciones principales

- Creación de stickers estáticos y animados desde imagen o vídeo,
  con centrado, recorte y edición por fotogramas.
- Audio integrado en cada sticker animado, sincronizado y con la
  misma duración exacta que la animación.
- Packs añadibles a WhatsApp y envío de stickers con audio a
  contactos y grupos desde la propia aplicación.
- Temas, tipografías, contornos y fondos personalizables para toda
  la interfaz.
- Terminal integrada con comandos propios de la aplicación.
- Diagnóstico del sistema con registro de eventos e informes.

## Requisitos

- Android 12 o superior (API 31+), procesador ARM64.
- Probada en RedMagic 10 Pro con Android 16; adaptada a Android 17
  (API 37).
- WhatsApp instalado para añadir packs y enviar stickers.

## Instalación y actualización

Las versiones se publican en
[GitHub Releases](https://github.com/Dujani/STICKER-ANDROID-APK/releases).
La aplicación detecta la versión nueva al abrirse y muestra un
diálogo: nunca se actualiza sola. La descarga e instalación solo
empiezan si aceptas, con el progreso visible de 0 a 100.

## Permisos

Cada permiso se pide solo en la función que lo necesita: vídeos y
fotos para crear stickers, contactos solo al elegir destinatarios,
almacenamiento total solo en el buscador de archivos, instalar
paquetes solo al aceptar una actualización y excepción de batería
solo desde el panel de permisos para el segundo plano. Detalle
completo en [docs/PERMISOS.md](docs/PERMISOS.md).

## Privacidad

El procesamiento de imagen, vídeo y audio se hace en el dispositivo.
La sesión vinculada y los datos de la aplicación se guardan
localmente; la copia de seguridad de Android está desactivada para
esta aplicación. Los informes de diagnóstico solo se envían con el
consentimiento elegido en la aplicación.

## Documentación

- [Permisos](docs/PERMISOS.md)
- [Android 17](docs/ANDROID-17.md)
- [Pruebas en emulador](docs/PRUEBAS-EMULADOR.md)
- [Seguridad de CI](docs/SEGURIDAD-CI.md)

## Licencia

Todos los derechos reservados © 2026 Dujani. No se concede licencia de uso, copia, modificación ni redistribución sin permiso escrito de su autor; consulta el archivo [LICENSE](LICENSE). Los componentes de terceros conservan sus propias licencias.
