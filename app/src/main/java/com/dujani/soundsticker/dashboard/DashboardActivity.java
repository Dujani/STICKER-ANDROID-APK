package com.dujani.soundsticker.dashboard;

import com.dujani.soundsticker.Actualizaciones;
import com.dujani.soundsticker.OutlineIntensity;

import com.dujani.soundsticker.AppearanceStore;
import com.dujani.soundsticker.GlobalBackgroundView;
import com.dujani.soundsticker.LocaleManager;
import com.dujani.soundsticker.StyleConfigStore;
import com.dujani.soundsticker.ThemeManager;

import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * StickerTech Dashboard integrado en la app existente.
 *
 * Implementación nativa Java/Views para no romper el build manual del
 * proyecto (que no usa Gradle, Kotlin ni Compose). Mantiene la misma
 * separación data/domain/ui y todos los datos son reales.
 */
public final class DashboardActivity extends Activity implements DashboardViewModel.Listener {
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }


    private DashboardViewModel viewModel;
    private ScrollView scroll;
    private LinearLayout content;
    private TextView refreshLabel;
    private BroadcastReceiver packageReceiver;
    private boolean receiverRegistered;
    private boolean animationsEnabled;
    private DashboardState lastState;
    private DashboardTheme.Scheme scheme;
    private String themeSignature;
    /** Estado del botón «Actualizar aplicación»; sobrevive a los refrescos. */
    private boolean comprobandoActualizacion;
    // Detección automática también desde Información: antes solo existía
    // en MainActivity y al reabrir la app sobre esta pantalla nunca se
    // comprobaba ni aparecía el aviso.
    private static volatile long ultimaComprobacionAutomatica;
    private static volatile boolean comprobandoAutomatica;
    private String versionDialogoAutomaticoMostrada;
    private String estadoActualizacion;
    private Button botonActualizar;
    private TextView estadoActualizacionView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppearanceStore.iniciar(this);
        scheme = DashboardTheme.scheme(this);
        themeSignature = scheme.signature;
        animationsEnabled = DashboardTheme.animationsEnabled(this);
        configureWindow();
        buildShell();
        AppearanceStore.escalar(findViewById(android.R.id.content));
        viewModel = new DashboardViewModel();
        viewModel.setListener(this);
        showLoading();
        viewModel.refresh(this);
    }

    private void configureWindow() {
        Window window = getWindow();
        // La ventana no pinta ningún color fijo: deja ver el fondo animado del
        // tema activo que se dibuja en GlobalBackgroundView.
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        try {
            window.setNavigationBarDividerColor(Color.TRANSPARENT);
        } catch (RuntimeException ignored) {
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        }
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (DashboardTheme.luminance(scheme.bgTop) > 0.55f) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        window.getDecorView().setSystemUiVisibility(flags);
    }

    private void buildShell() {
        FrameLayout root = new FrameLayout(this);
        // Mismo motor global que la pantalla principal y las pantallas
        // Compose: el contenedor queda transparente para no ocultarlo.
        root.setBackgroundColor(Color.TRANSPARENT);
        GlobalBackgroundView fondo = new GlobalBackgroundView(this, ThemeManager.load(this));
        int desenfoque = com.dujani.soundsticker.StyleConfigStore.blurDp(this);
        if (desenfoque > 0) {
            try {
                fondo.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                        dp(desenfoque * 0.8f), dp(desenfoque * 0.8f),
                        android.graphics.Shader.TileMode.CLAMP));
            } catch (RuntimeException ignored) {
            }
        }
        root.addView(fondo, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(8), dp(18), dp(28));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars());
                scroll.setPadding(0, bars.top, 0, bars.bottom);
                return insets;
            });
        }
        setContentView(root);
    }

    private void showLoading() {
        content.removeAllViews();
        content.addView(topBar());
        LinearLayout loading = new LinearLayout(this);
        loading.setOrientation(LinearLayout.VERTICAL);
        loading.setGravity(Gravity.CENTER_HORIZONTAL);
        loading.setPadding(0, dp(90), 0, dp(40));
        // La única barra de progreso de la app vive bajo «Repetir vídeo corto».
        // Aquí la lectura del dispositivo se indica solo con texto animado.
        TextView text = text("LEYENDO EL DISPOSITIVO…", 10f, scheme.muted,
                DashboardTheme.mono());
        text.setPadding(0, dp(12), 0, 0);
        text.setAlpha(0.7f);
        loading.addView(text);
        content.addView(loading, matchWrap());
        content.addView(seccionActualizacion(), matchWrapTop(22));
        AppearanceStore.escalar(content);
    }

    @Override
    public void onState(DashboardState state) {
        lastState = state;
        render(state);
    }

    private void render(DashboardState state) {
        if (isFinishing() || isDestroyed()) return;
        int previousScroll = scroll.getScrollY();
        content.removeAllViews();
        content.addView(topBar());
        if (state == null) {
            showErrorCard("Sin datos", "No se pudo leer el estado del dispositivo.");
            content.addView(seccionActualizacion(), matchWrapTop(22));
            AppearanceStore.escalar(content);
            return;
        }
        if (state.error != null) {
            showErrorCard("ERROR DE LECTURA", state.error);
        }
        DeviceSnapshot device = state.device;
        AppVersionInfo app = state.app;
        CompatibilityResult compatibility = state.compatibility;
        if (device == null) {
            showErrorCard("DATOS NO DISPONIBLES",
                    "El dispositivo no devolvió información. Vuelve a actualizar.");
            content.addView(seccionActualizacion(), matchWrapTop(22));
            AppearanceStore.escalar(content);
            return;
        }

        content.addView(header(device), matchWrapTop(14));
        content.addView(sectionLabel("WHATSAPP"), matchWrapTop(22));
        if (state.whatsApps.isEmpty()) {
            content.addView(infoCard("SIN DATOS DE WHATSAPP",
                    "PackageManager no devolvió aplicaciones.", scheme.red),
                    matchWrapTop(10));
        } else {
            int index = 0;
            for (WhatsAppInfo info : state.whatsApps) {
                content.addView(whatsAppCard(info, index++), matchWrapTop(10));
            }
        }

        content.addView(
                sectionLabel("DIAGNÓSTICO DEL SISTEMA"), matchWrapTop(22));
        content.addView(diagnosticoCard(), matchWrapTop(10));

        content.addView(sectionLabel("GUÍA RÁPIDA"), matchWrapTop(24));
        GridLayout grid = new GridLayout(this);
        int columns = getResources().getConfiguration().screenWidthDp < 360 ? 1 : 2;
        grid.setColumnCount(columns);
        grid.setRowCount(2);
        grid.setUseDefaultMargins(false);
        grid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        int index = 0;
        grid.addView(metricCard("◈", "DISPOSITIVO", device.modelDisplay(),
                        deviceSub(device),
                        scheme.accent, index++, columns), gridParams(index - 1, columns));
        grid.addView(metricCard("A", "ANDROID / API",
                        AndroidVersionMapper.shortName(device.sdkInt),
                        "API " + device.sdkInt + " · release " + device.androidRelease,
                        scheme.cyan, index++, columns), gridParams(index - 1, columns));
        String appValue = app == null ? "N/D"
                : app.label + " v" + app.versionName;
        String appSub = app == null ? "PackageInfo no disponible"
                : "Código " + app.versionCode + " · " + app.buildType;
        grid.addView(metricCard("APP", "VERSIÓN DE LA APP", appValue, appSub,
                scheme.green, index++, columns), gridParams(index - 1, columns));

        String compatValue;
        int compatColor;
        if (compatibility == null || compatibility.minSdk <= 0) {
            compatValue = "N/D";
            compatColor = scheme.muted;
        } else if (compatibility.compatible) {
            compatValue = "COMPATIBLE";
            compatColor = scheme.green;
        } else {
            compatValue = "NO COMPATIBLE";
            compatColor = scheme.red;
        }
        StringBuilder compatSub = new StringBuilder();
        if (compatibility != null) {
            compatSub.append("min ").append(compatibility.minSdkName)
                    .append(" · target ").append(compatibility.targetSdkName)
                    .append("\nDispositivo ").append(compatibility.deviceName)
                    .append(" · WhatsApp ")
                    .append(compatibility.whatsAppReady ? "listo" : "no listo");
            if (compatibility.targetAboveDevice) {
                compatSub.append("\nObjetivo superior al dispositivo (no bloquea)");
            }
            if (compatibility.error != null) {
                compatSub.append("\n").append(compatibility.error);
            }
        } else {
            compatSub.append("Sin datos de compatibilidad");
        }
        grid.addView(metricCard("✓", "COMPATIBILIDAD", compatValue,
                        compatSub.toString(), compatColor, index, columns),
                gridParams(index, columns));
        content.addView(grid, matchWrapTop(8));

        content.addView(footer(state), matchWrapTop(22));
        content.addView(backButton(), matchWrapTop(14));
        // Al final del apartado Información, centrado: botón para comprobar
        // actualizaciones y, debajo, la versión instalada.
        content.addView(seccionActualizacion(), matchWrapTop(22));
        // El contenido se reconstruye con cada refresco: la tipografía global
        // se aplica después de añadirlo para que ninguna tarjeta quede fuera.
        AppearanceStore.escalar(content);
        if (previousScroll > 0) {
            final int target = previousScroll;
            scroll.post(() -> scroll.scrollTo(0, target));
        }
    }

    private View topBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, dp(6), 0, dp(4));

        TextView close = text("←", 22f, scheme.text, DashboardTheme.medium());
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Cerrar dashboard");
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(Color.TRANSPARENT);
        closeBg.setCornerRadius(dp(12f * scheme.cornerScale));
        closeBg.setStroke(dp(OutlineIntensity.ancho(1f)),
                OutlineIntensity.color(DashboardTheme.withAlpha(scheme.accent, 0x88), 0x88));
        close.setBackground(closeBg);
        close.setOnClickListener(v -> finish());
        bar.addView(close, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titlesLp.leftMargin = dp(10);
        bar.addView(titles, titlesLp);
        TextView tech = text("INFORMACIÓN", 10f, scheme.accent,
                DashboardTheme.mono());
        tech.setLetterSpacing(0.22f);
        titles.addView(tech);
        TextView sub = text("DIAGNÓSTICO LOCAL · ANDROID 16", 7.5f,
                scheme.muted, DashboardTheme.mono());
        sub.setLetterSpacing(0.08f);
        titles.addView(sub);

        refreshLabel = text("↻ ACTUALIZAR", 8f, scheme.cyan,
                DashboardTheme.medium());
        refreshLabel.setGravity(Gravity.CENTER);
        refreshLabel.setPadding(dp(10), dp(7), dp(10), dp(7));
        refreshLabel.setBackground(DashboardTheme.pill(this, scheme.cyan));
        refreshLabel.setContentDescription("Actualizar datos del dashboard");
        refreshLabel.setOnClickListener(v -> {
            if (viewModel != null) {
                viewModel.refresh(this);
                refreshLabel.setText("ACTUALIZANDO…");
            }
        });
        bar.addView(refreshLabel);
        return bar;
    }

    private View header(DeviceSnapshot device) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout iconBox = new FrameLayout(this);
        GradientDrawable iconBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{scheme.accent, scheme.navy, scheme.bgTop});
        iconBg.setCornerRadius(DashboardTheme.cornerPx(this, 18f));
        iconBg.setStroke(dp(OutlineIntensity.ancho(1f)),
                OutlineIntensity.color(DashboardTheme.withAlpha(scheme.accent, 0x77), 0x77));
        iconBox.setBackground(iconBg);
        iconBox.setElevation(dp(8));
        // Misma animación que el icono principal del Laboratorio: se reutiliza
        // EqualizerView en modo neón, sin variantes estáticas.
        EqualizerView eq = new EqualizerView(this, true);
        eq.setContentDescription("Icono de ecualizador StickerTech");
        FrameLayout.LayoutParams eqLp = new FrameLayout.LayoutParams(dp(46), dp(46),
                Gravity.CENTER);
        iconBox.addView(eq, eqLp);
        header.addView(iconBox, new LinearLayout.LayoutParams(dp(64), dp(64)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(14);
        header.addView(texts, textsLp);
        TextView title = text("LABORATORIO", 27f, scheme.text,
                Typeface.create("sans-serif", Typeface.BOLD));
        title.setLetterSpacing(0.04f);
        texts.addView(title);
        TextView subtitle = text("de stickers", 9f,
                scheme.accent, DashboardTheme.mono());
        subtitle.setLetterSpacing(0.12f);
        texts.addView(subtitle);
        LinearLayout live = new LinearLayout(this);
        live.setOrientation(LinearLayout.HORIZONTAL);
        live.setGravity(Gravity.CENTER_VERTICAL);
        live.setPadding(0, dp(6), 0, 0);
        PulseDotView dot = new PulseDotView(this);
        dot.setColor(scheme.green);
        live.addView(dot, new LinearLayout.LayoutParams(dp(14), dp(14)));
        TextView liveText = text("SISTEMA EN LÍNEA · " + device.deviceLine(), 7.5f,
                scheme.muted, DashboardTheme.mono());
        liveText.setPadding(dp(6), 0, 0, 0);
        live.addView(liveText);
        texts.addView(live);
        return header;
    }

    private View whatsAppCard(WhatsAppInfo info, int index) {
        int statusColor = scheme.statusColor(info.status);
        GlassCardView card = new GlassCardView(this, true);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setContentDescription("WhatsApp " + info.label + ": "
                + info.statusLabel() + ". " + info.detail);
        applyPressElevation(card);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        WhatsAppBadgeView badge = new WhatsAppBadgeView(this);
        row.addView(badge, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(11);
        row.addView(texts, textsLp);
        TextView label = text(info.label, 13f, scheme.text,
                Typeface.create("sans-serif-medium", Typeface.BOLD));
        texts.addView(label);
        TextView pkg = text(info.packageName, 7.5f, scheme.muted,
                DashboardTheme.mono());
        pkg.setPadding(0, dp(1), 0, 0);
        texts.addView(pkg);
        String version = info.installed
                ? "v" + info.versionName + " · código " + info.versionCode
                + " · min API " + info.minSdk + " · target API " + info.targetSdk
                : "No instalado";
        TextView versionView = text(version, 8.5f, scheme.muted,
                DashboardTheme.mono());
        versionView.setPadding(0, dp(2), 0, 0);
        texts.addView(versionView);

        TextView status = text(info.statusLabel(), 8f, statusColor,
                Typeface.create("sans-serif", Typeface.BOLD));
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(9), dp(5), dp(9), dp(5));
        status.setBackground(DashboardTheme.pill(this, statusColor));
        row.addView(status);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(row, matchWrap());

        LinearLayout detailRow = new LinearLayout(this);
        detailRow.setOrientation(LinearLayout.HORIZONTAL);
        detailRow.setGravity(Gravity.CENTER_VERTICAL);
        detailRow.setPadding(0, dp(9), 0, 0);
        PulseDotView dot = new PulseDotView(this);
        dot.setColor(statusColor);
        detailRow.addView(dot, new LinearLayout.LayoutParams(dp(14), dp(14)));
        TextView detail = text(info.detail, 8f, scheme.muted,
                DashboardTheme.mono());
        detail.setPadding(dp(6), 0, 0, 0);
        detailRow.addView(detail, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(detailRow, matchWrap());
        card.addView(body, matchWrap());

        if (animationsEnabled) {
            card.setAlpha(0f);
            card.setTranslationY(dp(14));
            card.animate().alpha(1f).translationY(0f)
                    .setStartDelay(index * 90L).setDuration(380)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
        return card;
    }

    private View metricCard(String symbol, String title, String value, String sub,
                            int accent, int index, int columns) {
        GlassCardView card = new GlassCardView(this, false);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setContentDescription(title + ": " + value + ". " + sub);
        applyPressElevation(card);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = text(symbol, 8f, accent, DashboardTheme.mono());
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(DashboardTheme.rounded(DashboardTheme.withAlpha(accent, 0x1F),
                9f, this));
        icon.setPadding(dp(7), dp(5), dp(7), dp(5));
        top.addView(icon);
        TextView label = text(title, 7.5f, scheme.muted,
                DashboardTheme.mono());
        label.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        labelLp.leftMargin = dp(8);
        top.addView(label, labelLp);
        body.addView(top);
        TextView valueView = text(value, 12f, scheme.text,
                Typeface.create("sans-serif-medium", Typeface.BOLD));
        valueView.setPadding(0, dp(8), 0, 0);
        valueView.setMaxLines(2);
        body.addView(valueView);
        TextView subView = text(sub, 8f, scheme.muted,
                DashboardTheme.mono());
        subView.setPadding(0, dp(4), 0, 0);
        subView.setMaxLines(4);
        body.addView(subView);
        card.addView(body, matchWrap());

        if (animationsEnabled) {
            card.setAlpha(0f);
            card.setTranslationY(dp(18));
            card.animate().alpha(1f).translationY(0f)
                    .setStartDelay(100L * index + 120L).setDuration(420)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
        return card;
    }

    /**
     * Acceso al panel de diagnóstico real. Cada prueba se ejecuta al abrirlo y
     * se guarda en DataStore; no se muestra ningún estado simulado.
     */
    private View diagnosticoCard() {
        GlassCardView card = new GlassCardView(this, true);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setContentDescription("Abrir el diagnóstico del sistema");
        applyPressElevation(card);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = text("DG", 8f, scheme.cyan, DashboardTheme.mono());
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(DashboardTheme.rounded(
                DashboardTheme.withAlpha(scheme.cyan, 0x1F), 9f, this));
        icon.setPadding(dp(7), dp(5), dp(7), dp(5));
        top.addView(icon);
        TextView label = text("COMPONENTES · EVIDENCIA · RECIBOS", 7.5f,
                scheme.muted, DashboardTheme.mono());
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        labelLp.leftMargin = dp(8);
        top.addView(label, labelLp);
        body.addView(top);

        TextView title = text("DIAGNÓSTICO DEL SISTEMA", 12f, scheme.text,
                Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setPadding(0, dp(8), 0, 0);
        body.addView(title);

        TextView sub = text(
                "Credenciales y claves Signal · Bad MAC · propiedad del socket · "
                        + "recibos reales · Shizuku · motor Node/FFmpeg. "
                        + "Toca para ejecutar las pruebas.",
                8f, scheme.muted, DashboardTheme.mono());
        sub.setPadding(0, dp(4), 0, 0);
        body.addView(sub);

        TextView action = text("ABRIR PANEL  →", 8.5f, scheme.cyan,
                DashboardTheme.medium());
        action.setPadding(0, dp(10), 0, 0);
        body.addView(action);

        card.addView(body, matchWrap());
        card.setOnClickListener(v -> {
            try {
                startActivity(new Intent(this, com.dujani.soundsticker.DiagnosticoActivity.class));
            } catch (RuntimeException ignored) {
                // La actividad no está disponible en esta compilación.
            }
        });
        return card;
    }

    private View infoCard(String title, String body, int accent) {
        GlassCardView card = new GlassCardView(this, false);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        TextView titleView = text(title, 10f, accent,
                Typeface.create("sans-serif-medium", Typeface.BOLD));
        TextView bodyView = text(body, 9f, scheme.muted,
                DashboardTheme.mono());
        bodyView.setPadding(0, dp(6), 0, 0);
        LinearLayout cardBody = new LinearLayout(this);
        cardBody.setOrientation(LinearLayout.VERTICAL);
        cardBody.addView(titleView, matchWrap());
        cardBody.addView(bodyView, matchWrap());
        card.addView(cardBody, matchWrap());
        return card;
    }

    private void showErrorCard(String title, String body) {
        content.addView(infoCard(title, body, scheme.red), matchWrapTop(14));
    }

    private View footer(DashboardState state) {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(0, dp(4), 0, 0);

        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        themeRow.setGravity(Gravity.CENTER_VERTICAL);
        PulseDotView cyan = new PulseDotView(this);
        cyan.setColor(scheme.cyan);
        themeRow.addView(cyan, new LinearLayout.LayoutParams(dp(14), dp(14)));
        String theme = state != null && state.device != null && state.device.darkTheme
                ? "OSCURO" : "CLARO";
        TextView themeText = text("TEMA DEL SISTEMA: " + theme, 8.5f,
                scheme.cyan, DashboardTheme.mono());
        themeText.setPadding(dp(6), 0, 0, 0);
        themeRow.addView(themeText);
        footer.addView(themeRow);

        TextView local = text("DATOS LOCALES · SIN PERMISOS · SIN ENVÍO", 7.5f,
                scheme.muted, DashboardTheme.mono());
        local.setPadding(0, dp(5), 0, 0);
        footer.addView(local);

        String updated = state == null ? "N/D" : new SimpleDateFormat(
                "HH:mm:ss", Locale.US).format(new Date(state.updatedAt));
        TextView time = text("ÚLTIMA LECTURA: " + updated, 7.5f,
                scheme.muted, DashboardTheme.mono());
        time.setPadding(0, dp(4), 0, 0);
        footer.addView(time);
        return footer;
    }


    /**
     * Botón «Actualizar aplicación» al final de Información, centrado, con
     * la versión instalada debajo (leída en tiempo de ejecución). Al
     * pulsarlo comprueba GitHub Releases en ese momento, siempre: también
     * en modo OFFLINE, porque es una acción explícita del usuario, y aunque
     * esa versión se hubiera descartado antes en el banner principal.
     */
    private View seccionActualizacion() {
        LinearLayout seccion = new LinearLayout(this);
        seccion.setOrientation(LinearLayout.VERTICAL);
        seccion.setGravity(Gravity.CENTER_HORIZONTAL);

        botonActualizar = new Button(this);
        botonActualizar.setText(comprobandoActualizacion
                ? "Buscando actualizaciones…" : "Actualizar aplicación");
        botonActualizar.setAllCaps(false);
        botonActualizar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        botonActualizar.setTypeface(DashboardTheme.medium());
        botonActualizar.setTextColor(
                DashboardTheme.luminance(scheme.accent) > 0.55f
                        ? Color.BLACK : Color.WHITE);
        GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(scheme.accent);
        fondo.setCornerRadius(scheme.cornerPx(this, 14f));
        fondo.setStroke(dp(OutlineIntensity.ancho(1f)),
                OutlineIntensity.color(scheme.accent));
        botonActualizar.setBackground(fondo);
        botonActualizar.setPadding(dp(22), dp(12), dp(22), dp(12));
        botonActualizar.setMinWidth(dp(220));
        botonActualizar.setEnabled(!comprobandoActualizacion);
        botonActualizar.setContentDescription(
                "Comprobar si existe una actualización de la aplicación");
        botonActualizar.setOnClickListener(v -> comprobarActualizacionManual());
        LinearLayout.LayoutParams botonLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        botonLp.gravity = Gravity.CENTER_HORIZONTAL;
        seccion.addView(botonActualizar, botonLp);

        TextView version = text("Versión actual: "
                        + Actualizaciones.INSTANCE.versionInstalada(this)
                        + " (" + Actualizaciones.INSTANCE.versionCodeInstalado(this) + ")",
                9f, scheme.muted, DashboardTheme.mono());
        version.setGravity(Gravity.CENTER);
        version.setPadding(0, dp(8), 0, 0);
        LinearLayout.LayoutParams versionLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        versionLp.gravity = Gravity.CENTER_HORIZONTAL;
        seccion.addView(version, versionLp);

        estadoActualizacionView = text(
                estadoActualizacion == null ? "" : estadoActualizacion,
                9f, scheme.cyan, DashboardTheme.mono());
        estadoActualizacionView.setGravity(Gravity.CENTER);
        estadoActualizacionView.setPadding(dp(12), dp(6), dp(12), 0);
        estadoActualizacionView.setVisibility(
                estadoActualizacion == null ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams estadoLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        estadoLp.gravity = Gravity.CENTER_HORIZONTAL;
        seccion.addView(estadoActualizacionView, estadoLp);
        return seccion;
    }

    private void fijarEstadoActualizacion(String texto) {
        estadoActualizacion = texto;
        if (estadoActualizacionView != null) {
            estadoActualizacionView.setText(texto == null ? "" : texto);
            estadoActualizacionView.setVisibility(
                    texto == null ? View.GONE : View.VISIBLE);
        }
    }

    private void comprobarActualizacionManual() {
        if (comprobandoActualizacion) return;
        comprobandoActualizacion = true;
        if (botonActualizar != null) {
            botonActualizar.setEnabled(false);
            botonActualizar.setText("Buscando actualizaciones…");
        }
        fijarEstadoActualizacion("Consultando GitHub Releases…");
        new Thread(() -> {
            try {
                Actualizaciones.Info info =
                        Actualizaciones.INSTANCE.comprobarBloqueante(this);
                runOnUiThread(() -> {
                    comprobandoActualizacion = false;
                    if (botonActualizar != null) {
                        botonActualizar.setEnabled(true);
                        botonActualizar.setText("Actualizar aplicación");
                    }
                    if (isFinishing() || isDestroyed()) return;
                    if (info == null) {
                        String mensaje = "Ya estás en la última versión: "
                                + Actualizaciones.INSTANCE.versionInstalada(this)
                                + " (" + Actualizaciones.INSTANCE
                                        .versionCodeInstalado(this) + ").";
                        fijarEstadoActualizacion(mensaje);
                        mostrarDialogoActualizacion(
                                "Sin actualizaciones", mensaje, null);
                    } else {
                        fijarEstadoActualizacion(
                                "Actualización disponible: v" + info.getVersion());
                        mostrarDialogoActualizacion(
                                "Actualización disponible · v" + info.getVersion(),
                                "Tamaño: " + Actualizaciones.INSTANCE
                                        .formatoBytes(info.getTamano())
                                        + "\nPublicada: " + Actualizaciones.INSTANCE
                                                .fechaLegible(info.getPublicada())
                                        + (info.getNotas().isEmpty() ? ""
                                                : "\n\n" + info.getNotas()),
                                info);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    comprobandoActualizacion = false;
                    if (botonActualizar != null) {
                        botonActualizar.setEnabled(true);
                        botonActualizar.setText("Actualizar aplicación");
                    }
                    if (isFinishing() || isDestroyed()) return;
                    String mensaje = "No se pudo comprobar la actualización: "
                            + e.getMessage()
                            + "\nRevisa tu conexión a Internet e inténtalo de nuevo.";
                    fijarEstadoActualizacion(mensaje);
                    mostrarDialogoActualizacion(
                            "Error de conexión", mensaje, null);
                });
            }
        }, "comprobar-actualizacion-manual").start();
    }

    /** Diálogo con el mismo lenguaje visual del apartado Información. */
    private void mostrarDialogoActualizacion(String titulo, String cuerpo,
                                             Actualizaciones.Info info) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(scheme.glassStrong);
        fondo.setCornerRadius(scheme.cornerPx(this, 16f));
        fondo.setStroke(dp(OutlineIntensity.ancho(1f)),
                OutlineIntensity.color(scheme.accent));
        panel.setBackground(fondo);

        TextView tituloView = text(titulo, 13f, scheme.accent,
                DashboardTheme.medium());
        panel.addView(tituloView);

        TextView cuerpoView = text(cuerpo, 10f, scheme.text,
                DashboardTheme.mono());
        cuerpoView.setPadding(0, dp(10), 0, 0);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(cuerpoView);
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(220)));

        TextView estado = text("", 9f, scheme.muted, DashboardTheme.mono());
        estado.setPadding(0, dp(8), 0, 0);
        estado.setVisibility(View.GONE);
        panel.addView(estado);

        ProgressBar progresoDescarga = new ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        progresoDescarga.setMax(100);
        progresoDescarga.setProgress(0);
        progresoDescarga.setVisibility(View.GONE);
        LinearLayout.LayoutParams progresoLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        progresoLp.topMargin = dp(8);
        panel.addView(progresoDescarga, progresoLp);
        TextView porcentajeDescarga = text("0 %", 12f, scheme.accent,
                DashboardTheme.medium());
        porcentajeDescarga.setGravity(Gravity.CENTER);
        porcentajeDescarga.setPadding(0, dp(4), 0, 0);
        porcentajeDescarga.setVisibility(View.GONE);
        panel.addView(porcentajeDescarga);

        LinearLayout acciones = new LinearLayout(this);
        acciones.setOrientation(LinearLayout.HORIZONTAL);
        acciones.setGravity(Gravity.CENTER);
        acciones.setPadding(0, dp(12), 0, 0);
        if (info != null) {
            Button descargar = new Button(this);
            descargar.setText("Descargar e instalar");
            descargar.setAllCaps(false);
            descargar.setTextColor(
                    DashboardTheme.luminance(scheme.accent) > 0.55f
                            ? Color.BLACK : Color.WHITE);
            GradientDrawable fondoBoton = new GradientDrawable();
            fondoBoton.setColor(scheme.accent);
            fondoBoton.setCornerRadius(scheme.cornerPx(this, 12f));
            descargar.setBackground(fondoBoton);
            descargar.setPadding(dp(16), dp(10), dp(16), dp(10));
            descargar.setOnClickListener(v -> {
                descargar.setEnabled(false);
                descargar.setText("Descargando…");
                progresoDescarga.setProgress(0);
                progresoDescarga.setVisibility(View.VISIBLE);
                porcentajeDescarga.setText("0 %");
                porcentajeDescarga.setVisibility(View.VISIBLE);
                estado.setVisibility(View.VISIBLE);
                estado.setText("Descargando " + info.getApkNombre() + " ("
                        + Actualizaciones.INSTANCE.formatoBytes(info.getTamano())
                        + ")…");
                fijarEstadoActualizacion("Descargando actualización v"
                        + info.getVersion() + "…");
                new Thread(() -> {
                    try {
                        File apk = Actualizaciones.INSTANCE
                                .descargarBloqueante(this, info,
                                        (descargados, total) -> {
                                            int porcentaje = Actualizaciones.INSTANCE
                                                    .porcentajeDescarga(
                                                            descargados, total);
                                            runOnUiThread(() -> {
                                                progresoDescarga
                                                        .setProgress(porcentaje);
                                                porcentajeDescarga.setText(
                                                        porcentaje + " %");
                                            });
                                        });
                        runOnUiThread(() -> {
                            progresoDescarga.setProgress(100);
                            porcentajeDescarga.setText("100 %");
                            estado.setText("Verificado · abriendo el instalador "
                                    + "del sistema. Acepta la actualización: "
                                    + "tus datos se conservan.");
                            fijarEstadoActualizacion(
                                    "Actualización v" + info.getVersion()
                                            + " descargada y verificada.");
                            try {
                                Actualizaciones.INSTANCE
                                        .instalarBloqueante(this, apk);
                            } catch (Exception e) {
                                estado.setText("No se instaló: " + e.getMessage());
                            }
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            estado.setText("No se instaló: " + e.getMessage());
                            fijarEstadoActualizacion(
                                    "Error al descargar la actualización: "
                                            + e.getMessage());
                            descargar.setEnabled(true);
                            descargar.setText("Reintentar descarga");
                        });
                    }
                }, "descargar-actualizacion").start();
            });
            acciones.addView(descargar);
        }
        TextView cerrar = text(info == null ? "Cerrar" : "Ahora no", 11f,
                scheme.muted, DashboardTheme.medium());
        cerrar.setGravity(Gravity.CENTER);
        cerrar.setPadding(dp(16), dp(10), dp(16), dp(10));
        cerrar.setOnClickListener(v -> dialog.dismiss());
        acciones.addView(cerrar);
        panel.addView(acciones);

        AppearanceStore.escalar(panel);
        dialog.setContentView(panel);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new ColorDrawable(Color.TRANSPARENT));
            int ancho = (int) (getResources().getDisplayMetrics().widthPixels * 0.9f);
            dialog.getWindow().setLayout(ancho,
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    private View backButton() {
        TextView back = text("VOLVER A STICKERS", 10f, scheme.accent,
                DashboardTheme.medium());
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(14), dp(13), dp(14), dp(13));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Color.TRANSPARENT);
        shape.setCornerRadius(dp(14f * scheme.cornerScale));
        shape.setStroke(dp(OutlineIntensity.ancho(1.5f)),
                OutlineIntensity.color(scheme.accent));
        back.setBackground(shape);
        back.setOnClickListener(v -> finish());
        return back;
    }

    private String deviceSub(DeviceSnapshot device) {
        if (device == null) return "N/D";
        String manufacturer = device.manufacturer;
        String brand = device.brand;
        if (!TextUtils.equals(manufacturer, brand)
                && !TextUtils.equals(brand, "N/D")) {
            return manufacturer + " · " + brand;
        }
        return manufacturer;
    }

    private TextView sectionLabel(String text) {
        TextView label = text(text, 8.5f, scheme.muted,
                DashboardTheme.mono());
        label.setLetterSpacing(0.2f);
        label.setPadding(0, 0, 0, 0);
        return label;
    }

    private TextView text(String value, float sizeSp, int color, Typeface typeface) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setTypeface(typeface);
        view.setIncludeFontPadding(false);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams matchWrapTop(int topDp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = dp(topDp);
        return lp;
    }

    private GridLayout.LayoutParams gridParams(int index, int columns) {
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = 0;
        lp.height = GridLayout.LayoutParams.WRAP_CONTENT;
        lp.columnSpec = GridLayout.spec(index % columns, 1f);
        lp.rowSpec = GridLayout.spec(index / columns);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        return lp;
    }

    private void applyPressElevation(View card) {
        StateListAnimator animator = new StateListAnimator();
        ObjectAnimator pressed = ObjectAnimator.ofFloat(card, "translationZ", dp(12));
        pressed.setDuration(120);
        ObjectAnimator normal = ObjectAnimator.ofFloat(card, "translationZ", dp(4));
        normal.setDuration(220);
        animator.addState(new int[]{android.R.attr.state_pressed}, pressed);
        animator.addState(new int[]{}, normal);
        card.setStateListAnimator(animator);
        card.setClickable(true);
        card.setOnClickListener(v -> {
            // Las tarjetas son informativas; el toque solo eleva la tarjeta.
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Las barras del sistema siguen el estilo activo unificado.
        StyleConfigStore.aplicarBarrasDeEstilo(this);
        DashboardTheme.Scheme current = DashboardTheme.scheme(this);
        if (scheme != null && !current.signature.equals(themeSignature)) {
            recreate();
            return;
        }
        scheme = current;
        themeSignature = current.signature;
        registerPackageReceiver();
        // Al volver de TEMAS → TIPOGRAFÍA se aplica el tamaño y la familia
        // persistidos sin recrear la pantalla ni perder el estado.
        AppearanceStore.iniciar(this);
        AppearanceStore.escalar(findViewById(android.R.id.content));
        if (viewModel != null) viewModel.refresh(this);
        comprobarActualizacionAutomatica();
    }

    /**
     * Detección automática al volver a primer plano sobre Información:
     * solo avisa con el diálogo si hay una versión nueva; no descarga ni
     * instala nada sin aceptación. Sin actualización o con error de red
     * no interrumpe (el botón manual sigue informando de todo).
     */
    private void comprobarActualizacionAutomatica() {
        long ahora = System.currentTimeMillis();
        if (comprobandoAutomatica || comprobandoActualizacion) return;
        if (ahora - ultimaComprobacionAutomatica < 15_000L) return;
        comprobandoAutomatica = true;
        ultimaComprobacionAutomatica = ahora;
        new Thread(() -> {
            try {
                Actualizaciones.Info info =
                        Actualizaciones.INSTANCE.comprobarBloqueante(this);
                if (info == null) return;
                String descartada = getSharedPreferences("sound_sticker",
                        MODE_PRIVATE).getString("actualizacion_descartada", "");
                if (info.getVersion().equals(descartada)) return;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (info.getVersion().equals(
                            versionDialogoAutomaticoMostrada)) return;
                    fijarEstadoActualizacion(
                            "Actualización disponible: v" + info.getVersion());
                    mostrarDialogoActualizacion(
                            "Actualización disponible · v" + info.getVersion(),
                            "Tamaño: " + Actualizaciones.INSTANCE
                                    .formatoBytes(info.getTamano())
                                    + "\nPublicada: " + Actualizaciones.INSTANCE
                                            .fechaLegible(info.getPublicada())
                                    + (info.getNotas().isEmpty() ? ""
                                            : "\n\n" + info.getNotas()),
                            info);
                    versionDialogoAutomaticoMostrada = info.getVersion();
                });
            } catch (Exception e) {
                // Reintentar en el próximo regreso a primer plano.
                ultimaComprobacionAutomatica = 0;
            } finally {
                comprobandoAutomatica = false;
            }
        }, "comprobar-actualizacion-automatica").start();
    }

    @Override
    protected void onPause() {
        unregisterPackageReceiver();
        // En la siguiente apertura el aviso vuelve a mostrarse si la
        // actualización sigue pendiente.
        versionDialogoAutomaticoMostrada = null;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (viewModel != null) viewModel.close();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        animationsEnabled = DashboardTheme.animationsEnabled(this);
        DashboardTheme.Scheme current = DashboardTheme.scheme(this);
        if (scheme == null || !current.signature.equals(themeSignature)) {
            recreate();
            return;
        }
        if (lastState != null) render(lastState);
        if (viewModel != null) viewModel.refresh(this);
    }

    private void registerPackageReceiver() {
        if (receiverRegistered) return;
        packageReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (viewModel != null) viewModel.refresh(DashboardActivity.this);
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        filter.addDataScheme("package");
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(packageReceiver, filter);
            }
            receiverRegistered = true;
        } catch (RuntimeException ignored) {
        }
    }

    private void unregisterPackageReceiver() {
        if (!receiverRegistered || packageReceiver == null) return;
        try {
            unregisterReceiver(packageReceiver);
        } catch (RuntimeException ignored) {
        }
        receiverRegistered = false;
        packageReceiver = null;
    }

    private int dp(float value) {
        return DashboardTheme.dp(this, value);
    }
}
