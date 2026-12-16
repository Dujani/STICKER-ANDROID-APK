package com.dujani.soundsticker

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * Entorno de ejecución aislado para las pruebas de la CLI.
 *
 * Las pruebas nunca deben tocar la sesión real de WhatsApp del usuario: un
 * `@Before` que borraba `whatsapp/auth` dejaba la cuenta desvinculada. Aquí se
 * crea un STICKER_HOME temporal cuyo único contenido compartido es el motor
 * Node (enlace simbólico); credenciales, tareas, salidas y perfiles viven en
 * el directorio temporal.
 *
 * El borrado NO sigue enlaces simbólicos: `File.deleteRecursively()` sí los
 * seguía y llegó a vaciar el motor Node real.
 */
object EntornoPrueba {

    /**
     * Entorno UI determinista, aplicado ANTES de lanzar cada actividad.
     *
     * Causa raíz de la tanda de fallos en CI: el orquestador borra los
     * datos y permisos de la app antes de cada prueba
     * (`clearPackageData`), así que lo que el runner fijaba en su
     * `onCreate` (modo ONLINE, consentimiento rechazado y permiso de
     * notificaciones) ya no estaba vigente al abrir la pantalla, y el
     * emulador en inglés hacía que `LocaleManager` resolviera la
     * interfaz en inglés mientras las pruebas buscan los textos en
     * español. Resultado: diálogo de notificaciones en inglés tapando
     * la UI, textos no encontrados y actividades sin foco.
     *
     * Esto se ejecuta por prueba, justo antes de lanzar la actividad:
     * idioma español fijado, modo ONLINE, informes rechazados (ningún
     * diálogo de primer arranque ni informes saliendo del emulador),
     * POST_NOTIFICATIONS concedido vía UiAutomation (equivalente a
     * GrantPermissionRule, cuyo artefacto `androidx.test:rules` no es
     * dependencia del proyecto) y micro-animaciones reducidas para que
     * Compose pueda llegar a idle.
     */
    fun prepararUi() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        AnimacionesUi.reducirForzado = true
        runCatching { LocaleManager.set(context, AppLanguage.SPANISH) }
        runCatching { ModoOperacion.guardar(context, ModoOperacion.ONLINE) }
        runCatching {
            ServicioInformes.guardarConsentimiento(
                context,
                ServicioInformes.Consentimiento.RECHAZADO
            )
        }
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
    }

    /**
     * Regla para aplicar [prepararUi] antes que la regla que lanza la
     * actividad (`createAndroidComposeRule`): se declara con
     * `@get:Rule(order = 0)` y la de Compose con `order = 1`, porque
     * un `@Before` llegaría tarde (la actividad ya estaría abierta en
     * inglés y con el diálogo de permisos encima).
     */
    class ReglaUiDeterminista : TestRule {
        override fun apply(base: Statement, description: Description): Statement =
            object : Statement() {
                override fun evaluate() {
                    prepararUi()
                    base.evaluate()
                }
            }
    }

    /**
     * Espera por condición con límite, sin `waitForIdleSync`: si una
     * animación o un repintado mantiene el hilo principal ocupado,
     * `waitForIdleSync` agota su propio tiempo y oculta la causa; aquí
     * se sondea el estado real (árbol de accesibilidad, foco, etc.) y
     * se devuelve si se cumplió, para asertar con el volcado visible.
     */
    fun esperarHasta(timeoutMs: Long = 15_000, condicion: () -> Boolean): Boolean {
        val limite = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < limite) {
            if (runCatching { condicion() }.getOrDefault(false)) return true
            Thread.sleep(100)
        }
        return runCatching { condicion() }.getOrDefault(false)
    }

    /**
     * Desplaza [lista] hasta que un texto quede dentro de su ventana.
     *
     * `performScrollToNode` solo busca hacia abajo: si el destino ya
     * quedó por encima (tarjetas enormes de Temas, conteo del Centro
     * de Archivos tras bajar a Opciones avanzadas) seguía hasta el
     * final de la lista y fallaba con la lista ya al fondo. Aquí se
     * lee la posición real del nodo en la semántica y se desplaza con
     * la acción ScrollBy en la dirección que toca, en pasos de como
     * mucho el 85 % de la ventana; si el nodo aún no está compuesto
     * (LazyColumn) se avanza hacia abajo y, al llegar al final sin
     * encontrarlo, se busca hacia arriba. Devuelve si quedó visible;
     * quien llama aserta con el texto buscado en el mensaje.
     *
     * Ojo con el texto: la interfaz se pinta en mayúsculas puras
     * (TextoMayusculas), así que hay que buscar el texto tal como se
     * muestra («ACTUALIZAR APLICACIÓN»), no el literal del código.
     */
    fun desplazarHastaTexto(
        rule: ComposeContentTestRule,
        lista: SemanticsNodeInteraction,
        texto: String,
        substring: Boolean = false,
        useUnmergedTree: Boolean = false,
        maxPasos: Int = 300
    ): Boolean = desplazarHastaNodo(rule, lista, maxPasos) {
        rule.onAllNodesWithText(
            texto, substring = substring, useUnmergedTree = useUnmergedTree
        ).fetchSemanticsNodes()
    }

    /** Igual que [desplazarHastaTexto], buscando por testTag. */
    fun desplazarHastaEtiqueta(
        rule: ComposeContentTestRule,
        lista: SemanticsNodeInteraction,
        etiqueta: String,
        maxPasos: Int = 300
    ): Boolean = desplazarHastaNodo(rule, lista, maxPasos) {
        rule.onAllNodesWithTag(etiqueta).fetchSemanticsNodes()
    }

    private fun desplazarHastaNodo(
        rule: ComposeContentTestRule,
        lista: SemanticsNodeInteraction,
        maxPasos: Int,
        buscar: () -> List<SemanticsNode>
    ): Boolean {
        // Dirección de búsqueda cuando el nodo aún no está compuesto
        // (LazyColumn): primero hacia abajo y, al llegar al final sin
        // encontrarlo, hacia arriba. Cuando el nodo existe manda su
        // posición real, no esta dirección.
        var direccion = 1f
        var sinMovimientoAbajo = false
        var sinMovimientoArriba = false
        repeat(maxPasos) {
            val ventana = runCatching {
                lista.fetchSemanticsNode().boundsInRoot
            }.getOrNull() ?: return false
            if (ventana.height <= 0f) return false
            val nodo = buscar().minByOrNull { candidato ->
                kotlin.math.abs(
                    candidato.boundsInRoot.center.y - ventana.center.y
                )
            }
            if (nodo != null) {
                val limites = nodo.boundsInRoot
                if (esVisible(limites, ventana)) return true
                // Paso de como mucho el 60 % de la ventana: con el
                // 85 % anterior un ScrollBy asíncrono aún sin aplicar
                // se repetía y la lista oscilaba alrededor del
                // destino (VOLVER A STICKERS, ACTUALIZAR al fondo de
                // la tarjeta avanzada, RECTOS dentro de la tarjeta 7)
                // sin que el centro entrara nunca en la ventana.
                val dy = (limites.center.y - ventana.center.y)
                    .coerceIn(-ventana.height * 0.6f, ventana.height * 0.6f)
                if (kotlin.math.abs(dy) < 1f) {
                    // Centro alineado pero fuera: nodo más alto que
                    // la ventana; vale la intersección real.
                    return interseccion(limites, ventana) > 0f
                }
                if (!desplazarLista(rule, lista, dy) { buscar() }) {
                    // Sin movimiento ni con ScrollBy ni con gesto:
                    // o ya estamos en el límite de la lista. Si el
                    // nodo asoma de verdad en la ventana se acepta
                    // (assertIsDisplayed lo ve); si no, no hay más
                    // recorrido en esa dirección y se informa.
                    return interseccion(limites, ventana) >=
                        minOf(limites.height, ventana.height) * 0.5f
                }
            } else {
                val dy = direccion * ventana.height * 0.6f
                if (!desplazarLista(rule, lista, dy) { buscar() }) {
                    if (direccion > 0f) {
                        sinMovimientoAbajo = true
                        direccion = -1f
                    } else {
                        sinMovimientoArriba = true
                    }
                    if (sinMovimientoAbajo && sinMovimientoArriba) {
                        return false
                    }
                }
            }
        }
        val ventana = runCatching {
            lista.fetchSemanticsNode().boundsInRoot
        }.getOrNull() ?: return false
        return buscar().any { nodo ->
            esVisible(nodo.boundsInRoot, ventana)
        }
    }

    /** Centro dentro de la ventana, o nodo enorme que la cubre. */
    private fun esVisible(
        limites: androidx.compose.ui.geometry.Rect,
        ventana: androidx.compose.ui.geometry.Rect
    ): Boolean {
        if (limites.height <= 0f) return false
        if (limites.center.y >= ventana.top &&
            limites.center.y <= ventana.bottom
        ) {
            return true
        }
        return limites.height > ventana.height &&
            interseccion(limites, ventana) > ventana.height * 0.5f
    }

    private fun interseccion(
        limites: androidx.compose.ui.geometry.Rect,
        ventana: androidx.compose.ui.geometry.Rect
    ): Float = (minOf(limites.bottom, ventana.bottom) -
        maxOf(limites.top, ventana.top)).coerceAtLeast(0f)

    /**
     * Un paso de desplazamiento; devuelve si la lista se movió de
     * verdad. Primero la acción semántica ScrollBy y, si no mueve
     * nada (dentro de un ítem enorme de LazyColumn el rango de
     * scroll publicado puede no cambiar aunque haya recorrido, y
     * darlo por «sin recorrido» era el fallo de ACTUALIZAR/RECTOS),
     * un gesto vertical real sobre la lista. El movimiento se
     * verifica por los límites del nodo buscado y por la posición
     * publicada, esperando por condición a que el desplazamiento
     * asíncrono se aplique en vez de dormir a ciegas.
     */
    private fun desplazarLista(
        rule: ComposeContentTestRule,
        lista: SemanticsNodeInteraction,
        dy: Float,
        buscar: () -> List<SemanticsNode>
    ): Boolean {
        fun posicion(): Float? = runCatching {
            lista.fetchSemanticsNode().config[
                SemanticsProperties.VerticalScrollAxisRange
            ].value()
        }.getOrNull()
        fun firma(): String {
            val ventana = runCatching {
                lista.fetchSemanticsNode().boundsInRoot
            }.getOrNull()
            val centro = buscar().minByOrNull { candidato ->
                if (ventana == null) 0f else kotlin.math.abs(
                    candidato.boundsInRoot.center.y - ventana.center.y
                )
            }?.boundsInRoot?.center?.y
            // Sin nodo compuesto manda la posición publicada y los
            // límites de los hijos visibles de la lista.
            val hijos = runCatching {
                lista.fetchSemanticsNode().children
                    .joinToString(",") {
                        "${it.boundsInRoot.top.toInt()}"
                    }
            }.getOrDefault("")
            return "${posicion()}|$centro|$hijos"
        }
        fun esperarMovimiento(antes: String): Boolean {
            runCatching { rule.waitForIdle() }
            if (!esperarHasta(1_200) { firma() != antes }) return false
            // Movimiento neto, no el rebote transitorio del
            // overscroll en el límite de la lista.
            runCatching { rule.waitForIdle() }
            return firma() != antes
        }
        val antes = firma()
        var consumido = false
        runCatching {
            lista.performSemanticsAction(SemanticsActions.ScrollBy) { accion ->
                consumido = accion(0f, dy)
            }
        }
        if (consumido && esperarMovimiento(antes)) return true
        // Respaldo con gesto real: ScrollBy puede devolver true sin
        // mover (ítem enorme) o false quedando recorrido.
        val antesGesto = firma()
        val gesto = runCatching {
            lista.performTouchInput {
                if (dy > 0f) {
                    // Borde izquierdo: no arrastrar sliders ni
                    // filas horizontales del contenido.
                    swipe(
                        androidx.compose.ui.geometry.Offset(
                            width * 0.06f, height * 0.8f
                        ),
                        androidx.compose.ui.geometry.Offset(
                            width * 0.06f, height * 0.25f
                        ),
                        250
                    )
                } else {
                    swipe(
                        androidx.compose.ui.geometry.Offset(
                            width * 0.06f, height * 0.2f
                        ),
                        androidx.compose.ui.geometry.Offset(
                            width * 0.06f, height * 0.75f
                        ),
                        250
                    )
                }
            }
            true
        }.getOrDefault(false)
        if (!gesto) return false
        return esperarMovimiento(antesGesto)
    }

    /**
     * Los binarios nativos (FFmpeg, Node, terminal) solo existen para
     * ARM64, el destino real. En emulador x86_64 esas pruebas se
     * omiten con causa visible en vez de fallar por timeout/crash.
     */
    fun requiereArm64() {
        Assume.assumeTrue(
            "Requiere binarios ARM64; ABI del dispositivo: " +
                Build.SUPPORTED_ABIS.joinToString(),
            // El puente de traducción x86 anuncia arm64-v8a en
            // SUPPORTED_ABIS aunque los binarios no corran: manda
            // la ABI primaria del dispositivo.
            Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a"
        )
    }

    /** Crea un STICKER_HOME vacío con el motor Node enlazado. */
    fun crear(context: Context, spec: TerminalEnvironment.Spec, nombre: String): File {
        val home = File(context.cacheDir, "entorno-prueba/$nombre")
        borrarSinSeguirEnlaces(home.toPath())
        home.mkdirs()
        val nodo = File(home, "node")
        val motor = File(spec.home, "node")
        if (!motor.isDirectory) {
            throw IOException("El motor Node no está instalado en ${motor.absolutePath}")
        }
        Files.createSymbolicLink(nodo.toPath(), motor.toPath())
        return home
    }

    /**
     * Prepara el mismo intérprete y entorno que la terminal, pero con
     * STICKER_HOME apuntando al directorio aislado.
     */
    fun proceso(
        spec: TerminalEnvironment.Spec,
        home: File,
        vararg args: String
    ): ProcessBuilder {
        val pb = ProcessBuilder(
            "/system/bin/sh",
            File(spec.home, "bin/sticker.sh").absolutePath,
            *args
        )
        pb.redirectErrorStream(true)
        pb.directory(home)
        val env = pb.environment()
        env.clear()
        for (entry in spec.env) {
            val i = entry.indexOf('=')
            if (i > 0) env[entry.substring(0, i)] = entry.substring(i + 1)
        }
        env["STICKER_HOME"] = home.absolutePath
        env["HOME"] = home.absolutePath
        env["PWD"] = home.absolutePath
        return pb
    }

    /**
     * Borra un árbol sin atravesar enlaces simbólicos.
     *
     * `walkFileTree` sin `FOLLOW_LINKS` entrega el propio enlace en
     * `visitFile`; ahí se borra el enlace, nunca el directorio de destino.
     */
    private fun borrarSinSeguirEnlaces(raiz: Path) {
        if (!Files.exists(raiz, LinkOption.NOFOLLOW_LINKS)) return
        Files.walkFileTree(
            raiz,
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(
                    file: Path,
                    attrs: BasicFileAttributes
                ): FileVisitResult {
                    Files.deleteIfExists(file)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(
                    file: Path,
                    exc: IOException
                ): FileVisitResult {
                    Files.deleteIfExists(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(
                    dir: Path,
                    exc: IOException?
                ): FileVisitResult {
                    Files.deleteIfExists(dir)
                    return FileVisitResult.CONTINUE
                }
            }
        )
    }
}
