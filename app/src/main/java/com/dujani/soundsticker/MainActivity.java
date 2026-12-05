package com.dujani.soundsticker;

import android.content.Context;
import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.HorizontalScrollView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import com.dujani.soundsticker.dashboard.DashboardActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }

    private static final String TAG = "SoundStickerStudio";

    private static final int PICK_VIDEO = 1001;
    private static final int REQUEST_LEGACY_WRITE = 1002;
    private static final int REQUEST_NOTIFICACIONES = 1003;
    private static final int REQUEST_ADD_PACK = 2001;
    private static final int REQUEST_THEME_PRESET = 2002;
    private static final int PICK_STICKER_FILE = 1003;
    private static final int REQUEST_SAVE_DOCUMENT = 3001;

    private static final String PREFS = "sound_sticker";
    private static final String PREF_VIDEO = "selected_video";
    private static final String PREF_EXPORTED = "exported_path";
    private static final String PREF_PUBLISHED = "published_uri";
    private static final String PREF_MOTION_SEGMENT = "motion_segment_seconds";
    private static final String PREF_MOTION_DURATIONS = "motion_durations";

    private int BG;
    private int CARD;
    private int STROKE;
    private int TEXT;
    private int MUTED;
    private int ACCENT;
    private int GREEN;
    private int AMBER;
    private int RED;
    private int[] SECTION = new int[4];
    private boolean glassStyle;
    private int cardOpacity;
    private int glassBlur;
    private ScrollView mainScroll;

    private Uri selectedVideo;
    private File exportedFile;
    private Uri publishedUri;
    private final List<File> lastExportedMp4s = new ArrayList<>();
    private File pendingSaveFile;

    private TextView sourceInfo;
    private TextView status;
    private TextView stage;
    private TextView specs;
    private LinearLayout progressBox;
    private ProgressBar progress;
    private Switch loopSwitch;
    private final LinearLayout[] motionOptionCards =
            new LinearLayout[MOTION_SEGMENTS.length];
    private final TextView[] motionOptionTitles =
            new TextView[MOTION_SEGMENTS.length];
    private int motionSegmentSeconds = 5;
    private final LinkedHashSet<Integer> motionSelectedDurations = new LinkedHashSet<>();
    private StickerPlan currentPlan;
    private TextView planPreview;
    private long sourceDurationMs;
    private long fragmentStartMs;
    private long fragmentEndMs;
    private LinearLayout fragmentBox;
    private FrameLayout fragmentTimeline;
    private LinearLayout fragmentStrip;
    private View fragmentStartMarker;
    private View fragmentEndMarker;
    private android.widget.SeekBar fragmentStartBar;
    private android.widget.SeekBar fragmentEndBar;
    private TextView fragmentInfo;
    private VideoView fragmentVideoView;
    private Uri fragmentVideoUri;
    private NativeVideoPlayer entregVideoView;
    private FrameLayout entregVideoFrame;
    private CropGuideView entregCropGuide;
    private ImageView entregFramePreview;
    private TextView entregFrameLabel;
    private final Map<Long, CropSettings> frameCrops = new HashMap<>();
    private CropSettings videoCrop = CropSettings.center();
    private ImageView entregPoster;
    private int entregVideoWidth;
    private int entregVideoHeight;
    private Uri entregVideoUri;
    private String entregPosterKey;
    private Runnable entregLoop;
    private HorizontalScrollView framesScroll;
    private Runnable fragmentLoop;
    private static final int MOTION_TOTAL_SECONDS = 30;
    private static final int[] MOTION_SEGMENTS = {5, 10, 20, 30};
    private ImageView preview;
    private TextView previewCaption;

    private Button exportButton;
    private Button playButton;
    private Button addPackButton;
    private Button createImageShareButton;
    private Button createMotionShareButton;
    private Button createMotionAudioShareButton;
    private Button sendChatButton;
    private Button animatedButton;
    private LinearLayout framesRow;
    private TextView framesHint;
    private TextView modeFrameChip;
    private TextView modeVideoChip;
    private LinearLayout framesActionBar;
    private Button framesActionButton;
    private Button addStickerButton;
    private boolean stickerModeVideo;
    private final java.util.LinkedHashSet<Integer> selectedFrames = new java.util.LinkedHashSet<>();
    private boolean multiSelectMode;
    private boolean deleteFrameMode;

    private SharedPreferences prefs;
    private volatile boolean exporting;
    private MediaPlayer player;
    private boolean testMode;
    private boolean autoPack;
    private boolean autoAnimated;
    private String previewPath;
    private int probeToken;
    private final java.util.List<FrameExtractor.Frame> frames = new java.util.ArrayList<>();
    private int selectedFrameIndex = -1;
    private long selectedFrameMs;
    private Bitmap selectedFrame512;
    boolean pendingPackAnimated;
    private String pendingPackId;
    private String pendingPackPackage;
    private boolean pendingMotionAudio;
    private boolean pendingSendChat;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        applyPalette(ThemeManager.load(this));
        configureWindow();
        restoreState();
        buildUi();
        updateUi();
        if (selectedVideo != null) {
            probeSource(selectedVideo);
            extractFrames(selectedVideo);
            setStatus(exportedFile != null
                    ? "SESIÓN RESTAURADA\nSticker listo en la galería.\nPuedes probarlo o abrir WhatsApp."
                    : "SESIÓN RESTAURADA\nVídeo cargado y funciones activas.");
        }
        maybeRequestLegacyStoragePermission();
        // Los guiones de envío viven en terminal/tmp. Se limpian solo los que
        // ya tienen horas; nunca el de una ejecución en curso.
        new Thread(() -> TerminalScriptManager.limpiarAntiguos(this),
                "limpiar-guiones").start();
        handleTestIntent(getIntent());
        handleUiIntent(getIntent());
        handleDeepLink(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleTestIntent(intent);
        handleUiIntent(intent);
        handleDeepLink(intent);
    }

    /** App Links / enlaces de pack y archivos .wastickers abiertos desde WhatsApp. */
    private void handleDeepLink(Intent intent) {
        if (intent == null) return;
        trace("deep link action=" + intent.getAction() + " data=" + intent.getData()
                + " type=" + intent.getType());
        Log.i(TAG, "deep link action=" + intent.getAction() + " data=" + intent.getData()
                + " type=" + intent.getType());
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            android.os.Parcelable extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri && intent.getType() != null
                    && intent.getType().startsWith("video/")) {
                useVideoAsSource((Uri) extra);
            }
            return;
        }
        if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            ClipData clip = intent.getClipData();
            if (clip != null && clip.getItemCount() > 0
                    && intent.getType() != null
                    && intent.getType().startsWith("video/")) {
                useVideoAsSource(clip.getItemAt(0).getUri());
            }
            return;
        }
        if (!Intent.ACTION_VIEW.equals(intent.getAction())) return;
        Uri data = intent.getData();
        if (data == null) return;
        String scheme = data.getScheme() == null ? "" : data.getScheme();
        String host = data.getHost() == null ? "" : data.getHost();
        String path = data.getPath() == null ? "" : data.getPath();
        boolean appLink = "https".equalsIgnoreCase(scheme)
                && "dujani.github.io".equalsIgnoreCase(host)
                && path.startsWith("/sticker-pack");
        boolean custom = "stickerapp".equalsIgnoreCase(scheme);
        String type = intent.getType() == null ? "" : intent.getType();
        boolean contentOrFile = "content".equalsIgnoreCase(scheme)
                || "file".equalsIgnoreCase(scheme);
        boolean wastickers = contentOrFile
                && (path.endsWith(".wastickers") || "application/wastickers".equalsIgnoreCase(type));
        boolean zip = contentOrFile
                && (path.toLowerCase(java.util.Locale.US).endsWith(".zip")
                || type.contains("zip"));
        boolean webp = contentOrFile
                && (path.toLowerCase(java.util.Locale.US).endsWith(".webp")
                || "image/webp".equalsIgnoreCase(type));
        boolean image = contentOrFile
                && (path.toLowerCase(java.util.Locale.US).endsWith(".png")
                || path.toLowerCase(java.util.Locale.US).endsWith(".jpg")
                || path.toLowerCase(java.util.Locale.US).endsWith(".jpeg")
                || type.startsWith("image/"));
        boolean video = contentOrFile
                && (path.toLowerCase(java.util.Locale.US).endsWith(".mp4")
                || type.startsWith("video/"));
        boolean stk = contentOrFile
                && (path.toLowerCase(java.util.Locale.US).endsWith(".stk")
                || "application/x-sticker-whatsapp".equalsIgnoreCase(type));
        boolean unknown = contentOrFile
                && (type.isEmpty() || "application/octet-stream".equalsIgnoreCase(type));
        if (!appLink && !custom && !wastickers && !zip && !webp && !image && !video
                && !stk && !unknown) {
            trace("deep link ignorado: scheme=" + scheme + " host=" + host + " path=" + path);
            return;
        }

        if (appLink || custom) {
            String url = data.getQueryParameter("url");
            if (url == null || url.isEmpty()) {
                Toast.makeText(this, "El enlace no contiene un pack", Toast.LENGTH_LONG).show();
                return;
            }
            importPackFromLink(url);
        } else if (zip) {
            importUniversalZip(data);
        } else if (webp) {
            importWebpFile(data);
        } else if (video) {
            useVideoAsSource(data);
        } else if (image) {
            importImageFile(data);
        } else if (stk || unknown) {
            importUnknownFile(data);
        } else {
            importUnknownFile(data);
        }
    }

    private void importUnknownFile(final Uri uri) {
        final Dialog progress = importProgress("Detectando el archivo…");
        new Thread(() -> {
            try {
                final MediaImporter.Result result = MediaImporter.importUnknown(
                        this, uri, "archivo compartido");
                runOnUiThread(() -> {
                    progress.dismiss();
                    if (result.zip != null) showUniversalContent(result.zip);
                    else if (result.pack != null) showImportedPack(result.pack);
                    else if (result.media != null) showMediaDialog(result.media);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    showImportError(message);
                });
            }
        }, "unknown-import").start();
    }

    private void importUniversalZip(final Uri uri) {
        final Dialog progress = importProgress("Abriendo ZIP de stickers…");
        new Thread(() -> {
            try {
                final UniversalZip.Content content = MediaImporter.importZip(this, uri);
                runOnUiThread(() -> {
                    progress.dismiss();
                    showUniversalContent(content);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    showImportError(message);
                });
            }
        }, "zip-import").start();
    }

    private void importWebpFile(final Uri uri) {
        final Dialog progress = importProgress("Importando sticker WebP…");
        new Thread(() -> {
            try {
                final StickerPackBuilder.Pack pack = MediaImporter.importWebp(this, uri,
                        "archivo compartido");
                runOnUiThread(() -> {
                    progress.dismiss();
                    showImportedPack(pack);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    showImportError(message);
                });
            }
        }, "webp-import").start();
    }

    private void importImageFile(final Uri uri) {
        final Dialog progress = importProgress("Convirtiendo imagen en sticker…");
        new Thread(() -> {
            try {
                final StickerPackBuilder.Pack pack = MediaImporter.importImage(this, uri,
                        "imagen compartida");
                runOnUiThread(() -> {
                    progress.dismiss();
                    showImportedPack(pack);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    showImportError(message);
                });
            }
        }, "image-import").start();
    }

    private void importVideoFile(final Uri uri) {
        final Dialog progress = importProgress("Importando vídeo con audio…");
        new Thread(() -> {
            try {
                final MediaItem item = MediaImporter.importVideo(this, uri, "video compartido");
                runOnUiThread(() -> {
                    progress.dismiss();
                    showMediaDialog(item);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    showImportError(message);
                });
            }
        }, "video-import").start();
    }

    private void importPackFromLink(final String url) {
        trace("importando pack desde enlace: " + url);
        Log.i(TAG, "importando pack desde enlace: " + url);
        final Dialog progress = importProgress("Descargando pack…");
        new Thread(() -> {
            try {
                final MediaImporter.Result result = MediaImporter.importFromUrl(this, url);
                trace("enlace importado: zip=" + (result.zip != null)
                        + " pack=" + (result.pack == null ? "none" : result.pack.id)
                        + " media=" + (result.media == null ? "none" : result.media.file));
                runOnUiThread(() -> {
                    progress.dismiss();
                    if (result.zip != null) showUniversalContent(result.zip);
                    else if (result.pack != null) showImportedPack(result.pack);
                    else if (result.media != null) showMediaDialog(result.media);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                Log.e(TAG, "error importando pack", e);
                runOnUiThread(() -> {
                    progress.dismiss();
                    showImportError(message);
                });
            }
        }, "pack-import-url").start();
    }

    private Dialog importProgress(String text) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("PACK RECIBIDO");
        title.setTextSize(14);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText(text);
        body.setTextSize(10);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(10), 0, dp(4));
        panel.addView(body);
        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        barLp.topMargin = dp(8);
        barLp.gravity = Gravity.CENTER_HORIZONTAL;
        panel.addView(bar, barLp);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        showDialogWindow(dialog, panel);
        return dialog;
    }

    private void showImportedPack(final StickerPackBuilder.Pack pack) {
        pendingPackAnimated = pack.animated;
        setStatus("PACK RECIBIDO\n" + pack.name + " · " + pack.stickers.size()
                + (pack.animated ? " WebP animados" : " stickers de imagen")
                + ".\nAñádelo a tu WhatsApp o envíalo a un chat.");
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("PACK RECIBIDO");
        title.setTextSize(14);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        panel.addView(PackPreview.summary(this, pack), lpMatchWrapTop(dp(6)));
        PackValidator.Result validation = PackValidator.validate(this, pack);
        TextView body = new TextView(this);
        body.setText(validation.message + "\n\n"
                + (pack.animated
                ? "Pack animado sin audio. WhatsApp lo mostrará como stickers en movimiento."
                : "Pack de imágenes WebP 512×512 con transparencia."));
        body.setTextSize(9);
        body.setTextColor(validation.ok ? MUTED : RED);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button add = action("AÑADIR PACK A WHATSAPP", true,
                validation.ok ? GREEN : STROKE, contrastText(GREEN));
        add.setEnabled(validation.ok);
        add.setAlpha(validation.ok ? 1f : 0.4f);
        add.setOnClickListener(v -> {
            if (!validation.ok) return;
            dialog.dismiss();
            pendingPackAnimated = pack.animated;
            launchAddPack(pack, whatsAppPackage());
        });
        panel.addView(add, lpMatchWrapTop(dp(6)));
        Button send = action("VER OPCIONES DE ENVÍO", true, ACCENT, contrastText(ACCENT));
        send.setOnClickListener(v -> {
            dialog.dismiss();
            new PackSendController(this).show(pack);
        });
        panel.addView(send, lpMatchWrapTop(dp(6)));
        Button close = action("CERRAR", false, STROKE, TEXT);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(10)));
        showDialogWindow(dialog, panel);
    }

    private void showImportError(String message) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("NO SE PUDO IMPORTAR EL PACK");
        title.setTextSize(14);
        title.setTextColor(RED);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText(message + "\n\nComprueba que el enlace sea público y que el archivo "
                + ".wastickers tenga portada y stickers WebP 512×512.");
        body.setTextSize(10);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button close = action("CERRAR", true, ACCENT, contrastText(ACCENT));
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(8)));
        showDialogWindow(dialog, panel);
    }

    private void showUniversalContent(final UniversalZip.Content content) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("ZIP DE STICKERS RECIBIDO");
        title.setTextSize(14);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        if (content.pack != null) {
            final StickerPackBuilder.Pack pack = content.pack;
            panel.addView(PackPreview.summary(this, pack), lpMatchWrapTop(dp(6)));
            final PackValidator.Result validation = PackValidator.validate(this, pack);
            TextView info = new TextView(this);
            info.setText(validation.message);
            info.setTextSize(9);
            info.setTextColor(validation.ok ? MUTED : RED);
            info.setPadding(0, dp(6), 0, dp(6));
            panel.addView(info);

            final LinkedHashSet<StickerPackBuilder.StickerFile> selected =
                    new LinkedHashSet<>();
            final Button[] addSelected = new Button[1];
            LinearLayout selectList = new LinearLayout(this);
            selectList.setOrientation(LinearLayout.VERTICAL);
            File packDir = StickerPackBuilder.dir(this, pack.id);
            for (final StickerPackBuilder.StickerFile sticker : pack.stickers) {
                File file = new File(packDir, sticker.fileName);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(7), dp(8), dp(7));
                row.setBackground(panelStroke(12));
                CheckBox check = new CheckBox(this);
                check.setClickable(false);
                check.setFocusable(false);
                check.setButtonTintList(ColorStateList.valueOf(ACCENT));
                row.addView(check, new LinearLayout.LayoutParams(dp(32), dp(32)));
                ImageView thumb = new ImageView(this);
                PackPreview.bind(thumb, file, false, 46);
                thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(thumb, new LinearLayout.LayoutParams(dp(46), dp(46)));
                TextView name = new TextView(this);
                name.setText(sticker.fileName);
                name.setTextSize(9);
                name.setTextColor(TEXT);
                LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                nameLp.leftMargin = dp(8);
                row.addView(name, nameLp);
                TextView see = new TextView(this);
                see.setText("VER");
                see.setTextSize(8);
                see.setTextColor(ACCENT);
                see.setPadding(dp(8), dp(6), dp(8), dp(6));
                see.setBackground(panelStroke(8));
                see.setOnClickListener(v -> new PackSendController(this).showSticker(pack, sticker));
                row.addView(see);
                row.setOnClickListener(v -> {
                    if (selected.contains(sticker)) {
                        selected.remove(sticker);
                        check.setChecked(false);
                    } else {
                        selected.add(sticker);
                        check.setChecked(true);
                    }
                    if (addSelected[0] != null) {
                        addSelected[0].setText("AÑADIR SELECCIONADOS (" + selected.size() + ")");
                    }
                });
                selectList.addView(row, lpMatchWrapTop(dp(4)));
            }
            ScrollView selectScroll = new ScrollView(this);
            selectScroll.addView(selectList);
            LinearLayout.LayoutParams selectLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(250));
            selectLp.topMargin = dp(6);
            panel.addView(selectScroll, selectLp);

            Button addSelectedButton = action("AÑADIR SELECCIONADOS (0)", true,
                    validation.ok ? ACCENT : STROKE, contrastText(ACCENT));
            addSelectedButton.setEnabled(validation.ok);
            addSelectedButton.setOnClickListener(v -> {
                if (selected.isEmpty()) {
                    Toast.makeText(this, "Selecciona al menos un sticker",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                final Dialog progress = importProgress("Preparando selección…");
                new Thread(() -> {
                    try {
                        final StickerPackBuilder.Pack subset =
                                StickerPackBuilder.buildSubset(this, pack,
                                        new ArrayList<>(selected));
                        runOnUiThread(() -> {
                            progress.dismiss();
                            pendingPackAnimated = subset.animated;
                            launchAddPack(subset, whatsAppPackage());
                        });
                    } catch (Exception e) {
                        final String message = e.getMessage() == null
                                ? e.getClass().getSimpleName() : e.getMessage();
                        runOnUiThread(() -> {
                            progress.dismiss();
                            showImportError(message);
                        });
                    }
                }, "subset-pack").start();
            });
            addSelected[0] = addSelectedButton;
            panel.addView(addSelectedButton, lpMatchWrapTop(dp(6)));

            Button add = action("AÑADIR PACK A WHATSAPP", true,
                    validation.ok ? GREEN : STROKE, contrastText(GREEN));
            add.setEnabled(validation.ok);
            add.setAlpha(validation.ok ? 1f : 0.4f);
            add.setOnClickListener(v -> {
                if (!validation.ok) return;
                dialog.dismiss();
                pendingPackAnimated = pack.animated;
                launchAddPack(pack, whatsAppPackage());
            });
            panel.addView(add, lpMatchWrapTop(dp(6)));
            Button options = action("ENVIAR A CHAT O GRUPO (PACK/ZIP/.STK)", true,
                    ACCENT, contrastText(ACCENT));
            options.setOnClickListener(v -> {
                dialog.dismiss();
                new PackSendController(this).showFullOptions(pack);
            });
            panel.addView(options, lpMatchWrapTop(dp(6)));
        }

        if (!content.media.isEmpty()) {
            TextView mediaLabel = new TextView(this);
            mediaLabel.setText(content.pack == null
                    ? "VÍDEO CON AUDIO" : "VÍDEOS CON AUDIO INCLUIDOS");
            mediaLabel.setTextSize(9);
            mediaLabel.setLetterSpacing(0.1f);
            mediaLabel.setTextColor(AMBER);
            mediaLabel.setPadding(0, dp(12), 0, dp(4));
            panel.addView(mediaLabel);
            for (final MediaItem item : content.media) {
                Button open = action(item.name + " · "
                                + String.format(Locale.US, "%.1f s", item.durationMs / 1000.0)
                                + (item.hasAudio ? " · audio" : ""),
                        false, STROKE, TEXT);
                open.setOnClickListener(v -> {
                    dialog.dismiss();
                    showMediaDialog(item);
                });
                panel.addView(open, lpMatchWrapTop(dp(5)));
            }
        }

        TextView note = new TextView(this);
        note.setText("El pack WebP se puede añadir a WhatsApp con ENABLE_STICKER_PACK. "
                + "WhatsApp no permite audio dentro de un pack nativo: el MP4 con audio "
                + "se abre aquí para guardarlo, enviarlo como vídeo o abrir el creador de "
                + "stickers de WhatsApp.\n\nSi Android muestra «Abrir con», elige "
                + "«Laboratorio de Stickers» y «Siempre»: los próximos ZIP y .stk se abrirán "
                + "directamente en la app.");
        note.setTextSize(8);
        note.setTextColor(MUTED);
        note.setPadding(0, dp(8), 0, 0);
        panel.addView(note);

        Button explorer = action("BUSCAR OTRO ZIP/.STK EN EL TELÉFONO", false,
                STROKE, TEXT);
        explorer.setOnClickListener(v -> {
            dialog.dismiss();
            openStickerFilePicker();
        });
        panel.addView(explorer, lpMatchWrapTop(dp(6)));

        Button close = action("CERRAR", false, STROKE, TEXT);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(10)));
        showDialogWindow(dialog, panel);
    }

    private void showMediaDialog(final MediaItem item) {
        final boolean sound = item.soundSticker;
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText(sound ? "SOUND STICKER · WEBP + OGG"
                : (item.hasAudio ? "STICKER CON VÍDEO Y AUDIO" : "VÍDEO IMPORTADO"));
        title.setTextSize(14);
        title.setTextColor(sound ? ACCENT : AMBER);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        ImageView preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(panelStroke(14));
        if (sound) {
            PackPreview.bind(preview, item.file, true, 230);
        } else {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(item.file.getAbsolutePath());
                Bitmap frame = retriever.getFrameAtTime(0);
                if (frame != null) preview.setImageBitmap(frame);
            } catch (Exception ignored) {
            } finally {
                try {
                    retriever.release();
                } catch (Exception ignored) {
                }
            }
        }
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(dp(230), dp(230));
        previewLp.gravity = Gravity.CENTER_HORIZONTAL;
        previewLp.topMargin = dp(8);
        panel.addView(preview, previewLp);

        TextView meta = new TextView(this);
        meta.setText(item.name + "\n"
                + (sound ? "WebP animado + Ogg/Opus 48 kHz mono" :
                String.format(Locale.US, "%.2f s", item.durationMs / 1000.0)
                        + " · " + (item.hasAudio ? "con audio" : "sin audio")
                        + " · " + (item.file.length() / 1024) + " KB") + "\n"
                + (sound
                ? "El WebP lleva EXIF 0x5741 con sound-sha256. WhatsApp enlaza el WebP "
                + "y el Ogg en su mensaje nativo (protobuf privado): una app externa no "
                + "puede enviar ese mensaje, pero el par es el formato correcto."
                : "WhatsApp no permite audio dentro de un pack nativo. Puedes guardarlo "
                + "en la galería y usar el creador de stickers, o enviarlo como vídeo."));
        meta.setTextSize(9);
        meta.setTextColor(MUTED);
        meta.setPadding(0, dp(8), 0, dp(8));
        panel.addView(meta);

        final MediaPlayer[] player = new MediaPlayer[1];
        Button play = action(sound ? "REPRODUCIR WEBP + AUDIO" : "REPRODUCIR CON AUDIO",
                false, AMBER, AMBER);
        play.setOnClickListener(v -> {
            if (player[0] != null) {
                try {
                    player[0].stop();
                } catch (Exception ignored) {
                }
                player[0].release();
                player[0] = null;
                play.setText(sound ? "REPRODUCIR WEBP + AUDIO" : "REPRODUCIR CON AUDIO");
                return;
            }
            try {
                MediaPlayer mp = new MediaPlayer();
                mp.setDataSource(sound ? item.audioFile.getAbsolutePath()
                        : item.file.getAbsolutePath());
                mp.setOnCompletionListener(m -> {
                    try {
                        m.release();
                    } catch (Exception ignored) {
                    }
                    player[0] = null;
                    play.setText(sound ? "REPRODUCIR WEBP + AUDIO" : "REPRODUCIR CON AUDIO");
                });
                mp.prepare();
                mp.start();
                player[0] = mp;
                play.setText("DETENER");
            } catch (Exception e) {
                Toast.makeText(this, "No se pudo reproducir: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
        panel.addView(play, lpMatchWrapTop(dp(6)));

        if (sound) {
            Button add = action("AÑADIR STICKER A WHATSAPP (SIN AUDIO)",
                    true, GREEN, contrastText(GREEN));
            add.setOnClickListener(v -> {
                try {
                    StickerPackBuilder.Pack pack = StickerPackBuilder.buildFromWebpFile(
                            this, item.file, item.name);
                    dialog.dismiss();
                    pendingPackAnimated = true;
                    launchAddPack(pack, whatsAppPackage());
                } catch (Exception e) {
                    Toast.makeText(this, "No se pudo preparar el sticker: "
                            + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
            panel.addView(add, lpMatchWrapTop(dp(6)));

            Button pair = action("ENVIAR STICKER WEBP A UN CHAT (SIN AUDIO)",
                    true, ACCENT, contrastText(ACCENT));
            pair.setOnClickListener(v -> WhatsAppIntegrationManager.shareSoundFiles(this, item));
            panel.addView(pair, lpMatchWrapTop(dp(6)));

            Button audioOnly = action("ENVIAR SOLO AUDIO (OGG) A UN CHAT",
                    false, STROKE, TEXT);
            audioOnly.setOnClickListener(v ->
                    WhatsAppIntegrationManager.shareAudioFile(this, item.audioFile));
            panel.addView(audioOnly, lpMatchWrapTop(dp(6)));

            Button saveWebp = action("GUARDAR WEBP COMO… (ELEGIR CARPETA)",
                    false, STROKE, TEXT);
            saveWebp.setOnClickListener(v -> saveFileWithPicker(item.file, "image/webp"));
            panel.addView(saveWebp, lpMatchWrapTop(dp(6)));

            Button saveOgg = action("GUARDAR OGG COMO… (ELEGIR CARPETA)",
                    false, STROKE, TEXT);
            saveOgg.setOnClickListener(v -> saveFileWithPicker(item.audioFile, "audio/ogg"));
            panel.addView(saveOgg, lpMatchWrapTop(dp(6)));

            Button shareAny = action("COMPARTIR WEBP CON OTRA APP",
                    false, AMBER, AMBER);
            shareAny.setOnClickListener(v -> WhatsAppIntegrationManager.shareFileAny(
                    this, item.file, "image/webp"));
            panel.addView(shareAny, lpMatchWrapTop(dp(6)));
        } else {
            Button save = action("GUARDAR EN GALERÍA", true, GREEN, contrastText(GREEN));
            save.setOnClickListener(v -> {
                try {
                    MediaImporter.saveToGallery(this, item);
                    Toast.makeText(this, "Vídeo guardado en Movies/SoundStickerStudio",
                            Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(this, "No se pudo guardar: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                }
            });
            panel.addView(save, lpMatchWrapTop(dp(6)));

            Button share = action("ENVIAR A CHAT O GRUPO", true, ACCENT, contrastText(ACCENT));
            share.setOnClickListener(v -> WhatsAppIntegrationManager.shareVideo(this, item));
            panel.addView(share, lpMatchWrapTop(dp(6)));

            Button shareAny = action("COMPARTIR VÍDEO CON OTRA APP",
                    false, AMBER, AMBER);
            shareAny.setOnClickListener(v -> WhatsAppIntegrationManager.shareFileAny(
                    this, item.file, "video/mp4"));
            panel.addView(shareAny, lpMatchWrapTop(dp(6)));

            Button saveAs = action("GUARDAR VÍDEO COMO… (ELEGIR CARPETA)",
                    false, STROKE, TEXT);
            saveAs.setOnClickListener(v -> saveFileWithPicker(item.file, "video/mp4"));
            panel.addView(saveAs, lpMatchWrapTop(dp(6)));
        }

        Button open = action("ABRIR WHATSAPP", false, STROKE, TEXT);
        open.setOnClickListener(v -> WhatsAppIntegrationManager.openWhatsApp(this));
        panel.addView(open, lpMatchWrapTop(dp(6)));

        Button close = action("CERRAR", false, STROKE, TEXT);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(10)));

        dialog.setOnDismissListener(d -> {
            if (player[0] != null) {
                try {
                    player[0].release();
                } catch (Exception ignored) {
                }
                player[0] = null;
            }
        });
        showDialogWindow(dialog, panel);
    }

    private TextView infoLine(String text) {
        TextView line = new TextView(this);
        line.setText(text);
        line.setTextSize(10);
        line.setLetterSpacing(0.08f);
        line.setTextColor(MUTED);
        line.setGravity(Gravity.START);
        line.setTypeface(Typeface.MONOSPACE);
        line.setAllCaps(true);
        line.setMaxLines(1);
        line.setPadding(0, dp(1), 0, dp(1));
        return line;
    }

    private void configureWindow() {
        Window window = getWindow();
        window.setStatusBarColor(BG);
        window.setNavigationBarColor(BG);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        window.setBackgroundDrawable(new ColorDrawable(BG));
        int flags = luminance(BG) > 0.5
                ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                : 0;
        window.getDecorView().setSystemUiVisibility(flags);
    }

    private void applyPalette(ThemeManager.Palette palette) {
        BG = palette.bg;
        CARD = palette.card;
        STROKE = palette.stroke;
        TEXT = palette.text;
        MUTED = palette.muted;
        ACCENT = palette.accent;
        GREEN = palette.green;
        AMBER = palette.amber;
        RED = palette.red;
        SECTION = palette.section.clone();
        glassStyle = ThemeManager.getUiStyle(this) == ThemeManager.STYLE_GLASS;
        cardOpacity = Math.max(80, Math.min(255, ThemeManager.getCardOpacity(this)));
        glassBlur = Math.max(0, Math.min(30, ThemeManager.getGlassBlur(this)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // La sesión de WhatsApp ya vinculada sigue activa en segundo plano.
        WhatsAppFondo.autoIniciar(this);
        // La notificación fija del servicio necesita permiso en Android 13+.
        if (Build.VERSION.SDK_INT >= 33
                && WhatsAppFondo.vinculado(this)
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean("notif_pedido", false)) {
            // Se pregunta una sola vez; si se deniega, el panel PERMISOS
            // permite volver a solicitarlo sin insistir en cada inicio.
            prefs.edit().putBoolean("notif_pedido", true).apply();
            requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICACIONES);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(PREF_VIDEO, selectedVideo == null ? null : selectedVideo.toString());
        out.putString(PREF_EXPORTED, exportedFile == null ? null : exportedFile.getAbsolutePath());
    }

    private void restoreState() {
        String video = prefs.getString(PREF_VIDEO, null);
        if (video != null && !video.isEmpty()) {
            try {
                selectedVideo = Uri.parse(video);
            } catch (Exception ignored) {
                selectedVideo = null;
            }
        }
        String exported = prefs.getString(PREF_EXPORTED, null);
        if (exported != null && !exported.isEmpty()) {
            File candidate = new File(exported);
            if (candidate.isFile() && candidate.length() > 0) exportedFile = candidate;
        }
        motionSegmentSeconds = prefs.getInt(PREF_MOTION_SEGMENT, 5);
        if (!isValidMotionSegment(motionSegmentSeconds)) motionSegmentSeconds = 5;
        motionSelectedDurations.clear();
        String storedDurations = prefs.getString(PREF_MOTION_DURATIONS, "");
        if (storedDurations != null && !storedDurations.isEmpty()) {
            for (String part : storedDurations.split(",")) {
                try {
                    int value = Integer.parseInt(part.trim());
                    if (isValidMotionSegment(value)) motionSelectedDurations.add(value);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        if (motionSelectedDurations.isEmpty()) {
            motionSelectedDurations.add(motionSegmentSeconds);
        }
        String published = prefs.getString(PREF_PUBLISHED, null);
        if (published != null && !published.isEmpty()) {
            try {
                publishedUri = Uri.parse(published);
            } catch (Exception ignored) {
            }
        }
    }

    // ------------------------------------------------------------------- UI

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(28));
        boolean dark = luminance(BG) < 0.5;
        // El fondo animado global vive en una capa propia detrás del
        // contenido. El contenedor debe ser transparente para no taparlo.
        root.setBackgroundColor(Color.TRANSPARENT);

        // Cabecera
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header, lpMatchWrap());

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setClipToOutline(true);
        logo.setBackground(outlined(CARD, 14));
        header.addView(logo, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        header.addView(titles, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("LABORATORIO");
        title.setTextSize(20);
        title.setMaxLines(1);
        title.setLetterSpacing(0.1f);
        title.setTextColor(TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setOnLongClickListener(v -> {
            startActivity(new Intent(this, DebugActivity.class));
            return true;
        });
        titles.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("DE STICKERS");
        subtitle.setTextSize(10);
        subtitle.setLetterSpacing(0.22f);
        subtitle.setTextColor(ACCENT);
        titles.addView(subtitle);

        LinearLayout topActions = new LinearLayout(this);
        topActions.setOrientation(LinearLayout.VERTICAL);
        topActions.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout themeColumn = new LinearLayout(this);
        themeColumn.setOrientation(LinearLayout.VERTICAL);
        themeColumn.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams themeColumnLp = lpMatchWrapTop(dp(6));
        topActions.addView(themeColumn, themeColumnLp);
        TextView themeEntry = new TextView(this);
        themeEntry.setText("TEMAS");
        themeEntry.setTextSize(10);
        themeEntry.setGravity(Gravity.CENTER);
        themeEntry.setLetterSpacing(0.10f);
        themeEntry.setTypeface(Typeface.MONOSPACE);
        themeEntry.setTextColor(ACCENT);
        themeEntry.setPadding(dp(12), dp(7), dp(12), dp(7));
        themeEntry.setBackground(panelStroke(12));
        themeEntry.setOnClickListener(v -> showThemeDialog());
        themeColumn.addView(themeEntry);

        TextView techButton = new TextView(this);
        techButton.setText("INFORMACION");
        techButton.setTextSize(10);
        techButton.setLetterSpacing(0.10f);
        techButton.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        techButton.setTextColor(0xFFE6F7F5);
        techButton.setGravity(Gravity.CENTER);
        techButton.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable techBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0F766E, 0xFF0F2A44, 0xFF071214});
        float techRadius = ThemeManager.getUiStyle(this) == ThemeManager.STYLE_MIUIX
                ? 24f : 14f;
        techBg.setCornerRadius(dp(techRadius * ThemeManager.cornerScale(this)));
        techBg.setStroke(dp(1), withAlpha(blend(ACCENT, TEXT, 0.30f), 0x88));
        techButton.setBackground(techBg);
        techButton.setElevation(dp(5));
        techButton.setOnClickListener(v -> startActivity(
                new Intent(this, DashboardActivity.class)));
        themeColumn.addView(techButton, lpMatchWrapTop(dp(12)));
        root.addView(topActions);

        // Tarjeta 1: fuente
        LinearLayout card1 = card("01", "FUENTE",
                "Elige el vídeo de origen. La fuente no tiene límite de duración; "
                        + "el sticker usa hasta 30 s desde el fotograma elegido.",
                "Abre el selector de documentos del sistema (SAF) y guarda un permiso de "
                        + "lectura, sin copiar el archivo. Se aceptan MP4, MOV, WebM o MKV con "
                        + "vídeo H.264/HEVC/VP8/VP9 y audio AAC/Opus/MP3.\n\n"
                        + "El vídeo se procesa en el teléfono: se recorta el centro en cuadrado. "
                        + "La fuente puede durar cualquier tiempo; el MP4 del sticker usa hasta "
                        + "30 s desde el fotograma elegido. Para movimiento se generan hasta "
                        + "30 s repartidos en stickers de 5 o 10 s, porque WhatsApp limita cada "
                        + "sticker animado a 10 s y 500 KB.");
        sourceInfo = new TextView(this);
        sourceInfo.setTextSize(11);
        sourceInfo.setTypeface(Typeface.MONOSPACE);
        sourceInfo.setTextColor(MUTED);
        sourceInfo.setLineSpacing(dp(2), 1f);
        sourceInfo.setText("SIN ARCHIVO\n—");
        card1.addView(sourceInfo, lpMatchWrapTop(dp(12)));
        Button pick = action("ELEGIR VÍDEO", false, 0, ACCENT);
        pick.setOnClickListener(v -> pickVideo());
        addHelpRow(card1, pick, "ELEGIR VÍDEO",
                "Abre el selector de documentos del sistema (SAF) y guarda un permiso de "
                        + "lectura persistente, sin copiar el archivo.\n\n"
                        + "Se aceptan MP4, MOV, WebM o MKV con vídeo H.264/HEVC/VP8/VP9 y "
                        + "audio AAC/Opus/MP3. El vídeo se recorta al centro en cuadrado. "
                        + "La fuente no tiene límite de duración: el MP4 usa hasta 30 s desde "
                        + "el fotograma elegido y el movimiento puede generar hasta 30 s "
                        + "repartidos en 3 stickers de 10 s o 6 de 5 s.", dp(12));
        root.addView(card1, lpMatchWrapTop(dp(14)));

        // Tarjeta 2: proceso
        LinearLayout framesCard = card("02", "FOTOGRAMAS",
                "Extrae 8 imágenes del vídeo y elige la que quieres como sticker.",
                "Al elegir un vídeo se extraen 8 imágenes equidistantes con "
                        + "MediaMetadataRetriever. Cada imagen se recorta al centro a 512×512 y "
                        + "se muestra en miniatura.\n\n"
                        + "Toca una miniatura para usarla como sticker estático y como portada "
                        + "del pack. Debajo puedes cambiar el modo: FOTOGRAMA usa la imagen "
                        + "elegida; VÍDEO usa el vídeo completo como sticker animado "
                        + "(sin audio). La duración del modo VÍDEO se elige en ENTREGA: "
                        + "5 s (6 stickers), 10 s (3) o 20/30 s (3 segmentos de 10 s).");
        framesHint = new TextView(this);
        framesHint.setTextSize(11);
        framesHint.setTypeface(Typeface.MONOSPACE);
        framesHint.setTextColor(MUTED);
        framesHint.setText("Selecciona un vídeo para extraer los fotogramas.");
        framesCard.addView(framesHint, lpMatchWrapTop(dp(10)));
        framesScroll = new HorizontalScrollView(this);
        framesScroll.setHorizontalScrollBarEnabled(false);
        framesScroll.setClipToPadding(false);
        framesRow = new LinearLayout(this);
        framesRow.setOrientation(LinearLayout.HORIZONTAL);
        framesRow.setPadding(0, dp(10), 0, dp(2));
        framesScroll.addView(framesRow, new HorizontalScrollView.LayoutParams(
                HorizontalScrollView.LayoutParams.WRAP_CONTENT,
                HorizontalScrollView.LayoutParams.WRAP_CONTENT));
        framesCard.addView(framesScroll, lpMatchWrap());

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        framesCard.addView(modeRow, lpMatchWrapTop(dp(12)));

        modeFrameChip = modeChip("FOTOGRAMA", true);
        modeFrameChip.setOnClickListener(v -> setStickerMode(false));
        LinearLayout.LayoutParams frameChipLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        modeRow.addView(modeFrameChip, frameChipLp);

        modeVideoChip = modeChip("VÍDEO", false);
        modeVideoChip.setOnClickListener(v -> setStickerMode(true));
        modeVideoChip.setOnLongClickListener(v -> {
            showVideoMenu();
            return true;
        });
        LinearLayout.LayoutParams videoChipLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        videoChipLp.leftMargin = dp(8);
        modeRow.addView(modeVideoChip, videoChipLp);

        fragmentBox = new LinearLayout(this);
        fragmentBox.setOrientation(LinearLayout.VERTICAL);
        fragmentBox.setVisibility(View.GONE);
        fragmentTimeline = new FrameLayout(this);
        fragmentStrip = new LinearLayout(this);
        fragmentStrip.setOrientation(LinearLayout.HORIZONTAL);
        fragmentTimeline.addView(fragmentStrip, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        fragmentStartMarker = new View(this);
        fragmentStartMarker.setBackgroundColor(RED);
        fragmentEndMarker = new View(this);
        fragmentEndMarker.setBackgroundColor(RED);
        fragmentTimeline.addView(fragmentStartMarker,
                new FrameLayout.LayoutParams(dp(9), FrameLayout.LayoutParams.MATCH_PARENT));
        fragmentTimeline.addView(fragmentEndMarker,
                new FrameLayout.LayoutParams(dp(9), FrameLayout.LayoutParams.MATCH_PARENT));
        fragmentTimeline.setOnTouchListener(new android.view.View.OnTouchListener() {
            float downX;
            boolean moved;
            int dragMode;

            @Override
            public boolean onTouch(android.view.View view, android.view.MotionEvent event) {
                if (sourceDurationMs <= 0) return false;
                switch (event.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        moved = false;
                        float startX = fragmentStartMarker.getX() + dp(4);
                        float endX = fragmentEndMarker.getX() + dp(4);
                        float ds = Math.abs(downX - startX);
                        float de = Math.abs(downX - endX);
                        // Cualquier toque elige el marcador más cercano; si solo
                        // se toca sin arrastrar se abre el menú al soltar.
                        dragMode = ds < de ? 1 : 2;
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if (dragMode == 0) return true;
                        if (Math.abs(event.getX() - downX) > dp(4)) moved = true;
                        int width = fragmentTimeline.getWidth();
                        if (width > 0) {
                            long t = (long) (Math.max(0, Math.min(width,
                                    event.getX())) / (float) width * sourceDurationMs);
                            if (dragMode == 1) {
                                fragmentStartMs = Math.max(0,
                                        Math.min(t, fragmentEndMs - 300));
                            } else {
                                fragmentEndMs = Math.min(sourceDurationMs,
                                        Math.max(t, fragmentStartMs + 300));
                            }
                            updateFragmentBars();
                        }
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                        if (dragMode != 0 && moved) {
                            if (fragmentVideoView != null) {
                                fragmentVideoView.seekTo((int) Math.max(0, fragmentStartMs));
                                fragmentVideoView.start();
                            }
                        } else {
                            showVideoMenu();
                        }
                        dragMode = 0;
                        return true;
                    case android.view.MotionEvent.ACTION_CANCEL:
                        dragMode = 0;
                        return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams timelineLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        timelineLp.topMargin = dp(6);
        fragmentBox.addView(fragmentTimeline, timelineLp);

        TextView startLabel = new TextView(this);
        startLabel.setText("INICIO");
        startLabel.setTextSize(8);
        startLabel.setTextColor(RED);
        startLabel.setTypeface(Typeface.MONOSPACE);
        fragmentBox.addView(startLabel, lpMatchWrapTop(dp(4)));
        fragmentStartBar = new android.widget.SeekBar(this);
        fragmentStartBar.setMax(1000);
        fragmentStartBar.setProgressTintList(ColorStateList.valueOf(RED));
        fragmentStartBar.setThumbTintList(ColorStateList.valueOf(RED));
        fragmentStartBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress,
                                          boolean fromUser) {
                if (!fromUser || sourceDurationMs <= 0) return;
                fragmentStartMs = sourceDurationMs * progress / 1000L;
                if (fragmentStartMs > fragmentEndMs - 300) {
                    fragmentStartMs = Math.max(0, fragmentEndMs - 300);
                }
                updateFragmentText();
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                if (fragmentVideoView != null && stickerModeVideo) {
                    fragmentVideoView.seekTo((int) Math.max(0, fragmentStartMs));
                    fragmentVideoView.start();
                }
            }
        });
        fragmentBox.addView(fragmentStartBar, lpMatchWrap());

        TextView endLabel = new TextView(this);
        endLabel.setText("FIN");
        endLabel.setTextSize(8);
        endLabel.setTextColor(RED);
        endLabel.setTypeface(Typeface.MONOSPACE);
        fragmentBox.addView(endLabel, lpMatchWrapTop(dp(2)));
        fragmentEndBar = new android.widget.SeekBar(this);
        fragmentEndBar.setMax(1000);
        fragmentEndBar.setProgress(1000);
        fragmentEndBar.setProgressTintList(ColorStateList.valueOf(RED));
        fragmentEndBar.setThumbTintList(ColorStateList.valueOf(RED));
        fragmentEndBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress,
                                          boolean fromUser) {
                if (!fromUser || sourceDurationMs <= 0) return;
                fragmentEndMs = Math.max(300, sourceDurationMs * progress / 1000L);
                if (fragmentEndMs < fragmentStartMs + 300) {
                    fragmentEndMs = Math.min(sourceDurationMs, fragmentStartMs + 300);
                }
                updateFragmentText();
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                if (fragmentVideoView != null && stickerModeVideo) {
                    fragmentVideoView.seekTo((int) Math.max(0, fragmentStartMs));
                    fragmentVideoView.start();
                }
            }
        });
        fragmentBox.addView(fragmentEndBar, lpMatchWrap());

        fragmentInfo = new TextView(this);
        fragmentInfo.setTextSize(9);
        fragmentInfo.setTextColor(MUTED);
        fragmentInfo.setTypeface(Typeface.MONOSPACE);
        fragmentBox.addView(fragmentInfo, lpMatchWrapTop(dp(2)));
        fragmentBox.setOnLongClickListener(v -> {
            showVideoMenu();
            return true;
        });
        framesCard.addView(fragmentBox, lpMatchWrapTop(dp(4)));

        framesActionBar = new LinearLayout(this);
        framesActionBar.setOrientation(LinearLayout.HORIZONTAL);
        framesActionBar.setGravity(Gravity.CENTER_VERTICAL);
        framesActionBar.setVisibility(View.GONE);
        framesActionButton = action("AÑADIR STICKERS SELECCIONADOS", true, ACCENT, 0xFF021018);
        framesActionButton.setOnClickListener(v -> {
            if (deleteFrameMode) {
                removeSelectedFrames();
            } else {
                addSelectedStickers();
            }
        });
        framesActionBar.addView(framesActionButton, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView cancelFrames = new TextView(this);
        cancelFrames.setText("CANCELAR");
        cancelFrames.setTextSize(10);
        cancelFrames.setLetterSpacing(0.08f);
        cancelFrames.setTextColor(MUTED);
        cancelFrames.setGravity(Gravity.CENTER);
        cancelFrames.setPadding(dp(10), dp(10), dp(10), dp(10));
        cancelFrames.setBackground(panelStroke(12));
        cancelFrames.setOnClickListener(v -> exitFrameSelectionMode());
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cancelLp.leftMargin = dp(8);
        framesActionBar.addView(cancelFrames, cancelLp);
        framesCard.addView(framesActionBar, lpMatchWrapTop(dp(8)));

        Button centerFrame = action("CENTRAR FOTOGRAMA / VÍDEO", false, STROKE, TEXT);
        centerFrame.setOnClickListener(v -> {
            if (stickerModeVideo) {
                showCropEditor(true, -1);
            } else if (selectedFrameIndex >= 0) {
                showCropEditor(false, selectedFrameIndex);
            } else if (!frames.isEmpty()) {
                selectSingleFrame(frames.size() / 2);
                showCropEditor(false, selectedFrameIndex);
            } else {
                Toast.makeText(this, "Elige un fotograma primero",
                        Toast.LENGTH_SHORT).show();
            }
        });
        framesCard.addView(centerFrame, lpMatchWrapTop(dp(8)));
        root.addView(framesCard, lpMatchWrapTop(dp(14)));

        LinearLayout card2 = card("03", "PROCESO",
                "Conversión en el dispositivo, sin recodificar a ciegas.",
                "Convierte el vídeo a un MP4 de sticker: 512×512, H.264 y AAC 48 kHz mono. "
                        + "MediaCodec decodifica, OpenGL ES recorta/escala en la GPU, MediaCodec "
                        + "vuelve a codificar y MediaMuxer empaqueta.\n\n"
                        + "El interruptor «Repetir» hace bucle si el vídeo dura menos de 30 s. "
                        + "El resultado se guarda en la galería (Movies/SoundStickerStudio) y se "
                        + "verifica que tenga pistas de vídeo y muestras de audio. PROBAR AUDIO "
                        + "lo reproduce dentro de la app.");
        specs = new TextView(this);
        specs.setTextSize(10);
        specs.setTypeface(Typeface.MONOSPACE);
        specs.setTextColor(MUTED);
        specs.setLineSpacing(dp(3), 1f);
        specs.setText("SALIDA    MP4 · 512×512\nVÍDEO     H.264 · 30 fps\nAUDIO     AAC · 48 kHz · mono\nDURACIÓN  hasta 30 s");
        card2.addView(specs, lpMatchWrapTop(dp(12)));

        loopSwitch = new Switch(this);
        loopSwitch.setText("Repetir si el vídeo es más corto que el sticker");
        loopSwitch.setTextSize(12);
        loopSwitch.setTextColor(MUTED);
        loopSwitch.setChecked(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            loopSwitch.setThumbTintList(ColorStateList.valueOf(ACCENT));
            loopSwitch.setTrackTintList(ColorStateList.valueOf(withAlpha(ACCENT, 0x44)));
        }
        addHelpRow(card2, loopSwitch, "REPETIR EL VÍDEO",
                "Si el vídeo dura menos de 30 s, lo repite en bucle hasta completar ~29,95 s, "
                        + "que es el límite de WhatsApp para un sticker con sonido.\n\n"
                        + "El MP4 final conserva el audio y se puede usar en el creador "
                        + "nativo. Si lo desactivas, el sticker dura lo que dure el vídeo.", dp(10));

        exportButton = action("GENERAR MP4 CON AUDIO", true, ACCENT, 0xFF021018);
        exportButton.setOnClickListener(v -> {
            testMode = false;
            exportSticker();
        });
        addHelpRow(card2, exportButton, "GENERAR MP4 CON AUDIO",
                "Convierte el vídeo a un MP4 de sticker: 512×512, H.264 y AAC 48 kHz mono.\n\n"
                        + "MediaCodec decodifica, OpenGL ES recorta y escala en la GPU, "
                        + "MediaCodec vuelve a codificar y MediaMuxer empaqueta. Al terminar "
                        + "se comprueba que el MP4 tenga pista de vídeo, muestras de audio y "
                        + "se guarda una copia en la galería (Movies/SoundStickerStudio).\n\n"
                        + "Puedes comprobar el resultado con PROBAR AUDIO.", dp(14));

        progressBox = new LinearLayout(this);
        progressBox.setOrientation(LinearLayout.VERTICAL);
        progressBox.setVisibility(View.GONE);
        stage = new TextView(this);
        stage.setTextSize(11);
        stage.setTypeface(Typeface.MONOSPACE);
        stage.setTextColor(ACCENT);
        progressBox.addView(stage);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(ACCENT));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(STROKE));
        LinearLayout.LayoutParams progressLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6));
        progressLp.topMargin = dp(8);
        progressBox.addView(progress, progressLp);
        card2.addView(progressBox, lpMatchWrapTop(dp(14)));
        // El antiguo apartado PROCESO se elimina de la pantalla. Sus controles
        // imprescindibles pasan a FUENTE; ENTREGA queda solo para el reproductor.
        card2.removeView(exportButton);
        card2.removeView(loopSwitch);
        card2.removeView(progressBox);
        // El vídeo se carga automáticamente al elegirlo; estos controles
        // pertenecen a la generación del MP4 y se muestran en STICKERS.

        LinearLayout playerCard = card("03", "ENTREGA", "", "");
        entregVideoView = new NativeVideoPlayer(this);
        entregVideoView.setBackground(panelStroke(14));

        FrameLayout playerFrame = new FrameLayout(this);
        entregVideoFrame = playerFrame;
        playerFrame.addView(entregVideoView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        entregPoster = new ImageView(this);
        entregPoster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        entregPoster.setBackground(panelStroke(14));
        playerFrame.addView(entregPoster, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        entregCropGuide = new CropGuideView(this);
        playerFrame.addView(entregCropGuide, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        playerCard.addView(playerFrame, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));

        entregVideoView.setListener(new NativeVideoPlayer.Listener() {
            @Override
            public void onPrepared(int width, int height) {
                if (width > 0 && height > 0) {
                    entregVideoWidth = width;
                    entregVideoHeight = height;
                    if (entregCropGuide != null) {
                        entregCropGuide.setVideoSize(width, height);
                        entregCropGuide.setCrop(videoCrop);
                    }
                    fitEntregVideo();
                }
                updateEntregFramePreview();
                entregVideoView.seekTo((int) Math.max(0, fragmentStartMs));
            }

            @Override
            public void onCompletion() {
                if (entregLoop != null) entregVideoView.removeCallbacks(entregLoop);
                entregVideoView.seekTo((int) Math.max(0, fragmentStartMs));
                if (entregPoster != null) entregPoster.setVisibility(View.VISIBLE);
            }

            @Override
            public void onError(String message) {
                if (entregPoster != null) entregPoster.setVisibility(View.VISIBLE);
                setStatus("No se pudo reproducir este vídeo\n" + message
                        + "\nPrueba otro formato o vuelve a cargarlo.");
            }
        });

        LinearLayout playerControls = new LinearLayout(this);
        playerControls.setOrientation(LinearLayout.HORIZONTAL);
        playerCard.addView(playerControls, lpMatchWrapTop(dp(8)));
        Button back = action("⏪ -5 s", false, STROKE, TEXT);
        back.setTextSize(9);
        back.setOnClickListener(v -> {
            if (entregVideoView != null) {
                if (entregPoster != null) entregPoster.setVisibility(View.GONE);
                entregVideoView.seekTo((int) Math.max(fragmentStartMs,
                        entregVideoView.getCurrentPosition() - 5000));
            }
        });
        Button play = action("▶ PLAY", true, GREEN, contrastText(GREEN));
        play.setTextSize(9);
        play.setOnClickListener(v -> {
            if (selectedVideo == null || entregVideoView == null) return;
            if (entregVideoUri == null) updateEntregPlayer();
            int start = (int) Math.max(0, fragmentStartMs);
            int end = fragmentEndMs > fragmentStartMs
                    ? (int) fragmentEndMs
                    : (entregVideoView.getDuration() > 0
                    ? entregVideoView.getDuration() : (int) sourceDurationMs);
            if (entregVideoView.getCurrentPosition() < start
                    || entregVideoView.getCurrentPosition() >= end) {
                entregVideoView.seekTo(start);
            }
            if (entregPoster != null) entregPoster.setVisibility(View.GONE);
            entregVideoView.start();
            if (entregLoop != null) {
                entregVideoView.removeCallbacks(entregLoop);
                entregVideoView.postDelayed(entregLoop, 100);
            }
        });
        Button stop = action("■ STOP", false, RED, RED);
        stop.setTextSize(9);
        stop.setOnClickListener(v -> {
            if (entregVideoView != null) {
                if (entregLoop != null) entregVideoView.removeCallbacks(entregLoop);
                entregVideoView.pause();
                entregVideoView.seekTo((int) Math.max(0, fragmentStartMs));
                if (entregPoster != null) entregPoster.setVisibility(View.VISIBLE);
            }
        });
        Button forward = action("+5 s ⏩", false, STROKE, TEXT);
        forward.setTextSize(9);
        forward.setOnClickListener(v -> {
            if (entregVideoView != null) {
                if (entregPoster != null) entregPoster.setVisibility(View.GONE);
                entregVideoView.seekTo((int) Math.min(
                        Math.max(fragmentStartMs, fragmentEndMs - 300),
                        entregVideoView.getCurrentPosition() + 5000));
            }
        });
        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        playerControls.addView(back, pcLp);
        LinearLayout.LayoutParams pc2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        pc2.leftMargin = dp(4);
        playerControls.addView(play, pc2);
        LinearLayout.LayoutParams pc3 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        pc3.leftMargin = dp(4);
        playerControls.addView(stop, pc3);
        LinearLayout.LayoutParams pc4 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        pc4.leftMargin = dp(4);
        playerControls.addView(forward, pc4);

        LinearLayout frameRow = new LinearLayout(this);
        frameRow.setOrientation(LinearLayout.HORIZONTAL);
        frameRow.setGravity(Gravity.CENTER_VERTICAL);
        frameRow.setPadding(0, dp(8), 0, 0);
        entregFramePreview = new ImageView(this);
        entregFramePreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        entregFramePreview.setBackground(panelStroke(10));
        entregFramePreview.setClipToOutline(true);
        entregFramePreview.setVisibility(View.GONE);
        frameRow.addView(entregFramePreview, new LinearLayout.LayoutParams(dp(72), dp(72)));
        entregFrameLabel = new TextView(this);
        entregFrameLabel.setText("FOTOGRAMA ELEGIDO\nSelecciona una imagen en FOTOGRAMAS.");
        entregFrameLabel.setTextSize(8.5f);
        entregFrameLabel.setTextColor(MUTED);
        entregFrameLabel.setPadding(dp(10), 0, dp(8), 0);
        frameRow.addView(entregFrameLabel, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button center = action("CENTRAR", false, STROKE, TEXT);
        center.setTextSize(8.5f);
        center.setOnClickListener(v -> {
            if (stickerModeVideo) {
                showCropEditor(true, -1);
            } else if (selectedFrameIndex >= 0) {
                showCropEditor(false, selectedFrameIndex);
            } else if (!frames.isEmpty()) {
                selectSingleFrame(frames.size() / 2);
                showCropEditor(false, selectedFrameIndex);
            } else {
                Toast.makeText(this, "Elige un fotograma primero", Toast.LENGTH_SHORT).show();
            }
        });
        frameRow.addView(center);
        playerCard.addView(frameRow, lpMatchWrapTop(dp(8)));
        root.addView(playerCard, lpMatchWrapTop(dp(14)));

        // Tarjeta 3: entrega
        LinearLayout card3 = card("04", "STICKERS",
                "Crea packs WebP y envíalos desde WhatsApp.",
                "Hay tres salidas:\n\n"
                        + "1) MP4 con audio: se puede importar manualmente con el creador de "
                        + "WhatsApp (stickers → Crear +). Es la única forma de conservar el "
                        + "sonido; depende de que tu cuenta tenga activados los sound "
                        + "stickers.\n\n"
                        + "2) AÑADIR PACK A STICKERS: crea 3 WebP de 512×512 (el fotograma "
                        + "elegido + 2) y los instala en la bandeja mediante "
                        + "ENABLE_STICKER_PACK. Es silencioso porque el contrato de packs de "
                        + "WhatsApp no tiene audio.\n\n"
                        + "3) MODO VÍDEO / AÑADIR PACK DE MOVIMIENTO: genera WebP animados de "
                        + "hasta 10 s cada uno y los instala en la bandeja. La duración se "
                        + "elige entre 5, 10, 20 o 30 s; 20/30 s se dividen en segmentos de "
                        + "10 s. WhatsApp limita a 10 s y 500 KB por sticker. También es "
                        + "silencioso.\n\n"
                        + "ENVIAR PACK A UN CHAT O GRUPO: WhatsApp solo permite SEND_STICKER "
                        + "a apps con firma autorizada; por eso se abre WhatsApp para que "
                        + "elijas el chat o grupo y envíes el sticker desde la bandeja.");
        previewCaption = new TextView(this);
        previewCaption.setText("PORTADA DEL STICKER");
        previewCaption.setTextSize(9);
        previewCaption.setLetterSpacing(0.16f);
        previewCaption.setTextColor(MUTED);
        card3.addView(previewCaption, lpMatchWrapTop(dp(10)));

        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setBackground(panelStroke(14));
        preview.setClipToOutline(true);
        card3.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(150)));

        playButton = action("PROBAR AUDIO", false, 0, GREEN);
        playButton.setOnClickListener(v -> playSticker());
        addHelpRow(card3, playButton, "PROBAR AUDIO",
                "Reproduce dentro de la app el MP4 que acabas de generar para comprobar "
                        + "que se ve el vídeo y se oye el audio.\n\n"
                        + "El audio va dentro del MP4 (AAC 48 kHz mono) y se verificó al "
                        + "crearlo; el registro muestra el pico de audio en dB.", dp(12));

        card3.removeView(previewCaption);
        card3.removeView(preview);
        card3.removeView(playButton);

        TextView mp4Label = new TextView(this);
        mp4Label.setText("MP4 CON AUDIO PARA EL CREADOR DE WHATSAPP");
        mp4Label.setTextSize(9);
        mp4Label.setLetterSpacing(0.12f);
        mp4Label.setTextColor(MUTED);
        mp4Label.setPadding(0, dp(12), 0, 0);
        card3.addView(mp4Label);

        card3.addView(exportButton, lpMatchWrapTop(dp(8)));
        card3.addView(loopSwitch, lpMatchWrapTop(dp(8)));
        card3.addView(progressBox, lpMatchWrapTop(dp(8)));
        card3.addView(playButton, lpMatchWrapTop(dp(8)));

        addStickerButton = action("AÑADIR STICKER", true, ACCENT, 0xFF021018);
        addStickerButton.setOnClickListener(v -> addStickerFromCurrentMode(false));
        addHelpRow(card3, addStickerButton, "AÑADIR STICKER SELECCIONADO",
                "Añade a WhatsApp SOLO los fotogramas seleccionados en FOTOGRAMAS.\n\n"
                        + "Toca un fotograma para elegirlo, o mantén pulsado para elegir "
                        + "varios. Si eliges 3 o más, el pack tendrá exactamente esos "
                        + "stickers. WhatsApp exige un mínimo de 3 por pack, así que con 1 o "
                        + "2 seleccionados se añaden stickers transparentes de relleno para "
                        + "completar el mínimo.\n\n"
                        + "El pack se instala en la bandeja con ENABLE_STICKER_PACK. Es un "
                        + "pack de imágenes (sin sonido).", dp(8));

        TextView directLabel = new TextView(this);
        directLabel.setText("PACK WEBP SIN CREADOR NATIVO");
        directLabel.setTextSize(9);
        directLabel.setLetterSpacing(0.12f);
        directLabel.setTextColor(MUTED);
        directLabel.setPadding(0, dp(16), 0, 0);
        card3.addView(directLabel, lpMatchWrap());

        addPackButton = action("AÑADIR PACK DE STICKERS", true, ACCENT, 0xFF021018);
        addPackButton.setOnClickListener(v -> addStickerFromCurrentMode(true));
        addHelpRow(card3, addPackButton, "AÑADIR PACK DE STICKERS",
                "Crea un pack de imágenes con los fotogramas seleccionados en FOTOGRAMAS. "
                        + "Los stickers se añaden como WebP de imagen, no como vídeo. "
                        + "WhatsApp exige entre 3 y 30 stickers; si eliges menos de 3 se "
                        + "completa con relleno transparente.", dp(8));

        TextView animatedLabel = new TextView(this);
        animatedLabel.setText("MOVIMIENTO · WEBP ANIMADO (SIN AUDIO)");
        animatedLabel.setTextSize(9);
        animatedLabel.setLetterSpacing(0.12f);
        animatedLabel.setTextColor(MUTED);
        animatedLabel.setPadding(0, dp(16), 0, 0);
        card3.addView(animatedLabel, lpMatchWrap());

        LinearLayout durationHeader = new LinearLayout(this);
        durationHeader.setOrientation(LinearLayout.HORIZONTAL);
        durationHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView durationTitle = new TextView(this);
        durationTitle.setText("DURACIÓN DE CADA STICKER");
        durationTitle.setTextSize(9);
        durationTitle.setLetterSpacing(0.14f);
        durationTitle.setTextColor(MUTED);
        durationHeader.addView(durationTitle, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        card3.addView(durationHeader, lpMatchWrapTop(dp(8)));

        LinearLayout durationRow = new LinearLayout(this);
        durationRow.setOrientation(LinearLayout.HORIZONTAL);
        card3.addView(durationRow, lpMatchWrapTop(dp(8)));
        for (int i = 0; i < MOTION_SEGMENTS.length; i++) {
            final int seconds = MOTION_SEGMENTS[i];
            final int count = rawMotionStickerCount(seconds);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(dp(8), dp(11), dp(8), dp(11));
            TextView big = new TextView(this);
            big.setText(seconds + " s");
            big.setTextSize(18);
            big.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            big.setGravity(Gravity.CENTER);
            card.addView(big);
            TextView small = new TextView(this);
            small.setText(count + " stickers");
            small.setTextSize(10);
            small.setGravity(Gravity.CENTER);
            card.addView(small);
            card.setOnClickListener(v -> {
                if (motionSelectedDurations.contains(seconds)) {
                    if (motionSelectedDurations.size() == 1) {
                        Toast.makeText(this, "Selecciona al menos una duración",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    motionSelectedDurations.remove(seconds);
                } else {
                    motionSelectedDurations.add(seconds);
                }
                motionSegmentSeconds = Collections.max(motionSelectedDurations);
                prefs.edit().putInt(PREF_MOTION_SEGMENT, motionSegmentSeconds)
                        .putString(PREF_MOTION_DURATIONS,
                                joinDurations(motionSelectedDurations)).apply();
                updateMotionCards();
            });
            motionOptionCards[i] = card;
            motionOptionTitles[i] = big;
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            cardLp.rightMargin = dp(i < MOTION_SEGMENTS.length - 1 ? 6 : 0);
            durationRow.addView(card, cardLp);
            card.setTag(small);
        }

        TextView planTitle = new TextView(this);
        planTitle.setText("VISTA PREVIA · SEGMENTACIÓN");
        planTitle.setTextSize(8.5f);
        planTitle.setLetterSpacing(0.14f);
        planTitle.setTextColor(ACCENT);
        planTitle.setPadding(0, dp(12), 0, 0);
        card3.addView(planTitle);

        planPreview = new TextView(this);
        planPreview.setTextSize(8.5f);
        planPreview.setTypeface(Typeface.MONOSPACE);
        planPreview.setTextColor(MUTED);
        planPreview.setPadding(dp(10), dp(10), dp(10), dp(10));
        planPreview.setBackground(panelStroke(12));
        planPreview.setLineSpacing(dp(2), 1f);
        card3.addView(planPreview, lpMatchWrapTop(dp(6)));
        updateMotionCards();

        animatedButton = action("AÑADIR PACK DE MOVIMIENTO", true, GREEN, 0xFF052014);
        animatedButton.setOnClickListener(v -> createAnimatedPack(true));
        addHelpRow(card3, animatedButton, "AÑADIR PACK DE MOVIMIENTO",
                "Convierte el vídeo en WebP animados reales (VP8 dentro de un contenedor "
                        + "RIFF/WebP): no son fotogramas sueltos ni imágenes.\n\n"
                        + "Se crean 6 stickers de 5 s o 3 de 10 s según la duración elegida, "
                        + "se validan (512×512, ≤500 KB, decodificación real) y se instalan "
                        + "en la bandeja con ENABLE_STICKER_PACK.\n\n"
                        + "Es un pack silencioso: los packs de WhatsApp no tienen campo de "
                        + "audio. La vista previa de WhatsApp los muestra como stickers "
                        + "animados, no como fotos.", dp(8));

        TextView shareLabel = new TextView(this);
        shareLabel.setText("PREPARAR PARA COMPARTIR");
        shareLabel.setTextSize(9);
        shareLabel.setLetterSpacing(0.12f);
        shareLabel.setTextColor(MUTED);
        shareLabel.setPadding(0, dp(16), 0, 0);
        card3.addView(shareLabel, lpMatchWrap());

        createImageShareButton = action("CREAR PACK IMAGEN PARA COMPARTIR", false, 0, ACCENT);
        createImageShareButton.setOnClickListener(v -> preparePack(false));
        addHelpRow(card3, createImageShareButton, "CREAR PACK IMAGEN PARA COMPARTIR",
                "Crea el pack WebP de imágenes (el fotograma elegido + 2) y lo deja preparado "
                        + "para enviarlo. No lo añade a tu bandeja; solo lo genera para "
                        + "compartirlo. Después pulsa ENVIAR PACK A UN CHAT O GRUPO.", dp(8));

        createMotionShareButton = action("CREAR PACK MOVIMIENTO SIN AUDIO PARA COMPARTIR",
                false, 0, GREEN);
        createMotionShareButton.setSingleLine(false);
        createMotionShareButton.setMaxLines(2);
        createMotionShareButton.setOnClickListener(v -> createAnimatedPack(false));
        addHelpRow(card3, createMotionShareButton,
                "CREAR PACK MOVIMIENTO SIN AUDIO PARA COMPARTIR",
                "Crea el pack WebP animado con la duración elegida y lo deja preparado para "
                        + "compartirlo (no lo añade a tu bandeja). Después pulsa ENVIAR PACK A "
                        + "UN CHAT O GRUPO.", dp(8));

        createMotionAudioShareButton = action(
                "CREAR PACK MOVIMIENTO CON AUDIO PARA COMPARTIR…", false, 0, AMBER);
        createMotionAudioShareButton.setSingleLine(false);
        createMotionAudioShareButton.setMaxLines(2);
        createMotionAudioShareButton.setOnClickListener(v -> createMotionAudioPack());
        addHelpRow(card3, createMotionAudioShareButton,
                "CREAR PACK MOVIMIENTO CON AUDIO PARA COMPARTIR…",
                "Crea el pack WebP animado y un ZIP universal que incluye, además del pack, "
                        + "el MP4 con audio y el par sound sticker (WebP con EXIF 0x5741 + "
                        + "Ogg/Opus 48 kHz).\n\n"
                        + "WhatsApp no permite audio dentro de un pack nativo; el ZIP y el "
                        + "sound sticker se abren en esta app para reproducir, guardar o "
                        + "enviar. Para publicarlo como sound sticker nativo hay que usar el "
                        + "creador de WhatsApp o una sesión de WhatsApp (Baileys).", dp(8));

        TextView sendLabel = new TextView(this);
        sendLabel.setText("ENVIAR · ELIGE EL CHAT");
        sendLabel.setTextSize(9);
        sendLabel.setLetterSpacing(0.12f);
        sendLabel.setTextColor(MUTED);
        sendLabel.setPadding(0, dp(16), 0, 0);
        card3.addView(sendLabel, lpMatchWrap());

        sendChatButton = action("ENVIAR PACK A UN CHAT O GRUPO", false, 0, ACCENT);
        sendChatButton.setOnClickListener(v -> sharePackToChat());

        TextView externalLabel = new TextView(this);
        externalLabel.setText("COMPARTIR CON OTRAS APLICACIONES");
        externalLabel.setTextSize(9);
        externalLabel.setLetterSpacing(0.12f);
        externalLabel.setTextColor(MUTED);
        externalLabel.setPadding(0, dp(16), 0, 0);
        card3.addView(externalLabel, lpMatchWrap());

        Button stickerFinder = action("BUSCAR ARCHIVOS ZIP / .STK", false, 0, AMBER);
        stickerFinder.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, StickerFinderActivity.class)));
        addHelpRow(card3, stickerFinder, "BUSCAR ARCHIVOS ZIP / .STK",
                "Abre el buscador en Kotlin + Jetpack Compose. Permite elegir una "
                        + "carpeta con SAF, buscar en Descargas, filtrar por ZIP o .STK, "
                        + "ordenar, detectar duplicados, seleccionar varios paquetes e "
                        + "importarlos con el mismo motor UniversalZip/PackImporter.",
                dp(8));

        Button shareCenter = action("ABRIR CENTRO DE ARCHIVOS", false, 0, AMBER);
        shareCenter.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, FileCenterActivity.class)));
        addHelpRow(card3, shareCenter, "COMPARTIR CON OTRAS APLICACIONES",
                "Muestra los archivos generados (ZIP, .STK, WebP, MP4, OGG). "
                        + "Desde ahí puedes COMPARTIR con cualquier app, GUARDAR en la "
                        + "carpeta que elijas con el selector de Android (SAF) o ABRIR "
                        + "con un explorador externo. Se usan URI content:// de "
                        + "FileProvider con permiso temporal de lectura.", dp(8));

        Button terminalButton = action("ABRIR TERMINAL INTEGRADA", false, 0, GREEN);
        terminalButton.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, TerminalActivity.class)));
        addHelpRow(card3, terminalButton, "ABRIR TERMINAL INTEGRADA",
                "Consola local con PTY real basada en las bibliotecas de Termux "
                        + "(terminal-emulator y terminal-view, Apache 2.0), adaptadas a "
                        + "Compose mediante AndroidView. No requiere Termux instalado ni "
                        + "root.\n\n"
                        + "La CLI «sticker» funciona en español: ayuda, diagnostico, "
                        + "audio estado, audio registros y audio cancelar son reales. "
                        + "Node.js ARM64 se ejecuta desde lib/ del APK; las órdenes que "
                        + "dependen de FFmpeg/FFprobe informan de su estado y no simulan "
                        + "resultados.", dp(8));

        addHelpRow(card3, sendChatButton, "ENVIAR PACK A UN CHAT O GRUPO",
                "Detecta automáticamente el último pack creado.\n\n"
                        + "Si es de imágenes: enviar un sticker individual o el pack completo "
                        + "(añadir a tu WhatsApp o compartir el .wastickers con portada, "
                        + "nombre, autor y todos los stickers).\n\n"
                        + "Si es de movimiento/vídeos: enviar un WebP animado individual o "
                        + "todos los vídeos del pack. Los WebP animados no llevan audio; para "
                        + "audio usa el MP4 con el creador nativo.", dp(8));
        root.addView(card3, lpMatchWrapTop(dp(14)));

        // Registro
        LinearLayout logCard = new LinearLayout(this);
        logCard.setOrientation(LinearLayout.VERTICAL);
        logCard.setPadding(dp(16), dp(14), dp(16), dp(16));
        logCard.setBackground(panelStroke(18));
        TextView logLabel = new TextView(this);
        logLabel.setText("REGISTRO");
        logLabel.setTextSize(9);
        logLabel.setLetterSpacing(0.22f);
        logLabel.setTextColor(ACCENT);
        logLabel.setTypeface(Typeface.MONOSPACE);
        logCard.addView(logLabel);

        status = new TextView(this);
        status.setTextSize(11);
        status.setTypeface(Typeface.MONOSPACE);
        status.setTextColor(TEXT);
        status.setLineSpacing(dp(2), 1f);
        status.setTextIsSelectable(true);
        status.setText("SISTEMA LISTO\nSelecciona un vídeo para comenzar.");
        logCard.addView(status, lpMatchWrapTop(dp(8)));
        root.addView(logCard, lpMatchWrapTop(dp(14)));

        // Nota
        TextView note = new TextView(this);
        note.setText("El audio va dentro del MP4 y puedes comprobarlo con PROBAR AUDIO. "
                + "Si WhatsApp crea el sticker sin sonido, tu cuenta aún no tiene activados "
                + "los sound stickers: Meta los habilita desde el servidor y ninguna app "
                + "externa puede insertarlos directamente en la bandeja de WhatsApp.");
        note.setTextSize(11);
        note.setTextColor(MUTED);
        note.setLineSpacing(dp(2), 1f);
        note.setPadding(0, dp(18), 0, 0);
        root.addView(note, lpMatchWrap());

        mainScroll = new ScrollView(this);
        mainScroll.setFillViewport(true);
        mainScroll.setFitsSystemWindows(true);
        mainScroll.setClipToPadding(false);
        mainScroll.setBackgroundColor(Color.TRANSPARENT);
        mainScroll.setPadding(0, 0, 0, dp(24));
        mainScroll.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        FrameLayout shell = new FrameLayout(this);
        GlobalBackgroundView fondo = new GlobalBackgroundView(this, ThemeManager.load(this));
        if (glassStyle && glassBlur > 0) {
            try {
                fondo.setRenderEffect(RenderEffect.createBlurEffect(
                        dp(glassBlur * 0.8f), dp(glassBlur * 0.8f), Shader.TileMode.CLAMP));
            } catch (RuntimeException ignored) {
            }
        }
        shell.addView(fondo, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        shell.addView(mainScroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(shell);

        updatePreview();
    }

    /**
     * Aplica el tema en vivo: reconstruye la interfaz con la nueva paleta sin
     * recrear la actividad, de modo que la app no se cierra ni se reinicia.
     * Conserva el estado visible (registro, scroll, modo y fotogramas).
     */
    private void applyThemeLive() {
        CharSequence previousStatus = status == null ? null : status.getText();
        int scrollY = mainScroll == null ? 0 : mainScroll.getScrollY();
        boolean wasVideo = stickerModeVideo;
        int previousFrame = selectedFrameIndex;
        long previousFrameMs = selectedFrameMs;

        if (fragmentVideoView != null) {
            try {
                fragmentVideoView.pause();
            } catch (RuntimeException ignored) {
            }
            if (fragmentLoop != null) fragmentVideoView.removeCallbacks(fragmentLoop);
        }
        if (entregVideoView != null) {
            try {
                entregVideoView.pause();
            } catch (RuntimeException ignored) {
            }
            if (entregLoop != null) entregVideoView.removeCallbacks(entregLoop);
        }

        applyPalette(ThemeManager.load(this));
        configureWindow();
        buildUi();
        updateUi();
        setStickerMode(wasVideo);

        if (!frames.isEmpty()) {
            populateFrames();
            if (previousFrame >= 0 && previousFrame < frames.size()) {
                selectedFrameIndex = previousFrame;
                selectedFrameMs = previousFrameMs;
                framesHint.setTextColor(ACCENT);
                framesHint.setText("Fotograma elegido: " + formatTime(previousFrameMs)
                        + " · AÑADIR STICKER lo añadirá solo.");
            }
        }

        if (previousStatus != null && status != null && previousStatus.length() > 0) {
            status.setText(previousStatus);
        }
        if (mainScroll != null) {
            final int target = scrollY;
            mainScroll.post(() -> mainScroll.scrollTo(0, target));
        }
    }

    private Bitmap makeBackdrop() {
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        int width = Math.max(360, metrics.widthPixels / 2);
        int height = Math.max(640, metrics.heightPixels / 2);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(BG);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        drawBlob(canvas, paint, width * 0.18f, height * 0.12f, width * 0.85f,
                withAlpha(ACCENT, 0x66));
        drawBlob(canvas, paint, width * 0.92f, height * 0.42f, width * 0.75f,
                withAlpha(GREEN, 0x55));
        drawBlob(canvas, paint, width * 0.35f, height * 0.78f, width * 0.9f,
                withAlpha(SECTION[3], 0x55));
        return bitmap;
    }

    private void drawBlob(Canvas canvas, Paint paint, float x, float y, float radius,
                          int color) {
        paint.setShader(new android.graphics.RadialGradient(x, y, radius, color,
                0x00000000, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
    }

    private TextView modeChip(String label, boolean selected) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(12);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        chip.setLetterSpacing(0.08f);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(12), dp(11), dp(12), dp(11));
        chip.setTextColor(selected ? contrastText(ACCENT) : ACCENT);
        chip.setBackground(selected ? selectedOption(14) : roundStroke(CARD, 14, STROKE));
        return chip;
    }

    private void setStickerMode(boolean video) {
        stickerModeVideo = video;
        if (modeFrameChip != null) {
            modeFrameChip.setTextColor(video ? ACCENT : contrastText(ACCENT));
            modeFrameChip.setBackground(video ? roundStroke(CARD, 14, STROKE)
                    : selectedOption(14));
        }
        if (modeVideoChip != null) {
            modeVideoChip.setTextColor(video ? contrastText(ACCENT) : ACCENT);
            modeVideoChip.setBackground(video ? selectedOption(14)
                    : roundStroke(CARD, 14, STROKE));
        }
        if (framesScroll != null) framesScroll.setVisibility(video ? View.GONE : View.VISIBLE);
        if (framesHint != null) framesHint.setVisibility(video ? View.GONE : View.VISIBLE);
        if (framesActionBar != null && video) framesActionBar.setVisibility(View.GONE);
        if (fragmentBox != null) {
            fragmentBox.setVisibility(video ? View.VISIBLE : View.GONE);
        }
        if (!video && fragmentVideoView != null) {
            fragmentVideoView.pause();
            if (fragmentLoop != null) fragmentVideoView.removeCallbacks(fragmentLoop);
        }
        updateFragmentUi();
        if (!exporting) {
            setStatus(video
                    ? "MODO VÍDEO\nAjusta el fragmento con los marcadores rojos."
                    : "MODO FOTOGRAMA\nSe usará el fotograma elegido como sticker fijo.");
        }
    }

    private void fitEntregVideo() {
        if (entregVideoFrame == null || entregVideoView == null
                || entregVideoWidth <= 0 || entregVideoHeight <= 0) return;
        entregVideoFrame.post(() -> {
            int maxW = entregVideoFrame.getWidth();
            if (maxW <= 0) return;
            float aspect = entregVideoWidth / (float) entregVideoHeight;
            int targetW;
            int targetH;
            if (aspect >= 1f) {
                targetW = maxW;
                targetH = Math.max(1, Math.round(maxW / aspect));
            } else {
                targetH = Math.min(dp(420),
                        Math.round(getResources().getDisplayMetrics().heightPixels * 0.52f));
                targetW = Math.max(1, Math.round(targetH * aspect));
            }
            android.view.ViewGroup.LayoutParams frameLp = entregVideoFrame.getLayoutParams();
            frameLp.height = targetH;
            entregVideoFrame.setLayoutParams(frameLp);
            FrameLayout.LayoutParams videoLp =
                    (FrameLayout.LayoutParams) entregVideoView.getLayoutParams();
            videoLp.width = targetW;
            videoLp.height = targetH;
            videoLp.gravity = Gravity.CENTER;
            entregVideoView.setLayoutParams(videoLp);
            if (entregPoster != null) {
                FrameLayout.LayoutParams posterLp =
                        (FrameLayout.LayoutParams) entregPoster.getLayoutParams();
                posterLp.width = targetW;
                posterLp.height = targetH;
                posterLp.gravity = Gravity.CENTER;
                entregPoster.setLayoutParams(posterLp);
            }
        });
    }

    private void updateEntregPlayer() {
        if (entregVideoView == null) return;
        if (selectedVideo == null) {
            try {
                entregVideoView.stopPlayback();
            } catch (RuntimeException ignored) {
            }
            entregVideoUri = null;
            return;
        }
        if (entregVideoUri == null || !entregVideoUri.equals(selectedVideo)) {
            entregVideoUri = selectedVideo;
            entregPosterKey = null;
            entregVideoView.setVideoURI(selectedVideo);
        }
        entregVideoView.seekTo((int) Math.max(0, fragmentStartMs));
        if (entregCropGuide != null) {
            entregCropGuide.setVideoSize(entregVideoWidth, entregVideoHeight);
            entregCropGuide.setCrop(videoCrop);
        }
        updateEntregFramePreview();
        if (entregPoster != null) {
            final String key = selectedVideo + "#" + fragmentStartMs;
            if (!key.equals(entregPosterKey)) {
                entregPosterKey = key;
                FrameExtractor.Frame nearest = null;
                long best = Long.MAX_VALUE;
                for (FrameExtractor.Frame frame : frames) {
                    long diff = Math.abs(frame.timeMs - fragmentStartMs);
                    if (diff < best) {
                        best = diff;
                        nearest = frame;
                    }
                }
                if (nearest != null) entregPoster.setImageBitmap(nearest.bitmap);
                entregPoster.setVisibility(View.VISIBLE);
                final long posterTime = fragmentStartMs;
                new Thread(() -> {
                    try {
                        Bitmap bitmap = FrameExtractor.frameAt(this, selectedVideo,
                                posterTime, 768);
                        runOnUiThread(() -> {
                            if (key.equals(entregPosterKey) && !entregVideoView.isPlaying()) {
                                entregPoster.setImageBitmap(bitmap);
                            } else {
                                bitmap.recycle();
                            }
                        });
                    } catch (Exception ignored) {
                    }
                }, "entreg-poster").start();
            }
        }
        if (entregLoop == null) {
            entregLoop = new Runnable() {
                @Override
                public void run() {
                    if (entregVideoView == null || selectedVideo == null) return;
                    int start = (int) Math.max(0, fragmentStartMs);
                    int end = fragmentEndMs > fragmentStartMs
                            ? (int) fragmentEndMs
                            : (entregVideoView.getDuration() > 0
                            ? entregVideoView.getDuration() : (int) sourceDurationMs);
                    if (end <= start) end = Integer.MAX_VALUE;
                    int pos = entregVideoView.getCurrentPosition();
                    if (pos >= end - 80) {
                        entregVideoView.pause();
                        entregVideoView.seekTo(start);
                        if (entregPoster != null) entregPoster.setVisibility(View.VISIBLE);
                    } else {
                        entregVideoView.postDelayed(this, 100);
                    }
                }
            };
        }
    }

    private void updateFragmentStrip() {
        if (fragmentStrip == null) return;
        fragmentStrip.removeAllViews();
        if (frames.isEmpty()) return;
        int max = Math.min(12, frames.size());
        int step = Math.max(1, frames.size() / max);
        for (int i = 0; i < frames.size() && fragmentStrip.getChildCount() < max;
             i += step) {
            ImageView image = new ImageView(this);
            image.setImageBitmap(frames.get(i).bitmap);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setPadding(dp(1), 0, dp(1), 0);
            fragmentStrip.addView(image, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        }
    }

    private void updateFragmentBars() {
        if (fragmentStartBar == null || fragmentEndBar == null
                || sourceDurationMs <= 0) return;
        fragmentStartBar.setProgress((int) Math.max(0,
                Math.min(1000, fragmentStartMs * 1000 / sourceDurationMs)));
        fragmentEndBar.setProgress((int) Math.max(0,
                Math.min(1000, fragmentEndMs * 1000 / sourceDurationMs)));
        updateFragmentText();
    }

    private void updateFragmentText() {
        if (fragmentInfo == null || sourceDurationMs <= 0) return;
        fragmentStartMs = Math.max(0, Math.min(fragmentStartMs, sourceDurationMs));
        fragmentEndMs = Math.max(300, Math.min(fragmentEndMs, sourceDurationMs));
        if (fragmentStartMs > fragmentEndMs - 300) {
            fragmentStartMs = Math.max(0, fragmentEndMs - 300);
        }
        fragmentInfo.setText("INICIO " + formatTime(fragmentStartMs) + " · FIN "
                + formatTime(fragmentEndMs) + " · FRAGMENTO "
                + formatTime(fragmentEndMs - fragmentStartMs));
        updateMotionCards();
        if (fragmentTimeline != null) {
            fragmentTimeline.post(() -> {
                int width = fragmentTimeline.getWidth();
                if (width <= 0) return;
                float startX = width * (fragmentStartMs / (float) sourceDurationMs);
                float endX = width * (fragmentEndMs / (float) sourceDurationMs);
                fragmentStartMarker.setX(Math.max(0, Math.min(width - dp(9), startX)));
                fragmentEndMarker.setX(Math.max(0, Math.min(width - dp(9), endX - dp(9))));
            });
        }
    }

    private void updateFragmentUi() {
        if (fragmentBox == null) return;
        boolean visible = stickerModeVideo && selectedVideo != null && sourceDurationMs > 0;
        fragmentBox.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) {
            if (fragmentVideoView != null) fragmentVideoView.pause();
            return;
        }
        if (fragmentVideoView != null
                && (fragmentVideoUri == null || !fragmentVideoUri.equals(selectedVideo))) {
            fragmentVideoUri = selectedVideo;
            fragmentVideoView.setVideoURI(selectedVideo);
            fragmentVideoView.seekTo((int) Math.max(0, fragmentStartMs));
        }
        if (fragmentVideoView != null && fragmentLoop != null) {
            fragmentVideoView.removeCallbacks(fragmentLoop);
            fragmentVideoView.postDelayed(fragmentLoop, 120);
        }
        if (fragmentEndMs <= fragmentStartMs) {
            fragmentStartMs = 0;
            fragmentEndMs = sourceDurationMs;
        }
        fragmentStartBar.setProgress((int) Math.max(0,
                Math.min(1000, fragmentStartMs * 1000 / sourceDurationMs)));
        fragmentEndBar.setProgress((int) Math.max(0,
                Math.min(1000, fragmentEndMs * 1000 / sourceDurationMs)));
        updateFragmentStrip();
        updateFragmentText();
        updateMotionCards();
    }

    private void showVideoMenu() {
        if (selectedVideo == null) return;
        if (fragmentVideoView != null) fragmentVideoView.pause();
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView thumb = new ImageView(this);
        FrameExtractor.Frame nearest = null;
        long best = Long.MAX_VALUE;
        for (FrameExtractor.Frame frame : frames) {
            long diff = Math.abs(frame.timeMs - fragmentStartMs);
            if (diff < best) {
                best = diff;
                nearest = frame;
            }
        }
        if (nearest != null) thumb.setImageBitmap(nearest.bitmap);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setClipToOutline(true);
        thumb.setBackground(outlined(CARD, 14));
        header.addView(thumb, new LinearLayout.LayoutParams(dp(62), dp(62)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titlesLp.leftMargin = dp(12);
        header.addView(titles, titlesLp);
        TextView title = new TextView(this);
        title.setText("VÍDEO · " + formatTime(fragmentStartMs));
        title.setTextSize(13);
        title.setLetterSpacing(0.1f);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titles.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Elige una acción");
        hint.setTextSize(10);
        hint.setTextColor(MUTED);
        titles.addView(hint);

        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(22);
        close.setTextColor(MUTED);
        close.setGravity(Gravity.CENTER);
        close.setBackground(panelStroke(10));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
        panel.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(withAlpha(ACCENT, 0x44));
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        dividerLp.topMargin = dp(12);
        panel.addView(divider, dividerLp);

        addFrameMenuRow(panel, "◉", "Seleccionar fragmento",
                "Elegir inicio y final del vídeo", ACCENT, dialog,
                this::showFragmentDialog);
        addFrameMenuRow(panel, "⛶", "Centrar vídeo",
                "Elegir el encuadre 512×512 del fragmento", GREEN, dialog,
                () -> showCropEditor(true, -1));
        addFrameMenuRow(panel, "✂", "Cortar vídeo",
                "Guardar solo el fragmento elegido", AMBER, dialog,
                this::cutVideoFragment);
        addFrameMenuRow(panel, "⌫", "Eliminar vídeo",
                "Quitar el vídeo de la app", RED, dialog,
                this::removeSelectedVideo);

        Button cancel = action("CANCELAR", false, 0, MUTED);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(12)));

        dialog.setOnDismissListener(d -> {
            if (stickerModeVideo && selectedVideo != null && fragmentVideoView != null) {
                fragmentVideoView.start();
            }
        });
        showDialogWindow(dialog, panel);
    }

    private void showFragmentDialog() {
        if (selectedVideo == null || sourceDurationMs <= 0) return;
        if (fragmentVideoView != null) fragmentVideoView.pause();
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("SELECCIONAR FRAGMENTO");
        title.setTextSize(13);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        final long[] values = {fragmentStartMs, fragmentEndMs};
        if (values[0] < 0) values[0] = 0;
        if (values[1] <= values[0]) values[1] = sourceDurationMs;
        final TextView info = new TextView(this);
        info.setTextSize(9);
        info.setTextColor(MUTED);
        info.setTypeface(Typeface.MONOSPACE);
        final Runnable refresh = () -> {
            if (values[0] > values[1] - 300) values[0] = Math.max(0, values[1] - 300);
            info.setText("INICIO " + formatTime(values[0]) + " · FIN "
                    + formatTime(values[1]) + " · FRAGMENTO "
                    + formatTime(values[1] - values[0]));
        };
        refresh.run();
        panel.addView(info, lpMatchWrapTop(dp(6)));

        final android.widget.SeekBar start = new android.widget.SeekBar(this);
        start.setMax(1000);
        start.setProgress((int) (values[0] * 1000 / sourceDurationMs));
        start.setProgressTintList(ColorStateList.valueOf(RED));
        start.setThumbTintList(ColorStateList.valueOf(RED));
        start.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress,
                                          boolean fromUser) {
                if (!fromUser) return;
                values[0] = sourceDurationMs * progress / 1000L;
                refresh.run();
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        panel.addView(start, lpMatchWrapTop(dp(4)));

        final android.widget.SeekBar end = new android.widget.SeekBar(this);
        end.setMax(1000);
        end.setProgress((int) (values[1] * 1000 / sourceDurationMs));
        end.setProgressTintList(ColorStateList.valueOf(RED));
        end.setThumbTintList(ColorStateList.valueOf(RED));
        end.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress,
                                          boolean fromUser) {
                if (!fromUser) return;
                values[1] = Math.max(300, sourceDurationMs * progress / 1000L);
                refresh.run();
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        panel.addView(end, lpMatchWrapTop(dp(2)));

        Button apply = action("APLICAR FRAGMENTO", true, ACCENT, contrastText(ACCENT));
        apply.setOnClickListener(v -> {
            fragmentStartMs = values[0];
            fragmentEndMs = values[1];
            updateFragmentUi();
            if (fragmentVideoView != null) {
                fragmentVideoView.seekTo((int) Math.max(0, fragmentStartMs));
                fragmentVideoView.start();
            }
            updateEntregPlayer();
            dialog.dismiss();
        });
        panel.addView(apply, lpMatchWrapTop(dp(8)));
        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(6)));
        dialog.setOnDismissListener(d -> {
            if (stickerModeVideo && selectedVideo != null && fragmentVideoView != null) {
                fragmentVideoView.start();
            }
        });
        showDialogWindow(dialog, panel);
    }

    private void cutToFile(File output, long startMs, long endMs) throws Exception {
        long maxUs = Math.max(300_000L, (endMs - startMs) * 1000L);
        try {
            // Corte exacto y reproducible en 512×512 con audio.
            StickerTranscoder.transcode(this, selectedVideo, output, false,
                    maxUs, startMs * 1000L, null);
        } catch (Exception first) {
            // Si el vídeo no tiene audio o el transcodificador falla,
            // se copia el fragmento original sin recodificar.
            VideoTrimmer.trim(this, selectedVideo, output, startMs * 1000L,
                    endMs * 1000L);
        }
    }

    private void cutVideoFragment() {
        if (selectedVideo == null || sourceDurationMs <= 0) return;
        final long start = Math.max(0, fragmentStartMs);
        final long end = Math.min(sourceDurationMs, fragmentEndMs);
        if (end - start < 300) {
            Toast.makeText(this, "Selecciona un fragmento válido", Toast.LENGTH_LONG).show();
            return;
        }
        final Dialog progress = importProgress("Cortando vídeo…");
        new Thread(() -> {
            File temp = null;
            try {
                temp = new File(getCacheDir(),
                        "cut_" + System.currentTimeMillis() + ".mp4");
                cutToFile(temp, start, end);
                publishedUri = null;
                final Uri cutUri = publishToGallery(temp);
                final File finalTemp = temp;
                final Uri finalCut = cutUri;
                runOnUiThread(() -> {
                    progress.dismiss();
                    if (fragmentVideoView != null) {
                        if (fragmentLoop != null) fragmentVideoView.removeCallbacks(fragmentLoop);
                        try {
                            fragmentVideoView.stopPlayback();
                        } catch (RuntimeException ignored) {
                        }
                    }
                    selectedVideo = finalCut;
                    exportedFile = null;
                    publishedUri = finalCut;
                    fragmentStartMs = 0;
                    fragmentEndMs = 0;
                    sourceDurationMs = 0;
                    fragmentVideoUri = null;
                    entregVideoUri = null;
                    clearFrames();
                    updateMotionCards();
                    prefs.edit().putString(PREF_VIDEO, finalCut.toString())
                            .remove(PREF_EXPORTED).apply();
                    probeSource(finalCut);
                    extractFrames(finalCut);
                    updateUi();
                    setStatus("VÍDEO CORTADO\n" + formatTime(end - start)
                            + " · guardado en la galería.");
                    finalTemp.delete();
                });
            } catch (Exception e) {
                final String text = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    Toast.makeText(this, "No se pudo cortar: " + text,
                            Toast.LENGTH_LONG).show();
                });
            }
        }, "video-cut").start();
    }

    private void removeSelectedVideo() {
        if (fragmentVideoView != null) {
            if (fragmentLoop != null) fragmentVideoView.removeCallbacks(fragmentLoop);
            try {
                fragmentVideoView.stopPlayback();
            } catch (RuntimeException ignored) {
            }
        }
        fragmentVideoUri = null;
        selectedVideo = null;
        exportedFile = null;
        publishedUri = null;
        sourceDurationMs = 0;
        fragmentStartMs = 0;
        fragmentEndMs = 0;
        selectedFrameMs = 0;
        frameCrops.clear();
        videoCrop = CropSettings.center();
        lastExportedMp4s.clear();
        entregVideoUri = null;
        if (entregVideoView != null) {
            try {
                entregVideoView.stopPlayback();
            } catch (RuntimeException ignored) {
            }
        }
        updateMotionCards();
        prefs.edit().remove(PREF_VIDEO).remove(PREF_EXPORTED)
                .remove(PREF_PUBLISHED).apply();
        clearFrames();
        updateFragmentUi();
        sourceInfo.setText("SIN ARCHIVO\n—");
        sourceInfo.setTextColor(MUTED);
        framesHint.setTextColor(MUTED);
        framesHint.setText("Selecciona un vídeo para extraer los fotogramas.");
        updateUi();
        setStatus("VÍDEO ELIMINADO\nElige otro vídeo en FUENTE.");
    }

    private int panelColor() {
        return glassStyle ? withAlpha(CARD, cardOpacity) : CARD;
    }

    private GradientDrawable panelStroke(float radiusDp) {
        return roundStroke(panelColor(), radiusDp,
                glassStyle ? withAlpha(blend(ACCENT, TEXT, 0.35f), 0x55) : STROKE);
    }

    private GradientDrawable surface() {
        int uiStyle = ThemeManager.getUiStyle(this);
        if (uiStyle == ThemeManager.STYLE_MIUIX) {
            GradientDrawable miuix = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{blend(CARD, 0xFFFFFFFF, 0.04f),
                            blend(CARD, BG, 0.10f)});
            miuix.setCornerRadius(dp(30 * ThemeManager.cornerScale(this)));
            miuix.setStroke(dp(1), withAlpha(blend(ACCENT, TEXT, 0.30f), 0x55));
            return miuix;
        }
        if (!glassStyle) return roundStroke(CARD, 20, STROKE);
        GradientDrawable glass = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{withAlpha(CARD, cardOpacity),
                        withAlpha(blend(CARD, BG, 0.35f), cardOpacity)});
        glass.setCornerRadius(dp(22 * ThemeManager.cornerScale(this)));
        glass.setStroke(dp(1), withAlpha(blend(ACCENT, TEXT, 0.30f), 0x66));
        return glass;
    }

    private LinearLayout card(String number, String title, String description, String help) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(surface());
        card.setElevation(dp(ThemeManager.getUiStyle(this) == ThemeManager.STYLE_MIUIX ? 6 : 2));

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(heading, lpMatchWrap());

        TextView badge = new TextView(this);
        int section = SECTION[Math.max(0, Math.min(3, number.charAt(1) - '1'))];
        badge.setText(number);
        badge.setTextSize(11);
        badge.setTypeface(Typeface.MONOSPACE);
        badge.setTextColor(section);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(round(withAlpha(section, 0x26), 10));
        heading.addView(badge, new LinearLayout.LayoutParams(dp(32), dp(24)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(12);
        heading.addView(texts, textsLp);

        TextView label = new TextView(this);
        label.setText(title);
        label.setTextSize(12);
        label.setLetterSpacing(0.18f);
        label.setTextColor(TEXT);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        texts.addView(label);

        return card;
    }

    private void addHelpRow(LinearLayout parent, View view, String title, String help,
                            int topMargin) {
        parent.addView(view, lpMatchWrapTop(topMargin));
    }

    private LinearLayout dialogPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(18), dp(20), dp(18));
        GradientDrawable background;
        if (glassStyle) {
            background = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{withAlpha(CARD, Math.min(245, cardOpacity + 20)),
                            withAlpha(BG, Math.min(245, cardOpacity + 10))});
            background.setStroke(dp(1), withAlpha(blend(ACCENT, TEXT, 0.35f), 0x77));
        } else {
            background = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{CARD, BG});
            background.setStroke(dp(1), withAlpha(ACCENT, 0x55));
        }
        background.setCornerRadius(dp((ThemeManager.getUiStyle(this)
                == ThemeManager.STYLE_MIUIX ? 30 : 22)
                * ThemeManager.cornerScale(this)));
        panel.setBackground(background);
        return panel;
    }

    private void showDialogWindow(Dialog dialog, View content) {
        if (isFinishing() || isDestroyed()) {
            try {
                dialog.dismiss();
            } catch (RuntimeException ignored) {
            }
            return;
        }
        try {
            dialog.setContentView(content);
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
        } catch (WindowManager.BadTokenException | IllegalStateException e) {
            // La actividad se cerró o pasó a segundo plano mientras se
            // preparaba el diálogo (p. ej. al terminar un ZIP en segundo plano).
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
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.7f;
            params.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.92f);
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.CENTER;
            window.setAttributes(params);
            if (glassStyle && glassBlur > 0) {
                try {
                    window.setBackgroundBlurRadius(dp(glassBlur));
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    private void showThemeDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = new TextView(this);
        badge.setText("◐");
        badge.setTextSize(18);
        badge.setTextColor(withAlpha(TEXT, 0xEE));
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(outlined(ACCENT, 20));
        header.addView(badge, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView title = new TextView(this);
        title.setText("TEMA");
        title.setTextSize(16);
        title.setLetterSpacing(0.16f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setTextColor(ACCENT);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = dp(10);
        header.addView(title, titleLp);
        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(22);
        close.setTextColor(MUTED);
        close.setGravity(Gravity.CENTER);
        close.setBackground(panelStroke(10));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
        panel.addView(header);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        int mode = ThemeManager.getMode(this);
        addThemeModeRow(content, "PERSONALIZADO", "Elige el color de cada parte",
                mode == ThemeManager.MODE_CUSTOM, ThemeManager.MODE_CUSTOM, dialog);
        addThemeModeRow(content, "MATERIAL AMOLED", "Negro puro y alto contraste",
                mode == ThemeManager.MODE_AMOLED, ThemeManager.MODE_AMOLED, dialog);
        addThemeModeRow(content, "MATERIAL YOU", "Colores dinámicos del sistema (Android 12+)",
                mode == ThemeManager.MODE_YOU, ThemeManager.MODE_YOU, dialog);
        addThemeModeRow(content, "MATERIAL CLARO", "Interfaz clara para todo el sistema",
                mode == ThemeManager.MODE_LIGHT, ThemeManager.MODE_LIGHT, dialog);
        addThemeModeRow(content, "MATERIAL OSCURO", "Interfaz oscura equilibrada",
                mode == ThemeManager.MODE_DARK, ThemeManager.MODE_DARK, dialog);

        Button randomThemeButton = action(
                "ALEATORIO · COMBINACIÓN INFINITA", false, 0, AMBER);
        randomThemeButton.setOnClickListener(v -> {
            ThemeManager.randomTheme(this);
            dialog.dismiss();
            applyThemeLive();
        });
        content.addView(randomThemeButton, lpMatchWrapTop(dp(10)));

        Button themesButton = action("TEMAS Y FONDOS", false, 0, ACCENT);
        themesButton.setOnClickListener(v -> {
            dialog.dismiss();
            startActivityForResult(new android.content.Intent(
                    this, ThemePresetActivity.class), REQUEST_THEME_PRESET);
        });
        content.addView(themesButton, lpMatchWrapTop(dp(8)));

        Button styleButton = action("ESTILO DE INTERFAZ Y BARRAS", false, 0, ACCENT);
        styleButton.setOnClickListener(v -> {
            dialog.dismiss();
            showUiStyleDialog();
        });
        content.addView(styleButton, lpMatchWrapTop(dp(10)));

        Button optionsButton = action("FONDOS DE LAS OPCIONES", false, 0, ACCENT);
        optionsButton.setOnClickListener(v -> {
            dialog.dismiss();
            showOptionBackgroundsDialog();
        });
        content.addView(optionsButton, lpMatchWrapTop(dp(8)));

        if (mode == ThemeManager.MODE_CUSTOM) {
            TextView label = new TextView(this);
            label.setText("COLORES PERSONALIZADOS");
            label.setTextSize(9);
            label.setLetterSpacing(0.18f);
            label.setTextColor(MUTED);
            label.setPadding(0, dp(14), 0, dp(6));
            content.addView(label);

            LinearLayout colors = new LinearLayout(this);
            colors.setOrientation(LinearLayout.VERTICAL);
            ThemeManager.Palette custom = ThemeManager.custom(this);
            addThemeColorRow(colors, "Fondo", ThemeManager.KEY_BG, custom.bg, dialog);
            addThemeColorRow(colors, "Tarjetas", ThemeManager.KEY_CARD, custom.card, dialog);
            addThemeColorRow(colors, "Borde", ThemeManager.KEY_STROKE, custom.stroke, dialog);
            addThemeColorRow(colors, "Texto", ThemeManager.KEY_TEXT, custom.text, dialog);
            addThemeColorRow(colors, "Texto secundario", ThemeManager.KEY_MUTED, custom.muted, dialog);
            addThemeColorRow(colors, "Acento", ThemeManager.KEY_ACCENT, custom.accent, dialog);
            addThemeColorRow(colors, "Botón verde", ThemeManager.KEY_GREEN, custom.green, dialog);
            addThemeColorRow(colors, "Botón ámbar", ThemeManager.KEY_AMBER, custom.amber, dialog);
            addThemeColorRow(colors, "Botón rojo", ThemeManager.KEY_RED, custom.red, dialog);
            addThemeColorRow(colors, "Sección 01", ThemeManager.KEY_SEC1, custom.section[0], dialog);
            addThemeColorRow(colors, "Sección 02", ThemeManager.KEY_SEC2, custom.section[1], dialog);
            addThemeColorRow(colors, "Sección 03", ThemeManager.KEY_SEC3, custom.section[2], dialog);
            addThemeColorRow(colors, "Sección 04", ThemeManager.KEY_SEC4, custom.section[3], dialog);
            content.addView(colors, lpMatchWrapTop(dp(4)));

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            content.addView(actions, lpMatchWrapTop(dp(10)));
            Button reset = action("RESTABLECER", false, 0, MUTED);
            reset.setOnClickListener(v -> {
                ThemeManager.resetCustom(this);
                dialog.dismiss();
                applyThemeLive();
            });
            actions.addView(reset, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));        }

        TextView cornerLabel = sectionLabel("CONTORNOS");
        content.addView(cornerLabel, lpMatchWrapTop(dp(14)));
        final TextView cornerValue = new TextView(this);
        cornerValue.setText("REDONDEO DE CONTORNOS · " + ThemeManager.getCornerPercent(this) + "%");
        cornerValue.setTextSize(10);
        cornerValue.setTextColor(TEXT);
        content.addView(cornerValue, lpMatchWrapTop(dp(4)));
        final android.widget.SeekBar cornerBar = new android.widget.SeekBar(this);
        cornerBar.setMax(100);
        cornerBar.setMin(1);
        cornerBar.setProgress(ThemeManager.getCornerPercent(this));
        cornerBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        cornerBar.setProgressBackgroundTintList(ColorStateList.valueOf(STROKE));
        content.addView(cornerBar, lpMatchWrapTop(dp(2)));
        cornerBar.setOnSeekBarChangeListener(
                new android.widget.SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(android.widget.SeekBar seekBar, int progress,
                                                  boolean fromUser) {
                        cornerValue.setText("REDONDEO DE CONTORNOS · " + progress + "%");
                    }

                    @Override
                    public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
                    }

                    @Override
                    public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                        ThemeManager.setCornerPercent(MainActivity.this,
                                seekBar.getProgress());
                        dialog.dismiss();
                        applyThemeLive();
                    }
                });
        // Cuatro opciones en una cuadrícula 2x2 de celdas iguales: todas
        // comparten ancho, alto y separación, sin que el nombre más largo
        // desplace al resto. El porcentaje va en una segunda línea centrada.
        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.VERTICAL);
        content.addView(presets, lpMatchWrapTop(dp(6)));
        String[] names = {"CUADRADO", "SUAVE", "REDONDO", "PÍLDORA"};
        String[] percents = {"1%", "25%", "50%", "100%"};
        int[] values = {1, 25, 50, 100};
        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout presetRow = new LinearLayout(this);
            presetRow.setOrientation(LinearLayout.HORIZONTAL);
            presetRow.setBaselineAligned(false);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            if (rowIndex > 0) rowLp.topMargin = dp(6);
            presets.addView(presetRow, rowLp);
            for (int col = 0; col < 2; col++) {
                final int index = rowIndex * 2 + col;
                final int value = values[index];
                Button preset = action(names[index] + "\n" + percents[index], false, 0, ACCENT);
                preset.setTextSize(9);
                preset.setLineSpacing(0f, 1.05f);
                preset.setGravity(Gravity.CENTER);
                preset.setOnClickListener(v -> {
                    ThemeManager.setCornerPercent(this, value);
                    dialog.dismiss();
                    applyThemeLive();
                });
                LinearLayout.LayoutParams presetLp = new LinearLayout.LayoutParams(
                        0, dp(52), 1f);
                if (col > 0) presetLp.leftMargin = dp(6);
                presetRow.addView(preset, presetLp);
            }
        }

        ScrollView themeScroll = new ScrollView(this);
        themeScroll.addView(content);
        LinearLayout.LayoutParams themeScrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(470));
        themeScrollLp.topMargin = dp(6);
        panel.addView(themeScroll, themeScrollLp);

        Button closeButton = action("CERRAR", true, ACCENT, contrastText(ACCENT));
        closeButton.setOnClickListener(v -> dialog.dismiss());
        panel.addView(closeButton, lpMatchWrapTop(dp(12)));
        showDialogWindow(dialog, panel);
    }

    private void addThemeModeRow(LinearLayout parent, String name, String description,
                                 boolean selected, int mode, Dialog dialog) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setBackground(selected ? roundStroke(withAlpha(ACCENT, 0x22), 14, ACCENT)
                : roundStroke(CARD, 14, STROKE));
        LinearLayout.LayoutParams lp = lpMatchWrapTop(dp(6));
        parent.addView(row, lp);
        TextView title = new TextView(this);
        title.setText((selected ? "● " : "○ ") + name);
        title.setTextSize(12);
        title.setLetterSpacing(0.08f);
        title.setTextColor(selected ? ACCENT : TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        row.addView(title);
        TextView desc = new TextView(this);
        desc.setText(description);
        desc.setTextSize(10);
        desc.setTextColor(MUTED);
        row.addView(desc);
        row.setOnClickListener(v -> {
            ThemeManager.setMode(this, mode);
            dialog.dismiss();
            applyThemeLive();
        });
    }

    private void addThemeColorRow(LinearLayout parent, String name, String key, int color,
                                  Dialog parentDialog) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(roundStroke(CARD, 12, STROKE));
        TextView label = new TextView(this);
        label.setText(name);
        label.setTextSize(11);
        label.setTextColor(TEXT);
        row.addView(label, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        View swatch = new View(this);
        swatch.setBackground(outlined(color, 8));
        row.addView(swatch, new LinearLayout.LayoutParams(dp(26), dp(26)));
        parent.addView(row, lpMatchWrapTop(dp(6)));
        row.setOnClickListener(v -> pickColor(name, color, chosen -> {
            ThemeManager.setCustom(this, key, chosen);
            ThemeManager.setMode(this, ThemeManager.MODE_CUSTOM);
            if (parentDialog != null) parentDialog.dismiss();
            applyThemeLive();
        }));
    }

    private void pickColor(String name, int initial, java.util.function.IntConsumer onApply) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        TextView title = new TextView(this);
        title.setText("COLOR · " + name.toUpperCase(java.util.Locale.US));
        title.setTextSize(13);
        title.setLetterSpacing(0.1f);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        View preview = new View(this);
        final int[] rgb = {Color.red(initial), Color.green(initial), Color.blue(initial)};
        preview.setBackground(outlined(initial, 14));
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        previewLp.topMargin = dp(12);
        panel.addView(preview, previewLp);

        TextView hex = new TextView(this);
        hex.setTextSize(11);
        hex.setTypeface(Typeface.MONOSPACE);
        hex.setTextColor(MUTED);
        hex.setPadding(0, dp(6), 0, 0);
        panel.addView(hex);

        Runnable update = () -> {
            int color = Color.rgb(rgb[0], rgb[1], rgb[2]);
            preview.setBackground(outlined(color, 14));
            hex.setText(String.format(java.util.Locale.US, "#%02X%02X%02X",
                    rgb[0], rgb[1], rgb[2]));
        };

        final android.widget.SeekBar[] bars = new android.widget.SeekBar[3];
        String[] labels = {"R", "G", "B"};
        for (int i = 0; i < 3; i++) {
            LinearLayout sliderRow = new LinearLayout(this);
            sliderRow.setOrientation(LinearLayout.HORIZONTAL);
            sliderRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = new TextView(this);
            label.setText(labels[i]);
            label.setTextSize(11);
            label.setTypeface(Typeface.MONOSPACE);
            label.setTextColor(MUTED);
            sliderRow.addView(label, new LinearLayout.LayoutParams(dp(22),
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            android.widget.SeekBar bar = new android.widget.SeekBar(this);
            bar.setMax(255);
            bar.setProgress(rgb[i]);
            bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(STROKE));
            final int channel = i;
            bars[i] = bar;
            bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(android.widget.SeekBar seekBar, int progress,
                                              boolean fromUser) {
                    rgb[channel] = progress;
                    update.run();
                }

                @Override
                public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                }
            });
            sliderRow.addView(bar, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            panel.addView(sliderRow, lpMatchWrapTop(dp(4)));
        }
        update.run();

        LinearLayout swatches = new LinearLayout(this);
        swatches.setOrientation(LinearLayout.VERTICAL);
        LinearLayout currentRow = null;
        for (int i = 0; i < ThemeManager.SWATCHES.length; i++) {
            if (i % 6 == 0) {
                currentRow = new LinearLayout(this);
                currentRow.setOrientation(LinearLayout.HORIZONTAL);
                swatches.addView(currentRow, lpMatchWrapTop(dp(6)));
            }
            final int color = ThemeManager.SWATCHES[i];
            View swatch = new View(this);
            swatch.setBackground(outlined(color, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(30), 1f);
            lp.rightMargin = dp(4);
            swatch.setOnClickListener(v -> {
                rgb[0] = Color.red(color);
                rgb[1] = Color.green(color);
                rgb[2] = Color.blue(color);
                update.run();
                for (int c = 0; c < 3; c++) {
                    if (bars[c] != null) bars[c].setProgress(rgb[c]);
                }
            });
            if (currentRow != null) currentRow.addView(swatch, lp);
        }
        panel.addView(swatches, lpMatchWrapTop(dp(8)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(actions, lpMatchWrapTop(dp(12)));
        Button cancel = action("CANCELAR", false, 0, MUTED);
        cancel.setOnClickListener(v -> dialog.dismiss());
        actions.addView(cancel, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button apply = action("APLICAR", true, ACCENT, contrastText(ACCENT));
        apply.setOnClickListener(v -> {
            int color = Color.rgb(rgb[0], rgb[1], rgb[2]);
            onApply.accept(color);
            dialog.dismiss();
        });
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        applyLp.leftMargin = dp(8);
        actions.addView(apply, applyLp);

        showDialogWindow(dialog, panel);
    }

    private void showUiStyleDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("ESTILO DE INTERFAZ");
        title.setTextSize(14);
        title.setLetterSpacing(0.12f);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        header.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(22);
        close.setTextColor(MUTED);
        close.setGravity(Gravity.CENTER);
        close.setBackground(panelStroke(10));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
        panel.addView(header);

        final int[] style = {ThemeManager.getUiStyle(this)};
        TextView styleLabel = sectionLabel("ESTILO VISUAL");
        panel.addView(styleLabel, lpMatchWrapTop(dp(6)));
        LinearLayout styleRow = new LinearLayout(this);
        styleRow.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(styleRow, lpMatchWrapTop(dp(6)));
        TextView m3Chip = new TextView(this);
        TextView glassChip = new TextView(this);
        TextView miuixChip = new TextView(this);
        final Runnable refreshStyle = () -> {
            boolean m3 = style[0] == ThemeManager.STYLE_M3;
            boolean glass = style[0] == ThemeManager.STYLE_GLASS;
            boolean miuix = style[0] == ThemeManager.STYLE_MIUIX;
            m3Chip.setText((m3 ? "● " : "○ ") + "MATERIAL 3");
            m3Chip.setTextColor(m3 ? contrastText(ACCENT) : ACCENT);
            m3Chip.setBackground(m3 ? selectedOption(12) : panelStroke(12));
            glassChip.setText((glass ? "● " : "○ ") + "LIQUID GLASS");
            glassChip.setTextColor(glass ? contrastText(ACCENT) : ACCENT);
            glassChip.setBackground(glass ? selectedOption(12) : panelStroke(12));
            miuixChip.setText((miuix ? "● " : "○ ") + "MIUIX");
            miuixChip.setTextColor(miuix ? contrastText(ACCENT) : ACCENT);
            miuixChip.setBackground(miuix ? selectedOption(12) : panelStroke(12));
        };
        for (int i = 0; i < 3; i++) {
            TextView chip = i == 0 ? m3Chip : i == 1 ? glassChip : miuixChip;
            chip.setTextSize(10);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(6), dp(10), dp(6), dp(10));
            final int value = i;
            chip.setOnClickListener(v -> {
                style[0] = value;
                refreshStyle.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            styleRow.addView(chip, lp);
        }
        refreshStyle.run();
        TextView styleDesc = new TextView(this);
        styleDesc.setText("Liquid Glass: tarjetas translúcidas y fondo desenfocado. "
                + "MIUIX: esquinas muy redondeadas y sombras suaves. Material 3: opaco.");
        styleDesc.setTextSize(9);
        styleDesc.setTextColor(MUTED);
        styleDesc.setPadding(0, dp(6), 0, 0);
        panel.addView(styleDesc);

        int initialOpacity = Math.max(30, Math.round(
                ThemeManager.getCardOpacity(this) * 100f / 255f));
        final int[] opacity = {initialOpacity};
        TextView opacityLabel = sectionLabel("OPACIDAD DE TARJETAS · " + initialOpacity + "%");
        panel.addView(opacityLabel, lpMatchWrapTop(dp(12)));
        android.widget.SeekBar opacityBar = new android.widget.SeekBar(this);
        opacityBar.setMax(100);
        opacityBar.setProgress(initialOpacity);
        opacityBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        opacityBar.setProgressBackgroundTintList(ColorStateList.valueOf(STROKE));
        opacityBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int value,
                                          boolean fromUser) {
                opacity[0] = Math.max(30, value);
                opacityLabel.setText("OPACIDAD DE TARJETAS · " + opacity[0] + "%");
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        panel.addView(opacityBar, lpMatchWrapTop(dp(4)));

        final int[] blur = {ThemeManager.getGlassBlur(this)};
        TextView blurLabel = sectionLabel("DESENFOQUE DE FONDO · " + blur[0]);
        panel.addView(blurLabel, lpMatchWrapTop(dp(10)));
        android.widget.SeekBar blurBar = new android.widget.SeekBar(this);
        blurBar.setMax(30);
        blurBar.setProgress(blur[0]);
        blurBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        blurBar.setProgressBackgroundTintList(ColorStateList.valueOf(STROKE));
        blurBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int value,
                                          boolean fromUser) {
                blur[0] = value;
                blurLabel.setText("DESENFOQUE DE FONDO · " + value);
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        panel.addView(blurBar, lpMatchWrapTop(dp(4)));

        final int[] bottom = {ThemeManager.getBottomStyle(this)};
        TextView bottomLabel = sectionLabel("BARRA DE NAVEGACIÓN INFERIOR");
        panel.addView(bottomLabel, lpMatchWrapTop(dp(12)));
        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(bottomRow, lpMatchWrapTop(dp(6)));
        String[] bottoms = {"CRISTAL", "SÓLIDA", "MÍNIMA"};
        TextView[] chips = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int value = i;
            TextView chip = new TextView(this);
            chip.setText(bottoms[i]);
            chip.setTextSize(10);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(6), dp(10), dp(6), dp(10));
            chips[i] = chip;
            chip.setOnClickListener(v -> {
                bottom[0] = value;
                for (int j = 0; j < 3; j++) {
                    boolean selected = j == value;
                    chips[j].setTextColor(selected ? contrastText(ACCENT) : ACCENT);
                    chips[j].setBackground(selected ? selectedOption(12)
                            : panelStroke(12));
                }
            });
            boolean selected = i == bottom[0];
            chip.setTextColor(selected ? contrastText(ACCENT) : ACCENT);
            chip.setBackground(selected ? selectedOption(12)
                    : panelStroke(12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            bottomRow.addView(chip, lp);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(actions, lpMatchWrapTop(dp(14)));
        Button cancel = action("CANCELAR", false, 0, MUTED);
        cancel.setOnClickListener(v -> dialog.dismiss());
        actions.addView(cancel, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button apply = action("APLICAR", true, ACCENT, contrastText(ACCENT));
        apply.setOnClickListener(v -> {
            ThemeManager.setUiStyle(this, style[0]);
            ThemeManager.setCardOpacity(this, Math.round(opacity[0] * 255f / 100f));
            ThemeManager.setGlassBlur(this, blur[0]);
            ThemeManager.setBottomStyle(this, bottom[0]);
            dialog.dismiss();
            applyThemeLive();
        });
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        applyLp.leftMargin = dp(8);
        actions.addView(apply, applyLp);

        showDialogWindow(dialog, panel);
    }

    private TextView sectionLabel(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(9);
        label.setLetterSpacing(0.12f);
        label.setTextColor(MUTED);
        return label;
    }

    private void addStyleChoiceRow(LinearLayout parent, String name, String description,
                                   boolean selected, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setBackground(selected ? roundStroke(withAlpha(ACCENT, 0x22), 12, ACCENT)
                : roundStroke(CARD, 12, STROKE));
        parent.addView(row, lpMatchWrapTop(dp(6)));
        TextView title = new TextView(this);
        title.setText((selected ? "● " : "○ ") + name);
        title.setTextSize(12);
        title.setTextColor(selected ? ACCENT : TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        row.addView(title);
        TextView desc = new TextView(this);
        desc.setText(description);
        desc.setTextSize(10);
        desc.setTextColor(MUTED);
        row.addView(desc);
        row.setOnClickListener(v -> {
            action.run();
            row.setBackground(roundStroke(withAlpha(ACCENT, 0x22), 12, ACCENT));
            title.setText("● " + name);
            title.setTextColor(ACCENT);
        });
    }

    private String optionModeName(int mode) {
        switch (mode) {
            case ThemeManager.OPTION_SOLID:
                return "SÓLIDO";
            case ThemeManager.OPTION_GRADIENT:
                return "DEGRADADO";
            case ThemeManager.OPTION_TRANSPARENT:
                return "SIN FONDO";
            case ThemeManager.OPTION_OUTLINE:
            default:
                return "CONTORNO";
        }
    }

    private void showOptionBackgroundsDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("FONDOS DE LAS OPCIONES");
        title.setTextSize(13);
        title.setLetterSpacing(0.1f);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        header.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(22);
        close.setTextColor(MUTED);
        close.setGravity(Gravity.CENTER);
        close.setBackground(panelStroke(10));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
        panel.addView(header);

        int globalMode = ThemeManager.optionStyle(this, "global").mode;
        panel.addView(sectionLabel("ESTILO GLOBAL · " + optionModeName(globalMode)),
                lpMatchWrapTop(dp(8)));
        LinearLayout globalRow = new LinearLayout(this);
        globalRow.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(globalRow, lpMatchWrapTop(dp(6)));
        String[] modeNames = {"SÓLIDO", "DEGRAD.", "CONTORNO", "SIN FONDO"};
        for (int i = 0; i < 4; i++) {
            final int value = i;
            TextView chip = new TextView(this);
            chip.setText(modeNames[i]);
            chip.setTextSize(9);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(4), dp(10), dp(4), dp(10));
            boolean selected = i == globalMode;
            chip.setTextColor(selected ? contrastText(ACCENT) : ACCENT);
            chip.setBackground(selected ? selectedOption(10) : panelStroke(10));
            chip.setOnClickListener(v -> {
                ThemeManager.setGlobalOptionMode(this, value);
                dialog.dismiss();
                applyThemeLive();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(4);
            globalRow.addView(chip, lp);
        }

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (String[] option : ThemeManager.OPTIONS) {
            String key = option[0];
            String label = option[1];
            ThemeManager.OptionStyle style = ThemeManager.optionStyle(this, key);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(9), dp(12), dp(9));
            row.setBackground(panelStroke(12));
            TextView name = new TextView(this);
            name.setText(label);
            name.setTextSize(10);
            name.setTextColor(TEXT);
            row.addView(name, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView state = new TextView(this);
            state.setText(optionModeName(style.mode));
            state.setTextSize(8);
            state.setTextColor(MUTED);
            row.addView(state);
            View swatch = new View(this);
            swatch.setBackground(outlined(style.custom ? style.color1 : ACCENT, 8));
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(20), dp(20));
            swLp.leftMargin = dp(8);
            row.addView(swatch, swLp);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                showOptionStyleDialog(key, label);
            });
            list.addView(row, lpMatchWrapTop(dp(5)));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(380));
        scrollLp.topMargin = dp(8);
        panel.addView(scroll, scrollLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(actions, lpMatchWrapTop(dp(10)));
        Button reset = action("RESTABLECER TODO", false, 0, MUTED);
        reset.setOnClickListener(v -> {
            ThemeManager.clearOptionOverrides(this);
            dialog.dismiss();
            applyThemeLive();
        });
        actions.addView(reset, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button closeButton = action("CERRAR", true, ACCENT, contrastText(ACCENT));
        closeButton.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        closeLp.leftMargin = dp(8);
        actions.addView(closeButton, closeLp);

        showDialogWindow(dialog, panel);
    }

    private void showOptionStyleDialog(String key, String label) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        TextView title = new TextView(this);
        title.setText(label.toUpperCase(java.util.Locale.US));
        title.setTextSize(13);
        title.setLetterSpacing(0.1f);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        ThemeManager.OptionStyle style = ThemeManager.optionStyle(this, key);
        final int[] mode = {style.mode};
        final int[] c1 = {style.custom ? style.color1 : ACCENT};
        final int[] c2 = {style.custom ? style.color2 : GREEN};
        final int[] stroke = {style.custom ? style.stroke : ACCENT};
        final boolean[] outline = {style.outline};

        TextView[] chips = new TextView[4];
        String[] modeNames = {"SÓLIDO", "DEGRAD.", "CONTORNO", "SIN FONDO"};
        final Runnable refresh = () -> {
            for (int i = 0; i < 4; i++) {
                boolean selected = mode[0] == i;
                chips[i].setTextColor(selected ? contrastText(ACCENT) : ACCENT);
                chips[i].setBackground(selected ? selectedOption(10) : panelStroke(10));
            }
        };
        LinearLayout styleRow = new LinearLayout(this);
        styleRow.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(styleRow, lpMatchWrapTop(dp(8)));
        for (int i = 0; i < 4; i++) {
            final int value = i;
            TextView chip = new TextView(this);
            chip.setText(modeNames[i]);
            chip.setTextSize(9);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(4), dp(10), dp(4), dp(10));
            chip.setOnClickListener(v -> {
                mode[0] = value;
                refresh.run();
            });
            chips[i] = chip;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(4);
            styleRow.addView(chip, lp);
        }
        refresh.run();

        Switch outlineSwitch = new Switch(this);
        outlineSwitch.setText("Contorno en sólido/degradado");
        outlineSwitch.setTextSize(11);
        outlineSwitch.setTextColor(MUTED);
        outlineSwitch.setChecked(outline[0]);
        outlineSwitch.setOnCheckedChangeListener((buttonView, checked) -> outline[0] = checked);
        panel.addView(outlineSwitch, lpMatchWrapTop(dp(8)));

        final View[] swatches = new View[3];
        String[] colorNames = {"Color principal", "Color secundario", "Borde"};
        final int[][] colors = {c1, c2, stroke};
        final int[] fields = {ThemeManager.COLOR_1, ThemeManager.COLOR_2,
                ThemeManager.COLOR_BORDER};
        final Runnable refreshSwatches = () -> {
            for (int i = 0; i < 3; i++) {
                if (swatches[i] != null) {
                    swatches[i].setBackground(outlined(colors[i][0], 8));
                }
            }
        };
        for (int i = 0; i < 3; i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(panelStroke(12));
            TextView name = new TextView(this);
            name.setText(colorNames[i]);
            name.setTextSize(10);
            name.setTextColor(TEXT);
            row.addView(name, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            View swatch = new View(this);
            swatches[i] = swatch;
            row.addView(swatch, new LinearLayout.LayoutParams(dp(24), dp(24)));
            row.setOnClickListener(v -> pickColor(colorNames[index], colors[index][0],
                    chosen -> {
                        colors[index][0] = chosen;
                        refreshSwatches.run();
                    }));
            panel.addView(row, lpMatchWrapTop(dp(5)));
        }
        refreshSwatches.run();

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(actions, lpMatchWrapTop(dp(12)));
        Button cancel = action("CANCELAR", false, 0, MUTED);
        cancel.setOnClickListener(v -> dialog.dismiss());
        actions.addView(cancel, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button apply = action("APLICAR", true, ACCENT, contrastText(ACCENT));
        apply.setOnClickListener(v -> {
            ThemeManager.setOptionMode(this, key, mode[0]);
            ThemeManager.setOptionColor(this, key, ThemeManager.COLOR_1, c1[0]);
            ThemeManager.setOptionColor(this, key, ThemeManager.COLOR_2, c2[0]);
            ThemeManager.setOptionColor(this, key, ThemeManager.COLOR_BORDER, stroke[0]);
            ThemeManager.setOptionOutline(this, key, outline[0]);
            dialog.dismiss();
            applyThemeLive();
        });
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        applyLp.leftMargin = dp(8);
        actions.addView(apply, applyLp);

        showDialogWindow(dialog, panel);
    }

    private void showHelp(String title, String message) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout panel = dialogPanel();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(this);
        badge.setText("i");
        badge.setTextSize(16);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextColor(contrastText(ACCENT));
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(outlined(ACCENT, 20));
        header.addView(badge, new LinearLayout.LayoutParams(dp(34), dp(34)));

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(14);
        heading.setLetterSpacing(0.1f);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        heading.setTextColor(ACCENT);
        LinearLayout.LayoutParams headingLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        headingLp.leftMargin = dp(10);
        header.addView(heading, headingLp);

        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(22);
        close.setTextColor(MUTED);
        close.setGravity(Gravity.CENTER);
        close.setBackground(panelStroke(10));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
        panel.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(withAlpha(ACCENT, 0x44));
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        dividerLp.topMargin = dp(12);
        panel.addView(divider, dividerLp);

        TextView body = new TextView(this);
        body.setText(message);
        body.setTextSize(12);
        body.setTextColor(TEXT);
        body.setLineSpacing(dp(2), 1f);
        body.setTextIsSelectable(true);
        body.setPadding(0, dp(12), 0, dp(4));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        scrollLp.topMargin = dp(4);
        panel.addView(scroll, scrollLp);
        scroll.post(() -> {
            int maxHeight = dp(360);
            if (body.getHeight() > maxHeight) {
                ViewGroup.LayoutParams params = scroll.getLayoutParams();
                params.height = maxHeight;
                scroll.setLayoutParams(params);
            }
        });

        Button ok = action("ENTENDIDO", true, ACCENT, contrastText(ACCENT));
        ok.setOnClickListener(v -> dialog.dismiss());
        panel.addView(ok, lpMatchWrapTop(dp(14)));

        showDialogWindow(dialog, panel);
    }

    private String optionKeyFor(String label) {
        String text = label == null ? "" : label.toUpperCase(java.util.Locale.US);
        if (text.contains("ELEGIR VÍDEO")) return "pick";
        if (text.contains("REPETIR")) return "loop";
        if (text.contains("GENERAR MP4")) return "export";
        if (text.contains("GENERAR STICKER")) return "export";
        if (text.contains("PROBAR AUDIO")) return "play";
        if (text.contains("VIDEO CON AUDIO")) return "videoaudio";
        if (text.contains("AÑADIR STICKER")) return "addsticker";
        if (text.contains("PACK DE IMÁGENES")) return "addimage";
        if (text.contains("PACK DE VÍDEO")) return "addmotion";
        if (text.contains("PACK DE MOVIMIENTO")) return "addmotion";
        if (text.contains("IMAGEN PARA COMPARTIR")) return "shareimage";
        if (text.contains("MOVIMIENTO PARA COMPARTIR")) return "sharemotion";
        if (text.contains("ENVIAR PACK")) return "send";
        if (text.contains("DURACIÓN")) return "duration";
        if (text.contains("FOTOGRAMA")) return "modeframe";
        if (text.contains("VÍDEO")) return "modevideo";
        if (text.contains("TEMA")) return "theme";
        return "action";
    }

    private Button action(String label, boolean filled, int fillColor, int textColor) {
        return action(optionKeyFor(label), label, filled, fillColor, textColor);
    }

    private Button action(String optionKey, String label, boolean filled, int fillColor,
                          int textColor) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(12);
        button.setLetterSpacing(0.1f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        int callerColor = filled ? fillColor : textColor;
        ThemeManager.OptionStyle style = ThemeManager.optionStyle(this, optionKey);
        int mode = style.mode;
        int c1 = style.custom ? style.color1 : callerColor;
        int c2 = style.custom ? style.color2 : blend(callerColor, BG, 0.35f);
        int stroke = style.custom ? style.stroke : callerColor;
        GradientDrawable shape = null;
        boolean miuix = ThemeManager.getUiStyle(this) == ThemeManager.STYLE_MIUIX;
        float radius = miuix ? 24 : 14;
        int textColorFinal;
        int contour = style.outline ? stroke
                : withAlpha(blend(c1, TEXT, 0.35f), 0x66);
        if (mode == ThemeManager.OPTION_SOLID) {
            shape = round(c1, radius);
            textColorFinal = contrastText(c1);
            shape.setStroke(dp(1.5f), contour);
        } else if (mode == ThemeManager.OPTION_GRADIENT) {
            shape = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{c1, c2});
            shape.setCornerRadius(dp(radius * ThemeManager.cornerScale(this)));
            textColorFinal = contrastText(c1);
            shape.setStroke(dp(1.5f), contour);
        } else if (mode == ThemeManager.OPTION_TRANSPARENT) {
            shape = round(0x00000000, radius);
            shape.setStroke(dp(1.5f), contour);
            textColorFinal = c1;
        } else {
            shape = miuix ? round(withAlpha(c1, 0x18), radius)
                    : round(0x00000000, radius);
            shape.setStroke(dp(miuix ? 1f : 1.5f), stroke);
            textColorFinal = c1;
        }
        button.setTextColor(textColorFinal);
        button.setPadding(dp(14), dp(10), dp(14), dp(10));
        button.setMinHeight(dp(46));
        button.setStateListAnimator(null);
        int rippleColor = withAlpha(textColorFinal, 0x33);
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(rippleColor),
                shape, null);
        button.setBackground(ripple);
        return button;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int color, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp * ThemeManager.cornerScale(this)));
        return drawable;
    }

    private GradientDrawable roundStroke(int color, float radiusDp, int strokeColor) {
        GradientDrawable drawable = round(color, radiusDp);
        drawable.setStroke(dp(1), strokeColor);
        return drawable;
    }

    /** Opción seleccionada: relleno + contorno visible que sigue al tema. */
    private GradientDrawable selectedOption(float radiusDp) {
        return roundStroke(ACCENT, radiusDp,
                withAlpha(blend(ACCENT, TEXT, 0.30f), 0xCC));
    }

    /** Cualquier superficie/opción con contorno derivado del tema. */
    private GradientDrawable outlined(int fillColor, float radiusDp) {
        return roundStroke(fillColor, radiusDp,
                withAlpha(blend(fillColor, TEXT, 0.35f), 0xAA));
    }

    private static double luminance(int color) {
        double r = Color.red(color) / 255.0;
        double g = Color.green(color) / 255.0;
        double b = Color.blue(color) / 255.0;
        r = r <= 0.03928 ? r / 12.92 : Math.pow((r + 0.055) / 1.055, 2.4);
        g = g <= 0.03928 ? g / 12.92 : Math.pow((g + 0.055) / 1.055, 2.4);
        b = b <= 0.03928 ? b / 12.92 : Math.pow((b + 0.055) / 1.055, 2.4);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static int contrastText(int background) {
        return luminance(background) > 0.5 ? 0xFF07131B : 0xFFFFFFFF;
    }

    private GradientDrawable roundStroke(int color, float radiusDp, int strokeColor,
                                         float widthDp) {
        GradientDrawable drawable = round(color, radiusDp);
        drawable.setStroke(dp(widthDp), strokeColor);
        return drawable;
    }

    private static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    private static int blend(int from, int to, float amount) {
        int a = (int) (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * amount);
        int r = (int) (Color.red(from) + (Color.red(to) - Color.red(from)) * amount);
        int g = (int) (Color.green(from) + (Color.green(to) - Color.green(from)) * amount);
        int b = (int) (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount);
        return Color.argb(a, r, g, b);
    }

    private LinearLayout.LayoutParams lpMatchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams lpMatchWrapTop(int topMargin) {
        LinearLayout.LayoutParams lp = lpMatchWrap();
        lp.topMargin = topMargin;
        return lp;
    }

    // --------------------------------------------------------------- estado

    private void updateUi() {
        boolean ready = exportedFile != null && exportedFile.isFile();
        boolean hasVideo = selectedVideo != null && sourceDurationMs > 0;
        boolean hasFrames = hasVideo && !frames.isEmpty();
        if (selectedVideo == null) {
            sourceInfo.setText("SIN ARCHIVO\n—");
        }
        exportButton.setEnabled(selectedVideo != null && !exporting);
        playButton.setEnabled(ready && !exporting);
        addPackButton.setEnabled(hasFrames && !exporting);
        if (createImageShareButton != null) {
            createImageShareButton.setEnabled(hasFrames && !exporting);
        }
        if (createMotionShareButton != null) {
            createMotionShareButton.setEnabled(hasVideo && !exporting);
        }
        if (createMotionAudioShareButton != null) {
            createMotionAudioShareButton.setEnabled(hasVideo && !exporting);
        }
        sendChatButton.setEnabled((hasVideo || ready) && !exporting);
        animatedButton.setEnabled(hasVideo && !exporting);
        if (addStickerButton != null) {
            addStickerButton.setEnabled(selectedVideo != null && !frames.isEmpty() && !exporting);
        }
        exportButton.setAlpha(exportButton.isEnabled() ? 1f : 0.3f);
        playButton.setAlpha(playButton.isEnabled() ? 1f : 0.3f);
        addPackButton.setAlpha(addPackButton.isEnabled() ? 1f : 0.3f);
        if (createImageShareButton != null) {
            createImageShareButton.setAlpha(createImageShareButton.isEnabled() ? 1f : 0.3f);
        }
        if (createMotionShareButton != null) {
            createMotionShareButton.setAlpha(createMotionShareButton.isEnabled() ? 1f : 0.3f);
        }
        if (createMotionAudioShareButton != null) {
            createMotionAudioShareButton.setAlpha(
                    createMotionAudioShareButton.isEnabled() ? 1f : 0.3f);
        }
        sendChatButton.setAlpha(sendChatButton.isEnabled() ? 1f : 0.3f);
        animatedButton.setAlpha(animatedButton.isEnabled() ? 1f : 0.3f);
        if (addStickerButton != null) {
            addStickerButton.setAlpha(addStickerButton.isEnabled() ? 1f : 0.3f);
        }
        previewCaption.setText(ready ? "PORTADA DEL STICKER · " + formatSize(exportedFile.length())
                : "PORTADA DEL STICKER");
        if (ready) updatePreview();
    }

    private String whatsAppPackage() {
        java.util.List<String> packages = whatsAppPackages();
        return packages.isEmpty() ? null : packages.get(0);
    }

    private java.util.List<String> whatsAppPackages() {
        java.util.List<String> packages = new ArrayList<>();
        PackageManager pm = getPackageManager();
        if (pm.getLaunchIntentForPackage("com.whatsapp") != null) {
            packages.add("com.whatsapp");
        }
        if (pm.getLaunchIntentForPackage("com.whatsapp.w4b") != null) {
            packages.add("com.whatsapp.w4b");
        }
        return packages;
    }

    private void updatePreview() {
        if (exportedFile == null || !exportedFile.isFile()) {
            preview.setScaleType(ImageView.ScaleType.CENTER);
            preview.setImageResource(android.R.drawable.ic_menu_gallery);
            preview.setColorFilter(withAlpha(MUTED, 0x88));
            previewPath = null;
            return;
        }
        final String path = exportedFile.getAbsolutePath();
        if (path.equals(previewPath)) return;
        previewPath = path;
        new Thread(() -> {
            Bitmap bitmap = null;
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(path);
                bitmap = retriever.getFrameAtTime(400_000,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            } catch (Exception e) {
                Log.w(TAG, "no se pudo extraer la portada", e);
            } finally {
                try {
                    retriever.release();
                } catch (Exception ignored) {
                }
            }
            final Bitmap result = bitmap;
            runOnUiThread(() -> {
                if (result != null) {
                    preview.clearColorFilter();
                    preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    preview.setImageBitmap(result);
                }
            });
        }, "preview").start();
    }

    // -------------------------------------------------------------- acciones

    private void pickVideo() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_THEME_PRESET) {
            if (resultCode == RESULT_OK) applyThemeLive();
            return;
        }

        if (requestCode == REQUEST_SAVE_DOCUMENT) {
            final File source = pendingSaveFile;
            pendingSaveFile = null;
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                Toast.makeText(this, "Guardado cancelado", Toast.LENGTH_SHORT).show();
                return;
            }
            if (source == null || !source.isFile() || source.length() <= 0) {
                Toast.makeText(this, "El archivo original ya no existe",
                        Toast.LENGTH_LONG).show();
                return;
            }
            saveCopyToUri(source, data.getData());
            return;
        }

        if (requestCode == PICK_STICKER_FILE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                importUnknownFile(data.getData());
            }
            return;
        }

        if (requestCode == REQUEST_ADD_PACK) {
            trace("resultado pack: code=" + resultCode + " data="
                    + (data == null ? "null" : data.getExtras()));
            if (data != null && data.getExtras() != null) {
                for (String key : data.getExtras().keySet()) {
                    trace("  extra " + key + " = " + data.getExtras().get(key));
                }
            }
            final String packId = pendingPackId;
            final String pkg = pendingPackPackage;
            final String validationError = data != null
                    && data.hasExtra("validation_error")
                    ? data.getStringExtra("validation_error") : null;
            if (validationError != null) {
                setStatus("WHATSAPP RECHAZÓ EL PACK\n" + validationError);
                pendingPackAnimated = false;
                MediaTrace.log(this, "PACK-ADD-RESULT", "rejected id=" + packId
                        + " error=" + validationError);
                return;
            }
            setStatus("COMPROBANDO INCORPORACIÓN…\nConsultando el provider público "
                    + "de WhatsApp para «" + packId + "».");
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                int state = WhatsAppStickerApi.queryWhitelist(this, pkg, packId);
                String targetLabel = pkg != null && pkg.endsWith(".w4b")
                        ? "WhatsApp Business" : "WhatsApp";
                if (state == WhatsAppStickerApi.WHITELIST_ADDED) {
                    setStatus("PACK AÑADIDO Y VERIFICADO\n" + targetLabel
                            + " confirma el pack mediante su provider público.\n"
                            + (pendingPackAnimated
                            ? "Es un pack de stickers ANIMADOS (sin audio)."
                            : "Es un pack WebP de imágenes (sin audio)."));
                } else if (state == WhatsAppStickerApi.WHITELIST_NOT_ADDED) {
                    setStatus("PACK NO CONFIRMADO\n" + targetLabel
                            + " responde que el pack no está añadido.\n"
                            + (resultCode == RESULT_OK
                            ? "Vuelve a intentarlo y pulsa AÑADIR en WhatsApp."
                            : "La operación se canceló en WhatsApp."));
                } else {
                    setStatus("SIN VERIFICACIÓN PÚBLICA\n" + targetLabel
                            + " no expone el provider de whitelist en esta versión.\n"
                            + "Comprueba el pack en la bandeja de stickers de WhatsApp; "
                            + "la app no declara éxito sin confirmación.");
                }
                MediaTrace.log(this, "PACK-ADD-RESULT", "id=" + packId + " target="
                        + pkg + " resultCode=" + resultCode + " whitelist=" + state);
                pendingPackAnimated = false;
                pendingPackId = null;
                pendingPackPackage = null;
            }, 1600);
            return;
        }

        if (requestCode != PICK_VIDEO || resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;

        // Si el usuario elige un vídeo a mano, dejamos el modo de pruebas:
        // sus exportaciones deben publicarse en la galería y guardarse.
        testMode = false;
        autoPack = false;
        autoAnimated = false;

        useVideoAsSource(uri);
    }

    private void useVideoAsSource(Uri uri) {
        if (uri == null) return;
        testMode = false;
        autoPack = false;
        autoAnimated = false;
        selectedVideo = uri;
        exportedFile = null;
        publishedUri = null;
        lastExportedMp4s.clear();
        sourceDurationMs = 0;
        fragmentStartMs = 0;
        fragmentEndMs = 0;
        frameCrops.clear();
        videoCrop = CropSettings.center();
        entregVideoUri = null;
        previewPath = null;
        preview.setImageDrawable(null);
        clearFrames();
        updateMotionCards();
        updateEntregPlayer();
        extractFrames(uri);
        try {
            getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        prefs.edit().putString(PREF_VIDEO, uri.toString())
                .remove(PREF_EXPORTED).remove(PREF_PUBLISHED).apply();
        updateUi();
        probeSource(uri);
        setStatus("FUENTE CARGADA\n" + displayName(uri) + "\nLeyendo metadatos…");
    }

    private void openOriginalVideo() {
        if (selectedVideo == null) {
            Toast.makeText(this, "Elige primero un vídeo", Toast.LENGTH_LONG).show();
            return;
        }
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(selectedVideo, "video/*");
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            Intent chooser = Intent.createChooser(view, "Reproducir vídeo original");
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No hay reproductor de vídeo instalado",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void probeSource(Uri uri) {
        final int token = ++probeToken;
        final String name = displayName(uri);
        final long size = querySize(uri);
        new Thread(() -> {
            String details = "no se pudieron leer los metadatos";
            boolean hasAudio = false;
            long probedDurationMs = 0;
            android.media.MediaExtractor extractor = new android.media.MediaExtractor();
            try {
                extractor.setDataSource(this, uri, null);
                int width = 0;
                int height = 0;
                int rotation = 0;
                int bitrate = 0;
                long durationUs = 0;
                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    android.media.MediaFormat f = extractor.getTrackFormat(i);
                    String mime = f.getString(android.media.MediaFormat.KEY_MIME);
                    if (mime == null) continue;
                    if (mime.startsWith("audio/")) hasAudio = true;
                    if (mime.startsWith("video/")) {
                        if (f.containsKey(android.media.MediaFormat.KEY_WIDTH)) {
                            width = f.getInteger(android.media.MediaFormat.KEY_WIDTH);
                        }
                        if (f.containsKey(android.media.MediaFormat.KEY_HEIGHT)) {
                            height = f.getInteger(android.media.MediaFormat.KEY_HEIGHT);
                        }
                        if (f.containsKey(android.media.MediaFormat.KEY_ROTATION)) {
                            try {
                                rotation = f.getInteger(android.media.MediaFormat.KEY_ROTATION);
                            } catch (RuntimeException ignored) {
                            }
                        }
                        if (f.containsKey(android.media.MediaFormat.KEY_DURATION)) {
                            durationUs = f.getLong(android.media.MediaFormat.KEY_DURATION);
                        }
                        if (f.containsKey(android.media.MediaFormat.KEY_BIT_RATE)) {
                            try {
                                bitrate = f.getInteger(android.media.MediaFormat.KEY_BIT_RATE);
                            } catch (RuntimeException ignored) {
                            }
                        }
                    }
                }
                StringBuilder sb = new StringBuilder();
                if (width > 0 && height > 0) {
                    sb.append(width).append('×').append(height);
                    if (rotation != 0) sb.append(" · ").append(rotation).append('°');
                } else {
                    sb.append("dimensiones desconocidas");
                }
                long ms = durationUs / 1000;
                if (ms <= 0) {
                    MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                    try {
                        retriever.setDataSource(this, uri);
                        String d = retriever.extractMetadata(
                                MediaMetadataRetriever.METADATA_KEY_DURATION);
                        if (d != null) ms = Long.parseLong(d);
                    } catch (Exception ignored) {
                    } finally {
                        retriever.release();
                    }
                }
                probedDurationMs = ms;
                if (ms > 0) {
                    sb.append(" · ").append(String.format(Locale.US, "%d:%02d",
                            (ms / 1000) / 60, (ms / 1000) % 60));
                }
                if (bitrate > 0) {
                    sb.append(" · ").append(String.format(Locale.US, "%.1f Mbps",
                            bitrate / 1_000_000f));
                }
                if (height >= 1080) sb.append(" · FULL HD");
                else if (height >= 720) sb.append(" · HD");
                sb.append(" · ").append(hasAudio ? "con audio" : "SIN pista de audio");
                details = sb.toString();
            } catch (Exception e) {
                details = "no se pudieron leer los metadatos";
            } finally {
                extractor.release();
            }
            final String finalDetails = details;
            final boolean finalHasAudio = hasAudio;
            final long finalDurationMs = probedDurationMs;
            runOnUiThread(() -> {
                if (token != probeToken) return;
                if (finalDurationMs > 0) {
                    // Duración real del vídeo actual; nunca la del vídeo anterior.
                    long previousSource = sourceDurationMs;
                    sourceDurationMs = Math.max(sourceDurationMs, finalDurationMs);
                    if (fragmentStartMs > sourceDurationMs) fragmentStartMs = 0;
                    if (fragmentEndMs <= fragmentStartMs
                            || fragmentEndMs > sourceDurationMs
                            || fragmentEndMs >= previousSource - 250) {
                        fragmentEndMs = sourceDurationMs;
                    }
                    updateMotionCards();
                    updateUi();
                }
                String sizeText = size > 0 ? " · " + formatSize(size) : "";
                sourceInfo.setText(name + "\n" + finalDetails + sizeText
                        + "\nORIGINAL · SIN RECOMPRIMIR");
                if (!finalHasAudio) {
                    sourceInfo.setTextColor(AMBER);
                } else {
                    sourceInfo.setTextColor(MUTED);
                }
                if (!exporting) {
                    setStatus("FUENTE CARGADA\n" + name + "\n" + finalDetails + sizeText
                            + (finalHasAudio ? "" : "\n⚠ Este vídeo no tiene audio: "
                            + "no se puede crear un sound sticker."));
                }
            });
        }, "probe").start();
    }

    private long querySize(Uri uri) {
        try (Cursor c = getContentResolver().query(uri,
                new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Exception ignored) {
        }
        return -1;
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = c.getString(idx);
                    if (name != null && !name.isEmpty()) return name;
                }
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? uri.toString() : last;
    }

    private void exportSticker() {
        if (selectedVideo == null || exporting) return;

        final Uri input = selectedVideo;
        exporting = true;
        progress.setProgress(0);
        stage.setText("PREPARANDO…");
        progressBox.setVisibility(View.VISIBLE);
        updateUi();
        setStatus("PROCESANDO\nGenerando MP4 512×512 con audio…");
        trace("export solicitado: " + input);

        new Thread(() -> {
            java.util.List<File> generated = new ArrayList<>();
            java.util.List<Uri> published = new ArrayList<>();
            StickerTranscoder.Result lastResult = null;
            try {
                StickerPlan plan = StickerPlan.build(sourceDurationMs, fragmentStartMs,
                        fragmentEndMs, motionSelectedDurations);
                if (plan.isEmpty()) {
                    throw new IOException("El plan no genera stickers: ajusta el recorte "
                            + "o selecciona duraciones que quepan en el vídeo.");
                }
                File base = getExternalFilesDir(Environment.DIRECTORY_MOVIES);
                if (base == null) base = new File(getFilesDir(), "movies");
                File dir = new File(base, "SoundStickerStudio");
                if (!dir.isDirectory() && !dir.mkdirs()) {
                    throw new IOException("No se pudo crear la carpeta de salida");
                }
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                        .format(new Date());
                final int total = plan.segments.size();
                for (int i = 0; i < total; i++) {
                    final StickerPlan.Segment segment = plan.segments.get(i);
                    final int index = i;
                    File out = new File(dir, "sound_sticker_"
                            + segment.durationSeconds + "s_" + (i + 1) + "_"
                            + stamp + ".mp4");
                    final int basePercent = index * 100 / total;
                    final int spanPercent = Math.max(1, 100 / total);
                    StickerTranscoder.Result result = StickerTranscoder.transcode(
                            this, input, out, false,
                            segment.durationSeconds * 1_000_000L,
                            segment.startMs * 1000L, videoCrop,
                            new StickerTranscoder.Listener() {
                                @Override
                                public void onProgress(int percent, String message) {
                                    if (percent == 25) trace("origen: " + message);
                                    runOnUiThread(() -> {
                                        if (!exporting) return;
                                        int value = Math.min(99,
                                                basePercent + percent * spanPercent / 100);
                                        progress.setProgress(value);
                                        stage.setText("MP4 " + (index + 1) + "/" + total
                                                + " · " + segment.durationSeconds + " s · "
                                                + percent + "%");
                                    });
                                }

                                @Override
                                public void onDebug(String message) {
                                    trace(message);
                                }
                            });
                    lastResult = result;
                    generated.add(out);
                    MediaTrace.log(this, "EXPORT-PART", "file=" + out
                            + " durationUs=" + result.durationUs
                            + " audioPeak=" + result.audioPeak
                            + " bytes=" + out.length());
                }
                if (!testMode) {
                    for (File file : generated) {
                        published.add(publishCopyToGallery(file));
                    }
                }
                final java.util.List<File> finalFiles = new ArrayList<>(generated);
                final java.util.List<Uri> finalUris = new ArrayList<>(published);
                final StickerTranscoder.Result finalResult = lastResult;
                final int peakDb = finalResult == null ? -120
                        : Math.round(20 * (float) Math.log10(Math.max(finalResult.audioPeak, 1e-6)));
                runOnUiThread(() -> {
                    exporting = false;
                    exportedFile = finalFiles.isEmpty() ? null : finalFiles.get(0);
                    publishedUri = finalUris.isEmpty() ? null : finalUris.get(0);
                    lastExportedMp4s.clear();
                    lastExportedMp4s.addAll(finalFiles);
                    if (!testMode && exportedFile != null) {
                        prefs.edit().putString(PREF_EXPORTED, exportedFile.getAbsolutePath())
                                .putString(PREF_PUBLISHED,
                                        publishedUri == null ? "" : publishedUri.toString())
                                .apply();
                    }
                    progress.setProgress(100);
                    stage.setText("COMPLETADO · " + finalFiles.size() + " MP4");
                    updateUi();
                    StringBuilder names = new StringBuilder();
                    for (File file : finalFiles) {
                        if (names.length() > 0) names.append("\n");
                        names.append("• ").append(file.getName()).append(" · ")
                                .append(formatSize(file.length()));
                    }
                    setStatus("MP4 GENERADOS\n" + finalFiles.size() + " archivo"
                            + (finalFiles.size() == 1 ? "" : "s") + " · "
                            + plan.summary() + "\n" + names
                            + "\nGuardados en Movies/SoundStickerStudio"
                            + (peakDb < -55 ? "\n⚠ Pico de audio muy bajo: " + peakDb + " dB" : ""));
                    Toast.makeText(this, finalFiles.size() + " MP4 con audio listos",
                            Toast.LENGTH_LONG).show();
                    if (!testMode) showMp4ListDialog(finalFiles);
                    if (autoPack) {
                        new Handler(Looper.getMainLooper())
                                .postDelayed(this::installPack, 600);
                    } else if (autoAnimated) {
                        new Handler(Looper.getMainLooper())
                                .postDelayed(() -> createAnimatedPack(true), 600);
                    }
                });
                trace("export ok: " + finalFiles.size() + " MP4");
                MediaTrace.log(this, "EXPORT", "input=" + input + " count="
                        + finalFiles.size() + " files=" + finalFiles
                        + " uris=" + finalUris);
            } catch (Exception e) {
                for (File file : generated) file.delete();
                trace("export error: " + e);
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    exporting = false;
                    progressBox.setVisibility(View.GONE);
                    updateUi();
                    setStatus("ERROR\n" + message);
                });
            }
        }, "sticker-export").start();
    }

    private void setStatus(String text) {
        status.setText(text);
    }

    private void trace(String message) {
        if ((getApplicationInfo().flags
                & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) return;
        try {
            File dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            File log = new File(dir, "debug.log");
            if (log.length() > 256 * 1024) log.delete();
            try (OutputStream os = new java.io.FileOutputStream(log, true)) {
                String line = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
                        .format(new Date()) + "  " + message + "\n";
                os.write(line.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
            Log.w(TAG, "no se pudo escribir debug.log");
        }
    }

    private void playSticker() {
        if (exportedFile == null || !exportedFile.isFile()) {
            Toast.makeText(this, "Crea primero el sticker MP4", Toast.LENGTH_LONG).show();
            return;
        }
        releasePlayer();
        try {
            player = new MediaPlayer();
            player.setDataSource(exportedFile.getAbsolutePath());
            player.setOnPreparedListener(mp -> {
                mp.start();
                setStatus("REPRODUCIENDO\nComprueba que se ve el vídeo y se oye su audio.");
            });
            player.setOnCompletionListener(mp -> {
                releasePlayer();
                setStatus("REPRODUCCIÓN TERMINADA\nEl MP4 contiene el vídeo y su audio.");
            });
            player.setOnErrorListener((mp, what, extra) -> {
                Toast.makeText(this, "No se pudo reproducir el MP4", Toast.LENGTH_LONG).show();
                releasePlayer();
                return true;
            });
            player.prepareAsync();
            Toast.makeText(this, "Comprobando el audio del sticker…", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            releasePlayer();
            Toast.makeText(this, "Error al reproducir: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void releasePlayer() {
        if (player != null) {
            try {
                player.release();
            } catch (RuntimeException ignored) {
            }
            player = null;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        releasePlayer();
        if (fragmentVideoView != null) {
            fragmentVideoView.pause();
            if (fragmentLoop != null) fragmentVideoView.removeCallbacks(fragmentLoop);
        }
        if (entregVideoView != null) entregVideoView.pause();
    }

    @Override
    protected void onDestroy() {
        if (entregVideoView != null) {
            entregVideoView.release();
        }
        super.onDestroy();
    }

    private void installPack() {
        if (stickerModeVideo && selectedVideo != null) {
            pendingMotionAudio = false;
            pendingSendChat = false;
            createAnimatedPack(true);
        } else if (selectedVideo != null && !frames.isEmpty()) {
            addSelectedStickers(true);
        } else {
            preparePack(true);
        }
    }

    private void preparePack(boolean addToTray) {
        if (selectedVideo == null) {
            Toast.makeText(this, "Elige un vídeo primero", Toast.LENGTH_LONG).show();
            return;
        }
        final java.util.List<Long> times = imagePackTimes();
        if (times.isEmpty()) {
            Toast.makeText(this, "El plan no genera imágenes: ajusta el recorte o "
                    + "selecciona duraciones que quepan en el vídeo.", Toast.LENGTH_LONG).show();
            return;
        }
        final String pkg = whatsAppPackage();
        if (addToTray && pkg == null) {
            Toast.makeText(this, "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
            return;
        }
        final String name = displayName(selectedVideo);
        final int count = times.size();
        disablePackButtons(true);
        setStatus("GENERANDO PACK DE IMAGEN\n"
                + count + " fotograma" + (count == 1 ? "" : "s")
                + " del fragmento seleccionado…");
        new Thread(() -> {
            try {
                final StickerPackBuilder.Pack pack =
                        StickerPackBuilder.buildFromFrames(this, selectedVideo, times, name,
                                frameCrops);
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    pendingPackAnimated = false;
                    if (addToTray) {
                        launchAddPack(pack, pkg);
                    } else if (pendingSendChat) {
                        pendingSendChat = false;
                        new PackSendController(this).show(pack);
                    } else {
                        setStatus("PACK DE IMÁGENES LISTO PARA COMPARTIR\n«" + pack.name
                                + "»\nAhora pulsa ENVIAR PACK A UN CHAT O GRUPO.");
                    }
                });
            } catch (Exception e) {
                pendingSendChat = false;
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    setStatus("ERROR AL CREAR EL PACK\n" + message);
                });
            }
        }, "sticker-pack").start();
    }

    private void updateMotionCards() {
        for (int i = 0; i < MOTION_SEGMENTS.length; i++) {
            LinearLayout card = motionOptionCards[i];
            if (card == null) continue;
            int seconds = MOTION_SEGMENTS[i];
            boolean selected = motionSelectedDurations.contains(seconds);
            card.setBackground(selected
                    ? roundStroke(withAlpha(ACCENT, 0x22), 12, ACCENT)
                    : panelStroke(12));
            TextView title = motionOptionTitles[i];
            if (title != null) title.setTextColor(selected ? ACCENT : TEXT);
            View small = (View) card.getTag();
            if (small instanceof TextView) {
                int count = rawMotionStickerCount(seconds);
                ((TextView) small).setText(count + " stickers");
                ((TextView) small).setTextColor(selected ? ACCENT : MUTED);
            }
        }
        currentPlan = StickerPlan.build(sourceDurationMs, fragmentStartMs, fragmentEndMs,
                motionSelectedDurations);
        updatePlanPreview();
    }

    private void updatePlanPreview() {
        if (planPreview == null) return;
        if (selectedVideo == null || sourceDurationMs <= 0) {
            planPreview.setText("Sin vídeo cargado.\n"
                    + "Elige un vídeo para calcular la duración y los segmentos.");
            planPreview.setTextColor(MUTED);
            return;
        }
        StickerPlan plan = currentPlan;
        if (plan == null) {
            plan = StickerPlan.build(sourceDurationMs, fragmentStartMs, fragmentEndMs,
                    motionSelectedDurations);
            currentPlan = plan;
        }
        StringBuilder text = new StringBuilder();
        text.append("Original   ").append(StickerPlan.format(plan.originalMs)).append('\n')
                .append("Recorte    ").append(StickerPlan.format(plan.trimStartMs))
                .append(" – ").append(StickerPlan.format(plan.trimEndMs)).append('\n')
                .append("Efectiva   ").append(StickerPlan.format(plan.effectiveMs))
                .append('\n')
                .append("Selección  ").append(plan.selectionSummary()).append('\n')
                .append("Stickers   ").append(plan.segments.size());
        if (!plan.segments.isEmpty()) {
            text.append("  (").append(plan.summary()).append(')');
        }
        text.append('\n')
                .append("Usado      ").append(StickerPlan.format(plan.usedMs))
                .append(" · Sobrante ").append(StickerPlan.format(plan.leftoverMs))
                .append('\n');
        if (plan.segments.size() < 3) {
            text.append("Aviso: WhatsApp exige 3+ para importar un pack; el plan genera ")
                    .append(plan.segments.size()).append(".\n");
        }
        if (plan.segments.isEmpty()) {
            text.append("No hay segmentos: el vídeo/fragmento no alcanza la duración "
                    + "mínima seleccionada.");
            planPreview.setTextColor(AMBER);
        } else {
            text.append("Intervalos:\n").append(plan.intervalsText());
            planPreview.setTextColor(MUTED);
        }
        planPreview.setText(text.toString());
    }

    private String joinDurations(java.util.Collection<Integer> values) {
        java.util.List<Integer> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        StringBuilder text = new StringBuilder();
        for (Integer value : sorted) {
            if (text.length() > 0) text.append(',');
            text.append(value);
        }
        return text.toString();
    }

    private void createAnimatedPack(boolean addToTray) {
        if (selectedVideo == null || sourceDurationMs <= 0) {
            pendingMotionAudio = false;
            Toast.makeText(this, "Espera a que el vídeo termine de cargar o elige uno",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final String pkg = addToTray ? whatsAppPackage() : null;
        if (addToTray && pkg == null) {
            pendingMotionAudio = false;
            Toast.makeText(this, "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
            return;
        }
        final Uri original = selectedVideo;
        final String name = displayName(original);
        currentPlan = StickerPlan.build(sourceDurationMs, fragmentStartMs, fragmentEndMs,
                motionSelectedDurations);
        final StickerPlan plan = currentPlan;
        if (plan == null || plan.isEmpty()) {
            pendingMotionAudio = false;
            Toast.makeText(this, "El plan no genera stickers: ajusta el recorte o "
                    + "selecciona duraciones que quepan en el vídeo.", Toast.LENGTH_LONG).show();
            return;
        }
        final int stickers = plan.segments.size();
        if (addToTray && stickers < 3) {
            pendingMotionAudio = false;
            Toast.makeText(this, "WhatsApp exige mínimo 3 stickers; el plan genera "
                    + stickers + ". Ajusta la duración o el recorte.", Toast.LENGTH_LONG).show();
            return;
        }
        final long usedMs = plan.usedMs;
        disablePackButtons(true);
        progress.setProgress(0);
        progressBox.setVisibility(View.VISIBLE);
        stage.setText("PREPARANDO MOVIMIENTO · " + stickers + " stickers · "
                + StickerPlan.format(usedMs) + "…");
        setStatus("CREANDO MOVIMIENTO\n"
                + stickers + " stickers: " + plan.summary() + "\n"
                + "Usado " + StickerPlan.format(plan.usedMs)
                + " · sobrante " + StickerPlan.format(plan.leftoverMs));
        new Thread(() -> {
            File intermediate = null;
            try {
                File source = exportedFile;
                if (original != null) {
                    File dir = new File(getFilesDir(), "motion");
                    if (!dir.isDirectory()) dir.mkdirs();
                    String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                            .format(new Date());
                    intermediate = new File(dir, "motion_30s_" + stamp + ".mp4");
                    final File temp = intermediate;
                    StickerTranscoder.transcode(this, original, temp, false,
                            Math.max(500_000L, usedMs * 1000L),
                            Math.max(0, plan.trimStartMs * 1000L),
                            videoCrop,
                            new StickerTranscoder.Listener() {
                                @Override
                                public void onProgress(int percent, String stageText) {
                                    runOnUiThread(() -> {
                                        progress.setProgress(percent * 55 / 100);
                                        stage.setText("VÍDEO 30 s · " + percent + "%");
                                    });
                                }
                            });
                    source = intermediate;
                }
                final File motionSource = source;
                final File cleanup = intermediate;
                StickerPackBuilder.Pack pack = StickerPackBuilder.buildAnimatedSegments(
                        this, motionSource, name, plan.segments, plan.trimStartMs,
                        (percent, message) -> runOnUiThread(() -> {
                            int value = 55 + percent * 45 / 100;
                            progress.setProgress(value);
                            stage.setText(message.toUpperCase(Locale.US)
                                    + " · " + value + "%");
                        }));
                final boolean audioRequested = pendingMotionAudio;
                if (!audioRequested && cleanup != null) cleanup.delete();
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    pendingPackAnimated = true;
                    progress.setProgress(100);
                    stage.setText("MOVIMIENTO LISTO · 100%");
                    if (audioRequested) {
                        pendingMotionAudio = false;
                        prepareMotionAudioZip(pack, cleanup);
                    } else if (pendingSendChat) {
                        pendingSendChat = false;
                        new PackSendController(MainActivity.this).show(pack);
                    } else if (addToTray) {
                        launchAddPack(pack, pkg);
                    } else {
                        setStatus("PACK DE MOVIMIENTO LISTO PARA COMPARTIR\n«" + pack.name
                                + "»\nAhora pulsa ENVIAR PACK A UN CHAT O GRUPO.");
                    }
                });
            } catch (Exception e) {
                if (intermediate != null) intermediate.delete();
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                pendingMotionAudio = false;
                pendingSendChat = false;
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    progressBox.setVisibility(View.GONE);
                    setStatus("ERROR AL CREAR MOVIMIENTO\n" + message);
                });
            }
        }, "animated-pack").start();
    }

    private int adaptiveStickerSeconds(long durationMs) {
        if (durationMs <= 0) return 5;
        double seconds = durationMs / 1000.0;
        int chosen = 5;
        for (int candidate : MOTION_SEGMENTS) {
            if (candidate <= seconds) chosen = candidate;
        }
        return chosen;
    }

    private long usableDurationMs() {
        if (sourceDurationMs <= 0) return 0;
        long start = Math.max(0, Math.min(fragmentStartMs, sourceDurationMs));
        long end = Math.max(start, Math.min(fragmentEndMs, sourceDurationMs));
        if (end > start) return end - start;
        return sourceDurationMs;
    }

    private int usableDurationSeconds() {
        long ms = usableDurationMs();
        if (ms <= 0) return MOTION_TOTAL_SECONDS;
        return Math.max(1, (int) (ms / 1000L));
    }

    private int rawMotionStickerCount(int seconds) {
        if (selectedVideo == null || sourceDurationMs <= 0) return 0;
        long ms = usableDurationMs();
        if (ms <= 0) return 0;
        return Math.max(0, (int) Math.floor(
                (ms / 1000.0) / Math.max(1, seconds)));
    }

    private int motionStickerCount(int seconds) {
        int raw = rawMotionStickerCount(seconds);
        if (raw <= 0) return 0;
        return Math.max(3, Math.min(30, raw));
    }

    private static boolean isValidMotionSegment(int seconds) {
        for (int value : MOTION_SEGMENTS) {
            if (value == seconds) return true;
        }
        return false;
    }

    private void disablePackButtons(boolean disabled) {
        if (!disabled) {
            updateUi();
            return;
        }
        addPackButton.setEnabled(false);
        sendChatButton.setEnabled(false);
        animatedButton.setEnabled(false);
        addPackButton.setAlpha(0.3f);
        sendChatButton.setAlpha(0.3f);
        animatedButton.setAlpha(0.3f);
        if (addStickerButton != null) {
            addStickerButton.setEnabled(false);
            addStickerButton.setAlpha(0.3f);
        }
        if (createImageShareButton != null) {
            createImageShareButton.setEnabled(false);
            createImageShareButton.setAlpha(0.3f);
        }
        if (createMotionShareButton != null) {
            createMotionShareButton.setEnabled(false);
            createMotionShareButton.setAlpha(0.3f);
        }
        if (createMotionAudioShareButton != null) {
            createMotionAudioShareButton.setEnabled(false);
            createMotionAudioShareButton.setAlpha(0.3f);
        }
    }

    void openStickerFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/zip",
                "application/octet-stream",
                "application/x-sticker-whatsapp",
                "application/wastickers"
        });
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, PICK_STICKER_FILE);
        } catch (Exception e) {
            Toast.makeText(this, "No hay explorador de archivos disponible",
                    Toast.LENGTH_LONG).show();
        }
    }

    File exportedStickerFile() {
        return exportedFile != null && exportedFile.isFile() ? exportedFile : null;
    }

    void createMotionAudioPack() {
        if (selectedVideo == null || sourceDurationMs <= 0) {
            pendingMotionAudio = false;
            Toast.makeText(this, "Elige un vídeo y espera a que cargue",
                    Toast.LENGTH_LONG).show();
            return;
        }
        pendingMotionAudio = true;
        createAnimatedPack(false);
    }

    private void prepareMotionAudioZip(final StickerPackBuilder.Pack pack,
                                       final File motionMedia) {
        Dialog progress = new Dialog(this);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("CREANDO PACK MOVIMIENTO CON AUDIO");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Empaquetando WebP animados, MP4 con audio y Ogg/Opus…");
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(8), 0, dp(4));
        panel.addView(hint);
        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        barLp.topMargin = dp(10);
        barLp.gravity = Gravity.CENTER_HORIZONTAL;
        panel.addView(bar, barLp);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        showDialogWindow(progress, panel);

        new Thread(() -> {
            File ogg = null;
            try {
                File media = motionMedia != null && motionMedia.isFile()
                        ? motionMedia : exportedFile;
                SoundStickerWriter.SoundSticker sound = null;
                if (media != null && media.isFile()) {
                    ogg = new File(getCacheDir(),
                            "motion_audio_" + System.currentTimeMillis() + ".ogg");
                    int segment = pack.segmentSeconds > 0
                            ? pack.segmentSeconds : motionSegmentSeconds;
                    segment = Math.max(1, Math.min(10, segment));
                    long maxUs = segment * 1_000_000L;
                    if (OpusEncoder.encode(media, ogg, maxUs)
                            && pack.stickers != null && !pack.stickers.isEmpty()) {
                        File webp = new File(StickerPackBuilder.dir(this, pack.id),
                                pack.stickers.get(0).fileName);
                        sound = SoundStickerWriter.create(this, webp, ogg,
                                pack.id, pack.name, pack.publisher);
                    }
                }
                final File zip = UniversalZip.write(this, pack, media,
                        media == null ? null : media.getName(), sound);
                final SoundStickerWriter.SoundSticker finalSound = sound;
                runOnUiThread(() -> {
                    progress.dismiss();
                    showMotionAudioResult(pack, zip, finalSound, motionMedia);
                });
            } catch (Exception e) {
                final String text = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    Toast.makeText(this, "No se pudo crear el ZIP: " + text,
                            Toast.LENGTH_LONG).show();
                });
            } finally {
                if (ogg != null) ogg.delete();
                // El MP4 fusionado se conserva como máster para compartir,
                // previsualizar y volver a exportar.
            }
        }, "motion-audio-zip").start();
    }

    private void showMotionAudioResult(final StickerPackBuilder.Pack pack,
                                       final File zip,
                                       final SoundStickerWriter.SoundSticker sound,
                                       final File motionMedia) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("PACK MOVIMIENTO CON AUDIO LISTO");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        final boolean withSound = sound != null;
        File previewFile;
        if (withSound) {
            previewFile = sound.webp;
        } else if (!pack.stickers.isEmpty()) {
            previewFile = new File(StickerPackBuilder.dir(this, pack.id),
                    pack.stickers.get(0).fileName);
        } else {
            previewFile = null;
        }
        ImageView preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(panelStroke(14));
        PackPreview.bind(preview, previewFile, true, 170);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(dp(170), dp(170));
        previewLp.gravity = Gravity.CENTER_HORIZONTAL;
        previewLp.topMargin = dp(6);
        panel.addView(preview, previewLp);

        final MediaPlayer[] player = new MediaPlayer[1];
        TextView info = new TextView(this);
        info.setText((withSound
                ? "Vista previa: WebP animado + Ogg/Opus. Así se ve el sound sticker; "
                + "el pack que se añade con ENABLE_STICKER_PACK es silencioso."
                : "Vista previa del pack animado. No se pudo generar el Ogg/Opus; "
                + "el MP4 con audio sigue incluido en el ZIP.")
                + "\nArchivo: " + zip.getName()
                + (withSound ? "\nAudio: " + (sound.audioBytes / 1024) + " KB · sha256 "
                + sound.sha256.substring(0, Math.min(12, sound.sha256.length())) + "…" : ""));
        info.setTextSize(9);
        info.setTextColor(MUTED);
        info.setPadding(0, dp(6), 0, dp(6));
        panel.addView(info);

        Button play = action(withSound ? "REPRODUCIR STICKER + AUDIO" : "REPRODUCIR",
                true, AMBER, contrastText(AMBER));
        play.setOnClickListener(v -> {
            if (!withSound) {
                Toast.makeText(this, "Este ZIP no tiene Ogg/Opus; usa el MP4 incluido",
                        Toast.LENGTH_LONG).show();
                return;
            }
            if (player[0] != null) {
                try {
                    player[0].stop();
                } catch (Exception ignored) {
                }
                player[0].release();
                player[0] = null;
                play.setText("REPRODUCIR STICKER + AUDIO");
                return;
            }
            try {
                MediaPlayer mp = new MediaPlayer();
                mp.setDataSource(sound.ogg.getAbsolutePath());
                mp.setOnCompletionListener(m -> {
                    try {
                        m.release();
                    } catch (Exception ignored) {
                    }
                    player[0] = null;
                    play.setText("REPRODUCIR STICKER + AUDIO");
                });
                mp.prepare();
                mp.start();
                player[0] = mp;
                play.setText("DETENER AUDIO");
            } catch (Exception e) {
                Toast.makeText(this, "No se pudo reproducir el Ogg: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
        panel.addView(play, lpMatchWrapTop(dp(6)));

        // Acción principal del flujo nuevo: debe quedar arriba porque el
        // diálogo tiene muchas opciones y en pantallas altas las últimas
        // quedan fuera del área visible.
        Button baileys = action("AÑADIR CON AUDIO (BAILEYS)", true,
                AMBER, contrastText(AMBER));
        baileys.setOnClickListener(v -> {
            dialog.dismiss();
            iniciarEnvioSoundSticker(pack, sound, motionMedia);
        });
        panel.addView(baileys, lpMatchWrapTop(dp(6)));

        panel.addView(PackPreview.summary(this, pack), lpMatchWrapTop(dp(6)));

        Button sendZip = action("ENVIAR ZIP A CHAT O GRUPO", true,
                ACCENT, contrastText(ACCENT));
        sendZip.setOnClickListener(v -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareZip(this, zip);
        });
        panel.addView(sendZip, lpMatchWrapTop(dp(6)));

        Button sendStk = action("ENVIAR .STK (ABRE SOLO CON LA APP)", true,
                AMBER, contrastText(AMBER));
        sendStk.setOnClickListener(v -> {
            dialog.dismiss();
            shareMotionStk(pack, sound, false);
        });
        panel.addView(sendStk, lpMatchWrapTop(dp(6)));

        Button zipAny = action("COMPARTIR ZIP CON OTRA APP", false, AMBER, AMBER);
        zipAny.setOnClickListener(v -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareZipAny(this, zip);
        });
        panel.addView(zipAny, lpMatchWrapTop(dp(6)));

        Button stkAny = action("COMPARTIR .STK CON OTRA APP", false, STROKE, TEXT);
        stkAny.setOnClickListener(v -> {
            dialog.dismiss();
            shareMotionStk(pack, sound, true);
        });
        panel.addView(stkAny, lpMatchWrapTop(dp(6)));

        Button add = action("AÑADIR PACK ANIMADO A WHATSAPP (SIN AUDIO)",
                false, GREEN, GREEN);
        add.setOnClickListener(v -> {
            dialog.dismiss();
            confirmSilentPack(pack);
        });
        panel.addView(add, lpMatchWrapTop(dp(6)));

        Button addWithAudio = action("AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO)",
                false, GREEN, GREEN);
        addWithAudio.setOnClickListener(v -> {
            dialog.dismiss();
            addAnimatedPackWithAudio(pack, sound, motionMedia);
        });
        panel.addView(addWithAudio, lpMatchWrapTop(dp(6)));

        Button link = action("CREAR ENLACE DE PACK (APP LINK)", true,
                ACCENT, contrastText(ACCENT));
        link.setOnClickListener(v -> {
            dialog.dismiss();
            confirmZipLink(zip);
        });
        panel.addView(link, lpMatchWrapTop(dp(6)));

        Button webps = action("COMPARTIR WEBP ANIMADOS (CUALQUIER APP)", false,
                AMBER, AMBER);
        webps.setOnClickListener(v -> WhatsAppIntegrationManager.shareWebpsAny(
                this, pack, new ArrayList<>(pack.stickers)));
        panel.addView(webps, lpMatchWrapTop(dp(6)));

        Button explorer = action("BUSCAR ZIP/.STK EN EL TELÉFONO", false, STROKE, TEXT);
        explorer.setOnClickListener(v -> {
            dialog.dismiss();
            openStickerFilePicker();
        });
        panel.addView(explorer, lpMatchWrapTop(dp(6)));

        Button saveAs = action("GUARDAR ZIP COMO… (ELEGIR CARPETA)", false,
                STROKE, TEXT);
        saveAs.setOnClickListener(v -> saveFileWithPicker(zip, "application/zip"));
        panel.addView(saveAs, lpMatchWrapTop(dp(6)));

        Button saveDownloads = action("GUARDAR ZIP EN DESCARGAS", false, STROKE, TEXT);
        saveDownloads.setOnClickListener(v -> {
            try {
                MediaImporter.saveFileToDownloads(this, zip, "application/zip");
                Toast.makeText(this, "Guardado en Download/StickerWhatsApp/"
                        + zip.getName(), Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "No se pudo guardar: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
        panel.addView(saveDownloads, lpMatchWrapTop(dp(6)));

        Button options = action("VER TODAS LAS OPCIONES", false, STROKE, TEXT);
        options.setOnClickListener(v -> {
            dialog.dismiss();
            new PackSendController(this).showFullOptions(pack);
        });
        panel.addView(options, lpMatchWrapTop(dp(6)));

        Button close = action("CERRAR", false, STROKE, TEXT);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(10)));

        dialog.setOnDismissListener(d -> {
            if (player[0] != null) {
                try {
                    player[0].release();
                } catch (Exception ignored) {
                }
                player[0] = null;
            }
        });
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        showDialogWindow(dialog, scroll);
        Window window = dialog.getWindow();
        if (window != null) {
            WindowManager.LayoutParams params = window.getAttributes();
            params.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.90f);
            window.setAttributes(params);
        }
    }

    // ------------------------------------------------------------------
    // Envío automático de sound stickers (sin comandos ni números)
    // ------------------------------------------------------------------

    /**
     * Flujo único del botón «AÑADIR CON AUDIO (BAILEYS)»:
     *  1. comprueba la sesión vinculada;
     *  2. obtiene chats/grupos reales (JID) desde Baileys;
     *  3. abre la terminal integrada y ejecuta el envío automáticamente;
     *  4. solo declara éxito con el messageId que devuelve WhatsApp.
     */
    void iniciarEnvioSoundSticker(final StickerPackBuilder.Pack pack,
                                  final SoundStickerWriter.SoundSticker sound,
                                  final File media) {
        if (pack == null || pack.stickers == null || pack.stickers.isEmpty()) {
            Toast.makeText(this, "No hay stickers para enviar", Toast.LENGTH_LONG).show();
            return;
        }
        if (!WhatsAppFondo.vinculado(this)) {
            Dialog dialog = new Dialog(this);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout panel = dialogPanel();
            TextView title = new TextView(this);
            title.setText("VINCULA WHATSAPP PRIMERO");
            title.setTextSize(13);
            title.setTextColor(AMBER);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            panel.addView(title);
            TextView body = new TextView(this);
            body.setText("Para enviar el sound sticker con audio y movimiento hace falta "
                    + "la sesión de WhatsApp ya vinculada en este teléfono.\n\n"
                    + "Se abrirá la terminal integrada con el código QR. Escanéalo desde "
                    + "WhatsApp → Dispositivos vinculados. No tendrás que escribir comandos "
                    + "ni números.");
            body.setTextSize(9);
            body.setTextColor(TEXT);
            body.setPadding(0, dp(8), 0, dp(8));
            panel.addView(body);
            Button go = action("ABRIR TERMINAL Y VINCULAR", true, GREEN, contrastText(GREEN));
            go.setOnClickListener(v -> {
                dialog.dismiss();
                Intent intent = new Intent(this, TerminalActivity.class);
                intent.putExtra(TerminalActivity.EXTRA_COMANDO,
                        TerminalScriptManager.comandoSticker("whatsapp iniciar"));
                intent.putExtra(TerminalActivity.EXTRA_TITULO,
                        "vinculación · escanea el código QR");
                startActivity(intent);
            });
            panel.addView(go, lpMatchWrapTop(dp(6)));
            Button cancel = action("CANCELAR", false, STROKE, TEXT);
            cancel.setOnClickListener(v -> dialog.dismiss());
            panel.addView(cancel, lpMatchWrapTop(dp(6)));
            showDialogWindow(dialog, panel);
            return;
        }

        final Dialog progress = new Dialog(this);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("PREPARANDO ENVÍO CON AUDIO");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Comprobando conexión con WhatsApp…\n"
                + "Leyendo chats y grupos de la sesión vinculada…\n"
                + "No se pedirá ningún número ni comando.");
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(8), 0, dp(6));
        panel.addView(hint);
        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        barLp.topMargin = dp(10);
        barLp.gravity = Gravity.CENTER_HORIZONTAL;
        panel.addView(bar, barLp);
        progress.setCancelable(true);
        showDialogWindow(progress, panel);

        new Thread(() -> {
            final SoundStickerSendFlow.Destinos destinos =
                    SoundStickerSendFlow.destinos(this);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                progress.dismiss();
                if (!destinos.getOk()) {
                    showEnvioError(destinos.getError() == null
                            ? "No se pudieron leer los destinos de WhatsApp."
                            : destinos.getError());
                    return;
                }
                showDestinosWhatsApp(pack, sound, media, destinos.getLista());
            });
        }, "destinos-whatsapp").start();
    }

    private void showDestinosWhatsApp(final StickerPackBuilder.Pack pack,
                                      final SoundStickerWriter.SoundSticker sound,
                                      final File media,
                                      final java.util.List<SoundStickerSendFlow.Destino> lista) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("ELEGIR CHAT O GRUPO");
        title.setTextSize(13);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView note = new TextView(this);
        note.setText("Sesión vinculada · no hay que escribir números ni comandos.\n\n"
                + "Elige el chat o grupo. El envío se hará automáticamente en la "
                + "terminal integrada y solo se dará por completado cuando WhatsApp "
                + "confirme el mensaje.");
        note.setTextSize(9);
        note.setTextColor(MUTED);
        note.setPadding(0, dp(6), 0, dp(8));
        panel.addView(note);

        if (lista.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("No hay chats ni grupos disponibles en esta sesión.");
            none.setTextSize(9);
            none.setTextColor(RED);
            panel.addView(none);
        } else {
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            for (final SoundStickerSendFlow.Destino destino : lista) {
                Button row = action((destino.getEsGrupo() ? "GRUPO · " : "CHAT · ")
                                + destino.getNombre(),
                        false, destino.getEsGrupo() ? STROKE : ACCENT,
                        destino.getEsGrupo() ? TEXT : ACCENT);
                row.setOnClickListener(v -> {
                    dialog.dismiss();
                    lanzarEnvioAutomatico(pack, sound, media, destino);
                });
                list.addView(row, lpMatchWrapTop(dp(5)));
            }
            ScrollView scroll = new ScrollView(this);
            scroll.addView(list);
            LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(360));
            scrollLp.topMargin = dp(4);
            panel.addView(scroll, scrollLp);
        }

        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(8)));
        showDialogWindow(dialog, panel);
    }

    private void lanzarEnvioAutomatico(final StickerPackBuilder.Pack pack,
                                       final SoundStickerWriter.SoundSticker sound,
                                       final File media,
                                       final SoundStickerSendFlow.Destino destino) {
        final int cantidad = pack.stickers.size();
        final File video = resolverMedioConAudio(pack, media);
        final File resultado = SoundStickerSendFlow.archivoResultado(this, "envio");
        final int segundos = Math.max(1, Math.min(10,
                pack.segmentSeconds > 0 ? pack.segmentSeconds : motionSegmentSeconds));

        String guion;
        if (cantidad <= 1 && sound != null && sound.webp != null && sound.ogg != null
                && sound.webp.isFile() && sound.ogg.isFile()) {
            guion = SoundStickerSendFlow.INSTANCE.guionIndividual(
                    destino.getJid(), sound.webp, sound.ogg, resultado);
        } else if (video != null) {
            if (cantidad <= 1) {
                guion = SoundStickerSendFlow.INSTANCE.guionIndividualDesdeVideo(
                        destino.getJid(), video, segundos, resultado);
            } else {
                File pares = new File(getCacheDir(),
                        "envio_pares_" + System.currentTimeMillis());
                guion = SoundStickerSendFlow.INSTANCE.guionLote(
                        destino.getJid(), video, segundos, cantidad, pares, resultado);
            }
        } else {
            showEnvioError("No se encontró el vídeo original con audio de este pack. "
                    + "Vuelve a crear el pack con «ENVIAR PACK DE VÍDEO CON AUDIO» y "
                    + "después usa «AÑADIR CON AUDIO (BAILEYS)».");
            return;
        }

        final TerminalScriptManager.Guion guionListo;
        try {
            guionListo = TerminalScriptManager.guion(this, "envio-audio", guion);
        } catch (Exception e) {
            showEnvioError("No se pudo preparar el guion del envío: "
                    + (e.getMessage() == null ? e.getClass().getSimpleName()
                    : e.getMessage()));
            return;
        }
        Intent intent = new Intent(this, TerminalActivity.class);
        intent.putExtra(TerminalActivity.EXTRA_COMANDO, guionListo.getComando());
        intent.putExtra(TerminalActivity.EXTRA_SCRIPT,
                guionListo.getArchivo().getAbsolutePath());
        intent.putExtra(TerminalActivity.EXTRA_RESULTADO, resultado.getAbsolutePath());
        intent.putExtra(TerminalActivity.EXTRA_TITULO,
                "envío automático · audio y movimiento");
        Toast.makeText(this, "Iniciando terminal integrada…", Toast.LENGTH_SHORT).show();
        startActivity(intent);
    }

    private File resolverMedioConAudio(StickerPackBuilder.Pack pack, File media) {
        if (media != null && media.isFile()) return media;
        if (pack != null && pack.sourcePath != null) {
            File source = new File(pack.sourcePath);
            if (source.isFile()) return source;
        }
        if (exportedFile != null && exportedFile.isFile()) return exportedFile;
        return null;
    }

    private void showEnvioError(String mensaje) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("ERROR DE COMPATIBILIDAD O ENVÍO");
        title.setTextSize(13);
        title.setTextColor(RED);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText(mensaje);
        body.setTextSize(9);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button close = action("CERRAR", false, STROKE, TEXT);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    /** Abre el selector SAF para guardar una copia en la carpeta que elija el usuario. */
    void saveFileWithPicker(final File file, final String mime) {        if (isFinishing() || isDestroyed()) return;
        if (!WhatsAppIntegrationManager.validate(this, file)) return;
        final String safeName = StickerPackShare.safeFileName(file.getName());
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mime == null || mime.trim().isEmpty()
                ? StickerPackShare.mimeFor(file) : mime);
        intent.putExtra(Intent.EXTRA_TITLE, safeName);
        pendingSaveFile = file;
        try {
            startActivityForResult(intent, REQUEST_SAVE_DOCUMENT);
        } catch (android.content.ActivityNotFoundException e) {
            pendingSaveFile = null;
            try {
                MediaImporter.saveFileToDownloads(this, file,
                        mime == null ? StickerPackShare.mimeFor(file) : mime);
                Toast.makeText(this, "No hay selector de carpetas; guardado en Download/"
                        + "StickerWhatsApp/" + safeName, Toast.LENGTH_LONG).show();
            } catch (Exception fallback) {
                Toast.makeText(this, "No se pudo guardar: " + fallback.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private void saveCopyToUri(final File source, final android.net.Uri destination) {
        setStatus("GUARDANDO COPIA\n" + source.getName() + "\nNo cierres la app…");
        new Thread(() -> {
            String error = null;
            long written = 0;
            try {
                try {
                    getContentResolver().takePersistableUriPermission(destination,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (RuntimeException ignored) {
                }
                try (InputStream in = new FileInputStream(source);
                     OutputStream out = getContentResolver()
                             .openOutputStream(destination, "wt")) {
                    if (out == null) throw new IOException("El destino no permite escritura");
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                        written += read;
                    }
                    out.flush();
                }
                if (written != source.length()) {
                    error = "La copia quedó incompleta (" + written + " de "
                            + source.length() + " bytes)";
                } else {
                    long size = -1;
                    try (android.os.ParcelFileDescriptor pfd =
                                 getContentResolver().openFileDescriptor(destination, "r")) {
                        if (pfd != null) size = pfd.getStatSize();
                    } catch (RuntimeException ignored) {
                    }
                    if (size >= 0 && size != source.length()) {
                        error = "El destino informa otro tamaño (" + size + " bytes)";
                    }
                }
            } catch (Exception e) {
                error = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
            }
            final String failure = error;
            final long copied = written;
            if (failure != null) {
                try {
                    getContentResolver().delete(destination, null, null);
                } catch (RuntimeException ignored) {
                }
            }
            runOnUiThread(() -> {
                if (failure == null) {
                    setStatus("COPIA GUARDADA\n" + source.getName()
                            + "\n" + formatSize(copied));
                    Toast.makeText(this, "Guardado correctamente: " + source.getName()
                            + " (" + formatSize(copied) + ")", Toast.LENGTH_LONG).show();
                } else {
                    setStatus("ERROR AL GUARDAR\n" + failure);
                    Toast.makeText(this, "No se pudo guardar: " + failure,
                            Toast.LENGTH_LONG).show();
                }
            });
        }, "saf-copy").start();
    }

    private void runSafCopyTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder();
            File source = new File(getCacheDir(), "saf_test_source.bin");
            android.net.Uri dest = null;
            try {
                byte[] data = new byte[256 * 1024];
                for (int i = 0; i < data.length; i++) data[i] = (byte) (i * 31);
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(source)) {
                    out.write(data);
                }
                android.content.ContentValues values = new android.content.ContentValues();
                values.put(android.provider.MediaStore.Downloads.DISPLAY_NAME,
                        "saf_test_dest.bin");
                values.put(android.provider.MediaStore.Downloads.MIME_TYPE,
                        "application/octet-stream");
                values.put(android.provider.MediaStore.Downloads.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_DOWNLOADS
                                + "/StickerWhatsAppTest");
                values.put(android.provider.MediaStore.Downloads.IS_PENDING, 1);
                dest = getContentResolver().insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        values);
                if (dest == null) throw new IOException("MediaStore rechazó el destino");
                saveCopyToUri(source, dest);
                Thread.sleep(4000);
                long read = 0;
                try (InputStream in = getContentResolver().openInputStream(dest)) {
                    if (in == null) throw new IOException("destino sin lectura");
                    byte[] buffer = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buffer)) > 0) read += n;
                }
                report.append("SAF COPY source=").append(source.length())
                        .append(" dest=").append(read)
                        .append(read == source.length() ? " OK" : " BAD")
                        .append(" uri=").append(dest);
                android.content.ContentValues done = new android.content.ContentValues();
                done.put(android.provider.MediaStore.Downloads.IS_PENDING, 0);
                getContentResolver().update(dest, done, null, null);
            } catch (Exception e) {
                report.append("SAF COPY ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage());
            } finally {
                source.delete();
            }
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                    new java.io.File(getFilesDir(), "saf_test.txt"))) {
                out.write(report.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception ignored) {
            }
        }, "saf-test").start();
    }

    private void runMixedImagePackTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder("MIXED IMAGE PACK TEST\n");
            try {
                File source = new File("/storage/emulated/0/Download/duration_test.mp4");
                if (!source.isFile()) throw new IOException("Falta duration_test.mp4");
                long duration = FrameExtractor.durationMs(this, Uri.fromFile(source));
                java.util.LinkedHashSet<Integer> selected = new java.util.LinkedHashSet<>();
                selected.add(10);
                selected.add(5);
                StickerPlan plan = StickerPlan.build(duration, 0, duration, selected);
                java.util.List<Long> times = new ArrayList<>();
                for (StickerPlan.Segment segment : plan.segments) {
                    times.add((segment.startMs + segment.endMs) / 2);
                }
                report.append("plan=").append(plan.summary()).append(" times=")
                        .append(times).append("\n");
                StickerPackBuilder.Pack pack = StickerPackBuilder.buildFromFrames(
                        this, Uri.fromFile(source), times, "mixed_image_test", null);
                report.append("pack=").append(pack.id).append(" stickers=")
                        .append(pack.stickers.size()).append(" name=").append(pack.name)
                        .append("\n");
            } catch (Exception e) {
                report.append("MIXED IMAGE ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage()).append("\n");
            }
            writeTestReport("mixed_image_pack_test.txt", report.toString());
        }, "mixed-image-pack-test").start();
    }

    private void runFusionTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder("FUSION TEST\n");
            File output = null;
            try {
                File input = new File("/storage/emulated/0/Download/fusion_test.mp4");
                if (!input.isFile()) throw new IOException("Falta fusion_test.mp4");
                File dir = new File(getFilesDir(), "diagnostics");
                if (!dir.isDirectory() && !dir.mkdirs()) {
                    throw new IOException("No se pudo crear diagnostics");
                }
                output = new File(dir, "fusion_" + System.currentTimeMillis() + ".mp4");
                StickerTranscoder.Result result = StickerTranscoder.transcode(
                        this, Uri.fromFile(input), output, false,
                        3_000_000L, 2_000_000L, CropSettings.center(), null);
                report.append("result=").append(result.width).append("x")
                        .append(result.height).append(" durationUs=")
                        .append(result.durationUs).append(" audioPeak=")
                        .append(result.audioPeak).append("\n");
                report.append(sampleStats(output));
                report.append("trace=").append(MediaTrace.path(this)).append("\n");
            } catch (Exception e) {
                report.append("FUSION ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage()).append("\n");
            }
            writeTestReport("fusion_test.txt", report.toString());
        }, "fusion-test").start();
    }

    private String sampleStats(File file) {
        StringBuilder report = new StringBuilder();
        android.media.MediaExtractor extractor = new android.media.MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            report.append("file=").append(file.getName()).append(" bytes=")
                    .append(file.length()).append(" tracks=")
                    .append(extractor.getTrackCount()).append("\n");
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                android.media.MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(android.media.MediaFormat.KEY_MIME);
                long durationUs = format.containsKey(android.media.MediaFormat.KEY_DURATION)
                        ? format.getLong(android.media.MediaFormat.KEY_DURATION) : 0;
                extractor.selectTrack(i);
                long first = -1;
                long last = -1;
                int count = 0;
                java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(256 * 1024);
                while (true) {
                    int size = extractor.readSampleData(buffer, 0);
                    if (size < 0) break;
                    long pts = extractor.getSampleTime();
                    if (first < 0) first = pts;
                    last = pts;
                    count++;
                    extractor.advance();
                    if (count > 20000) break;
                }
                extractor.unselectTrack(i);
                report.append("track#").append(i).append(" mime=").append(mime)
                        .append(" durationUs=").append(durationUs)
                        .append(" samples=").append(count)
                        .append(" firstUs=").append(first)
                        .append(" lastUs=").append(last).append("\n");
            }
        } catch (Exception e) {
            report.append("STATS ERROR ").append(e.getClass().getSimpleName())
                    .append(": ").append(e.getMessage()).append("\n");
        } finally {
            extractor.release();
        }
        return report.toString();
    }

    private void runMixedPackTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder("MIXED PACK TEST\n");
            File intermediate = null;
            try {
                File source = new File("/storage/emulated/0/Download/duration_test.mp4");
                if (!source.isFile()) throw new IOException("Falta duration_test.mp4");
                long duration = FrameExtractor.durationMs(this, Uri.fromFile(source));
                java.util.LinkedHashSet<Integer> selected = new java.util.LinkedHashSet<>();
                selected.add(10);
                selected.add(5);
                StickerPlan plan = StickerPlan.build(duration, 0, duration, selected);
                report.append("duration=").append(duration)
                        .append(" plan=").append(plan.segments.size()).append(" [")
                        .append(plan.summary()).append("] used=").append(plan.usedMs)
                        .append(" left=").append(plan.leftoverMs).append("\n");
                if (plan.isEmpty()) throw new IOException("Plan vacío");
                intermediate = new File(getCacheDir(), "mixed_" + System.currentTimeMillis()
                        + ".mp4");
                StickerTranscoder.transcode(this, Uri.fromFile(source), intermediate,
                        false, plan.usedMs * 1000L, 0, CropSettings.center(), null);
                StickerPackBuilder.Pack pack = StickerPackBuilder.buildAnimatedSegments(
                        this, intermediate, "mixed_test", plan.segments, 0, null);
                report.append("pack=").append(pack.id).append(" stickers=")
                        .append(pack.stickers.size()).append(" name=").append(pack.name)
                        .append("\n");
                for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                    File file = new File(StickerPackBuilder.dir(this, pack.id),
                            sticker.fileName);
                    report.append("  ").append(sticker.fileName).append(" size=")
                            .append(file.length()).append("\n");
                }
            } catch (Exception e) {
                report.append("MIXED PACK ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage()).append("\n");
            } finally {
                if (intermediate != null) intermediate.delete();
            }
            writeTestReport("mixed_pack_test.txt", report.toString());
        }, "mixed-pack-test").start();
    }

    private void runPlanTest() {
        StringBuilder report = new StringBuilder("PLAN TEST\n");
        long[][] cases = {
                {60000, 0, 60000},
                {70000, 0, 70000},
                {31000, 0, 31000},
                {4000, 0, 4000},
                {120000, 25000, 95000}
        };
        int[][] selections = {
                {30}, {20}, {10}, {5},
                {30, 10}, {20, 10}, {30, 20}, {30, 20, 10}
        };
        for (long[] data : cases) {
            for (int[] selection : selections) {
                java.util.LinkedHashSet<Integer> selected = new java.util.LinkedHashSet<>();
                for (int value : selection) selected.add(value);
                StickerPlan plan = StickerPlan.build(data[0], data[1], data[2], selected);
                report.append("V=").append(data[0]).append(" trim=").append(data[1])
                        .append("-").append(data[2]).append(" sel=")
                        .append(plan.selectionSummary()).append(" -> ")
                        .append(plan.segments.size()).append(" stickers [")
                        .append(plan.summary()).append("] used=")
                        .append(StickerPlan.format(plan.usedMs)).append(" left=")
                        .append(StickerPlan.format(plan.leftoverMs)).append("\n");
            }
        }
        writeTestReport("plan_test.txt", report.toString());
    }

    private void runDurationPlanTest() {
        StickerPlan plan = StickerPlan.build(sourceDurationMs, fragmentStartMs,
                fragmentEndMs, motionSelectedDurations);
        String text = "DURATION PLAN\n"
                + "original=" + sourceDurationMs + " ms\n"
                + "trim=" + fragmentStartMs + "-" + fragmentEndMs + " ms\n"
                + "effective=" + plan.effectiveMs + " ms\n"
                + "selected=" + plan.selectionSummary() + "\n"
                + "stickers=" + plan.segments.size() + "\n"
                + "summary=" + plan.summary() + "\n"
                + "used=" + plan.usedMs + " ms\n"
                + "left=" + plan.leftoverMs + " ms\n"
                + plan.intervalsText();
        writeTestReport("duration_plan_test.txt", text);
    }

    private void runCropTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder("CROP TEST\n");
            File out = new File(getCacheDir(), "crop_test.mp4");
            CropSettings old = videoCrop;
            try {
                if (selectedVideo == null) throw new IOException("Sin vídeo seleccionado");
                long duration = sourceDurationMs > 0 ? sourceDurationMs
                        : FrameExtractor.durationMs(this, selectedVideo);
                long time = Math.max(0, duration / 2);
                CropSettings center = CropSettings.center();
                CropSettings custom = new CropSettings(0.30f, 0.35f, 1.5f);
                Bitmap a = FrameExtractor.frameAt(this, selectedVideo, time, 128, center);
                Bitmap b = FrameExtractor.frameAt(this, selectedVideo, time, 128, custom);
                String ha = bitmapHash(a);
                String hb = bitmapHash(b);
                a.recycle();
                b.recycle();
                report.append("FRAMES center=").append(shortHash(ha))
                        .append(" custom=").append(shortHash(hb))
                        .append(" different=").append(!ha.equals(hb)).append("\n");
                videoCrop = custom;
                long maxUs = Math.min(2_000_000L, Math.max(500_000L, duration * 1000L / 2));
                StickerTranscoder.Result result = StickerTranscoder.transcode(
                        this, selectedVideo, out, false, maxUs, 0, custom, null);
                MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                try {
                    retriever.setDataSource(out.getAbsolutePath());
                    String w = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                    String h = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                    String d = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_DURATION);
                    report.append("TRANSCODE size=").append(out.length())
                            .append(" width=").append(w).append(" height=").append(h)
                            .append(" duration=").append(d)
                            .append(" result=").append(result.width).append("x")
                            .append(result.height).append("\n");
                } finally {
                    retriever.release();
                }
            } catch (Exception e) {
                report.append("CROP ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage()).append("\n");
            } finally {
                videoCrop = old;
                out.delete();
            }
            writeTestReport("crop_test.txt", report.toString());
        }, "crop-test").start();
    }

    private String bitmapHash(Bitmap bitmap) {
        if (bitmap == null) return "null";
        int[] pixels = new int[bitmap.getWidth() * bitmap.getHeight()];
        bitmap.getPixels(pixels, 0, bitmap.getWidth(), 0, 0,
                bitmap.getWidth(), bitmap.getHeight());
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            ByteBuffer buffer = ByteBuffer.allocate(pixels.length * 4);
            for (int pixel : pixels) buffer.putInt(pixel);
            byte[] hash = digest.digest(buffer.array());
            StringBuilder hex = new StringBuilder();
            for (byte value : hash) hex.append(String.format(Locale.US, "%02x", value));
            return hex.toString();
        } catch (Exception e) {
            return String.valueOf(java.util.Arrays.hashCode(pixels));
        }
    }

    private void runThemeMatrixTest() {
        new Thread(() -> {
            int originalMode = ThemeManager.getMode(this);
            int originalStyle = ThemeManager.getUiStyle(this);
            StringBuilder report = new StringBuilder("THEME MATRIX\n");
            int[] modes = {ThemeManager.MODE_CUSTOM, ThemeManager.MODE_AMOLED,
                    ThemeManager.MODE_YOU, ThemeManager.MODE_LIGHT, ThemeManager.MODE_DARK};
            String[] modeNames = {"CUSTOM", "AMOLED", "YOU", "LIGHT", "DARK"};
            int[] styles = {ThemeManager.STYLE_M3, ThemeManager.STYLE_GLASS,
                    ThemeManager.STYLE_MIUIX};
            String[] styleNames = {"M3", "GLASS", "MIUIX"};
            try {
                for (int i = 0; i < modes.length; i++) {
                    for (int j = 0; j < styles.length; j++) {
                        ThemeManager.setMode(this, modes[i]);
                        ThemeManager.setUiStyle(this, styles[j]);
                        com.dujani.soundsticker.dashboard.DashboardTheme.Scheme s =
                                com.dujani.soundsticker.dashboard.DashboardTheme.scheme(this);
                        report.append(modeNames[i]).append("/").append(styleNames[j])
                                .append(" bg=").append(Integer.toHexString(s.bgTop))
                                .append(" card=").append(Integer.toHexString(s.glassStrong))
                                .append(" text=").append(Integer.toHexString(s.text))
                                .append(" accent=").append(Integer.toHexString(s.accent))
                                .append(" corner=").append(s.cornerScale)
                                .append(" opacity=").append(s.cardOpacity)
                                .append("\n");
                    }
                }
            } finally {
                ThemeManager.setMode(this, originalMode);
                ThemeManager.setUiStyle(this, originalStyle);
            }
            writeTestReport("theme_matrix_test.txt", report.toString());
        }, "theme-matrix").start();
    }

    private void runDashboardTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder();
            try {
                com.dujani.soundsticker.dashboard.DashboardState state =
                        com.dujani.soundsticker.dashboard.DashboardRepository.collect(this);
                com.dujani.soundsticker.dashboard.DeviceSnapshot d = state.device;
                com.dujani.soundsticker.dashboard.AppVersionInfo a = state.app;
                com.dujani.soundsticker.dashboard.CompatibilityResult c =
                        state.compatibility;
                report.append("DASHBOARD\n");
                if (d != null) {
                    report.append("DEVICE manufacturer=").append(d.manufacturer)
                            .append(" model=").append(d.model)
                            .append(" display=").append(d.modelDisplay())
                            .append(" brand=").append(d.brand)
                            .append(" device=").append(d.device)
                            .append(" release=").append(d.androidRelease)
                            .append(" sdk=").append(d.sdkInt)
                            .append(" dark=").append(d.darkTheme).append("\n");
                }
                if (a != null) {
                    report.append("APP label=").append(a.label)
                            .append(" pkg=").append(a.packageName)
                            .append(" version=").append(a.versionName)
                            .append(" code=").append(a.versionCode)
                            .append(" build=").append(a.buildType)
                            .append(" error=").append(a.error).append("\n");
                }
                for (com.dujani.soundsticker.dashboard.WhatsAppInfo w : state.whatsApps) {
                    report.append("WA ").append(w.packageName)
                            .append(" installed=").append(w.installed)
                            .append(" enabled=").append(w.enabled)
                            .append(" intent=").append(w.intentCompatible)
                            .append(" version=").append(w.versionName)
                            .append(" code=").append(w.versionCode)
                            .append(" minSdk=").append(w.minSdk)
                            .append(" targetSdk=").append(w.targetSdk)
                            .append(" status=").append(w.status)
                            .append(" detail=").append(w.detail).append("\n");
                }
                if (c != null) {
                    report.append("COMPAT min=").append(c.minSdk)
                            .append(" target=").append(c.targetSdk)
                            .append(" device=").append(c.deviceSdk)
                            .append(" compatible=").append(c.compatible)
                            .append(" targetAbove=").append(c.targetAboveDevice)
                            .append(" whatsappReady=").append(c.whatsAppReady)
                            .append(" error=").append(c.error).append("\n");
                }
                report.append("API_MAP");
                for (int sdk = 21; sdk <= 37; sdk += 5) {
                    report.append(" ").append(sdk).append("=")
                            .append(com.dujani.soundsticker.dashboard.AndroidVersionMapper
                                    .shortName(sdk));
                }
                report.append(" 99=").append(com.dujani.soundsticker.dashboard
                        .AndroidVersionMapper.shortName(99));
                report.append("\nERROR=").append(state.error);
            } catch (Exception e) {
                report.append("DASHBOARD ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage());
            }
            writeTestReport("dashboard_test.txt", report.toString());
        }, "dashboard-test").start();
    }

    private void runExportTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder();
            try {
                StickerPackBuilder.Pack pack = StickerPackBuilder.lastPack(this);
                if (pack == null) throw new IOException("No hay pack guardado");
                if (pack.stickers.isEmpty()) throw new IOException("Pack sin stickers");
                StickerPackBuilder.StickerFile first = pack.stickers.get(0);
                File zip = UniversalZip.writeZip(this, pack, pack.stickers,
                        null, null, null);
                File stkPackage = UniversalZip.writeStkPackage(this, pack,
                        null, null, null);
                File stkSingle = UniversalZip.writeStkSingle(this, pack, first,
                        null, null, null);
                File webp = UniversalZip.writeWebpSingle(this, pack, first);
                report.append("EXPORT pack=").append(pack.id).append("\n")
                        .append("ZIP ").append(zip.getName()).append(" size=")
                        .append(zip.length()).append(" stkJson=")
                        .append(zipHas(zip, "stk.json")).append("\n")
                        .append("STK_PACKAGE ").append(stkPackage.getName())
                        .append(" size=").append(stkPackage.length())
                        .append(" stkJson=").append(zipHas(stkPackage, "stk.json"))
                        .append(" type=").append(stkType(stkPackage)).append("\n")
                        .append("STK_SINGLE ").append(stkSingle.getName())
                        .append(" size=").append(stkSingle.length())
                        .append(" stkJson=").append(zipHas(stkSingle, "stk.json"))
                        .append(" type=").append(stkType(stkSingle)).append("\n")
                        .append("WEBP ").append(webp.getName()).append(" size=")
                        .append(webp.length()).append(" header=").append(webpHeader(webp))
                        .append("\n");
                UniversalZip.Content content = UniversalZip.read(this, stkPackage,
                        "export_test.stk");
                report.append("IMPORT_STK_PACKAGE pack=")
                        .append(content.pack == null ? "null" : content.pack.id)
                        .append(" stickers=")
                        .append(content.pack == null ? 0 : content.pack.stickers.size())
                        .append(" type=").append(content.stkType).append("\n");
                UniversalZip.Content single = UniversalZip.read(this, stkSingle,
                        "export_test_single.stk");
                report.append("IMPORT_STK_SINGLE pack=")
                        .append(single.pack == null ? "null" : single.pack.id)
                        .append(" stickers=")
                        .append(single.pack == null ? 0 : single.pack.stickers.size())
                        .append(" type=").append(single.stkType).append("\n");
                android.content.SharedPreferences counters = getSharedPreferences(
                        "file_counters", MODE_PRIVATE);
                report.append("COUNTERS ZIP=")
                        .append(counters.getInt("ZIP_COUNTER", 0))
                        .append(" STK_PACKAGE=")
                        .append(counters.getInt("STK_PACKAGE_COUNTER", 0))
                        .append(" STK_SINGLE=")
                        .append(counters.getInt("STK_SINGLE_COUNTER", 0))
                        .append(" WEBP=")
                        .append(counters.getInt("WEBP_SINGLE_COUNTER", 0));
            } catch (Exception e) {
                report.append("EXPORT ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage());
            }
            writeTestReport("export_test.txt", report.toString());
        }, "export-test").start();
    }

    private boolean zipHas(File file, String name) {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file)) {
            return zip.getEntry(name) != null;
        } catch (Exception e) {
            return false;
        }
    }

    private String stkType(File file) {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file)) {
            java.util.zip.ZipEntry entry = zip.getEntry("stk.json");
            if (entry == null) return "none";
            try (InputStream in = zip.getInputStream(entry)) {
                org.json.JSONObject json = new org.json.JSONObject(new String(
                        in.readNBytes(1024 * 1024), java.nio.charset.StandardCharsets.UTF_8));
                return json.optString("format", "?") + "/" + json.optString("type", "?");
            }
        } catch (Exception e) {
            return "error";
        }
    }

    private String webpHeader(File file) {
        try (InputStream in = new FileInputStream(file)) {
            byte[] header = new byte[12];
            if (in.read(header) != header.length) return "short";
            return new String(header, 0, 4, java.nio.charset.StandardCharsets.US_ASCII)
                    + "/" + new String(header, 8, 4,
                    java.nio.charset.StandardCharsets.US_ASCII);
        } catch (Exception e) {
            return "error";
        }
    }

    private void runTrashTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder();
            File shared = new File(getFilesDir(), "shared");
            File source = new File(shared, "trash_test_source.bin");
            try {
                byte[] data = new byte[128 * 1024];
                for (int i = 0; i < data.length; i++) data[i] = (byte) (i * 17);
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(source)) {
                    out.write(data);
                }
                long originalLength = source.length();
                TrashManager.Entry entry = TrashManager.moveToTrash(this, source);
                boolean sourceGone = !source.exists();
                boolean inTrash = entry.trashFile(this).isFile();
                int listed = TrashManager.list(this).size();
                long trashLength = entry.trashFile(this).length();

                TrashManager.Result restore = TrashManager.restore(this,
                        java.util.Collections.singletonList(entry),
                        TrashManager.ConflictPolicy.KEEP_BOTH);
                File restored = entry.targetFile(this);
                long restoredLength = restored.isFile() ? restored.length() : -1;
                boolean restoredOk = restored.isFile() && restored.length() == originalLength;
                byte[] restoredBytes = new byte[(int) Math.min(restoredLength, 64)];
                if (restored.isFile()) {
                    try (InputStream in = new FileInputStream(restored)) {
                        int read = in.read(restoredBytes);
                        if (read < restoredBytes.length) {
                            restoredBytes = java.util.Arrays.copyOf(restoredBytes, Math.max(0, read));
                        }
                    }
                }
                boolean contentOk = restoredBytes.length > 0
                        && restoredBytes[0] == data[0]
                        && restoredBytes[restoredBytes.length - 1]
                        == data[restoredBytes.length - 1];

                TrashManager.Entry second = TrashManager.moveToTrash(this, restored);
                TrashManager.Result permanent = TrashManager.deletePermanently(this,
                        java.util.Collections.singletonList(second));
                boolean permanentlyGone = !second.trashFile(this).exists();
                int after = TrashManager.list(this).size();

                report.append("TRASH sourceGone=").append(sourceGone)
                        .append(" inTrash=").append(inTrash)
                        .append(" listed=").append(listed)
                        .append(" originalLength=").append(originalLength)
                        .append(" trashLength=").append(trashLength)
                        .append(" restoreOk=").append(restore.ok)
                        .append(" restoredLength=").append(restoredLength)
                        .append(" restoredOk=").append(restoredOk)
                        .append(" contentOk=").append(contentOk)
                        .append(" permanent=").append(permanent.ok)
                        .append(" permanentlyGone=").append(permanentlyGone)
                        .append(" after=").append(after);
            } catch (Exception e) {
                report.append("TRASH ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage());
            } finally {
                source.delete();
            }
            writeTestReport("trash_test.txt", report.toString());
        }, "trash-test").start();
    }

    private void runTrashMediaTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder();
            File shared = new File(getFilesDir(), "shared");
            try {
                File webpSource = findFirst(new File(getFilesDir(), "stickerpacks"),
                        ".webp", 2);
                File videoSource = findFirst(new File(getFilesDir(), "motion"),
                        ".mp4", 2);
                report.append(testTrashMedia(shared, webpSource, "webp"));
                report.append("\n");
                report.append(testTrashMedia(shared, videoSource, "mp4"));
            } catch (Exception e) {
                report.append("MEDIA TRASH ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage());
            }
            writeTestReport("trash_media_test.txt", report.toString());
        }, "trash-media-test").start();
    }

    private String testTrashMedia(File shared, File source, String label) {
        if (source == null || !source.isFile()) return label + ": no source";
        File test = new File(shared, "media_test." + label);
        try {
            copyFile(source, test);
            String before = sha256(test);
            long size = test.length();
            TrashManager.Entry entry = TrashManager.moveToTrash(this, test);
            String inTrash = sha256(entry.trashFile(this));
            TrashManager.Result restore = TrashManager.restore(this,
                    java.util.Collections.singletonList(entry),
                    TrashManager.ConflictPolicy.KEEP_BOTH);
            File restored = entry.targetFile(this);
            String after = sha256(restored);
            boolean ok = before.equals(inTrash) && before.equals(after)
                    && restored.length() == size && restore.ok == 1;
            return label + " size=" + size + " ok=" + ok
                    + " before=" + shortHash(before) + " trash=" + shortHash(inTrash)
                    + " after=" + shortHash(after);
        } catch (Exception e) {
            return label + " ERROR " + e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            test.delete();
            new File(shared, "media_test." + label).delete();
        }
    }

    private File findFirst(File dir, String extension, int depth) {
        if (dir == null || depth < 0) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(extension)) return file;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                File found = findFirst(file, extension, depth - 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void copyFile(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from);
             OutputStream out = new java.io.FileOutputStream(to)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        }
    }

    private String sha256(File file) throws Exception {
        java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) digest.update(buffer, 0, read);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(Locale.US, "%02x", b));
        return hex.toString();
    }

    private String shortHash(String hash) {
        return hash == null ? "null" : hash.substring(0, Math.min(12, hash.length()));
    }

    private void runTrashConflictTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder();
            File shared = new File(getFilesDir(), "shared");
            File source = new File(shared, "conflict_test.bin");
            try {
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(source)) {
                    out.write("ORIGINAL".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                TrashManager.Entry entry = TrashManager.moveToTrash(this, source);
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(source)) {
                    out.write("NUEVO".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                TrashManager.Result result = TrashManager.restore(this,
                        java.util.Collections.singletonList(entry),
                        TrashManager.ConflictPolicy.KEEP_BOTH);
                File restored = new File(shared, "conflict_test (restaurado 1).bin");
                report.append("CONFLICT restore=").append(result.ok)
                        .append(" originalExists=").append(source.isFile())
                        .append(" restoredExists=").append(restored.isFile())
                        .append(" originalBytes=").append(source.length())
                        .append(" restoredBytes=").append(restored.length())
                        .append(" originalText=").append(readSmall(source))
                        .append(" restoredText=").append(readSmall(restored));
            } catch (Exception e) {
                report.append("CONFLICT ERROR ").append(e.getClass().getSimpleName())
                        .append(": ").append(e.getMessage());
            } finally {
                source.delete();
                new File(shared, "conflict_test (restaurado 1).bin").delete();
            }
            writeTestReport("trash_conflict.txt", report.toString());
        }, "trash-conflict").start();
    }

    private String readSmall(File file) {
        try (InputStream in = new FileInputStream(file)) {
            byte[] data = in.readNBytes(64);
            return new String(data, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "error";
        }
    }

    private void runTrashPersistWrite() {
        new Thread(() -> {
            String report;
            try {
                File shared = new File(getFilesDir(), "shared");
                File source = new File(shared, "trash_persist_source.bin");
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(source)) {
                    out.write("PERSISTENCIA PAPELERA 1234567890".getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
                }
                TrashManager.Entry entry = TrashManager.moveToTrash(this, source);
                report = "TRASH WRITE id=" + entry.id + " name=" + entry.displayName
                        + " trash=" + entry.trashName + " list="
                        + TrashManager.list(this).size();
            } catch (Exception e) {
                report = "TRASH WRITE ERROR " + e.getClass().getSimpleName() + ": "
                        + e.getMessage();
            }
            writeTestReport("trash_persist_write.txt", report);
        }, "trash-persist-write").start();
    }

    private void runTrashPersistRead() {
        new Thread(() -> {
            List<TrashManager.Entry> entries = TrashManager.list(this);
            StringBuilder report = new StringBuilder("TRASH READ count=")
                    .append(entries.size());
            for (TrashManager.Entry entry : entries) {
                report.append("\n").append(entry.displayName)
                        .append(" size=").append(entry.size)
                        .append(" trash=").append(entry.trashName)
                        .append(" exists=").append(entry.trashFile(this).isFile());
            }
            writeTestReport("trash_persist_read.txt", report.toString());
        }, "trash-persist-read").start();
    }

    /**
     * Simula exactamente las consultas que hace WhatsApp al provider oficial:
     * metadata, metadata/id, stickers/id y stickers_asset/id/archivo.
     */
    private void runOfficialContractTest() {
        new Thread(() -> {
            StringBuilder report = new StringBuilder("OFFICIAL CONTRACT TEST\n");
            try {
                Bitmap bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(0xFF101820);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setColor(0xFF25D366);
                canvas.drawCircle(256, 256, 190, paint);
                paint.setColor(0xFFFFFFFF);
                paint.setTextSize(64);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("TEST", 256, 286, paint);
                StickerPackBuilder.Pack pack = StickerPackBuilder.buildFromBitmap(
                        this, bitmap, "contrato-oficial");
                bitmap.recycle();
                String packId = pack.id;
                writeTestReport("official_pack_id.txt", packId);
                report.append("pack=").append(packId).append(" stickers=")
                        .append(pack.stickers.size()).append(" animated=")
                        .append(pack.animated).append("\n");

                Uri all = Uri.parse("content://" + StickerPackBuilder.AUTHORITY
                        + "/metadata");
                try (Cursor cursor = getContentResolver().query(all, null, null, null, null)) {
                    report.append("metadata rows=")
                            .append(cursor == null ? -1 : cursor.getCount()).append("\n");
                    if (cursor != null) {
                        while (cursor.moveToNext()) {
                            report.append("  id=").append(cursor.getString(cursor
                                    .getColumnIndexOrThrow(StickerPackProvider.COL_PACK_IDENTIFIER)))
                                    .append(" name=").append(cursor.getString(cursor
                                    .getColumnIndexOrThrow(StickerPackProvider.COL_PACK_NAME)))
                                    .append(" icon=").append(cursor.getString(cursor
                                    .getColumnIndexOrThrow(StickerPackProvider.COL_PACK_ICON)))
                                    .append(" version=").append(cursor.getString(cursor
                                    .getColumnIndexOrThrow(StickerPackProvider.COL_IMAGE_DATA_VERSION)))
                                    .append(" animated=").append(cursor.getInt(cursor
                                    .getColumnIndexOrThrow(StickerPackProvider.COL_ANIMATED)))
                                    .append("\n");
                        }
                    }
                }
                Uri one = Uri.parse("content://" + StickerPackBuilder.AUTHORITY
                        + "/metadata/" + packId);
                try (Cursor cursor = getContentResolver().query(one, null, null, null, null)) {
                    report.append("metadata/id rows=")
                            .append(cursor == null ? -1 : cursor.getCount()).append("\n");
                }
                Uri stickers = Uri.parse("content://" + StickerPackBuilder.AUTHORITY
                        + "/stickers/" + packId);
                int stickerRows = 0;
                try (Cursor cursor = getContentResolver().query(
                        stickers, null, null, null, null)) {
                    if (cursor != null) {
                        stickerRows = cursor.getCount();
                        while (cursor.moveToNext()) {
                            String file = cursor.getString(cursor.getColumnIndexOrThrow(
                                    StickerPackProvider.COL_STICKER_FILE));
                            String emoji = cursor.getString(cursor.getColumnIndexOrThrow(
                                    StickerPackProvider.COL_STICKER_EMOJI));
                            Uri asset = Uri.parse("content://" + StickerPackBuilder.AUTHORITY
                                    + "/stickers_asset/" + packId + "/" + file);
                            byte[] data;
                            try (java.io.InputStream in =
                                         getContentResolver().openInputStream(asset)) {
                                if (in == null) throw new java.io.IOException("null stream");
                                java.io.ByteArrayOutputStream out =
                                        new java.io.ByteArrayOutputStream();
                                byte[] buffer = new byte[16 * 1024];
                                int read;
                                while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
                                data = out.toByteArray();
                            }
                            BitmapFactory.Options bounds = new BitmapFactory.Options();
                            bounds.inJustDecodeBounds = true;
                            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
                            boolean good = data.length > 0
                                    && "image/webp".equals(getContentResolver().getType(asset))
                                    && bounds.outWidth == 512 && bounds.outHeight == 512;
                            report.append("  asset ").append(file).append(" bytes=")
                                    .append(data.length).append(" mime=")
                                    .append(getContentResolver().getType(asset))
                                    .append(" size=").append(bounds.outWidth).append("x")
                                    .append(bounds.outHeight)
                                    .append(good ? " OK" : " BAD").append(" emoji=")
                                    .append(emoji).append("\n");
                        }
                    }
                }
                report.append("stickers rows=").append(stickerRows).append("\n");
                Uri tray = Uri.parse("content://" + StickerPackBuilder.AUTHORITY
                        + "/stickers_asset/" + packId + "/" + pack.trayFile);
                byte[] trayBytes;
                try (java.io.InputStream in = getContentResolver().openInputStream(tray)) {
                    if (in == null) throw new java.io.IOException("null tray");
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] buffer = new byte[16 * 1024];
                    int read;
                    while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
                    trayBytes = out.toByteArray();
                }
                BitmapFactory.Options trayBounds = new BitmapFactory.Options();
                trayBounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(trayBytes, 0, trayBytes.length, trayBounds);
                report.append("tray bytes=").append(trayBytes.length).append(" mime=")
                        .append(getContentResolver().getType(tray)).append(" size=")
                        .append(trayBounds.outWidth).append("x").append(trayBounds.outHeight)
                        .append("\n");

                for (WhatsAppStickerApi.Target target : WhatsAppStickerApi.targets(this)) {
                    report.append("target ").append(target.packageName).append(" version=")
                            .append(target.versionName).append(" installed=")
                            .append(target.installed).append(" addIntent=")
                            .append(target.addIntent).append(" whitelistProvider=")
                            .append(target.whitelistProvider).append(" state=")
                            .append(WhatsAppStickerApi.statusLabel(
                                    WhatsAppStickerApi.queryWhitelist(this,
                                            target.packageName, packId)))
                            .append("\n");
                }
                report.append("RESULT provider=OK\n");
            } catch (Exception e) {
                report.append("RESULT provider=ERROR ")
                        .append(e.getClass().getSimpleName()).append(": ")
                        .append(e.getMessage()).append("\n");
            }
            writeTestReport("official_contract_test.txt", report.toString());
        }, "official-contract").start();
    }

    /** Crea un pack real y abre la pantalla oficial de WhatsApp para añadirlo. */
    private void runOfficialAddTest(final String requestedTarget) {
        new Thread(() -> {
            try {
                Bitmap bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(0xFF0B3D2E);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setColor(0xFF25D366);
                canvas.drawCircle(256, 256, 190, paint);
                paint.setColor(0xFFFFFFFF);
                paint.setTextSize(72);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("ADD", 256, 282, paint);
                final StickerPackBuilder.Pack pack = StickerPackBuilder.buildFromBitmap(
                        this, bitmap, "add-oficial");
                bitmap.recycle();
                writeTestReport("official_pack_id.txt", pack.id);
                String target = requestedTarget;
                if (target == null || target.isEmpty()) {
                    for (WhatsAppStickerApi.Target candidate
                            : WhatsAppStickerApi.targets(this)) {
                        if (candidate.installed && candidate.enabled
                                && candidate.addIntent) {
                            target = candidate.packageName;
                            break;
                        }
                    }
                }
                final String finalTarget = target;
                runOnUiThread(() -> {
                    if (finalTarget == null) {
                        setStatus("ERROR\nNingún WhatsApp acepta ENABLE_STICKER_PACK");
                        return;
                    }
                    launchAddPack(pack, finalTarget);
                });
            } catch (Exception e) {
                writeTestReport("official_add_test.txt", "ERROR "
                        + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }, "official-add").start();
    }

    /** Genera un ZIP y un STK válidos para probar el buscador. */
    private void makeTestZip() {
        new Thread(() -> {
            try {
                Bitmap bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(0xFF10232E);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setColor(0xFF25D366);
                canvas.drawCircle(256, 256, 180, paint);
                paint.setColor(0xFFFFFFFF);
                paint.setTextSize(58);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("ZIP", 256, 276, paint);
                StickerPackBuilder.Pack pack = StickerPackBuilder.buildFromBitmap(
                        this, bitmap, "buscador-test");
                bitmap.recycle();
                File zip = UniversalZip.writeZip(this, pack, pack.stickers,
                        null, null, null);
                File stk = UniversalZip.writeStkPackage(this, pack, null, null, null);
                writeTestReport("test_zip.txt", zip.getAbsolutePath() + "\n"
                        + stk.getAbsolutePath());
            } catch (Exception e) {
                writeTestReport("test_zip.txt", "ERROR "
                        + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }, "test-zip").start();
    }

    /** Crea un pack animado real (3 stickers de 5 s) y abre WhatsApp. */
    private void runOfficialAnimatedAddTest(final String requestedTarget,
                                            final String requestedPath) {
        new Thread(() -> {
            try {
                File source = requestedPath == null || requestedPath.isEmpty()
                        ? new File("/storage/emulated/0/Download/anim_test.mp4")
                        : new File(requestedPath);
                if (!source.isFile()) {
                    source = new File("/sdcard/Download/anim_test.mp4");
                }
                if (!source.isFile()) {
                    writeTestReport("official_anim_test.txt",
                            "ERROR falta /sdcard/Download/anim_test.mp4");
                    return;
                }
                final StickerPackBuilder.Pack pack = StickerPackBuilder.buildAnimated(
                        this, source, source.getName(), 5, 15, 3, null);
                writeTestReport("official_pack_id.txt", pack.id);
                String target = requestedTarget;
                if (target == null || target.isEmpty()) target = "com.whatsapp";
                final String finalTarget = target;
                runOnUiThread(() -> launchAddPack(pack, finalTarget));
            } catch (Exception e) {
                writeTestReport("official_anim_test.txt", "ERROR "
                        + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }, "official-anim-add").start();
    }

    /** Verifica con el provider público si WhatsApp incorporó el pack. */
    private void runOfficialVerifyTest(final String requestedId) {
        new Thread(() -> {
            String packId = requestedId;
            if (packId == null || packId.isEmpty()) {
                try {
                    packId = new String(java.nio.file.Files.readAllBytes(
                            new File(getFilesDir(), "official_pack_id.txt").toPath()),
                            java.nio.charset.StandardCharsets.UTF_8).trim();
                } catch (Exception ignored) {
                }
            }
            StringBuilder report = new StringBuilder("OFFICIAL VERIFY\npack=")
                    .append(packId).append("\n");
            for (WhatsAppStickerApi.Target target : WhatsAppStickerApi.targets(this)) {
                int state = WhatsAppStickerApi.queryWhitelist(this,
                        target.packageName, packId);
                report.append(target.packageName).append(" ").append(target.label)
                        .append(" whitelist=").append(state).append(" (")
                        .append(WhatsAppStickerApi.statusLabel(state)).append(")\n");
            }
            writeTestReport("official_verify.txt", report.toString());
        }, "official-verify").start();
    }

    private void writeTestReport(String name, String text) {
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                new java.io.File(getFilesDir(), name))) {
            out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    private void runProviderTest() {
        new Thread(() -> {
            List<File> files = collectShareableFiles();
            StringBuilder report = new StringBuilder("PROVIDER TEST files=")
                    .append(files.size()).append("\n");
            int ok = 0;
            int bad = 0;
            for (File file : files) {
                try {
                    android.net.Uri uri = StickerPackShare.uriFor(this, file);
                    long total = 0;
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IOException("openInputStream null");
                        byte[] buffer = new byte[64 * 1024];
                        int read;
                        while ((read = in.read(buffer)) > 0) total += read;
                    }
                    String mime = getContentResolver().getType(uri);
                    boolean good = total == file.length() && total > 0 && mime != null;
                    if (good) ok++; else bad++;
                    report.append(good ? "OK " : "BAD ")
                            .append(file.getName()).append(" size=").append(file.length())
                            .append(" read=").append(total).append(" mime=").append(mime)
                            .append(" uri=").append(uri).append("\n");
                } catch (Exception e) {
                    bad++;
                    report.append("ERR ").append(file.getName()).append(" ")
                            .append(e.getClass().getSimpleName()).append(": ")
                            .append(e.getMessage()).append("\n");
                }
            }
            report.append("RESULT ok=").append(ok).append(" bad=").append(bad);
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                    new java.io.File(getFilesDir(), "provider_test.txt"))) {
                out.write(report.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception ignored) {
            }
        }, "provider-test").start();
    }

    private void showShareCenter() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        TextView title = new TextView(this);
        title.setText("CENTRO DE ARCHIVOS");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        final List<File> files = collectShareableFiles();
        final int trashCount = TrashManager.list(this).size();
        TextView hint = new TextView(this);
        hint.setText(files.isEmpty()
                ? "Todavía no hay archivos generados. Crea un pack, un ZIP o un sticker."
                : files.size() + " archivos generados. Comparte, guarda con el selector "
                + "de carpetas de Android (SAF) o abre con un explorador externo.\n"
                + "Papelera: " + trashCount + " archivo" + (trashCount == 1 ? "" : "s") + ".");
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(6), 0, dp(8));
        panel.addView(hint);

        Button export = action("EXPORTAR CON FORMATO… (ZIP / STK / WEBP)",
                true, GREEN, contrastText(GREEN));
        export.setOnClickListener(v -> {
            dialog.dismiss();
            StickerPackBuilder.Pack pack = StickerPackBuilder.lastPack(this);
            if (pack == null || pack.stickers.isEmpty()) {
                Toast.makeText(this, "Crea un pack primero", Toast.LENGTH_LONG).show();
                return;
            }
            showExportFormatDialog(pack, new ArrayList<>(pack.stickers),
                    exportedFile, exportedFile == null ? null : exportedFile.getName(),
                    null);
        });
        panel.addView(export, lpMatchWrapTop(dp(8)));

        Button addLast = action("AÑADIR ÚLTIMO PACK A WHATSAPP (API OFICIAL)",
                false, GREEN, GREEN);
        addLast.setOnClickListener(v -> {
            StickerPackBuilder.Pack last = StickerPackBuilder.lastPack(this);
            if (last == null || last.stickers.isEmpty()) {
                Toast.makeText(this, "Crea un pack primero", Toast.LENGTH_LONG).show();
                return;
            }
            dialog.dismiss();
            showAddPackModes(last);
        });
        panel.addView(addLast, lpMatchWrapTop(dp(6)));

        if (!files.isEmpty()) {
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            for (File file : files) {
                list.addView(shareFileRow(dialog, file), lpMatchWrapTop(dp(6)));
            }
            ScrollView scroll = new ScrollView(this);
            scroll.addView(list);
            LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(400));
            panel.addView(scroll, scrollLp);
        }

        Button clean = action("LIMPIAR CENTRO DE ARCHIVOS", true, RED, contrastText(RED));
        clean.setOnClickListener(v -> {
            dialog.dismiss();
            showCleanupDialog();
        });
        panel.addView(clean, lpMatchWrapTop(dp(10)));

        Button trash = action("PAPELERA DE RECICLAJE (" + trashCount + ")", false,
                AMBER, AMBER);
        trash.setOnClickListener(v -> {
            dialog.dismiss();
            showTrashDialog();
        });
        panel.addView(trash, lpMatchWrapTop(dp(6)));

        Button close = action("CERRAR", false, STROKE, TEXT);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(10)));
        showDialogWindow(dialog, panel);
    }

    void showExportFormatFor(final StickerPackBuilder.Pack pack,
                             final List<StickerPackBuilder.StickerFile> stickers) {
        showExportFormatDialog(pack, stickers, exportedFile,
                exportedFile == null ? null : exportedFile.getName(), null);
    }

    private void showExportFormatDialog(final StickerPackBuilder.Pack pack,
                                        final List<StickerPackBuilder.StickerFile> stickers,
                                        final File media, final String mediaName,
                                        final SoundStickerWriter.SoundSticker sound) {
        if (pack == null || stickers == null || stickers.isEmpty()) {
            Toast.makeText(this, "No hay stickers para exportar", Toast.LENGTH_LONG).show();
            return;
        }
        final boolean single = stickers.size() == 1;
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("ELEGIR FORMATO DE EXPORTACIÓN");
        title.setTextSize(13);
        title.setTextColor(GREEN);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText(stickers.size() + " sticker" + (single ? "" : "s")
                + " · la fecha y el contador se asignan automáticamente."
                + "\nFormatos compatibles: "
                + (single ? "ZIP, STK comprimido, STK individual y WebP individual."
                : "ZIP y STK comprimido (varios stickers)."));
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(6), 0, dp(8));
        panel.addView(hint);

        Button zip = action("ZIP COMPRIMIDO  ·  STK_PK-AAAA-MM-DD-WA0001.zip",
                true, ACCENT, contrastText(ACCENT));
        zip.setOnClickListener(v -> {
            dialog.dismiss();
            exportWithFormat(pack, stickers, ExportFormat.ZIP, media, mediaName, sound);
        });
        panel.addView(zip, lpMatchWrapTop(dp(6)));

        Button stk = action("STK COMPRIMIDO  ·  STK_PK-AAAA-MM-DD-WA0001.stk",
                true, AMBER, contrastText(AMBER));
        stk.setOnClickListener(v -> {
            dialog.dismiss();
            exportWithFormat(pack, stickers, ExportFormat.STK_PACKAGE,
                    media, mediaName, sound);
        });
        panel.addView(stk, lpMatchWrapTop(dp(6)));

        if (single) {
            Button stkSingle = action(
                    "STK INDIVIDUAL  ·  STK-AAAA-MM-DD-WA0001.stk",
                    false, GREEN, GREEN);
            stkSingle.setOnClickListener(v -> {
                dialog.dismiss();
                exportWithFormat(pack, stickers, ExportFormat.STK_SINGLE,
                        media, mediaName, sound);
            });
            panel.addView(stkSingle, lpMatchWrapTop(dp(6)));

            Button webp = action(
                    "WEBP INDIVIDUAL  ·  STK-AAAA-MM-DD-WA0001.webp",
                    false, ACCENT, ACCENT);
            webp.setOnClickListener(v -> {
                dialog.dismiss();
                exportWithFormat(pack, stickers, ExportFormat.WEBP_SINGLE,
                        media, mediaName, sound);
            });
            panel.addView(webp, lpMatchWrapTop(dp(6)));
        }

        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(8)));
        showDialogWindow(dialog, panel);
    }

    private enum ExportFormat {
        ZIP,
        STK_PACKAGE,
        STK_SINGLE,
        WEBP_SINGLE
    }

    private void exportWithFormat(final StickerPackBuilder.Pack pack,
                                  final List<StickerPackBuilder.StickerFile> stickers,
                                  final ExportFormat format, final File media,
                                  final String mediaName,
                                  final SoundStickerWriter.SoundSticker sound) {
        final Dialog progress = new Dialog(this);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("EXPORTANDO " + format.name().replace('_', ' '));
        title.setTextSize(12);
        title.setTextColor(GREEN);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Generando el archivo con fecha actual y contador propio…");
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(8), 0, dp(6));
        panel.addView(hint);
        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        barLp.topMargin = dp(8);
        barLp.gravity = Gravity.CENTER_HORIZONTAL;
        panel.addView(bar, barLp);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        showDialogWindow(progress, panel);

        new Thread(() -> {
            File file = null;
            String error = null;
            try {
                switch (format) {
                    case ZIP:
                        file = UniversalZip.writeZip(this, pack, stickers,
                                media, mediaName, sound);
                        break;
                    case STK_PACKAGE:
                        file = UniversalZip.writeStkPackage(this, pack, stickers,
                                media, mediaName, sound);
                        break;
                    case STK_SINGLE:
                        if (stickers.size() != 1) {
                            throw new IOException("STK individual requiere un solo sticker");
                        }
                        file = UniversalZip.writeStkSingle(this, pack, stickers.get(0),
                                media, mediaName, sound);
                        break;
                    case WEBP_SINGLE:
                        if (stickers.size() != 1) {
                            throw new IOException("WebP individual requiere un solo sticker");
                        }
                        file = UniversalZip.writeWebpSingle(this, pack, stickers.get(0));
                        break;
                }
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName()
                        : e.getMessage();
            }
            final File exported = file;
            final String failure = error;
            runOnUiThread(() -> {
                progress.dismiss();
                if (exported != null) {
                    showExportedFileResult(exported);
                } else {
                    Toast.makeText(this, "No se pudo exportar: " + failure,
                            Toast.LENGTH_LONG).show();
                }
            });
        }, "export-format").start();
    }

    private void showExportedFileResult(final File file) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("ARCHIVO EXPORTADO");
        title.setTextSize(13);
        title.setTextColor(GREEN);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView meta = new TextView(this);
        meta.setText(file.getName() + "\n" + formatSize(file.length()) + " · "
                + StickerPackShare.mimeFor(file));
        meta.setTextSize(9);
        meta.setTextColor(MUTED);
        meta.setPadding(0, dp(6), 0, dp(8));
        panel.addView(meta);
        Button share = action("COMPARTIR CON OTRA APP", true, ACCENT,
                contrastText(ACCENT));
        share.setOnClickListener(v -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareFileAny(this, file,
                    StickerPackShare.mimeFor(file));
        });
        panel.addView(share, lpMatchWrapTop(dp(6)));
        Button save = action("GUARDAR EN LA CARPETA QUE ELIJA (SAF)", false,
                GREEN, GREEN);
        save.setOnClickListener(v -> {
            dialog.dismiss();
            saveFileWithPicker(file, StickerPackShare.mimeFor(file));
        });
        panel.addView(save, lpMatchWrapTop(dp(6)));
        Button open = action("ABRIR CON OTRA APP", false, AMBER, AMBER);
        open.setOnClickListener(v -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.openFile(this, file,
                    StickerPackShare.mimeFor(file));
        });
        panel.addView(open, lpMatchWrapTop(dp(6)));
        Button center = action("VER EN EL CENTRO DE ARCHIVOS", false, STROKE, TEXT);
        center.setOnClickListener(v -> {
            dialog.dismiss();
            showShareCenter();
        });
        panel.addView(center, lpMatchWrapTop(dp(6)));
        Button close = action("CERRAR", false, STROKE, TEXT);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(8)));
        showDialogWindow(dialog, panel);
    }

    private void showCleanupDialog() {
        final List<File> files = collectShareableFiles();
        if (files.isEmpty()) {
            Toast.makeText(this, "No hay archivos en el Centro de archivos",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        TextView title = new TextView(this);
        title.setText("LIMPIAR CENTRO DE ARCHIVOS");
        title.setTextSize(13);
        title.setTextColor(RED);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        final TextView count = new TextView(this);
        count.setTextSize(9);
        count.setTextColor(MUTED);
        count.setPadding(0, dp(6), 0, dp(6));
        panel.addView(count);

        final LinkedHashSet<File> selected = new LinkedHashSet<>();
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (File file : files) {
            list.addView(cleanupFileRow(file, selected, count), lpMatchWrapTop(dp(6)));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(390)));

        final Runnable update = () -> {
            count.setText(selected.size() + " seleccionados de " + files.size());
            count.setTextColor(selected.isEmpty() ? MUTED : RED);
        };
        update.run();

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        Button all = action("SELECCIONAR TODOS", false, STROKE, TEXT);
        all.setTextSize(9);
        all.setOnClickListener(v -> {
            selected.clear();
            selected.addAll(files);
            refreshCleanupSelection(list, selected);
            update.run();
        });
        Button none = action("DESELECCIONAR TODOS", false, STROKE, TEXT);
        none.setTextSize(9);
        none.setOnClickListener(v -> {
            selected.clear();
            refreshCleanupSelection(list, selected);
            update.run();
        });
        row1.addView(all, weightedParams(0, 1f, 0));
        row1.addView(none, weightedParams(1, 1f, 4));
        panel.addView(row1, lpMatchWrapTop(dp(10)));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setTextSize(9);
        cancel.setOnClickListener(v -> dialog.dismiss());
        Button delete = action("ENVIAR A PAPELERA (0)", true, RED, contrastText(RED));
        delete.setTextSize(9);
        delete.setOnClickListener(v -> {
            if (selected.isEmpty()) {
                Toast.makeText(this, "Selecciona al menos un archivo",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            confirmTrash(dialog, new ArrayList<>(selected));
        });
        // Mantener el contador del botón sincronizado con la selección.
        count.setTag(delete);
        row2.addView(cancel, weightedParams(0, 1f, 0));
        row2.addView(delete, weightedParams(1, 1f, 4));
        panel.addView(row2, lpMatchWrapTop(dp(6)));

        // Actualiza el texto del botón rojo al cambiar la selección.
        final android.os.Handler handler = new android.os.Handler(Looper.getMainLooper());
        final Runnable syncButton = new Runnable() {
            @Override
            public void run() {
                if (delete != null) {
                    delete.setText("ENVIAR A PAPELERA (" + selected.size() + ")");
                }
                if (!dialog.isShowing()) return;
                handler.postDelayed(this, 250);
            }
        };
        dialog.setOnShowListener(d -> handler.post(syncButton));
        dialog.setOnDismissListener(d -> handler.removeCallbacks(syncButton));
        showDialogWindow(dialog, panel);
        handler.post(syncButton);
    }

    private LinearLayout cleanupFileRow(final File file,
                                        final LinkedHashSet<File> selected,
                                        final TextView count) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        row.setBackground(panelStroke(10));

        final CheckBox check = new CheckBox(this);
        check.setClickable(false);
        check.setFocusable(false);
        check.setButtonTintList(ColorStateList.valueOf(RED));
        row.addView(check, new LinearLayout.LayoutParams(dp(34), dp(34)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(4);
        row.addView(texts, textsLp);

        TextView name = new TextView(this);
        name.setText(file.getName());
        name.setTextSize(10);
        name.setTextColor(TEXT);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        name.setMaxLines(2);
        texts.addView(name);

        TextView meta = new TextView(this);
        meta.setText(formatSize(file.length()) + " · " + StickerPackShare.mimeFor(file)
                + "\n" + file.getParentFile().getName());
        meta.setTextSize(8);
        meta.setTextColor(MUTED);
        texts.addView(meta);

        Runnable sync = () -> {
            boolean on = selected.contains(file);
            check.setChecked(on);
            row.setBackground(on ? frameBackground(true) : panelStroke(10));
            count.setText(selected.size() + " seleccionados de "
                    + collectShareableFiles().size());
            count.setTextColor(selected.isEmpty() ? MUTED : RED);
        };
        row.setTag(file);
        row.setOnClickListener(v -> {
            if (selected.contains(file)) selected.remove(file);
            else selected.add(file);
            sync.run();
        });
        sync.run();
        return row;
    }

    private void refreshCleanupSelection(LinearLayout list,
                                         LinkedHashSet<File> selected) {
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (!(child instanceof LinearLayout)) continue;
            LinearLayout row = (LinearLayout) child;
            // El nombre del archivo está en el segundo hijo (índice 1) del bloque de textos.
            // Para no depender de la jerarquía, se recalcula desde el tag.
            Object tag = row.getTag();
            if (tag instanceof File) {
                boolean on = selected.contains((File) tag);
                row.setBackground(on ? frameBackground(true) : panelStroke(10));
                View first = row.getChildAt(0);
                if (first instanceof CheckBox) ((CheckBox) first).setChecked(on);
            }
        }
    }

    private void confirmTrash(final Dialog parent, final List<File> files) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("MOVER A LA PAPELERA");
        title.setTextSize(13);
        title.setTextColor(RED);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText("Se moverán " + files.size() + " archivo"
                + (files.size() == 1 ? "" : "s") + " a la papelera de reciclaje. "
                + "No se borrarán definitivamente y podrás restaurarlos.\n\n"
                + "¿Continuar?");
        body.setTextSize(10);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button go = action("MOVER A PAPELERA", true, RED, contrastText(RED));
        go.setOnClickListener(v -> {
            dialog.dismiss();
            parent.dismiss();
            moveSelectedToTrash(files);
        });
        panel.addView(go, lpMatchWrapTop(dp(6)));
        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void moveSelectedToTrash(final List<File> files) {
        new Thread(() -> {
            int ok = 0;
            int failed = 0;
            String firstError = null;
            for (File file : files) {
                try {
                    TrashManager.moveToTrash(this, file);
                    ok++;
                } catch (Exception e) {
                    failed++;
                    if (firstError == null) {
                        firstError = (e.getMessage() == null
                                ? e.getClass().getSimpleName() : e.getMessage());
                    }
                }
            }
            final int moved = ok;
            final int errors = failed;
            final String error = firstError;
            runOnUiThread(() -> {
                String text = moved + " archivo" + (moved == 1 ? "" : "s")
                        + " movido" + (moved == 1 ? "" : "s") + " a la papelera";
                if (errors > 0) text += " · " + errors + " con error"
                        + (error == null ? "" : ": " + error);
                Toast.makeText(this, text, Toast.LENGTH_LONG).show();
                showShareCenter();
            });
        }, "trash-move").start();
    }

    private void showTrashDialog() {
        final List<TrashManager.Entry> entries = TrashManager.list(this);
        if (entries.isEmpty()) {
            Dialog dialog = new Dialog(this);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout panel = dialogPanel();
            TextView title = new TextView(this);
            title.setText("PAPELERA DE RECICLAJE");
            title.setTextSize(13);
            title.setTextColor(AMBER);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            panel.addView(title);
            TextView body = new TextView(this);
            body.setText("La papelera está vacía.\n\nLos archivos que envíes desde "
                    + "«Limpiar centro de archivos» aparecerán aquí y podrás restaurarlos.");
            body.setTextSize(10);
            body.setTextColor(TEXT);
            body.setPadding(0, dp(8), 0, dp(8));
            panel.addView(body);
            Button back = action("VOLVER AL CENTRO", true, AMBER, contrastText(AMBER));
            back.setOnClickListener(v -> {
                dialog.dismiss();
                showShareCenter();
            });
            panel.addView(back, lpMatchWrapTop(dp(6)));
            Button close = action("CERRAR", false, STROKE, TEXT);
            close.setOnClickListener(v -> dialog.dismiss());
            panel.addView(close, lpMatchWrapTop(dp(6)));
            showDialogWindow(dialog, panel);
            return;
        }

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("PAPELERA DE RECICLAJE");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        final TextView count = new TextView(this);
        count.setTextSize(9);
        count.setTextColor(MUTED);
        count.setPadding(0, dp(6), 0, dp(6));
        panel.addView(count);

        final LinkedHashSet<TrashManager.Entry> selected = new LinkedHashSet<>();
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (TrashManager.Entry entry : entries) {
            list.addView(trashEntryRow(entry, selected, count), lpMatchWrapTop(dp(6)));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(370)));

        final Runnable update = () -> {
            count.setText(selected.size() + " seleccionados de " + entries.size());
            count.setTextColor(selected.isEmpty() ? MUTED : AMBER);
        };
        update.run();

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        Button restore = action("RESTAURAR SELECCIONADOS (0)", true, GREEN,
                contrastText(GREEN));
        restore.setTextSize(9);
        restore.setOnClickListener(v -> {
            if (selected.isEmpty()) {
                Toast.makeText(this, "Selecciona al menos un archivo",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            confirmRestore(dialog, new ArrayList<>(selected));
        });
        Button restoreAll = action("RESTAURAR TODOS", false, GREEN, GREEN);
        restoreAll.setTextSize(9);
        restoreAll.setOnClickListener(v -> {
            selected.clear();
            selected.addAll(entries);
            refreshTrashSelection(list, selected);
            update.run();
            confirmRestore(dialog, new ArrayList<>(entries));
        });
        row1.addView(restore, weightedParams(0, 1f, 0));
        row1.addView(restoreAll, weightedParams(1, 1f, 4));
        panel.addView(row1, lpMatchWrapTop(dp(10)));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        Button delete = action("ELIMINAR PERMANENTE (0)", true, RED, contrastText(RED));
        delete.setTextSize(9);
        delete.setOnClickListener(v -> {
            if (selected.isEmpty()) {
                Toast.makeText(this, "Selecciona al menos un archivo",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            confirmPermanentDelete(dialog, new ArrayList<>(selected));
        });
        Button empty = action("VACIAR PAPELERA", false, RED, RED);
        empty.setTextSize(9);
        empty.setOnClickListener(v -> confirmEmptyTrash(dialog, entries));
        row2.addView(delete, weightedParams(0, 1f, 0));
        row2.addView(empty, weightedParams(1, 1f, 4));
        panel.addView(row2, lpMatchWrapTop(dp(6)));

        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(6)));

        final android.os.Handler handler = new android.os.Handler(Looper.getMainLooper());
        final Runnable sync = new Runnable() {
            @Override
            public void run() {
                restore.setText("RESTAURAR SELECCIONADOS (" + selected.size() + ")");
                delete.setText("ELIMINAR PERMANENTE (" + selected.size() + ")");
                if (!dialog.isShowing()) return;
                handler.postDelayed(this, 250);
            }
        };
        dialog.setOnShowListener(d -> handler.post(sync));
        dialog.setOnDismissListener(d -> handler.removeCallbacks(sync));
        showDialogWindow(dialog, panel);
        handler.post(sync);
    }

    private LinearLayout trashEntryRow(final TrashManager.Entry entry,
                                       final LinkedHashSet<TrashManager.Entry> selected,
                                       final TextView count) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        row.setBackground(panelStroke(10));

        final CheckBox check = new CheckBox(this);
        check.setClickable(false);
        check.setFocusable(false);
        check.setButtonTintList(ColorStateList.valueOf(AMBER));
        row.addView(check, new LinearLayout.LayoutParams(dp(34), dp(34)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(4);
        row.addView(texts, textsLp);

        TextView name = new TextView(this);
        name.setText(entry.displayName);
        name.setTextSize(10);
        name.setTextColor(TEXT);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        name.setMaxLines(2);
        texts.addView(name);

        TextView meta = new TextView(this);
        meta.setText(entry.mime + " · " + formatSize(entry.size) + "\nEliminado: "
                + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                .format(new Date(entry.deletedAt)));
        meta.setTextSize(8);
        meta.setTextColor(MUTED);
        texts.addView(meta);

        Runnable sync = () -> {
            boolean on = selected.contains(entry);
            check.setChecked(on);
            row.setBackground(on ? roundStroke(withAlpha(AMBER, 0x22), 10, AMBER, 2f)
                    : panelStroke(10));
            count.setText(selected.size() + " seleccionados de "
                    + TrashManager.list(this).size());
            count.setTextColor(selected.isEmpty() ? MUTED : AMBER);
        };
        row.setTag(entry);
        row.setOnClickListener(v -> {
            if (selected.contains(entry)) selected.remove(entry);
            else selected.add(entry);
            sync.run();
        });
        sync.run();
        return row;
    }

    private void refreshTrashSelection(LinearLayout list,
                                       LinkedHashSet<TrashManager.Entry> selected) {
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (!(child instanceof LinearLayout)) continue;
            LinearLayout row = (LinearLayout) child;
            Object tag = row.getTag();
            if (tag instanceof TrashManager.Entry) {
                boolean on = selected.contains((TrashManager.Entry) tag);
                row.setBackground(on ? roundStroke(withAlpha(AMBER, 0x22), 10, AMBER, 2f)
                        : panelStroke(10));
                View first = row.getChildAt(0);
                if (first instanceof CheckBox) ((CheckBox) first).setChecked(on);
            }
        }
    }

    private void confirmRestore(final Dialog parent,
                                final List<TrashManager.Entry> entries) {
        if (entries.isEmpty()) return;
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("RESTAURAR ARCHIVOS");
        title.setTextSize(13);
        title.setTextColor(GREEN);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText("Se restaurarán " + entries.size() + " archivo"
                + (entries.size() == 1 ? "" : "s") + " a su ubicación original.\n\n"
                + "Si ya existe un archivo con el mismo nombre, podrás elegir entre "
                + "conservar ambos o reemplazarlo.");
        body.setTextSize(10);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button go = action("RESTAURAR", true, GREEN, contrastText(GREEN));
        go.setOnClickListener(v -> {
            dialog.dismiss();
            parent.dismiss();
            resolveRestore(entries);
        });
        panel.addView(go, lpMatchWrapTop(dp(6)));
        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void resolveRestore(final List<TrashManager.Entry> entries) {
        boolean conflict = false;
        for (TrashManager.Entry entry : entries) {
            if (entry.targetFile(this).exists()) {
                conflict = true;
                break;
            }
        }
        if (!conflict) {
            doRestore(entries, TrashManager.ConflictPolicy.KEEP_BOTH);
            return;
        }
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("CONFLICTO DE NOMBRES");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText("Ya existe al menos un archivo con el mismo nombre en su "
                + "ubicación original.\n\n¿Qué quieres hacer?");
        body.setTextSize(10);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button keep = action("CONSERVAR AMBOS (RENOMBRAR)", true, GREEN,
                contrastText(GREEN));
        keep.setOnClickListener(v -> {
            dialog.dismiss();
            doRestore(entries, TrashManager.ConflictPolicy.KEEP_BOTH);
        });
        panel.addView(keep, lpMatchWrapTop(dp(6)));
        Button replace = action("REEMPLAZAR EL EXISTENTE", true, RED, contrastText(RED));
        replace.setOnClickListener(v -> {
            dialog.dismiss();
            doRestore(entries, TrashManager.ConflictPolicy.REPLACE);
        });
        panel.addView(replace, lpMatchWrapTop(dp(6)));
        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void doRestore(final List<TrashManager.Entry> entries,
                           final TrashManager.ConflictPolicy policy) {
        new Thread(() -> {
            final TrashManager.Result result = TrashManager.restore(this, entries, policy);
            runOnUiThread(() -> {
                Toast.makeText(this, "Restauración: " + result.summary(),
                        Toast.LENGTH_LONG).show();
                if (TrashManager.list(this).isEmpty()) showShareCenter();
                else showTrashDialog();
            });
        }, "trash-restore").start();
    }

    private void confirmPermanentDelete(final Dialog parent,
                                        final List<TrashManager.Entry> entries) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("ELIMINAR PERMANENTEMENTE");
        title.setTextSize(13);
        title.setTextColor(RED);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText("Se eliminarán definitivamente " + entries.size() + " archivo"
                + (entries.size() == 1 ? "" : "s") + ".\n\nEsta acción no se puede "
                + "deshacer y los archivos no podrán restaurarse.");
        body.setTextSize(10);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button go = action("ELIMINAR PARA SIEMPRE", true, RED, contrastText(RED));
        go.setOnClickListener(v -> {
            dialog.dismiss();
            parent.dismiss();
            doPermanentDelete(entries);
        });
        panel.addView(go, lpMatchWrapTop(dp(6)));
        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void doPermanentDelete(final List<TrashManager.Entry> entries) {
        new Thread(() -> {
            final TrashManager.Result result = TrashManager.deletePermanently(this, entries);
            runOnUiThread(() -> {
                Toast.makeText(this, "Eliminación: " + result.summary(),
                        Toast.LENGTH_LONG).show();
                if (TrashManager.list(this).isEmpty()) showShareCenter();
                else showTrashDialog();
            });
        }, "trash-delete").start();
    }

    private void confirmEmptyTrash(final Dialog parent,
                                   final List<TrashManager.Entry> entries) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("VACIAR PAPELERA");
        title.setTextSize(13);
        title.setTextColor(RED);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText("Se eliminarán definitivamente los " + entries.size()
                + " archivos de la papelera.\n\nEsta acción no se puede deshacer.");
        body.setTextSize(10);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button go = action("VACIAR PAPELERA", true, RED, contrastText(RED));
        go.setOnClickListener(v -> {
            dialog.dismiss();
            parent.dismiss();
            new Thread(() -> {
                final TrashManager.Result result = TrashManager.empty(this);
                runOnUiThread(() -> {
                    Toast.makeText(this, "Papelera vaciada: " + result.summary(),
                            Toast.LENGTH_LONG).show();
                    showShareCenter();
                });
            }, "trash-empty").start();
        });
        panel.addView(go, lpMatchWrapTop(dp(6)));
        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private LinearLayout.LayoutParams weightedParams(int index, float weight, int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, weight);
        if (index > 0) lp.leftMargin = dp(leftMargin);
        return lp;
    }

    private LinearLayout shareFileRow(final Dialog dialog, final File file) {
        final String mime = StickerPackShare.mimeFor(file);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        row.setBackground(panelStroke(10));

        TextView name = new TextView(this);
        name.setText(file.getName());
        name.setTextSize(10);
        name.setTextColor(TEXT);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        name.setMaxLines(2);
        row.addView(name);

        TextView meta = new TextView(this);
        meta.setText(formatSize(file.length()) + " · " + mime + "\n"
                + file.getParentFile().getName());
        meta.setTextSize(8);
        meta.setTextColor(MUTED);
        meta.setPadding(0, dp(2), 0, dp(6));
        row.addView(meta);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button share = action("COMPARTIR", true, ACCENT, contrastText(ACCENT));
        share.setTextSize(8);
        share.setOnClickListener(v -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.shareFileAny(this, file, mime);
        });
        Button save = action("GUARDAR", false, STROKE, TEXT);
        save.setTextSize(8);
        save.setOnClickListener(v -> {
            dialog.dismiss();
            saveFileWithPicker(file, mime);
        });
        Button open = action("ABRIR", false, STROKE, TEXT);
        open.setTextSize(8);
        open.setOnClickListener(v -> {
            dialog.dismiss();
            WhatsAppIntegrationManager.openFile(this, file, mime);
        });
        LinearLayout.LayoutParams third = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        buttons.addView(share, third);
        LinearLayout.LayoutParams third2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        third2.leftMargin = dp(4);
        buttons.addView(save, third2);
        LinearLayout.LayoutParams third3 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        third3.leftMargin = dp(4);
        buttons.addView(open, third3);
        row.addView(buttons);
        return row;
    }

    private List<File> collectShareableFiles() {
        return ShareableFiles.collect(this);
    }

    private void addShareableFiles(List<File> out, File dir, String[] extensions) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (!file.isFile() || file.length() <= 0) continue;
            if (!TrashManager.isManaged(this, file)) continue;
            if (extensions != null) {
                boolean match = false;
                String name = file.getName().toLowerCase(Locale.US);
                for (String extension : extensions) {
                    if (name.endsWith(extension)) {
                        match = true;
                        break;
                    }
                }
                if (!match) continue;
            }
            out.add(file);
        }
    }

    private void shareMotionStk(final StickerPackBuilder.Pack pack,
                                final SoundStickerWriter.SoundSticker sound,
                                final boolean anyApp) {
        final Dialog progress = new Dialog(this);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("CREANDO STK REAL");
        title.setTextSize(12);
        title.setTextColor(AMBER);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Incluye stk.json, manifest.json, stickers y audio…");
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(8), 0, dp(6));
        panel.addView(hint);
        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        barLp.topMargin = dp(8);
        barLp.gravity = Gravity.CENTER_HORIZONTAL;
        panel.addView(bar, barLp);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        showDialogWindow(progress, panel);
        new Thread(() -> {
            File stk = null;
            String error = null;
            try {
                File media = exportedFile != null && exportedFile.isFile()
                        ? exportedFile : null;
                stk = UniversalZip.writeStkPackage(this, pack, media,
                        media == null ? null : media.getName(), sound);
            } catch (Exception e) {
                error = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
            }
            final File finalStk = stk;
            final String failure = error;
            runOnUiThread(() -> {
                progress.dismiss();
                if (finalStk != null) {
                    if (anyApp) {
                        WhatsAppIntegrationManager.shareStkAny(this, finalStk);
                    } else {
                        WhatsAppIntegrationManager.shareStk(this, finalStk);
                    }
                } else {
                    setStatus("ERROR AL CREAR STK\n" + failure);
                    Toast.makeText(this, "No se pudo crear STK: " + failure,
                            Toast.LENGTH_LONG).show();
                }
            });
        }, "motion-stk").start();
    }

    private File ensureStk(File zip) throws java.io.IOException {
        File stk = new File(zip.getParentFile(),
                zip.getName().replaceAll("\\.zip$", ".stk"));
        if (stk.isFile() && stk.length() == zip.length()) return stk;
        java.io.FileInputStream in = new java.io.FileInputStream(zip);
        java.io.FileOutputStream out = new java.io.FileOutputStream(stk);
        byte[] buffer = new byte[32 * 1024];
        int read;
        while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        in.close();
        out.close();
        return stk;
    }

    /**
     * Motor compartido para los dos submenús. WhatsApp no admite audio dentro
     * del pack nativo: se añade el pack animado silencioso y se conserva el
     * audio en el MP4/sound sticker para compartirlo aparte.
     */
    void addAnimatedPackWithAudio(final StickerPackBuilder.Pack pack,
                                  final SoundStickerWriter.SoundSticker sound) {
        addAnimatedPackWithAudio(pack, sound,
                exportedFile != null && exportedFile.isFile() ? exportedFile : null);
    }

    void addAnimatedPackWithAudio(final StickerPackBuilder.Pack pack,
                                  final SoundStickerWriter.SoundSticker sound,
                                  final File mediaSource) {
        MediaTrace.log(this, "PACK-AUDIO", "pack=" + (pack == null ? "null" : pack.id)
                + " animated=" + (pack != null && pack.animated)
                + " media=" + mediaSource
                + " exported=" + (exportedFile == null ? "null" : exportedFile));
        if (pack == null || !pack.animated) {
            Toast.makeText(this, "No hay un pack animado para añadir",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final java.util.List<String> packages = whatsAppPackages();
        if (packages.isEmpty()) {
            Toast.makeText(this, "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
            return;
        }
        final PackValidator.Result validation = PackValidator.validate(this, pack);
        final File media = mediaSource != null && mediaSource.isFile()
                ? mediaSource
                : (exportedFile != null && exportedFile.isFile() ? exportedFile : null);
        final WhatsAppCapabilities capabilities = WhatsAppCapabilities.detect(this);
        MediaTrace.log(this, "PACK-AUDIO", "valid=" + validation.ok + " "
                + validation.message + " media=" + media
                + " sound=" + (sound == null ? "null" : sound.ogg)
                + " capabilities=" + capabilities.summary.replace('\n', ' '));
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("AÑADIR PACK ANIMADO CON AUDIO");
        title.setTextSize(13);
        title.setTextColor(GREEN);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        String explanation = validation.ok
                ? "WhatsApp no permite audio dentro de un pack nativo. Se añadirá el "
                + "pack animado silencioso a tu bandeja; el audio se conserva en el MP4 "
                + "y en el sound sticker para compartirlo aparte.\n\n"
                + "Pack: " + pack.name + "\n" + validation.message
                : "El pack no puede añadirse al panel nativo de WhatsApp:\n"
                + validation.message
                + "\n\nPuedes compartir el MP4 con audio como archivo multimedia.";
        explanation += "\n\nCAPACIDADES\n" + capabilities.summary;
        explanation += "\n\nAUDIO NATIVO\n"
                + AudioStickerProviderAdapter.Registry.current(this)
                .unavailableReason(this);
        body.setText(explanation);
        body.setTextSize(9);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);

        Button soundNow = action("AÑADIR CON AUDIO (BAILEYS) · AUTOMÁTICO", true,
                AMBER, contrastText(AMBER));
        soundNow.setOnClickListener(v -> {
            dialog.dismiss();
            iniciarEnvioSoundSticker(pack, sound, media);
        });
        panel.addView(soundNow, lpMatchWrapTop(dp(6)));

        if (validation.ok) {
            for (final String target : packages) {
                int state = WhatsAppStickerApi.queryWhitelist(this, target, pack.id);
                String label = (target.endsWith(".w4b")
                        ? "AÑADIR A WHATSAPP BUSINESS"
                        : "AÑADIR A WHATSAPP MESSENGER")
                        + " · " + WhatsAppStickerApi.statusLabel(state);
                Button add = action(label, true, GREEN, contrastText(GREEN));
                add.setOnClickListener(v -> {
                    dialog.dismiss();
                    pendingPackAnimated = true;
                    launchAddPack(pack, target);
                });
                panel.addView(add, lpMatchWrapTop(dp(6)));
            }
        }

        if (media != null) {
            Button shareMp4 = action("COMPARTIR MP4 CON AUDIO", true,
                    ACCENT, contrastText(ACCENT));
            shareMp4.setOnClickListener(v -> {
                dialog.dismiss();
                WhatsAppIntegrationManager.shareFileAny(this, media, "video/mp4");
            });
            panel.addView(shareMp4, lpMatchWrapTop(dp(6)));

            Button createInWhatsApp = action(
                    "GUARDAR MP4 EN GALERÍA Y ABRIR WHATSAPP", false, GREEN, GREEN);
            createInWhatsApp.setOnClickListener(v -> {
                dialog.dismiss();
                new Thread(() -> {
                    String error = null;
                    try {
                        MediaItem item = new MediaItem(media, media.getName(),
                                "video/mp4", 0, true);
                        MediaImporter.saveToGallery(this, item);
                    } catch (Exception e) {
                        error = e.getMessage() == null
                                ? e.getClass().getSimpleName() : e.getMessage();
                    }
                    final String failure = error;
                    runOnUiThread(() -> {
                        if (failure == null) {
                            Toast.makeText(this, "MP4 en Movies/SoundStickerStudio. "
                                    + "Abre WhatsApp → stickers → Crear y elige el vídeo.",
                                    Toast.LENGTH_LONG).show();
                            WhatsAppIntegrationManager.openWhatsApp(this);
                        } else {
                            Toast.makeText(this, "No se pudo guardar el MP4: " + failure,
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }, "master-gallery").start();
            });
            panel.addView(createInWhatsApp, lpMatchWrapTop(dp(6)));
        }

        Button modes = action("VER MODALIDADES A · B · C", false, ACCENT, ACCENT);
        modes.setOnClickListener(v -> {
            dialog.dismiss();
            showAddPackModes(pack);
        });
        panel.addView(modes, lpMatchWrapTop(dp(6)));

        if (sound != null && sound.webp != null && sound.ogg != null) {
            Button shareSound = action("COMPARTIR WEBP + OGG (AUDIO)", false,
                    AMBER, AMBER);
            shareSound.setOnClickListener(v -> {
                dialog.dismiss();
                WhatsAppIntegrationManager.shareFileAny(this, sound.webp, "image/webp");
            });
            panel.addView(shareSound, lpMatchWrapTop(dp(6)));

            Button shareOgg = action("COMPARTIR OGG/OPUS", false, AMBER, AMBER);
            shareOgg.setOnClickListener(v -> {
                dialog.dismiss();
                WhatsAppIntegrationManager.shareFileAny(this, sound.ogg, "audio/ogg");
            });
            panel.addView(shareOgg, lpMatchWrapTop(dp(6)));
        }

        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(8)));
        showDialogWindow(dialog, panel);
    }

    private void confirmSilentPack(final StickerPackBuilder.Pack pack) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("AÑADIR PACK A WHATSAPP");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText("El contrato público de packs de WhatsApp solo admite WebP: este pack "
                + "se añadirá animado pero SIN audio. No existe API pública para audio "
                + "dentro del pack.\n\nEl audio se conserva en el MP4 H.264/AAC y en el "
                + "par WebP + Ogg, que puedes compartir aparte. Para intentar el creador "
                + "nativo de stickers de WhatsApp, guarda el MP4 en la galería.");
        body.setTextSize(9);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button go = action("ELEGIR DESTINO Y VERIFICAR", true, AMBER, contrastText(AMBER));
        go.setOnClickListener(v -> {
            dialog.dismiss();
            pendingPackAnimated = true;
            showAddPackModes(pack);
        });
        panel.addView(go, lpMatchWrapTop(dp(6)));
        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void confirmZipLink(final File zip) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("CREAR ENLACE DEL PACK CON AUDIO");
        title.setTextSize(13);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText("El ZIP con el pack animado, el MP4 y el sound sticker se subirá a un "
                + "alojamiento público: Litterbox (72 h) o Catbox si falla. Cualquiera con "
                + "el enlace podrá descargarlo y abrirlo en esta app.\n\n"
                + "El destinatario verá la vista previa, podrá añadir el pack animado y "
                + "reproducir el audio del sound sticker.");
        body.setTextSize(9);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        Button go = action("SUBIR Y CREAR ENLACE", true, ACCENT, contrastText(ACCENT));
        go.setOnClickListener(v -> {
            dialog.dismiss();
            uploadZipLink(zip);
        });
        panel.addView(go, lpMatchWrapTop(dp(6)));
        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void uploadZipLink(final File zip) {
        final Dialog progress = importProgress("Subiendo ZIP y creando enlace…");
        new Thread(() -> {
            try {
                String publicUrl = PackUploader.upload(zip);
                final String link = PackUploader.appLink(publicUrl);
                runOnUiThread(() -> {
                    progress.dismiss();
                    showZipLinkResult(zip, link);
                });
            } catch (Exception e) {
                final String text = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    Toast.makeText(this, "No se pudo crear el enlace: " + text,
                            Toast.LENGTH_LONG).show();
                });
            }
        }, "zip-link").start();
    }

    private void showZipLinkResult(File zip, final String link) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Pack con audio", link));
        }
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("ENLACE DEL PACK CON AUDIO");
        title.setTextSize(13);
        title.setTextColor(GREEN);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText("Copia guardada en el portapapeles. Comparte este enlace: al abrirlo, "
                + "la app del destinatario descarga el ZIP, muestra la vista previa y le "
                + "ofrece añadir el pack y reproducir el audio.");
        body.setTextSize(9);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);
        TextView url = new TextView(this);
        url.setText(link);
        url.setTextSize(9);
        url.setTextColor(ACCENT);
        url.setTextIsSelectable(true);
        url.setPadding(dp(10), dp(10), dp(10), dp(10));
        url.setBackground(panelStroke(12));
        panel.addView(url);
        Button send = action("ENVIAR ENLACE POR WHATSAPP", true, ACCENT, contrastText(ACCENT));
        send.setOnClickListener(v -> WhatsAppIntegrationManager.shareText(this,
                "Pack de stickers con audio «" + zip.getName() + "»\n\n"
                        + "Abre este enlace para verlo y añadirlo:\n" + link,
                "Enviar enlace del pack"));
        panel.addView(send, lpMatchWrapTop(dp(8)));
        Button close = action("CERRAR", false, STROKE, TEXT);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void sharePackToChat() {
        StickerPackBuilder.Pack last = StickerPackBuilder.lastPack(this);
        if (last != null) {
            new PackSendController(this).show(last);
            return;
        }
        if (selectedVideo == null) {
            Toast.makeText(this, "Elige un vídeo o crea un pack primero",
                    Toast.LENGTH_LONG).show();
            return;
        }
        pendingSendChat = true;
        if (stickerModeVideo) {
            pendingMotionAudio = false;
            createAnimatedPack(false);
        } else {
            preparePack(false);
        }
    }

    private void launchAddPack(StickerPackBuilder.Pack pack, String pkg) {
        if (pack == null) return;
        if (pkg == null) {
            showAddPackModes(pack);
            return;
        }
        MediaTrace.log(this, "PACK-ADD", "pack=" + pack.id + " target=" + pkg);
        PackValidator.Result validation = PackValidator.validate(this, pack);
        if (!validation.ok) {
            String text = "PACK NO COMPATIBLE CON WHATSAPP\n" + validation.message;
            setStatus(text);
            Toast.makeText(this, text, Toast.LENGTH_LONG).show();
            return;
        }
        int already = WhatsAppStickerApi.queryWhitelist(this, pkg, pack.id);
        if (already == WhatsAppStickerApi.WHITELIST_ADDED) {
            Toast.makeText(this, "Este pack ya está verificado en "
                    + (pkg.endsWith(".w4b") ? "WhatsApp Business" : "WhatsApp"),
                    Toast.LENGTH_LONG).show();
        }
        pendingPackAnimated = pack.animated;
        pendingPackId = pack.id;
        pendingPackPackage = pkg;
        Intent intent = WhatsAppStickerApi.buildAddIntent(pkg, pack);
        try {
            startActivityForResult(intent, REQUEST_ADD_PACK);
            trace("ENABLE_STICKER_PACK -> " + pack.id + " stickers=" + pack.stickers.size()
                    + " animated=" + pack.animated + " target=" + pkg);
            setStatus("ESPERANDO A WHATSAPP\nConfirma el pack «" + pack.name
                    + "» en la pantalla de WhatsApp.\nDespués se verificará con el "
                    + "provider público de whitelist.");
        } catch (ActivityNotFoundException e) {
            setStatus("ERROR\nWhatsApp no acepta el intent de packs en esta versión.");
        } catch (RuntimeException e) {
            setStatus("ERROR\nNo se pudo abrir WhatsApp: " + e.getClass().getSimpleName());
        }
    }

    /** Selector de modalidades A/B/C y destino Messenger/Business. */
    void showAddPackModes(final StickerPackBuilder.Pack pack) {
        if (pack == null) return;
        final PackValidator.Result validation = PackValidator.validate(this, pack);
        final List<WhatsAppStickerApi.Target> targets = WhatsAppStickerApi.targets(this);
        final AudioStickerProviderAdapter adapter =
                AudioStickerProviderAdapter.Registry.current(this);
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        TextView title = new TextView(this);
        title.setText("AÑADIR PACK A WHATSAPP");
        title.setTextSize(13);
        title.setTextColor(GREEN);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);

        TextView body = new TextView(this);
        String text = (validation.ok ? validation.message
                : "El pack no cumple el contrato oficial:\n" + validation.message)
                + "\n\nA · STICKER NATIVO CONVENCIONAL (API OFICIAL)\n"
                + "WhatsApp incorpora los WebP y reproduce la animación. El audio NO "
                + "forma parte del pack: el contrato oficial no tiene campo de audio."
                + "\n\nB · VÍDEO AUDIOVISUAL (MP4 H.264/AAC)\n"
                + "Se comparte como vídeo normal con su audio sincronizado."
                + "\n\nC · STICKER SONORO NATIVO\n"
                + adapter.unavailableReason(this);
        body.setText(text);
        body.setTextSize(9);
        body.setTextColor(MUTED);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);

        Button verify = action("VERIFICAR ESTADO DEL PACK", false, ACCENT, ACCENT);
        verify.setOnClickListener(v -> {
            StringBuilder report = new StringBuilder();
            for (WhatsAppStickerApi.Target target : targets) {
                if (!target.installed) continue;
                int state = WhatsAppStickerApi.queryWhitelist(this,
                        target.packageName, pack.id);
                if (report.length() > 0) report.append('\n');
                report.append(target.label).append(": ")
                        .append(WhatsAppStickerApi.statusLabel(state));
            }
            Toast.makeText(this, report.length() == 0
                    ? "WhatsApp no está instalado" : report.toString(),
                    Toast.LENGTH_LONG).show();
        });
        panel.addView(verify, lpMatchWrapTop(dp(6)));

        boolean anyTarget = false;
        for (final WhatsAppStickerApi.Target target : targets) {
            if (!target.installed || !target.enabled) continue;
            anyTarget = true;
            int state = WhatsAppStickerApi.queryWhitelist(this,
                    target.packageName, pack.id);
            String label = (validation.ok ? "AÑADIR A " : "NO COMPATIBLE · ")
                    + target.label.toUpperCase(java.util.Locale.US)
                    + " · " + WhatsAppStickerApi.statusLabel(state);
            Button add = action(label, validation.ok, GREEN, contrastText(GREEN));
            add.setEnabled(validation.ok);
            add.setAlpha(validation.ok ? 1f : 0.4f);
            add.setOnClickListener(v -> {
                if (!validation.ok) return;
                dialog.dismiss();
                launchAddPack(pack, target.packageName);
            });
            panel.addView(add, lpMatchWrapTop(dp(6)));
        }
        if (!anyTarget) {
            TextView none = new TextView(this);
            none.setText("No hay WhatsApp Messenger ni Business activos. "
                    + "Instálalos o actívalos para usar la API oficial de packs.");
            none.setTextSize(9);
            none.setTextColor(RED);
            none.setPadding(0, dp(6), 0, 0);
            panel.addView(none);
        }

        // Actualización real del contenido: sube image_data_version y vuelve a
        // lanzar la incorporación para que WhatsApp relea el provider.
        for (final WhatsAppStickerApi.Target target : targets) {
            if (!target.installed || !target.enabled) continue;
            if (WhatsAppStickerApi.queryWhitelist(this, target.packageName, pack.id)
                    != WhatsAppStickerApi.WHITELIST_ADDED) continue;
            Button update = action("ACTUALIZAR CONTENIDO EN "
                    + target.label.toUpperCase(java.util.Locale.US), false,
                    ACCENT, ACCENT);
            update.setOnClickListener(v -> {
                dialog.dismiss();
                int version = StickerPackBuilder.bumpImageDataVersion(this, pack);
                Toast.makeText(this, "image_data_version=" + version
                        + ". WhatsApp releerá el pack.", Toast.LENGTH_LONG).show();
                launchAddPack(pack, target.packageName);
            });
            panel.addView(update, lpMatchWrapTop(dp(6)));
            break;
        }

        final File media = exportedFile != null && exportedFile.isFile()
                ? exportedFile : null;
        if (media != null) {
            Button share = action("B · COMPARTIR MP4 AUDIOVISUAL", false,
                    AMBER, AMBER);
            share.setOnClickListener(v -> {
                dialog.dismiss();
                WhatsAppIntegrationManager.shareFileAny(this, media, "video/mp4");
            });
            panel.addView(share, lpMatchWrapTop(dp(6)));
        }

        Button nativeAudio = action("C · STICKER SONORO NATIVO (NO DISPONIBLE)",
                false, STROKE, MUTED);
        nativeAudio.setOnClickListener(v -> Toast.makeText(this,
                adapter.unavailableReason(this), Toast.LENGTH_LONG).show());
        panel.addView(nativeAudio, lpMatchWrapTop(dp(6)));

        Button close = action("CERRAR", false, STROKE, TEXT);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, lpMatchWrapTop(dp(10)));
        showDialogWindow(dialog, panel);
    }

    // -------------------------------------------------------- fotogramas

    private void clearFrames() {
        for (FrameExtractor.Frame frame : frames) {
            if (frame.bitmap != null && !frame.bitmap.isRecycled()) frame.bitmap.recycle();
        }
        frames.clear();
        framesRow.removeAllViews();
        selectedFrames.clear();
        multiSelectMode = false;
        deleteFrameMode = false;
        if (framesActionBar != null) framesActionBar.setVisibility(View.GONE);
        selectedFrameIndex = -1;
        selectedFrameMs = 0;
        if (selectedFrame512 != null) {
            selectedFrame512.recycle();
            selectedFrame512 = null;
        }
    }

    private void extractFrames(final Uri uri) {
        framesHint.setTextColor(MUTED);
        framesHint.setText("Extrayendo fotogramas…");
        new Thread(() -> {
            try {
                long duration = FrameExtractor.durationMs(this, uri);
                int count = Math.max(8, Math.min(120,
                        (int) Math.max(1, duration / 500L)));
                final java.util.List<FrameExtractor.Frame> extracted =
                        FrameExtractor.extract(this, uri, count, 160, frameCrops);
                final long finalDuration = duration > 0 ? duration
                        : (extracted.isEmpty() ? 0 : extracted.get(extracted.size() - 1).timeMs);
                runOnUiThread(() -> {
                    if (uri.equals(selectedVideo)) {
                        for (FrameExtractor.Frame frame : frames) {
                            if (frame.bitmap != null) frame.bitmap.recycle();
                        }
                        frames.clear();
                        frames.addAll(extracted);
                        selectedFrames.clear();
                        multiSelectMode = false;
                        deleteFrameMode = false;
                        framesActionBar.setVisibility(View.GONE);
                        long previousSource = sourceDurationMs;
                        if (finalDuration > 0) {
                            sourceDurationMs = Math.max(sourceDurationMs, finalDuration);
                        }
                        fragmentStartMs = 0;
                        if (fragmentEndMs <= 0 || fragmentEndMs > sourceDurationMs
                                || fragmentEndMs >= previousSource - 250) {
                            fragmentEndMs = sourceDurationMs;
                        }
                        updateMotionCards();
                        updateEntregPlayer();
                        if (frames.isEmpty()) {
                            framesHint.setText("No hay fotogramas.");
                        } else {
                            framesHint.setText("Toca un fotograma o mantén pulsado para más opciones.");
                            populateFrames();
                            selectSingleFrame(frames.size() / 2);
                            updateFragmentUi();
                            updateUi();
                        }
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    framesHint.setTextColor(AMBER);
                    framesHint.setText("No se pudieron extraer fotogramas: " + e.getMessage());
                });
            }
        }, "frames").start();
    }

    private void populateFrames() {
        framesRow.removeAllViews();
        for (int i = 0; i < frames.size(); i++) {
            FrameExtractor.Frame frame = frames.get(i);
            ImageView image = new ImageView(this);
            image.setImageBitmap(frame.bitmap);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setClipToOutline(true);
            image.setPadding(dp(3), dp(3), dp(3), dp(3));
            image.setBackground(frameBackground(selectedFrames.contains(i)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(78), dp(78));
            lp.rightMargin = dp(8);
            image.setLayoutParams(lp);
            final int index = i;
            image.setOnClickListener(v -> {
                if (multiSelectMode) {
                    toggleFrameSelection(index);
                } else {
                    selectSingleFrame(index);
                }
            });
            image.setOnLongClickListener(v -> {
                showFrameMenu(image, index);
                return true;
            });
            framesRow.addView(image);
        }
    }

    private GradientDrawable frameBackground(boolean selected) {
        return selected ? roundStroke(withAlpha(RED, 0x22), 12, RED, 2f)
                : roundStroke(withAlpha(GREEN, 0x14), 12, GREEN, 1.5f);
    }

    private void selectSingleFrame(int index) {
        if (index < 0 || index >= frames.size()) return;
        multiSelectMode = false;
        deleteFrameMode = false;
        framesActionBar.setVisibility(View.GONE);
        selectedFrames.clear();
        selectedFrames.add(index);
        selectedFrameIndex = index;
        selectedFrameMs = frames.get(index).timeMs;
        populateFrames();
        framesHint.setTextColor(ACCENT);
        framesHint.setText("Fotograma elegido: " + formatTime(selectedFrameMs)
                + " · AÑADIR STICKER lo añadirá solo.");
        loadFramePreview(index);
    }

    private void toggleFrameSelection(int index) {
        if (index < 0 || index >= frames.size()) return;
        if (selectedFrames.contains(index)) {
            selectedFrames.remove(index);
        } else {
            selectedFrames.add(index);
        }
        selectedFrameIndex = index;
        selectedFrameMs = frames.get(index).timeMs;
        populateFrames();
        framesHint.setTextColor(ACCENT);
        framesHint.setText(selectedFrames.size() + " seleccionados · "
                + (deleteFrameMode ? "pulsa ELIMINAR SELECCIONADAS"
                : "pulsa AÑADIR STICKERS SELECCIONADOS"));
        loadFramePreview(index);
    }

    private void enterFrameSelectionMode(boolean delete, int index) {
        multiSelectMode = true;
        deleteFrameMode = delete;
        selectedFrames.clear();
        if (index >= 0 && index < frames.size()) selectedFrames.add(index);
        selectedFrameIndex = index;
        if (index >= 0 && index < frames.size()) {
            selectedFrameMs = frames.get(index).timeMs;
            loadFramePreview(index);
        }
        framesActionBar.setVisibility(View.VISIBLE);
        framesActionButton.setText(delete ? "ELIMINAR SELECCIONADAS"
                : "AÑADIR STICKERS SELECCIONADOS");
        populateFrames();
        framesHint.setTextColor(ACCENT);
        framesHint.setText(delete
                ? "Selecciona las imágenes y pulsa ELIMINAR SELECCIONADAS."
                : "Selecciona varias imágenes y pulsa AÑADIR STICKERS SELECCIONADOS.");
    }

    private void exitFrameSelectionMode() {
        multiSelectMode = false;
        deleteFrameMode = false;
        framesActionBar.setVisibility(View.GONE);
        selectedFrames.clear();
        if (selectedFrameIndex >= 0 && selectedFrameIndex < frames.size()) {
            selectedFrames.add(selectedFrameIndex);
        }
        populateFrames();
        framesHint.setTextColor(MUTED);
        framesHint.setText("Toca un fotograma o mantén pulsado para más opciones.");
    }

    private void showCropEditor(final boolean forVideo, final int frameIndex) {
        if (selectedVideo == null) {
            Toast.makeText(this, "Elige un vídeo primero", Toast.LENGTH_SHORT).show();
            return;
        }
        final long time;
        if (forVideo) {
            long end = fragmentEndMs > fragmentStartMs ? fragmentEndMs : sourceDurationMs;
            time = Math.max(fragmentStartMs, Math.min(Math.max(fragmentStartMs, end),
                    selectedFrameMs > 0 ? selectedFrameMs : fragmentStartMs));
        } else {
            if (frameIndex < 0 || frameIndex >= frames.size()) {
                Toast.makeText(this, "Elige un fotograma primero", Toast.LENGTH_SHORT).show();
                return;
            }
            time = frames.get(frameIndex).timeMs;
        }
        final CropSettings initial = (forVideo
                ? videoCrop
                : (frameCrops.get(time) != null ? frameCrops.get(time)
                : CropSettings.center())).copy();
        final Dialog progress = new Dialog(this);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout loading = dialogPanel();
        TextView loadingTitle = new TextView(this);
        loadingTitle.setText("PREPARANDO ENCUADRE");
        loadingTitle.setTextSize(12);
        loadingTitle.setTextColor(GREEN);
        loadingTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        loading.addView(loadingTitle);
        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        barLp.topMargin = dp(8);
        barLp.gravity = Gravity.CENTER_HORIZONTAL;
        loading.addView(bar, barLp);
        progress.setCancelable(false);
        progress.setCanceledOnTouchOutside(false);
        showDialogWindow(progress, loading);
        new Thread(() -> {
            Bitmap raw = null;
            String error = null;
            try {
                raw = FrameExtractor.rawFrameAt(this, selectedVideo, time, 1024);
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final Bitmap bitmap = raw;
            final String failure = error;
            runOnUiThread(() -> {
                progress.dismiss();
                if (bitmap == null) {
                    Toast.makeText(this, "No se pudo leer el fotograma: " + failure,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                showCropEditorDialog(forVideo, frameIndex, time, bitmap, initial);
            });
        }, "crop-frame").start();
    }

    private void showCropEditorDialog(final boolean forVideo, final int frameIndex,
                                      final long time, final Bitmap bitmap,
                                      final CropSettings initial) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText(forVideo ? "CENTRAR VÍDEO" : "CENTRAR FOTOGRAMA");
        title.setTextSize(13);
        title.setTextColor(GREEN);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Arrastra la imagen para centrarla. El cuadrado es el sticker 512×512."
                + (forVideo ? "\nSe aplicará al fragmento de vídeo." : ""));
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(6), 0, dp(8));
        panel.addView(hint);

        final CropEditorView editor = new CropEditorView(this);
        editor.setBitmap(bitmap);
        editor.setCrop(initial.copy());
        LinearLayout.LayoutParams editorLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(280));
        editorLp.gravity = Gravity.CENTER_HORIZONTAL;
        panel.addView(editor, editorLp);

        final TextView zoomLabel = new TextView(this);
        zoomLabel.setTextSize(9);
        zoomLabel.setTextColor(MUTED);
        zoomLabel.setGravity(Gravity.CENTER);
        panel.addView(zoomLabel, lpMatchWrapTop(dp(6)));
        final android.widget.SeekBar zoom = new android.widget.SeekBar(this);
        zoom.setMax(200);
        zoom.setProgress(Math.round((initial.zoom - 1f) * 100f));
        zoom.setProgressTintList(ColorStateList.valueOf(GREEN));
        zoom.setProgressBackgroundTintList(ColorStateList.valueOf(STROKE));
        zoom.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int value,
                                          boolean fromUser) {
                float z = 1f + value / 100f;
                editor.setZoom(z);
                zoomLabel.setText(String.format(Locale.US,
                        "ZOOM %.1f× · arrastra para centrar", z));
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        zoomLabel.setText(String.format(Locale.US, "ZOOM %.1f× · arrastra para centrar",
                initial.zoom));
        panel.addView(zoom, lpMatchWrapTop(dp(2)));

        Button center = action("CENTRAR (AUTO)", false, GREEN, GREEN);
        center.setOnClickListener(v -> {
            editor.setCrop(CropSettings.center());
            zoom.setProgress(0);
            zoomLabel.setText("ZOOM 1.0× · arrastra para centrar");
        });
        panel.addView(center, lpMatchWrapTop(dp(6)));

        Button apply = action(forVideo ? "APLICAR AL VÍDEO" : "APLICAR A ESTA IMAGEN",
                true, GREEN, contrastText(GREEN));
        apply.setOnClickListener(v -> {
            dialog.dismiss();
            applyCrop(forVideo, time, editor.getCrop(), false);
        });
        panel.addView(apply, lpMatchWrapTop(dp(6)));

        Button applyAll = action("APLICAR A TODO (FOTOGRAMAS + VÍDEO)",
                true, AMBER, contrastText(AMBER));
        applyAll.setOnClickListener(v -> {
            dialog.dismiss();
            applyCrop(forVideo, time, editor.getCrop(), true);
        });
        panel.addView(applyAll, lpMatchWrapTop(dp(6)));

        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(8)));
        dialog.setOnDismissListener(d -> {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        });
        showDialogWindow(dialog, panel);
    }

    private void applyCrop(boolean forVideo, long time, CropSettings crop, boolean all) {
        CropSettings value = crop.copy();
        if (all) {
            videoCrop = value.copy();
            for (FrameExtractor.Frame frame : frames) {
                frameCrops.put(frame.timeMs, value.copy());
            }
        } else if (forVideo) {
            videoCrop = value.copy();
        } else {
            frameCrops.put(time, value.copy());
        }
        updateEntregFramePreview();
        if (selectedFrameIndex >= 0 && selectedFrameIndex < frames.size()) {
            loadFramePreview(selectedFrameIndex);
        }
        if (all || !forVideo) {
            refreshFrameThumbnails();
        }
        setStatus("ENCUADRE APLICADO\n"
                + (all ? "Fotogramas y vídeo" : (forVideo ? "Vídeo" : "Fotograma"))
                + " · X " + Math.round(value.centerX * 100) + "% · Y "
                + Math.round(value.centerY * 100) + "% · "
                + String.format(Locale.US, "%.1f×", value.zoom));
    }

    private void refreshFrameThumbnails() {
        if (selectedVideo == null || frames.isEmpty()) return;
        final Uri video = selectedVideo;
        final java.util.List<Long> times = new ArrayList<>();
        for (FrameExtractor.Frame frame : frames) times.add(frame.timeMs);
        final int expected = frames.size();
        framesHint.setTextColor(MUTED);
        framesHint.setText("Aplicando encuadre a los fotogramas…");
        new Thread(() -> {
            java.util.List<FrameExtractor.Frame> updated = new ArrayList<>();
            try {
                for (long time : times) {
                    Bitmap bitmap = FrameExtractor.frameAt(this, video, time, 160,
                            frameCrops.get(time));
                    updated.add(new FrameExtractor.Frame(time, bitmap));
                }
            } catch (Exception e) {
                for (FrameExtractor.Frame frame : updated) {
                    if (frame.bitmap != null) frame.bitmap.recycle();
                }
                runOnUiThread(() -> {
                    framesHint.setTextColor(AMBER);
                    framesHint.setText("No se pudo aplicar el encuadre: " + e.getMessage());
                });
                return;
            }
            runOnUiThread(() -> {
                if (!video.equals(selectedVideo)) {
                    for (FrameExtractor.Frame frame : updated) frame.bitmap.recycle();
                    return;
                }
                if (frames.size() != expected) {
                    for (FrameExtractor.Frame frame : updated) frame.bitmap.recycle();
                    return;
                }
                for (FrameExtractor.Frame frame : frames) {
                    if (frame.bitmap != null) frame.bitmap.recycle();
                }
                frames.clear();
                frames.addAll(updated);
                populateFrames();
                updateFragmentStrip();
                framesHint.setTextColor(MUTED);
                framesHint.setText("Toca un fotograma o mantén pulsado para más opciones.");
                updateEntregFramePreview();
            });
        }, "crop-thumbs").start();
    }

    private void showFrameMenu(View anchor, int index) {
        if (index < 0 || index >= frames.size()) return;
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageView thumb = new ImageView(this);
        thumb.setImageBitmap(frames.get(index).bitmap);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setClipToOutline(true);
        thumb.setBackground(outlined(CARD, 14));
        header.addView(thumb, new LinearLayout.LayoutParams(dp(62), dp(62)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titlesLp.leftMargin = dp(12);
        header.addView(titles, titlesLp);
        TextView title = new TextView(this);
        title.setText("IMAGEN · " + formatTime(frames.get(index).timeMs));
        title.setTextSize(13);
        title.setLetterSpacing(0.1f);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titles.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Elige una acción");
        hint.setTextSize(10);
        hint.setTextColor(MUTED);
        titles.addView(hint);

        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(22);
        close.setTextColor(MUTED);
        close.setGravity(Gravity.CENTER);
        close.setBackground(panelStroke(10));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
        panel.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(withAlpha(ACCENT, 0x44));
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        dividerLp.topMargin = dp(12);
        panel.addView(divider, dividerLp);

        addFrameMenuRow(panel, "◉", "Elegir imagen", "Usar solo esta imagen",
                ACCENT, dialog, () -> selectSingleFrame(index));
        addFrameMenuRow(panel, "⛶", "Centrar imagen",
                "Elegir el encuadre 512×512 de esta imagen", GREEN, dialog,
                () -> showCropEditor(false, index));
        addFrameMenuRow(panel, "⊞", "Elegir varias imágenes",
                "Seleccionar varias para un mismo pack", GREEN, dialog,
                () -> enterFrameSelectionMode(false, index));
        addFrameMenuRow(panel, "⌫", "Eliminar imagen", "Quitar esta imagen de la lista",
                RED, dialog, () -> removeFrame(index));
        addFrameMenuRow(panel, "⊘", "Eliminar varias imágenes",
                "Seleccionar varias y borrarlas", AMBER, dialog,
                () -> enterFrameSelectionMode(true, index));

        Button cancel = action("CANCELAR", false, 0, MUTED);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(12)));

        showDialogWindow(dialog, panel);
    }

    private void addFrameMenuRow(LinearLayout parent, String glyph, String label,
                                 String description, int color, Dialog dialog,
                                 Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(roundStroke(CARD, 12, STROKE));
        parent.addView(row, lpMatchWrapTop(dp(6)));

        TextView badge = new TextView(this);
        badge.setText(glyph);
        badge.setTextSize(13);
        badge.setTextColor(color);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(round(withAlpha(color, 0x22), 10));
        row.addView(badge, new LinearLayout.LayoutParams(dp(30), dp(30)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(10);
        row.addView(texts, textsLp);
        TextView text = new TextView(this);
        text.setText(label);
        text.setTextSize(12);
        text.setTextColor(TEXT);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        texts.addView(text);
        TextView desc = new TextView(this);
        desc.setText(description);
        desc.setTextSize(10);
        desc.setTextColor(MUTED);
        texts.addView(desc);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20);
        chevron.setTextColor(withAlpha(color, 0xCC));
        chevron.setGravity(Gravity.CENTER);
        row.addView(chevron, new LinearLayout.LayoutParams(dp(24), dp(24)));

        row.setOnClickListener(v -> {
            dialog.dismiss();
            action.run();
        });
    }

    private void removeFrame(int index) {
        if (index < 0 || index >= frames.size()) return;
        FrameExtractor.Frame removed = frames.remove(index);
        if (removed.bitmap != null) removed.bitmap.recycle();
        selectedFrames.clear();
        selectedFrameIndex = -1;
        if (frames.isEmpty()) {
            clearFrames();
            framesHint.setTextColor(AMBER);
            framesHint.setText("No quedan fotogramas. Elige otro vídeo.");
            return;
        }
        exitFrameSelectionMode();
        selectSingleFrame(Math.min(index, frames.size() - 1));
        updateUi();
    }

    private void removeSelectedFrames() {
        if (selectedFrames.isEmpty()) {
            Toast.makeText(this, "No hay imágenes seleccionadas", Toast.LENGTH_SHORT).show();
            return;
        }
        java.util.List<Integer> indices = new java.util.ArrayList<>(selectedFrames);
        indices.sort(java.util.Collections.reverseOrder());
        for (int index : indices) {
            if (index >= 0 && index < frames.size()) {
                FrameExtractor.Frame removed = frames.remove(index);
                if (removed.bitmap != null) removed.bitmap.recycle();
            }
        }
        selectedFrames.clear();
        selectedFrameIndex = -1;
        multiSelectMode = false;
        deleteFrameMode = false;
        framesActionBar.setVisibility(View.GONE);
        populateFrames();
        if (frames.isEmpty()) {
            framesHint.setTextColor(AMBER);
            framesHint.setText("No quedan fotogramas. Elige otro vídeo.");
        } else {
            selectSingleFrame(0);
            updateUi();
            Toast.makeText(this, "Imágenes eliminadas", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadFramePreview(int index) {
        if (index < 0 || index >= frames.size()) return;
        final Uri uri = selectedVideo;
        final long time = frames.get(index).timeMs;
        selectedFrameMs = time;
        new Thread(() -> {
            try {
                final Bitmap bitmap = FrameExtractor.frameAt(this, uri, time, 512,
                        frameCrops.get(time));
                runOnUiThread(() -> {
                    if (time != selectedFrameMs) {
                        bitmap.recycle();
                        return;
                    }
                    if (selectedFrame512 != null) selectedFrame512.recycle();
                    selectedFrame512 = bitmap;
                    previewPath = null;
                    preview.clearColorFilter();
                    preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    preview.setImageBitmap(bitmap);
                    updateEntregFramePreview();
                });
            } catch (Exception ignored) {
            }
        }, "frame-512").start();
    }

    private void updateEntregFramePreview() {
        if (entregFramePreview == null || entregFrameLabel == null) return;
        if (selectedFrame512 == null || selectedFrame512.isRecycled()) {
            entregFramePreview.setVisibility(View.GONE);
            entregFrameLabel.setText("FOTOGRAMA ELEGIDO\n"
                    + "Selecciona una imagen en FOTOGRAMAS.");
        } else {
            entregFramePreview.setVisibility(View.VISIBLE);
            entregFramePreview.setImageBitmap(selectedFrame512);
            CropSettings fc = frameCrops.get(selectedFrameMs);
            if (fc == null) fc = CropSettings.center();
            entregFrameLabel.setText("FOTOGRAMA ELEGIDO · " + formatTime(selectedFrameMs)
                    + "\nImagen  X " + Math.round(fc.centerX * 100) + "% · Y "
                    + Math.round(fc.centerY * 100) + "% · "
                    + String.format(Locale.US, "%.1f×", fc.zoom)
                    + "\nVídeo   X " + Math.round(videoCrop.centerX * 100) + "% · Y "
                    + Math.round(videoCrop.centerY * 100) + "% · "
                    + String.format(Locale.US, "%.1f×", videoCrop.zoom));
        }
        if (entregCropGuide != null) {
            entregCropGuide.setVideoSize(entregVideoWidth, entregVideoHeight);
            entregCropGuide.setCrop(videoCrop);
        }
    }

    /** Un fotograma por segmento del plan; conserva la selección manual si cae dentro. */
    private java.util.List<Long> imagePackTimes() {
        StickerPlan plan = StickerPlan.build(sourceDurationMs, fragmentStartMs,
                fragmentEndMs, motionSelectedDurations);
        currentPlan = plan;
        if (plan.isEmpty()) return new ArrayList<>();
        java.util.List<Long> manual = selectedFrameTimes();
        java.util.List<Long> times = new ArrayList<>();
        for (StickerPlan.Segment segment : plan.segments) {
            long target = (segment.startMs + segment.endMs) / 2;
            long chosen = target;
            long bestDiff = Long.MAX_VALUE;
            for (long time : manual) {
                if (time < segment.startMs - 1 || time > segment.endMs + 1) continue;
                long diff = Math.abs(time - target);
                if (diff < bestDiff) {
                    bestDiff = diff;
                    chosen = time;
                }
            }
            times.add(chosen);
            if (times.size() >= StickerPlan.MAX_SEGMENTS) break;
        }
        return times;
    }

    private java.util.List<Long> selectedFrameTimes() {
        java.util.List<Integer> indices = new java.util.ArrayList<>(selectedFrames);
        if (indices.isEmpty() && selectedFrameIndex >= 0) {
            indices.add(selectedFrameIndex);
        }
        java.util.List<Long> times = new java.util.ArrayList<>();
        long start = fragmentStartMs;
        long end = fragmentEndMs;
        boolean hasFragment = end > start;
        for (int index : indices) {
            if (index >= 0 && index < frames.size()) {
                long time = frames.get(index).timeMs;
                if (!hasFragment || (time >= start - 1 && time <= end + 1)) {
                    times.add(time);
                }
            }
        }
        if (times.isEmpty() && hasFragment) {
            times.add(Math.max(0, Math.min(end - 1, start)));
        }
        return times;
    }

    /** AÑADIR STICKER/PACK usa el apartado activo: fotogramas o vídeo. */
    private void addStickerFromCurrentMode(boolean pack) {
        if (stickerModeVideo) {
            if (selectedVideo == null || sourceDurationMs <= 0) {
                Toast.makeText(this, "Elige un vídeo y espera a que cargue",
                        Toast.LENGTH_LONG).show();
                return;
            }
            pendingMotionAudio = false;
            pendingSendChat = false;
            createAnimatedPack(true);
        } else {
            addSelectedStickers(pack);
        }
    }

    private void addSelectedStickers() {
        addSelectedStickers(false);
    }

    private void addSelectedStickers(boolean usePlan) {
        if (selectedVideo == null) {
            Toast.makeText(this, "Elige un vídeo primero", Toast.LENGTH_LONG).show();
            return;
        }
        if (frames.isEmpty()) {
            Toast.makeText(this, "Extrae y selecciona fotogramas primero",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final java.util.List<Long> times = usePlan ? imagePackTimes() : selectedFrameTimes();
        if (times.isEmpty()) {
            Toast.makeText(this, usePlan
                            ? "El plan no genera imágenes: ajusta el recorte o las duraciones."
                            : "Selecciona un fotograma del fragmento",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final String pkg = whatsAppPackage();
        if (pkg == null) {
            Toast.makeText(this, "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
            return;
        }
        final String name = displayName(selectedVideo);
        final int count = times.size();
        disablePackButtons(true);
        setStatus("CREANDO PACK DE " + count + " STICKER" + (count == 1 ? "" : "S") + "…\n"
                + (count < 3 ? "WhatsApp exige mínimo 3: se añaden transparentes de relleno."
                : "Solo se añadirán los fotogramas seleccionados."));
        new Thread(() -> {
            try {
                final StickerPackBuilder.Pack pack = StickerPackBuilder.buildFromFrames(
                        this, selectedVideo, times, name, frameCrops);
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    pendingPackAnimated = false;
                    launchAddPack(pack, pkg);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    setStatus("ERROR AL AÑADIR STICKER\n" + message);
                });
            }
        }, "selected-pack").start();
    }

    private String formatTime(long ms) {
        long total = ms / 1000;
        return String.format(Locale.US, "%d:%02d.%d", total / 60, total % 60,
                (ms % 1000) / 100);
    }

    private void showMp4ListDialog(final List<File> files) {
        if (files == null || files.isEmpty()) return;
        ArrayList<String> paths = new ArrayList<>();
        for (File file : files) {
            if (file != null && file.isFile()) paths.add(file.getAbsolutePath());
        }
        if (paths.isEmpty()) return;
        startActivity(new android.content.Intent(this, Mp4ResultActivity.class)
                .putStringArrayListExtra("paths", paths));
    }

    private Uri publishToGallery(File source) throws IOException {
        if (publishedUri != null) return publishedUri;
        return publishCopyToGallery(source);
    }

    private Uri publishCopyToGallery(File source) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, source.getName());
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH,
                Environment.DIRECTORY_MOVIES + "/SoundStickerStudio");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Video.Media.IS_PENDING, 1);
        }

        Uri dest = getContentResolver().insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        if (dest == null) throw new IOException("No se pudo guardar el sticker en la galería");

        try {
            try (InputStream in = new FileInputStream(source);
                 OutputStream os = getContentResolver().openOutputStream(dest)) {
                if (os == null) throw new IOException("Salida de MediaStore no disponible");
                byte[] chunk = new byte[64 * 1024];
                int read;
                while ((read = in.read(chunk)) > 0) os.write(chunk, 0, read);
                os.flush();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.Video.Media.IS_PENDING, 0);
                getContentResolver().update(dest, done, null, null);
            }
            return dest;
        } catch (IOException | RuntimeException e) {
            try {
                getContentResolver().delete(dest, null, null);
            } catch (RuntimeException ignored) {
            }
            throw e;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICACIONES) {
            if (grantResults.length == 0
                    || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this,
                        "Sin notificaciones, Android puede cerrar la sesión en segundo plano",
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (requestCode != REQUEST_LEGACY_WRITE) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            setStatus("PERMISO CONCEDIDO\nVuelve a elegir el vídeo con ELEGIR VÍDEO");
        } else {
            Toast.makeText(this, "Se necesita permiso de almacenamiento para guardar el sticker",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void maybeRequestLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return;
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQUEST_LEGACY_WRITE);
        }
    }

    /** Puente temporal para abrir opciones avanzadas que aún viven en Views. */
    private void handleUiIntent(Intent intent) {
        if (intent == null) return;
        if (intent.getBooleanExtra("open_legacy_center", false)) {
            new Handler(Looper.getMainLooper()).postDelayed(this::showShareCenter, 300);
        }
        if (intent.getBooleanExtra("open_export_format", false)) {
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                StickerPackBuilder.Pack pack = StickerPackBuilder.lastPack(this);
                if (pack != null && !pack.stickers.isEmpty()) {
                    showExportFormatFor(pack, new ArrayList<>(pack.stickers));
                } else {
                    setStatus("No hay pack para exportar");
                }
            }, 300);
        }
    }

    /**
     * Atajo sólo para builds de depuración, para probar desde Termux:
     *
     *   adb shell am start -n com.dujani.soundsticker/.MainActivity \
     *       --es test_path /ruta/al/video.mp4 --ez auto_export true
     */
    private void handleTestIntent(Intent intent) {
        if (intent == null) return;
        boolean debuggable = (getApplicationInfo().flags
                & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (!debuggable) return;

        String testAction = intent.getStringExtra("test_action");
        if (testAction != null && !testAction.isEmpty()) {
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                switch (testAction) {
                    case "image_share":
                        preparePack(false);
                        break;
                    case "image_add":
                        preparePack(true);
                        break;
                    case "motion_share":
                        createAnimatedPack(false);
                        break;
                    case "motion_audio":
                        createMotionAudioPack();
                        break;
                    case "send_chat":
                        sharePackToChat();
                        break;
                    case "provider_test":
                        runProviderTest();
                        break;
                    case "saf_test":
                        runSafCopyTest();
                        break;
                    case "share_center":
                        showShareCenter();
                        break;
                    case "terminal":
                        startActivity(new android.content.Intent(
                                this, TerminalActivity.class));
                        break;
                    case "trash_test":
                        runTrashTest();
                        break;
                    case "trash_persist_write":
                        runTrashPersistWrite();
                        break;
                    case "trash_persist_read":
                        runTrashPersistRead();
                        break;
                    case "trash_media_test":
                        runTrashMediaTest();
                        break;
                    case "trash_conflict_test":
                        runTrashConflictTest();
                        break;
                    case "trash_empty":
                        new Thread(() -> {
                            TrashManager.Result result = TrashManager.empty(this);
                            writeTestReport("trash_empty.txt", "TRASH EMPTY ok="
                                    + result.ok + " failed=" + result.failed
                                    + " remaining=" + TrashManager.list(this).size());
                        }, "trash-empty-test").start();
                        break;
                    case "trash_ui":
                        showTrashDialog();
                        break;
                    case "export_test":
                        runExportTest();
                        break;
                    case "plan_test":
                        runPlanTest();
                        break;
                    case "mixed_pack_test":
                        runMixedPackTest();
                        break;
                    case "mixed_image_pack_test":
                        runMixedImagePackTest();
                        break;
                    case "mixed_pack_ui_test": {
                        Uri test = Uri.parse(
                                "file:///storage/emulated/0/Download/duration_test.mp4");
                        selectedVideo = test;
                        sourceDurationMs = FrameExtractor.durationMs(this, test);
                        fragmentStartMs = 0;
                        fragmentEndMs = sourceDurationMs;
                        motionSelectedDurations.clear();
                        motionSelectedDurations.add(10);
                        motionSelectedDurations.add(5);
                        updateMotionCards();
                        createAnimatedPack(false);
                        break;
                    }
                    case "duration_plan_test":
                        runDurationPlanTest();
                        break;
                    case "export_plan_test": {
                        Uri test = Uri.parse(
                                "file:///storage/emulated/0/Download/mp4_plan_test.mp4");
                        selectedVideo = test;
                        sourceDurationMs = FrameExtractor.durationMs(this, test);
                        fragmentStartMs = 0;
                        fragmentEndMs = sourceDurationMs;
                        motionSelectedDurations.clear();
                        motionSelectedDurations.add(10);
                        motionSelectedDurations.add(5);
                        updateMotionCards();
                        testMode = false;
                        autoPack = false;
                        autoAnimated = false;
                        exportSticker();
                        new android.os.Handler(Looper.getMainLooper()).postDelayed(() -> {
                            StringBuilder report = new StringBuilder("EXPORT PLAN TEST\n")
                                    .append("plan=").append(currentPlan == null ? "null"
                                            : currentPlan.summary()).append("\n")
                                    .append("files=").append(lastExportedMp4s.size())
                                    .append("\n");
                            for (File file : lastExportedMp4s) {
                                report.append(file.getAbsolutePath()).append("\n")
                                        .append(sampleStats(file));
                            }
                            writeTestReport("export_plan_test.txt", report.toString());
                        }, 35000);
                        break;
                    }
                    case "make_test_zip":
                        makeTestZip();
                        break;
                    case "theme_presets":
                        startActivityForResult(new android.content.Intent(
                                this, ThemePresetActivity.class), REQUEST_THEME_PRESET);
                        break;
                    case "file_center":
                        startActivity(new android.content.Intent(
                                this, FileCenterActivity.class));
                        break;
                    case "sticker_finder":
                        startActivity(new android.content.Intent(
                                this, StickerFinderActivity.class));
                        break;
                    case "dashboard":
                        startActivity(new android.content.Intent(
                                this,
                                com.dujani.soundsticker.dashboard.DashboardActivity.class));
                        break;
                    case "add_modes_test": {
                        StickerPackBuilder.Pack last = StickerPackBuilder.lastPack(this);
                        if (last == null) {
                            setStatus("No hay pack para mostrar");
                        } else {
                            showAddPackModes(last);
                        }
                        break;
                    }
                    case "official_contract_test":
                        runOfficialContractTest();
                        break;
                    case "official_add_test":
                        runOfficialAddTest(intent.getStringExtra("test_target"));
                        break;
                    case "official_add_animated_test":
                        runOfficialAnimatedAddTest(intent.getStringExtra("test_target"),
                                intent.getStringExtra("test_path"));
                        break;
                    case "official_verify":
                        runOfficialVerifyTest(intent.getStringExtra("test_pack_id"));
                        break;
                    case "capabilities_test": {
                        WhatsAppCapabilities caps = WhatsAppCapabilities.detect(this);
                        StringBuilder report = new StringBuilder("CAPABILITIES\n")
                                .append(caps.summary).append("\n");
                        for (WhatsAppCapabilities.Target target : caps.targets) {
                            report.append(target.packageName).append(" ")
                                    .append(target.label).append(" ")
                                    .append(target.versionName).append(" code=")
                                    .append(target.versionCode).append(" enabled=")
                                    .append(target.enabled).append(" webp=")
                                    .append(target.webpImport).append("\n");
                        }
                        writeTestReport("capabilities_test.txt", report.toString());
                        break;
                    }
                    case "audio_pack_ui": {
                        StickerPackBuilder.Pack found = null;
                        for (StickerPackBuilder.Pack p : StickerPackBuilder.all(this)) {
                            if (!p.animated) continue;
                            if (PackValidator.validate(this, p).ok) {
                                found = p;
                                break;
                            }
                            if (p.stickers.size() >= 1 && p.stickers.size() < 3) {
                                try {
                                    StickerPackBuilder.Pack subset =
                                            StickerPackBuilder.buildSubset(this, p, p.stickers);
                                    if (PackValidator.validate(this, subset).ok) {
                                        found = subset;
                                        break;
                                    }
                                } catch (Exception ignored) {
                                }
                            }
                        }
                        if (found != null) addAnimatedPackWithAudio(found, null);
                        else Toast.makeText(this, "No hay pack animado válido",
                                Toast.LENGTH_LONG).show();
                        break;
                    }
                    case "audio_flow_test": {
                        Uri test = Uri.parse(
                                "file:///storage/emulated/0/Download/fusion_test.mp4");
                        selectedVideo = test;
                        sourceDurationMs = FrameExtractor.durationMs(this, test);
                        fragmentStartMs = 0;
                        fragmentEndMs = sourceDurationMs;
                        motionSelectedDurations.clear();
                        motionSelectedDurations.add(5);
                        updateMotionCards();
                        createMotionAudioPack();
                        break;
                    }
                    case "fusion_test":
                        runFusionTest();
                        break;
                    case "validator_test": {
                        StickerPackBuilder.Pack pack = StickerPackBuilder.lastPack(this);
                        StringBuilder report = new StringBuilder("VALIDATOR TEST\n");
                        if (pack == null) {
                            report.append("no pack");
                        } else {
                            report.append("pack=").append(pack.id).append(" animated=")
                                    .append(pack.animated).append(" stickers=")
                                    .append(pack.stickers.size()).append("\n");
                            for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                                File file = new File(StickerPackBuilder.dir(this, pack.id),
                                        sticker.fileName);
                                report.append("  ").append(sticker.fileName)
                                        .append(" size=").append(file.length())
                                        .append(" animated=")
                                        .append(PackValidator.isAnimatedWebp(file))
                                        .append(" duration=")
                                        .append(PackValidator.animationDurationMs(file))
                                        .append("\n");
                            }
                            PackValidator.Result result = PackValidator.validate(this, pack);
                            report.append("result=").append(result.ok).append(" ")
                                    .append(result.message);
                            if (pack.animated && pack.stickers.size() < 3) {
                                try {
                                    StickerPackBuilder.Pack subset =
                                            StickerPackBuilder.buildSubset(this, pack,
                                                    pack.stickers);
                                    PackValidator.Result subResult =
                                            PackValidator.validate(this, subset);
                                    report.append("\nsubset=").append(subset.id)
                                            .append(" stickers=")
                                            .append(subset.stickers.size())
                                            .append(" result=").append(subResult.ok)
                                            .append(" ").append(subResult.message);
                                } catch (Exception e) {
                                    report.append("\nsubset error=").append(e.getMessage());
                                }
                            }
                        }
                        writeTestReport("validator_test.txt", report.toString());
                        break;
                    }
                    case "auto_load_test": {
                        Uri test = Uri.parse(
                                "file:///storage/emulated/0/Download/auto_test.mp4");
                        useVideoAsSource(test);
                        new android.os.Handler(Looper.getMainLooper()).postDelayed(() -> {
                            String report = "AUTO LOAD\n"
                                    + "selected=" + (selectedVideo != null) + "\n"
                                    + "duration=" + sourceDurationMs + "\n"
                                    + "frames=" + frames.size() + "\n"
                                    + "selectedFrame=" + selectedFrameIndex + "\n"
                                    + "export=" + (exportButton != null
                                    && exportButton.isEnabled()) + "\n"
                                    + "addPack=" + (addPackButton != null
                                    && addPackButton.isEnabled()) + "\n"
                                    + "addSticker=" + (addStickerButton != null
                                    && addStickerButton.isEnabled()) + "\n"
                                    + "motionShare=" + (createMotionShareButton != null
                                    && createMotionShareButton.isEnabled()) + "\n"
                                    + "motionAudio=" + (createMotionAudioShareButton != null
                                    && createMotionAudioShareButton.isEnabled()) + "\n"
                                    + "animated=" + (animatedButton != null
                                    && animatedButton.isEnabled());
                            writeTestReport("auto_load_test.txt", report);
                        }, 9000);
                        break;
                    }
                    case "duration_ui_test":
                        sourceDurationMs = 120000;
                        fragmentStartMs = 25000;
                        fragmentEndMs = 95000;
                        selectedVideo = Uri.parse("file:///tmp/duration_ui_test.mp4");
                        motionSelectedDurations.clear();
                        motionSelectedDurations.add(20);
                        motionSelectedDurations.add(10);
                        updateMotionCards();
                        if (planPreview != null) {
                            planPreview.post(() -> planPreview.requestRectangleOnScreen(
                                    new android.graphics.Rect(0, 0,
                                            planPreview.getWidth(), planPreview.getHeight()),
                                    true));
                        }
                        break;
                    case "dashboard_test":
                        runDashboardTest();
                        break;
                    case "theme_matrix_test":
                        runThemeMatrixTest();
                        break;
                    case "open_dashboard":
                        startActivity(new Intent(this, DashboardActivity.class));
                        break;
                    case "crop_test":
                        runCropTest();
                        break;
                    case "crop_ui":
                        if (stickerModeVideo) {
                            showCropEditor(true, -1);
                        } else if (selectedFrameIndex >= 0) {
                            showCropEditor(false, selectedFrameIndex);
                        } else if (!frames.isEmpty()) {
                            selectSingleFrame(frames.size() / 2);
                            showCropEditor(false, selectedFrameIndex);
                        }
                        break;
                    case "export_ui": {
                        StickerPackBuilder.Pack pack = StickerPackBuilder.lastPack(this);
                        if (pack != null) showExportFormatFor(pack,
                                new ArrayList<>(pack.stickers));
                        break;
                    }
                    case "cleanup_ui":
                        showCleanupDialog();
                        break;
                    case "share_chooser_test": {
                        File zip = null;
                        File shared = new File(getFilesDir(), "shared");
                        File[] sharedFiles = shared.listFiles();
                        if (sharedFiles != null) {
                            for (File file : sharedFiles) {
                                if (file.isFile() && file.getName().endsWith(".zip")) {
                                    zip = file;
                                    break;
                                }
                            }
                        }
                        if (zip != null) {
                            WhatsAppIntegrationManager.shareFileAny(this, zip,
                                    "application/zip");
                        }
                        break;
                    }
                    case "saf_picker_test":
                        try {
                            File pickerSource = new File(getCacheDir(), "saf_picker_source.bin");
                            try (java.io.FileOutputStream out =
                                         new java.io.FileOutputStream(pickerSource)) {
                                out.write("SAF PICKER TEST 1234567890".getBytes(
                                        java.nio.charset.StandardCharsets.UTF_8));
                            }
                            saveFileWithPicker(pickerSource, "application/octet-stream");
                        } catch (Exception ignored) {
                        }
                        break;
                    default:
                        break;
                }
            }, 3000);
            return;
        }
        String testUri = intent.getStringExtra("test_uri");
        if (testUri != null && !testUri.isEmpty()) {
            final Uri uri = Uri.parse(testUri);
            useVideoAsSource(uri);
            final int testFragStart = intent.getIntExtra("test_frag_start", -1);
            final int testFragEnd = intent.getIntExtra("test_frag_end", -1);
            if (testFragStart >= 0 && testFragEnd > testFragStart) {
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    fragmentStartMs = testFragStart;
                    fragmentEndMs = testFragEnd;
                    updateMotionCards();
                    updateEntregPlayer();
                    updateUi();
                }, 2600);
            }
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (entregVideoView != null) {
                    updateEntregPlayer();
                    entregVideoView.start();
                }
            }, 1400);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                String text = "NATIVE uri=" + uri
                        + " pos=" + (entregVideoView == null ? -1
                        : entregVideoView.getCurrentPosition())
                        + " dur=" + (entregVideoView == null ? -1
                        : entregVideoView.getDuration())
                        + " playing=" + (entregVideoView != null
                        && entregVideoView.isPlaying())
                        + " prepared=" + (entregVideoView != null
                        && entregVideoView.isPrepared())
                        + " vw=" + entregVideoWidth + " vh=" + entregVideoHeight
                        + " sourceDur=" + sourceDurationMs;
                try {
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                            new java.io.File(getFilesDir(), "native_play.txt"))) {
                        out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                } catch (Exception ignored) {
                }
            }, 5000);
            return;
        }

        int setSegment = intent.getIntExtra("set_segment", -1);
        if (isValidMotionSegment(setSegment)) {
            motionSelectedDurations.clear();
            motionSelectedDurations.add(setSegment);
            motionSegmentSeconds = setSegment;
            prefs.edit().putInt(PREF_MOTION_SEGMENT, setSegment)
                    .putString(PREF_MOTION_DURATIONS,
                            joinDurations(motionSelectedDurations)).apply();
            updateMotionCards();
            Toast.makeText(this, "Duración guardada: " + setSegment + " s",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String setDurations = intent.getStringExtra("set_durations");
        if (setDurations != null && !setDurations.isEmpty()) {
            motionSelectedDurations.clear();
            for (String part : setDurations.split(",")) {
                try {
                    int value = Integer.parseInt(part.trim());
                    if (isValidMotionSegment(value)) motionSelectedDurations.add(value);
                } catch (NumberFormatException ignored) {
                }
            }
            if (motionSelectedDurations.isEmpty()) motionSelectedDurations.add(5);
            motionSegmentSeconds = Collections.max(motionSelectedDurations);
            prefs.edit().putInt(PREF_MOTION_SEGMENT, motionSegmentSeconds)
                    .putString(PREF_MOTION_DURATIONS,
                            joinDurations(motionSelectedDurations)).apply();
            updateMotionCards();
            Toast.makeText(this, "Duraciones: " + joinDurations(motionSelectedDurations),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (intent.getBooleanExtra("report_segment", false)) {
            Toast.makeText(this, "Duraciones: " + joinDurations(motionSelectedDurations),
                    Toast.LENGTH_LONG).show();
            return;
        }
        int setCorner = intent.getIntExtra("set_corner", -1);
        if (setCorner >= 1 && setCorner <= 100) {
            ThemeManager.setCornerPercent(this, setCorner);
            applyThemeLive();
            return;
        }
        if (intent.getBooleanExtra("video_mode", false)) {
            setStickerMode(true);
            return;
        }
        if (intent.getBooleanExtra("frame_mode", false)) {
            setStickerMode(false);
            return;
        }
        if (intent.getBooleanExtra("test_cut", false) && selectedVideo != null) {
            new Thread(() -> {
                try {
                    long duration = FrameExtractor.durationMs(this, selectedVideo);
                    long start = Math.min(1000, Math.max(0, duration / 4));
                    long end = Math.min(duration, start + 2000);
                    File out = new File(getCacheDir(), "test_cut.mp4");
                    cutToFile(out, start, end);
                    MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                    retriever.setDataSource(out.getAbsolutePath());
                    String d = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_DURATION);
                    retriever.release();
                    final String text = "CORTE OK " + start + "-" + end + " ms · "
                            + (d == null ? "?" : d) + " ms · " + out.length() + " bytes";
                    try {
                        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(
                                new java.io.File(getFilesDir(), "cut_test.txt"))) {
                            fos.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        }
                    } catch (Exception ignored) {
                    }
                    runOnUiThread(() -> Toast.makeText(this, text, Toast.LENGTH_LONG).show());
                } catch (Exception e) {
                    final String text = "CORTE ERROR " + e.getClass().getSimpleName()
                            + ": " + e.getMessage();
                    try {
                        try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                                new java.io.File(getFilesDir(), "cut_test.txt"))) {
                            out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        }
                    } catch (Exception ignored) {
                    }
                    runOnUiThread(() -> Toast.makeText(this, text, Toast.LENGTH_LONG).show());
                }
            }, "test-cut").start();
            return;
        }
        int testDuration = intent.getIntExtra("test_duration", -1);
        if (testDuration > 0) {
            sourceDurationMs = testDuration * 1000L;
            fragmentStartMs = 0;
            fragmentEndMs = sourceDurationMs;
            updateMotionCards();
            StringBuilder counts = new StringBuilder("COUNTS");
            for (int seconds : MOTION_SEGMENTS) {
                counts.append(" ").append(seconds).append("s=")
                        .append(motionStickerCount(seconds));
            }
            try {
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                        new java.io.File(getFilesDir(), "count_test.txt"))) {
                    out.write(counts.toString().getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {
            }
            return;
        }
        if (intent.getBooleanExtra("video_menu", false)) {
            showVideoMenu();
            return;
        }
        if (intent.getBooleanExtra("show_theme", false)) {
            showThemeDialog();
            return;
        }
        long testAdapt = intent.getLongExtra("test_adapt", -1);
        if (testAdapt > 0) {
            StringBuilder result = new StringBuilder();
            for (long value : new long[]{6000, 30000, 31000, 10000, 20000}) {
                result.append(value).append("ms=")
                        .append(adaptiveStickerSeconds(value)).append("s ");
            }
            try {
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                        new java.io.File(getFilesDir(), "adapt_test.txt"))) {
                    out.write(result.toString().getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {
            }
            return;
        }
        if (intent.getBooleanExtra("test_play", false) && selectedVideo != null) {
            updateEntregPlayer();
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (entregVideoView != null) entregVideoView.start();
            }, 800);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                String text = "PLAY pos=" + (entregVideoView == null ? -1
                                : entregVideoView.getCurrentPosition())
                        + " dur=" + (entregVideoView == null ? -1
                                : entregVideoView.getDuration())
                        + " vw=" + entregVideoWidth + " vh=" + entregVideoHeight;
                try {
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                            new java.io.File(getFilesDir(), "play_test.txt"))) {
                        out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                } catch (Exception ignored) {
                }
            }, 3500);
            return;
        }
        if (intent.getBooleanExtra("motion_audio", false)) {
            createMotionAudioPack();
            return;
        }
        String showOptions = intent.getStringExtra("show_options");
        if (showOptions != null && !showOptions.isEmpty()) {
            StickerPackBuilder.Pack pack = StickerPackBuilder.load(this, showOptions);
            if (pack != null) new PackSendController(this).showFullOptions(pack);
            return;
        }
        String openExplorer = intent.getStringExtra("open_explorer");
        if (openExplorer != null && !openExplorer.isEmpty()) {
            new Handler(Looper.getMainLooper())
                    .postDelayed(this::openStickerFilePicker, 600);
            return;
        }
        String zipPath = intent.getStringExtra("zip_path");
        if (zipPath != null && !zipPath.isEmpty()) {
            File zip = new File(zipPath);
            if (zip.isFile()) {
                importUniversalZip(Uri.fromFile(zip));
            } else {
                Toast.makeText(this, "ZIP de prueba no existe", Toast.LENGTH_LONG).show();
            }
            return;
        }
        String importUrl = intent.getStringExtra("import_url");
        Log.i(TAG, "handleTestIntent import_url=" + importUrl);
        if (importUrl != null && !importUrl.isEmpty()) {
            if (selectedVideo == null) {
                new Handler(Looper.getMainLooper()).postDelayed(
                        () -> importPackFromLink(importUrl), 300);
            } else {
                importPackFromLink(importUrl);
            }
            return;
        }

        String makeWastickers = intent.getStringExtra("make_wastickers");
        if (makeWastickers != null && !makeWastickers.isEmpty()) {
            final StickerPackBuilder.Pack pack = StickerPackBuilder.load(this, makeWastickers);
            if (pack != null) {
                try {
                    java.io.File file = StickerPackShare.write(this, pack);
                    trace("wastickers: " + file.getAbsolutePath() + " " + file.length() + " bytes");
                } catch (Exception e) {
                    trace("wastickers error: " + e);
                }
            }
        }

        String uiStyle = intent.getStringExtra("ui_style");
        if (uiStyle != null) {
            if ("miuix".equalsIgnoreCase(uiStyle)) {
                ThemeManager.setUiStyle(this, ThemeManager.STYLE_MIUIX);
            } else if ("glass".equalsIgnoreCase(uiStyle)) {
                ThemeManager.setUiStyle(this, ThemeManager.STYLE_GLASS);
            } else {
                ThemeManager.setUiStyle(this, ThemeManager.STYLE_M3);
            }
            applyThemeLive();
            return;
        }
        String themeMode = intent.getStringExtra("theme_mode");
        if (themeMode != null) {
            if ("light".equalsIgnoreCase(themeMode)) {
                ThemeManager.setMode(this, ThemeManager.MODE_LIGHT);
            } else if ("dark".equalsIgnoreCase(themeMode)) {
                ThemeManager.setMode(this, ThemeManager.MODE_DARK);
            }
            applyThemeLive();
            return;
        }

        String buildShare = intent.getStringExtra("build_share");
        if (buildShare != null) {
            if ("motion".equalsIgnoreCase(buildShare)) {
                createAnimatedPack(false);
            } else {
                preparePack(false);
            }
            return;
        }

        if (intent.getBooleanExtra("share_pack", false)) {
            new Handler(Looper.getMainLooper()).postDelayed(this::sharePackToChat, 500);
        }

        String installPack = intent.getStringExtra("install_pack");
        if (installPack != null && !installPack.isEmpty()) {
            final StickerPackBuilder.Pack pack = StickerPackBuilder.load(this, installPack);
            if (pack != null) {
                pendingPackAnimated = pack.animated;
                trace("instalando pack existente: " + pack.id + " animated=" + pack.animated
                        + " stickers=" + pack.stickers.size());
                launchAddPack(pack, whatsAppPackage());
            }
        }

        String path = intent.getStringExtra("test_path");
        if (path == null || path.isEmpty()) return;
        File file = new File(path);
        if (!file.isFile()) {
            Log.w(TAG, "test_path no existe: " + path);
            return;
        }
        testMode = true;
        autoPack = intent.getBooleanExtra("auto_pack", false);
        autoAnimated = intent.getBooleanExtra("auto_animated", false);
        selectedVideo = Uri.fromFile(file);
        exportedFile = null;
        publishedUri = null;
        updateUi();
        probeSource(selectedVideo);
        Log.i(TAG, "Vídeo de prueba cargado: " + path);
        if (intent.getBooleanExtra("auto_export", false)) exportSticker();

    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        return String.format(Locale.US, "%.1f MB", kb / 1024.0);
    }
}
