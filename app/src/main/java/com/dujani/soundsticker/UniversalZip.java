package com.dujani.soundsticker;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import java.util.zip.Deflater;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * ZIP universal de stickers: incluye el pack WebP (imagen o movimiento) y,
 * opcionalmente, el MP4 con audio. El destinatario lo abre con esta app y
 * puede añadir el pack a WhatsApp; el MP4 se guarda o se envía al creador.
 *
 * El manifiesto mantiene los campos de .wastickers para que el pack WebP
 * también sea compatible con Sticker Maker y apps similares.
 */
public final class UniversalZip {

    public static final String MIME = "application/zip";
    public static final String FORMAT = "sticker-whatsapp-android";
    public static final int VERSION = 1;
    private static final long MAX_MEDIA_BYTES = 50L * 1024 * 1024;

    public static final class Content {
        public StickerPackBuilder.Pack pack;
        public final List<MediaItem> media = new ArrayList<>();
    }

    private UniversalZip() {
    }

    public static File write(Context context, StickerPackBuilder.Pack pack, File media,
                             String mediaName) throws IOException {
        return write(context, pack, media, mediaName, null);
    }

    public static File write(Context context, StickerPackBuilder.Pack pack, File media,
                             String mediaName,
                             SoundStickerWriter.SoundSticker sound) throws IOException {
        File dir = new File(context.getFilesDir(), "shared");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta para compartir");
        }
        File out = nextFile(context, dir);
        JSONObject manifest = new JSONObject();
        try {
            manifest.put("format", FORMAT);
            manifest.put("version", VERSION);
            if (pack != null) {
                manifest.put("identifier", pack.id);
                manifest.put("name", pack.name);
                manifest.put("publisher", pack.publisher);
                manifest.put("tray_image_file", pack.trayFile);
                manifest.put("image_data_version", String.valueOf(pack.imageDataVersion));
                manifest.put("avoid_cache", false);
                manifest.put("animated_sticker_pack", pack.animated);
                manifest.put("android_play_store_link", "");
                manifest.put("ios_app_download_link", "");
                JSONArray stickers = new JSONArray();
                for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                    JSONObject item = new JSONObject();
                    item.put("image_file", sticker.fileName);
                    item.put("emojis", new JSONArray().put(sticker.emoji));
                    item.put("accessibility_text", sticker.accessibility);
                    stickers.put(item);
                }
                manifest.put("stickers", stickers);
            }
            JSONArray mediaArray = new JSONArray();
            if (media != null && media.isFile()) {
                JSONObject item = new JSONObject();
                String name = mediaName == null || mediaName.isEmpty()
                        ? media.getName() : mediaName;
                item.put("file", "video_1.mp4");
                item.put("name", name);
                item.put("mime", "video/mp4");
                item.put("duration_ms", durationMs(media));
                item.put("has_audio", true);
                mediaArray.put(item);
            }
            manifest.put("media", mediaArray);
            JSONArray sounds = new JSONArray();
            if (sound != null) {
                JSONObject item = new JSONObject();
                item.put("webp", "sound_sticker.webp");
                item.put("audio", "sound_sticker.ogg");
                item.put("name", sound.name == null ? "Sticker con audio" : sound.name);
                item.put("sha256", sound.sha256);
                sounds.put(item);
            }
            manifest.put("sound_stickers", sounds);
            manifest.put("readme", "README.txt");
        } catch (Exception e) {
            throw new IOException("No se pudo crear manifest.json", e);
        }

        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out))) {
            zip.setLevel(Deflater.NO_COMPRESSION);
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();

            if (pack != null) {
                File packDir = StickerPackBuilder.dir(context, pack.id);
                addFile(zip, new File(packDir, pack.trayFile == null ? "tray.png" : pack.trayFile),
                        "tray.png");
                for (StickerPackBuilder.StickerFile sticker : pack.stickers) {
                    addFile(zip, new File(packDir, sticker.fileName), sticker.fileName);
                }
            }
            if (media != null && media.isFile()) addFile(zip, media, "video_1.mp4");
            if (sound != null) {
                addFile(zip, sound.webp, "sound_sticker.webp");
                addFile(zip, sound.ogg, "sound_sticker.ogg");
                zip.putNextEntry(new ZipEntry("sound_sticker.json"));
                zip.write(soundJson(sound).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("sound_sticker.proto"));
                zip.write(SOUND_PROTO.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }

            zip.putNextEntry(new ZipEntry("README.txt"));
            zip.write(readme(pack, media).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return out;
    }

    public static File writeStk(Context context, StickerPackBuilder.Pack pack, File media,
                                String mediaName,
                                SoundStickerWriter.SoundSticker sound) throws IOException {
        File zip = write(context, pack, media, mediaName, sound);
        File stk = new File(zip.getParentFile(),
                zip.getName().replaceAll("\\.zip$", ".stk"));
        if (stk.exists() && !stk.delete()) throw new IOException("No se pudo crear el .stk");
        if (!zip.renameTo(stk)) {
            copyFile(zip, stk);
            zip.delete();
        }
        return stk;
    }

    private static void copyFile(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from);
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        }
    }

    public static Content read(Context context, File zipFile, String source) throws Exception {
        Content content = new Content();
        File mediaDir = new File(new File(context.getFilesDir(), "imported_media"),
                "zip_" + System.currentTimeMillis());
        try (ZipFile zip = new ZipFile(zipFile)) {
            ZipEntry manifestEntry = zip.getEntry("manifest.json");
            if (manifestEntry == null) throw new IOException("Falta manifest.json");
            JSONObject manifest = new JSONObject(readEntry(zip, manifestEntry));
            JSONArray media = manifest.optJSONArray("media");
            if (media != null) {
                for (int i = 0; i < media.length(); i++) {
                    JSONObject item = media.getJSONObject(i);
                    String name = baseName(item.optString("file", ""));
                    if (name.isEmpty()) continue;
                    ZipEntry entry = zip.getEntry(name);
                    if (entry == null) continue;
                    if (!mediaDir.isDirectory() && !mediaDir.mkdirs()) {
                        throw new IOException("No se pudo crear la carpeta de medios");
                    }
                    File out = new File(mediaDir, name);
                    extract(zip, entry, out, MAX_MEDIA_BYTES);
                    content.media.add(new MediaItem(out,
                            item.optString("name", out.getName()),
                            item.optString("mime", "video/mp4"),
                            item.optLong("duration_ms", durationMs(out)),
                            item.optBoolean("has_audio", true)));
                }
            }
            JSONArray sounds = manifest.optJSONArray("sound_stickers");
            if (sounds != null) {
                for (int i = 0; i < sounds.length(); i++) {
                    JSONObject item = sounds.getJSONObject(i);
                    String webpName = baseName(item.optString("webp", "sound_sticker.webp"));
                    String audioName = baseName(item.optString("audio", "sound_sticker.ogg"));
                    ZipEntry webpEntry = zip.getEntry(webpName);
                    ZipEntry audioEntry = zip.getEntry(audioName);
                    if (webpEntry == null || audioEntry == null) continue;
                    if (!mediaDir.isDirectory() && !mediaDir.mkdirs()) {
                        throw new IOException("No se pudo crear la carpeta de medios");
                    }
                    File webp = new File(mediaDir, webpName);
                    File audio = new File(mediaDir, audioName);
                    extract(zip, webpEntry, webp, 2L * 1024 * 1024);
                    extract(zip, audioEntry, audio, 2L * 1024 * 1024);
                    content.media.add(new MediaItem(webp, audio,
                            item.optString("name", "Sticker con audio"), 10_000));
                }
            }
            JSONArray stickers = manifest.optJSONArray("stickers");
            if (stickers != null && stickers.length() > 0) {
                if (stickers.length() >= PackValidator.MIN_STICKERS) {
                    content.pack = PackImporter.importZip(context, zipFile, source);
                } else {
                    // ZIP de un solo sticker (o dos): se completa a 3 copias.
                    JSONObject first = stickers.getJSONObject(0);
                    String name = baseName(first.optString("image_file", ""));
                    ZipEntry entry = name.isEmpty() ? null : zip.getEntry(name);
                    if (entry != null) {
                        File temp = new File(context.getCacheDir(),
                                "single_" + System.currentTimeMillis() + ".webp");
                        extract(zip, entry, temp, 2L * 1024 * 1024);
                        try {
                            content.pack = StickerPackBuilder.buildFromWebpFile(
                                    context, temp, manifest.optString("name", "ZIP"));
                        } finally {
                            temp.delete();
                        }
                    }
                }
            }
        }
        if (content.pack == null && content.media.isEmpty()) {
            throw new IOException("El ZIP no contiene stickers ni vídeos compatibles");
        }
        return content;
    }

    private static synchronized File nextFile(Context context, File dir) {
        SharedPreferences prefs = context.getSharedPreferences("zip_names",
                Context.MODE_PRIVATE);
        int counter = prefs.getInt("counter", 0);
        String date = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        File out;
        do {
            counter++;
            if (counter > 9999) counter = 1;
            out = new File(dir, String.format(Locale.US,
                    "STK_PK-%s-WA%04d.zip", date, counter));
        } while (out.exists());
        prefs.edit().putInt("counter", counter).apply();
        return out;
    }

    private static String soundJson(SoundStickerWriter.SoundSticker sound) {
        JSONObject json = new JSONObject();
        try {
            json.put("format", "whatsapp-sound-sticker");
            json.put("field", 134);
            json.put("message", "audioStickerMessage");
            JSONObject sticker = new JSONObject();
            sticker.put("file", "sound_sticker.webp");
            sticker.put("mimetype", "image/webp");
            sticker.put("sha256", sound.stickerSha256 == null ? "" : sound.stickerSha256);
            json.put("sticker", sticker);
            JSONObject audio = new JSONObject();
            audio.put("file", "sound_sticker.ogg");
            audio.put("mimetype", "audio/ogg; codecs=opus");
            audio.put("sha256", sound.sha256 == null ? "" : sound.sha256);
            audio.put("bytes", sound.audioBytes);
            json.put("audio", audio);
            json.put("emojis", new JSONArray().put("🔊"));
            json.put("note", "El mensaje nativo audioStickerMessage (campo 134) requiere "
                    + "una sesión de WhatsApp. Usa tools/wa-sound-bridge.js con Baileys.");
        } catch (Exception ignored) {
        }
        return json.toString();
    }

    private static final String SOUND_PROTO = "syntax = \"proto2\";\n"
            + "// Esquema de referencia del mensaje nativo de sound sticker.\n"
            + "message Message {\n"
            + "  optional AudioStickerMessage audioStickerMessage = 134;\n"
            + "}\n"
            + "message AudioStickerMessage {\n"
            + "  optional FutureProofMessage message = 1;\n"
            + "}\n"
            + "message FutureProofMessage {\n"
            + "  optional InnerMessage message = 1;\n"
            + "}\n"
            + "message InnerMessage {\n"
            + "  optional StickerMessage stickerMessage = 26;\n"
            + "}\n"
            + "message StickerMessage {\n"
            + "  // campos 1..22: mediaKey, fileSha256, fileEncSha256, url, directPath...\n"
            + "  optional uint32 premium = 24;\n"
            + "  optional string emojis = 25;\n"
            + "  optional AudioMessage audioMessage = 26;\n"
            + "}\n"
            + "message AudioMessage {\n"
            + "  optional string mimetype = 1;\n"
            + "  optional bytes fileSha256 = 2;\n"
            + "  optional uint64 fileLength = 3;\n"
            + "  optional uint32 seconds = 4;\n"
            + "  optional bool ptt = 5;\n"
            + "}\n";

    private static String readme(StickerPackBuilder.Pack pack, File media) {
        StringBuilder text = new StringBuilder();
        text.append("STICKER WHATSAPP ANDROID\n\n");
        text.append("Abre este ZIP con la app Sticker Whatsapp Android.\n\n");
        if (pack != null) {
            text.append("Pack: ").append(pack.name).append("\n");
            text.append("Stickers: ").append(pack.stickers.size()).append("\n");
            text.append("Tipo: ").append(pack.animated ? "movimiento (WebP animado)"
                    : "imágenes (WebP)").append("\n\n");
            text.append("En la app pulsa AÑADIR A MI BANDEJA DE WHATSAPP para instalarlo.\n\n");
        }
        if (media != null) {
            text.append("Vídeo con audio: ").append(media.getName()).append("\n\n");
            text.append("WhatsApp no permite audio dentro de un pack nativo. La app puede "
                    + "guardar el MP4 en la galería, enviarlo como vídeo o abrir el creador "
                    + "de stickers de WhatsApp para que le añadas el audio allí.\n");
        }
        text.append("\nLos packs WebP son 512×512: estáticos ≤100 KB, animados ≤500 KB, "
                + "máximo 10 s, 3–30 stickers y portada PNG 96×96.\n");
        return text.toString();
    }

    private static long durationMs(File file) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String value = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION);
            return value == null ? 0 : Long.parseLong(value);
        } catch (Exception e) {
            return 0;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    private static String readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            byte[] data = in.readNBytes(1024 * 1024 + 1);
            if (data.length > 1024 * 1024) throw new IOException("manifest.json demasiado grande");
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    private static void addFile(ZipOutputStream zip, File file, String name) throws IOException {
        if (!file.isFile()) throw new IOException("Falta " + name);
        zip.putNextEntry(new ZipEntry(name));
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) zip.write(buffer, 0, read);
        }
        zip.closeEntry();
    }

    private static void extract(ZipFile zip, ZipEntry entry, File destination, long max)
            throws IOException {
        try (InputStream in = zip.getInputStream(entry);
             FileOutputStream out = new FileOutputStream(destination)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            long total = 0;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > max) throw new IOException("Archivo del ZIP demasiado grande");
                out.write(buffer, 0, read);
            }
        }
    }

    private static String baseName(String value) {
        if (value == null) return "";
        String clean = value.replace('\\', '/');
        int slash = clean.lastIndexOf('/');
        if (slash >= 0) clean = clean.substring(slash + 1);
        clean = clean.replaceAll("[^A-Za-z0-9._-]", "_");
        if (clean.equals("..") || clean.equals(".")) return "";
        return clean;
    }
}
