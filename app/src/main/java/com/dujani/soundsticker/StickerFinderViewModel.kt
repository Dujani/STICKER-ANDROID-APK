/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Application
import android.content.ContentUris
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dujani.soundsticker.MediaImporter
import com.dujani.soundsticker.PackValidator
import com.dujani.soundsticker.StickerPackBuilder
import com.dujani.soundsticker.UniversalZip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class StickerFileKind { ZIP, STK }

enum class StickerSort { NAME, DATE, SIZE }

data class FoundStickerFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val modified: Long,
    val path: String,
    val kind: StickerFileKind,
    val duplicate: Boolean = false
) {
    val id: String get() = uri.toString()
}

data class StickerImportOutcome(
    val name: String,
    val ok: Boolean,
    val message: String,
    val packId: String? = null,
    val packName: String? = null
)

data class StickerFinderState(
    val scanning: Boolean = false,
    val scanned: Int = 0,
    val current: String = "",
    val files: List<FoundStickerFile> = emptyList(),
    val selected: Set<String> = emptySet(),
    val filter: StickerFileKind? = null,
    val sort: StickerSort = StickerSort.NAME,
    val importing: Boolean = false,
    val message: String? = null,
    val outcomes: List<StickerImportOutcome> = emptyList(),
    val needsAllFilesAccess: Boolean = false,
    /** Resultados de un escaneo cancelado: parciales, no completos. */
    val parcial: Boolean = false
)

/**
 * Escanea árboles SAF y la tabla de Descargas de MediaStore, sin pedir
 * permisos de almacenamiento amplios. La importación reutiliza el mismo
 * UniversalZip/PackImporter del motor existente: no hay un segundo motor.
 */
class StickerFinderViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(StickerFinderState())
    val state: StateFlow<StickerFinderState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var importJob: Job? = null
    // Token por trabajo: escaneos e importación son excluyentes y un
    // trabajo antiguo (cancelado o sustituido) nunca pisa al nuevo.
    private val generacion = AtomicLong(0)
    private fun vigente(token: Long) = token == generacion.get()

    private fun str(id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    private fun plural(id: Int, quantity: Int, vararg args: Any): String =
        getApplication<Application>().resources
            .getQuantityString(id, quantity, *args)

    fun setFilter(filter: StickerFileKind?) {
        _state.update { it.copy(filter = filter) }
    }

    fun setSort(sort: StickerSort) {
        _state.update { it.copy(sort = sort) }
    }

    fun toggle(file: FoundStickerFile) {
        if (_state.value.importing) return
        _state.update {
            val selected = if (file.id in it.selected) it.selected - file.id
            else it.selected + file.id
            it.copy(selected = selected)
        }
    }

    fun selectAll(files: List<FoundStickerFile>) {
        if (_state.value.importing) return
        // Une con la selección previa (también la oculta por filtro).
        _state.update { it.copy(selected = it.selected + files.map { f -> f.id }) }
    }

    fun clearSelection() {
        if (_state.value.importing) return
        _state.update { it.copy(selected = emptySet()) }
    }

    fun cancelScan() {
        scanJob?.cancel()
    }

    fun scanTree(treeUri: Uri) {
        if (_state.value.importing) {
            _state.update { it.copy(message =
                "Espera a que termine la importación antes de buscar.") }
            return
        }
        scanJob?.cancel()
        val token = generacion.incrementAndGet()
        val previos = _state.value
        _state.value = StickerFinderState(
            scanning = true, filter = previos.filter, sort = previos.sort)
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            val found = ArrayList<FoundStickerFile>()
            var scanned = 0
            try {
                val root = DocumentFile.fromTreeUri(getApplication(), treeUri)
                    ?: throw IllegalArgumentException(str(R.string.finder_err_open))
                val queue = ArrayDeque<Pair<DocumentFile, String>>()
                queue.add(root to (root.name ?: str(R.string.finder_root_folder)))
                var visited = 0
                while (queue.isNotEmpty()) {
                    ensureActive()
                    val (dir, relative) = queue.removeFirst()
                    val children = try {
                        dir.listFiles()
                    } catch (_: RuntimeException) {
                        emptyArray()
                    }
                    for (child in children) {
                        ensureActive()
                        if (++visited > 30_000) {
                            throw IllegalStateException(str(R.string.finder_err_too_big))
                        }
                        val name = child.name ?: continue
                        if (child.isDirectory) {
                            if (name.startsWith(".")) continue
                            queue.add(child to "$relative/$name")
                            continue
                        }
                        scanned++
                        val lower = name.lowercase(Locale.US)
                        val kind = when {
                            lower.endsWith(".zip") -> StickerFileKind.ZIP
                            lower.endsWith(".stk") -> StickerFileKind.STK
                            else -> null
                        } ?: continue
                        if (found.size >= 5_000) {
                            throw IllegalStateException(
                                str(R.string.finder_err_too_big)
                            )
                        }
                        found.add(
                            FoundStickerFile(
                                uri = child.uri,
                                name = name,
                                size = child.length(),
                                modified = child.lastModified(),
                                path = "$relative/$name",
                                kind = kind
                            )
                        )
                        if (found.size % 8 == 0 && vigente(token)) {
                            _state.update {
                                it.copy(scanned = scanned, current = name)
                            }
                        }
                    }
                }
                if (!vigente(token)) return@launch
                val withDuplicates = markDuplicates(found)
                _state.update {
                    it.copy(
                        scanning = false,
                        scanned = scanned,
                        current = "",
                        files = withDuplicates,
                        parcial = false,
                        message = if (withDuplicates.isEmpty())
                            str(R.string.finder_empty_folder)
                        else null
                    )
                }
            } catch (e: CancellationException) {
                // Parciales conservados de verdad y marcados como tales,
                // salvo que un escaneo nuevo ya haya tomado el relevo.
                if (vigente(token)) {
                    val parciales = markDuplicates(found)
                    _state.update {
                        it.copy(
                            scanning = false,
                            scanned = scanned,
                            current = "",
                            files = parciales,
                            parcial = true,
                            message = if (parciales.isEmpty())
                                str(R.string.finder_cancelled)
                            else str(R.string.finder_cancelled_partial) +
                                " (" + parciales.size + ")"
                        )
                    }
                }
                throw e
            } catch (e: Exception) {
                if (vigente(token)) _state.update {
                    it.copy(
                        scanning = false,
                        message = str(
                            R.string.finder_error,
                            e.message ?: e.javaClass.simpleName
                        )
                    )
                }
            }
        }
    }

    /**
     * Busca .zip y .stk en todas las carpetas del dispositivo usando
     * MediaStore.Files de cada volumen externo (almacenamiento interno y
     * tarjetas SD). No se limita a Descargas.
     *
     * Android 11+ puede ocultar archivos que pertenecen a otras apps; si el
     * sistema devuelve una lista vacía o bloquea la consulta, la UI lo dice y
     * ofrece ELEGIR CARPETA (SAF), que sí da acceso real a esa carpeta.
     */
    fun hasAllFilesAccess(): Boolean = Environment.isExternalStorageManager()

    fun scanAll() {
        if (_state.value.importing) {
            _state.update { it.copy(message =
                "Espera a que termine la importación antes de buscar.") }
            return
        }
        scanJob?.cancel()
        val token = generacion.incrementAndGet()
        val app = getApplication<Application>()
        if (!Environment.isExternalStorageManager()) {
            _state.value = StickerFinderState(
                message = str(R.string.finder_need_access),
                needsAllFilesAccess = true
            )
            return
        }
        val previos = _state.value
        _state.value = StickerFinderState(
            scanning = true, filter = previos.filter, sort = previos.sort)
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            val found = LinkedHashMap<String, FoundStickerFile>()
            try {
                val limites = scanFileSystem(app, found, token)
                ensureActive()
                if (!vigente(token)) return@launch
                val withDuplicates = markDuplicates(found.values.toList())
                _state.update {
                    it.copy(
                        scanning = false,
                        files = withDuplicates,
                        // 124: si se alcanzó un límite o se omitió algo,
                        // el resultado se declara parcial, no completo.
                        parcial = limites.isNotEmpty(),
                        message = when {
                            limites.isNotEmpty() -> str(
                                R.string.finder_partial_limits, limites
                            )
                            withDuplicates.isEmpty() ->
                                str(R.string.finder_empty_all)
                            else -> null
                        }
                    )
                }
            } catch (e: CancellationException) {
                if (vigente(token)) {
                    val parciales = markDuplicates(found.values.toList())
                    _state.update {
                        it.copy(
                            scanning = false,
                            current = "",
                            files = parciales,
                            parcial = true,
                            message = if (parciales.isEmpty())
                                str(R.string.finder_cancelled)
                            else str(R.string.finder_cancelled_partial) +
                                " (" + parciales.size + ")"
                        )
                    }
                }
                throw e
            } catch (e: Exception) {
                if (vigente(token)) _state.update {
                    it.copy(
                        scanning = false,
                        message = str(
                            R.string.finder_error_walk,
                            e.message ?: e.javaClass.simpleName
                        )
                    )
                }
            }
        }
    }

    /**
     * Recorre el almacenamiento externo completo con acceso directo a
     * archivos (MANAGE_EXTERNAL_STORAGE).
     *
     * 124: límites declarados y devueltos en texto (vacío = completo):
     * máximo de elementos examinados y profundidad; solo se omiten
     * `Android/data` y `Android/obb` de cada raíz (datos privados de
     * otras apps) y se declara; las carpetas ocultas y cualquier otra
     * carpeta llamada «Android» sí se recorren. Los enlaces se siguen
     * una sola vez por ruta canónica (sin ciclos) y el contador cuenta
     * archivos examinados, igual que en la búsqueda por carpeta.
     */
    private fun scanFileSystem(
        app: Application,
        found: MutableMap<String, FoundStickerFile>,
        token: Long
    ): String {
        val maxElementos = 200_000
        val maxProfundidad = 20
        val queue = ArrayDeque<Pair<File, Int>>()
        val raices = externalRoots(app).filter { it.isDirectory }
        for (root in raices) queue.add(root to 0)
        val rutasRaiz = raices.mapNotNull {
            runCatchingSeguro { it.canonicalPath }.getOrNull()
        }.toSet()
        val directoriosVisitados = HashSet<String>()
        var examinados = 0
        var archivos = 0
        var omitidosPrivados = 0
        var limiteAlcanzado = false
        var profundidadAlcanzada = false
        while (queue.isNotEmpty()) {
            if (!vigente(token) || scanJob?.isActive != true) {
                throw CancellationException("escaneo sustituido o cancelado")
            }
            if (examinados >= maxElementos) {
                limiteAlcanzado = true
                break
            }
            val (dir, depth) = queue.removeFirst()
            val canonica = runCatchingSeguro { dir.canonicalPath }.getOrNull()
                ?: dir.absolutePath
            // Ciclos por enlaces: cada directorio real, una sola vez.
            if (!directoriosVisitados.add(canonica)) continue
            // Iteración perezosa: una carpeta con 100 000 archivos
            // no se materializa entera en memoria con listFiles().
            val flujo = try {
                java.nio.file.Files.newDirectoryStream(dir.toPath())
            } catch (_: Exception) {
                null
            } ?: continue
            var hijosEnCarpeta = 0
            flujo.use { directorio ->
            for (rutaHijaFs in directorio) {
                hijosEnCarpeta++
                val child = rutaHijaFs.toFile()
                if (++examinados > maxElementos) {
                    limiteAlcanzado = true
                    break
                }
                if (child.isDirectory) {
                    val rutaHija = runCatchingSeguro { child.canonicalPath }
                        .getOrNull() ?: child.absolutePath
                    val esPrivada = rutasRaiz.any { raiz ->
                        rutaHija == "$raiz/Android/data" ||
                            rutaHija == "$raiz/Android/obb"
                    }
                    if (esPrivada) {
                        omitidosPrivados++
                        continue
                    }
                    if (depth >= maxProfundidad) {
                        profundidadAlcanzada = true
                        continue
                    }
                    queue.add(child to depth + 1)
                } else {
                    archivos++
                    val lower = child.name.lowercase(Locale.US)
                    val kind = when {
                        lower.endsWith(".zip") -> StickerFileKind.ZIP
                        lower.endsWith(".stk") -> StickerFileKind.STK
                        else -> continue
                    }
                    if (found.size >= 10_000) {
                        limiteAlcanzado = true
                        break
                    }
                    val uri = Uri.fromFile(child)
                    found[uri.toString()] = FoundStickerFile(
                        uri = uri,
                        name = child.name,
                        size = child.length(),
                        modified = child.lastModified(),
                        path = child.parent ?: "",
                        kind = kind
                    )
                }
            }
            }
            if (archivos % 200 < hijosEnCarpeta && vigente(token)) {
                _state.update {
                    it.copy(scanned = archivos, current = dir.name)
                }
            }
        }
        if (vigente(token)) {
            _state.update { it.copy(scanned = archivos, current = "") }
        }
        val notas = ArrayList<String>()
        if (limiteAlcanzado) {
            notas.add("límite de $maxElementos elementos examinados")
        }
        if (profundidadAlcanzada) {
            notas.add("profundidad máxima de $maxProfundidad carpetas")
        }
        if (omitidosPrivados > 0) {
            notas.add("sin Android/data ni Android/obb (privados)")
        }
        return notas.joinToString("; ")
    }

    private fun externalRoots(app: Application): List<File> {
        val roots = LinkedHashSet<File>()
        Environment.getExternalStorageDirectory()?.let { roots.add(it) }
        app.getExternalFilesDirs(null).forEach { dir ->
            var current: File? = dir
            while (current != null && !current.name.equals("Android", true)) {
                current = current.parentFile
            }
            current?.parentFile?.let { roots.add(it) }
        }
        return roots.toList()
    }

    fun importSelected() {
        val snapshot = _state.value
        if (snapshot.scanning) {
            _state.update { it.copy(message =
                "Espera a que termine la búsqueda (o cancélala) " +
                    "antes de importar.") }
            return
        }
        val files = snapshot.files.filter { it.id in snapshot.selected }
        if (files.isEmpty() || snapshot.importing) return
        if (files.size > 100) {
            _state.update {
                it.copy(message = "Importación masiva limitada a " +
                    "100 archivos por tanda; selecciona menos.")
            }
            return
        }
        val token = generacion.incrementAndGet()
        _state.update {
            it.copy(importing = true, outcomes = emptyList(), message = null)
        }
        importJob = viewModelScope.launch(Dispatchers.IO) {
            val outcomes = ArrayList<StickerImportOutcome>()
            for (file in files) {
                ensureActive()
                try {
                    val content = MediaImporter.importZip(getApplication(), file.uri)
                    val pack = content.pack
                    if (pack != null) {
                        val validation = PackValidator.validate(getApplication(), pack)
                        outcomes.add(
                            StickerImportOutcome(
                                name = file.name,
                                ok = validation.ok,
                                message = validation.message,
                                packId = pack.id,
                                packName = pack.name
                            )
                        )
                    } else if (content.media.isNotEmpty()) {
                        outcomes.add(
                            StickerImportOutcome(
                                name = file.name,
                                ok = true,
                                message = plural(
                                    R.plurals.finder_media_imported,
                                    content.media.size,
                                    content.media.size
                                )
                            )
                        )
                    } else {
                        outcomes.add(
                            StickerImportOutcome(
                                name = file.name,
                                ok = false,
                                message = str(R.string.finder_no_compatible)
                            )
                        )
                    }
                } catch (e: CancellationException) {
                    // La cancelación se propaga, no se disfraza de
                    // error de importación.
                    throw e
                } catch (e: Exception) {
                    outcomes.add(
                        StickerImportOutcome(
                            name = file.name,
                            ok = false,
                            message = e.message ?: e.javaClass.simpleName
                        )
                    )
                }
            }
            if (!vigente(token)) return@launch
            _state.update {
                it.copy(
                    importing = false,
                    selected = emptySet(),
                    outcomes = outcomes,
                    message = plural(
                        R.plurals.finder_import_summary,
                        outcomes.size,
                        outcomes.count { o -> o.ok },
                        outcomes.size
                    )
                )
            }
        }
    }

    fun dismissOutcomes() {
        _state.update { it.copy(outcomes = emptyList()) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun markDuplicates(files: List<FoundStickerFile>): List<FoundStickerFile> {
        val groups = files.groupBy { "${it.name.lowercase(Locale.US)}:${it.size}" }
        val duplicated = groups.filterValues { it.size > 1 }.keys
        return files.map {
            val key = "${it.name.lowercase(Locale.US)}:${it.size}"
            if (key in duplicated) it.copy(duplicate = true) else it
        }
    }
}
