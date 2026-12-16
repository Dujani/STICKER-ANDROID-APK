/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.net.Uri;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Historial universal de edición (deshacer / rehacer).
 *
 * Guarda instantáneas completas del proyecto de edición: vídeo, duración,
 * fragmento, encuadre del vídeo, claves de seguimiento, encuadre de cada
 * fotograma, fotogramas existentes, duraciones de movimiento y modo activo.
 * Cada herramienta registra el estado anterior antes de modificar nada; así
 * deshacer restaura exactamente lo que había y rehacer recupera el cambio.
 *
 * Las instantáneas son baratas (coordenadas y tiempos, no píxeles) y se
 * agrupan las modificaciones continuas de un arrastre en una sola entrada.
 */
public final class EditHistory {

    public static final int DEFAULT_LIMIT = 120;

    public static final class State {
        public final Uri video;
        public final long sourceDurationMs;
        public final long fragmentStartMs;
        public final long fragmentEndMs;
        public final CropSettings videoCrop;
        public final MotionTrack videoTrack;
        public final Map<Long, CropSettings> frameCrops;
        public final List<Long> frameTimes;
        public final List<Integer> motionDurations;
        public final int motionSegmentSeconds;
        public final boolean stickerModeVideo;
        /** Estado visible (22): fotograma elegido y selección. */
        public final int selectedFrameIndex;
        public final long selectedFrameMs;
        public final List<Integer> selectedFrameIndices;
        public final boolean deleteFrameMode;

        public State(Uri video, long sourceDurationMs, long fragmentStartMs,
                     long fragmentEndMs, CropSettings videoCrop, MotionTrack videoTrack,
                     Map<Long, CropSettings> frameCrops, List<Long> frameTimes,
                     List<Integer> motionDurations, int motionSegmentSeconds,
                     boolean stickerModeVideo, int selectedFrameIndex,
                     long selectedFrameMs, List<Integer> selectedFrameIndices,
                     boolean deleteFrameMode) {
            this.video = video;
            this.sourceDurationMs = sourceDurationMs;
            this.fragmentStartMs = fragmentStartMs;
            this.fragmentEndMs = fragmentEndMs;
            this.videoCrop = videoCrop == null ? CropSettings.center() : videoCrop.copy();
            this.videoTrack = new MotionTrack(videoTrack);
            this.frameCrops = new TreeMap<>();
            if (frameCrops != null) {
                for (Map.Entry<Long, CropSettings> entry : frameCrops.entrySet()) {
                    this.frameCrops.put(entry.getKey(),
                            entry.getValue() == null ? CropSettings.center()
                                    : entry.getValue().copy());
                }
            }
            this.frameTimes = frameTimes == null
                    ? new ArrayList<>() : new ArrayList<>(frameTimes);
            this.motionDurations = motionDurations == null
                    ? new ArrayList<>() : new ArrayList<>(motionDurations);
            this.motionSegmentSeconds = motionSegmentSeconds;
            this.stickerModeVideo = stickerModeVideo;
            this.selectedFrameIndex = selectedFrameIndex;
            this.selectedFrameMs = selectedFrameMs;
            this.selectedFrameIndices = selectedFrameIndices == null
                    ? new ArrayList<>() : new ArrayList<>(selectedFrameIndices);
            this.deleteFrameMode = deleteFrameMode;
        }

        public boolean sameAs(State other) {
            if (other == null) return false;
            if (!sameUri(video, other.video)) return false;
            if (sourceDurationMs != other.sourceDurationMs
                    || fragmentStartMs != other.fragmentStartMs
                    || fragmentEndMs != other.fragmentEndMs
                    || motionSegmentSeconds != other.motionSegmentSeconds
                    || stickerModeVideo != other.stickerModeVideo
                    || selectedFrameIndex != other.selectedFrameIndex
                    || selectedFrameMs != other.selectedFrameMs
                    || deleteFrameMode != other.deleteFrameMode) return false;
            if (!selectedFrameIndices.equals(other.selectedFrameIndices)) {
                return false;
            }
            if (!sameCrop(videoCrop, other.videoCrop)) return false;
            if (!sameTrack(videoTrack, other.videoTrack)) return false;
            if (!frameTimes.equals(other.frameTimes)) return false;
            if (!motionDurations.equals(other.motionDurations)) return false;
            if (frameCrops.size() != other.frameCrops.size()) return false;
            for (Map.Entry<Long, CropSettings> entry : frameCrops.entrySet()) {
                CropSettings mine = entry.getValue();
                CropSettings theirs = other.frameCrops.get(entry.getKey());
                if (theirs == null || !sameCrop(mine, theirs)) return false;
            }
            return true;
        }

        private static boolean sameUri(Uri a, Uri b) {
            if (a == null) return b == null;
            return a.equals(b);
        }

        private static boolean sameCrop(CropSettings a, CropSettings b) {
            if (a == null || b == null) return a == b;
            return Math.abs(a.centerX - b.centerX) < 0.0005f
                    && Math.abs(a.centerY - b.centerY) < 0.0005f
                    && Math.abs(a.zoom - b.zoom) < 0.0005f;
        }

        private static boolean sameTrack(MotionTrack a, MotionTrack b) {
            if (a == null || b == null) return a == b;
            List<MotionTrack.Keyframe> left = a.keyframes();
            List<MotionTrack.Keyframe> right = b.keyframes();
            if (left.size() != right.size()) return false;
            for (int i = 0; i < left.size(); i++) {
                MotionTrack.Keyframe x = left.get(i);
                MotionTrack.Keyframe y = right.get(i);
                if (x.timeMs != y.timeMs || !sameCrop(x.crop, y.crop)) return false;
            }
            return true;
        }
    }

    private final ArrayDeque<State> undo = new ArrayDeque<>();
    private final ArrayDeque<State> redo = new ArrayDeque<>();
    private final int limit;

    public EditHistory() {
        this(DEFAULT_LIMIT);
    }

    public EditHistory(int limit) {
        this.limit = Math.max(1, limit);
    }

    /** Registra el estado anterior a una operación. Ignora duplicados. */
    public void record(State before) {
        if (before == null) return;
        State last = undo.peekLast();
        if (last != null && last.sameAs(before)) return;
        undo.addLast(before);
        while (undo.size() > limit) undo.removeFirst();
        redo.clear();
    }

    /** Confirma un arrastre: guarda el estado capturado al iniciarlo. */
    public void commit(State before) {
        record(before);
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public int undoSize() {
        return undo.size();
    }

    public int redoSize() {
        return redo.size();
    }

    /**
     * Deshace y devuelve el estado que hay que restaurar. El estado actual se
     * guarda en la pila de rehacer.
     */
    public State undo(State current) {
        if (undo.isEmpty()) return null;
        State previous = undo.removeLast();
        if (current != null) redo.addLast(current);
        return previous;
    }

    /** Rehace y devuelve el estado que hay que restaurar. */
    public State redo(State current) {
        if (redo.isEmpty()) return null;
        State next = redo.removeLast();
        if (current != null) undo.addLast(current);
        return next;
    }

    public void clear() {
        undo.clear();
        redo.clear();
    }

    /** Descripción de la profundidad para el panel y las pruebas. */
    public String summary() {
        return "deshacer=" + undo.size() + " · rehacer=" + redo.size();
    }

    /** Copia de las duraciones seleccionadas, útil para instantáneas. */
    public static List<Integer> copyDurations(Iterable<Integer> values) {
        List<Integer> copy = new ArrayList<>();
        if (values != null) {
            for (Integer value : values) {
                if (value != null) copy.add(value);
            }
        }
        return copy;
    }

    /** Copia de un conjunto de selección sin depender de su orden externo. */
    public static List<Integer> copySelection(LinkedHashSet<Integer> values) {
        return copyDurations(values);
    }
}
