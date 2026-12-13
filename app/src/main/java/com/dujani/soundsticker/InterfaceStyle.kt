package com.dujani.soundsticker

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Única fuente de verdad del estilo de interfaz.
 *
 * Antes el estilo vivía en `SharedPreferences` («theme/ui_style») y cada
 * pantalla lo escribía por su cuenta; además MIUIX se abría desde un diálogo
 * Java y desde una Activity separada. Ahora todas las escrituras pasan por
 * este almacén DataStore:
 *
 *   - `ThemeManager.getUiStyle` consulta esta caché síncrona, de modo que el
 *     código Java existente sigue funcionando sin cambios.
 *   - `ThemeManager.setUiStyle` delega aquí; nunca hay dos valores distintos.
 *   - La primera lectura migra el valor antiguo de `SharedPreferences`.
 *
 * La caché evita un `runBlocking` en cada consulta (el tema se firma y se
 * pinta muchas veces por fotograma). Se actualiza en el mismo instante en que
 * se escribe, así que nunca queda un estado viejo en memoria.
 */
object InterfaceStyleStore {
    private const val NOMBRE = "interface_style"
    private val ESTILO = intPreferencesKey("interface_style")
    private val Context.estiloDataStore by preferencesDataStore(name = NOMBRE)

    @Volatile
    private var cache: Int? = null

    private val _estado = MutableStateFlow(ThemeManager.STYLE_M3)

    /** Flujo observable para Compose; emite el estilo activo. */
    val estado: StateFlow<Int> = _estado.asStateFlow()

    /** Lee DataStore una vez al arrancar (o tras un reinicio del proceso). */
    fun cargarBloqueante(context: Context) {
        if (cache != null) return
        val guardado = runCatching {
            runBlocking(Dispatchers.IO) {
                context.estiloDataStore.data.first()[ESTILO]
            }
        }.getOrNull()
        // Migración desde la preferencia antigua. Solo se usa cuando DataStore
        // todavía no tiene valor; un `0` guardado es un dato válido.
        val migrado = if (guardado != null) {
            guardado
        } else {
            context.getSharedPreferences("theme", Context.MODE_PRIVATE)
                .getInt("ui_style", ThemeManager.STYLE_M3)
        }
        val limpio = migrado.coerceIn(
            ThemeManager.STYLE_M3, ThemeManager.STYLE_MIUIX
        )
        cache = limpio
        _estado.value = limpio
        if (guardado == null) {
            // Persistimos la migración para que el siguiente arranque ya lea
            // DataStore y no dependa de SharedPreferences.
            escribir(context, limpio)
        }
    }

    fun current(context: Context): Int {
        cache?.let { return it }
        cargarBloqueante(context)
        return cache ?: ThemeManager.STYLE_M3
    }

    fun set(context: Context, style: Int) {
        val limpio = style.coerceIn(
            ThemeManager.STYLE_M3, ThemeManager.STYLE_MIUIX
        )
        sincronizarMiuix(context, limpio)
        if (cache == limpio) {
            // Aun sin cambio de valor, se avisa para que las pantallas que
            // acaban de leer ajustes MIUIX se recompongan.
            ThemeManager.notificarCambio()
            return
        }
        cache = limpio
        _estado.value = limpio
        escribir(context, limpio)
        ThemeManager.notificarCambio()
    }

    /**
     * Los ajustes MIUIX deben reflejar el mismo estilo que DataStore; si no,
     * el panel de Temas podría decir «activo» mientras la app usa otro.
     */
    private fun sincronizarMiuix(context: Context, estilo: Int) {
        val actualMiuix = MiuixStore.load(context)
        MiuixStore.save(
            context,
            actualMiuix.copy(
                enabled = estilo == ThemeManager.STYLE_MIUIX,
                previousStyle = if (estilo == ThemeManager.STYLE_MIUIX) {
                    actualMiuix.previousStyle
                } else {
                    estilo
                }
            )
        )
    }

    private fun escribir(context: Context, style: Int) {
        runCatching {
            runBlocking(Dispatchers.IO) {
                context.estiloDataStore.edit { prefs ->
                    prefs[ESTILO] = style
                }
            }
        }
    }
}
