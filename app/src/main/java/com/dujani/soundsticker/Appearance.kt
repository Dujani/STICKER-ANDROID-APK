package com.dujani.soundsticker

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val iniciado = AtomicBoolean(false)
    private val _estado = MutableStateFlow(AppearanceState())
    val estado: StateFlow<AppearanceState> = _estado.asStateFlow()

    @Volatile
    private var cargado = false

    @Volatile
    private var ultimoContexto: Context? = null

    /**
     * Carga síncrona al arrancar una actividad Views. DataStore tarda unos
     * milisegundos; hacerlo antes de construir la interfaz evita el destello
     * del tamaño predeterminado y garantiza que el primer fotograma ya use la
     * configuración persistida.
     */
    @JvmStatic
    fun cargarBloqueante(context: Context) {
        ultimoContexto = context.applicationContext
        if (cargado) return
        try {
            val prefs = runBlocking { context.aparienciaDataStore.data.first() }
            aplicarPreferencias(prefs)
            sincronizarTema(context)
        } catch (_: Exception) {
            // Si DataStore aún no está disponible se conservan los valores por
            // defecto; la escucha reactiva los aplicará en cuanto lleguen.
        }
        iniciar(context)
    }

    @JvmStatic
    fun iniciar(context: Context) {
        ultimoContexto = context.applicationContext
        if (!iniciado.compareAndSet(false, true)) return
        // Una sola lectura inicial. Los cambios posteriores se publican al
        // instante desde cada setter; una colección continua reemitía
        // instantáneas antiguas mientras había escrituras en vuelo y podía
        // revertir brevemente el tamaño o la familia que el usuario acababa
        // de elegir (carrera observable en las pruebas de escalado).
        if (cargado) return
        alcance.launch {
            try {
                aplicarPreferencias(context.aparienciaDataStore.data.first())
            } catch (_: Exception) {
                // DataStore corrupto: se mantiene el estado en memoria.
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

    private fun guardar(
        context: Context,
        transformacion: (androidx.datastore.preferences.core.MutablePreferences) -> Unit
    ) {
        alcance.launch {
            try {
                context.aparienciaDataStore.edit(transformacion)
            } catch (_: Exception) {
                // El estado en memoria ya se actualizó; el siguiente arranque
                // conserva el último valor válido del disco.
            }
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
            raiz, factorGlobal(), fuenteActual(raiz.context), anchoTexto()
        )
    }

    private fun escalarInterno(
        vista: View?,
        factor: Float,
        tipo: Typeface,
        ancho: Float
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
            // La variante condensada/expandida también llega a todas las
            // vistas heredadas, igual que la familia y el tamaño.
            vista.setTextScaleX(ancho)
        }
        if (vista is ViewGroup) {
            for (i in 0 until vista.childCount) {
                escalarInterno(vista.getChildAt(i), factor, tipo, ancho)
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
            return Typeface.create(typography.family, estilo)
        }
        val archivo = archivoFuente(context, typography.family, typography.weight, typography.italic)
        if (archivo != null && archivo.isFile && archivo.length() > 0) {
            return try {
                Typeface.Builder(archivo)
                    .setWeight(typography.weight)
                    .setItalic(typography.italic)
                    .build()
            } catch (_: RuntimeException) {
                Typeface.create(typography.family, estilo)
            }
        }
        // La fuente elegida aún no está descargada: se usa una familia del
        // sistema como respaldo visible hasta que la descarga termine.
        return FUENTE_PREDETERMINADA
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

    private fun claveFuente(family: String, weight: Int, italic: Boolean): String {
        val limpio = family.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "fuente" }
        return "${limpio}_${weight}_${if (italic) "i" else "n"}"
    }

    /**
     * Descarga la variante TTF real desde Google Fonts y la deja en caché.
     * Se usa la API CSS con un agente que negocia `format('truetype')`; el
     * archivo resultante se carga con [Typeface.Builder]. Si no hay red o la
     * familia no existe, el callback recibe el motivo y no se finge éxito.
     */
    @JvmStatic
    fun descargarFuente(
        context: Context,
        family: String,
        weight: Int,
        italic: Boolean,
        callback: (Boolean, String) -> Unit
    ) {
        val destino = archivoFuente(context, family, weight, italic)
        if (destino != null && destino.isFile && destino.length() > 0) {
            callback(true, "Fuente ya disponible sin conexión")
            return
        }
        alcance.launch {
            val resultado = withContext(Dispatchers.IO) {
                descargarFuenteBloqueante(context, family, weight, italic, destino)
            }
            withContext(Dispatchers.Main) {
                if (resultado.first && destino != null) {
                    // Actualiza el typeface activo si la familia elegida es esta.
                    invalidarFuenteCache()
                    if (_estado.value.typography.family == family) {
                        _estado.value = _estado.value.copy(typography = _estado.value.typography)
                    }
                }
                callback(resultado.first, resultado.second)
            }
        }
    }

    private fun descargarFuenteBloqueante(
        context: Context,
        family: String,
        weight: Int,
        italic: Boolean,
        destino: File?
    ): Pair<Boolean, String> {
        if (destino == null) return false to "No se pudo preparar la carpeta de fuentes"
        var conexion: HttpURLConnection? = null
        return try {
            val consulta = buildString {
                append(URLEncoder.encode(family, "UTF-8").replace("+", "%20"))
                // Sintaxis de la API v1 de Google Fonts, que entrega TTF
                // (no woff2) cuando el agente no anuncia soporte moderno.
                val eje = when {
                    italic && weight != 400 -> ":$weight" + "italic"
                    italic -> ":italic"
                    weight != 400 -> ":$weight"
                    else -> ""
                }
                append(eje)
            }
            val url = URL("https://fonts.googleapis.com/css?family=$consulta")
            conexion = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", "curl/7.64.1")
            }
            if (conexion.responseCode !in 200..299) {
                return false to "Google Fonts respondió ${conexion.responseCode}"
            }
            val css = conexion.inputStream.bufferedReader().use { it.readText() }
            val coincidencia = Regex("url\\((https://[^)]+\\.ttf)\\)").find(css)
                ?: return false to "La familia «$family» no ofrece TTF descargable"
            val ttf = URL(coincidencia.groupValues[1])
            val descarga = (ttf.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "curl/7.64.1")
            }
            if (descarga.responseCode !in 200..299) {
                return false to "No se pudo descargar el TTF (${descarga.responseCode})"
            }
            val temporal = File(destino.parentFile, destino.name + ".tmp")
            descarga.inputStream.use { entrada ->
                temporal.outputStream().use { salida -> entrada.copyTo(salida) }
            }
            if (temporal.length() < 1024) {
                temporal.delete()
                return false to "El archivo descargado está vacío"
            }
            if (!temporal.renameTo(destino)) {
                temporal.copyTo(destino, overwrite = true)
                temporal.delete()
            }
            true to "Fuente descargada y aplicada"
        } catch (e: Exception) {
            false to (e.message ?: e.javaClass.simpleName)
        } finally {
            conexion?.disconnect()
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
                                weights = pesos.distinct().sorted(),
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
    val archivo = AppearanceStore.archivoFuente(
        contexto, typography.family, typography.weight, typography.italic
    )
    if (archivo == null || !archivo.isFile || archivo.length() <= 0) {
        return androidx.compose.ui.text.font.FontFamily.SansSerif
    }
    return try {
        androidx.compose.ui.text.font.FontFamily(
            androidx.compose.ui.text.font.Font(
                archivo,
                weight = androidx.compose.ui.text.font.FontWeight(typography.weight),
                style = if (typography.italic) {
                    androidx.compose.ui.text.font.FontStyle.Italic
                } else {
                    androidx.compose.ui.text.font.FontStyle.Normal
                }
            )
        )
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
        fontSize = androidx.compose.ui.unit.TextUnit(
            base.fontSize.value * escala,
            base.fontSize.type
        ),
        lineHeight = androidx.compose.ui.unit.TextUnit(
            base.lineHeight.value * escala,
            base.lineHeight.type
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
    // Barras del sistema dentro del mismo proveedor: cualquier pantalla Compose
    // hereda el color del tema y sus iconos contrastan automáticamente.
    val actividad = contexto as? android.app.Activity
    androidx.compose.runtime.LaunchedEffect(palette.bg, palette.text) {
        if (actividad != null) {
            actividad.window.statusBarColor = palette.bg
            actividad.window.navigationBarColor = palette.bg
            val claro = androidx.compose.ui.graphics.Color(palette.bg).luminance() > 0.5f
            androidx.core.view.WindowCompat.getInsetsController(
                actividad.window, actividad.window.decorView
            ).apply {
                isAppearanceLightStatusBars = claro
                isAppearanceLightNavigationBars = claro
            }
        }
    }
    androidx.compose.material3.MaterialTheme(
        colorScheme = esquemaTema(palette),
        typography = tipografia
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalTextStyle provides
                androidx.compose.ui.text.TextStyle(
                    fontFamily = familia,
                    fontWeight = peso,
                    fontStyle = estilo,
                    fontSize = (14f * escala).sp,
                    lineHeight = (20f * escala).sp,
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
fun esquemaTema(palette: ThemeManager.Palette):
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
        surface = androidx.compose.ui.graphics.Color(palette.card),
        onSurface = androidx.compose.ui.graphics.Color(palette.text),
        surfaceVariant = androidx.compose.ui.graphics.Color(palette.card),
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
@androidx.compose.runtime.Composable
fun labBorder(
    color: androidx.compose.ui.graphics.Color,
    shape: androidx.compose.ui.graphics.Shape,
    baseWidth: androidx.compose.ui.unit.Dp = 1.dp
): androidx.compose.ui.Modifier {
    val estado = AppearanceStore.estado.collectAsState().value
    val factor = estado.outlineIntensity / 100f
    val grosor = estado.outlineThickness
    // El grosor global (0–10) manda en todos los contornos Compose; la
    // intensidad sigue controlando el brillo/alfa. 0 desactiva por completo.
    if (factor <= 0.001f || grosor <= 0) return androidx.compose.ui.Modifier
    val ancho = grosor.dp
    return androidx.compose.ui.Modifier.border(
        ancho,
        color.copy(alpha = (color.alpha * (0.25f + 0.75f * factor)).coerceIn(0f, 1f)),
        shape
    )
}
