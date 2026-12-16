# Variante clon de pruebas

Tipo de compilación `pruebas`, basado en `debug`, para ejecutar la
suite instrumentada en un dispositivo real sin tocar la aplicación
instalada. **No es una release y nunca se publica.**

## Identidad separada

- Paquete: `com.dujani.soundsticker.pruebas`
  (`applicationIdSuffix ".pruebas"`), con su propio espacio de datos,
  permisos concedidos, notificaciones y trabajos en segundo plano.
- Etiqueta visible: **LABORATORIO PRUEBAS** y versión con sufijo
  `-pruebas`, para distinguirla de la app real en pantalla.
- Autoridades de providers por paquete
  (`${applicationId}.stickercontentprovider` y
  `${applicationId}.files`): debug/release conservan exactamente las
  autoridades de siempre y el clon usa las suyas, sin conflicto de
  instalación con la app real.
- Acciones internas por paquete (control de segundo plano, gancho de
  importación, iniciar/detener y pruebas de arranque): la terminal
  del clon habla con el clon (`SOUNDSTICKER_PACKAGE` en su entorno),
  nunca con la app real.
- IDs de pack por paquete: un pack creado desde el clon no pisa un
  pack de la app real en WhatsApp.
- El clon no intercepta los enlaces de la app real: su host de App
  Links es `pruebas.invalid` y su esquema propio es
  `stickerapp-pruebas`.
- El comprobador de actualizaciones ya rechaza APK de otro paquete:
  el clon no puede instalarse encima la actualización de la app real
  ni al revés.
- `clearPackageData` del orquestador solo borra datos y permisos
  del clon entre pruebas.

## Qué queda aislado y qué no

Aislado: datos internos (sesión, configuración, bóveda, terminal,
packs internos), permisos, canales de notificación, WorkManager y
servicio en primer plano — todo vive bajo el paquete del clon. No
hay widgets ni atajos que compartan estado.

No aislado, a tener en cuenta antes de una corrida:

- **Almacenamiento compartido**: si al clon se le concede
  almacenamiento total o acceso a medios, puede ver y tocar los
  mismos archivos compartidos que la app real. En corridas de
  prueba no se le conceden almacenamiento total ni contactos.
- **WhatsApp instalado**: el clon puede ofrecer añadir packs a
  WhatsApp como cualquier app; no se hace en corridas de prueba.
  Las pruebas que exigen sesión real vinculada siguen omitidas: no
  se vincula la cuenta en el clon.
- **Red**: el clon tiene acceso a internet como la app real; los
  informes de diagnóstico quedan rechazados por el entorno de
  prueba determinista.
- **Selector de compartir/abrir**: el clon aparece como destino
  adicional (etiqueta LABORATORIO PRUEBAS) mientras esté instalado.
- Batería, calor y pantalla encendida durante la corrida.

## Procedimiento seguro de corrida ADB (futuro, con autorización)

1. Autorización expresa de Dujani para esa corrida concreta:
   instalar el clon y su APK de pruebas no es lo mismo que publicar
   ni que tocar la app real.
2. Verificar el dispositivo ADB por propiedades (`ro.product.model`,
   huella, qemu) antes de instalar nada; nunca fiarse del serial.
3. Compilar `assemblePruebas` y `assemblePruebasAndroidTest`;
   comprobar paquete, etiqueta y autoridades dentro del APK.
4. Instalar solo el clon y su APK de pruebas. Sin conceder
   almacenamiento total ni contactos. Teléfono cargando.
5. Primero un subconjunto pequeño de las pruebas omitidas en CI;
   solo si se comporta, el resto con
   `./gradlew :app:connectedPruebasAndroidTest`.
6. Parada inmediata si algo toca fuera del clon.
7. Al terminar: desinstalar el clon y su APK de pruebas y verificar
   que la app real sigue en su versión, con sus datos y su sesión.
