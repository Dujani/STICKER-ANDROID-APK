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
    val needsAllFilesAccess: Boolean = false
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

    private fun str(id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    fun setFilter(filter: StickerFileKind?) {
        _state.update { it.copy(filter = filter) }
    }

    fun setSort(sort: StickerSort) {
        _state.update { it.copy(sort = sort) }
    }

    fun toggle(file: FoundStickerFile) {
        _state.update {
            val selected = if (file.id in it.selected) it.selected - file.id
            else it.selected + file.id
            it.copy(selected = selected)
        }
    }

    fun selectAll(files: List<FoundStickerFile>) {
        _state.update { it.copy(selected = files.map { f -> f.id }.toSet()) }
    }

    fun clearSelection() {
        _state.update { it.copy(selected = emptySet()) }
    }

    fun cancelScan() {
        scanJob?.cancel()
    }

    fun scanTree(treeUri: Uri) {
        scanJob?.cancel()
        _state.value = StickerFinderState(scanning = true)
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val root = DocumentFile.fromTreeUri(getApplication(), treeUri)
                    ?: throw IllegalArgumentException(str(R.string.finder_err_open))
                val queue = ArrayDeque<Pair<DocumentFile, String>>()
                queue.add(root to (root.name ?: str(R.string.finder_root_folder)))
                val found = ArrayList<FoundStickerFile>()
                var visited = 0
                var scanned = 0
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
                        if (found.size % 8 == 0) {
                            _state.update {
                                it.copy(scanned = scanned, current = name)
                            }
                        }
                    }
                }
                val withDuplicates = markDuplicates(found)
                _state.update {
                    it.copy(
                        scanning = false,
                        scanned = scanned,
                        current = "",
                        files = withDuplicates,
                        message = if (withDuplicates.isEmpty())
                            str(R.string.finder_empty_folder)
                        else null
                    )
                }
            } catch (e: CancellationException) {
                _state.update {
                    it.copy(
                        scanning = false,
                        message = str(R.string.finder_cancelled_partial)
                    )
                }
                throw e
            } catch (e: Exception) {
                _state.update {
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
        scanJob?.cancel()
        val app = getApplication<Application>()
        if (!Environment.isExternalStorageManager()) {
            _state.value = StickerFinderState(
                message = str(R.string.finder_need_access),
                needsAllFilesAccess = true
            )
            return
        }
        _state.value = StickerFinderState(scanning = true)
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val found = LinkedHashMap<String, FoundStickerFile>()
                scanFileSystem(app, found)
                val withDuplicates = markDuplicates(found.values.toList())
                _state.update {
                    it.copy(
                        scanning = false,
                        files = withDuplicates,
                        message = if (withDuplicates.isEmpty())
                            str(R.string.finder_empty_all)
                        else null
                    )
                }
            } catch (e: CancellationException) {
                _state.update {
                    it.copy(scanning = false, message = str(R.string.finder_cancelled))
                }
                throw e
            } catch (e: Exception) {
                _state.update {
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
     * Recorre el almacenamiento externo completo con acceso directo a archivos
     * (MANAGE_EXTERNAL_STORAGE). Se omiten Android/data y Android/obb, que
     * contienen datos privados de otras apps y millones de archivos.
     */
    private fun scanFileSystem(
        app: Application,
        found: MutableMap<String, FoundStickerFile>
    ) {
        val queue = ArrayDeque<Pair<File, Int>>()
        for (root in externalRoots(app)) {
            if (root.isDirectory) queue.add(root to 0)
        }
        var visited = 0
        while (queue.isNotEmpty()) {
            if (scanJob?.isActive != true) return
            val (dir, depth) = queue.removeFirst()
            val children = try {
                dir.listFiles()
            } catch (_: SecurityException) {
                null
            } ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    if (depth >= 14) continue
                    val name = child.name
                    if (name.equals("Android", ignoreCase = true)) continue
                    if (name.startsWith(".")) continue
                    queue.add(child to depth + 1)
                } else {
                    val lower = child.name.lowercase(Locale.US)
                    val kind = when {
                        lower.endsWith(".zip") -> StickerFileKind.ZIP
                        lower.endsWith(".stk") -> StickerFileKind.STK
                        else -> continue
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
            visited++
            if (visited % 15 == 0) {
                _state.update {
                    it.copy(scanned = visited, current = dir.name)
                }
            }
        }
        _state.update { it.copy(scanned = visited, current = "") }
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
        val files = snapshot.files.filter { it.id in snapshot.selected }
        if (files.isEmpty() || snapshot.importing) return
        _state.update {
            it.copy(importing = true, outcomes = emptyList(), message = null)
        }
        viewModelScope.launch(Dispatchers.IO) {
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
                                message = str(
                                    R.string.finder_media_imported,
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
            _state.update {
                it.copy(
                    importing = false,
                    selected = emptySet(),
                    outcomes = outcomes,
                    message = str(
                        R.string.finder_import_summary,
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
