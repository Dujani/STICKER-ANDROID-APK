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
            resplandor = 0.55f, bisel = 0.65f, degradadoSuperficie = 0.35f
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
            resplandor = 0.45f, bisel = 0.25f, degradadoSuperficie = 0.15f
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
            resplandor = 0.60f, bisel = 0.55f, degradadoSuperficie = 0.40f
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
            resplandor = 0.35f, bisel = 0.80f, degradadoSuperficie = 0.30f,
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
            resplandor = 0.70f, bisel = 0.50f, degradadoSuperficie = 0.35f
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
            resplandor = 0.40f, bisel = 0.90f, degradadoSuperficie = 0.45f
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
 * Superficie con relieve del diseño activo: degradado multicapa, bisel
 * superior luminoso y textura carbono cuando el diseño la pide. Sin
 * diseño activo no dibuja nada (la superficie de siempre manda). Solo
 * visual: no intercepta toques ni cambia tamaños.
 */
@Composable
fun Modifier.labSuperficieFuturista(
    palette: ThemeManager.Palette,
    shape: Shape
): Modifier {
    val diseno = disenoFuturistaActivo() ?: return this
    val acento = Color(palette.accent)
    val secundario = Color(palette.section[1])
    return drawBehind {
        val contorno = shape.createOutline(size, layoutDirection, this)
        val ruta = when (contorno) {
            is Outline.Generic -> contorno.path
            is Outline.Rounded -> Path().apply { addRoundRect(contorno.roundRect) }
            is Outline.Rectangle -> Path().apply { addRect(contorno.rect) }
        }
        // Degradado multicapa acento → secundario, muy tenue.
        drawPath(
            ruta,
            Brush.linearGradient(
                listOf(
                    acento.copy(alpha = 0.16f * diseno.degradadoSuperficie + 0.04f),
                    Color.Transparent,
                    secundario.copy(alpha = 0.12f * diseno.degradadoSuperficie + 0.03f)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
        )
        if (diseno.carbono) {
            // Fibra de carbono: diagonales cruzadas tenues recortadas.
            val paso = 7f
            var x = -size.height
            while (x < size.width) {
                drawLine(
                    Color.White.copy(alpha = 0.045f),
                    Offset(x, size.height), Offset(x + size.height, 0f), 2.2f
                )
                drawLine(
                    Color.Black.copy(alpha = 0.16f),
                    Offset(x + paso / 2f, size.height),
                    Offset(x + paso / 2f + size.height, 0f), 2.2f
                )
                x += paso
            }
        }
        // Bisel: línea de luz en el borde superior interior.
        drawPath(
            ruta,
            Brush.verticalGradient(
                listOf(
                    lerp(acento, Color.White, 0.55f)
                        .copy(alpha = 0.55f * diseno.bisel),
                    Color.Transparent
                ),
                startY = 0f,
                endY = size.height * 0.22f
            ),
            style = Stroke(width = 2.4f)
        )
    }
}
