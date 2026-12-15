package com.dujani.soundsticker

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Identidad (perfil de dispositivo) que se anuncia a WhatsApp al vincular.
 *
 * WhatsApp muestra el dispositivo como `aplicación (sistema)`. El «tipo»
 * decide qué tupla de Baileys se usa y, sobre todo, qué tipo de plataforma
 * recibe el servidor:
 *
 * · ubuntu / windows / macOS → navegador de escritorio
 * · android                 → Android (el sistema es el nombre del teléfono)
 * · baileys                 → cliente de escritorio Baileys
 *
 * DataStore es el origen de verdad. `perfil.json` se materializa a partir de
 * la identidad seleccionada porque el motor Node lo sigue leyendo desde disco.
 * La sesión ya vinculada no se toca: cambiar de identidad solo afecta a la
 * próxima vinculación, como exige WhatsApp.
 */
data class IdentidadWhatsApp(
    val id: String,
    val tipo: String,
    /** Componente visible de la aplicación: Chrome, Edge, Android… */
    val nombre: String,
    /** Sistema mostrado o, en Android, nombre del dispositivo. */
    val sistema: String,
    val version: String,
    val predeterminada: Boolean = false
) {
    val esAndroid: Boolean get() = tipo == TIPO_ANDROID

    /** Lo que WhatsApp mostrará en Dispositivos vinculados. */
    val etiqueta: String
        get() = if (esAndroid) "Android ($sistema)" else "$nombre ($sistema)"

    val tipoLegible: String
        get() = when (tipo) {
            TIPO_UBUNTU -> "Ubuntu / Linux"
            TIPO_WINDOWS -> "Windows"
            TIPO_MACOS -> "macOS"
            TIPO_ANDROID -> "Android"
            TIPO_BAILEYS -> "Baileys"
            else -> tipo
        }

    /** Tupla [sistema, aplicación, versión] que consume Baileys. */
    fun navegador(): List<String> = when (tipo) {
        TIPO_ANDROID -> listOf(sistema, "Android", "")
        TIPO_MACOS -> listOf(sistema, nombre, version)
        else -> listOf(sistema, nombre, version)
    }

    fun aJson(): JSONObject = JSONObject()
        .put("nombre", nombre)
        .put("sistema", sistema)
        .put("version", version)
        .put("tipo", tipo)
        // Alias que también entiende el motor Node de versiones anteriores.
        .put("plataforma", tipo)
        .put("aplicacion", nombre)
        .put("dispositivo", if (esAndroid) sistema else "")

    companion object {
        const val TIPO_UBUNTU = "ubuntu"
        const val TIPO_WINDOWS = "windows"
        const val TIPO_MACOS = "macOS"
        const val TIPO_ANDROID = "android"
        const val TIPO_BAILEYS = "baileys"

        val TIPOS = listOf(
            TIPO_UBUNTU,
            TIPO_WINDOWS,
            TIPO_MACOS,
            TIPO_ANDROID,
            TIPO_BAILEYS
        )

        const val VERSION_UBUNTU = "22.04.4"
        const val VERSION_WINDOWS = "10.0.22631"
        const val VERSION_MACOS = "14.4.1"
        const val VERSION_BAILEYS = "6.5.0"

        const val ID_POR_DEFECTO = "preset-ubuntu"

        val POR_DEFECTO = IdentidadWhatsApp(
            id = ID_POR_DEFECTO,
            tipo = TIPO_UBUNTU,
            nombre = "Chrome",
            sistema = "Ubuntu",
            version = VERSION_UBUNTU,
            predeterminada = true
        )

        /** Identidades que ofrece RESTAURAR. Sus IDs son estables. */
        fun presets(): List<IdentidadWhatsApp> = listOf(
            POR_DEFECTO,
            IdentidadWhatsApp(
                id = "preset-windows",
                tipo = TIPO_WINDOWS,
                nombre = "Edge",
                sistema = "Windows",
                version = VERSION_WINDOWS
            ),
            IdentidadWhatsApp(
                id = "preset-macos",
                tipo = TIPO_MACOS,
                nombre = "Safari",
                sistema = "Mac OS",
                version = VERSION_MACOS
            ),
            IdentidadWhatsApp(
                id = "preset-android",
                tipo = TIPO_ANDROID,
                nombre = "Android",
                sistema = "Android",
                version = ""
            ),
            IdentidadWhatsApp(
                id = "preset-baileys",
                tipo = TIPO_BAILEYS,
                nombre = "WhatsApp Web",
                sistema = "Baileys",
                version = VERSION_BAILEYS
            )
        )
    }
}

data class EstadoIdentidades(
    val perfiles: List<IdentidadWhatsApp>,
    val seleccionada: String
) {
    val actual: IdentidadWhatsApp
        get() = perfiles.firstOrNull { it.id == seleccionada }
            ?: perfiles.firstOrNull { it.predeterminada }
            ?: perfiles.firstOrNull()
            ?: IdentidadWhatsApp.POR_DEFECTO
}

private val Context.identidadWaDataStore by preferencesDataStore(name = "whatsapp_identidad")

private object ClavesIdentidad {
    val PERFILES = stringPreferencesKey("perfiles")
    val SELECCIONADA = stringPreferencesKey("seleccionada")
}

object WhatsAppIdentidad {

    const val MAX_TEXTO = 40
    const val MAX_VERSION = 20

    private fun limpiar(valor: String): String =
        valor.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ").trim()

    private fun versionPorTipo(tipo: String, actual: String): String = when (tipo) {
        IdentidadWhatsApp.TIPO_ANDROID -> ""
        IdentidadWhatsApp.TIPO_UBUNTU ->
            actual.ifBlank { IdentidadWhatsApp.VERSION_UBUNTU }
        IdentidadWhatsApp.TIPO_WINDOWS ->
            actual.ifBlank { IdentidadWhatsApp.VERSION_WINDOWS }
        IdentidadWhatsApp.TIPO_MACOS ->
            actual.ifBlank { IdentidadWhatsApp.VERSION_MACOS }
        IdentidadWhatsApp.TIPO_BAILEYS ->
            actual.ifBlank { IdentidadWhatsApp.VERSION_BAILEYS }
        else -> actual
    }

    private fun sistemaPorTipo(tipo: String, actual: String): String = when (tipo) {
        IdentidadWhatsApp.TIPO_UBUNTU -> actual.ifBlank { "Ubuntu" }
        IdentidadWhatsApp.TIPO_WINDOWS -> actual.ifBlank { "Windows" }
        IdentidadWhatsApp.TIPO_MACOS -> actual.ifBlank { "Mac OS" }
        IdentidadWhatsApp.TIPO_BAILEYS -> actual.ifBlank { "Baileys" }
        IdentidadWhatsApp.TIPO_ANDROID -> actual.ifBlank { "Android" }
        else -> actual
    }

    private fun nombrePorTipo(tipo: String, actual: String): String = when (tipo) {
        IdentidadWhatsApp.TIPO_ANDROID -> "Android"
        IdentidadWhatsApp.TIPO_UBUNTU -> actual.ifBlank { "Chrome" }
        IdentidadWhatsApp.TIPO_WINDOWS -> actual.ifBlank { "Edge" }
        IdentidadWhatsApp.TIPO_MACOS -> actual.ifBlank { "Safari" }
        IdentidadWhatsApp.TIPO_BAILEYS -> actual.ifBlank { "WhatsApp Web" }
        else -> actual
    }

    /** Valida y normaliza una identidad antes de persistirla. */
    fun normalizar(identidad: IdentidadWhatsApp): Result<IdentidadWhatsApp> {
        val tipo = identidad.tipo.takeIf { it in IdentidadWhatsApp.TIPOS }
            ?: IdentidadWhatsApp.TIPO_UBUNTU
        val nombre = nombrePorTipo(tipo, limpiar(identidad.nombre))
        val sistema = sistemaPorTipo(tipo, limpiar(identidad.sistema))
        val version = versionPorTipo(tipo, limpiar(identidad.version))
        // 102: exceso = error visible, nunca truncado silencioso.
        if (nombre.length > MAX_TEXTO || sistema.length > MAX_TEXTO) {
            return Result.failure(IllegalArgumentException(
                "El nombre y el sistema admiten hasta $MAX_TEXTO caracteres."
            ))
        }
        if (version.length > MAX_VERSION) {
            return Result.failure(IllegalArgumentException(
                "La versión admite hasta $MAX_VERSION caracteres."
            ))
        }
        if (nombre.length !in 1..MAX_TEXTO) {
            return Result.failure(IllegalArgumentException(
                if (tipo == IdentidadWhatsApp.TIPO_ANDROID)
                    "El nombre del dispositivo debe tener entre 1 y 40 caracteres."
                else "La aplicación debe tener entre 1 y 40 caracteres."
            ))
        }
        if (sistema.length !in 1..MAX_TEXTO) {
            return Result.failure(IllegalArgumentException(
                if (tipo == IdentidadWhatsApp.TIPO_ANDROID)
                    "El nombre del teléfono debe tener entre 1 y 40 caracteres."
                else "El sistema debe tener entre 1 y 40 caracteres."
            ))
        }
        return Result.success(
            IdentidadWhatsApp(
                id = identidad.id,
                tipo = tipo,
                nombre = nombre,
                sistema = sistema,
                version = version,
                predeterminada = identidad.predeterminada
            )
        )
    }

    private fun serializar(estado: EstadoIdentidades): String {
        val array = JSONArray()
        for (perfil in estado.perfiles) {
            array.put(
                JSONObject()
                    .put("id", perfil.id)
                    .put("tipo", perfil.tipo)
                    .put("nombre", perfil.nombre)
                    .put("sistema", perfil.sistema)
                    .put("version", perfil.version)
                    .put("predeterminada", perfil.predeterminada)
            )
        }
        return JSONObject()
            .put("version", 1)
            .put("seleccionada", estado.seleccionada)
            .put("perfiles", array)
            .toString()
    }

    private fun deserializar(texto: String?): EstadoIdentidades? {
        if (texto.isNullOrBlank()) return null
        return runCatchingSeguro {
            val datos = JSONObject(texto)
            val array = datos.optJSONArray("perfiles") ?: return null
            val perfiles = ArrayList<IdentidadWhatsApp>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val tipo = item.optString("tipo").ifBlank {
                    // Compatibilidad con la primera versión del almacén.
                    when {
                        item.optString("plataforma") == IdentidadWhatsApp.TIPO_ANDROID ->
                            IdentidadWhatsApp.TIPO_ANDROID
                        else -> IdentidadWhatsApp.TIPO_UBUNTU
                    }
                }
                val nombre = item.optString("nombre")
                val sistema = item.optString("sistema")
                val version = item.optString("version")
                if (nombre.isBlank() || sistema.isBlank()) continue
                val id = item.optString("id").ifBlank { "perfil-${UUID.randomUUID()}" }
                perfiles.add(
                    IdentidadWhatsApp(
                        id = id,
                        tipo = tipo,
                        nombre = nombre.take(MAX_TEXTO),
                        sistema = sistema.take(MAX_TEXTO),
                        version = version.take(MAX_VERSION),
                        predeterminada = item.optBoolean("predeterminada")
                    )
                )
            }
            if (perfiles.isEmpty()) null
            else EstadoIdentidades(
                perfiles = perfiles,
                seleccionada = datos.optString("seleccionada")
            )
        }.getOrNull()
    }

    private fun leerEstado(context: Context): EstadoIdentidades {
        val prefs = runCatchingSeguro {
            runBlocking(Dispatchers.IO) { context.identidadWaDataStore.data.first() }
        }.getOrNull()
        val crudo = prefs?.get(ClavesIdentidad.PERFILES)
        val guardado = deserializar(crudo)
        if (guardado != null) {
            val seleccion = guardado.seleccionada.takeIf { id ->
                guardado.perfiles.any { it.id == id }
            } ?: guardado.actual.id
            return guardado.copy(seleccionada = seleccion)
        }
        val inicial = EstadoIdentidades(
            perfiles = IdentidadWhatsApp.presets(),
            seleccionada = IdentidadWhatsApp.ID_POR_DEFECTO
        )
        if (!crudo.isNullOrBlank() || prefs == null) {
            // Almacén corrupto o ilegible (87): copia de rescate y NO se
            // sobrescribe; los personalizados no se pierden en silencio.
            // Solo un guardado expreso del usuario sustituye el almacén.
            runCatchingSeguro {
                val copia = File(
                    context.filesDir,
                    "whatsapp_identidad_corrupto-" +
                        (crudo?.hashCode()?.toUInt()?.toString(16) ?: "ilegible") +
                        ".json"
                )
                if (!copia.exists()) {
                    copia.writeText(crudo ?: "(almacén ilegible)")
                }
            }
            return inicial
        }
        escribirEstado(context, inicial)
        return inicial
    }

    /** Estado actual; nunca devuelve una lista vacía. */
    fun leer(context: Context): EstadoIdentidades = leerEstado(context)

    /** Devuelve el fallo real en vez de tragarlo (87). */
    private fun escribirEstado(
        context: Context,
        estado: EstadoIdentidades
    ): Result<Unit> = runCatchingSeguro {
        runBlocking(Dispatchers.IO) {
            context.identidadWaDataStore.edit { prefs ->
                prefs[ClavesIdentidad.PERFILES] = serializar(estado)
                prefs[ClavesIdentidad.SELECCIONADA] = estado.seleccionada
            }
        }
    }

    /**
     * Escribe `perfil.json` con la identidad seleccionada. El motor Node lo
     * lee inmediatamente antes de crear el socket de vinculación.
     */
    fun sincronizar(context: Context): Result<IdentidadWhatsApp> = runCatchingSeguro {
        val actual = leerEstado(context).actual
        val archivo = WhatsAppPerfil.archivo(context)
        archivo.parentFile?.mkdirs()
        val temporal = File(archivo.parentFile, "${archivo.name}.tmp")
        temporal.writeText(actual.aJson().toString(2) + "\n")
        if (!temporal.renameTo(archivo)) {
            archivo.writeText(actual.aJson().toString(2) + "\n")
            temporal.delete()
        }
        actual
    }

    /** Crea o reemplaza un perfil. Si está seleccionado, lo materializa. */
    fun guardar(context: Context, identidad: IdentidadWhatsApp): Result<IdentidadWhatsApp> {
        val normalizada = normalizar(identidad).getOrElse { return Result.failure(it) }
        val estado = leerEstado(context)
        val existente = estado.perfiles.indexOfFirst { it.id == normalizada.id }
        val id = if (existente >= 0) {
            normalizada.id
        } else if (normalizada.id.isBlank()) {
            "perfil-${UUID.randomUUID()}"
        } else {
            normalizada.id
        }
        val conId = normalizada.copy(id = id)
        val perfiles = estado.perfiles.toMutableList()
        if (existente >= 0) perfiles[existente] = conId else perfiles.add(conId)
        val seleccion = if (estado.seleccionada == id || existente < 0) {
            // Un perfil nuevo se adopta solo si aún no hay uno elegido.
            if (existente < 0) estado.seleccionada else id
        } else {
            estado.seleccionada
        }
        val nuevo = EstadoIdentidades(perfiles, seleccion)
        escribirEstado(context, nuevo).getOrElse { return Result.failure(it) }
        if (nuevo.actual.id == id) {
            sincronizar(context).getOrElse { return Result.failure(it) }
        }
        return Result.success(conId)
    }

    fun seleccionar(context: Context, id: String): Result<EstadoIdentidades> {
        val estado = leerEstado(context)
        if (estado.perfiles.none { it.id == id }) {
            return Result.failure(IllegalArgumentException("El perfil ya no existe."))
        }
        val nuevo = estado.copy(seleccionada = id)
        escribirEstado(context, nuevo).getOrElse { return Result.failure(it) }
        sincronizar(context).getOrElse { return Result.failure(it) }
        return Result.success(nuevo)
    }

    fun duplicar(context: Context, id: String): Result<IdentidadWhatsApp> {
        val estado = leerEstado(context)
        val original = estado.perfiles.firstOrNull { it.id == id }
            ?: return Result.failure(IllegalArgumentException("El perfil ya no existe."))
        val copia = original.copy(
            id = "perfil-${UUID.randomUUID()}",
            nombre = original.nombre.take(MAX_TEXTO - 8) + " (copia)",
            predeterminada = false
        )
        return guardar(context, copia)
    }

    fun eliminar(context: Context, id: String): Result<EstadoIdentidades> {
        val estado = leerEstado(context)
        if (estado.perfiles.size <= 1) {
            return Result.failure(IllegalArgumentException(
                "Debe quedar al menos un perfil."
            ))
        }
        val restantes = estado.perfiles.filterNot { it.id == id }
        if (restantes.size == estado.perfiles.size) {
            return Result.failure(IllegalArgumentException("El perfil ya no existe."))
        }
        var perfiles = restantes
        // Si se borra el predeterminado, el primero asume ese papel.
        if (perfiles.none { it.predeterminada }) {
            perfiles = perfiles.mapIndexed { indice, perfil ->
                if (indice == 0) perfil.copy(predeterminada = true) else perfil
            }
        }
        val seleccion = if (estado.seleccionada == id) perfiles.first().id
        else estado.seleccionada
        val nuevo = EstadoIdentidades(perfiles, seleccion)
        escribirEstado(context, nuevo).getOrElse { return Result.failure(it) }
        sincronizar(context).getOrElse { return Result.failure(it) }
        return Result.success(nuevo)
    }

    fun predeterminar(context: Context, id: String): Result<EstadoIdentidades> {
        val estado = leerEstado(context)
        if (estado.perfiles.none { it.id == id }) {
            return Result.failure(IllegalArgumentException("El perfil ya no existe."))
        }
        val perfiles = estado.perfiles.map { it.copy(predeterminada = it.id == id) }
        val nuevo = estado.copy(perfiles = perfiles)
        escribirEstado(context, nuevo).getOrElse { return Result.failure(it) }
        return Result.success(nuevo)
    }

    /**
     * Restaura los presets de fábrica. Conserva los perfiles personalizados
     * que tengan un identificador propio y repara los presets modificados.
     */
    fun restaurar(context: Context): Result<EstadoIdentidades> {
        val estado = leerEstado(context)
        val personalizados = estado.perfiles.filter { !it.id.startsWith("preset-") }
        val presets = IdentidadWhatsApp.presets()
        val predeterminada = estado.perfiles.firstOrNull { it.predeterminada }
            ?.takeIf { it.id.startsWith("preset-") }?.id
            ?: IdentidadWhatsApp.ID_POR_DEFECTO
        val perfiles = personalizados + presets.map {
            it.copy(predeterminada = it.id == predeterminada)
        }
        val seleccion = perfiles.firstOrNull { it.id == estado.seleccionada }?.id
            ?: IdentidadWhatsApp.ID_POR_DEFECTO
        val nuevo = EstadoIdentidades(perfiles, seleccion)
        escribirEstado(context, nuevo).getOrElse { return Result.failure(it) }
        sincronizar(context).getOrElse { return Result.failure(it) }
        return Result.success(nuevo)
    }

    /** Valida el perfil sin escribir nada; lo usan la vista previa y las pruebas. */
    fun vistaPrevia(identidad: IdentidadWhatsApp): String =
        normalizar(identidad).map { it.etiqueta }.getOrElse { "Perfil no válido" }
}
