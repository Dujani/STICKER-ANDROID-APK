# Auditoría de fuentes, fondos animados y Miuix

**Proyecto:** SoundStickerStudio  
**Fecha:** 2026-12-13  
**Dispositivo de prueba:** emulador `emulator-5554`, Android 16 ARM64  
**Paquete:** `com.dujani.soundsticker` (debug)

---

## 1. Resumen de estados

| Área | Estado | Alcance real |
|---|---|---|
| Descargador de fuentes | **CORREGIDO Y VERIFICADO** | Descarga real, firma TTF, carga con `Typeface.Builder`, caché y estados |
| Interfaz de estados de fuentes | **IMPLEMENTADO PERO NO VERIFICADO VISUALMENTE** | Estados y progreso publicados; falta inspección manual fila por fila |
| Fondos temáticos nuevos | **CORREGIDO Y VERIFICADO** | 6 efectos nuevos, 28 en total, movimiento entre fotogramas comprobado |
| Vista previa vs. fondo aplicado | **CORREGIDO Y VERIFICADO** | Mismo `BackgroundSceneFactory` y `BackgroundRenderer` en Compose y Views |
| Reducción de movimiento | **CORREGIDO Y VERIFICADO** | Observer de `ANIMATOR_DURATION_SCALE` en la vista Views |
| Dependencia Miuix | **VERIFICADO** | `top.yukonga.miuix.kmp:miuix:0.8.8`, componentes reales en `MiuixStyleActivity` |
| Selector de estilo en Temas | **IMPLEMENTADO Y VERIFICADO** | MATERIAL 3 / LIQUID GLASS / MIUIX; persistencia y acceso a ajustes MIUIX |
| Reubicación de «Redondeo de contornos» | **CORREGIDO Y VERIFICADO** | Vive en `ContourCard`; se retiró el bloque duplicado de `MainActivity` |
| Revisión visual global de Miuix | **PENDIENTE** | No se auditó pantalla por pantalla la coherencia estética |

---

## 2. Fuentes

### 2.1 Fallos corregidos

El descargador anterior:

- tomaba la primera URL `.ttf` del CSS sin comprobar el archivo;
- usaba un único `.tmp` compartido entre descargas;
- no verificaba la firma ni que Android pudiera cargar la fuente;
- no publicaba progreso real ni estados persistentes;
- no distinguía entre error de red y familia incompatible.

Ahora `Appearance.kt`:

1. Publica `DESCARGANDO` con progreso calculado por bytes recibidos (`contentLengthLong`).
2. Publica `VERIFICANDO` antes de aceptar el archivo.
3. Comprueba la firma del contenedor:
   - `0x00010000` (TrueType),
   - `0x74727565` (`true`),
   - `0x4F54544F` (`OTTO`/OpenType),
   - `0x74746366` (colección TTF).
4. Intenta construir un `Typeface` real con `Typeface.Builder` y el peso/cursiva solicitados.
5. Solo entonces renombra el temporal al archivo definitivo.
6. Usa un temporal único por descarga y un candado `ConcurrentHashMap` por variante.
7. Desconecta tanto la conexión CSS como la del TTF.
8. Publica `DESCARGADA`, `ERROR` o `INCOMPATIBLE`; el estado sobrevive a la pantalla y se puede reintentar.
9. Al arrancar, un archivo en caché se vuelve a validar antes de declararlo `DESCARGADA`.

Estados expuestos en la lista de tipografías:

`DISPONIBLE`, `DESCARGANDO`, `VERIFICANDO`, `DESCARGADA`, `ERROR`, `INCOMPATIBLE`.

La fila muestra el porcentaje real durante la descarga, una barra de progreso, el estado de verificación y la acción `REINTENTAR` cuando corresponde.

### 2.2 Pruebas reales

| Prueba | Resultado | Evidencia |
|---|---|---|
| `FontDownloadTest` | **2/2** | Descarga real de `ABeeZee` |
| `AppearanceTest` | **12/12** | Catálogo, selección, persistencia y tipografía global |

Evidencia del archivo descargado en el dispositivo:

```text
files/fuentes/abeezee_400_n_w.ttf
41152 bytes
firma: 00 01 00 00 (TrueType)
```

La segunda llamada devolvió «Fuente ya disponible sin conexión», sin volver a descargar.  
La familia inexistente `NoExisteSoundStickerXYZ` terminó en `INCOMPATIBLE`, no creó archivo y no fingió éxito.

### 2.3 Límites honestos

- Se verificó una muestra real amplia, no las 1961 familias completas.
- El progreso depende de que el servidor envíe `Content-Length`; si no lo envía, el estado sigue siendo `DESCARGANDO` con 0 % hasta terminar.
- La revisión visual manual de todas las filas y del porcentaje en pantalla queda **PENDIENTE**; la lógica está cubierta por pruebas.

---

## 3. Fondos animados

### 3.1 Catálogo

Se añadieron seis efectos con identificadores nuevos, sin renombrar ni reemplazar los existentes:

- `espacio`
- `cyberpunk`
- `fuego`
- `oceano`
- `naturaleza`
- `aurora`

El catálogo pasa de 22 a **28 fondos**. El subtítulo de Temas se actualizó a 28 en todos los idiomas disponibles.

### 3.2 Implementación real de animación

Cada efecto tiene su propia función de dibujo en `GlobalBackgroundPainter.kt`:

| Efecto | Movimiento real |
|---|---|
| Espacio | Estrellas con parpadeo, planeta con anillos y estrella fugaz periódica |
| Cyberpunk | Sol retro, rejilla en perspectiva que avanza, skyline con ventanas intermitentes y línea de escaneo |
| Fuego | Resplandor palpitante, lenguas de llama y ascuas ascendentes |
| Océano | Cinco capas de olas sinusoidales a distinta velocidad, reflejo y burbujas |
| Naturaleza | Hierba mecida por viento, hojas que vuelan y luciérnagas |
| Aurora | Cortinas verticales ondulantes sobre cielo estrellado |

Todos usan el reloj `t` compartido. No hay imágenes estáticas ni bucles alternativos.

### 3.3 Vista previa y fondo aplicado

`GlobalAnimatedBackground` (Compose) y `GlobalBackgroundView` (Views) usan:

- la misma `BackgroundSceneFactory.crear(...)`;
- el mismo `BackgroundRenderer.dibujar(...)`;
- la misma configuración persistida de `BackgroundStore`.

No hay un segundo motor para la vista previa.

### 3.4 Reducción de movimiento

`GlobalBackgroundView` ahora registra un `ContentObserver` sobre `Settings.Global.ANIMATOR_DURATION_SCALE`. Antes solo leía el valor al construirse; un cambio en caliente no se detectaba. El observer se retira en `onDetachedFromWindow`.

### 3.5 Pruebas

| Prueba | Resultado |
|---|---|
| `BackgroundEngineTest` | **8/8** |
| `todosLosEfectosSeDibujanSinErrores` | 28/28 efectos dibujan píxeles reales |
| `todosLosEfectosCambianEntreFotogramas` | 28/28 cambian entre `t=3.0` y `t=4.4` |

La segunda prueba compara mapas de bits reales y falla si un efecto parece estático.

### 3.6 Límites honestos

- El movimiento está verificado por diferencia de fotogramas, no por inspección estética manual de cada tema.
- La apariencia final sobre cada pantalla y tamaño de letra queda **PENDIENTE** de revisión visual.

---

## 4. Miuix

### 4.1 Dependencia real

```kotlin
implementation("top.yukonga.miuix.kmp:miuix:0.8.8")
```

`MiuixStyleActivity` usa componentes reales de la biblioteca:

- `MiuixTheme`
- `Card`
- `Button`
- `Switch`
- `Slider`
- `Scaffold`
- `SmallTopAppBar`

No hay una imitación visual de Miuix.

### 4.2 Selector de estilo en Temas

Se añadió la tarjeta **ESTILO DE INTERFAZ** en `ThemePresetActivity`:

- MATERIAL 3;
- LIQUID GLASS;
- MIUIX.

Al elegir MIUIX se activa `MiuixStore`, se guarda `previousStyle` y se aplican esquinas, opacidad y desenfoque de Miuix. Al volver a MATERIAL 3 o LIQUID GLASS se desactiva Miuix sin tocar la tipografía ni los colores del tema. La tarjeta muestra el estado real y abre `MiuixStyleActivity`.

### 4.3 Pruebas

| Prueba | Resultado |
|---|---|
| `MiuixStoreTest` | **3/3** |
| `ThemePresetUiTest` | **8/8** |
| `selectorDeEstiloAplicaMaterialGlassYMiuixPersistente` | Verifica cambio real y persistencia |

### 4.4 Límites honestos

- La coherencia visual de Miuix en todas las pantallas no se revisó manualmente en esta ronda.
- La tarjeta nueva usa los componentes Lab de la app, no Miuix, para no mezclar dos sistemas en la misma pantalla de Temas; Miuix se aplica en su pantalla real.

---

## 5. Redondeo de contornos

Se retiró el bloque legado de `MainActivity` que duplicaba el control (`REDONDEO DE CONTORNOS` con `SeekBar` y presets 1/25/50/100). El control vive ahora en `ContourCard`, justo debajo de:

1. `INTENSIDAD DEL CONTORNO`
2. `GROSOR DEL CONTORNO`
3. `REDONDEO DE CONTORNOS`

Se mantiene un único valor persistido (`ThemeManager.getCornerPercent` / `setCornerPercent`) y los mismos presets.

Prueba añadida en `ThemePresetUiTest`:

- localiza la tarjeta de contornos;
- encuentra el título de redondeo;
- pulsa `PÍLDORA · 100%`;
- verifica `ThemeManager.getCornerPercent(...) == 100`.

---

## 6. Compilación y pruebas ejecutadas

```text
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
BUILD SUCCESSFUL
```

| Clase | Pruebas | Resultado |
|---|---:|---|
| `FontDownloadTest` | 2 | OK |
| `AppearanceTest` | 12 | OK |
| `BackgroundEngineTest` | 8 | OK |
| `ThemePresetUiTest` | 8 | OK |
| `MiuixStoreTest` | 3 | OK |
| `ExperimentalAudioTest` | 3 | OK |
| `SoundStickerSendFlowTest` | 15 | OK |
| `AudioPairPipelineTest` | 12 | OK |
| `RecipientPickerUiTest` | 1 | OK |

**Total dirigido: 64/64.**

---

## 7. Pendientes reales

1. Inspección visual manual de la lista de fuentes con descarga en curso, verificada y fallida.
2. Inspección visual de los 28 fondos en vista previa y en la pantalla principal.
3. Revisión estética de Miuix pantalla por pantalla.
4. Descarga masiva de familias para medir tiempos y fallos de red reales.
5. Confirmar en un receptor físico la reproducción de fondos/animaciones a 60 Hz y con «Reducir movimiento» activo.

Ninguno de estos pendientes invalida las pruebas automáticas anteriores; se declaran para no convertir una comprobación parcial en un «todo verificado».
