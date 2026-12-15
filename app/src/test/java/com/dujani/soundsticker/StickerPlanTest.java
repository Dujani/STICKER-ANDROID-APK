package com.dujani.soundsticker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** Planes y duraciones exactas 5/10/20/30 s (falla 138). */
public class StickerPlanTest {

    @Test
    public void duracionesExactas() {
        for (int segundos : new int[]{5, 10, 20, 30}) {
            StickerPlan plan = StickerPlan.build(
                    segundos * 1000L, 0, segundos * 1000L,
                    Collections.singletonList(segundos));
            assertEquals(1, plan.segments.size());
            assertEquals(segundos * 1000L,
                    plan.segments.get(0).endMs - plan.segments.get(0).startMs);
        }
    }

    @Test
    public void serieCompletaSinHuecos() {
        StickerPlan plan = StickerPlan.build(46_030, 0, 46_030,
                Collections.singletonList(5));
        assertEquals(9, plan.segments.size());
        long cursor = 0;
        for (StickerPlan.Segment s : plan.segments) {
            assertEquals(cursor, s.startMs);
            assertEquals(5000, s.endMs - s.startMs);
            cursor = s.endMs;
        }
    }

    @Test
    public void repetirFragmentoCorto() {
        StickerPlan plan = StickerPlan.buildConRepeticion(
                3000, 0, 3000, Collections.singletonList(10), true);
        assertTrue(plan.repetido);
        assertEquals(1, plan.segments.size());
        assertEquals(10_000,
                plan.segments.get(0).endMs - plan.segments.get(0).startMs);
    }

    @Test
    public void sinRepetirNoInventa() {
        StickerPlan plan = StickerPlan.buildConRepeticion(
                3000, 0, 3000, Collections.singletonList(10), false);
        assertTrue(plan.segments.isEmpty());
    }

    @Test
    public void maximoTreinta() {
        StickerPlan plan = StickerPlan.build(200_000, 0, 200_000,
                Collections.singletonList(5));
        assertEquals(30, plan.segments.size());
    }

    @Test
    public void mezclaPrefiereMayores() {
        StickerPlan plan = StickerPlan.build(35_000, 0, 35_000,
                Arrays.asList(5, 10, 20, 30));
        assertEquals(35_000, plan.usedMs);
        assertEquals(30, plan.segments.get(0).durationSeconds);
    }
}
