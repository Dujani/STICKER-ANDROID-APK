/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Catálogo único de fondos animados.
 *
 * Los seis fondos originales conservan su identificador y su índice legado
 * (`bg_style`) para no romper temas guardados ni el archivo ZIP de temas.
 * Los efectos nuevos se añaden como opciones independientes; ninguno
 * reemplaza a los anteriores.
 */
data class BackgroundTheme(
    val id: String,
    val label: String,
    val category: String,
    val legacyIndex: Int = -1
)

object BackgroundCatalog {

    const val CATEGORIA_CLASICOS = "CLÁSICOS"
    const val CATEGORIA_EFECTOS = "EFECTOS VISUALES"
    const val CATEGORIA_ESTACIONES = "ESTACIONES DEL AÑO"
    const val CATEGORIA_FESTIVIDADES = "FESTIVIDADES Y TEMPORADAS"

    val themes: List<BackgroundTheme> = listOf(
        // Los seis fondos que ya existían. No se renombran ni se eliminan.
        BackgroundTheme("malla", "MALLA", CATEGORIA_CLASICOS, 0),
        BackgroundTheme("particulas", "PARTÍCULAS", CATEGORIA_CLASICOS, 1),
        BackgroundTheme("matrix", "MATRIX", CATEGORIA_CLASICOS, 2),
        BackgroundTheme("galaxia", "GALAXIA", CATEGORIA_CLASICOS, 3),
        BackgroundTheme("nebulosa", "NEBULOSA", CATEGORIA_CLASICOS, 4),
        BackgroundTheme("circuitos", "CIRCUITOS", CATEGORIA_CLASICOS, 5),

        // Efectos naturales que el catálogo anterior no exponía.
        BackgroundTheme("estrellas", "ESTRELLAS", CATEGORIA_CLASICOS),
        BackgroundTheme("nevada", "NEVADA", CATEGORIA_CLASICOS),
        BackgroundTheme("lluvia", "LLUVIA", CATEGORIA_CLASICOS),
        BackgroundTheme("ondas", "ONDAS", CATEGORIA_CLASICOS),

        // Efectos temáticos con movimiento propio. Antes el catálogo solo
        // ofrecía los clásicos; estos seis se añaden como identificadores
        // nuevos para no alterar los temas ya guardados.
        BackgroundTheme("espacio", "ESPACIO", CATEGORIA_EFECTOS),
        BackgroundTheme("cyberpunk", "CYBERPUNK", CATEGORIA_EFECTOS),
        BackgroundTheme("fuego", "FUEGO", CATEGORIA_EFECTOS),
        BackgroundTheme("oceano", "OCÉANO", CATEGORIA_EFECTOS),
        BackgroundTheme("naturaleza", "NATURALEZA", CATEGORIA_EFECTOS),
        BackgroundTheme("aurora", "AURORA", CATEGORIA_EFECTOS),

        // Estaciones del año.
        BackgroundTheme("primavera", "PRIMAVERA", CATEGORIA_ESTACIONES),
        BackgroundTheme("verano", "VERANO", CATEGORIA_ESTACIONES),
        BackgroundTheme("otono", "OTOÑO", CATEGORIA_ESTACIONES),
        BackgroundTheme("invierno", "INVIERNO", CATEGORIA_ESTACIONES),

        // Festividades y temporadas.
        BackgroundTheme("halloween", "HALLOWEEN", CATEGORIA_FESTIVIDADES),
        BackgroundTheme("dia_muertos", "DÍA DE MUERTOS", CATEGORIA_FESTIVIDADES),
        BackgroundTheme("navidad", "NAVIDAD", CATEGORIA_FESTIVIDADES),
        BackgroundTheme("ano_nuevo", "AÑO NUEVO", CATEGORIA_FESTIVIDADES),
        BackgroundTheme("san_valentin", "SAN VALENTÍN", CATEGORIA_FESTIVIDADES),
        BackgroundTheme("san_patricio", "SAN PATRICIO", CATEGORIA_FESTIVIDADES),
        BackgroundTheme("pascua", "PASCUA", CATEGORIA_FESTIVIDADES),
        BackgroundTheme("independencia_mx", "INDEPENDENCIA DE MÉXICO", CATEGORIA_FESTIVIDADES)
    )

    val porId: Map<String, BackgroundTheme> = themes.associateBy { it.id }

    val porCategoria: Map<String, List<BackgroundTheme>> =
        themes.groupBy { it.category }

    const val PREDETERMINADO = "malla"

    fun etiqueta(id: String): String = porId[id]?.label ?: id.uppercase()

    fun existe(id: String): Boolean = porId.containsKey(id)

    /** Migración desde el antiguo entero `bg_style`. */
    fun desdeLegado(indice: Int): String =
        themes.firstOrNull { it.legacyIndex == indice }?.id ?: PREDETERMINADO

    fun indiceLegado(id: String): Int? =
        porId[id]?.legacyIndex?.takeIf { it >= 0 }
}

/**
 * Configuración persistente del motor global de fondos.
 *
 * Todos los valores se guardan en DataStore. `effect` es el efecto manual;
 * con «Temporada automática» activa se calcula el efecto efectivo sin
 * sobrescribir la preferencia manual.
 */
data class BackgroundSettings(
    val enabled: Boolean = true,
    val effect: String = BackgroundCatalog.PREDETERMINADO,
    val intensity: Float = 1f,
    val speed: Float = 1f,
    val density: Float = 1f,
    val size: Float = 1f,
    val opacity: Float = 1f,
    val direction: Int = DIRECCION_ABAJO,
    val depth: Float = 1f,
    val colorPrimary: Int = 0,
    val colorSecondary: Int = 0,
    val autoSeason: Boolean = true,
    val hemisphere: String = HEMISFERIO_NORTE,
    val region: String = "MX",
    val customStart: String = "",
    val customEnd: String = "",
    val customEffect: String = "",
    val lastAutomaticEffect: String = ""
) {
    companion object {
        const val DIRECCION_ABAJO = 0
        const val DIRECCION_ARRIBA = 1
        const val DIRECCION_DERECHA = 2
        const val DIRECCION_IZQUIERDA = 3

        const val HEMISFERIO_NORTE = "norte"
        const val HEMISFERIO_SUR = "sur"
    }
}

// Un archivo corrupto no debe cerrar pantallas: DataStore lo sustituye
// por preferencias vacías (valores seguros) y la lectura sigue.
private val Context.fondoDataStore by preferencesDataStore(
    name = "fondo_animado",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

private object ClavesFondo {
    val HABILITADO = booleanPreferencesKey("habilitado")
    val EFECTO = stringPreferencesKey("efecto")
    val INTENSIDAD = floatPreferencesKey("intensidad")
    val VELOCIDAD = floatPreferencesKey("velocidad")
    val DENSIDAD = floatPreferencesKey("densidad")
    val TAMANO = floatPreferencesKey("tamano")
    val OPACIDAD = floatPreferencesKey("opacidad")
    val DIRECCION = intPreferencesKey("direccion")
    val PROFUNDIDAD = floatPreferencesKey("profundidad")
    val COLOR_PRIMARIO = intPreferencesKey("color_primario")
    val COLOR_SECUNDARIO = intPreferencesKey("color_secundario")
    val AUTO_TEMPORADA = booleanPreferencesKey("auto_temporada")
    val HEMISFERIO = stringPreferencesKey("hemisferio")
    val REGION = stringPreferencesKey("region")
    val INICIO_PERSONALIZADO = stringPreferencesKey("inicio_personalizado")
    val FIN_PERSONALIZADO = stringPreferencesKey("fin_personalizado")
    val EFECTO_PERSONALIZADO = stringPreferencesKey("efecto_personalizado")
    val ULTIMO_AUTOMATICO = stringPreferencesKey("ultimo_automatico")
}

object BackgroundStore {

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO + manejadorErroresAlcance("fondos"))
    private val candado = Mutex()
    private val iniciado = AtomicBoolean(false)

    private val _estado = MutableStateFlow(BackgroundSettings())
    val estado: StateFlow<BackgroundSettings> = _estado.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    /** Error de lectura/escritura en español; null si todo va bien. */
    val error: StateFlow<String?> = _error.asStateFlow()

    @Volatile
    private var cargado = false

    val listo: Boolean get() = cargado

    fun iniciar(context: Context) {
        if (!iniciado.compareAndSet(false, true)) return
        alcance.launch {
            candado.withLock { cargarSiHaceFalta(context) }
            // Si la lectura falló, permitir reintentar en la próxima
            // entrada en vez de quedarse con los valores por defecto.
            if (!cargado) iniciado.set(false)
        }
    }

    suspend fun preparar(context: Context) {
        candado.withLock { cargarSiHaceFalta(context) }
    }

    /** Lee una vez; ante un fallo deja valores seguros y reintentable. */
    private suspend fun cargarSiHaceFalta(context: Context) {
        if (cargado) return
        val leido = leerSeguro(context)
        if (leido != null) {
            _estado.value = leido
            cargado = true
            _error.value = null
        }
        // Sin marcar cargado: la siguiente pantalla reintenta la lectura
        // en lugar de dar por buenos los valores por defecto.
    }

    /** Reintenta leer tras un error (p. ej. al volver a Temas). */
    fun reintentar(context: Context) {
        iniciado.set(false)
        iniciar(context)
    }

    fun actualizar(context: Context, transformar: (BackgroundSettings) -> BackgroundSettings) {
        val optimista = transformar(_estado.value)
        _estado.value = optimista
        alcance.launch {
            candado.withLock {
                if (!cargado) {
                    val guardado = leerSeguro(context)
                    if (guardado == null) {
                        // No sobrescribir lo guardado con valores por
                        // defecto si no se pudo leer: se reintentará.
                        return@withLock
                    }
                    _estado.value = transformar(guardado)
                    cargado = true
                }
                guardarSeguro(context, _estado.value)
            }
        }
    }

    suspend fun actualizarAhora(
        context: Context,
        transformar: (BackgroundSettings) -> BackgroundSettings
    ) {
        candado.withLock {
            if (!cargado) {
                val guardado = leerSeguro(context)
                if (guardado == null) return@withLock
                _estado.value = guardado
                cargado = true
            }
            val nuevo = transformar(_estado.value)
            _estado.value = nuevo
            guardarSeguro(context, nuevo)
        }
    }

    suspend fun restablecer(context: Context) {
        candado.withLock {
            val nuevo = BackgroundSettings(
                effect = BackgroundCatalog.desdeLegado(
                    ThemeManager.getBackgroundStyle(context)
                )
            )
            _estado.value = nuevo
            cargado = true
            guardarSeguro(context, nuevo)
        }
    }

    private suspend fun leerSeguro(context: Context): BackgroundSettings? {
        var ultimoFallo: Exception? = null
        repeat(3) { intento ->
            try {
                return leer(context)
            } catch (e: CorruptionException) {
                // El corruptionHandler ya sustituye el archivo; si aun
                // así llega, valores seguros sin cerrar la pantalla.
                _error.value = "Los ajustes de fondo estaban dañados y " +
                    "se restablecieron a valores seguros."
                return BackgroundSettings(
                    effect = BackgroundCatalog.desdeLegado(
                        ThemeManager.getBackgroundStyle(context)
                    )
                )
            } catch (e: Exception) {
                ultimoFallo = e
                if (intento < 2) delay(150L * (intento + 1))
            }
        }
        _error.value = "No se pudieron leer los ajustes de fondo; se " +
            "usan valores seguros y se reintentará al volver. (" +
            (ultimoFallo?.message ?: "error de lectura") + ")"
        return null
    }

    private suspend fun guardarSeguro(context: Context, valor: BackgroundSettings) {
        try {
            guardar(context, valor)
            _error.value = null
        } catch (e: Exception) {
            _error.value = "No se pudieron guardar los ajustes de fondo; " +
                "el cambio se mantiene en pantalla y se reintentará. (" +
                (e.message ?: e.javaClass.simpleName) + ")"
            // cargado sigue true: el próximo cambio vuelve a guardar
            // el estado completo en pantalla.
        }
    }

    private suspend fun leer(context: Context): BackgroundSettings {
        val prefs = context.fondoDataStore.data.first()
        val legado = ThemeManager.getBackgroundStyle(context)
        val efecto = prefs[ClavesFondo.EFECTO]
            ?.takeIf { BackgroundCatalog.existe(it) }
            ?: BackgroundCatalog.desdeLegado(legado)
        return BackgroundSettings(
            enabled = prefs[ClavesFondo.HABILITADO] ?: true,
            effect = efecto,
            intensity = (prefs[ClavesFondo.INTENSIDAD] ?: 1f).coerceIn(0.2f, 2f),
            speed = (prefs[ClavesFondo.VELOCIDAD] ?: 1f).coerceIn(0.1f, 3f),
            density = (prefs[ClavesFondo.DENSIDAD] ?: 1f).coerceIn(0.2f, 2.5f),
            size = (prefs[ClavesFondo.TAMANO] ?: 1f).coerceIn(0.4f, 2f),
            opacity = (prefs[ClavesFondo.OPACIDAD] ?: 1f).coerceIn(0.1f, 1f),
            direction = (prefs[ClavesFondo.DIRECCION] ?: BackgroundSettings.DIRECCION_ABAJO)
                .coerceIn(0, 3),
            depth = (prefs[ClavesFondo.PROFUNDIDAD] ?: 1f).coerceIn(0.2f, 2f),
            colorPrimary = prefs[ClavesFondo.COLOR_PRIMARIO] ?: 0,
            colorSecondary = prefs[ClavesFondo.COLOR_SECUNDARIO] ?: 0,
            autoSeason = prefs[ClavesFondo.AUTO_TEMPORADA] ?: true,
            hemisphere = prefs[ClavesFondo.HEMISFERIO]
                ?: BackgroundSettings.HEMISFERIO_NORTE,
            region = prefs[ClavesFondo.REGION] ?: "MX",
            customStart = prefs[ClavesFondo.INICIO_PERSONALIZADO] ?: "",
            customEnd = prefs[ClavesFondo.FIN_PERSONALIZADO] ?: "",
            customEffect = prefs[ClavesFondo.EFECTO_PERSONALIZADO] ?: "",
            lastAutomaticEffect = prefs[ClavesFondo.ULTIMO_AUTOMATICO] ?: ""
        )
    }

    private suspend fun guardar(context: Context, valor: BackgroundSettings) {
        context.fondoDataStore.edit { prefs ->
            prefs[ClavesFondo.HABILITADO] = valor.enabled
            prefs[ClavesFondo.EFECTO] = valor.effect
            prefs[ClavesFondo.INTENSIDAD] = valor.intensity
            prefs[ClavesFondo.VELOCIDAD] = valor.speed
            prefs[ClavesFondo.DENSIDAD] = valor.density
            prefs[ClavesFondo.TAMANO] = valor.size
            prefs[ClavesFondo.OPACIDAD] = valor.opacity
            prefs[ClavesFondo.DIRECCION] = valor.direction
            prefs[ClavesFondo.PROFUNDIDAD] = valor.depth
            prefs[ClavesFondo.COLOR_PRIMARIO] = valor.colorPrimary
            prefs[ClavesFondo.COLOR_SECUNDARIO] = valor.colorSecondary
            prefs[ClavesFondo.AUTO_TEMPORADA] = valor.autoSeason
            prefs[ClavesFondo.HEMISFERIO] = valor.hemisphere
            prefs[ClavesFondo.REGION] = valor.region
            prefs[ClavesFondo.INICIO_PERSONALIZADO] = valor.customStart
            prefs[ClavesFondo.FIN_PERSONALIZADO] = valor.customEnd
            prefs[ClavesFondo.EFECTO_PERSONALIZADO] = valor.customEffect
            prefs[ClavesFondo.ULTIMO_AUTOMATICO] = valor.lastAutomaticEffect
        }
    }
}
