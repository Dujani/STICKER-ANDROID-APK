/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Activity
import androidx.core.content.edit
import android.app.Dialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp

/**
 * Diálogos secundarios de la pantalla principal pintados con Compose
 * (fase 4, subfase a): confirmaciones e información de envío e
 * importación que antes construía MainActivity con vistas clásicas.
 * Solo cambia quién pinta: textos, orden, colores por rol de paleta
 * (en vivo con el tema), márgenes, ventana y retroceso ventana a
 * ventana son los mismos de `dialogPanel`/`action`/`showDialogWindow`.
 * La lógica (validación, ZIP/STK, enlace, lanzamiento a WhatsApp)
 * sigue en MainActivity y llega aquí como acciones ya preparadas.
 */
object DialogoPrincipalCompose {

    /**
     * Un bloque de texto del panel. El color va por rol de paleta
     * («accent», «amber», «green», «red», «text», «muted», «stroke»)
     * para repintarse en vivo si el tema cambia con el diálogo abierto,
     * igual que el resto de superficies Compose.
     */
    class Bloque(
        @JvmField val texto: String,
        @JvmField val colorRol: String,
        @JvmField val tamanoBase: Float,
        @JvmField val rellenoSuperiorDp: Int,
        @JvmField val rellenoInferiorDp: Int
    ) {
        /** Texto seleccionable (enlace del pack). */
        @JvmField var seleccionable: Boolean = false

        /** Caja con contorno de panel (panelStroke 12, relleno 10). */
        @JvmField var caja: Boolean = false

        /** Resumen visual del pack en vez de texto. */
        @JvmField var packResumen: StickerPackBuilder.Pack? = null

        /** Margen superior del bloque (resumen del pack: 6). */
        @JvmField var margenSuperiorDp: Int = 0

        /** Tamaño de descripciones de TEMAS → TIPOGRAFÍA (tag DESCRIPCION). */
        @JvmField var descripcion: Boolean = false

        /** Texto vivo: se relee tras cada pulsación (estado del diálogo). */
        @JvmField var textoDinamico: java.util.function.Supplier<String>? = null
    }

    /**
     * Una opción `action(...)` del diálogo. Como en el botón clásico,
     * el color que manda es el de relleno si va rellena y el de texto
     * si va en contorno; aquí viaja por rol de paleta.
     */
    class Opcion(
        @JvmField val etiqueta: String,
        @JvmField val rellena: Boolean,
        @JvmField val colorRol: String,
        @JvmField val margenSuperiorDp: Int,
        @JvmField val accion: Runnable
    ) {
        @JvmField var habilitada: Boolean = true
        @JvmField var alfa: Float = 1f

        /** Cerrar el diálogo antes de la acción, como hacía cada botón. */
        @JvmField var cerrarAntes: Boolean = true

        /** Bloque de texto intercalado entre opciones (sin botón). */
        @JvmField var bloque: Bloque? = null

        /**
         * Rol de color vivo (p. ej. objetivo elegido del optimizador):
         * se relee tras cada pulsación sin cerrar el diálogo.
         */
        @JvmField var colorRolDinamico: java.util.function.Supplier<String>? =
            null
    }

    private fun colorDeRol(palette: ThemeManager.Palette, rol: String): Int =
        when (rol) {
            "accent" -> palette.accent
            "amber" -> palette.amber
            "green" -> palette.green
            "red" -> palette.red
            "muted" -> palette.muted
            "stroke" -> palette.stroke
            "card" -> palette.card
            "bg" -> palette.bg
            else -> palette.text
        }

    @Composable
    private fun Contenido(
        titulo: String,
        colorTituloRol: String,
        tamanoTitulo: Float,
        bloques: List<Bloque>,
        opciones: List<Opcion>,
        atras: () -> Unit,
        cerrar: () -> Unit
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        // Repintado tras acciones que no cierran (objetivos del
        // optimizador): bloques y colores dinámicos se releen.
        var version by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableIntStateOf(0)
        }
        val versionActual = version
        // Altura de la PANTALLA real, no del contenedor del propio
        // diálogo: LocalWindowInfo dentro de un Dialog devuelve el
        // tamaño de esa ventana (aún sin medir al componer), y la
        // columna del menú colapsaba a altura cero —la ventana se
        // «mostraba» pero no se veía nada—. Era la regresión de la
        // pasada de lint que cambió screenHeightDp por containerSize.
        val recursosAltura = LocalResources.current
        val altoPantalla = with(LocalDensity.current) {
            recursosAltura.displayMetrics.heightPixels.toDp()
        }
        // Scroll propio con tope del 88 %: en diálogos largos el gesto
        // desplaza el contenido, nunca la interfaz principal de fondo;
        // los cortos se ven exactamente como antes (altura del panel).
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = altoPantalla * 0.88f)
                .verticalScroll(rememberScrollState())
        ) {
            PanelEnvio(
                palette,
                variantePrincipal = true,
                rellenoHorizontal = 20,
                rellenoVertical = 18
            ) {
                TituloEnvio(
                    titulo,
                    colorDeRol(palette, colorTituloRol),
                    tamanoBase = tamanoTitulo
                )
                for (bloque in bloques) {
                    val textoBloque = bloque.textoDinamico?.get()
                        ?: bloque.texto
                    val pack = bloque.packResumen
                    if (pack != null) {
                        if (bloque.margenSuperiorDp > 0) {
                            Spacer(Modifier.height(bloque.margenSuperiorDp.dp))
                        }
                        PackSummaryCompose(pack, palette)
                    } else if (bloque.caja) {
                        val forma = RoundedCornerShape(
                            (12f * ThemeManager.cornerScale(context)).dp
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(forma)
                                .background(
                                    Color(
                                        StyleConfigStore.conOpacidadTarjeta(
                                            context, palette.card
                                        )
                                    )
                                )
                                .labBorder(
                                    Color(palette.stroke), forma, 1.dp
                                )
                                .padding(10.dp)
                        ) {
                            TextoEnvio(
                                textoBloque,
                                colorDeRol(palette, bloque.colorRol),
                                tamanoBase = bloque.tamanoBase,
                                seleccionable = bloque.seleccionable
                            )
                        }
                    } else {
                        TextoEnvio(
                            textoBloque,
                            colorDeRol(palette, bloque.colorRol),
                            tamanoBase = bloque.tamanoBase,
                            modifier = Modifier.padding(
                                top = bloque.rellenoSuperiorDp.dp,
                                bottom = bloque.rellenoInferiorDp.dp
                            ),
                            seleccionable = bloque.seleccionable,
                            descripcion = bloque.descripcion
                        )
                    }
                }
                for (opcion in opciones) {
                    val intercalado = opcion.bloque
                    if (intercalado != null) {
                        TextoEnvio(
                            intercalado.texto,
                            colorDeRol(palette, intercalado.colorRol),
                            tamanoBase = intercalado.tamanoBase,
                            modifier = Modifier.padding(
                                top = intercalado.rellenoSuperiorDp.dp,
                                bottom = intercalado.rellenoInferiorDp.dp
                            ),
                            seleccionable = intercalado.seleccionable,
                            descripcion = intercalado.descripcion
                        )
                        continue
                    }
                    val color = colorDeRol(
                        palette,
                        opcion.colorRolDinamico?.get() ?: opcion.colorRol
                    )
                    BotonEnvio(
                        opcion.etiqueta,
                        estiloAccionPrincipal(
                            context, opcion.etiqueta, opcion.rellena,
                            color, color, palette
                        ),
                        margenSuperiorDp = opcion.margenSuperiorDp,
                        habilitado = opcion.habilitada,
                        alfa = opcion.alfa,
                        rellenoHorizontal = 14,
                        rellenoVertical = 10,
                        espaciadoLetras = true,
                        onClick = {
                            // CANCELAR/CERRAR/× retroceden una ventana,
                            // como los cableaba DialogNav en las vistas.
                            if (opcion.etiqueta == "CANCELAR" ||
                                opcion.etiqueta == "CERRAR" ||
                                opcion.etiqueta == "×"
                            ) {
                                atras()
                            } else {
                                if (opcion.cerrarAntes) cerrar()
                                opcion.accion.run()
                                if (!opcion.cerrarAntes) version++
                            }
                        }
                    )
                }
            }
        }
    }

    /**
     * Muestra el diálogo con la ventana de siempre. Devuelve el diálogo
     * o null si no pudo mostrarse (segundo plano/token), igual que
     * `showDialogWindow` devolvía false.
     */
    @JvmStatic
    @JvmOverloads
    fun mostrar(
        activity: Activity,
        titulo: String,
        colorTituloRol: String,
        tamanoTitulo: Float,
        bloques: List<Bloque>,
        opciones: List<Opcion>,
        cancelable: Boolean = true,
        noVolver: Boolean = false
    ): Dialog? = mostrarDialogoCompose(
        activity,
        cancelable = cancelable,
        canceledOnTouchOutside = cancelable,
        noVolver = noVolver
    ) { atras, cerrar ->
        Contenido(
            titulo, colorTituloRol, tamanoTitulo, bloques, opciones,
            atras, cerrar
        )
    }

    /**
     * Diálogo de progreso sin botones (título + texto), como los que
     * construían `importProgress`, `shareMotionStk` y la preparación
     * del envío con audio. El llamador lo cierra al terminar.
     */
    @JvmStatic
    fun mostrarProgreso(
        activity: Activity,
        titulo: String,
        colorTituloRol: String,
        tamanoTitulo: Float,
        texto: String,
        colorTextoRol: String,
        tamanoTexto: Float,
        rellenoSuperiorDp: Int,
        rellenoInferiorDp: Int,
        descripcion: Boolean
    ): Dialog {
        val bloque = Bloque(
            texto, colorTextoRol, tamanoTexto,
            rellenoSuperiorDp, rellenoInferiorDp
        )
        bloque.descripcion = descripcion
        // Nunca null: el llamador cierra el progreso al terminar aunque
        // la ventana no pudiera mostrarse (segundo plano).
        // Transitorio: un progreso cerrado no debe resucitar como
        // padre al retroceder desde la ventana que lo sustituye
        // (destinos tras «preparando envío», menú tras crear el STK…).
        return mostrar(
            activity, titulo, colorTituloRol, tamanoTitulo,
            listOf(bloque), emptyList(), noVolver = true
        ) ?: Dialog(activity)
    }

    /**
     * Igual que [mostrarProgreso] pero sin cancelación (ni Atrás ni
     * tocar fuera), como el progreso de exportación con formato.
     */
    @JvmStatic
    fun mostrarProgresoNoCancelable(
        activity: Activity,
        titulo: String,
        colorTituloRol: String,
        tamanoTitulo: Float,
        texto: String,
        colorTextoRol: String,
        tamanoTexto: Float,
        rellenoSuperiorDp: Int,
        rellenoInferiorDp: Int
    ): Dialog {
        val bloque = Bloque(
            texto, colorTextoRol, tamanoTexto,
            rellenoSuperiorDp, rellenoInferiorDp
        )
        return mostrar(
            activity, titulo, colorTituloRol, tamanoTitulo,
            listOf(bloque), emptyList(), false, noVolver = true
        ) ?: Dialog(activity)
    }
}

/**
 * Selector de destinatarios y diálogo de nombres (fase 4, subfase a):
 * antes los pintaba MainActivity con CheckBox/EditText clásicos. Solo
 * cambia quién pinta; selección, filtrado, resumen, modo Baileys,
 * nombres aleatorios y envío siguen con la misma lógica y textos.
 */
object DestinosCompose {

    fun interface AlEnviar {
        fun enviar(
            destinos: List<SoundStickerSendFlow.Destino>,
            nativo: Boolean
        )
    }

    private fun resumenSeleccion(
        seleccion: Map<String, SoundStickerSendFlow.Destino>
    ): String {
        if (seleccion.isEmpty()) return "SELECCIONADOS: 0"
        val texto = StringBuilder("SELECCIONADOS: ").append(seleccion.size)
        var mostrados = 0
        for (destino in seleccion.values) {
            if (mostrados >= 6) {
                texto.append("\n… y ").append(seleccion.size - 6)
                    .append(" más")
                break
            }
            texto.append("\n· ")
                .append(if (destino.esGrupo) "GRUPO " else "CHAT ")
                .append(destino.nombre)
            mostrados++
        }
        return texto.toString()
    }

    @JvmStatic
    fun mostrarDestinos(
        activity: Activity,
        lista: List<SoundStickerSendFlow.Destino>,
        modoNativoInicial: Boolean,
        avisoContactos: String? = null,
        totalStickers: Int = 1,
        conAudio: Boolean = false,
        alCambiarModo: java.util.function.Function<Boolean, Boolean>,
        alSinSeleccion: Runnable,
        alEnviar: AlEnviar,
        alCompartir: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, cerrar ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        var buscar by remember {
            mutableStateOf("")
        }
        var modoNativo by remember {
            mutableStateOf(modoNativoInicial)
        }
        var confirmarEnvio by remember { mutableStateOf(false) }
        val seleccion = remember {
            mutableStateMapOf<
                String, SoundStickerSendFlow.Destino>()
        }
        // Orden de selección = orden de marcado, como el LinkedHashMap.
        val orden = remember {
            mutableStateListOf<String>()
        }
        // Altura de la PANTALLA real, no del contenedor del propio
        // diálogo: LocalWindowInfo dentro de un Dialog devuelve el
        // tamaño de esa ventana (aún sin medir al componer), y la
        // columna del menú colapsaba a altura cero —la ventana se
        // «mostraba» pero no se veía nada—. Era la regresión de la
        // pasada de lint que cambió screenHeightDp por containerSize.
        val recursosAltura = LocalResources.current
        val altoPantalla = with(LocalDensity.current) {
            recursosAltura.displayMetrics.heightPixels.toDp()
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = altoPantalla * 0.88f)
                .verticalScroll(rememberScrollState())
        ) {
            PanelEnvio(
                palette,
                variantePrincipal = true,
                rellenoHorizontal = 20,
                rellenoVertical = 18
            ) {
                TituloEnvio("ELEGIR DESTINATARIOS", palette.accent)
                TextoEnvio(
                    "Marca todos los contactos y grupos que quieras: se envía el mismo " +
                        "sticker a cada uno, sin volver a crearlo. Puedes combinar contactos " +
                        "y grupos y buscar por nombre, número o JID.\n\n" +
                        "El envío es en serie, respeta el ritmo de WhatsApp y muestra un " +
                        "resultado por destinatario. Un fallo en uno no detiene a los demás.\n\n" +
                        "AUDIO INTEGRADO (BAILEYS, PREDETERMINADO): un solo " +
                        "audioStickerMessage por sticker, con el Ogg completo y su " +
                        "duración. La reproducción la decide el cliente de WhatsApp.\n\n" +
                        "Desmarcado: sticker + nota de voz (separado), como alternativa.",
                    palette.muted,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
                )
                androidx.compose.foundation.layout.Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment =
                        androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = modoNativo,
                        onCheckedChange = { marcado ->
                            // 92: solo se queda marcado si se guardó;
                            // si commit() falla, la casilla revierte y
                            // el aviso lo dice (antes revertía en
                            // silencio al reabrir).
                            if (alCambiarModo.apply(marcado)) {
                                modoNativo = marcado
                            }
                        },
                        colors = androidx.compose.material3
                            .CheckboxDefaults.colors(
                                checkedColor = Color(palette.accent),
                                uncheckedColor = Color(palette.accent)
                            )
                    )
                    TextoEnvio(
                        "Audio integrado en el sticker (Baileys)",
                        palette.text,
                        tamanoBase = 9f
                    )
                }
                if (!avisoContactos.isNullOrBlank()) {
                    TextoEnvio(
                        "CONTACTOS INCOMPLETOS: " + avisoContactos,
                        palette.amber,
                        tamanoBase = 9f,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                    )
                }
                Spacer(Modifier.height(2.dp))
                LabTextField(
                    value = buscar,
                    onValueChange = { buscar = it },
                    hint = "Buscar contactos o grupos…",
                    palette = palette
                )
                TextoEnvio(
                    resumenSeleccion(
                        orden.mapNotNull { seleccion[it] }
                            .associateBy { it.jid }
                    ),
                    palette.amber,
                    tamanoBase = 10f,
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                )
                // Filtrado memoizado: no se recalcula en cada recomposición.
                val visibles = remember(lista, buscar) {
                    SoundStickerSendFlow.filtrarDestinos(lista, buscar)
                }
                val contactosVisibles = remember(visibles) {
                    visibles.filter { !it.esGrupo }
                }
                val gruposVisibles = remember(visibles) {
                    visibles.filter { it.esGrupo }
                }
                // Lista perezosa: solo se componen las filas visibles, no
                // miles de contactos de golpe.
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .height(330.dp)
                ) {
                    if (visibles.isEmpty()) {
                        item {
                            TextoEnvio(
                                "No hay chats ni grupos que coincidan.",
                                palette.red,
                                tamanoBase = 9f,
                                modifier = Modifier.padding(
                                    top = 8.dp, bottom = 8.dp
                                )
                            )
                        }
                    }
                    for (grupos in listOf(false, true)) {
                        val seccion =
                            if (grupos) gruposVisibles else contactosVisibles
                        if (seccion.isEmpty()) continue
                        item(key = "seccion-$grupos") {
                            TextoEnvio(
                                (if (grupos) "GRUPOS" else "CONTACTOS") +
                                    " · " + seccion.size,
                                if (grupos) palette.amber else palette.accent,
                                tamanoBase = 9f,
                                modifier = Modifier.padding(
                                    top = 8.dp, bottom = 2.dp
                                )
                            )
                        }
                        items(seccion, key = { it.jid }) { destino ->
                            // Lectura con get(), no containsKey():
                            // en SnapshotStateMap, get(jid) se
                            // suscribe al estado de esa clave y la
                            // fila recompone al marcar/desmarcar o
                            // al vaciar con DESELECCIONAR TODOS;
                            // containsKey() no invalidaba la fila ya
                            // compuesta y su casilla quedaba marcada
                            // en semántica de accesibilidad aunque el
                            // contador dijera 0 (visto en CI, 6 s).
                            // derivedStateOf por fila: invalida esta
                            // fila cuando su marcado cambia, también
                            // al vaciar con DESELECCIONAR TODOS. Sin
                            // esto la fila ya compuesta a veces no
                            // recomponía y la casilla quedaba marcada
                            // en semántica de accesibilidad con el
                            // contador en 0 (intermitente en CI).
                            val marcado by remember(destino.jid) {
                                derivedStateOf {
                                    seleccion[destino.jid] != null
                                }
                            }
                            androidx.compose.foundation.layout.Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 1.dp),
                                verticalAlignment =
                                    androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                key(marcado) {
                                androidx.compose.material3.Checkbox(
                                    checked = marcado,
                                    onCheckedChange = { nuevo ->
                                        if (nuevo) {
                                            seleccion[destino.jid] = destino
                                            if (!orden.contains(destino.jid)) {
                                                orden.add(destino.jid)
                                            }
                                        } else {
                                            seleccion.remove(destino.jid)
                                            orden.remove(destino.jid)
                                        }
                                    },
                                    colors = androidx.compose.material3
                                        .CheckboxDefaults.colors(
                                            checkedColor = Color(
                                                if (grupos) palette.amber
                                                else palette.accent
                                            ),
                                            uncheckedColor = Color(
                                                if (grupos) palette.amber
                                                else palette.accent
                                            )
                                        )
                                )
                                }
                                TextoEnvio(
                                    destino.nombre + "\n" + destino.jid +
                                        if (destino.esPropio) {
                                            "\n(tu propio chat)"
                                        } else {
                                            ""
                                        },
                                    palette.text,
                                    tamanoBase = 9f
                                )
                            }
                        }
                    }
                }
                BotonEnvio(
                    "DESELECCIONAR TODOS",
                    estiloAccionPrincipal(
                        context, "DESELECCIONAR TODOS", false,
                        palette.text, palette.text, palette
                    ),
                    margenSuperiorDp = 6,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    onClick = {
                        // Vaciado clave a clave, no seleccion.clear():
                        // es la misma vía de mutación que desmarcar
                        // una fila a mano (remove), que sí refresca
                        // la casilla; clear() dejaba la semántica de
                        // la fila compuesta marcada aunque el
                        // contador ya dijera 0.
                        seleccion.keys.toList().forEach {
                            seleccion.remove(it)
                        }
                        orden.clear()
                    }
                )
                BotonEnvio(
                    "ENVIAR A SELECCIONADOS",
                    estiloAccionPrincipal(
                        context, "ENVIAR A SELECCIONADOS", true,
                        palette.green, palette.green, palette
                    ),
                    margenSuperiorDp = 8,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    onClick = {
                        if (seleccion.isEmpty()) {
                            alSinSeleccion.run()
                        } else {
                            confirmarEnvio = true
                        }
                    }
                )
                if (confirmarEnvio && seleccion.isNotEmpty()) {
                    // Total y tiempo ANTES de enviar: en separado cada par
                    // con audio son 2 mensajes; ritmo mínimo 3 s/mensaje.
                    val porDestino = totalStickers.coerceAtLeast(1) *
                        if (!modoNativo && conAudio) 2 else 1
                    val totalMensajes = porDestino * seleccion.size
                    val minutos = (totalMensajes * 3 + 59) / 60
                    TextoEnvio(
                        "CONFIRMAR ENVÍO: " + totalStickers.coerceAtLeast(1) +
                            " sticker(s) a " + seleccion.size +
                            " destinatario(s) = " + totalMensajes +
                            " mensaje(s)" +
                            (if (!modoNativo && conAudio) {
                                " (separado: sticker + nota de voz)"
                            } else {
                                ""
                            }) +
                            ". Ritmo mínimo de 3 s entre mensajes: unos " +
                            minutos + " min. Cupo diario propio: 200 " +
                            "mensajes; si no cabe hoy no se enviará a medias.",
                        palette.amber,
                        tamanoBase = 9f,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                    )
                    BotonEnvio(
                        "CONFIRMAR Y ENVIAR " +
                            totalStickers.coerceAtLeast(1) +
                            if (totalStickers.coerceAtLeast(1) == 1) {
                                " STICKER"
                            } else {
                                " STICKERS"
                            },
                        estiloAccionPrincipal(
                            context, "CONFIRMAR Y ENVIAR", true,
                            palette.green, palette.green, palette
                        ),
                        margenSuperiorDp = 4,
                        rellenoHorizontal = 14,
                        rellenoVertical = 10,
                        espaciadoLetras = true,
                        onClick = {
                            confirmarEnvio = false
                            cerrar()
                            alEnviar.enviar(
                                orden.mapNotNull { seleccion[it] },
                                modoNativo
                            )
                        }
                    )
                    BotonEnvio(
                        "VOLVER SIN ENVIAR",
                        estiloAccionPrincipal(
                            context, "VOLVER SIN ENVIAR", false,
                            palette.text, palette.text, palette
                        ),
                        margenSuperiorDp = 5,
                        rellenoHorizontal = 14,
                        rellenoVertical = 10,
                        espaciadoLetras = true,
                        onClick = { confirmarEnvio = false }
                    )
                }
                BotonEnvio(
                    "COMPARTIR CON EL SELECTOR DE WHATSAPP (SIN AUDIO)",
                    estiloAccionPrincipal(
                        context,
                        "COMPARTIR CON EL SELECTOR DE WHATSAPP (SIN AUDIO)",
                        false, palette.text, palette.text, palette
                    ),
                    margenSuperiorDp = 5,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    onClick = {
                        cerrar()
                        alCompartir.run()
                    }
                )
                BotonEnvio(
                    "CANCELAR",
                    estiloAccionPrincipal(
                        context, "CANCELAR", false,
                        palette.text, palette.text, palette
                    ),
                    margenSuperiorDp = 5,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    onClick = atras
                )
            }
        }
    }

    /** Resultado de guardar/aleatorio: campos nuevos o error visible. */
    class ResultadoNombres(
        @JvmField val campos: List<String>?,
        @JvmField val error: String,
        @JvmField val indiceError: Int
    )

    fun interface AlGuardarNombres {
        /** Null = guardado y envío lanzado; si no, error a mostrar. */
        fun guardar(
            todos: String,
            campos: List<String>
        ): ResultadoNombres?
    }

    fun interface AlAleatorio {
        fun aplicar(
            todos: String,
            campos: List<String>
        ): ResultadoNombres
    }

    @JvmStatic
    fun mostrarNombres(
        activity: Activity,
        total: Int,
        nombreComunInicial: String,
        nombresPrevios: List<String>,
        alGuardar: AlGuardarNombres,
        alAleatorio: AlAleatorio
    ): Dialog? = mostrarDialogoCompose(activity) { atras, cerrar ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        var todos by remember {
            mutableStateOf(nombreComunInicial)
        }
        val campos = remember {
            mutableStateListOf<String>().apply {
                for (i in 0 until total) {
                    add(nombresPrevios.getOrElse(i) { "" })
                }
            }
        }
        var error by remember {
            mutableStateOf("")
        }
        val focos = remember {
            List(total) {
                androidx.compose.ui.focus.FocusRequester()
            }
        }
        // Altura de la PANTALLA real, no del contenedor del propio
        // diálogo: LocalWindowInfo dentro de un Dialog devuelve el
        // tamaño de esa ventana (aún sin medir al componer), y la
        // columna del menú colapsaba a altura cero —la ventana se
        // «mostraba» pero no se veía nada—. Era la regresión de la
        // pasada de lint que cambió screenHeightDp por containerSize.
        val recursosAltura = LocalResources.current
        val altoPantalla = with(LocalDensity.current) {
            recursosAltura.displayMetrics.heightPixels.toDp()
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = altoPantalla * 0.88f)
                .verticalScroll(rememberScrollState())
        ) {
            PanelEnvio(
                palette,
                variantePrincipal = true,
                rellenoHorizontal = 20,
                rellenoVertical = 18
            ) {
                TituloEnvio("NOMBRE DEL STICKER", palette.accent)
                TextoEnvio(
                    "Escribe el nombre que verás en WhatsApp al abrir la información " +
                        "del sticker. No se añaden duraciones, nombres de archivo ni marcas: " +
                        "solo el nombre que escribas.\n\n" +
                        "Cada sticker conserva su propio nombre y se envía a todos los " +
                        "destinatarios seleccionados.",
                    palette.muted,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
                )
                Spacer(Modifier.height(2.dp))
                LabTextField(
                    value = todos,
                    onValueChange = { todos = it },
                    hint = "Nombre para todos (opcional)",
                    palette = palette
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    for (i in 0 until total) {
                        Spacer(Modifier.height(2.dp))
                        LabTextField(
                            value = campos[i],
                            onValueChange = { campos[i] = it },
                            hint = "Sticker " + (i + 1) + " · nombre",
                            palette = palette,
                            modifier = Modifier.focusRequester(focos[i])
                        )
                    }
                }
                if (error.isNotEmpty()) {
                    TextoEnvio(
                        error,
                        palette.red,
                        tamanoBase = 9f,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                }
                BotonEnvio(
                    "GUARDAR NOMBRE Y ENVIAR",
                    estiloAccionPrincipal(
                        context, "GUARDAR NOMBRE Y ENVIAR", true,
                        palette.green, palette.green, palette
                    ),
                    margenSuperiorDp = 8,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    onClick = {
                        val resultado = alGuardar.guardar(
                            todos, campos.toList()
                        )
                        if (resultado == null) {
                            cerrar()
                        } else {
                            error = resultado.error
                            if (resultado.indiceError in 0 until total) {
                                runCatchingSeguro {
                                    focos[resultado.indiceError]
                                        .requestFocus()
                                }
                            }
                        }
                    }
                )
                BotonEnvio(
                    "NOMBRE ALEATORIO",
                    estiloAccionPrincipal(
                        context, "NOMBRE ALEATORIO", false,
                        palette.accent, palette.accent, palette
                    ),
                    margenSuperiorDp = 6,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    onClick = {
                        val resultado = alAleatorio.aplicar(
                            todos, campos.toList()
                        )
                        if (resultado.campos != null) {
                            for (i in campos.indices) {
                                campos[i] = resultado.campos
                                    .getOrElse(i) { campos[i] }
                            }
                        }
                        error = resultado.error
                    }
                )
                BotonEnvio(
                    "CANCELAR",
                    estiloAccionPrincipal(
                        context, "CANCELAR", false,
                        palette.text, palette.text, palette
                    ),
                    margenSuperiorDp = 6,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    onClick = atras
                )
            }
        }
    }
}

/**
 * Ayuda, selector de modo y diálogo de actualización (fase 4, subfase
 * b): antes los pintaba MainActivity con vistas clásicas. Mismos
 * textos, cabecera con distintivo y «×», botones y ventana; la
 * descarga/verificación/instalación sigue en MainActivity y solo
 * empieza si el usuario acepta, con progreso 0–100 en el diálogo.
 */
object AyudaModoActualizacionCompose {

    @Composable
    fun Cabecera(
        distintivo: String?,
        tamanoDistintivo: Float,
        colorDistintivoRol: String,
        titulo: String,
        tamanoTitulo: Float,
        conCerrar: Boolean,
        atras: () -> Unit
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            // TituloEnvio ya lleva el icono animado con contorno de la
            // cabecera principal; el distintivo ya no se pinta para no
            // saturar el encabezado.
            Box(Modifier.weight(1f)) {
                TituloEnvio(titulo, palette.accent, tamanoBase = tamanoTitulo)
            }
            if (conCerrar) {
                val formaCerrar = RoundedCornerShape(
                    (10f * ThemeManager.cornerScale(context)).dp
                )
                Box(
                    Modifier
                        .height(32.dp)
                        .clip(formaCerrar)
                        .background(
                            Color(
                                StyleConfigStore.conOpacidadTarjeta(
                                    context, palette.card
                                )
                            )
                        )
                        .labBorder(
                            Color(palette.stroke), formaCerrar, 1.dp
                        )
                        .clickable { atras() }
                        .padding(horizontal = 10.dp),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    TextoEnvio("×", palette.muted, tamanoBase = 22f)
                }
            }
        }
    }

    fun contrastePublico(fondo: Int): Int = contrasteSobre(fondo)

    private fun contrasteSobre(fondo: Int): Int =
        if (Color(fondo).let {
                0.2126 * it.red + 0.7152 * it.green + 0.0722 * it.blue
            } > 0.5
        ) {
            0xFF07131B.toInt()
        } else {
            android.graphics.Color.WHITE
        }

    @JvmStatic
    fun mostrarAyuda(
        activity: Activity,
        titulo: String,
        mensaje: String
    ): Dialog? = mostrarDialogoCompose(activity) { atras, cerrar ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        PanelEnvio(
            palette,
            variantePrincipal = true,
            rellenoHorizontal = 20,
            rellenoVertical = 18
        ) {
            Cabecera("i", 16f, "contraste", titulo, 14f, true, atras)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .height(1.dp)
                    .background(
                        Color(palette.accent).copy(alpha = 0x44 / 255f)
                    )
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                TextoEnvio(
                    mensaje,
                    palette.text,
                    tamanoBase = 12f,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    seleccionable = true
                )
            }
            BotonEnvio(
                "ENTENDIDO",
                estiloAccionPrincipal(
                    context, "ENTENDIDO", true,
                    palette.accent, palette.accent, palette
                ),
                margenSuperiorDp = 14,
                rellenoHorizontal = 14,
                rellenoVertical = 10,
                espaciadoLetras = true,
                onClick = cerrar
            )
        }
    }

    @JvmStatic
    fun mostrarModo(
        activity: Activity,
        inicial: Boolean,
        modoActual: String?,
        alElegir: java.util.function.Consumer<String>,
        alDespues: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, cerrar ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        // Repintado tras acciones que no cierran (objetivos del
        // optimizador): bloques y colores dinámicos se releen.
        var version by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableIntStateOf(0)
        }
        val versionActual = version
        // Barra de carga del modo elegido (0-100, unos 5 s): el
        // cambio real se aplica una sola vez al tocar; mientras
        // carga, los botones quedan deshabilitados para no duplicar
        // el cambio. Salir con atrás no deshace el modo ya aplicado.
        var cargandoModo by remember { mutableStateOf<String?>(null) }
        var porcentajeCarga by remember { mutableIntStateOf(0) }
        androidx.compose.runtime.LaunchedEffect(cargandoModo) {
            if (cargandoModo == null) return@LaunchedEffect
            porcentajeCarga = 0
            val inicio = androidx.compose.runtime.withFrameMillis { it }
            while (porcentajeCarga < 100) {
                val ahora = androidx.compose.runtime.withFrameMillis { it }
                porcentajeCarga = CargaModo.porcentaje(ahora - inicio)
            }
            cerrar()
        }
        fun elegirModo(modo: String) {
            if (cargandoModo != null) return
            cargandoModo = modo
            alElegir.accept(modo)
        }
        // Altura de la PANTALLA real, no del contenedor del propio
        // diálogo: LocalWindowInfo dentro de un Dialog devuelve el
        // tamaño de esa ventana (aún sin medir al componer), y la
        // columna del menú colapsaba a altura cero —la ventana se
        // «mostraba» pero no se veía nada—. Era la regresión de la
        // pasada de lint que cambió screenHeightDp por containerSize.
        val recursosAltura = LocalResources.current
        val altoPantalla = with(LocalDensity.current) {
            recursosAltura.displayMetrics.heightPixels.toDp()
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = altoPantalla * 0.88f)
                .verticalScroll(rememberScrollState())
        ) {
            PanelEnvio(
                palette,
                variantePrincipal = true,
                rellenoHorizontal = 20,
                rellenoVertical = 18
            ) {
                Cabecera(
                    "◐", 16f, "contraste",
                    if (inicial) {
                        "BIENVENIDO · ELIGE TU MODO"
                    } else {
                        "MODO DE OPERACIÓN"
                    },
                    13f, !inicial, atras
                )
                TextoEnvio(
                    "OFFLINE COMPLETO\n" +
                        "Todo el trabajo local queda idéntico: elegir vídeo, recortar, " +
                        "fotogramas, WebP animado, audio Ogg/Opus a 32 kbps, validadores, " +
                        "packs, ZIP, guardar y compartir archivos. No se descarga ni se " +
                        "desactiva ningún motor. Vincular o enviar por WhatsApp y buscar " +
                        "actualizaciones quedan marcados como «REQUIERE CONEXIÓN A INTERNET».\n\n" +
                        "ONLINE COMPLETO\n" +
                        "Lo mismo, y además se habilitan las funciones de red: vincular " +
                        "WhatsApp, enviar stickers y comprobar versiones nuevas en GitHub.\n\n" +
                        "Puedes cambiar cuando quieras. Packs, perfiles, sesión de WhatsApp " +
                        "y ajustes se conservan; no se instala un segundo motor.",
                    palette.text,
                    tamanoBase = AppearanceStore.descripcionesSp(),
                    descripcion = true,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                )
                BotonEnvio(
                    "OFFLINE COMPLETO",
                    estiloAccionPrincipal(
                        context, "OFFLINE COMPLETO",
                        modoActual == ModoOperacion.OFFLINE,
                        palette.green, palette.green, palette
                    ),
                    margenSuperiorDp = 10,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    habilitado = cargandoModo == null,
                    onClick = { elegirModo(ModoOperacion.OFFLINE) }
                )
                BotonEnvio(
                    "ONLINE COMPLETO",
                    estiloAccionPrincipal(
                        context, "ONLINE COMPLETO",
                        modoActual == ModoOperacion.ONLINE,
                        palette.accent, palette.accent, palette
                    ),
                    margenSuperiorDp = 8,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    habilitado = cargandoModo == null,
                    onClick = { elegirModo(ModoOperacion.ONLINE) }
                )
                if (cargandoModo != null) {
                    TextoEnvio(
                        "CARGANDO MODO " +
                            ModoOperacion.etiqueta(cargandoModo),
                        if (cargandoModo == ModoOperacion.OFFLINE) {
                            palette.green
                        } else {
                            palette.accent
                        },
                        tamanoBase = 11f,
                        centrado = true,
                        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
                    )
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { porcentajeCarga / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = Color(
                            if (cargandoModo == ModoOperacion.OFFLINE) {
                                palette.green
                            } else {
                                palette.accent
                            }
                        ),
                        trackColor = Color(palette.stroke)
                    )
                    TextoEnvio(
                        porcentajeCarga.toString() + " %",
                        palette.text,
                        tamanoBase = 12f,
                        centrado = true,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                    )
                }
                if (inicial) {
                    BotonEnvio(
                        "ELEGIR DESPUÉS",
                        estiloAccionPrincipal(
                            context, "ELEGIR DESPUÉS", false,
                            palette.muted, palette.muted, palette
                        ),
                        margenSuperiorDp = 8,
                        rellenoHorizontal = 14,
                        rellenoVertical = 10,
                        espaciadoLetras = true,
                        habilitado = cargandoModo == null,
                        onClick = {
                            cerrar()
                            alDespues.run()
                        }
                    )
                }
            }
        }
    }

    /** Control del progreso que MainActivity alimenta al descargar. */
    interface ControlDescarga {
        fun progreso(porcentaje: Int)
        fun exito()
        fun error(mensaje: String)

        /** Fallo al abrir el instalador: se conserva ABRIR INSTALADOR. */
        fun errorInstalacion(mensaje: String)
    }

    fun interface AlDescargar {
        fun descargar(control: ControlDescarga)
    }

    fun interface AlAbrirInstalador {
        /** Null si se abrió; si no, mensaje de error a mostrar. */
        fun abrir(): String?
    }

    /**
     * ÚNICO composable de la ventana «actualización disponible» (Fase 1):
     * icono animado de cabecera, «ACTUALIZACIÓN v…», metadatos
     * PUBLICADA/TAMAÑO/APK, notas, estado, progreso 0–100 y botones
     * DESCARGAR E INSTALAR / AHORA NO con su «×». Lo usan la pantalla
     * principal, Información (Dashboard) y el vigilante global en el
     * resto de pantallas: no hay una segunda ventana con otro diseño.
     * Nada se descarga ni se instala sin aceptación; cerrar o AHORA NO
     * durante la descarga la cancela de verdad.
     */
    @Composable
    fun ContenidoDialogoActualizacion(
        version: String,
        meta: String,
        notas: String,
        textoDescargando: String,
        alDescargar: AlDescargar,
        alAbrirInstalador: AlAbrirInstalador,
        alCancelarDescarga: Runnable,
        alAhoraNo: Runnable,
        atras: () -> Unit,
        cerrar: () -> Unit,
        alCambiarDescargando: (Boolean) -> Unit = {}
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        var estado by remember {
            mutableStateOf(
                "Se comprobarán arquitectura, espacio, SHA-256, paquete y firma. " +
                    "La actualización conserva todos tus datos."
            )
        }
        var colorEstado by remember { mutableStateOf("muted") }
        var porcentaje by remember { mutableIntStateOf(-1) }
        var etiquetaDescargar by remember {
            mutableStateOf("DESCARGAR E INSTALAR")
        }
        var descargando by remember { mutableStateOf(false) }
        var listo by remember { mutableStateOf(false) }
        // Altura de la PANTALLA real, no del contenedor del propio
        // diálogo: LocalWindowInfo dentro de un Dialog devuelve el
        // tamaño de esa ventana (aún sin medir al componer), y la
        // columna del menú colapsaba a altura cero —la ventana se
        // «mostraba» pero no se veía nada—. Era la regresión de la
        // pasada de lint que cambió screenHeightDp por containerSize.
        val recursosAltura = LocalResources.current
        val altoPantalla = with(LocalDensity.current) {
            recursosAltura.displayMetrics.heightPixels.toDp()
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = altoPantalla * 0.88f)
                .verticalScroll(rememberScrollState())
        ) {
            PanelEnvio(
                palette,
                variantePrincipal = true,
                rellenoHorizontal = 20,
                rellenoVertical = 18
            ) {
                Cabecera(
                    null, 16f, "contraste",
                    "ACTUALIZACIÓN v" + version, 13f, true, atras
                )
                TextoEnvio(
                    meta,
                    palette.muted,
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    TextoEnvio(
                        notas,
                        palette.text,
                        tamanoBase = AppearanceStore.descripcionesSp(),
                        descripcion = true
                    )
                }
                TextoEnvio(
                    estado,
                    when (colorEstado) {
                        "accent" -> palette.accent
                        "green" -> palette.green
                        "red" -> palette.red
                        else -> palette.muted
                    },
                    tamanoBase = 9f,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                )
                if (porcentaje >= 0) {
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { porcentaje / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = Color(palette.accent),
                        trackColor = Color(palette.stroke)
                    )
                    TextoEnvio(
                        porcentaje.toString() + " %",
                        palette.accent,
                        tamanoBase = 12f,
                        centrado = true,
                        modifier = Modifier.padding(
                            top = 4.dp, bottom = 2.dp
                        )
                    )
                }
                BotonEnvio(
                    etiquetaDescargar,
                    estiloAccionPrincipal(
                        context, etiquetaDescargar, true,
                        palette.accent, palette.accent, palette
                    ),
                    margenSuperiorDp = 6,
                    habilitado = !descargando,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    onClick = {
                        if (listo) {
                            val fallo = alAbrirInstalador.abrir()
                            if (fallo != null) {
                                colorEstado = "red"
                                estado = fallo
                            }
                        } else {
                            descargando = true
                            alCambiarDescargando(true)
                            etiquetaDescargar = "DESCARGANDO…"
                            colorEstado = "accent"
                            estado = textoDescargando
                            porcentaje = 0
                            alDescargar.descargar(
                                object : ControlDescarga {
                                    override fun progreso(p: Int) {
                                        porcentaje = p
                                    }

                                    override fun exito() {
                                        alCambiarDescargando(false)
                                        porcentaje = 100
                                        colorEstado = "green"
                                        estado =
                                            "VERIFICADO · abriendo el instalador del sistema.\n" +
                                                "Acepta la actualización: tus datos se conservan."
                                        etiquetaDescargar =
                                            "ABRIR INSTALADOR"
                                        descargando = false
                                        listo = true
                                    }

                                    override fun error(
                                        mensaje: String
                                    ) {
                                        alCambiarDescargando(false)
                                        colorEstado = "red"
                                        estado = mensaje
                                        etiquetaDescargar =
                                            "REINTENTAR DESCARGA"
                                        descargando = false
                                    }

                                    override fun errorInstalacion(
                                        mensaje: String
                                    ) {
                                        colorEstado = "red"
                                        estado = mensaje
                                    }
                                }
                            )
                        }
                    }
                )
                BotonEnvio(
                    "AHORA NO",
                    estiloAccionPrincipal(
                        context, "AHORA NO", false,
                        palette.text, palette.text, palette
                    ),
                    margenSuperiorDp = 6,
                    habilitado = true,
                    rellenoHorizontal = 14,
                    rellenoVertical = 10,
                    espaciadoLetras = true,
                    onClick = {
                        if (descargando) alCancelarDescarga.run()
                        alAhoraNo.run()
                        cerrar()
                    }
                )
            }
        }
    }

    /** Metadatos visibles, idénticos en todas las pantallas. */
    fun metaDe(info: Actualizaciones.Info): String =
        "Publicada: " + Actualizaciones.fechaLegible(info.publicada) +
            "\nTamaño: " + Actualizaciones.formatoBytes(info.tamano) +
            "\nAPK: " + Actualizaciones.nombreVisible(info)

    @JvmStatic
    fun mostrarActualizacion(
        activity: Activity,
        version: String,
        meta: String,
        notas: String,
        textoDescargando: String,
        alDescargar: AlDescargar,
        alAbrirInstalador: AlAbrirInstalador,
        alCancelarDescarga: Runnable = Runnable { },
        alAhoraNo: Runnable = Runnable { },
        alCerrarDialogo: Runnable = Runnable { }
    ): Boolean {
        // Cerrar el diálogo (Atrás, fuera, AHORA NO) cancela la descarga
        // real (78); AHORA NO además se recuerda para esta versión (80).
        val descargandoRef = java.util.concurrent.atomic.AtomicBoolean(false)
        val dialog = mostrarDialogoCompose(
            activity,
            alCerrar = {
                if (descargandoRef.get()) alCancelarDescarga.run()
                alCerrarDialogo.run()
            }
        ) { atras, cerrar ->
            ContenidoDialogoActualizacion(
                version, meta, notas, textoDescargando,
                alDescargar, alAbrirInstalador,
                alCancelarDescarga, alAhoraNo, atras, cerrar
            ) { descargandoRef.set(it) }
        }
        return dialog != null && dialog.isShowing
    }

    /**
     * Muestra la ventana compartida para una actualización real, con la
     * descarga verificada y el progreso 0–100 en el propio diálogo.
     * Una sola ventana de actualización a la vez en toda la app: si ya
     * hay una visible no se duplica. AHORA NO se recuerda por versión.
     */
    @JvmStatic
    fun mostrarActualizacionInfo(
        activity: Activity,
        info: Actualizaciones.Info,
        alAhoraNoExtra: Runnable = Runnable { }
    ): Boolean {
        if (!VigilanteActualizacionGlobal.intentarMarcarDialogoVisible()) {
            return false
        }
        val apkDescargado = arrayOfNulls<java.io.File>(1)
        val mostrado = mostrarActualizacion(
            activity,
            info.version,
            metaDe(info),
            info.notas.ifEmpty { "El release no publicó notas." },
            "Descargando " + Actualizaciones.nombreVisible(info) + " (" +
                Actualizaciones.formatoBytes(info.tamano) + ")…",
            { control ->
                Thread({
                    try {
                        val apk = Actualizaciones.descargarBloqueante(
                            activity, info
                        ) { descargados, total ->
                            val porcentaje =
                                Actualizaciones.porcentajeDescarga(
                                    descargados, total
                                )
                            activity.runOnUiThread {
                                control.progreso(porcentaje)
                            }
                        }
                        apkDescargado[0] = apk
                        activity.runOnUiThread {
                            control.exito()
                            try {
                                Actualizaciones.instalarBloqueante(
                                    activity, apk
                                )
                            } catch (e: Exception) {
                                control.errorInstalacion(
                                    "NO SE INSTALÓ: " + e.message
                                )
                            }
                        }
                    } catch (e: Exception) {
                        activity.runOnUiThread {
                            control.error("NO SE INSTALÓ: " + e.message)
                        }
                    }
                }, "descargar-actualizacion").start()
            },
            {
                try {
                    val apk = apkDescargado[0]
                        ?: throw IllegalStateException(
                            "El APK descargado ya no está disponible."
                        )
                    Actualizaciones.instalarBloqueante(activity, apk)
                    null
                } catch (e: Exception) {
                    "NO SE INSTALÓ: " + e.message
                }
            },
            Runnable { Actualizaciones.cancelarDescarga() },
            Runnable {
                // «AHORA NO» solo cierra en esta apertura; no se
                // persiste, para que al reabrir la app el diálogo
                // vuelva a aparecer si hay actualización real.
                VigilanteActualizacionGlobal.marcarDescartada(info.version)
                alAhoraNoExtra.run()
            },
            Runnable { VigilanteActualizacionGlobal.dialogoCerrado() }
        )
        if (!mostrado) {
            VigilanteActualizacionGlobal.dialogoCerrado()
        }
        return mostrado
    }

}


/**
 * TEMA, PERSONALIZAR COLORES, estilo por opción y selector de color
 * (fase 4, subfase b): antes los pintaba MainActivity con vistas
 * clásicas y repintaba el panel a mano en cada cambio. En Compose el
 * repintado es en tiempo real por la señal de ThemeManager, sin
 * cerrar la ventana ni perder la navegación; aplicar un color/modo
 * sigue llamando a `applyThemeLive` de la pantalla principal.
 */
object TemaCompose {

    @Composable
    private fun BotonTema(
        etiqueta: String,
        color: Int,
        primario: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        val miuix = ThemeManager.getUiStyle(context) ==
            ThemeManager.STYLE_MIUIX
        val forma = RoundedCornerShape(
            (StyleConfigStore.controlRadius(
                context, if (miuix) 24f else 14f
            ) * ThemeManager.cornerScale(context)).dp
        )
        val relleno = if (primario) {
            Color(color).copy(alpha = 0x2E / 255f)
        } else {
            Color(palette.bg).copy(alpha = 0x59 / 255f)
        }
        val borde = if (primario) {
            Color(color)
        } else {
            Color(palette.stroke).copy(alpha = 0x8C / 255f)
        }
        Box(
            modifier
                .fillMaxWidth()
                .heightIn(
                    min = StyleConfigStore.controlHeightBaseDp(context, 46).dp
                )
                .clip(forma)
                .background(relleno)
                .labBorder(borde, forma, 1.5.dp)
                .clickable { onClick() }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            androidx.compose.material3.Text(
                UiText.mayusculas(etiqueta).toString(),
                color = Color(if (primario) color else palette.muted),
                fontSize = fspFuncion(),
                fontFamily = appFontFamily(),
                fontWeight = pesoGlobal(),
                letterSpacing = fsp(1.2f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2
            )
        }
    }

    @Composable
    private fun RejillaTema(
        tarjetas: List<@Composable () -> Unit>
    ) {
        for (i in tarjetas.indices step 2) {
            androidx.compose.foundation.layout.Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Box(Modifier.weight(1f)) { tarjetas[i]() }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (i + 1 < tarjetas.size) tarjetas[i + 1]()
                }
            }
        }
    }

    @Composable
    private fun TarjetaModo(
        nombre: String,
        descripcion: String,
        seleccionada: Boolean,
        onClick: () -> Unit
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        val forma = RoundedCornerShape(
            (14f * ThemeManager.cornerScale(context)).dp
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(forma)
                .background(
                    if (seleccionada) {
                        Color(palette.accent).copy(alpha = 0x2E / 255f)
                    } else {
                        Color(palette.card)
                    }
                )
                .labBorder(
                    Color(
                        if (seleccionada) palette.accent
                        else palette.stroke
                    ),
                    forma, 1.dp
                )
                .clickable { onClick() }
                .padding(10.dp),
            horizontalAlignment =
                androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            TextoEnvio(
                nombre,
                if (seleccionada) palette.accent else palette.muted,
                tamanoBase = 11f,
                centrado = true
            )
            TextoEnvio(
                descripcion,
                palette.muted,
                tamanoBase = 9f,
                centrado = true
            )
        }
    }

    @Composable
    private fun TarjetaColor(
        nombre: String,
        estado: String?,
        colorMuestra: Int,
        altoMuestra: Int,
        anchoMuestra: Int,
        rellenoVertical: Int,
        onClick: () -> Unit
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        val forma = RoundedCornerShape(
            (12f * ThemeManager.cornerScale(context)).dp
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(forma)
                .background(
                    Color(
                        StyleConfigStore.conOpacidadTarjeta(
                            context, palette.card
                        )
                    )
                )
                .labBorder(Color(palette.stroke), forma, 1.dp)
                .clickable { onClick() }
                .padding(
                    horizontal = 10.dp,
                    vertical = rellenoVertical.dp
                ),
            horizontalAlignment =
                androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            TextoEnvio(
                nombre.uppercase(java.util.Locale.US),
                palette.muted,
                tamanoBase = 10f,
                centrado = true
            )
            if (estado != null) {
                TextoEnvio(
                    estado,
                    palette.accent,
                    tamanoBase = 8f,
                    centrado = true
                )
            }
            val formaMuestra = RoundedCornerShape(
                (8f * ThemeManager.cornerScale(context)).dp
            )
            Box(
                Modifier
                    .padding(top = if (estado != null) 5.dp else 6.dp)
                    .width(anchoMuestra.dp)
                    .height(altoMuestra.dp)
                    .clip(formaMuestra)
                    .background(Color(colorMuestra))
                    .labBorder(
                        Color(colorMuestra).copy(alpha = 0xAA / 255f),
                        formaMuestra, 1.5.dp
                    )
            )
        }
    }

    @Composable
    private fun ChipsModo(
        seleccionado: Int,
        onElegir: (Int) -> Unit
    ) {
        val palette = rememberLabPalette()
        val context = LocalContext.current
        val nombres = listOf("SÓLIDO", "DEGRAD.", "CONTORNO", "SIN FONDO")
        androidx.compose.foundation.layout.Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
        ) {
            for (i in nombres.indices) {
                if (i > 0) Spacer(Modifier.width(4.dp))
                val forma = RoundedCornerShape(
                    (10f * ThemeManager.cornerScale(context)).dp
                )
                val elegido = i == seleccionado
                Box(
                    Modifier
                        .weight(1f)
                        .clip(forma)
                        .background(
                            if (elegido) {
                                Color(palette.accent)
                                    .copy(alpha = 0x2E / 255f)
                            } else {
                                Color(
                                    StyleConfigStore.conOpacidadTarjeta(
                                        context, palette.card
                                    )
                                )
                            }
                        )
                        .labBorder(
                            Color(
                                if (elegido) palette.accent
                                else palette.stroke
                            ),
                            forma, 1.dp
                        )
                        .clickable { onElegir(i) }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    contentAlignment =
                        androidx.compose.ui.Alignment.Center
                ) {
                    TextoEnvio(
                        nombres[i],
                        if (elegido) {
                            AyudaModoActualizacionCompose
                                .contrastePublico(palette.accent)
                        } else {
                            palette.accent
                        },
                        tamanoBase = 9f,
                        centrado = true
                    )
                }
            }
        }
    }

    private fun nombreModoOpcion(modo: Int): String = when (modo) {
        ThemeManager.OPTION_SOLID -> "SÓLIDO"
        ThemeManager.OPTION_GRADIENT -> "DEGRADADO"
        ThemeManager.OPTION_TRANSPARENT -> "SIN FONDO"
        else -> "CONTORNO"
    }

    @JvmStatic
    fun mostrarTema(
        activity: Activity,
        alAplicarTema: Runnable,
        alAbrirTemas: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, _ ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        PanelEnvio(
            palette,
            variantePrincipal = true,
            rellenoHorizontal = 20,
            rellenoVertical = 18
        ) {
            AyudaModoActualizacionCompose.Cabecera(
                "◐", 18f, "text", "TEMA", 16f, true, atras
            )
            val modo = ThemeManager.getMode(context)
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .height(470.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                val modos = listOf(
                    Triple(
                        "PERSONALIZADO", "Elige el color de cada parte",
                        ThemeManager.MODE_CUSTOM
                    ),
                    Triple(
                        "MATERIAL AMOLED", "Negro puro y alto contraste",
                        ThemeManager.MODE_AMOLED
                    ),
                    Triple(
                        "MATERIAL YOU",
                        "Colores dinámicos del sistema (Android 12+)",
                        ThemeManager.MODE_YOU
                    ),
                    Triple(
                        "MATERIAL CLARO",
                        "Interfaz clara para todo el sistema",
                        ThemeManager.MODE_LIGHT
                    ),
                    Triple(
                        "MATERIAL OSCURO", "Interfaz oscura equilibrada",
                        ThemeManager.MODE_DARK
                    )
                )
                RejillaTema(modos.map { (nombre, descripcion, valor) ->
                    {
                        TarjetaModo(
                            nombre, descripcion, modo == valor
                        ) {
                            ThemeManager.setMode(context, valor)
                            alAplicarTema.run()
                        }
                    }
                })
                Spacer(Modifier.height(8.dp))
                BotonTema(
                    "TEMAS, FONDOS Y ESTILO", palette.accent, true
                ) {
                    // No cerrar TEMA: al volver de Temas se sigue en
                    // esta ventana y Atrás retrocede paso a paso.
                    alAbrirTemas.run()
                }
                Spacer(Modifier.height(8.dp))
                BotonTema(
                    "PERSONALIZAR COLORES", palette.accent, false
                ) {
                    mostrarPersonalizar(activity, alAplicarTema)
                }
                if (modo == ThemeManager.MODE_CUSTOM) {
                    TextoEnvio(
                        "COLORES PERSONALIZADOS",
                        palette.accent,
                        tamanoBase = 9f,
                        centrado = true,
                        modifier = Modifier.padding(
                            top = 14.dp, bottom = 6.dp
                        )
                    )
                    val custom = ThemeManager.custom(context)
                    val colores = listOf(
                        Triple("Fondo", ThemeManager.KEY_BG, custom.bg),
                        Triple(
                            "Tarjetas", ThemeManager.KEY_CARD, custom.card
                        ),
                        Triple(
                            "Borde", ThemeManager.KEY_STROKE, custom.stroke
                        ),
                        Triple("Texto", ThemeManager.KEY_TEXT, custom.text),
                        Triple(
                            "Texto secundario", ThemeManager.KEY_MUTED,
                            custom.muted
                        ),
                        Triple(
                            "Acento", ThemeManager.KEY_ACCENT, custom.accent
                        ),
                        Triple(
                            "Botón verde", ThemeManager.KEY_GREEN,
                            custom.green
                        ),
                        Triple(
                            "Botón ámbar", ThemeManager.KEY_AMBER,
                            custom.amber
                        ),
                        Triple(
                            "Botón rojo", ThemeManager.KEY_RED, custom.red
                        ),
                        Triple(
                            "Sección 01", ThemeManager.KEY_SEC1,
                            custom.section[0]
                        ),
                        Triple(
                            "Sección 02", ThemeManager.KEY_SEC2,
                            custom.section[1]
                        ),
                        Triple(
                            "Sección 03", ThemeManager.KEY_SEC3,
                            custom.section[2]
                        ),
                        Triple(
                            "Sección 04", ThemeManager.KEY_SEC4,
                            custom.section[3]
                        )
                    )
                    RejillaTema(colores.map { (nombre, clave, color) ->
                        {
                            TarjetaColor(
                                nombre, null, color, 22, 30, 10
                            ) {
                                mostrarSelectorColor(
                                    activity, nombre, color
                                ) { elegido ->
                                    ThemeManager.setCustom(
                                        context, clave, elegido
                                    )
                                    ThemeManager.setMode(
                                        context, ThemeManager.MODE_CUSTOM
                                    )
                                    alAplicarTema.run()
                                }
                            }
                        }
                    })
                    androidx.compose.foundation.layout.Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                    ) {
                        Box(Modifier.weight(1f)) {
                            BotonEnvio(
                                "RESTABLECER",
                                estiloAccionPrincipal(
                                    context, "RESTABLECER", false,
                                    palette.muted, palette.muted, palette
                                ),
                                margenSuperiorDp = 0,
                                rellenoHorizontal = 14,
                                rellenoVertical = 10,
                                espaciadoLetras = true,
                                onClick = {
                                    ThemeManager.resetCustom(context)
                                    alAplicarTema.run()
                                }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            BotonTema("CERRAR", palette.accent, true) { atras() }
        }
    }

    @JvmStatic
    fun mostrarPersonalizar(
        activity: Activity,
        alAplicarTema: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, _ ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        PanelEnvio(
            palette,
            variantePrincipal = true,
            rellenoHorizontal = 20,
            rellenoVertical = 18
        ) {
            AyudaModoActualizacionCompose.Cabecera(
                null, 16f, "contraste",
                "PERSONALIZAR COLORES", 13f, true, atras
            )
            val modoGlobal = ThemeManager.optionStyle(context, "global").mode
            TextoEnvio(
                "ESTILO GLOBAL · " + nombreModoOpcion(modoGlobal),
                palette.muted,
                tamanoBase = 9f,
                modifier = Modifier.padding(top = 8.dp)
            )
            ChipsModo(modoGlobal) { valor ->
                ThemeManager.setGlobalOptionMode(context, valor)
                alAplicarTema.run()
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                RejillaTema(ThemeManager.OPTIONS.map { opcion ->
                    val clave = opcion[0]
                    val etiqueta = opcion[1]
                    val estilo = ThemeManager.optionStyle(context, clave)
                    ({
                        TarjetaColor(
                            etiqueta,
                            nombreModoOpcion(estilo.mode),
                            if (estilo.custom) {
                                estilo.color1
                            } else {
                                palette.accent
                            },
                            18, 28, 9
                        ) {
                            mostrarEstiloOpcion(
                                activity, clave, etiqueta, alAplicarTema
                            )
                        }
                    })
                })
            }
            androidx.compose.foundation.layout.Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
            ) {
                Box(Modifier.weight(1f)) {
                    BotonTema(
                        "RESTABLECER TODO", palette.muted, false
                    ) {
                        ThemeManager.clearOptionOverrides(context)
                        alAplicarTema.run()
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    BotonEnvio(
                        "CERRAR",
                        estiloAccionPrincipal(
                            context, "CERRAR", true,
                            palette.accent, palette.accent, palette
                        ),
                        margenSuperiorDp = 0,
                        rellenoHorizontal = 14,
                        rellenoVertical = 10,
                        espaciadoLetras = true,
                        onClick = atras
                    )
                }
            }
        }
    }

    @JvmStatic
    fun mostrarEstiloOpcion(
        activity: Activity,
        clave: String,
        etiqueta: String,
        alAplicarTema: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, _ ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        val estilo = remember(clave) {
            ThemeManager.optionStyle(context, clave)
        }
        var modo by remember(clave) { mutableIntStateOf(estilo.mode) }
        var c1 by remember(clave) {
            mutableIntStateOf(
                if (estilo.custom) estilo.color1 else palette.accent
            )
        }
        var c2 by remember(clave) {
            mutableIntStateOf(
                if (estilo.custom) estilo.color2 else palette.green
            )
        }
        var borde by remember(clave) {
            mutableIntStateOf(
                if (estilo.custom) estilo.stroke else palette.accent
            )
        }
        var contorno by remember(clave) { mutableStateOf(estilo.outline) }
        PanelEnvio(
            palette,
            variantePrincipal = true,
            rellenoHorizontal = 20,
            rellenoVertical = 18
        ) {
            TituloEnvio(
                etiqueta.uppercase(java.util.Locale.US),
                palette.accent
            )
            ChipsModo(modo) { modo = it }
            androidx.compose.foundation.layout.Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment =
                    androidx.compose.ui.Alignment.CenterVertically
            ) {
                TextoEnvio(
                    "Contorno en sólido/degradado",
                    palette.muted,
                    tamanoBase = 11f,
                    modifier = Modifier.weight(1f)
                )
                ThinSwitch(
                    checked = contorno,
                    palette = palette,
                    onChange = { contorno = it }
                )
            }
            val colores = listOf(
                Triple("Color principal", c1) { v: Int -> c1 = v },
                Triple("Color secundario", c2) { v: Int -> c2 = v },
                Triple("Borde", borde) { v: Int -> borde = v }
            )
            RejillaTema(colores.map { (nombre, color, aplicar) ->
                {
                    TarjetaColor(nombre, null, color, 22, 30, 10) {
                        mostrarSelectorColor(
                            activity, nombre, color, aplicar
                        )
                    }
                }
            })
            androidx.compose.foundation.layout.Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                Box(Modifier.weight(1f)) {
                    BotonEnvio(
                        "CANCELAR",
                        estiloAccionPrincipal(
                            context, "CANCELAR", false,
                            palette.muted, palette.muted, palette
                        ),
                        margenSuperiorDp = 0,
                        rellenoHorizontal = 14,
                        rellenoVertical = 10,
                        espaciadoLetras = true,
                        onClick = atras
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    BotonEnvio(
                        "APLICAR",
                        estiloAccionPrincipal(
                            context, "APLICAR", true,
                            palette.accent, palette.accent, palette
                        ),
                        margenSuperiorDp = 0,
                        rellenoHorizontal = 14,
                        rellenoVertical = 10,
                        espaciadoLetras = true,
                        onClick = {
                            ThemeManager.setOptionMode(context, clave, modo)
                            ThemeManager.setOptionColor(
                                context, clave, ThemeManager.COLOR_1, c1
                            )
                            ThemeManager.setOptionColor(
                                context, clave, ThemeManager.COLOR_2, c2
                            )
                            ThemeManager.setOptionColor(
                                context, clave,
                                ThemeManager.COLOR_BORDER, borde
                            )
                            ThemeManager.setOptionOutline(
                                context, clave, contorno
                            )
                            alAplicarTema.run()
                            // Aplicar retrocede a PERSONALIZAR COLORES,
                            // que se repinta al volver.
                            atras()
                        }
                    )
                }
            }
        }
    }

    @JvmStatic
    fun mostrarSelectorColor(
        activity: Activity,
        nombre: String,
        inicial: Int,
        alAplicar: java.util.function.IntConsumer
    ): Dialog? = mostrarDialogoCompose(activity) { atras, cerrar ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        var rojo by remember(inicial) {
            mutableIntStateOf(android.graphics.Color.red(inicial))
        }
        var verde by remember(inicial) {
            mutableIntStateOf(android.graphics.Color.green(inicial))
        }
        var azul by remember(inicial) {
            mutableIntStateOf(android.graphics.Color.blue(inicial))
        }
        val color = android.graphics.Color.rgb(rojo, verde, azul)
        PanelEnvio(
            palette,
            variantePrincipal = true,
            rellenoHorizontal = 20,
            rellenoVertical = 18
        ) {
            TituloEnvio(
                "COLOR · " + nombre.uppercase(java.util.Locale.US),
                palette.accent
            )
            val formaPreview = RoundedCornerShape(
                (14f * ThemeManager.cornerScale(context)).dp
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .height(54.dp)
                    .clip(formaPreview)
                    .background(Color(color))
                    .labBorder(
                        Color(color).copy(alpha = 0xAA / 255f),
                        formaPreview, 1.5.dp
                    )
            )
            TextoEnvio(
                String.format(
                    java.util.Locale.US, "#%02X%02X%02X",
                    rojo, verde, azul
                ),
                palette.muted,
                tamanoBase = 11f,
                centrado = true,
                modifier = Modifier.padding(top = 6.dp)
            )
            val canales = listOf(
                Triple("R", rojo) { v: Int -> rojo = v },
                Triple("G", verde) { v: Int -> verde = v },
                Triple("B", azul) { v: Int -> azul = v }
            )
            for ((etiqueta, valor, aplicar) in canales) {
                androidx.compose.foundation.layout.Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment =
                        androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Box(Modifier.width(22.dp)) {
                        TextoEnvio(
                            etiqueta, palette.muted, tamanoBase = 11f
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        ThinSlider(
                            value = valor.toFloat(),
                            range = 0f..255f,
                            palette = palette,
                            onChange = { aplicar(it.toInt()) }
                        )
                    }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                for (fila in ThemeManager.SWATCHES.toList().chunked(6)) {
                    androidx.compose.foundation.layout.Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        for (muestra in fila) {
                            val forma = RoundedCornerShape(
                                (8f * ThemeManager.cornerScale(context)).dp
                            )
                            Box(
                                Modifier
                                    .weight(1f)
                                    .padding(end = 4.dp)
                                    .height(30.dp)
                                    .clip(forma)
                                    .background(Color(muestra))
                                    .labBorder(
                                        Color(muestra).copy(
                                            alpha = 0xAA / 255f
                                        ),
                                        forma, 1.5.dp
                                    )
                                    .clickable {
                                        rojo = android.graphics.Color
                                            .red(muestra)
                                        verde = android.graphics.Color
                                            .green(muestra)
                                        azul = android.graphics.Color
                                            .blue(muestra)
                                    }
                            )
                        }
                    }
                }
            }
            androidx.compose.foundation.layout.Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                Box(Modifier.weight(1f)) {
                    BotonEnvio(
                        "CANCELAR",
                        estiloAccionPrincipal(
                            context, "CANCELAR", false,
                            palette.muted, palette.muted, palette
                        ),
                        margenSuperiorDp = 0,
                        rellenoHorizontal = 14,
                        rellenoVertical = 10,
                        espaciadoLetras = true,
                        onClick = atras
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    BotonTema("APLICAR", palette.accent, true) {
                        alAplicar.accept(color)
                        cerrar()
                    }
                }
            }
        }
    }
}
