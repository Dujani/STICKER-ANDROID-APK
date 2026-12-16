/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Icono de ecualizador de la cabecera.
 *
 * El modo normal conserva el degradado del tema. El modo [neon] (usado junto a
 * «LABORATORIO de stickers») pinta cada barra con una tonalidad neón distinta
 * que evoluciona de forma independiente y suave, con halo de resplandor. La
 * geometría, el tamaño, la posición y el movimiento vertical no cambian.
 */
public final class EqualizerView extends View {

    private static final int BARRAS = 5;

    /**
     * Paleta del icono derivada del tema activo: acento, verde, ámbar y
     * rojo de la paleta con rotaciones de tono, para que al aplicar un
     * tema o personalizar colores el icono cambie con él, igual en la
     * cabecera principal y en los demás encabezados.
     */
    private final int[] paletaNeon;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final DashboardTheme.Scheme scheme;
    private boolean animationsEnabled;
    private final boolean neon;
    private final Random random = new Random();

    private final int[] colorActual = new int[BARRAS];
    private final int[] colorOrigen = new int[BARRAS];
    private final int[] colorDestino = new int[BARRAS];
    private final long[] transicionInicio = new long[BARRAS];
    private final long[] transicionDuracion = new long[BARRAS];
    private int puntoActual;
    private int puntoOrigen;
    private int puntoDestino;
    private long puntoInicio;
    private long puntoDuracion;
    private boolean neonIniciado;

    private long start;
    private boolean running;

    public EqualizerView(Context context) {
        this(context, false);
    }

    public EqualizerView(Context context, boolean neon) {
        super(context);
        this.neon = neon;
        scheme = DashboardTheme.scheme(context);
        paletaNeon = paletaDelTema(scheme);
        // Solo «reducir movimiento» pausa: areAnimatorsEnabled() se pone a
        // falso con ahorro de batería y congelaba el icono sin reanudar.
        animationsEnabled = DashboardTheme.animationsEnabled(context)
                && com.dujani.soundsticker.AnimacionesUi.INSTANCE.activas();
        barPaint.setStyle(Paint.Style.FILL);
        glowPaint.setStyle(Paint.Style.FILL);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(scheme.gold);
        if (neon) iniciarNeon();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (!neon) {
            barPaint.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{scheme.accent, scheme.cyan},
                    null, Shader.TileMode.CLAMP));
            glowPaint.setColor(DashboardTheme.withAlpha(scheme.cyan, 0x22));
        } else {
            barPaint.setShader(null);
        }
        start = SystemClock.uptimeMillis();
    }

    private static int[] paletaDelTema(DashboardTheme.Scheme scheme) {
        return new int[]{
                vivo(scheme.accent, 0f),
                vivo(scheme.accent, 45f),
                vivo(scheme.green, 0f),
                vivo(scheme.accent, -45f),
                vivo(scheme.amber, 0f),
                vivo(scheme.red, 0f),
                vivo(scheme.green, 60f),
                vivo(scheme.accent, 110f),
                vivo(scheme.amber, -40f),
                vivo(scheme.red, 50f)
        };
    }

    /** Mismo color del tema, tono rotado y saturación/brillo vivos. */
    private static int vivo(int color, float giroTono) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[0] = (hsv[0] + giroTono + 360f) % 360f;
        hsv[1] = Math.max(hsv[1], 0.75f);
        hsv[2] = Math.max(hsv[2], 0.85f);
        return Color.HSVToColor(hsv);
    }

    private void iniciarNeon() {
        if (neonIniciado) return;
        neonIniciado = true;
        long ahora = SystemClock.uptimeMillis();
        for (int i = 0; i < BARRAS; i++) {
            int color = paletaNeon[(i * 2 + 1) % paletaNeon.length];
            colorActual[i] = color;
            colorOrigen[i] = color;
            colorDestino[i] = color;
            transicionInicio[i] = ahora;
            transicionDuracion[i] = 0L;
        }
        puntoActual = paletaNeon[0];
        puntoOrigen = puntoActual;
        puntoDestino = paletaNeon[paletaNeon.length / 2];
        puntoInicio = ahora;
        puntoDuracion = 1200L;
        if (animationsEnabled) {
            for (int i = 0; i < BARRAS; i++) {
                elegirDestino(i, ahora);
            }
            elegirDestinoPunto(ahora);
        }
    }

    private void elegirDestino(int barra, long ahora) {
        int anterior = colorActual[barra];
        int siguiente = anterior;
        int intentos = 0;
        while (siguiente == anterior && intentos++ < 12) {
            siguiente = paletaNeon[random.nextInt(paletaNeon.length)];
        }
        colorOrigen[barra] = anterior;
        colorDestino[barra] = siguiente;
        transicionInicio[barra] = ahora;
        // Cada barra tiene su propio ritmo para evitar cambios sincronizados.
        transicionDuracion[barra] = 900L + random.nextInt(1300);
    }

    private void elegirDestinoPunto(long ahora) {
        int anterior = puntoActual;
        int siguiente = anterior;
        int intentos = 0;
        while (siguiente == anterior && intentos++ < 12) {
            siguiente = paletaNeon[random.nextInt(paletaNeon.length)];
        }
        puntoOrigen = anterior;
        puntoDestino = siguiente;
        puntoInicio = ahora;
        puntoDuracion = 700L + random.nextInt(1500);
    }

    private void actualizarNeon(long ahora) {
        for (int i = 0; i < BARRAS; i++) {
            float fraccion = transicionDuracion[i] <= 0L ? 1f
                    : Math.min(1f, (ahora - transicionInicio[i])
                    / (float) transicionDuracion[i]);
            colorActual[i] = mezclar(colorOrigen[i], colorDestino[i],
                    suavizar(fraccion));
            if (fraccion >= 1f) {
                colorActual[i] = colorDestino[i];
                elegirDestino(i, ahora);
            }
        }
        float fraccionPunto = puntoDuracion <= 0L ? 1f
                : Math.min(1f, (ahora - puntoInicio) / (float) puntoDuracion);
        puntoActual = mezclar(puntoOrigen, puntoDestino, suavizar(fraccionPunto));
        if (fraccionPunto >= 1f) {
            puntoActual = puntoDestino;
            elegirDestinoPunto(ahora);
        }
    }

    private static float suavizar(float f) {
        return f * f * (3f - 2f * f);
    }

    private static int mezclar(int a, int b, float t) {
        float seguro = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 0xFF;
        int ag = (a >> 8) & 0xFF;
        int ab = a & 0xFF;
        int br = (b >> 16) & 0xFF;
        int bg = (b >> 8) & 0xFF;
        int bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * seguro);
        int g = Math.round(ag + (bg - ag) * seguro);
        int bl = Math.round(ab + (bb - ab) * seguro);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        long ahora = SystemClock.uptimeMillis();
        float t = animationsEnabled ? (ahora - start) / 1000f : 0f;
        if (neon && animationsEnabled) actualizarNeon(ahora);
        float gap = w * 0.055f;
        float barWidth = (w - gap * (BARRAS + 1)) / BARRAS;
        float radius = barWidth / 2f;
        float[] base = {0.34f, 0.55f, 0.74f, 0.92f, 0.62f};
        float[] speed = {1.7f, 2.3f, 1.9f, 2.7f, 2.1f};
        for (int i = 0; i < BARRAS; i++) {
            float wave = 0.5f + 0.5f * (float) Math.sin(t * speed[i] + i * 1.3f);
            float factor = 0.35f + 0.65f * wave;
            float barHeight = Math.max(h * 0.16f,
                    h * (base[i] * 0.65f + base[i] * 0.35f * factor));
            float left = gap + i * (barWidth + gap);
            float top = h - barHeight;
            int color = neon ? colorActual[i]
                    : DashboardTheme.withAlpha(scheme.cyan, 0xFF);
            rect.set(left, top, left + barWidth, h);
            // Dos halos suaves para el resplandor neón, sin sombras costosas.
            rect.inset(-barWidth * 0.42f, -h * 0.035f);
            glowPaint.setColor(DashboardTheme.withAlpha(color, 0x24));
            canvas.drawRoundRect(rect, radius * 2.1f, radius * 2.1f, glowPaint);
            rect.set(left, top, left + barWidth, h);
            rect.inset(-barWidth * 0.20f, -h * 0.015f);
            glowPaint.setColor(DashboardTheme.withAlpha(color, 0x4A));
            canvas.drawRoundRect(rect, radius * 1.6f, radius * 1.6f, glowPaint);
            rect.set(left, top, left + barWidth, h);
            if (neon) barPaint.setColor(color);
            canvas.drawRoundRect(rect, radius, radius, barPaint);
        }
        // Punto pulsante sobre la cuarta barra; en modo neón también cambia.
        float pulse = 0.65f + 0.35f * (0.5f + 0.5f
                * (float) Math.sin(t * (2f * (float) Math.PI / 2.5f)));
        float dotRadius = Math.max(2.2f, barWidth * 0.24f) * pulse;
        float dotX = gap + 3 * (barWidth + gap) + barWidth / 2f;
        float dotY = h * 0.20f;
        int dotColor = neon ? puntoActual : scheme.gold;
        dotPaint.setColor(dotColor);
        dotPaint.setAlpha((int) (0xCC * pulse));
        glowPaint.setColor(DashboardTheme.withAlpha(dotColor, 0x55));
        canvas.drawCircle(dotX, dotY, dotRadius * 2.2f, glowPaint);
        canvas.drawCircle(dotX, dotY, dotRadius, dotPaint);
        if (animationsEnabled && running) postInvalidateOnAnimation();
    }

    /** Ajuste «animaciones» de la app, aplicado en vivo (residual 134). */
    public void setAnimationsEnabled(boolean enabled) {
        boolean nuevo = enabled
                && DashboardTheme.animationsEnabled(getContext());
        if (nuevo == animationsEnabled) return;
        animationsEnabled = nuevo;
        if (neon && animationsEnabled) iniciarNeon();
        invalidate();
        if (animationsEnabled && running) postInvalidateOnAnimation();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animationsEnabled = DashboardTheme.animationsEnabled(getContext())
                && com.dujani.soundsticker.AnimacionesUi.INSTANCE.activas();
        running = true;
        start = SystemClock.uptimeMillis();
        if (neon) iniciarNeon();
        if (animationsEnabled) postInvalidateOnAnimation();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        running = visibility == VISIBLE;
        if (running && animationsEnabled) postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        super.onDetachedFromWindow();
    }
}
