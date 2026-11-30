package com.dujani.soundsticker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class FileCenterItem(
    val file: File,
    val name: String,
    val size: Long,
    val modified: Long,
    val mime: String
) {
    val id: String get() = file.absolutePath
    val extension: String get() = name.substringAfterLast('.', "").lowercase(Locale.US)
}

data class FileCenterState(
    val files: List<FileCenterItem> = emptyList(),
    val loading: Boolean = true,
    val trashCount: Int = 0,
    val trashEntries: List<TrashManager.Entry> = emptyList(),
    val message: String? = null
)

class FileCenterViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(FileCenterState())
    val state: StateFlow<FileCenterState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val files = ShareableFiles.collect(getApplication()).map { file ->
                    FileCenterItem(
                        file = file,
                        name = file.name,
                        size = file.length(),
                        modified = file.lastModified(),
                        mime = StickerPackShare.mimeFor(file)
                    )
                }
                val trash = try {
                    TrashManager.list(getApplication())
                } catch (_: Exception) {
                    emptyList()
                }
                files to trash
            }
            _state.update {
                it.copy(
                    files = snapshot.first,
                    trashEntries = snapshot.second,
                    trashCount = snapshot.second.size,
                    loading = false
                )
            }
        }
    }

    fun trash(item: FileCenterItem) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    TrashManager.moveToTrash(getApplication(), item.file)
                }
                _state.update { it.copy(message = "«${item.name}» movido a la papelera.") }
                refresh()
            } catch (e: Exception) {
                _state.update {
                    it.copy(message = "No se pudo borrar: " +
                        (e.message ?: e.javaClass.simpleName))
                }
            }
        }
    }

    fun loadTrash() {
        viewModelScope.launch {
            val entries = withContext(Dispatchers.IO) {
                try {
                    TrashManager.list(getApplication())
                } catch (_: Exception) {
                    emptyList()
                }
            }
            _state.update { it.copy(trashEntries = entries, trashCount = entries.size) }
        }
    }

    /** Mueve varios archivos a la papelera y resume el resultado real. */
    fun trashItems(items: List<FileCenterItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) {
                var ok = 0
                var failed = 0
                var firstError: String? = null
                for (item in items) {
                    try {
                        TrashManager.moveToTrash(getApplication(), item.file)
                        ok++
                    } catch (e: Exception) {
                        failed++
                        if (firstError == null) {
                            firstError = e.message ?: e.javaClass.simpleName
                        }
                    }
                }
                Triple(ok, failed, firstError)
            }
            val text = buildString {
                append(summary.first).append(" archivo")
                append(if (summary.first == 1) "" else "s")
                append(" movido")
                append(if (summary.first == 1) "" else "s")
                append(" a la papelera")
                if (summary.second > 0) {
                    append(" · ").append(summary.second).append(" con error")
                    summary.third?.let { append(": ").append(it) }
                }
            }
            _state.update { it.copy(message = text) }
            refresh()
        }
    }

    fun restoreEntries(entries: List<TrashManager.Entry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                TrashManager.restore(
                    getApplication(),
                    entries,
                    TrashManager.ConflictPolicy.KEEP_BOTH
                )
            }
            _state.update { it.copy(message = "Restauración: " + result.summary()) }
            refresh()
        }
    }

    fun deleteEntries(entries: List<TrashManager.Entry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                TrashManager.deletePermanently(getApplication(), entries)
            }
            _state.update {
                it.copy(message = "Eliminación permanente: " + result.summary())
            }
            refresh()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { TrashManager.empty(getApplication()) }
                _state.update { it.copy(message = "Papelera vaciada.") }
                refresh()
            } catch (e: Exception) {
                _state.update {
                    it.copy(message = "No se pudo vaciar la papelera: " +
                        (e.message ?: e.javaClass.simpleName))
                }
            }
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }
}
