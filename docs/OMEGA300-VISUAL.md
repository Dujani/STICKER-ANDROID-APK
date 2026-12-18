# OMEGA 300 · Modo A Visual Only

Aplicado a Laboratorio de Stickers: solo apariencia, sin modificar
funciones, acciones, APIs, datos ni servicios. Sin motores financieros
ni de negocio.

## Diseños (16)

1 Cristal Átomo · 2 Neón Terminal · 3 Holograma Violeta ·
4 Carbono Dorado · 5 Cyberpunk Magenta/Cian · 6 Vidrio Líquido ·
7 Órbita Solar · 8 Abismo Bioluminiscente · 9 Cromo Líquido ·
10 Plasma Rojo/Negro · 11 Aurora Boreal · 12 Mármol Negro/Oro ·
13 Hielo Ártico · 14 Lava Volcánica · 15 Esmeralda Imperial ·
16 Galaxia Púrpura.

Cada diseño fija paleta completa, fondo animado del catálogo real,
esquinas, opacidad, contorno y relieve/textura propios en los
componentes compartidos (tarjetas, botones, chips, diálogos, menús).

## Motores seleccionados

- **AGSL RuntimeShader** (sistema, API 33+): shader `OMEGA_AGSL`
  empaquetado en la APK y ejecutado en GPU; respaldo Canvas en
  API 31–32. Adaptador en `labSuperficieFuturista`.
- **Jetpack Compose UI Graphics** (Apache-2.0): Canvas/Brush/Path.
- **MIUIX 0.8.8**: componentes ya integrados.
- **Haze**: evaluado, no integrado (OPTIONAL/DISABLED): exige
  reestructurar con `hazeSource` y desenfoque real con coste de
  GPU/batería; no aporta sobre cristal simulado + AGSL.
- **SceneView 4.81.0 + Filament 1.77.3** (Apache-2.0): motor 3D
  real integrado físicamente; átomo héroe PBR en cabecera a 30 fps
  con teselación baja y respaldo 2D. Nativas solo arm64-v8a.

Manifiesto empaquetado en la APK: `assets/omega300-manifest.json`.

## Validación visual

Comparación imagen por imagen (render con paletas reales contra las
láminas de referencia): SSIM global por canal y DeltaE CIE76.
Resultados en clase E (SSIM −0,026 a 0,176): las maquetas tienen otra
distribución y datos inventados; sin cambiar funciones/distribución
no se declara 1:1.
