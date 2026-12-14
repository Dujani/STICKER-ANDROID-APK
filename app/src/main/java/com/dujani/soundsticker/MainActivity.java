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
import android.widget.EditText;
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
import com.dujani.soundsticker.dashboard.EqualizerView;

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
    private static final int REQUEST_CONTACTOS = 1004;

    /** Acción que espera el permiso de contactos (selector de destinatarios). */
    private Runnable pendienteContactos;
    private static final int REQUEST_ADD_PACK = 2001;
    private static final int REQUEST_THEME_PRESET = 2002;
    private static final int PICK_STICKER_FILE = 1003;
    private static final int REQUEST_SAVE_DOCUMENT = 3001;

    private static final String PREFS = "sound_sticker";
    private static final String PREF_UPDATE_DISMISSED = "actualizacion_descartada";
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
    /** Último par sound sticker enviado: permite reenviarlo sin regenerar. */
    private StickerPackBuilder.Pack ultimoPackEnvio;
    private SoundStickerWriter.SoundSticker ultimoSoundEnvio;
    private File ultimoMediaEnvio;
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
    private AudioWindowAnalyzer.Analysis audioAnalysis;
    private String audioAnalysisKey;
    private boolean audioAnalysisRunning;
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
    private TextView entregFrameLabel;
    private final Map<Long, CropSettings> frameCrops = new HashMap<>();
    private CropSettings videoCrop = CropSettings.center();
    /** Seguimiento manual por fotogramas clave para todo el vídeo. */
    private MotionTrack videoTrack = new MotionTrack();
    /** Historial universal de deshacer/rehacer. */
    private final EditHistory editHistory = new EditHistory();
    /** Estado capturado al empezar un arrastre continuo (se agrupa en uno). */
    private EditHistory.State pendingEdit;
    private View frameMenuUndo;
    private View frameMenuRedo;
    /** Evita registrar el historial mientras se restaura una instantánea. */
    private boolean restoringEditState;
    private TextView progressPercent;
    private AutoCloseable progressSubscription;
    private String currentProgressId;
    private ImageView entregPoster;
    private int entregVideoWidth;
    private int entregVideoHeight;
    private Uri entregVideoUri;
    private String entregPosterKey;
    private Runnable entregLoop;
    private Button entregPlayButton;
    private boolean entregPlaying;
    private HorizontalScrollView framesScroll;
    private Runnable fragmentLoop;
    private static final int MOTION_TOTAL_SECONDS = 30;
    /** Serializa generaciones de audio: dos a la vez se pisaban los pares. */
    private static final Object MOTION_AUDIO_LOCK = new Object();
    private static final int[] MOTION_SEGMENTS = {5, 10, 20, 30};

    private Button exportButton;
    private Button createMotionAudioShareButton;
    private LinearLayout framesRow;
    private TextView framesHint;
    private TextView modeFrameChip;
    private TextView modeVideoChip;
    private LinearLayout framesActionBar;
    private Button framesActionButton;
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

    /** Firma de la configuración visual para reaccionar al cambiar de tema. */
    private int themeSignature;

    /** Entrada de la cabecera que muestra el modo y abre el selector. */
    private TextView modoEntry;

    /** Última actualización estable encontrada; null si no hay o se descartó. */
    private Actualizaciones.Info actualizacionInfo;
    private LinearLayout updateBanner;
    /** Versión cuyo diálogo de aviso ya se mostró en esta sesión. */
    private String versionDialogoActualizacionMostrada;

    /**
     * Última comprobación automática de actualizaciones. Antes solo se
     * comprobaba en onCreate: si el release se publicaba con la app abierta
     * o en segundo plano, nunca se detectaba hasta matar el proceso.
     */
    private static volatile long ultimaComprobacionActualizacion;
    private static volatile boolean comprobandoActualizacion;
    // Detección inmediata: al abrir o volver a primer plano se comprueba
    // casi al instante (mínimo 15 s entre automáticas para no martillar) y
    // con la app visible cada 60 s. La petición usa ETag/304, que no
    // consume el límite de la API pública de GitHub si nada cambió.
    private static final long INTERVALO_COMPROBACION_MS = 15L * 1000;
    private static final long INTERVALO_PERIODICO_MS = 60L * 1000;
    private final Handler handlerActualizaciones = new Handler(Looper.getMainLooper());
    private final Runnable comprobacionPeriodica = new Runnable() {
        @Override
        public void run() {
            buscarActualizacion(true);
            handlerActualizaciones.postDelayed(this, INTERVALO_PERIODICO_MS);
        }
    };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        // Tipografía y contornos persistentes antes de construir la interfaz:
        // el primer fotograma ya usa la configuración guardada en DataStore.
        AppearanceStore.cargarBloqueante(this);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        applyPalette(ThemeManager.load(this));
        InterfaceStyleStore.INSTANCE.cargarBloqueante(this);
        themeSignature = themeSignature();
        configureWindow();
        restoreState();
        // Nueva variación de color para los bordes animados en cada apertura.
        AnimatedBorders.INSTANCE.nuevaSesion();
        buildUi();
        bindProgress();
        updateUi();
        mostrarSelectorModoSiHaceFalta();
        buscarActualizacion();
        comprobarApiAudioWhatsApp();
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
                uiToast( "El enlace no contiene un pack", Toast.LENGTH_LONG).show();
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText(text);
        body.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        body.setTag(UiText.DESCRIPCION);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(10), 0, dp(4));
        panel.addView(body);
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        Button send = action("MENÚ", true, ACCENT, contrastText(ACCENT));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);
        TextView body = new TextView(this);
        body.setText(message + "\n\nComprueba que el enlace sea público y que el archivo "
                + ".wastickers tenga portada y stickers WebP 512×512.");
        body.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        body.setTag(UiText.DESCRIPCION);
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                    uiToast( "Selecciona al menos un sticker",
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
            Button options = action("MENÚ", true,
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
                + "«SoundStickerStudio» y «Siempre»: los próximos ZIP y .stk se abrirán "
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                uiToast( "No se pudo reproducir: " + e.getMessage(),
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
                    uiToast( "No se pudo preparar el sticker: "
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
                    uiToast( "Vídeo guardado en Movies/SoundStickerStudio",
                            Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    uiToast( "No se pudo guardar: " + e.getMessage(),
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
        line.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        line.setAllCaps(true);
        line.setMaxLines(1);
        line.setPadding(0, dp(1), 0, dp(1));
        return line;
    }

    private void configureWindow() {
        Window window = getWindow();
        // La barra de navegación pertenece al estilo activo: automática,
        // sólida o teñida con el acento (TEMAS → ESTILO DE INTERFAZ).
        int navColor = StyleConfigStore.INSTANCE.navBarColor(
                this, ThemeManager.load(this));
        int bottomStyle = StyleConfigStore.INSTANCE.actual(this).getBottomStyle();
        int navFinal = bottomStyle == ThemeManager.BOTTOM_MINIMAL
                ? Color.TRANSPARENT : navColor;
        window.setStatusBarColor(BG);
        window.setNavigationBarColor(navFinal);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.setNavigationBarDividerColor(
                    bottomStyle == ThemeManager.BOTTOM_GLASS
                            ? withAlpha(ACCENT, 0x70) : Color.TRANSPARENT);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        window.setBackgroundDrawable(new ColorDrawable(BG));
        int flags = 0;
        if (luminance(BG) > 0.5) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (luminance(navFinal) > 0.5) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        window.getDecorView().setSystemUiVisibility(flags);
    }

    /** Resume en un entero todo lo que cambia la apariencia de esta pantalla. */
    private int themeSignature() {
        ThemeManager.Palette p = ThemeManager.load(this);
        int firma = 17;
        int[] colores = {p.bg, p.card, p.stroke, p.text, p.muted, p.accent,
                p.green, p.amber, p.red, p.section[0], p.section[1],
                p.section[2], p.section[3]};
        for (int color : colores) firma = firma * 31 + color;
        firma = firma * 31 + ThemeManager.getUiStyle(this);
        firma = firma * 31 + ThemeManager.getCornerPercent(this);
        firma = firma * 31 + ThemeManager.getCardOpacity(this);
        firma = firma * 31 + ThemeManager.getGlassBlur(this);
        firma = firma * 31 + ThemeManager.getBackgroundStyle(this);
        firma = firma * 31 + ThemeManager.getBottomStyle(this);
        firma = firma * 31 + ThemeManager.getMode(this);
        // El contorno global (intensidad y grosor 0–10) también forma parte de
        // la apariencia: al volver de TEMAS la interfaz se reconstruye con el
        // valor recién elegido, sin reiniciar la app.
        firma = firma * 31 + AppearanceStore.INSTANCE.intensidadContorno();
        firma = firma * 31 + AppearanceStore.INSTANCE.grosorContorno();
        // Barras, controles, menús, diálogos y superficies de cada estilo
        // forman parte de la firma: al cambiarlos en Temas la pantalla se
        // reconstruye sin reiniciar y sin perder la sección.
        firma = firma * 31 + StyleConfigStore.INSTANCE.signature(this);
        return firma;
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
        cardOpacity = Math.max(30, Math.min(255, ThemeManager.getCardOpacity(this)));
        glassBlur = Math.max(0, Math.min(30, ThemeManager.getGlassBlur(this)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Si el tema cambió mientras otra pantalla estaba delante, se rehace
        // la interfaz completa: colores, tarjetas, bordes, textos e iconos.
        // No se espera a reiniciar la app ni se deja ninguna vista con el tema
        // anterior.
        int firmaActual = themeSignature();
        if (firmaActual != themeSignature) {
            themeSignature = firmaActual;
            // Reconstrucción viva: conserva la actividad, el vídeo y la
            // selección; no reinicia la app ni deja colores del tema anterior.
            applyThemeLive();
        }
        // Al volver a primer plano se comprueba de inmediato si hay una
        // actualización recién subida, y mientras la app está visible se
        // repite cada minuto: se detecta sin esperar ni reiniciar la app.
        if (menuResultadoPendiente != null) {
            Runnable pendiente = menuResultadoPendiente;
            menuResultadoPendiente = null;
            new Handler(Looper.getMainLooper()).postDelayed(pendiente, 350);
        }
        buscarActualizacion(false);
        handlerActualizaciones.removeCallbacks(comprobacionPeriodica);
        handlerActualizaciones.postDelayed(
                comprobacionPeriodica, INTERVALO_PERIODICO_MS);
        // Los bordes animados solo consumen CPU mientras la app está visible.
        AnimatedBorders.INSTANCE.iniciar();
        // Si se cambió TEMAS → TIPOGRAFÍA mientras esta pantalla estaba en
        // segundo plano, se aplica el valor persistido al volver.
        AppearanceStore.INSTANCE.iniciar(this);
        AppearanceStore.INSTANCE.escalar(findViewById(android.R.id.content));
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
    protected void onPause() {
        handlerActualizaciones.removeCallbacks(comprobacionPeriodica);
        // Al salir de primer plano se olvida el aviso ya mostrado: en la
        // siguiente apertura la detección vuelve a mostrar el diálogo si
        // la actualización sigue pendiente (antes quedaba quemado para
        // toda la vida de la actividad y no reaparecía al reabrir).
        versionDialogoActualizacionMostrada = null;
        super.onPause();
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
        // La barra de herramientas puede ser estándar o compacta según el
        // estilo activo; el resto de la composición no se altera.
        boolean compactToolbar = StyleConfigStore.INSTANCE.toolbarCompact(this);
        // El fondo animado global vive en una capa propia detrás del
        // contenido. El contenedor debe ser transparente para no taparlo.
        root.setBackgroundColor(Color.TRANSPARENT);

        // Cabecera
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header, lpMatchWrap());
        if (compactToolbar) {
            root.setPadding(dp(20), dp(10), dp(20), dp(28));
        }

        updateBanner = new LinearLayout(this);
        updateBanner.setOrientation(LinearLayout.VERTICAL);
        updateBanner.setPadding(dp(14), dp(10), dp(14), dp(10));
        updateBanner.setBackground(roundStroke(CARD, 12, AMBER, 2f));
        updateBanner.setVisibility(View.GONE);
        root.addView(updateBanner, lpMatchWrapTop(dp(10)));
        actualizarBannerActualizacion();

        // Icono animado: reutiliza exactamente el EqualizerView de la pantalla
        // «Información» para que el movimiento, los efectos, la velocidad y la
        // continuidad sean idénticos. El contenedor conserva tamaño y posición.
        FrameLayout logoBox = new FrameLayout(this);
        logoBox.setBackground(outlined(CARD, 14));
        logoBox.setClipToOutline(true);
        EqualizerView logo = new EqualizerView(this, true);
        logo.setContentDescription("Icono de ecualizador StickerTech");
        FrameLayout.LayoutParams logoLp = new FrameLayout.LayoutParams(
                dp(40), dp(40), Gravity.CENTER);
        logoBox.addView(logo, logoLp);
        int logoSize = compactToolbar ? 40 : 48;
        header.addView(logoBox, new LinearLayout.LayoutParams(dp(logoSize), dp(logoSize)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        header.addView(titles, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("LABORATORIO");
        title.setTextSize(compactToolbar ? 17 : 20);
        title.setMaxLines(1);
        title.setLetterSpacing(0.1f);
        title.setTextColor(TEXT);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        title.setOnLongClickListener(v -> {
            startActivity(new Intent(this, DebugActivity.class));
            return true;
        });
        titles.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("de stickers");
        subtitle.setTag(UiText.LITERAL);
        subtitle.setTextSize(compactToolbar ? 9 : 10);
        subtitle.setLetterSpacing(0.22f);
        subtitle.setTextColor(ACCENT);
        titles.addView(subtitle);

        // INFORMACIÓN vive justo debajo del título, sin fondo ni contorno.
        TextView infoEntry = new TextView(this);
        infoEntry.setText("INFORMACIÓN");
        infoEntry.setTag(UiText.LITERAL);
        infoEntry.setTextSize(10);
        infoEntry.setLetterSpacing(0.10f);
        infoEntry.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        infoEntry.setTextColor(ACCENT);
        infoEntry.setPadding(0, dp(6), 0, 0);
        infoEntry.setBackground(null);
        infoEntry.setOnClickListener(v -> startActivity(
                new Intent(this, DashboardActivity.class)));
        titles.addView(infoEntry);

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
        themeEntry.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        themeEntry.setTextColor(ACCENT);
        themeEntry.setPadding(dp(12), dp(7), dp(12), dp(7));
        themeEntry.setBackground(buttonContour(12));
        themeEntry.setOnClickListener(v -> showThemeDialog());
        themeColumn.addView(themeEntry);

        modoEntry = new TextView(this);
        modoEntry.setTextSize(9);
        modoEntry.setGravity(Gravity.CENTER);
        modoEntry.setLetterSpacing(0.08f);
        modoEntry.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        modoEntry.setPadding(dp(12), dp(6), dp(12), dp(6));
        modoEntry.setBackground(buttonContour(12));
        modoEntry.setOnClickListener(v -> showModoDialog(false));
        LinearLayout.LayoutParams modoLp = lpMatchWrapTop(dp(6));
        themeColumn.addView(modoEntry, modoLp);
        actualizarEntradaModo();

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
                        + "30 s repartidos en stickers de 5, 10, 20 o 30 s. WhatsApp garantiza "
                        + "los stickers animados de hasta 10 s y 500 KB; un sound sticker de "
                        + "20/30 s puede llegar a 950 KB y sigue siendo experimental: se "
                        + "prueba en el receptor.");
        sourceInfo = new TextView(this);
        sourceInfo.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        sourceInfo.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        sourceInfo.setTag(UiText.DESCRIPCION);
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
                        + "repartidos en stickers de 5, 10, 20 o 30 s (20/30 experimentales).", dp(12));
        root.addView(sectionHeader("CREAR STICKERS",
                "Elige el vídeo, ajusta el recorte y crea el MP4 con audio."),
                lpMatchWrapTop(dp(20)));
        root.addView(card1, lpMatchWrapTop(dp(10)));

        // Tarjeta 2: proceso
        LinearLayout framesCard = card("01", "FOTOGRAMAS",
                "Extrae 8 imágenes del vídeo y elige la que quieres como sticker.",
                "Al elegir un vídeo se extraen 8 imágenes equidistantes con "
                        + "MediaMetadataRetriever. Cada imagen se recorta al centro a 512×512 y "
                        + "se muestra en miniatura.\n\n"
                        + "Toca una miniatura para usarla como sticker estático y como portada "
                        + "del pack. Debajo puedes cambiar el modo: FOTOGRAMA usa la imagen "
                        + "elegida; VÍDEO usa el vídeo completo como sticker animado "
                        + "(sin audio). La duración del modo VÍDEO se elige en ENTREGA: "
                        + "5 s, 10 s, 20 s o 30 s; 10 s o menos es el límite garantizado por "
                        + "WhatsApp y 20/30 s son experimentales.");
        framesHint = new TextView(this);
        framesHint.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        framesHint.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        framesHint.setTag(UiText.DESCRIPCION);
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
                        beginEditDrag();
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
                        commitEditDrag();
                        dragMode = 0;
                        return true;
                    case android.view.MotionEvent.ACTION_CANCEL:
                        commitEditDrag();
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
        startLabel.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                beginEditDrag();
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                commitEditDrag();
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
        endLabel.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                beginEditDrag();
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                commitEditDrag();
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
        fragmentInfo.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        framesActionButton = action("AÑADIR STICKERS SELECCIONADOS", true, ACCENT, contrastText(ACCENT));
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
                uiToast( "Elige un fotograma primero",
                        Toast.LENGTH_SHORT).show();
            }
        });
        framesCard.addView(centerFrame, lpMatchWrapTop(dp(8)));

        LinearLayout card2 = card("03", "PROCESO",
                "Conversión en el dispositivo, sin recodificar a ciegas.",
                "Convierte el vídeo a un MP4 de sticker: 512×512, H.264 y AAC 48 kHz mono. "
                        + "MediaCodec decodifica, OpenGL ES recorta/escala en la GPU, MediaCodec "
                        + "vuelve a codificar y MediaMuxer empaqueta.\n\n"
                        + "El interruptor «Repetir» hace bucle si el vídeo dura menos de 30 s. "
                        + "El resultado se guarda en la galería (Movies/SoundStickerStudio) y se "
                        + "verifica que tenga pistas de vídeo y muestras de audio. ESCUCHAR AUDIO "
                        + "lo reproduce dentro de la app.");
        specs = new TextView(this);
        specs.setTextSize(10);
        specs.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        specs.setTextColor(MUTED);
        specs.setLineSpacing(dp(3), 1f);
        specs.setText("SALIDA    MP4 · 512×512\nVÍDEO     H.264 · 30 fps\nAUDIO     AAC · 48 kHz · mono\nDURACIÓN  hasta 30 s");
        card2.addView(specs, lpMatchWrapTop(dp(12)));

        loopSwitch = new Switch(this);
        loopSwitch.setText("REPETIR VÍDEO CORTO");
        loopSwitch.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        loopSwitch.setTag(UiText.DESCRIPCION);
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

        exportButton = action("CREAR VÍDEO MP4 512x512", true, ACCENT, contrastText(ACCENT));
        exportButton.setOnClickListener(v -> {
            testMode = false;
            exportSticker();
        });
        addHelpRow(card2, exportButton, "CREAR VÍDEO MP4 512x512",
                "Convierte el vídeo a un MP4 de sticker: 512×512, H.264 y AAC 48 kHz mono.\n\n"
                        + "MediaCodec decodifica, OpenGL ES recorta y escala en la GPU, "
                        + "MediaCodec vuelve a codificar y MediaMuxer empaqueta. Al terminar "
                        + "se comprueba que el MP4 tenga pista de vídeo, muestras de audio y "
                        + "se guarda una copia en la galería (Movies/SoundStickerStudio).", dp(14));

        progressBox = new LinearLayout(this);
        progressBox.setOrientation(LinearLayout.VERTICAL);
        progressBox.setVisibility(View.GONE);
        LinearLayout progressHeader = new LinearLayout(this);
        progressHeader.setOrientation(LinearLayout.HORIZONTAL);
        progressHeader.setGravity(Gravity.CENTER_VERTICAL);
        stage = new TextView(this);
        stage.setTextSize(11);
        stage.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        stage.setTextColor(ACCENT);
        progressHeader.addView(stage, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        progressPercent = new TextView(this);
        progressPercent.setTextSize(11);
        progressPercent.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        progressPercent.setTextColor(ACCENT);
        progressPercent.setGravity(Gravity.END);
        progressPercent.setText("0%");
        progressHeader.addView(progressPercent);
        progressBox.addView(progressHeader);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        int progressMode = StyleConfigStore.INSTANCE.progressStyle(this);
        progress.setProgressDrawable(new StyleProgressDrawable(
                progressMode, ACCENT, STROKE,
                getResources().getDisplayMetrics().density));
        int progressHeight = progressMode == StyleVisuals.PROGRESS_LINE ? 6 : 11;
        LinearLayout.LayoutParams progressLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(progressHeight));
        progressLp.topMargin = dp(8);
        progressBox.addView(progress, progressLp);
        card2.addView(progressBox, lpMatchWrapTop(dp(14)));
        // El antiguo apartado PROCESO se elimina de la pantalla. Sus controles
        // imprescindibles pasan a FUENTE; ENTREGA queda solo para el reproductor.
        card2.removeView(exportButton);
        card2.removeView(loopSwitch);
        card2.removeView(progressBox);
        // El botón de creación del MP4 se muestra justo debajo de
        // «CENTRAR FOTOGRAMA / VÍDEO», conservando su diseño y su listener.
        framesCard.addView(exportButton, lpMatchWrapTop(dp(8)));
        // El vídeo se carga automáticamente al elegirlo; estos controles
        // pertenecen a la generación del MP4 y se muestran en STICKERS.

        LinearLayout playerCard = card("04", "ENTREGA", "", "");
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
                LinearLayout.LayoutParams.MATCH_PARENT, dp(180)));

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
                entregPlaying = false;
                if (entregPlayButton != null) {
                    entregPlayButton.setText("▶ REPRODUCIR");
                }
                entregVideoView.seekTo((int) Math.max(0, fragmentStartMs));
                if (entregPoster != null) entregPoster.setVisibility(View.VISIBLE);
                if (entregCropGuide != null) entregCropGuide.setVisibility(View.VISIBLE);
            }

            @Override
            public void onError(String message) {
                entregPlaying = false;
                if (entregPlayButton != null) {
                    entregPlayButton.setText("▶ REPRODUCIR");
                }
                if (entregPoster != null) entregPoster.setVisibility(View.VISIBLE);
                setStatus("No se pudo reproducir este vídeo\n" + message
                        + "\nPrueba otro formato o vuelve a cargarlo.");
            }
        });

        LinearLayout playerControls = new LinearLayout(this);
        playerControls.setOrientation(LinearLayout.HORIZONTAL);
        playerControls.setGravity(Gravity.CENTER_VERTICAL);
        playerControls.setBaselineAligned(false);
        playerCard.addView(playerControls, lpMatchWrapTop(dp(8)));
        Button back = action("« -5 S", false, STROKE, TEXT);
        back.setTextSize(9);
        back.setOnClickListener(v -> {
            if (entregVideoView != null) {
                if (entregPoster != null) entregPoster.setVisibility(View.GONE);
                entregVideoView.seekTo((int) Math.max(fragmentStartMs,
                        entregVideoView.getCurrentPosition() - 5000));
            }
        });
        Button play = action("▶ REPRODUCIR", false, GREEN, GREEN);
        play.setTextSize(9);
        entregPlayButton = play;
        play.setOnClickListener(v -> {
            if (selectedVideo == null || entregVideoView == null) return;
            if (entregVideoUri == null) updateEntregPlayer();
            // Pausa y reanudación en el mismo botón, sin reiniciar el vídeo.
            if (entregVideoView.isPlaying()) {
                entregVideoView.pause();
                if (entregLoop != null) entregVideoView.removeCallbacks(entregLoop);
                entregPlaying = false;
                play.setText("▶ REANUDAR");
                if (entregCropGuide != null) entregCropGuide.setVisibility(View.VISIBLE);
                return;
            }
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
            if (entregCropGuide != null) entregCropGuide.setVisibility(View.GONE);
            entregVideoView.start();
            entregPlaying = true;
            play.setText("⏸ PAUSA");
            if (entregLoop != null) {
                entregVideoView.removeCallbacks(entregLoop);
                entregVideoView.postDelayed(entregLoop, 100);
            }
        });
        Button forward = action("+5 S »", false, STROKE, TEXT);
        forward.setTextSize(9);
        forward.setOnClickListener(v -> {
            if (entregVideoView != null) {
                if (entregPoster != null) entregPoster.setVisibility(View.GONE);
                entregVideoView.seekTo((int) Math.min(
                        Math.max(fragmentStartMs, fragmentEndMs - 300),
                        entregVideoView.getCurrentPosition() + 5000));
            }
        });
        // Fila única y equidistante: mismo ancho, alto y área táctil para
        // «-5 s», «Reproducir» y «+5 s», con separación simétrica.
        Button[] controles = new Button[]{back, play, forward};
        for (int i = 0; i < controles.length; i++) {
            Button boton = controles[i];
            boton.setSingleLine(true);
            boton.setGravity(Gravity.CENTER);
            boton.setIncludeFontPadding(false);
            boton.setMinWidth(0);
            boton.setMinimumWidth(0);
            boton.setPadding(dp(2), 0, dp(2), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(46), 1f);
            if (i > 0) lp.leftMargin = dp(6);
            playerControls.addView(boton, lp);
        }

        LinearLayout frameRow = new LinearLayout(this);
        frameRow.setOrientation(LinearLayout.HORIZONTAL);
        frameRow.setGravity(Gravity.CENTER_VERTICAL);
        frameRow.setPadding(0, dp(8), 0, 0);
        entregFrameLabel = new TextView(this);
        entregFrameLabel.setText("FOTOGRAMA ELEGIDO\nSelecciona una imagen en FOTOGRAMAS.");
        entregFrameLabel.setTextSize(8.5f);
        entregFrameLabel.setTextColor(MUTED);
        entregFrameLabel.setPadding(dp(10), 0, dp(8), 0);
        frameRow.addView(entregFrameLabel, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        playerCard.addView(frameRow, lpMatchWrapTop(dp(8)));
        // La sección 4 (ENTREGA) se monta al final para respetar el orden
        // CREAR STICKERS → FOTOGRAMAS → PREPARAR PACKS → ENTREGA.

        // Sección 1: controles de creación del vídeo MP4. Se montan más
        // abajo, en ENTREGA, justo antes de «REENVIAR ÚLTIMO STICKER».

        // Sección 3: preparar packs para compartir.
        LinearLayout prepareCard = card("03", "PREPARAR PACKS",
                "Genera packs para abrirlos o compartirlos sin instalarlos.",
                "Crea el pack y déjalo preparado para enviarlo. No lo añade a tu "
                        + "bandeja; solo lo genera para compartirlo.");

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
        prepareCard.addView(durationHeader, lpMatchWrapTop(dp(12)));

        LinearLayout durationRow = new LinearLayout(this);
        durationRow.setOrientation(LinearLayout.HORIZONTAL);
        prepareCard.addView(durationRow, lpMatchWrapTop(dp(8)));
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
            big.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                        uiToast( "Selecciona al menos una duración",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    recordEdit();
                    motionSelectedDurations.remove(seconds);
                } else {
                    recordEdit();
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
        prepareCard.addView(planTitle);

        planPreview = new TextView(this);
        planPreview.setTextSize(8.5f);
        planPreview.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        planPreview.setTextColor(MUTED);
        planPreview.setPadding(dp(10), dp(10), dp(10), dp(10));
        planPreview.setBackground(panelStroke(12));
        planPreview.setLineSpacing(dp(2), 1f);
        prepareCard.addView(planPreview, lpMatchWrapTop(dp(6)));
        updateMotionCards();

        createMotionAudioShareButton = action(
                "STICKER CON AUDIO", false, 0, AMBER);
        createMotionAudioShareButton.setSingleLine(false);
        createMotionAudioShareButton.setMaxLines(2);
        createMotionAudioShareButton.setOnClickListener(v -> createMotionAudioPack());
        addHelpRow(prepareCard, createMotionAudioShareButton,
                "STICKER CON AUDIO",
                "Crea el pack WebP animado y un ZIP universal que incluye, además del pack, "
                        + "el MP4 con audio y el par sound sticker (WebP con EXIF 0x5741 + "
                        + "Ogg/Opus 48 kHz).\n\n"
                        + "WhatsApp no permite audio dentro de un pack nativo; el ZIP y el "
                        + "sound sticker se abren en esta app para reproducir, guardar o "
                        + "enviar. Para publicarlo como sound sticker nativo hay que usar el "
                        + "creador de WhatsApp o una sesión de WhatsApp (Baileys).", dp(8));

        Button optimizerButton = action("OPTIMIZAR STICKERS",
                false, 0, AMBER);
        optimizerButton.setSingleLine(false);
        optimizerButton.setMaxLines(2);
        optimizerButton.setOnClickListener(v -> showWebpOptimizerDialog());
        addHelpRow(prepareCard, optimizerButton, "OPTIMIZAR STICKERS",
                "Elige el objetivo de tamaño del WebP animado: 499, 450, 400, 350 o "
                        + "300 KB, o un valor personalizado. El motor prueba primero la "
                        + "codificación; solo si no alcanza la calidad mínima baja a paleta, "
                        + "FPS, cuadros diferenciales y resolución interna. Mide SSIM, "
                        + "MS-SSIM y estima VMAF sobre los fotogramas ya decodificados. "
                        + "El informe comparativo queda en la carpeta de informes y se "
                        + "puede ver aquí.", dp(8));

        Button resendButton = action("REENVIAR ÚLTIMO STICKER",
                false, 0, GREEN);
        resendButton.setSingleLine(false);
        resendButton.setMaxLines(2);
        resendButton.setOnClickListener(v -> resendLastSticker());

        // Controles de creación del MP4: se mantienen en su sitio y sin la
        // descripción retirada «VÍDEO MP4 CON AUDIO».
        playerCard.addView(loopSwitch, lpMatchWrapTop(dp(8)));
        playerCard.addView(progressBox, lpMatchWrapTop(dp(8)));

        // «REENVIAR ÚLTIMO STICKER» se muestra inmediatamente debajo de
        // «CREAR VÍDEO MP4 512x512». No se duplica ni cambia su diseño: solo
        // pasa a ser el siguiente hijo de la tarjeta de fotogramas.
        addHelpRow(framesCard, resendButton, "REENVIAR ÚLTIMO STICKER",
                "Reutiliza el último sticker creado y validado (estático, animado o "
                        + "con audio). Comprueba que sus archivos siguen existiendo y "
                        + "abre el menú completo de Sticker con audio: enviar ZIP a "
                        + "chat o grupo, .STK, compartir, añadir pack con/sin audio, "
                        + "enlace de pack y guardar ZIP.",
                dp(8));

        // Sección 5: archivos y herramientas.
        LinearLayout toolsCard = card("05", "ARCHIVOS Y HERRAMIENTAS",
                "Busca packs, abre los archivos creados y usa la terminal.",
                "Buscador de ZIP/.STK, centro de archivos generados y terminal "
                        + "integrada. Ninguna de estas herramientas modifica el motor de "
                        + "creación ni los archivos ya generados.");
        TextView externalLabel = new TextView(this);
        externalLabel.setText("COMPARTIR CON OTRAS APLICACIONES");
        externalLabel.setTextSize(9);
        externalLabel.setLetterSpacing(0.12f);
        externalLabel.setTextColor(MUTED);
        externalLabel.setPadding(0, dp(16), 0, 0);
        toolsCard.addView(externalLabel, lpMatchWrap());

        Button stickerFinder = action("BUSCAR PACKS ZIP / STK", false, 0, AMBER);
        stickerFinder.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, StickerFinderActivity.class)));
        addHelpRow(toolsCard, stickerFinder, "BUSCAR PACKS ZIP / STK",
                "Abre el buscador en Kotlin + Jetpack Compose. Permite elegir una "
                        + "carpeta con SAF, buscar en Descargas, filtrar por ZIP o .STK, "
                        + "ordenar, detectar duplicados, seleccionar varios paquetes e "
                        + "importarlos con el mismo motor UniversalZip/PackImporter.",
                dp(8));

        Button shareCenter = action("ARCHIVOS CREADOS", false, 0, AMBER);
        shareCenter.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, FileCenterActivity.class)));
        addHelpRow(toolsCard, shareCenter, "COMPARTIR CON OTRAS APLICACIONES",
                "Muestra los archivos generados (ZIP, .STK, WebP, MP4, OGG). "
                        + "Desde ahí puedes COMPARTIR con cualquier app, GUARDAR en la "
                        + "carpeta que elijas con el selector de Android (SAF) o ABRIR "
                        + "con un explorador externo. Se usan URI content:// de "
                        + "FileProvider con permiso temporal de lectura.", dp(8));

        Button terminalButton = action("TERMINAL", false, 0, GREEN);
        terminalButton.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, TerminalActivity.class)));
        addHelpRow(toolsCard, terminalButton, "TERMINAL",
                "Consola local con PTY real basada en las bibliotecas de Termux "
                        + "(terminal-emulator y terminal-view, Apache 2.0), adaptadas a "
                        + "Compose mediante AndroidView. No requiere Termux instalado ni "
                        + "root.\n\n"
                        + "La CLI «sticker» funciona en español: ayuda, diagnostico, "
                        + "audio estado, audio registros y audio cancelar son reales. "
                        + "Node.js ARM64 se ejecuta desde lib/ del APK; las órdenes que "
                        + "dependen de FFmpeg/FFprobe informan de su estado y no simulan "
                        + "resultados.", dp(8));

        // ENTREGA (reproductor) queda por encima de FOTOGRAMAS, que ahora es
        // un apartado exterior con el mismo tratamiento que el resto.
        root.addView(sectionHeader("ENTREGA",
                "Revisa, reenvía y envía el último sticker."),
                lpMatchWrapTop(dp(20)));
        root.addView(playerCard, lpMatchWrapTop(dp(10)));
        root.addView(sectionHeader("FOTOGRAMAS",
                "Extrae 8 imágenes del vídeo y elige la que quieres como sticker."),
                lpMatchWrapTop(dp(20)));
        root.addView(framesCard, lpMatchWrapTop(dp(10)));
        root.addView(sectionHeader("PREPARAR PACKS",
                "Genera packs para compartir sin instalarlos."),
                lpMatchWrapTop(dp(20)));
        root.addView(prepareCard, lpMatchWrapTop(dp(10)));
        root.addView(sectionHeader("ARCHIVOS Y HERRAMIENTAS",
                "Buscador de packs, archivos creados y terminal."),
                lpMatchWrapTop(dp(20)));
        root.addView(toolsCard, lpMatchWrapTop(dp(10)));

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
        logLabel.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        logCard.addView(logLabel);

        status = new TextView(this);
        status.setTextSize(11);
        status.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        status.setTextColor(TEXT);
        status.setLineSpacing(dp(2), 1f);
        status.setTextIsSelectable(true);
        status.setText("SISTEMA LISTO\nSelecciona un vídeo para comenzar.");
        logCard.addView(status, lpMatchWrapTop(dp(8)));
        root.addView(logCard, lpMatchWrapTop(dp(14)));

        // Nota
        TextView note = new TextView(this);
        note.setText("El audio va dentro del MP4 y puedes comprobarlo reproduciendo "
                + "el archivo exportado. "
                + "Si WhatsApp crea el sticker sin sonido, usa «AÑADIR CON AUDIO (BAILEYS)»: "
                + "el modo garantizado envía el sticker animado y una nota de voz aparte "
                + "que sí se reproduce; el modo nativo depende de que Meta haya habilitado "
                + "los sound stickers en el receptor.");
        note.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        note.setTag(UiText.DESCRIPCION);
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
        if (glassBlur > 0) {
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
        // Toda la tipografía visible en MAYÚSCULAS, respetando el nombre oficial
        // SoundStickerStudio. Los datos internos (rutas, comandos, campos de
        // entrada) no se transforman.
        UiText.INSTANCE.aplicar(shell);
        // El tamaño y la familia elegidos en TEMAS → TIPOGRAFÍA escalan toda la
        // pantalla manteniendo la jerarquía, sin exclusiones.
        AppearanceStore.INSTANCE.escalar(shell);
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
        AppearanceStore.guardarTema(this);
        configureWindow();
        buildUi();
        bindProgress();
        updateUi();
        setStickerMode(wasVideo);

        if (!frames.isEmpty()) {
            populateFrames();
            if (previousFrame >= 0 && previousFrame < frames.size()) {
                selectedFrameIndex = previousFrame;
                selectedFrameMs = previousFrameMs;
                framesHint.setTextColor(ACCENT);
                framesHint.setText("Fotograma elegido: " + formatTime(previousFrameMs)
                        + " · mantén pulsada la miniatura para seleccionar y añadir.");
            }
        }

        if (previousStatus != null && status != null && previousStatus.length() > 0) {
            status.setText(previousStatus);
        }
        if (mainScroll != null) {
            final int target = scrollY;
            mainScroll.post(() -> mainScroll.scrollTo(0, target));
        }
        // buildUi recrea la vista previa: restaurar el encuadre guardado
        // para que el centrado no se pierda al aplicar un tema/color.
        if (selectedVideo != null) {
            entregPosterKey = null;
            updateEntregPlayer();
            updateEntregFramePreview();
            if (entregCropGuide != null) {
                entregCropGuide.setVideoSize(entregVideoWidth, entregVideoHeight);
                entregCropGuide.setCrop(
                        transformConfig().cropVideoAt(fragmentStartMs));
                entregCropGuide.setVisibility(View.VISIBLE);
            }
        }
        // La firma queda sincronizada para no reconstruir dos veces al volver.
        themeSignature = themeSignature();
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
        chip.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        chip.setLetterSpacing(0.08f);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(12), dp(11), dp(12), dp(11));
        chip.setTextColor(selected ? contrastText(ACCENT) : ACCENT);
        chip.setBackground(selected ? selectedOption(14) : roundStroke(CARD, 14, STROKE));
        return chip;
    }

    private void setStickerMode(boolean video) {
        if (stickerModeVideo != video) recordEdit();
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
            // El reproductor de ENTREGA ocupa un 40 % menos que antes: 180 dp
            // frente a los 300 dp originales, conservando la proporción.
            int maxH = dp(180);
            int targetW;
            int targetH;
            if (aspect >= 1f) {
                targetW = maxW;
                targetH = Math.max(1, Math.round(maxW / aspect));
                if (targetH > maxH) {
                    targetH = maxH;
                    targetW = Math.max(1, Math.round(maxH * aspect));
                }
            } else {
                targetH = maxH;
                targetW = Math.max(1, Math.round(targetH * aspect));
                if (targetW > maxW) {
                    targetW = maxW;
                    targetH = Math.max(1, Math.round(maxW / aspect));
                }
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
            if (entregCropGuide != null) {
                // La guía del encuadre ocupa exactamente el área del vídeo:
                // si quedara a pantalla completa, el cuadrado centrado se
                // vería desplazado o desaparecería al salir del editor.
                FrameLayout.LayoutParams guideLp =
                        (FrameLayout.LayoutParams) entregCropGuide.getLayoutParams();
                guideLp.width = targetW;
                guideLp.height = targetH;
                guideLp.gravity = Gravity.CENTER;
                entregCropGuide.setLayoutParams(guideLp);
                entregCropGuide.setVideoSize(entregVideoWidth, entregVideoHeight);
                entregCropGuide.setCrop(transformConfig().cropVideoAt(fragmentStartMs));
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
            final String key = selectedVideo + "#" + fragmentStartMs
                    + "#" + transformConfig().firma();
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

    // ------------------------------------------------- historial universal

    /** Instantánea completa del proyecto de edición. */
    private EditHistory.State captureEditState() {
        List<Long> times = new ArrayList<>();
        for (FrameExtractor.Frame frame : frames) times.add(frame.timeMs);
        return new EditHistory.State(selectedVideo, sourceDurationMs,
                fragmentStartMs, fragmentEndMs, videoCrop, videoTrack,
                frameCrops, times, new ArrayList<>(motionSelectedDurations),
                motionSegmentSeconds, stickerModeVideo);
    }

    /** Registra el estado anterior a una operación puntual. */
    private void recordEdit() {
        if (restoringEditState) return;
        editHistory.record(captureEditState());
        updateHistoryButtons();
    }

    /** Captura el estado al iniciar un arrastre continuo. */
    private void beginEditDrag() {
        if (restoringEditState || pendingEdit != null) return;
        pendingEdit = captureEditState();
    }

    /** Cierra el arrastre y guarda una sola entrada si algo cambió. */
    private void commitEditDrag() {
        if (restoringEditState || pendingEdit == null) return;
        EditHistory.State before = pendingEdit;
        pendingEdit = null;
        if (!before.sameAs(captureEditState())) editHistory.commit(before);
        updateHistoryButtons();
    }

    private void cancelEditDrag() {
        pendingEdit = null;
    }

    private void undoEdit() {
        EditHistory.State previous = editHistory.undo(captureEditState());
        if (previous == null) {
            uiToast("No hay más cambios que deshacer", Toast.LENGTH_SHORT).show();
            return;
        }
        applyEditState(previous, "CAMBIOS DESHECHOS");
    }

    private void redoEdit() {
        EditHistory.State next = editHistory.redo(captureEditState());
        if (next == null) {
            uiToast("No hay cambios que rehacer", Toast.LENGTH_SHORT).show();
            return;
        }
        applyEditState(next, "CAMBIOS REHECHOS");
    }

    /**
     * El historial no tiene botones propios en la cabecera: sus dos únicas
     * entradas oficiales son «Deshacer cambios» y «Rehacer cambios» del menú
     * de edición. Aquí solo se refresca el estado del menú si está abierto.
     */
    private void updateHistoryButtons() {
        if (frameMenuUndo != null) {
            boolean enabled = editHistory.canUndo();
            frameMenuUndo.setEnabled(enabled);
            frameMenuUndo.setAlpha(enabled ? 1f : 0.35f);
        }
        if (frameMenuRedo != null) {
            boolean enabled = editHistory.canRedo();
            frameMenuRedo.setEnabled(enabled);
            frameMenuRedo.setAlpha(enabled ? 1f : 0.35f);
        }
    }

    /** Restaura una instantánea y reconstruye la vista previa. */
    private void applyEditState(EditHistory.State state, String label) {
        if (state == null) return;
        restoringEditState = true;
        try {
            boolean videoChanged = selectedVideo == null
                    ? state.video != null : !selectedVideo.equals(state.video);
            selectedVideo = state.video;
            sourceDurationMs = state.sourceDurationMs;
            fragmentStartMs = state.fragmentStartMs;
            fragmentEndMs = state.fragmentEndMs;
            videoCrop = state.videoCrop.copy();
            videoTrack = new MotionTrack(state.videoTrack);
            frameCrops.clear();
            for (Map.Entry<Long, CropSettings> entry : state.frameCrops.entrySet()) {
                frameCrops.put(entry.getKey(), entry.getValue().copy());
            }
            motionSelectedDurations.clear();
            motionSelectedDurations.addAll(state.motionDurations);
            motionSegmentSeconds = state.motionSegmentSeconds;
            stickerModeVideo = state.stickerModeVideo;
            if (videoChanged) {
                fragmentVideoUri = null;
                entregVideoUri = null;
                pendingEdit = null;
            }
            if (selectedVideo == null) {
                prefs.edit().remove(PREF_VIDEO).remove(PREF_EXPORTED)
                        .remove(PREF_PUBLISHED).apply();
            } else {
                prefs.edit().putString(PREF_VIDEO, selectedVideo.toString()).apply();
            }
            if (modeFrameChip != null) {
                modeFrameChip.setTextColor(stickerModeVideo ? ACCENT : contrastText(ACCENT));
                modeFrameChip.setBackground(stickerModeVideo
                        ? roundStroke(CARD, 14, STROKE) : selectedOption(14));
            }
            if (modeVideoChip != null) {
                modeVideoChip.setTextColor(stickerModeVideo ? contrastText(ACCENT) : ACCENT);
                modeVideoChip.setBackground(stickerModeVideo
                        ? selectedOption(14) : roundStroke(CARD, 14, STROKE));
            }
            if (framesScroll != null) {
                framesScroll.setVisibility(stickerModeVideo ? View.GONE : View.VISIBLE);
            }
            if (framesHint != null) {
                framesHint.setVisibility(stickerModeVideo ? View.GONE : View.VISIBLE);
            }
            if (fragmentBox != null) {
                fragmentBox.setVisibility(
                        stickerModeVideo && selectedVideo != null ? View.VISIBLE : View.GONE);
            }
            updateMotionCards();
            updateFragmentUi();
            updateEntregPlayer();
            updateUi();
            restoreFramesFor(state);
            setStatus(label + "\n" + editHistory.summary());
        } finally {
            restoringEditState = false;
        }
    }

    /**
     * Los fotogramas se guardan como tiempos, no como píxeles: al deshacer una
     * eliminación se vuelven a extraer del vídeo original. Si la lista coincide
     * no se recalcula nada.
     */
    private void restoreFramesFor(EditHistory.State state) {
        if (state.video == null) {
            clearFrames();
            framesHint.setTextColor(MUTED);
            framesHint.setText("Selecciona un vídeo para extraer los fotogramas.");
            return;
        }
        List<Long> current = new ArrayList<>();
        for (FrameExtractor.Frame frame : frames) current.add(frame.timeMs);
        if (current.equals(state.frameTimes)) {
            populateFrames();
            updateFragmentStrip();
            if (selectedFrameIndex >= 0 && selectedFrameIndex < frames.size()) {
                loadFramePreview(selectedFrameIndex);
            }
            updateEntregFramePreview();
            return;
        }
        final Uri uri = state.video;
        final List<Long> expected = new ArrayList<>(state.frameTimes);
        clearFrames();
        framesHint.setTextColor(MUTED);
        framesHint.setText("Restaurando fotogramas…");
        new Thread(() -> {
            List<FrameExtractor.Frame> rebuilt = new ArrayList<>();
            String error = null;
            try {
                for (long time : expected) {
                    Bitmap bitmap = FrameExtractor.frameAt(
                            this, uri, time, 160, cropFotogramaEfectivo(time));
                    rebuilt.add(new FrameExtractor.Frame(time, bitmap));
                }
            } catch (Exception e) {
                error = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
            }
            final String failure = error;
            runOnUiThread(() -> {
                if (!uri.equals(selectedVideo)) {
                    for (FrameExtractor.Frame frame : rebuilt) {
                        if (frame.bitmap != null) frame.bitmap.recycle();
                    }
                    return;
                }
                for (FrameExtractor.Frame frame : frames) {
                    if (frame.bitmap != null) frame.bitmap.recycle();
                }
                frames.clear();
                frames.addAll(rebuilt);
                selectedFrames.clear();
                populateFrames();
                updateFragmentStrip();
                if (frames.isEmpty()) {
                    selectedFrameIndex = -1;
                    framesHint.setTextColor(AMBER);
                    framesHint.setText(failure == null
                            ? "No quedan fotogramas."
                            : "No se pudieron restaurar: " + failure);
                } else {
                    int index = Math.max(0, Math.min(frames.size() / 2, frames.size() - 1));
                    selectSingleFrame(index);
                    framesHint.setTextColor(MUTED);
                    framesHint.setText("Fotogramas restaurados · toca uno o mantén pulsado.");
                }
                updateEntregFramePreview();
                updateUi();
            });
        }, "restore-frames").start();
    }

    /**
     * Restablece el encuadre centrado y el vídeo completo como una operación
     * más del historial (se puede deshacer).
     */
    private void deshacerCambiosVideo(Dialog dialog) {
        if (dialog != null) dialog.dismiss();
        if (selectedVideo == null) return;
        recordEdit();
        fragmentStartMs = 0;
        fragmentEndMs = sourceDurationMs > 0 ? sourceDurationMs : 0;
        videoCrop = CropSettings.center();
        videoTrack.clear();
        frameCrops.clear();
        if (entregVideoView != null) {
            if (entregLoop != null) entregVideoView.removeCallbacks(entregLoop);
            entregVideoView.pause();
            entregVideoView.seekTo(0);
        }
        entregPlaying = false;
        if (entregPlayButton != null) entregPlayButton.setText("▶ REPRODUCIR");
        if (fragmentVideoView != null) {
            if (fragmentLoop != null) fragmentVideoView.removeCallbacks(fragmentLoop);
            fragmentVideoView.pause();
            fragmentVideoView.seekTo(0);
        }
        updateFragmentUi();
        updateEntregPlayer();
        if (entregPoster != null) entregPoster.setVisibility(View.VISIBLE);
        if (entregCropGuide != null) {
            entregCropGuide.setCrop(videoCrop);
            entregCropGuide.setVisibility(View.VISIBLE);
        }
        refreshFrameThumbnails();
        if (selectedFrameIndex >= 0 && selectedFrameIndex < frames.size()) {
            loadFramePreview(selectedFrameIndex);
        }
        setStatus("CAMBIOS DESHECHOS\nEncuadre centrado y vídeo completo restaurados.");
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        frameMenuUndo = addFrameMenuRow(panel, "⤺", "Deshacer cambios",
                "Revertir la última edición de cualquier herramienta", GREEN, dialog,
                this::undoEdit, editHistory.canUndo());
        frameMenuRedo = addFrameMenuRow(panel, "⤻", "Rehacer cambios",
                "Recuperar la edición deshecha", GREEN, dialog,
                this::redoEdit, editHistory.canRedo());
        addFrameMenuRow(panel, "◎", "Restablecer encuadre",
                "Volver al encuadre centrado y al vídeo completo", MUTED, dialog,
                () -> deshacerCambiosVideo(dialog));
        addFrameMenuRow(panel, "✂", "Cortar vídeo",
                "Guardar solo el fragmento elegido", AMBER, dialog,
                this::cutVideoFragment);
        addFrameMenuRow(panel, "⌫", "Eliminar vídeo",
                "Quitar el vídeo de la app", RED, dialog,
                this::removeSelectedVideo);

        Button cancel = temaActionButton("CANCELAR", MUTED, false);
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);

        final long[] values = {fragmentStartMs, fragmentEndMs};
        if (values[0] < 0) values[0] = 0;
        if (values[1] <= values[0]) values[1] = sourceDurationMs;
        final TextView info = new TextView(this);
        info.setTextSize(9);
        info.setTextColor(MUTED);
        info.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        info.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
            recordEdit();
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
                    maxUs, startMs * 1000L, transformConfig(), null);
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
            uiToast( "Selecciona un fragmento válido", Toast.LENGTH_LONG).show();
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
                    uiToast( "No se pudo cortar: " + text,
                            Toast.LENGTH_LONG).show();
                });
            }
        }, "video-cut").start();
    }

    private void removeSelectedVideo() {
        recordEdit();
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
        videoTrack.clear();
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
        // La opacidad de tarjetas elegida en TEMAS vale para Material 3,
        // Liquid Glass y MIUIX; antes solo se aplicaba con Liquid Glass y
        // con MIUIX las tarjetas de esta pantalla quedaban opacas.
        return withAlpha(CARD, cardOpacity);
    }

    private GradientDrawable panelStroke(float radiusDp) {
        return animatedRound(panelColor(), radiusDp,
                glassStyle ? withAlpha(blend(ACCENT, TEXT, 0.35f), 0x55) : STROKE, 1f);
    }

    /**
     * Contorno visible para botones/opciones que no usan `action()`, como el
     * acceso «TEMAS». Reutiliza el mismo sistema global (color derivado del
     * tema activo, grosor global e intensidad), sin añadir fondo nuevo.
     */
    private GradientDrawable buttonContour(float radiusDp) {
        return animatedRound(panelColor(), radiusDp,
                withAlpha(blend(ACCENT, TEXT, 0.35f), 0xAA), 1.5f);
    }

    private GradientDrawable surface() {
        int uiStyle = ThemeManager.getUiStyle(this);
        // Superficie plana: la tarjeta usa el fondo del tema en vez de una
        // capa elevada. Es una decisión de ESTILO DE INTERFAZ, no un color
        // fijo de la pantalla.
        if (StyleConfigStore.INSTANCE.actual(this).getSurfaces()
                == StyleVisuals.SURFACE_FLAT) {
            return animatedRound(withAlpha(BG, cardOpacity), 20, STROKE, 1f);
        }
        if (uiStyle == ThemeManager.STYLE_MIUIX) {
            return animatedGradient(new int[]{
                            withAlpha(blend(CARD, 0xFFFFFFFF, 0.04f), cardOpacity),
                            withAlpha(blend(CARD, BG, 0.10f), cardOpacity)}, 30,
                    withAlpha(blend(ACCENT, TEXT, 0.30f), 0x55), 1f);
        }
        if (!glassStyle) return animatedRound(panelColor(), 20, STROKE, 1f);
        return animatedGradient(new int[]{withAlpha(CARD, cardOpacity),
                        withAlpha(blend(CARD, BG, 0.35f), cardOpacity)}, 22,
                withAlpha(blend(ACCENT, TEXT, 0.30f), 0x66), 1f);
    }

    /** Encabezado exterior de un apartado de la pantalla principal. */
    private LinearLayout sectionHeader(String title, String hint) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(4), 0, dp(4), 0);
        TextView label = new TextView(this);
        label.setText(title);
        // Los títulos de sección no son funciones: escalan con el tamaño global
        // y conservan su jerarquía respecto a los botones.
        label.setTextSize(13);
        label.setLetterSpacing(0.18f);
        label.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        label.setTextColor(ACCENT);
        row.addView(label);
        if (hint != null && !hint.isEmpty()) {
            TextView sub = new TextView(this);
            sub.setText(hint);
            sub.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
            sub.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
            sub.setTag(UiText.DESCRIPCION);
            sub.setTextColor(MUTED);
            sub.setPadding(0, dp(2), 0, 0);
            row.addView(sub);
        }
        return row;
    }

    private LinearLayout card(String number, String title, String description, String help) {
        // Las tarjetas ya no llevan cabecera interna con número y título: el
        // título de cada apartado se muestra fuera del contorno, con el mismo
        // tratamiento que las secciones. Así se evita la duplicidad visual
        // («01 FUENTE» dentro y «01 · CREAR STICKERS» fuera).
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(surface());
        card.setElevation(dp(StyleConfigStore.INSTANCE.cardElevation(
                this, ThemeManager.getUiStyle(this) == ThemeManager.STYLE_MIUIX ? 6 : 2)));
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
        StyleVisuals visuales = StyleConfigStore.INSTANCE.actual(this);
        boolean neon = visuales.getMenus() == StyleVisuals.MENU_NEON
                || visuales.getDialogs() == StyleVisuals.DIALOG_NEON;
        float strokeWidth = neon ? 2f : 1f;
        int strokeColor = neon ? ACCENT
                : withAlpha(blend(ACCENT, TEXT, 0.35f), 0x77);
        // Opacidad elegida también en diálogos, sea cual sea el estilo.
        GradientDrawable background = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{withAlpha(CARD, Math.min(245, cardOpacity + 20)),
                        withAlpha(BG, Math.min(245, cardOpacity + 10))});
        background.setStroke(dp(OutlineIntensity.ancho(strokeWidth)),
                OutlineIntensity.color(strokeColor, 0x77));
        float dialogBase = ThemeManager.getUiStyle(this)
                == ThemeManager.STYLE_MIUIX ? 30 : 22;
        background.setCornerRadius(dp(StyleConfigStore.INSTANCE.dialogRadius(
                this, dialogBase) * ThemeManager.cornerScale(this)));
        panel.setBackground(background);
        return panel;
    }

    private boolean showDialogWindow(Dialog dialog, View content) {
        if (isFinishing() || isDestroyed()) {
            try {
                dialog.dismiss();
            } catch (RuntimeException ignored) {
            }
            return false;
        }
        try {
            UiText.INSTANCE.aplicar(content);
            AppearanceStore.INSTANCE.escalar(content);
            dialog.setContentView(content);
            dialog.setCanceledOnTouchOutside(true);
            // Retroceso ventana a ventana: CANCELAR/CERRAR/Atrás vuelven al
            // menú anterior en vez de saltar a la interfaz principal.
            DialogNav.preparar(this, dialog, content);
            dialog.show();
            DialogNav.mostrado(this, dialog);
        } catch (WindowManager.BadTokenException | IllegalStateException e) {
            // La actividad se cerró o pasó a segundo plano mientras se
            // preparaba el diálogo (p. ej. al terminar un ZIP en segundo plano).
            // Antes este fallo se tragaba en silencio y el menú de resultado
            // no aparecía nunca; ahora se registra y el llamador puede
            // reintentarlo al volver a primer plano.
            trace("dialogo no mostrado: " + e);
            try {
                dialog.dismiss();
            } catch (RuntimeException ignored) {
            }
            return false;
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
            StyleConfigStore.aplicarDesenfoqueVentana(window, this);
        }
        return dialog.isShowing();
    }

    /**
     * Vuelve a inflar el contenido de un diálogo ya visible.
     *
     * Cambiar tema, colores o contornos no debe cerrar la sección abierta ni
     * devolver al usuario a la portada. Se reconstruye el panel con la paleta
     * nueva sobre la misma ventana de diálogo, de modo que la navegación
     * (TEMA → ESTILO DE INTERFAZ → MIUIX, etc.) permanece exactamente donde
     * estaba y Atrás sigue subiendo un solo nivel.
     */
    private void refreshDialogContent(Dialog dialog, View content) {
        if (dialog == null || !dialog.isShowing()) return;
        UiText.INSTANCE.aplicar(content);
        AppearanceStore.INSTANCE.escalar(content);
        dialog.setContentView(content);
        DialogNav.preparar(this, dialog, content);
        StyleConfigStore.aplicarDesenfoqueVentana(dialog.getWindow(), this);
    }

    private Dialog temaDialog;

    /** Menú de resultado que no pudo mostrarse (app en segundo plano). */
    private Runnable menuResultadoPendiente;

    /**
     * Muestra el menú de «Sticker con audio» al terminar la creación. Si la
     * ventana no puede mostrarse en ese momento (segundo plano, token
     * inválido, excepción al construirlo), queda pendiente y se abre en
     * cuanto la actividad vuelve a primer plano: nunca desaparece en
     * silencio como ocurría antes.
     */
    private void mostrarMenuResultado(final StickerPackBuilder.Pack pack,
                                      final File zip,
                                      final SoundStickerWriter.SoundSticker sound,
                                      final File motionMedia,
                                      final int pares, final int total,
                                      final java.util.List<String> fallos) {
        boolean mostrado = false;
        try {
            mostrado = showMotionAudioResult(pack, zip, sound, motionMedia,
                    pares, total, fallos);
        } catch (RuntimeException e) {
            trace("menu resultado error: " + e);
        }
        if (!mostrado) {
            menuResultadoPendiente = () -> mostrarMenuResultado(pack, zip,
                    sound, motionMedia, pares, total, fallos);
            trace("menu resultado pendiente hasta volver a primer plano");
        }
    }

    private void showThemeDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        temaDialog = dialog;
        showDialogWindow(dialog, buildThemePanel(dialog));
    }

    private LinearLayout buildThemePanel(Dialog dialog) {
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        java.util.List<View> modeRows = new java.util.ArrayList<>();
        modeRows.add(themeModeRow("PERSONALIZADO", "Elige el color de cada parte",
                mode == ThemeManager.MODE_CUSTOM, ThemeManager.MODE_CUSTOM, dialog));
        modeRows.add(themeModeRow("MATERIAL AMOLED", "Negro puro y alto contraste",
                mode == ThemeManager.MODE_AMOLED, ThemeManager.MODE_AMOLED, dialog));
        modeRows.add(themeModeRow("MATERIAL YOU", "Colores dinámicos del sistema (Android 12+)",
                mode == ThemeManager.MODE_YOU, ThemeManager.MODE_YOU, dialog));
        modeRows.add(themeModeRow("MATERIAL CLARO", "Interfaz clara para todo el sistema",
                mode == ThemeManager.MODE_LIGHT, ThemeManager.MODE_LIGHT, dialog));
        modeRows.add(themeModeRow("MATERIAL OSCURO", "Interfaz oscura equilibrada",
                mode == ThemeManager.MODE_DARK, ThemeManager.MODE_DARK, dialog));
        addTemaGrid(content, modeRows);

        Button themesButton = temaActionButton("TEMAS, FONDOS Y ESTILO", ACCENT, true);
        themesButton.setOnClickListener(v -> {
            // No cerrar TEMA: al volver de Temas se sigue en esta ventana y
            // Atrás retrocede paso a paso hasta el menú principal.
            startActivityForResult(new android.content.Intent(
                    this, ThemePresetActivity.class), REQUEST_THEME_PRESET);
        });
        content.addView(themesButton, lpMatchWrapTop(dp(8)));

        Button optionsButton = temaActionButton("PERSONALIZAR COLORES", ACCENT, false);
        optionsButton.setOnClickListener(v -> showOptionBackgroundsDialog());
        content.addView(optionsButton, lpMatchWrapTop(dp(8)));

        if (mode == ThemeManager.MODE_CUSTOM) {
            TextView label = new TextView(this);
            label.setText("COLORES PERSONALIZADOS");
            label.setTextSize(9);
            label.setLetterSpacing(0.18f);
            label.setTextColor(ACCENT);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(14), 0, dp(6));
            content.addView(label);

            ThemeManager.Palette custom = ThemeManager.custom(this);
            java.util.List<View> colorRows = new java.util.ArrayList<>();
            colorRows.add(themeColorRow("Fondo", ThemeManager.KEY_BG, custom.bg, dialog));
            colorRows.add(themeColorRow("Tarjetas", ThemeManager.KEY_CARD, custom.card, dialog));
            colorRows.add(themeColorRow("Borde", ThemeManager.KEY_STROKE, custom.stroke, dialog));
            colorRows.add(themeColorRow("Texto", ThemeManager.KEY_TEXT, custom.text, dialog));
            colorRows.add(themeColorRow("Texto secundario", ThemeManager.KEY_MUTED, custom.muted, dialog));
            colorRows.add(themeColorRow("Acento", ThemeManager.KEY_ACCENT, custom.accent, dialog));
            colorRows.add(themeColorRow("Botón verde", ThemeManager.KEY_GREEN, custom.green, dialog));
            colorRows.add(themeColorRow("Botón ámbar", ThemeManager.KEY_AMBER, custom.amber, dialog));
            colorRows.add(themeColorRow("Botón rojo", ThemeManager.KEY_RED, custom.red, dialog));
            colorRows.add(themeColorRow("Sección 01", ThemeManager.KEY_SEC1, custom.section[0], dialog));
            colorRows.add(themeColorRow("Sección 02", ThemeManager.KEY_SEC2, custom.section[1], dialog));
            colorRows.add(themeColorRow("Sección 03", ThemeManager.KEY_SEC3, custom.section[2], dialog));
            colorRows.add(themeColorRow("Sección 04", ThemeManager.KEY_SEC4, custom.section[3], dialog));
            addTemaGrid(content, colorRows);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            content.addView(actions, lpMatchWrapTop(dp(10)));
            Button reset = action("RESTABLECER", false, 0, MUTED);
            reset.setOnClickListener(v -> {
                ThemeManager.resetCustom(this);
                repintarTema(dialog);
            });
            actions.addView(reset, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));        }

        // «Redondeo de contornos» vive ahora en Temas → Temas y fondos,
        // dentro de ContourCard, justo debajo de «Contornos globales». Aquí
        // solo queda el resto del editor de tema para no duplicar el control
        // ni mantener dos fuentes de verdad para el mismo valor persistido.
        ScrollView themeScroll = new ScrollView(this);
        themeScroll.addView(content);
        LinearLayout.LayoutParams themeScrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(470));
        themeScrollLp.topMargin = dp(6);
        panel.addView(themeScroll, themeScrollLp);

        Button closeButton = temaActionButton("CERRAR", ACCENT, true);
        closeButton.setOnClickListener(v -> dialog.dismiss());
        panel.addView(closeButton, lpMatchWrapTop(dp(12)));
        return panel;
    }

    /** Reaplica el tema sin cerrar TEMA: el usuario sigue en la misma sección. */
    private void repintarTema(Dialog dialog) {
        applyThemeLive();
        refreshDialogContent(dialog, buildThemePanel(dialog));
    }

    /**
     * Rejilla de dos tarjetas por fila con contorno, el mismo lenguaje que
     * las categorías de «TEMAS, FONDOS Y ESTILO»: nada en lista grande y
     * nada saliéndose de los bordes; la fila impar conserva la columna.
     */
    private void addTemaGrid(LinearLayout parent, java.util.List<View> views) {
        for (int i = 0; i < views.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            row.addView(views.get(i), leftLp);
            if (i + 1 < views.size()) {
                LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                rightLp.leftMargin = dp(8);
                row.addView(views.get(i + 1), rightLp);
            } else {
                View spacer = new View(this);
                LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(
                        0, 1, 1f);
                spacerLp.leftMargin = dp(8);
                row.addView(spacer, spacerLp);
            }
            parent.addView(row, lpMatchWrapTop(dp(8)));
        }
    }

    private View themeModeRow(String name, String description,
                              boolean selected, int mode, Dialog dialog) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setBackground(selected ? roundStroke(withAlpha(ACCENT, 0x2E), 14, ACCENT)
                : roundStroke(CARD, 14, STROKE));
        TextView title = new TextView(this);
        title.setText(name);
        title.setTextSize(11);
        title.setLetterSpacing(0.08f);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(selected ? ACCENT : MUTED);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        row.addView(title);
        TextView desc = new TextView(this);
        desc.setText(description);
        desc.setTextSize(9);
        desc.setGravity(Gravity.CENTER);
        desc.setTextColor(MUTED);
        row.addView(desc);
        row.setOnClickListener(v -> {
            ThemeManager.setMode(this, mode);
            repintarTema(dialog);
        });
        return row;
    }

    private View themeColorRow(String name, String key, int color,
                               Dialog parentDialog) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setBackground(roundStroke(CARD, 12, STROKE));
        TextView label = new TextView(this);
        label.setText(name.toUpperCase(java.util.Locale.US));
        label.setTextSize(10);
        label.setGravity(Gravity.CENTER);
        label.setTextColor(MUTED);
        row.addView(label);
        View swatch = new View(this);
        swatch.setBackground(outlined(color, 8));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(30), dp(22));
        swLp.topMargin = dp(6);
        row.addView(swatch, swLp);
        row.setOnClickListener(v -> pickColor(name, color, chosen -> {
            ThemeManager.setCustom(this, key, chosen);
            ThemeManager.setMode(this, ThemeManager.MODE_CUSTOM);
            applyThemeLive();
            if (parentDialog != null) {
                refreshDialogContent(parentDialog, buildThemePanel(parentDialog));
            }
        }));
        return row;
    }

    private void pickColor(String name, int initial, java.util.function.IntConsumer onApply) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        TextView title = new TextView(this);
        title.setText("COLOR · " + name.toUpperCase(java.util.Locale.US));
        title.setGravity(Gravity.CENTER);
        title.setTextSize(13);
        title.setLetterSpacing(0.1f);
        title.setTextColor(ACCENT);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        hex.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        hex.setTextColor(MUTED);
        hex.setGravity(Gravity.CENTER);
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
            label.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        Button apply = temaActionButton("APLICAR", ACCENT, true);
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

    private void showOptionBackgroundsDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        DialogNav.alVolver(dialog,
                () -> refreshDialogContent(dialog, buildOptionBackgroundsPanel(dialog)));
        showDialogWindow(dialog, buildOptionBackgroundsPanel(dialog));
    }

    private LinearLayout buildOptionBackgroundsPanel(Dialog dialog) {
        LinearLayout panel = dialogPanel();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("PERSONALIZAR COLORES");
        title.setTextSize(13);
        title.setLetterSpacing(0.1f);
        title.setTextColor(ACCENT);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                applyThemeLive();
                refreshDialogContent(dialog, buildOptionBackgroundsPanel(dialog));
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(4);
            globalRow.addView(chip, lp);
        }

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        java.util.List<View> optionRows = new java.util.ArrayList<>();
        for (String[] option : ThemeManager.OPTIONS) {
            String key = option[0];
            String label = option[1];
            ThemeManager.OptionStyle style = ThemeManager.optionStyle(this, key);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.CENTER_HORIZONTAL);
            row.setPadding(dp(10), dp(9), dp(10), dp(9));
            row.setBackground(panelStroke(12));
            TextView name = new TextView(this);
            name.setText(label.toUpperCase(java.util.Locale.US));
            name.setTextSize(10);
            name.setGravity(Gravity.CENTER);
            name.setTextColor(MUTED);
            row.addView(name);
            TextView state = new TextView(this);
            state.setText(optionModeName(style.mode));
            state.setTextSize(8);
            state.setGravity(Gravity.CENTER);
            state.setTextColor(ACCENT);
            row.addView(state);
            View swatch = new View(this);
            swatch.setBackground(outlined(style.custom ? style.color1 : ACCENT, 8));
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(28), dp(18));
            swLp.topMargin = dp(5);
            row.addView(swatch, swLp);
            row.setOnClickListener(v -> showOptionStyleDialog(key, label));
            optionRows.add(row);
        }
        addTemaGrid(list, optionRows);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(380));
        scrollLp.topMargin = dp(8);
        panel.addView(scroll, scrollLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(actions, lpMatchWrapTop(dp(10)));
        Button reset = temaActionButton("RESTABLECER TODO", MUTED, false);
        reset.setOnClickListener(v -> {
            ThemeManager.clearOptionOverrides(this);
            applyThemeLive();
            refreshDialogContent(dialog, buildOptionBackgroundsPanel(dialog));
        });
        actions.addView(reset, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button closeButton = action("CERRAR", true, ACCENT, contrastText(ACCENT));
        closeButton.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        closeLp.leftMargin = dp(8);
        actions.addView(closeButton, closeLp);

        return panel;
    }

    private void showOptionStyleDialog(String key, String label) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        TextView title = new TextView(this);
        title.setText(label.toUpperCase(java.util.Locale.US));
        title.setGravity(Gravity.CENTER);
        title.setTextSize(13);
        title.setLetterSpacing(0.1f);
        title.setTextColor(ACCENT);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        java.util.List<View> colorRows = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.CENTER_HORIZONTAL);
            row.setPadding(dp(10), dp(10), dp(10), dp(10));
            row.setBackground(panelStroke(12));
            TextView name = new TextView(this);
            name.setText(colorNames[i].toUpperCase(java.util.Locale.US));
            name.setTextSize(10);
            name.setGravity(Gravity.CENTER);
            name.setTextColor(MUTED);
            row.addView(name);
            View swatch = new View(this);
            swatches[i] = swatch;
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(30), dp(22));
            swLp.topMargin = dp(6);
            row.addView(swatch, swLp);
            row.setOnClickListener(v -> pickColor(colorNames[index], colors[index][0],
                    chosen -> {
                        colors[index][0] = chosen;
                        refreshSwatches.run();
                    }));
            colorRows.add(row);
        }
        addTemaGrid(panel, colorRows);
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
            applyThemeLive();
            // Aplicar no cierra hasta la principal: retrocede a
            // PERSONALIZAR COLORES, que se repinta al volver.
            DialogNav.atras(this, dialog);
        });
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        applyLp.leftMargin = dp(8);
        actions.addView(apply, applyLp);

        showDialogWindow(dialog, panel);
    }

    /** Refresca la entrada MODO de la cabecera sin reconstruir la pantalla. */
    private void actualizarEntradaModo() {
        if (modoEntry == null) return;
        String modo = ModoOperacion.INSTANCE.leer(this);
        boolean offline = ModoOperacion.OFFLINE.equals(modo);
        boolean online = ModoOperacion.ONLINE.equals(modo);
        modoEntry.setText(offline ? "MODO: OFFLINE"
                : online ? "MODO: ONLINE" : "MODO: SIN ELEGIR");
        modoEntry.setTextColor(offline ? GREEN : online ? ACCENT : AMBER);
    }

    private void buscarActualizacion() {
        buscarActualizacion(false);
    }

    /**
     * Comprueba GitHub Releases al abrir, al volver a primer plano y cada
     * minuto con la app visible, en cualquier modo: detectar y avisar no
     * descarga ni instala nada, y el modo OFFLINE ya no deja la detección
     * muda en silencio (era una vía de «abrí la app y no avisó»). La
     * descarga e instalación empiezan solo si el usuario acepta en el
     * diálogo. Un fallo de red no inventa una actualización ni afirma que
     * la app esté al día: queda en el registro y se reintenta al volver.
     */
    private void buscarActualizacion(boolean forzar) {
        long ahora = System.currentTimeMillis();
        if (!forzar && ahora - ultimaComprobacionActualizacion
                < INTERVALO_COMPROBACION_MS) return;
        if (comprobandoActualizacion) return;
        comprobandoActualizacion = true;
        ultimaComprobacionActualizacion = ahora;
        new Thread(() -> {
            try {
                Actualizaciones.Info info = Actualizaciones.INSTANCE.comprobarBloqueante(this);
                if (info == null) return;
                if (info.getVersion().equals(prefs.getString(PREF_UPDATE_DISMISSED, ""))) return;
                runOnUiThread(() -> {
                    actualizacionInfo = info;
                    actualizarBannerActualizacion();
                    // Solo avisar: la descarga e instalación empiezan
                    // únicamente si el usuario acepta en el diálogo.
                    if (!info.getVersion().equals(
                            versionDialogoActualizacionMostrada)
                            && !isFinishing() && !isDestroyed()
                            && showUpdateDialog(info)) {
                        // Solo se marca como mostrado si el diálogo quedó
                        // realmente visible; un intento fallido en una
                        // transición ya no quema el aviso para siempre.
                        versionDialogoActualizacionMostrada = info.getVersion();
                    }
                });
            } catch (Exception e) {
                // Permite reintentar en el próximo regreso a primer plano.
                ultimaComprobacionActualizacion = 0;
                runOnUiThread(() -> setStatus("ACTUALIZACIONES\n"
                        + "No se pudo consultar GitHub Releases: " + e.getMessage()
                        + "\nLas funciones locales no se ven afectadas."));
            } finally {
                comprobandoActualizacion = false;
            }
        }, "buscar-actualizacion").start();
    }

    private void actualizarBannerActualizacion() {
        if (updateBanner == null) return;
        updateBanner.removeAllViews();
        Actualizaciones.Info info = actualizacionInfo;
        if (info == null) {
            updateBanner.setVisibility(View.GONE);
            return;
        }
        updateBanner.setVisibility(View.VISIBLE);

        TextView titulo = new TextView(this);
        titulo.setText("ACTUALIZACIÓN DISPONIBLE · v" + info.getVersion());
        titulo.setTextSize(12);
        titulo.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        titulo.setTextColor(AMBER);
        titulo.setLetterSpacing(0.06f);
        updateBanner.addView(titulo);

        TextView meta = new TextView(this);
        meta.setText(Actualizaciones.INSTANCE.formatoBytes(info.getTamano())
                + " · " + Actualizaciones.INSTANCE.fechaLegible(info.getPublicada())
                + " · " + info.getApkNombre()
                + "\nSHA-256 verificado contra el release antes de instalar.");
        meta.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        meta.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        meta.setTextColor(MUTED);
        meta.setPadding(0, dp(3), 0, dp(6));
        updateBanner.addView(meta);

        TextView notas = new TextView(this);
        String texto = info.getNotas().isEmpty()
                ? "El release no publicó notas."
                : info.getNotas();
        if (texto.length() > 300) texto = texto.substring(0, 300).trim() + "…";
        notas.setText(texto);
        notas.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        notas.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        notas.setTextColor(TEXT);
        notas.setLineSpacing(dp(2), 1f);
        updateBanner.addView(notas);

        LinearLayout acciones = new LinearLayout(this);
        acciones.setOrientation(LinearLayout.HORIZONTAL);
        acciones.setPadding(0, dp(8), 0, 0);
        Button ver = action("VER Y DESCARGAR", true, ACCENT, contrastText(ACCENT));
        ver.setOnClickListener(v -> showUpdateDialog(info));
        acciones.addView(ver, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button luego = action("DESCARTAR", false, 0, MUTED);
        luego.setOnClickListener(v -> {
            prefs.edit().putString(PREF_UPDATE_DISMISSED, info.getVersion()).apply();
            actualizacionInfo = null;
            actualizarBannerActualizacion();
        });
        LinearLayout.LayoutParams luegoLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f);
        luegoLp.leftMargin = dp(8);
        acciones.addView(luego, luegoLp);
        updateBanner.addView(acciones);
    }

    /** Detalle: notas completas, metadatos y descarga verificada. */
    private boolean showUpdateDialog(final Actualizaciones.Info info) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = new TextView(this);
        heading.setText("ACTUALIZACIÓN v" + info.getVersion());
        heading.setTextSize(13);
        heading.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        heading.setTextColor(ACCENT);
        LinearLayout.LayoutParams headingLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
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

        TextView meta = new TextView(this);
        meta.setText("Publicada: " + Actualizaciones.INSTANCE.fechaLegible(info.getPublicada())
                + "\nTamaño: " + Actualizaciones.INSTANCE.formatoBytes(info.getTamano())
                + "\nAPK: " + info.getApkNombre()
                + "\nSHA-256 del release: " + info.getSha256());
        meta.setTextSize(9);
        meta.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        meta.setTextColor(MUTED);
        meta.setPadding(0, dp(8), 0, dp(6));
        panel.addView(meta);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(220)));
        TextView notas = new TextView(this);
        notas.setText(info.getNotas().isEmpty()
                ? "El release no publicó notas." : info.getNotas());
        notas.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        notas.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        notas.setTextColor(TEXT);
        notas.setLineSpacing(dp(2), 1f);
        scroll.addView(notas);
        panel.addView(scroll);

        final TextView estado = new TextView(this);
        estado.setText("Se comprobarán arquitectura, espacio, SHA-256, paquete y firma. "
                + "La actualización conserva todos tus datos.");
        estado.setTextSize(9);
        estado.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        estado.setTextColor(MUTED);
        estado.setPadding(0, dp(8), 0, dp(4));
        panel.addView(estado);

        final ProgressBar progresoDescarga = new ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        progresoDescarga.setMax(100);
        progresoDescarga.setProgress(0);
        progresoDescarga.setVisibility(View.GONE);
        panel.addView(progresoDescarga, lpMatchWrapTop(dp(8)));
        final TextView porcentajeDescarga = new TextView(this);
        porcentajeDescarga.setText("0 %");
        porcentajeDescarga.setTextSize(12);
        porcentajeDescarga.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        porcentajeDescarga.setTextColor(ACCENT);
        porcentajeDescarga.setGravity(Gravity.CENTER);
        porcentajeDescarga.setPadding(0, dp(4), 0, dp(2));
        porcentajeDescarga.setVisibility(View.GONE);
        panel.addView(porcentajeDescarga);

        final Button descargar = action("DESCARGAR E INSTALAR", true,
                ACCENT, contrastText(ACCENT));
        final Button ahoraNo = action("AHORA NO", false, STROKE, TEXT);
        ahoraNo.setOnClickListener(v -> dialog.dismiss());
        descargar.setOnClickListener(v -> {
            descargar.setEnabled(false);
            ahoraNo.setEnabled(false);
            descargar.setText("DESCARGANDO…");
            estado.setTextColor(ACCENT);
            estado.setText("Descargando " + info.getApkNombre() + " ("
                    + Actualizaciones.INSTANCE.formatoBytes(info.getTamano()) + ")…");
            progresoDescarga.setProgress(0);
            progresoDescarga.setVisibility(View.VISIBLE);
            porcentajeDescarga.setText("0 %");
            porcentajeDescarga.setVisibility(View.VISIBLE);
            new Thread(() -> {
                try {
                    File apk = Actualizaciones.INSTANCE.descargarBloqueante(
                            this, info, (descargados, total) -> {
                                int porcentaje = Actualizaciones.INSTANCE
                                        .porcentajeDescarga(descargados, total);
                                runOnUiThread(() -> {
                                    progresoDescarga.setProgress(porcentaje);
                                    porcentajeDescarga.setText(porcentaje + " %");
                                });
                            });
                    runOnUiThread(() -> {
                        progresoDescarga.setProgress(100);
                        porcentajeDescarga.setText("100 %");
                        estado.setTextColor(GREEN);
                        estado.setText("VERIFICADO · abriendo el instalador del sistema.\n"
                                + "Acepta la actualización: tus datos se conservan.");
                        descargar.setText("ABRIR INSTALADOR");
                        descargar.setEnabled(true);
                        ahoraNo.setEnabled(true);
                        descargar.setOnClickListener(w -> {
                            try {
                                Actualizaciones.INSTANCE.instalarBloqueante(this, apk);
                            } catch (Exception e) {
                                estado.setTextColor(RED);
                                estado.setText("NO SE INSTALÓ: " + e.getMessage());
                            }
                        });
                        try {
                            Actualizaciones.INSTANCE.instalarBloqueante(this, apk);
                        } catch (Exception e) {
                            estado.setTextColor(RED);
                            estado.setText("NO SE INSTALÓ: " + e.getMessage());
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        estado.setTextColor(RED);
                        estado.setText("NO SE INSTALÓ: " + e.getMessage());
                        descargar.setText("REINTENTAR DESCARGA");
                        descargar.setEnabled(true);
                        ahoraNo.setEnabled(true);
                    });
                }
            }, "descargar-actualizacion").start();
        });
        panel.addView(descargar, lpMatchWrapTop(dp(6)));
        panel.addView(ahoraNo, lpMatchWrapTop(dp(6)));

        showDialogWindow(dialog, panel);
        return dialog.isShowing();
    }

    /** Asistente del primer arranque: una elección explícita, sin adivinar. */
    private void mostrarSelectorModoSiHaceFalta() {
        if (ModoOperacion.INSTANCE.elegido(this)) return;
        if (mainScroll == null) {
            showModoDialog(true);
        } else {
            mainScroll.post(() -> showModoDialog(true));
        }
    }

    /**
     * Selector de modo. Cambiar de modo no mueve, duplica ni recodifica nada:
     * los mismos motores locales siguen disponibles y solo cambia qué funciones
     * de red se consideran habilitadas.
     */
    private void showModoDialog(final boolean inicial) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(this);
        badge.setText("◐");
        badge.setTextSize(16);
        badge.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        badge.setTextColor(contrastText(ACCENT));
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(outlined(ACCENT, 20));
        header.addView(badge, new LinearLayout.LayoutParams(dp(34), dp(34)));

        TextView heading = new TextView(this);
        heading.setText(inicial ? "BIENVENIDO · ELIGE TU MODO" : "MODO DE OPERACIÓN");
        heading.setTextSize(13);
        heading.setLetterSpacing(0.08f);
        heading.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        heading.setTextColor(ACCENT);
        LinearLayout.LayoutParams headingLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        headingLp.leftMargin = dp(10);
        header.addView(heading, headingLp);

        if (!inicial) {
            TextView close = new TextView(this);
            close.setText("×");
            close.setTextSize(22);
            close.setTextColor(MUTED);
            close.setGravity(Gravity.CENTER);
            close.setBackground(panelStroke(10));
            close.setOnClickListener(v -> dialog.dismiss());
            header.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
        }
        panel.addView(header);

        TextView body = new TextView(this);
        body.setTextSize(AppearanceStore.INSTANCE.descripcionesSp());
        body.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        body.setTextColor(TEXT);
        body.setLineSpacing(dp(3), 1f);
        body.setText("OFFLINE COMPLETO\n"
                + "Todo el trabajo local queda idéntico: elegir vídeo, recortar, "
                + "fotogramas, WebP animado, audio Ogg/Opus a 32 kbps, validadores, "
                + "packs, ZIP, guardar y compartir archivos. No se descarga ni se "
                + "desactiva ningún motor. Vincular o enviar por WhatsApp y buscar "
                + "actualizaciones quedan marcados como «REQUIERE CONEXIÓN A INTERNET».\n\n"
                + "ONLINE COMPLETO\n"
                + "Lo mismo, y además se habilitan las funciones de red: vincular "
                + "WhatsApp, enviar stickers y comprobar versiones nuevas en GitHub.\n\n"
                + "Puedes cambiar cuando quieras. Packs, perfiles, sesión de WhatsApp "
                + "y ajustes se conservan; no se instala un segundo motor.");
        body.setPadding(0, dp(12), 0, dp(4));
        panel.addView(body);

        String actual = ModoOperacion.INSTANCE.leer(this);
        Button offline = action("OFFLINE COMPLETO",
                ModoOperacion.OFFLINE.equals(actual), GREEN, contrastText(GREEN));
        offline.setOnClickListener(v -> {
            ModoOperacion.INSTANCE.guardar(this, ModoOperacion.OFFLINE);
            dialog.dismiss();
            actualizarEntradaModo();
            setStatus("MODO OFFLINE COMPLETO\n"
                    + "Funciones locales idénticas y sin conexión.\n"
                    + "WhatsApp y actualizaciones requieren Internet.");
        });
        panel.addView(offline, lpMatchWrapTop(dp(10)));

        Button online = action("ONLINE COMPLETO",
                ModoOperacion.ONLINE.equals(actual), ACCENT, contrastText(ACCENT));
        online.setOnClickListener(v -> {
            ModoOperacion.INSTANCE.guardar(this, ModoOperacion.ONLINE);
            dialog.dismiss();
            actualizarEntradaModo();
            setStatus("MODO ONLINE COMPLETO\n"
                    + "Funciones locales y de red habilitadas.\n"
                    + "Ningún dato existente se modificó.");
        });
        panel.addView(online, lpMatchWrapTop(dp(8)));

        if (inicial) {
            Button despues = action("ELEGIR DESPUÉS", false, 0, MUTED);
            despues.setOnClickListener(v -> {
                dialog.dismiss();
                setStatus("MODO SIN ELEGIR\n"
                        + "Puedes elegirlo en cualquier momento con MODO, en la cabecera.");
            });
            panel.addView(despues, lpMatchWrapTop(dp(8)));
        }

        dialog.setCancelable(!inicial);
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
        badge.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        badge.setTextColor(contrastText(ACCENT));
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(outlined(ACCENT, 20));
        header.addView(badge, new LinearLayout.LayoutParams(dp(34), dp(34)));

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(14);
        heading.setLetterSpacing(0.1f);
        heading.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        if (text.contains("ESCUCHAR AUDIO")) return "play";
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
        // Etiquetas largas se reparten en dos líneas en lugar de cortarse.
        button.setSingleLine(false);
        button.setMaxLines(2);
        button.setEllipsize(null);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setTextSize(AppearanceStore.INSTANCE.funcionesSp());
        button.setLetterSpacing(0.1f);
        button.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        // Tamaño uniforme de todas las funciones principales, independiente
        // del tamaño de las descripciones (TEMAS → TIPOGRAFÍA).
        button.setTag(UiText.FUNCION);
        int callerColor = filled ? fillColor : textColor;
        ThemeManager.OptionStyle style = ThemeManager.optionStyle(this, optionKey);
        int mode = style.mode;
        int c1 = style.custom ? style.color1 : callerColor;
        int c2 = style.custom ? style.color2 : blend(callerColor, BG, 0.35f);
        int stroke = style.custom ? style.stroke : callerColor;
        GradientDrawable shape;
        boolean miuix = ThemeManager.getUiStyle(this) == ThemeManager.STYLE_MIUIX;
        // Botones y controles: suaves, píldora o rectos según el estilo.
        float radius = StyleConfigStore.INSTANCE.controlRadius(
                this, miuix ? 24 : 14);
        int textColorFinal;
        int contour = style.outline ? stroke
                : withAlpha(blend(c1, TEXT, 0.35f), 0x66);
        if (mode == ThemeManager.OPTION_SOLID) {
            shape = animatedRound(c1, radius, contour, 1.5f);
            textColorFinal = contrastText(c1);
        } else if (mode == ThemeManager.OPTION_GRADIENT) {
            GlowingBorderDrawable gradient = new GlowingBorderDrawable();
            gradient.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            gradient.setColors(new int[]{c1, c2});
            float radio = dp(radius * ThemeManager.cornerScale(this));
            gradient.setCornerRadius(radio);
            int contornoVisible = OutlineIntensity.color(contour,
                    (contour >>> 24) & 0xFF);
            gradient.setStroke(dp(OutlineIntensity.ancho(1.5f)), contornoVisible);
            gradient.configurar(dp(OutlineIntensity.ancho(1.5f)), radio,
                    contornoVisible, true, AnimatedBorders.INSTANCE.semilla());
            shape = gradient;
            textColorFinal = contrastText(c1);
        } else if (mode == ThemeManager.OPTION_TRANSPARENT) {
            shape = animatedRound(0x00000000, radius, contour, 1.5f);
            textColorFinal = c1;
        } else {
            shape = animatedRound(miuix ? withAlpha(c1, 0x18) : 0x00000000,
                    radius, stroke, miuix ? 1f : 1.5f);
            textColorFinal = c1;
        }
        button.setTextColor(textColorFinal);
        button.setPadding(dp(14), dp(10), dp(14), dp(10));
        button.setMinHeight(dp(StyleConfigStore.controlHeightDp(this, 46)));
        button.setStateListAnimator(null);
        int rippleColor = withAlpha(textColorFinal, 0x33);
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(rippleColor),
                shape, null);
        button.setBackground(ripple);
        return button;
    }

    /** Aviso breve con la tipografía visible en mayúsculas. */
    private Toast uiToast(CharSequence text, int duration) {
        return Toast.makeText(this, UiText.INSTANCE.mayusculas(text), duration);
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
        return animatedRound(color, radiusDp, strokeColor, 1f);
    }

    /**
     * Superficie con relleno sólido y borde de color animado. Conserva el
     * contrato de `GradientDrawable`, de modo que el resto de la interfaz no
     * cambia; solo el trazo recibe color dinámico.
     */
    private GlowingBorderDrawable animatedRound(int color, float radiusDp, int strokeColor,
                                                float widthDp) {
        GlowingBorderDrawable drawable = new GlowingBorderDrawable();
        drawable.setColor(color);
        float radio = dp(radiusDp * ThemeManager.cornerScale(this));
        drawable.setCornerRadius(radio);
        // La intensidad global 0–100 se aplica aquí, en el único constructor
        // de contornos animados de la pantalla principal. A 0 el trazo
        // desaparece por completo; a 100 usa el máximo grosor y brillo.
        float ancho = OutlineIntensity.ancho(widthDp);
        int trazo = OutlineIntensity.color(strokeColor, android.graphics.Color.alpha(strokeColor));
        drawable.setStroke(dp(ancho), trazo);
        drawable.configurar(dp(ancho), radio, trazo, true,
                AnimatedBorders.INSTANCE.semilla());
        return drawable;
    }

    /** Superficie con degradado y borde de color animado. */
    private GlowingBorderDrawable animatedGradient(int[] colors, float radiusDp,
                                                   int strokeColor, float widthDp) {
        GlowingBorderDrawable drawable = new GlowingBorderDrawable();
        drawable.setOrientation(GradientDrawable.Orientation.TL_BR);
        drawable.setColors(colors);
        float radio = dp(radiusDp * ThemeManager.cornerScale(this));
        drawable.setCornerRadius(radio);
        float ancho = OutlineIntensity.ancho(widthDp);
        int trazo = OutlineIntensity.color(strokeColor, android.graphics.Color.alpha(strokeColor));
        drawable.setStroke(dp(ancho), trazo);
        drawable.configurar(dp(ancho), radio, trazo, true,
                AnimatedBorders.INSTANCE.semilla());
        return drawable;
    }

    /** Opción seleccionada: relleno + contorno visible que sigue al tema. */
    private GradientDrawable selectedOption(float radiusDp) {
        // Opción seleccionada como en las tarjetas de categoría: fondo
        // tenue del color y contorno en ese color, sin relleno sólido.
        return roundStroke(withAlpha(ACCENT, 0x2E), radiusDp, ACCENT);
    }

    /**
     * Acción de Temas con el diseño de las tarjetas de categoría:
     * superficie oscura translúcida, contorno en el color de la sección y
     * texto centrado; la principal se resalta con fondo tenue del color y
     * texto en ese color, la secundaria va en texto secundario. No usa el
     * estilo por opción (sólido/degradado), que pintaba la entrada
     * «TEMAS, FONDOS Y ESTILO» como un bloque sólido.
     */
    private Button temaActionButton(String label, int color, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setSingleLine(false);
        button.setMaxLines(2);
        button.setEllipsize(null);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(AppearanceStore.INSTANCE.funcionesSp()
                * AppearanceStore.INSTANCE.factorGlobal());
        button.setLetterSpacing(0.1f);
        button.setTypeface(AppearanceStore.INSTANCE.fuenteActual(this));
        button.setTextScaleX(AppearanceStore.INSTANCE.anchoTexto());
        button.setTag(UiText.FUNCION);
        boolean miuix = ThemeManager.getUiStyle(this) == ThemeManager.STYLE_MIUIX;
        float radius = StyleConfigStore.INSTANCE.controlRadius(
                this, miuix ? 24 : 14);
        int fill = primary ? withAlpha(color, 0x2E) : withAlpha(BG, 0x59);
        int stroke = primary ? color : withAlpha(STROKE, 0x8C);
        GradientDrawable shape = animatedRound(fill, radius, stroke, 1.5f);
        button.setTextColor(primary ? color : MUTED);
        button.setPadding(dp(14), dp(10), dp(14), dp(10));
        button.setMinHeight(dp(StyleConfigStore.controlHeightDp(this, 46)));
        button.setStateListAnimator(null);
        RippleDrawable ripple = new RippleDrawable(
                ColorStateList.valueOf(withAlpha(color, 0x33)), shape, null);
        button.setBackground(ripple);
        return button;
    }

    private TextView sectionLabel(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(9);
        label.setLetterSpacing(0.12f);
        label.setTextColor(MUTED);
        return label;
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
        float ancho = OutlineIntensity.ancho(widthDp);
        int trazo = OutlineIntensity.color(strokeColor, android.graphics.Color.alpha(strokeColor));
        drawable.setStroke(dp(ancho), trazo);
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
        if (createMotionAudioShareButton != null) {
            createMotionAudioShareButton.setEnabled(hasVideo && !exporting);
        }
        exportButton.setAlpha(exportButton.isEnabled() ? 1f : 0.3f);
        if (createMotionAudioShareButton != null) {
            createMotionAudioShareButton.setAlpha(
                    createMotionAudioShareButton.isEnabled() ? 1f : 0.3f);
        }
        updateHistoryButtons();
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
            if (resultCode == RESULT_OK) {
                applyThemeLive();
                // La ventana TEMA sigue abierta debajo: se repinta con el
                // tema nuevo sin cerrarla ni volver a la principal.
                if (temaDialog != null && temaDialog.isShowing()) {
                    refreshDialogContent(temaDialog, buildThemePanel(temaDialog));
                }
            }
            return;
        }

        if (requestCode == REQUEST_SAVE_DOCUMENT) {
            final File source = pendingSaveFile;
            pendingSaveFile = null;
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                uiToast( "Guardado cancelado", Toast.LENGTH_SHORT).show();
                return;
            }
            if (source == null || !source.isFile() || source.length() <= 0) {
                uiToast( "El archivo original ya no existe",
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
        if (!uri.equals(selectedVideo)) recordEdit();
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
        videoTrack.clear();
        entregVideoUri = null;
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
            uiToast( "Elige primero un vídeo", Toast.LENGTH_LONG).show();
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
            uiToast( "No hay reproductor de vídeo instalado",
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
        final String progressId = beginProgress("Crear MP4");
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
                    final int basePercent = 5 + index * 80 / total;
                    final int spanPercent = Math.max(1, 80 / total);
                    StickerTranscoder.Result result = StickerTranscoder.transcode(
                            this, input, out, false,
                            segment.durationSeconds * 1_000_000L,
                            segment.startMs * 1000L, transformConfig(),
                            new StickerTranscoder.Listener() {
                                @Override
                                public void onProgress(int percent, String message) {
                                    if (percent == 25) trace("origen: " + message);
                                    StickerProgress.INSTANCE.etapa(progressId,
                                            basePercent, spanPercent, percent / 100f,
                                            "MP4 " + (index + 1) + "/" + total
                                                    + " · " + segment.durationSeconds + " s");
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
                    int publishedCount = 0;
                    for (File file : generated) {
                        published.add(publishCopyToGallery(file));
                        publishedCount++;
                        StickerProgress.INSTANCE.etapa(progressId, 85, 13,
                                publishedCount / (float) Math.max(1, generated.size()),
                                "Guardando en la galería");
                    }
                }
                StickerProgress.INSTANCE.reportar(progressId, 98, "Validando la salida");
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
                    boolean valido = finalResult != null && !finalFiles.isEmpty();
                    for (File file : finalFiles) {
                        if (!file.isFile() || file.length() <= 0) valido = false;
                    }
                    if (valido) {
                        StickerProgress.INSTANCE.completar(progressId,
                                "COMPLETADO · " + finalFiles.size() + " MP4", true);
                    } else {
                        StickerProgress.INSTANCE.fallar(progressId,
                                "El MP4 generado no superó la validación");
                    }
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
                    uiToast( finalFiles.size() + " MP4 con audio listos",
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
                    StickerProgress.INSTANCE.fallar(progressId, message);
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
            uiToast( "Crea primero el sticker MP4", Toast.LENGTH_LONG).show();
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
                uiToast( "No se pudo reproducir el MP4", Toast.LENGTH_LONG).show();
                releasePlayer();
                return true;
            });
            player.prepareAsync();
            uiToast( "Comprobando el audio del sticker…", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            releasePlayer();
            uiToast( "Error al reproducir: " + e.getMessage(),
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
        AnimatedBorders.INSTANCE.detener();
        releasePlayer();
        if (fragmentVideoView != null) {
            fragmentVideoView.pause();
            if (fragmentLoop != null) fragmentVideoView.removeCallbacks(fragmentLoop);
        }
        if (entregVideoView != null) entregVideoView.pause();
        entregPlaying = false;
        if (entregPlayButton != null) entregPlayButton.setText("▶ REPRODUCIR");
        if (entregCropGuide != null) entregCropGuide.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onDestroy() {
        if (progressSubscription != null) {
            try {
                progressSubscription.close();
            } catch (Exception ignored) {
            }
            progressSubscription = null;
        }
        if (entregVideoView != null) {
            entregVideoView.release();
        }
        super.onDestroy();
    }

    /**
     * La única barra de progreso observa el estado compartido. Todos los
     * módulos reportan en StickerProgress; aquí solo se refleja el valor real.
     */
    private final android.os.Handler progressHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private ProgresoSticker progressPendiente;
    private boolean progressProgramado;
    private long progressUltimoMs;
    private int progressUltimoValor = -1;
    private String progressUltimaEtapa = "";

    private void bindProgress() {
        if (progressSubscription != null) return;
        progressSubscription = StickerProgress.INSTANCE.observar(state -> {
            if (state == null || state.getNombre() == null
                    || state.getNombre().isEmpty()) return;
            // Los codificadores reportan por fotograma desde varios hilos:
            // encolar un runOnUiThread por reporte saturaba el hilo
            // principal y el texto/barra parpadeaban o parecían estáticos.
            // Se coalescen los reportes y se pinta como máximo cada 90 ms
            // con el último valor real; el 100 % y los errores pintan ya.
            synchronized (progressHandler) {
                progressPendiente = state;
                if (progressProgramado) return;
                progressProgramado = true;
            }
            long ahora = System.currentTimeMillis();
            long espera = (state.getPorcentaje() >= 100 || state.getError() != null)
                    ? 0 : Math.max(0, 90 - (ahora - progressUltimoMs));
            progressHandler.postDelayed(() -> {
                ProgresoSticker ultimo;
                synchronized (progressHandler) {
                    ultimo = progressPendiente;
                    progressPendiente = null;
                    progressProgramado = false;
                }
                if (ultimo == null || progressBox == null || progress == null
                        || stage == null) return;
                progressUltimoMs = System.currentTimeMillis();
                progressBox.setVisibility(View.VISIBLE);
                if (ultimo.getPorcentaje() != progressUltimoValor) {
                    progressUltimoValor = ultimo.getPorcentaje();
                    progress.setProgress(ultimo.getPorcentaje());
                    if (progressPercent != null) {
                        progressPercent.setText(ultimo.getPorcentaje() + "%");
                    }
                }
                String etapa = ultimo.getEtapa() == null
                        || ultimo.getEtapa().isEmpty()
                        ? "PREPARANDO…" : ultimo.getEtapa();
                if (ultimo.getError() != null && !ultimo.getError().isEmpty()) {
                    etapa = "ERROR · " + ultimo.getError();
                }
                etapa = etapa.toUpperCase(Locale.US);
                if (!etapa.equals(progressUltimaEtapa)) {
                    progressUltimaEtapa = etapa;
                    stage.setText(etapa);
                }
            }, espera);
        });
    }

    /** Inicia una operación real: solo aquí se reinicia la barra. */
    private String beginProgress(String nombre) {
        currentProgressId = StickerProgress.INSTANCE.iniciar(nombre);
        if (progressBox != null) progressBox.setVisibility(View.VISIBLE);
        progressUltimoValor = 0;
        progressUltimaEtapa = "PREPARANDO…";
        if (progress != null) progress.setProgress(0);
        if (progressPercent != null) progressPercent.setText("0%");
        if (stage != null) stage.setText("PREPARANDO…");
        return currentProgressId;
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
            uiToast( "Elige un vídeo primero", Toast.LENGTH_LONG).show();
            return;
        }
        final java.util.List<Long> times = imagePackTimes();
        if (times.isEmpty()) {
            uiToast( "El plan no genera imágenes: ajusta el recorte o "
                    + "selecciona duraciones que quepan en el vídeo.", Toast.LENGTH_LONG).show();
            return;
        }
        final String pkg = whatsAppPackage();
        if (addToTray && pkg == null) {
            uiToast( "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
            return;
        }
        final String name = displayName(selectedVideo);
        final int count = times.size();
        disablePackButtons(true);
        final String progressId = beginProgress("Crear pack de imágenes");
        StickerProgress.INSTANCE.reportar(progressId, 2,
                "Imágenes · " + count + " fotograma" + (count == 1 ? "" : "s"));
        setStatus("GENERANDO PACK DE IMAGEN\n"
                + count + " fotograma" + (count == 1 ? "" : "s")
                + " del fragmento seleccionado…");
        new Thread(() -> {
            try {
                final StickerPackBuilder.Pack pack =
                        StickerPackBuilder.buildFromFrames(this, selectedVideo, times, name,
                                transformConfig(), (done, total) ->
                                        StickerProgress.INSTANCE.etapa(progressId, 5, 85,
                                                done / (float) Math.max(1, total),
                                                "Fotograma " + done + "/" + total));
                StickerProgress.INSTANCE.reportar(progressId, 94, "Validando el pack");
                boolean valido = pack != null && pack.stickers != null
                        && !pack.stickers.isEmpty();
                if (valido) {
                    File packed = StickerPackBuilder.dir(this, pack.id);
                    for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                        File file = new File(packed, sticker.fileName);
                        if (!file.isFile() || file.length() <= 0) valido = false;
                    }
                }
                final boolean packValido = valido;
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    pendingPackAnimated = false;
                    if (packValido) {
                        StickerProgress.INSTANCE.completar(progressId,
                                "PACK DE IMÁGENES VALIDADO", true);
                    } else {
                        StickerProgress.INSTANCE.fallar(progressId,
                                "El pack no superó la validación");
                    }
                    if (addToTray) {
                        launchAddPack(pack, pkg);
                    } else if (pendingSendChat) {
                        pendingSendChat = false;
                        new PackSendController(this).show(pack);
                    } else if (packValido) {
                        // Como antes: al terminar la creación normal se abre
                        // automáticamente su menú, sin obligar a pulsar
                        // REENVIAR ÚLTIMO STICKER.
                        setStatus("PACK DE IMÁGENES LISTO PARA COMPARTIR\n«"
                                + pack.name + "»");
                        new PackSendController(this).show(pack);
                    } else {
                        setStatus("PACK DE IMÁGENES NO VALIDADO\n«" + pack.name
                                + "»");
                    }
                });
            } catch (Exception e) {
                pendingSendChat = false;
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                trace("static pack error: " + message);
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    StickerProgress.INSTANCE.fallar(progressId, message);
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
        // Análisis de audio por ventanas de 250 ms: avisa ANTES de generar
        // qué segmentos serán parcial o totalmente mudos de origen.
        String analysisKey = selectedVideo + "|" + plan.trimStartMs + "|"
                + plan.trimEndMs;
        if (audioAnalysis != null && analysisKey.equals(audioAnalysisKey)) {
            java.util.List<String> warnings = audioAnalysis.warningsFor(plan);
            if (!warnings.isEmpty()) {
                text.append("\nAudio de origen:\n");
                for (String warning : warnings) {
                    text.append("⚠ ").append(warning).append('\n');
                }
                planPreview.setTextColor(AMBER);
            } else if (audioAnalysis.windowRmsDbfs.length > 0) {
                text.append("\nAudio de origen: audible en todos los segmentos.");
            }
        } else if (!audioAnalysisRunning) {
            audioAnalysisRunning = true;
            final android.net.Uri uri = selectedVideo;
            final long trimStart = plan.trimStartMs;
            final long trimEnd = plan.trimEndMs;
            final String key = analysisKey;
            new Thread(() -> {
                AudioWindowAnalyzer.Analysis result = AudioWindowAnalyzer.analyze(
                        MainActivity.this, uri, trimStart, trimEnd);
                runOnUiThread(() -> {
                    audioAnalysisRunning = false;
                    if (result.error.isEmpty()) {
                        audioAnalysis = result;
                        audioAnalysisKey = key;
                        updatePlanPreview();
                    }
                });
            }, "audio-window-analysis").start();
            text.append("\nAnalizando audio de origen…");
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
            uiToast( "Espera a que el vídeo termine de cargar o elige uno",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final String pkg = addToTray ? whatsAppPackage() : null;
        if (addToTray && pkg == null) {
            pendingMotionAudio = false;
            uiToast( "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
            return;
        }
        final Uri original = selectedVideo;
        final String name = displayName(original);
        currentPlan = StickerPlan.build(sourceDurationMs, fragmentStartMs, fragmentEndMs,
                motionSelectedDurations);
        final StickerPlan plan = currentPlan;
        if (plan == null || plan.isEmpty()) {
            pendingMotionAudio = false;
            uiToast( "El plan no genera stickers: ajusta el recorte o "
                    + "selecciona duraciones que quepan en el vídeo.", Toast.LENGTH_LONG).show();
            return;
        }
        final int stickers = plan.segments.size();
        if (addToTray && stickers < 3) {
            pendingMotionAudio = false;
            uiToast( "WhatsApp exige mínimo 3 stickers; el plan genera "
                    + stickers + ". Ajusta la duración o el recorte.", Toast.LENGTH_LONG).show();
            return;
        }
        final long usedMs = plan.usedMs;
        disablePackButtons(true);
        final String progressId = beginProgress("Crear pack animado");
        StickerProgress.INSTANCE.reportar(progressId, 1,
                "PROCESANDO_MOVIMIENTO · " + stickers + " stickers");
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
                    // Nombre único por creación: con resolución de segundo,
                    // dos creaciones seguidas compartían intermedio y la
                    // caché de packs podía devolver el anterior.
                    intermediate = new File(dir, "motion_30s_" + stamp + "_"
                            + System.currentTimeMillis() + ".mp4");
                    final File temp = intermediate;
                    StickerTranscoder.transcode(this, original, temp, false,
                            Math.max(500_000L, usedMs * 1000L),
                            Math.max(0, plan.trimStartMs * 1000L),
                            transformConfig(), pendingMotionAudio,
                            new StickerTranscoder.Listener() {
                                @Override
                                public void onProgress(int percent, String stageText) {
                                    StickerProgress.INSTANCE.etapa(progressId, 2, 53,
                                            percent / 100f, "VÍDEO 30 s");
                                }
                            });
                    source = intermediate;
                }
                final File motionSource = source;
                final File cleanup = intermediate;
                StickerPackBuilder.Pack pack = StickerPackBuilder.buildAnimatedSegments(
                        this, motionSource, name, plan.segments, plan.trimStartMs,
                        (percent, message) -> StickerProgress.INSTANCE.etapa(
                                progressId, 55, 30, percent / 100f, message));
                final boolean audioRequested = pendingMotionAudio;
                if (!audioRequested && cleanup != null) cleanup.delete();
                StickerProgress.INSTANCE.reportar(progressId,
                        audioRequested ? 86 : 97,
                        audioRequested ? "Preparando audio del pack" : "Validando el pack");
                boolean valido = pack != null && !pack.stickers.isEmpty();
                if (valido) {
                    File packed = StickerPackBuilder.dir(this, pack.id);
                    for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                        File file = new File(packed, sticker.fileName);
                        if (!file.isFile() || file.length() <= 0) valido = false;
                    }
                }
                final boolean packValido = valido;
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    pendingPackAnimated = true;
                    if (packValido) {
                        if (audioRequested) {
                            pendingMotionAudio = false;
                            prepareMotionAudioZip(pack, cleanup, progressId);
                            return;
                        }
                        StickerProgress.INSTANCE.completar(progressId,
                                "MOVIMIENTO LISTO", true);
                    } else {
                        StickerProgress.INSTANCE.fallar(progressId,
                                "El pack no superó la validación");
                    }
                    if (audioRequested) {
                        pendingMotionAudio = false;
                    } else if (pendingSendChat) {
                        pendingSendChat = false;
                        new PackSendController(MainActivity.this).show(pack);
                    } else if (addToTray) {
                        launchAddPack(pack, pkg);
                    } else if (packValido) {
                        // Sin audio también: su menú se abre solo al terminar.
                        setStatus("PACK DE MOVIMIENTO LISTO PARA COMPARTIR\n«"
                                + pack.name + "»");
                        new PackSendController(MainActivity.this).show(pack);
                    } else {
                        setStatus("PACK DE MOVIMIENTO NO VALIDADO\n«"
                                + pack.name + "»");
                    }
                });
            } catch (Exception e) {
                if (intermediate != null) intermediate.delete();
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                pendingMotionAudio = false;
                pendingSendChat = false;
                trace("animated error: " + message);
                runOnUiThread(() -> {
                    disablePackButtons(false);
                    StickerProgress.INSTANCE.fallar(progressId, message);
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
            uiToast( "No hay explorador de archivos disponible",
                    Toast.LENGTH_LONG).show();
        }
    }

    File exportedStickerFile() {
        return exportedFile != null && exportedFile.isFile() ? exportedFile : null;
    }

    void createMotionAudioPack() {
        if (selectedVideo == null || sourceDurationMs <= 0) {
            pendingMotionAudio = false;
            uiToast( "Elige un vídeo y espera a que cargue",
                    Toast.LENGTH_LONG).show();
            return;
        }
        pendingMotionAudio = true;
        // Precalentamiento online sin bloquear la creación offline: el
        // entorno Node/Baileys queda preparado mientras se crean los
        // stickers, para que el envío no pague la extracción al terminar.
        new Thread(() -> {
            try {
                TerminalEnvironment.INSTANCE.prepare(getApplicationContext());
            } catch (Exception ignored) {
            }
            try {
                WhatsAppFondo.autoIniciar(getApplicationContext());
            } catch (Exception ignored) {
            }
        }, "precalentar-envio").start();
        createAnimatedPack(false);
    }

    /**
     * Genera un par WebP + Ogg/Opus por CADA sticker del pack.
     *
     * Cada segmento toma su propio tramo del vídeo fusionado (inicio y
     * duración reales guardados en el pack), se valida con el decodificador
     * de Android y se inyecta su hash en el EXIF 0x5741 de su propio WebP.
     * Un sticker cuyo audio no cubra su animación no se declara válido: el
     * estado final es VALIDACIÓN INCOMPLETA, nunca un falso positivo.
     */
    private void prepareMotionAudioZip(final StickerPackBuilder.Pack pack,
                                       final File motionMedia, final String progressId) {
        StickerProgress.INSTANCE.reportar(progressId, 87, "PROCESANDO_AUDIO · Ogg/Opus por sticker");
        new Thread(() -> {
          synchronized (MOTION_AUDIO_LOCK) {
            final java.util.List<File> temporales =
                    java.util.Collections.synchronizedList(
                            new java.util.ArrayList<>());
            File staging = null;
            try {
                File media = motionMedia != null && motionMedia.isFile()
                        ? motionMedia : exportedFile;
                final java.util.List<SoundStickerWriter.SoundSticker> sonidos =
                        new java.util.ArrayList<>();
                final java.util.List<String> detalle = new java.util.ArrayList<>();
                final int total = pack.stickers == null ? 0 : pack.stickers.size();
                if (media != null && media.isFile() && total > 0) {
                    File dir = StickerPackBuilder.dir(this, pack.id);
                    // Generación en staging: los pares anteriores NO se
                    // borran antes de regenerar. Solo se sustituyen cuando
                    // la nueva serie completa está validada; si algo falla,
                    // los pares buenos anteriores quedan intactos y el
                    // fallo se reporta sin enviar audio viejo como nuevo.
                    File[] hijos = dir.listFiles();
                    if (hijos != null) {
                        long limiteStaging = System.currentTimeMillis()
                                - 24L * 60 * 60 * 1000;
                        for (File hijo : hijos) {
                            if (hijo.isDirectory()
                                    && hijo.getName().startsWith(".staging-")
                                    && hijo.lastModified() < limiteStaging) {
                                File[] dentro = hijo.listFiles();
                                if (dentro != null) {
                                    for (File f : dentro) f.delete();
                                }
                                hijo.delete();
                            }
                        }
                    }
                    staging = new File(dir, ".staging-" + System.nanoTime());
                    if (!staging.mkdirs()) {
                        throw new java.io.IOException(
                                "No se pudo crear la carpeta temporal de audio");
                    }
                    final File dirStaging = staging;
                    int segmento = pack.segmentSeconds > 0
                            ? pack.segmentSeconds : Math.max(1, motionSegmentSeconds);
                    // Generación en paralelo acotado: cada sticker es
                    // independiente (temporal, par y destino propios) y el
                    // aislamiento se mantiene con resultados por índice,
                    // unidos en orden. Antes todo era secuencial y además
                    // cada audio se decodificaba 5 veces para validarlo.
                    final SoundStickerWriter.SoundSticker[] porIndice =
                            new SoundStickerWriter.SoundSticker[total];
                    final java.util.List<java.util.List<String>> detallePorIndice =
                            new java.util.ArrayList<>();
                    for (int k = 0; k < total; k++) {
                        detallePorIndice.add(new java.util.ArrayList<>());
                    }
                    final java.util.concurrent.atomic.AtomicInteger completados =
                            new java.util.concurrent.atomic.AtomicInteger();
                    int hilosAudio = Math.max(1, Math.min(4, total));
                    java.util.concurrent.ExecutorService poolAudio =
                            java.util.concurrent.Executors.newFixedThreadPool(
                                    hilosAudio);
                    try {
                        java.util.List<java.util.concurrent.Future<?>> futuros =
                                new java.util.ArrayList<>();
                        for (int indiceTarea = 0; indiceTarea < total;
                                indiceTarea++) {
                            final int indice = indiceTarea;
                            final java.util.List<String> detalleIndice =
                                    detallePorIndice.get(indice);
                            futuros.add(poolAudio.submit(() -> {
                        File webp = new File(dir, pack.stickers.get(indice).fileName);
                        long inicioMs = indice * segmento * 1000L;
                        long duracionMs = segmento * 1000L;
                        if (pack.segmentStartsMs.size() == total
                                && pack.segmentDurationsMs.size() == total) {
                            inicioMs = pack.segmentStartsMs.get(indice);
                            duracionMs = pack.segmentDurationsMs.get(indice);
                        }
                        long duracionWebp = SoundStickerWriter.duracionMs(webp);
                        // Duración exacta seleccionada: el WebP debe sumar
                        // exactamente el segmento nominal (5000/10000/
                        // 20000/30000 ms) y el audio se codifica a ese
                        // mismo objetivo exacto. Antes el audio se alineaba
                        // al WebP ya acortado por truncamiento (4950 ms) y
                        // ambos quedaban por debajo de lo seleccionado.
                        if (duracionWebp != duracionMs) {
                            detalleIndice.add("sticker " + (indice + 1)
                                    + ": el WebP dura " + duracionWebp
                                    + " ms y debía durar exactamente "
                                    + duracionMs + " ms; no se envía así");
                            return null;
                        }
                        // Codificación independiente por sticker con
                        // reintento propio: si un segmento falla (codec
                        // ocupado, audio corto), se reintenta SOLO ese
                        // sticker con temporal nuevo; nunca se reutiliza el
                        // audio de otro ni se da por bueno un par incompleto.
                        File ogg = null;
                        boolean audioOk = false;
                        String motivoFallo = "audio inválido o incompleto";
                        for (int intento = 1; intento <= 3 && !audioOk; intento++) {
                            ogg = new File(getCacheDir(),
                                    "motion_audio_" + pack.id + "_" + (indice + 1)
                                            + "_" + System.nanoTime()
                                            + "_i" + intento + ".ogg");
                            temporales.add(ogg);
                            OpusEncoder.Report informeAudio = OpusEncoder.encodeReport(
                                    media, ogg,
                                    Math.max(0L, inicioMs) * 1000L,
                                    Math.max(300_000L, duracionMs * 1000L));
                            // encodeReport ya hizo la validación fuerte una
                            // vez: estructura Ogg/Opus (CRC/granule),
                            // decodificación PCM completa con RMS comparado
                            // contra el origen y duración exacta. Repetir
                            // inspeccionar/validar/recorreCompleto sobre el
                            // mismo temporal era decodificar 5 veces el
                            // mismo audio por sticker.
                            audioOk = informeAudio.ok
                                    && informeAudio.duracionOggMs == duracionMs;
                            if (!audioOk) {
                                motivoFallo = !informeAudio.motivo.isEmpty()
                                        ? informeAudio.motivo
                                        : "audio inválido o incompleto (duración Ogg "
                                        + informeAudio.duracionOggMs
                                        + " ms, esperada " + duracionMs + " ms)";
                            } else if (informeAudio.silencioOrigen) {
                                // El par es válido pero ese tramo del vídeo
                                // no suena: se avisa como silencio de
                                // origen en vez de declararlo «validado» a
                                // secas. Es lo que se percibe como sticker
                                // mudo tras los primeros segmentos.
                                detalleIndice.add("sticker " + (indice + 1)
                                        + ": silencio de origen en ese tramo"
                                        + " (RMS " + String.format(
                                                java.util.Locale.US, "%.1f",
                                                informeAudio.rmsDbfs)
                                        + " dBFS); el audio está integrado"
                                        + " pero el vídeo no suena ahí");
                            }
                            trace("audio sticker " + (indice + 1) + "/" + total
                                    + " inicioMs=" + inicioMs
                                    + " duracionMs=" + duracionMs
                                    + " intento=" + intento
                                    + " ok=" + audioOk
                                    + (audioOk ? "" : " motivo=" + motivoFallo));
                        }
                        if (!audioOk) {
                            detalleIndice.add("sticker " + (indice + 1) + ": " + motivoFallo
                                    + " (sin cobertura de audio en ese tramo)");
                            return null;
                        }
                        SoundStickerWriter.SoundSticker sound = SoundStickerWriter.create(
                                this, webp, ogg, pack.id, pack.name, pack.publisher,
                                "sound_sticker_" + (indice + 1));
                        String declarado = SoundStickerWriter.sha256Declarado(sound.webp);
                        if (sound.sha256 == null || !sound.sha256.equals(declarado)) {
                            detalleIndice.add("sticker " + (indice + 1)
                                    + ": el EXIF no declara el hash del audio");
                            return null;
                        }
                        // El par validado también queda junto al pack para que
                        // el envío por lote use exactamente este WebP y este
                        // Ogg (uno por sticker), sin recodificar ni reutilizar
                        // el audio de otro segmento.
                        try {
                            File webpEnPack = new File(dirStaging, sound.webp.getName());
                            File oggEnPack = new File(dirStaging, sound.ogg.getName());
                            java.nio.file.Files.copy(sound.webp.toPath(),
                                    webpEnPack.toPath(),
                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            java.nio.file.Files.copy(sound.ogg.toPath(),
                                    oggEnPack.toPath(),
                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            // El par vive en la carpeta del pack: la copia en
                            // shared/ se sobrescribe en la siguiente creación
                            // (sound_sticker_1..N) y no puede ser la referencia
                            // de envío/ZIP de este pack.
                            sound.webp = webpEnPack;
                            sound.ogg = oggEnPack;
                        } catch (Exception e) {
                            detalleIndice.add("sticker " + (indice + 1)
                                    + ": no se pudo guardar el par junto al pack");
                            return null;
                        }
                        // Solo cuenta como válido el par ya guardado junto
                        // al pack y revalidado en su sitio definitivo.
                        // Una sola validación del par final: tamaño,
                        // animado, hash EXIF y duraciones. La decodificación
                        // completa ya se hizo en encodeReport sobre este
                        // mismo Ogg y el hash prueba que es idéntico.
                        String errorGuardado = SoundStickerWriter.validarPar(
                                sound.webp, sound.ogg, false);
                        if (errorGuardado != null) {
                            detalleIndice.add("sticker " + (indice + 1) + ": " + errorGuardado);
                            return null;
                        }
                        porIndice[indice] = sound;
                                                int hechos = completados.incrementAndGet();
                            StickerProgress.INSTANCE.etapa(progressId, 87, 5,
                                    hechos / (float) total,
                                    "PROCESANDO_AUDIO · " + hechos + "/" + total
                                            + " stickers");
                            return null;
                            }));
                        }
                        for (java.util.concurrent.Future<?> futuro : futuros) {
                            futuro.get();
                        }
                    } finally {
                        poolAudio.shutdown();
                    }
                    for (int k = 0; k < total; k++) {
                        detalle.addAll(detallePorIndice.get(k));
                        if (porIndice[k] != null) sonidos.add(porIndice[k]);
                    }
                    if (sonidos.size() == total) {
                        // Serie completa validada: ahora sí se sustituyen
                        // los pares anteriores por los nuevos.
                        File[] previos = dir.listFiles();
                        if (previos != null) {
                            for (File previo : previos) {
                                String n = previo.getName();
                                if (n.startsWith("sound_sticker_")
                                        && (n.endsWith(".webp") || n.endsWith(".ogg"))) {
                                    previo.delete();
                                }
                            }
                        }
                        for (SoundStickerWriter.SoundSticker sound : sonidos) {
                            File webpFinal = new File(dir, sound.webp.getName());
                            File oggFinal = new File(dir, sound.ogg.getName());
                            java.nio.file.Files.move(sound.webp.toPath(),
                                    webpFinal.toPath(),
                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            java.nio.file.Files.move(sound.ogg.toPath(),
                                    oggFinal.toPath(),
                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            sound.webp = webpFinal;
                            sound.ogg = oggFinal;
                        }
                        SoundStickerWriter.SoundSticker ultimo =
                                sonidos.get(sonidos.size() - 1);
                        LastStickerStore.record(this, pack, ultimo.webp.getName(),
                                ultimo.ogg, media, LastStickerStore.KIND_AUDIO);
                    } else {
                        detalle.add("se conservan los pares anteriores del pack; "
                                + "la regeneración incompleta no los sustituye");
                    }
                }
                StickerProgress.INSTANCE.reportar(progressId, 92,
                        "INTEGRANDO_AUDIO · " + sonidos.size() + "/"
                                + Math.max(1, total) + " pares");
                // Los pares acaban de validarse en esta operación: el ZIP
                // no los reescanea ni re-decodifica otra vez.
                final File zip = UniversalZip.writeConParesValidados(this, pack,
                        media, media == null ? null : media.getName(), sonidos);
                StickerProgress.INSTANCE.reportar(progressId, 98,
                        "VALIDANDO_MULTIMEDIA · estructura del ZIP");
                final boolean zipValido = zip != null && zip.isFile() && zip.length() > 0;
                boolean estructuraOk = zipValido;
                if (zipValido) {
                    java.util.List<String> requeridos = new java.util.ArrayList<>();
                    for (SoundStickerWriter.SoundSticker sound : sonidos) {
                        requeridos.add(sound.webp.getName());
                        requeridos.add(sound.ogg.getName());
                    }
                    estructuraOk = zipContiene(zip, requeridos);
                }
                final boolean completo = estructuraOk && total > 0
                        && sonidos.size() == total;
                final boolean estructuraFinal = estructuraOk;
                final java.util.List<String> fallos = new java.util.ArrayList<>(detalle);
                final SoundStickerWriter.SoundSticker primero =
                        sonidos.isEmpty() ? null : sonidos.get(0);
                runOnUiThread(() -> {
                    if (completo) {
                        StickerProgress.INSTANCE.completar(progressId,
                                "LISTO_PARA_ENVIAR · PACK CON AUDIO VALIDADO · "
                                        + sonidos.size() + " pares WebP+Ogg", true);
                        mostrarMenuResultado(pack, zip, primero, motionMedia,
                                sonidos.size(), total, fallos);
                    } else if (estructuraFinal) {
                        // El ZIP se generó, pero no todos los stickers tienen
                        // audio verificado: no se declara completado.
                        StickerProgress.INSTANCE.completar(progressId,
                                "VALIDACIÓN_INCOMPLETA · " + sonidos.size()
                                        + "/" + total + " pares", false);
                        uiToast("Validación incompleta: " + sonidos.size() + " de "
                                + total + " stickers con audio verificado",
                                Toast.LENGTH_LONG).show();
                        mostrarMenuResultado(pack, zip, primero, motionMedia,
                                sonidos.size(), total, fallos);
                    } else {
                        StickerProgress.INSTANCE.fallar(progressId,
                                "El ZIP con audio no superó la validación");
                        uiToast("No se pudo validar el ZIP con audio",
                                Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception e) {
                final String text = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                trace("audio zip error: " + text);
                runOnUiThread(() -> {
                    StickerProgress.INSTANCE.fallar(progressId, text);
                    uiToast("No se pudo crear el ZIP: " + text,
                            Toast.LENGTH_LONG).show();
                });
            } finally {
                for (File temporal : temporales) temporal.delete();
                // Si la serie fue completa, staging quedó vacío tras mover
                // los pares y se borra. Si fue incompleta se conserva para
                // la vista previa/envío de los pares válidos generados; las
                // carpetas .staging-* de más de 24 h se podan al generar.
                if (staging != null) staging.delete();
                // El MP4 fusionado se conserva como máster para compartir,
                // previsualizar y volver a exportar.
            }
          }
        }, "motion-audio-zip").start();
    }

    /** Comprueba que el ZIP contiene todos los nombres esperados. */
    private static boolean zipContiene(File zip, java.util.List<String> nombres) {
        if (zip == null || !zip.isFile()) return false;
        try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(zip)) {
            for (String nombre : nombres) {
                java.util.zip.ZipEntry entry = zf.getEntry(nombre);
                if (entry == null || entry.getSize() <= 0) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Abre el menú de «Sticker con audio» (showMotionAudioResult) para un
     * pack ya creado: genera el ZIP universal con los pares WebP+Ogg
     * íntegros del pack y muestra ese mismo menú, con todos los temas
     * globales (dialogPanel/action/showDialogWindow aplican estilo,
     * tipografía, opacidad, desenfoque y tamaño de controles).
     * Lo usan la entrada «MENÚ» y «REENVIAR ÚLTIMO STICKER».
     */
    /** Diálogo «preparando» inmediato y cancelable del menú con audio. */
    private static final class PreparacionMenu {
        Dialog dialog;
        TextView mensaje;
        boolean terminado;
        final java.util.concurrent.atomic.AtomicBoolean cancelado =
                new java.util.concurrent.atomic.AtomicBoolean(false);
    }

    // Caché del último menú preparado: reabrir el mismo pack no regenera
    // el ZIP ni revalida los pares (huella por nombre/tamaño/fecha).
    private String menuCacheHuella;
    private File menuCacheZip;
    private java.util.List<SoundStickerWriter.SoundSticker> menuCachePares;
    private PreparacionMenu preparacionEnCurso;

    private PreparacionMenu mostrarPreparandoMenu(String texto) {
        PreparacionMenu prep = new PreparacionMenu();
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("MENÚ DE ENVÍO");
        title.setTextSize(13);
        title.setTextColor(ACCENT);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);
        ProgressBar barra = new ProgressBar(this);
        barra.setIndeterminate(true);
        barra.getIndeterminateDrawable().setColorFilter(ACCENT,
                android.graphics.PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams barraLp = new LinearLayout.LayoutParams(
                dp(44), dp(44));
        barraLp.gravity = Gravity.CENTER_HORIZONTAL;
        barraLp.topMargin = dp(14);
        panel.addView(barra, barraLp);
        prep.mensaje = new TextView(this);
        prep.mensaje.setText(texto);
        prep.mensaje.setTextSize(10);
        prep.mensaje.setTextColor(TEXT);
        prep.mensaje.setGravity(Gravity.CENTER);
        prep.mensaje.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        prep.mensaje.setPadding(0, dp(12), 0, dp(4));
        panel.addView(prep.mensaje);
        Button cancelar = action("CANCELAR", false, STROKE, TEXT);
        cancelar.setOnClickListener(v -> {
            prep.cancelado.set(true);
            if (preparacionEnCurso == prep) preparacionEnCurso = null;
            dialog.dismiss();
        });
        panel.addView(cancelar, lpMatchWrapTop(dp(10)));
        prep.dialog = dialog;
        // DialogNav sustituye el OnCancelListener y re-cablea el botón
        // CANCELAR para retroceder una ventana: el listener propio de
        // cancelación nunca se ejecutaba y preparacionEnCurso quedaba
        // bloqueado para siempre (el menú dejaba de abrir). El cierre se
        // detecta en onDismiss, que nadie sobrescribe.
        dialog.setOnDismissListener(d -> {
            if (!prep.terminado) prep.cancelado.set(true);
            if (preparacionEnCurso == prep) preparacionEnCurso = null;
        });
        showDialogWindow(dialog, panel);
        return prep;
    }

    private void cerrarPreparacion(PreparacionMenu prep) {
        if (prep != null) prep.terminado = true;
        if (preparacionEnCurso == prep) preparacionEnCurso = null;
        if (prep != null && prep.dialog != null) {
            try {
                prep.dialog.dismiss();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private String huellaMenu(StickerPackBuilder.Pack pack, File media) {
        StringBuilder huella = new StringBuilder();
        huella.append(pack.id).append('|').append(pack.stickers.size());
        File dir = StickerPackBuilder.dir(this, pack.id);
        File[] archivos = dir.listFiles();
        if (archivos != null) {
            java.util.Arrays.sort(archivos,
                    java.util.Comparator.comparing(File::getName));
            for (File archivo : archivos) {
                huella.append('|').append(archivo.getName())
                        .append(':').append(archivo.length())
                        .append(':').append(archivo.lastModified());
            }
        }
        if (media != null) {
            huella.append("|media:").append(media.getAbsolutePath())
                    .append(':').append(media.length())
                    .append(':').append(media.lastModified());
        }
        return huella.toString();
    }

    void abrirMenuStickerConAudio(final StickerPackBuilder.Pack pack,
                                  final SoundStickerWriter.SoundSticker soundPreferido,
                                  final File media) {
        if (pack == null || pack.stickers == null || pack.stickers.isEmpty()) {
            uiToast("No hay pack para abrir el menú", Toast.LENGTH_LONG).show();
            return;
        }
        if (preparacionEnCurso != null) return;
        PreparacionMenu prep = mostrarPreparandoMenu(
                "Preparando el menú con los pares WebP+Ogg verificados…");
        preparacionEnCurso = prep;
        prepararMenuAsync(prep, pack, soundPreferido, media);
    }

    private void prepararMenuAsync(final PreparacionMenu prep,
                                   final StickerPackBuilder.Pack pack,
                                   final SoundStickerWriter.SoundSticker soundPreferido,
                                   final File media) {
        new Thread(() -> {
            try {
                String huella = huellaMenu(pack, media);
                File zip;
                java.util.List<SoundStickerWriter.SoundSticker> pares;
                if (huella.equals(menuCacheHuella) && menuCacheZip != null
                        && menuCacheZip.isFile() && menuCacheZip.length() > 0
                        && menuCachePares != null) {
                    // Reapertura instantánea: mismo pack sin cambios.
                    zip = menuCacheZip;
                    pares = menuCachePares;
                } else {
                    pares = UniversalZip.paresCompletosDelPack(this, pack);
                    boolean validados = true;
                    if (pares.isEmpty() && soundPreferido != null
                            && soundPreferido.webp != null
                            && soundPreferido.webp.isFile()
                            && soundPreferido.ogg != null
                            && soundPreferido.ogg.isFile()) {
                        pares = new ArrayList<>();
                        pares.add(soundPreferido);
                        validados = false;
                    }
                    if (prep.cancelado.get()) return;
                    zip = validados
                            ? UniversalZip.writeConParesValidados(this, pack,
                                    media, media == null ? null : media.getName(),
                                    pares)
                            : UniversalZip.write(this, pack, media,
                                    media == null ? null : media.getName(),
                                    pares);
                    if (zip == null || !zip.isFile() || zip.length() <= 0) {
                        throw new java.io.IOException(
                                "El ZIP generado no superó la validación");
                    }
                    menuCacheHuella = huella;
                    menuCacheZip = zip;
                    menuCachePares = pares;
                }
                if (prep.cancelado.get()) return;
                final File zipFinal = zip;
                final SoundStickerWriter.SoundSticker primero =
                        pares.isEmpty() ? null : pares.get(0);
                final int total = pack.stickers.size();
                final int conAudio = pares.size();
                runOnUiThread(() -> {
                    cerrarPreparacion(prep);
                    if (!prep.cancelado.get()) {
                        showMotionAudioResult(pack, zipFinal, primero,
                                media, conAudio, total, new ArrayList<>());
                    }
                });
            } catch (Exception e) {
                final String text = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                trace("menu sticker con audio error: " + text);
                runOnUiThread(() -> {
                    cerrarPreparacion(prep);
                    if (prep.cancelado.get()) return;
                    uiToast("No se pudo abrir el menú: " + text,
                            Toast.LENGTH_LONG).show();
                    setStatus("MENÚ NO DISPONIBLE\n" + text);
                });
            }
        }, "menu-sticker-con-audio").start();
    }

    private boolean showMotionAudioResult(final StickerPackBuilder.Pack pack,
                                       final File zip,
                                       final SoundStickerWriter.SoundSticker sound,
                                       final File motionMedia,
                                       final int pares,
                                       final int total,
                                       final java.util.List<String> fallos) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText(pares == total && total > 0
                ? "PACK ANIMADO · AUDIO VERIFICADO EN " + total + " STICKERS"
                : pares == 0
                ? "PACK ANIMADO · SIN AUDIO (" + total + " STICKERS)"
                : "PACK ANIMADO · VALIDACIÓN INCOMPLETA (" + pares + "/" + total + ")");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        PackPreview.bindAsync(preview, previewFile, true, 170);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(dp(170), dp(170));
        previewLp.gravity = Gravity.CENTER_HORIZONTAL;
        previewLp.topMargin = dp(6);
        panel.addView(preview, previewLp);

        final MediaPlayer[] player = new MediaPlayer[1];
        TextView info = new TextView(this);
        info.setText((withSound
                ? "Pares verificados: " + pares + "/" + total
                + ". Cada sticker lleva su propio WebP animado y su propio Ogg/Opus "
                + "con el hash en EXIF. Vista previa del primero; el pack que se "
                + "añade con ENABLE_STICKER_PACK es silencioso."
                : "Vista previa del pack animado. No se pudo verificar el Ogg/Opus; "
                + "el MP4 con audio sigue incluido en el ZIP.")
                + (fallos == null || fallos.isEmpty() ? ""
                        : "\nSin audio íntegro: " + String.join("; ", fallos))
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
                uiToast( "Este ZIP no tiene Ogg/Opus; usa el MP4 incluido",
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
                uiToast( "No se pudo reproducir el Ogg: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
        panel.addView(play, lpMatchWrapTop(dp(6)));

        // Acción principal del flujo nuevo: debe quedar arriba porque el
        // diálogo tiene muchas opciones y en pantallas altas las últimas
        // quedan fuera del área visible.
        Button baileys = action("AÑADIR CON AUDIO (BAILEYS)", true,
                AMBER, contrastText(AMBER));
        if (pares != total || total <= 0) {
            // Nunca enviar un subconjunto: los stickers sin par íntegro
            // llegarían mudos o ni siquiera llegarían.
            baileys.setEnabled(false);
            baileys.setAlpha(0.35f);
            baileys.setText("AÑADIR CON AUDIO (BAILEYS) · INCOMPLETO "
                    + pares + "/" + total);
        }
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

        Button addWithAudio = action(
                WhatsAppAudioApiDetector.etiquetaPackConAudio(this),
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

        Button saveAs = action("GUARDAR ZIP COMO… (ELEGIR CARPETA)", false,
                STROKE, TEXT);
        saveAs.setOnClickListener(v -> saveFileWithPicker(zip, "application/zip"));
        panel.addView(saveAs, lpMatchWrapTop(dp(6)));

        Button saveDownloads = action("GUARDAR ZIP EN DESCARGAS", false, STROKE, TEXT);
        saveDownloads.setOnClickListener(v -> {
            try {
                MediaImporter.saveFileToDownloads(this, zip, "application/zip");
                uiToast( "Guardado en Download/StickerWhatsApp/"
                        + zip.getName(), Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                uiToast( "No se pudo guardar: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
        panel.addView(saveDownloads, lpMatchWrapTop(dp(6)));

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
        // Scroll propio del menú con altura fija: el gesto desplaza el
        // contenido del menú, nunca la interfaz principal de fondo. Antes
        // el ScrollView medía todo el contenido (sin rango de scroll) y la
        // ventana lo recortaba.
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setNestedScrollingEnabled(true);
        panel.setLayoutParams(new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));
        scroll.addView(panel);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (getResources().getDisplayMetrics().heightPixels * 0.88f)));
        return showDialogWindow(dialog, scroll);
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
            uiToast( "No hay stickers para enviar", Toast.LENGTH_LONG).show();
            return;
        }
        // Sin agenda no se pueden ofrecer contactos individuales; se pide una
        // vez y, si se deniega, el selector sigue mostrando grupos y el chat
        // propio (nunca un destinatario fijo).
        if (!ContactDirectory.tienePermiso(this)) {
            pendienteContactos = () -> iniciarEnvioSoundSticker(pack, sound, media);
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},
                    REQUEST_CONTACTOS);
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
            title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Comprobando conexión con WhatsApp…\n"
                + "Leyendo chats y grupos de la sesión vinculada…\n"
                + "No se pedirá ningún número ni comando.");
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(8), 0, dp(6));
        panel.addView(hint);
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

    /** Ajustes e informe del optimizador adaptativo de WebP animado (9.3). */
    private void showWebpOptimizerDialog() {
        final WebpOptimizer.Ajustes ajustes = WebpOptimizer.leerAjustes(this);
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("OPTIMIZADOR WEBP 9.3");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);

        TextView estado = new TextView(this);
        StringBuilder texto = new StringBuilder();
        texto.append("Modo: ").append(ajustes.modoLegible())
                .append(" · objetivo: ").append(ajustes.objetivoKb).append(" KB")
                .append(" · calidad mínima SSIM: ")
                .append(String.format(java.util.Locale.US, "%.2f", ajustes.calidadMinima))
                .append("\n\nNiveles: codificación → paleta → FPS → cuadros "
                        + "diferenciales → resolución interna. Se detiene en el primero "
                        + "que cumple sin degradar de más.");
        org.json.JSONObject ultimo = WebpOptimizer.ultimoInforme(this);
        if (ultimo != null) {
            try {
                org.json.JSONObject elegido = ultimo.optJSONObject("elegido");
                if (elegido != null) {
                    texto.append("\n\nÚLTIMO INFORME\n")
                            .append("Nivel ").append(elegido.optInt("nivel"))
                            .append(" · ").append(elegido.optString("estrategia"))
                            .append("\n").append(elegido.optInt("bytes")).append(" bytes")
                            .append(" · SSIM ")
                            .append(String.format(java.util.Locale.US, "%.4f",
                                    elegido.optDouble("ssim")))
                            .append(" · MS-SSIM ")
                            .append(String.format(java.util.Locale.US, "%.4f",
                                    elegido.optDouble("msSsim")))
                            .append("\nVMAF estimado ")
                            .append(String.format(java.util.Locale.US, "%.1f",
                                    elegido.optDouble("vmafEstimado")))
                            .append(" · ").append(elegido.optInt("fps")).append(" FPS")
                            .append(" · resolución interna ")
                            .append(elegido.optInt("resolucionInterna")).append(" px");
                }
            } catch (RuntimeException ignored) {
            }
        } else {
            texto.append("\n\nTodavía no hay informes. Crea un pack animado para "
                    + "generar el primero.");
        }
        estado.setText(texto.toString());
        estado.setTextSize(9);
        estado.setTextColor(TEXT);
        estado.setPadding(0, dp(8), 0, dp(8));
        panel.addView(estado);

        TextView etiqueta = new TextView(this);
        etiqueta.setText("OBJETIVO AUTOMÁTICO");
        etiqueta.setTextSize(9);
        etiqueta.setTextColor(MUTED);
        panel.addView(etiqueta);

        for (final int kb : WebpOptimizer.OBJETIVOS_KB) {
            Button objetivo = action(kb + " KB · máxima calidad bajo el límite",
                    false, kb == ajustes.objetivoKb ? ACCENT : STROKE,
                    kb == ajustes.objetivoKb ? ACCENT : TEXT);
            objetivo.setTextSize(9);
            objetivo.setOnClickListener(v -> {
                ajustes.automatico = true;
                ajustes.objetivoKb = kb;
                WebpOptimizer.guardarAjustes(this, ajustes);
                dialog.dismiss();
                uiToast( "Objetivo " + kb + " KB guardado",
                        Toast.LENGTH_SHORT).show();
            });
            panel.addView(objetivo, lpMatchWrapTop(dp(4)));
        }

        Button personalizado = action("PERSONALIZADO · INDICAR KB Y CALIDAD",
                false, AMBER, AMBER);
        personalizado.setOnClickListener(v -> {
            dialog.dismiss();
            showWebpOptimizerCustom();
        });
        panel.addView(personalizado, lpMatchWrapTop(dp(8)));

        Button verInforme = action("VER INFORME COMPARATIVO COMPLETO", false,
                GREEN, GREEN);
        verInforme.setOnClickListener(v -> {
            dialog.dismiss();
            showWebpOptimizerReport();
        });
        panel.addView(verInforme, lpMatchWrapTop(dp(6)));

        Button cerrar = action("CERRAR", false, STROKE, TEXT);
        cerrar.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cerrar, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void showWebpOptimizerCustom() {
        final WebpOptimizer.Ajustes actual = WebpOptimizer.leerAjustes(this);
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("OBJETIVO PERSONALIZADO");
        title.setTextSize(13);
        title.setTextColor(AMBER);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);

        TextView ayuda = new TextView(this);
        ayuda.setText("Tamaño máximo en KB (entre 100 y 499) y calidad mínima SSIM "
                + "(entre 0.50 y 0.99). Un objetivo más bajo activa más niveles del "
                + "optimizador; el informe dirá cuál se usó.");
        ayuda.setTextSize(9);
        ayuda.setTextColor(MUTED);
        ayuda.setPadding(0, dp(6), 0, dp(8));
        panel.addView(ayuda);

        final EditText kb = new EditText(this);
        kb.setHint("KB (por ejemplo 280)");
        kb.setText(String.valueOf(actual.objetivoKb));
        kb.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        panel.addView(kb, lpMatchWrapTop(dp(4)));

        final EditText calidad = new EditText(this);
        calidad.setHint("Calidad mínima SSIM (por ejemplo 0.90)");
        calidad.setText(String.format(java.util.Locale.US, "%.2f", actual.calidadMinima));
        calidad.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        panel.addView(calidad, lpMatchWrapTop(dp(4)));

        Button guardar = action("GUARDAR MODO PERSONALIZADO", true, AMBER,
                contrastText(AMBER));
        guardar.setOnClickListener(v -> {
            int valorKb;
            double valorCalidad;
            try {
                valorKb = Integer.parseInt(kb.getText().toString().trim());
                valorCalidad = Double.parseDouble(calidad.getText().toString().trim());
            } catch (RuntimeException e) {
                uiToast( "Escribe un número y una calidad válidos",
                        Toast.LENGTH_LONG).show();
                return;
            }
            if (valorKb < 100 || valorKb > 499) {
                uiToast( "El objetivo debe estar entre 100 y 499 KB",
                        Toast.LENGTH_LONG).show();
                return;
            }
            if (valorCalidad < 0.50 || valorCalidad > 0.99) {
                uiToast( "La calidad debe estar entre 0.50 y 0.99",
                        Toast.LENGTH_LONG).show();
                return;
            }
            WebpOptimizer.Ajustes nuevos = new WebpOptimizer.Ajustes();
            nuevos.automatico = false;
            nuevos.objetivoKb = valorKb;
            nuevos.calidadMinima = valorCalidad;
            WebpOptimizer.guardarAjustes(this, nuevos);
            dialog.dismiss();
            uiToast( "Optimizador personalizado: " + valorKb + " KB · SSIM "
                    + String.format(java.util.Locale.US, "%.2f", valorCalidad),
                    Toast.LENGTH_LONG).show();
        });
        panel.addView(guardar, lpMatchWrapTop(dp(8)));

        Button volver = action("VOLVER", false, STROKE, TEXT);
        volver.setOnClickListener(v -> {
            dialog.dismiss();
            showWebpOptimizerDialog();
        });
        panel.addView(volver, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void showWebpOptimizerReport() {
        org.json.JSONObject informe = WebpOptimizer.ultimoInforme(this);
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("INFORME COMPARATIVO 9.3");
        title.setTextSize(13);
        title.setTextColor(GREEN);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);
        TextView cuerpo = new TextView(this);
        cuerpo.setTextSize(8);
        cuerpo.setTextColor(TEXT);
        cuerpo.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        String textoInforme;
        try {
            textoInforme = informe == null
                    ? "Todavía no hay ningún informe. Crea un pack animado con el "
                    + "optimizador activo y vuelve a abrir esta pantalla."
                    : informe.toString(2);
        } catch (Exception e) {
            textoInforme = "El informe guardado no se pudo leer.";
        }
        cuerpo.setText(textoInforme);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(cuerpo);
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(360)));
        Button cerrar = action("CERRAR", false, STROKE, TEXT);
        cerrar.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cerrar, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    /**
     * Selector de destinatarios real. Nunca preselecciona el chat propio ni
     * envía sin una elección explícita: muestra contactos individuales,
     * conversaciones y grupos, permite buscar y exige pulsar ENVIAR.
     */
    private void pintarDestinosMulti(final LinearLayout list,
                                    final java.util.List<SoundStickerSendFlow.Destino> lista,
                                    final EditText buscar,
                                    final java.util.LinkedHashMap<String,
                                            SoundStickerSendFlow.Destino> seleccion,
                                    final TextView resumen) {
        list.removeAllViews();
        java.util.List<SoundStickerSendFlow.Destino> visibles =
                SoundStickerSendFlow.filtrarDestinos(lista, buscar.getText().toString());
        if (visibles.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("No hay chats ni grupos que coincidan.");
            none.setTextSize(9);
            none.setTextColor(RED);
            none.setPadding(0, dp(8), 0, dp(8));
            list.addView(none);
        } else {
            pintarSeccionDestinos(list, visibles, false, seleccion, resumen);
            pintarSeccionDestinos(list, visibles, true, seleccion, resumen);
        }
        actualizarResumenSeleccion(seleccion, resumen);
    }

    private void pintarSeccionDestinos(final LinearLayout list,
                                       final java.util.List<SoundStickerSendFlow.Destino> visibles,
                                       final boolean grupos,
                                       final java.util.LinkedHashMap<String,
                                               SoundStickerSendFlow.Destino> seleccion,
                                       final TextView resumen) {
        java.util.List<SoundStickerSendFlow.Destino> seccion = new java.util.ArrayList<>();
        for (SoundStickerSendFlow.Destino destino : visibles) {
            if (destino.getEsGrupo() == grupos) seccion.add(destino);
        }
        if (seccion.isEmpty()) return;
        TextView cabecera = new TextView(this);
        cabecera.setText((grupos ? "GRUPOS" : "CONTACTOS") + " · " + seccion.size());
        cabecera.setTextSize(9);
        cabecera.setLetterSpacing(0.08f);
        cabecera.setTextColor(grupos ? AMBER : ACCENT);
        cabecera.setPadding(0, dp(8), 0, dp(2));
        list.addView(cabecera);
        for (final SoundStickerSendFlow.Destino destino : seccion) {
            final CheckBox fila = new CheckBox(this);
            fila.setText(destino.getNombre() + "\n" + destino.getJid()
                    + (destino.getEsPropio()
                    ? "\n(tu propio chat)" : ""));
            fila.setTextSize(9);
            fila.setTextColor(TEXT);
            fila.setButtonTintList(android.content.res.ColorStateList.valueOf(
                    grupos ? AMBER : ACCENT));
            fila.setChecked(seleccion.containsKey(destino.getJid()));
            fila.setOnCheckedChangeListener((button, marcado) -> {
                if (marcado) seleccion.put(destino.getJid(), destino);
                else seleccion.remove(destino.getJid());
                actualizarResumenSeleccion(seleccion, resumen);
            });
            list.addView(fila, lpMatchWrapTop(dp(1)));
        }
    }

    private void actualizarResumenSeleccion(
            final java.util.LinkedHashMap<String, SoundStickerSendFlow.Destino> seleccion,
            final TextView resumen) {
        if (seleccion.isEmpty()) {
            resumen.setText("SELECCIONADOS: 0");
            return;
        }
        StringBuilder texto = new StringBuilder("SELECCIONADOS: ")
                .append(seleccion.size());
        int mostrados = 0;
        for (SoundStickerSendFlow.Destino destino : seleccion.values()) {
            if (mostrados >= 6) {
                texto.append("\n… y ").append(seleccion.size() - 6).append(" más");
                break;
            }
            texto.append("\n· ")
                    .append(destino.getEsGrupo() ? "GRUPO " : "CHAT ")
                    .append(destino.getNombre());
            mostrados++;
        }
        resumen.setText(texto.toString());
    }

    private void showDestinosWhatsApp(final StickerPackBuilder.Pack pack,
                                      final SoundStickerWriter.SoundSticker sound,
                                      final File media,
                                      final java.util.List<SoundStickerSendFlow.Destino> lista) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("ELEGIR DESTINATARIOS");
        title.setTextSize(13);
        title.setTextColor(ACCENT);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);
        TextView note = new TextView(this);
        note.setText("Marca todos los contactos y grupos que quieras: se envía el mismo "
                + "sticker a cada uno, sin volver a crearlo. Puedes combinar contactos "
                + "y grupos y buscar por nombre, número o JID.\n\n"
                + "El envío es en serie, respeta el ritmo de WhatsApp y muestra un "
                + "resultado por destinatario. Un fallo en uno no detiene a los demás.\n\n"
                + "AUDIO INTEGRADO (BAILEYS, PREDETERMINADO): un solo "
                + "audioStickerMessage por sticker, con el Ogg completo y su "
                + "duración. La reproducción la decide el cliente de WhatsApp.\n\n"
                + "Desmarcado: sticker + nota de voz (separado), como alternativa.");
        note.setTextSize(9);
        note.setTextColor(MUTED);
        note.setPadding(0, dp(6), 0, dp(6));
        panel.addView(note);

        final CheckBox modoNativo = new CheckBox(this);
        modoNativo.setText("Audio integrado en el sticker (Baileys)");
        modoNativo.setTextSize(9);
        modoNativo.setTextColor(TEXT);
        modoNativo.setChecked(ExperimentalAudio.INSTANCE.activo(this));
        modoNativo.setOnCheckedChangeListener((button, checked) -> {
            try {
                ExperimentalAudio.INSTANCE.guardar(this, checked);
            } catch (RuntimeException e) {
                uiToast("No se pudo guardar la preferencia experimental",
                        Toast.LENGTH_SHORT).show();
            }
        });
        panel.addView(modoNativo, lpMatchWrapTop(dp(4)));

        final EditText buscar = new EditText(this);
        buscar.setHint("Buscar contactos o grupos…");
        buscar.setTextSize(10);
        buscar.setSingleLine(true);
        panel.addView(buscar, lpMatchWrapTop(dp(2)));

        final TextView resumen = new TextView(this);
        resumen.setText("SELECCIONADOS: 0");
        resumen.setTextSize(10);
        resumen.setTextColor(AMBER);
        resumen.setPadding(0, dp(6), 0, dp(4));
        panel.addView(resumen);

        final java.util.LinkedHashMap<String, SoundStickerSendFlow.Destino> seleccion =
                new java.util.LinkedHashMap<>();
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(330));
        scrollLp.topMargin = dp(2);
        panel.addView(scroll, scrollLp);

        pintarDestinosMulti(list, lista, buscar, seleccion, resumen);

        buscar.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                pintarDestinosMulti(list, lista, buscar, seleccion, resumen);
            }
        });

        Button desmarcar = action("DESELECCIONAR TODOS", false, STROKE, TEXT);
        desmarcar.setOnClickListener(v -> {
            seleccion.clear();
            pintarDestinosMulti(list, lista, buscar, seleccion, resumen);
        });
        panel.addView(desmarcar, lpMatchWrapTop(dp(6)));

        Button enviar = action("ENVIAR A SELECCIONADOS", true,
                GREEN, contrastText(GREEN));
        enviar.setOnClickListener(v -> {
            if (seleccion.isEmpty()) {
                uiToast("Marca al menos un contacto o grupo.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            dialog.dismiss();
            // Si la casilla no está disponible se respeta el modo persistido;
            // el flujo principal es nativo desde esta versión.
            boolean nativo = ExperimentalAudio.INSTANCE.activo(this);
            try {
                nativo = modoNativo.isChecked();
            } catch (RuntimeException ignored) {
            }
            java.util.List<SoundStickerSendFlow.Destino> destinos =
                    new java.util.ArrayList<>(seleccion.values());
            pedirNombresYEnviar(pack, sound, media, destinos,
                    nativo ? "nativo" : "separado");
        });
        panel.addView(enviar, lpMatchWrapTop(dp(8)));

        Button compartir = action("COMPARTIR CON EL SELECTOR DE WHATSAPP (SIN AUDIO)",
                false, STROKE, TEXT);
        compartir.setOnClickListener(v -> {
            dialog.dismiss();
            if (sound != null && sound.webp != null && sound.webp.isFile()) {
                try {
                    Intent intent = WhatsAppIntegrationManager.buildSingleFileIntent(
                            MainActivity.this, sound.webp, "image/webp");
                    WhatsAppIntegrationManager.share(MainActivity.this, intent,
                            "Compartir sticker con WhatsApp");
                } catch (RuntimeException e) {
                    showEnvioError("No se pudo preparar el archivo para WhatsApp: "
                            + e.getMessage());
                }
            } else if (pack != null && pack.stickers != null && !pack.stickers.isEmpty()) {
                WhatsAppIntegrationManager.shareWebps(
                        MainActivity.this, pack, new java.util.ArrayList<>(pack.stickers));
            } else {
                showEnvioError("No hay un WebP preparado para compartir.");
            }
        });
        panel.addView(compartir, lpMatchWrapTop(dp(5)));

        Button cancel = action("CANCELAR", false, STROKE, TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancel, lpMatchWrapTop(dp(5)));
        showDialogWindow(dialog, panel);
    }

    /**
     * Pares WebP+Ogg validados que quedaron guardados junto al pack, en orden
     * numérico. El envío por lote usa esta lista para mandar exactamente un
     * `audioStickerMessage` por par, sin volver a cortar el vídeo.
     */
    private java.util.List<File> paresSoundDelPack(StickerPackBuilder.Pack pack) {
        java.util.List<File> webps = new java.util.ArrayList<>();
        if (pack == null) return webps;
        File dir = StickerPackBuilder.dir(this, pack.id);
        File[] archivos = dir.listFiles();
        if (archivos == null) return webps;
        for (File archivo : archivos) {
            String nombre = archivo.getName();
            if (!nombre.startsWith("sound_sticker_") || !nombre.endsWith(".webp")) continue;
            File ogg = new File(dir, nombre.substring(0, nombre.length() - 5) + ".ogg");
            // No basta con que existan: un par con hash ajeno, audio roto o
            // duración distinta llegaba mudo. Solo cuentan pares íntegros.
            if (SoundStickerWriter.validarPar(archivo, ogg) == null) {
                webps.add(archivo);
            }
        }
        webps.sort((a, b) -> {
            int na = numeroDePar(a.getName());
            int nb = numeroDePar(b.getName());
            if (na != nb) return Integer.compare(na, nb);
            return a.getName().compareTo(b.getName());
        });
        return webps;
    }

    private static int numeroDePar(String nombre) {
        int inicio = nombre.indexOf("sound_sticker_");
        if (inicio < 0) return Integer.MAX_VALUE;
        inicio += "sound_sticker_".length();
        int fin = nombre.indexOf('.', inicio);
        if (fin <= inicio) return Integer.MAX_VALUE;
        try {
            return Integer.parseInt(nombre.substring(inicio, fin));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    /**
     * Pide el nombre visible de cada sticker antes de enviarlo. El nombre se
     * escribe en el EXIF 0x5741 de su propio WebP (lo único que lee WhatsApp
     * para mostrar la información) y se guarda en el pack para reenvíos. Los
     * nombres internos de archivo no cambian: siguen siendo únicos.
     */
    private void pedirNombresYEnviar(final StickerPackBuilder.Pack pack,
                                     final SoundStickerWriter.SoundSticker sound,
                                     final File media,
                                     final java.util.List<SoundStickerSendFlow.Destino> destinos,
                                     final String modo) {
        final java.util.List<File> pares = paresSoundDelPack(pack);
        if (!pares.isEmpty() && pack.stickers != null && !pack.stickers.isEmpty()
                && pares.size() != pack.stickers.size()) {
            showEnvioError("El pack tiene " + pack.stickers.size()
                    + " stickers pero solo " + pares.size()
                    + " pares con audio íntegro. Vuelve a crear el pack con "
                    + "audio; no se enviará ningún sticker sin su audio.");
            return;
        }
        final java.util.List<File> objetivos = new java.util.ArrayList<>();
        final java.util.List<Integer> indices = new java.util.ArrayList<>();
        if (!pares.isEmpty()) {
            for (File par : pares) {
                objetivos.add(par);
                int idx = numeroDePar(par.getName()) - 1;
                indices.add(idx >= 0 ? idx : objetivos.size() - 1);
            }
        } else if (pack != null && pack.stickers != null) {
            // Stickers estáticos o animados sin audio: el nombre se escribe
            // también en su propio WebP, no en el nombre del archivo.
            File dir = StickerPackBuilder.dir(this, pack.id);
            for (int i = 0; i < pack.stickers.size(); i++) {
                File archivo = new File(dir, pack.stickers.get(i).fileName);
                if (archivo.isFile()
                        && archivo.getName().toLowerCase(java.util.Locale.ROOT)
                        .endsWith(".webp")) {
                    objetivos.add(archivo);
                    indices.add(i);
                }
            }
        }
        final int total = Math.max(pack.stickers == null ? 0 : pack.stickers.size(),
                objetivos.size());
        if (total <= 0) {
            lanzarEnvioAutomatico(pack, sound, media, destinos, modo);
            return;
        }
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = dialogPanel();
        TextView title = new TextView(this);
        title.setText("NOMBRE DEL STICKER");
        title.setTextSize(13);
        title.setTextColor(ACCENT);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);

        TextView note = new TextView(this);
        note.setText("Escribe el nombre que verás en WhatsApp al abrir la información "
                + "del sticker. No se añaden duraciones, nombres de archivo ni marcas: "
                + "solo el nombre que escribas.\n\n"
                + "Cada sticker conserva su propio nombre y se envía a todos los "
                + "destinatarios seleccionados.");
        note.setTextSize(9);
        note.setTextColor(MUTED);
        note.setPadding(0, dp(6), 0, dp(6));
        panel.addView(note);

        final EditText todos = new EditText(this);
        todos.setHint("Nombre para todos (opcional)");
        todos.setSingleLine(true);
        todos.setTextSize(10);
        if (total == 1 && pack.stickerNames.size() == 1) {
            todos.setText(pack.stickerNames.get(0));
        }
        panel.addView(todos, lpMatchWrapTop(dp(2)));

        final java.util.List<EditText> campos = new java.util.ArrayList<>();
        ScrollView scroll = new ScrollView(this);
        LinearLayout lista = new LinearLayout(this);
        lista.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(lista);
        for (int i = 0; i < total; i++) {
            EditText campo = new EditText(this);
            campo.setSingleLine(true);
            campo.setTextSize(9);
            campo.setHint("Sticker " + (i + 1) + " · nombre");
            String previo = i < pack.stickerNames.size() ? pack.stickerNames.get(i) : "";
            if (previo == null || previo.trim().isEmpty()) {
                previo = "";
            }
            campo.setText(previo);
            campos.add(campo);
            lista.addView(campo, lpMatchWrapTop(dp(2)));
        }
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(230)));

        final TextView error = new TextView(this);
        error.setTextSize(9);
        error.setTextColor(RED);
        error.setPadding(0, dp(4), 0, 0);
        panel.addView(error);

        // Nombres aleatorios aplicados en este diálogo, por índice: al
        // pulsar de nuevo se regeneran solo esos; un nombre escrito o
        // editado por la persona se respeta como personalizado.
        final java.util.Map<Integer, String> aleatoriosAplicados =
                new java.util.HashMap<>();

        Button guardar = action("GUARDAR NOMBRE Y ENVIAR", true,
                GREEN, contrastText(GREEN));
        guardar.setOnClickListener(v -> {
            String comun = SoundStickerWriter.limpiarNombre(todos.getText().toString());
            java.util.List<String> nombres = new java.util.ArrayList<>();
            for (int i = 0; i < total; i++) {
                // El nombre propio (personalizado o aleatorio) manda; el
                // «Nombre para todos» solo rellena los que queden vacíos.
                String nombre = SoundStickerWriter.limpiarNombre(
                        campos.get(i).getText().toString());
                if (nombre.isEmpty()) nombre = comun;
                if (nombre.isEmpty()) {
                    error.setText("Escribe un nombre para el sticker " + (i + 1) + ".");
                    campos.get(i).requestFocus();
                    return;
                }
                nombres.add(nombre);
            }
            try {
                for (int i = 0; i < objetivos.size(); i++) {
                    int indice = indices.get(i);
                    String nombre = indice >= 0 && indice < nombres.size()
                            ? nombres.get(indice) : nombres.get(0);
                    SoundStickerWriter.aplicarNombre(objetivos.get(i), nombre,
                            SoundStickerWriter.AUTOR_VISIBLE, pack.id);
                }
                if (sound != null && sound.webp != null && sound.webp.isFile()) {
                    SoundStickerWriter.aplicarNombre(sound.webp, nombres.get(0),
                            SoundStickerWriter.AUTOR_VISIBLE, pack.id);
                }
            } catch (Exception e) {
                error.setText("No se pudo escribir el nombre en el sticker: "
                        + (e.getMessage() == null ? e.getClass().getSimpleName()
                        : e.getMessage()));
                return;
            }
            pack.stickerNames.clear();
            pack.stickerNames.addAll(nombres);
            boolean mismo = true;
            for (int i = 0; i < nombres.size(); i++) {
                if (i < pack.stickers.size()) {
                    pack.stickers.get(i).accessibility = nombres.get(i);
                }
                if (!nombres.get(i).equals(nombres.get(0))) mismo = false;
            }
            if (mismo) pack.name = nombres.get(0);
            StickerPackBuilder.save(this, pack);
            dialog.dismiss();
            lanzarEnvioAutomatico(pack, sound, media, destinos, modo);
        });
        panel.addView(guardar, lpMatchWrapTop(dp(8)));

        Button aleatorio = action("NOMBRE ALEATORIO", false, ACCENT, ACCENT);
        aleatorio.setOnClickListener(v -> {
            java.util.List<String> actuales = new java.util.ArrayList<>();
            for (EditText campo : campos) actuales.add(campo.getText().toString());
            kotlin.Pair<java.util.List<String>, java.util.Map<Integer, String>> resultado =
                    NombresAleatorios.INSTANCE.aplicar(actuales, aleatoriosAplicados,
                            todos.getText().toString(),
                            kotlin.random.Random.Default);
            if (resultado.getFirst().equals(actuales)) {
                error.setText("Ya hay nombre para todos o personalizado en cada "
                        + "sticker; borra el que quieras regenerar.");
                return;
            }
            aleatoriosAplicados.clear();
            aleatoriosAplicados.putAll(resultado.getSecond());
            for (int i = 0; i < campos.size(); i++) {
                campos.get(i).setText(resultado.getFirst().get(i));
            }
            error.setText("");
        });
        panel.addView(aleatorio, lpMatchWrapTop(dp(6)));

        Button cancelar = action("CANCELAR", false, STROKE, TEXT);
        cancelar.setOnClickListener(v -> dialog.dismiss());
        panel.addView(cancelar, lpMatchWrapTop(dp(6)));
        showDialogWindow(dialog, panel);
    }

    private void lanzarEnvioAutomatico(final StickerPackBuilder.Pack pack,
                                       final SoundStickerWriter.SoundSticker sound,
                                       final File media,
                                       final java.util.List<SoundStickerSendFlow.Destino> destinos,
                                       final String modo) {
        if (destinos == null || destinos.isEmpty()) {
            showEnvioError("No hay destinatarios seleccionados.");
            return;
        }
        ultimoPackEnvio = pack;
        ultimoSoundEnvio = sound;
        ultimoMediaEnvio = media;
        final int cantidad = pack.stickers == null ? 0 : pack.stickers.size();
        final File video = resolverMedioConAudio(pack, media);
        final File resultado = SoundStickerSendFlow.archivoResultado(this, "envio");
        final int segundos = Math.max(1, Math.min(30,
                pack.segmentSeconds > 0 ? pack.segmentSeconds : motionSegmentSeconds));
        final String sello = String.valueOf(System.currentTimeMillis());

        // La selección viaja como JSON: un JID por destinatario, sin duplicar.
        File destinosArchivo = new File(getCacheDir(), "destinos_envio_" + sello + ".json");
        File nombresArchivo = null;
        try {
            org.json.JSONArray arreglo = new org.json.JSONArray();
            java.util.LinkedHashSet<String> vistos = new java.util.LinkedHashSet<>();
            for (SoundStickerSendFlow.Destino destino : destinos) {
                if (destino == null || !vistos.add(destino.getJid())) continue;
                org.json.JSONObject item = new org.json.JSONObject();
                item.put("jid", destino.getJid());
                item.put("nombre", destino.getNombre());
                item.put("tipo", destino.getTipo());
                arreglo.put(item);
            }
            escribirTexto(destinosArchivo, arreglo.toString());
            if (!pack.stickerNames.isEmpty()) {
                nombresArchivo = new File(getCacheDir(), "nombres_envio_" + sello + ".json");
                org.json.JSONArray nombres = new org.json.JSONArray();
                for (String nombre : pack.stickerNames) nombres.put(nombre);
                escribirTexto(nombresArchivo, nombres.toString());
            }
        } catch (Exception e) {
            showEnvioError("No se pudo preparar la lista de destinatarios: "
                    + (e.getMessage() == null ? e.getClass().getSimpleName()
                    : e.getMessage()));
            return;
        }

        String guion;
        java.util.List<File> paresValidados = paresSoundDelPack(pack);
        if (!paresValidados.isEmpty() && cantidad > 0
                && paresValidados.size() != cantidad) {
            showEnvioError("El pack tiene " + cantidad + " stickers pero solo "
                    + paresValidados.size() + " pares con audio íntegro. "
                    + "Vuelve a crear el pack con audio; no se enviará "
                    + "ningún sticker sin su audio.");
            return;
        }
        if (!paresValidados.isEmpty()) {
            guion = SoundStickerSendFlow.INSTANCE.guionSeleccionPares(
                    destinosArchivo, StickerPackBuilder.dir(this, pack.id),
                    nombresArchivo, resultado, modo);
        } else if (sound != null && sound.webp != null && sound.webp.isFile()
                && sound.ogg != null && sound.ogg.isFile()) {
            guion = SoundStickerSendFlow.INSTANCE.guionSeleccionWebp(
                    destinosArchivo, sound.webp, sound.ogg, nombresArchivo, resultado, modo);
        } else if (sound != null && sound.webp != null && sound.webp.isFile()) {
            guion = SoundStickerSendFlow.INSTANCE.guionSeleccionWebp(
                    destinosArchivo, sound.webp, null, nombresArchivo, resultado, modo);
        } else if (cantidad > 0) {
            // Stickers estáticos o animados sin audio: cada WebP del pack se
            // envía tal cual, conservando su animación y su nombre.
            guion = SoundStickerSendFlow.INSTANCE.guionSeleccionWebp(
                    destinosArchivo, StickerPackBuilder.dir(this, pack.id), null,
                    nombresArchivo, resultado, modo);
        } else if (video != null) {
            File pares = new File(getCacheDir(), "envio_pares_" + sello);
            guion = SoundStickerSendFlow.INSTANCE.guionSeleccionDesdeVideo(
                    destinosArchivo, video, Math.max(1, Math.min(30, segundos)),
                    Math.max(1, cantidad), pares, nombresArchivo, resultado, modo);
        } else {
            showEnvioError("No se encontró un WebP o un vídeo para enviar este pack.");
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
                "envío a " + destinos.size() + " destinatario(s)");
        uiToast("Enviando a " + destinos.size() + " destinatario(s)…",
                Toast.LENGTH_SHORT).show();
        startActivity(intent);
    }

    private void escribirTexto(File archivo, String texto) throws java.io.IOException {
        try (java.io.FileOutputStream salida = new java.io.FileOutputStream(archivo)) {
            salida.write(texto.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                uiToast( "No hay selector de carpetas; guardado en Download/"
                        + "StickerWhatsApp/" + safeName, Toast.LENGTH_LONG).show();
            } catch (Exception fallback) {
                uiToast( "No se pudo guardar: " + fallback.getMessage(),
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
                    uiToast( "Guardado correctamente: " + source.getName()
                            + " (" + formatSize(copied) + ")", Toast.LENGTH_LONG).show();
                } else {
                    setStatus("ERROR AL GUARDAR\n" + failure);
                    uiToast( "No se pudo guardar: " + failure,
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
                        null, null,
                        new java.util.ArrayList<SoundStickerWriter.SoundSticker>());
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
                        null, null,
                        new java.util.ArrayList<SoundStickerWriter.SoundSticker>());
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

    /**
     * Espera el fin real de la creación (sin depender de un retardo fijo) y
     * escribe el informe de pares WebP+Ogg validados. Solo se usa en pruebas.
     */
    private void runAudioPackTestReport(final String durationsRequested) {
        new Thread(() -> {
            long deadline = System.currentTimeMillis() + 900_000L;
            ProgresoSticker progress = null;
            while (System.currentTimeMillis() < deadline) {
                progress = StickerProgress.INSTANCE.getActual();
                boolean done = progress != null
                        && (progress.getCompletado() || progress.getError() != null);
                if (done) break;
                try {
                    Thread.sleep(1500L);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
            StickerPackBuilder.Pack newest = null;
            for (StickerPackBuilder.Pack p : StickerPackBuilder.all(this)) {
                if (newest == null || p.createdAt > newest.createdAt) newest = p;
            }
            StringBuilder report = new StringBuilder("AUDIO PACK TEST\n")
                    .append("durations=").append(durationsRequested)
                    .append(" source_ms=").append(sourceDurationMs)
                    .append(" progress=")
                    .append(progress == null ? "null" : progress.getPorcentaje())
                    .append(" etapa=")
                    .append(progress == null ? "null" : progress.getEtapa())
                    .append(" completado=")
                    .append(progress != null && progress.getCompletado())
                    .append(" error=")
                    .append(progress == null ? "null" : progress.getError())
                    .append("\n");
            if (newest != null) {
                report.append("pack=").append(newest.name)
                        .append(" animated=").append(newest.animated)
                        .append(" stickers=").append(newest.stickers.size())
                        .append("\n");
                File dir = StickerPackBuilder.dir(this, newest.id);
                for (StickerPackBuilder.StickerFile sticker : newest.stickers) {
                    File file = new File(dir, sticker.fileName);
                    report.append(sticker.fileName).append(" exists=")
                            .append(file.isFile()).append(" bytes=")
                            .append(file.length()).append("\n");
                }
                // Verificación individual de cada par REAL guardado junto al
                // pack: etapa GENERADO, AUDIO_VALIDO e INTEGRADO (hash EXIF).
                java.util.List<File> pares = paresSoundDelPack(newest);
                report.append("pares_validados=").append(pares.size())
                        .append("/").append(newest.stickers.size()).append("\n");
                for (int i = 0; i < pares.size(); i++) {
                    File webp = pares.get(i);
                    File ogg = new File(webp.getAbsolutePath()
                            .replaceAll("\\.webp$", ".ogg"));
                    AudioProbe.Info info = AudioProbe.inspeccionar(ogg);
                    OggOpusValidator.Result oggValido = OggOpusValidator.validar(ogg);
                    long durWebp = SoundStickerWriter.duracionMs(webp);
                    String declarado = SoundStickerWriter.sha256Declarado(webp);
                    String real = null;
                    if (ogg.isFile()) {
                        try {
                            real = SoundStickerWriter.sha256Base64(ogg);
                        } catch (Exception ignored) {
                        }
                    }
                    boolean animado = SoundStickerWriter.esAnimado(webp);
                    boolean hashOk = real != null && real.equals(declarado);
                    boolean recorre = AudioProbe.recorreCompleto(ogg, durWebp);
                    boolean integrado = animado && hashOk && oggValido.valido
                            && "audio/opus".equals(info.codec)
                            && info.sampleRate == 48_000 && info.channels == 1
                            && recorre;
                    report.append("sticker_").append(i + 1)
                            .append(" archivo=").append(webp.getName())
                            .append(" GENERADO=").append(webp.isFile() && ogg.isFile())
                            .append(" AUDIO_VALIDO=").append(oggValido.valido)
                            .append(" motivo=").append(oggValido.motivo)
                            .append(" codec=").append(info.codec)
                            .append(" sr=").append(info.sampleRate)
                            .append(" canales=").append(info.channels)
                            .append(" paquetes=").append(oggValido.packets)
                            .append(" paginas=").append(oggValido.pages)
                            .append(" eos=").append(oggValido.eos)
                            .append(" dur_audio_ms=").append(info.durationMs)
                            .append(" dur_webp_ms=").append(durWebp)
                            .append(" recorre=").append(recorre)
                            .append(" animado=").append(animado)
                            .append(" INTEGRADO_EXIF=").append(hashOk)
                            .append(" estado=").append(integrado
                                    ? "LISTO_PARA_ENVIAR" : "SIN_AUDIO_VALIDO")
                            .append("\n");
                }
            }
            writeTestReport("audio_pack_test.txt", report.toString());
        }, "audio-pack-report").start();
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                uiToast( "Crea un pack primero", Toast.LENGTH_LONG).show();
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
                uiToast( "Crea un pack primero", Toast.LENGTH_LONG).show();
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
            uiToast( "No hay stickers para exportar", Toast.LENGTH_LONG).show();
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Generando el archivo con fecha actual y contador propio…");
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(8), 0, dp(6));
        panel.addView(hint);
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
                                media, mediaName, sound == null
                                        ? new java.util.ArrayList<SoundStickerWriter.SoundSticker>()
                                        : java.util.Collections.singletonList(sound));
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
                    uiToast( "No se pudo exportar: " + failure,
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
            uiToast( "No hay archivos en el Centro de archivos",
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                uiToast( "Selecciona al menos un archivo",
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
        name.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                uiToast( text, Toast.LENGTH_LONG).show();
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
            title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                uiToast( "Selecciona al menos un archivo",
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
                uiToast( "Selecciona al menos un archivo",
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
        name.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                uiToast( "Restauración: " + result.summary(),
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                uiToast( "Eliminación: " + result.summary(),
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                    uiToast( "Papelera vaciada: " + result.summary(),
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
        name.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Incluye stk.json, manifest.json, stickers y audio…");
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(8), 0, dp(6));
        panel.addView(hint);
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
                    uiToast( "No se pudo crear STK: " + failure,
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
    /**
     * Detección al abrir de la API oficial de stickers con audio: si
     * WhatsApp la libera y la señal aparece, se avisa una vez y la opción
     * de pack con audio deja de decir «próximamente, esperando API».
     */
    private void comprobarApiAudioWhatsApp() {
        new Thread(() -> {
            boolean novedad = WhatsAppAudioApiDetector
                    .comprobarAlAbrir(this);
            if (!novedad) return;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                uiToast("WhatsApp ya ofrece la API de stickers con audio: "
                        + "la opción «AÑADIR PACK ANIMADO A WHATSAPP "
                        + "(CON AUDIO)» ya está habilitada.",
                        Toast.LENGTH_LONG).show();
            });
        }, "detectar-api-audio-whatsapp").start();
    }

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
            uiToast( "No hay un pack animado para añadir",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final java.util.List<String> packages = whatsAppPackages();
        if (packages.isEmpty()) {
            uiToast( "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        boolean apiAudio = WhatsAppAudioApiDetector.disponible(this);
        explanation += "\n\nAUDIO EN PACK (API OFICIAL)\n"
                + (apiAudio
                ? "WhatsApp ya ofrece la API de stickers con audio en este "
                + "dispositivo: puedes añadir el pack con su audio por la "
                + "ruta oficial."
                : AudioStickerProviderAdapter.Registry.current(this)
                .unavailableReason(this)
                + " Mientras tanto, la opción se marca «(próximamente, "
                + "esperando API)» y el audio se envía con Baileys.");
        body.setText(explanation);
        body.setTextSize(9);
        body.setTextColor(TEXT);
        body.setPadding(0, dp(8), 0, dp(8));
        panel.addView(body);

        if (apiAudio) {
            Button official = action(
                    "AÑADIR PACK CON AUDIO (API OFICIAL)", true,
                    GREEN, contrastText(GREEN));
            official.setOnClickListener(v -> {
                dialog.dismiss();
                AudioStickerProviderAdapter.Result r =
                        AudioStickerProviderAdapter.Registry.current(this)
                                .attachAudio(this, pack.id, "", null, 0, 0);
                uiToast(r.message, Toast.LENGTH_LONG).show();
                if (r.ok) {
                    pendingPackAnimated = true;
                    launchAddPack(pack, packages.get(0));
                }
            });
            panel.addView(official, lpMatchWrapTop(dp(6)));
        }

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
                            uiToast( "MP4 en Movies/SoundStickerStudio. "
                                    + "Abre WhatsApp → stickers → Crear y elige el vídeo.",
                                    Toast.LENGTH_LONG).show();
                            WhatsAppIntegrationManager.openWhatsApp(this);
                        } else {
                            uiToast( "No se pudo guardar el MP4: " + failure,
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
                    uiToast( "No se pudo crear el enlace: " + text,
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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

    /**
     * Reenvío del último sticker realmente creado y validado.
     *
     * No duplica ningún motor: la referencia persistente entrega el pack y
     * los archivos ya verificados; este método abre directamente el menú
     * completo de «Sticker con audio». Nunca declara un envío como
     * completado.
     */
    private void resendLastSticker() {
        if (preparacionEnCurso != null) return;
        // Diálogo inmediato: resolver el último sticker (cargar pack,
        // validar par) y preparar el menú ocurre en segundo plano, sin
        // congelar la interfaz al tocar el botón.
        final PreparacionMenu prep = mostrarPreparandoMenu(
                "Preparando el último sticker…");
        preparacionEnCurso = prep;
        new Thread(() -> {
            final LastStickerStore.Resuelto ultimo =
                    LastStickerStore.resolve(this);
            final File webp = ultimo == null ? null : ultimo.webp(this);
            runOnUiThread(() -> {
                if (prep.cancelado.get()) {
                    cerrarPreparacion(prep);
                    return;
                }
                if (ultimo == null || ultimo.pack == null
                        || ultimo.sticker == null || webp == null
                        || !webp.isFile() || webp.length() <= 0) {
                    cerrarPreparacion(prep);
                    uiToast("No hay ningún sticker válido para reenviar. Crea uno primero.",
                            Toast.LENGTH_LONG).show();
                    setStatus("SIN STICKER PARA REENVIAR\nCrea un sticker estático, animado "
                            + "o con audio. Cuando exista, REENVIAR ÚLTIMO STICKER abrirá "
                            + "el menú de Sticker con audio.");
                    return;
                }
                final boolean conAudio = ultimo.conAudio();
                final String tipo = conAudio
                        ? "ANIMADO CON AUDIO"
                        : (LastStickerStore.KIND_ANIMATED.equals(ultimo.kind)
                        ? "ANIMADO SIN AUDIO" : "ESTÁTICO SIN AUDIO");
                if (LastStickerStore.KIND_AUDIO.equals(ultimo.kind) && !conAudio) {
                    // Nunca degradar a una versión muda: si el par ya no existe,
                    // se informa y no se abre ningún menú de envío silencioso.
                    cerrarPreparacion(prep);
                    uiToast("El audio del último sticker ya no está disponible. "
                            + "No se enviará una versión sin sonido.",
                            Toast.LENGTH_LONG).show();
                    setStatus("AUDIO NO DISPONIBLE\nEl par WebP+Ogg del último "
                            + "sticker ya no existe. No se envía nada.");
                    return;
                }
                setStatus("REENVÍO PREPARADO\n" + ultimo.sticker.fileName
                        + " · " + tipo
                        + "\nAún no se ha enviado nada. Elige mecanismo y destinatario.");
                if (prep.mensaje != null) {
                    prep.mensaje.setText(
                            "Preparando el menú con los pares WebP+Ogg verificados…");
                }
                prepararMenuAsync(prep, ultimo.pack, ultimo.sound, ultimo.media);
            });
        }, "reenviar-ultimo-sticker").start();
    }

    private void sharePackToChat() {
        StickerPackBuilder.Pack last = StickerPackBuilder.lastPack(this);
        if (last != null) {
            new PackSendController(this).show(last);
            return;
        }
        if (selectedVideo == null) {
            uiToast( "Elige un vídeo o crea un pack primero",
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
            uiToast( text, Toast.LENGTH_LONG).show();
            return;
        }
        int already = WhatsAppStickerApi.queryWhitelist(this, pkg, pack.id);
        if (already == WhatsAppStickerApi.WHITELIST_ADDED) {
            uiToast( "Este pack ya está verificado en "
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
            uiToast( report.length() == 0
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
                uiToast( "image_data_version=" + version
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

        boolean apiAudioDisponible = adapter.isAvailable(this);
        Button nativeAudio = action(apiAudioDisponible
                        ? "C · STICKER CON AUDIO (API OFICIAL)"
                        : "C · STICKER SONORO NATIVO (NO DISPONIBLE) "
                        + "(próximamente, esperando API)",
                false, STROKE, MUTED);
        nativeAudio.setOnClickListener(v -> uiToast(
                apiAudioDisponible
                        ? "WhatsApp ya ofrece la API de stickers con audio: "
                        + "usa «AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO)»."
                        : adapter.unavailableReason(this),
                Toast.LENGTH_LONG).show());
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
                        FrameExtractor.extract(this, uri, count, 160, transformConfig());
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
                + " · mantén pulsada la miniatura para seleccionar y añadir.");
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
            uiToast( "Elige un vídeo primero", Toast.LENGTH_SHORT).show();
            return;
        }
        final long time;
        if (forVideo) {
            long end = fragmentEndMs > fragmentStartMs ? fragmentEndMs : sourceDurationMs;
            time = Math.max(fragmentStartMs, Math.min(Math.max(fragmentStartMs, end),
                    selectedFrameMs > 0 ? selectedFrameMs : fragmentStartMs));
        } else {
            if (frameIndex < 0 || frameIndex >= frames.size()) {
                uiToast( "Elige un fotograma primero", Toast.LENGTH_SHORT).show();
                return;
            }
            time = frames.get(frameIndex).timeMs;
        }
        final CropSettings initial = (forVideo
                ? (videoTrack.isEmpty() ? videoCrop : videoTrack.cropAt(time))
                : cropFotogramaEfectivo(time)).copy();
        final Dialog progress = new Dialog(this);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout loading = dialogPanel();
        TextView loadingTitle = new TextView(this);
        loadingTitle.setText("PREPARANDO ENCUADRE");
        loadingTitle.setTextSize(12);
        loadingTitle.setTextColor(GREEN);
        loadingTitle.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        loading.addView(loadingTitle);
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
                    uiToast( "No se pudo leer el fotograma: " + failure,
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
        title.setText(forVideo ? "CENTRAR VÍDEO · 512×512" : "CENTRAR IMAGEN · 512×512");
        title.setTextSize(13);
        title.setTextColor(GREEN);
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        panel.addView(title);
        TextView hint = new TextView(this);
        hint.setText("El cuadrado brillante marca el sticker 512×512 sobre el vídeo completo. "
                + "Arrastra para centrar y ajusta el zoom."
                + (forVideo ? "\nMueve la línea de tiempo y añade claves para seguir "
                + "el movimiento durante todo el vídeo." : ""));
        hint.setTextSize(9);
        hint.setTextColor(MUTED);
        hint.setPadding(0, dp(6), 0, dp(8));
        panel.addView(hint);

        final Bitmap[] current = {bitmap};
        final long[] currentTime = {Math.max(0, time)};
        final CropEditorView editor = new CropEditorView(this);
        editor.setFullFramePreview(true);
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

        // ---- Línea de tiempo y claves (solo vídeo) ----
        final TextView trackLabel = new TextView(this);
        trackLabel.setTextSize(9);
        trackLabel.setTextColor(ACCENT);
        trackLabel.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
        final android.widget.SeekBar timeline;
        final Runnable loadFrame;
        if (forVideo) {
            timeline = new android.widget.SeekBar(this);
            long duration = Math.max(1, sourceDurationMs);
            timeline.setMax(1000);
            timeline.setProgressTintList(ColorStateList.valueOf(AMBER));
            timeline.setThumbTintList(ColorStateList.valueOf(AMBER));

            loadFrame = () -> {
                final long target = currentTime[0];
                timeline.setEnabled(false);
                trackLabel.setText("CARGANDO " + formatTime(target) + "…");
                new Thread(() -> {
                    Bitmap next = null;
                    String failure = null;
                    try {
                        next = FrameExtractor.rawFrameAt(
                                MainActivity.this, selectedVideo, target, 1024);
                    } catch (Exception e) {
                        failure = e.getMessage() == null
                                ? e.getClass().getSimpleName() : e.getMessage();
                    }
                    final Bitmap loaded = next;
                    final String error = failure;
                    runOnUiThread(() -> {
                        timeline.setEnabled(true);
                        if (!dialog.isShowing()) {
                            if (loaded != null) loaded.recycle();
                            return;
                        }
                        if (loaded == null) {
                            trackLabel.setTextColor(AMBER);
                            trackLabel.setText("No se pudo leer el fotograma: " + error);
                            return;
                        }
                        CropSettings at = videoTrack.isEmpty()
                                ? videoCrop : videoTrack.cropAt(currentTime[0]);
                        editor.setCrop(at);
                        zoom.setProgress(Math.round((at.zoom - 1f) * 100f));
                        Bitmap old = current[0];
                        current[0] = loaded;
                        editor.setBitmap(loaded);
                        if (old != null && old != bitmap && !old.isRecycled()) {
                            old.recycle();
                        }
                        updateTrackLabel(trackLabel, currentTime[0]);
                    });
                }, "crop-timeline-frame").start();
            };

            timeline.setOnSeekBarChangeListener(
                    new android.widget.SeekBar.OnSeekBarChangeListener() {
                        @Override
                        public void onProgressChanged(android.widget.SeekBar seekBar,
                                                      int progress, boolean fromUser) {
                            if (!fromUser) return;
                            currentTime[0] = Math.max(0,
                                    sourceDurationMs * progress / 1000L);
                            trackLabel.setText("POSICIÓN " + formatTime(currentTime[0]));
                        }

                        @Override
                        public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
                        }

                        @Override
                        public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                            loadFrame.run();
                        }
                    });
            timeline.setProgress((int) Math.max(0, Math.min(1000,
                    currentTime[0] * 1000L / duration)));
            panel.addView(trackLabel, lpMatchWrapTop(dp(6)));
            panel.addView(timeline, lpMatchWrapTop(dp(2)));
            updateTrackLabel(trackLabel, currentTime[0]);

            LinearLayout keyRow = new LinearLayout(this);
            keyRow.setOrientation(LinearLayout.HORIZONTAL);
            Button addKey = action("+ CLAVE", false, AMBER, contrastText(AMBER));
            addKey.setOnClickListener(v -> {
                recordEdit();
                videoTrack.put(currentTime[0], editor.getCrop());
                updateTrackLabel(trackLabel, currentTime[0]);
                uiToast("Clave guardada en " + formatTime(currentTime[0]),
                        Toast.LENGTH_SHORT).show();
            });
            keyRow.addView(addKey, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Button removeKey = action("− CLAVE", false, STROKE, TEXT);
            removeKey.setOnClickListener(v -> {
                if (videoTrack.remove(currentTime[0])) {
                    recordEdit();
                    updateTrackLabel(trackLabel, currentTime[0]);
                } else {
                    uiToast("No hay clave en " + formatTime(currentTime[0]),
                            Toast.LENGTH_SHORT).show();
                }
            });
            LinearLayout.LayoutParams removeLp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            removeLp.leftMargin = dp(6);
            keyRow.addView(removeKey, removeLp);
            panel.addView(keyRow, lpMatchWrapTop(dp(6)));
        } else {
            timeline = null;
            loadFrame = null;
        }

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
            CropSettings value = editor.getCrop();
            dialog.dismiss();
            if (forVideo && !videoTrack.isEmpty()) {
                recordEdit();
                videoTrack.put(currentTime[0], value);
                videoCrop = value.copy();
                refreshAfterTracking();
                setStatus("SEGUIMIENTO APLICADO\n" + videoTrack.summary());
            } else {
                applyCrop(forVideo, time, value, false);
            }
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
            if (current[0] != null && !current[0].isRecycled()) current[0].recycle();
            if (bitmap != null && bitmap != current[0] && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
        });
        showDialogWindow(dialog, panel);
    }

    private void updateTrackLabel(TextView label, long timeMs) {
        if (label == null) return;
        label.setTextColor(ACCENT);
        label.setText("POSICIÓN " + formatTime(timeMs) + " · " + videoTrack.summary());
    }

    /** Refresca las vistas después de cambiar el seguimiento. */
    private void refreshAfterTracking() {
        if (entregCropGuide != null) {
            entregCropGuide.setVideoSize(entregVideoWidth, entregVideoHeight);
            entregCropGuide.setCrop(videoTrack.isEmpty()
                    ? videoCrop : videoTrack.cropAt(fragmentStartMs));
            entregCropGuide.setVisibility(View.VISIBLE);
        }
        entregPosterKey = null;
        updateEntregPlayer();
        updateEntregFramePreview();
        if (selectedFrameIndex >= 0 && selectedFrameIndex < frames.size()) {
            loadFramePreview(selectedFrameIndex);
        }
        refreshFrameThumbnails();
        updateUi();
    }

    /** Foto inmutable de la transformación para el motor de exportación. */
    private StickerTransformConfig transformConfig() {
        return new StickerTransformConfig(videoCrop, videoTrack, frameCrops);
    }

    /** Encuadre efectivo de un fotograma (propio o heredado del vídeo). */
    private CropSettings cropFotogramaEfectivo(long timeMs) {
        return transformConfig().cropFotogramaAt(timeMs);
    }

    private void applyCrop(boolean forVideo, long time, CropSettings crop, boolean all) {
        recordEdit();
        CropSettings value = crop.copy();
        if (all) {
            videoCrop = value.copy();
            if (videoTrack.isEmpty()) {
                for (FrameExtractor.Frame frame : frames) {
                    frameCrops.put(frame.timeMs, value.copy());
                }
            } else {
                // Con claves, cada fotograma hereda el encuadre del vídeo en
                // su instante; no se borra el seguimiento ni se aplica dos
                // veces la misma transformación.
                for (FrameExtractor.Frame frame : frames) {
                    frameCrops.put(frame.timeMs, videoTrack.cropAt(frame.timeMs));
                }
            }
        } else if (forVideo) {
            videoCrop = value.copy();
            // Un encuadre uniforme sustituye el seguimiento anterior: el vídeo
            // completo queda en ese centro/zoom.
            videoTrack.clear();
        } else {
            frameCrops.put(time, value.copy());
        }
        updateEntregFramePreview();
        // El centrado persiste en la vista previa principal al salir del
        // editor: guía visible con el encuadre guardado y póster regenerado.
        entregPosterKey = null;
        updateEntregPlayer();
        if (entregCropGuide != null) {
            entregCropGuide.setVideoSize(entregVideoWidth, entregVideoHeight);
            entregCropGuide.setCrop(transformConfig().cropVideoAt(fragmentStartMs));
            entregCropGuide.setVisibility(View.VISIBLE);
        }
        if (entregPoster != null && !entregPlaying) {
            entregPoster.setVisibility(View.VISIBLE);
        }
        if (selectedFrameIndex >= 0 && selectedFrameIndex < frames.size()) {
            loadFramePreview(selectedFrameIndex);
        }
        // Las miniaturas muestran el encuadre efectivo: al centrar solo el
        // vídeo también deben reflejarlo (modalidad B).
        refreshFrameThumbnails();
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
                            cropFotogramaEfectivo(time));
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
        title.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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
        addFrameMenuRow(parent, glyph, label, description, color, dialog, action, true);
    }

    private View addFrameMenuRow(LinearLayout parent, String glyph, String label,
                                 String description, int color, Dialog dialog,
                                 Runnable action, boolean enabled) {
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
        text.setTypeface(AppearanceStore.INSTANCE.fuenteActual(getApplicationContext()));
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

        row.setEnabled(enabled);
        row.setAlpha(enabled ? 1f : 0.35f);
        row.setOnClickListener(v -> {
            if (!enabled) return;
            dialog.dismiss();
            action.run();
        });
        return row;
    }

    private void removeFrame(int index) {
        if (index < 0 || index >= frames.size()) return;
        recordEdit();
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
            uiToast( "No hay imágenes seleccionadas", Toast.LENGTH_SHORT).show();
            return;
        }
        java.util.List<Integer> indices = new java.util.ArrayList<>(selectedFrames);
        indices.sort(java.util.Collections.reverseOrder());
        recordEdit();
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
            uiToast( "Imágenes eliminadas", Toast.LENGTH_SHORT).show();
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
                        cropFotogramaEfectivo(time));
                runOnUiThread(() -> {
                    if (time != selectedFrameMs) {
                        bitmap.recycle();
                        return;
                    }
                    if (selectedFrame512 != null) selectedFrame512.recycle();
                    selectedFrame512 = bitmap;
                    updateEntregFramePreview();
                });
            } catch (Exception ignored) {
            }
        }, "frame-512").start();
    }

    private void updateEntregFramePreview() {
        if (entregFrameLabel == null) return;
        if (selectedFrame512 == null || selectedFrame512.isRecycled()) {
            entregFrameLabel.setText("FOTOGRAMA ELEGIDO\n"
                    + "Selecciona una imagen en FOTOGRAMAS.");
        } else {
            CropSettings fc = cropFotogramaEfectivo(selectedFrameMs);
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

    private void addSelectedStickers() {
        addSelectedStickers(false);
    }

    private void addSelectedStickers(boolean usePlan) {
        if (selectedVideo == null) {
            uiToast( "Elige un vídeo primero", Toast.LENGTH_LONG).show();
            return;
        }
        if (frames.isEmpty()) {
            uiToast( "Extrae y selecciona fotogramas primero",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final java.util.List<Long> times = usePlan ? imagePackTimes() : selectedFrameTimes();
        if (times.isEmpty()) {
            uiToast( usePlan
                            ? "El plan no genera imágenes: ajusta el recorte o las duraciones."
                            : "Selecciona un fotograma del fragmento",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final String pkg = whatsAppPackage();
        if (pkg == null) {
            uiToast( "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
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
                        this, selectedVideo, times, name, transformConfig(), null);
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
                    setStatus("ERROR AL AÑADIR STICKERS\n" + message);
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
        if (requestCode == REQUEST_CONTACTOS) {
            Runnable accion = pendienteContactos;
            pendienteContactos = null;
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (accion != null) accion.run();
            } else {
                uiToast(
                        "Sin permiso de contactos solo se muestran grupos. "
                                + "Puedes concederlo en Ajustes de la app.",
                        Toast.LENGTH_LONG).show();
                if (accion != null) accion.run();
            }
            return;
        }
        if (requestCode == REQUEST_NOTIFICACIONES) {
            if (grantResults.length == 0
                    || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
                uiToast(
                        "Sin notificaciones, Android puede cerrar la sesión en segundo plano",
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (requestCode != REQUEST_LEGACY_WRITE) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            setStatus("PERMISO CONCEDIDO\nVuelve a elegir el vídeo con ELEGIR VÍDEO");
        } else {
            uiToast( "Se necesita permiso de almacenamiento para guardar el sticker",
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
                    case "export_keyframe_test": {
                        String testPath = intent.getStringExtra("test_path");
                        if (testPath == null || testPath.isEmpty()) {
                            setStatus("Falta test_path para export_keyframe_test");
                            break;
                        }
                        Uri test = Uri.parse(testPath.startsWith("file:") ? testPath
                                : "file://" + testPath);
                        selectedVideo = test;
                        sourceDurationMs = FrameExtractor.durationMs(this, test);
                        fragmentStartMs = 0;
                        fragmentEndMs = sourceDurationMs;
                        motionSelectedDurations.clear();
                        motionSelectedDurations.add(5);
                        videoCrop = CropSettings.center();
                        videoTrack.clear();
                        videoTrack.put(0, new CropSettings(0.5f, 0.5f, 1f));
                        if (sourceDurationMs > 2_000) {
                            videoTrack.put(sourceDurationMs / 2,
                                    new CropSettings(0.25f, 0.5f, 1.5f));
                            videoTrack.put(Math.max(0, sourceDurationMs - 700),
                                    new CropSettings(0.75f, 0.5f, 1.5f));
                        }
                        recordEdit();
                        updateMotionCards();
                        testMode = false;
                        autoPack = false;
                        autoAnimated = false;
                        exportSticker();
                        new android.os.Handler(Looper.getMainLooper()).postDelayed(() -> {
                            ProgresoSticker progress = StickerProgress.INSTANCE.getActual();
                            StringBuilder report = new StringBuilder("KEYFRAME EXPORT TEST\n")
                                    .append("track=").append(videoTrack.summary()).append("\n")
                                    .append("progress=")
                                    .append(progress == null ? "null" : progress.getPorcentaje())
                                    .append(" etapa=")
                                    .append(progress == null ? "null" : progress.getEtapa())
                                    .append(" completado=")
                                    .append(progress != null && progress.getCompletado())
                                    .append(" error=")
                                    .append(progress == null ? "null" : progress.getError())
                                    .append("\n")
                                    .append("files=").append(lastExportedMp4s.size())
                                    .append("\n");
                            for (File file : lastExportedMp4s) {
                                report.append(file.getAbsolutePath()).append("\n")
                                        .append(sampleStats(file));
                            }
                            writeTestReport("export_keyframe_test.txt", report.toString());
                        }, 45000);
                        break;
                    }
                    case "static_pack_test": {
                        String testPath = intent.getStringExtra("test_path");
                        if (testPath == null || testPath.isEmpty()) {
                            setStatus("Falta test_path para static_pack_test");
                            break;
                        }
                        Uri test = Uri.parse(testPath.startsWith("file:") ? testPath
                                : "file://" + testPath);
                        selectedVideo = test;
                        sourceDurationMs = FrameExtractor.durationMs(this, test);
                        fragmentStartMs = 0;
                        fragmentEndMs = sourceDurationMs;
                        motionSelectedDurations.clear();
                        motionSelectedDurations.add(5);
                        selectedFrames.clear();
                        selectedFrameIndex = -1;
                        frames.clear();
                        frameCrops.clear();
                        videoCrop = CropSettings.center();
                        videoTrack.clear();
                        updateMotionCards();
                        preparePack(false);
                        new android.os.Handler(Looper.getMainLooper()).postDelayed(() -> {
                            ProgresoSticker progress = StickerProgress.INSTANCE.getActual();
                            StickerPackBuilder.Pack newest = null;
                            for (StickerPackBuilder.Pack p : StickerPackBuilder.all(this)) {
                                if (newest == null || p.createdAt > newest.createdAt) newest = p;
                            }
                            StringBuilder report = new StringBuilder("STATIC PACK TEST\n")
                                    .append("progress=")
                                    .append(progress == null ? "null" : progress.getPorcentaje())
                                    .append(" etapa=")
                                    .append(progress == null ? "null" : progress.getEtapa())
                                    .append(" completado=")
                                    .append(progress != null && progress.getCompletado())
                                    .append(" error=")
                                    .append(progress == null ? "null" : progress.getError())
                                    .append("\n");
                            if (newest != null) {
                                report.append("pack=").append(newest.name)
                                        .append(" animated=").append(newest.animated)
                                        .append(" stickers=").append(newest.stickers.size())
                                        .append(" createdAt=").append(newest.createdAt)
                                        .append("\n");
                                File dir = StickerPackBuilder.dir(this, newest.id);
                                for (StickerPackBuilder.StickerFile sticker : newest.stickers) {
                                    File file = new File(dir, sticker.fileName);
                                    report.append(sticker.fileName).append(" exists=")
                                            .append(file.isFile()).append(" bytes=")
                                            .append(file.length()).append("\n");
                                }
                            }
                            writeTestReport("static_pack_test.txt", report.toString());
                        }, 30000);
                        break;
                    }
                    case "audio_pack_test": {
                        String testPath = intent.getStringExtra("test_path");
                        if (testPath == null || testPath.isEmpty()) {
                            setStatus("Falta test_path para audio_pack_test");
                            break;
                        }
                        Uri test = Uri.parse(testPath.startsWith("file:") ? testPath
                                : "file://" + testPath);
                        selectedVideo = test;
                        sourceDurationMs = FrameExtractor.durationMs(this, test);
                        fragmentStartMs = 0;
                        fragmentEndMs = sourceDurationMs;
                        motionSelectedDurations.clear();
                        String extraDurations = intent.getStringExtra("test_durations");
                        boolean parsedDuration = false;
                        if (extraDurations != null) {
                            for (String part : extraDurations.split(",")) {
                                try {
                                    int value = Integer.parseInt(part.trim());
                                    if (isValidMotionSegment(value)) {
                                        motionSelectedDurations.add(value);
                                        parsedDuration = true;
                                    }
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        }
                        if (!parsedDuration) motionSelectedDurations.add(5);
                        videoCrop = CropSettings.center();
                        videoTrack.clear();
                        updateMotionCards();
                        createMotionAudioPack();
                        runAudioPackTestReport(extraDurations == null ? "5"
                                : extraDurations);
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
                        else uiToast( "No hay pack animado válido",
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
                                    + "motionAudio=" + (createMotionAudioShareButton != null
                                    && createMotionAudioShareButton.isEnabled());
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
                    case "open_diagnostico":
                        startActivity(new Intent(
                                this, com.dujani.soundsticker.DiagnosticoActivity.class));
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
            uiToast( "Duración guardada: " + setSegment + " s",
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
            uiToast( "Duraciones: " + joinDurations(motionSelectedDurations),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (intent.getBooleanExtra("report_segment", false)) {
            uiToast( "Duraciones: " + joinDurations(motionSelectedDurations),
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
                    runOnUiThread(() -> uiToast( text, Toast.LENGTH_LONG).show());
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
                    runOnUiThread(() -> uiToast( text, Toast.LENGTH_LONG).show());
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
                uiToast( "ZIP de prueba no existe", Toast.LENGTH_LONG).show();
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
