package com.dujani.soundsticker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Regresión 2026-12-15: progreso «1/3» creando un solo sticker y error
 * «stack size 4109KB» al 77 % abortando la creación.
 */
public class CreacionAnimadaTest {

    @Test
    public void cantidadRealSinMinimoTres() {
        assertEquals(1, StickerPackBuilder.totalSegmentosAnimados(1, 1));
        assertEquals(2, StickerPackBuilder.totalSegmentosAnimados(2, 9));
        assertEquals(1, StickerPackBuilder.totalSegmentosAnimados(0, 1));
        assertEquals(2, StickerPackBuilder.totalSegmentosAnimados(0, 2));
        assertEquals(9, StickerPackBuilder.totalSegmentosAnimados(0, 9));
        // El plan real de un fragmento de 5 s a 5 s es un solo sticker.
        assertEquals(1, StickerPlan.build(5000, 0, 5000,
                Collections.singletonList(5)).segments.size());
        assertEquals(2, StickerPlan.build(10000, 0, 10000,
                Collections.singletonList(5)).segments.size());
    }

    @Test
    public void textoProgresoUnoYDos() {
        assertEquals("Sticker 1/1 · 5 s · creando animación…",
                StickerPackBuilder.textoProgresoAnimado(
                        new int[]{0}, new int[]{5}));
        assertEquals("Sticker 1/1 · 5 s · creando animación…",
                StickerPackBuilder.textoProgresoAnimado(
                        new int[]{100}, new int[]{5}));
        assertEquals("Sticker 1/2 · 5 s · creando animación…",
                StickerPackBuilder.textoProgresoAnimado(
                        new int[]{40, 0}, new int[]{5, 10}));
        assertEquals("Sticker 2/2 · 10 s · creando animación…",
                StickerPackBuilder.textoProgresoAnimado(
                        new int[]{100, 40}, new int[]{5, 10}));
        assertEquals("Sticker 2/2 · 10 s · creando animación…",
                StickerPackBuilder.textoProgresoAnimado(
                        new int[]{100, 100}, new int[]{5, 10}));
    }

    @Test
    public void numeradorCoherenteConParalelismo() {
        // El 2.º y el 3.º terminan antes que el 1.º: sigue en curso el 1.º,
        // no «terminados + 1» (= 3) como antes.
        assertEquals("Sticker 1/3 · 5 s · creando animación…",
                StickerPackBuilder.textoProgresoAnimado(
                        new int[]{0, 100, 100}, new int[]{5, 10, 20}));
        assertEquals("Sticker 2/3 · 10 s · creando animación…",
                StickerPackBuilder.textoProgresoAnimado(
                        new int[]{100, 0, 100}, new int[]{5, 10, 20}));
    }

    @Test
    public void archivoTrazasNoRecursaYRota() throws Exception {
        File carpeta = Files.createTempDirectory("trazas").toFile();
        try {
            File log = new File(carpeta, "webp-intentos.log");
            try (FileOutputStream out = new FileOutputStream(log)) {
                byte[] bloque = new byte[8192];
                for (int i = 0; i < 80; i++) out.write(bloque); // > 512 KB
            }
            // Antes archivoTrazas se llamaba a sí mismo sin parada y esto
            // era un StackOverflowError («stack size 4109KB»).
            File resultado = WebpOptimizer.archivoTrazasEn(carpeta);
            assertEquals("webp-intentos.log", resultado.getName());
            assertTrue(new File(carpeta, "webp-intentos.log.1").isFile());
        } finally {
            File[] hijos = carpeta.listFiles();
            if (hijos != null) {
                for (File hijo : hijos) hijo.delete();
            }
            carpeta.delete();
        }
    }

    @Test
    public void reservarConcurrenteSinRecursionNiExceso()
            throws Exception {
        int hilos = 64;
        long bytes = 16L * 1024 * 1024;
        // Presupuesto dinámico (128-256 MiB según el montón, 2.65.95):
        // caben presupuesto/bytes reservas, ni una más.
        long presupuesto =
                AnimatedWebpEncoder.FrameCache.presupuesto();
        AnimatedWebpEncoder.FrameCache[] caches =
                new AnimatedWebpEncoder.FrameCache[hilos];
        for (int i = 0; i < hilos; i++) {
            caches[i] = new AnimatedWebpEncoder.FrameCache();
        }
        AtomicInteger exitos = new AtomicInteger();
        CountDownLatch salida = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        try {
            for (int i = 0; i < hilos; i++) {
                final int indice = i;
                pool.submit(() -> {
                    try {
                        salida.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    if (caches[indice].reservar(bytes)) {
                        exitos.incrementAndGet();
                    }
                    return null;
                });
            }
            salida.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));
            assertTrue(exitos.get() >= 1);
            assertTrue(exitos.get() <= presupuesto / bytes);
            assertEquals(exitos.get() * bytes,
                    AnimatedWebpEncoder.FrameCache.bytesReservados());
            assertFalse(caches[0].reservar(0));
            assertFalse(caches[0].reservar(-1));
            assertFalse(caches[0].reservar(presupuesto + 1));
        } finally {
            pool.shutdownNow();
            for (AnimatedWebpEncoder.FrameCache cache : caches) {
                cache.liberar();
            }
        }
        assertEquals(0, AnimatedWebpEncoder.FrameCache.bytesReservados());
    }
}
