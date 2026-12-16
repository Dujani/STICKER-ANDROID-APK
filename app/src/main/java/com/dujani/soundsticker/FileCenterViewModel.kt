/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    val mime: String,
    /** Tipo real detectado: con audio, movimiento sin audio, estático… */
    val tipo: TipoArchivoGuardado = TipoArchivoGuardado.OTRO
) {
    val id: String get() = file.absolutePath
    val extension: String get() = name.substringAfterLast('.', "").lowercase(Locale.US)

    /** true si es un sticker/portada dentro de un pack (74). */
    val esDePack: Boolean
        get() = file.parentFile?.parentFile?.name == "stickerpacks"
}

data class FileCenterState(
    val files: List<FileCenterItem> = emptyList(),
    val loading: Boolean = true,
    val trashCount: Int = 0,
    val trashEntries: List<TrashManager.Entry> = emptyList(),
    val message: String? = null,
    /** Operación destructiva/restauración en curso: bloquea repetirla (73). */
    val busy: Boolean = false,
    /** Error real de lectura; nunca se disfraza de lista vacía (72). */
    val error: String? = null
)

class FileCenterViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(FileCenterState())
    val state: StateFlow<FileCenterState> = _state.asStateFlow()

    // Un solo refresco vivo: el nuevo cancela al anterior y un resultado
    // viejo nunca pisa al nuevo (72).
    private var refreshJob: Job? = null
    private var trashJob: Job? = null
    private var operacionJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        refreshJob?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        refreshJob = viewModelScope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    val files = ShareableFiles.collect(getApplication()).map { file ->
                        FileCenterItem(
                            file = file,
                            name = file.name,
                            size = file.length(),
                            modified = file.lastModified(),
                            mime = StickerPackShare.mimeFor(file),
                            tipo = DetectorTipoArchivo.detectar(file)
                        )
                    }
                    val trash = TrashManager.list(getApplication())
                    files to trash
                }
                _state.update {
                    it.copy(
                        files = snapshot.first,
                        trashEntries = snapshot.second,
                        trashCount = snapshot.second.size,
                        loading = false,
                        error = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Se conserva la lista anterior y se muestra el error real.
                _state.update {
                    it.copy(
                        loading = false,
                        error = "No se pudo leer el almacenamiento: " +
                            (e.message ?: e.javaClass.simpleName)
                    )
                }
            }
        }
    }

    fun trash(item: FileCenterItem) {
        if (operacionJob?.isActive == true) return
        operacionJob = viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                withContext(Dispatchers.IO) {
                    TrashManager.moveToTrash(getApplication(), item.file)
                }
                _state.update { it.copy(message = "«${item.name}» movido a la papelera.") }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(message = "No se pudo borrar: " +
                        (e.message ?: e.javaClass.simpleName))
                }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /**
     * Mueve el pack completo del sticker a la papelera (74): todos los
     * archivos gestionados de su carpeta, para no dejar un pack roto.
     */
    fun trashPackOf(item: FileCenterItem) {
        if (operacionJob?.isActive == true) return
        operacionJob = viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val resumen = withContext(Dispatchers.IO) {
                    val dir = item.file.parentFile
                        ?: throw IllegalStateException("Sin carpeta de pack")
                    val archivos = dir.listFiles()
                        ?.filter { it.isFile && it.length() > 0 }
                        ?.sortedBy { it.name }
                        .orEmpty()
                    var ok = 0
                    var fallos = 0
                    var primerError: String? = null
                    for (archivo in archivos) {
                        try {
                            TrashManager.moveToTrash(getApplication(), archivo)
                            ok++
                        } catch (e: Exception) {
                            fallos++
                            if (primerError == null) {
                                primerError = e.message ?: e.javaClass.simpleName
                            }
                        }
                    }
                    Triple(ok, fallos, primerError)
                }
                _state.update {
                    it.copy(
                        message = "Pack movido a la papelera: ${resumen.first} archivo(s)" +
                            if (resumen.second > 0) {
                                " · ${resumen.second} con error: ${resumen.third}"
                            } else ""
                    )
                }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(message = "No se pudo mover el pack: " +
                        (e.message ?: e.javaClass.simpleName))
                }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun loadTrash() {
        trashJob?.cancel()
        trashJob = viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) {
                    TrashManager.list(getApplication())
                }
                _state.update { it.copy(trashEntries = entries, trashCount = entries.size) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        error = "No se pudo leer la papelera: " +
                            (e.message ?: e.javaClass.simpleName)
                    )
                }
            }
        }
    }

    /** Mueve varios archivos a la papelera y resume el resultado real. */
    fun trashItems(items: List<FileCenterItem>) {
        if (items.isEmpty() || operacionJob?.isActive == true) return
        operacionJob = viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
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
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun restoreEntries(entries: List<TrashManager.Entry>) {
        if (entries.isEmpty() || operacionJob?.isActive == true) return
        operacionJob = viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val result = withContext(Dispatchers.IO) {
                    TrashManager.restore(
                        getApplication(),
                        entries,
                        TrashManager.ConflictPolicy.KEEP_BOTH
                    )
                }
                _state.update { it.copy(message = "Restauración: " + result.summary()) }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(message = "No se pudo restaurar: " +
                        (e.message ?: e.javaClass.simpleName))
                }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun deleteEntries(entries: List<TrashManager.Entry>) {
        if (entries.isEmpty() || operacionJob?.isActive == true) return
        operacionJob = viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val result = withContext(Dispatchers.IO) {
                    TrashManager.deletePermanently(getApplication(), entries)
                }
                _state.update {
                    it.copy(message = "Eliminación permanente: " + result.summary())
                }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(message = "No se pudo eliminar: " +
                        (e.message ?: e.javaClass.simpleName))
                }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun emptyTrash() {
        if (operacionJob?.isActive == true) return
        operacionJob = viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                withContext(Dispatchers.IO) { TrashManager.empty(getApplication()) }
                _state.update { it.copy(message = "Papelera vaciada.") }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(message = "No se pudo vaciar la papelera: " +
                        (e.message ?: e.javaClass.simpleName))
                }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }
}
