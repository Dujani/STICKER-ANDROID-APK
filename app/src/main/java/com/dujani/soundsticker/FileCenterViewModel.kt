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
                    TrashManager.list(getApplication()).size
                } catch (_: Exception) {
                    0
                }
                files to trash
            }
            _state.update {
                it.copy(
                    files = snapshot.first,
                    trashCount = snapshot.second,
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
