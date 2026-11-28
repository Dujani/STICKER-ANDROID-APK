package com.dujani.soundsticker;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/**
 * Controlador único de "Enviar pack a chat o grupo".
 * Detecta si el pack es de imágenes o de movimiento/vídeo y ofrece solo las
 * modalidades compatibles.
 */
public final class PackSendController {

    private final Activity activity;
    private final ThemeManager.Palette palette;

    public PackSendController(Activity activity) {
        this.activity = activity;
        this.palette = ThemeManager.load(activity);
    }

    public void show(StickerPackBuilder.Pack pack) {
        if (pack == null) {
            message("NO HAY PACK PARA ENVIAR",
                    "Primero crea un pack con «CREAR PACK IMAGEN PARA COMPARTIR» o "
                            + "«CREAR PACK MOVIMIENTO PARA COMPARTIR».");
            return;
        }
        if (!PackTypeDetector.isValid(pack)) {
            message("PACK VACÍO", "El pack no contiene stickers. Vuelve a crearlo.");
            return;
        }
        boolean video = PackTypeDetector.isAnimated(pack);
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();

        TextView title = new TextView(activity);
        title.setText("ENVIAR PACK A CHAT O GRUPO");
        title.setTextSize(13);
        title.setLetterSpacing(0.1f);
        title.setTextColor(palette.accent);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        TextView name = new TextView(activity);
        name.setText(pack.name + "\n" + PackTypeDetector.label(pack));
        name.setTextSize(10);
        name.setTextColor(palette.muted);
        name.setPadding(0, dp(6), 0, dp(6));
        panel.addView(name);

        Button individual = option(video ? "ENVIAR VÍDEO INDIVIDUAL"
                : "ENVIAR STICKER INDIVIDUAL", palette.accent, () -> {
            dialog.dismiss();
            showItemPicker(pack);
        });
        panel.addView(individual, lp(dp(6)));

        Button full = option(video ? "ENVIAR PACK COMPLETO DE VÍDEOS"
                : "ENVIAR PACK COMPLETO", palette.green, () -> {
            dialog.dismiss();
            if (video) showFullVideo(pack);
            else showFullImage(pack);
        });
        panel.addView(full, lp(dp(6)));

        Button cancel = option("CANCELAR", palette.muted, dialog::dismiss);
        panel.addView(cancel, lp(dp(12)));

        show(dialog, panel);
    }

    private void showItemPicker(StickerPackBuilder.Pack pack) {
        boolean video = PackTypeDetector.isAnimated(pack);
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();

        TextView title = new TextView(activity);
        title.setText(video ? "SELECCIONA UN VÍDEO" : "SELECCIONA UN STICKER");
        title.setTextSize(13);
        title.setTextColor(palette.accent);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        TextView note = new TextView(activity);
        note.setText(video
                ? "Se enviará el WebP animado seleccionado. Los packs de movimiento no "
                + "incluyen audio; para audio usa el MP4 con el creador de WhatsApp."
                : "Se enviará el WebP 512×512 seleccionado, conservando transparencia y "
                + "formato de sticker.");
        note.setTextSize(9);
        note.setTextColor(palette.muted);
        note.setPadding(0, dp(6), 0, dp(6));
        panel.addView(note);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        File dir = StickerPackBuilder.dir(activity, pack.id);
        for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
            File file = new File(dir, sticker.fileName);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(optionShape(palette.card, palette.stroke, 1));
            ImageView thumb = new ImageView(activity);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 2;
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (bitmap != null) thumb.setImageBitmap(bitmap);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            row.addView(thumb, new LinearLayout.LayoutParams(dp(52), dp(52)));
            LinearLayout texts = new LinearLayout(activity);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            textsLp.leftMargin = dp(10);
            row.addView(texts, textsLp);
            TextView name = new TextView(activity);
            name.setText(sticker.fileName);
            name.setTextSize(10);
            name.setTextColor(palette.text);
            texts.addView(name);
            TextView meta = new TextView(activity);
            meta.setText(file.length() / 1024 + " KB · " + sticker.emoji);
            meta.setTextSize(8);
            meta.setTextColor(palette.muted);
            texts.addView(meta);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (!file.isFile()) {
                    Toast.makeText(activity, "El sticker no existe en disco",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                WhatsAppIntegrationManager.shareOneWebp(activity, pack, sticker);
                Toast.makeText(activity, video
                        ? "Enviando el WebP animado seleccionado"
                        : "Enviando el sticker WebP seleccionado",
                        Toast.LENGTH_SHORT).show();
            });
            list.addView(row, lp(dp(5)));
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(360));
        scrollLp.topMargin = dp(6);
        panel.addView(scroll, scrollLp);

        Button cancel = option("CANCELAR", palette.muted, dialog::dismiss);
        panel.addView(cancel, lp(dp(10)));
        show(dialog, panel);
    }

    private void showFullImage(StickerPackBuilder.Pack pack) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();

        TextView title = new TextView(activity);
        title.setText("PACK COMPLETO DE IMÁGENES");
        title.setTextSize(13);
        title.setTextColor(palette.accent);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        TextView desc = new TextView(activity);
        desc.setText("Incluye portada, nombre, autor y los " + pack.stickers.size()
                + " stickers. WhatsApp no permite a apps externas enviar el mensaje nativo "
                + "de pack; estas son las dos vías oficiales disponibles.");
        desc.setTextSize(9);
        desc.setTextColor(palette.muted);
        desc.setPadding(0, dp(6), 0, dp(6));
        panel.addView(desc);

        Button add = option("AÑADIR PACK A MI BANDEJA DE WHATSAPP", palette.accent, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.addPackToWhatsApp(activity, pack);
        });
        panel.addView(add, lp(dp(6)));

        Button share = option("ENVIAR PACK AL CHAT (.wastickers)", palette.green, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareWastickers(activity, pack);
        });
        panel.addView(share, lp(dp(6)));

        TextView note = new TextView(activity);
        note.setText("El archivo .wastickers contiene portada, nombre, autor y todos los "
                + "WebP. Se envía al chat o grupo y el destinatario lo abre con Sticker Maker "
                + "para añadirlo. WhatsApp no ofrece un intent público para enviar un pack "
                + "nativo a un chat.");
        note.setTextSize(8);
        note.setTextColor(palette.muted);
        note.setPadding(0, dp(8), 0, 0);
        panel.addView(note);

        Button cancel = option("CANCELAR", palette.muted, dialog::dismiss);
        panel.addView(cancel, lp(dp(10)));
        show(dialog, panel);
    }

    private void showFullVideo(StickerPackBuilder.Pack pack) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();

        TextView title = new TextView(activity);
        title.setText("PACK COMPLETO DE VÍDEOS");
        title.setTextSize(13);
        title.setTextColor(palette.accent);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        TextView desc = new TextView(activity);
        desc.setText("Se enviarán los " + pack.stickers.size() + " WebP animados del pack, "
                + "en orden y con sus nombres. Los packs de movimiento son WebP sin audio; "
                + "WhatsApp no permite audio en el contrato de packs. Para audio usa el MP4 "
                + "y el creador nativo.");
        desc.setTextSize(9);
        desc.setTextColor(palette.muted);
        desc.setPadding(0, dp(6), 0, dp(6));
        panel.addView(desc);

        Button share = option("COMPARTIR TODOS LOS VÍDEOS", palette.green, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareAllWebps(activity, pack);
        });
        panel.addView(share, lp(dp(6)));

        Button cancel = option("CANCELAR", palette.muted, dialog::dismiss);
        panel.addView(cancel, lp(dp(10)));
        show(dialog, panel);
    }

    private void message(String titleText, String body) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();
        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextSize(13);
        title.setTextColor(palette.accent);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView text = new TextView(activity);
        text.setText(body);
        text.setTextSize(10);
        text.setTextColor(palette.text);
        text.setPadding(0, dp(8), 0, dp(8));
        panel.addView(text);
        Button close = option("CERRAR", palette.accent, dialog::dismiss);
        panel.addView(close, lp(dp(8)));
        show(dialog, panel);
    }

    private LinearLayout panel() {
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable background = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{palette.card, palette.bg});
        background.setCornerRadius(dp(22));
        background.setStroke(dp(1), palette.accent);
        panel.setBackground(background);
        return panel;
    }

    private void show(Dialog dialog, LinearLayout panel) {
        dialog.setContentView(panel);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.7f;
            params.width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.92f);
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.CENTER;
            window.setAttributes(params);
        }
    }

    private Button option(String label, int color, Runnable action) {
        Button button = new Button(activity);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(11);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        button.setTextColor(color);
        button.setMinHeight(dp(46));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf((color & 0x00FFFFFF) | 0x33000000),
                optionShape(Color.TRANSPARENT, color, 1.5f), null));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private GradientDrawable optionShape(int fill, int stroke, float strokeDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(14));
        shape.setStroke(dp(strokeDp), stroke);
        return shape;
    }

    private LinearLayout.LayoutParams lp(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMargin;
        return lp;
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
