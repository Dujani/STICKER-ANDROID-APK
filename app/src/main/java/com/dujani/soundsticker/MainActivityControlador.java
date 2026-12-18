/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.Manifest;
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
import android.os.SystemClock;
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
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import com.dujani.soundsticker.dashboard.DashboardActivity;

import androidx.activity.ComponentActivity;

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

/**
 * Controlador de la pantalla principal: toda la lógica y el estado de
 * siempre (vídeo, fotogramas, creación, packs, audio integrado,
 * actualización al abrir, permisos, intents y ciclo de vida),
 * extraído en la conversión final a Compose (2.65.43). La actividad
 * que declara el manifiesto es MainActivity (Kotlin sobre
 * ComponentActivity), que hereda de este controlador y aloja la raíz
 * Compose única con setContent; sin perder diseño, interfaz ni
 * funciones.
 */
public abstract class MainActivityControlador extends ComponentActivity {
    /** Extra de MENÚ AVANZADO (ARCHIVOS CREADOS): id del pack cuyo
     * menú completo de envío debe abrirse, como STICKER CON AUDIO. */
    public static final String EXTRA_MENU_AVANZADO_PACK =
            "menu_avanzado_pack";
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }

    /**
     * Aloja la raíz Compose única de la pantalla principal con
     * setContent. Lo implementa MainActivity (Kotlin/ComponentActivity);
     * este controlador conserva toda la lógica y el estado.
     */
    protected abstract void mostrarPantallaPrincipal(
            SeccionesPrincipalesCompose.DatosPantallaPrincipal datos);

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
    private static final String PREF_REPETIR_VIDEO = "repetir_video";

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

    private Uri selectedVideo;
    private File exportedFile;
    /** Pack al que pertenece exportedFile; sin asociación no se comparte
     *  como media de otro pack. */
    private String exportedPackId;
    /** Último par sound sticker enviado: permite reenviarlo sin regenerar. */
    private StickerPackBuilder.Pack ultimoPackEnvio;
    private SoundStickerWriter.SoundSticker ultimoSoundEnvio;
    private File ultimoMediaEnvio;
    private Uri publishedUri;
    private final List<File> lastExportedMp4s = new ArrayList<>();
    private File pendingSaveFile;

    // Secciones Compose de la pantalla principal (2.65.39): el estado
    // observable sustituye a las referencias a vistas clásicas.
    private final SeccionesPrincipalesCompose.EstadoFuente estadoFuente =
            new SeccionesPrincipalesCompose.EstadoFuente();
    private final SeccionesPrincipalesCompose.EstadoRegistro estadoRegistro =
            new SeccionesPrincipalesCompose.EstadoRegistro();
    /** Tarjeta ENTREGA en Compose (2.65.41): estado observable. */
    private final SeccionesPrincipalesCompose.EstadoEntrega estadoEntrega =
            new SeccionesPrincipalesCompose.EstadoEntrega();
    /** Tarjeta PREPARAR PACKS en Compose (2.65.42): estado observable. */
    private final SeccionesPrincipalesCompose.EstadoPreparar estadoPreparar =
            new SeccionesPrincipalesCompose.EstadoPreparar();
    private int motionSegmentSeconds = 5;
    private final LinkedHashSet<Integer> motionSelectedDurations = new LinkedHashSet<>();
    private StickerPlan currentPlan;
    private AudioWindowAnalyzer.Analysis audioAnalysis;
    private String audioAnalysisKey;
    private boolean audioAnalysisRunning;
    private long sourceDurationMs;
    private long fragmentStartMs;
    private long fragmentEndMs;
    private VideoView fragmentVideoView;
    private Uri fragmentVideoUri;
    private NativeVideoPlayer entregVideoView;
    private CropGuideView entregCropGuide;
    private final Map<Long, CropSettings> frameCrops = new HashMap<>();
    private CropSettings videoCrop = CropSettings.center();
    /** Seguimiento manual por fotogramas clave para todo el vídeo. */
    private MotionTrack videoTrack = new MotionTrack();
    /** Historial universal de deshacer/rehacer. */
    private final EditHistory editHistory = new EditHistory();
    /** Estado capturado al empezar un arrastre continuo (se agrupa en uno). */
    private EditHistory.State pendingEdit;
    /** Evita registrar el historial mientras se restaura una instantánea. */
    private boolean restoringEditState;
    private AutoCloseable progressSubscription;
    private String currentProgressId;
    private int entregVideoWidth;
    private int entregVideoHeight;
    private Uri entregVideoUri;
    private String entregPosterKey;
    private Runnable entregLoop;
    private boolean entregPlaying;
    /** Vista previa del fragmento mientras se arrastran INICIO/FIN. */
    private boolean fragmentoVistaPreviaActiva;
    private boolean fragmentoEstabaReproduciendo;
    private long fragmentoUltimaBusquedaMs;
    private Runnable fragmentoBusquedaPendiente;
    private boolean fragmentoUltimoEsInicio = true;
    /** Generación de búsqueda: un seek tardío no pisa uno más reciente. */
    private int fragmentoGeneracionBusqueda;
    private Runnable fragmentLoop;
    private static final int MOTION_TOTAL_SECONDS = 30;
    /** Serializa generaciones de audio: dos a la vez se pisaban los pares. */
    private static final Object MOTION_AUDIO_LOCK = new Object();
    private static final int[] MOTION_SEGMENTS = {5, 10, 20, 30};

    /** Tarjeta FOTOGRAMAS en Compose (2.65.40): estado observable. */
    private final SeccionesPrincipalesCompose.EstadoFotogramas
            estadoFotogramas =
            new SeccionesPrincipalesCompose.EstadoFotogramas();
    private boolean stickerModeVideo;
    private final java.util.LinkedHashSet<Integer> selectedFrames = new java.util.LinkedHashSet<>();
    private boolean multiSelectMode;
    private boolean deleteFrameMode;

    private SharedPreferences prefs;
    /** Bloqueo global de creación: mientras es true no se puede cambiar
     *  vídeo, fragmento, duraciones ni encuadre, ni lanzar otra creación,
     *  MP4, optimizador o reenvío. Cada creación trabaja sobre una foto
     *  inmutable capturada al pulsar. */
    private volatile boolean exporting;
    /** REPETIR VÍDEO: elección guardada; ENTREGA repite el fragmento y la
     *  creación repite un fragmento corto hasta la duración elegida. */
    private boolean repetirVideo = true;
    /** Token de generación de carga de vídeo: resultados tardíos de una
     *  carga anterior (o de un vídeo eliminado) se descartan. */
    private int cargaToken;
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
    /** Estado whitelist ANTES de lanzar añadir: comparar con el posterior. */
    private int pendingPackEstadoPrevio = -1;
    // Caché de pares validados (48): huella por archivo; validar una vez en
    // IO y reutilizar, nunca dos veces en el hilo principal.
    private String paresCacheHuella;
    private java.util.List<File> paresCache;
    private boolean pendingMotionAudio;
    private boolean pendingSendChat;

    /** Firma de la configuración visual para reaccionar al cambiar de tema. */
    private int themeSignature;

    /** Entrada de la cabecera que muestra el modo y abre el selector. */
    private final SeccionesPrincipalesCompose.EstadoModo estadoModo =
            new SeccionesPrincipalesCompose.EstadoModo();
    private final SeccionesPrincipalesCompose.EstadoBanner estadoBanner =
            new SeccionesPrincipalesCompose.EstadoBanner();
    /** Desplazamiento de la raíz Compose; sobrevive a reconstruir. */
    private final androidx.compose.foundation.ScrollState
            desplazamientoPrincipal =
            SeccionesPrincipalesCompose.nuevoDesplazamiento();

    /** Última actualización estable encontrada; null si no hay o se descartó. */
    private Actualizaciones.Info actualizacionInfo;
    /** Versión cuyo diálogo de aviso ya se mostró en esta sesión. */
    private String versionDialogoActualizacionMostrada;

    /**
     * Última comprobación automática de actualizaciones. Antes solo se
     * comprobaba en onCreate: si el release se publicaba con la app abierta
     * o en segundo plano, nunca se detectaba hasta matar el proceso.
     */
    private static volatile long ultimaComprobacionActualizacion;
    private static volatile boolean comprobandoActualizacion;
    private static volatile int fallosActualizacion;
    private static volatile long proximaComprobacionActualizacion;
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
        // Los guiones de envío viven en terminal/tmp. Se limpian solo los que
        // ya tienen horas; nunca el de una ejecución en curso.
        new Thread(() -> TerminalScriptManager.limpiarAntiguos(this),
                "limpiar-guiones").start();
        // APK temporal de la actualización ya instalada: se borra al abrir
        // la app actualizada (y cualquier residuo de versiones superadas).
        new Thread(() -> Actualizaciones.INSTANCE.limpiarApksTemporales(this),
                "limpiar-apk-temporales").start();
        handleTestIntent(getIntent());
        handleUiIntent(getIntent());
        handleDeepLink(getIntent());
        handleMenuAvanzado(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleTestIntent(intent);
        handleUiIntent(intent);
        handleDeepLink(intent);
        handleMenuAvanzado(intent);
    }

    /** MENÚ AVANZADO desde ARCHIVOS CREADOS: abre el mismo menú
     * completo de STICKER CON AUDIO / REENVIAR ÚLTIMO para ese pack. */
    private void handleMenuAvanzado(Intent intent) {
        if (intent == null) return;
        String packId = intent.getStringExtra(EXTRA_MENU_AVANZADO_PACK);
        if (packId == null || packId.isEmpty()) return;
        intent.removeExtra(EXTRA_MENU_AVANZADO_PACK);
        StickerPackBuilder.Pack pack = StickerPackBuilder.load(this, packId);
        if (pack == null || pack.stickers == null || pack.stickers.isEmpty()) {
            uiToast("No hay pack para abrir el menú avanzado",
                    Toast.LENGTH_LONG).show();
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> abrirMenuStickerConAudio(pack, null,
                        mediaParaPack(pack)), 400);
    }

    /**
     * Vídeo compartido (SEND): no se carga sin confirmar. Se muestra
     * el origen cuando Android lo revela (referrer) y el nombre del
     * archivo, nunca la URI completa.
     */
    private void confirmarVideoCompartido(final Uri uri, final int total) {
        String origen = "otra aplicación";
        try {
            Uri referrer = getReferrer();
            if (referrer != null && referrer.getHost() != null
                    && !referrer.getHost().isEmpty()) {
                origen = referrer.getHost();
            }
        } catch (Exception ignored) {
            // Sin referrer: origen genérico, se confirma igual.
        }
        String nombre = uri.getLastPathSegment();
        if (nombre == null || nombre.isEmpty()) nombre = "vídeo compartido";
        String extraTotal = total > 1
                ? "\n\nSe recibieron " + total + " vídeos: se usará solo "
                        + "el primero y se descartarán " + (total - 1) + "."
                : "";
        DialogoPrincipalCompose.mostrar(this,
                "VÍDEO COMPARTIDO", "amber", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                "Origen: " + origen
                                        + "\nArchivo: " + nombre
                                        + extraTotal
                                        + "\n\n¿Cargarlo como fuente?",
                                "text", 9f, 8, 8)),
                java.util.Arrays.asList(
                        new DialogoPrincipalCompose.Opcion(
                                "CARGAR COMO FUENTE", true, "green", 6,
                                () -> useVideoAsSource(uri)),
                        new DialogoPrincipalCompose.Opcion(
                                "CANCELAR", false, "text", 10, () -> { })));
    }

    /** App Links / enlaces de pack y archivos .wastickers abiertos desde WhatsApp. */
    private void handleDeepLink(Intent intent) {
        if (intent == null) return;
        // Sin registrar la URI completa (puede llevar rutas o
        // parámetros sensibles): solo acción, esquema y tipo.
        Uri datosIntent = intent.getData();
        String esquemaIntent = datosIntent == null
                || datosIntent.getScheme() == null
                ? "" : datosIntent.getScheme();
        trace("deep link action=" + intent.getAction()
                + " scheme=" + esquemaIntent
                + " type=" + intent.getType());
        Log.i(TAG, "deep link action=" + intent.getAction()
                + " scheme=" + esquemaIntent
                + " type=" + intent.getType());
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            android.os.Parcelable extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri && intent.getType() != null
                    && intent.getType().startsWith("video/")) {
                confirmarVideoCompartido((Uri) extra, 1);
            }
            return;
        }
        if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            ClipData clip = intent.getClipData();
            java.util.ArrayList<android.os.Parcelable> extras =
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            int total = clip != null ? clip.getItemCount()
                    : (extras == null ? 0 : extras.size());
            Uri primero = clip != null && clip.getItemCount() > 0
                    ? clip.getItemAt(0).getUri()
                    : (extras != null && !extras.isEmpty()
                            && extras.get(0) instanceof Uri
                            ? (Uri) extras.get(0) : null);
            if (primero != null && intent.getType() != null
                    && intent.getType().startsWith("video/")) {
                confirmarVideoCompartido(primero, total);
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
                && ("/sticker-pack".equals(path)
                        || "/sticker-pack/".equals(path));
        boolean custom = "stickerapp".equalsIgnoreCase(scheme)
                && "pack".equalsIgnoreCase(host)
                && (path.isEmpty() || "/".equals(path));
        String type = intent.getType() == null ? "" : intent.getType();
        // Solo content:// (con permiso temporal del sistema); el
        // esquema file:// ya no se acepta ni se declara.
        boolean contentOrFile = "content".equalsIgnoreCase(scheme);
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
            trace("deep link ignorado: scheme=" + scheme);
            return;
        }

        if (appLink || custom) {
            String url = data.getQueryParameter("url");
            if (url == null || url.isEmpty()) {
                uiToast( "El enlace no contiene un pack", Toast.LENGTH_LONG).show();
                return;
            }
            importPackFromLink(url);
        } else {
            // Abrir un archivo con la app no actúa sin confirmar: se dice
            // qué se va a hacer y el usuario acepta o cancela.
            final String accion = zip ? "importar el ZIP de stickers"
                    : webp ? "importar el sticker WebP"
                    : video ? "cargar el vídeo como fuente"
                    : image ? "convertir la imagen en sticker"
                    : "detectar e importar el archivo";
            DialogoPrincipalCompose.mostrar(this,
                    "ABRIR ARCHIVO CON LA APP", "amber", 13f,
                    java.util.Collections.singletonList(
                            new DialogoPrincipalCompose.Bloque(
                                    "Se va a " + accion + ".\n\nArchivo: "
                                            + data.getLastPathSegment()
                                            + "\nTipo: "
                                            + (type.isEmpty() ? "desconocido" : type)
                                            + "\n\n¿Continuar?",
                                    "text", 9f, 8, 8)),
                    java.util.Arrays.asList(
                            new DialogoPrincipalCompose.Opcion(
                                    "CONTINUAR", true, "green", 6, () -> {
                                        if (zip) importUniversalZip(data);
                                        else if (webp) importWebpFile(data);
                                        else if (video) useVideoAsSource(data);
                                        else if (image) importImageFile(data);
                                        else importUnknownFile(data);
                                    }),
                            new DialogoPrincipalCompose.Opcion(
                                    "CANCELAR", false, "text", 10, () -> { })));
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
        // Un enlace nunca descarga solo: se muestra el host y se confirma.
        // Solo HTTPS; el host público (sin localhost/LAN) se valida al
        // descargar y en cada redirección.
        Uri uri = url == null ? null : Uri.parse(url);
        String scheme = uri == null || uri.getScheme() == null
                ? "" : uri.getScheme();
        String host = uri == null || uri.getHost() == null
                ? "" : uri.getHost();
        if (!"https".equalsIgnoreCase(scheme) || host.isEmpty()) {
            showImportError("El enlace no es HTTPS o no tiene host; "
                    + "no se descargó nada.");
            return;
        }
        DialogoPrincipalCompose.mostrar(this,
                "DESCARGAR PACK DEL ENLACE", "amber", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                "Este enlace quiere descargar un pack desde:\n\n"
                                        + host + "\n\n"
                                        + "Solo se acepta HTTPS hacia hosts "
                                        + "públicos; si el pack ya existe, se "
                                        + "sustituirá solo tras validar el nuevo "
                                        + "por completo.\n\n¿Descargar e importar?",
                                "text", 9f, 8, 8)),
                java.util.Arrays.asList(
                        new DialogoPrincipalCompose.Opcion(
                                "DESCARGAR E IMPORTAR", true, "green", 6,
                                () -> descargarPackDeEnlace(url)),
                        new DialogoPrincipalCompose.Opcion(
                                "CANCELAR", false, "text", 10, () -> { })));
    }

    private void descargarPackDeEnlace(final String url) {
        trace("importando pack desde enlace confirmado");
        final Dialog progress = importProgress("Descargando pack…");
        new Thread(() -> {
            try {
                final MediaImporter.Result result = MediaImporter.importFromUrl(this, url);
                trace("enlace importado: zip=" + (result.zip != null)
                        + " pack=" + (result.pack == null ? "none" : result.pack.id)
                        + " media=" + (result.media != null));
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
        // Fase 4: lo pinta Compose (DialogoPrincipalCompose) con el
        // mismo título, texto de descripción y ventana de siempre.
        return DialogoPrincipalCompose.mostrarProgreso(this,
                "PACK RECIBIDO", "accent", 14f, text, "text",
                AppearanceStore.INSTANCE.descripcionesSp(), 10, 4, true);
    }

    private void showImportedPack(final StickerPackBuilder.Pack pack) {
        pendingPackAnimated = pack.animated;
        setStatus("PACK RECIBIDO\n" + pack.name + " · " + pack.stickers.size()
                + (pack.animated ? " WebP animados" : " stickers de imagen")
                + ".\nAñádelo a tu WhatsApp o envíalo a un chat.");
        final PackValidator.Result validation = PackValidator.validate(this, pack);
        DialogoPrincipalCompose.Bloque resumen =
                new DialogoPrincipalCompose.Bloque("", "text", 9f, 0, 0);
        resumen.packResumen = pack;
        resumen.margenSuperiorDp = 6;
        DialogoPrincipalCompose.Opcion add = new DialogoPrincipalCompose.Opcion(
                "AÑADIR PACK A WHATSAPP", true,
                validation.ok ? "green" : "stroke", 6, () -> {
                    if (!validation.ok) return;
                    pendingPackAnimated = pack.animated;
                    launchAddPack(pack, whatsAppPackage());
                });
        add.habilitada = validation.ok;
        add.alfa = validation.ok ? 1f : 0.4f;
        // Fase 4: lo pinta Compose con los mismos textos y orden.
        DialogoPrincipalCompose.mostrar(this, "PACK RECIBIDO", "accent", 14f,
                java.util.Arrays.asList(resumen,
                        new DialogoPrincipalCompose.Bloque(
                                validation.message + "\n\n"
                                        + (pack.animated
                                        ? "Pack animado sin audio. WhatsApp lo mostrará como stickers en movimiento."
                                        : "Pack de imágenes WebP 512×512 con transparencia."),
                                validation.ok ? "muted" : "red", 9f, 8, 8)),
                java.util.Arrays.asList(add,
                        new DialogoPrincipalCompose.Opcion("MENÚ", true,
                                "accent", 6,
                                () -> new PackSendController(this).show(pack)),
                        new DialogoPrincipalCompose.Opcion("CERRAR", false,
                                "text", 10, () -> { })));
    }

    private void showImportError(String message) {
        DialogoPrincipalCompose.Bloque cuerpo =
                new DialogoPrincipalCompose.Bloque(
                        message + "\n\nComprueba que el enlace sea público y que el archivo "
                                + ".wastickers tenga portada y stickers WebP 512×512.",
                        "text", AppearanceStore.INSTANCE.descripcionesSp(), 8, 8);
        cuerpo.descripcion = true;
        DialogoPrincipalCompose.mostrar(this,
                "NO SE PUDO IMPORTAR EL PACK", "red", 14f,
                java.util.Collections.singletonList(cuerpo),
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Opcion("CERRAR", true,
                                "accent", 8, () -> { })));
    }

    private void showUniversalContent(final UniversalZip.Content content) {
        // Fase 4 (2.65.37): lo pinta Compose (DialogosInternosCompose)
        // con el mismo resumen, selección, acciones y nota; la lógica
        // de pack/subconjunto/multimedia sigue aquí.
        final StickerPackBuilder.Pack pack = content.pack;
        PackValidator.Result validation = null;
        java.util.List<DialogosInternosCompose.FilaStickerZip> filas =
                new ArrayList<>();
        if (pack != null) {
            validation = PackValidator.validate(this, pack);
            File packDir = StickerPackBuilder.dir(this, pack.id);
            for (final StickerPackBuilder.StickerFile sticker : pack.stickers) {
                filas.add(new DialogosInternosCompose.FilaStickerZip(
                        sticker.fileName,
                        new File(packDir, sticker.fileName),
                        () -> new PackSendController(this)
                                .showSticker(pack, sticker)));
            }
        }
        final PackValidator.Result validacion = validation;
        String etiquetaMultimedia = null;
        java.util.List<DialogosInternosCompose.OpcionInterna> multimedia =
                new ArrayList<>();
        if (!content.media.isEmpty()) {
            etiquetaMultimedia = content.pack == null
                    ? "VÍDEO CON AUDIO" : "VÍDEOS CON AUDIO INCLUIDOS";
            for (final MediaItem item : content.media) {
                multimedia.add(new DialogosInternosCompose.OpcionInterna(
                        item.name + " · "
                                + String.format(Locale.US, "%.1f s",
                                        item.durationMs / 1000.0)
                                + (item.hasAudio ? " · audio" : ""),
                        false, "text", 5,
                        () -> showMediaDialog(item)));
            }
        }
        DialogosInternosCompose.mostrarZipUniversal(this, pack,
                validacion == null ? null : validacion.message,
                validacion != null && validacion.ok,
                filas,
                () -> uiToast("Selecciona al menos un sticker",
                        Toast.LENGTH_SHORT).show(),
                indices -> {
                    final LinkedHashSet<StickerPackBuilder.StickerFile>
                            selected = new LinkedHashSet<>();
                    for (int indice : indices) {
                        selected.add(pack.stickers.get(indice));
                    }
                    final Dialog progress =
                            importProgress("Preparando selección…");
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
                                    ? e.getClass().getSimpleName()
                                    : e.getMessage();
                            runOnUiThread(() -> {
                                progress.dismiss();
                                showImportError(message);
                            });
                        }
                    }, "subset-pack").start();
                },
                () -> {
                    if (validacion == null || !validacion.ok) return;
                    pendingPackAnimated = pack.animated;
                    launchAddPack(pack, whatsAppPackage());
                },
                () -> new PackSendController(this).showFullOptions(pack),
                etiquetaMultimedia,
                multimedia,
                "El pack WebP se puede añadir a WhatsApp con "
                        + "ENABLE_STICKER_PACK. WhatsApp no permite audio "
                        + "dentro de un pack nativo: el MP4 con audio se "
                        + "abre aquí para guardarlo, enviarlo como vídeo o "
                        + "abrir el creador de stickers de WhatsApp.\n\n"
                        + "Si Android muestra «Abrir con», elige "
                        + "«SoundStickerStudio» y «Siempre»: los próximos "
                        + "ZIP y .stk se abrirán directamente en la app.",
                this::openStickerFilePicker);
    }

    private void showMediaDialog(final MediaItem item) {
        // Fase 4 (2.65.37): lo pinta Compose (DialogosInternosCompose)
        // con la misma vista previa, metadatos y acciones; el
        // reproductor y los envíos siguen aquí.
        final boolean sound = item.soundSticker;
        Bitmap frame = null;
        if (!sound) {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(item.file.getAbsolutePath());
                frame = retriever.getFrameAtTime(0);
            } catch (Exception ignored) {
            } finally {
                try {
                    retriever.release();
                } catch (Exception ignored) {
                }
            }
        }
        String meta = item.name + "\n"
                + (sound ? "WebP animado + Ogg/Opus 48 kHz mono" :
                String.format(Locale.US, "%.2f s", item.durationMs / 1000.0)
                        + " · " + (item.hasAudio ? "con audio" : "sin audio")
                        + " · " + (item.file.length() / 1024) + " KB") + "\n"
                + (sound
                ? "El WebP lleva EXIF 0x5741 con sound-sha256. WhatsApp "
                + "enlaza el WebP y el Ogg en su mensaje nativo (protobuf "
                + "privado): una app externa no puede enviar ese mensaje, "
                + "pero el par es el formato correcto."
                : "WhatsApp no permite audio dentro de un pack nativo. "
                + "Puedes guardarlo en la galería y usar el creador de "
                + "stickers, o enviarlo como vídeo.");
        final MediaPlayer[] player = new MediaPlayer[1];
        final java.util.concurrent.atomic.AtomicReference<String> etiqueta =
                new java.util.concurrent.atomic.AtomicReference<>(
                        sound ? "REPRODUCIR WEBP + AUDIO"
                                : "REPRODUCIR CON AUDIO");
        Runnable reproducir = () -> {
            if (player[0] != null) {
                try {
                    player[0].stop();
                } catch (Exception ignored) {
                }
                player[0].release();
                player[0] = null;
                etiqueta.set(sound ? "REPRODUCIR WEBP + AUDIO"
                        : "REPRODUCIR CON AUDIO");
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
                    etiqueta.set(sound ? "REPRODUCIR WEBP + AUDIO"
                            : "REPRODUCIR CON AUDIO");
                });
                mp.prepare();
                mp.start();
                player[0] = mp;
                etiqueta.set("DETENER");
            } catch (Exception e) {
                uiToast("No se pudo reproducir: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        };
        final Dialog[] dialogo = new Dialog[1];
        java.util.List<DialogosInternosCompose.OpcionInterna> opciones =
                new ArrayList<>();
        if (sound) {
            opciones.add(new DialogosInternosCompose.OpcionInterna(
                    "AÑADIR STICKER A WHATSAPP (SIN AUDIO)",
                    true, "green", 6, () -> {
                        try {
                            StickerPackBuilder.Pack pack =
                                    StickerPackBuilder.buildFromWebpFile(
                                            this, item.file, item.name);
                            if (dialogo[0] != null) dialogo[0].dismiss();
                            pendingPackAnimated = true;
                            runOnUiThread(() -> launchAddPack(pack, whatsAppPackage()));
                        } catch (Exception e) {
                            uiToast("No se pudo preparar el sticker: "
                                            + e.getMessage(),
                                    Toast.LENGTH_LONG).show();
                        }
                    }));
            // Como antes: si preparar el pack falla, el diálogo sigue
            // abierto (el clásico solo cerraba tras prepararlo).
            opciones.get(opciones.size() - 1).cerrarAntes = false;
            DialogosInternosCompose.OpcionInterna pair =
                    new DialogosInternosCompose.OpcionInterna(
                            "ENVIAR STICKER WEBP A UN CHAT (SIN AUDIO)",
                            true, "accent", 6,
                            () -> WhatsAppIntegrationManager
                                    .shareSoundFiles(this, item));
            pair.cerrarAntes = false;
            opciones.add(pair);
            DialogosInternosCompose.OpcionInterna audioOnly =
                    new DialogosInternosCompose.OpcionInterna(
                            "ENVIAR SOLO AUDIO (OGG) A UN CHAT",
                            false, "text", 6,
                            () -> WhatsAppIntegrationManager
                                    .shareAudioFile(this, item.audioFile));
            audioOnly.cerrarAntes = false;
            opciones.add(audioOnly);
            DialogosInternosCompose.OpcionInterna saveWebp =
                    new DialogosInternosCompose.OpcionInterna(
                            "GUARDAR WEBP COMO… (ELEGIR CARPETA)",
                            false, "text", 6,
                            () -> saveFileWithPicker(item.file, "image/webp"));
            saveWebp.cerrarAntes = false;
            opciones.add(saveWebp);
            DialogosInternosCompose.OpcionInterna saveOgg =
                    new DialogosInternosCompose.OpcionInterna(
                            "GUARDAR OGG COMO… (ELEGIR CARPETA)",
                            false, "text", 6,
                            () -> saveFileWithPicker(item.audioFile,
                                    "audio/ogg"));
            saveOgg.cerrarAntes = false;
            opciones.add(saveOgg);
            DialogosInternosCompose.OpcionInterna shareAny =
                    new DialogosInternosCompose.OpcionInterna(
                            "COMPARTIR WEBP CON OTRA APP",
                            false, "amber", 6,
                            () -> WhatsAppIntegrationManager.shareFileAny(
                                    this, item.file, "image/webp"));
            shareAny.cerrarAntes = false;
            opciones.add(shareAny);
        } else {
            DialogosInternosCompose.OpcionInterna save =
                    new DialogosInternosCompose.OpcionInterna(
                            "GUARDAR EN GALERÍA", true, "green", 6, () -> {
                                try {
                                    MediaImporter.saveToGallery(this, item);
                                    uiToast("Vídeo guardado en "
                                                    + "Movies/SoundStickerStudio",
                                            Toast.LENGTH_LONG).show();
                                } catch (Exception e) {
                                    uiToast("No se pudo guardar: "
                                                    + e.getMessage(),
                                            Toast.LENGTH_LONG).show();
                                }
                            });
            save.cerrarAntes = false;
            opciones.add(save);
            DialogosInternosCompose.OpcionInterna share =
                    new DialogosInternosCompose.OpcionInterna(
                            "ENVIAR A CHAT O GRUPO", true, "accent", 6,
                            () -> WhatsAppIntegrationManager
                                    .shareVideo(this, item));
            share.cerrarAntes = false;
            opciones.add(share);
            DialogosInternosCompose.OpcionInterna shareAny =
                    new DialogosInternosCompose.OpcionInterna(
                            "COMPARTIR VÍDEO CON OTRA APP",
                            false, "amber", 6,
                            () -> WhatsAppIntegrationManager.shareFileAny(
                                    this, item.file, "video/mp4"));
            shareAny.cerrarAntes = false;
            opciones.add(shareAny);
            DialogosInternosCompose.OpcionInterna saveAs =
                    new DialogosInternosCompose.OpcionInterna(
                            "GUARDAR VÍDEO COMO… (ELEGIR CARPETA)",
                            false, "text", 6,
                            () -> saveFileWithPicker(item.file, "video/mp4"));
            saveAs.cerrarAntes = false;
            opciones.add(saveAs);
        }
        DialogosInternosCompose.OpcionInterna open =
                new DialogosInternosCompose.OpcionInterna(
                        "ABRIR WHATSAPP", false, "text", 6,
                        () -> WhatsAppIntegrationManager.openWhatsApp(this));
        open.cerrarAntes = false;
        opciones.add(open);
        dialogo[0] = DialogosInternosCompose.mostrarMultimedia(this,
                sound ? "SOUND STICKER · WEBP + OGG"
                        : (item.hasAudio ? "STICKER CON VÍDEO Y AUDIO"
                                : "VÍDEO IMPORTADO"),
                sound ? "accent" : "amber",
                sound ? item.file : null,
                frame,
                meta,
                etiqueta::get,
                reproducir,
                opciones,
                () -> {
                    if (player[0] != null) {
                        try {
                            player[0].release();
                        } catch (Exception ignored) {
                        }
                        player[0] = null;
                    }
                });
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
        window.setNavigationBarDividerColor(
                bottomStyle == ThemeManager.BOTTOM_GLASS
                        ? withAlpha(ACCENT, 0x70) : Color.TRANSPARENT);
        window.setStatusBarContrastEnforced(false);
        window.setNavigationBarContrastEnforced(false);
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
        } else {
            // Menú guardado si la actividad/proceso murió tras el 100 %.
            reabrirMenuResultadoGuardado();
        }
        // Al abrir o volver a primer plano se comprueba en cuanto,
        // sin que la espera por un error anterior la bloquee.
        buscarActualizacion(true);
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
        // Primera apertura tras instalar: se solicita el permiso de
        // notificaciones una sola vez (la notificación fija del
        // segundo plano lo necesita en Android 13+).
        if (Build.VERSION.SDK_INT >= 33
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
        // Android 17 endurece el audio en segundo plano: reproducir
        // sin la app en primer plano y sin servicio en primer plano
        // con capacidad while-in-use deja de funcionar (falla en
        // silencio). Las vistas previas son de primer plano: se
        // pausan al perder el foco en vez de esperar a onStop, para
        // que nunca suenen con la app detrás de otra. El usuario
        // reanuda con REANUDAR al volver; nada se libera aquí.
        if (player != null) {
            try {
                if (player.isPlaying()) player.pause();
            } catch (RuntimeException ignored) {
            }
        }
        if (fragmentVideoView != null) fragmentVideoView.pause();
        if (entregVideoView != null) {
            // Solo se toca la etiqueta si realmente estaba
            // reproduciendo: si ya estaba pausada a mitad, su
            // «REANUDAR» y la guía se conservan tal cual. Al pausar
            // aquí a mitad de reproducción, lo correcto al volver
            // es «REANUDAR» (la posición se conserva), no reiniciar
            // con «REPRODUCIR».
            boolean estabaReproduciendo = entregPlaying
                    || entregVideoView.isPlaying();
            entregVideoView.pause();
            if (entregLoop != null) {
                entregVideoView.removeCallbacks(entregLoop);
            }
            entregPlaying = false;
            if (estabaReproduciendo) {
                estadoEntrega.setEtiquetaReproducir("\u25B6 REANUDAR");
                estadoEntrega.setGuiaVisible(true);
            }
        }
        // El aviso mostrado no se olvida al pausar (80): reaparecer en
        // cada regreso era el diálogo repetido. Un proceso nuevo vuelve
        // a avisar al abrir, y «AHORA NO» persiste por versión.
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
        repetirVideo = prefs.getBoolean(PREF_REPETIR_VIDEO, true);
        estadoEntrega.setRepetir(repetirVideo);
        String published = prefs.getString(PREF_PUBLISHED, null);
        if (published != null && !published.isEmpty()) {
            try {
                publishedUri = Uri.parse(published);
            } catch (Exception ignored) {
            }
        }
    }

    // ------------------------------------------------------------------- UI

    /**
     * Reconstruye la pantalla principal completa en la raíz Compose
     * única (conversión final, 2.65.43): fondo animado, scroll y
     * secciones en una sola composición alojada por MainActivity con
     * setContent, en el mismo orden y con los mismos márgenes de
     * siempre. Como con las vistas clásicas, al reconstruir el estado
     * observable vuelve al inicial y applyThemeLive/updateUi/
     * setStickerMode/updateEntregPlayer lo restauran; el
     * desplazamiento se conserva porque el ScrollState es el mismo.
     * La lógica sigue aquí; solo cambia quién pinta.
     */
    private void buildUi() {
        // La barra de herramientas puede ser estándar o compacta según el
        // estilo activo; el resto de la composición no se altera.
        boolean compactToolbar = StyleConfigStore.INSTANCE.toolbarCompact(this);

        // Tarjeta FUENTE: como antes, al reconstruir la pantalla la
        // información vuelve a «SIN ARCHIVO» hasta que la sonda del
        // vídeo la rellena de nuevo.
        estadoFuente.setTexto("SIN ARCHIVO\n—");
        estadoFuente.setColorRol("muted");

        // FOTOGRAMAS y ENTREGA: estado inicial al reconstruir, como
        // con las vistas clásicas.
        estadoFotogramas.reiniciar();
        estadoEntrega.reiniciar();
        estadoEntrega.setRepetir(repetirVideo);
        // Liberar el reproductor anterior: cada reconstrucción por tema
        // creaba uno nuevo y el viejo solo se pausaba, fugando un
        // ExoPlayer por cambio de tema hasta onDestroy.
        if (entregVideoView != null) {
            if (entregLoop != null) {
                entregVideoView.removeCallbacks(entregLoop);
            }
            try {
                entregVideoView.release();
            } catch (RuntimeException ignored) {
            }
            entregVideoView = null;
        }
        // Reproductor nuevo: sin olvidar el URI cargado, el nuevo no
        // cargaría el vídeo al aplicar un tema en vivo y REPRODUCIR no
        // haría nada; applyThemeLive lo recarga con updateEntregPlayer.
        entregVideoUri = null;
        entregPlaying = false;
        entregVideoView = new NativeVideoPlayer(this);
        entregVideoView.setBackground(panelStroke(14));
        entregCropGuide = new CropGuideView(this);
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
                if (repetirVideo && selectedVideo != null) {
                    // REPETIR VÍDEO activado: el fragmento vuelve a empezar
                    // y sigue reproduciendo, sin póster intermedio.
                    entregVideoView.seekTo((int) Math.max(0, fragmentStartMs));
                    estadoEntrega.setPosterVisible(false);
                    estadoEntrega.setGuiaVisible(false);
                    entregVideoView.start();
                    entregPlaying = true;
                    estadoEntrega.setEtiquetaReproducir("⏸ PAUSA");
                    if (entregLoop != null) {
                        entregVideoView.postDelayed(entregLoop, 100);
                    }
                    return;
                }
                finalizarEntrega();
            }

            @Override
            public void onError(String message) {
                entregPlaying = false;
                estadoEntrega.setEtiquetaReproducir("▶ REPRODUCIR");
                estadoEntrega.setPosterVisible(true);
                setStatus("No se pudo reproducir este vídeo\n" + message
                        + "\nPrueba otro formato o vuelve a cargarlo.");
            }
        });
        // PREPARAR PACKS: estado inicial al reconstruir; la lógica de
        // duraciones, plan y creación sigue aquí, incluida la apertura
        // automática del submenú al terminar la creación.
        estadoPreparar.reiniciar();
        // REGISTRO: el texto vuelve al inicial; applyThemeLive restaura
        // el anterior.
        estadoRegistro.setTexto(
                "SISTEMA LISTO\nSelecciona un vídeo para comenzar.");

        SeccionesPrincipalesCompose.DatosPantallaPrincipal datos =
                new SeccionesPrincipalesCompose.DatosPantallaPrincipal();
        datos.setCompacta(compactToolbar);
        datos.setDesenfoqueCristal(glassBlur);
        datos.setDesplazamiento(desplazamientoPrincipal);
        datos.setEstadoModo(estadoModo);
        datos.setEstadoBanner(estadoBanner);
        datos.setEstadoFuente(estadoFuente);
        datos.setEstadoFotogramas(estadoFotogramas);
        datos.setEstadoEntrega(estadoEntrega);
        datos.setEstadoPreparar(estadoPreparar);
        datos.setEstadoRegistro(estadoRegistro);
        datos.setReproductor(entregVideoView);
        datos.setGuia(entregCropGuide);
        datos.setAlTituloLargo(
                () -> startActivity(new Intent(this, DebugActivity.class)));
        datos.setAlInformacion(
                () -> startActivity(new Intent(this, DashboardActivity.class)));
        datos.setAlVerActualizacion(() -> {
            // Pulsación expresa: nunca muda. Si el diálogo no se abre,
            // se dice en pantalla con la causa en español.
            if (actualizacionInfo == null) {
                setStatus("ACTUALIZACIONES\nNo hay actualización "
                        + "pendiente en este momento.");
                return;
            }
            if (!showUpdateDialog(actualizacionInfo, true)) {
                setStatus("ACTUALIZACIONES\nNo se pudo abrir la "
                        + "ventana de descarga de la v"
                        + actualizacionInfo.getVersion()
                        + ". Cierra y abre la aplicación y vuelve a "
                        + "pulsar VER Y DESCARGAR.");
                android.widget.Toast.makeText(this,
                        "No se pudo abrir la descarga. "
                                + "Vuelve a pulsar VER Y DESCARGAR.",
                        android.widget.Toast.LENGTH_LONG).show();
            }
        });
        datos.setAlDescartarActualizacion(() -> {
            if (actualizacionInfo != null) {
                // Descarte solo de esta apertura, nunca persistente.
                VigilanteActualizacionGlobal.INSTANCE
                        .marcarDescartada(actualizacionInfo.getVersion());
                actualizacionInfo = null;
                actualizarBannerActualizacion();
            }
        });
        datos.setAlTemas(this::showThemeDialog);
        datos.setAlModo(() -> showModoDialog(false));
        datos.setAlElegirVideo(this::pickVideo);
        datos.setAlAtras(() -> saltarEntrega(-5000));
        datos.setAlReproducir(() -> {
                    if (selectedVideo == null || entregVideoView == null) return;
                    if (entregVideoUri == null) updateEntregPlayer();
                    // Pausa y reanudación en el mismo botón, sin reiniciar el vídeo.
                    if (entregVideoView.isPlaying()) {
                        entregVideoView.pause();
                        if (entregLoop != null) {
                            entregVideoView.removeCallbacks(entregLoop);
                        }
                        entregPlaying = false;
                        estadoEntrega.setEtiquetaReproducir("▶ REANUDAR");
                        estadoEntrega.setGuiaVisible(true);
                        return;
                    }
                    int start = (int) Math.max(0, fragmentStartMs);
                    int end = fragmentEndMs > fragmentStartMs
                            ? (int) fragmentEndMs
                            : (entregVideoView.getDuration() > 0
                            ? entregVideoView.getDuration()
                            : (int) sourceDurationMs);
                    if (entregVideoView.getCurrentPosition() < start
                            || entregVideoView.getCurrentPosition() >= end) {
                        entregVideoView.seekTo(start);
                    }
                    estadoEntrega.setPosterVisible(false);
                    estadoEntrega.setGuiaVisible(false);
                    entregVideoView.start();
                    entregPlaying = true;
                    estadoEntrega.setEtiquetaReproducir("⏸ PAUSA");
                    if (entregLoop != null) {
                        entregVideoView.removeCallbacks(entregLoop);
                        entregVideoView.postDelayed(entregLoop, 100);
                    }
                });
        datos.setAlAdelante(() -> saltarEntrega(5000));
        datos.setAlRepetir(repetir -> {
            repetirVideo = repetir;
            estadoEntrega.setRepetir(repetir);
            prefs.edit().putBoolean(PREF_REPETIR_VIDEO, repetir).apply();
            updateMotionCards();
        });
        datos.setAlMiniatura(indice -> {
                    if (multiSelectMode) {
                        toggleFrameSelection(indice);
                    } else {
                        selectSingleFrame(indice);
                    }
                });
        datos.setAlMiniaturaLarga(this::showFrameMenu);
        datos.setAlModoFotogramas(this::setStickerMode);
        datos.setAlModoVideoLargo(this::showVideoMenu);
        datos.setAlLineaEmpezar(this::beginEditDrag);
        datos.setAlLineaArrastrar((esInicio, fraccion) -> {
                    if (exporting || sourceDurationMs <= 0) return;
                    long t = (long) (fraccion * sourceDurationMs);
                    if (esInicio) {
                        fragmentStartMs = Math.max(0,
                                Math.min(t, fragmentEndMs - 300));
                    } else {
                        fragmentEndMs = Math.min(sourceDurationMs,
                                Math.max(t, fragmentStartMs + 300));
                    }
                    updateFragmentBars();
                    mostrarVistaPreviaFragmento(esInicio, false);
                });
        datos.setAlLineaSoltar(() -> terminarVistaPreviaFragmento(
                        fragmentoUltimoEsInicio));
        datos.setAlLineaTocar(this::showVideoMenu);
        datos.setAlLineaTerminar(() -> {
                    commitEditDrag();
                    // Si el gesto se canceló sin soltar, la vista previa
                    // también se cierra aquí y no queda pausada a medias.
                    terminarVistaPreviaFragmento(
                            fragmentoUltimoEsInicio);
                });
        datos.setAlDeslizadorInicio(progreso -> {
                    if (exporting || sourceDurationMs <= 0) return;
                    fragmentStartMs = sourceDurationMs * progreso / 10000L;
                    if (fragmentStartMs > fragmentEndMs - 300) {
                        fragmentStartMs = Math.max(0, fragmentEndMs - 300);
                    }
                    // updateFragmentBars deja el deslizador en el valor
                    // ya limitado y el texto INICIO/FIN actualizado.
                    updateFragmentBars();
                    mostrarVistaPreviaFragmento(true, false);
                });
        datos.setAlDeslizadorFin(progreso -> {
                    if (exporting || sourceDurationMs <= 0) return;
                    fragmentEndMs = Math.max(300,
                            sourceDurationMs * progreso / 10000L);
                    if (fragmentEndMs < fragmentStartMs + 300) {
                        fragmentEndMs = Math.min(sourceDurationMs,
                                fragmentStartMs + 300);
                    }
                    updateFragmentBars();
                    mostrarVistaPreviaFragmento(false, false);
                });
        datos.setAlDeslizadorEmpieza(this::beginEditDrag);
        datos.setAlDeslizadorTermina(() -> {
                    commitEditDrag();
                    terminarVistaPreviaFragmento(
                            fragmentoUltimoEsInicio);
                });
        datos.setAlFragmentoLargo(this::showVideoMenu);
        datos.setAlSeleccionAccion(() -> {
                    if (deleteFrameMode) {
                        removeSelectedFrames();
                    } else {
                        addSelectedStickers();
                    }
                });
        datos.setAlSeleccionCancelar(this::exitFrameSelectionMode);
        datos.setAlCentrar(() -> {
                    if (bloquearSiOcupada()) return;
                    if (stickerModeVideo) {
                        showCropEditor(true, -1);
                    } else if (selectedFrameIndex >= 0) {
                        showCropEditor(false, selectedFrameIndex);
                    } else if (!frames.isEmpty()) {
                        selectSingleFrame(frames.size() / 2);
                        showCropEditor(false, selectedFrameIndex);
                    } else {
                        uiToast("Elige un fotograma primero",
                                Toast.LENGTH_SHORT).show();
                    }
                });
        datos.setAlCrearMp4(() -> {
                    testMode = false;
                    exportSticker();
                });
        datos.setAlReenviar(this::resendLastSticker);
        datos.setAlDuracion(this::alternarDuracion);
        datos.setAlCrear(this::createMotionAudioPack);
        datos.setAlOptimizar(this::showWebpOptimizerDialog);
        datos.setAlBuscar(() -> startActivity(
                new Intent(this, StickerFinderActivity.class)));
        datos.setAlArchivos(() -> startActivity(
                new Intent(this, FileCenterActivity.class)));
        datos.setAlTerminal(() -> startActivity(
                new Intent(this, TerminalActivity.class)));

        // Estado inicial completo antes del primer fotograma, como
        // cuando las vistas se rellenaban antes de setContentView.
        actualizarBannerActualizacion();
        actualizarEntradaModo();
        updateMotionCards();
        mostrarPantallaPrincipal(datos);
        // Toda la tipografía visible en MAYÚSCULAS y escalada según
        // TEMAS → TIPOGRAFÍA: las secciones Compose ya lo aplican al
        // pintar (UiText/AppearanceStore en cada texto), sin recorrer
        // un árbol de vistas clásicas que ya no existe.
    }

    /**
     * Aplica el tema en vivo: reconstruye la interfaz con la nueva paleta sin
     * recrear la actividad, de modo que la app no se cierra ni se reinicia.
     * Conserva el estado visible (registro, scroll, modo y fotogramas).
     */
    private void applyThemeLive() {
        String previousStatus = estadoRegistro.getTexto();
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
                pistaFotogramas("Fotograma elegido: "
                                + formatTime(previousFrameMs)
                                + " · mantén pulsada la miniatura para seleccionar y añadir.",
                        "accent");
            }
        }

        if (previousStatus != null && previousStatus.length() > 0) {
            estadoRegistro.setTexto(previousStatus);
        }
        // El desplazamiento se conserva solo: la raíz Compose reutiliza
        // el mismo ScrollState tras reconstruir la pantalla.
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
                estadoEntrega.setGuiaVisible(true);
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

    private void setStickerMode(boolean video) {
        if (stickerModeVideo != video) recordEdit();
        stickerModeVideo = video;
        estadoFotogramas.setModoVideo(video);
        if (video) estadoFotogramas.setSeleccionVisible(false);
        if (!video && fragmentVideoView != null) {
            fragmentVideoView.pause();
            if (fragmentLoop != null) fragmentVideoView.removeCallbacks(fragmentLoop);
        }
        updateFragmentUi();
        if (!exporting) {
            setStatus(video
                    ? "MODO VÍDEO\nAjusta el fragmento con los marcadores rojos."
                    : "MODO IMÁGENES\nSe usará la imagen elegida como sticker fijo.");
        }
    }

    private void fitEntregVideo() {
        if (entregVideoWidth <= 0 || entregVideoHeight <= 0) return;
        // El reproductor de ENTREGA ocupa todo el ancho disponible
        // conservando la proporción (vertical: alto hasta 1,5× el
        // ancho). El ajuste lo hace Compose con este tamaño; la guía
        // del encuadre ocupa exactamente el área del vídeo.
        estadoEntrega.setVideoAncho(entregVideoWidth);
        estadoEntrega.setVideoAlto(entregVideoHeight);
        if (entregCropGuide != null) {
            entregCropGuide.setVideoSize(entregVideoWidth, entregVideoHeight);
            entregCropGuide.setCrop(transformConfig().cropVideoAt(fragmentStartMs));
        }
    }

    /** Fin del fragmento sin repetir: etiqueta y póster coherentes. */
    private void finalizarEntrega() {
        if (entregLoop != null && entregVideoView != null) {
            entregVideoView.removeCallbacks(entregLoop);
        }
        entregPlaying = false;
        estadoEntrega.setEtiquetaReproducir("▶ REPRODUCIR");
        if (entregVideoView != null) {
            entregVideoView.pause();
            entregVideoView.seekTo((int) Math.max(0, fragmentStartMs));
        }
        estadoEntrega.setPosterVisible(true);
        estadoEntrega.setGuiaVisible(true);
    }

    /**
     * Salto −5 s/+5 s de ENTREGA. Sin vídeo no hace nada (antes ocultaba
     * el póster y dejaba la caja en negro); en pausa muestra el fotograma
     * del instante destino en vez de una caja negra.
     */
    private void saltarEntrega(int deltaMs) {
        if (selectedVideo == null || entregVideoView == null) return;
        if (entregVideoUri == null) updateEntregPlayer();
        int start = (int) Math.max(0, fragmentStartMs);
        int end = fragmentEndMs > fragmentStartMs
                ? (int) fragmentEndMs
                : (entregVideoView.getDuration() > 0
                ? entregVideoView.getDuration() : (int) sourceDurationMs);
        int destino = Math.max(start, Math.min(
                Math.max(start, end - 300),
                entregVideoView.getCurrentPosition() + deltaMs));
        entregVideoView.seekTo(destino);
        if (entregVideoView.isPlaying()) {
            estadoEntrega.setPosterVisible(false);
            return;
        }
        // En pausa: póster completo del instante destino.
        final Uri uri = selectedVideo;
        final String key = uri + "#salto#" + destino;
        entregPosterKey = key;
        estadoEntrega.setPosterVisible(true);
        estadoEntrega.setGuiaVisible(true);
        new Thread(() -> {
            try {
                Bitmap bitmap = FrameExtractor.rawFrameAt(this, uri, destino, 768);
                runOnUiThread(() -> {
                    if (key.equals(entregPosterKey)
                            && entregVideoView != null
                            && !entregVideoView.isPlaying()) {
                        estadoEntrega.setPosterBitmap(bitmap);
                    } else {
                        bitmap.recycle();
                    }
                });
            } catch (Exception ignored) {
            }
        }, "entreg-salto").start();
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
        estadoEntrega.setVistaPreviaFragmento("");
        entregVideoView.seekTo((int) Math.max(0, fragmentStartMs));
        if (entregCropGuide != null) {
            entregCropGuide.setVideoSize(entregVideoWidth, entregVideoHeight);
            entregCropGuide.setCrop(videoCrop);
        }
        updateEntregFramePreview();
        {
            final String key = selectedVideo + "#" + fragmentStartMs
                    + "#" + transformConfig().firma();
            if (!key.equals(entregPosterKey)) {
                entregPosterKey = key;
                // Póster = fotograma COMPLETO con su proporción, el mismo
                // que marca la guía; antes era un cuadrado centrado sin
                // el encuadre guardado, estirado bajo la guía, y al
                // reproducir la imagen «saltaba».
                estadoEntrega.setPosterVisible(true);
                final long posterTime = fragmentStartMs;
                final Uri posterUri = selectedVideo;
                new Thread(() -> {
                    try {
                        Bitmap bitmap = FrameExtractor.rawFrameAt(this, posterUri,
                                posterTime, 768);
                        runOnUiThread(() -> {
                            if (key.equals(entregPosterKey)
                                    && !entregVideoView.isPlaying()) {
                                estadoEntrega.setPosterBitmap(bitmap);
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
                        if (repetirVideo) {
                            // REPETIR VÍDEO: vuelve a INICIO y sigue.
                            entregVideoView.seekTo(start);
                            estadoEntrega.setPosterVisible(false);
                            entregVideoView.postDelayed(this, 100);
                        } else {
                            finalizarEntrega();
                        }
                    } else {
                        entregVideoView.postDelayed(this, 100);
                    }
                }
            };
        }
    }

    private void updateFragmentStrip() {
        java.util.List<Bitmap> tira = new ArrayList<>();
        if (!frames.isEmpty()) {
            int max = Math.min(12, frames.size());
            int step = Math.max(1, frames.size() / max);
            for (int i = 0; i < frames.size() && tira.size() < max;
                 i += step) {
                tira.add(frames.get(i).bitmap);
            }
        }
        estadoFotogramas.setTiraFragmento(tira);
    }

    /**
     * Al empezar a arrastrar INICIO/FIN, ENTREGA pasa a mostrar el
     * instante elegido. Se pausa la reproducción para que el fotograma
     * no se mueva solo y se recuerda si estaba sonando para reanudarla
     * al soltar; el centrado guardado no se toca.
     */
    private void comenzarVistaPreviaFragmento() {
        if (fragmentoVistaPreviaActiva || selectedVideo == null
                || entregVideoView == null) {
            return;
        }
        fragmentoVistaPreviaActiva = true;
        fragmentoEstabaReproduciendo = entregPlaying;
        entregPlaying = false;
        if (entregLoop != null) {
            entregVideoView.removeCallbacks(entregLoop);
        }
        entregVideoView.pause();
        if (!selectedVideo.equals(entregVideoUri)) {
            entregVideoUri = selectedVideo;
            entregVideoView.setVideoURI(selectedVideo);
        }
        estadoEntrega.setPosterVisible(false);
        estadoEntrega.setGuiaVisible(true);
    }

    /**
     * Mueve ENTREGA al extremo que se está arrastrando. La búsqueda se
     * limita a una cada 80 ms (con la última posición siempre aplicada
     * al soltar) para que el arrastre sea fluido y no se encolen
     * búsquedas exactas obsoletas.
     */
    private void mostrarVistaPreviaFragmento(
            boolean esInicio, boolean forzar) {
        mostrarVistaPreviaFragmento(esInicio, forzar, -1);
    }

    private void mostrarVistaPreviaFragmento(
            boolean esInicio, boolean forzar, int generacionPendiente) {
        if (selectedVideo == null || entregVideoView == null) {
            return;
        }
        if (generacionPendiente >= 0
                && generacionPendiente != fragmentoGeneracionBusqueda) {
            // Búsqueda tardía de una posición ya superada: se descarta
            // para que nunca pise el fotograma de la barrita actual.
            return;
        }
        final int generacion = generacionPendiente >= 0
                ? generacionPendiente
                : ++fragmentoGeneracionBusqueda;
        comenzarVistaPreviaFragmento();
        fragmentoUltimoEsInicio = esInicio;
        // INICIO/FINAL viven en la rejilla de décimas que muestra la
        // etiqueta: el fotograma buscado es exactamente ese segundo.
        final long destinoMs = esInicio
                ? fragmentStartMs : fragmentEndMs;
        estadoEntrega.setVistaPreviaFragmento(
                "VISTA PREVIA · " + (esInicio ? "INICIO " : "FINAL ")
                        + formatTime(destinoMs));
        // La guía sigue el centrado guardado en ese instante concreto,
        // incluidos sus fotogramas clave, sin modificarlo.
        if (entregCropGuide != null) {
            entregCropGuide.setCrop(
                    transformConfig().cropVideoAt(destinoMs));
        }
        long ahora = SystemClock.elapsedRealtime();
        long espera = 80L - (ahora - fragmentoUltimaBusquedaMs);
        if (!forzar && espera > 0L) {
            if (fragmentoBusquedaPendiente != null) {
                entregVideoView.removeCallbacks(fragmentoBusquedaPendiente);
            }
            fragmentoBusquedaPendiente = () ->
                    mostrarVistaPreviaFragmento(esInicio, true, generacion);
            entregVideoView.postDelayed(fragmentoBusquedaPendiente, espera);
            return;
        }
        if (fragmentoBusquedaPendiente != null) {
            entregVideoView.removeCallbacks(fragmentoBusquedaPendiente);
            fragmentoBusquedaPendiente = null;
        }
        fragmentoUltimaBusquedaMs = ahora;
        // En el FINAL pegado al fin del vídeo se busca el último
        // fotograma real (destino − 1 ms) en vez del instante de fin,
        // que ya no tiene imagen; la etiqueta sigue en su décima.
        long destinoReal = destinoMs >= sourceDurationMs
                ? Math.max(0, sourceDurationMs - 1) : destinoMs;
        entregVideoView.seekTo((int) Math.min(
                destinoReal, Integer.MAX_VALUE));
    }

    /** Décima exacta más cercana: etiqueta y fotograma coinciden. */
    private static long redondearDecima(long ms) {
        return Math.max(0, ((ms + 50) / 100) * 100);
    }

    /** Al soltar: fotograma final exacto y estado de reproducción previo. */
    private void terminarVistaPreviaFragmento(boolean esInicio) {
        if (!fragmentoVistaPreviaActiva) {
            return;
        }
        mostrarVistaPreviaFragmento(esInicio, true);
        boolean reanudar = fragmentoEstabaReproduciendo;
        fragmentoVistaPreviaActiva = false;
        fragmentoEstabaReproduciendo = false;
        if (reanudar && selectedVideo != null && entregVideoView != null) {
            entregPlaying = true;
            estadoEntrega.setEtiquetaReproducir("⏸ PAUSA");
            estadoEntrega.setPosterVisible(false);
            estadoEntrega.setGuiaVisible(false);
            entregVideoView.seekTo((int) Math.min(
                    fragmentStartMs, Integer.MAX_VALUE));
            entregVideoView.start();
            if (entregLoop != null) {
                entregVideoView.removeCallbacks(entregLoop);
                entregVideoView.postDelayed(entregLoop, 100L);
            }
        } else {
            // Queda pausado en el extremo elegido, visible para revisar
            // el recorte; la etiqueta se limpia al reproducir o cambiar
            // de vídeo (updateEntregPlayer).
            estadoEntrega.setEtiquetaReproducir("▶ REANUDAR");
        }
    }

    private void updateFragmentBars() {
        if (sourceDurationMs <= 0) return;
        // Primero la rejilla de décimas y luego el progreso redondeado
        // al paso más cercano: pulgar, etiqueta y fotograma coinciden.
        updateFragmentText();
        estadoFotogramas.setInicioProgreso((int) Math.max(0,
                Math.min(10000, (fragmentStartMs * 10000
                        + sourceDurationMs / 2) / sourceDurationMs)));
        estadoFotogramas.setFinProgreso((int) Math.max(0,
                Math.min(10000, (fragmentEndMs * 10000
                        + sourceDurationMs / 2) / sourceDurationMs)));
    }

    private void updateFragmentText() {
        if (sourceDurationMs <= 0) return;
        // INICIO/FINAL siempre en décimas exactas, las que enseña
        // formatTime: sin desfase entre etiqueta, segundos
        // INICIO/FINAL/FRAGMENTO y el fotograma de la vista previa.
        fragmentStartMs = redondearDecima(
                Math.max(0, Math.min(fragmentStartMs, sourceDurationMs)));
        long finLimitado = Math.max(300,
                Math.min(fragmentEndMs, sourceDurationMs));
        if (finLimitado >= sourceDurationMs) {
            // FINAL al final del vídeo: última décima con imagen.
            long ultimaDecima = (sourceDurationMs / 100) * 100;
            fragmentEndMs = ultimaDecima >= 300
                    ? ultimaDecima : sourceDurationMs;
        } else {
            fragmentEndMs = Math.max(300, redondearDecima(finLimitado));
        }
        if (fragmentStartMs > fragmentEndMs - 300) {
            fragmentStartMs = Math.max(0, fragmentEndMs - 300);
        }
        estadoFotogramas.setFragmentoInfo("INICIO " + formatTime(fragmentStartMs)
                + " · FINAL " + formatTime(fragmentEndMs) + " · FRAGMENTO "
                + formatTime(fragmentEndMs - fragmentStartMs));
        // Cada barrita se identifica con sus segundos en tiempo real.
        estadoFotogramas.setInicioEtiqueta(
                "INICIO " + formatTime(fragmentStartMs));
        estadoFotogramas.setFinalEtiqueta(
                "FINAL " + formatTime(fragmentEndMs));
        estadoFotogramas.setInicioFraccion(
                fragmentStartMs / (float) sourceDurationMs);
        estadoFotogramas.setFinFraccion(
                fragmentEndMs / (float) sourceDurationMs);
        updateMotionCards();
    }

    private void updateFragmentUi() {
        // Modo VÍDEO de FOTOGRAMAS: tira horizontal de fotogramas.
        estadoFotogramas.setVideoUri(
                selectedVideo == null ? null : selectedVideo.toString());
        if (entregVideoWidth > 0 && entregVideoHeight > 0) {
            estadoFotogramas.setVideoAncho(entregVideoWidth);
            estadoFotogramas.setVideoAlto(entregVideoHeight);
        }
        boolean visible = stickerModeVideo && selectedVideo != null && sourceDurationMs > 0;
        // Modo VÍDEO de FOTOGRAMAS: tira horizontal de fotogramas
        // encima de los botones IMÁGENES/VÍDEO, igual que la tira
        // de imágenes y con el mismo tamaño (sin cuadro grande de
        // vídeo). Dejar la tira presionada abre el menú del vídeo;
        // INICIO/FINAL solo tras seleccionar Cortar vídeo.
        estadoFotogramas.setFragmentoVisible(visible);
        if (!visible) {
            estadoFotogramas.setCorteVisible(false);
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
        updateFragmentStrip();
        updateFragmentBars();
        updateMotionCards();
    }

    /** Pista de FOTOGRAMAS (antes `framesHint`): texto y color por rol. */
    private void pistaFotogramas(String texto, String colorRol) {
        estadoFotogramas.setPistaTexto(texto);
        estadoFotogramas.setPistaColorRol(colorRol);
    }

    // ------------------------------------------------- historial universal

    /** Instantánea completa del proyecto de edición. */
    private EditHistory.State captureEditState() {
        List<Long> times = new ArrayList<>();
        for (FrameExtractor.Frame frame : frames) times.add(frame.timeMs);
        return new EditHistory.State(selectedVideo, sourceDurationMs,
                fragmentStartMs, fragmentEndMs, videoCrop, videoTrack,
                frameCrops, times, new ArrayList<>(motionSelectedDurations),
                motionSegmentSeconds, stickerModeVideo, selectedFrameIndex,
                selectedFrameMs, new ArrayList<>(selectedFrames),
                deleteFrameMode);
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
     * de edición (Compose desde 2.65.37), que lee canUndo/canRedo al
     * abrirse; no hay vistas que refrescar.
     */
    private void updateHistoryButtons() {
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
            // 22: también lo visible — fotograma elegido, selección,
            // modo eliminar y póster (se invalida y se regenera).
            selectedFrameIndex = state.selectedFrameIndex;
            selectedFrameMs = state.selectedFrameMs;
            selectedFrames.clear();
            selectedFrames.addAll(state.selectedFrameIndices);
            deleteFrameMode = state.deleteFrameMode;
            entregPosterKey = null;
            estadoEntrega.setPosterBitmap(null);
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
            estadoFotogramas.setModoVideo(stickerModeVideo);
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
            pistaFotogramas("Selecciona un vídeo para extraer los fotogramas.", "muted");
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
        pistaFotogramas("Restaurando fotogramas…", "muted");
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
                selectedFrames.removeIf(i -> i < 0 || i >= frames.size());
                populateFrames();
                updateFragmentStrip();
                if (frames.isEmpty()) {
                    selectedFrameIndex = -1;
                    pistaFotogramas(failure == null ? "No quedan fotogramas." : "No se pudieron restaurar: " + failure, "amber");
                } else {
                    int index = state.selectedFrameIndex >= 0
                            && state.selectedFrameIndex < frames.size()
                            ? state.selectedFrameIndex
                            : Math.max(0, Math.min(frames.size() / 2,
                                    frames.size() - 1));
                    if (selectedFrames.isEmpty()) {
                        selectSingleFrame(index);
                    } else {
                        selectedFrameIndex = index;
                        selectedFrameMs = frames.get(index).timeMs;
                        populateFrames();
                        loadFramePreview(index);
                    }
                    pistaFotogramas("Fotogramas restaurados · toca uno o mantén pulsado.", "muted");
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
        estadoEntrega.setEtiquetaReproducir("▶ REPRODUCIR");
        if (fragmentVideoView != null) {
            if (fragmentLoop != null) fragmentVideoView.removeCallbacks(fragmentLoop);
            fragmentVideoView.pause();
            fragmentVideoView.seekTo(0);
        }
        updateFragmentUi();
        updateEntregPlayer();
        estadoEntrega.setPosterVisible(true);
        if (entregCropGuide != null) {
            entregCropGuide.setCrop(videoCrop);
            estadoEntrega.setGuiaVisible(true);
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
        // Fase 4 (2.65.37): lo pinta Compose (DialogosInternosCompose)
        // con la misma cabecera, filas y acciones; al cerrarse se
        // reanuda la vista previa como antes.
        FrameExtractor.Frame nearest = null;
        long best = Long.MAX_VALUE;
        for (FrameExtractor.Frame frame : frames) {
            long diff = Math.abs(frame.timeMs - fragmentStartMs);
            if (diff < best) {
                best = diff;
                nearest = frame;
            }
        }
        java.util.List<DialogosInternosCompose.FilaMenuEdicion> filas =
                new ArrayList<>();
        filas.add(new DialogosInternosCompose.FilaMenuEdicion(
                "✂", "Cortar vídeo",
                "Mover INICIO y FINAL: el recorte se aplica solo a la "
                        + "segmentación y la creación", "accent",
                this::showFragmentDialog));
        DialogosInternosCompose.FilaMenuEdicion deshacer =
                new DialogosInternosCompose.FilaMenuEdicion(
                        "⤺", "Deshacer cambios",
                        "Revertir la última edición de cualquier herramienta",
                        "green", this::undoEdit);
        deshacer.habilitada = editHistory.canUndo();
        filas.add(deshacer);
        DialogosInternosCompose.FilaMenuEdicion rehacer =
                new DialogosInternosCompose.FilaMenuEdicion(
                        "⤻", "Rehacer cambios",
                        "Recuperar la edición deshecha",
                        "green", this::redoEdit);
        rehacer.habilitada = editHistory.canRedo();
        filas.add(rehacer);
        filas.add(new DialogosInternosCompose.FilaMenuEdicion(
                "◎", "Restablecer encuadre",
                "Centra el encuadre y borra también los encuadres "
                        + "individuales y el seguimiento (se puede deshacer)",
                "muted",
                () -> deshacerCambiosVideo(null)));
        filas.add(new DialogosInternosCompose.FilaMenuEdicion(
                "▣", "Guardar fragmento como vídeo",
                "Guardar solo el fragmento elegido en un archivo", "amber",
                this::cutVideoFragment));
        filas.add(new DialogosInternosCompose.FilaMenuEdicion(
                "⌫", "Eliminar vídeo",
                "Quitar el vídeo de la app", "red",
                this::removeSelectedVideo));
        DialogosInternosCompose.mostrarMenuEdicion(this,
                nearest == null ? null : nearest.bitmap,
                "VÍDEO · " + formatTime(fragmentStartMs),
                filas, true,
                () -> {
                    if (stickerModeVideo && selectedVideo != null
                            && fragmentVideoView != null) {
                        fragmentVideoView.start();
                    }
                });
    }

    private void showFragmentDialog() {
        if (selectedVideo == null || sourceDurationMs <= 0) return;
        // Cortar vídeo seleccionado: desde ahora se ven las barras
        // INICIO/FINAL y las marcas rojas de la tira.
        estadoFotogramas.setCorteVisible(true);
        // El diálogo lleva su propio reproductor de vista previa; el de
        // ENTREGA se pausa y se restaura tal cual si se cancela, o se
        // reanuda desde el nuevo inicio si se aplica el fragmento.
        final boolean estabaReproduciendo = entregPlaying;
        final int posicionPrevia = entregVideoView == null
                ? (int) Math.max(0, fragmentStartMs)
                : entregVideoView.getCurrentPosition();
        final String etiquetaPrevia =
                estadoEntrega.getEtiquetaReproducir();
        final boolean[] aplicado = {false};
        final boolean[] restaurado = {false};
        entregPlaying = false;
        if (entregVideoView != null) {
            if (entregLoop != null) {
                entregVideoView.removeCallbacks(entregLoop);
            }
            entregVideoView.pause();
        }
        Runnable restaurar = () -> {
            if (restaurado[0]) return;
            restaurado[0] = true;
            if (entregVideoView == null) return;
            // Con recorte autoaplicado se reanuda desde el nuevo
            // INICIO; sin tocar las barritas, desde donde estaba.
            entregVideoView.seekTo(aplicado[0]
                    ? (int) Math.max(0, fragmentStartMs)
                    : Math.max(0, posicionPrevia));
            estadoEntrega.setEtiquetaReproducir(etiquetaPrevia);
            if (estabaReproduciendo) {
                entregPlaying = true;
                estadoEntrega.setPosterVisible(false);
                estadoEntrega.setGuiaVisible(false);
                entregVideoView.start();
                if (entregLoop != null) {
                    entregVideoView.removeCallbacks(entregLoop);
                    entregVideoView.postDelayed(entregLoop, 100L);
                }
            }
        };
        android.app.Dialog dialogo =
                DialogosInternosCompose.mostrarFragmento(this,
                fragmentStartMs, fragmentEndMs, sourceDurationMs,
                selectedVideo, estadoFotogramas.getTiraFragmento(),
                this::formatTime,
                (inicio, fin) -> {
                    // Autoaplicado al mover cada barrita, sin
                    // confirmar: el recorte manda ya en la
                    // segmentación/creación. El historial se registra
                    // una sola vez por apertura del menú.
                    if (!aplicado[0]) {
                        aplicado[0] = true;
                        recordEdit();
                    }
                    fragmentStartMs = inicio;
                    fragmentEndMs = fin;
                    updateFragmentUi();
                },
                restaurar);
        if (dialogo == null) {
            restaurar.run();
        }
    }

    /** Devuelve true si hubo que copiar el original sin recodificar. */
    private boolean cutToFile(Uri uri, StickerTransformConfig transform,
                              File output, long startMs, long endMs)
            throws Exception {
        long maxUs = Math.max(300_000L, (endMs - startMs) * 1000L);
        try {
            // Corte exacto y reproducible en 512×512 con audio, sobre el
            // vídeo/encuadre capturados al pulsar (no los de después).
            StickerTranscoder.transcode(this, uri, output, false,
                    maxUs, startMs * 1000L, transform, null);
            return false;
        } catch (Exception first) {
            // Si el vídeo no tiene audio o el transcodificador falla,
            // se copia el fragmento original sin recodificar: no
            // garantiza 512×512 ni audio, y se avisa al terminar.
            VideoTrimmer.trim(this, uri, output, startMs * 1000L,
                    endMs * 1000L);
            return true;
        }
    }

    private void cutVideoFragment() {
        if (bloquearSiOcupada()) return;
        if (selectedVideo == null || sourceDurationMs <= 0) return;
        // Foto inmutable al pulsar + bloqueo global mientras corta:
        // cambiar de vídeo/encuadre a mitad ya no corta otro vídeo.
        final Uri fotoUri = selectedVideo;
        final StickerTransformConfig fotoTransform = transformConfig();
        final long start = Math.max(0, fragmentStartMs);
        final long end = Math.min(sourceDurationMs, fragmentEndMs);
        if (end - start < 300) {
            uiToast( "Selecciona un fragmento válido", Toast.LENGTH_LONG).show();
            return;
        }
        exporting = true;
        disablePackButtons(true);
        updateUi();
        final Dialog progress = importProgress("Cortando vídeo…");
        new Thread(() -> {
            File temp = null;
            try {
                temp = new File(getCacheDir(),
                        "cut_" + System.currentTimeMillis() + ".mp4");
                final boolean copiaOriginal =
                        cutToFile(fotoUri, fotoTransform, temp, start, end);
                publishedUri = null;
                final Uri cutUri = publishToGallery(temp);
                final File finalTemp = temp;
                final Uri finalCut = cutUri;
                runOnUiThread(() -> {
                    progress.dismiss();
                    exporting = false;
                    disablePackButtons(false);
                    if (!fotoUri.equals(selectedVideo)) {
                        // El vídeo cambió pese al bloqueo: no pisarlo.
                        setStatus("VÍDEO CORTADO\nGuardado en la galería; "
                                + "no se cargó porque cambiaste de vídeo.");
                        finalTemp.delete();
                        updateUi();
                        return;
                    }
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
                            + " · guardado en la galería."
                            + (copiaOriginal
                            ? "\n⚠ Copia del original sin recodificar: "
                            + "no garantiza 512×512 ni audio."
                            : ""));
                    finalTemp.delete();
                });
            } catch (Exception e) {
                if (temp != null) temp.delete();
                final String text = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    exporting = false;
                    disablePackButtons(false);
                    updateUi();
                    uiToast( "No se pudo cortar: " + text,
                            Toast.LENGTH_LONG).show();
                });
            }
        }, "video-cut").start();
    }

    private void removeSelectedVideo() {
        if (bloquearSiOcupada()) return;
        // Invalida sonda y extracción en curso: una tardía no resucita
        // el vídeo eliminado.
        cargaToken++;
        probeToken++;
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
        reiniciarProgresoVisible();
        updateFragmentUi();
        estadoFuente.setTexto("SIN ARCHIVO\n—");
        estadoFuente.setColorRol("muted");
        pistaFotogramas("Selecciona un vídeo para extraer los fotogramas.", "muted");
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
    private int menuResultadoIntentos;
    private Dialog menuResultadoDialogo;
    private boolean menuResultadoInteractuado;

    // El menú de resultado pendiente también se guarda en preferencias:
    // si la actividad se recrea (tema, rotación) o el proceso muere
    // entre el 100 % y la apertura, al volver se abre igualmente. Solo
    // se borra cuando la ventana quedó verificada visible o el usuario
    // la cerró; nunca se reabre tras un cierre del usuario.
    private static final String PREF_MENU_PACK = "menu_resultado_pack";
    private static final String PREF_MENU_ZIP = "menu_resultado_zip";
    private static final String PREF_MENU_MEDIA = "menu_resultado_media";
    private static final String PREF_MENU_PARES = "menu_resultado_pares";
    private static final String PREF_MENU_TOTAL = "menu_resultado_total";
    private static final String PREF_MENU_FALLOS = "menu_resultado_fallos";
    private static final String PREF_MENU_CUANDO = "menu_resultado_cuando";

    private void guardarMenuResultadoPendiente(StickerPackBuilder.Pack pack,
                                               File zip, File motionMedia,
                                               int pares, int total,
                                               java.util.List<String> fallos) {
        prefs.edit()
                .putString(PREF_MENU_PACK, pack.id)
                .putString(PREF_MENU_ZIP, zip.getAbsolutePath())
                .putString(PREF_MENU_MEDIA, motionMedia == null
                        ? "" : motionMedia.getAbsolutePath())
                .putInt(PREF_MENU_PARES, pares)
                .putInt(PREF_MENU_TOTAL, total)
                .putString(PREF_MENU_FALLOS, fallos == null
                        ? "" : String.join("\n", fallos))
                .putLong(PREF_MENU_CUANDO, System.currentTimeMillis())
                .apply();
    }

    private void borrarMenuResultadoPendiente() {
        prefs.edit()
                .remove(PREF_MENU_PACK).remove(PREF_MENU_ZIP)
                .remove(PREF_MENU_MEDIA).remove(PREF_MENU_PARES)
                .remove(PREF_MENU_TOTAL).remove(PREF_MENU_FALLOS)
                .remove(PREF_MENU_CUANDO)
                .apply();
    }

    /** Reabre el menú guardado si la actividad/proceso murió antes. */
    private void reabrirMenuResultadoGuardado() {
        if (menuResultadoPendiente != null) return;
        if (menuResultadoDialogo != null && menuResultadoDialogo.isShowing()) {
            return;
        }
        String packId = prefs.getString(PREF_MENU_PACK, null);
        String zipPath = prefs.getString(PREF_MENU_ZIP, null);
        if (packId == null || zipPath == null) return;
        long cuando = prefs.getLong(PREF_MENU_CUANDO, 0L);
        if (System.currentTimeMillis() - cuando > 24L * 60 * 60 * 1000) {
            borrarMenuResultadoPendiente();
            return;
        }
        StickerPackBuilder.Pack pack = StickerPackBuilder.load(this, packId);
        File zip = new File(zipPath);
        if (pack == null || pack.stickers == null || pack.stickers.isEmpty()
                || !zip.isFile() || zip.length() <= 0) {
            borrarMenuResultadoPendiente();
            return;
        }
        String mediaPath = prefs.getString(PREF_MENU_MEDIA, "");
        File media = mediaPath == null || mediaPath.isEmpty()
                ? null : new File(mediaPath);
        if (media != null && !media.isFile()) media = null;
        int pares = prefs.getInt(PREF_MENU_PARES, 0);
        int total = prefs.getInt(PREF_MENU_TOTAL, pack.stickers.size());
        String fallosTexto = prefs.getString(PREF_MENU_FALLOS, "");
        java.util.List<String> fallos = new ArrayList<>();
        if (fallosTexto != null && !fallosTexto.isEmpty()) {
            fallos.addAll(java.util.Arrays.asList(fallosTexto.split("\n")));
        }
        // Primer par guardado junto al pack, como en la creación.
        SoundStickerWriter.SoundSticker primero = null;
        File dir = StickerPackBuilder.dir(this, pack.id);
        File webp = new File(dir, "sound_sticker_1.webp");
        File ogg = new File(dir, "sound_sticker_1.ogg");
        if (pares > 0 && webp.isFile() && ogg.isFile()) {
            primero = new SoundStickerWriter.SoundSticker();
            primero.webp = webp;
            primero.ogg = ogg;
            primero.audioBytes = ogg.length();
            primero.sha256 = SoundStickerWriter.sha256Declarado(webp);
        }
        final SoundStickerWriter.SoundSticker primeroFinal = primero;
        final File mediaFinal = media;
        trace("menu resultado guardado: reabriendo pack " + pack.id);
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> mostrarMenuResultado(pack, zip, primeroFinal,
                        mediaFinal, pares, total, fallos), 400);
    }

    /**
     * Muestra el menú de «Sticker con audio» al terminar la creación,
     * al llegar al 100 %. No basta con que show() no lance: la ventana
     * se verifica visible (adjunta y con altura real) unos instantes
     * después; si se cerró sola o quedó colapsada sin que el usuario
     * la tocara, se reintenta. Si la actividad estaba en segundo plano
     * o se recreó, queda pendiente —también en preferencias— y se abre
     * al volver a primer plano: nunca desaparece en silencio.
     */
    private void mostrarMenuResultado(final StickerPackBuilder.Pack pack,
                                      final File zip,
                                      final SoundStickerWriter.SoundSticker sound,
                                      final File motionMedia,
                                      final int pares, final int total,
                                      final java.util.List<String> fallos) {
        // Validar antes de intentar mostrar: un error permanente se
        // dice en pantalla, no se reintenta en silencio para siempre.
        if (pack == null || pack.stickers == null || pack.stickers.isEmpty()
                || zip == null || !zip.isFile() || zip.length() <= 0) {
            menuResultadoPendiente = null;
            menuResultadoIntentos = 0;
            borrarMenuResultadoPendiente();
            setStatus("MENÚ DE RESULTADO NO DISPONIBLE\n"
                    + "El pack o su ZIP no están completos; vuelve a crearlo.");
            uiToast("No se pudo mostrar el menú de resultado: "
                    + "pack o ZIP incompleto", Toast.LENGTH_LONG).show();
            return;
        }
        guardarMenuResultadoPendiente(pack, zip, motionMedia, pares, total,
                fallos);
        Dialog dialogo = null;
        String error = null;
        try {
            dialogo = showMotionAudioResult(pack, zip, sound, motionMedia,
                    pares, total, fallos);
        } catch (Throwable e) {
            if (e instanceof VirtualMachineError
                    && !(e instanceof StackOverflowError)) throw (Error) e;
            error = e.getMessage() == null
                    ? e.getClass().getSimpleName() : e.getMessage();
            trace("menu resultado error: " + e);
        }
        if (dialogo != null && dialogo.isShowing()) {
            menuResultadoDialogo = dialogo;
            menuResultadoInteractuado = false;
            // Cualquier toque o tecla del usuario marca cierre suyo:
            // la verificación no debe reabrir lo que él cerró.
            if (dialogo.getWindow() != null) {
                dialogo.getWindow().getDecorView().setOnTouchListener(
                        (v, evento) -> {
                            menuResultadoInteractuado = true;
                            // Accesibilidad: el toque se anuncia como
                            // clic para lectores de pantalla.
                            if (evento.getAction()
                                    == android.view.MotionEvent.ACTION_UP) {
                                v.performClick();
                            }
                            return false;
                        });
            }
            dialogo.setOnKeyListener((d, codigo, evento) -> {
                menuResultadoInteractuado = true;
                return false;
            });
            final Dialog dialogoFinal = dialogo;
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (menuResultadoDialogo != dialogoFinal) return;
                View decor = dialogoFinal.getWindow() == null ? null
                        : dialogoFinal.getWindow().getDecorView();
                boolean visible = dialogoFinal.isShowing() && decor != null
                        && decor.isAttachedToWindow()
                        && decor.getHeight() > 0
                        && decor.getVisibility() == View.VISIBLE;
                if (visible) {
                    // Verificado en pantalla: ya no está pendiente.
                    menuResultadoPendiente = null;
                    menuResultadoIntentos = 0;
                    borrarMenuResultadoPendiente();
                    trace("menu resultado visible verificado");
                    return;
                }
                menuResultadoDialogo = null;
                if (menuResultadoInteractuado) {
                    // Lo cerró el usuario: no reabrir.
                    menuResultadoPendiente = null;
                    menuResultadoIntentos = 0;
                    borrarMenuResultadoPendiente();
                    return;
                }
                // Se «mostró» pero no se ve (colapsado o cerrado solo):
                // antes esto se daba por bueno y el menú no aparecía.
                trace("menu resultado no visible tras mostrar; reintentando");
                try {
                    dialogoFinal.dismiss();
                } catch (RuntimeException ignored) {
                }
                reintentarMenuResultado(pack, zip, sound, motionMedia,
                        pares, total, fallos,
                        "la ventana del menú no quedó visible");
            }, 800);
            return;
        }
        reintentarMenuResultado(pack, zip, sound, motionMedia, pares,
                total, fallos, error);
    }

    private void reintentarMenuResultado(final StickerPackBuilder.Pack pack,
                                         final File zip,
                                         final SoundStickerWriter.SoundSticker sound,
                                         final File motionMedia,
                                         final int pares, final int total,
                                         final java.util.List<String> fallos,
                                         String error) {
        menuResultadoIntentos++;
        if (menuResultadoIntentos <= 5) {
            // La ventana puede fallar transitoriamente (segundo plano,
            // token aún no válido, diálogo de actualización encima):
            // reintentar con espera y también al volver a primer
            // plano, nunca dar el menú por perdido al primer fallo.
            menuResultadoPendiente = () -> mostrarMenuResultado(pack, zip,
                    sound, motionMedia, pares, total, fallos);
            trace("menu resultado pendiente, reintento "
                    + menuResultadoIntentos);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (menuResultadoPendiente != null
                        && getLifecycle().getCurrentState().isAtLeast(
                                androidx.lifecycle.Lifecycle.State.RESUMED)) {
                    Runnable pendiente = menuResultadoPendiente;
                    menuResultadoPendiente = null;
                    pendiente.run();
                }
            }, 700L * menuResultadoIntentos);
            return;
        }
        menuResultadoPendiente = null;
        menuResultadoIntentos = 0;
        borrarMenuResultadoPendiente();
        String detalle = error != null ? error
                : "la ventana no pudo mostrarse";
        setStatus("MENÚ DE RESULTADO NO DISPONIBLE\n" + detalle
                + "\nEl pack quedó creado; ábrelo con «MENÚ».");
        uiToast("No se pudo mostrar el menú de resultado: " + detalle,
                Toast.LENGTH_LONG).show();
    }

    private void showThemeDialog() {
        // Fase 4: TEMA, PERSONALIZAR COLORES, estilo por opción y
        // selector de color los pinta Compose (TemaCompose) con
        // repintado en tiempo real sin cerrar la ventana; aplicar
        // sigue pasando por applyThemeLive como antes.
        temaDialog = TemaCompose.mostrarTema(this,
                this::applyThemeLive,
                () -> startActivityForResult(new android.content.Intent(
                        this, ThemePresetActivity.class),
                        REQUEST_THEME_PRESET));
    }

    /** Refresca la entrada MODO de la cabecera sin reconstruir la pantalla. */
    private void actualizarEntradaModo() {
        String modo = ModoOperacion.INSTANCE.leer(this);
        boolean offline = ModoOperacion.OFFLINE.equals(modo);
        boolean online = ModoOperacion.ONLINE.equals(modo);
        estadoModo.setTexto(offline ? "MODO: OFFLINE"
                : online ? "MODO: ONLINE" : "MODO: SIN ELEGIR");
        estadoModo.setColorRol(offline ? "green" : online ? "accent" : "amber");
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
        // Detectar y anunciar funciona también en OFFLINE: es solo una
        // consulta de lectura y el diálogo; nada se descarga ni se
        // instala sin aceptación. La puerta OFFLINE dejaba la detección
        // muda y la app instalada no avisaba de versiones nuevas.
        long ahora = System.currentTimeMillis();
        if (!Actualizaciones.INSTANCE.debeComprobar(
                ahora, ultimaComprobacionActualizacion,
                proximaComprobacionActualizacion, forzar,
                comprobandoActualizacion)) return;
        if (comprobandoActualizacion) return;
        comprobandoActualizacion = true;
        ultimaComprobacionActualizacion = ahora;
        new Thread(() -> {
            try {
                Actualizaciones.Info info = Actualizaciones.INSTANCE.comprobarBloqueante(this);
                fallosActualizacion = 0;
                proximaComprobacionActualizacion = 0;
                // «AHORA NO» solo vale para esta apertura: el descarte
                // persistido de versiones anteriores ya no bloquea el
                // aviso y se limpia para que no resucite.
                prefs.edit().remove(PREF_UPDATE_DISMISSED).apply();
                if (info == null) {
                    // Banner obsoleto fuera: ya no hay actualización.
                    VigilanteActualizacionGlobal.INSTANCE.registrarInfo(null);
                    runOnUiThread(() -> {
                        actualizacionInfo = null;
                        actualizarBannerActualizacion();
                    });
                    return;
                }
                VigilanteActualizacionGlobal.INSTANCE.registrarInfo(info);
                runOnUiThread(() -> {
                    actualizacionInfo = info;
                    actualizarBannerActualizacion();
                    // Solo avisar: la descarga e instalación empiezan
                    // únicamente si el usuario acepta en el diálogo.
                    if (!VigilanteActualizacionGlobal.INSTANCE
                                    .yaMostrada(info.getVersion())
                            && !isFinishing() && !isDestroyed()
                            && showUpdateDialog(info)) {
                        // Solo se marca como mostrado si el diálogo quedó
                        // realmente visible; un intento fallido en una
                        // transición ya no quema el aviso para siempre.
                        versionDialogoActualizacionMostrada = info.getVersion();
                    }
                });
            } catch (Exception e) {
                // Reintento al minuto con la app abierta; al volver a
                // primer plano se fuerza y esta espera no bloquea.
                fallosActualizacion = Math.min(fallosActualizacion + 1, 6);
                long espera = 60_000L;
                proximaComprobacionActualizacion =
                        System.currentTimeMillis() + espera;
                runOnUiThread(() -> setStatus("ACTUALIZACIONES\n"
                        + "No se pudo consultar GitHub Releases: " + e.getMessage()
                        + "\nLas funciones locales no se ven afectadas."));
            } finally {
                comprobandoActualizacion = false;
            }
        }, "buscar-actualizacion").start();
    }

    private void actualizarBannerActualizacion() {
        // Sin actualización la raíz Compose no pinta el banner ni deja
        // su margen, como la vista GONE clásica.
        estadoBanner.setInfo(actualizacionInfo);
    }

    /** Detalle: notas completas, metadatos y descarga verificada. */
    private boolean showUpdateDialog(final Actualizaciones.Info info) {
        return showUpdateDialog(info, false);
    }

    private boolean showUpdateDialog(
            final Actualizaciones.Info info, boolean forzar) {
        // Fase 1: ventana única compartida con Información y el resto
        // de pantallas (mismo composable, mismos textos y progreso
        // 0-100); detectar y avisar no descarga ni instala nada.
        VigilanteActualizacionGlobal.INSTANCE.registrarInfo(info);
        boolean mostrado = AyudaModoActualizacionCompose
                .mostrarActualizacionInfo(this, info, () -> {
                    // «AHORA NO» ya se recordó para esta versión (80);
                    // aquí solo se limpia el banner principal.
                    if (actualizacionInfo != null
                            && actualizacionInfo.getVersion()
                                    .equals(info.getVersion())) {
                        actualizacionInfo = null;
                        actualizarBannerActualizacion();
                    }
                }, forzar);
        if (mostrado) {
            VigilanteActualizacionGlobal.INSTANCE
                    .marcarMostrada(info.getVersion());
        }
        return mostrado;
    }

    /** Asistente del primer arranque: una elección explícita, sin adivinar. */
    private void mostrarSelectorModoSiHaceFalta() {
        if (ModoOperacion.INSTANCE.elegido(this)) return;
        // Se pospone a que la raíz Compose esté adjunta a la ventana,
        // como antes se posponía con el ScrollView clásico.
        getWindow().getDecorView().post(() -> showModoDialog(true));
    }

    /**
     * Selector de modo. Cambiar de modo no mueve, duplica ni recodifica nada:
     * los mismos motores locales siguen disponibles y solo cambia qué funciones
     * de red se consideran habilitadas.
     */
    private void showModoDialog(final boolean inicial) {
        // Fase 4: lo pinta Compose con los mismos textos y opciones.
        AyudaModoActualizacionCompose.mostrarModo(this, inicial,
                ModoOperacion.INSTANCE.leer(this),
                modo -> {
                    ModoOperacion.INSTANCE.guardar(this, modo);
                    actualizarEntradaModo();
                    if (ModoOperacion.OFFLINE.equals(modo)) {
                        // Se detiene el fondo y cesan las consultas de red.
                        new Thread(() -> WhatsAppFondoManager.INSTANCE
                                .ejecutarBloqueante(this, "detener"),
                                "detener-fondo-offline").start();
                        setStatus("MODO OFFLINE COMPLETO\n"
                                + "Funciones locales idénticas y sin conexión.\n"
                                + "WhatsApp y actualizaciones requieren Internet.");
                    } else {
                        buscarActualizacion(true);
                        setStatus("MODO ONLINE COMPLETO\n"
                                + "Funciones locales y de red habilitadas.\n"
                                + "Ningún dato existente se modificó.");
                    }
                },
                () -> setStatus("MODO SIN ELEGIR\n"
                        + "Puedes elegirlo en cualquier momento con MODO, en la cabecera."));
    }

    private void showHelp(String title, String message) {
        // Fase 4: lo pinta Compose con la misma cabecera y texto.
        AyudaModoActualizacionCompose.mostrarAyuda(this, title, message);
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

    // --------------------------------------------------------------- estado

    private void updateUi() {
        boolean ready = exportedFile != null && exportedFile.isFile();
        boolean hasVideo = selectedVideo != null && sourceDurationMs > 0;
        boolean hasFrames = hasVideo && !frames.isEmpty();
        if (selectedVideo == null) {
            estadoFuente.setTexto("SIN ARCHIVO\n—");
        }
        estadoFotogramas.setExportarHabilitado(
                selectedVideo != null && !exporting);
        estadoPreparar.setCrearHabilitado(hasVideo && !exporting);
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

    /** true si hay una creación en curso y la acción queda bloqueada. */
    private boolean bloquearSiOcupada() {
        if (!exporting) return false;
        uiToast("Espera a que termine la creación en curso",
                Toast.LENGTH_SHORT).show();
        return true;
    }

    private void pickVideo() {
        if (bloquearSiOcupada()) return;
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
                // La ventana TEMA (Compose) sigue abierta debajo y se
                // repinta sola con el tema nuevo, sin cerrarla.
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
                pendingPackId = null;
                pendingPackPackage = null;
                pendingPackEstadoPrevio = -1;
                MediaTrace.log(this, "PACK-ADD-RESULT", "rejected id=" + packId
                        + " error=" + validationError);
                return;
            }
            setStatus("COMPROBANDO INCORPORACIÓN…\nConsultando el provider público "
                    + "de WhatsApp para «" + packId + "».");
            final int estadoPrevio = pendingPackEstadoPrevio;
            final boolean animadoPendiente = pendingPackAnimated;
            final int resultadoFinal = resultCode;
            // Pendientes limpios desde ya: un resultado tardío o repetido
            // no se atribuye a otro pack.
            pendingPackAnimated = false;
            pendingPackId = null;
            pendingPackPackage = null;
            pendingPackEstadoPrevio = -1;
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                int state = WhatsAppStickerApi.queryWhitelist(this, pkg, packId);
                String targetLabel = pkg != null && pkg.endsWith(".w4b")
                        ? "WhatsApp Business" : "WhatsApp";
                if (state == WhatsAppStickerApi.WHITELIST_ADDED
                        && estadoPrevio == WhatsAppStickerApi.WHITELIST_ADDED
                        && resultadoFinal != RESULT_OK) {
                    // Ya estaba añadido y se canceló: no es un éxito nuevo.
                    setStatus("PACK YA ESTABA AÑADIDO\n" + targetLabel
                            + " ya tenía el pack antes de esta operación y la "
                            + "confirmación se canceló; no se añadió de nuevo.");
                } else if (state == WhatsAppStickerApi.WHITELIST_ADDED) {
                    setStatus("PACK AÑADIDO Y VERIFICADO\n" + targetLabel
                            + " confirma el pack mediante su provider público.\n"
                            + (animadoPendiente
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
                        + pkg + " resultCode=" + resultadoFinal + " whitelist=" + state
                        + " previo=" + estadoPrevio);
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
        if (uri == null || bloquearSiOcupada()) return;
        cargaToken++;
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
        reiniciarProgresoVisible();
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
        final int tokenCarga = cargaToken;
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
                if (token != probeToken || tokenCarga != cargaToken
                        || !uri.equals(selectedVideo)) return;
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
                estadoFuente.setTexto(name + "\n" + finalDetails + sizeText
                        + "\nORIGINAL · SIN RECOMPRIMIR");
                estadoFuente.setColorRol(finalHasAudio ? "muted" : "amber");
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

        // Foto inmutable de todo lo que usa el hilo.
        final Uri input = selectedVideo;
        final long fotoFuenteMs = sourceDurationMs;
        final long fotoInicioMs = fragmentStartMs;
        final long fotoFinMs = fragmentEndMs;
        final java.util.LinkedHashSet<Integer> fotoDuraciones =
                new java.util.LinkedHashSet<>(motionSelectedDurations);
        final StickerTransformConfig fotoTransform = transformConfig();
        final boolean fotoRepetir = repetirVideo;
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
                StickerPlan plan = StickerPlan.buildConRepeticion(fotoFuenteMs,
                        fotoInicioMs, fotoFinMs, fotoDuraciones, fotoRepetir);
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
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",
                                Locale.US).format(new Date())
                        + "_" + (System.nanoTime() % 100000L);
                final int total = plan.segments.size();
                final java.util.List<Float> picos = new ArrayList<>();
                for (int i = 0; i < total; i++) {
                    final StickerPlan.Segment segment = plan.segments.get(i);
                    final int index = i;
                    // 24: nombre único reservado atómicamente; dos
                    // exportaciones en el mismo segundo ya no se pisan.
                    File out = reservarArchivoUnico(dir, "sound_sticker_"
                            + segment.durationSeconds + "s_" + (i + 1) + "_"
                            + stamp, ".mp4");
                    final int basePercent = 5 + index * 80 / total;
                    final int spanPercent = Math.max(1, 80 / total);
                    StickerTranscoder.Result result = StickerTranscoder.transcode(
                            this, input, out, plan.repetido,
                            segment.durationSeconds * 1_000_000L,
                            segment.startMs * 1000L, fotoTransform, true,
                            plan.repetido ? plan.effectiveMs * 1000L : 0L,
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
                    picos.add(result.audioPeak);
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
                // 24: pico de CADA segmento, no solo del último.
                final java.util.List<Float> picosFinales =
                        new ArrayList<>(picos);
                float picoMinimo = 1f;
                int silenciosos = 0;
                for (float pico : picosFinales) {
                    picoMinimo = Math.min(picoMinimo, pico);
                    if (pico < 0.0018f) silenciosos++;
                }
                final int peakDb = picosFinales.isEmpty() ? -120
                        : Math.round(20 * (float) Math.log10(
                                Math.max(picoMinimo, 1e-6)));
                final int totalSilenciosos = silenciosos;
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
                            + (totalSilenciosos > 0
                                    ? "\n⚠ " + totalSilenciosos + " de "
                                            + finalFiles.size()
                                            + " MP4 sin audio audible "
                                            + "(silencio en ese tramo)"
                                    : peakDb < -55
                                            ? "\n⚠ Pico de audio muy bajo: "
                                                    + peakDb + " dB"
                                            : ""));
                    uiToast(finalFiles.size() + (totalSilenciosos > 0
                                    ? " MP4 listos (" + totalSilenciosos
                                            + " sin audio audible)"
                                    : " MP4 con audio listos"),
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
        estadoRegistro.setTexto(text);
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
        fragmentoGeneracionBusqueda++;
        if (fragmentoBusquedaPendiente != null
                && entregVideoView != null) {
            entregVideoView.removeCallbacks(fragmentoBusquedaPendiente);
            fragmentoBusquedaPendiente = null;
        }
        fragmentoVistaPreviaActiva = false;
        fragmentoEstabaReproduciendo = false;
        if (entregVideoView != null) entregVideoView.pause();
        entregPlaying = false;
        estadoEntrega.setEtiquetaReproducir("▶ REPRODUCIR");
        estadoEntrega.setGuiaVisible(true);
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
        // La composición raíz vive con el ciclo de vida de la
        // actividad (ComponentActivity); no hay propietario que cerrar.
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
                if (ultimo == null) return;
                progressUltimoMs = System.currentTimeMillis();
                estadoEntrega.setProgresoVisible(true);
                if (ultimo.getPorcentaje() != progressUltimoValor) {
                    progressUltimoValor = ultimo.getPorcentaje();
                    estadoEntrega.setProgresoPorcentaje(
                            ultimo.getPorcentaje());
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
                    estadoEntrega.setProgresoEtapa(etapa);
                }
                // 21: al terminar (100 % o error) la barra no queda
                // pegada para siempre: se oculta a los 4 s si ninguna
                // operación nueva la ha reutilizado.
                if (ultimo.getCompletado() || ultimo.getError() != null) {
                    final String idTerminado = ultimo.getId();
                    progressHandler.postDelayed(() -> {
                        ProgresoSticker actual =
                                StickerProgress.INSTANCE.getActual();
                        if (actual != null
                                && idTerminado.equals(actual.getId())
                                && !actual.getCorriendo()) {
                            estadoEntrega.setProgresoVisible(false);
                            estadoEntrega.setProgresoPorcentaje(0);
                            estadoEntrega.setProgresoEtapa("");
                            progressUltimoValor = -1;
                            progressUltimaEtapa = "";
                        }
                    }, 4000L);
                }
            }, espera);
        });
    }

    /** Oculta la barra terminada al cambiar de fuente (21). */
    private void reiniciarProgresoVisible() {
        ProgresoSticker actual = StickerProgress.INSTANCE.getActual();
        if (actual != null && actual.getCorriendo()) return;
        estadoEntrega.setProgresoVisible(false);
        estadoEntrega.setProgresoPorcentaje(0);
        estadoEntrega.setProgresoEtapa("");
        progressUltimoValor = -1;
        progressUltimaEtapa = "";
    }

    /** Reserva un nombre creando el archivo (104): nadie más lo pisa. */
    static File reservarArchivoUnico(File dir, String base, String ext)
            throws java.io.IOException {
        for (int i = 0; i < 10000; i++) {
            File candidato = new File(dir,
                    base + (i == 0 ? "" : "_" + i) + ext);
            if (candidato.createNewFile()) return candidato;
        }
        throw new java.io.IOException(
                "No se pudo reservar un nombre libre en " + dir);
    }

    /** Inicia una operación real: solo aquí se reinicia la barra. */
    private String beginProgress(String nombre) {
        currentProgressId = StickerProgress.INSTANCE.iniciar(nombre);
        estadoEntrega.setProgresoVisible(true);
        progressUltimoValor = 0;
        progressUltimaEtapa = "PREPARANDO…";
        estadoEntrega.setProgresoPorcentaje(0);
        estadoEntrega.setProgresoEtapa("PREPARANDO…");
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
        if (bloquearSiOcupada()) return;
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
        final Uri fotoVideo = selectedVideo;
        final StickerTransformConfig fotoTransform = transformConfig();
        final boolean fotoEnviarChat = pendingSendChat;
        pendingSendChat = false;
        final String name = displayName(fotoVideo);
        final int count = times.size();
        exporting = true;
        disablePackButtons(true);
        updateUi();
        final String progressId = beginProgress("Crear pack de imágenes");
        StickerProgress.INSTANCE.reportar(progressId, 2,
                "Imágenes · " + count + " fotograma" + (count == 1 ? "" : "s"));
        setStatus("GENERANDO PACK DE IMAGEN\n"
                + count + " fotograma" + (count == 1 ? "" : "s")
                + " del fragmento seleccionado…");
        new Thread(() -> {
            try {
                final StickerPackBuilder.Pack pack =
                        StickerPackBuilder.buildFromFrames(this, fotoVideo, times, name,
                                fotoTransform, (done, total) ->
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
                    exporting = false;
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
                    } else if (fotoEnviarChat) {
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
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                trace("static pack error: " + message);
                runOnUiThread(() -> {
                    exporting = false;
                    disablePackButtons(false);
                    StickerProgress.INSTANCE.fallar(progressId, message);
                    setStatus("ERROR AL CREAR EL PACK\n" + message);
                });
            }
        }, "sticker-pack").start();
    }

    /** Tocar una duración de PREPARAR PACKS: selección múltiple. */
    private void alternarDuracion(int seconds) {
        if (bloquearSiOcupada()) return;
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
    }

    private void updateMotionCards() {
        currentPlan = StickerPlan.buildConRepeticion(sourceDurationMs,
                fragmentStartMs, fragmentEndMs, motionSelectedDurations,
                repetirVideo);
        java.util.List<SeccionesPrincipalesCompose.OpcionDuracion> opciones =
                new ArrayList<>();
        for (int seconds : MOTION_SEGMENTS) {
            // Cantidad REAL del plan (sin tope, mezcla de duraciones y
            // REPETIR VÍDEO incluidos): se usa la totalidad del vídeo.
            // En una tarjeta
            // no seleccionada se muestra lo que aportaría al añadirla.
            int cantidad;
            if (motionSelectedDurations.contains(seconds)) {
                cantidad = currentPlan.counts.getOrDefault(seconds, 0);
            } else {
                java.util.Set<Integer> conEsta =
                        new java.util.HashSet<>(motionSelectedDurations);
                conEsta.add(seconds);
                cantidad = StickerPlan.buildConRepeticion(sourceDurationMs,
                        fragmentStartMs, fragmentEndMs, conEsta, repetirVideo)
                        .counts.getOrDefault(seconds, 0);
            }
            opciones.add(new SeccionesPrincipalesCompose.OpcionDuracion(
                    seconds, cantidad,
                    motionSelectedDurations.contains(seconds)));
        }
        estadoPreparar.setOpciones(opciones);
        updatePlanPreview();
    }

    private void updatePlanPreview() {
        if (selectedVideo == null || sourceDurationMs <= 0) {
            estadoPreparar.setPlanResumen(new ArrayList<>());
            estadoPreparar.setPlanIntervalos(new ArrayList<>());
            estadoPreparar.setPlanTexto("Sin vídeo cargado.\n"
                    + "Elige un vídeo para calcular la duración y los segmentos.");
            estadoPreparar.setPlanColorRol("muted");
            return;
        }
        StickerPlan plan = currentPlan;
        if (plan == null) {
            plan = StickerPlan.build(sourceDurationMs, fragmentStartMs, fragmentEndMs,
                    motionSelectedDurations);
            currentPlan = plan;
        }
        StringBuilder text = new StringBuilder();
        java.util.List<String> resumen = new ArrayList<>();
        java.util.List<String> intervalos = new ArrayList<>();
        resumen.add("ORIGINAL " + StickerPlan.format(plan.originalMs));
        resumen.add("RECORTE " + StickerPlan.format(plan.trimStartMs)
                + " – " + StickerPlan.format(plan.trimEndMs));
        resumen.add("EFECTIVA " + StickerPlan.format(plan.effectiveMs));
        resumen.add("SELECCIÓN " + plan.selectionSummary());
        resumen.add("STICKERS " + plan.segments.size()
                + (plan.segments.isEmpty() ? ""
                        : " (" + plan.summary() + ")"));
        resumen.add("USADO " + StickerPlan.format(plan.usedMs)
                + " · SOBRANTE " + StickerPlan.format(plan.leftoverMs));
        for (StickerPlan.Segment segmento : plan.segments) {
            intervalos.add(segmento.index + ". "
                    + StickerPlan.format(segmento.startMs) + " – "
                    + StickerPlan.format(segmento.endMs) + " · "
                    + segmento.durationSeconds + " s");
        }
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
        if (plan.repetido) {
            text.append("REPETIR VÍDEO: se usa la totalidad del "
                    + "fragmento (")
                    .append(StickerPlan.format(plan.effectiveMs))
                    .append("); el resto final se completa repitiendo "
                            + "el inicio, con su audio, sin sobrante.\n");
        }
        if (plan.segments.isEmpty()) {
            text.append("No hay segmentos: el vídeo/fragmento no alcanza la duración "
                    + "mínima seleccionada. Activa REPETIR VÍDEO en ENTREGA "
                    + "para repetirlo hasta la duración elegida.");
            estadoPreparar.setPlanColorRol("amber");
        } else {
            text.append("Intervalos:\n").append(plan.intervalsText());
            estadoPreparar.setPlanColorRol("muted");
        }
        // Análisis de audio por ventanas de 250 ms: avisa ANTES de generar
        // qué segmentos serán parcial o totalmente mudos de origen.
        String analysisKey = selectedVideo + "|" + plan.trimStartMs + "|"
                + plan.trimEndMs;
        if (audioAnalysis != null && analysisKey.equals(audioAnalysisKey)
                && audioAnalysis.error.isEmpty()) {
            java.util.List<String> warnings = audioAnalysis.warningsFor(plan);
            if (!warnings.isEmpty()) {
                text.append("\nAudio de origen:\n");
                for (String warning : warnings) {
                    text.append("⚠ ").append(warning).append('\n');
                }
                estadoPreparar.setPlanColorRol("amber");
            } else if (audioAnalysis.windowRmsDbfs.length > 0) {
                text.append("\nAudio de origen: audible en todos los segmentos.");
            }
        } else if (audioAnalysis != null
                && analysisKey.equals(audioAnalysisKey)
                && !audioAnalysis.error.isEmpty()) {
            // Error cacheado (p. ej. sin pista de audio): se muestra y no
            // se relanza la decodificación en cada ajuste ni se queda
            // «Analizando…» pegado.
            text.append("\nAudio de origen: ")
                    .append(audioAnalysis.error).append('.');
            estadoPreparar.setPlanColorRol("amber");
        } else if (!audioAnalysisRunning) {
            audioAnalysisRunning = true;
            final android.net.Uri uri = selectedVideo;
            final long trimStart = plan.trimStartMs;
            final long trimEnd = plan.trimEndMs;
            final String key = analysisKey;
            new Thread(() -> {
                AudioWindowAnalyzer.Analysis result;
                try {
                    result = AudioWindowAnalyzer.analyze(
                            MainActivityControlador.this, uri, trimStart, trimEnd);
                } catch (Exception e) {
                    result = new AudioWindowAnalyzer.Analysis();
                    result.error = "no se pudo analizar ("
                            + (e.getMessage() == null
                            ? e.getClass().getSimpleName() : e.getMessage()) + ")";
                }
                final AudioWindowAnalyzer.Analysis resultado = result;
                runOnUiThread(() -> {
                    audioAnalysisRunning = false;
                    // Se cachea también el error, con su clave.
                    audioAnalysis = resultado;
                    audioAnalysisKey = key;
                    updatePlanPreview();
                });
            }, "audio-window-analysis").start();
            text.append("\nAnalizando audio de origen…");
        } else {
            text.append("\nAnalizando audio de origen…");
        }
        // Avisos y AUDIO DE ORIGEN cierran la primera columna.
        String completo = text.toString();
        int corteAvisos = completo.indexOf("\nAviso:");
        int corteAudio = completo.indexOf("\nAudio de origen");
        int corteAnalizando = completo.indexOf("\nAnalizando audio");
        int corteRepetir = completo.indexOf("\nREPETIR VÍDEO:");
        int corte = -1;
        for (int candidato : new int[]{corteAvisos, corteAudio,
                corteAnalizando, corteRepetir}) {
            if (candidato >= 0 && (corte < 0 || candidato < corte)) {
                corte = candidato;
            }
        }
        if (corte >= 0) {
            for (String linea : completo.substring(corte + 1)
                    .split("\n")) {
                if (!linea.startsWith("Intervalos:")
                        && !linea.matches("^\\d+\\. .*")) {
                    resumen.add(linea.toUpperCase(
                            java.util.Locale.forLanguageTag("es")));
                }
            }
        }
        if (resumen.stream().noneMatch(
                linea -> linea.startsWith("AUDIO DE ORIGEN"))) {
            resumen.add("AUDIO DE ORIGEN: —");
        }
        estadoPreparar.setPlanResumen(resumen);
        estadoPreparar.setPlanIntervalos(intervalos);
        estadoPreparar.setPlanTexto(completo);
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

    /** Conserva solo el intermedio indicado; borra los motion_30s viejos. */
    private void podarIntermediosMotion(File conservar) {
        try {
            File dir = new File(getFilesDir(), "motion");
            File[] hijos = dir.listFiles();
            if (hijos == null) return;
            for (File hijo : hijos) {
                if (hijo.isFile()
                        && hijo.getName().startsWith("motion_30s_")
                        && hijo.getName().endsWith(".mp4")
                        && (conservar == null
                        || !hijo.getAbsolutePath()
                        .equals(conservar.getAbsolutePath()))) {
                    hijo.delete();
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void createAnimatedPack(boolean addToTray) {
        if (exporting) {
            uiToast("Espera a que termine la creación en curso",
                    Toast.LENGTH_SHORT).show();
            return;
        }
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
        // Foto inmutable: URI, fragmento, duraciones, encuadre, audio y
        // repetición quedan fijados al pulsar; cambiar la pantalla a
        // mitad de creación ya no mezcla estados (y además está bloqueada).
        final Uri original = selectedVideo;
        final String name = displayName(original);
        final StickerTransformConfig fotoTransform = transformConfig();
        final boolean fotoAudio = pendingMotionAudio;
        final boolean fotoEnviarChat = pendingSendChat;
        final boolean fotoRepetir = repetirVideo;
        pendingMotionAudio = false;
        pendingSendChat = false;
        currentPlan = StickerPlan.buildConRepeticion(sourceDurationMs,
                fragmentStartMs, fragmentEndMs, motionSelectedDurations,
                fotoRepetir);
        final StickerPlan plan = currentPlan;
        if (plan == null || plan.isEmpty()) {
            uiToast( "El plan no genera stickers: ajusta el recorte o "
                    + "selecciona duraciones que quepan en el vídeo.", Toast.LENGTH_LONG).show();
            return;
        }
        final int stickers = plan.segments.size();
        if (addToTray && stickers < 3) {
            uiToast( "WhatsApp exige mínimo 3 stickers; el plan genera "
                    + stickers + ". Ajusta la duración o el recorte.", Toast.LENGTH_LONG).show();
            return;
        }
        final long usedMs = plan.usedMs;
        exporting = true;
        disablePackButtons(true);
        updateUi();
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
                    // REPETIR VÍDEO: fragmento corto repetido en bucle
                    // (imagen y audio) hasta la duración elegida.
                    StickerTranscoder.transcode(this, original, temp,
                            plan.repetido,
                            Math.max(500_000L, usedMs * 1000L),
                            Math.max(0, plan.trimStartMs * 1000L),
                            fotoTransform, fotoAudio,
                            plan.repetido ? plan.effectiveMs * 1000L : 0L,
                            new StickerTranscoder.Listener() {
                                @Override
                                public void onProgress(int percent, String stageText) {
                                    StickerProgress.INSTANCE.etapa(progressId, 2, 53,
                                            percent / 100f,
                                            "CREANDO STICKERS · " + stickers
                                                    + " · PREPARANDO VÍDEO");
                                }
                            });
                    source = intermediate;
                    // Solo se conserva el intermedio de esta creación.
                    podarIntermediosMotion(intermediate);
                }
                final File motionSource = source;
                final File cleanup = intermediate;
                StickerPackBuilder.Pack pack = StickerPackBuilder.buildAnimatedSegments(
                        this, motionSource, name, plan.segments, plan.trimStartMs,
                        (percent, message) -> StickerProgress.INSTANCE.etapa(
                                progressId, 55, 30, percent / 100f, message));
                final boolean audioRequested = fotoAudio;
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
                    pendingPackAnimated = true;
                    if (packValido && pack.avisoCalidad != null
                            && !pack.avisoCalidad.isEmpty()) {
                        uiToast(pack.avisoCalidad, Toast.LENGTH_LONG).show();
                        setStatus("⚠ " + pack.avisoCalidad);
                    }
                    if (packValido) {
                        if (audioRequested) {
                            // El bloqueo sigue hasta terminar el audio/ZIP.
                            prepareMotionAudioZip(pack, cleanup, progressId);
                            return;
                        }
                        exporting = false;
                        disablePackButtons(false);
                        StickerProgress.INSTANCE.completar(progressId,
                                "MOVIMIENTO LISTO", true);
                    } else {
                        StickerProgress.INSTANCE.fallar(progressId,
                                "El pack no superó la validación");
                    }
                    exporting = false;
                    disablePackButtons(false);
                    if (audioRequested) {
                        // Ya tratado arriba; aquí solo llega si no validó.
                    } else if (fotoEnviarChat) {
                        new PackSendController(MainActivityControlador.this).show(pack);
                    } else if (addToTray) {
                        launchAddPack(pack, pkg);
                    } else if (packValido) {
                        // Sin audio también: su menú se abre solo al terminar.
                        setStatus("PACK DE MOVIMIENTO LISTO PARA COMPARTIR\n«"
                                + pack.name + "»");
                        new PackSendController(MainActivityControlador.this).show(pack);
                    } else {
                        setStatus("PACK DE MOVIMIENTO NO VALIDADO\n«"
                                + pack.name + "»");
                    }
                });
            } catch (Throwable e) {
                if (e instanceof VirtualMachineError
                        && !(e instanceof StackOverflowError)) throw (Error) e;
                if (intermediate != null) intermediate.delete();
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                trace("animated error: " + message);
                runOnUiThread(() -> {
                    exporting = false;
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
        // Cantidad real, sin mínimo heredado de 3: un fragmento para un
        // solo sticker cuenta 1 (el mínimo de 3 es solo para importar el
        // pack a la bandeja de WhatsApp y se avisa en esa ruta).
        return raw;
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
        estadoPreparar.setCrearHabilitado(false);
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
                        ? motionMedia : mediaParaPack(pack);
                registrarMediaPack(pack, media);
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
                    int hilosAudio = Math.max(1, Math.min(6, total));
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
                      try {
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
                            return null;
                      } finally {
                        // 21: cuenta intentos TERMINADOS, también los
                        // fallidos; antes solo sumaban los éxitos y la
                        // barra se congelaba si un sticker fallaba.
                        int hechos = completados.incrementAndGet();
                        StickerProgress.INSTANCE.etapa(progressId, 87, 5,
                                hechos / (float) total,
                                "PROCESANDO_AUDIO · " + hechos + "/" + total
                                        + " stickers");
                      }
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
                    exporting = false;
                    updateUi();
                    if (completo) {
                        StickerProgress.INSTANCE.completar(progressId,
                                "LISTO · CREACIÓN DE STICKERS TERMINADA · PACK CON AUDIO VALIDADO · "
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
                        // El menú de envío aparece igualmente si el ZIP
                        // existe: antes esta rama lo dejaba sin abrir y
                        // parecía que la creación no había terminado.
                        if (zip != null && zip.isFile()
                                && zip.length() > 0) {
                            mostrarMenuResultado(pack, zip, primero,
                                    motionMedia, sonidos.size(), total,
                                    fallos);
                        }
                    }
                });
            } catch (Throwable e) {
                if (e instanceof VirtualMachineError
                        && !(e instanceof StackOverflowError)) throw (Error) e;
                final String text = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                trace("audio zip error: " + text);
                runOnUiThread(() -> {
                    exporting = false;
                    updateUi();
                    StickerProgress.INSTANCE.fallar(progressId, text);
                    uiToast("No se pudo crear el ZIP: " + text,
                            Toast.LENGTH_LONG).show();
                    // Los stickers ya están creados: el menú de envío
                    // se abre igualmente regenerando el ZIP, en vez de
                    // dejar la creación sin menú.
                    if (pack.stickers != null && !pack.stickers.isEmpty()) {
                        abrirMenuStickerConAudio(pack, null, motionMedia);
                    }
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
     * globales (desde la fase 3 lo pinta Compose con los mismos tokens
     * de estilo, tipografía, opacidad, desenfoque y tamaño de controles).
     * Lo usan la entrada «MENÚ» y «REENVIAR ÚLTIMO STICKER».
     */
    /** Diálogo «preparando» inmediato y cancelable del menú con audio. */
    private static final class PreparacionMenu {
        Dialog dialog;
        // Texto vivo del diálogo Compose «Preparando» (fase 3): puede
        // cambiar sin recrear la ventana, como hacía el TextView clásico.
        final java.util.concurrent.atomic.AtomicReference<String> mensaje =
                new java.util.concurrent.atomic.AtomicReference<>("");
        boolean terminado;
        final java.util.concurrent.atomic.AtomicBoolean cancelado =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        // Hilo de trabajo: cancelar lo interrumpe de verdad (83).
        volatile Thread hilo;
    }

    // Caché del último menú preparado: reabrir el mismo pack no regenera
    // el ZIP ni revalida los pares (huella por nombre/tamaño/fecha).
    private String menuCacheHuella;
    private File menuCacheZip;
    private java.util.List<SoundStickerWriter.SoundSticker> menuCachePares;
    private PreparacionMenu preparacionEnCurso;

    private PreparacionMenu mostrarPreparandoMenu(String texto) {
        PreparacionMenu prep = new PreparacionMenu();
        prep.mensaje.set(texto);
        // Fase 3 Compose: el diálogo «Preparando» lo pinta Compose
        // (MenuEnvioCompose) con el mismo título, indicador, mensaje y
        // CANCELAR; DialogNav sigue retrocediendo una ventana.
        // El cierre se detecta en onDismiss: si no terminó, se cancela y
        // se interrumpe el hilo (83). preparacionEnCurso NO se libera
        // hasta que el hilo acaba: así no se lanza otra preparación
        // concurrente sobre el mismo pack/ZIP.
        prep.dialog = MenuEnvioCompose.mostrarPreparando(this,
                () -> prep.mensaje.get(), () -> {
                    if (!prep.terminado) {
                        prep.cancelado.set(true);
                        Thread hilo = prep.hilo;
                        if (hilo != null) hilo.interrupt();
                    }
                });
        return prep;
    }

    private void cerrarPreparacion(PreparacionMenu prep) {
        if (prep != null) prep.terminado = true;
        // preparacionEnCurso lo libera el finally del hilo (83).
        if (prep != null && prep.dialog != null) {
            try {
                prep.dialog.dismiss();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private String huellaMenu(StickerPackBuilder.Pack pack, File media,
                              SoundStickerWriter.SoundSticker preferido) {
        StringBuilder huella = new StringBuilder();
        // Huella completa (83): identidad, nombre, tipo, vista, orden de
        // stickers y par preferido; antes un cambio de nombre/preferido
        // reutilizaba un ZIP obsoleto.
        huella.append(pack.id).append('|').append(pack.name)
                .append('|').append(pack.publisher)
                .append('|').append(pack.animated)
                .append('|').append(pack.vistaIndividual)
                .append('|').append(pack.stickers.size());
        for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
            huella.append('|').append(sticker.fileName);
        }
        if (preferido != null && preferido.webp != null) {
            huella.append("|preferido:")
                    .append(preferido.webp.getAbsolutePath())
                    .append(':').append(preferido.webp.length())
                    .append(':').append(preferido.webp.lastModified());
            if (preferido.ogg != null) {
                huella.append(':').append(preferido.ogg.length())
                        .append(':').append(preferido.ogg.lastModified());
            }
        }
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
        Thread hilo = new Thread(() -> {
            try {
                String huella = huellaMenu(pack, media, soundPreferido);
                File zip;
                java.util.List<SoundStickerWriter.SoundSticker> pares;
                if (huella.equals(menuCacheHuella) && menuCacheZip != null
                        && menuCacheZip.isFile() && menuCacheZip.length() > 0
                        && menuCachePares != null) {
                    // Reapertura instantánea: mismo pack sin cambios.
                    zip = menuCacheZip;
                    pares = menuCachePares;
                } else if (pack.vistaIndividual) {
                    // Solo el par del sticker elegido, validado; el resto de
                    // pares de la carpeta no entra en el reenvío.
                    pares = new ArrayList<>();
                    boolean validados = true;
                    if (soundPreferido != null && soundPreferido.webp != null
                            && soundPreferido.ogg != null) {
                        String errorPar = SoundStickerWriter.validarPar(
                                soundPreferido.webp, soundPreferido.ogg);
                        if (errorPar != null) {
                            throw new java.io.IOException(
                                    "El último sticker no tiene audio íntegro: "
                                            + errorPar);
                        }
                        pares.add(soundPreferido);
                    }
                    if (prep.cancelado.get()) return;
                    zip = UniversalZip.writeConParesValidados(this, pack,
                            media, media == null ? null : media.getName(),
                            pares);
                    if (zip == null || !zip.isFile() || zip.length() <= 0) {
                        throw new java.io.IOException(
                                "El ZIP generado no superó la validación");
                    }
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
                    if (!prep.cancelado.get()
                            && !Thread.currentThread().isInterrupted()) {
                        menuCacheHuella = huella;
                        menuCacheZip = zip;
                        menuCachePares = pares;
                    }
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
                        mostrarMenuResultado(pack, zipFinal, primero,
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
            } finally {
                // Solo ahora puede lanzarse otra preparación (83).
                if (preparacionEnCurso == prep) preparacionEnCurso = null;
            }
        }, "menu-sticker-con-audio");
        prep.hilo = hilo;
        hilo.start();
    }

    private Dialog showMotionAudioResult(final StickerPackBuilder.Pack pack,
                                       final File zip,
                                       final SoundStickerWriter.SoundSticker sound,
                                       final File motionMedia,
                                       final int pares,
                                       final int total,
                                       final java.util.List<String> fallos) {
        // Fase 3 Compose: el menú «Sticker con audio» lo pinta Compose
        // (MenuEnvioCompose) con los mismos textos, orden, colores,
        // márgenes, vista previa animada, resumen del pack y scroll
        // propio; aquí queda solo la lógica y las acciones de siempre.
        // Tipo real del pack: un pack estático/sin audio ya no se
        // anuncia como «PACK ANIMADO» ni promete MP4/Baileys.
        final boolean animado = pack.animated;
        final String tipoPack = animado ? "PACK ANIMADO" : "PACK ESTÁTICO";
        String titulo = pares == total && total > 0
                ? tipoPack + " · AUDIO VERIFICADO EN " + total + " STICKERS"
                : pares == 0
                ? tipoPack + " · SIN AUDIO (" + total + " STICKERS)"
                : tipoPack + " · VALIDACIÓN INCOMPLETA (" + pares + "/" + total + ")";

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

        final MediaPlayer[] player = new MediaPlayer[1];
        final boolean mp4EnZip = motionMedia != null && motionMedia.isFile()
                && zipContiene(zip, java.util.Collections.singletonList(
                motionMedia.getName()));
        String info = (withSound
                ? "Pares verificados: " + pares + "/" + total
                + ". Cada sticker lleva su propio WebP "
                + (animado ? "animado" : "estático") + " y su propio Ogg/Opus "
                + "con el hash en EXIF. Vista previa del primero; el pack que se "
                + "añade con ENABLE_STICKER_PACK es silencioso."
                : "Vista previa del pack " + (animado ? "animado" : "estático")
                + " sin audio verificado. "
                + (mp4EnZip
                ? "El MP4 con audio sí va incluido en el ZIP."
                : "Este ZIP no lleva audio ni MP4: solo los WebP "
                + (animado ? "animados." : "estáticos.")))
                + (fallos == null || fallos.isEmpty() ? ""
                        : "\nSin audio íntegro: " + String.join("; ", fallos))
                + "\nArchivo: " + zip.getName()
                + (withSound ? "\nAudio: " + (sound.audioBytes / 1024) + " KB · sha256 "
                + (sound.sha256 == null ? "—"
                        : sound.sha256.substring(0,
                                Math.min(12, sound.sha256.length())) + "…") : "");

        java.util.List<MenuEnvioCompose.OpcionMenu> opciones =
                new java.util.ArrayList<>();

        // Etiqueta viva REPRODUCIR/DETENER, como el setText clásico.
        final String[] etiquetaPlay = {withSound
                ? "REPRODUCIR STICKER + AUDIO" : "REPRODUCIR"};
        MenuEnvioCompose.OpcionMenu play = new MenuEnvioCompose.OpcionMenu(
                etiquetaPlay[0], true, AMBER, contrastText(AMBER), 6, () -> {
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
                etiquetaPlay[0] = "REPRODUCIR STICKER + AUDIO";
                return;
            }
            if (sound.ogg == null || !sound.ogg.isFile()
                    || sound.ogg.length() <= 0) {
                uiToast("El audio del sticker ya no está disponible",
                        Toast.LENGTH_LONG).show();
                return;
            }
            MediaPlayer mp = new MediaPlayer();
            try {
                mp.setDataSource(sound.ogg.getAbsolutePath());
                mp.setOnCompletionListener(m -> {
                    try {
                        m.release();
                    } catch (Exception ignored) {
                    }
                    player[0] = null;
                    etiquetaPlay[0] = "REPRODUCIR STICKER + AUDIO";
                });
                mp.prepare();
                mp.start();
                player[0] = mp;
                etiquetaPlay[0] = "DETENER AUDIO";
            } catch (Exception e) {
                // Sin esto el reproductor fallido quedaba sin liberar
                // en cada intento.
                try {
                    mp.release();
                } catch (Exception ignored) {
                }
                etiquetaPlay[0] = "REPRODUCIR STICKER + AUDIO";
                uiToast( "No se pudo reproducir el Ogg: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
        play.cerrarAntes = false;
        play.etiquetaDinamica = () -> etiquetaPlay[0];
        if (withSound) opciones.add(play);

        // Acción principal del flujo nuevo: debe quedar arriba porque el
        // diálogo tiene muchas opciones y en pantallas altas las últimas
        // quedan fuera del área visible.
        MenuEnvioCompose.OpcionMenu baileys = new MenuEnvioCompose.OpcionMenu(
                "AÑADIR AUDIO (BAILEYS)", true, AMBER, contrastText(AMBER), 6,
                () -> iniciarEnvioSoundSticker(pack, sound, motionMedia));
        if (pares != total || total <= 0) {
            // Nunca enviar un subconjunto: los stickers sin par íntegro
            // llegarían mudos o ni siquiera llegarían.
            baileys.habilitada = false;
            baileys.alfa = 0.35f;
            baileys.etiquetaDinamica = () -> "AÑADIR AUDIO (BAILEYS) · INCOMPLETO "
                    + pares + "/" + total;
        }
        if (pares > 0) opciones.add(baileys);

        // Resumen del pack en su sitio de siempre, entre Baileys y ZIP.
        opciones.add(new MenuEnvioCompose.OpcionMenu(
                "__RESUMEN_PACK__", false, STROKE, TEXT, 6, () -> { }));

        opciones.add(new MenuEnvioCompose.OpcionMenu(
                "ENVIAR ZIP A CHAT O GRUPO", true, ACCENT, contrastText(ACCENT), 6,
                () -> WhatsAppIntegrationManager.shareZip(this, zip)));

        opciones.add(new MenuEnvioCompose.OpcionMenu(
                "ENVIAR .STK (ABRE SOLO CON LA APP)", true, AMBER,
                contrastText(AMBER), 6,
                () -> shareMotionStk(pack, sound, false)));

        opciones.add(new MenuEnvioCompose.OpcionMenu(
                "COMPARTIR ZIP CON OTRA APP", false, AMBER, AMBER, 6,
                () -> WhatsAppIntegrationManager.shareZipAny(this, zip)));

        opciones.add(new MenuEnvioCompose.OpcionMenu(
                "COMPARTIR .STK CON OTRA APP", false, STROKE, TEXT, 6,
                () -> shareMotionStk(pack, sound, true)));

        // Menú según tipo detectado: con audio no aparece el pack
        // sin audio; sin audio no aparece Baileys ni el pack con
        // audio; estático se añade nativo sin opciones animadas.
        if (pares == 0) {
            opciones.add(new MenuEnvioCompose.OpcionMenu(
                    animado
                            ? MenuAvanzadoPorTipo.PACK_SIN_AUDIO
                            : MenuAvanzadoPorTipo.PACK_ESTATICO,
                    false, GREEN, GREEN, 6,
                    () -> confirmSilentPack(pack)));
        }

        if (pares > 0) {
            opciones.add(new MenuEnvioCompose.OpcionMenu(
                    WhatsAppAudioApiDetector.etiquetaPackConAudio(this),
                    false, GREEN, GREEN, 6,
                    () -> addAnimatedPackWithAudio(pack, sound, motionMedia)));
        }

        opciones.add(new MenuEnvioCompose.OpcionMenu(
                "CREAR ENLACE DE PACK (APP LINK)", true, ACCENT,
                contrastText(ACCENT), 6,
                () -> confirmZipLink(zip)));

        MenuEnvioCompose.OpcionMenu webps = new MenuEnvioCompose.OpcionMenu(
                animado ? "COMPARTIR WEBP ANIMADOS (CUALQUIER APP)"
                        : "COMPARTIR WEBP ESTÁTICOS (CUALQUIER APP)",
                false, AMBER, AMBER, 6,
                () -> WhatsAppIntegrationManager.shareWebpsAny(
                        this, pack, new ArrayList<>(pack.stickers)));
        webps.cerrarAntes = false;
        opciones.add(webps);

        MenuEnvioCompose.OpcionMenu saveAs = new MenuEnvioCompose.OpcionMenu(
                "GUARDAR ZIP COMO… (ELEGIR CARPETA)", false, STROKE, TEXT, 6,
                () -> saveFileWithPicker(zip, "application/zip"));
        saveAs.cerrarAntes = false;
        opciones.add(saveAs);

        MenuEnvioCompose.OpcionMenu saveDownloads = new MenuEnvioCompose.OpcionMenu(
                "GUARDAR ZIP EN DESCARGAS", false, STROKE, TEXT, 6, () -> {
            // Copia MediaStore fuera del hilo principal: un ZIP de
            // muchos stickers congelaba el menú al guardarlo.
            new Thread(() -> {
                String error = null;
                try {
                    MediaImporter.saveFileToDownloads(this, zip,
                            "application/zip");
                } catch (Exception e) {
                    error = e.getMessage() == null
                            ? e.getClass().getSimpleName() : e.getMessage();
                }
                final String failure = error;
                runOnUiThread(() -> uiToast(failure == null
                        ? "Guardado en Download/StickerWhatsApp/"
                                + zip.getName()
                        : "No se pudo guardar: " + failure,
                        Toast.LENGTH_LONG).show());
            }, "guardar-descargas").start();
        });
        saveDownloads.cerrarAntes = false;
        opciones.add(saveDownloads);

        opciones.add(new MenuEnvioCompose.OpcionMenu(
                "CERRAR", false, STROKE, TEXT, 10, () -> { }));

        return MenuEnvioCompose.mostrarMenuResultado(this, pack, titulo,
                previewFile, info, opciones, () -> {
                    if (player[0] != null) {
                        try {
                            player[0].release();
                        } catch (Exception ignored) {
                        }
                        player[0] = null;
                    }
                });
    }

    // ------------------------------------------------------------------
    // Envío automático de sound stickers (sin comandos ni números)
    // ------------------------------------------------------------------

    /**
     * Flujo único del botón «AÑADIR AUDIO (BAILEYS)»:
     *  1. comprueba la sesión vinculada;
     *  2. obtiene chats/grupos reales (JID) desde Baileys;
     *  3. abre la terminal integrada y ejecuta el envío automáticamente;
     *  4. solo declara éxito con el messageId que devuelve WhatsApp.
     */
    void iniciarEnvioSoundSticker(final StickerPackBuilder.Pack pack,
                                  final SoundStickerWriter.SoundSticker sound,
                                  final File media) {
        iniciarEnvioSoundSticker(pack, sound, media, false);
    }

    private void iniciarEnvioSoundSticker(final StickerPackBuilder.Pack packVista,
                                          final SoundStickerWriter.SoundSticker sound,
                                          final File media,
                                          final boolean contactosYaPedidos) {
        // REENVIAR ÚLTIMO abre el mismo menú con vista de 1 sticker, pero
        // el envío por Baileys lee el pack completo real creado (50 si se
        // crearon 50), igual que STICKER CON AUDIO al crear.
        final StickerPackBuilder.Pack pack = StickerPackBuilder.packCompleto(
                packVista, packVista == null ? null
                        : StickerPackBuilder.load(this, packVista.id));
        if (pack == null || pack.stickers == null || pack.stickers.isEmpty()) {
            uiToast( "No hay stickers para enviar", Toast.LENGTH_LONG).show();
            return;
        }
        // Sin agenda no se pueden ofrecer contactos individuales; se pide una
        // vez y, si se deniega, se continúa solo con grupos y el chat propio
        // SIN volver a pedirlo (antes la acción pendiente reentraba aquí y
        // creaba un bucle de solicitud).
        if (!contactosYaPedidos && !ContactDirectory.tienePermiso(this)) {
            pendienteContactos = () ->
                    iniciarEnvioSoundSticker(pack, sound, media, true);
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},
                    REQUEST_CONTACTOS);
            return;
        }
        if (!WhatsAppFondo.vinculado(this)) {
            DialogoPrincipalCompose.mostrar(this,
                    "VINCULA WHATSAPP PRIMERO", "amber", 13f,
                    java.util.Collections.singletonList(
                            new DialogoPrincipalCompose.Bloque(
                                    "Para enviar el sound sticker con audio y movimiento hace falta "
                                            + "la sesión de WhatsApp ya vinculada en este teléfono.\n\n"
                                            + "Se abrirá la terminal integrada con el código QR. Escanéalo desde "
                                            + "WhatsApp → Dispositivos vinculados. No tendrás que escribir comandos "
                                            + "ni números.",
                                    "text", 9f, 8, 8)),
                    java.util.Arrays.asList(
                            new DialogoPrincipalCompose.Opcion(
                                    "ABRIR TERMINAL Y VINCULAR", true, "green", 6,
                                    () -> {
                                        Intent intent = new Intent(this,
                                                TerminalActivity.class);
                                        intent.putExtra(TerminalActivity.EXTRA_COMANDO,
                                                TerminalScriptManager.comandoSticker(
                                                        "whatsapp iniciar"));
                                        intent.putExtra(TerminalActivity.EXTRA_TITULO,
                                                "vinculación · escanea el código QR");
                                        startActivity(intent);
                                    }),
                            new DialogoPrincipalCompose.Opcion("CANCELAR", false,
                                    "text", 6, () -> { })));
            return;
        }

        final Dialog progress = DialogoPrincipalCompose.mostrarProgreso(this,
                "PREPARANDO ENVÍO CON AUDIO", "amber", 13f,
                "Comprobando conexión con WhatsApp…\n"
                        + "Leyendo chats y grupos de la sesión vinculada…\n"
                        + "No se pedirá ningún número ni comando.",
                "muted", 9f, 8, 6, false);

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
                showDestinosWhatsApp(pack, sound, media, destinos.getLista(),
                            destinos.getAviso());
            });
        }, "destinos-whatsapp").start();
    }

    /** Resumen del último informe del optimizador, o su ausencia. */
    private String textoUltimoInformeOptimizador() {
        org.json.JSONObject ultimo = WebpOptimizer.ultimoInforme(this);
        if (ultimo == null) {
            return "\n\nTodavía no hay informes. Crea un pack animado "
                    + "para generar el primero.";
        }
        try {
            org.json.JSONObject elegido = ultimo.optJSONObject("elegido");
            if (elegido == null) return "";
            return "\n\nÚLTIMO INFORME\n"
                    + "Nivel " + elegido.optInt("nivel")
                    + " · " + elegido.optString("estrategia")
                    + "\n" + elegido.optInt("bytes") + " bytes"
                    + " · SSIM " + String.format(java.util.Locale.US,
                            "%.4f", elegido.optDouble("ssim"))
                    + " · MS-SSIM " + String.format(java.util.Locale.US,
                            "%.4f", elegido.optDouble("msSsim"))
                    + "\nVMAF estimado " + String.format(
                            java.util.Locale.US, "%.1f",
                            elegido.optDouble("vmafEstimado"))
                    + " · " + elegido.optInt("fps") + " FPS"
                    + " · resolución interna "
                    + elegido.optInt("resolucionInterna") + " px";
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** Ajustes e informe del optimizador adaptativo de WebP animado (9.3). */
    private void showWebpOptimizerDialog() {
        if (bloquearSiOcupada()) return;
        // Fase 4 (2.65.37): lo pinta Compose (DialogoPrincipalCompose)
        // con el mismo estado, objetivos y acciones; los ajustes
        // siguen en WebpOptimizer.
        final WebpOptimizer.Ajustes ajustes = WebpOptimizer.leerAjustes(this);
        final String textoInforme = textoUltimoInformeOptimizador();
        StringBuilder texto = new StringBuilder();
        texto.append("Modo: ").append(ajustes.modoLegible())
                .append(" · objetivo: ").append(ajustes.objetivoKb).append(" KB")
                .append(" · calidad mínima SSIM: ")
                .append(String.format(java.util.Locale.US, "%.2f",
                        ajustes.calidadMinima))
                .append("\n\nAutomático y personalizado usan el mismo "
                        + "motor y los mismos niveles: automático toma un "
                        + "objetivo de la lista y la calidad por defecto; "
                        + "personalizado usa los KB y la calidad que "
                        + "escribas.")
                .append("\n\nNiveles: codificación → paleta → FPS → cuadros "
                        + "diferenciales → resolución interna. Se detiene en "
                        + "el primero que cumple sin degradar de más.");
        texto.append(textoInforme);
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        DialogoPrincipalCompose.Opcion etiqueta =
                new DialogoPrincipalCompose.Opcion("", false, "muted", 0,
                        () -> { });
        etiqueta.bloque = new DialogoPrincipalCompose.Bloque(
                "OBJETIVO AUTOMÁTICO", "muted", 9f, 0, 0);
        opciones.add(etiqueta);
        for (final int kb : WebpOptimizer.OBJETIVOS_KB) {
            DialogoPrincipalCompose.Opcion opcionKb =
                    new DialogoPrincipalCompose.Opcion(
                            kb + " KB · máxima calidad bajo el límite",
                            false,
                            kb == ajustes.objetivoKb && ajustes.automatico
                                    ? "accent" : "text", 4,
                            () -> {
                                // Elegir objetivo aquí es la elección
                                // expresa de optimizar.
                                ajustes.optimizarExpreso = true;
                                ajustes.automatico = true;
                                ajustes.objetivoKb = kb;
                                // Automático = calidad por defecto, como
                                // anuncia el texto: antes conservaba la
                                // calidad personalizada anterior.
                                ajustes.calidadMinima = 0.90;
                                WebpOptimizer.guardarAjustes(this, ajustes);
                                uiToast("Objetivo " + kb + " KB guardado",
                                        Toast.LENGTH_SHORT).show();
                            });
            // Elegir objetivo no cierra: se ve el elegido resaltado y
            // se puede seguir a PERSONALIZADO, al informe o a CERRAR.
            opcionKb.cerrarAntes = false;
            opcionKb.colorRolDinamico = () ->
                    kb == ajustes.objetivoKb && ajustes.automatico
                            ? "accent" : "text";
            opciones.add(opcionKb);
        }
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "PERSONALIZADO · INDICAR KB Y CALIDAD",
                false, "amber", 8,
                () -> showWebpOptimizerCustom(ajustes)));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "VER INFORME COMPARATIVO COMPLETO",
                false, "green", 6, this::showWebpOptimizerReport));
        DialogoPrincipalCompose.Opcion desactivar =
                new DialogoPrincipalCompose.Opcion(
                        "NO OPTIMIZAR · CREAR SIN BAJAR CALIDAD",
                        false,
                        ajustes.optimizarExpreso ? "text" : "accent", 6,
                        () -> {
                            ajustes.optimizarExpreso = false;
                            WebpOptimizer.guardarAjustes(this, ajustes);
                            uiToast("Optimización desactivada: crear no "
                                    + "bajará la calidad",
                                    Toast.LENGTH_LONG).show();
                        });
        desactivar.cerrarAntes = false;
        desactivar.colorRolDinamico = () ->
                ajustes.optimizarExpreso ? "text" : "accent";
        opciones.add(desactivar);
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CERRAR", false, "text", 6, () -> { }));
        DialogoPrincipalCompose.Bloque bloque =
                new DialogoPrincipalCompose.Bloque(
                        texto.toString(), "text", 9f, 8, 8);
        // Vivo: al elegir objetivo sin cerrar, modo/objetivo/calidad
        // del encabezado se actualizan en la misma ventana.
        bloque.textoDinamico = () -> (ajustes.optimizarExpreso
                ? "Optimización expresa ACTIVADA: al crear se podrá bajar "
                        + "la calidad para caber en el objetivo.\n"
                : "Optimización DESACTIVADA: al crear se busca "
                        + "automáticamente la mejor calidad que cabe "
                        + "en 499 KB, con el audio íntegro y la "
                        + "duración exacta. Elige un objetivo aquí "
                        + "solo si quieres un tamaño menor.\n")
                + "Modo: " + ajustes.modoLegible()
                + " · objetivo: " + ajustes.objetivoKb + " KB"
                + " · calidad mínima SSIM: "
                + String.format(java.util.Locale.US, "%.2f",
                        ajustes.calidadMinima)
                + "\n\nAutomático y personalizado usan el mismo "
                + "motor y los mismos niveles: automático toma un "
                + "objetivo de la lista y la calidad por defecto; "
                + "personalizado usa los KB y la calidad que "
                + "escribas."
                + "\n\nNiveles: codificación → paleta → FPS → cuadros "
                + "diferenciales → resolución interna. Se detiene en "
                + "el primero que cumple sin degradar de más."
                + textoInforme;
        DialogoPrincipalCompose.mostrar(this,
                "OPTIMIZADOR WEBP 9.3", "amber", 13f,
                java.util.Collections.singletonList(bloque),
                opciones);
    }

    private void showWebpOptimizerCustom(
            final WebpOptimizer.Ajustes ajustesPadre) {
        // Fase 4 (2.65.37): campos Compose; validación y guardado aquí.
        final WebpOptimizer.Ajustes actual = WebpOptimizer.leerAjustes(this);
        DialogosInternosCompose.mostrarOptimizadorPersonalizado(this,
                String.valueOf(actual.objetivoKb),
                String.format(java.util.Locale.US, "%.2f",
                        actual.calidadMinima),
                (kbTexto, calidadTexto) -> {
                    int valorKb;
                    double valorCalidad;
                    try {
                        valorKb = Integer.parseInt(kbTexto.trim());
                        // Coma decimal española (0,85) y punto valen;
                        // NaN/Infinity se rechazan abajo (parseDouble
                        // los acepta y las comparaciones con NaN son
                        // siempre falsas: pasaba el rango en silencio).
                        valorCalidad = Double.parseDouble(
                                calidadTexto.trim().replace(',', '.'));
                    } catch (RuntimeException e) {
                        uiToast("Escribe un número y una calidad válidos",
                                Toast.LENGTH_LONG).show();
                        return false;
                    }
                    if (valorKb < 100 || valorKb > 499) {
                        uiToast("El objetivo debe estar entre 100 y 499 KB",
                                Toast.LENGTH_LONG).show();
                        return false;
                    }
                    if (!Double.isFinite(valorCalidad)
                            || valorCalidad < 0.50 || valorCalidad > 0.99) {
                        uiToast("La calidad debe estar entre 0.50 y 0.99",
                                Toast.LENGTH_LONG).show();
                        return false;
                    }
                    WebpOptimizer.Ajustes nuevos = new WebpOptimizer.Ajustes();
                    nuevos.optimizarExpreso = true;
                    nuevos.automatico = false;
                    nuevos.objetivoKb = valorKb;
                    nuevos.calidadMinima = valorCalidad;
                    WebpOptimizer.guardarAjustes(this, nuevos);
                    // La ventana del optimizador que queda debajo en la
                    // pila muestra estos valores al volver.
                    if (ajustesPadre != null) {
                        ajustesPadre.optimizarExpreso = true;
                        ajustesPadre.automatico = false;
                        ajustesPadre.objetivoKb = valorKb;
                        ajustesPadre.calidadMinima = valorCalidad;
                    }
                    uiToast("Optimizador personalizado: " + valorKb
                                    + " KB · SSIM "
                                    + String.format(java.util.Locale.US,
                                            "%.2f", valorCalidad),
                            Toast.LENGTH_LONG).show();
                    return true;
                },
                this::showWebpOptimizerDialog);
    }

    private void showWebpOptimizerReport() {
        // Fase 4 (2.65.37): lo pinta Compose con el mismo informe.
        org.json.JSONObject informe = WebpOptimizer.ultimoInforme(this);
        String textoInforme;
        try {
            textoInforme = informe == null
                    ? "Todavía no hay ningún informe. Crea un pack animado "
                    + "con el optimizador activo y vuelve a abrir esta "
                    + "pantalla."
                    : informe.toString(2);
        } catch (Exception e) {
            textoInforme = "El informe guardado no se pudo leer.";
        }
        DialogoPrincipalCompose.mostrar(this,
                "INFORME COMPARATIVO 9.3", "green", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                textoInforme, "text", 8f, 0, 0)),
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Opcion(
                                "CERRAR", false, "text", 6, () -> { })));
    }

    /**
     * Selector de destinatarios real. Nunca preselecciona el chat propio ni
     * envía sin una elección explícita: muestra contactos individuales,
     * conversaciones y grupos, permite buscar y exige pulsar ENVIAR.
     */
    private void showDestinosWhatsApp(final StickerPackBuilder.Pack pack,
                                      final SoundStickerWriter.SoundSticker sound,
                                      final File media,
                                      final java.util.List<SoundStickerSendFlow.Destino> lista,
                                      final String avisoContactos) {
        // Fase 4: lo pinta Compose (DestinosCompose) con la misma
        // selección múltiple, búsqueda, resumen y acciones; la lógica
        // de envío sigue aquí.
        DestinosCompose.mostrarDestinos(this, lista,
                ExperimentalAudio.INSTANCE.activo(this), avisoContactos,
                pack == null || pack.stickers == null ? 1 : pack.stickers.size(),
                sound != null && sound.ogg != null,
                marcado -> {
                    boolean guardado;
                    try {
                        guardado = ExperimentalAudio.INSTANCE
                                .guardar(this, marcado);
                    } catch (RuntimeException e) {
                        guardado = false;
                    }
                    if (!guardado) {
                        uiToast("No se pudo guardar la preferencia "
                                        + "experimental; se mantiene la "
                                        + "anterior",
                                Toast.LENGTH_LONG).show();
                    }
                    return guardado;
                },
                () -> uiToast("Marca al menos un contacto o grupo.",
                        Toast.LENGTH_LONG).show(),
                (destinos, nativo) -> pedirNombresYEnviar(pack, sound, media,
                        destinos, nativo ? "nativo" : "separado"),
                () -> {
                    if (sound != null && sound.webp != null && sound.webp.isFile()) {
                        try {
                            Intent intent = WhatsAppIntegrationManager
                                    .buildSingleFileIntent(
                                            MainActivityControlador.this, sound.webp,
                                            "image/webp");
                            WhatsAppIntegrationManager.share(MainActivityControlador.this,
                                    intent, "Compartir sticker con WhatsApp");
                        } catch (RuntimeException e) {
                            showEnvioError("No se pudo preparar el archivo para WhatsApp: "
                                    + e.getMessage());
                        }
                    } else if (pack != null && pack.stickers != null
                            && !pack.stickers.isEmpty()) {
                        WhatsAppIntegrationManager.shareWebps(
                                MainActivityControlador.this, pack,
                                new java.util.ArrayList<>(pack.stickers));
                    } else {
                        showEnvioError("No hay un WebP preparado para compartir.");
                    }
                });
    }

    /**
     * Pares WebP+Ogg validados que quedaron guardados junto al pack, en orden
     * numérico. El envío por lote usa esta lista para mandar exactamente un
     * `audioStickerMessage` por par, sin volver a cortar el vídeo.
     */
    /** Huella barata (nombre/tamaño/fecha) sin decodificar audio. */
    private String huellaPares(StickerPackBuilder.Pack pack) {
        if (pack == null) return "";
        File dir = StickerPackBuilder.dir(this, pack.id);
        File[] archivos = dir.listFiles();
        StringBuilder huella = new StringBuilder(pack.id);
        if (archivos != null) {
            java.util.Arrays.sort(archivos,
                    java.util.Comparator.comparing(File::getName));
            for (File archivo : archivos) {
                if (archivo.getName().startsWith("sound_sticker_")) {
                    huella.append('|').append(archivo.getName())
                            .append(':').append(archivo.length())
                            .append(':').append(archivo.lastModified());
                }
            }
        }
        if (pack.stickers != null) huella.append("#").append(pack.stickers.size());
        return huella.toString();
    }

    private java.util.List<File> paresSoundDelPack(StickerPackBuilder.Pack pack) {
        String huella = huellaPares(pack);
        if (huella.equals(paresCacheHuella) && paresCache != null) {
            return new ArrayList<>(paresCache);
        }
        java.util.List<File> webps = new java.util.ArrayList<>();
        if (pack == null) return webps;
        // Solo los pares de ESTE pack/vista: en la vista individual de
        // REENVIAR ÚLTIMO, únicamente el par del sticker elegido, aunque la
        // carpeta compartida contenga los demás pares del pack.
        java.util.Set<Integer> numerosPermitidos = new java.util.HashSet<>();
        if (pack.stickers != null) {
            for (int i = 0; i < pack.stickers.size(); i++) {
                int numero = numeroDePar(pack.stickers.get(i).fileName);
                numerosPermitidos.add(numero > 0 ? numero : i + 1);
            }
        }
        File dir = StickerPackBuilder.dir(this, pack.id);
        File[] archivos = dir.listFiles();
        if (archivos == null) return webps;
        for (File archivo : archivos) {
            String nombre = archivo.getName();
            if (!nombre.startsWith("sound_sticker_") || !nombre.endsWith(".webp")) continue;
            if (!numerosPermitidos.isEmpty()
                    && !numerosPermitidos.contains(numeroDePar(nombre))) continue;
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
        paresCacheHuella = huella;
        paresCache = new ArrayList<>(webps);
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
        // Validación completa de pares UNA vez y en IO (antes dos veces en
        // el hilo principal: aquí y en lanzarEnvioAutomatico).
        final Dialog progresoPares = importProgress(
                "Validando pares WebP + Ogg…");
        new Thread(() -> {
            final java.util.List<File> pares = paresSoundDelPack(pack);
            runOnUiThread(() -> {
                progresoPares.dismiss();
                pedirNombresConPares(pack, sound, media, destinos, modo, pares);
            });
        }, "validar-pares-envio").start();
    }

    private void pedirNombresConPares(final StickerPackBuilder.Pack pack,
                                     final SoundStickerWriter.SoundSticker sound,
                                     final File media,
                                     final java.util.List<SoundStickerSendFlow.Destino> destinos,
                                     final String modo,
                                     final java.util.List<File> pares) {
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
        // Nombres aleatorios aplicados en este diálogo, por índice: al
        // pulsar de nuevo se regeneran solo esos; un nombre escrito o
        // editado por la persona se respeta como personalizado.
        final java.util.Map<Integer, String> aleatoriosAplicados =
                new java.util.HashMap<>();
        java.util.List<String> previos = new java.util.ArrayList<>();
        for (int i = 0; i < total; i++) {
            String previo = i < pack.stickerNames.size()
                    ? pack.stickerNames.get(i) : "";
            previos.add(previo == null || previo.trim().isEmpty() ? "" : previo);
        }
        // Fase 4: lo pinta Compose (DestinosCompose) con los mismos
        // campos y botones; guardar/aleatorio siguen con esta lógica.
        DestinosCompose.mostrarNombres(this, total,
                total == 1 && pack.stickerNames.size() == 1
                        ? pack.stickerNames.get(0) : "",
                previos,
                (todosTexto, camposTexto) -> {
                    String comun = SoundStickerWriter.limpiarNombre(todosTexto);
                    java.util.List<String> nombres = new java.util.ArrayList<>();
                    for (int i = 0; i < total; i++) {
                        // El nombre propio (personalizado o aleatorio) manda; el
                        // «Nombre para todos» solo rellena los que queden vacíos.
                        String nombre = SoundStickerWriter.limpiarNombre(
                                camposTexto.get(i));
                        if (nombre.isEmpty()) nombre = comun;
                        if (nombre.isEmpty()) {
                            return new DestinosCompose.ResultadoNombres(null,
                                    "Escribe un nombre para el sticker "
                                            + (i + 1) + ".", i);
                        }
                        nombres.add(nombre);
                    }
                    // Escritura EXIF fuera del hilo UI y transaccional: si
                    // falla a mitad, rollback completo y el manifiesto no
                    // se actualiza (antes bloqueaba la UI y dejaba el pack
                    // renombrado a medias).
                    final java.util.List<File> archivosNombre =
                            new ArrayList<>(objetivos);
                    final java.util.List<String> nombresArchivo =
                            new ArrayList<>();
                    for (int i = 0; i < objetivos.size(); i++) {
                        int indice = indices.get(i);
                        nombresArchivo.add(indice >= 0
                                && indice < nombres.size()
                                ? nombres.get(indice) : nombres.get(0));
                    }
                    if (sound != null && sound.webp != null
                            && sound.webp.isFile()
                            && !archivosNombre.contains(sound.webp)) {
                        archivosNombre.add(sound.webp);
                        nombresArchivo.add(nombres.get(0));
                    }
                    final Dialog progresoNombres = importProgress(
                            "Escribiendo nombres en los stickers…");
                    new Thread(() -> {
                        String fallo = null;
                        try {
                            SoundStickerWriter.aplicarNombresTransaccional(
                                    archivosNombre, nombresArchivo,
                                    SoundStickerWriter.AUTOR_VISIBLE, pack.id);
                        } catch (Exception e) {
                            fallo = e.getMessage() == null
                                    ? e.getClass().getSimpleName()
                                    : e.getMessage();
                        }
                        final String falloFinal = fallo;
                        runOnUiThread(() -> {
                            progresoNombres.dismiss();
                            if (falloFinal != null) {
                                showEnvioError("No se pudo escribir el "
                                        + "nombre en los stickers: "
                                        + falloFinal + "\n\nNingún sticker "
                                        + "quedó renombrado a medias y no se "
                                        + "envió nada.");
                                return;
                            }
                            pack.stickerNames.clear();
                            pack.stickerNames.addAll(nombres);
                            boolean mismo = true;
                            for (int i = 0; i < nombres.size(); i++) {
                                if (i < pack.stickers.size()) {
                                    pack.stickers.get(i).accessibility =
                                            nombres.get(i);
                                }
                                if (!nombres.get(i).equals(nombres.get(0))) {
                                    mismo = false;
                                }
                            }
                            if (mismo && !pack.vistaIndividual) {
                                pack.name = nombres.get(0);
                            }
                            StickerPackBuilder.save(this, pack);
                            lanzarEnvioAutomatico(pack, sound, media,
                                    destinos, modo);
                        });
                    }, "aplicar-nombres").start();
                    return null;
                },
                (todosTexto, camposTexto) -> {
                    kotlin.Pair<java.util.List<String>,
                            java.util.Map<Integer, String>> resultado =
                            NombresAleatorios.INSTANCE.aplicar(camposTexto,
                                    aleatoriosAplicados, todosTexto,
                                    kotlin.random.Random.Default);
                    if (resultado.getFirst().equals(camposTexto)) {
                        return new DestinosCompose.ResultadoNombres(null,
                                "Ya hay nombre para todos o personalizado en cada "
                                        + "sticker; borra el que quieras regenerar.",
                                -1);
                    }
                    aleatoriosAplicados.clear();
                    aleatoriosAplicados.putAll(resultado.getSecond());
                    return new DestinosCompose.ResultadoNombres(
                            resultado.getFirst(), "", -1);
                });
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

        limpiarTemporalesEnvioAntiguos();
        String guion;
        // Reutiliza la validación ya hecha en IO (caché por huella).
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
            // Lista explícita de pares en orden: Node ya no escanea la
            // carpeta (eso duplicaba sound_sticker_* junto a sticker_*).
            File listaPares = new File(getCacheDir(),
                    "pares_envio_" + sello + ".json");
            try {
                org.json.JSONArray arregloPares = new org.json.JSONArray();
                for (File webpPar : paresValidados) {
                    String nombrePar = webpPar.getName();
                    File oggPar = new File(webpPar.getParentFile(),
                            nombrePar.substring(0, nombrePar.length() - 5)
                                    + ".ogg");
                    arregloPares.put(new org.json.JSONObject()
                            .put("webp", webpPar.getAbsolutePath())
                            .put("ogg", oggPar.getAbsolutePath()));
                }
                escribirTexto(listaPares, arregloPares.toString());
            } catch (Exception e) {
                showEnvioError("No se pudo preparar la lista de pares: "
                        + e.getMessage());
                return;
            }
            guion = SoundStickerSendFlow.INSTANCE.guionSeleccionParesLista(
                    destinosArchivo, listaPares,
                    nombresArchivo, resultado, modo);
        } else if (sound != null && sound.webp != null && sound.webp.isFile()
                && sound.ogg != null && sound.ogg.isFile()) {
            guion = SoundStickerSendFlow.INSTANCE.guionSeleccionWebp(
                    destinosArchivo, sound.webp, sound.ogg, nombresArchivo, resultado, modo);
        } else if (sound != null && sound.webp != null && sound.webp.isFile()) {
            guion = SoundStickerSendFlow.INSTANCE.guionSeleccionWebp(
                    destinosArchivo, sound.webp, null, nombresArchivo, resultado, modo);
        } else if (cantidad > 0) {
            // Stickers sin audio: lista explícita de los WebP del pack en
            // su orden (nunca escanear la carpeta: duplicaba y desordenaba).
            File listaWebps = new File(getCacheDir(),
                    "webps_envio_" + sello + ".json");
            try {
                org.json.JSONArray arregloWebps = new org.json.JSONArray();
                File dirPack = StickerPackBuilder.dir(this, pack.id);
                for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                    arregloWebps.put(new File(dirPack, sticker.fileName)
                            .getAbsolutePath());
                }
                escribirTexto(listaWebps, arregloWebps.toString());
            } catch (Exception e) {
                showEnvioError("No se pudo preparar la lista de stickers: "
                        + e.getMessage());
                return;
            }
            guion = SoundStickerSendFlow.INSTANCE.guionSeleccionWebpsLista(
                    destinosArchivo, listaWebps,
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

    /** Borra JSON de envío con destinatarios/nombres de hace más de 1 h. */
    private void limpiarTemporalesEnvioAntiguos() {
        long limite = System.currentTimeMillis() - 60L * 60 * 1000;
        File[] cache = getCacheDir().listFiles();
        if (cache != null) {
            for (File archivo : cache) {
                String nombre = archivo.getName();
                if ((nombre.startsWith("destinos_envio_")
                        || nombre.startsWith("nombres_envio_")
                        || nombre.startsWith("pares_envio_")
                        || nombre.startsWith("webps_envio_"))
                        && archivo.lastModified() < limite) {
                    archivo.delete();
                }
            }
        }
        File tmp = new File(getFilesDir(), "terminal/tmp");
        File[] resultados = tmp.listFiles();
        if (resultados != null) {
            for (File archivo : resultados) {
                String nombre = archivo.getName();
                if ((nombre.startsWith("destinos-")
                        || nombre.startsWith("contactos-")
                        || nombre.startsWith("envio-"))
                        && archivo.lastModified() < limite) {
                    archivo.delete();
                }
            }
        }
    }

    private void escribirTexto(File archivo, String texto) throws java.io.IOException {
        try (java.io.FileOutputStream salida = new java.io.FileOutputStream(archivo)) {
            salida.write(texto.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    /** Asocia una media a su pack/operación, persistente entre aperturas. */
    private void registrarMediaPack(StickerPackBuilder.Pack pack, File media) {
        if (pack == null || pack.id == null || media == null
                || !media.isFile()) return;
        try {
            org.json.JSONObject mapa = new org.json.JSONObject(
                    prefs.getString("media_por_pack", "{}"));
            mapa.put(pack.id, media.getAbsolutePath());
            prefs.edit().putString("media_por_pack", mapa.toString()).apply();
        } catch (Exception ignored) {
        }
        if (media.equals(exportedFile)) exportedPackId = pack.id;
    }

    /**
     * Media de ESTE pack: la registrada para él, su fuente, o el MP4
     * exportado solo si se asoció a este pack. Nunca la media global
     * obsoleta de otra operación.
     */
    private File mediaParaPack(StickerPackBuilder.Pack pack) {
        if (pack == null) return null;
        try {
            org.json.JSONObject mapa = new org.json.JSONObject(
                    prefs.getString("media_por_pack", "{}"));
            String ruta = mapa.optString(pack.id, "");
            if (!ruta.isEmpty()) {
                File registrada = new File(ruta);
                if (registrada.isFile() && registrada.length() > 0) {
                    return registrada;
                }
            }
        } catch (Exception ignored) {
        }
        if (pack.sourcePath != null) {
            File source = new File(pack.sourcePath);
            if (source.isFile() && source.length() > 0) return source;
        }
        if (exportedFile != null && exportedFile.isFile()
                && pack.id != null && pack.id.equals(exportedPackId)) {
            return exportedFile;
        }
        return null;
    }

    private File resolverMedioConAudio(StickerPackBuilder.Pack pack, File media) {
        if (media != null && media.isFile()) {
            registrarMediaPack(pack, media);
            return media;
        }
        return mediaParaPack(pack);
    }

    private void showEnvioError(String mensaje) {
        DialogoPrincipalCompose.mostrar(this,
                "ERROR DE COMPATIBILIDAD O ENVÍO", "red", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                mensaje, "text", 9f, 8, 8)),
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Opcion("CERRAR", false,
                                "text", 6, () -> { })));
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
                        LecturaLimitada.leerHasta(in, 1024 * 1024), java.nio.charset.StandardCharsets.UTF_8));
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
            byte[] data = LecturaLimitada.leerHasta(in, 64);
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
                    source = new File(Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS), "anim_test.mp4");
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
        // Fase 4 (2.65.37): lo pinta Compose (DialogosInternosCompose)
        // con el mismo resumen, archivos y acciones; la lógica de
        // exportación/papelera sigue aquí.
        final List<File> files = collectShareableFiles();
        final int trashCount = TrashManager.list(this).size();
        String resumen = files.isEmpty()
                ? "Todavía no hay archivos generados. Crea un pack, un ZIP "
                + "o un sticker."
                : files.size() + " archivos generados. Comparte, guarda con "
                + "el selector de carpetas de Android (SAF) o abre con un "
                + "explorador externo.\n"
                + "Papelera: " + trashCount + " archivo"
                + (trashCount == 1 ? "" : "s") + ".";
        java.util.List<DialogosInternosCompose.FilaArchivoCentro> filas =
                new ArrayList<>();
        for (final File file : files) {
            final String mime = StickerPackShare.mimeFor(file);
            filas.add(new DialogosInternosCompose.FilaArchivoCentro(
                    file.getName(),
                    formatSize(file.length()) + " · " + mime + "\n"
                            + file.getParentFile().getName(),
                    () -> WhatsAppIntegrationManager.shareFileAny(
                            this, file, mime),
                    () -> saveFileWithPicker(file, mime),
                    () -> WhatsAppIntegrationManager.openFile(
                            this, file, mime)));
        }
        DialogosInternosCompose.mostrarCentroArchivos(this, resumen, filas,
                "PAPELERA DE RECICLAJE (" + trashCount + ")",
                () -> {
                    StickerPackBuilder.Pack pack =
                            StickerPackBuilder.lastPack(this);
                    if (pack == null || pack.stickers.isEmpty()) {
                        uiToast("Crea un pack primero",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    File mediaPack = mediaParaPack(pack);
                    showExportFormatDialog(pack,
                            new ArrayList<>(pack.stickers),
                            mediaPack,
                            mediaPack == null ? null : mediaPack.getName(),
                            null);
                },
                () -> {
                    StickerPackBuilder.Pack last =
                            StickerPackBuilder.lastPack(this);
                    if (last == null || last.stickers.isEmpty()) {
                        uiToast("Crea un pack primero",
                                Toast.LENGTH_LONG).show();
                        return false;
                    }
                    showAddPackModes(last);
                    return true;
                },
                this::showCleanupDialog,
                this::showTrashDialog);
    }

    void showExportFormatFor(final StickerPackBuilder.Pack pack,
                             final List<StickerPackBuilder.StickerFile> stickers) {
        File mediaPack = mediaParaPack(pack);
        showExportFormatDialog(pack, stickers, mediaPack,
                mediaPack == null ? null : mediaPack.getName(), null);
    }

    private void showExportFormatDialog(final StickerPackBuilder.Pack pack,
                                        final List<StickerPackBuilder.StickerFile> stickers,
                                        final File media, final String mediaName,
                                        final SoundStickerWriter.SoundSticker sound) {
        if (pack == null || stickers == null || stickers.isEmpty()) {
            uiToast("No hay stickers para exportar", Toast.LENGTH_LONG).show();
            return;
        }
        // Fase 4 (2.65.37): lo pinta Compose con los mismos formatos.
        final boolean single = stickers.size() == 1;
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "ZIP COMPRIMIDO  ·  STK_PK-AAAA-MM-DD-WA0001.zip",
                true, "accent", 6,
                () -> exportWithFormat(pack, stickers, ExportFormat.ZIP,
                        media, mediaName, sound)));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "STK COMPRIMIDO  ·  STK_PK-AAAA-MM-DD-WA0001.stk",
                true, "amber", 6,
                () -> exportWithFormat(pack, stickers,
                        ExportFormat.STK_PACKAGE, media, mediaName, sound)));
        if (single) {
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "STK INDIVIDUAL  ·  STK-AAAA-MM-DD-WA0001.stk",
                    false, "green", 6,
                    () -> exportWithFormat(pack, stickers,
                            ExportFormat.STK_SINGLE, media, mediaName, sound)));
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "WEBP INDIVIDUAL  ·  STK-AAAA-MM-DD-WA0001.webp",
                    false, "accent", 6,
                    () -> exportWithFormat(pack, stickers,
                            ExportFormat.WEBP_SINGLE, media, mediaName, sound)));
        }
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CANCELAR", false, "text", 8, () -> { }));
        DialogoPrincipalCompose.mostrar(this,
                "ELEGIR FORMATO DE EXPORTACIÓN", "green", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                stickers.size() + " sticker"
                                        + (single ? "" : "s")
                                        + " · la fecha y el contador se "
                                        + "asignan automáticamente."
                                        + "\nFormatos compatibles: "
                                        + (single
                                                ? "ZIP, STK comprimido, STK "
                                                + "individual y WebP individual."
                                                : "ZIP y STK comprimido "
                                                + "(varios stickers)."),
                                "muted", 9f, 6, 8)),
                opciones);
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
        // Fase 4 (2.65.37): progreso Compose no cancelable, como antes.
        final Dialog progress =
                DialogoPrincipalCompose.mostrarProgresoNoCancelable(this,
                        "EXPORTANDO " + format.name().replace('_', ' '),
                        "green", 12f,
                        "Generando el archivo con fecha actual y contador "
                                + "propio…",
                        "muted", 9f, 8, 6);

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
                    uiToast("No se pudo exportar: " + failure,
                            Toast.LENGTH_LONG).show();
                }
            });
        }, "export-format").start();
    }

    private void showExportedFileResult(final File file) {
        // Fase 4 (2.65.37): lo pinta Compose con las mismas acciones.
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "COMPARTIR CON OTRA APP", true, "accent", 6,
                () -> WhatsAppIntegrationManager.shareFileAny(this, file,
                        StickerPackShare.mimeFor(file))));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "GUARDAR EN LA CARPETA QUE ELIJA (SAF)", false, "green", 6,
                () -> saveFileWithPicker(file,
                        StickerPackShare.mimeFor(file))));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "ABRIR CON OTRA APP", false, "amber", 6,
                () -> WhatsAppIntegrationManager.openFile(this, file,
                        StickerPackShare.mimeFor(file))));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "VER EN EL CENTRO DE ARCHIVOS", false, "text", 6,
                this::showShareCenter));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CERRAR", false, "text", 8, () -> { }));
        DialogoPrincipalCompose.mostrar(this,
                "ARCHIVO EXPORTADO", "green", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                file.getName() + "\n"
                                        + formatSize(file.length()) + " · "
                                        + StickerPackShare.mimeFor(file),
                                "muted", 9f, 6, 8)),
                opciones);
    }

    private void showCleanupDialog() {
        final List<File> files = collectShareableFiles();
        if (files.isEmpty()) {
            uiToast("No hay archivos en el Centro de archivos",
                    Toast.LENGTH_LONG).show();
            return;
        }
        // Fase 4 (2.65.37): selección Compose con contador vivo; la
        // confirmación y el movimiento a papelera siguen aquí.
        java.util.List<DialogosInternosCompose.FilaSeleccionArchivo> filas =
                new ArrayList<>();
        for (File file : files) {
            filas.add(new DialogosInternosCompose.FilaSeleccionArchivo(
                    file.getName(),
                    formatSize(file.length()) + " · "
                            + StickerPackShare.mimeFor(file)
                            + "\n" + file.getParentFile().getName()));
        }
        final Dialog[] dialogo = new Dialog[1];
        dialogo[0] = DialogosInternosCompose.mostrarLimpieza(this, filas,
                () -> uiToast("Selecciona al menos un archivo",
                        Toast.LENGTH_SHORT).show(),
                indices -> {
                    List<File> selected = new ArrayList<>();
                    for (int indice : indices) selected.add(files.get(indice));
                    confirmTrash(dialogo[0], selected);
                });
    }

    private void confirmTrash(final Dialog parent, final List<File> files) {
        // Fase 4 (2.65.37): confirmación Compose, mismo texto y orden.
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "MOVER A PAPELERA", true, "red", 6, () -> {
                    if (parent != null) parent.dismiss();
                    moveSelectedToTrash(files);
                }));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CANCELAR", false, "text", 6, () -> { }));
        DialogoPrincipalCompose.mostrar(this,
                "MOVER A LA PAPELERA", "red", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                "Se moverán " + files.size() + " archivo"
                                        + (files.size() == 1 ? "" : "s")
                                        + " a la papelera de reciclaje. "
                                        + "No se borrarán definitivamente y "
                                        + "podrás restaurarlos.\n\n"
                                        + "¿Continuar?",
                                "text", 10f, 8, 8)),
                opciones);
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
                uiToast(text, Toast.LENGTH_LONG).show();
                showShareCenter();
            });
        }, "trash-move").start();
    }

    private void showTrashDialog() {
        final List<TrashManager.Entry> entries = TrashManager.list(this);
        if (entries.isEmpty()) {
            // Fase 4 (2.65.37): papelera vacía en Compose.
            java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                    new ArrayList<>();
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "VOLVER AL CENTRO", true, "amber", 6,
                    this::showShareCenter));
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "CERRAR", false, "text", 6, () -> { }));
            DialogoPrincipalCompose.mostrar(this,
                    "PAPELERA DE RECICLAJE", "amber", 13f,
                    java.util.Collections.singletonList(
                            new DialogoPrincipalCompose.Bloque(
                                    "La papelera está vacía.\n\nLos archivos "
                                            + "que envíes desde «Limpiar centro "
                                            + "de archivos» aparecerán aquí y "
                                            + "podrás restaurarlos.",
                                    "text", 10f, 8, 8)),
                    opciones);
            return;
        }

        // Fase 4 (2.65.37): selección Compose con contadores vivos;
        // restaurar/eliminar/vaciar siguen aquí con sus confirmaciones.
        java.util.List<DialogosInternosCompose.FilaSeleccionArchivo> filas =
                new ArrayList<>();
        for (TrashManager.Entry entry : entries) {
            filas.add(new DialogosInternosCompose.FilaSeleccionArchivo(
                    entry.displayName,
                    entry.mime + " · " + formatSize(entry.size)
                            + "\nEliminado: "
                            + new SimpleDateFormat("yyyy-MM-dd HH:mm",
                                    Locale.US)
                                    .format(new Date(entry.deletedAt))));
        }
        final Dialog[] dialogo = new Dialog[1];
        dialogo[0] = DialogosInternosCompose.mostrarPapelera(this, filas,
                () -> uiToast("Selecciona al menos un archivo",
                        Toast.LENGTH_SHORT).show(),
                indices -> {
                    List<TrashManager.Entry> selected = new ArrayList<>();
                    for (int indice : indices) {
                        selected.add(entries.get(indice));
                    }
                    confirmRestore(dialogo[0], selected);
                },
                () -> confirmRestore(dialogo[0],
                        new ArrayList<>(entries)),
                indices -> {
                    List<TrashManager.Entry> selected = new ArrayList<>();
                    for (int indice : indices) {
                        selected.add(entries.get(indice));
                    }
                    confirmPermanentDelete(dialogo[0], selected);
                },
                () -> confirmEmptyTrash(dialogo[0], entries));
    }

    private void confirmRestore(final Dialog parent,
                                final List<TrashManager.Entry> entries) {
        if (entries.isEmpty()) return;
        // Fase 4 (2.65.37): confirmación Compose, mismo texto y orden.
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "RESTAURAR", true, "green", 6, () -> {
                    if (parent != null) parent.dismiss();
                    resolveRestore(entries);
                }));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CANCELAR", false, "text", 6, () -> { }));
        DialogoPrincipalCompose.mostrar(this,
                "RESTAURAR ARCHIVOS", "green", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                "Se restaurarán " + entries.size() + " archivo"
                                        + (entries.size() == 1 ? "" : "s")
                                        + " a su ubicación original.\n\n"
                                        + "Si ya existe un archivo con el mismo "
                                        + "nombre, podrás elegir entre conservar "
                                        + "ambos o reemplazarlo.",
                                "text", 10f, 8, 8)),
                opciones);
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
        // Fase 4 (2.65.37): conflicto de nombres en Compose.
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CONSERVAR AMBOS (RENOMBRAR)", true, "green", 6,
                () -> doRestore(entries,
                        TrashManager.ConflictPolicy.KEEP_BOTH)));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "REEMPLAZAR EL EXISTENTE", true, "red", 6,
                () -> doRestore(entries,
                        TrashManager.ConflictPolicy.REPLACE)));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CANCELAR", false, "text", 6, () -> { }));
        DialogoPrincipalCompose.mostrar(this,
                "CONFLICTO DE NOMBRES", "amber", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                "Ya existe al menos un archivo con el mismo "
                                        + "nombre en su ubicación original."
                                        + "\n\n¿Qué quieres hacer?",
                                "text", 10f, 8, 8)),
                opciones);
    }

    private void doRestore(final List<TrashManager.Entry> entries,
                           final TrashManager.ConflictPolicy policy) {
        new Thread(() -> {
            final TrashManager.Result result = TrashManager.restore(this, entries, policy);
            runOnUiThread(() -> {
                uiToast("Restauración: " + result.summary(),
                        Toast.LENGTH_LONG).show();
                if (TrashManager.list(this).isEmpty()) showShareCenter();
                else showTrashDialog();
            });
        }, "trash-restore").start();
    }

    private void confirmPermanentDelete(final Dialog parent,
                                        final List<TrashManager.Entry> entries) {
        // Fase 4 (2.65.37): confirmación Compose, mismo texto y orden.
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "ELIMINAR PARA SIEMPRE", true, "red", 6, () -> {
                    if (parent != null) parent.dismiss();
                    doPermanentDelete(entries);
                }));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CANCELAR", false, "text", 6, () -> { }));
        DialogoPrincipalCompose.mostrar(this,
                "ELIMINAR PERMANENTEMENTE", "red", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                "Se eliminarán definitivamente " + entries.size()
                                        + " archivo"
                                        + (entries.size() == 1 ? "" : "s")
                                        + ".\n\nEsta acción no se puede deshacer "
                                        + "y los archivos no podrán restaurarse.",
                                "text", 10f, 8, 8)),
                opciones);
    }

    private void doPermanentDelete(final List<TrashManager.Entry> entries) {
        new Thread(() -> {
            final TrashManager.Result result = TrashManager.deletePermanently(this, entries);
            runOnUiThread(() -> {
                uiToast("Eliminación: " + result.summary(),
                        Toast.LENGTH_LONG).show();
                if (TrashManager.list(this).isEmpty()) showShareCenter();
                else showTrashDialog();
            });
        }, "trash-delete").start();
    }

    private void confirmEmptyTrash(final Dialog parent,
                                   final List<TrashManager.Entry> entries) {
        // Fase 4 (2.65.37): confirmación Compose, mismo texto y orden.
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "VACIAR PAPELERA", true, "red", 6, () -> {
                    if (parent != null) parent.dismiss();
                    new Thread(() -> {
                        final TrashManager.Result result =
                                TrashManager.empty(this);
                        runOnUiThread(() -> {
                            uiToast("Papelera vaciada: " + result.summary(),
                                    Toast.LENGTH_LONG).show();
                            showShareCenter();
                        });
                    }, "trash-empty").start();
                }));
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CANCELAR", false, "text", 6, () -> { }));
        DialogoPrincipalCompose.mostrar(this,
                "VACIAR PAPELERA", "red", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                "Se eliminarán definitivamente los "
                                        + entries.size()
                                        + " archivos de la papelera.\n\n"
                                        + "Esta acción no se puede deshacer.",
                                "text", 10f, 8, 8)),
                opciones);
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
        final Dialog progress = DialogoPrincipalCompose.mostrarProgreso(this,
                "CREANDO STK REAL", "amber", 12f,
                "Incluye stk.json, manifest.json, stickers y audio…",
                "muted", 9f, 8, 6, false);
        new Thread(() -> {
            File stk = null;
            String error = null;
            try {
                File media = mediaParaPack(pack);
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
                uiToast("El detector sospecha una capacidad de stickers con "
                        + "audio en WhatsApp, pero sin contrato público "
                        + "conocido la ruta oficial sigue deshabilitada.",
                        Toast.LENGTH_LONG).show();
            });
        }, "detectar-api-audio-whatsapp").start();
    }

    void addAnimatedPackWithAudio(final StickerPackBuilder.Pack pack,
                                  final SoundStickerWriter.SoundSticker sound) {
        addAnimatedPackWithAudio(pack, sound, mediaParaPack(pack));
    }

    void addAnimatedPackWithAudio(final StickerPackBuilder.Pack packVista,
                                  final SoundStickerWriter.SoundSticker sound,
                                  final File mediaSource) {
        // REENVIAR ÚLTIMO: mismo menú y mismas opciones que al crear;
        // la bandeja necesita el pack completo (mínimo 3 de WhatsApp).
        final StickerPackBuilder.Pack pack = packParaBandeja(packVista);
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
                ? mediaSource : mediaParaPack(pack);
        registrarMediaPack(pack, media);
        final WhatsAppCapabilities capabilities = WhatsAppCapabilities.detect(this);
        MediaTrace.log(this, "PACK-AUDIO", "valid=" + validation.ok + " "
                + validation.message + " media=" + media
                + " sound=" + (sound == null ? "null" : sound.ogg)
                + " capabilities=" + capabilities.summary.replace('\n', ' '));
        String explanation = validation.ok
                ? "WhatsApp no permite audio dentro de un pack nativo. Se añadirá el "
                + "pack animado silencioso a tu bandeja; el audio se conserva "
                + (media != null ? "en el MP4 y " : "")
                + "en el sound sticker para compartirlo aparte.\n\n"
                + "Pack: " + pack.name + "\n" + validation.message
                : "El pack no puede añadirse al panel nativo de WhatsApp:\n"
                + validation.message
                + "\n\nPuedes compartir el MP4 con audio como archivo multimedia.";
        explanation += "\n\nCAPACIDADES\n" + capabilities.summary;
        // Ruta oficial deshabilitada hasta conocer el contrato real: el
        // detector heurístico no basta para declarar audio asociado.
        explanation += "\n\nAUDIO EN PACK (API OFICIAL)\n"
                + AudioStickerProviderAdapter.Registry.current(this)
                .unavailableReason(this)
                + " La opción se marca «(próximamente, esperando API)» y el "
                + "audio se envía con Baileys.";
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "AÑADIR AUDIO (BAILEYS) · AUTOMÁTICO", true, "amber", 6,
                () -> iniciarEnvioSoundSticker(pack, sound, media)));
        if (validation.ok) {
            for (final String target : packages) {
                int state = WhatsAppStickerApi.queryWhitelist(this, target, pack.id);
                String label = (target.endsWith(".w4b")
                        ? "AÑADIR A WHATSAPP BUSINESS"
                        : "AÑADIR A WHATSAPP MESSENGER")
                        + " · " + WhatsAppStickerApi.statusLabel(state);
                opciones.add(new DialogoPrincipalCompose.Opcion(
                        label, true, "green", 6, () -> {
                            pendingPackAnimated = true;
                            launchAddPack(pack, target);
                        }));
            }
        }
        if (media != null) {
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "COMPARTIR MP4 CON AUDIO", true, "accent", 6,
                    () -> WhatsAppIntegrationManager.shareFileAny(
                            this, media, "video/mp4")));
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "GUARDAR MP4 EN GALERÍA Y ABRIR WHATSAPP", false, "green", 6,
                    () -> new Thread(() -> {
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
                                uiToast("MP4 en Movies/SoundStickerStudio. "
                                                + "Abre WhatsApp → stickers → Crear y elige el vídeo.",
                                        Toast.LENGTH_LONG).show();
                                WhatsAppIntegrationManager.openWhatsApp(this);
                            } else {
                                uiToast("No se pudo guardar el MP4: " + failure,
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    }, "master-gallery").start()));
        }
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "VER MODALIDADES", false, "accent", 6,
                () -> showAddPackModes(pack)));
        if (sound != null && sound.webp != null && sound.ogg != null) {
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "COMPARTIR WEBP + OGG (AUDIO)", false, "amber", 6,
                    () -> WhatsAppIntegrationManager.shareParWebpOggAny(
                            this, sound.webp, sound.ogg)));
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "COMPARTIR OGG/OPUS", false, "amber", 6,
                    () -> WhatsAppIntegrationManager.shareFileAny(
                            this, sound.ogg, "audio/ogg")));
        }
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CANCELAR", false, "text", 8, () -> { }));
        // Fase 4: lo pinta Compose con los mismos textos, orden y acciones.
        DialogoPrincipalCompose.mostrar(this,
                "AÑADIR PACK ANIMADO CON AUDIO", "green", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                explanation, "text", 9f, 8, 8)),
                opciones);
    }

    /** Pack completo para la bandeja si el menú es la vista individual. */
    private StickerPackBuilder.Pack packParaBandeja(
            StickerPackBuilder.Pack pack) {
        if (pack == null || !pack.vistaIndividual) return pack;
        return StickerPackBuilder.packParaBandeja(pack,
                StickerPackBuilder.load(this, pack.id));
    }

    private void confirmSilentPack(final StickerPackBuilder.Pack packVista) {
        final StickerPackBuilder.Pack pack = packParaBandeja(packVista);
        DialogoPrincipalCompose.mostrar(this,
                "AÑADIR PACK A WHATSAPP", "amber", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                pack.animated
                                        ? "El contrato público de packs de WhatsApp solo admite WebP: este pack "
                                        + "se añadirá animado pero SIN audio. No existe API pública para audio "
                                        + "dentro del pack.\n\nEl audio se conserva en el par WebP + Ogg"
                                        + (mediaParaPack(pack) != null ? " y en el MP4" : "")
                                        + ", que puedes compartir aparte."
                                        : "Este pack estático se añadirá directamente al área de "
                                        + "stickers de WhatsApp con su API nativa.",
                                "text", 9f, 8, 8)),
                java.util.Arrays.asList(
                        new DialogoPrincipalCompose.Opcion(
                                "ELEGIR DESTINO Y VERIFICAR", true, "amber", 6,
                                () -> {
                                    pendingPackAnimated = true;
                                    showAddPackModes(pack);
                                }),
                        new DialogoPrincipalCompose.Opcion("CANCELAR", false,
                                "text", 6, () -> { })));
    }

    private void confirmZipLink(final File zip) {
        DialogoPrincipalCompose.mostrar(this,
                "CREAR ENLACE DEL PACK CON AUDIO", "accent", 13f,
                java.util.Collections.singletonList(
                        new DialogoPrincipalCompose.Bloque(
                                "El ZIP con el pack animado, el MP4 y el sound sticker se subirá a "
                                        + "Litterbox, alojamiento público temporal (se borra a las 72 h). "
                                        + "Si Litterbox falla, se te preguntará antes de usar cualquier "
                                        + "otro alojamiento. Cualquiera con el enlace podrá descargarlo "
                                        + "y abrirlo en esta app.\n\n"
                                        + "El destinatario verá la vista previa, podrá añadir el pack animado y "
                                        + "reproducir el audio del sound sticker.",
                                "text", 9f, 8, 8)),
                java.util.Arrays.asList(
                        new DialogoPrincipalCompose.Opcion(
                                "SUBIR Y CREAR ENLACE", true, "accent", 6,
                                () -> uploadZipLink(zip)),
                        new DialogoPrincipalCompose.Opcion("CANCELAR", false,
                                "text", 6, () -> { })));
    }

    private void uploadZipLink(final File zip) {
        uploadZipLink(zip, false);
    }

    private final java.util.concurrent.atomic.AtomicReference<PackUploader.Cancelacion>
            subidaEnCurso = new java.util.concurrent.atomic.AtomicReference<>();

    private void uploadZipLink(final File zip, final boolean catboxConfirmado) {
        final PackUploader.Cancelacion cancelacion = new PackUploader.Cancelacion();
        subidaEnCurso.set(cancelacion);
        final Dialog progress = importProgress(catboxConfirmado
                ? "Subiendo a Catbox (permanente)… Toca fuera o Atrás para cancelar."
                : "Subiendo ZIP a Litterbox (72 h)… Toca fuera o Atrás para cancelar.");
        progress.setOnDismissListener(d -> cancelacion.cancelar());
        new Thread(() -> {
            try {
                String publicUrl = catboxConfirmado
                        ? PackUploader.uploadCatboxPermanente(zip, cancelacion)
                        : PackUploader.upload(zip, cancelacion);
                final String link = PackUploader.appLink(publicUrl);
                runOnUiThread(() -> {
                    progress.dismiss();
                    showZipLinkResult(zip, link);
                });
            } catch (PackUploader.SubidaInciertaException e) {
                // Pudo quedar subida: no se crea otra copia en otro host.
                runOnUiThread(() -> {
                    progress.dismiss();
                    uiToast(e.getMessage(), Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                final String text = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    if (catboxConfirmado) {
                        uiToast("No se pudo crear el enlace: " + text,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    // Consentimiento por host: Catbox es permanente.
                    DialogoPrincipalCompose.mostrar(this,
                            "LITTERBOX NO RESPONDIÓ", "amber", 13f,
                            java.util.Collections.singletonList(
                                    new DialogoPrincipalCompose.Bloque(
                                            "No se pudo subir a Litterbox (72 h): "
                                                    + text + "\n\nLa alternativa "
                                                    + "es Catbox, donde el archivo "
                                                    + "queda alojado de forma "
                                                    + "PERMANENTE, sin caducidad. "
                                                    + "Cualquiera con el enlace "
                                                    + "podrá descargarlo siempre."
                                                    + "\n\n¿Subirlo a Catbox?",
                                            "text", 9f, 8, 8)),
                            java.util.Arrays.asList(
                                    new DialogoPrincipalCompose.Opcion(
                                            "SUBIR A CATBOX (PERMANENTE)",
                                            true, "amber", 6,
                                            () -> uploadZipLink(zip, true)),
                                    new DialogoPrincipalCompose.Opcion(
                                            "CANCELAR", false, "text", 10,
                                            () -> { })));
                });
            }
        }, "zip-link").start();
    }

    private void showZipLinkResult(File zip, final String link) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Pack con audio", link));
        }
        DialogoPrincipalCompose.Bloque url =
                new DialogoPrincipalCompose.Bloque(link, "accent", 9f, 0, 0);
        url.seleccionable = true;
        url.caja = true;
        DialogoPrincipalCompose.Opcion send = new DialogoPrincipalCompose.Opcion(
                "ENVIAR ENLACE POR WHATSAPP", true, "accent", 8,
                () -> WhatsAppIntegrationManager.shareText(this,
                        "Pack de stickers con audio «" + zip.getName() + "»\n\n"
                                + "Abre este enlace para verlo y añadirlo:\n" + link,
                        "Enviar enlace del pack"));
        // Como antes, enviar el enlace no cierra el diálogo.
        send.cerrarAntes = false;
        DialogoPrincipalCompose.mostrar(this,
                "ENLACE DEL PACK CON AUDIO", "green", 13f,
                java.util.Arrays.asList(
                        new DialogoPrincipalCompose.Bloque(
                                "Copia guardada en el portapapeles. Comparte este enlace: al abrirlo, "
                                        + "la app del destinatario descarga el ZIP, muestra la vista previa y le "
                                        + "ofrece añadir el pack y reproducir el audio.",
                                "text", 9f, 8, 8),
                        url),
                java.util.Arrays.asList(send,
                        new DialogoPrincipalCompose.Opcion("CERRAR", false,
                                "text", 6, () -> { })));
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
        if (bloquearSiOcupada()) return;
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
                    String motivo = LastStickerStore.motivoNoDisponible(this);
                    uiToast(motivo, Toast.LENGTH_LONG).show();
                    setStatus("SIN STICKER PARA REENVIAR\n" + motivo);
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
                int totalUltimos = ultimo.pack.stickers.size();
                setStatus("REENVÍO PREPARADO\n" + totalUltimos
                        + (totalUltimos == 1 ? " sticker" : " stickers")
                        + " · " + tipo
                        + "\nAún no se ha enviado nada. Elige mecanismo y destinatario.");
                prep.mensaje.set(
                        "Preparando el menú con los últimos stickers verificados…");
                // Pack entero creado (1, 10, 20 o 50): conteo, vista y
                // opciones reflejan todos, igual que al crear.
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
        // Validación en IO, no en el hilo principal.
        final Dialog progresoValidacion = importProgress(
                "Validando el pack para WhatsApp…");
        new Thread(() -> {
            PackValidator.Result validation = PackValidator.validate(this, pack);
            runOnUiThread(() -> {
                progresoValidacion.dismiss();
                if (!validation.ok) {
                    String text = "PACK NO COMPATIBLE CON WHATSAPP\n"
                            + validation.message;
                    setStatus(text);
                    uiToast(text, Toast.LENGTH_LONG).show();
                    return;
                }
                launchAddPackValidado(pack, pkg);
            });
        }, "validar-pack-add").start();
    }

    private void launchAddPackValidado(StickerPackBuilder.Pack pack, String pkg) {
        int already = WhatsAppStickerApi.queryWhitelist(this, pkg, pack.id);
        if (already == WhatsAppStickerApi.WHITELIST_ADDED) {
            uiToast( "Este pack ya está verificado en "
                    + (pkg.endsWith(".w4b") ? "WhatsApp Business" : "WhatsApp"),
                    Toast.LENGTH_LONG).show();
        }
        pendingPackAnimated = pack.animated;
        pendingPackId = pack.id;
        pendingPackPackage = pkg;
        pendingPackEstadoPrevio = already;
        Intent intent = WhatsAppStickerApi.buildAddIntent(pkg, pack);
        try {
            startActivityForResult(intent, REQUEST_ADD_PACK);
            trace("ENABLE_STICKER_PACK -> " + pack.id + " stickers=" + pack.stickers.size()
                    + " animated=" + pack.animated + " target=" + pkg);
            setStatus("ESPERANDO A WHATSAPP\nConfirma el pack «" + pack.name
                    + "» en la pantalla de WhatsApp.\nDespués se verificará con el "
                    + "provider público de whitelist.");
        } catch (ActivityNotFoundException e) {
            pendingPackId = null;
            pendingPackPackage = null;
            pendingPackEstadoPrevio = -1;
            setStatus("ERROR\nWhatsApp no acepta el intent de packs en esta versión.");
        } catch (RuntimeException e) {
            pendingPackId = null;
            pendingPackPackage = null;
            pendingPackEstadoPrevio = -1;
            setStatus("ERROR\nNo se pudo abrir WhatsApp: " + e.getClass().getSimpleName());
        }
    }

    /** Selector de modalidades A/B/C y destino Messenger/Business. */
    void showAddPackModes(final StickerPackBuilder.Pack pack) {
        if (pack == null) return;
        final Dialog progresoModos = importProgress(
                "Validando el pack para WhatsApp…");
        new Thread(() -> {
            PackValidator.Result validado = PackValidator.validate(this, pack);
            runOnUiThread(() -> {
                progresoModos.dismiss();
                showAddPackModesValidado(pack, validado);
            });
        }, "validar-pack-modos").start();
    }

    private void showAddPackModesValidado(final StickerPackBuilder.Pack pack,
                                          final PackValidator.Result validation) {
        final List<WhatsAppStickerApi.Target> targets = WhatsAppStickerApi.targets(this);
        final AudioStickerProviderAdapter adapter =
                AudioStickerProviderAdapter.Registry.current(this);
        // Sticker sonoro solo con movimiento y audio detectado (pares
        // .ogg en la carpeta del pack); estático o sin audio, fuera.
        java.io.File[] archivosPack = StickerPackBuilder.dir(this, pack.id)
                .listFiles();
        boolean conAudio = false;
        if (archivosPack != null) {
            for (java.io.File f : archivosPack) {
                if (f.isFile() && f.getName().toLowerCase(java.util.Locale.US)
                        .endsWith(".ogg") && f.length() > 0) {
                    conAudio = true;
                    break;
                }
            }
        }
        final boolean mostrarSonoro = pack.animated && conAudio;
        String text = (validation.ok ? validation.message
                : "El pack no cumple el contrato oficial:\n" + validation.message)
                + "\n\nA · STICKER NATIVO CONVENCIONAL (API OFICIAL)\n"
                + "WhatsApp incorpora los WebP y reproduce la animación. El audio NO "
                + "forma parte del pack: el contrato oficial no tiene campo de audio."
                + "\n\nVÍDEO AUDIOVISUAL (MP4 H.264/AAC)\n"
                + "Se comparte como vídeo normal con su audio sincronizado."
                + (mostrarSonoro
                        ? "\n\nSTICKER SONORO NATIVO\n"
                                + adapter.unavailableReason(this)
                        : "");
        java.util.List<DialogoPrincipalCompose.Bloque> bloques =
                new ArrayList<>();
        bloques.add(new DialogoPrincipalCompose.Bloque(
                text, "muted", 9f, 8, 8));
        java.util.List<DialogoPrincipalCompose.Opcion> opciones =
                new ArrayList<>();
        DialogoPrincipalCompose.Opcion verify = new DialogoPrincipalCompose.Opcion(
                "VERIFICAR ESTADO DEL PACK", false, "accent", 6, () -> {
                    StringBuilder report = new StringBuilder();
                    for (WhatsAppStickerApi.Target target : targets) {
                        if (!target.installed) continue;
                        int state = WhatsAppStickerApi.queryWhitelist(this,
                                target.packageName, pack.id);
                        if (report.length() > 0) report.append('\n');
                        report.append(target.label).append(": ")
                                .append(WhatsAppStickerApi.statusLabel(state));
                    }
                    uiToast(report.length() == 0
                                    ? "WhatsApp no está instalado" : report.toString(),
                            Toast.LENGTH_LONG).show();
                });
        // Verificar no cierra el diálogo, como antes.
        verify.cerrarAntes = false;
        opciones.add(verify);
        boolean anyTarget = false;
        for (final WhatsAppStickerApi.Target target : targets) {
            if (!target.installed || !target.enabled) continue;
            anyTarget = true;
            int state = WhatsAppStickerApi.queryWhitelist(this,
                    target.packageName, pack.id);
            String label = (validation.ok ? "AÑADIR A " : "NO COMPATIBLE · ")
                    + target.label.toUpperCase(java.util.Locale.US)
                    + " · " + WhatsAppStickerApi.statusLabel(state);
            DialogoPrincipalCompose.Opcion add =
                    new DialogoPrincipalCompose.Opcion(
                            label, validation.ok, "green", 6, () -> {
                                if (!validation.ok) return;
                                launchAddPack(pack, target.packageName);
                            });
            add.habilitada = validation.ok;
            add.alfa = validation.ok ? 1f : 0.4f;
            opciones.add(add);
        }
        if (!anyTarget) {
            DialogoPrincipalCompose.Opcion aviso =
                    new DialogoPrincipalCompose.Opcion("", false, "red", 0,
                            () -> { });
            aviso.bloque = new DialogoPrincipalCompose.Bloque(
                    "No hay WhatsApp Messenger ni Business activos. "
                            + "Instálalos o actívalos para usar la API oficial de packs.",
                    "red", 9f, 6, 0);
            opciones.add(aviso);
        }
        // Actualización real del contenido: sube image_data_version y vuelve a
        // lanzar la incorporación para que WhatsApp relea el provider.
        for (final WhatsAppStickerApi.Target target : targets) {
            if (!target.installed || !target.enabled) continue;
            if (WhatsAppStickerApi.queryWhitelist(this, target.packageName, pack.id)
                    != WhatsAppStickerApi.WHITELIST_ADDED) continue;
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "ACTUALIZAR CONTENIDO EN "
                            + target.label.toUpperCase(java.util.Locale.US),
                    false, "accent", 6, () -> {
                        int version = StickerPackBuilder.bumpImageDataVersion(this, pack);
                        uiToast("image_data_version=" + version
                                        + ". WhatsApp releerá el pack.",
                                Toast.LENGTH_LONG).show();
                        launchAddPack(pack, target.packageName);
                    }));
            // Una opción por destino (Messenger y Business), no solo el primero.
        }
        final File media = mediaParaPack(pack);
        if (media != null) {
            opciones.add(new DialogoPrincipalCompose.Opcion(
                    "COMPARTIR MP4 AUDIOVISUAL", false, "amber", 6,
                    () -> WhatsAppIntegrationManager.shareFileAny(
                            this, media, "video/mp4")));
        }
        boolean apiAudioDisponible = adapter.isAvailable(this);
        if (mostrarSonoro) {
        DialogoPrincipalCompose.Opcion nativeAudio =
                new DialogoPrincipalCompose.Opcion(
                        apiAudioDisponible
                                ? "STICKER CON AUDIO (API OFICIAL)"
                                : "STICKER SONORO NATIVO (NO DISPONIBLE) "
                                + "(próximamente, esperando API)",
                        false, "muted", 6, () -> uiToast(
                                apiAudioDisponible
                                        ? "WhatsApp ya ofrece la API de stickers con audio: "
                                        + "usa «AÑADIR PACK ANIMADO A WHATSAPP (CON AUDIO)»."
                                        : adapter.unavailableReason(this),
                                Toast.LENGTH_LONG).show());
        nativeAudio.cerrarAntes = false;
        opciones.add(nativeAudio);
        }
        opciones.add(new DialogoPrincipalCompose.Opcion(
                "CERRAR", false, "text", 10, () -> { }));
        // Fase 4: lo pinta Compose con los mismos textos, orden y acciones.
        DialogoPrincipalCompose.mostrar(this,
                "AÑADIR PACK A WHATSAPP", "green", 13f, bloques, opciones);
    }

    // -------------------------------------------------------- fotogramas

    private void clearFrames() {
        for (FrameExtractor.Frame frame : frames) {
            if (frame.bitmap != null && !frame.bitmap.isRecycled()) frame.bitmap.recycle();
        }
        frames.clear();
        estadoFotogramas.setMiniaturas(new ArrayList<>());
        selectedFrames.clear();
        multiSelectMode = false;
        deleteFrameMode = false;
        estadoFotogramas.setSeleccionVisible(false);
        selectedFrameIndex = -1;
        selectedFrameMs = 0;
        if (selectedFrame512 != null) {
            selectedFrame512.recycle();
            selectedFrame512 = null;
        }
    }

    private void extractFrames(final Uri uri) {
        final int tokenCarga = cargaToken;
        final long inicioAlEmpezar = fragmentStartMs;
        final long finAlEmpezar = fragmentEndMs;
        pistaFotogramas("Extrayendo fotogramas…", "muted");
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
                    if (tokenCarga != cargaToken
                            || !uri.equals(selectedVideo)) {
                        for (FrameExtractor.Frame frame : extracted) {
                            if (frame.bitmap != null) frame.bitmap.recycle();
                        }
                        return;
                    }
                    if (uri.equals(selectedVideo)) {
                        for (FrameExtractor.Frame frame : frames) {
                            if (frame.bitmap != null) frame.bitmap.recycle();
                        }
                        boolean seleccionTocada = !selectedFrames.isEmpty()
                                || selectedFrameIndex >= 0;
                        frames.clear();
                        frames.addAll(extracted);
                        if (!seleccionTocada) {
                            selectedFrames.clear();
                            multiSelectMode = false;
                            deleteFrameMode = false;
                            estadoFotogramas.setSeleccionVisible(false);
                        }
                        long previousSource = sourceDurationMs;
                        if (finalDuration > 0) {
                            sourceDurationMs = Math.max(sourceDurationMs, finalDuration);
                        }
                        // No resetear lo que el usuario ya ajustó mientras
                        // se extraían los fotogramas: solo se inicializa el
                        // fragmento si sigue como al empezar la carga.
                        boolean fragmentoTocado =
                                fragmentStartMs != inicioAlEmpezar
                                        || fragmentEndMs != finAlEmpezar;
                        if (!fragmentoTocado) {
                            fragmentStartMs = 0;
                            if (fragmentEndMs <= 0
                                    || fragmentEndMs > sourceDurationMs
                                    || fragmentEndMs >= previousSource - 250) {
                                fragmentEndMs = sourceDurationMs;
                            }
                        } else {
                            fragmentStartMs = Math.max(0, Math.min(
                                    fragmentStartMs, sourceDurationMs));
                            fragmentEndMs = Math.max(fragmentStartMs + 300,
                                    Math.min(fragmentEndMs, sourceDurationMs));
                        }
                        updateMotionCards();
                        updateEntregPlayer();
                        if (frames.isEmpty()) {
                            pistaFotogramas("No hay fotogramas.",
                                    estadoFotogramas.getPistaColorRol());
                        } else {
                            pistaFotogramas("Toca un fotograma o mantén pulsado para más opciones.",
                                    estadoFotogramas.getPistaColorRol());
                            populateFrames();
                            if (!seleccionTocada
                                    || selectedFrameIndex >= frames.size()) {
                                selectSingleFrame(frames.size() / 2);
                            }
                            updateFragmentUi();
                            updateUi();
                        }
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    // Un error tardío no pisa el aviso del vídeo nuevo.
                    if (tokenCarga != cargaToken
                            || !uri.equals(selectedVideo)) return;
                    pistaFotogramas("No se pudieron extraer fotogramas: " + e.getMessage(), "amber");
                });
            }
        }, "frames").start();
    }

    private void populateFrames() {
        java.util.List<SeccionesPrincipalesCompose.MiniaturaFotograma>
                miniaturas = new ArrayList<>();
        for (int i = 0; i < frames.size(); i++) {
            miniaturas.add(new SeccionesPrincipalesCompose
                    .MiniaturaFotograma(frames.get(i).bitmap,
                    selectedFrames.contains(i)));
        }
        estadoFotogramas.setMiniaturas(miniaturas);
    }

    private void selectSingleFrame(int index) {
        if (index < 0 || index >= frames.size()) return;
        multiSelectMode = false;
        deleteFrameMode = false;
        estadoFotogramas.setSeleccionVisible(false);
        selectedFrames.clear();
        selectedFrames.add(index);
        selectedFrameIndex = index;
        selectedFrameMs = frames.get(index).timeMs;
        populateFrames();
        pistaFotogramas("Fotograma elegido: " + formatTime(selectedFrameMs) + " · mantén pulsada la miniatura para seleccionar y añadir.", "accent");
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
        pistaFotogramas(selectedFrames.size() + " seleccionados · " + (deleteFrameMode ? "pulsa ELIMINAR SELECCIONADAS" : "pulsa AÑADIR STICKERS SELECCIONADOS"), "accent");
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
        estadoFotogramas.setSeleccionVisible(true);
        estadoFotogramas.setSeleccionTexto(delete
                ? "ELIMINAR SELECCIONADAS"
                : "AÑADIR STICKERS SELECCIONADOS");
        populateFrames();
        pistaFotogramas(delete ? "Selecciona las imágenes y pulsa ELIMINAR SELECCIONADAS." : "Selecciona varias imágenes y pulsa AÑADIR STICKERS SELECCIONADOS.", "accent");
    }

    private void exitFrameSelectionMode() {
        multiSelectMode = false;
        deleteFrameMode = false;
        estadoFotogramas.setSeleccionVisible(false);
        selectedFrames.clear();
        if (selectedFrameIndex >= 0 && selectedFrameIndex < frames.size()) {
            selectedFrames.add(selectedFrameIndex);
        }
        populateFrames();
        pistaFotogramas("Toca un fotograma o mantén pulsado para más opciones.", "muted");
    }

    /**
     * Lee un fotograma con límite de espera. La causa de «PREPARANDO
     * ENCUADRE» pegado era que `MediaMetadataRetriever` puede quedarse
     * bloqueado en código nativo (códec que no responde) y no había
     * timeout ni cancelación: el diálogo esperaba para siempre. Aquí
     * la espera se abandona a los 12 s y se informa en español; el
     * hilo nativo bloqueado queda como demonio y su resultado tardío
     * se descarta, sin abrir el editor ni bloquear la interfaz.
     */
    private Bitmap rawFrameAtConLimite(
            Uri uri, long timeMs, int maxSize) throws Exception {
        java.util.concurrent.ExecutorService executor =
                java.util.concurrent.Executors.newSingleThreadExecutor(
                        runnable -> {
                            Thread thread = new Thread(
                                    runnable, "crop-frame-limitado");
                            thread.setDaemon(true);
                            return thread;
                        });
        java.util.concurrent.Future<Bitmap> future = executor.submit(
                () -> FrameExtractor.rawFrameAt(
                        this, uri, timeMs, maxSize));
        try {
            return future.get(12L, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            future.cancel(true);
            throw new Exception("la lectura del fotograma tardó más de "
                    + "12 segundos y se canceló la espera; el vídeo "
                    + "puede estar dañado o su códec no responde");
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw new Exception(cause == null
                    ? "error desconocido" : cause.toString());
        } finally {
            executor.shutdownNow();
        }
    }

    private void showCropEditor(final boolean forVideo, final int frameIndex) {
        if (bloquearSiOcupada()) return;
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
        // Fase 4 (2.65.38): preparación y editor los pinta Compose
        // (EditorRecorteCompose); la lógica sigue aquí. La preparación
        // es cancelable y la lectura tiene límite de espera: nunca se
        // queda pegada (ver rawFrameAtConLimite).
        final java.util.concurrent.atomic.AtomicBoolean terminado =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        final java.util.concurrent.atomic.AtomicBoolean cancelado =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        final Dialog progress = EditorRecorteCompose.mostrarPreparando(
                this, () -> {
                    if (!terminado.get()) {
                        cancelado.set(true);
                    }
                });
        new Thread(() -> {
            Bitmap raw = null;
            String error = null;
            try {
                raw = rawFrameAtConLimite(selectedVideo, time, 1024);
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final Bitmap bitmap = raw;
            final String failure = error;
            runOnUiThread(() -> {
                if (cancelado.get()) {
                    // El usuario canceló: el resultado tardío se
                    // descarta y no se abre el editor.
                    if (bitmap != null && !bitmap.isRecycled()) {
                        bitmap.recycle();
                    }
                    return;
                }
                terminado.set(true);
                progress.dismiss();
                if (bitmap == null) {
                    EditorRecorteCompose.mostrarErrorPreparando(this,
                            "No se pudo leer el fotograma: " + failure
                                    + "\n\nPuedes reintentarlo o "
                                    + "cancelar y elegir otro vídeo o "
                                    + "fotograma.",
                            () -> showCropEditor(forVideo, frameIndex));
                    return;
                }
                showCropEditorDialog(forVideo, frameIndex, time, bitmap, initial);
            });
        }, "crop-frame").start();
    }

    private void showCropEditorDialog(final boolean forVideo, final int frameIndex,
                                      final long time, final Bitmap bitmap,
                                      final CropSettings initial) {
        // Fase 4 (2.65.38): el contenedor y los controles los pinta
        // Compose (EditorRecorteCompose) con CropEditorView incrustado;
        // fotogramas, claves, aplicar y retroceso son los de siempre.
        final Dialog[] dialogo = new Dialog[1];
        dialogo[0] = EditorRecorteCompose.mostrarEditor(this, forVideo, bitmap,
                initial, Math.max(0, time), sourceDurationMs,
                this::formatTime,
                () -> videoTrack.summary(),
                (tiempoMs, alTerminar) -> new Thread(() -> {
                    Bitmap next = null;
                    String failure = null;
                    try {
                        // Mismo límite que la preparación inicial: si
                        // la lectura se bloquea, la línea de tiempo
                        // muestra el error en vez de cargar para siempre.
                        next = rawFrameAtConLimite(
                                selectedVideo, tiempoMs, 1024);
                    } catch (Exception e) {
                        failure = e.getMessage() == null
                                ? e.getClass().getSimpleName() : e.getMessage();
                    }
                    final Bitmap loaded = next;
                    final String error = failure;
                    runOnUiThread(() -> {
                        if (dialogo[0] == null || !dialogo[0].isShowing()) {
                            if (loaded != null) loaded.recycle();
                            return;
                        }
                        CropSettings at = loaded == null ? null
                                : (videoTrack.isEmpty()
                                        ? videoCrop.copy()
                                        : videoTrack.cropAt(tiempoMs));
                        alTerminar.terminar(
                                new EditorRecorteCompose.ResultadoFotograma(
                                        loaded, at, error));
                    });
                }, "crop-timeline-frame").start(),
                (tiempoMs, recorte) -> {
                    recordEdit();
                    videoTrack.put(tiempoMs, recorte);
                    uiToast("Clave guardada en " + formatTime(tiempoMs),
                            Toast.LENGTH_SHORT).show();
                    return true;
                },
                (tiempoMs, recorte) -> {
                    if (videoTrack.tieneClave(tiempoMs)) {
                        // Registrar ANTES de eliminar: si no, deshacer
                        // restauraba el estado ya sin la clave.
                        recordEdit();
                        videoTrack.remove(tiempoMs);
                        return true;
                    }
                    uiToast("No hay clave en " + formatTime(tiempoMs),
                            Toast.LENGTH_SHORT).show();
                    return false;
                },
                (recorte, tiempoActualMs) -> {
                    if (forVideo && !videoTrack.isEmpty()) {
                        recordEdit();
                        videoTrack.put(tiempoActualMs, recorte);
                        videoCrop = recorte.copy();
                        refreshAfterTracking();
                        setStatus("SEGUIMIENTO APLICADO\n" + videoTrack.summary());
                    } else {
                        applyCrop(forVideo, time, recorte, false);
                    }
                },
                recorte -> applyCrop(forVideo, time, recorte, true));
    }

    /** Refresca las vistas después de cambiar el seguimiento. */
    private void refreshAfterTracking() {
        if (entregCropGuide != null) {
            entregCropGuide.setVideoSize(entregVideoWidth, entregVideoHeight);
            entregCropGuide.setCrop(videoTrack.isEmpty()
                    ? videoCrop : videoTrack.cropAt(fragmentStartMs));
            estadoEntrega.setGuiaVisible(true);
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
            // «APLICAR A TODO» aplica de verdad a todo: el encuadre uniforme
            // sustituye el seguimiento por claves (antes, con claves, el
            // vídeo seguía usando el seguimiento y el registro anunciaba
            // valores no aplicados) y cada fotograma recibe ese encuadre.
            videoCrop = value.copy();
            videoTrack.clear();
            for (FrameExtractor.Frame frame : frames) {
                frameCrops.put(frame.timeMs, value.copy());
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
            estadoEntrega.setGuiaVisible(true);
        }
        if (!entregPlaying) {
            estadoEntrega.setPosterVisible(true);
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
        pistaFotogramas("Aplicando encuadre a los fotogramas…", "muted");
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
                    pistaFotogramas("No se pudo aplicar el encuadre: " + e.getMessage(), "amber");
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
                pistaFotogramas("Toca un fotograma o mantén pulsado para más opciones.", "muted");
                updateEntregFramePreview();
            });
        }, "crop-thumbs").start();
    }

    private void showFrameMenu(int index) {
        if (index < 0 || index >= frames.size()) return;
        // Fase 4 (2.65.37): lo pinta Compose (DialogosInternosCompose)
        // con la misma cabecera, filas y acciones que el menú clásico.
        java.util.List<DialogosInternosCompose.FilaMenuEdicion> filas =
                new ArrayList<>();
        filas.add(new DialogosInternosCompose.FilaMenuEdicion(
                "◉", "Elegir imagen", "Usar solo esta imagen", "accent",
                () -> selectSingleFrame(index)));
        filas.add(new DialogosInternosCompose.FilaMenuEdicion(
                "⛶", "Centrar imagen",
                "Elegir el encuadre 512×512 de esta imagen", "green",
                () -> showCropEditor(false, index)));
        filas.add(new DialogosInternosCompose.FilaMenuEdicion(
                "⊞", "Elegir varias imágenes",
                "Seleccionar varias para un mismo pack", "green",
                () -> enterFrameSelectionMode(false, index)));
        filas.add(new DialogosInternosCompose.FilaMenuEdicion(
                "⌫", "Eliminar imagen", "Quitar esta imagen de la lista",
                "red", () -> removeFrame(index)));
        filas.add(new DialogosInternosCompose.FilaMenuEdicion(
                "⊘", "Eliminar varias imágenes",
                "Seleccionar varias y borrarlas", "amber",
                () -> enterFrameSelectionMode(true, index)));
        DialogosInternosCompose.mostrarMenuEdicion(this,
                frames.get(index).bitmap,
                "IMAGEN · " + formatTime(frames.get(index).timeMs),
                filas, false, null);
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
            pistaFotogramas("No quedan fotogramas. Elige otro vídeo.", "amber");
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
        estadoFotogramas.setSeleccionVisible(false);
        populateFrames();
        if (frames.isEmpty()) {
            pistaFotogramas("No quedan fotogramas. Elige otro vídeo.", "amber");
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
        // Sin leyendas «FOTOGRAMA ELEGIDO · …» ni «IMAGEN/VÍDEO X … %»:
        // el vídeo de ENTREGA ocupa ese espacio de forma uniforme y la
        // guía de centrado sigue visible sobre él.
        estadoEntrega.setEtiquetaFotograma("");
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
        // Sin sustitución silenciosa: si la selección cae fuera del
        // fragmento, la lista queda vacía y quien llama avisa.
        return times;
    }

    private void addSelectedStickers() {
        addSelectedStickers(false);
    }

    private void addSelectedStickers(boolean usePlan) {
        if (bloquearSiOcupada()) return;
        if (selectedVideo == null) {
            uiToast( "Elige un vídeo primero", Toast.LENGTH_LONG).show();
            return;
        }
        if (frames.isEmpty()) {
            uiToast( "Extrae y selecciona fotogramas primero",
                    Toast.LENGTH_LONG).show();
            return;
        }
        // Selección fuera del fragmento: avisar y no sustituirla por
        // otro fotograma en silencio.
        if (fragmentEndMs > fragmentStartMs) {
            int fuera = 0;
            java.util.List<Integer> indicesSel =
                    new java.util.ArrayList<>(selectedFrames);
            if (indicesSel.isEmpty() && selectedFrameIndex >= 0) {
                indicesSel.add(selectedFrameIndex);
            }
            for (int indice : indicesSel) {
                if (indice >= 0 && indice < frames.size()) {
                    long t = frames.get(indice).timeMs;
                    if (t < fragmentStartMs - 1 || t > fragmentEndMs + 1) fuera++;
                }
            }
            if (fuera > 0 && !usePlan) {
                uiToast(fuera + " fotograma(s) seleccionado(s) quedan fuera "
                        + "del fragmento; ajusta el fragmento o la selección.",
                        Toast.LENGTH_LONG).show();
                setStatus("SELECCIÓN FUERA DEL FRAGMENTO\n"
                        + fuera + " fotograma(s) fuera de "
                        + formatTime(fragmentStartMs) + "–"
                        + formatTime(fragmentEndMs)
                        + ". No se sustituyen por otros.");
                return;
            }
            if (fuera > 0) {
                uiToast(fuera + " fotograma(s) fuera del fragmento no se "
                        + "usarán en el pack de imágenes.",
                        Toast.LENGTH_LONG).show();
            }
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
        final Uri fotoVideo = selectedVideo;
        final StickerTransformConfig fotoTransform = transformConfig();
        final String name = displayName(fotoVideo);
        final int count = times.size();
        exporting = true;
        disablePackButtons(true);
        updateUi();
        setStatus("CREANDO PACK DE " + count + " STICKER" + (count == 1 ? "" : "S") + "…\n"
                + (count < 3 ? "WhatsApp exige mínimo 3: se añaden transparentes de relleno."
                : "Solo se añadirán los fotogramas seleccionados."));
        new Thread(() -> {
            try {
                final StickerPackBuilder.Pack pack = StickerPackBuilder.buildFromFrames(
                        this, fotoVideo, times, name, fotoTransform, null);
                runOnUiThread(() -> {
                    exporting = false;
                    disablePackButtons(false);
                    pendingPackAnimated = false;
                    launchAddPack(pack, pkg);
                });
            } catch (Exception e) {
                final String message = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    exporting = false;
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
        values.put(MediaStore.Video.Media.IS_PENDING, 1);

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
            ContentValues done = new ContentValues();
            done.put(MediaStore.Video.Media.IS_PENDING, 0);
            getContentResolver().update(dest, done, null, null);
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


    /** Puente temporal para abrir opciones avanzadas que aún viven en Views. */
    private void handleUiIntent(Intent intent) {
        // Órdenes por extras: solo en build de depuración. En la publicada
        // ninguna otra app puede abrir centros ni exportar por intent.
        if (intent == null || !BuildConfig.DEBUG) return;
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
        // Doble guarda: la build publicada es release (DEBUG=false y sin
        // FLAG_DEBUGGABLE), así que los ganchos no responden aunque otra
        // app lance MainActivity con extras de prueba.
        boolean debuggable = (getApplicationInfo().flags
                & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (!BuildConfig.DEBUG || !debuggable) return;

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
                      new Thread(() -> {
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
                        if (found != null) { StickerPackBuilder.Pack elegido = found; runOnUiThread(() -> addAnimatedPackWithAudio(elegido, null)); }
                        else uiToast( "No hay pack animado válido",
                                Toast.LENGTH_LONG).show();
                      }).start();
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
                      new Thread(() -> {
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
                      }).start();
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
                                    + "export="
                                    + estadoFotogramas.getExportarHabilitado()
                                    + "\n"
                                    + "motionAudio="
                                    + estadoPreparar.getCrearHabilitado();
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
                    cutToFile(selectedVideo, transformConfig(), out, start, end);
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
