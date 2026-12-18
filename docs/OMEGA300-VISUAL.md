# OMEGA 300 · Modo A Visual Only

Aplicado a Laboratorio de Stickers: solo apariencia, sin modificar
funciones, acciones, APIs, datos ni servicios. Sin motores financieros
ni de negocio.

## Estado desde la 2.65.143

Por orden de Dujani («Quita todos los temas que son de diseño» y
«Dejen motor 3D»), los 24 diseños futuristas se retiraron de Temas y
del código, con su organización de interfaz, relieve/textura propios
y shader AGSL. Si un diseño estaba activo al actualizar,
`LimpiezaDisenosRetirados` devuelve el tema original/predeterminado
antes del primer fotograma, borra la preferencia
`diseno_futurista_activo` y purga las combinaciones de diseño
(semillas -61001..-61024) del historial/favoritos, conservando
tipografía/fuentes, barra inferior de Aspecto y tamaño de controles.

## Motor conservado

- **SceneView 4.81.0 + Filament 1.77.3** (Apache-2.0): motor 3D
  real integrado físicamente; átomo héroe PBR en la cabecera de la
  interfaz original a 30 fps con teselación baja y respaldo 2D
  (átomo animado de siempre detrás). Nativas solo arm64-v8a.
- **Jetpack Compose UI Graphics** (Apache-2.0): Canvas/Brush/Path.
- **MIUIX 0.8.8**: componentes ya integrados.

Manifiesto empaquetado en la APK: `assets/omega300-manifest.json`.
