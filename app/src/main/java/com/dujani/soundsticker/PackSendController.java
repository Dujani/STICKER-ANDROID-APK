package com.dujani.soundsticker;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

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

    /** Abre directamente las opciones de pack completo (enlace, ZIP, .STK, añadir, .webp). */
    public void showFullOptions(StickerPackBuilder.Pack pack) {
        if (pack == null || !PackTypeDetector.isValid(pack)) {
            message("PACK VACÍO", "No hay stickers para enviar.");
            return;
        }
        PackValidator.Result validation = PackValidator.validate(activity, pack);
        if (!validation.ok) {
            message("PACK NO COMPATIBLE CON WHATSAPP", validation.message);
            return;
        }
        if (PackTypeDetector.isAnimated(pack)) showFullVideo(pack);
        else showFullImage(pack);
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
        PackValidator.Result validation = PackValidator.validate(activity, pack);
        if (!validation.ok) {
            message("PACK NO COMPATIBLE CON WHATSAPP",
                    validation.message + "\n\nCorrige el pack y vuelve a intentarlo. "
                            + "WhatsApp exige 3–30 stickers, 512×512, WebP estático ≤100 KB "
                            + "o animado ≤500 KB y portada PNG 96×96 ≤50 KB.");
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);

        TextView name = new TextView(activity);
        name.setText(PackTypeDetector.label(pack));
        name.setTextSize(9);
        name.setTextColor(palette.muted);
        name.setPadding(0, dp(5), 0, dp(3));
        panel.addView(name);
        panel.addView(PackPreview.summary(activity, pack), lp(dp(4)));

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

        if (video) {
            Button videoAudio = option("ENVIAR PACK DE VÍDEO CON AUDIO",
                    palette.amber, () -> {
                dialog.dismiss();
                if (activity instanceof MainActivity) {
                    ((MainActivity) activity).createMotionAudioPack();
                }
            });
            panel.addView(videoAudio, lp(dp(6)));

            Button addWithAudio = option(
                    "AÑADIR CON AUDIO (BAILEYS)",
                    palette.green, () -> {
                dialog.dismiss();
                if (activity instanceof MainActivity) {
                    ((MainActivity) activity).iniciarEnvioSoundSticker(pack, null, null);
                }
            });
            panel.addView(addWithAudio, lp(dp(6)));
        }

        Button modes = option("MODALIDADES: A PACK · B VÍDEO · C AUDIO NATIVO",
                palette.accent, () -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).showAddPackModes(pack);
            } else {
                WhatsAppIntegrationManager.addPackToWhatsApp(activity, pack);
            }
        });
        panel.addView(modes, lp(dp(6)));

        Button zip = option("ENVIAR TODO EN ZIP (WEBP + VÍDEO/AUDIO)",
                palette.amber, () -> {
            dialog.dismiss();
            shareUniversalZip(pack, false);
        });
        panel.addView(zip, lp(dp(6)));

        Button stk = option("ENVIAR .STK (ABRE SOLO CON LA APP)", palette.muted, () -> {
            dialog.dismiss();
            confirmStk(pack);
        });
        panel.addView(stk, lp(dp(6)));

        Button export = option("EXPORTAR CON FORMATO… (ZIP/STK/WEBP)",
                palette.green, () -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).showExportFormatFor(pack,
                        new ArrayList<>(pack.stickers));
            }
        });
        panel.addView(export, lp(dp(6)));

        Button explorer = option("BUSCAR ZIP/.STK EN EL TELÉFONO", palette.muted,
                () -> {
                    dialog.dismiss();
                    openFileExplorer();
                });
        panel.addView(explorer, lp(dp(6)));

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
        title.setText(video ? "SELECCIONA STICKERS ANIMADOS" : "SELECCIONA STICKERS");
        title.setTextSize(13);
        title.setTextColor(palette.accent);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);

        TextView note = new TextView(activity);
        note.setText("Toca un sticker para marcarlo y enviar varios a la vez. Pulsa VER "
                + "para la vista previa individual. Se envían los WebP 512×512 reales.");
        note.setTextSize(9);
        note.setTextColor(palette.muted);
        note.setPadding(0, dp(6), 0, dp(6));
        panel.addView(note);

        final LinkedHashSet<StickerPackBuilder.StickerFile> selected = new LinkedHashSet<>();
        final Button[] sendSelected = new Button[1];

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        File dir = StickerPackBuilder.dir(activity, pack.id);
        for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
            File file = new File(dir, sticker.fileName);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            // Cada fila es una opción con contorno propio y estados normal,
            // pulsado, seleccionado y deshabilitado, igual que los botones.
            GradientDrawable rowNormal = optionShape(
                    withAlpha(palette.accent, 0x10), visibleStroke(palette.accent), 1f);
            GradientDrawable rowSelectedShape = optionShape(
                    withAlpha(palette.accent, 0x2E), visibleStroke(palette.accent), 2f);
            GradientDrawable rowPressedShape = optionShape(
                    withAlpha(palette.accent, 0x22), visibleStroke(palette.accent), 2f);
            GradientDrawable rowDisabled = optionShape(
                    withAlpha(palette.accent, 0x08),
                    withAlpha(visibleStroke(palette.accent), 0x66), 1f);
            android.graphics.drawable.StateListDrawable rowStates =
                    new android.graphics.drawable.StateListDrawable();
            rowStates.addState(new int[]{-android.R.attr.state_enabled}, rowDisabled);
            rowStates.addState(new int[]{android.R.attr.state_selected}, rowSelectedShape);
            rowStates.addState(new int[]{android.R.attr.state_pressed}, rowPressedShape);
            rowStates.addState(new int[]{}, rowNormal);
            row.setBackground(new android.graphics.drawable.RippleDrawable(
                    ColorStateList.valueOf(withAlpha(palette.accent, 0x33)),
                    rowStates, null));

            CheckBox check = new CheckBox(activity);
            check.setClickable(false);
            check.setFocusable(false);
            check.setButtonTintList(ColorStateList.valueOf(palette.accent));
            row.addView(check, new LinearLayout.LayoutParams(dp(34), dp(34)));

            ImageView thumb = new ImageView(activity);
            PackPreview.bind(thumb, file, false, 52);
            thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
            row.addView(thumb, new LinearLayout.LayoutParams(dp(52), dp(52)));
            LinearLayout texts = new LinearLayout(activity);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            textsLp.leftMargin = dp(8);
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

            TextView preview = new TextView(activity);
            preview.setText("VER");
            UiText.INSTANCE.funcional(preview);
            preview.setTextColor(palette.accent);
            preview.setPadding(dp(8), dp(8), dp(4), dp(8));
            preview.setMinHeight(dp(34));
            preview.setGravity(Gravity.CENTER);
            GradientDrawable previewNormal = optionShape(Color.TRANSPARENT,
                    visibleStroke(palette.accent), 1.5f);
            GradientDrawable previewSelected = optionShape(
                    withAlpha(palette.accent, 0x2E),
                    visibleStroke(palette.accent), 2f);
            GradientDrawable previewDisabled = optionShape(
                    withAlpha(palette.accent, 0x08),
                    withAlpha(visibleStroke(palette.accent), 0x66), 1.5f);
            android.graphics.drawable.StateListDrawable previewStates =
                    new android.graphics.drawable.StateListDrawable();
            previewStates.addState(new int[]{-android.R.attr.state_enabled},
                    previewDisabled);
            previewStates.addState(new int[]{android.R.attr.state_selected},
                    previewSelected);
            previewStates.addState(new int[]{android.R.attr.state_pressed},
                    previewSelected);
            previewStates.addState(new int[]{}, previewNormal);
            preview.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(withAlpha(palette.accent, 0x33)),
                    previewStates, null));
            preview.setOnClickListener(v -> {
                if (!file.isFile() || file.length() == 0) {
                    Toast.makeText(activity, "El sticker no existe o está vacío en disco. "
                            + "Vuelve a crear el pack.", Toast.LENGTH_LONG).show();
                    return;
                }
                showStickerPreview(pack, sticker, video);
            });
            row.addView(preview);

            row.setOnClickListener(v -> {
                if (!file.isFile() || file.length() == 0) {
                    Toast.makeText(activity, "«" + sticker.fileName + "» está vacío. "
                            + "Vuelve a crear el pack para poder compartirlo.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (selected.contains(sticker)) {
                    selected.remove(sticker);
                    check.setChecked(false);
                } else {
                    selected.add(sticker);
                    check.setChecked(true);
                }
                row.setSelected(selected.contains(sticker));
                if (sendSelected[0] != null) {
                    sendSelected[0].setText("ENVIAR SELECCIÓN A WHATSAPP (" + selected.size() + ")");
                }
            });
            list.addView(row, lp(dp(5)));
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(330));
        scrollLp.topMargin = dp(6);
        panel.addView(scroll, scrollLp);

        Button send = option("ENVIAR SELECCIÓN A WHATSAPP (0)", palette.green, () -> {
            if (selected.isEmpty()) {
                Toast.makeText(activity, "Selecciona al menos un sticker",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            List<StickerPackBuilder.StickerFile> stickers = new ArrayList<>(selected);
            WhatsAppIntegrationManager.shareWebps(activity, pack, stickers);
        });
        sendSelected[0] = send;
        panel.addView(send, lp(dp(8)));

        Button otherApp = option("COMPARTIR SELECCIONADOS CON OTRA APP", palette.amber, () -> {
            if (selected.isEmpty()) {
                Toast.makeText(activity, "Selecciona al menos un sticker",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            WhatsAppIntegrationManager.shareWebpsAny(activity, pack,
                    new ArrayList<>(selected));
        });
        panel.addView(otherApp, lp(dp(6)));

        Button more = option("MÁS OPCIONES: PACK/ENLACE/ZIP/.STK", palette.amber, () -> {
            if (selected.isEmpty()) {
                Toast.makeText(activity, "Selecciona al menos un sticker",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            buildSubsetAndShow(pack, new ArrayList<>(selected));
        });
        panel.addView(more, lp(dp(6)));

        Button explorer = option("BUSCAR ZIP/.STK EN EL TELÉFONO", palette.muted, () -> {
            dialog.dismiss();
            openFileExplorer();
        });
        panel.addView(explorer, lp(dp(6)));

        Button cancel = option("CANCELAR", palette.muted, dialog::dismiss);
        panel.addView(cancel, lp(dp(6)));
        show(dialog, panel);
    }

    private void buildSubsetAndShow(StickerPackBuilder.Pack source,
                                    final List<StickerPackBuilder.StickerFile> chosen) {
        Dialog progress = new Dialog(activity);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();
        TextView title = new TextView(activity);
        title.setText("PREPARANDO SELECCIÓN");
        title.setTextSize(12);
        title.setTextColor(palette.accent);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        show(progress, panel);

        final String progressId = StickerProgress.INSTANCE.iniciar(
                "Preparar selección de pack");
        StickerProgress.INSTANCE.reportar(progressId, 5,
                "Selección · " + chosen.size() + " stickers");
        new Thread(() -> {
            try {
                final StickerPackBuilder.Pack subset = StickerPackBuilder.buildSubset(
                        activity, source, chosen);
                StickerProgress.INSTANCE.reportar(progressId, 90,
                        "Guardando la selección");
                StickerPackBuilder.save(activity, source);
                boolean valido = subset != null && subset.stickers != null
                        && !subset.stickers.isEmpty();
                StickerProgress.INSTANCE.completar(progressId,
                        "SELECCIÓN VALIDADA", valido);
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    showFullOptions(subset);
                });
            } catch (Exception e) {
                final String text = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                StickerProgress.INSTANCE.fallar(progressId, text);
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    message("NO SE PUDO PREPARAR LA SELECCIÓN", text);
                });
            }
        }, "subset-options").start();
    }

    private void openFileExplorer() {
        if (activity instanceof MainActivity) {
            ((MainActivity) activity).openStickerFilePicker();
        } else {
            Toast.makeText(activity, "Explorador no disponible", Toast.LENGTH_SHORT).show();
        }
    }

    public void showSticker(StickerPackBuilder.Pack pack,
                            StickerPackBuilder.StickerFile sticker) {
        showStickerPreview(pack, sticker, PackTypeDetector.isAnimated(pack));
    }

    private void showStickerPreview(StickerPackBuilder.Pack pack,
                                    StickerPackBuilder.StickerFile sticker,
                                    boolean video) {
        File file = new File(StickerPackBuilder.dir(activity, pack.id), sticker.fileName);
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();

        TextView title = new TextView(activity);
        title.setText("VISTA PREVIA DEL STICKER");
        title.setTextSize(13);
        title.setTextColor(palette.accent);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);

        ImageView preview = new ImageView(activity);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(optionShape(palette.bg, palette.stroke, 1));
        PackPreview.bind(preview, file, true, 240);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(dp(240), dp(240));
        previewLp.gravity = Gravity.CENTER_HORIZONTAL;
        previewLp.topMargin = dp(10);
        panel.addView(preview, previewLp);

        TextView meta = new TextView(activity);
        meta.setText(sticker.fileName + "\n" + (file.length() / 1024) + " KB · 512×512 · "
                + (video ? "WebP animado sin audio" : "WebP estático con transparencia"));
        meta.setTextSize(9);
        meta.setTextColor(palette.muted);
        meta.setGravity(Gravity.CENTER);
        meta.setPadding(0, dp(8), 0, dp(8));
        panel.addView(meta);

        Button send = option("ENVIAR A UN CHAT O GRUPO", palette.accent, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareOneWebp(activity, pack, sticker);
            Toast.makeText(activity, "WhatsApp abrirá el selector de chat",
                    Toast.LENGTH_SHORT).show();
        });
        panel.addView(send, lp(dp(6)));

        Button shareAny = option("COMPARTIR CON OTRA APP", palette.amber, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareFileAny(activity, file, "image/webp");
        });
        panel.addView(shareAny, lp(dp(6)));

        Button save = option("GUARDAR STICKER COMO… (ELEGIR CARPETA)",
                palette.green, () -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).saveFileWithPicker(file, "image/webp");
            }
        });
        panel.addView(save, lp(dp(6)));

        Button single = option("CREAR ENLACE DE PACK DE 1 STICKER", palette.green, () -> {
            dialog.dismiss();
            createSinglePack(pack, sticker, video);
        });
        panel.addView(single, lp(dp(6)));

        Button more = option("MÁS OPCIONES: PACK/ENLACE/ZIP/.STK", palette.amber, () -> {
            dialog.dismiss();
            List<StickerPackBuilder.StickerFile> one = new ArrayList<>();
            one.add(sticker);
            buildSubsetAndShow(pack, one);
        });
        panel.addView(more, lp(dp(6)));

        TextView note = new TextView(activity);
        note.setText("ENVIAR A UN CHAT usa ACTION_SEND con el WebP real. WhatsApp puede "
                + "mostrarlo como imagen o sticker según tu versión; si no aparece "
                + "«Añadir a stickers», el destinatario puede usar el enlace de pack de "
                + "1 sticker. WhatsApp exige mínimo 3, así que el enlace crea 3 copias "
                + "del mismo sticker y le ofrece AÑADIR A MI WHATSAPP.");
        note.setTextSize(8);
        note.setTextColor(palette.muted);
        note.setPadding(0, dp(8), 0, 0);
        panel.addView(note);

        Button cancel = option("CANCELAR", palette.muted, dialog::dismiss);
        panel.addView(cancel, lp(dp(10)));
        show(dialog, panel);
    }

    private void createSinglePack(StickerPackBuilder.Pack pack,
                                  StickerPackBuilder.StickerFile sticker, boolean video) {
        Dialog progress = new Dialog(activity);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();
        TextView title = new TextView(activity);
        title.setText("PREPARANDO PACK DE 1 STICKER");
        title.setTextSize(12);
        title.setTextColor(palette.accent);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);
        TextView hint = new TextView(activity);
        hint.setText("Se crearán 3 copias para cumplir el mínimo de WhatsApp…");
        hint.setTextSize(9);
        hint.setTextColor(palette.muted);
        hint.setPadding(0, dp(8), 0, dp(4));
        panel.addView(hint);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        show(progress, panel);

        final String progressId = StickerProgress.INSTANCE.iniciar(
                "Crear pack individual");
        StickerProgress.INSTANCE.reportar(progressId, 5, "Creando copias del sticker");
        new Thread(() -> {
            try {
                final StickerPackBuilder.Pack single = StickerPackBuilder.buildSingle(
                        activity, pack, sticker);
                StickerProgress.INSTANCE.reportar(progressId, 90,
                        "Guardando el pack individual");
                StickerPackBuilder.save(activity, pack);
                boolean valido = single != null && single.stickers != null
                        && !single.stickers.isEmpty();
                StickerProgress.INSTANCE.completar(progressId,
                        "PACK INDIVIDUAL VALIDADO", valido);
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    confirmUpload(single, video);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                StickerProgress.INSTANCE.fallar(progressId, message);
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    message("NO SE PUDO CREAR EL PACK INDIVIDUAL", message);
                });
            }
        }, "single-pack").start();
    }

    private void showFullImage(StickerPackBuilder.Pack pack) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();

        TextView title = new TextView(activity);
        title.setText("PACK COMPLETO DE IMÁGENES");
        title.setTextSize(13);
        title.setTextColor(palette.accent);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);
        panel.addView(PackPreview.summary(activity, pack), lp(dp(6)));

        TextView desc = new TextView(activity);
        desc.setText("Incluye portada, nombre, autor y los " + pack.stickers.size()
                + " stickers. Para que otra persona lo reciba completo, comparte el "
                + "enlace de pack: su app lo descarga y lo añade a su WhatsApp.");
        desc.setTextSize(9);
        desc.setTextColor(palette.muted);
        desc.setPadding(0, dp(6), 0, dp(6));
        panel.addView(desc);

        Button link = option("CREAR ENLACE DE PACK (APP LINK)", palette.accent, () -> {
            dialog.dismiss();
            confirmUpload(pack, false);
        });
        panel.addView(link, lp(dp(6)));

        Button zip = option("ENVIAR TODO EN ZIP (WEBP + VÍDEO/AUDIO)", palette.amber, () -> {
            dialog.dismiss();
            shareUniversalZip(pack, false);
        });
        panel.addView(zip, lp(dp(6)));

        Button stk = option("ENVIAR .STK (ABRE SOLO CON LA APP)", palette.muted, () -> {
            dialog.dismiss();
            confirmStk(pack);
        });
        panel.addView(stk, lp(dp(6)));

        Button explorer = option("BUSCAR ZIP/.STK EN EL TELÉFONO", palette.muted, () -> {
            dialog.dismiss();
            openFileExplorer();
        });
        panel.addView(explorer, lp(dp(6)));

        Button add = option("AÑADIR PACK A WHATSAPP", palette.green, () -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).showAddPackModes(pack);
            } else {
                WhatsAppIntegrationManager.addPackToWhatsApp(activity, pack);
            }
        });
        panel.addView(add, lp(dp(6)));

        Button share = option("ENVIAR PACK (.WASTICKERS) A WHATSAPP",
                palette.muted, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareAllWebps(activity, pack);
        });
        panel.addView(share, lp(dp(6)));

        Button shareOther = option("COMPARTIR TODOS LOS .WEBP CON OTRA APP",
                palette.amber, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareWebpsAny(activity, pack,
                    new ArrayList<>(pack.stickers));
        });
        panel.addView(shareOther, lp(dp(6)));

        TextView note = new TextView(activity);
        note.setText("WhatsApp solo acepta 1 archivo por envío externo, así que se "
                + "envía el pack completo como un único .wastickers (portada, nombre, autor "
                + "y los " + pack.stickers.size() + " stickers). El destinatario lo abre con "
                + "esta app para añadirlo. Formato validado: 512×512 WebP estático ≤100 KB, "
                + "3–30 stickers y portada PNG 96×96 ≤50 KB.");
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);
        panel.addView(PackPreview.summary(activity, pack), lp(dp(6)));

        TextView desc = new TextView(activity);
        desc.setText("Se enviarán los " + pack.stickers.size() + " WebP animados del pack. "
                + "Los packs de movimiento son WebP sin audio; WhatsApp no permite audio "
                + "en el contrato de packs. Para audio usa el MP4 y el creador nativo.");
        desc.setTextSize(9);
        desc.setTextColor(palette.muted);
        desc.setPadding(0, dp(6), 0, dp(6));
        panel.addView(desc);

        Button link = option("CREAR ENLACE DE PACK (APP LINK)", palette.accent, () -> {
            dialog.dismiss();
            confirmUpload(pack, true);
        });
        panel.addView(link, lp(dp(6)));

        Button zip = option("ENVIAR TODO EN ZIP (WEBP + VÍDEO/AUDIO)", palette.amber, () -> {
            dialog.dismiss();
            shareUniversalZip(pack, false);
        });
        panel.addView(zip, lp(dp(6)));

        Button stk = option("ENVIAR .STK (ABRE SOLO CON LA APP)", palette.muted, () -> {
            dialog.dismiss();
            confirmStk(pack);
        });
        panel.addView(stk, lp(dp(6)));

        Button explorer = option("BUSCAR ZIP/.STK EN EL TELÉFONO", palette.muted, () -> {
            dialog.dismiss();
            openFileExplorer();
        });
        panel.addView(explorer, lp(dp(6)));

        Button add = option("AÑADIR PACK A WHATSAPP (API OFICIAL)", palette.green, () -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).showAddPackModes(pack);
            } else {
                WhatsAppIntegrationManager.addPackToWhatsApp(activity, pack);
            }
        });
        panel.addView(add, lp(dp(6)));

        Button addWithAudio = option(
                "AÑADIR CON AUDIO (BAILEYS)", palette.green, () -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).iniciarEnvioSoundSticker(pack, null, null);
            }
        });
        panel.addView(addWithAudio, lp(dp(6)));

        Button share = option("ENVIAR PACK ANIMADO (.WASTICKERS) A WHATSAPP",
                palette.muted, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareAllWebps(activity, pack);
        });
        panel.addView(share, lp(dp(6)));

        Button shareOther = option("COMPARTIR TODOS LOS WEBP CON OTRA APP",
                palette.amber, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareWebpsAny(activity, pack,
                    new ArrayList<>(pack.stickers));
        });
        panel.addView(shareOther, lp(dp(6)));

        TextView note = new TextView(activity);
        note.setText("Formato validado: 512×512 WebP animado ≤500 KB y ≤10 s por sticker, "
                + "3–30 stickers, portada PNG 96×96 ≤50 KB. El enlace importa el pack en "
                + "el teléfono del destinatario y le ofrece añadirlo a WhatsApp con "
                + "ENABLE_STICKER_PACK. No se envía ningún MP4 como pack nativo. "
                + "El envío directo a WhatsApp es un único .wastickers porque la app externa "
                + "no puede mandar varios archivos en el mismo envío.");
        note.setTextSize(8);
        note.setTextColor(palette.muted);
        note.setPadding(0, dp(8), 0, 0);
        panel.addView(note);

        Button cancel = option("CANCELAR", palette.muted, dialog::dismiss);
        panel.addView(cancel, lp(dp(10)));
        show(dialog, panel);
    }

    private void confirmStk(StickerPackBuilder.Pack pack) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();
        TextView title = new TextView(activity);
        title.setText("ABRIR .STK AUTOMÁTICAMENTE");
        title.setTextSize(13);
        title.setTextColor(palette.accent);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);
        TextView body = new TextView(activity);
        body.setText("El archivo .stk es el mismo ZIP universal, pero con un formato que solo "
                + "abre esta app.\n\nLa primera vez Android puede mostrar «Abrir con». "
                + "Elige «Laboratorio de stickers» y pulsa «Siempre»: los próximos .stk y "
                + "los ZIP se abrirán directamente con vista previa de los stickers.\n\n"
                + "El destinatario también debe tener instalada esta app.");
        body.setTextSize(9);
        body.setTextColor(palette.text);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button go = option("CREAR Y COMPARTIR .STK", palette.accent, () -> {
            dialog.dismiss();
            shareUniversalZip(pack, true);
        });
        panel.addView(go, lp(dp(6)));
        Button cancel = option("CANCELAR", palette.muted, dialog::dismiss);
        panel.addView(cancel, lp(dp(10)));
        show(dialog, panel);
    }

    private void shareUniversalZip(StickerPackBuilder.Pack pack, boolean stk) {
        final File media;
        if (activity instanceof MainActivity) {
            media = ((MainActivity) activity).exportedStickerFile();
        } else {
            media = null;
        }
        Dialog progress = new Dialog(activity);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();
        TextView title = new TextView(activity);
        title.setText("CREANDO ARCHIVO DE STICKERS");
        title.setTextSize(12);
        title.setTextColor(palette.amber);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);
        TextView hint = new TextView(activity);
        hint.setText(media == null
                ? "Empaquetando el pack WebP…"
                : "Empaquetando el pack WebP y el vídeo con audio (Ogg/Opus)…");
        hint.append(stk ? "\nFormato STK real con stk.json." : "\nFormato ZIP estándar.");
        hint.setTextSize(9);
        hint.setTextColor(palette.muted);
        hint.setPadding(0, dp(8), 0, dp(4));
        panel.addView(hint);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        show(progress, panel);

        final String progressId = StickerProgress.INSTANCE.iniciar(
                stk ? "Crear archivo STK" : "Crear archivo ZIP");
        StickerProgress.INSTANCE.reportar(progressId, 5, "Preparando el paquete");
        new Thread(() -> {
            File ogg = null;
            try {
                SoundStickerWriter.SoundSticker sound = null;
                String falloAudio = null;
                // Si el pack ya tiene sus pares por sticker, UniversalZip
                // los incluye todos; crear aquí un único par de 10 s dejaba
                // el resto de stickers mudos en el ZIP/STK.
                boolean tienePares = new File(
                        StickerPackBuilder.dir(activity, pack.id),
                        "sound_sticker_1.webp").isFile();
                if (media != null && !tienePares) {
                    StickerProgress.INSTANCE.reportar(progressId, 20,
                            "Codificando audio Ogg/Opus");
                    ogg = new File(activity.getCacheDir(),
                            "sound_" + System.currentTimeMillis() + ".ogg");
                    // Sin 10 s fijos: el audio de reserva dura exactamente
                    // lo que dura su WebP (antes podía no coincidir).
                    File webpReserva = pack.stickers.isEmpty() ? null
                            : new File(StickerPackBuilder.dir(activity, pack.id),
                                    pack.stickers.get(0).fileName);
                    long duracionReservaMs = webpReserva == null ? 0L
                            : SoundStickerWriter.duracionMs(webpReserva);
                    boolean opus = duracionReservaMs > 0 && OpusEncoder.encode(
                            media, ogg, duracionReservaMs * 1000L);
                    OggOpusValidator.Result oggValido = OggOpusValidator.validar(ogg);
                    if (!opus) {
                        falloAudio = "no se pudo codificar el audio del vídeo";
                    } else if (!oggValido.valido) {
                        falloAudio = "Ogg/Opus rechazado: " + oggValido.motivo;
                    } else if (oggValido.durationMs != duracionReservaMs) {
                        falloAudio = "duración del audio (" + oggValido.durationMs
                                + " ms) distinta de la del sticker ("
                                + duracionReservaMs + " ms)";
                    } else if (webpReserva != null) {
                        sound = SoundStickerWriter.create(activity, webpReserva, ogg,
                                pack.id, pack.name, pack.publisher);
                        String motivoPar = SoundStickerWriter.validarPar(
                                sound.webp, sound.ogg);
                        if (motivoPar != null) falloAudio = motivoPar;
                    }
                    if (falloAudio != null) {
                        StickerProgress.INSTANCE.reportar(progressId, 30, falloAudio);
                        // Nunca se empaqueta un ZIP silencioso como si el audio
                        // hubiera quedado integrado.
                        throw new IllegalStateException(falloAudio);
                    }
                }
                StickerProgress.INSTANCE.reportar(progressId, 60,
                        "Empaquetando stickers y audio");
                File zip = stk
                        ? UniversalZip.writeStkPackage(activity, pack, media,
                        media == null ? null : media.getName(), sound)
                        : UniversalZip.write(activity, pack, media,
                        media == null ? null : media.getName(), sound);
                final File finalFile = zip;
                final boolean withSound = sound != null || tienePares;
                boolean valido = zip != null && zip.isFile() && zip.length() > 0;
                StickerProgress.INSTANCE.completar(progressId,
                        "ARCHIVO VALIDADO", valido);
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    showFileResult(finalFile, stk, withSound);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                StickerProgress.INSTANCE.fallar(progressId, message);
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    message("NO SE PUDO CREAR EL ZIP", message);
                });
            } finally {
                if (ogg != null) ogg.delete();
            }
        }, "universal-zip").start();
    }

    private void showFileResult(final File file, final boolean stk,
                                final boolean withSound) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();

        TextView title = new TextView(activity);
        title.setText("ARCHIVO LISTO PARA COMPARTIR");
        title.setTextSize(13);
        title.setTextColor(palette.green);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);

        TextView meta = new TextView(activity);
        meta.setText(file.getName() + "\n" + (file.length() / 1024) + " KB · "
                + StickerPackShare.mimeFor(file)
                + (withSound ? "\nIncluye WebP animado + Ogg/Opus + MP4" : ""));
        meta.setTextSize(9);
        meta.setTextColor(palette.muted);
        meta.setPadding(0, dp(6), 0, dp(8));
        panel.addView(meta);

        Button shareAny = option("COMPARTIR CON OTRA APP", palette.accent, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareFileAny(activity, file,
                    stk ? MediaMime.STK : MediaMime.ZIP);
        });
        panel.addView(shareAny, lp(dp(6)));

        Button save = option("GUARDAR EN LA CARPETA QUE ELIJA (SAF)",
                palette.green, () -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).saveFileWithPicker(file,
                        stk ? MediaMime.STK : MediaMime.ZIP);
            } else {
                Toast.makeText(activity, "Selector de carpetas no disponible",
                        Toast.LENGTH_LONG).show();
            }
        });
        panel.addView(save, lp(dp(6)));

        Button open = option("ABRIR CON OTRA APP", palette.amber, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.openFile(activity, file,
                    StickerPackShare.mimeFor(file));
        });
        panel.addView(open, lp(dp(6)));

        Button whatsapp = option("ENVIAR A WHATSAPP", palette.muted, () -> {
            dialog.dismiss();
            if (stk) WhatsAppIntegrationManager.shareStk(activity, file);
            else WhatsAppIntegrationManager.shareZip(activity, file);
        });
        panel.addView(whatsapp, lp(dp(6)));

        Button close = option("CERRAR", palette.muted, dialog::dismiss);
        panel.addView(close, lp(dp(10)));
        show(dialog, panel);
    }

    private void confirmUpload(StickerPackBuilder.Pack pack, boolean video) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();

        TextView title = new TextView(activity);
        title.setText("CREAR ENLACE DE PACK");
        title.setTextSize(13);
        title.setTextColor(palette.accent);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);

        TextView body = new TextView(activity);
        body.setText("Para que otra persona reciba el pack completo, el archivo "
                + ".wastickers se subirá a un alojamiento público: Litterbox (se borra a "
                + "las 72 h) o, si falla, Catbox. Cualquiera que tenga el enlace podrá "
                + "descargar el pack.\n\n"
                + "El destinatario abre el enlace, la app importa el pack y le ofrece "
                + "añadirlo a su WhatsApp. No se comparte ningún dato de tu cuenta.");
        body.setTextSize(9);
        body.setTextColor(palette.text);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);

        Button upload = option("SUBIR Y CREAR ENLACE", palette.accent, () -> {
            dialog.dismiss();
            uploadAndShareLink(pack, video);
        });
        panel.addView(upload, lp(dp(6)));

        Button cancel = option("CANCELAR", palette.muted, dialog::dismiss);
        panel.addView(cancel, lp(dp(10)));
        show(dialog, panel);
    }

    private void uploadAndShareLink(StickerPackBuilder.Pack pack, boolean video) {
        Dialog progress = new Dialog(activity);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();
        TextView title = new TextView(activity);
        title.setText("SUBIENDO PACK…");
        title.setTextSize(12);
        title.setTextColor(palette.accent);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);
        TextView hint = new TextView(activity);
        hint.setText("Preparando el enlace público del pack…");
        hint.setTextSize(9);
        hint.setTextColor(palette.muted);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(10), 0, dp(4));
        panel.addView(hint);
        progress.setCanceledOnTouchOutside(false);
        progress.setCancelable(false);
        show(progress, panel);

        final String progressId = StickerProgress.INSTANCE.iniciar("Subir pack y crear enlace");
        StickerProgress.INSTANCE.reportar(progressId, 5, "Preparando el pack");
        new Thread(() -> {
            try {
                File file = StickerPackShare.write(activity, pack);
                StickerProgress.INSTANCE.reportar(progressId, 35, "Subiendo el pack");
                String publicUrl = PackUploader.upload(file);
                StickerProgress.INSTANCE.reportar(progressId, 90, "Creando el enlace");
                String link = PackUploader.appLink(publicUrl);
                boolean valido = link != null && link.startsWith("http");
                StickerProgress.INSTANCE.completar(progressId,
                        "ENLACE VALIDADO", valido);
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    showLinkResult(pack, link, video);
                });
            } catch (Exception e) {
                String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                StickerProgress.INSTANCE.fallar(progressId, message);
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    message("NO SE PUDO CREAR EL ENLACE",
                            message + "\n\nPuedes enviar el archivo .wastickers directamente "
                                    + "o añadir el pack a tu WhatsApp.");
                });
            }
        }, "pack-upload").start();
    }

    private void showLinkResult(StickerPackBuilder.Pack pack, String link, boolean video) {
        ClipboardManager clipboard = (ClipboardManager)
                activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Pack de stickers", link));
        }
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel();

        TextView title = new TextView(activity);
        title.setText("ENLACE DE PACK LISTO");
        title.setTextSize(13);
        title.setTextColor(palette.green);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        panel.addView(title);

        panel.addView(PackPreview.summary(activity, pack), lp(dp(6)));

        TextView body = new TextView(activity);
        body.setText("Copia guardada en el portapapeles. Compártela con el chat o grupo. "
                + "Al abrirla, la app del destinatario importa «" + pack.name + "» y le "
                + "ofrece añadirlo a WhatsApp.");
        body.setTextSize(9);
        body.setTextColor(palette.text);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);

        TextView linkView = new TextView(activity);
        linkView.setText(link);
        linkView.setTextSize(9);
        linkView.setTextColor(palette.accent);
        linkView.setPadding(dp(10), dp(10), dp(10), dp(10));
        linkView.setBackground(optionShape(palette.bg, palette.stroke, 1));
        linkView.setTextIsSelectable(true);
        panel.addView(linkView);

        Button send = option("ENVIAR ENLACE POR WHATSAPP", palette.accent, () -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareText(activity,
                    "Pack de stickers «" + pack.name + "»\n\n"
                            + "Abre este enlace para añadirlo a tu WhatsApp:\n" + link,
                    "Enviar enlace de pack");
        });
        panel.addView(send, lp(dp(8)));

        Button copy = option("COPIAR ENLACE OTRA VEZ", palette.green, () -> {
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("Pack de stickers", link));
            }
            Toast.makeText(activity, "Enlace copiado", Toast.LENGTH_SHORT).show();
        });
        panel.addView(copy, lp(dp(6)));

        Button cancel = option("CERRAR", palette.muted, dialog::dismiss);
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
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
                new int[]{StyleConfigStore.conOpacidadTarjeta(activity, palette.card),
                        StyleConfigStore.conOpacidadTarjeta(activity, palette.bg)});
        background.setCornerRadius(dp(StyleConfigStore.INSTANCE.dialogRadius(
                activity, ThemeManager.getUiStyle(activity)
                        == ThemeManager.STYLE_MIUIX ? 30 : 22)
                * ThemeManager.cornerScale(activity)));
        // El contorno del panel obedece a la intensidad global 0–100.
        float grosor = OutlineIntensity.ancho(1f);
        if (grosor > 0f) {
            background.setStroke(dp(grosor),
                    OutlineIntensity.color(palette.accent, Color.alpha(palette.accent)));
        }
        panel.setBackground(background);
        return panel;
    }

    private void show(Dialog dialog, LinearLayout panel) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            try {
                dialog.dismiss();
            } catch (RuntimeException ignored) {
            }
            return;
        }
        try {
            UiText.INSTANCE.aplicar(panel);
            AppearanceStore.INSTANCE.escalar(panel);
            dialog.setContentView(panel);
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
        } catch (WindowManager.BadTokenException | IllegalStateException e) {
            try {
                dialog.dismiss();
            } catch (RuntimeException ignored) {
            }
            return;
        }
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            StyleConfigStore.aplicarDesenfoqueVentana(window, activity);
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
        button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, UiText.FUNCTION_SP);
        button.setTypeface(AppearanceStore.INSTANCE.fuenteActual(activity));
        button.setMinHeight(dp(StyleConfigStore.controlHeightDp(activity, 46)));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setStateListAnimator(null);

        ThemeManager.OptionStyle style = ThemeManager.optionStyle(activity, "send");
        int c1 = style.custom ? style.color1 : color;
        int c2 = style.custom ? style.color2 : (color & 0x00FFFFFF) | 0x33000000;
        int stroke = style.custom ? style.stroke : color;
        boolean miuix = ThemeManager.getUiStyle(activity) == ThemeManager.STYLE_MIUIX;
        float radius = StyleConfigStore.INSTANCE.controlRadius(
                activity, miuix ? 24 : 14);
        GradientDrawable normal;
        int textColor;
        if (style.mode == ThemeManager.OPTION_SOLID) {
            normal = optionShape(c1, stroke, 1.5f);
            textColor = contrastText(c1);
        } else if (style.mode == ThemeManager.OPTION_GRADIENT) {
            normal = optionShape(c1, stroke, 1.5f);
            normal.setColors(new int[]{c1, c2});
            normal.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            textColor = contrastText(c1);
        } else if (style.mode == ThemeManager.OPTION_TRANSPARENT) {
            // Fondo transparente pero contorno visible y redondeado: cada
            // opción se distingue como elemento propio en todos los temas.
            normal = optionShape(Color.TRANSPARENT, visibleStroke(c1), 1.5f);
            textColor = c1;
        } else {
            normal = optionShape(miuix ? withAlpha(c1, 0x18) : Color.TRANSPARENT,
                    visibleStroke(c1), miuix ? 1f : 1.5f);
            textColor = c1;
        }
        if (normal.getCornerRadius() <= 0) {
            normal.setCornerRadius(dp(radius * ThemeManager.cornerScale(activity)));
        }

        // Estados: normal, pulsado (ripple), seleccionado (más contraste) y
        // deshabilitado (contorno atenuado). El contorno nunca desaparece.
        GradientDrawable selected = optionShape(withAlpha(c1, 0x2E),
                visibleStroke(c1), 2f);
        GradientDrawable disabled = optionShape(withAlpha(c1, 0x08),
                withAlpha(visibleStroke(c1), 0x66), 1.5f);
        android.graphics.drawable.StateListDrawable states =
                new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled}, disabled);
        states.addState(new int[]{android.R.attr.state_selected}, selected);
        states.addState(new int[]{android.R.attr.state_pressed}, normal);
        states.addState(new int[]{}, normal);

        button.setTextColor(textColor);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(withAlpha(textColor, 0x33)), states, null));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    /** Un contorno siempre visible, incluso si el color de la opción es oscuro. */
    private static int visibleStroke(int color) {
        int alpha = Color.alpha(color);
        return (Math.max(alpha, 0xAA) << 24) | (color & 0x00FFFFFF);
    }

    private static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    private static int contrastText(int background) {
        double r = Color.red(background) / 255.0;
        double g = Color.green(background) / 255.0;
        double b = Color.blue(background) / 255.0;
        r = r <= 0.03928 ? r / 12.92 : Math.pow((r + 0.055) / 1.055, 2.4);
        g = g <= 0.03928 ? g / 12.92 : Math.pow((g + 0.055) / 1.055, 2.4);
        b = b <= 0.03928 ? b / 12.92 : Math.pow((b + 0.055) / 1.055, 2.4);
        double luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        return luminance > 0.5 ? 0xFF07131B : 0xFFFFFFFF;
    }

    private GradientDrawable optionShape(int fill, int stroke, float strokeDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(StyleConfigStore.INSTANCE.controlRadius(
                activity, ThemeManager.getUiStyle(activity)
                        == ThemeManager.STYLE_MIUIX ? 24 : 14)
                * ThemeManager.cornerScale(activity)));
        if (strokeDp > 0) {
            // Intensidad global 0–100 compartida con toda la app.
            float ancho = OutlineIntensity.ancho(strokeDp);
            if (ancho > 0f) {
                shape.setStroke(dp(ancho),
                        OutlineIntensity.color(stroke, Color.alpha(stroke)));
            }
        }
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
