/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.media.MediaMetadataRetriever;
import android.os.Parcelable;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Punto único de integración con WhatsApp y con cualquier otra aplicación.
 *
 * Todos los archivos salen como content:// de FileProvider con permiso
 * temporal de lectura (FLAG_GRANT_READ_URI_PERMISSION + ClipData), el
 * mecanismo obligatorio desde Android 11 y recomendado en Android 16.
 */
public final class WhatsAppIntegrationManager {

    private WhatsAppIntegrationManager() {
    }

    public static String packageName(Context context) {
        if (context.getPackageManager().getLaunchIntentForPackage("com.whatsapp") != null) {
            return "com.whatsapp";
        }
        if (context.getPackageManager().getLaunchIntentForPackage("com.whatsapp.w4b") != null) {
            return "com.whatsapp.w4b";
        }
        return null;
    }

    /** Comparte con cualquier app, sin limitar el paquete a WhatsApp. */
    public static void shareAny(Activity activity, Intent intent, String title) {
        prepareIntent(intent);
        // Comprobar que alguna app resuelve el intent antes de abrir el
        // selector: el fallback general no debe fallar en silencio.
        try {
            List<ResolveInfo> resolvers = activity.getPackageManager()
                    .queryIntentActivities(intent,
                            PackageManager.MATCH_DEFAULT_ONLY);
            if (resolvers == null || resolvers.isEmpty()) {
                toast(activity, "Ninguna app instalada acepta este archivo "
                        + "(" + intent.getType() + ").");
                return;
            }
        } catch (RuntimeException ignored) {
            // Si la consulta falla, el chooser sigue siendo el camino.
        }
        // Sin grants a todas las apps que resuelven el intent: solo el
        // chooser concede lectura temporal a la app que el usuario elija.
        try {
            Intent chooser = Intent.createChooser(intent, title);
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            toast(activity, "No hay ninguna app compatible para compartir este archivo");
        } catch (SecurityException e) {
            toast(activity, "Android denegó el permiso temporal del archivo. "
                    + "Vuelve a intentarlo desde la app.");
        } catch (RuntimeException e) {
            toast(activity, "No se pudo abrir el selector para compartir: "
                    + safeMessage(e));
        }
    }

    /** Comparte primero con WhatsApp; si no está, usa el selector general. */
    public static void share(Activity activity, Intent intent, String title) {
        String pkg = packageName(activity);
        if (pkg == null) {
            shareAny(activity, intent, title);
            return;
        }
        intent.setPackage(pkg);
        prepareIntent(intent);
        // Grant solo al paquete destino elegido (WhatsApp), no a todos los
        // resolvers del intent.
        grantUris(activity, intent, pkg);
        try {
            Intent chooser = Intent.createChooser(intent, title);
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            intent.setPackage(null);
            String type = intent.getType();
            if (type == null || type.isEmpty()) intent.setType("*/*");
            prepareIntent(intent);
            shareAny(activity, intent, title);
        } catch (SecurityException e) {
            intent.setPackage(null);
            shareAny(activity, intent, title);
        } catch (RuntimeException e) {
            toast(activity, "No se pudo abrir WhatsApp para compartir: "
                    + safeMessage(e));
        }
    }

    /** Añade el flag y garantiza que todos los URI estén también en ClipData. */
    private static void prepareIntent(Intent intent) {
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ClipData clip = intent.getClipData();
        List<Uri> uris = urisOf(intent);
        if (clip == null && !uris.isEmpty()) {
            clip = ClipData.newRawUri(null, uris.get(0));
            for (int i = 1; i < uris.size(); i++) {
                clip.addItem(new ClipData.Item(uris.get(i)));
            }
            intent.setClipData(clip);
        }
    }

    private static List<Uri> urisOf(Intent intent) {
        List<Uri> uris = new ArrayList<>();
        Parcelable single = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (single instanceof Uri) uris.add((Uri) single);
        ArrayList<Parcelable> multiple =
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        if (multiple != null) {
            for (Parcelable parcelable : multiple) {
                if (parcelable instanceof Uri) uris.add((Uri) parcelable);
            }
        }
        ClipData clip = intent.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null && !uris.contains(uri)) uris.add(uri);
            }
        }
        return uris;
    }

    private static void grantUris(Activity activity, Intent intent, String pkg) {
        if (pkg == null) return;
        for (Uri uri : urisOf(intent)) {
            try {
                activity.grantUriPermission(pkg, uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (RuntimeException ignored) {
            }
        }
    }

    /**
     * Prepara el intent (copia a files/shared incluida) fuera del hilo
     * principal y lo lanza en el principal. Compartir un ZIP de muchos
     * stickers o decenas de WebP copiaba megabytes en el hilo de la
     * interfaz y congelaba el menú de envío.
     */
    private static void prepararEnHilo(Activity activity,
                                       java.util.function.Supplier<Intent> preparar,
                                       java.util.function.Consumer<Intent> lanzar) {
        new Thread(() -> {
            final Intent intent;
            try {
                intent = preparar.get();
            } catch (RuntimeException e) {
                activity.runOnUiThread(() -> toast(activity,
                        "No se pudo preparar el archivo: " + safeMessage(e)));
                return;
            }
            if (intent == null) return;
            activity.runOnUiThread(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    lanzar.accept(intent);
                }
            });
        }, "preparar-compartir").start();
    }

    public static boolean validate(Activity activity, File file) {
        if (file == null || !file.isFile()) {
            toast(activity, "El archivo no existe o ya fue eliminado");
            return false;
        }
        if (file.length() <= 0) {
            toast(activity, "El archivo está vacío y no se puede compartir");
            return false;
        }
        if (!file.canRead()) {
            toast(activity, "No hay permiso para leer el archivo");
            return false;
        }
        return true;
    }

    /**
     * Resuelve el MIME y comprueba que la firma binaria corresponda al formato
     * anunciado. Así nunca se comparte un MP3, MP4 o WebP como BIN y nunca se
     * etiqueta un archivo renombrado con un tipo que WhatsApp no reproduce.
     */
    private static String mimeOf(File file, String requested) {
        return MediaMime.validated(file, requested);
    }

    /** Comparte un archivo concreto con cualquier app compatible. */
    public static void shareFilesAny(Activity activity, List<File> files, String mime,
                                     String title) {
        if (files == null || files.isEmpty()) return;
        // Validar TODO antes de compartir: un subconjunto silencioso (sin
        // resumen) hacía creer que viajaban todos los archivos.
        List<String> invalidos = new ArrayList<>();
        for (File file : files) {
            if (file == null || !file.isFile() || file.length() <= 0
                    || !file.canRead()) {
                invalidos.add(file == null ? "(nulo)" : file.getName());
            }
        }
        if (!invalidos.isEmpty()) {
            toast(activity, "No se compartió nada: faltan o están vacíos "
                    + String.join(", ", invalidos));
            return;
        }
        prepararEnHilo(activity, () -> {
            List<Uri> uris = new ArrayList<>();
            for (File file : files) {
                try {
                    uris.add(StickerPackShare.uriFor(activity, file));
                } catch (RuntimeException e) {
                    throw new IllegalArgumentException(
                            "No se compartió nada: no se pudo preparar "
                                    + file.getName() + ": "
                                    + safeMessage(e));
                }
            }
            if (uris.isEmpty()) return null;
            Intent intent = new Intent(uris.size() == 1
                    ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
            // Par mixto WebP+Ogg: */* para que ambos archivos viajen.
            String type = "*/*".equals(mime) && files.size() > 1
                    ? "*/*" : mimeOf(files.get(0), mime);
            intent.setType(type);
            if (uris.size() == 1) {
                intent.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            } else {
                intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM,
                        new ArrayList<>(uris));
            }
            ClipData clip = ClipData.newRawUri(title, uris.get(0));
            for (int i = 1; i < uris.size(); i++) {
                clip.addItem(new ClipData.Item(uris.get(i)));
            }
            intent.setClipData(clip);
            return intent;
        }, intent -> {
            toast(activity, "Compartiendo " + urisOf(intent).size()
                    + " archivo(s): " + resumenNombres(files));
            shareAny(activity, intent, title);
        });
    }

    private static String resumenNombres(List<File> files) {
        StringBuilder texto = new StringBuilder();
        for (int i = 0; i < files.size() && i < 4; i++) {
            if (i > 0) texto.append(", ");
            texto.append(files.get(i).getName());
        }
        if (files.size() > 4) texto.append(" y ").append(files.size() - 4)
                .append(" más");
        return texto.toString();
    }

    /**
     * Comparte el par WebP+Ogg COMPLETO con otra app (ambos archivos).
     * Antes la opción «COMPARTIR WEBP + OGG» compartía solo el WebP.
     */
    public static void shareParWebpOggAny(Activity activity, File webp, File ogg) {
        if (!validate(activity, webp) || !validate(activity, ogg)) {
            toast(activity, "El par WebP + Ogg no está completo; "
                    + "no se compartió solo una parte.");
            return;
        }
        List<File> par = new ArrayList<>();
        par.add(webp);
        par.add(ogg);
        shareFilesAny(activity, par, "*/*", "Compartir WebP + Ogg (audio)");
    }

    public static void shareFileAny(Activity activity, File file, String mime) {
        if (!validate(activity, file)) return;
        prepararEnHilo(activity, () -> {
            Intent intent = buildSingleFileIntent(activity, file,
                    mimeOf(file, mime));
            MediaTrace.log(activity, "SHARE",
                    "file=" + file + " mime=" + intent.getType());
            return intent;
        }, intent -> shareAny(activity, intent,
                "Compartir " + file.getName()));
    }

    /**
     * Construye un envío de UN solo archivo con URI de FileProvider, ClipData y
     * permiso de lectura. Es el único contrato que WhatsApp acepta desde apps
     * externas: con ACTION_SEND_MULTIPLE responde «No se puede compartir más de
     * 1 archivo».
     */
    static Intent buildSingleFileIntent(Context context, File file, String mime)
            throws RuntimeException {
        Uri uri = StickerPackShare.uriFor(context, file);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(mimeOf(file, mime));
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_TITLE, file.getName());
        intent.putExtra(Intent.EXTRA_SUBJECT, file.getName());
        intent.setClipData(ClipData.newRawUri(file.getName(), uri));
        prepareIntent(intent);
        return intent;
    }

    /** Abre un archivo generado con otra aplicación (visor, explorador, etc.). */
    public static void openFile(Activity activity, File file, String mime) {
        if (!validate(activity, file)) return;
        try {
            Uri uri = StickerPackShare.uriFor(activity, file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mimeOf(file, mime));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent chooser = Intent.createChooser(intent, "Abrir " + file.getName());
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            toast(activity, "No hay ninguna app para abrir " + file.getName());
        } catch (RuntimeException e) {
            toast(activity, "No se pudo abrir el archivo: " + safeMessage(e));
        }
    }

    public static void shareZipAny(Activity activity, File zip) {
        shareFileAny(activity, zip, "application/zip");
    }

    public static void shareStkAny(Activity activity, File stk) {
        shareFileAny(activity, stk, MediaMime.STK);
    }

    public static void shareWebpsAny(Activity activity, StickerPackBuilder.Pack pack,
                                     List<StickerPackBuilder.StickerFile> stickers) {
        if (stickers == null || stickers.isEmpty()) return;
        startWebpShare(activity, pack, stickers, false);
    }

    public static void shareOneWebp(Activity activity, StickerPackBuilder.Pack pack,
                                    StickerPackBuilder.StickerFile sticker) {
        Uri uri;
        try {
            uri = StickerPackShare.stickerUris(activity, pack, sticker);
        } catch (RuntimeException e) {
            toast(activity, "No se pudo preparar el sticker: " + safeMessage(e));
            return;
        }
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("image/webp");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_TITLE, sticker.fileName);
        intent.setClipData(ClipData.newRawUri(pack.name, uri));
        share(activity, intent, "Enviar sticker WebP");
    }

    public static void shareWebps(Activity activity, StickerPackBuilder.Pack pack,
                                  List<StickerPackBuilder.StickerFile> stickers) {
        startWebpShare(activity, pack, stickers, true);
    }

    private static void startWebpShare(Activity activity, StickerPackBuilder.Pack pack,
                                       List<StickerPackBuilder.StickerFile> stickers,
                                       boolean whatsAppOnly) {
        if (pack == null || stickers == null || stickers.isEmpty()) return;
        if (whatsAppOnly) {
            // WhatsApp rechaza ACTION_SEND_MULTIPLE con «No se puede compartir
            // más de 1 archivo». Se envía un único .wastickers con la selección.
            if (stickers.size() == 1) {
                shareOneWebp(activity, pack, stickers.get(0));
            } else {
                sharePackArchive(activity, pack, stickers);
            }
            return;
        }
        // Preparación (copia de cada WebP a shared) fuera del hilo
        // principal: con decenas de stickers congelaba el menú.
        prepararEnHilo(activity, () -> prepararWebpsAny(activity, pack,
                        stickers),
                intent -> {
                    toast(activity, "Compartiendo " + urisOf(intent).size()
                            + " sticker(s) WebP de «" + pack.name + "»");
                    shareAny(activity, intent, "Compartir stickers WebP");
                });
    }

    /**
     * Intent de WebP para cualquier app. Subconjunto completo o nada,
     * con resumen: los inválidos no se descartan en silencio.
     */
    private static Intent prepararWebpsAny(Activity activity,
            StickerPackBuilder.Pack pack,
            List<StickerPackBuilder.StickerFile> stickers) {
        List<Uri> uris = new ArrayList<>();
        File dir = StickerPackBuilder.dir(activity, pack.id);
        List<String> invalidos = new ArrayList<>();
        for (StickerPackBuilder.StickerFile sticker : stickers) {
            File file = new File(dir, sticker.fileName);
            if (!file.isFile() || file.length() <= 0) {
                invalidos.add(sticker.fileName);
                continue;
            }
            try {
                uris.add(StickerPackShare.stickerUris(activity, pack, sticker));
            } catch (RuntimeException e) {
                invalidos.add(sticker.fileName);
            }
        }
        if (!invalidos.isEmpty() || uris.size() != stickers.size()) {
            throw new IllegalArgumentException(
                    "No se compartió la selección: faltan o están vacíos "
                            + String.join(", ", invalidos)
                            + ". Vuelve a crear el pack.");
        }
        Intent intent = new Intent(uris.size() == 1
                ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        intent.setType(uris.size() == 1 ? "image/webp" : "image/*");
        if (uris.size() == 1) {
            intent.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM,
                    new ArrayList<>(uris));
        }
        ClipData clip = ClipData.newRawUri(pack.name, uris.get(0));
        for (int i = 1; i < uris.size(); i++) {
            clip.addItem(new ClipData.Item(uris.get(i)));
        }
        intent.setClipData(clip);
        return intent;
    }

    public static void shareAllWebps(Activity activity, StickerPackBuilder.Pack pack) {
        if (pack == null) return;
        List<StickerPackBuilder.StickerFile> stickers = new ArrayList<>(pack.stickers);
        startWebpShare(activity, pack, stickers, true);
    }

    /**
     * Empaqueta la selección como un único .wastickers y lo envía a WhatsApp.
     * WhatsApp solo acepta un archivo por envío externo; el ZIP conserva todos
     * los stickers elegidos y el destinatario puede abrirlo con esta app.
     */
    private static void sharePackArchive(Activity activity, StickerPackBuilder.Pack pack,
                                         List<StickerPackBuilder.StickerFile> stickers) {
        final boolean subset = stickers.size() != pack.stickers.size();
        Toast.makeText(activity,
                "WhatsApp solo admite 1 archivo: preparando el pack .wastickers con "
                        + stickers.size() + " sticker(s)…",
                Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                final File file = subset
                        ? StickerPackShare.writeSubset(activity, pack, stickers)
                        : StickerPackShare.write(activity, pack);
                MediaTrace.log(activity, "SHARE", "pack=" + pack.id
                        + " file=" + file.getName() + " stickers=" + stickers.size());
                activity.runOnUiThread(() -> {
                    try {
                        Intent intent = buildSingleFileIntent(activity, file,
                                StickerPackShare.MIME);
                        share(activity, intent, "Enviar pack de stickers");
                    } catch (RuntimeException e) {
                        toast(activity, "No se pudo preparar el pack: "
                                + safeMessage(e));
                    }
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> toast(activity,
                        "No se pudo crear el pack para WhatsApp: " + safeMessage(e)));
            }
        }, "share-pack").start();
    }

    public static void shareSoundFiles(Activity activity, MediaItem item) {
        if (item == null || item.file == null || item.audioFile == null) {
            toast(activity, "El par WebP + Ogg no está completo");
            return;
        }
        if (!validate(activity, item.file) || !validate(activity, item.audioFile)) return;
        try {
            // WhatsApp solo acepta un archivo por envío: se manda el WebP.
            // El OGG se ofrece aparte con ENVIAR SOLO AUDIO (OGG).
            Intent intent = buildSingleFileIntent(activity, item.file, "image/webp");
            toast(activity, "WhatsApp admite 1 archivo: se envía el WebP. "
                    + "Usa «ENVIAR SOLO AUDIO» para el OGG.");
            share(activity, intent, "Enviar sticker WebP");
        } catch (RuntimeException e) {
            toast(activity, "No se pudo preparar el audio: " + safeMessage(e));
        }
    }

    /** Envía solo el OGG. WhatsApp no acepta WebP + OGG en el mismo envío. */
    public static void shareAudioFile(Activity activity, File audio) {
        if (audio == null || !audio.isFile()) {
            toast(activity, "El audio OGG no existe");
            return;
        }
        if (!validate(activity, audio)) return;
        try {
            Intent intent = buildSingleFileIntent(activity, audio,
                    StickerPackShare.mimeFor(audio));
            share(activity, intent, "Enviar audio OGG");
        } catch (RuntimeException e) {
            toast(activity, "No se pudo compartir el audio: " + safeMessage(e));
        }
    }

    public static void shareStk(Activity activity, File stk) {
        if (stk == null || !stk.isFile()) {
            toast(activity, "No se pudo crear el archivo .stk");
            return;
        }
        if (!validate(activity, stk)) return;
        prepararEnHilo(activity, () -> {
            Uri uri = StickerPackShare.uriFor(activity, stk);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType(mimeOf(stk, MediaMime.STK));
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_TITLE, stk.getName());
            intent.putExtra(Intent.EXTRA_SUBJECT, stk.getName());
            intent.setClipData(ClipData.newRawUri(stk.getName(), uri));
            return intent;
        }, intent -> share(activity, intent, "Enviar .stk de stickers"));
    }

    public static void shareZip(Activity activity, File zip) {
        if (zip == null || !zip.isFile()) {
            toast(activity, "No se pudo crear el ZIP");
            return;
        }
        if (!validate(activity, zip)) return;
        prepararEnHilo(activity, () -> {
            Uri uri = StickerPackShare.uriFor(activity, zip);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/zip");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_TITLE, zip.getName());
            intent.putExtra(Intent.EXTRA_SUBJECT, zip.getName());
            intent.setClipData(ClipData.newRawUri(zip.getName(), uri));
            return intent;
        }, intent -> share(activity, intent, "Enviar ZIP de stickers"));
    }

    public static void shareVideo(Activity activity, MediaItem item) {
        if (item == null || item.file == null || !item.file.isFile()) {
            toast(activity, "El vídeo no existe");
            return;
        }
        if (!validate(activity, item.file)) return;
        String mime = videoMimeFor(item.file);
        if (mime == null) {
            toast(activity, "Este archivo no es un vídeo MP4/WebM compatible. "
                    + "Usa el MP4 generado o «COMPARTIR VÍDEO CON OTRA APP».");
            return;
        }
        try {
            Intent intent = buildSingleFileIntent(activity, item.file, mime);
            mediaTraceShareVideo(activity, item, mime);
            share(activity, intent, "Enviar vídeo con audio");
        } catch (RuntimeException e) {
            toast(activity, "No se pudo compartir el vídeo: " + safeMessage(e));
        }
    }

    private static void mediaTraceShareVideo(Activity activity, MediaItem item, String mime) {
        MediaTrace.log(activity, "SHARE", "video=" + item.file + " mime=" + mime
                + " durationMs=" + item.durationMs + " hasAudio=" + item.hasAudio);
    }

    /**
     * MIME real del vídeo. Evita anunciar video/mp4 a un archivo que solo se
     * renombró a .mp4 al importarlo (MKV, WebM, MOV…), que WhatsApp rechaza.
     */
    static String videoMimeFor(File file) {
        if (file == null || !file.isFile() || file.length() == 0) return null;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String mime = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
            if (mime != null && mime.startsWith("video/")) return mime;
        } catch (Exception ignored) {
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            byte[] header = new byte[12];
            int read = in.read(header);
            if (read == 12 && header[4] == 'f' && header[5] == 't'
                    && header[6] == 'y' && header[7] == 'p') {
                return "video/mp4";
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static void openWhatsApp(Activity activity) {
        String pkg = packageName(activity);
        if (pkg == null) {
            toast(activity, "WhatsApp no está instalado");
            return;
        }
        Intent intent = activity.getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent != null) activity.startActivity(intent);
    }

    public static void shareText(Activity activity, String text, String title) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, text);
        share(activity, intent, title);
    }

    public static void addPackToWhatsApp(Activity activity, StickerPackBuilder.Pack pack) {
        if (pack == null) {
            toast(activity, "No hay pack para añadir");
            return;
        }
        if (activity instanceof MainActivity) {
            ((MainActivity) activity).showAddPackModes(pack);
            return;
        }
        String pkg = packageName(activity);
        if (pkg == null) {
            toast(activity, "WhatsApp no está instalado");
            return;
        }
        PackValidator.Result validation = PackValidator.validate(activity, pack);
        if (!validation.ok) {
            toast(activity, "Pack no compatible con WhatsApp: " + validation.message);
            return;
        }
        Intent intent = WhatsAppStickerApi.buildAddIntent(pkg, pack);
        try {
            activity.startActivityForResult(intent, 2001);
        } catch (ActivityNotFoundException e) {
            toast(activity, "WhatsApp no acepta añadir packs en esta versión");
        } catch (RuntimeException e) {
            toast(activity, "No se pudo abrir WhatsApp: " + safeMessage(e));
        }
    }

    private static void toast(Activity activity, String text) {
        if (activity == null || activity.isFinishing()) return;
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }

    private static String safeMessage(Throwable throwable) {
        if (throwable == null) return "error desconocido";
        String message = throwable.getMessage();
        return message == null || message.trim().isEmpty()
                ? throwable.getClass().getSimpleName() : message;
    }
}
