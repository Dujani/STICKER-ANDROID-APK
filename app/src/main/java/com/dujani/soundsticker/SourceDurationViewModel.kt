/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.app.Application
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dujani.soundsticker.FrameExtractor
import com.dujani.soundsticker.MediaImporter
import com.dujani.soundsticker.MediaItem
import com.dujani.soundsticker.StickerPlan
import com.dujani.soundsticker.StickerTranscoder
import com.dujani.soundsticker.CropSettings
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class SourceDurationState(
    val uri: Uri? = null,
    val name: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val durations: Set<Int> = setOf(5, 10),
    val exporting: Boolean = false,
    val progress: Int = 0,
    val stage: String = "",
    val message: String? = null,
    val results: List<File> = emptyList()
) {
    val plan: StickerPlan?
        get() = if (uri != null && durationMs > 0) {
            StickerPlan.build(durationMs, 0L, durationMs, durations)
        } else null
}

/**
 * Fuente y duración en Kotlin/Compose. Reutiliza StickerPlan y
 * StickerTranscoder; no crea un segundo motor multimedia.
 */
class SourceDurationViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(SourceDurationState())
    val state: StateFlow<SourceDurationState> = _state.asStateFlow()

    // Token por operación: una sonda/exportación antigua nunca pisa el
    // estado de la nueva (cambiar/quitar vídeo o duraciones a mitad).
    private val generacionCarga = AtomicLong(0)
    private val generacionExportacion = AtomicLong(0)
    private var trabajoCarga: Job? = null
    private var trabajoExportacion: Job? = null

    fun loadVideo(uri: Uri) {
        if (_state.value.exporting) {
            _state.update {
                it.copy(message = "Espera a que termine la exportación " +
                    "antes de cambiar de vídeo.")
            }
            return
        }
        val token = generacionCarga.incrementAndGet()
        trabajoCarga?.cancel()
        _state.update {
            it.copy(uri = uri, name = "", durationMs = 0L, sizeBytes = 0L,
                results = emptyList(), message = null, progress = 0)
        }
        trabajoCarga = viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                val name = queryName(uri)
                val size = querySize(uri)
                val duration = FrameExtractor.durationMs(getApplication(), uri)
                Triple(name, size, duration)
            }
            if (token != generacionCarga.get()) return@launch
            _state.update {
                it.copy(
                    name = info.first.ifEmpty { "vídeo.mp4" },
                    sizeBytes = info.second,
                    durationMs = info.third,
                    message = if (info.third <= 0)
                        "No se pudo leer la duración del vídeo." else null
                )
            }
        }
    }

    fun removeVideo() {
        if (_state.value.exporting) {
            _state.update {
                it.copy(message = "Espera a que termine la exportación " +
                    "antes de quitar el vídeo.")
            }
            return
        }
        generacionCarga.incrementAndGet()
        trabajoCarga?.cancel()
        _state.value = SourceDurationState()
    }

    fun toggleDuration(seconds: Int) {
        if (_state.value.exporting) {
            _state.update {
                it.copy(message = "Espera a que termine la exportación " +
                    "antes de cambiar las duraciones.")
            }
            return
        }
        _state.update {
            val selected = if (seconds in it.durations) it.durations - seconds
            else it.durations + seconds
            it.copy(durations = selected, results = emptyList(), message = null)
        }
    }

    fun export() {
        val snapshot = _state.value
        val uri = snapshot.uri ?: return
        val plan = snapshot.plan ?: return
        if (plan.isEmpty()) {
            _state.update {
                it.copy(message = "El plan no genera stickers con esa duración.")
            }
            return
        }
        if (snapshot.exporting) return
        val token = generacionExportacion.incrementAndGet()
        _state.update {
            it.copy(
                exporting = true,
                progress = 0,
                stage = "Preparando…",
                results = emptyList(),
                message = null
            )
        }
        trabajoExportacion = viewModelScope.launch {
            val generated = ArrayList<File>()
            var publishError: String? = null
            try {
                withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val base = app.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                        ?: File(app.filesDir, "movies")
                    val dir = File(base, "SoundStickerStudio")
                    if (!dir.isDirectory && !dir.mkdirs()) {
                        throw IllegalStateException("No se pudo crear la carpeta de salida")
                    }
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                        .format(Date()) + "_" + System.currentTimeMillis()
                    val segments = plan.segments
                    for ((index, segment) in segments.withIndex()) {
                        ensureActive()
                        val out = File(
                            dir,
                            "compose_${segment.durationSeconds}s_${index + 1}_$stamp.mp4"
                        )
                        val basePercent = index * 100 / segments.size
                        val span = maxOf(1, 100 / segments.size)
                        StickerTranscoder.transcode(
                            app,
                            uri,
                            out,
                            false,
                            segment.durationSeconds * 1_000_000L,
                            segment.startMs * 1000L,
                            // Esta pantalla no tiene editor de centrado:
                            // encuadre central explícito vía config compartida.
                            StickerTransformConfig.centro(),
                            object : StickerTranscoder.Listener {
                                override fun onProgress(percent: Int, stage: String) {
                                    if (token != generacionExportacion.get()) return
                                    _state.update {
                                        it.copy(
                                            progress = minOf(
                                                99,
                                                basePercent + percent * span / 100
                                            ),
                                            stage = "MP4 ${index + 1}/${segments.size} · " +
                                                "${segment.durationSeconds} s · " +
                                                "$percent%"
                                        )
                                    }
                                }

                                override fun onDebug(message: String) {
                                    // La traza detallada vive en MediaTrace/StickerTranscoder.
                                }
                            }
                        )
                        generated.add(out)
                        try {
                            MediaImporter.saveToGallery(
                                app,
                                MediaItem(out, out.name, "video/mp4", 0L, true)
                            )
                        } catch (e: Exception) {
                            publishError = e.message ?: e.javaClass.simpleName
                        }
                    }
                }
                if (token != generacionExportacion.get()) return@launch
                _state.update {
                    it.copy(
                        exporting = false,
                        progress = 100,
                        stage = "COMPLETADO",
                        results = generated,
                        message = buildString {
                            append("${generated.size} MP4 generados")
                            if (publishError != null) {
                                append(" · galería: ").append(publishError)
                            }
                        }
                    )
                }
            } catch (e: CancellationException) {
                if (token == generacionExportacion.get()) {
                    _state.update {
                        it.copy(exporting = false, stage = "CANCELADO",
                            message = "Exportación cancelada.")
                    }
                }
                throw e
            } catch (e: Exception) {
                if (token != generacionExportacion.get()) return@launch
                _state.update {
                    it.copy(
                        exporting = false,
                        stage = "ERROR",
                        message = "No se pudo exportar: " +
                            (e.message ?: e.javaClass.simpleName)
                    )
                }
            }
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun queryName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "vídeo"
        try {
            getApplication<Application>().contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor: Cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index)?.let { name = it }
                }
            }
        } catch (_: Exception) {
        }
        return name
    }

    private fun querySize(uri: Uri): Long {
        try {
            getApplication<Application>().contentResolver.query(
                uri, arrayOf(OpenableColumns.SIZE), null, null, null
            )?.use { cursor: Cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (index >= 0 && !cursor.isNull(index)) return cursor.getLong(index)
                }
            }
        } catch (_: Exception) {
        }
        return 0L
    }
}
