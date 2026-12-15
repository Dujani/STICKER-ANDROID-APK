package com.dujani.soundsticker;

import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Publica un .wastickers en un alojamiento público temporal y devuelve el
 * enlace https que se comparte por WhatsApp. El enlace se abre con la app
 * (App Links) y esta importa el pack en el teléfono del destinatario.
 */
public final class PackUploader {

    /** Página puente alojada en GitHub Pages; debe coincidir con el manifest. */
    public static final String LINK_BASE = "https://dujani.github.io/sticker-pack/";

    private static final String LITTERBOX =
            "https://litterbox.catbox.moe/resources/internals/api.php";
    private static final String CATBOX =
            "https://catbox.moe/user/api.php";
    private static final long MAX_BYTES = 50L * 1024 * 1024;

    /** La subida pudo completarse aunque la respuesta se perdiera. */
    public static final class SubidaInciertaException extends IOException {
        public SubidaInciertaException(String host, Throwable causa) {
            super("Estado incierto: la copia pudo quedar subida a " + host
                    + " aunque no llegó la respuesta. No se vuelve a subir "
                    + "para no crear otra copia.", causa);
        }
    }

    private PackUploader() {
    }

    public static String appLink(String publicFileUrl) {
        return LINK_BASE + "?url=" + Uri.encode(publicFileUrl);
    }

    private static void validarArchivo(File file) throws IOException {
        if (file == null || !file.isFile() || file.length() == 0) {
            throw new IOException("El archivo del pack no existe");
        }
        if (file.length() > MAX_BYTES) {
            throw new IOException("El pack supera el límite de 50 MB");
        }
    }

    /**
     * Subida temporal a Litterbox (72 h). Es la única subida automática:
     * nunca se pasa a un alojamiento permanente sin consentimiento expreso
     * para ese host (ver {@link #uploadCatboxPermanente}).
     */
    public static String upload(File file) throws IOException {
        validarArchivo(file);
        return post(LITTERBOX, "fileToUpload", file, true);
    }

    /**
     * Subida a Catbox, donde el archivo queda alojado de forma permanente
     * (sin caducidad de 72 h). Solo debe llamarse tras mostrar esa
     * permanencia y obtener un sí expreso del usuario para Catbox.
     */
    public static String uploadCatboxPermanente(File file) throws IOException {
        validarArchivo(file);
        return post(CATBOX, "fileToUpload", file, false);
    }

    private static String post(String endpoint, String fileField, File file,
                               boolean litterbox) throws IOException {
        String boundary = "----StickerBoundary" + System.currentTimeMillis();
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(120000);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type",
                "multipart/form-data; boundary=" + boundary);
        connection.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36");
        boolean enviado = false;
        try {
            try (OutputStream out = connection.getOutputStream()) {
                writeField(out, boundary, "reqtype", "fileupload");
                if (litterbox) writeField(out, boundary, "time", "72h");
                writeFile(out, boundary, fileField, file);
                out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                enviado = true;
            }
            int code;
            try {
                code = connection.getResponseCode();
            } catch (IOException e) {
                // El cuerpo ya salió: la copia pudo quedar alojada.
                if (enviado) {
                    throw new SubidaInciertaException(
                            litterbox ? "Litterbox" : "Catbox", e);
                }
                throw e;
            }
            InputStream stream = code >= 200 && code < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String body = stream == null ? "" : readAll(stream).trim();
            if (code < 200 || code >= 300 || !body.startsWith("https://")) {
                throw new IOException("El alojamiento respondió " + code
                        + (body.isEmpty() ? "" : ": " + body));
            }
            if (!remoteHasContent(body, file.length())) {
                throw new IOException("El alojamiento guardó un archivo vacío o incompleto");
            }
            return body;
        } finally {
            connection.disconnect();
        }
    }

    private static boolean remoteHasContent(String url, long expected) {
        HttpURLConnection check = null;
        try {
            check = (HttpURLConnection) new URL(url).openConnection();
            check.setConnectTimeout(15000);
            check.setReadTimeout(20000);
            check.setRequestMethod("HEAD");
            check.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36");
            int code = check.getResponseCode();
            long length = check.getContentLengthLong();
            if (code >= 200 && code < 300 && length == expected) return true;
            if (code >= 200 && code < 300 && length > 0) return false;
        } catch (Exception ignored) {
        } finally {
            if (check != null) check.disconnect();
        }
        HttpURLConnection probe = null;
        try {
            probe = (HttpURLConnection) new URL(url).openConnection();
            probe.setConnectTimeout(15000);
            probe.setReadTimeout(20000);
            probe.setRequestProperty("Range", "bytes=0-0");
            probe.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36");
            int code = probe.getResponseCode();
            if (code < 200 || code >= 300) return false;
            try (InputStream in = probe.getInputStream()) {
                return in.read() >= 0;
            }
        } catch (Exception e) {
            return false;
        } finally {
            if (probe != null) probe.disconnect();
        }
    }

    private static void writeField(OutputStream out, String boundary, String name,
                                   String value) throws IOException {
        out.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private static void writeFile(OutputStream out, String boundary, String field,
                                  File file) throws IOException {
        String safeName = file.getName().replace("\"", "_");
        out.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + field
                + "\"; filename=\"" + safeName + "\"\r\n"
                + "Content-Type: application/wastickers\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        }
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private static String readAll(InputStream in) throws IOException {
        try (InputStream stream = in) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
