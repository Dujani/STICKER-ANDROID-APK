/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Los 24 diseños futuristas aprobados por Dujani desde las imágenes de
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
    val carbono: Boolean = false,
    /** Organización de botones/interfaz: 0 normal, 1 radial, 2 dock, 3 lateral, 4 bento, 5 HUD, 6 carrusel, 7 núcleo orbital, 8 cabina. */
    val organizacion: Int = 0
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
        ),
        DisenoFuturista(
            id = 7, nombre = "ÓRBITA SOLAR",
            descripcion = "DORADO / NARANJA · ÓRBITAS · ESPACIO",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61007L, nombre = "ÓRBITA SOLAR",
                bg = 0xFF140800.toInt(), card = 0xFF2A1503.toInt(),
                stroke = 0xFFFF9E2C.toInt(), text = 0xFFFFF3E0.toInt(),
                muted = 0xFFFFCC99.toInt(), accent = 0xFFFF8A00.toInt(),
                green = 0xFF4ADE80.toInt(), amber = 0xFFFFC107.toInt(),
                red = 0xFFFF5252.toInt(),
                sec1 = 0xFFFF8A00.toInt(), sec2 = 0xFFFFC107.toInt(),
                sec3 = 0xFFFF5722.toInt(), sec4 = 0xFFFFD54F.toInt(),
                fondo = "espacio", fondoLegado = ThemeManager.BG_GALAXY,
                esquinas = 60, opacidad = 210,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        DisenoFuturista(
            id = 8, nombre = "ABISMO BIOLUMINISCENTE",
            descripcion = "AZUL PROFUNDO · TURQUESA · OCÉANO",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61008L, nombre = "ABISMO BIOLUMINISCENTE",
                bg = 0xFF000B14.toInt(), card = 0xFF032233.toInt(),
                stroke = 0xFF00B8D9.toInt(), text = 0xFFE0F7FF.toInt(),
                muted = 0xFF8FD8E8.toInt(), accent = 0xFF00E5FF.toInt(),
                green = 0xFF00E676.toInt(), amber = 0xFFFFD54F.toInt(),
                red = 0xFFFF6B6B.toInt(),
                sec1 = 0xFF00E5FF.toInt(), sec2 = 0xFF00BFA5.toInt(),
                sec3 = 0xFF2979FF.toInt(), sec4 = 0xFF18FFFF.toInt(),
                fondo = "oceano", fondoLegado = ThemeManager.BG_NEBULA,
                esquinas = 75, opacidad = 185,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        DisenoFuturista(
            id = 9, nombre = "CROMO LÍQUIDO",
            descripcion = "PLATEADO ESPEJO · METAL · MALLA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61009L, nombre = "CROMO LÍQUIDO",
                bg = 0xFFD9DEE6.toInt(), card = 0xFFF5F7FA.toInt(),
                stroke = 0xFF9AA7B8.toInt(), text = 0xFF141A24.toInt(),
                muted = 0xFF475569.toInt(), accent = 0xFF5B6B82.toInt(),
                green = 0xFF059669.toInt(), amber = 0xFFD97706.toInt(),
                red = 0xFFDC2626.toInt(),
                sec1 = 0xFF64748B.toInt(), sec2 = 0xFF94A3B8.toInt(),
                sec3 = 0xFF334155.toInt(), sec4 = 0xFF7C8DA6.toInt(),
                fondo = "malla", fondoLegado = ThemeManager.BG_GRID,
                esquinas = 70, opacidad = 190,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        DisenoFuturista(
            id = 10, nombre = "PLASMA ROJO / NEGRO",
            descripcion = "ENERGÍA · ROJO / NEGRO · FUEGO",
            estiloInterfaz = ThemeManager.STYLE_M3,
            combinacion = combinacion(
                semilla = -61010L, nombre = "PLASMA ROJO / NEGRO",
                bg = 0xFF120003.toInt(), card = 0xFF26000A.toInt(),
                stroke = 0xFFFF1744.toInt(), text = 0xFFFFE8EC.toInt(),
                muted = 0xFFFF9EB0.toInt(), accent = 0xFFFF1744.toInt(),
                green = 0xFF00E676.toInt(), amber = 0xFFFF9100.toInt(),
                red = 0xFFFF1744.toInt(),
                sec1 = 0xFFFF1744.toInt(), sec2 = 0xFFFF6D00.toInt(),
                sec3 = 0xFFD500F9.toInt(), sec4 = 0xFFFF9100.toInt(),
                fondo = "fuego", fondoLegado = ThemeManager.BG_PARTICLES,
                esquinas = 45, opacidad = 220,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        DisenoFuturista(
            id = 11, nombre = "AURORA BOREAL",
            descripcion = "VERDE / VIOLETA · AURORA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61011L, nombre = "AURORA BOREAL",
                bg = 0xFF02140F.toInt(), card = 0xFF06302A.toInt(),
                stroke = 0xFF2EE6A8.toInt(), text = 0xFFEFFFF6.toInt(),
                muted = 0xFFA7F3D0.toInt(), accent = 0xFF34F5A5.toInt(),
                green = 0xFF34F5A5.toInt(), amber = 0xFFF5C542.toInt(),
                red = 0xFFFF6B6B.toInt(),
                sec1 = 0xFF34F5A5.toInt(), sec2 = 0xFFA78BFA.toInt(),
                sec3 = 0xFF22D3EE.toInt(), sec4 = 0xFFF472B6.toInt(),
                fondo = "aurora", fondoLegado = ThemeManager.BG_NEBULA,
                esquinas = 80, opacidad = 180,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        DisenoFuturista(
            id = 12, nombre = "MÁRMOL NEGRO / ORO",
            descripcion = "MÁRMOL · VETAS DORADAS · RELIEVE",
            estiloInterfaz = ThemeManager.STYLE_M3,
            combinacion = combinacion(
                semilla = -61012L, nombre = "MÁRMOL NEGRO / ORO",
                bg = 0xFF0B0B0D.toInt(), card = 0xFF1A1A1E.toInt(),
                stroke = 0xFFC9A227.toInt(), text = 0xFFF7EED2.toInt(),
                muted = 0xFFCBB98A.toInt(), accent = 0xFFD4AF37.toInt(),
                green = 0xFF4ADE80.toInt(), amber = 0xFFD4AF37.toInt(),
                red = 0xFFF87171.toInt(),
                sec1 = 0xFFD4AF37.toInt(), sec2 = 0xFFF5D67B.toInt(),
                sec3 = 0xFF8A6D2F.toInt(), sec4 = 0xFFE8B84B.toInt(),
                fondo = "malla", fondoLegado = ThemeManager.BG_GRID,
                esquinas = 30, opacidad = 245,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        DisenoFuturista(
            id = 13, nombre = "HIELO ÁRTICO",
            descripcion = "CRISTAL AZUL / BLANCO · NEVADA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61013L, nombre = "HIELO ÁRTICO",
                bg = 0xFFDFF3FF.toInt(), card = 0xFFFFFFFF.toInt(),
                stroke = 0xFF7DD3FC.toInt(), text = 0xFF0C2D48.toInt(),
                muted = 0xFF3E6B8A.toInt(), accent = 0xFF0284C7.toInt(),
                green = 0xFF059669.toInt(), amber = 0xFFD97706.toInt(),
                red = 0xFFDC2626.toInt(),
                sec1 = 0xFF0284C7.toInt(), sec2 = 0xFF22D3EE.toInt(),
                sec3 = 0xFF38BDF8.toInt(), sec4 = 0xFF0EA5E9.toInt(),
                fondo = "nevada", fondoLegado = ThemeManager.BG_GRID,
                esquinas = 80, opacidad = 175,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        DisenoFuturista(
            id = 14, nombre = "LAVA VOLCÁNICA",
            descripcion = "NEGRO / ROJO / NARANJA · FUEGO",
            estiloInterfaz = ThemeManager.STYLE_M3,
            combinacion = combinacion(
                semilla = -61014L, nombre = "LAVA VOLCÁNICA",
                bg = 0xFF0D0200.toInt(), card = 0xFF260A00.toInt(),
                stroke = 0xFFFF6D00.toInt(), text = 0xFFFFF1E6.toInt(),
                muted = 0xFFFFB38A.toInt(), accent = 0xFFFF6D00.toInt(),
                green = 0xFF69F0AE.toInt(), amber = 0xFFFFC107.toInt(),
                red = 0xFFFF3D00.toInt(),
                sec1 = 0xFFFF6D00.toInt(), sec2 = 0xFFFF3D00.toInt(),
                sec3 = 0xFFFFC107.toInt(), sec4 = 0xFFFF5722.toInt(),
                fondo = "fuego", fondoLegado = ThemeManager.BG_PARTICLES,
                esquinas = 40, opacidad = 225,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        DisenoFuturista(
            id = 15, nombre = "ESMERALDA IMPERIAL",
            descripcion = "VERDE JOYA · DORADO · NEBULOSA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61015L, nombre = "ESMERALDA IMPERIAL",
                bg = 0xFF02120A.toInt(), card = 0xFF06301E.toInt(),
                stroke = 0xFF10B981.toInt(), text = 0xFFEFFFF4.toInt(),
                muted = 0xFF9FE8C8.toInt(), accent = 0xFF10D98A.toInt(),
                green = 0xFF10D98A.toInt(), amber = 0xFFE8B84B.toInt(),
                red = 0xFFFF6B6B.toInt(),
                sec1 = 0xFF10D98A.toInt(), sec2 = 0xFFE8B84B.toInt(),
                sec3 = 0xFF059669.toInt(), sec4 = 0xFFF5D67B.toInt(),
                fondo = "nebulosa", fondoLegado = ThemeManager.BG_NEBULA,
                esquinas = 65, opacidad = 205,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        ),
        DisenoFuturista(
            id = 16, nombre = "GALAXIA PÚRPURA",
            descripcion = "PÚRPURA · ESTRELLAS · GALAXIA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61016L, nombre = "GALAXIA PÚRPURA",
                bg = 0xFF0D0221.toInt(), card = 0xFF1E0A3D.toInt(),
                stroke = 0xFFA855F7.toInt(), text = 0xFFF5EFFF.toInt(),
                muted = 0xFFCDB8FF.toInt(), accent = 0xFFB537F2.toInt(),
                green = 0xFF34D399.toInt(), amber = 0xFFFBBF24.toInt(),
                red = 0xFFFB7185.toInt(),
                sec1 = 0xFFB537F2.toInt(), sec2 = 0xFF38BDF8.toInt(),
                sec3 = 0xFFF472B6.toInt(), sec4 = 0xFF818CF8.toInt(),
                fondo = "galaxia", fondoLegado = ThemeManager.BG_GALAXY,
                esquinas = 70, opacidad = 190,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f
        )
        ,
        // 17 · Radial: menú circular alrededor del átomo.
        DisenoFuturista(
            id = 17, nombre = "RADIAL",
            descripcion = "MENÚ CIRCULAR · CIAN / VIOLETA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61017L, nombre = "RADIAL",
                bg = 0xFF050A1F.toInt(), card = 0xFF0B1B3D.toInt(),
                stroke = 0xFF38BDF8.toInt(), text = 0xFFF0F9FF.toInt(),
                muted = 0xFFA5C8F0.toInt(), accent = 0xFF38BDF8.toInt(),
                green = 0xFF34D399.toInt(), amber = 0xFFFBBF24.toInt(),
                red = 0xFFFB7185.toInt(),
                sec1 = 0xFF38BDF8.toInt(), sec2 = 0xFFA78BFA.toInt(),
                sec3 = 0xFF34D399.toInt(), sec4 = 0xFFF472B6.toInt(),
                fondo = "galaxia", fondoLegado = ThemeManager.BG_GALAXY,
                esquinas = 85, opacidad = 195,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f,
            organizacion = 1
        ),
        // 18 · Dock flotante inferior.
        DisenoFuturista(
            id = 18, nombre = "DOCK FLOTANTE",
            descripcion = "DOCK INFERIOR · GRAFITO / LIMA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61018L, nombre = "DOCK FLOTANTE",
                bg = 0xFF0A0F0A.toInt(), card = 0xFF16211A.toInt(),
                stroke = 0xFFA3E635.toInt(), text = 0xFFF7FEE7.toInt(),
                muted = 0xFFBEE3A8.toInt(), accent = 0xFFA3E635.toInt(),
                green = 0xFF4ADE80.toInt(), amber = 0xFFFACC15.toInt(),
                red = 0xFFF87171.toInt(),
                sec1 = 0xFFA3E635.toInt(), sec2 = 0xFF2DD4BF.toInt(),
                sec3 = 0xFFFACC15.toInt(), sec4 = 0xFF38BDF8.toInt(),
                fondo = "espacio", fondoLegado = ThemeManager.BG_CIRCUITS,
                esquinas = 90, opacidad = 200,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 92, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_SHEET,
                dialogos = StyleVisuals.DIALOG_SHEET,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.9f, bisel = 1f, degradadoSuperficie = 1f,
            organizacion = 2
        ),
        // 19 · Columna lateral.
        DisenoFuturista(
            id = 19, nombre = "COLUMNA LATERAL",
            descripcion = "RAÍL LATERAL · AZUL ACERO",
            estiloInterfaz = ThemeManager.STYLE_M3,
            combinacion = combinacion(
                semilla = -61019L, nombre = "COLUMNA LATERAL",
                bg = 0xFF07111F.toInt(), card = 0xFF10233D.toInt(),
                stroke = 0xFF60A5FA.toInt(), text = 0xFFEFF6FF.toInt(),
                muted = 0xFFA8C4E8.toInt(), accent = 0xFF60A5FA.toInt(),
                green = 0xFF34D399.toInt(), amber = 0xFFFBBF24.toInt(),
                red = 0xFFFB7185.toInt(),
                sec1 = 0xFF60A5FA.toInt(), sec2 = 0xFF22D3EE.toInt(),
                sec3 = 0xFFA78BFA.toInt(), sec4 = 0xFFF59E0B.toInt(),
                fondo = "malla", fondoLegado = ThemeManager.BG_GRID,
                esquinas = 35, opacidad = 225,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 90, grosor = 2,
                progreso = StyleVisuals.PROGRESS_SEGMENTS,
                controles = StyleVisuals.CONTROL_SOFT,
                menus = StyleVisuals.MENU_PANEL,
                dialogos = StyleVisuals.DIALOG_PANEL,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.85f, bisel = 0.95f, degradadoSuperficie = 0.95f,
            organizacion = 3
        ),
        // 20 · Bento.
        DisenoFuturista(
            id = 20, nombre = "BENTO",
            descripcion = "REJILLA BENTO · CORAL / TURQUESA",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61020L, nombre = "BENTO",
                bg = 0xFF160B12.toInt(), card = 0xFF2A1420.toInt(),
                stroke = 0xFFFB7185.toInt(), text = 0xFFFFF1F2.toInt(),
                muted = 0xFFF0B8C4.toInt(), accent = 0xFFFB7185.toInt(),
                green = 0xFF2DD4BF.toInt(), amber = 0xFFFBBF24.toInt(),
                red = 0xFFF43F5E.toInt(),
                sec1 = 0xFFFB7185.toInt(), sec2 = 0xFF2DD4BF.toInt(),
                sec3 = 0xFFFBBF24.toInt(), sec4 = 0xFFA78BFA.toInt(),
                fondo = "nebulosa", fondoLegado = ThemeManager.BG_NEBULA,
                esquinas = 70, opacidad = 205,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 93, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.92f, bisel = 1f, degradadoSuperficie = 1f,
            organizacion = 4
        ),
        // 21 · HUD táctico.
        DisenoFuturista(
            id = 21, nombre = "HUD TÁCTICO",
            descripcion = "HUD · VERDE TÁCTICO / ÁMBAR",
            estiloInterfaz = ThemeManager.STYLE_M3,
            combinacion = combinacion(
                semilla = -61021L, nombre = "HUD TÁCTICO",
                bg = 0xFF031007.toInt(), card = 0xFF0A2412.toInt(),
                stroke = 0xFF4ADE80.toInt(), text = 0xFFF0FDF4.toInt(),
                muted = 0xFFA7D8B0.toInt(), accent = 0xFF4ADE80.toInt(),
                green = 0xFF22C55E.toInt(), amber = 0xFFF59E0B.toInt(),
                red = 0xFFEF4444.toInt(),
                sec1 = 0xFF4ADE80.toInt(), sec2 = 0xFFF59E0B.toInt(),
                sec3 = 0xFF22D3EE.toInt(), sec4 = 0xFFA3E635.toInt(),
                fondo = "matrix", fondoLegado = ThemeManager.BG_MATRIX,
                esquinas = 12, opacidad = 215,
                modoOpciones = ThemeManager.OPTION_OUTLINE,
                contorno = 100, grosor = 2,
                progreso = StyleVisuals.PROGRESS_SEGMENTS,
                controles = StyleVisuals.CONTROL_SQUARE,
                menus = StyleVisuals.MENU_PANEL,
                dialogos = StyleVisuals.DIALOG_PANEL,
                superficies = StyleVisuals.SURFACE_FLAT
            ),
            resplandor = 0.88f, bisel = 0.9f, degradadoSuperficie = 0.92f,
            organizacion = 5
        ),
        // 22 · Carrusel.
        DisenoFuturista(
            id = 22, nombre = "CARRUSEL",
            descripcion = "CARRUSEL · MAGENTA / DORADO",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61022L, nombre = "CARRUSEL",
                bg = 0xFF170722.toInt(), card = 0xFF2B1042.toInt(),
                stroke = 0xFFE879F9.toInt(), text = 0xFFFAF5FF.toInt(),
                muted = 0xFFD8B4FE.toInt(), accent = 0xFFE879F9.toInt(),
                green = 0xFF34D399.toInt(), amber = 0xFFFBBF24.toInt(),
                red = 0xFFFB7185.toInt(),
                sec1 = 0xFFE879F9.toInt(), sec2 = 0xFFFBBF24.toInt(),
                sec3 = 0xFF38BDF8.toInt(), sec4 = 0xFF34D399.toInt(),
                fondo = "galaxia", fondoLegado = ThemeManager.BG_PARTICLES,
                esquinas = 80, opacidad = 195,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 95, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_SHEET,
                dialogos = StyleVisuals.DIALOG_SHEET,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.95f, bisel = 1f, degradadoSuperficie = 1f,
            organizacion = 6
        )

        ,
        // 23 · Núcleo Orbital: anillos concéntricos con núcleo central.
        DisenoFuturista(
            id = 23, nombre = "NÚCLEO ORBITAL",
            descripcion = "ANILLOS ORBITALES · CIAN / DORADO",
            estiloInterfaz = ThemeManager.STYLE_GLASS,
            combinacion = combinacion(
                semilla = -61023L, nombre = "NÚCLEO ORBITAL",
                bg = 0xFF040B18.toInt(), card = 0xFF0A1E38.toInt(),
                stroke = 0xFF22D3EE.toInt(), text = 0xFFECFEFF.toInt(),
                muted = 0xFFA5D8E8.toInt(), accent = 0xFF22D3EE.toInt(),
                green = 0xFF34D399.toInt(), amber = 0xFFFBBF24.toInt(),
                red = 0xFFFB7185.toInt(),
                sec1 = 0xFF22D3EE.toInt(), sec2 = 0xFFFBBF24.toInt(),
                sec3 = 0xFFA78BFA.toInt(), sec4 = 0xFF34D399.toInt(),
                fondo = "galaxia", fondoLegado = ThemeManager.BG_GALAXY,
                esquinas = 88, opacidad = 195,
                modoOpciones = ThemeManager.OPTION_GRADIENT,
                contorno = 96, grosor = 2,
                progreso = StyleVisuals.PROGRESS_NEON,
                controles = StyleVisuals.CONTROL_PILL,
                menus = StyleVisuals.MENU_NEON,
                dialogos = StyleVisuals.DIALOG_NEON,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.97f, bisel = 1f, degradadoSuperficie = 1f,
            organizacion = 7
        ),
        // 24 · Cabina Espacial: marco de cabina y consolas laterales.
        DisenoFuturista(
            id = 24, nombre = "CABINA ESPACIAL",
            descripcion = "CABINA · TITANIO / NARANJA",
            estiloInterfaz = ThemeManager.STYLE_M3,
            combinacion = combinacion(
                semilla = -61024L, nombre = "CABINA ESPACIAL",
                bg = 0xFF0B0D10.toInt(), card = 0xFF1A2027.toInt(),
                stroke = 0xFFFB923C.toInt(), text = 0xFFFFF7ED.toInt(),
                muted = 0xFFCBD5E1.toInt(), accent = 0xFFFB923C.toInt(),
                green = 0xFF4ADE80.toInt(), amber = 0xFFFBBF24.toInt(),
                red = 0xFFEF4444.toInt(),
                sec1 = 0xFFFB923C.toInt(), sec2 = 0xFF38BDF8.toInt(),
                sec3 = 0xFF4ADE80.toInt(), sec4 = 0xFFFBBF24.toInt(),
                fondo = "espacio", fondoLegado = ThemeManager.BG_CIRCUITS,
                esquinas = 18, opacidad = 230,
                modoOpciones = ThemeManager.OPTION_OUTLINE,
                contorno = 94, grosor = 2,
                progreso = StyleVisuals.PROGRESS_SEGMENTS,
                controles = StyleVisuals.CONTROL_SQUARE,
                menus = StyleVisuals.MENU_PANEL,
                dialogos = StyleVisuals.DIALOG_PANEL,
                superficies = StyleVisuals.SURFACE_ELEVATED
            ),
            resplandor = 0.9f, bisel = 0.95f, degradadoSuperficie = 0.95f,
            organizacion = 8
        )

    )

    fun porId(id: Int): DisenoFuturista? = lista.firstOrNull { it.id == id }

    /**
     * Lee el diseño activo guardado (0 = ninguno). Debe llamarse al
     * arrancar el proceso (Application) antes del primer frame; en
     * 2.65.141 nadie la llamaba y el diseño se perdía al salir.
     */
    @Synchronized
    fun cargar(context: Context): Int {
        if (!cargado) {
            cargado = true
            val guardado = context
                .getSharedPreferences("theme", Context.MODE_PRIVATE)
                .getInt(PREF, 0)
            _activo.value = if (porId(guardado) != null) guardado else 0
        }
        return _activo.value
    }

    fun marcarActivo(context: Context, id: Int) {
        cargado = true
        _activo.value = id
        // Commit síncrono: si la app se detiene justo después de
        // aplicar, la selección ya está en disco.
        context.getSharedPreferences("theme", Context.MODE_PRIVATE)
            .edit(commit = true) { putInt(PREF, id) }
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
    val contexto = LocalContext.current
    remember(contexto) { DisenosFuturistas.cargar(contexto) }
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
@SuppressLint("NewApi") // RuntimeShader solo se crea en API 33+; en 31-32 es null.
@Composable
fun Modifier.labSuperficieFuturista(
    palette: ThemeManager.Palette,
    shape: Shape
): Modifier {
    val diseno = disenoFuturistaActivo() ?: return this
    val acento = Color(palette.accent)
    val segundo = Color(palette.section[1])
    val tercero = Color(palette.section[2])
    val claro = diseno.id == 6 || diseno.id == 9 || diseno.id == 13
    // OMEGA 300 · motor de shaders AGSL del sistema (RuntimeShader,
    // API 33+): código de shader empaquetado en la APK y ejecutado en
    // GPU. En API < 33 se usa solo el dibujo Canvas de abajo.
    val shaderAgsl = remember(diseno.id) {
        if (Build.VERSION.SDK_INT >= 33) RuntimeShader(OMEGA_AGSL) else null
    }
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
            // 2b) Capa AGSL (GPU) con la paleta del diseño.
            if (shaderAgsl != null) {
                shaderAgsl.setFloatUniform("iResolution", size.width, size.height)
                shaderAgsl.setFloatUniform("iSeed", diseno.id.toFloat())
                shaderAgsl.setFloatUniform(
                    "iAccent", acento.red, acento.green, acento.blue, 1f
                )
                shaderAgsl.setFloatUniform(
                    "iSecond", segundo.red, segundo.green, segundo.blue, 1f
                )
                drawRect(ShaderBrush(shaderAgsl))
            }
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

                7 -> { // Órbita Solar: anillos orbitales y planetas.
                    val centro = Offset(size.width * 0.82f, size.height * 0.25f)
                    for (r in listOf(0.35f, 0.6f, 0.9f)) {
                        drawCircle(acento.copy(alpha = 0.30f), size.height * r, centro, style = Stroke(width = 2.6f))
                    }
                    drawCircle(segundo.copy(alpha = 0.75f), 9f, Offset(size.width * 0.82f, size.height * 0.25f))
                    drawCircle(Color.White.copy(alpha = 0.9f), 3.5f, Offset(size.width * 0.82f, size.height * 0.25f))
                    var semilla = 777L
                    repeat(30) {
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        val px = (semilla % 1000L) / 1000f * size.width
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        val py = (semilla % 1000L) / 1000f * size.height
                        drawCircle(acento.copy(alpha = 0.55f), 2.4f, Offset(px, py))
                    }
                }
                8 -> { // Abismo: burbujas y ondas bioluminiscentes.
                    var semilla = 888L
                    repeat(38) {
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        val px = (semilla % 1000L) / 1000f * size.width
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        val py = (semilla % 1000L) / 1000f * size.height
                        val r = 4f + (it % 5) * 4f
                        drawCircle(acento.copy(alpha = 0.35f), r, Offset(px, py), style = Stroke(width = 2f))
                        drawCircle(Color.White.copy(alpha = 0.65f), 1.8f, Offset(px - r * 0.3f, py - r * 0.3f))
                    }
                    var y = size.height * 0.2f
                    while (y < size.height) {
                        drawLine(segundo.copy(alpha = 0.20f), Offset(0f, y), Offset(size.width, y - 14f), 5f)
                        y += 34f
                    }
                }
                9 -> { // Cromo: bandas espejo horizontales.
                    var y = 0f; var i = 0
                    while (y < size.height) {
                        val alto = if (i % 3 == 0) 16f else 7f
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.75f), Color(0xFF8A97A8).copy(alpha = 0.55f), Color.White.copy(alpha = 0.65f)),
                                startY = y, endY = y + alto
                            ),
                            topLeft = Offset(0f, y),
                            size = androidx.compose.ui.geometry.Size(size.width, alto)
                        )
                        y += alto + 9f; i++
                    }
                }
                10 -> { // Plasma: manchas de energía y arcos.
                    for (k in 0..4) {
                        val cx = size.width * (0.15f + 0.18f * k)
                        drawRect(
                            Brush.radialGradient(
                                listOf((if (k % 2 == 0) acento else segundo).copy(alpha = 0.42f), Color.Transparent),
                                center = Offset(cx, size.height * (0.3f + 0.12f * (k % 3))),
                                radius = size.width * 0.30f + 1f
                            )
                        )
                    }
                    var x = -size.height
                    while (x < size.width) {
                        drawLine(acento.copy(alpha = 0.36f), Offset(x, size.height), Offset(x + size.height * 0.7f, 0f), 7f)
                        x += 64f
                    }
                }
                11 -> { // Aurora: cortinas verticales de color.
                    var x = 0f; var i = 0
                    while (x < size.width) {
                        val c = listOf(acento, segundo, tercero)[i % 3]
                        drawRect(
                            Brush.verticalGradient(
                                listOf(c.copy(alpha = 0.38f), c.copy(alpha = 0.10f), Color.Transparent)
                            ),
                            topLeft = Offset(x, 0f),
                            size = androidx.compose.ui.geometry.Size(26f, size.height)
                        )
                        x += 40f; i++
                    }
                }
                12 -> { // Mármol: vetas doradas irregulares.
                    var semilla = 1212L
                    repeat(14) {
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        var px = (semilla % 1000L) / 1000f * size.width
                        var py = 0f
                        val veta = Path(); veta.moveTo(px, py)
                        while (py < size.height) {
                            semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                            px += ((semilla % 61L) - 30L).toFloat()
                            py += size.height / 6f
                            veta.lineTo(px, py)
                        }
                        drawPath(veta, acento.copy(alpha = 0.45f), style = Stroke(width = 2.2f))
                        drawPath(veta, Color.White.copy(alpha = 0.16f), style = Stroke(width = 5f))
                    }
                }
                13 -> { // Hielo: facetas triangulares y brillo frío.
                    var x = 0f; var i = 0
                    while (x < size.width) {
                        val faceta = Path()
                        faceta.moveTo(x, size.height)
                        faceta.lineTo(x + 42f, 0f)
                        faceta.lineTo(x + 84f, size.height)
                        faceta.close()
                        drawPath(faceta, (if (i % 2 == 0) acento else segundo).copy(alpha = 0.18f))
                        drawPath(faceta, Color.White.copy(alpha = 0.45f), style = Stroke(width = 2f))
                        x += 84f; i++
                    }
                }
                14 -> { // Lava: grietas incandescentes sobre roca.
                    var semilla = 1414L
                    repeat(16) {
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        var px = (semilla % 1000L) / 1000f * size.width
                        var py = size.height
                        val grieta = Path(); grieta.moveTo(px, py)
                        while (py > 0f) {
                            semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                            px += ((semilla % 71L) - 35L).toFloat()
                            py -= size.height / 5f
                            grieta.lineTo(px, py)
                        }
                        drawPath(grieta, segundo.copy(alpha = 0.35f), style = Stroke(width = 7f))
                        drawPath(grieta, acento.copy(alpha = 0.70f), style = Stroke(width = 3f))
                        drawPath(grieta, Color(0xFFFFE082).copy(alpha = 0.85f), style = Stroke(width = 1.4f))
                    }
                }
                15 -> { // Esmeralda: facetas de gema.
                    var x = 0f; var i = 0
                    while (x < size.width) {
                        val gema = Path()
                        gema.moveTo(x + 30f, 0f); gema.lineTo(x + 60f, size.height * 0.45f)
                        gema.lineTo(x + 30f, size.height); gema.lineTo(x, size.height * 0.45f)
                        gema.close()
                        drawPath(gema, (if (i % 2 == 0) acento else segundo).copy(alpha = 0.20f))
                        drawPath(gema, Color.White.copy(alpha = 0.38f), style = Stroke(width = 2f))
                        x += 60f; i++
                    }
                }
                16 -> { // Galaxia: nebulosa y estrellas.
                    for (k in 0..3) {
                        drawRect(
                            Brush.radialGradient(
                                listOf(listOf(acento, segundo, tercero, acento)[k].copy(alpha = 0.36f), Color.Transparent),
                                center = Offset(size.width * (0.18f + 0.22f * k), size.height * (0.25f + 0.16f * (k % 3))),
                                radius = size.width * 0.42f + 1f
                            )
                        )
                    }
                    var semilla = 1616L
                    repeat(60) {
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        val px = (semilla % 1000L) / 1000f * size.width
                        semilla = (semilla * 1103515245L + 12345L) and 0x7fffffffL
                        val py = (semilla % 1000L) / 1000f * size.height
                        drawCircle(Color.White.copy(alpha = 0.85f), if (it % 7 == 0) 2.6f else 1.4f, Offset(px, py))
                    }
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

/**
 * OMEGA 300 · Modo A Visual Only. Shader AGSL empaquetado en la APK;
 * lo ejecuta el motor de shaders del sistema (RuntimeShader, API 33+)
 * en GPU. Adaptador: [labSuperficieFuturista] lo alimenta con la
 * paleta del diseño activo y en API < 33 cae al dibujo Canvas.
 */
const val OMEGA_AGSL = """
uniform float2 iResolution;
uniform float iSeed;
uniform vec4 iAccent;
uniform vec4 iSecond;
half4 main(float2 fragCoord) {
    float2 uv = fragCoord / iResolution;
    float wave = sin((uv.x * 6.0 + uv.y * 4.0 + iSeed) * 3.14159) * 0.5 + 0.5;
    float diag = clamp(uv.x * 0.6 + uv.y * 0.4, 0.0, 1.0);
    vec4 col = mix(iAccent, iSecond, diag);
    float a = 0.08 + 0.15 * wave;
    return half4(col.rgb * a, a);
}
"""
