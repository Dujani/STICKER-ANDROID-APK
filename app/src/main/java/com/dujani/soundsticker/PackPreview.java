package com.dujani.soundsticker;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Vistas de vista previa reutilizables para packs y stickers. */
public final class PackPreview {

    private static final ExecutorService DECODIFICADOR =
            Executors.newFixedThreadPool(2);

    private PackPreview() {
    }

    /**
     * Igual que {@link #bind} pero decodificando fuera del hilo principal:
     * abrir un menú no debe congelarse decodificando la vista previa
     * animada ni las miniaturas del pack.
     */
    public static void bindAsync(ImageView view, File file, boolean animate,
                                 int sizeDp) {
        if (view == null || file == null || !file.isFile()) return;
        final String ruta = file.getAbsolutePath();
        view.setTag(ruta);
        DECODIFICADOR.execute(() -> {
            Object imagen = decode(view, file, animate, sizeDp);
            if (imagen == null) return;
            view.post(() -> {
                if (!ruta.equals(view.getTag())) return;
                if (imagen instanceof Drawable) {
                    view.setImageDrawable((Drawable) imagen);
                    if (imagen instanceof AnimatedImageDrawable) {
                        ((AnimatedImageDrawable) imagen).setRepeatCount(
                                AnimatedImageDrawable.REPEAT_INFINITE);
                        ((AnimatedImageDrawable) imagen).start();
                    }
                } else if (imagen instanceof Bitmap) {
                    view.setImageBitmap((Bitmap) imagen);
                }
            });
        });
    }

    private static Object decode(ImageView view, File file, boolean animate,
                                 int sizeDp) {
        int targetPx = Math.max(1, Math.round(sizeDp
                * view.getResources().getDisplayMetrics().density));
        if (animate && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                ImageDecoder.Source source = ImageDecoder.createSource(file);
                return ImageDecoder.decodeDrawable(source, (decoder, info, s) -> {
                    int width = info.getSize().getWidth();
                    int height = info.getSize().getHeight();
                    if (width > 0 && height > 0) {
                        float scale = Math.min((float) targetPx / width,
                                (float) targetPx / height);
                        decoder.setTargetSize(Math.max(1, Math.round(width * scale)),
                                Math.max(1, Math.round(height * scale)));
                    }
                });
            } catch (Exception ignored) {
            }
        }
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            int sample = 1;
            int side = Math.max(options.outWidth, options.outHeight);
            while (side / (sample * 2) >= targetPx) sample *= 2;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static LinearLayout summary(Activity activity, StickerPackBuilder.Pack pack) {
        ThemeManager.Palette palette = ThemeManager.load(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        ImageView tray = new ImageView(activity);
        tray.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tray.setBackground(rounded(activity, palette.card, 12));
        bindAsync(tray, new File(StickerPackBuilder.dir(activity, pack.id),
                pack.trayFile == null ? "tray.png" : pack.trayFile), false, 56);
        head.addView(tray, new LinearLayout.LayoutParams(dp(activity, 56), dp(activity, 56)));

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(activity, 10);
        head.addView(texts, textsLp);

        TextView name = new TextView(activity);
        name.setText(pack.name);
        name.setTextSize(11);
        name.setTextColor(palette.text);
        name.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        texts.addView(name);

        TextView meta = new TextView(activity);
        meta.setText(pack.stickers.size() + " stickers · "
                + (pack.animated ? "animados sin audio" : "imágenes 512×512")
                + " · " + pack.publisher);
        meta.setTextSize(9);
        meta.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        meta.setTextColor(palette.muted);
        meta.setPadding(0, dp(activity, 3), 0, 0);
        texts.addView(meta);

        root.addView(head);

        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(activity, 9), 0, 0);
        File dir = StickerPackBuilder.dir(activity, pack.id);
        int max = Math.min(pack.stickers.size(), 8);
        for (int i = 0; i < max; i++) {
            StickerPackBuilder.StickerFile sticker = pack.stickers.get(i);
            ImageView image = new ImageView(activity);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setBackground(rounded(activity, palette.bg, 10));
            bindAsync(image, new File(dir, sticker.fileName), false, 64);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    dp(activity, 64), dp(activity, 64));
            lp.rightMargin = dp(activity, 6);
            row.addView(image, lp);
        }
        scroll.addView(row);
        root.addView(scroll);
        return root;
    }

    public static void bind(ImageView view, File file, boolean animate, int sizeDp) {
        if (file == null || !file.isFile()) return;
        int targetPx = Math.max(1, Math.round(sizeDp
                * view.getResources().getDisplayMetrics().density));
        if (animate && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                ImageDecoder.Source source = ImageDecoder.createSource(file);
                Drawable drawable = ImageDecoder.decodeDrawable(source, (decoder, info, s) -> {
                    int width = info.getSize().getWidth();
                    int height = info.getSize().getHeight();
                    if (width > 0 && height > 0) {
                        float scale = Math.min((float) targetPx / width,
                                (float) targetPx / height);
                        decoder.setTargetSize(Math.max(1, Math.round(width * scale)),
                                Math.max(1, Math.round(height * scale)));
                    }
                });
                view.setImageDrawable(drawable);
                if (drawable instanceof AnimatedImageDrawable) {
                    ((AnimatedImageDrawable) drawable).setRepeatCount(
                            AnimatedImageDrawable.REPEAT_INFINITE);
                    ((AnimatedImageDrawable) drawable).start();
                }
                return;
            } catch (Exception ignored) {
            }
        }
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            int sample = 1;
            int side = Math.max(options.outWidth, options.outHeight);
            while (side / (sample * 2) >= targetPx) sample *= 2;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (bitmap != null) view.setImageBitmap(bitmap);
        } catch (Exception ignored) {
        }
    }

    public static GradientDrawable rounded(Activity activity, int color, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(activity,
                radiusDp * ThemeManager.cornerScale(activity)));
        return shape;
    }

    public static int dp(Activity activity, float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
