package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Fondo tech: degradado, rejilla 3D a la derecha, circuitos, partículas y
 * barridos diagonales. Se detiene al desmontarse y respeta animaciones
 * reducidas del sistema.
 */
public final class DashboardBackgroundView extends View {

    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circuit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sweep = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path circuits = new Path();
    private final Random random = new Random(0x51C7E);
    private final float[] particleX = new float[26];
    private final float[] particleY = new float[26];
    private final float[] particleR = new float[26];
    private final float[] particlePhase = new float[26];
    private final float[] particleSpeed = new float[26];
    private final DashboardTheme.Scheme scheme;
    private final boolean animationsEnabled;
    private long start;
    private boolean running;

    public DashboardBackgroundView(Context context, DashboardTheme.Scheme scheme) {
        super(context);
        this.scheme = scheme;
        setLayerType(LAYER_TYPE_HARDWARE, null);
        animationsEnabled = DashboardTheme.animationsEnabled(context);
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(DashboardTheme.dp(context, 0.7f));
        circuit.setStyle(Paint.Style.STROKE);
        circuit.setStrokeWidth(DashboardTheme.dp(context, 0.8f));
        particle.setStyle(Paint.Style.FILL);
        sweep.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        background.setShader(new LinearGradient(0, 0, w, h,
                new int[]{scheme.bgTop,
                        DashboardTheme.blend(scheme.bgTop, scheme.bgBottom, 0.55f),
                        scheme.bgBottom},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        grid.setColor(DashboardTheme.withAlpha(scheme.cyan, 0x22));
        circuit.setColor(DashboardTheme.withAlpha(scheme.cyan, 0x1E));
        particle.setColor(DashboardTheme.withAlpha(scheme.cyan, 0x66));
        sweep.setShader(new LinearGradient(0, 0, Math.max(1, w * 0.35f), 0,
                new int[]{Color.TRANSPARENT,
                        DashboardTheme.withAlpha(scheme.text, 0x12),
                        Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        buildCircuits(w, h);
        for (int i = 0; i < particleX.length; i++) {
            particleX[i] = random.nextFloat() * w;
            particleY[i] = random.nextFloat() * h;
            particleR[i] = DashboardTheme.dp(getContext(), 0.7f + random.nextFloat() * 1.7f);
            particlePhase[i] = random.nextFloat() * (float) Math.PI * 2f;
            particleSpeed[i] = 0.12f + random.nextFloat() * 0.35f;
        }
        start = SystemClock.uptimeMillis();
    }

    private void buildCircuits(int w, int h) {
        circuits.reset();
        float[][] lines = {
                {w * 0.06f, h * 0.30f, w * 0.22f, h * 0.30f, w * 0.22f, h * 0.37f,
                        w * 0.34f, h * 0.37f},
                {w * 0.78f, h * 0.62f, w * 0.90f, h * 0.62f, w * 0.90f, h * 0.52f,
                        w * 0.96f, h * 0.52f},
                {w * 0.10f, h * 0.78f, w * 0.10f, h * 0.68f, w * 0.24f, h * 0.68f,
                        w * 0.24f, h * 0.60f}
        };
        for (float[] line : lines) {
            circuits.moveTo(line[0], line[1]);
            for (int i = 2; i + 1 < line.length; i += 2) {
                circuits.lineTo(line[i], line[i + 1]);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        canvas.drawRect(0, 0, w, h, background);

        long now = SystemClock.uptimeMillis();
        float t = animationsEnabled ? (now - start) / 1000f : 0f;

        drawGrid(canvas, w, h, t);
        canvas.drawPath(circuits, circuit);
        drawParticles(canvas, w, h, t);
        drawSweep(canvas, w, h, t);

        if (animationsEnabled && running) {
            postInvalidateOnAnimation();
        }
    }

    private void drawGrid(Canvas canvas, int w, int h, float t) {
        float left = w * 0.56f;
        float top = h * 0.14f;
        float right = w * 1.02f;
        float bottom = h * 0.92f;
        float vanishX = w * 0.84f;
        float vanishY = h * 0.28f;
        int verticals = 8;
        for (int i = 0; i <= verticals; i++) {
            float x = left + (right - left) * i / verticals;
            canvas.drawLine(x, top, vanishX, vanishY, grid);
            canvas.drawLine(x, bottom, vanishX, vanishY, grid);
        }
        int horizontals = 9;
        for (int i = 0; i <= horizontals; i++) {
            float y = top + (bottom - top) * i / horizontals;
            float spread = 0.72f + 0.28f * (i / (float) horizontals);
            canvas.drawLine(left, y, w * spread + (w * 0.12f), y, grid);
        }
        // Un punto de fuga luminoso.
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setColor(DashboardTheme.withAlpha(scheme.cyan,
                (int) (0x30 + 0x20 * (0.5f + 0.5f * (float) Math.sin(t * 1.2f)))));
        canvas.drawCircle(vanishX, vanishY, DashboardTheme.dp(getContext(), 5f), glow);
    }

    private void drawParticles(Canvas canvas, int w, int h, float t) {
        for (int i = 0; i < particleX.length; i++) {
            float x = particleX[i] + (float) Math.sin(t * particleSpeed[i] + particlePhase[i])
                    * DashboardTheme.dp(getContext(), 8f);
            float y = (particleY[i] - t * DashboardTheme.dp(getContext(), 7f)
                    * particleSpeed[i]) % h;
            if (y < 0) y += h;
            int alpha = 0x33 + (int) (0x33 * (0.5f + 0.5f
                    * (float) Math.sin(t * 0.9f + particlePhase[i])));
            particle.setColor(DashboardTheme.withAlpha(
                    i % 4 == 0 ? scheme.green : scheme.cyan, alpha));
            canvas.drawCircle(x, y, particleR[i], particle);
        }
    }

    private void drawSweep(Canvas canvas, int w, int h, float t) {
        float period = 9.0f;
        float progress = (t % period) / period;
        float x = -w * 0.4f + progress * (w * 1.8f);
        canvas.save();
        canvas.rotate(-18f, w * 0.5f, h * 0.5f);
        canvas.translate(x, 0);
        canvas.drawRect(0, -h, w * 0.22f, h * 2f, sweep);
        canvas.restore();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        start = SystemClock.uptimeMillis();
        if (animationsEnabled) postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        super.onDetachedFromWindow();
    }
}
