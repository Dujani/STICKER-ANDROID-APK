package com.dujani.soundsticker;

import android.content.Context;
import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Panel de pruebas (build de depuración).
 *
 * Esta pantalla NO forma parte del flujo normal del usuario: sirve para
 * inspeccionar en el propio teléfono lo que la app ha generado y detectar
 * rápido si MediaStore, los permisos o los archivos temporales fallan.
 */
public class DebugActivity extends Activity {
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }


    private TextView report;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ThemeManager.Palette palette = ThemeManager.load(this);
        getWindow().setStatusBarColor(palette.bg);
        getWindow().setNavigationBarColor(palette.bg);
        double luminance = 0.2126 * android.graphics.Color.red(palette.bg)
                + 0.7152 * android.graphics.Color.green(palette.bg)
                + 0.0722 * android.graphics.Color.blue(palette.bg);
        boolean light = luminance > 140;
        getWindow().getDecorView().setSystemUiVisibility(light
                ? android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        // Misma superficie que el resto: opacidad y redondeo elegidos.
        GradientDrawable superficie = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{StyleConfigStore.conOpacidadTarjeta(this, palette.card),
                        StyleConfigStore.conOpacidadTarjeta(this, palette.bg)});
        superficie.setCornerRadius(20 * getResources().getDisplayMetrics().density
                * ThemeManager.cornerScale(this));
        superficie.setStroke((int) Math.max(0f,
                        OutlineIntensity.ancho(1f)
                                * getResources().getDisplayMetrics().density),
                OutlineIntensity.color(palette.stroke));
        root.setBackground(superficie);

        TextView title = new TextView(this);
        title.setText("Diagnóstico (debug)");
        title.setTextSize(22);
        title.setTextColor(palette.text);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        root.addView(title);

        report = new TextView(this);
        report.setTextSize(13);
        report.setTextColor(palette.muted);
        report.setPadding(0, 24, 0, 24);
        report.setTextIsSelectable(true);
        report.setTag(UiText.DESCRIPCION);
        root.addView(report);

        Button refresh = themeButton("Actualizar informe", palette);
        refresh.setOnClickListener(v -> refresh());
        root.addView(refresh);

        Button galeria = themeButton("Abrir carpeta en la galería", palette);
        galeria.setOnClickListener(v -> openGallery());
        root.addView(galeria);

        // Fondo global animado con el desenfoque elegido, como en Main.
        android.widget.FrameLayout shell = new android.widget.FrameLayout(this);
        GlobalBackgroundView fondo = new GlobalBackgroundView(this, palette);
        int desenfoque = StyleConfigStore.blurDp(this);
        if (desenfoque > 0) {
            try {
                float px = desenfoque * 0.8f
                        * getResources().getDisplayMetrics().density;
                fondo.setRenderEffect(android.graphics.RenderEffect
                        .createBlurEffect(px, px,
                                android.graphics.Shader.TileMode.CLAMP));
            } catch (RuntimeException ignored) {
            }
        }
        shell.addView(fondo, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(root);
        int margen = (int) (14 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout.LayoutParams params =
                new android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(margen, margen, margen, margen);
        shell.addView(scroll, params);
        setContentView(shell);
        AppearanceStore.INSTANCE.cargarBloqueante(this);
        UiText.INSTANCE.aplicar(shell);
        AppearanceStore.INSTANCE.escalar(shell);
        refresh();
    }

    private Button themeButton(String label, ThemeManager.Palette palette) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(palette.accent);
        button.setAllCaps(false);
        GradientDrawable background = new GradientDrawable();
        background.setColor(StyleConfigStore.conOpacidadTarjeta(this, palette.card));
        background.setCornerRadius(14 * getResources().getDisplayMetrics().density
                * ThemeManager.cornerScale(this));
        background.setStroke((int) Math.max(0f,
                        OutlineIntensity.ancho(2f)
                                * getResources().getDisplayMetrics().density),
                OutlineIntensity.color(palette.stroke));
        button.setBackground(background);
        button.setMinHeight((int) (StyleConfigStore.controlHeightDp(this, 46)
                * getResources().getDisplayMetrics().density));
        button.setTag(UiText.FUNCION);
        return button;
    }

    @Override
    protected void onResume() {
        super.onResume();
        StyleConfigStore.aplicarBarrasDeEstilo(this);
        UiText.INSTANCE.aplicar(findViewById(android.R.id.content));
        AppearanceStore.INSTANCE.escalar(findViewById(android.R.id.content));
        refresh();
    }

    private void refresh() {
        StringBuilder sb = new StringBuilder();
        sb.append("Paquete: ").append(getPackageName()).append('\n');
        sb.append("Versión: ").append(versionName()).append(" (").append(versionCode()).append(")\n");
        sb.append("SDK: ").append(android.os.Build.VERSION.SDK_INT)
                .append(" · ").append(android.os.Build.MANUFACTURER)
                .append(' ').append(android.os.Build.MODEL).append('\n');
        sb.append("Depuración: ").append((getApplicationInfo().flags
                & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 ? "sí" : "no").append('\n');
        sb.append("Ajustes: ").append(dumpPrefs()).append("\n\n");

        sb.append("Carpeta privada:\n").append(exportsDir().getAbsolutePath()).append('\n');
        java.io.File[] files = exportsDir().listFiles();
        if (files == null || files.length == 0) {
            sb.append("  (vacía)\n");
        } else {
            java.util.Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (java.io.File f : files) {
                sb.append("  · ").append(f.getName())
                        .append(" — ").append(f.length() / 1024).append(" KB\n");
            }
        }

        sb.append("\nÚltimos MP4 en la galería (Movies/SoundStickerStudio):\n");
        try (Cursor c = getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media.DISPLAY_NAME,
                        MediaStore.Video.Media.SIZE,
                        MediaStore.Video.Media.DATE_ADDED},
                MediaStore.Video.Media.RELATIVE_PATH + " LIKE ?",
                new String[]{"%" + "SoundStickerStudio" + "%"},
                MediaStore.Video.Media.DATE_ADDED + " DESC")) {
            int count = 0;
            while (c != null && c.moveToNext() && count < 10) {
                sb.append("  · ").append(c.getString(0))
                        .append(" — ").append(c.getLong(1) / 1024).append(" KB\n");
                count++;
            }
            if (count == 0) sb.append("  (ninguno)\n");
        } catch (Exception e) {
            sb.append("  error: ").append(e).append('\n');
        }

        sb.append("\nPermisos:\n");
        sb.append("  READ_MEDIA_VIDEO: ").append(permission(Manifest.permission.READ_MEDIA_VIDEO)).append('\n');
        sb.append("  WRITE_EXTERNAL_STORAGE: ").append(permission(Manifest.permission.WRITE_EXTERNAL_STORAGE)).append('\n');

        report.setText(sb);
    }

    private String dumpPrefs() {
        return getSharedPreferences("sound_sticker", MODE_PRIVATE).getAll().toString();
    }

    private String permission(String name) {
        int state = checkSelfPermission(name);
        return state == android.content.pm.PackageManager.PERMISSION_GRANTED ? "concedido" : "denegado";
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private long versionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
        } catch (Exception e) {
            return -1;
        }
    }

    private java.io.File exportsDir() {
        java.io.File base = getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        if (base == null) base = new java.io.File(getFilesDir(), "movies");
        return new java.io.File(base, "SoundStickerStudio");
    }

    private void openGallery() {
        try {
            Intent intent = new Intent(Intent.ACTION_PICK,
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
            intent.setType("video/*");
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir la galería: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }
}
