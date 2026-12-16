# Seguridad de CI: que compilar no dé acceso al entorno de trabajo

Compilar y probar el proyecto ejecuta código (Gradle, plugins,
scripts, la propia app en el emulador). Estas protecciones hacen que
ese código corra encerrado:

## Workflow de pruebas en emulador
`.github/workflows/pruebas-emulador.yml`:

- **Máquina efímera**: el runner de GitHub Actions se crea para la
  prueba y se destruye al terminar; no tiene acceso al teléfono ni
  a Termux.
- **`permissions: contents: read`** a nivel de workflow y de job: el
  token de la ejecución no puede escribir en el repositorio, crear
  releases ni borrar nada.
- **Sin secretos**: la clave de firma de publicación no está en el
  repositorio. En CI el debug se firma con la clave debug estándar
  (`-PciSinFirmaPublicada`); sin esa propiedad la compilación local
  exige la firma publicada como siempre.
- **`persist-credentials: false`** en checkout: el token no queda en
  disco mientras se compila.
- **Acciones fijadas por SHA completo** (checkout, setup-java,
  android-emulator-runner, upload-artifact), con la versión en
  comentario: nadie puede cambiar el código de la acción moviendo
  una etiqueta.
- **Disparadores seguros**: solo `workflow_dispatch` y push a la
  rama de pruebas. Nunca `pull_request_target`, que es el que daría
  secretos a código procedente de forks.

## Ajustes del repositorio (revisados el 2026-12-15)
- Público, rama por defecto `main`.
- Permisos por defecto de Actions: **read**; las Actions no pueden
  aprobar pull requests.
- Escaneo de secretos: **activado**, con protección de push
  **activada**.
- Alertas de Dependabot: **activadas** en esta revisión.
- Actualizaciones de seguridad de Dependabot: desactivadas (crearían
  pull requests automáticos; decisión del propietario).
- Protección de la rama `main`: **no activada**. Exigir pull request
  y revisión rompería el flujo actual de trabajo directo sobre
  `main`; queda recomendada para cuando se quiera ese flujo, junto
  con exigir el workflow de pruebas en verde.
- Fijación por SHA obligatoria en ajustes de Actions: no activada
  todavía para no romper workflows futuros con etiquetas; el
  workflow de pruebas ya fija por SHA por su cuenta.

## Actualización en la app
Android solo instala una actualización si la firma coincide con la
app instalada, y la app verifica el SHA-256 del asset del release
antes de instalar. Un APK ajeno no puede sustituir al publicado.
