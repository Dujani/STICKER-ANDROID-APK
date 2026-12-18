/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Los 6 diseños futuristas aprobados por Dujani desde las imágenes de
 * ejemplo. SOLO apariencia: paleta, fondo animado, esquinas, contornos,
 * superficies y relieve (bisel luminoso, resplandor de borde, degradado
 * de superficie y textura carbono). Ninguna función ni acción cambia.
 *
 * Cada diseño es una [ThemeCombination] fija que se aplica con el mismo
 * mecanismo de siempre ([InfiniteThemeLab.apply]), más un perfil de
 * relieve que dibujan los componentes compartidos vía `labBorder` y
 * [labSuperficieFuturista]. El cristal es simulado (degradado + borde
 * luminoso), sin desenfoque real detrás de cada tarjeta.
 */
data class DisenoFuturista(
    val id: Int,
    val nombre: String,
    val descripcion: String,
    /** Estilo de interfaz que acompaña al diseño (solo visual). */
    val estiloInterfaz: Int,
    val combinacion: ThemeCombination,
    /** Resplandor exterior del contorno, 0..1. */
    val resplandor: Float,
    /** Brillo del bisel superior interior, 0..1. */
    val bisel: Float,
    /** Fuerza del degradado de superficie, 0..1. */
    val degradadoSuperficie: Float,
    /** Textura de fibra de carbono dibujada por código. */
    val carbono: Boolean = false
)

object DisenosFuturistas {

    private const val PREF = "diseno_futurista_activo"

    private val _activo = MutableStateFlow(0)
    val activo: StateFlow<Int> = _activo.asStateFlow()

    @Volatile
    private var cargado = false

    /** Evita que aplicar el propio diseño se borre a sí mismo. */
    @Volatile
    var aplicandoPropio = false
        private set

    private fun combinacion(
        semilla: Long,
        nombre: String,
        bg: Int, card: Int, stroke: Int, text: Int, muted: Int,
        accent: Int, green: Int, amber: Int, red: Int,
        sec1: Int, sec2: Int, sec3: Int, sec4: Int,
        fondo: String, fondoLegado: Int,
        esquinas: Int, opacidad: Int, modoOpciones: Int,
        contorno: Int, grosor: Int,
        progreso: Int, controles: Int, menus: Int, dialogos: Int,
        superficies: Int
    ) = ThemeCombination(
        seed = semilla, name = nombre, createdAt = 0L,
        bg = bg, card = card, stroke = stroke, text = text, muted = muted,
        accent = accent, green = green, amber = amber, red = red,
        sec1 = sec1, sec2 = sec2, sec3 = sec3, sec4 = sec4,
        bgStyle = fondoLegado, cornerPercent = esquinas,
        cardOpacity = opacidad, blur = 0, optionMode = modoOpciones,
        outlineIntensity = contorno, outlineThickness = grosor,
        navBar = StyleVisuals.NAV_ACCENT, toolbar = StyleVisuals.TOOLBAR_STANDARD,
        progress = progreso, controls = controles, menus = menus,
        dialogs = dialogos, surfaces = superficies, harmony = -1,
        bgEffect = fondo
    )

    val lista: List<DisenoFuturista> = listOf(
        // 1 · Cristal Átomo: esmeralda/cian, cristal simulado, nebulosa.
        DisenoFuturista(
            id = 1, nombre = "CRISTAL ÁTOMO",
            descripcion = "ESMERALDA / CIAN · CRISTAL · NEBULOSA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61001L, nombre = "CRISTAL ÁTOMO",
                bg = 0xFF02141A.toInt(), card = 0xFF06303A.toInt(),
                stroke = 0xFF2EE6C8.toInt(), text = 0xFFEFFFF8.toInt(),
                muted = 0xFF9FE8D8.toInt(), accent = 0xFF2EE6C8.toInt(),
                green = 0xFF19E68C.toInt(), amber = 0xFFF5C542.toInt(),
                red = 0xFFFF6B6B.toInt(),
                sec1 = 0xFF2EE6C8.toInt(), sec2 = 0xFF19E68C.toInt(),
                sec3 = 0xFF7C6CFF.toInt(), sec4 = 0xFFFFB84D.toInt(),
                fondo = "nebulosa", fondoLegado = ThemeManager.BG_NEBULA,
                esquinas = 65, opacidad = 175,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 90, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        // 2 · Neón Terminal: negro profundo, verde fosforescente, matrix.
        DisenoFuturista(
            id = 2, nombre = "NEÓN TERMINAL",
            descripcion = "NEGRO PROFUNDO · VERDE FOSFORESCENTE · MATRIX",
            estiloInterfaz = ThemeManager.STYLE_M3,
            combinacion = combinacion(
                semilla = -61002L, nombre = "NEÓN TERMINAL",
                bg = 0xFF000000.toInt(), card = 0xFF021207.toInt(),
                stroke = 0xFF1F7A33.toInt(), text = 0xFFD8FFD8.toInt(),
                muted = 0xFF7FD98F.toInt(), accent = 0xFF39FF6A.toInt(),
                green = 0xFF39FF6A.toInt(), amber = 0xFFFFE14D.toInt(),
                red = 0xFFFF5252.toInt(),
                sec1 = 0xFF39FF6A.toInt(), sec2 = 0xFF00E676.toInt(),
                sec3 = 0xFF76FF03.toInt(), sec4 = 0xFF69F0AE.toInt(),
                fondo = "matrix", fondoLegado = ThemeManager.BG_MATRIX,
                esquinas = 18, opacidad = 235,
                modoOpciones = ThemeManager.OPTION_OUTLINE,
                contorno = 100, grosor = 2,
                progreso = StyleVisuals.PROGRESS_SEGMENTS,
                controles = StyleVisuals.CONTROL_SQUARE,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_FLAT
            ),
            resplandor = 0.9f, bisel = 0.75f, degradadoSuperficie = 0.9f
        ),
        // 3 · Holograma Violeta: azul/violeta translúcido, galaxia.
        DisenoFuturista(
            id = 3, nombre = "HOLOGRAMA VIOLETA",
            descripcion = "AZUL / VIOLETA · TRANSLÚCIDO · GALAXIA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61003L, nombre = "HOLOGRAMA VIOLETA",
                bg = 0xFF0B0620.toInt(), card = 0xFF1B1140.toInt(),
                stroke = 0xFF7C5CFF.toInt(), text = 0xFFF2ECFF.toInt(),
                muted = 0xFFC4B5FD.toInt(), accent = 0xFF8B5CF6.toInt(),
                green = 0xFF34D399.toInt(), amber = 0xFFFBBF24.toInt(),
                red = 0xFFFB7185.toInt(),
                sec1 = 0xFF8B5CF6.toInt(), sec2 = 0xFF38BDF8.toInt(),
                sec3 = 0xFFF472B6.toInt(), sec4 = 0xFF22D3EE.toInt(),
                fondo = "galaxia", fondoLegado = ThemeManager.BG_GALAXY,
                esquinas = 70, opacidad = 180,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 85, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 1f, bisel = 0.95f, degradadoSuperficie = 1f
        ),
        // 4 · Carbono Dorado: fibra de carbono, dorado, relieve fuerte.
        DisenoFuturista(
            id = 4, nombre = "CARBONO DORADO",
            descripcion = "FIBRA DE CARBONO · DORADO · RELIEVE FUERTE",
            estiloInterfaz = ThemeManager.STYLE_M3,
            combinacion = combinacion(
                semilla = -61004L, nombre = "CARBONO DORADO",
                bg = 0xFF0A0A0A.toInt(), card = 0xFF161616.toInt(),
                stroke = 0xFF8A6D2F.toInt(), text = 0xFFF7E7C3.toInt(),
                muted = 0xFFC9B083.toInt(), accent = 0xFFE8B84B.toInt(),
                green = 0xFF4ADE80.toInt(), amber = 0xFFE8B84B.toInt(),
                red = 0xFFF87171.toInt(),
                sec1 = 0xFFE8B84B.toInt(), sec2 = 0xFFC9973F.toInt(),
                sec3 = 0xFFF5D67B.toInt(), sec4 = 0xFFB8860B.toInt(),
                fondo = "malla", fondoLegado = ThemeManager.BG_GRID,
                esquinas = 35, opacidad = 245,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 90, grosor = 2,
                progreso = StyleVisuals.PROGRESS_SEGMENTS,
                controles = StyleVisuals.CONTROL_SOFT,
                menus = StyleVisuals.MENU_PANEL,
                dialogos = StyleVisuals.DIALOG_PANEL,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.8f, bisel = 1f, degradadoSuperficie = 0.95f,
            carbono = true
        ),
        // 5 · Cyberpunk Magenta/Cian: dos neones, partículas.
        DisenoFuturista(
            id = 5, nombre = "CYBERPUNK MAGENTA / CIAN",
            descripcion = "DOS NEONES · PARTÍCULAS · SECCIONES ALTERNAS",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61005L, nombre = "CYBERPUNK MAGENTA / CIAN",
                bg = 0xFF05010D.toInt(), card = 0xFF12041F.toInt(),
                stroke = 0xFFFF2E9E.toInt(), text = 0xFFFFF0FA.toInt(),
                muted = 0xFFF9A8D4.toInt(), accent = 0xFFFF2E9E.toInt(),
                green = 0xFF00E676.toInt(), amber = 0xFFFFE14D.toInt(),
                red = 0xFFFF3860.toInt(),
                sec1 = 0xFFFF2E9E.toInt(), sec2 = 0xFF00E5FF.toInt(),
                sec3 = 0xFF7C4DFF.toInt(), sec4 = 0xFFFFE14D.toInt(),
                fondo = "cyberpunk", fondoLegado = ThemeManager.BG_PARTICLES,
                esquinas = 55, opacidad = 210,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 100, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 1f, bisel = 0.95f, degradadoSuperficie = 1f
        ),
        // 6 · Vidrio Líquido: gradientes multicapa, malla, claro.
        DisenoFuturista(
            id = 6, nombre = "VIDRIO LÍQUIDO",
            descripcion = "GRADIENTES MULTICAPA · BRILLO DE BORDE · MALLA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61006L, nombre = "VIDRIO LÍQUIDO",
                bg = 0xFFDCEBFF.toInt(), card = 0xFFFFFFFF.toInt(),
                stroke = 0xFFA5B4FC.toInt(), text = 0xFF1E1B4B.toInt(),
                muted = 0xFF475569.toInt(), accent = 0xFF6366F1.toInt(),
                green = 0xFF059669.toInt(), amber = 0xFFD97706.toInt(),
                red = 0xFFDC2626.toInt(),
                sec1 = 0xFF6366F1.toInt(), sec2 = 0xFF0891B2.toInt(),
                sec3 = 0xFFA855F7.toInt(), sec4 = 0xFFDB2777.toInt(),
                fondo = "malla", fondoLegado = ThemeManager.BG_GRID,
                esquinas = 80, opacidad = 165,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 70, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_SHEET,
                dialogos = StyleVisuals.DIALOG_SHEET,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.85f, bisel = 1f, degradadoSuperficie = 1f
        )
    )

    fun porId(id: Int): DisenoFuturista? = lista.firstOrNull { it.id == id }

    /** Lee el diseño activo guardado (0 = ninguno). */
    fun cargar(context: Context): Int {
        if (!cargado) {
            cargado = true
            _activo.value = context
                .getSharedPreferences("theme", Context.MODE_PRIVATE)
                .getInt(PREF, 0)
        }
        return _activo.value
    }

    fun marcarActivo(context: Context, id: Int) {
        cargado = true
        _activo.value = id
        context.getSharedPreferences("theme", Context.MODE_PRIVATE)
            .edit { putInt(PREF, id) }
        ThemeManager.notificarCambio()
    }

    /**
     * Aplica el diseño completo. El estilo de interfaz lo aplica la
     * pantalla de Temas con su mecanismo habitual antes de llamar aquí,
     * para que la combinación escriba los visuales de ese estilo.
     */
    fun aplicar(context: Context, diseno: DisenoFuturista) {
        aplicandoPropio = true
        try {
            InfiniteThemeLab.apply(context, diseno.combinacion)
        } finally {
            aplicandoPropio = false
        }
        marcarActivo(context, diseno.id)
    }

    /** Al aplicar cualquier otra combinación, el diseño deja de estar activo. */
    fun alAplicarOtraCombinacion(context: Context) {
        if (aplicandoPropio) return
        if (cargar(context) != 0) marcarActivo(context, 0)
    }
}

/** Diseño futurista activo en Compose, con recomposición al cambiar. */
@Composable
fun disenoFuturistaActivo(): DisenoFuturista? {
    val id by DisenosFuturistas.activo.collectAsState()
    return DisenosFuturistas.porId(id)
}

/**
 * Sombra profunda + halo de color del diseño activo. Debe ir ANTES de
 * clip() en los componentes: si va después, el recorte se come la sombra
 * y el relieve se ve plano (causa de la queja en 2.65.136).
 */
@Composable
fun Modifier.labRelieveFuturista(shape: Shape): Modifier {
    val diseno = disenoFuturistaActivo() ?: return this
    val paleta = rememberLabPalette()
    val acento = Color(paleta.accent)
    val segundo = Color(paleta.section[1])
    return this
        .shadow(
            elevation = (24f + 16f * diseno.resplandor).dp,
            shape = shape,
            clip = false,
            ambientColor = acento.copy(alpha = 0.85f * diseno.resplandor),
            spotColor = segundo.copy(alpha = 0.95f * diseno.resplandor)
        )
        .drawBehind {
            val contorno = shape.createOutline(size, layoutDirection, this)
            val ruta = when (contorno) {
                is Outline.Generic -> contorno.path
                is Outline.Rounded -> Path().apply { addRoundRect(contorno.roundRect) }
                is Outline.Rectangle -> Path().apply { addRect(contorno.rect) }
            }
            // Halo acumulado en tres pasadas fuera de la forma.
            listOf(44f to 0.22f, 30f to 0.34f, 18f to 0.48f, 9f to 0.62f).forEach { (ancho, alfa) ->
                drawPath(
                    ruta,
                    Brush.linearGradient(
                        listOf(
                            acento.copy(alpha = alfa * diseno.resplandor),
                            segundo.copy(alpha = alfa * diseno.resplandor),
                            acento.copy(alpha = alfa * diseno.resplandor)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    ),
                    style = Stroke(width = ancho)
                )
            }
            // Sombra de contacto desplazada hacia abajo.
            drawPath(
                ruta, Color.Black.copy(alpha = 0.62f),
                style = Stroke(width = 11f)
            )
        }
}

/**
 * Superficie con relieve VISIBLE del diseño activo (2.65.137): degradado
 * multicapa fuerte, luz superior, sombra inferior, bisel luz/sombra,
 * brillo diagonal y textura propia por diseño recortada a la forma.
 * Sin diseño activo no dibuja nada. Solo visual.
 */
@Composable
fun Modifier.labSuperficieFuturista(
    palette: ThemeManager.Palette,
    shape: Shape
): Modifier {
    val diseno = disenoFuturistaActivo() ?: return this
    val acento = Color(palette.accent)
    val segundo = Color(palette.section[1])
    val tercero = Color(palette.section[2])
    val claro = diseno.id == 6
    return drawBehind {
        val contorno = shape.createOutline(size, layoutDirection, this)
        val ruta = when (contorno) {
            is Outline.Generic -> contorno.path
            is Outline.Rounded -> Path().apply { addRoundRect(contorno.roundRect) }
            is Outline.Rectangle -> Path().apply { addRect(contorno.rect) }
        }
        clipPath(ruta) {
            // 1) Volumen: luz arriba, cuerpo de color, sombra abajo.
            drawRect(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (claro) 0.70f else 0.52f * diseno.bisel),
                        acento.copy(alpha = 0.48f * diseno.degradadoSuperficie),
                        Color.Transparent,
                        segundo.copy(alpha = 0.42f * diseno.degradadoSuperficie),
                        Color.Black.copy(alpha = if (claro) 0.22f else 0.62f)
                    )
                )
            )
            // 2) Diagonal de color acento -> segundo -> tercero.
            drawRect(
                Brush.linearGradient(
                    listOf(
                        acento.copy(alpha = 0.52f * diseno.degradadoSuperficie),
                        Color.Transparent,
                        tercero.copy(alpha = 0.34f),
                        segundo.copy(alpha = 0.52f * diseno.degradadoSuperficie)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
            )
            // 3) Foco radial superior izquierdo.
            drawRect(
                Brush.radialGradient(
                    listOf(
                        Color.White.copy(alpha = 0.46f * diseno.bisel),
                        acento.copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.18f, 0f),
                    radius = size.width * 0.85f + 1f
                )
            )
            // 4) Textura propia por diseño, con alpha visible.
            when (diseno.id) {
                1 -> { // Cristal: bandas de reflejo y facetas.
                    var x = -size.height
                    var i = 0
                    while (x < size.width) {
                        val ancho = if (i % 3 == 0) 34f else 12f
                        drawLine(
                            Color.White.copy(alpha = if (i % 3 == 0) 0.20f else 0.09f),
                            Offset(x, size.height), Offset(x + size.height * 0.55f, 0f), ancho
                        )
                        drawLine(
                            acento.copy(alpha = 0.22f),
                            Offset(x + ancho, size.height),
                            Offset(x + ancho + size.height * 0.55f, 0f), 2.5f
                        )
                        x += 74f; i++
                    }
                }
                2 -> { // Metal/terminal: cepillado horizontal + hexágonos.
                    var y = 0f
                    while (y < size.height) {
                        drawLine(Color.White.copy(alpha = 0.07f), Offset(0f, y), Offset(size.width, y), 1.6f)
                        drawLine(Color.Black.copy(alpha = 0.22f), Offset(0f, y + 3f), Offset(size.width, y + 3f), 1.6f)
                        y += 7f
                    }
                    val r = 26f
                    var fila = 0
                    var cy = r
                    while (cy < size.height + r) {
                        var cx = if (fila % 2 == 0) r else r * 2.5f
                        while (cx < size.width + r) {
                            val hex = Path()
                            for (k in 0..5) {
                                val a = Math.PI / 3.0 * k + Math.PI / 6.0
                                val px = cx + (r * kotlin.math.cos(a)).toFloat()
                                val py = cy + (r * kotlin.math.sin(a)).toFloat()
                                if (k == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
                            }
                            hex.close()
                            drawPath(hex, acento.copy(alpha = 0.20f), style = Stroke(width = 2.2f))
                            cx += r * 3f
                        }
                        cy += r * 1.55f; fila++
                    }
                }
                3 -> { // Holograma: capas horizontales, columnas y anillos.
                    var y = 0f
                    var i = 0
                    while (y < size.height) {
                        drawRect(
                            (if (i % 2 == 0) acento else segundo).copy(alpha = 0.13f),
                            topLeft = Offset(0f, y), size = androidx.compose.ui.geometry.Size(size.width, 9f)
                        )
                        drawLine(Color.White.copy(alpha = 0.16f), Offset(0f, y), Offset(size.width, y), 1.8f)
                        y += 18f; i++
                    }
                    var x = 24f
                    while (x < size.width) {
                        drawLine(segundo.copy(alpha = 0.18f), Offset(x, 0f), Offset(x - 18f, size.height), 5f)
                        x += 72f
                    }
                    drawCircle(acento.copy(alpha = 0.20f), size.height * 0.62f,
                        Offset(size.width * 0.82f, size.height * 0.2f), style = Stroke(width = 3f))
                    drawCircle(segundo.copy(alpha = 0.16f), size.height * 0.42f,
                        Offset(size.width * 0.82f, size.height * 0.2f), style = Stroke(width = 2.4f))
                }
                4 -> { // Carbono: tejido 2x2 visible luz/sombra.
                    val paso = 13f
                    var y = 0f; var fila = 0
                    while (y < size.height) {
                        var x = 0f; var col = 0
                        while (x < size.width) {
                            val horizontal = (fila + col) % 2 == 0
                            drawRect(
                                Brush.linearGradient(
                                    if (horizontal) listOf(
                                        Color.White.copy(alpha = 0.26f),
                                        Color.Black.copy(alpha = 0.34f)
                                    ) else listOf(
                                        Color.Black.copy(alpha = 0.34f),
                                        Color.White.copy(alpha = 0.22f)
                                    ),
                                    start = Offset(x, y), end = Offset(x + paso, y + paso)
                                ),
                                topLeft = Offset(x, y),
                                size = androidx.compose.ui.geometry.Size(paso, paso)
                            )
                            x += paso; col++
                        }
                        y += paso; fila++
                    }
                }
                5 -> { // Cyberpunk: rejilla neón, partículas y cortes.
                    var x = 0f
                    while (x < size.width) {
                        drawLine(acento.copy(alpha = 0.20f), Offset(x, 0f), Offset(x, size.height), 2f)
                        x += 34f
                    }
                    var y = 0f
                    while (y < size.height) {
                        drawLine(segundo.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), 2f)
                        y += 34f
                    }
                    // Partículas deterministas (sin aleatoriedad por frame).
                    var semilla = 1234567L
                    repeat(46) {
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        val px = (semilla % 1000L) / 1000f * size.width
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        val py = (semilla % 1000L) / 1000f * size.height
                        val c = if (it % 2 == 0) acento else segundo
                        drawCircle(c.copy(alpha = 0.55f), 3.2f, Offset(px, py))
                        drawCircle(Color.White.copy(alpha = 0.75f), 1.3f, Offset(px, py))
                    }
                    drawLine(acento.copy(alpha = 0.38f), Offset(-10f, size.height),
                        Offset(size.width * 0.45f, 0f), 9f)
                    drawLine(segundo.copy(alpha = 0.34f), Offset(size.width * 0.55f, size.height),
                        Offset(size.width + 10f, 0f), 9f)
                }
                else -> { // Vidrio líquido: manchas de color y brillo.
                    drawRect(
                        Brush.radialGradient(
                            listOf(acento.copy(alpha = 0.34f), Color.Transparent),
                            center = Offset(size.width * 0.12f, size.height * 0.1f),
                            radius = size.width * 0.62f + 1f
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            listOf(segundo.copy(alpha = 0.30f), Color.Transparent),
                            center = Offset(size.width * 0.9f, size.height * 0.85f),
                            radius = size.width * 0.58f + 1f
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            listOf(tercero.copy(alpha = 0.26f), Color.Transparent),
                            center = Offset(size.width * 0.62f, 0f),
                            radius = size.width * 0.5f + 1f
                        )
                    )
                    var x = -size.height
                    while (x < size.width) {
                        drawLine(Color.White.copy(alpha = 0.24f),
                            Offset(x, size.height), Offset(x + size.height * 0.6f, 0f), 20f)
                        x += 96f
                    }
                }
            }
            // 5) Brillo superior tipo cristal (mitad superior).
            drawRect(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.30f * diseno.bisel),
                        Color.White.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    startY = 0f, endY = size.height * 0.52f
                )
            )
            // 5b) Especular superior y sombra interior: volumen 300%.
            drawRect(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.42f * diseno.bisel),
                        Color.Transparent
                    ),
                    startY = 0f, endY = size.height * 0.30f
                )
            )
            drawRect(
                Brush.verticalGradient(
                    listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = if (claro) 0.18f else 0.44f)
                    ),
                    startY = size.height * 0.62f, endY = size.height
                )
            )
        }
        // 6) Bisel luz/sombra: borde interior claro arriba, oscuro abajo.
        drawPath(
            ruta,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.85f * diseno.bisel),
                    acento.copy(alpha = 0.55f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.65f)
                )
            ),
            style = Stroke(width = 8f)
        )
        drawPath(
            ruta,
            Brush.linearGradient(
                listOf(
                    lerp(acento, Color.White, 0.65f).copy(alpha = 0.9f),
                    segundo.copy(alpha = 0.9f),
                    lerp(segundo, Color.Black, 0.35f).copy(alpha = 0.9f)
                ),
                start = Offset(0f, 0f), end = Offset(size.width, size.height)
            ),
            style = Stroke(width = 4f)
        )
    }
}
