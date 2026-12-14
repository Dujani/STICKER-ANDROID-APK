package com.dujani.soundsticker

import android.app.Activity
import android.app.Dialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
        val altoPantalla = LocalConfiguration.current.screenHeightDp
        // Scroll propio con tope del 88 %: en diálogos largos el gesto
        // desplaza el contenido, nunca la interfaz principal de fondo;
        // los cortos se ven exactamente como antes (altura del panel).
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = (altoPantalla * 0.88f).dp)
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
                                .then(
                                    labBorder(
                                        Color(palette.stroke), forma, 1.dp
                                    )
                                )
                                .padding(10.dp)
                        ) {
                            TextoEnvio(
                                bloque.texto,
                                colorDeRol(palette, bloque.colorRol),
                                tamanoBase = bloque.tamanoBase,
                                seleccionable = bloque.seleccionable
                            )
                        }
                    } else {
                        TextoEnvio(
                            bloque.texto,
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
                    val color = colorDeRol(palette, opcion.colorRol)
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
        cancelable: Boolean = true
    ): Dialog? = mostrarDialogoCompose(
        activity,
        cancelable = cancelable,
        canceledOnTouchOutside = true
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
        return mostrar(
            activity, titulo, colorTituloRol, tamanoTitulo,
            listOf(bloque), emptyList()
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
        alCambiarModo: java.util.function.Consumer<Boolean>,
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
        val seleccion = remember {
            mutableStateMapOf<
                String, SoundStickerSendFlow.Destino>()
        }
        // Orden de selección = orden de marcado, como el LinkedHashMap.
        val orden = remember {
            mutableStateListOf<String>()
        }
        val altoPantalla = LocalConfiguration.current.screenHeightDp
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = (altoPantalla * 0.88f).dp)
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
                            modoNativo = marcado
                            alCambiarModo.accept(marcado)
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
                val visibles = SoundStickerSendFlow.filtrarDestinos(
                    lista, buscar
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .height(330.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (visibles.isEmpty()) {
                        TextoEnvio(
                            "No hay chats ni grupos que coincidan.",
                            palette.red,
                            tamanoBase = 9f,
                            modifier = Modifier.padding(
                                top = 8.dp, bottom = 8.dp
                            )
                        )
                    } else {
                        for (grupos in listOf(false, true)) {
                            val seccion = visibles.filter {
                                it.esGrupo == grupos
                            }
                            if (seccion.isEmpty()) continue
                            TextoEnvio(
                                (if (grupos) "GRUPOS" else "CONTACTOS") +
                                    " · " + seccion.size,
                                if (grupos) palette.amber else palette.accent,
                                tamanoBase = 9f,
                                modifier = Modifier.padding(
                                    top = 8.dp, bottom = 2.dp
                                )
                            )
                            for (destino in seccion) {
                                val marcado =
                                    seleccion.containsKey(destino.jid)
                                androidx.compose.foundation.layout.Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 1.dp),
                                    verticalAlignment =
                                        androidx.compose.ui.Alignment
                                            .CenterVertically
                                ) {
                                    androidx.compose.material3.Checkbox(
                                        checked = marcado,
                                        onCheckedChange = { nuevo ->
                                            if (nuevo) {
                                                seleccion[destino.jid] =
                                                    destino
                                                if (!orden.contains(
                                                        destino.jid
                                                    )
                                                ) orden.add(destino.jid)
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
                        seleccion.clear()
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
                            cerrar()
                            alEnviar.enviar(
                                orden.mapNotNull { seleccion[it] },
                                modoNativo
                            )
                        }
                    }
                )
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
        val altoPantalla = LocalConfiguration.current.screenHeightDp
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = (altoPantalla * 0.88f).dp)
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
                                runCatching {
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
            if (distintivo != null) {
                val forma = RoundedCornerShape(
                    (20f * ThemeManager.cornerScale(context)).dp
                )
                Box(
                    Modifier
                        .height(34.dp)
                        .clip(forma)
                        .background(Color(palette.accent))
                        .then(
                            labBorder(
                                Color(palette.accent), forma, 1.5.dp
                            )
                        ),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    TextoEnvio(
                        distintivo,
                        if (colorDistintivoRol == "text") {
                            palette.text
                        } else {
                            contrasteSobre(palette.accent)
                        },
                        tamanoBase = tamanoDistintivo,
                        modifier = Modifier.padding(horizontal = 11.dp)
                    )
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .padding(start = if (distintivo != null) 10.dp else 0.dp)
            ) {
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
                        .then(
                            labBorder(
                                Color(palette.stroke), formaCerrar, 1.dp
                            )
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
        modoActual: String,
        alElegir: java.util.function.Consumer<String>,
        alDespues: Runnable
    ): Dialog? = mostrarDialogoCompose(activity) { atras, cerrar ->
        val palette = rememberLabPalette()
        val context = LocalContext.current
        val altoPantalla = LocalConfiguration.current.screenHeightDp
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = (altoPantalla * 0.88f).dp)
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
                    onClick = {
                        cerrar()
                        alElegir.accept(ModoOperacion.OFFLINE)
                    }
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
                    onClick = {
                        cerrar()
                        alElegir.accept(ModoOperacion.ONLINE)
                    }
                )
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

    @JvmStatic
    fun mostrarActualizacion(
        activity: Activity,
        version: String,
        meta: String,
        notas: String,
        textoDescargando: String,
        alDescargar: AlDescargar,
        alAbrirInstalador: AlAbrirInstalador
    ): Boolean {
        val dialog = mostrarDialogoCompose(activity) { atras, cerrar ->
            val palette = rememberLabPalette()
            val context = LocalContext.current
            var estado by remember {
                mutableStateOf(
                    "Se comprobarán arquitectura, espacio, SHA-256, paquete y firma. " +
                        "La actualización conserva todos tus datos."
                )
            }
            var colorEstado by remember { mutableStateOf("muted") }
            var porcentaje by remember { mutableStateOf(-1) }
            var etiquetaDescargar by remember {
                mutableStateOf("DESCARGAR E INSTALAR")
            }
            var descargando by remember { mutableStateOf(false) }
            var listo by remember { mutableStateOf(false) }
            val altoPantalla = LocalConfiguration.current.screenHeightDp
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = (altoPantalla * 0.88f).dp)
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
                        habilitado = !descargando,
                        rellenoHorizontal = 14,
                        rellenoVertical = 10,
                        espaciadoLetras = true,
                        onClick = cerrar
                    )
                }
            }
        }
        return dialog != null && dialog.isShowing
    }
}

