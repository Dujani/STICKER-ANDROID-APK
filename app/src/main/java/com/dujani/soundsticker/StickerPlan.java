package com.dujani.soundsticker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Plan único de segmentación para «Duración de stickers».
 *
 * Usa la duración efectiva del recorte y las duraciones seleccionadas para
 * maximizar el tiempo cubierto, minimizar el número de segmentos y preferir
 * duraciones mayores cuando hay empate. Los segmentos son consecutivos, sin
 * solapamientos ni duplicados.
 */
public final class StickerPlan {

    public static final int MAX_SEGMENTS = 30;
    private static final int MAX_CAPACITY_SECONDS = 3600;

    public static final class Segment {
        public final int index;
        public final int durationSeconds;
        public final long startMs;
        public final long endMs;

        Segment(int index, int durationSeconds, long startMs, long endMs) {
            this.index = index;
            this.durationSeconds = durationSeconds;
            this.startMs = startMs;
            this.endMs = endMs;
        }
    }

    public final long originalMs;
    public final long trimStartMs;
    public final long trimEndMs;
    public final long effectiveMs;
    public final long usedMs;
    public final long leftoverMs;
    public final List<Integer> selectedSeconds;
    public final List<Segment> segments;
    public final Map<Integer, Integer> counts;
    /** true si el fragmento, más corto que la duración elegida, se repite
     *  en bucle hasta completarla (REPETIR VÍDEO activado). */
    public final boolean repetido;

    private StickerPlan(long originalMs, long trimStartMs, long trimEndMs, long effectiveMs,
                        long usedMs, long leftoverMs, List<Integer> selectedSeconds,
                        List<Segment> segments, Map<Integer, Integer> counts,
                        boolean repetido) {
        this.originalMs = originalMs;
        this.trimStartMs = trimStartMs;
        this.trimEndMs = trimEndMs;
        this.effectiveMs = effectiveMs;
        this.usedMs = usedMs;
        this.leftoverMs = leftoverMs;
        this.selectedSeconds = selectedSeconds;
        this.segments = segments;
        this.counts = counts;
        this.repetido = repetido;
    }

    /**
     * Plan con REPETIR VÍDEO: si el fragmento es más corto que la mayor
     * duración elegida, se genera un sticker de esa duración repitiendo el
     * fragmento en bucle (imagen y audio, sin silencio inventado). Si el
     * fragmento ya alcanza esa duración, el plan es el normal.
     */
    public static StickerPlan buildConRepeticion(long originalMs, long trimStartMs,
                                                 long trimEndMs,
                                                 Collection<Integer> selected,
                                                 boolean repetir) {
        StickerPlan normal = build(originalMs, trimStartMs, trimEndMs, selected);
        if (!repetir || normal.selectedSeconds.isEmpty()
                || normal.effectiveMs < 300L) {
            return normal;
        }
        int mayor = normal.selectedSeconds.get(0);
        if (normal.effectiveMs >= mayor * 1000L
                || normal.usedMs >= mayor * 1000L) {
            return normal;
        }
        List<Segment> segments = new ArrayList<>();
        segments.add(new Segment(1, mayor, normal.trimStartMs,
                normal.trimStartMs + mayor * 1000L));
        Map<Integer, Integer> counts = new LinkedHashMap<>();
        counts.put(mayor, 1);
        return new StickerPlan(normal.originalMs, normal.trimStartMs,
                normal.trimEndMs, normal.effectiveMs, mayor * 1000L, 0L,
                normal.selectedSeconds,
                Collections.unmodifiableList(segments),
                Collections.unmodifiableMap(counts), true);
    }

    public static StickerPlan build(long originalMs, long trimStartMs, long trimEndMs,
                                    Collection<Integer> selected) {
        long original = Math.max(0, originalMs);
        long start = Math.max(0, Math.min(trimStartMs, original));
        long end = Math.max(start, Math.min(trimEndMs, original));
        long effective = Math.max(0, end - start);
        List<Integer> chosen = new ArrayList<>();
        if (selected != null) {
            TreeSet<Integer> unique = new TreeSet<>(Collections.reverseOrder());
            for (Integer value : selected) {
                if (value != null && value > 0) unique.add(value);
            }
            chosen.addAll(unique);
        }
        List<Segment> segments = new ArrayList<>();
        Map<Integer, Integer> counts = new LinkedHashMap<>();
        long used = 0;
        if (!chosen.isEmpty() && effective >= 1000) {
            int capacity = (int) Math.min(MAX_CAPACITY_SECONDS, effective / 1000L);
            int[] best = new int[capacity + 1];
            int[] count = new int[capacity + 1];
            int[] choice = new int[capacity + 1];
            for (int s = 1; s <= capacity; s++) {
                best[s] = 0;
                count[s] = Integer.MAX_VALUE;
                for (int d : chosen) {
                    if (d > s) continue;
                    int candidate = best[s - d] + d;
                    int candidateCount = count[s - d] + 1;
                    if (candidate > best[s]
                            || (candidate == best[s] && candidateCount < count[s])) {
                        best[s] = candidate;
                        count[s] = candidateCount;
                        choice[s] = d;
                    }
                }
            }
            List<Integer> picked = new ArrayList<>();
            int remaining = capacity;
            while (remaining > 0 && choice[remaining] > 0) {
                int d = choice[remaining];
                picked.add(d);
                remaining -= d;
            }
            // Duraciones mayores primero, sin superar el máximo de stickers.
            Collections.sort(picked, Collections.reverseOrder());
            if (picked.size() > MAX_SEGMENTS) {
                picked = new ArrayList<>(picked.subList(0, MAX_SEGMENTS));
            }
            long cursor = start;
            for (int i = 0; i < picked.size(); i++) {
                int d = picked.get(i);
                long segmentEnd = Math.min(end, cursor + d * 1000L);
                if (segmentEnd - cursor < 1000L) break;
                segments.add(new Segment(i + 1, d, cursor, segmentEnd));
                counts.put(d, counts.getOrDefault(d, 0) + 1);
                cursor = segmentEnd;
            }
            used = cursor - start;
        }
        long leftover = Math.max(0, effective - used);
        return new StickerPlan(original, start, end, effective, used, leftover,
                Collections.unmodifiableList(chosen),
                Collections.unmodifiableList(segments),
                Collections.unmodifiableMap(counts), false);
    }

    public boolean isEmpty() {
        return segments.isEmpty();
    }

    public String summary() {
        if (counts.isEmpty()) return "Sin stickers";
        StringBuilder text = new StringBuilder();
        for (Map.Entry<Integer, Integer> entry : counts.entrySet()) {
            if (text.length() > 0) text.append(" + ");
            text.append(entry.getValue()).append("×").append(entry.getKey()).append(" s");
        }
        return text.toString();
    }

    public String selectionSummary() {
        if (selectedSeconds.isEmpty()) return "ninguna";
        StringBuilder text = new StringBuilder();
        for (Integer value : selectedSeconds) {
            if (text.length() > 0) text.append(" + ");
            text.append(value).append(" s");
        }
        return text.toString();
    }

    public String intervalsText() {
        if (segments.isEmpty()) return "—";
        StringBuilder text = new StringBuilder();
        for (Segment segment : segments) {
            if (text.length() > 0) text.append('\n');
            text.append(segment.index).append(". ")
                    .append(format(segment.startMs)).append(" – ")
                    .append(format(segment.endMs)).append("  ·  ")
                    .append(segment.durationSeconds).append(" s");
        }
        return text.toString();
    }

    public static String format(long ms) {
        long total = Math.max(0, ms);
        long minutes = total / 60000L;
        long seconds = (total % 60000L) / 1000L;
        long tenths = (total % 1000L) / 100L;
        return String.format(Locale.US, "%d:%02d.%d", minutes, seconds, tenths);
    }
}
