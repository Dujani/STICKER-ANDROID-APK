# Corrección de «Estilo de interfaz» y MIUIX real

Fecha: 2026-12-13  
Proyecto: `~/src/SoundStickerStudio`  
Dispositivo de prueba: `emulator-5554` (Android 16, ARM64)  
Paquete: `com.dujani.soundsticker`  
Biblioteca: `top.yukonga.miuix.kmp:miuix:0.8.8`

## 1. Causa del problema de ThemePresetActivity

`ThemePresetActivity` era una pantalla informativa: mostraba tarjetas con nombres y
descripciones de los estilos, pero no escribía el estilo elegido en la fuente de
verdad ni pedía a la aplicación que se reconstruyera. El estilo real vivía en
`SharedPreferences("theme").getInt("ui_style")`, mientras MIUIX se abría desde una
Activity separada (`MiuixStyleActivity`). Por eso:

- Elegir una tarjeta no cambiaba `ThemeManager.getUiStyle`.
- La sección «Estilo de interfaz» no tenía estado activo funcional.
- La selección no se aplicaba al resto de pantallas.
- Al volver a `MainActivity` se seguía viendo la interfaz anterior.
- MIUIX parecía una galería y no un estilo de interfaz real.

La corrección convierte el selector en una acción real: escribe `InterfaceStyleStore`
(DataStore), materializa los ajustes MIUIX que correspondan, actualiza el estado
activo en la propia pantalla y deja que `MiuixAppTheme` recomponga todas las
pantallas Compose sin reiniciar ni cerrar Temas.

## 2. Causa de la apertura desde el diálogo Java

`MainActivity` construía un diálogo Java (`showUiStyleDialog`) con filas y botones
que abrían `MiuixStyleActivity` mediante `startActivityForResult` y `REQUEST_MIUIX`.
Era una segunda ruta de selección paralela a Temas:

- Duplicaba la selección de interfaz.
- Abría una Activity independiente solo para mostrar Miuix.
- Mantenía dos estados posibles (`SharedPreferences` y ajustes MIUIX).
- El resultado dependía de `onActivityResult`, no de la navegación real.

Se eliminaron `showUiStyleDialog`, `buildUiStylePanel`, `addStyleChoiceRow`,
`abrirMiuix`, `repintarEstilo`, `REQUEST_MIUIX` y la rama de `onActivityResult`.
También se eliminó `MiuixStyleActivity` y su entrada del manifest. El panel MIUIX
ahora se dibuja embebido en `ThemePresetActivity` mediante `MiuixSettingsPanel`.

`MainActivity` conserva su botón TEMAS y su diálogo de tema, pero la entrada
«TEMAS, FONDOS Y ESTILO» abre `ThemePresetActivity`, que es la única pantalla de
estilos. No hay pantallas ni rutas duplicadas.

## 3. Arquitectura y persistencia

### Fuente única de verdad

- `InterfaceStyle.kt` → `InterfaceStyleStore`.
- DataStore: `files/datastore/interface_style.preferences_pb`.
- Clave: `interface_style` (0 = MATERIAL 3, 1 = LIQUID GLASS, 2 = MIUIX).
- Caché síncrona en memoria para que el código Java existente siga usando
  `ThemeManager.getUiStyle(context)` sin `runBlocking` en cada fotograma.
- Migración automática desde `SharedPreferences("theme").getInt("ui_style")` la
  primera vez que DataStore no tiene valor.
- `ThemeManager.getUiStyle/setUiStyle` delegan en `InterfaceStyleStore`; ya no se
  escribe `ui_style` directamente en SharedPreferences.
- `StateFlow` (`InterfaceStyleStore.estado`) permite que Compose reaccione al
  instante.

### Sincronización con los ajustes MIUIX

- `MiuixStore` guarda `enabled`, `dark`, `dynamicColor`, `variant`, `seed`,
  `cornerPercent`, `cardOpacity`, `blur`, `bottomStyle`, `smoothRounding`,
  `showPreview`, `controlScale` y `previousStyle` en
  `files/datastore/miuix_settings.preferences_pb`.
- `InterfaceStyleStore.set` sincroniza `MiuixStore.enabled` y `previousStyle` para
  que no existan estados contradictorios entre el estilo y el panel.
- `ThemeManager.randomTheme` ahora escribe el estilo en DataStore y sincroniza
  MIUIX; antes dejaba `ui_style` en SharedPreferences y el estilo real no cambiaba.
- `ThemeArchive` guarda el `ui_style` vigente y, al restaurar, lo materializa en
  DataStore. `resetear` vuelve a MATERIAL 3 y desactiva MIUIX.

## 4. Archivos modificados

### Nuevos

| Archivo | Función |
| --- | --- |
| `app/src/main/java/com/dujani/soundsticker/InterfaceStyle.kt` | DataStore, caché, migración y `StateFlow` del estilo. |
| `app/src/main/java/com/dujani/soundsticker/MiuixAppTheme.kt` | `MiuixTheme`/`ThemeController` real, `LocalMiuixActive`, `MiuixStore`, ViewModel y wrapper de pantalla. |
| `app/src/main/java/com/dujani/soundsticker/MiuixSettingsPanel.kt` | Panel MIUIX embebido con componentes reales. |
| `app/src/main/java/com/dujani/soundsticker/MiuixLabComponents.kt` | Variantes Miuix de Header, Card, SectionLabel, Action, Chip, Slider, TextField, Message, Dialog y vista previa. |
| `CORRECCION_ESTILO_INTERFAZ_MIUIX.md` | Este informe. |

### Modificados

- `ThemePresetActivity.kt`: selector funcional, estado activo, vista previa,
  acción aplicar, panel MIUIX embebido, persistencia y prueba de estilo.
- `MainActivity.java`: eliminación completa de la ruta Java de MIUIX; se
  conservaron helpers que usaban otras secciones (`sectionLabel`,
  `optionModeName`).
- `ThemeManager.kt`: delegación del estilo a DataStore y sincronización en
  `randomTheme`.
- `InterfaceStyle.kt`: sincronización con `MiuixStore`.
- `ThemeArchive.kt`: exportar/restaurar/resetear el estilo con DataStore.
- `LabUi.kt`: los componentes Lab eligen automáticamente su variante Miuix
  cuando `LocalMiuixActive` está activo; `LabTextField` también.
- `TypographyPanel.kt`: carril horizontal para las pastillas de redondeo y
  corrección del estado real de fuentes.
- `app/src/main/AndroidManifest.xml`: eliminada `MiuixStyleActivity`.
- `StickerFinderActivity.kt`, `FileCenterActivity.kt`, `DiagnosticoActivity.kt`,
  `TerminalActivity.kt`, `Mp4ResultActivity.kt`, `SourceDurationActivity.kt`:
  envueltas con `MiuixAppTheme`.
- `app/src/main/res/values*/strings.xml`: textos del selector de estilo.
- Pruebas: `ThemePresetUiTest.kt`, `MiuixStoreTest.kt`.

### Eliminado

- `app/src/main/java/com/dujani/soundsticker/MiuixStyleActivity.kt`
- Su entrada en `AndroidManifest.xml`.

## 5. Componentes reales de Miuix utilizados

Todos importados de `top.yukonga.miuix.kmp` (versión 0.8.8 resuelta en
`debugRuntimeClasspath`):

- `theme.MiuixTheme`
- `theme.ThemeController`
- `theme.ColorSchemeMode` (`Dark`, `Light`, `MonetDark`, `MonetLight`)
- `theme.darkColorScheme`, `theme.lightColorScheme`
- `theme.ThemePaletteStyle` (`TonalSpot`, `Vibrant`, `Neutral`, `Expressive`)
- `basic.Card`, `basic.CardDefaults`
- `basic.Button`, `basic.ButtonDefaults`
- `basic.TextButton`
- `basic.Switch`
- `basic.Slider`
- `basic.BasicComponent`
- `basic.TextField`
- `basic.Text`

No se usó una imitación dibujada a mano: las tarjetas, botones, interruptores,
deslizadores, campos y filas de preferencias del panel y de las pantallas Compose
pasan por estos componentes. `MiuixStylePreview` y `MiuixSettingsPanel` aplican
`MiuixTheme` real con el `ThemeController` construido desde el tema activo
(colores, semilla, variante, modo claro/oscuro y redondeo continuo).

## 6. Pantallas adaptadas

### Con componentes Miuix reales (pantallas Compose)

- Temas y fondos (`ThemePresetActivity`): selector de estilos, tarjetas Miuix,
  botones, panel de ajustes, switches, sliders, campos y diálogo.
- Buscador de stickers (`StickerFinderActivity`).
- Centro de archivos (`FileCenterActivity`).
- Diagnóstico (`DiagnosticoActivity`).
- Terminal integrada (`TerminalActivity`).
- Resultado MP4 (`Mp4ResultActivity`).
- Duración de fuente (`SourceDurationActivity`).

Todas ellas usan `LabCard`, `LabAction`, `LabChip`, `LabSlider`, `LabTextField`,
`LabDialog` y `LabMessage`, que en modo MIUIX delegan en los componentes Miuix
reales sin duplicar la pantalla ni su lógica.

### Con tokens MIUIX, pero vistas Java personalizadas

- Pantalla principal (`MainActivity`).
- Información (`DashboardActivity`).

Estas dos pantallas están construidas con `View`/`LinearLayout` y dibujo propio.
Sí respetan el estilo MIUIX en color, radio (24 dp), elevación, opacidad, grosor y
redondeo, y el fondo animado sigue funcionando, pero **no están compuestas por
widgets Miuix**. Se documenta como pendiente real; no se marca como completada la
migración profunda de esas pantallas.

### Diálogos y menús Java

Los diálogos de `MainActivity` siguen siendo diálogos Android personalizados.
Adoptan los tokens MIUIX de forma y color, pero no usan el diálogo de Miuix. La
migración completa requiere sustituir cada panel Java por Compose o extraer un
host Compose con lifecycle propio.

## 7. Comportamiento del selector

En `Temas → 07 · ESTILO DE INTERFAZ` cada opción muestra:

- Nombre.
- Descripción.
- Vista previa (la de MIUIX usa `MiuixTheme` real).
- Estado `● ACTIVO`.
- Acción `APLICAR ...`.
- Resumen de ajustes MIUIX activos (redondeo, opacidad y desenfoque).

Al aplicar:

- Se escribe el estilo en DataStore.
- Se actualizan los ajustes MIUIX.
- Se actualiza el estado activo en la misma pantalla.
- `MiuixAppTheme` recompone el contenido al instante.
- No se cierra Temas, no se vuelve a `MainActivity`, no se pierde la sección.
- `MainActivity` reconstruye su interfaz al volver mediante `themeSignature`
  (que incluye `getUiStyle`) y `applyThemeLive`.

## 8. Pruebas realizadas

### Compilación

```text
./gradlew :app:compileDebugKotlin --offline        → OK
./gradlew :app:assembleDebug --offline            → OK
./gradlew :app:assembleDebugAndroidTest --offline → OK
git diff --check                                  → sin errores
```

### Pruebas instrumentadas dirigidas

Ejecutadas en `emulator-5554` con
`com.dujani.soundsticker.test/com.dujani.soundsticker.SoundStickerTestRunner`:

| Clase | Pruebas | Resultado |
| --- | ---: | --- |
| `MiuixStoreTest` | 3 | OK |
| `ThemePresetUiTest` | 9 | OK (ejecutada varias veces) |
| `ThemeManagerTest` | 9 | OK |
| `ThemeArchiveTest` | 8 | OK |
| `UniversalThemeTest` | 3 | OK |
| `UiSmokeTest` | 1 | OK |
| `MainActivityThemeTest` | 1 | OK |

Total dirigido: **34 pruebas OK**.

`ThemePresetUiTest#selectorDeEstiloAplicaMaterialGlassYMiuixPersistente` verifica
que el selector aplica LIQUID GLASS, MIUIX y MATERIAL 3, que MIUIX queda activo en
`MiuixStore` y que al volver a MATERIAL 3 se desactiva. Usa etiquetas de prueba
(`ui_style_apply_0/1/2`) para no confundir el botón del selector con el botón
«APLICAR MIUIX» del panel embebido.

`MiuixStoreTest` verifica que los ajustes sobreviven a la relectura, que
`ThemePresetActivity` sobrevive a la recreación sin finalizar y que desactivar
restaura el estilo anterior sin crear otro motor de temas.

`ThemePresetUiTest#aplicarEstiloConservaLaSeccionActualSinVolverAlPrincipio`
comprueba que, al aplicar MIUIX desde la tarjeta de estilo, la lista no vuelve al
principio: el botón de la tarjeta sigue existiendo y la cabecera inicial ya no está
compuesta. Para ello, el `LazyListState` se recuerda fuera de `MiuixAppTheme`; si
viviera dentro, el cambio de rama del wrapper lo reiniciaría.

### Comprobaciones estáticas

```text
MiuixStyleActivity refs en código → 0 (solo un comentario histórico)
showUiStyleDialog / abrirMiuix / REQUEST_MIUIX / buildUiStylePanel → 0
Escrituras directas de "ui_style" en SharedPreferences → 0
```

### Persistencia real

Tras aplicar MIUIX, el archivo
`files/datastore/interface_style.preferences_pb` contiene el valor `2`
(`STYLE_MIUIX`). Se comprobó con `run-as` en el emulador. El estilo se conserva al
cerrar y volver a abrir la aplicación.

### Prueba visual

- Pantalla principal con MIUIX: fondo animado MATRIX, superficies y botones con
  radio MIUIX (24 dp), contornos y colores del tema.
- `ThemePresetActivity` con MIUIX: tarjetas y botones Miuix, panel con switches y
  sliders Miuix reales, textos de estado y acciones.
- El panel MIUIX permanece dentro de la misma pantalla; no hay Activity extra.

## 9. Errores corregidos durante la implementación

1. **Llaves desbalanceadas en `TerminalActivity.kt`** al envolver con
   `MiuixAppTheme`; se corrigió la indentación y el cierre.
2. **Helpers eliminados por accidente** en `MainActivity.java` al borrar el
   diálogo Java (`sectionLabel`, `optionModeName`); se restauraron porque los usa
   la sección de fondos de opciones.
3. **`Switch` de Material 3 en la vista previa MIUIX**: sustituido por el
   `Switch` real de Miuix.
4. **Desbordamiento de las pastillas de redondeo**: el carril
   `CUADRADO/SUAVE/REDONDO/PÍLDORA` ahora tiene desplazamiento horizontal.
5. **Dos nodos «APLICAR MIUIX»** (selector y panel): se añadieron etiquetas de
   prueba y el test usa la acción correcta.
6. **Estado inicial en MATERIAL 3**: `MiuixAppTheme` fuerza una lectura síncrona
   inicial de `InterfaceStyleStore` para evitar un primer fotograma con el tema
   equivocado.
7. **`ui_style` seguía escribiéndose en SharedPreferences** desde
   `ThemeManager.randomTheme` y `ThemeArchive`; ahora ambas rutas pasan por
   DataStore y sincronizan MIUIX.
8. **Pruebas contaminadas entre sí**: `ThemePresetUiTest` restaura también el
   estilo y los ajustes MIUIX, no solo las preferencias de tema.
9. **La sección volvía al principio al aplicar el estilo**: el
   `LazyListState` vivía dentro de `MiuixAppTheme`; al cambiar de rama Material a
   MIUIX se reiniciaba. Ahora se recuerda en la Activity y se pasa a la pantalla.

## 10. Pendientes y limitaciones

- **Migración profunda de `MainActivity` y `DashboardActivity`**: siguen siendo
  vistas Java personalizadas. Usan tokens MIUIX, pero no `Card`, `Button`,
  `Switch` ni `TextField` de Miuix. Para completarlo hay que reescribir esas
  pantallas en Compose o convertirlas en `ComponentActivity` con un host Compose
  y lifecycle/estado compartidos.
- **Diálogos Java de `MainActivity`**: mantienen su diseño propio con tokens
  MIUIX; no usan el diálogo de Miuix.
- **Reproductor de vídeo nativo**: sigue siendo una vista Android embebida en una
  pantalla Compose; su superficie no es un componente Miuix.
- **Suite completa de pruebas**: no se ejecutó entera porque se cuelga en el flujo
  de `LoginActivity` de Facebook. Se usaron filtros por clase.
- **Envío real por WhatsApp y vinculación QR/código**: requieren teléfono y no se
  validaron visualmente en esta ronda.
- **Pruebas visuales automatizadas**: se hicieron capturas manuales en el
  emulador; no hay golden images en el repositorio.

## 11. Conclusión

El selector «Estilo de interfaz» ya no es informativo: escribe la única fuente de
verdad en DataStore, aplica MIUIX de inmediato, muestra el estado activo y conserva
la selección. La ruta del diálogo Java y la Activity separada de MIUIX fueron
eliminadas. Las pantallas Compose usan componentes Miuix reales; las pantallas Java
heredadas respetan los tokens MIUIX, pero su migración a widgets Miuix queda
declarada como pendiente en lugar de darse por completada.
