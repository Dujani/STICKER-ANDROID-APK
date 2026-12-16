package com.dujani.soundsticker

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.geometry.Offset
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
     * Desplaza [lista] hasta que un texto quede CENTRADO en su ventana.
     *
     * `performScrollToNode` solo busca hacia abajo: si el destino ya
     * quedó por encima (tarjetas enormes de Temas, conteo del Centro
     * de Archivos tras bajar a Opciones avanzadas) seguía hasta el
     * final de la lista y fallaba con la lista ya al fondo. Aquí se
     * lee la posición real del nodo en la semántica y se desplaza con
     * la acción ScrollBy en la dirección que toca; si el nodo aún no
     * está compuesto (LazyColumn) se avanza hacia abajo y, al llegar
     * al final sin encontrarlo, se busca hacia arriba.
     *
     * Éxito = nodo completo dentro de la ventana y centrado (o, en el
     * límite del scroll, completo aunque no se pueda centrar; o nodo
     * más alto que la ventana con su centro alineado). Antes bastaba
     * que el centro asomara en la ventana o que se viera el 50 %:
     * VOLVER A STICKERS (Información) y ACTUALIZAR (Centro de
     * Archivos) quedaban parcialmente fuera y `assertIsDisplayed`
     * fallaba con el nodo ya encontrado.
     *
     * Sin `waitForIdle`: con una animación constante en la pantalla
     * (Temas) cada paso esperaba a un idle que no llegaba y el bucle
     * agotaba el timeout de 120 s de la prueba. El movimiento se
     * verifica sondeando la posición real con límite por paso, y el
     * recorrido entero tiene [maxPasos] y [timeoutMs] acotados.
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
        maxPasos: Int = 80,
        timeoutMs: Long = 30_000,
        permitirGesto: Boolean = true
    ): Boolean = desplazarHastaNodo(
        rule, lista, maxPasos, timeoutMs, permitirGesto
    ) {
        rule.onAllNodesWithText(
            texto, substring = substring, useUnmergedTree = useUnmergedTree
        ).fetchSemanticsNodes()
    }

    /** Igual que [desplazarHastaTexto], buscando por testTag. */
    fun desplazarHastaEtiqueta(
        rule: ComposeContentTestRule,
        lista: SemanticsNodeInteraction,
        etiqueta: String,
        maxPasos: Int = 80,
        timeoutMs: Long = 30_000,
        permitirGesto: Boolean = true
    ): Boolean = desplazarHastaNodo(
        rule, lista, maxPasos, timeoutMs, permitirGesto
    ) {
        rule.onAllNodesWithTag(etiqueta).fetchSemanticsNodes()
    }

    private fun desplazarHastaNodo(
        rule: ComposeContentTestRule,
        lista: SemanticsNodeInteraction,
        maxPasos: Int,
        timeoutMs: Long,
        permitirGesto: Boolean,
        buscar: () -> List<SemanticsNode>
    ): Boolean {
        // Dirección de búsqueda cuando el nodo aún no está compuesto
        // (LazyColumn): primero hacia abajo y, al llegar al final sin
        // encontrarlo, hacia arriba. Cuando el nodo existe manda su
        // posición real, no esta dirección.
        val limiteTiempo = System.currentTimeMillis() + timeoutMs
        var direccion = 1f
        var sinMovimientoAbajo = false
        var sinMovimientoArriba = false
        // Pasos de centrado con el nodo ya completo en ventana: si el
        // desplazamiento se pasa de largo alternando lados, se acepta
        // completo en vez de oscilar alrededor del centro.
        var pasosCentrado = 0
        for (paso in 0 until maxPasos) {
            if (System.currentTimeMillis() >= limiteTiempo) break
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
                if (limites.height <= 0f) {
                    // Compuesto pero aún sin medir: se reintenta en
                    // el siguiente paso en vez de darlo por visible.
                    Thread.sleep(80)
                    continue
                }
                val diferencia = limites.center.y - ventana.center.y
                val completo = dentroCompleto(limites, ventana)
                val centrado = kotlin.math.abs(diferencia) <=
                    maxOf(2f, ventana.height * 0.02f)
                if (centrado &&
                    (completo || limites.height > ventana.height)
                ) {
                    return true
                }
                if (completo) {
                    pasosCentrado++
                    if (pasosCentrado > 3) return true
                }
                // ScrollBy exacto hasta el centro, acotado a la
                // ventana para no saltar por encima del destino.
                val dy = diferencia.coerceIn(
                    -ventana.height * 0.85f, ventana.height * 0.85f
                )
                if (kotlin.math.abs(dy) < 1f) {
                    return completo ||
                        interseccion(limites, ventana) >
                        ventana.height * 0.5f
                }
                if (!desplazarLista(lista, dy, permitirGesto) { buscar() }) {
                    // Sin movimiento: límite real del scroll. Solo
                    // vale si el nodo fresco quedó completo en la
                    // ventana (o es enorme y la cubre); asomar el
                    // 50 % ya no se acepta.
                    val fresco = buscar().minByOrNull { candidato ->
                        kotlin.math.abs(
                            candidato.boundsInRoot.center.y -
                                ventana.center.y
                        )
                    } ?: return false
                    val limitesFrescos = fresco.boundsInRoot
                    return dentroCompleto(limitesFrescos, ventana) ||
                        (limitesFrescos.height > ventana.height &&
                            interseccion(limitesFrescos, ventana) >
                            ventana.height * 0.5f)
                }
            } else {
                val dy = direccion * ventana.height * 0.6f
                if (!desplazarLista(lista, dy, permitirGesto) { buscar() }) {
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
            val limites = nodo.boundsInRoot
            dentroCompleto(limites, ventana) ||
                (limites.height > ventana.height &&
                    kotlin.math.abs(
                        limites.center.y - ventana.center.y
                    ) <= maxOf(2f, ventana.height * 0.02f))
        }
    }

    /** Nodo entero dentro de la ventana, sin recorte arriba ni abajo. */
    private fun dentroCompleto(
        limites: androidx.compose.ui.geometry.Rect,
        ventana: androidx.compose.ui.geometry.Rect
    ): Boolean = limites.height > 0f &&
        limites.top >= ventana.top - 1f &&
        limites.bottom <= ventana.bottom + 1f

    private fun interseccion(
        limites: androidx.compose.ui.geometry.Rect,
        ventana: androidx.compose.ui.geometry.Rect
    ): Float = (minOf(limites.bottom, ventana.bottom) -
        maxOf(limites.top, ventana.top)).coerceAtLeast(0f)

    /**
     * Un paso de desplazamiento; devuelve si la lista se movió de
     * verdad. Primero la acción semántica ScrollBy exacta y, solo si
     * no mueve nada (dentro de un ítem enorme de LazyColumn el rango
     * de scroll publicado puede no cambiar aunque haya recorrido) y
     * [permitirGesto], un gesto vertical PROPORCIONAL a la distancia
     * que falta: el gesto fijo anterior desplazaba media ventana
     * aunque faltaran unos píxeles, se pasaba del destino y el bucle
     * oscilaba hasta agotar el timeout de la prueba.
     *
     * El movimiento se verifica por los límites del nodo buscado y
     * por la posición publicada, sondeando con límite y esperando a
     * que la firma se estabilice; sin `waitForIdle`, que con una
     * animación constante en pantalla no llega nunca a idle.
     */
    private fun desplazarLista(
        lista: SemanticsNodeInteraction,
        dy: Float,
        permitirGesto: Boolean,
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
            if (!esperarHasta(700) { firma() != antes }) return false
            // Asentamiento: firma estable en dos lecturas seguidas,
            // para no leer la posición a mitad del desplazamiento ni
            // el rebote transitorio del overscroll en el límite.
            var previa = firma()
            var estables = 0
            val limite = System.currentTimeMillis() + 900
            while (System.currentTimeMillis() < limite && estables < 2) {
                Thread.sleep(60)
                val actual = firma()
                if (actual == previa) {
                    estables++
                } else {
                    previa = actual
                    estables = 0
                }
            }
            return firma() != antes
        }
        val antes = firma()
        runCatching {
            lista.performSemanticsAction(SemanticsActions.ScrollBy) { accion ->
                accion(0f, dy)
            }
        }
        if (esperarMovimiento(antes)) return true
        if (!permitirGesto) return false
        // Respaldo con gesto proporcional a lo que falta por recorrer.
        val antesGesto = firma()
        if (antesGesto != antes) return true
        val gesto = runCatching {
            lista.performTouchInput {
                val distancia = kotlin.math.abs(dy)
                    .coerceIn(48f, height * 0.65f)
                // Borde izquierdo: no arrastrar sliders ni filas
                // horizontales del contenido.
                val x = width * 0.06f
                val centroY = height / 2f
                val inicioY = if (dy > 0f) {
                    centroY + distancia / 2f
                } else {
                    centroY - distancia / 2f
                }
                val finY = if (dy > 0f) {
                    centroY - distancia / 2f
                } else {
                    centroY + distancia / 2f
                }
                swipe(Offset(x, inicioY), Offset(x, finY), 250)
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

    /**
     * Vídeo real de Dujani para las pruebas P0/duración/120: primero la
     * copia en el espacio externo propio de la app de pruebas
     * (Android/data/<paquete>/files, sin permiso de almacenamiento) y,
     * si no está, la ruta histórica en Download. Sin ninguna de las dos
     * las pruebas se omiten con causa; el material no va al repo.
     */
    fun videoReal(context: Context): File {
        val propio = File(context.getExternalFilesDir(null), "p0_gollum.mp4")
        if (propio.isFile) return propio
        return File("/sdcard/Download/p0_gollum.mp4")
    }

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
