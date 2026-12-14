package com.dujani.soundsticker

import android.app.Activity
import android.app.Dialog
import androidx.compose.foundation.background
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
import androidx.compose.ui.Modifier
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
