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
 * WhatsApp muestra el dispositivo como `aplicación (sistema)` para
 * navegadores, y solo el texto de `os` para DESKTOP/ANDROID_PHONE.
 * El «tipo»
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
    /**
     * Navegador/agente que WhatsApp pone delante: conocido (Chrome,
     * Edge, Firefox…) o personalizado («Mi agente»). Con nombre
     * personalizado y sistema personalizado se ve tal cual:
     * «Mi agente (Mi sistema)», sin Chrome ni otro predeterminado.
     */
    val nombre: String,
    /** Sistema mostrado o, en Android, nombre del dispositivo. */
    val sistema: String,
    val version: String,
    val predeterminada: Boolean = false
) {
    val esAndroid: Boolean get() = tipo == TIPO_ANDROID

    /** Lo que WhatsApp mostrará en Dispositivos vinculados, exacto. */
    val etiqueta: String
        get() = WhatsAppIdentidad.identidadAnunciada(this)

    /**
     * Tipo que se muestra en la interfaz: una identidad personalizada
     * no se presenta como «Ubuntu / Linux» aunque su tipo interno de
     * plataforma sea ubuntu; solo los presets de fábrica llevan el
     * nombre de su sistema.
     */
    val tipoVisible: String
        get() = if (WhatsAppIdentidad.esPersonalizada(this)) {
            "Personalizada"
        } else {
            tipoLegible
        }

    val tipoLegible: String
        get() = when (tipo) {
            TIPO_UBUNTU -> "Ubuntu / Linux"
            TIPO_WINDOWS -> "Windows"
            TIPO_MACOS -> "macOS"
            TIPO_ANDROID -> "Android"
            TIPO_BAILEYS -> "Baileys"
            else -> tipo
        }

    /**
     * Tupla [sistema, aplicación, versión] que consume Baileys: la
     * anunciada de verdad. Con nombre personalizado la aplicación
     * es Desktop (platformType DESKTOP) y el sistema es la etiqueta
     * tal como se escribió, para que se vea solo esa etiqueta.
     */
    fun navegador(): List<String> = WhatsAppIdentidad.tuplaAnunciada(this)

    fun aJson(): JSONObject = JSONObject()
        .put("nombre", nombre)
        .put("sistema", sistema)
        .put("version", version)
        .put("tipo", tipo)
        // Alias que también entiende el motor Node de versiones anteriores.
        .put("plataforma", tipo)
        .put("aplicacion", nombre)
        .put("navegador", nombre)
        .put("dispositivo", if (esAndroid) sistema else "")
        .put("anunciada", WhatsAppIdentidad.identidadAnunciada(this))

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
            // «WhatsApp Web» no existe en el enum PlatformType de
            // Baileys y se anunciaba como Chrome (Baileys) sin decirlo:
            // el preset nombra ya lo que WhatsApp mostrará.
            IdentidadWhatsApp(
                id = "preset-baileys",
                tipo = TIPO_BAILEYS,
                nombre = "Chrome",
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



    /**
     * Valida y normaliza una identidad antes de persistirla. Aplicación
     * y sistema vacíos son error visible: antes se rellenaban en
     * silencio con Chrome/Ubuntu y GUARDAR parecía aceptar lo escrito
     * cuando guardaba otra cosa. La versión vacía sí toma la del tipo
     * (es opcional) y en Android el nombre es siempre «Android».
     */
    fun normalizar(identidad: IdentidadWhatsApp): Result<IdentidadWhatsApp> {
        val tipo = identidad.tipo.takeIf { it in IdentidadWhatsApp.TIPOS }
            ?: IdentidadWhatsApp.TIPO_UBUNTU
        val nombre = if (tipo == IdentidadWhatsApp.TIPO_ANDROID) {
            "Android"
        } else {
            // Capitalización exacta de las aplicaciones conocidas: el
            // mapa companion de Baileys distingue «Chrome» de «chrome»
            // (este último caería en OTHER_WEB_CLIENT en el código).
            aplicacionConocida(limpiar(identidad.nombre))
                ?: limpiar(identidad.nombre)
        }
        val sistema = limpiar(identidad.sistema)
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
                else "El navegador/agente debe tener entre 1 y 40 caracteres."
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
        // En Android el nombre se fuerza a «Android» al normalizar, así
        // que la copia se distinguía en nada (misma etiqueta que el
        // original): el «(copia)» va en el nombre del teléfono.
        val copia = if (original.esAndroid) {
            original.copy(
                id = "perfil-${UUID.randomUUID()}",
                sistema = original.sistema.take(MAX_TEXTO - 8) + " (copia)",
                predeterminada = false
            )
        } else {
            original.copy(
                id = "perfil-${UUID.randomUUID()}",
                nombre = original.nombre.take(MAX_TEXTO - 8) + " (copia)",
                predeterminada = false
            )
        }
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
        val seleccion = if (estado.seleccionada == id) {
            perfiles.firstOrNull { it.predeterminada }?.id
                ?: perfiles.first().id
        } else {
            estado.seleccionada
        }
        val nuevo = EstadoIdentidades(perfiles, seleccion)
        escribirEstado(context, nuevo).getOrElse { return Result.failure(it) }
        sincronizar(context).getOrElse { return Result.failure(it) }
        return Result.success(nuevo)
    }

    /**
     * HACER PREDETERMINADA deja esa identidad también como elegida y
     * la materializa en perfil.json: antes solo marcaba la casilla y
     * la anunciada al vincular seguía siendo la elegida anterior.
     * USAR (seleccionar) y HACER PREDETERMINADA persisten en
     * DataStore y sobreviven a cerrar/abrir y a actualizar la app.
     */
    internal fun aplicarPredeterminada(
        estado: EstadoIdentidades,
        id: String
    ): EstadoIdentidades? {
        if (estado.perfiles.none { it.id == id }) return null
        val perfiles = estado.perfiles.map {
            it.copy(predeterminada = it.id == id)
        }
        return EstadoIdentidades(perfiles = perfiles, seleccionada = id)
    }

    fun predeterminar(context: Context, id: String): Result<EstadoIdentidades> {
        val nuevo = aplicarPredeterminada(leerEstado(context), id)
            ?: return Result.failure(
                IllegalArgumentException("El perfil ya no existe.")
            )
        escribirEstado(context, nuevo).getOrElse { return Result.failure(it) }
        sincronizar(context).getOrElse { return Result.failure(it) }
        return Result.success(nuevo)
    }

    /**
     * Restaura los presets de fábrica. Conserva los perfiles personalizados
     * que tengan un identificador propio y repara los presets modificados.
     */
    fun restaurar(context: Context): Result<EstadoIdentidades> {
        val nuevo = fusionarPresets(leerEstado(context))
        escribirEstado(context, nuevo).getOrElse { return Result.failure(it) }
        sincronizar(context).getOrElse { return Result.failure(it) }
        return Result.success(nuevo)
    }

    /**
     * Fusión pura de RESTAURAR (comprobable sin Android): presets de
     * fábrica reparados + personalizados conservados, con UNA sola
     * predeterminada. Antes, si la predeterminada era un perfil
     * personalizado, este conservaba su marca y además el preset
     * Ubuntu recibía la suya: dos «PREDETERMINADA» a la vez. Ahora la
     * predeterminada anterior se respeta sea preset o personalizada.
     */
    internal fun fusionarPresets(estado: EstadoIdentidades): EstadoIdentidades {
        val personalizados = estado.perfiles
            .filter { !it.id.startsWith("preset-") }
        // Si un estado anterior ya traía dos predeterminadas (el fallo
        // que esto corrige), manda la que está en uso.
        val marcadas = estado.perfiles.filter { it.predeterminada }
        val predeterminada = marcadas
            .firstOrNull { it.id == estado.seleccionada }?.id
            ?: marcadas.firstOrNull()?.id
            ?: IdentidadWhatsApp.ID_POR_DEFECTO
        val perfiles = (personalizados + IdentidadWhatsApp.presets()).map {
            it.copy(predeterminada = it.id == predeterminada)
        }
        val seleccion = perfiles
            .firstOrNull { it.id == estado.seleccionada }?.id
            ?: IdentidadWhatsApp.ID_POR_DEFECTO
        return EstadoIdentidades(perfiles, seleccion)
    }

    /**
     * Aplicaciones que el protocolo admite como identidad: son los
     * valores del enum DeviceProps.PlatformType / companion web
     * client de Baileys. Otra aplicación inventada se anuncia como
     * DESKTOP con la etiqueta escrita en `os`, que WhatsApp
     * muestra sola, sin navegador delante.
     */
    val APLICACIONES_CONOCIDAS = listOf(
        "Chrome", "Edge", "Firefox", "IE", "Opera", "Safari", "Desktop"
    )

    fun aplicacionConocida(nombre: String): String? =
        APLICACIONES_CONOCIDAS.firstOrNull {
            it.equals(nombre.trim(), ignoreCase = true)
        }

    /** Sistemas genéricos de fábrica por tipo de plataforma. */
    private val SISTEMAS_GENERICOS = setOf(
        "ubuntu", "linux", "windows", "mac os", "macos", "baileys",
        "android"
    )

    /**
     * Personalizada de verdad: aplicación no conocida o sistema que
     * no es el genérico de su tipo. Esas no se presentan ni se
     * anuncian como Ubuntu/Linux.
     */
    fun esPersonalizada(identidad: IdentidadWhatsApp): Boolean {
        if (identidad.esAndroid) {
            return identidad.sistema.trim().lowercase() != "android"
        }
        return aplicacionConocida(identidad.nombre) == null ||
            identidad.sistema.trim().lowercase() !in SISTEMAS_GENERICOS
    }

    /**
     * Sistema (texto libre entre paréntesis) que se envía de verdad
     * al registrar el dispositivo:
     *
     * · aplicación conocida: el sistema tal cual («Mi equipo»).
     * · nombre personalizado con sistema también personalizado: la
     *   etiqueta completa tal como se escribió, «Sistema (Oficial)»,
     *   para que no se pierda ninguna de las dos partes.
     * · nombre personalizado con sistema genérico sin tocar
     *   (Ubuntu, Windows…): solo el nombre personalizado, sin que
     *   aparezca Ubuntu/Linux en Dispositivos vinculados.
     */
    fun sistemaAnunciado(identidad: IdentidadWhatsApp): String {
        val normalizada = normalizar(identidad).getOrNull()
            ?: return identidad.sistema
        if (normalizada.esAndroid) return normalizada.sistema
        if (aplicacionConocida(normalizada.nombre) != null) {
            return normalizada.sistema
        }
        return if (
            normalizada.sistema.trim().lowercase() in SISTEMAS_GENERICOS
        ) {
            normalizada.nombre
        } else {
            "${normalizada.nombre} (${normalizada.sistema})"
        }
    }

    /**
     * Tupla [sistema, aplicación, versión] que el motor envía al
     * vincular (QR y registro con código). Aplicación conocida:
     * esa aplicación y el sistema libre. Nombre personalizado:
     * Desktop (platformType DESKTOP, que WhatsApp muestra como
     * solo el texto de `os`) y la etiqueta tal como se escribió
     * en `os`, sin «Chrome» ni ningún nombre delante. En el
     * flujo con código, companion_hello se valida aparte con la
     * combinación canónica; el registro conserva esta tupla.
     */
    fun tuplaAnunciada(identidad: IdentidadWhatsApp): List<String> {
        val normalizada = normalizar(identidad).getOrNull()
            ?: return listOf(identidad.sistema, identidad.nombre, identidad.version)
        if (normalizada.esAndroid) {
            return listOf(normalizada.sistema, "Android", "")
        }
        val aplicacion = aplicacionConocida(normalizada.nombre) ?: "Desktop"
        return listOf(
            sistemaAnunciado(normalizada), aplicacion, normalizada.version
        )
    }

    /**
     * Identidad que WhatsApp anunciará de verdad en Dispositivos
     * vinculados: navegador conocido como «Aplicación (sistema)»;
     * DESKTOP y ANDROID_PHONE muestran solo el texto de `os`, así
     * que el nombre personalizado se ve tal como se escribió,
     * sin ningún nombre delante.
     */
    fun identidadAnunciada(identidad: IdentidadWhatsApp): String {
        if (normalizar(identidad).isFailure) return "Perfil no válido"
        val tupla = tuplaAnunciada(identidad)
        return if (tupla[1] == "Desktop" || tupla[1] == "Android") {
            tupla[0]
        } else {
            "${tupla[1]} (${tupla[0]})"
        }
    }

    /** Vista previa de lo anunciado; la usan el editor y las pruebas. */
    fun vistaPrevia(identidad: IdentidadWhatsApp): String =
        identidadAnunciada(identidad)
}
