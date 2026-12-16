/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Crea un pack de stickers WebP de 512×512 (3 fotogramas del MP4) que WhatsApp
 * puede importar directamente con el intent ENABLE_STICKER_PACK, sin pasar por
 * su creador nativo.
 */
public final class StickerPackBuilder {

    private static final java.util.concurrent.atomic.AtomicLong SECUENCIA_ID =
            new java.util.concurrent.atomic.AtomicLong();

    /** ID único incluso entre generaciones concurrentes en el mismo ms. */
    private static String nuevoId(String prefijo) {
        return prefijo + System.currentTimeMillis() + "-"
                + SECUENCIA_ID.incrementAndGet() + "-"
                + (System.nanoTime() & 0xFFFFFFL);
    }

    /** Huella de ajustes de codificación para la clave de caché. */
    private static String huellaAjustes(Context context) {
        WebpOptimizer.Ajustes ajustes = WebpOptimizer.leerAjustes(context);
        return "#ajustes#" + ajustes.optimizarExpreso + "#"
                + ajustes.automatico + "#" + ajustes.objetivoKb
                + "#" + ajustes.calidadMinima;
    }

    public static final String AUTHORITY =
            BuildConfig.APPLICATION_ID + ".stickercontentprovider";
    private static final String PREFS = "sticker_packs";
    private static final int STICKER_SIZE = 512;
    private static final int STATIC_LIMIT_BYTES = 99_000;

    public static final class StickerFile {
        public final String fileName;
        public final String emoji;
        public String accessibility;

        StickerFile(String fileName, String emoji, String accessibility) {
            this.fileName = fileName;
            this.emoji = emoji;
            this.accessibility = accessibility;
        }
    }

    public static final class Pack {
        public String id;
        public String name;
        public String publisher;
        public String trayFile;
        public final List<StickerFile> stickers = new ArrayList<>();
        public boolean animated;
        public int segmentSeconds;
        /**
         * Inicio (ms) y duración (ms) de cada sticker dentro del medio
         * fusionado. Permiten generar un Ogg/Opus distinto y sincronizado por
         * sticker aunque las duraciones del plan sean mixtas.
         */
        public final List<Long> segmentStartsMs = new ArrayList<>();
        public final List<Integer> segmentDurationsMs = new ArrayList<>();
        /**
         * Nombre visible elegido por el usuario para cada sticker. Se guarda
         * junto al pack para que un reenvío conserve exactamente el mismo
         * nombre; el nombre del archivo interno nunca cambia.
         */
        public final List<String> stickerNames = new ArrayList<>();
        public int imageDataVersion = 1;
        public String sourcePath;
        public String sourceKey;
        public String publicUrl;
        public long createdAt;
        /** Aviso del optimizador si algún sticker quedó bajo la calidad
         *  mínima fijada; vacío si todos la alcanzaron. No se persiste:
         *  es el aviso de esta creación. */
        public String avisoCalidad = "";
        /** Vista de un solo sticker (REENVIAR ÚLTIMO): comparte id/carpeta
         *  con el pack real pero jamás debe guardarse encima de él. */
        public boolean vistaIndividual = false;
    }

    private StickerPackBuilder() {
    }

    /**
     * Pack que se añade a la bandeja de WhatsApp: la vista individual
     * de REENVIAR ÚLTIMO tiene 1 sticker y WhatsApp exige mínimo 3,
     * así que la bandeja usa el pack completo original, igual que el
     * menú de creación. El resto de opciones opera sobre el último.
     */
    /**
     * Pack completo real para enviar por Baileys: la vista individual de
     * REENVIAR ÚLTIMO solo trae 1 sticker, pero el envío debe leer los
     * stickers reales del pack creado (p. ej. 50), igual que el menú de
     * creación. Sin mínimo de bandeja: vale también para packs de 1 o 2.
     */
    public static Pack packCompleto(Pack vista, Pack completo) {
        if (vista != null && vista.vistaIndividual && completo != null
                && completo.stickers != null && !completo.stickers.isEmpty()) {
            return completo;
        }
        return vista;
    }

    public static Pack packParaBandeja(Pack vista, Pack completo) {
        if (vista != null && vista.vistaIndividual && completo != null
                && completo.stickers != null
                && completo.stickers.size() >= 3) {
            return completo;
        }
        return vista;
    }

    public static File dir(Context context, String id) {
        return new File(new File(context.getFilesDir(), "stickerpacks"), id);
    }

    public static Pack build(Context context, File source, String sourceName,
                             Bitmap chosenFrame, long chosenTimeMs) throws IOException {
        String key = source.getAbsolutePath() + "#" + huella(source) + "#" + chosenTimeMs;
        Pack existing = findBySource(context, key);
        if (existing != null) {
            save(context, existing);
            return existing;
        }

        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Pack pack = new Pack();
        try {
            retriever.setDataSource(source.getAbsolutePath());
            long durationMs = 0;
            String d = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) {
                try {
                    durationMs = Long.parseLong(d);
                } catch (NumberFormatException ignored) {
                }
            }
            if (durationMs <= 0) durationMs = 1000;

            pack.id = nuevoId(BuildConfig.APPLICATION_ID + ".pack.");
            pack.name = "Sticker";
            if (pack.name.length() > 120) pack.name = pack.name.substring(0, 120);
            pack.publisher = "Laboratorio de stickers";
            pack.trayFile = "tray.png";
            pack.sourcePath = source.getAbsolutePath();
            pack.sourceKey = key;
            pack.createdAt = System.currentTimeMillis();

            File dir = dir(context, pack.id);
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("No se pudo crear la carpeta del pack");
            }

            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            Bitmap tray = null;
            if (chosenFrame != null) {
                writeWebp(chosenFrame, new File(dir, "sticker_1.webp"));
                pack.stickers.add(new StickerFile("sticker_1.webp", "🎬",
                        "Sticker"));
                tray = Bitmap.createScaledBitmap(chosenFrame, 96, 96, true);
            }
            long[] times = {
                    Math.min(400, durationMs / 10),
                    durationMs / 2,
                    Math.max(0, durationMs - 300)
            };
            for (int i = 0; i < times.length && pack.stickers.size() < 3; i++) {
                Bitmap frame = retriever.getFrameAtTime(times[i] * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST);
                if (frame == null) continue;
                Bitmap square = square(frame, paint);
                if (square != frame) frame.recycle();

                String fileName = "sticker_" + (pack.stickers.size() + 1) + ".webp";
                File out = new File(dir, fileName);
                writeWebp(square, out);
                if (tray == null) {
                    tray = Bitmap.createScaledBitmap(square, 96, 96, true);
                }
                square.recycle();
                pack.stickers.add(new StickerFile(fileName, "🎬",
                        "Sticker"));
            }

            if (pack.stickers.isEmpty()) {
                throw new IOException("No se pudo extraer ningún fotograma del MP4");
            }
            while (pack.stickers.size() < 3) {
                StickerFile first = pack.stickers.get(0);
                String copyName = "sticker_" + (pack.stickers.size() + 1) + ".webp";
                copyFile(new File(dir, first.fileName), new File(dir, copyName));
                pack.stickers.add(new StickerFile(copyName, first.emoji, first.accessibility));
            }

            // La portada ya se generó con el primer fotograma: no se vuelve a
            // decodificar el vídeo solo para el tray.
            if (tray != null) {
                try (FileOutputStream out = new FileOutputStream(new File(dir, "tray.png"))) {
                    tray.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                tray.recycle();
            }

            save(context, pack);
            cleanupOld(context, pack.id);
            return pack;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Crea un pack nuevo solo con los stickers seleccionados de otro pack.
     * Si hay menos de 3, repite los elegidos para cumplir el mínimo de WhatsApp.
     */
    /**
     * Par con audio de un sticker del pack origen, por su posición.
     * Devuelve [webp, ogg] o null si ese sticker no tiene par.
     */
    private static File[] parDeOrigen(Context context, Pack source,
                                      StickerFile sticker) {
        int indice = source.stickers.indexOf(sticker);
        if (indice < 0) return null;
        File dir = dir(context, source.id);
        File webp = new File(dir, "sound_sticker_" + (indice + 1) + ".webp");
        File ogg = new File(dir, "sound_sticker_" + (indice + 1) + ".ogg");
        return webp.isFile() || ogg.isFile() ? new File[]{webp, ogg} : null;
    }

    /**
     * Valida los pares copiados a un pack derivado: si hay pares, deben
     * cubrir exactamente los stickers elegidos y validar completos.
     * Devuelve null si está bien (incluido «sin audio») o el motivo.
     */
    public static String validarParesDelPack(Context context, Pack pack,
                                             int elegidos) {
        if (pack == null) return "sin pack";
        File dir = dir(context, pack.id);
        int pares = 0;
        for (int i = 1; i <= Math.max(elegidos, pack.stickers.size()); i++) {
            File webp = new File(dir, "sound_sticker_" + i + ".webp");
            File ogg = new File(dir, "sound_sticker_" + i + ".ogg");
            if (!webp.isFile() && !ogg.isFile()) continue;
            pares++;
            String error = SoundStickerWriter.validarPar(webp, ogg);
            if (error != null) return "par " + i + " inválido: " + error;
        }
        if (pares > 0 && pares != elegidos) {
            return "hay " + pares + " pares con audio para " + elegidos
                    + " stickers elegidos";
        }
        return null;
    }

    /** Copia el par del elegido a su nueva posición, validándolo antes. */
    private static boolean copiarParElegido(Context context, Pack source,
                                            StickerFile sticker, File dir,
                                            int nuevoIndice) throws IOException {
        File[] par = parDeOrigen(context, source, sticker);
        if (par == null) return false;
        String error = SoundStickerWriter.validarPar(par[0], par[1]);
        if (error != null) {
            throw new IOException("El sticker elegido no tiene audio íntegro: "
                    + error + "; no se crea una selección muda");
        }
        copyFile(par[0], new File(dir, "sound_sticker_" + nuevoIndice + ".webp"));
        copyFile(par[1], new File(dir, "sound_sticker_" + nuevoIndice + ".ogg"));
        return true;
    }

    public static Pack buildSubset(Context context, Pack source,
                                   List<StickerFile> chosen) throws IOException {
        return buildSubset(context, source, chosen, null);
    }

    public static Pack buildSubset(Context context, Pack source,
                                   List<StickerFile> chosen,
                                   FrameListener listener) throws IOException {
        return buildSubset(context, source, chosen, listener, true);
    }

    /**
     * Subconjunto con o sin pares de audio. Sin pares: la selección
     * se detectó animada/estática SIN audio y el menú avanzado no
     * debe resucitar el audio del pack de origen (Baileys, reproducir
     * sticker + audio ni pack con audio).
     */
    public static Pack buildSubset(Context context, Pack source,
                                   List<StickerFile> chosen,
                                   FrameListener listener,
                                   boolean copiarPares) throws IOException {
        if (source == null || chosen == null || chosen.isEmpty()) {
            throw new IOException("No hay stickers seleccionados");
        }
        File sourceDir = dir(context, source.id);
        Pack pack = new Pack();
        pack.id = nuevoId(BuildConfig.APPLICATION_ID + ".pack.subset.");
        pack.name = "Selección";
        if (pack.name.length() > 120) pack.name = pack.name.substring(0, 120);
        pack.publisher = source.publisher;
        pack.trayFile = "tray.png";
        pack.animated = source.animated;
        pack.sourcePath = source.sourcePath;
        pack.sourceKey = source.id + "#subset#" + System.currentTimeMillis();
        pack.createdAt = System.currentTimeMillis();

        File dir = dir(context, pack.id);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta de la selección");
        }
        int index = 1;
        int conPar = 0;
        for (StickerFile sticker : chosen) {
            File from = new File(sourceDir, sticker.fileName);
            if (!from.isFile()) throw new IOException("Falta " + sticker.fileName);
            String name = "sticker_" + index + ".webp";
            copyFile(from, new File(dir, name));
            // El par WebP+Ogg del elegido viaja con él (antes se perdía),
            // salvo selección sin audio: ahí no viaja ningún par.
            if (copiarPares
                    && copiarParElegido(context, source, sticker, dir, index)) {
                conPar++;
            }
            pack.stickers.add(new StickerFile(name, sticker.emoji, sticker.accessibility));
            if (listener != null) listener.onProgress(index, chosen.size());
            index++;
        }
        if (conPar > 0 && conPar != chosen.size()) {
            throw new IOException("Solo " + conPar + " de " + chosen.size()
                    + " stickers elegidos tienen audio íntegro; no se crea "
                    + "una selección con stickers mudos");
        }
        int base = pack.stickers.size();
        while (pack.stickers.size() < 3) {
            StickerFile first = pack.stickers.get(pack.stickers.size() % base);
            String name = "sticker_" + index + ".webp";
            StickerFile repetido = chosen.get((index - 1) % chosen.size());
            copyFile(new File(sourceDir, repetido.fileName),
                    new File(dir, name));
            if (copiarPares) {
                copiarParElegido(context, source, repetido, dir, index);
            }
            pack.stickers.add(new StickerFile(name, first.emoji, first.accessibility));
            index++;
        }
        File tray = new File(sourceDir, source.trayFile == null ? "tray.png" : source.trayFile);
        if (tray.isFile()) {
            copyFile(tray, new File(dir, "tray.png"));
        } else {
            Bitmap bitmap = BitmapFactory.decodeFile(
                    new File(sourceDir, chosen.get(0).fileName).getAbsolutePath());
            if (bitmap == null) throw new IOException("No se pudo crear la portada");
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 96, 96, true);
            if (scaled != bitmap) bitmap.recycle();
            try (FileOutputStream out = new FileOutputStream(new File(dir, "tray.png"))) {
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            scaled.recycle();
        }
        for (StickerFile sticker : chosen) {
            int indice = source.stickers.indexOf(sticker);
            pack.stickerNames.add(indice >= 0
                    && indice < source.stickerNames.size()
                    ? source.stickerNames.get(indice) : "");
        }
        pack.segmentSeconds = source.segmentSeconds;
        save(context, pack);
        // «Último» = último elegido real, con su par si lo tiene.
        registrarElegido(context, pack, chosen.size(), conPar > 0);
        return pack;
    }

    private static void registrarElegido(Context context, Pack pack,
                                         int indiceElegido, boolean conAudio) {
        File dir = dir(context, pack.id);
        if (conAudio) {
            File webp = new File(dir,
                    "sound_sticker_" + indiceElegido + ".webp");
            File ogg = new File(dir,
                    "sound_sticker_" + indiceElegido + ".ogg");
            if (SoundStickerWriter.validarPar(webp, ogg) == null) {
                LastStickerStore.record(context, pack, webp.getName(), ogg,
                        null, LastStickerStore.KIND_AUDIO);
                return;
            }
        }
        String nombre = "sticker_" + indiceElegido + ".webp";
        if (new File(dir, nombre).isFile()) {
            LastStickerStore.record(context, pack, nombre, null, null, null);
        }
    }

    /** Crea un pack de 3 copias a partir de una imagen (JPEG/PNG/WebP). */
    public static Pack buildFromBitmap(Context context, Bitmap bitmap, String name)
            throws IOException {
        if (bitmap == null) throw new IOException("La imagen no se pudo decodificar");
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        Bitmap square = square(bitmap, paint);
        Pack pack = new Pack();
        pack.id = nuevoId(BuildConfig.APPLICATION_ID + ".pack.file.");
        pack.name = "Sticker";
        if (pack.name.length() > 120) pack.name = pack.name.substring(0, 120);
        pack.publisher = "Laboratorio de stickers";
        pack.trayFile = "tray.png";
        pack.animated = false;
        pack.createdAt = System.currentTimeMillis();
        File dir = dir(context, pack.id);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta del pack");
        }
        for (int i = 1; i <= 3; i++) {
            String fileName = "sticker_" + i + ".webp";
            writeWebp(square, new File(dir, fileName));
            pack.stickers.add(new StickerFile(fileName, "🖼️",
                    "Sticker importado desde un archivo"));
        }
        Bitmap tray = Bitmap.createScaledBitmap(square, 96, 96, true);
        try (FileOutputStream out = new FileOutputStream(new File(dir, "tray.png"))) {
            tray.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        if (tray != square) tray.recycle();
        square.recycle();
        save(context, pack);
        return pack;
    }

    /** Crea un pack de 3 copias a partir de un WebP 512×512 ya existente. */
    public static Pack buildFromWebpFile(Context context, File file, String name)
            throws IOException {
        validateWebp(file);
        Pack pack = new Pack();
        pack.id = nuevoId(BuildConfig.APPLICATION_ID + ".pack.file.");
        pack.name = "Sticker";
        if (pack.name.length() > 120) pack.name = pack.name.substring(0, 120);
        pack.publisher = "Laboratorio de stickers";
        pack.trayFile = "tray.png";
        pack.animated = PackValidator.isAnimatedWebp(file);
        pack.createdAt = System.currentTimeMillis();
        File dir = dir(context, pack.id);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta del pack");
        }
        for (int i = 1; i <= 3; i++) {
            String fileName = "sticker_" + i + ".webp";
            copyFile(file, new File(dir, fileName));
            pack.stickers.add(new StickerFile(fileName, "🖼️",
                    "Sticker importado desde un archivo"));
        }
        Bitmap source = BitmapFactory.decodeFile(file.getAbsolutePath());
        if (source == null) throw new IOException("No se pudo leer el WebP");
        Bitmap tray = Bitmap.createScaledBitmap(source, 96, 96, true);
        if (tray != source) source.recycle();
        try (FileOutputStream out = new FileOutputStream(new File(dir, "tray.png"))) {
            tray.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        tray.recycle();
        save(context, pack);
        return pack;
    }

    /**
     * Crea un pack de 3 copias de un sticker concreto. WhatsApp exige mínimo 3
     * stickers, así que esta es la vía para que un sticker individual pueda
     * añadirse a la bandeja del destinatario mediante ENABLE_STICKER_PACK.
     */
    public static Pack buildSingle(Context context, Pack source, StickerFile sticker)
            throws IOException {
        File sourceDir = dir(context, source.id);
        File sourceSticker = new File(sourceDir, sticker.fileName);
        if (!sourceSticker.isFile()) throw new IOException("Falta el sticker de origen");
        Pack pack = new Pack();
        pack.id = nuevoId(BuildConfig.APPLICATION_ID + ".pack.single.");
        pack.name = "Sticker individual";
        if (pack.name.length() > 120) pack.name = pack.name.substring(0, 120);
        pack.publisher = source.publisher;
        pack.trayFile = "tray.png";
        pack.animated = source.animated;
        pack.sourcePath = source.sourcePath;
        pack.sourceKey = source.id + "#single#" + sticker.fileName;
        pack.publicUrl = source.publicUrl;
        pack.createdAt = System.currentTimeMillis();

        File dir = dir(context, pack.id);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta del pack individual");
        }
        boolean conPar = false;
        for (int i = 1; i <= 3; i++) {
            String name = "sticker_" + i + ".webp";
            copyFile(sourceSticker, new File(dir, name));
            // Las 3 copias llevan el par del elegido, no solo el WebP mudo.
            if (copiarParElegido(context, source, sticker, dir, i)) {
                conPar = true;
            }
            pack.stickers.add(new StickerFile(name, sticker.emoji, sticker.accessibility));
        }
        File tray = new File(sourceDir, source.trayFile == null ? "tray.png" : source.trayFile);
        if (tray.isFile()) {
            copyFile(tray, new File(dir, "tray.png"));
        } else {
            Bitmap bitmap = BitmapFactory.decodeFile(sourceSticker.getAbsolutePath());
            if (bitmap == null) throw new IOException("No se pudo crear la portada");
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 96, 96, true);
            if (scaled != bitmap) bitmap.recycle();
            try (FileOutputStream out = new FileOutputStream(new File(dir, "tray.png"))) {
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            scaled.recycle();
        }
        int indice = source.stickers.indexOf(sticker);
        if (indice >= 0 && indice < source.stickerNames.size()) {
            pack.stickerNames.add(source.stickerNames.get(indice));
        }
        pack.segmentSeconds = source.segmentSeconds;
        save(context, pack);
        registrarElegido(context, pack, 1, conPar);
        return pack;
    }

    /** Avisa del avance real al crear cada fotograma del pack. */
    public interface FrameListener {
        void onProgress(int done, int total);
    }

    /** Crea un pack solo con los fotogramas elegidos (mínimo 3 de WhatsApp). */
    public static Pack buildFromFrames(Context context, android.net.Uri videoUri,
                                       java.util.List<Long> times, String sourceName)
            throws IOException {
        return buildFromFrames(context, videoUri, times, sourceName,
                (Map<Long, CropSettings>) null, null);
    }

    public static Pack buildFromFrames(Context context, android.net.Uri videoUri,
                                       java.util.List<Long> times, String sourceName,
                                       Map<Long, CropSettings> crops)
            throws IOException {
        return buildFromFrames(context, videoUri, times, sourceName, crops, null);
    }

    /**
     * Pack de fotogramas con la transformación compartida: cada fotograma
     * usa su ajuste propio o, si no tiene, el del vídeo en ese instante
     * (modalidades A/B/C sin doble aplicación).
     */
    public static Pack buildFromFrames(Context context, android.net.Uri videoUri,
                                       java.util.List<Long> times, String sourceName,
                                       StickerTransformConfig transform,
                                       FrameListener listener)
            throws IOException {
        Map<Long, CropSettings> crops = transform == null
                ? null : transform.cropsFotogramas(times);
        return buildFromFrames(context, videoUri, times, sourceName, crops, listener);
    }

    public static Pack buildFromFrames(Context context, android.net.Uri videoUri,
                                       java.util.List<Long> times, String sourceName,
                                       Map<Long, CropSettings> crops,
                                       FrameListener listener)
            throws IOException {
        if (times == null || times.isEmpty()) {
            throw new IOException("No hay fotogramas seleccionados");
        }
        Pack pack = new Pack();
        pack.id = nuevoId(BuildConfig.APPLICATION_ID + ".pack.sel.");
        pack.name = "Selección";
        if (pack.name.length() > 120) pack.name = pack.name.substring(0, 120);
        pack.publisher = "Laboratorio de stickers";
        pack.trayFile = "tray.png";
        pack.sourcePath = videoUri.toString();
        pack.sourceKey = videoUri + "#sel#" + times;
        pack.createdAt = System.currentTimeMillis();
        pack.animated = false;

        File dir = dir(context, pack.id);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta del pack");
        }

        int count = Math.min(times.size(), 30);
        // Un solo MediaMetadataRetriever para todos los fotogramas elegidos:
        // antes se abría el vídeo una vez por fotograma.
        List<Long> wanted = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) wanted.add(times.get(i));
        java.util.List<FrameExtractor.Frame> extracted =
                FrameExtractor.extractAt(context, videoUri, wanted, STICKER_SIZE, crops);
        // Fotogramas fallidos NO se rellenan con transparentes en
        // silencio: si falta alguno, error claro y sin pack a medias.
        if (extracted.size() != count) {
            for (FrameExtractor.Frame frame : extracted) {
                if (frame.bitmap != null) frame.bitmap.recycle();
            }
            borrarDir(dir);
            throw new IOException("No se pudieron extraer "
                    + (count - extracted.size()) + " de " + count
                    + " fotogramas seleccionados; elige otros instantes "
                    + "o vuelve a cargar el vídeo.");
        }

        // La portada se obtiene del primer fotograma ya extraído, sin volver a
        // decodificarlo por separado.
        Bitmap tray = null;
        if (!extracted.isEmpty()) {
            tray = Bitmap.createScaledBitmap(extracted.get(0).bitmap, 96, 96, true);
        }
        // Compresión WebP en paralelo acotado: cada fotograma es
        // independiente y el orden del pack se conserva por índice.
        int totalFrames = extracted.size();
        java.util.concurrent.ExecutorService poolFrames =
                java.util.concurrent.Executors.newFixedThreadPool(
                        Math.max(1, Math.min(4, totalFrames)));
        try {
            java.util.List<java.util.concurrent.Future<?>> futuros =
                    new java.util.ArrayList<>();
            java.util.concurrent.atomic.AtomicInteger hechos =
                    new java.util.concurrent.atomic.AtomicInteger();
            for (int idx = 0; idx < totalFrames; idx++) {
                final int indice = idx;
                final FrameExtractor.Frame frame = extracted.get(idx);
                futuros.add(poolFrames.submit(() -> {
                    String fileName = "sticker_" + (indice + 1) + ".webp";
                    writeWebp(frame.bitmap, new File(dir, fileName));
                    frame.bitmap.recycle();
                    int done = hechos.incrementAndGet();
                    if (listener != null) {
                        listener.onProgress(done, count);
                    }
                    return null;
                }));
            }
            for (java.util.concurrent.Future<?> futuro : futuros) {
                try {
                    futuro.get();
                } catch (Exception e) {
                    throw new IOException("No se pudo comprimir un fotograma: "
                            + e.getMessage(), e);
                }
            }
        } finally {
            poolFrames.shutdown();
        }
        for (int idx = 0; idx < totalFrames; idx++) {
            pack.stickers.add(new StickerFile("sticker_" + (idx + 1) + ".webp",
                    "🎬", "Sticker"));
        }
        while (pack.stickers.size() < 3) {
            String fileName = "sticker_" + (pack.stickers.size() + 1) + ".webp";
            Bitmap blank = Bitmap.createBitmap(STICKER_SIZE, STICKER_SIZE,
                    Bitmap.Config.ARGB_8888);
            writeWebp(blank, new File(dir, fileName));
            blank.recycle();
            pack.stickers.add(new StickerFile(fileName, "⬜",
                    "Relleno: WhatsApp exige al menos 3 stickers por pack"));
        }

        // Portada obligatoria y validada: sin tray.png el pack falla
        // al añadirlo a WhatsApp, así que no se guarda sin ella.
        if (tray == null) {
            borrarDir(dir);
            throw new IOException("No se pudo crear la portada (tray.png) "
                    + "del pack; vuelve a intentarlo.");
        }
        try (FileOutputStream out = new FileOutputStream(new File(dir, "tray.png"))) {
            tray.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        tray.recycle();
        File trayFile = new File(dir, "tray.png");
        if (!trayFile.isFile() || trayFile.length() <= 0
                || pack.stickers.size() < 3) {
            borrarDir(dir);
            throw new IOException("El pack no superó la validación "
                    + "(portada o cantidad de stickers).");
        }
        for (StickerFile sticker : pack.stickers) {
            File file = new File(dir, sticker.fileName);
            if (!file.isFile() || file.length() <= 0) {
                borrarDir(dir);
                throw new IOException("Falta el sticker " + sticker.fileName
                        + " del pack; no se guarda incompleto.");
            }
        }

        save(context, pack);
        cleanupOld(context, pack.id);
        return pack;
    }

    /** Borra una carpeta de pack recién creada que no se va a guardar. */
    private static void borrarDir(File dir) {
        try {
            File[] hijos = dir.listFiles();
            if (hijos != null) {
                for (File hijo : hijos) {
                    if (hijo.isDirectory()) borrarDir(hijo);
                    else hijo.delete();
                }
            }
            dir.delete();
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Cantidad real de stickers animados a crear, sin mínimo heredado:
     * crear 1 o 2 stickers (enviar a un chat, con audio) es válido y el
     * progreso debe decir 1/1 o 1/2…2/2. El mínimo de 3 es solo de
     * WhatsApp para importar un pack a la bandeja, y se comprueba en esa
     * ruta, no inflando aquí la cantidad (antes Math.max(3, ...) hacía
     * anunciar «1/3» creando un solo sticker).
     */
    static int totalSegmentosAnimados(int stickerCount, int desired) {
        return stickerCount > 0 ? stickerCount : Math.max(1, desired);
    }

    /**
     * Numerador coherente con el paralelismo: el primer sticker aún sin
     * terminar (1-based), no «terminados + 1». Si el 3.º acaba antes que
     * el 1.º, sigue siendo el sticker 1 el que está en curso; al acabar
     * todos, el numerador es el total.
     */
    static int stickerActualEnProgreso(int[] progresoSegmento) {
        if (progresoSegmento == null || progresoSegmento.length == 0) return 1;
        for (int i = 0; i < progresoSegmento.length; i++) {
            if (progresoSegmento[i] < 100) return i + 1;
        }
        return progresoSegmento.length;
    }

    /** Texto «Sticker X/Y · Z s · creando animación…» con la cantidad real. */
    static String textoProgresoAnimado(int[] progresoSegmento,
                                       int[] duracionesSegundos) {
        int total = progresoSegmento == null ? 1
                : Math.max(1, progresoSegmento.length);
        int actual = Math.min(total, stickerActualEnProgreso(progresoSegmento));
        int duracion = duracionesSegundos != null
                && actual - 1 < duracionesSegundos.length
                ? duracionesSegundos[actual - 1] : 0;
        return "Sticker " + actual + "/" + total + " · " + duracion
                + " s · creando animación…";
    }

    /** Crea un pack animado: fragmentos VP8/WebP de la misma duración. */
    public static Pack buildAnimated(Context context, File source, String sourceName,
                                     int segmentSeconds, int totalSeconds,
                                     AnimatedWebpEncoder.Listener listener) throws IOException {
        return buildAnimated(context, source, sourceName, segmentSeconds, totalSeconds,
                0, listener);
    }

    public static synchronized Pack buildAnimated(Context context, File source, String sourceName,
                                     int segmentSeconds, int totalSeconds, int stickerCount,
                                     AnimatedWebpEncoder.Listener listener) throws IOException {
        segmentSeconds = Math.max(1, Math.min(30, segmentSeconds));
        totalSeconds = Math.max(1, Math.min(900, totalSeconds));
        String key = source.getAbsolutePath() + "#" + huella(source) + "#animated#"
                + segmentSeconds + "#" + totalSeconds + "#" + stickerCount
                + huellaAjustes(context);
        Pack existing = findBySource(context, key);
        if (existing != null) {
            save(context, existing);
            return existing;
        }

        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Pack pack = new Pack();
        try {
            retriever.setDataSource(source.getAbsolutePath());
            long durationMs = 0;
            String d = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) {
                try {
                    durationMs = Long.parseLong(d);
                } catch (NumberFormatException ignored) {
                }
            }
            if (durationMs < 1200) durationMs = 1200;

            pack.id = nuevoId(BuildConfig.APPLICATION_ID + ".pack.anim.");
            // Un sticker nunca debe quedar más corto que el fragmento elegido:
            // si el fragmento dura menos que el segmento, se usa el fragmento
            // completo; si dura más, se repiten segmentos completos.
            int effectiveSegment = Math.max(1, Math.min(segmentSeconds, totalSeconds));
            int desired = Math.max(1,
                    (totalSeconds + effectiveSegment - 1) / effectiveSegment);
            int totalSegments = totalSegmentosAnimados(stickerCount, desired);
            pack.name = "Sticker animado";
            if (pack.name.length() > 120) pack.name = pack.name.substring(0, 120);
            pack.publisher = "Laboratorio de stickers";
            pack.trayFile = "tray.png";
            pack.sourcePath = source.getAbsolutePath();
            pack.sourceKey = key;
            pack.createdAt = System.currentTimeMillis();
            pack.animated = true;
            pack.segmentSeconds = effectiveSegment;

            File dir = dir(context, pack.id);
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("No se pudo crear la carpeta del pack animado");
            }

            long totalUs = Math.min(durationMs * 1000L, totalSeconds * 1_000_000L);
            final int segments = totalSegments;
            long segmentUs = Math.min(effectiveSegment * 1_000_000L, totalUs);
            final int uniqueSegments = Math.max(1,
                    (int) (totalUs / Math.max(1L, segmentUs)));
            for (int i = 0; i < segments; i++) {
                String fileName = "sticker_" + (i + 1) + ".webp";
                File out = new File(dir, fileName);
                if (i >= uniqueSegments) {
                    int sourceIndex = i % uniqueSegments;
                    File previous = new File(dir, "sticker_" + (sourceIndex + 1) + ".webp");
                    copyFile(previous, out);
                    validateWebp(out);
                    pack.stickers.add(new StickerFile(fileName, "🎬",
                            "Sticker animado"));
                    pack.segmentStartsMs.add(sourceIndex * segmentUs / 1000L);
                    pack.segmentDurationsMs.add((int) (segmentUs / 1000L));
                    if (listener != null) {
                        listener.onProgress((i + 1) * 100 / segments,
                                "Sticker " + (i + 1) + "/" + segments + " · repetido");
                    }
                    continue;
                }
                long startUs = i * segmentUs;
                long endUs = Math.min(startUs + segmentUs, totalUs);
                if (endUs - startUs < 300_000L) {
                    startUs = Math.max(0, totalUs - segmentUs);
                    endUs = totalUs;
                }
                final int segment = i;
                WebpOptimizer.Resultado resultadoOpt = WebpOptimizer.optimizar(
                        context, source, startUs, endUs, out,
                        WebpOptimizer.leerAjustes(context), (percent, stage) -> {
                            if (listener != null) {
                                listener.onProgress(
                                        (segment * 100 + percent) / segments,
                                        "Movimiento " + (segment + 1) + "/" + segments
                                                + " · " + stage);
                            }
                        });
                if (!resultadoOpt.avisoCalidad.isEmpty()
                        && pack.avisoCalidad.isEmpty()) {
                    pack.avisoCalidad = resultadoOpt.avisoCalidad;
                }
                validateWebp(out);
                pack.stickers.add(new StickerFile(fileName, "🎬",
                        "Sticker animado"));
                pack.segmentStartsMs.add(startUs / 1000L);
                pack.segmentDurationsMs.add((int) Math.max(1L, (endUs - startUs) / 1000L));
            }

            Bitmap trayFrame = retriever.getFrameAtTime(300_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST);
            if (trayFrame != null) {
                Bitmap tray = Bitmap.createScaledBitmap(trayFrame, 96, 96, true);
                if (tray != trayFrame) trayFrame.recycle();
                try (FileOutputStream out = new FileOutputStream(new File(dir, "tray.png"))) {
                    tray.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                tray.recycle();
            }

            save(context, pack);
            cleanupOld(context, pack.id);
            return pack;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    /** Pack animado con segmentos de duración mixta, sin repetir ni solapar. */
    public static synchronized Pack buildAnimatedSegments(Context context, File source, String sourceName,
                                             List<StickerPlan.Segment> segments,
                                             long baseOffsetMs,
                                             AnimatedWebpEncoder.Listener listener)
            throws IOException {
        if (segments == null || segments.isEmpty()) {
            throw new IOException("No hay segmentos para generar");
        }
        StringBuilder keyBuilder = new StringBuilder(source.getAbsolutePath())
                .append('#').append(huella(source))
                .append("#segments#").append(baseOffsetMs);
        for (StickerPlan.Segment segment : segments) {
            keyBuilder.append('#').append(segment.startMs).append('-').append(segment.endMs);
        }
        keyBuilder.append(huellaAjustes(context));
        String key = keyBuilder.toString();
        Pack existing = findBySource(context, key);
        if (existing != null) {
            save(context, existing);
            return existing;
        }

        Pack pack = new Pack();
        pack.id = nuevoId(BuildConfig.APPLICATION_ID + ".pack.anim.");
        StringBuilder mix = new StringBuilder();
        for (Map.Entry<Integer, Integer> entry : countSegments(segments).entrySet()) {
            if (mix.length() > 0) mix.append(" + ");
            mix.append(entry.getValue()).append("×").append(entry.getKey()).append(" s");
        }
        pack.name = "Sticker animado";
        if (pack.name.length() > 120) pack.name = pack.name.substring(0, 120);
        pack.publisher = "Laboratorio de stickers";
        pack.trayFile = "tray.png";
        pack.sourcePath = source.getAbsolutePath();
        pack.sourceKey = key;
        pack.createdAt = System.currentTimeMillis();
        pack.animated = true;
        pack.segmentSeconds = segments.get(0).durationSeconds;

        File dir = dir(context, pack.id);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta del pack animado");
        }
        int total = segments.size();
        // Segmentos en paralelo acotado a 4: cada uno usa su propio
        // extractor/decodificador/codificador VP8 y su archivo destino; el
        // orden del pack se conserva por índice. Antes era secuencial y el
        // tiempo crecía linealmente con el número de stickers.
        final WebpOptimizer.Ajustes ajustes = WebpOptimizer.leerAjustes(context);
        final int[] progresoSegmento = new int[total];
        final int[] duracionesSegmento = new int[total];
        for (int i = 0; i < total; i++) {
            duracionesSegmento[i] = segments.get(i).durationSeconds;
        }
        // Hilos con pila amplia (8 MB) como defensa: la codificación VP8
        // y el optimizador anidan muchas llamadas y la pila por defecto
        // de un hilo de pool es justa. La causa raíz de la recursión sin
        // cota ya está eliminada; esto solo da margen.
        final java.util.concurrent.atomic.AtomicInteger numeroHilo =
                new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.ExecutorService poolSegmentos =
                java.util.concurrent.Executors.newFixedThreadPool(
                        Math.max(1, Math.min(4, total)), runnable -> {
                            Thread hilo = new Thread(null, runnable,
                                    "segmento-sticker-"
                                            + numeroHilo.incrementAndGet(),
                                    8L * 1024 * 1024);
                            return hilo;
                        });
        try {
            java.util.List<java.util.concurrent.Future<?>> futuros =
                    new java.util.ArrayList<>();
            for (int i = 0; i < total; i++) {
                final int index = i;
                final StickerPlan.Segment segment = segments.get(i);
                futuros.add(poolSegmentos.submit(() -> {
                    String fileName = "sticker_" + (index + 1) + ".webp";
                    File out = new File(dir, fileName);
                    long startUs = Math.max(0,
                            (segment.startMs - baseOffsetMs) * 1000L);
                    long endUs = Math.max(startUs + 300_000L,
                            (segment.endMs - baseOffsetMs) * 1000L);
                    WebpOptimizer.Resultado resultadoOpt =
                            WebpOptimizer.optimizar(context, source, startUs,
                            endUs, out, ajustes, (percent, stage) -> {
                                synchronized (progresoSegmento) {
                                    // Monotónico por segmento y texto estable:
                                    // antes cada hilo en paralelo imponía su
                                    // propio «Sticker X/Y» y el texto parpadeaba
                                    // entre segmentos.
                                    if (percent > progresoSegmento[index]) {
                                        progresoSegmento[index] = percent;
                                    }
                                    int suma = 0;
                                    for (int valor : progresoSegmento) {
                                        suma += valor;
                                    }
                                    if (listener != null) {
                                        // Total = segmentos reales del plan
                                        // (1 -> 1/1, 2 -> 1/2 y 2/2) y
                                        // numerador/duración del primer
                                        // sticker sin terminar, no del hilo
                                        // que casualmente reporta.
                                        listener.onProgress(suma / total,
                                                textoProgresoAnimado(
                                                        progresoSegmento,
                                                        duracionesSegmento));
                                    }
                                }
                            });
                    if (!resultadoOpt.avisoCalidad.isEmpty()) {
                        synchronized (pack) {
                            if (pack.avisoCalidad.isEmpty()) {
                                pack.avisoCalidad = resultadoOpt.avisoCalidad;
                            }
                        }
                    }
                    validateWebp(out);
                    return null;
                }));
            }
            for (java.util.concurrent.Future<?> futuro : futuros) {
                try {
                    futuro.get();
                } catch (Exception e) {
                    // No seguir creando en segundo plano tras el error.
                    for (java.util.concurrent.Future<?> pendiente : futuros) {
                        pendiente.cancel(false);
                    }
                    if (e instanceof InterruptedException) {
                        Thread.currentThread().interrupt();
                    }
                    Throwable causa = e.getCause() == null ? e : e.getCause();
                    if (causa instanceof IOException) {
                        throw (IOException) causa;
                    }
                    if (causa instanceof StackOverflowError) {
                        throw new IOException("No se pudo crear el sticker "
                                + "animado: se agotó la pila de codificación "
                                + "incluso reintentando sin caché. Prueba una "
                                + "duración menor o un fragmento más corto.",
                                causa);
                    }
                    throw new IOException("No se pudo crear un sticker animado: "
                            + causa.getMessage(), causa);
                }
            }
        } finally {
            poolSegmentos.shutdown();
        }
        for (int i = 0; i < total; i++) {
            StickerPlan.Segment segment = segments.get(i);
            long startUs = Math.max(0, (segment.startMs - baseOffsetMs) * 1000L);
            long endUs = Math.max(startUs + 300_000L,
                    (segment.endMs - baseOffsetMs) * 1000L);
            pack.stickers.add(new StickerFile("sticker_" + (i + 1) + ".webp",
                    "🎬", "Sticker animado"));
            pack.segmentStartsMs.add(startUs / 1000L);
            pack.segmentDurationsMs.add(
                    (int) Math.max(1L, (endUs - startUs) / 1000L));
        }

        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap trayFrame = null;
        try {
            retriever.setDataSource(source.getAbsolutePath());
            trayFrame = retriever.getFrameAtTime(300_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST);
        } catch (RuntimeException ignored) {
            // Si el contenedor no deja extraer el fotograma, se usa el primer
            // WebP ya validado como miniatura del pack.
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
        if (trayFrame == null && !pack.stickers.isEmpty()) {
            trayFrame = BitmapFactory.decodeFile(
                    new File(dir, pack.stickers.get(0).fileName).getAbsolutePath());
        }
        if (trayFrame != null) {
            Bitmap tray = Bitmap.createScaledBitmap(trayFrame, 96, 96, true);
            if (tray != trayFrame) trayFrame.recycle();
            try (FileOutputStream out = new FileOutputStream(new File(dir, "tray.png"))) {
                tray.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            tray.recycle();
        }
        save(context, pack);
        cleanupOld(context, pack.id);
        return pack;
    }

    private static Map<Integer, Integer> countSegments(List<StickerPlan.Segment> segments) {
        Map<Integer, Integer> counts = new java.util.LinkedHashMap<>();
        for (StickerPlan.Segment segment : segments) {
            counts.put(segment.durationSeconds,
                    counts.getOrDefault(segment.durationSeconds, 0) + 1);
        }
        return counts;
    }

    private static Bitmap square(Bitmap source, Paint paint) {
        int side = Math.min(source.getWidth(), source.getHeight());
        int left = (source.getWidth() - side) / 2;
        int top = (source.getHeight() - side) / 2;
        Bitmap out = Bitmap.createBitmap(STICKER_SIZE, STICKER_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawBitmap(source,
                new Rect(left, top, left + side, top + side),
                new Rect(0, 0, STICKER_SIZE, STICKER_SIZE), paint);
        return out;
    }

    private static void validateWebp(File file) throws IOException {
        if (!file.isFile() || file.length() == 0) {
            throw new IOException("El WebP no se generó");
        }
        if (file.length() > AnimatedWebpEncoder.MAX_BYTES) {
            throw new IOException("El WebP ocupa " + file.length()
                    + " bytes y WhatsApp admite " + AnimatedWebpEncoder.MAX_BYTES);
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (options.outWidth != STICKER_SIZE || options.outHeight != STICKER_SIZE) {
            throw new IOException("El WebP no es 512×512 ("
                    + options.outWidth + "×" + options.outHeight + ")");
        }
        try {
            ImageDecoder.Source source = ImageDecoder.createSource(file);
            ImageDecoder.decodeBitmap(source,
                    (decoder, info, s) -> decoder.setTargetSize(64, 64));
        } catch (Exception e) {
            throw new IOException("WebP inválido: " + e.getMessage(), e);
        }
    }

    private static void writeWebp(Bitmap bitmap, File out) throws IOException {
        // Calidad HD: primero intenta sin pérdida; si no cabe en el límite,
        // busca la mayor calidad con pérdida que sí quepa. Todo se comprime en
        // memoria y el archivo se escribe una sola vez: antes se reescribía en
        // disco hasta 15 veces por sticker.
        ByteArrayOutputStream lossless = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, lossless);
        if (lossless.size() <= STATIC_LIMIT_BYTES) {
            writeBytes(out, lossless.toByteArray());
            return;
        }
        Bitmap.CompressFormat format = Bitmap.CompressFormat.WEBP_LOSSY;
        int[] qualities = {100, 95, 90, 85, 80, 75, 70, 65, 60, 55, 50, 45, 40, 35, 30};
        int low = 0;
        int high = qualities.length - 1;
        int best = -1;
        byte[] bestBytes = null;
        // La calidad desciende con el índice, igual que el tamaño. Búsqueda
        // binaria de la calidad más alta que respeta el límite.
        while (low <= high) {
            int mid = (low + high) >>> 1;
            ByteArrayOutputStream candidate = new ByteArrayOutputStream();
            bitmap.compress(format, qualities[mid], candidate);
            byte[] data = candidate.toByteArray();
            if (data.length <= STATIC_LIMIT_BYTES) {
                best = mid;
                bestBytes = data;
                high = mid - 1;
            } else {
                low = mid + 1;
            }
        }
        if (best < 0 || bestBytes == null) {
            throw new IOException("El sticker WebP HD no cabe en "
                    + STATIC_LIMIT_BYTES + " bytes con la calidad mínima");
        }
        writeBytes(out, bestBytes);
    }

    private static void writeBytes(File out, byte[] data) throws IOException {
        try (FileOutputStream stream = new FileOutputStream(out)) {
            stream.write(data);
        }
    }

    private static void copyFile(File from, File to) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        try (java.io.InputStream in = new java.io.FileInputStream(from);
             FileOutputStream out = new FileOutputStream(to)) {
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        }
    }

    private static String stripExtension(String name) {
        if (name == null || name.isEmpty()) return "vídeo";
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    // ------------------------------------------------------------ almacenaje

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void save(Context context, Pack pack) {
        // Una vista individual no sobrescribe el manifiesto del pack real
        // ni cambia el «último sticker» registrado.
        if (pack == null || pack.vistaIndividual) return;
        CACHE_PACKS.remove(pack.id);
        prefs(context).edit()
                .putString("pack:" + pack.id, toJson(pack).toString())
                .putString("last_pack_name", pack.name)
                .putString("last_pack_id", pack.id)
                .putBoolean("last_pack_animated", pack.animated)
                .apply();
        // Toda creación de pack termina aquí con sus archivos ya escritos.
        // Se registra el último sticker real para el reenvío persistente;
        // el par de audio, si existe, se registra después al generarse.
        if (pack.stickers != null && !pack.stickers.isEmpty()) {
            StickerFile ultimo = pack.stickers.get(pack.stickers.size() - 1);
            LastStickerStore.record(context, pack, ultimo.fileName, null, null, null);
        }
    }

    public static Pack lastPack(Context context) {
        SharedPreferences prefs = prefs(context);
        String id = prefs.getString("last_pack_id", "");
        if (!id.isEmpty()) {
            Pack pack = load(context, id);
            if (pack != null && dir(context, pack.id).isDirectory()) return pack;
        }
        for (Pack pack : all(context)) {
            if (dir(context, pack.id).isDirectory()) return pack;
        }
        return null;
    }

    /**
     * Sube image_data_version y guarda el pack. WhatsApp usa este valor para
     * saber que debe volver a leer el contenido del provider. El identificador
     * y los archivos no cambian.
     */
    public static int bumpImageDataVersion(Context context, Pack pack) {
        if (pack == null) return 0;
        pack.imageDataVersion = Math.max(1, pack.imageDataVersion + 1);
        save(context, pack);
        return pack.imageDataVersion;
    }

    // Caché de manifiestos (M12/B3): el provider consulta en cada
    // petición de WhatsApp; parsear JSON cada vez es trabajo repetido.
    private static final java.util.Map<String, Pack> CACHE_PACKS =
            new java.util.concurrent.ConcurrentHashMap<>();

    static boolean idPackValido(String id) {
        return id != null && id.length() <= 128
                && id.matches("[A-Za-z0-9._-]+") && !id.contains("..");
    }

    public static Pack load(Context context, String id) {
        if (!idPackValido(id)) return null;
        Pack cacheado = CACHE_PACKS.get(id);
        if (cacheado != null) return cacheado;
        String json = prefs(context).getString("pack:" + id, null);
        if (json == null || json.length() > 512 * 1024) return null;
        try {
            Pack pack = fromJson(new JSONObject(json));
            if (pack != null && id.equals(pack.id)) {
                if (CACHE_PACKS.size() > 128) CACHE_PACKS.clear();
                CACHE_PACKS.put(id, pack);
            }
            return pack;
        } catch (Exception e) {
            return null;
        }
    }

    public static List<Pack> all(Context context) {
        List<Pack> packs = new ArrayList<>();
        for (java.util.Map.Entry<String, ?> entry : prefs(context).getAll().entrySet()) {
            if (!entry.getKey().startsWith("pack:") || !(entry.getValue() instanceof String)) {
                continue;
            }
            String valor = (String) entry.getValue();
            if (valor.length() > 512 * 1024) continue;
            try {
                Pack pack = fromJson(new JSONObject(valor));
                if (pack != null && idPackValido(pack.id)) packs.add(pack);
            } catch (Exception ignored) {
            }
            if (packs.size() >= 256) break;
        }
        Collections.sort(packs, (a, b) -> Long.compare(b.createdAt, a.createdAt));
        return packs;
    }

    /**
     * Huella del medio de origen para la clave de caché. Sin ella, recrear
     * un pack desde un intermedio con el mismo nombre pero otro contenido
     * (p. ej. otro centrado) devolvía el pack viejo sin regenerar nada.
     */
    private static String huella(File source) {
        // Tamaño+mtime no bastan: un intermedio regenerado con otro
        // centrado puede coincidir en ambos. Se añade CRC de los primeros
        // y últimos 64 KB del contenido.
        long crc = 0;
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(source, "r")) {
            java.util.zip.CRC32 suma = new java.util.zip.CRC32();
            byte[] bloque = new byte[64 * 1024];
            int leidos = raf.read(bloque);
            if (leidos > 0) suma.update(bloque, 0, leidos);
            if (raf.length() > bloque.length) {
                raf.seek(raf.length() - bloque.length);
                leidos = raf.read(bloque);
                if (leidos > 0) suma.update(bloque, 0, leidos);
            }
            crc = suma.getValue();
        } catch (Exception ignored) {
        }
        return source.length() + "@" + source.lastModified() + "@" + crc;
    }

    private static Pack findBySource(Context context, String key) {
        for (Pack pack : all(context)) {
            if (!key.equals(pack.sourceKey)) continue;
            // Integridad: un pack en caché con stickers borrados/corruptos
            // o sin portada no se reutiliza; se regenera en vez de
            // entregar un pack incompleto o mudo.
            File dir = dir(context, pack.id);
            if (!dir.isDirectory() || pack.stickers.isEmpty()) continue;
            boolean integro = true;
            for (StickerFile sticker : pack.stickers) {
                File webp = new File(dir, sticker.fileName);
                try {
                    validateWebp(webp);
                } catch (Exception e) {
                    integro = false;
                    break;
                }
            }
            if (!integro) continue;
            File tray = new File(dir, pack.trayFile == null ? "tray.png" : pack.trayFile);
            if (!tray.isFile() || tray.length() == 0) continue;
            return pack;
        }
        return null;
    }

    private static void cleanupOld(Context context, String keepId) {
        List<Pack> packs = all(context);
        // Se conservan los 64 packs más recientes: con 4, crear el quinto
        // pack borraba el primero con sus pares de audio, y con 12 pasaba
        // igual al crear 30 stickers individuales seguidos (los pares
        // 1..18 desaparecían antes de poder enviarlos o reenviarlos).
        long limiteCola = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
        for (int i = 64; i < packs.size(); i++) {
            Pack old = packs.get(i);
            if (keepId.equals(old.id)) continue;
            // Nunca borrar un pack reciente: puede estar en cola de envío.
            if (old.createdAt > limiteCola) continue;
            deleteRecursive(dir(context, old.id));
            prefs(context).edit().remove("pack:" + old.id).apply();
        }
    }

    private static void deleteRecursive(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteRecursive(child);
        }
        file.delete();
    }

    private static JSONObject toJson(Pack pack) {
        try {
            JSONObject object = new JSONObject();
            object.put("id", pack.id);
            object.put("name", pack.name);
            object.put("publisher", pack.publisher);
            object.put("tray", pack.trayFile);
            object.put("animated", pack.animated);
            object.put("version", pack.imageDataVersion);
            object.put("segmentSeconds", pack.segmentSeconds);
            JSONArray segmentos = new JSONArray();
            for (int i = 0; i < pack.segmentStartsMs.size(); i++) {
                JSONObject item = new JSONObject();
                item.put("start", pack.segmentStartsMs.get(i));
                item.put("duration", i < pack.segmentDurationsMs.size()
                        ? pack.segmentDurationsMs.get(i) : pack.segmentSeconds * 1000);
                segmentos.put(item);
            }
            object.put("segments", segmentos);
            object.put("source", pack.sourcePath == null ? "" : pack.sourcePath);
            object.put("sourceKey", pack.sourceKey == null ? "" : pack.sourceKey);
            object.put("publicUrl", pack.publicUrl == null ? "" : pack.publicUrl);
            object.put("createdAt", pack.createdAt);
            JSONArray array = new JSONArray();
            for (StickerFile sticker : pack.stickers) {
                JSONObject item = new JSONObject();
                item.put("file", sticker.fileName);
                item.put("emoji", sticker.emoji);
                item.put("access", sticker.accessibility);
                array.put(item);
            }
            object.put("stickers", array);
            JSONArray nombres = new JSONArray();
            for (int i = 0; i < pack.stickers.size(); i++) {
                nombres.put(i < pack.stickerNames.size()
                        ? pack.stickerNames.get(i) : "");
            }
            object.put("names", nombres);
            return object;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Pack fromJson(JSONObject object) throws Exception {
        Pack pack = new Pack();
        pack.id = object.getString("id");
        pack.name = object.getString("name");
        pack.publisher = object.optString("publisher", "Laboratorio de stickers");
        pack.trayFile = object.optString("tray", "tray.png");
        pack.animated = object.optBoolean("animated", false);
        pack.imageDataVersion = object.optInt("version", 1);
        pack.sourcePath = object.optString("source", "");
        pack.sourceKey = object.optString("sourceKey", pack.sourcePath);
        pack.publicUrl = object.optString("publicUrl", "");
        pack.createdAt = object.optLong("createdAt", 0);
        pack.segmentSeconds = object.optInt("segmentSeconds", 0);
        JSONArray segmentos = object.optJSONArray("segments");
        if (segmentos != null) {
            for (int i = 0; i < segmentos.length(); i++) {
                JSONObject item = segmentos.getJSONObject(i);
                pack.segmentStartsMs.add(item.optLong("start", 0));
                pack.segmentDurationsMs.add(item.optInt("duration",
                        Math.max(1, pack.segmentSeconds) * 1000));
            }
        }
        JSONArray array = object.optJSONArray("stickers");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.getJSONObject(i);
                pack.stickers.add(new StickerFile(item.getString("file"),
                        item.optString("emoji", "🎬"),
                        item.optString("access", "Sticker")));
            }
        }
        JSONArray nombres = object.optJSONArray("names");
        for (int i = 0; nombres != null && i < nombres.length(); i++) {
            pack.stickerNames.add(nombres.optString(i, ""));
        }
        return pack;
    }
}
