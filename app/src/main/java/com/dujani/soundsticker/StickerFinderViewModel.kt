package com.dujani.soundsticker

import android.app.Application
import android.content.ContentUris
import android.net.Uri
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
    val outcomes: List<StickerImportOutcome> = emptyList()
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
                    ?: throw IllegalArgumentException("No se pudo abrir la carpeta elegida")
                val queue = ArrayDeque<Pair<DocumentFile, String>>()
                queue.add(root to (root.name ?: "carpeta"))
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
                            throw IllegalStateException(
                                "La carpeta es demasiado grande (más de 30.000 elementos)"
                            )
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
                            "No se encontraron archivos .zip ni .stk en esa carpeta."
                        else null
                    )
                }
            } catch (e: CancellationException) {
                _state.update {
                    it.copy(
                        scanning = false,
                        message = "Búsqueda cancelada. Se conservan los resultados parciales."
                    )
                }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        scanning = false,
                        message = "Error al buscar: " +
                            (e.message ?: e.javaClass.simpleName)
                    )
                }
            }
        }
    }

    /** Consulta Descargas; si Android lo bloquea, la UI indica usar SAF. */
    fun scanDownloads() {
        scanJob?.cancel()
        _state.value = StickerFinderState(scanning = true)
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val projection = arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.SIZE,
                    MediaStore.Downloads.DATE_MODIFIED,
                    MediaStore.Downloads.RELATIVE_PATH
                )
                val selection =
                    "(${MediaStore.Downloads.DISPLAY_NAME} LIKE ?) OR " +
                        "(${MediaStore.Downloads.DISPLAY_NAME} LIKE ?)"
                val args = arrayOf("%.zip", "%.stk")
                val found = ArrayList<FoundStickerFile>()
                getApplication<Application>().contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    null
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(
                        MediaStore.Downloads.DISPLAY_NAME
                    )
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                    val dateCol = cursor.getColumnIndexOrThrow(
                        MediaStore.Downloads.DATE_MODIFIED
                    )
                    val pathCol = cursor.getColumnIndexOrThrow(
                        MediaStore.Downloads.RELATIVE_PATH
                    )
                    while (cursor.moveToNext()) {
                        ensureActive()
                        val name = cursor.getString(nameCol) ?: continue
                        val lower = name.lowercase(Locale.US)
                        val kind = when {
                            lower.endsWith(".zip") -> StickerFileKind.ZIP
                            lower.endsWith(".stk") -> StickerFileKind.STK
                            else -> continue
                        }
                        val id = cursor.getLong(idCol)
                        val base = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                        found.add(
                            FoundStickerFile(
                                uri = ContentUris.withAppendedId(base, id),
                                name = name,
                                size = cursor.getLong(sizeCol),
                                modified = cursor.getLong(dateCol) * 1000L,
                                path = (cursor.getString(pathCol) ?: "") + name,
                                kind = kind
                            )
                        )
                    }
                }
                val withDuplicates = markDuplicates(found)
                _state.update {
                    it.copy(
                        scanning = false,
                        files = withDuplicates,
                        message = if (withDuplicates.isEmpty())
                            "No hay .zip ni .stk visibles en Descargas. Usa ELEGIR CARPETA."
                        else null
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(scanning = false, message = "Búsqueda cancelada.") }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        scanning = false,
                        message = "Android no permite leer Descargas directamente. " +
                            "Usa ELEGIR CARPETA y selecciona Descargas. (" +
                            (e.message ?: e.javaClass.simpleName) + ")"
                    )
                }
            }
        }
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
                                message = "${content.media.size} elemento(s) multimedia " +
                                    "importados al almacenamiento de la app."
                            )
                        )
                    } else {
                        outcomes.add(
                            StickerImportOutcome(
                                name = file.name,
                                ok = false,
                                message = "El paquete no contiene stickers ni medios compatibles."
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
                    message = "${outcomes.count { o -> o.ok }}/${outcomes.size} " +
                        "archivo(s) importados correctamente."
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
