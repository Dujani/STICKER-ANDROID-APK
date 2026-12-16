# Conflicto de paquete al instalar la 2.65.112

Síntoma: «No se instaló la app debido a un conflicto con un
paquete» al actualizar a la 2.65.112.

## Evidencia

- Firma idéntica en 2.65.111 y 2.65.112 (certificado SHA-256
  `c6d575eee6eb56ffe6d8cb3d36ffee38fc86af9bcbbe50e3935c1e80365727da`),
  mismo paquete `com.dujani.soundsticker`, versionCode 250 → 251.
- El manifiesto solo difiere en versión, targetSdk 36 → 37 y el
  permiso nuevo `ACCESS_LOCAL_NETWORK`. Sin autoridades nuevas.

## Causa

Desde la 2.65.110 la aplicación **definía** el permiso
`com.whatsapp.sticker.READ` en su manifiesto. Android no permite
que dos paquetes definan el mismo permiso salvo que compartan
firma, y WhatsApp ya define ese permiso con su propia firma. Al
actualizar desde una versión anterior a la 2.65.110 con WhatsApp
instalado, el sistema rechaza la instalación por conflicto de
paquete.

## Corrección

La aplicación ya no define ese permiso: solo lo usa
(`uses-permission`) y lo exige como `readPermission` del provider
de packs, que es el contrato oficial de WhatsApp. Actualizar
encima de la versión instalada conserva los datos; no hace falta
desinstalar.
