/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

    /**
     * Hubo una elección explícita ([set]) antes de completar la primera
     * lectura. Sin esta marca, `cargarBloqueante` leía DataStore todavía
     * sin el valor recién elegido (la escritura es asíncrona) y pisaba la
     * caché optimista con el estilo anterior: la interfaz volvía sola al
     * estilo previo y los ajustes del estilo elegido dejaban de aplicar.
     */
    @Volatile
    private var eleccionExplicita = false

    // 111/112: escritura asíncrona ordenada y «no cargado» distinto de
    // «sin valor guardado» (un fallo de lectura no migra ni sobrescribe).
    private val alcance = CoroutineScope(
        SupervisorJob() + Dispatchers.IO.limitedParallelism(1)
    )

    @Volatile
    private var cargado = false

    @Volatile
    private var ultimoIntentoCarga = 0L

    private val _estado = MutableStateFlow(ThemeManager.STYLE_M3)

    /** Flujo observable para Compose; emite el estilo activo. */
    val estado: StateFlow<Int> = _estado.asStateFlow()

    /** Lee DataStore una vez al arrancar (o tras un reinicio del proceso). */
    fun cargarBloqueante(context: Context) {
        if (cargado) return
        if (eleccionExplicita) {
            // La elección ya está en caché y su escritura va en camino;
            // leer ahora devolvería el valor anterior y la pisaría.
            cargado = true
            return
        }
        val ahora = System.currentTimeMillis()
        if (cache != null && ahora - ultimoIntentoCarga < 5000L) return
        ultimoIntentoCarga = ahora
        val lectura = runCatchingSeguro {
            runBlocking(Dispatchers.IO) {
                context.estiloDataStore.data.first()[ESTILO]
            }
        }
        if (lectura.isFailure) {
            // 112: provisional desde la preferencia antigua, sin marcar
            // cargado y sin escribir la migración sobre lo guardado.
            if (cache == null) {
                val provisional = context
                    .getSharedPreferences("theme", Context.MODE_PRIVATE)
                    .getInt("ui_style", ThemeManager.STYLE_M3)
                    .coerceIn(ThemeManager.STYLE_M3, ThemeManager.STYLE_MIUIX)
                cache = provisional
                _estado.value = provisional
            }
            return
        }
        if (eleccionExplicita) {
            // La elección llegó mientras se leía: manda la caché.
            cargado = true
            return
        }
        cargado = true
        val guardado = lectura.getOrNull()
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
        if (!cargado) cargarBloqueante(context)
        return cache ?: ThemeManager.STYLE_M3
    }

    fun set(context: Context, style: Int) {
        val limpio = style.coerceIn(
            ThemeManager.STYLE_M3, ThemeManager.STYLE_MIUIX
        )
        eleccionExplicita = true
        sincronizarMiuix(context, limpio)
        if (cache == limpio) {
            // Si la primera lectura aún no terminó, la caché puede ser
            // provisional: la elección explícita debe persistirse igual.
            if (!cargado) escribir(context, limpio)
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

    @Volatile
    private var trabajoEscritura: Job? = null

    /** Espera a que la escritura del estilo llegue a disco. */
    fun esperarPersistencia() {
        val trabajo = trabajoEscritura
        if (trabajo != null) runCatchingSeguro { runBlocking { trabajo.join() } }
    }

    private fun escribir(context: Context, style: Int) {
        // 111: en segundo plano y en orden; la caché ya es optimista.
        // Elegir estilo es una decisión explícita: se escribe aunque la
        // primera lectura hubiera fallado.
        val app = context.applicationContext
        trabajoEscritura = alcance.launch {
            var intento = 0
            while (intento < 3) {
                try {
                    app.estiloDataStore.edit { prefs ->
                        prefs[ESTILO] = style
                    }
                    cargado = true
                    return@launch
                } catch (_: Exception) {
                    intento++
                    if (intento < 3) delay(300L * intento)
                }
            }
        }
    }
}
