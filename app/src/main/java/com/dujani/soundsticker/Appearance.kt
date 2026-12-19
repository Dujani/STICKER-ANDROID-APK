/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.Toast
import android.widget.EditText
import android.widget.TextView
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import androidx.compose.foundation.border
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.luminance
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Configuración tipográfica y de contornos de toda la aplicación.
 *
 * Es el único origen de verdad para el tamaño, la familia, el peso y el estilo
 * de la letra, además de la intensidad global del contorno (0–100). Se guarda
 * en DataStore para sobrevivir al cierre, a la detención forzada y al reinicio
 * del dispositivo. No hay excepciones: también el «Laboratorio de Sticker» y
 * la terminal usan la familia, el peso y los tamaños globales.
 */
data class AppTypography(
    val sizeSp: Float = UiText.FUNCTION_SP,
    val family: String = "sans-serif-medium",
    val weight: Int = 700,
    val italic: Boolean = false,
    /** 0 = normal, 1 = condensada, 2 = expandida. */
    val widthStyle: Int = 0,
    val catalogName: String = "SANS SERIF DEL SISTEMA",
    /** Tamaño base de las funciones principales (botones y accesos). */
    val functionsSp: Float = 12f,
    /** Tamaño base de las descripciones de esas funciones. */
    val descriptionsSp: Float = 10f
)

data class AppearanceState(
    val typography: AppTypography = AppTypography(),
    val outlineIntensity: Int = 70,
    /** Grosor global del contorno en dp: 0 lo desactiva, 10 es el máximo. */
    val outlineThickness: Int = 2,
    val animations: Boolean = true,
    val themeMode: Int = ThemeManager.MODE_CUSTOM,
    val favorites: Set<String> = emptySet()
)

/**
 * Estado real de una variante tipográfica (familia + peso + cursiva).
 *
 * La interfaz no inventa «descargada» por pulsar un botón: cada estado se
 * publica cuando el archivo existe, se está copiando, se verifica como TTF
 * cargable o falló. [progreso] solo avanza con bytes recibidos de la red.
 */
enum class EstadoFuente {
    DISPONIBLE,
    DESCARGANDO,
    VERIFICANDO,
    DESCARGADA,
    ERROR,
    INCOMPATIBLE
}

data class FuenteDescarga(
    val estado: EstadoFuente,
    val progreso: Float = 0f,
    val detalle: String = ""
)

private val Context.aparienciaDataStore by preferencesDataStore(name = "apariencia")

private object ClavesApariencia {
    val TAMANO = floatPreferencesKey("tamano_letra")
    val FUNCIONES = floatPreferencesKey("tamano_funciones")
    val DESCRIPCIONES = floatPreferencesKey("tamano_descripciones")
    val FAMILIA = stringPreferencesKey("familia_letra")
    val NOMBRE_CATALOGO = stringPreferencesKey("nombre_catalogo")
    val PESO = intPreferencesKey("peso_letra")
    val CURSIVA = booleanPreferencesKey("cursiva")
    val ANCHO = intPreferencesKey("ancho_letra")
    val CONTORNO = intPreferencesKey("intensidad_contorno")
    val GROSOR = intPreferencesKey("grosor_contorno")
    val ANIMACIONES = booleanPreferencesKey("animaciones")
    val TEMA = intPreferencesKey("tema")
    val FAVORITOS = stringSetPreferencesKey("tipografias_favoritas")
    val TEMA_BG = intPreferencesKey("tema_bg")
    val TEMA_CARD = intPreferencesKey("tema_card")
    val TEMA_STROKE = intPreferencesKey("tema_stroke")
    val TEMA_TEXT = intPreferencesKey("tema_text")
    val TEMA_MUTED = intPreferencesKey("tema_muted")
    val TEMA_ACCENT = intPreferencesKey("tema_accent")
    val TEMA_GREEN = intPreferencesKey("tema_green")
    val TEMA_AMBER = intPreferencesKey("tema_amber")
    val TEMA_RED = intPreferencesKey("tema_red")
    val TEMA_FONDO_ESTILO = intPreferencesKey("tema_fondo_estilo")
    val TEMA_ESQUINAS = intPreferencesKey("tema_esquinas")
    val TEMA_ESTILO_UI = intPreferencesKey("tema_estilo_ui")
    val TEMA_OPACIDAD = intPreferencesKey("tema_opacidad")
}

object AppearanceStore {

    const val FAMILIA_SISTEMA = "sans-serif-medium"
    const val TAMANO_MIN = 9f
    const val TAMANO_MAX = 24f
    const val FUNCIONES_MIN = 8f
    const val FUNCIONES_MAX = 24f
    const val FUNCIONES_DEFECTO = 12f
    const val DESCRIPCIONES_MIN = 7f
    const val DESCRIPCIONES_MAX = 20f
    const val DESCRIPCIONES_DEFECTO = 10f
    const val CONTORNO_MIN = 0
    const val CONTORNO_MAX = 100
    const val GROSOR_MIN = 0
    const val GROSOR_MAX = 10
    const val GROSOR_DEFECTO = 2

    /** Fuente por defecto, compartida para conservar la identidad de objeto. */
    @JvmField
    val FUENTE_PREDETERMINADA: Typeface =
        Typeface.create("sans-serif-medium", Typeface.BOLD)

    // 113: un solo hilo de escritura: las ediciones de tipografía y
    // contornos se aplican en el orden en que se hicieron (antes IO
    // podía reordenarlas y al reiniciar volvía un valor anterior).
    private val alcance = CoroutineScope(
        SupervisorJob() + Dispatchers.IO.limitedParallelism(1) + manejadorErroresAlcance("apariencia")
    )

    private val _errorPersistencia = MutableStateFlow<String?>(null)

    /** Error de guardado en español; null si todo se guardó. */
    val errorPersistencia: StateFlow<String?> = _errorPersistencia.asStateFlow()

    @Volatile
    private var ultimoAvisoError = 0L

    private fun avisarError(context: Context, mensaje: String) {
        _errorPersistencia.value = mensaje
        val ahora = System.currentTimeMillis()
        if (ahora - ultimoAvisoError < 5000L) return
        ultimoAvisoError = ahora
        Handler(Looper.getMainLooper()).post {
            runCatchingSeguro {
                Toast.makeText(
                    context.applicationContext, mensaje, Toast.LENGTH_LONG
                ).show()
            }
        }
    }
    private val iniciado = AtomicBoolean(false)
    private val _estado = MutableStateFlow(AppearanceState())
    val estado: StateFlow<AppearanceState> = _estado.asStateFlow()

    /**
     * Estado por variante tipográfica. Es la única fuente que consulta la
     * lista de fuentes; no se usa un booleano global que mezclaría descargas
     * simultáneas de familias distintas.
     */
    private val _fuentes = MutableStateFlow<Map<String, FuenteDescarga>>(emptyMap())
    val fuentes: StateFlow<Map<String, FuenteDescarga>> = _fuentes.asStateFlow()

    /** Variantes con una descarga viva. Evita dos escrituras al mismo archivo. */
    private val descargasEnCurso =
        java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    // 141: descargas de fuentes en su propio alcance con paralelismo
    // real (antes compartían el hilo único de persistencia y una
    // descarga lenta retenía el candado de su variante minutos).
    private val alcanceFuentes = CoroutineScope(
        SupervisorJob() + Dispatchers.IO.limitedParallelism(4) +
            manejadorErroresAlcance("fuentes")
    )
    private val esperasFuente =
        java.util.concurrent.ConcurrentHashMap<String, MutableList<(Boolean, String) -> Unit>>()

    @Volatile
    private var cargado = false

    /**
     * Carga síncrona al arrancar una actividad Views. DataStore tarda unos
     * milisegundos; hacerlo antes de construir la interfaz evita el destello
     * del tamaño predeterminado y garantiza que el primer fotograma ya use la
     * configuración persistida.
     */
    @JvmStatic
    fun cargarBloqueante(context: Context) {
        if (cargado) return
        try {
            val prefs = runBlocking { context.aparienciaDataStore.data.first() }
            aplicarPreferencias(prefs)
            sincronizarTema(context)
            asegurarFuenteBaseActual(context)
        } catch (_: Exception) {
            // Si DataStore aún no está disponible se conservan los valores por
            // defecto; la escucha reactiva los aplicará en cuanto lleguen.
        }
        iniciar(context)
    }

    @JvmStatic
    fun iniciar(context: Context) {
        if (!iniciado.compareAndSet(false, true)) return
        // Una sola lectura inicial. Los cambios posteriores se publican al
        // instante desde cada setter; una colección continua reemitía
        // instantáneas antiguas mientras había escrituras en vuelo y podía
        // revertir brevemente el tamaño o la familia que el usuario acababa
        // de elegir (carrera observable en las pruebas de escalado).
        if (cargado) return
        alcance.launch {
            // 112: reintentar la primera lectura; si falla, los defectos
            // no se dan por buenos ni se sobrescribe lo guardado (cada
            // setter solo edita sus claves).
            var intento = 0
            while (!cargado && intento < 5) {
                try {
                    aplicarPreferencias(context.aparienciaDataStore.data.first())
                } catch (_: Exception) {
                    intento++
                    if (intento < 5) delay(400L * intento)
                }
            }
            if (!cargado) {
                iniciado.set(false)
                avisarError(
                    context,
                    "No se pudieron leer la tipografía y los contornos " +
                        "guardados; se reintentará al volver."
                )
            }
        }
    }

    private fun aplicarPreferencias(prefs: androidx.datastore.preferences.core.Preferences) {
        val typography = AppTypography(
            sizeSp = (prefs[ClavesApariencia.TAMANO] ?: UiText.FUNCTION_SP)
                .coerceIn(TAMANO_MIN, TAMANO_MAX),
            family = prefs[ClavesApariencia.FAMILIA] ?: FAMILIA_SISTEMA,
            weight = (prefs[ClavesApariencia.PESO] ?: 700).coerceIn(100, 900),
            italic = prefs[ClavesApariencia.CURSIVA] ?: false,
            widthStyle = (prefs[ClavesApariencia.ANCHO] ?: 0).coerceIn(0, 2),
            catalogName = prefs[ClavesApariencia.NOMBRE_CATALOGO] ?: "SANS SERIF DEL SISTEMA",
            functionsSp = (prefs[ClavesApariencia.FUNCIONES] ?: FUNCIONES_DEFECTO)
                .coerceIn(FUNCIONES_MIN, FUNCIONES_MAX),
            descriptionsSp = (prefs[ClavesApariencia.DESCRIPCIONES] ?: DESCRIPCIONES_DEFECTO)
                .coerceIn(DESCRIPCIONES_MIN, DESCRIPCIONES_MAX)
        )
        _estado.value = AppearanceState(
            typography = typography,
            outlineIntensity = (prefs[ClavesApariencia.CONTORNO] ?: 70)
                .coerceIn(CONTORNO_MIN, CONTORNO_MAX),
            outlineThickness = (prefs[ClavesApariencia.GROSOR] ?: GROSOR_DEFECTO)
                .coerceIn(GROSOR_MIN, GROSOR_MAX),
            animations = prefs[ClavesApariencia.ANIMACIONES] ?: true,
            themeMode = prefs[ClavesApariencia.TEMA] ?: ThemeManager.MODE_CUSTOM,
            favorites = prefs[ClavesApariencia.FAVORITOS] ?: emptySet()
        )
        cargado = true
    }

    private fun sincronizarTema(context: Context) {
        val actual = ThemeManager.getMode(context)
        if (actual != _estado.value.themeMode) {
            _estado.value = _estado.value.copy(themeMode = actual)
            alcance.launch {
                context.aparienciaDataStore.edit { it[ClavesApariencia.TEMA] = actual }
            }
        }
    }

    /**
     * Copia a DataStore el identificador, los colores y los parámetros del
     * tema activo. ThemeManager sigue siendo la fuente para pintar, pero el
     * tema completo queda persistido también en DataStore, de modo que
     * sobrevive al cierre, a la detención forzada y al reinicio.
     */
    @JvmStatic
    fun guardarTema(context: Context) {
        val palette = ThemeManager.load(context)
        val modo = ThemeManager.getMode(context)
        _estado.value = _estado.value.copy(themeMode = modo)
        guardar(context) { prefs ->
            prefs[ClavesApariencia.TEMA] = modo
            prefs[ClavesApariencia.TEMA_BG] = palette.bg
            prefs[ClavesApariencia.TEMA_CARD] = palette.card
            prefs[ClavesApariencia.TEMA_STROKE] = palette.stroke
            prefs[ClavesApariencia.TEMA_TEXT] = palette.text
            prefs[ClavesApariencia.TEMA_MUTED] = palette.muted
            prefs[ClavesApariencia.TEMA_ACCENT] = palette.accent
            prefs[ClavesApariencia.TEMA_GREEN] = palette.green
            prefs[ClavesApariencia.TEMA_AMBER] = palette.amber
            prefs[ClavesApariencia.TEMA_RED] = palette.red
            prefs[ClavesApariencia.TEMA_FONDO_ESTILO] =
                ThemeManager.getBackgroundStyle(context)
            prefs[ClavesApariencia.TEMA_ESQUINAS] =
                ThemeManager.getCornerPercent(context)
            prefs[ClavesApariencia.TEMA_ESTILO_UI] =
                ThemeManager.getUiStyle(context)
            prefs[ClavesApariencia.TEMA_OPACIDAD] =
                ThemeManager.getCardOpacity(context)
        }
    }

    /**
     * Instantánea del tema tal como quedó en DataStore. La usan las pruebas y
     * el diagnóstico para demostrar que colores, fondo, esquinas y estilo de
     * interfaz sobreviven sin depender de la memoria del proceso.
     */
    @JvmStatic
    fun temaPersistido(context: Context): Map<String, Int> = try {
        val prefs = runBlocking { context.aparienciaDataStore.data.first() }
        mapOf(
            "modo" to (prefs[ClavesApariencia.TEMA] ?: -1),
            "bg" to (prefs[ClavesApariencia.TEMA_BG] ?: 0),
            "card" to (prefs[ClavesApariencia.TEMA_CARD] ?: 0),
            "stroke" to (prefs[ClavesApariencia.TEMA_STROKE] ?: 0),
            "text" to (prefs[ClavesApariencia.TEMA_TEXT] ?: 0),
            "muted" to (prefs[ClavesApariencia.TEMA_MUTED] ?: 0),
            "accent" to (prefs[ClavesApariencia.TEMA_ACCENT] ?: 0),
            "verde" to (prefs[ClavesApariencia.TEMA_GREEN] ?: 0),
            "ambar" to (prefs[ClavesApariencia.TEMA_AMBER] ?: 0),
            "rojo" to (prefs[ClavesApariencia.TEMA_RED] ?: 0),
            "fondo" to (prefs[ClavesApariencia.TEMA_FONDO_ESTILO] ?: -1),
            "esquinas" to (prefs[ClavesApariencia.TEMA_ESQUINAS] ?: -1),
            "estilo" to (prefs[ClavesApariencia.TEMA_ESTILO_UI] ?: -1),
            "opacidad" to (prefs[ClavesApariencia.TEMA_OPACIDAD] ?: -1)
        )
    } catch (_: Exception) {
        emptyMap()
    }

    @JvmStatic
    fun actual(): AppearanceState = _estado.value

    /**
     * Lee la copia persistida en DataStore, sin depender del estado en
     * memoria. Sirve para comprobar que la configuración sobrevive al cierre
     * y al reinicio del dispositivo.
     */
    @JvmStatic
    fun leerPersistido(context: Context): AppearanceState = try {
        val prefs = runBlocking { context.aparienciaDataStore.data.first() }
        AppearanceState(
            typography = AppTypography(
                sizeSp = (prefs[ClavesApariencia.TAMANO] ?: UiText.FUNCTION_SP)
                    .coerceIn(TAMANO_MIN, TAMANO_MAX),
                family = prefs[ClavesApariencia.FAMILIA] ?: FAMILIA_SISTEMA,
                weight = (prefs[ClavesApariencia.PESO] ?: 700).coerceIn(100, 900),
                italic = prefs[ClavesApariencia.CURSIVA] ?: false,
                widthStyle = (prefs[ClavesApariencia.ANCHO] ?: 0).coerceIn(0, 2),
                catalogName = prefs[ClavesApariencia.NOMBRE_CATALOGO]
                    ?: "SANS SERIF DEL SISTEMA",
                functionsSp = (prefs[ClavesApariencia.FUNCIONES] ?: FUNCIONES_DEFECTO)
                    .coerceIn(FUNCIONES_MIN, FUNCIONES_MAX),
                descriptionsSp = (prefs[ClavesApariencia.DESCRIPCIONES]
                    ?: DESCRIPCIONES_DEFECTO)
                    .coerceIn(DESCRIPCIONES_MIN, DESCRIPCIONES_MAX)
            ),
            outlineIntensity = (prefs[ClavesApariencia.CONTORNO] ?: 70)
                .coerceIn(CONTORNO_MIN, CONTORNO_MAX),
            outlineThickness = (prefs[ClavesApariencia.GROSOR] ?: GROSOR_DEFECTO)
                .coerceIn(GROSOR_MIN, GROSOR_MAX),
            animations = prefs[ClavesApariencia.ANIMACIONES] ?: true,
            themeMode = prefs[ClavesApariencia.TEMA] ?: ThemeManager.MODE_CUSTOM,
            favorites = prefs[ClavesApariencia.FAVORITOS] ?: emptySet()
        )
    } catch (_: Exception) {
        _estado.value
    }

    @JvmStatic
    fun tipografia(): AppTypography = _estado.value.typography

    @JvmStatic
    fun tamanoSp(): Float = _estado.value.typography.sizeSp

    @JvmStatic
    fun funcionesSp(): Float = _estado.value.typography.functionsSp

    @JvmStatic
    fun descripcionesSp(): Float = _estado.value.typography.descriptionsSp

    /**
     * Factor único del control global (12 sp = 1.0). Los tamaños de funciones
     * y descripciones son bases sobre esta misma escala.
     */
    @JvmStatic
    fun factorGlobal(): Float = (tamanoSp() / UiText.FUNCTION_SP).coerceIn(
        TAMANO_MIN / UiText.FUNCTION_SP, TAMANO_MAX / UiText.FUNCTION_SP
    )

    @JvmStatic
    fun intensidadContorno(): Int = _estado.value.outlineIntensity

    /** Grosor global del contorno en dp (0–10). */
    @JvmStatic
    fun grosorContorno(): Int = _estado.value.outlineThickness

    /** Escala horizontal de la variante condensada/expandida vigente. */
    @JvmStatic
    fun anchoTexto(): Float = factorAncho(_estado.value.typography.widthStyle)

    /** 0 = contorno completamente invisible; 1 = intensidad máxima. */
    @JvmStatic
    fun factorContorno(): Float = _estado.value.outlineIntensity / 100f

    @JvmStatic
    fun setTamano(context: Context, sp: Float) {
        val valor = sp.coerceIn(TAMANO_MIN, TAMANO_MAX)
        _estado.value = _estado.value.copy(
            typography = _estado.value.typography.copy(sizeSp = valor)
        )
        guardar(context) { it[ClavesApariencia.TAMANO] = valor }
    }

    @JvmStatic
    fun setFunciones(context: Context, sp: Float) {
        val valor = sp.coerceIn(FUNCIONES_MIN, FUNCIONES_MAX)
        _estado.value = _estado.value.copy(
            typography = _estado.value.typography.copy(functionsSp = valor)
        )
        guardar(context) { it[ClavesApariencia.FUNCIONES] = valor }
    }

    @JvmStatic
    fun setDescripciones(context: Context, sp: Float) {
        val valor = sp.coerceIn(DESCRIPCIONES_MIN, DESCRIPCIONES_MAX)
        _estado.value = _estado.value.copy(
            typography = _estado.value.typography.copy(descriptionsSp = valor)
        )
        guardar(context) { it[ClavesApariencia.DESCRIPCIONES] = valor }
    }

    @JvmStatic
    fun setContorno(context: Context, intensidad: Int) {
        val valor = intensidad.coerceIn(CONTORNO_MIN, CONTORNO_MAX)
        _estado.value = _estado.value.copy(outlineIntensity = valor)
        guardar(context) { it[ClavesApariencia.CONTORNO] = valor }
    }

    @JvmStatic
    fun setGrosor(context: Context, grosor: Int) {
        val valor = grosor.coerceIn(GROSOR_MIN, GROSOR_MAX)
        _estado.value = _estado.value.copy(outlineThickness = valor)
        guardar(context) { it[ClavesApariencia.GROSOR] = valor }
    }

    @JvmStatic
    fun setTema(context: Context, modo: Int) {
        _estado.value = _estado.value.copy(themeMode = modo)
        guardar(context) { it[ClavesApariencia.TEMA] = modo }
    }

    @JvmStatic
    fun setAnimaciones(context: Context, activas: Boolean) {
        _estado.value = _estado.value.copy(animations = activas)
        guardar(context) { it[ClavesApariencia.ANIMACIONES] = activas }
    }

    @JvmStatic
    fun setTipografia(context: Context, typography: AppTypography) {
        val normalizada = typography.copy(
            sizeSp = typography.sizeSp.coerceIn(TAMANO_MIN, TAMANO_MAX),
            weight = typography.weight.coerceIn(100, 900),
            functionsSp = typography.functionsSp.coerceIn(FUNCIONES_MIN, FUNCIONES_MAX),
            descriptionsSp = typography.descriptionsSp
                .coerceIn(DESCRIPCIONES_MIN, DESCRIPCIONES_MAX)
        )
        _estado.value = _estado.value.copy(typography = normalizada)
        guardar(context) {
            it[ClavesApariencia.TAMANO] = normalizada.sizeSp
            it[ClavesApariencia.FAMILIA] = normalizada.family
            it[ClavesApariencia.NOMBRE_CATALOGO] = normalizada.catalogName
            it[ClavesApariencia.PESO] = normalizada.weight
            it[ClavesApariencia.CURSIVA] = normalizada.italic
            it[ClavesApariencia.ANCHO] = normalizada.widthStyle
            it[ClavesApariencia.FUNCIONES] = normalizada.functionsSp
            it[ClavesApariencia.DESCRIPCIONES] = normalizada.descriptionsSp
        }
    }

    @JvmStatic
    fun alternarFavorito(context: Context, family: String): Boolean {
        val actuales = _estado.value.favorites.toMutableSet()
        val activo = if (!actuales.add(family)) {
            actuales.remove(family)
            false
        } else true
        _estado.value = _estado.value.copy(favorites = actuales)
        guardar(context) { it[ClavesApariencia.FAVORITOS] = actuales }
        return activo
    }

    @Volatile
    private var trabajoGuardado: Job? = null

    /** Espera a que el último guardado llegue a disco (migraciones). */
    fun esperarPersistencia() {
        val trabajo = trabajoGuardado
        if (trabajo != null) runCatchingSeguro { runBlocking { trabajo.join() } }
    }

    private fun guardar(
        context: Context,
        transformacion: (androidx.datastore.preferences.core.MutablePreferences) -> Unit
    ) {
        trabajoGuardado = alcance.launch {
            // 113: en orden (hilo único) y con reintento + error visible;
            // nunca silencioso.
            var ultimoFallo: Exception? = null
            repeat(3) { intento ->
                try {
                    context.aparienciaDataStore.edit(transformacion)
                    _errorPersistencia.value = null
                    return@launch
                } catch (e: Exception) {
                    ultimoFallo = e
                    if (intento < 2) delay(300L * (intento + 1))
                }
            }
            avisarError(
                context,
                "No se pudo guardar la tipografía o el contorno; el " +
                    "cambio se mantiene en pantalla. (" +
                    (ultimoFallo?.message ?: "error de escritura") + ")"
            )
        }
    }

    /** Tamaño original de cada vista para escalar sin acumular al repetir. */
    private val basesEscala = java.util.WeakHashMap<View, Float>()

    /**
     * Escala proporcionalmente todos los textos de una pantalla Views.
     *
     * Conserva la jerarquía original (títulos, etiquetas, cuerpo) y aplica el
     * control global como un factor: 12 sp = 1.0. Se guarda el tamaño base de
     * cada vista para que llamar de nuevo no multiplique dos veces. No hay
     * subárboles excluidos: el Laboratorio y la terminal también se escalan.
     */
    @JvmStatic
    fun escalar(raiz: View?) {
        if (raiz == null) return
        // Una sola resolución de la familia por recorrido: evita reconstruir
        // la fuente en cada vista y garantiza exactamente el mismo Typeface.
        escalarInterno(
            raiz, factorGlobal(), fuenteActual(raiz.context), anchoTexto(),
            sintesisActual(raiz.context)
        )
    }

    /** Color de contorno global con la intensidad aplicada, o 0 si está apagado. */
    private fun colorContornoGlobal(base: Int): Int {
        val factor = factorContorno()
        if (factor <= 0.001f || grosorContorno() <= 0) return 0
        val alfa = ((android.graphics.Color.alpha(base) *
            factor).toInt()).coerceIn(0, 255)
        return (base and 0x00FFFFFF) or (alfa shl 24)
    }

    private fun anchoContornoPx(densidad: Float): Float =
        if (factorContorno() <= 0.001f || grosorContorno() <= 0) 0f
        else grosorContorno() * densidad

    /**
     * Deslizador Java fino: pista de 7 dp y círculo de 10 dp (mitad que los
     * controles anteriores de Temas), con el contorno global en pista y
     * círculo. El área táctil la mantiene el padding ya aplicado.
     */
    private fun aplicarDeslizadorFino(barra: android.widget.SeekBar) {
        val contexto = barra.context
        val densidad = contexto.resources.displayMetrics.density
        val paleta = ThemeManager.load(contexto)
        val contorno = colorContornoGlobal(paleta.accent)
        val ancho = anchoContornoPx(densidad)
        barra.progressDrawable = StyleProgressDrawable(
            StyleVisuals.PROGRESS_LINE,
            (paleta.accent and 0x00FFFFFF) or 0x8C000000.toInt(),
            (paleta.stroke and 0x00FFFFFF) or 0x4D000000,
            densidad,
            contorno,
            ancho,
            // Pista de 7 dp centrada: el circulo de 10 dp queda sobre su eje.
            7f * densidad
        )
        barra.progress = barra.progress
        val circulo = android.graphics.drawable.GradientDrawable()
        circulo.shape = android.graphics.drawable.GradientDrawable.OVAL
        circulo.setColor(paleta.accent)
        circulo.setSize((10 * densidad).toInt(), (10 * densidad).toInt())
        if (ancho > 0f) circulo.setStroke(ancho.toInt(), contorno)
        barra.thumb = circulo
        barra.thumbOffset = (5 * densidad).toInt()
        barra.splitTrack = false
    }

    /**
     * Interruptor Java fino: 16 dp de grosor y círculo de 12 dp (mitad),
     * contorno global en pista y círculo, toque mínimo de 40 dp de alto.
     */
    private fun aplicarInterruptorFino(interruptor: android.widget.Switch) {
        val contexto = interruptor.context
        val densidad = contexto.resources.displayMetrics.density
        val paleta = ThemeManager.load(contexto)
        val contorno = colorContornoGlobal(paleta.accent)
        val ancho = anchoContornoPx(densidad)
        fun pista(color: Int, borde: Int): android.graphics.drawable.GradientDrawable {
            val d = android.graphics.drawable.GradientDrawable()
            d.shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            d.cornerRadius = 8 * densidad
            d.setColor(color)
            d.setSize((44 * densidad).toInt(), (16 * densidad).toInt())
            if (ancho > 0f) d.setStroke(ancho.toInt(), borde)
            return d
        }
        val pistas = android.graphics.drawable.StateListDrawable()
        pistas.addState(
            intArrayOf(android.R.attr.state_checked),
            pista(
                (paleta.accent and 0x00FFFFFF) or 0x59000000,
                contorno
            )
        )
        pistas.addState(
            intArrayOf(),
            pista(
                (paleta.stroke and 0x00FFFFFF) or 0x4D000000,
                colorContornoGlobal(paleta.stroke)
            )
        )
        interruptor.trackDrawable = pistas
        fun circulo(color: Int): android.graphics.drawable.GradientDrawable {
            val d = android.graphics.drawable.GradientDrawable()
            d.shape = android.graphics.drawable.GradientDrawable.OVAL
            d.setColor(color)
            d.setSize((12 * densidad).toInt(), (12 * densidad).toInt())
            if (ancho > 0f) d.setStroke(ancho.toInt(), contorno)
            return d
        }
        val circulos = android.graphics.drawable.StateListDrawable()
        circulos.addState(
            intArrayOf(android.R.attr.state_checked), circulo(paleta.accent)
        )
        circulos.addState(intArrayOf(), circulo(paleta.muted))
        interruptor.thumbDrawable = circulos
        interruptor.switchMinWidth = (44 * densidad).toInt()
        interruptor.showText = false
        interruptor.minHeight = (40 * densidad).toInt()
    }

    /**
     * Barra de progreso Java fina: mitad de alto y contorno global. El
     * indicador circular se escala a la mitad (trazo y tamaño).
     */
    private fun aplicarProgresoFino(barra: android.widget.ProgressBar) {
        val contexto = barra.context
        val densidad = contexto.resources.displayMetrics.density
        val paleta = ThemeManager.load(contexto)
        if (barra.isIndeterminate) {
            barra.indeterminateDrawable?.setColorFilter(
                paleta.accent, android.graphics.PorterDuff.Mode.SRC_IN
            )
            barra.scaleX = 0.5f
            barra.scaleY = 0.5f
            return
        }
        val modo = (barra.progressDrawable as? StyleProgressDrawable)?.mode
            ?: StyleVisuals.PROGRESS_LINE
        val progreso = barra.progress
        barra.progressDrawable = StyleProgressDrawable(
            modo,
            (paleta.accent and 0x00FFFFFF) or 0xD9000000.toInt(),
            (paleta.stroke and 0x00FFFFFF) or 0x59000000,
            densidad,
            colorContornoGlobal(paleta.accent),
            anchoContornoPx(densidad)
        )
        barra.progress = progreso
        if (barra.tag != "controlFino") {
            barra.tag = "controlFino"
            val lp = barra.layoutParams
            if (lp != null) {
                lp.height = if (lp.height > 0) {
                    (lp.height / 2).coerceAtLeast((3 * densidad).toInt())
                } else {
                    (3 * densidad).toInt()
                }
                barra.layoutParams = lp
            }
        }
    }

    private fun escalarInterno(
        vista: View?,
        factor: Float,
        tipo: Typeface,
        ancho: Float,
        sintesis: SintesisActual
    ) {
        if (vista == null) return
        if (vista is TextView) {
            val densidad = vista.context.resources.displayMetrics.scaledDensity
            val tamanoFinal = when (vista.tag) {
                // Las funciones principales comparten una única base y las
                // descripciones otra; ambas se multiplican por la escala
                // global para que los tres controles convivan sin conflicto.
                UiText.FUNCION -> funcionesSp() * factor
                UiText.DESCRIPCION -> descripcionesSp() * factor
                else -> {
                    val baseSp = basesEscala.getOrPut(vista) {
                        if (densidad > 0f) vista.textSize / densidad else UiText.FUNCTION_SP
                    }
                    baseSp * factor
                }
            }
            vista.setTextSize(TypedValue.COMPLEX_UNIT_SP, tamanoFinal)
            vista.typeface = tipo
            // Negrita/cursiva sintéticas cuando la familia no trae la
            // variante real: el peso y el estilo elegidos se aplican
            // siempre, también en las vistas Java heredadas.
            vista.paint.isFakeBoldText = sintesis.negritaSintetica
            vista.paint.textSkewX = sintesis.inclinacion
            // La variante condensada/expandida también llega a todas las
            // vistas heredadas, igual que la familia y el tamaño.
            vista.setTextScaleX(ancho)
        }
        // Tamaño de controles (compacto/normal/amplio) en las vistas Java:
        // la misma fórmula que Compose/MIUIX, aplicada al recorrer el árbol.
        // Los botones de icono (×, ▶…) conservan su tamaño propio.
        val densidadVista = vista.context.resources.displayMetrics.density
        fun altoControl(base: Int): Int =
            (StyleConfigStore.controlHeightDp(vista.context, base) *
                densidadVista).toInt()
        when (vista) {
            is android.widget.Button ->
                if ((vista.text?.length ?: 0) > 2) {
                    vista.minHeight = altoControl(46)
                }
            is android.widget.CompoundButton ->
                vista.minHeight = altoControl(40)
            is android.widget.EditText ->
                vista.minHeight = altoControl(46)
            is TextView ->
                // Filas/opciones pulsables de texto (volver, cerrar, menús).
                if (vista.isClickable && (vista.text?.length ?: 0) > 2) {
                    vista.minHeight = altoControl(40)
                }
            is android.widget.SeekBar -> {
                val extra = ((StyleConfigStore.factorControles(vista.context) - 1f) *
                    14f * densidadVista).toInt()
                vista.setPadding(
                    vista.paddingLeft,
                    (8 * densidadVista).toInt() + extra,
                    vista.paddingRight,
                    (8 * densidadVista).toInt() + extra
                )
                aplicarDeslizadorFino(vista)
            }
            is android.widget.Switch -> aplicarInterruptorFino(vista)
            is android.widget.ProgressBar -> aplicarProgresoFino(vista)
        }
        if (vista is ViewGroup) {
            for (i in 0 until vista.childCount) {
                escalarInterno(vista.getChildAt(i), factor, tipo, ancho, sintesis)
            }
        }
    }

    /**
     * Alias del mismo motor de escalado. No existe una segunda ruta: cualquier
     * pantalla, diálogo o vista heredada que pida «aplicar» recibe exactamente
     * la configuración global vigente, incluido el Laboratorio.
     */
    @JvmStatic
    fun aplicar(raiz: View?) = escalar(raiz)

    /** Último Typeface construido y la clave que lo identifica. */
    private var fuenteClave: String? = null
    private var fuenteValor: Typeface? = null

    /**
     * Typeface activo con la familia, el peso y la cursiva persistidos.
     *
     * Se memoriza la última combinación: una pantalla con decenas de botones
     * no reconstruye el mismo archivo TTF una vez por vista. La clave incluye
     * familia, peso, cursiva y carpeta de archivos; al descargar una variante
     * se invalida explícitamente.
     */
    @JvmStatic
    @Synchronized
    fun fuenteActual(context: Context?): Typeface {
        val typography = _estado.value.typography
        val clave = typography.family + "|" + typography.weight + "|" +
            typography.italic + "|" + (context?.filesDir?.absolutePath ?: "")
        val memorizada = fuenteValor
        if (memorizada != null && fuenteClave == clave) return memorizada
        val creada = crearFuenteActual(context, typography)
        fuenteClave = clave
        fuenteValor = creada
        return creada
    }

    @JvmStatic
    @Synchronized
    fun invalidarFuenteCache() {
        fuenteClave = null
        fuenteValor = null
    }

    private fun crearFuenteActual(context: Context?, typography: AppTypography): Typeface {
        if (typography.family == FAMILIA_SISTEMA &&
            typography.weight == 700 && !typography.italic
        ) {
            return FUENTE_PREDETERMINADA
        }
        val estilo = estiloTypeface(typography.weight, typography.italic)
        if (esFamiliaSistema(typography.family)) {
            // Peso exacto pedido sobre la familia del sistema: si es
            // variable se aplica el eje wght/ital; si no, Android elige la
            // variante real más cercana y marca el estilo para la síntesis.
            return try {
                Typeface.create(
                    Typeface.create(typography.family, Typeface.NORMAL),
                    typography.weight.coerceIn(100, 900),
                    typography.italic
                )
            } catch (_: RuntimeException) {
                Typeface.create(typography.family, estilo)
            }
        }
        // Base real más cercana ya descargada (no necesariamente la variante
        // exacta pedida): sobre ella actúan el eje variable si el archivo lo
        // trae y, si es estático, la negrita/inclinación sintéticas que
        // aplica sintesisActual() en cada vista.
        val base = fuenteBase(context, typography)
        if (base != null) {
            return try {
                Typeface.Builder(base.archivo)
                    .setWeight(typography.weight.coerceIn(100, 900))
                    .setItalic(typography.italic)
                    .build() ?: Typeface.create(typography.family, estilo)
            } catch (_: RuntimeException) {
                Typeface.create(typography.family, estilo)
            }
        }
        // La fuente elegida aún no está descargada: se usa una familia del
        // sistema como respaldo visible hasta que la descarga termine.
        return FUENTE_PREDETERMINADA
    }

    /** Archivo base real de la familia y la variante que ese archivo trae. */
    data class FuenteBase(
        val archivo: File,
        val peso: Int,
        val cursiva: Boolean,
        val variable: Boolean
    )

    /**
     * Mejor archivo descargado de la familia para aplicar lo pedido: la
     * variante exacta si existe y, si no, la real más cercana sobre la que
     * sintetizar. Null si la familia aún no tiene ningún archivo descargado.
     */
    @JvmStatic
    fun fuenteBase(context: Context?, typography: AppTypography): FuenteBase? {
        if (context == null || esFamiliaSistema(typography.family)) return null
        val dir = File(context.filesDir, "fuentes")
        val archivos = dir.listFiles() ?: return null
        val prefijo = nombreFamiliaArchivo(typography.family) + "_"
        val patron = Regex("^" + Regex.escape(prefijo) + "(\\d+)_(i|n)_w\\.ttf$")
        val candidatas = archivos.mapNotNull { archivo ->
            if (!archivo.isFile || archivo.length() <= 0) return@mapNotNull null
            val coincidencia = patron.matchEntire(archivo.name)
                ?: return@mapNotNull null
            val variante = SintesisTipografica.Variante(
                peso = coincidencia.groupValues[1].toInt(),
                cursiva = coincidencia.groupValues[2] == "i"
            )
            variante to archivo
        }
        val elegida = SintesisTipografica.elegirDescargada(
            candidatas.map { it.first }, typography.weight, typography.italic
        ) ?: return null
        val archivo = candidatas.first { it.first == elegida }.second
        return FuenteBase(
            archivo = archivo,
            peso = elegida.peso,
            cursiva = elegida.cursiva,
            variable = esFuenteVariable(archivo)
        )
    }

    /** Síntesis que hay que aplicar sobre la base para la elección vigente. */
    data class SintesisActual(
        val negritaSintetica: Boolean,
        val inclinacion: Float
    )

    /**
     * Negrita e inclinación sintéticas de la elección vigente. Con fuente
     * variable el eje ya da el peso/estilo exactos y no se sintetiza nada;
     * con familia del sistema las variantes reales existen. Solo la base
     * estática descargada necesita síntesis.
     */
    @JvmStatic
    fun sintesisActual(context: Context?): SintesisActual {
        val typography = _estado.value.typography
        val base = fuenteBase(context, typography)
            ?: return SintesisActual(false, 0f)
        if (base.variable) return SintesisActual(false, 0f)
        return SintesisActual(
            negritaSintetica = SintesisTipografica.negritaSintetica(
                base.peso, typography.weight
            ),
            inclinacion = SintesisTipografica.inclinacionSintetica(
                base.cursiva, typography.italic
            )
        )
    }

    /** Aplica la síntesis vigente a una vista de texto Java suelta. */
    @JvmStatic
    fun aplicarSintesis(vista: TextView?) {
        if (vista == null) return
        val sintesis = sintesisActual(vista.context)
        vista.paint.isFakeBoldText = sintesis.negritaSintetica
        vista.paint.textSkewX = sintesis.inclinacion
    }

    /**
     * Garantiza que la variante base real de la elección vigente esté
     * descargada (la exacta si la familia la ofrece; si no, la más cercana
     * sobre la que sintetizar). Se llama al abrir la app y al cambiar de
     * familia, peso o estilo: la elección guardada se reaplica sola.
     */
    @JvmStatic
    fun asegurarFuenteBase(
        context: Context,
        info: FontFamilyInfo?,
        pesoPedido: Int,
        cursivaPedida: Boolean,
        alFallar: ((String) -> Unit)? = null
    ) {
        if (info == null || esFamiliaSistema(info.family)) return
        val base = SintesisTipografica.varianteBase(
            info.weights, info.italics, pesoPedido, cursivaPedida
        )
        if (tieneFuenteDescargada(context, info.family, base.peso, base.cursiva)) {
            return
        }
        descargarFuente(context, info.family, base.peso, base.cursiva) { ok, motivo ->
            if (!ok) alFallar?.invoke(motivo)
        }
    }

    private var baseAseguradaPara: String? = null

    /** Reaplica al abrir: si falta la base de la elección guardada, se baja. */
    @JvmStatic
    @Synchronized
    fun asegurarFuenteBaseActual(context: Context) {
        val typography = _estado.value.typography
        if (esFamiliaSistema(typography.family)) return
        if (fuenteBase(context, typography) != null) return
        val clave = typography.family + "|" + typography.weight + "|" +
            typography.italic
        if (baseAseguradaPara == clave) return
        baseAseguradaPara = clave
        val info = Catalogo.cargar(context)
            .firstOrNull { it.family == typography.family } ?: return
        asegurarFuenteBase(context, info, typography.weight, typography.italic)
    }

    /**
     * ¿El archivo trae tabla `fvar` (fuente variable)? Se lee el directorio
     * de tablas sfnt; en una colección (ttc) se sigue el primer desplazamiento.
     */
    private fun esFuenteVariable(archivo: File): Boolean {
        return try {
            java.io.RandomAccessFile(archivo, "r").use { raf ->
                fun u32(posicion: Long): Long {
                    raf.seek(posicion)
                    return ((raf.read().toLong() and 0xFF) shl 24) or
                        ((raf.read().toLong() and 0xFF) shl 16) or
                        ((raf.read().toLong() and 0xFF) shl 8) or
                        (raf.read().toLong() and 0xFF)
                }
                fun u16(posicion: Long): Int {
                    raf.seek(posicion)
                    return ((raf.read() and 0xFF) shl 8) or (raf.read() and 0xFF)
                }
                var base = 0L
                if (u32(0) == 0x74746366L) { // 'ttcf'
                    base = u32(12)
                }
                val tablas = u16(base + 4)
                if (tablas <= 0 || tablas > 256) return false
                for (i in 0 until tablas) {
                    if (u32(base + 12 + i * 16L) == 0x66766172L) { // 'fvar'
                        return true
                    }
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun estiloTypeface(weight: Int, italic: Boolean): Int {
        val base = when {
            weight >= 700 -> Typeface.BOLD
            weight >= 600 -> Typeface.BOLD
            else -> Typeface.NORMAL
        }
        return if (italic) base or Typeface.ITALIC else base
    }

    @JvmStatic
    fun esFamiliaSistema(family: String): Boolean {
        val f = family.lowercase(Locale.US)
        return f.startsWith("sans-serif") || f == "serif" || f == "monospace" ||
            f == "casual" || f == "cursive"
    }

    @JvmStatic
    fun archivoFuente(context: Context?, family: String, weight: Int, italic: Boolean): File? {
        if (context == null) return null
        val dir = File(context.filesDir, "fuentes")
        if (!dir.isDirectory && !dir.mkdirs()) return null
        return File(dir, claveFuente(family, weight, italic) + "_w.ttf")
    }

    @JvmStatic
    fun tieneFuenteDescargada(context: Context?, family: String, weight: Int, italic: Boolean): Boolean {
        val file = archivoFuente(context, family, weight, italic)
        return file != null && file.isFile && file.length() > 0
    }

    private fun nombreFamiliaArchivo(family: String): String =
        family.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "fuente" }

    private fun claveFuente(family: String, weight: Int, italic: Boolean): String =
        "${nombreFamiliaArchivo(family)}_${weight}_${if (italic) "i" else "n"}"


    /** Clave estable de una variante, para consultar [fuentes] desde Compose. */
    @JvmStatic
    fun claveVariante(family: String, weight: Int, italic: Boolean): String =
        claveFuente(family, weight, italic)

    private fun publicarFuente(clave: String, valor: FuenteDescarga) {
        _fuentes.value = _fuentes.value.toMutableMap().apply { put(clave, valor) }
    }

    /**
     * Estado real de la variante sin fingir nada: un archivo en disco es
     * DESCARGADA aunque el proceso se haya reiniciado; una descarga viva
     * conserva su progreso; un fallo conserva ERROR/INCOMPATIBLE con reintento.
     */
    @JvmStatic
    fun estadoFuente(
        context: Context?,
        family: String,
        weight: Int,
        italic: Boolean
    ): FuenteDescarga {
        val clave = claveVariante(family, weight, italic)
        val enMemoria = _fuentes.value[clave]
        if (enMemoria != null &&
            (enMemoria.estado == EstadoFuente.DESCARGANDO ||
                enMemoria.estado == EstadoFuente.VERIFICANDO)
        ) return enMemoria
        // Un archivo válido en disco manda sobre un ERROR/INCOMPATIBLE
        // viejo en memoria (p. ej. tras descargar una variante alternativa).
        if (!esFamiliaSistema(family) &&
            tieneFuenteDescargada(context, family, weight, italic)
        ) return FuenteDescarga(EstadoFuente.DESCARGADA, 1f)
        enMemoria?.let { return it }
        return when {
            esFamiliaSistema(family) -> FuenteDescarga(EstadoFuente.DISPONIBLE)
            tieneFuenteDescargada(context, family, weight, italic) ->
                FuenteDescarga(EstadoFuente.DESCARGADA, 1f)
            else -> FuenteDescarga(EstadoFuente.DISPONIBLE)
        }
    }

    private data class ResultadoDescarga(
        val ok: Boolean,
        val mensaje: String,
        val incompatible: Boolean = false,
        val pesoReal: Int = 0,
        val cursivaReal: Boolean = false
    )

    /**
     * Descarga la variante TTF real desde Google Fonts y la deja en caché.
     *
     * · Publica DESCARGANDO con el progreso real de bytes (no simulado).
     * · Antes de aceptar el archivo comprueba la firma TTF y que
     *   [Typeface.Builder] pueda cargarlo; si no, INCOMPATIBLE.
     * · Usa un temporal único y rechaza descargas simultáneas de la misma
     *   variante para no corromper el archivo destino.
     * · Al terminar invalida la caché del Typeface; la fuente queda disponible
     *   sin conexión en el siguiente arranque.
     */
    @JvmStatic
    fun descargarFuente(
        context: Context,
        family: String,
        weight: Int,
        italic: Boolean,
        callback: (Boolean, String) -> Unit
    ) {
        val clave = claveVariante(family, weight, italic)
        val destino = archivoFuente(context, family, weight, italic)
        if (destino != null && destino.isFile && destino.length() > 0) {
            // Un archivo antiguo o truncado no se declara DESCARGADA: se
            // valida la firma y la carga real antes de reutilizarlo.
            if (ttfCargable(destino, weight, italic)) {
                publicarFuente(clave, FuenteDescarga(EstadoFuente.DESCARGADA, 1f))
                callback(true, "Fuente ya disponible sin conexión")
                return
            }
            destino.delete()
        }
        if (descargasEnCurso.putIfAbsent(clave, true) != null) {
            // 141: unirse a la descarga viva en vez de error: el toque
            // repetido espera el mismo resultado, nunca «ya hay una
            // descarga en curso» como fallo.
            synchronized(esperasFuente) {
                esperasFuente.getOrPut(clave) { mutableListOf() }.add(callback)
            }
            return
        }
        publicarFuente(clave, FuenteDescarga(EstadoFuente.DESCARGANDO, 0f, "Conectando…"))
        alcanceFuentes.launch {
            var resultado = ResultadoDescarga(false, "Sin respuesta de Google Fonts: revisa la conexión")
            try {
                // Reintentos solo ante fallo transitorio de red/servidor.
                // Si la variante pedida no existe en Google Fonts
                // (INCOMPATIBLE: familias solo en cursiva, pesos que el
                // catálogo anuncia y el CSS no sirve), se prueban las
                // variantes reales cercanas en vez de dar la familia por
                // imposible: alguna descarga y se aplica con síntesis.
                val info = Catalogo.cargar(context)
                    .firstOrNull { it.family == family }
                val candidatos = SintesisTipografica.candidatosDescarga(
                    info?.weights ?: listOf(weight), weight, italic
                )
                for (intento in 1..3) {
                    for (candidato in candidatos) {
                        val destinoReal = archivoFuente(
                            context, family, candidato.peso, candidato.cursiva
                        )
                        if (destinoReal != null && destinoReal.isFile &&
                            destinoReal.length() > 0 &&
                            ttfCargable(destinoReal, candidato.peso, candidato.cursiva)
                        ) {
                            resultado = ResultadoDescarga(
                                true, "Fuente ya disponible sin conexión",
                                pesoReal = candidato.peso,
                                cursivaReal = candidato.cursiva
                            )
                            break
                        }
                        resultado = descargarFuenteBloqueante(
                            context, family, candidato.peso,
                            candidato.cursiva, destinoReal
                        ) { progreso ->
                            publicarFuente(
                                clave,
                                FuenteDescarga(EstadoFuente.DESCARGANDO, progreso, "Descargando…")
                            )
                        }.copy(
                            pesoReal = candidato.peso,
                            cursivaReal = candidato.cursiva
                        )
                        if (resultado.ok || !resultado.incompatible) break
                    }
                    if (resultado.ok || resultado.incompatible) break
                    if (intento < 3) {
                        publicarFuente(
                            clave,
                            FuenteDescarga(
                                EstadoFuente.DESCARGANDO, 0f,
                                "Reintentando ($intento de 3)…"
                            )
                        )
                        kotlinx.coroutines.delay(1200L * intento)
                    }
                }
            } catch (e: Exception) {
                resultado = ResultadoDescarga(
                    false, e.message ?: "No se pudo descargar la fuente"
                )
            } finally {
                // El candado se libera SIEMPRE: éxito, error o cancelación.
                descargasEnCurso.remove(clave)
            }
            withContext(Dispatchers.Main) {
                if (resultado.ok && destino != null) {
                    invalidarFuenteCache()
                    publicarFuente(clave, FuenteDescarga(EstadoFuente.DESCARGADA, 1f))
                    if (resultado.pesoReal > 0) {
                        publicarFuente(
                            claveVariante(
                                family, resultado.pesoReal,
                                resultado.cursivaReal
                            ),
                            FuenteDescarga(EstadoFuente.DESCARGADA, 1f)
                        )
                    }
                    if (_estado.value.typography.family == family) {
                        _estado.value = _estado.value.copy(typography = _estado.value.typography)
                    }
                } else {
                    publicarFuente(
                        clave,
                        FuenteDescarga(
                            if (resultado.incompatible) EstadoFuente.INCOMPATIBLE
                            else EstadoFuente.ERROR,
                            0f,
                            resultado.mensaje
                        )
                    )
                }
                callback(resultado.ok, resultado.mensaje)
                val esperas = synchronized(esperasFuente) {
                    esperasFuente.remove(clave).orEmpty()
                }
                esperas.forEach { it(resultado.ok, resultado.mensaje) }
            }
        }
    }

    private fun descargarFuenteBloqueante(
        context: Context,
        family: String,
        weight: Int,
        italic: Boolean,
        destino: File?,
        onProgreso: (Float) -> Unit = {}
    ): ResultadoDescarga {
        if (destino == null) {
            return ResultadoDescarga(false, "No se pudo preparar la carpeta de fuentes")
        }
        val archivoFinal: File = destino
        val carpetaFinal = archivoFinal.parentFile
            ?: return ResultadoDescarga(false, "No se pudo preparar la carpeta de fuentes")
        if (!carpetaFinal.isDirectory && !carpetaFinal.mkdirs()) {
            return ResultadoDescarga(false, "No se pudo crear la carpeta de fuentes")
        }
        var conexionCss: HttpURLConnection? = null
        var conexionTtf: HttpURLConnection? = null
        var temporal: File? = null
        // Pesos del catálogo fuera de 100..900 (1, 1000 en familias
        // variables) se ajustan al estándar cercano en vez de rechazarse:
        // rechazarlos dejaba esas familias sin descargar nunca.
        val pesoAjustado = ((weight.coerceIn(100, 900) + 50) / 100) * 100
        val plazoTotal = System.currentTimeMillis() + 120_000L
        return try {
            val consulta = buildString {
                append(URLEncoder.encode(family, "UTF-8").replace("+", "%20"))
                // Sintaxis de la API v1 de Google Fonts, que entrega TTF
                // (no woff2) cuando el agente no anuncia soporte moderno.
                val eje = when {
                    italic && pesoAjustado != 400 -> ":$pesoAjustado" + "italic"
                    italic -> ":italic"
                    pesoAjustado != 400 -> ":$pesoAjustado"
                    else -> ""
                }
                append(eje)
            }
            val url = URL("https://fonts.googleapis.com/css?family=$consulta")
            conexionCss = ConexionHttpsFijada(url).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", "curl/7.64.1")
            }
            val codigoCss = conexionCss.responseCode
            if (codigoCss !in 200..299) {
                // Clasificación honesta: 400/404 = la familia o variante
                // no existe en Google Fonts (INCOMPATIBLE, reintentar no
                // la crea); 5xx o sin respuesta HTTP = fallo de red o
                // del servidor (ERROR, reintentable). Un fallo de
                // conexión ni siquiera llega aquí: lanza IOException y
                // cae en el catch como ERROR con su causa real.
                return ResultadoDescarga(
                    false,
                    when {
                        codigoCss == 400 || codigoCss == 404 ->
                            "La familia «$family» no existe en Google " +
                                "Fonts (HTTP $codigoCss)"
                        codigoCss in 400..499 ->
                            "Google Fonts rechazó la petición " +
                                "(HTTP $codigoCss)"
                        codigoCss <= 0 ->
                            "Sin respuesta de Google Fonts: revisa la conexión"
                        else ->
                            "Google Fonts respondió $codigoCss; " +
                                "inténtalo de nuevo"
                    },
                    incompatible = codigoCss in 400..499
                )
            }
            val css = conexionCss.inputStream.use { entrada ->
                val salida = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val leidos = entrada.read(buffer)
                    if (leidos < 0) break
                    salida.write(buffer, 0, leidos)
                    if (salida.size() > 256 * 1024) {
                        return ResultadoDescarga(
                            false, "La respuesta de Google Fonts es "
                                    + "demasiado grande", incompatible = true
                        )
                    }
                }
                salida.toString(Charsets.UTF_8.name())
            }
            val coincidencia = Regex("url\\((https://[^)]+\\.(?:ttf|otf))\\)").find(css)
                ?: return ResultadoDescarga(
                    false,
                    "La familia «$family» no ofrece TTF descargable",
                    incompatible = true
                )
            val ttf = URL(coincidencia.groupValues[1])
            if (ttf.protocol != "https" ||
                ttf.host != "fonts.gstatic.com"
            ) {
                return ResultadoDescarga(
                    false,
                    "Google Fonts devolvió un origen no esperado",
                    incompatible = true
                )
            }
            conexionTtf = ConexionHttpsFijada(ttf).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "curl/7.64.1")
            }
            val codigoTtf = conexionTtf.responseCode
            if (codigoTtf !in 200..299) {
                // Igual que en el CSS: 4xx = variante inexistente
                // (INCOMPATIBLE); 5xx/sin respuesta = ERROR reintentable.
                return ResultadoDescarga(
                    false,
                    if (codigoTtf <= 0) {
                        "Sin respuesta al descargar la fuente: " +
                            "revisa la conexión"
                    } else {
                        "No se pudo descargar el TTF (HTTP $codigoTtf)"
                    },
                    incompatible = codigoTtf in 400..499
                )
            }
            // Nombre único: dos descargas de familias distintas comparten
            // carpeta y nunca deben escribir el mismo temporal.
            temporal = File(
                destino.parentFile,
                destino.name + "." + System.nanoTime() + ".tmp"
            )
            val total = conexionTtf.contentLengthLong
            val maxFuente = 32L * 1024 * 1024
            if (total > maxFuente) {
                return ResultadoDescarga(
                    false, "La fuente supera el tamaño máximo (32 MB)",
                    incompatible = true
                )
            }
            var recibidos = 0L
            var ultimoInformado = -1f
            conexionTtf.inputStream.use { entrada ->
                temporal.outputStream().use { salida ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val leidos = entrada.read(buffer)
                        if (leidos < 0) break
                        recibidos += leidos
                        if (System.currentTimeMillis() > plazoTotal) {
                            throw java.io.IOException(
                                "Descarga de fuente fuera de plazo"
                            )
                        }
                        if (recibidos > maxFuente) {
                            throw java.io.IOException(
                                "La fuente supera el tamaño máximo (32 MB)"
                            )
                        }
                        salida.write(buffer, 0, leidos)
                        if (total > 0L) {
                            val progreso = (recibidos.toFloat() / total).coerceIn(0f, 1f)
                            if (progreso >= 1f || progreso - ultimoInformado >= 0.01f) {
                                ultimoInformado = progreso
                                onProgreso(progreso)
                            }
                        }
                    }
                    salida.flush()
                }
            }
            if (temporal.length() < 1024L) {
                return ResultadoDescarga(
                    false,
                    "El archivo descargado está vacío",
                    incompatible = true
                )
            }
            publicarFuente(
                claveVariante(family, weight, italic),
                FuenteDescarga(EstadoFuente.VERIFICANDO, 1f, "Verificando archivo…")
            )
            if (!ttfCargable(temporal, pesoAjustado, italic)) {
                return ResultadoDescarga(
                    false,
                    "El archivo no es un TTF cargable",
                    incompatible = true
                )
            }
            if (!temporal.renameTo(destino)) {
                temporal.copyTo(destino, overwrite = true)
                temporal.delete()
            }
            ResultadoDescarga(true, "Fuente descargada, verificada y aplicada")
        } catch (e: Exception) {
            ResultadoDescarga(false, e.message ?: e.javaClass.simpleName)
        } finally {
            try {
                conexionCss?.disconnect()
            } catch (_: RuntimeException) {
            }
            try {
                conexionTtf?.disconnect()
            } catch (_: RuntimeException) {
            }
            // Un temporal fallido nunca queda como archivo válido ni ocupa
            // espacio: el destino solo aparece tras la verificación completa.
            // Tras renombrar ya no existe; si queda, es un fallo y se
            // borra siempre (antes quedaba si ya había una fuente).
            if (temporal != null && temporal.exists() && temporal != destino) {
                temporal.delete()
            }
        }
    }

    /**
     * Comprueba la firma del contenedor (TrueType/OpenType/Colección) y que
     * Android pueda construir un [Typeface] real con esa variante. Un archivo
     * corrupto o un HTML de error nunca se declara DESCARGADA.
     */
    private fun ttfCargable(archivo: File, weight: Int, italic: Boolean): Boolean {
        if (!archivo.isFile || archivo.length() < 1024L) return false
        val firma = try {
            java.io.FileInputStream(archivo).use { entrada ->
                val cabecera = ByteArray(4)
                if (entrada.read(cabecera) != 4) return false
                ((cabecera[0].toInt() and 0xFF) shl 24) or
                    ((cabecera[1].toInt() and 0xFF) shl 16) or
                    ((cabecera[2].toInt() and 0xFF) shl 8) or
                    (cabecera[3].toInt() and 0xFF)
            }
        } catch (_: Exception) {
            return false
        }
        val contenedorValido = firma == 0x00010000 || firma == 0x74727565 ||
            firma == 0x4F54544F || firma == 0x74746366
        if (!contenedorValido) return false
        return try {
            Typeface.Builder(archivo)
                .setWeight(weight.coerceIn(100, 900))
                .setItalic(italic)
                .build() != null
        } catch (_: RuntimeException) {
            false
        }
    }

    /** Catálogo de familias reales, cargado desde assets y sin duplicados. */
    object Catalogo {
        private val familias = mutableListOf<FontFamilyInfo>()
        private var cargado = false

        @Synchronized
        fun cargar(context: Context): List<FontFamilyInfo> {
            if (cargado) return familias
            try {
                context.assets.open("font_catalog.json").bufferedReader().use { lector ->
                    val array = org.json.JSONArray(lector.readText())
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        val tags = mutableListOf<String>()
                        val tagsJson = obj.optJSONArray("tags")
                        if (tagsJson != null) {
                            for (j in 0 until tagsJson.length()) tags.add(tagsJson.getString(j))
                        }
                        val pesos = mutableListOf<Int>()
                        val pesosJson = obj.optJSONArray("weights")
                        if (pesosJson != null) {
                            for (j in 0 until pesosJson.length()) {
                                pesos.add(pesosJson.getInt(j))
                            }
                        }
                        if (pesos.isEmpty()) pesos.add(400)
                        familias.add(
                            FontFamilyInfo(
                                family = obj.getString("family"),
                                category = obj.optString("category", "OTRAS"),
                                tags = tags,
                                // Normalizar a pesos estándar descargables:
                                // el catálogo trae 1 y 1000 en variables.
                                weights = pesos.map {
                                    ((it.coerceIn(100, 900) + 50) / 100) * 100
                                }.distinct().sorted(),
                                italics = obj.optBoolean("italics", false),
                                condensed = obj.optBoolean("condensed", false),
                                expanded = obj.optBoolean("expanded", false)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                // Catálogo vacío: la interfaz lo informa y permite seguir con
                // las familias del sistema.
            }
            cargado = true
            return familias
        }

        fun buscar(context: Context, texto: String, categoria: String?, soloFavoritos: Boolean): List<FontFamilyInfo> {
            val consulta = texto.trim().lowercase(Locale.US)
            val favoritos = _estado.value.favorites
            return cargar(context).filter { info ->
                val coincideTexto = consulta.isEmpty() || info.family.lowercase(Locale.US).contains(consulta)
                val coincideCategoria = categoria.isNullOrBlank() ||
                    info.category == categoria || info.tags.contains(categoria)
                val coincideFavorito = !soloFavoritos || favoritos.contains(info.family)
                coincideTexto && coincideCategoria && coincideFavorito
            }
        }

        fun categorias(context: Context): List<String> {
            val base = linkedSetOf(
                "FAVORITOS", "SANS SERIF", "SERIF", "DISPLAY", "MONOESPACIADAS",
                "MANUSCRITAS", "FUTURISTAS", "TECNOLÓGICAS", "REDONDEADAS"
            )
            cargar(context).forEach { base.add(it.category) }
            return base.toList()
        }

        fun sistema(): List<FontFamilyInfo> = listOf(
            "sans-serif" to "SANS SERIF",
            "sans-serif-medium" to "SANS SERIF",
            "sans-serif-light" to "SANS SERIF",
            "sans-serif-thin" to "SANS SERIF",
            "sans-serif-condensed" to "SANS SERIF",
            "sans-serif-black" to "SANS SERIF",
            "serif" to "SERIF",
            "monospace" to "MONOESPACIADAS",
            "casual" to "MANUSCRITAS",
            "cursive" to "MANUSCRITAS"
        ).map { (family, categoria) ->
            FontFamilyInfo(
                family = family,
                category = categoria,
                tags = listOf("SISTEMA"),
                weights = listOf(100, 200, 300, 400, 500, 600, 700, 800, 900),
                italics = true,
                condensed = family.contains("condensed"),
                expanded = false
            )
        }

        fun total(context: Context): Int = cargar(context).size
    }

    data class FontFamilyInfo(
        val family: String,
        val category: String,
        val tags: List<String> = emptyList(),
        val weights: List<Int> = listOf(400),
        val italics: Boolean = false,
        val condensed: Boolean = false,
        val expanded: Boolean = false
    ) {
        fun soportaPeso(peso: Int): Boolean = weights.contains(peso)
    }
}

/**
 * Helper para que el código Java (MainActivity, PackSendController) aplique la
 * intensidad global a cualquier `GradientDrawable` sin duplicar la fórmula.
 */
object OutlineIntensity {

    @JvmStatic
    fun visible(): Boolean = AppearanceStore.factorContorno() > 0.001f

    @JvmStatic
    fun color(color: Int): Int {
        val factor = AppearanceStore.factorContorno()
        if (factor <= 0.001f) return color and 0x00FFFFFF
        val alpha = ((color ushr 24) * factor).toInt().coerceIn(0, 255)
        return (alpha shl 24) or (color and 0x00FFFFFF)
    }

    @JvmStatic
    fun color(color: Int, baseAlpha: Int): Int {
        val factor = AppearanceStore.factorContorno()
        if (factor <= 0.001f) return color and 0x00FFFFFF
        val alpha = (baseAlpha * factor).toInt().coerceIn(0, 255)
        return (alpha shl 24) or (color and 0x00FFFFFF)
    }

    @JvmStatic
    fun ancho(basePx: Float): Float {
        val factor = AppearanceStore.factorContorno()
        val grosor = AppearanceStore.grosorContorno()
        // 0 en cualquiera de los dos controles desactiva el trazo por completo,
        // sin dejar líneas residuales. Con grosor > 0 todos los contornos usan
        // exactamente el mismo ancho global, independientemente del elemento.
        if (factor <= 0.001f || grosor <= 0) return 0f
        return grosor.toFloat()
    }

    @JvmStatic
    fun anchoDp(convertirDp: (Float) -> Int, baseDp: Float): Int =
        Math.max(0, convertirDp(ancho(baseDp)))
}

/*
 * Puente con Jetpack Compose.
 *
 * Las pantallas Compose no usan `TextView`, así que la configuración global se
 * expone con dos ayudas: [fsp] escala el tamaño de cada etiqueta manteniendo
 * la jerarquía visual (la base es el tamaño funcional de UiText) y
 * [appFontFamily] entrega la familia elegida.
 */
/** Escala horizontal de la variante 0 = normal, 1 = condensada, 2 = expandida. */
fun factorAncho(widthStyle: Int): Float = when (widthStyle) {
    1 -> 0.88f
    2 -> 1.12f
    else -> 1f
}

/**
 * Tamaño de texto Compose con la escala global aplicada.
 *
 * Lee el estado persistido sin exigir composición propia: el proveedor
 * [AppTypographyScope] ya observa el flujo y recompone todo el contenido, así
 * que esta función también sirve dentro de lambdas de estilo.
 */
fun fsp(base: Float): androidx.compose.ui.unit.TextUnit {
    val escala = AppearanceStore.estado.value.typography.sizeSp / UiText.FUNCTION_SP
    return (base * escala).coerceAtLeast(1f).sp
}

/** Tamaño uniforme de las funciones principales, ya escalado globalmente. */
fun fspFuncion(): androidx.compose.ui.unit.TextUnit {
    val tipografia = AppearanceStore.estado.value.typography
    val escala = tipografia.sizeSp / UiText.FUNCTION_SP
    return (tipografia.functionsSp * escala).coerceAtLeast(1f).sp
}

/** Tamaño uniforme de las descripciones, ya escalado globalmente. */
fun fspDescripcion(): androidx.compose.ui.unit.TextUnit {
    val tipografia = AppearanceStore.estado.value.typography
    val escala = tipografia.sizeSp / UiText.FUNCTION_SP
    return (tipografia.descriptionsSp * escala).coerceAtLeast(1f).sp
}

/**
 * Peso global elegido en TEMAS → TIPOGRAFÍA. Ningún texto Compose fija
 * Bold/Medium/Normal por su cuenta: todos leen este peso y se repintan al
 * cambiarlo, igual que la familia y el tamaño.
 */
@androidx.compose.runtime.Composable
fun pesoGlobal(): androidx.compose.ui.text.font.FontWeight {
    val estado = AppearanceStore.estado.collectAsState().value
    return androidx.compose.ui.text.font.FontWeight(estado.typography.weight)
}

@androidx.compose.runtime.Composable
fun appFontFamily(): androidx.compose.ui.text.font.FontFamily {
    val estado = AppearanceStore.estado.collectAsState().value
    val contexto = androidx.compose.ui.platform.LocalContext.current
    return fuenteCompose(contexto, estado.typography)
}

private fun fuenteCompose(
    contexto: android.content.Context,
    typography: AppTypography
): androidx.compose.ui.text.font.FontFamily {
    if (AppearanceStore.esFamiliaSistema(typography.family)) {
        return when (typography.family.lowercase(Locale.US)) {
            "serif" -> androidx.compose.ui.text.font.FontFamily.Serif
            "monospace" -> androidx.compose.ui.text.font.FontFamily.Monospace
            "cursive", "casual" -> androidx.compose.ui.text.font.FontFamily.Cursive
            else -> androidx.compose.ui.text.font.FontFamily.SansSerif
        }
    }
    // Base real más cercana descargada. Se declara con el peso y estilo que
    // el archivo trae de verdad (no los pedidos): así el resolutor de
    // Compose, con FontSynthesis.All en los estilos globales, sintetiza la
    // negrita y la inclinación que falten. Si el archivo es variable, el
    // eje wght/ital da exactamente lo pedido y se declara como tal.
    val base = AppearanceStore.fuenteBase(contexto, typography)
        ?: return androidx.compose.ui.text.font.FontFamily.SansSerif
    return try {
        if (base.variable) {
            androidx.compose.ui.text.font.FontFamily(
                androidx.compose.ui.text.font.Font(
                    base.archivo,
                    weight = androidx.compose.ui.text.font.FontWeight(
                        typography.weight
                    ),
                    style = if (typography.italic) {
                        androidx.compose.ui.text.font.FontStyle.Italic
                    } else {
                        androidx.compose.ui.text.font.FontStyle.Normal
                    },
                    variationSettings = androidx.compose.ui.text.font
                        .FontVariation.Settings(
                            androidx.compose.ui.text.font.FontVariation.weight(
                                typography.weight
                            ),
                            androidx.compose.ui.text.font.FontVariation.italic(
                                if (typography.italic) 1f else 0f
                            )
                        )
                )
            )
        } else {
            androidx.compose.ui.text.font.FontFamily(
                androidx.compose.ui.text.font.Font(
                    base.archivo,
                    weight = androidx.compose.ui.text.font.FontWeight(base.peso),
                    style = if (base.cursiva) {
                        androidx.compose.ui.text.font.FontStyle.Italic
                    } else {
                        androidx.compose.ui.text.font.FontStyle.Normal
                    }
                )
            )
        }
    } catch (_: RuntimeException) {
        androidx.compose.ui.text.font.FontFamily.SansSerif
    }
}

/**
 * Ámbito tipográfico y de tema para las pantallas Compose.
 *
 * Un único proveedor centraliza familia, peso, estilo y tamaños. Se publica en
 * `MaterialTheme.typography` y en `LocalTextStyle`, de modo que cualquier
 * `Text` (M3, Compose o componente propio) hereda la configuración sin tener
 * que repetirla. El esquema de color se deriva del tema activo para que los
 * componentes Material que no fijan color también respeten TEMAS.
 */
@androidx.compose.runtime.Composable
fun AppTypographyScope(content: @androidx.compose.runtime.Composable () -> Unit) {
    val estado = AppearanceStore.estado.collectAsState().value
    // Observar las descargas: al terminar de bajar la fuente elegida, la
    // interfaz se recompone y la aplica al momento. Sin esto el estado
    // copiado era igual al anterior, StateFlow lo fusionaba y la fuente
    // no se veía hasta salir y volver a entrar.
    AppearanceStore.fuentes.collectAsState().value
    // La selección global y su configuración por estilo también se observan
    // aquí: al cambiar barras/estilo en Temas, esta pantalla se actualiza
    // sin reiniciar ni salir de la sección.
    val estiloActivo = InterfaceStyleStore.estado.collectAsState().value
    val configEstilos = StyleConfigStore.estado.collectAsState().value
    val contexto = androidx.compose.ui.platform.LocalContext.current
    val familia = familiaTipografica(contexto, estado.typography)
    val peso = androidx.compose.ui.text.font.FontWeight(estado.typography.weight)
    val estilo = if (estado.typography.italic) {
        androidx.compose.ui.text.font.FontStyle.Italic
    } else {
        androidx.compose.ui.text.font.FontStyle.Normal
    }
    // La escala global multiplica también los estilos de Material 3, de modo
    // que botones, etiquetas, campos y textos sin tamaño explícito crecen o
    // decrecen junto al resto y conservan su jerarquía relativa.
    val escala = estado.typography.sizeSp / UiText.FUNCTION_SP
    val ancho = factorAncho(estado.typography.widthStyle)
    fun aplicar(base: androidx.compose.ui.text.TextStyle) = base.copy(
        fontFamily = familia,
        fontWeight = peso,
        fontStyle = estilo,
        // Si la familia no trae el peso/estilo real, se sintetiza (negrita
        // e inclinación) sobre la base más cercana: ninguna elección de
        // PESO/ESTILO queda sin aplicar.
        fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
        fontSize = androidx.compose.ui.unit.TextUnit(
            base.fontSize.value * escala,
            base.fontSize.type
        ),
        // Alto de línea holgado: con fuentes display/manuscritas el alto
        // heredado recortaba ascendentes, descendentes y líneas enteras
        // (diagnóstico con líneas cortadas).
        lineHeight = androidx.compose.ui.unit.TextUnit(
            maxOf(
                base.lineHeight.value * escala,
                base.fontSize.value * escala * 1.4f
            ),
            base.fontSize.type
        ),
        textGeometricTransform = androidx.compose.ui.text.style
            .TextGeometricTransform(scaleX = ancho)
    )
    val baseM3 = androidx.compose.material3.MaterialTheme.typography
    val tipografia = androidx.compose.material3.Typography(
        displayLarge = aplicar(baseM3.displayLarge),
        displayMedium = aplicar(baseM3.displayMedium),
        displaySmall = aplicar(baseM3.displaySmall),
        headlineLarge = aplicar(baseM3.headlineLarge),
        headlineMedium = aplicar(baseM3.headlineMedium),
        headlineSmall = aplicar(baseM3.headlineSmall),
        titleLarge = aplicar(baseM3.titleLarge),
        titleMedium = aplicar(baseM3.titleMedium),
        titleSmall = aplicar(baseM3.titleSmall),
        bodyLarge = aplicar(baseM3.bodyLarge),
        bodyMedium = aplicar(baseM3.bodyMedium),
        bodySmall = aplicar(baseM3.bodySmall),
        labelLarge = aplicar(baseM3.labelLarge),
        labelMedium = aplicar(baseM3.labelMedium),
        labelSmall = aplicar(baseM3.labelSmall)
    )
    val palette = rememberLabPalette()
    // Barras del sistema dentro del mismo proveedor: siguen la configuración
    // del estilo activo (TEMAS → ESTILO DE INTERFAZ), no solo el fondo del
    // tema. Antes aquí se sobrescribía la barra de navegación con palette.bg
    // y el ajuste por estilo (automática/sólida/acento/mínima) se perdía en
    // todas las pantallas Compose.
    val actividad = contexto as? android.app.Activity
    // Fondo de ventana acorde al tema desde el primer fotograma: sin esto,
    // al abrir o aplicar un tema se veía un instante el fondo por defecto
    // de la ventana (parpadeo blanco o de color a pantalla completa).
    androidx.compose.runtime.SideEffect {
        if (actividad != null) {
            actividad.window.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(palette.bg)
            )
            actividad.window.decorView.setBackgroundColor(palette.bg)
        }
    }
    androidx.compose.runtime.LaunchedEffect(
        palette.bg, palette.text, estiloActivo, configEstilos
    ) {
        if (actividad != null) {
            StyleConfigStore.aplicarBarrasDeEstilo(actividad)
            val claroEstado =
                androidx.compose.ui.graphics.Color(palette.bg).luminance() > 0.5f
            val colorNav = actividad.window.navigationBarColor
            val claroNav = colorNav != android.graphics.Color.TRANSPARENT &&
                androidx.compose.ui.graphics.Color(colorNav).luminance() > 0.5f
            androidx.core.view.WindowCompat.getInsetsController(
                actividad.window, actividad.window.decorView
            ).apply {
                isAppearanceLightStatusBars = claroEstado
                isAppearanceLightNavigationBars = claroNav
            }
        }
    }
    androidx.compose.material3.MaterialTheme(
        colorScheme = esquemaTema(contexto, palette),
        typography = tipografia
    ) {
        // Tamaño de controles global: la densidad Compose se escala con el
        // factor fino (0..100) y el fontScale se compensa para que la
        // tipografía no cambie. Así botones, tarjetas, opciones, diálogos,
        // terminal y Temas crecen o se compactan sin excepción, en tiempo
        // real, y los diseños por peso se adaptan sin salirse de los bordes.
        val factorControles = StyleConfigStore.factorControles(contexto)
        val densidadBase = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(
                    densidadBase.density * factorControles,
                    densidadBase.fontScale / factorControles
                ),
            androidx.compose.material3.LocalTextStyle provides
                androidx.compose.ui.text.TextStyle(
                    fontFamily = familia,
                    fontWeight = peso,
                    fontStyle = estilo,
                    fontSynthesis = androidx.compose.ui.text.font
                        .FontSynthesis.All,
                    fontSize = (14f * escala).sp,
                    // Sin lineHeight fijo heredado: cada Text usa el
                    // alto natural de su fuente y tamaño, sin recortes.
                    textGeometricTransform = androidx.compose.ui.text.style
                        .TextGeometricTransform(scaleX = ancho)
                ),
            content = content
        )
    }
}

/** Familia Compose resuelta desde el proveedor global, sin estado oculto. */
fun familiaTipografica(
    contexto: android.content.Context?,
    tipografia: AppTypography
): androidx.compose.ui.text.font.FontFamily =
    if (contexto == null) androidx.compose.ui.text.font.FontFamily.SansSerif
    else fuenteCompose(contexto, tipografia)

/** Esquema Material 3 derivado del tema activo, sin colores ajenos. */
fun esquemaTema(context: android.content.Context, palette: ThemeManager.Palette):
    androidx.compose.material3.ColorScheme {
    val oscuro = androidx.compose.ui.graphics.Color(palette.bg).luminance() < 0.5f
    val base = if (oscuro) {
        androidx.compose.material3.darkColorScheme()
    } else {
        androidx.compose.material3.lightColorScheme()
    }
    return base.copy(
        primary = androidx.compose.ui.graphics.Color(palette.accent),
        onPrimary = contrasteSobre(palette.accent),
        primaryContainer = androidx.compose.ui.graphics.Color(palette.accent)
            .copy(alpha = 0.18f),
        onPrimaryContainer = androidx.compose.ui.graphics.Color(palette.text),
        secondary = androidx.compose.ui.graphics.Color(palette.green),
        onSecondary = contrasteSobre(palette.green),
        tertiary = androidx.compose.ui.graphics.Color(palette.amber),
        onTertiary = contrasteSobre(palette.amber),
        secondaryContainer = androidx.compose.ui.graphics.Color(palette.green)
            .copy(alpha = 0.18f),
        onSecondaryContainer = androidx.compose.ui.graphics.Color(palette.text),
        tertiaryContainer = androidx.compose.ui.graphics.Color(palette.amber)
            .copy(alpha = 0.18f),
        onTertiaryContainer = androidx.compose.ui.graphics.Color(palette.text),
        error = androidx.compose.ui.graphics.Color(palette.red),
        onError = contrasteSobre(palette.red),
        errorContainer = androidx.compose.ui.graphics.Color(palette.red)
            .copy(alpha = 0.18f),
        onErrorContainer = androidx.compose.ui.graphics.Color(palette.text),
        background = androidx.compose.ui.graphics.Color(palette.bg),
        onBackground = androidx.compose.ui.graphics.Color(palette.text),
        surface = androidx.compose.ui.graphics.Color(StyleConfigStore.surfaceColor(context, palette)),
        onSurface = androidx.compose.ui.graphics.Color(palette.text),
        surfaceVariant = androidx.compose.ui.graphics.Color(StyleConfigStore.surfaceColor(context, palette)),
        onSurfaceVariant = androidx.compose.ui.graphics.Color(palette.muted),
        outline = androidx.compose.ui.graphics.Color(palette.stroke),
        outlineVariant = androidx.compose.ui.graphics.Color(palette.stroke)
            .copy(alpha = 0.6f),
        surfaceTint = androidx.compose.ui.graphics.Color(palette.accent),
        inverseSurface = androidx.compose.ui.graphics.Color(palette.text),
        inverseOnSurface = androidx.compose.ui.graphics.Color(palette.bg),
        inversePrimary = androidx.compose.ui.graphics.Color(palette.accent),
        scrim = androidx.compose.ui.graphics.Color(palette.bg)
    )
}

private fun contrasteSobre(color: Int): androidx.compose.ui.graphics.Color =
    if (androidx.compose.ui.graphics.Color(color).luminance() > 0.5f) {
        androidx.compose.ui.graphics.Color.Black
    } else {
        androidx.compose.ui.graphics.Color.White
    }

/**
 * Contorno global para Compose: devuelve un `Modifier` con el borde ya
 * escalado por la intensidad 0–100. A 0 no se dibuja nada.
 */
/**
 * Color de contorno global en vivo: intensidad/marcado aplicados y
 * recomposición inmediata al cambiar grosor o intensidad en Temas.
 */
@androidx.compose.runtime.Composable
fun colorContornoGlobal(
    color: androidx.compose.ui.graphics.Color
): androidx.compose.ui.graphics.Color {
    val estado = AppearanceStore.estado.collectAsState().value
    val factor = estado.outlineIntensity / 100f
    if (factor <= 0.001f || estado.outlineThickness <= 0) {
        return color.copy(alpha = 0f)
    }
    return color.copy(alpha = (color.alpha * factor).coerceIn(0f, 1f))
}

/** Grosor global del contorno en dp, en vivo (0 = sin contorno). */
@androidx.compose.runtime.Composable
fun grosorContornoDp(): androidx.compose.ui.unit.Dp {
    val estado = AppearanceStore.estado.collectAsState().value
    return if (estado.outlineIntensity <= 0) 0.dp
    else estado.outlineThickness.dp
}

@androidx.compose.runtime.Composable
fun Modifier.labBorder(
    color: androidx.compose.ui.graphics.Color,
    shape: androidx.compose.ui.graphics.Shape,
    baseWidth: androidx.compose.ui.unit.Dp = 1.dp
): Modifier {
    val estado = AppearanceStore.estado.collectAsState().value
    val factor = estado.outlineIntensity / 100f
    val grosor = estado.outlineThickness
    // El grosor global (0–10) manda en todos los contornos Compose; la
    // intensidad sigue controlando el brillo/alfa. 0 desactiva por completo.
    if (factor <= 0.001f || grosor <= 0) return this
    val ancho = grosor.dp
    val alfa = (color.alpha * factor).coerceIn(0f, 1f)
    return border(ancho, color.copy(alpha = alfa), shape)
}
