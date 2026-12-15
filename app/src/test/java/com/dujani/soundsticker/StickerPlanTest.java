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
    public void sinLimiteUsaTodoElVideo() {
        // 4:06.9 a 5 s: 49 stickers, usado 4:05, resto real 1.9 s.
        StickerPlan plan = StickerPlan.build(246_900, 0, 246_900,
                Collections.singletonList(5));
        assertEquals(49, plan.segments.size());
        assertEquals(245_000, plan.usedMs);
        assertEquals(1_900, plan.leftoverMs);
        // 500 s a 5 s = 100 stickers, sin tope.
        assertEquals(100, StickerPlan.build(500_000, 0, 500_000,
                Collections.singletonList(5)).segments.size());
        for (int segundos : new int[]{5, 10, 20, 30}) {
            StickerPlan p = StickerPlan.build(246_900, 0, 246_900,
                    Collections.singletonList(segundos));
            assertEquals(246_900 / (segundos * 1000),
                    p.segments.size());
        }
    }

    @Test
    public void repetirCompletaRestoFinalSinSobrante() {
        StickerPlan plan = StickerPlan.buildConRepeticion(
                246_900, 0, 246_900, Collections.singletonList(5), true);
        assertTrue(plan.repetido);
        assertEquals(50, plan.segments.size());
        assertEquals(0, plan.leftoverMs);
        StickerPlan.Segment ultimo =
                plan.segments.get(plan.segments.size() - 1);
        assertEquals(245_000, ultimo.startMs);
        assertEquals(250_000, ultimo.endMs);
    }

    @Test
    public void mezclaPrefiereMayores() {
        StickerPlan plan = StickerPlan.build(35_000, 0, 35_000,
                Arrays.asList(5, 10, 20, 30));
        assertEquals(35_000, plan.usedMs);
        assertEquals(30, plan.segments.get(0).durationSeconds);
    }
}
