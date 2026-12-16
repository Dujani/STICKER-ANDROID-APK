/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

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

    /** Cancelación cooperativa: desconecta la conexión en curso. */
    public static final class Cancelacion {
        private volatile boolean cancelada;
        private volatile HttpURLConnection conexion;

        public void cancelar() {
            cancelada = true;
            HttpURLConnection actual = conexion;
            if (actual != null) actual.disconnect();
        }

        public boolean cancelada() {
            return cancelada;
        }

        void registrar(HttpURLConnection nueva) throws IOException {
            conexion = nueva;
            if (cancelada) {
                nueva.disconnect();
                throw new IOException("Subida cancelada");
            }
        }

        void comprobar() throws IOException {
            if (cancelada) throw new IOException("Subida cancelada");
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
        return upload(file, null);
    }

    public static String upload(File file, Cancelacion cancelacion)
            throws IOException {
        validarArchivo(file);
        return post(LITTERBOX, "fileToUpload", file, true, cancelacion);
    }

    /**
     * Subida a Catbox, donde el archivo queda alojado de forma permanente
     * (sin caducidad de 72 h). Solo debe llamarse tras mostrar esa
     * permanencia y obtener un sí expreso del usuario para Catbox.
     */
    public static String uploadCatboxPermanente(File file) throws IOException {
        return uploadCatboxPermanente(file, null);
    }

    public static String uploadCatboxPermanente(File file,
                                                Cancelacion cancelacion)
            throws IOException {
        validarArchivo(file);
        return post(CATBOX, "fileToUpload", file, false, cancelacion);
    }

    private static String post(String endpoint, String fileField, File file,
                               boolean litterbox, Cancelacion cancelacion)
            throws IOException {
        // Lista blanca de host del endpoint y de la URL devuelta.
        String hostEndpoint = new URL(endpoint).getHost();
        if (!"litterbox.catbox.moe".equals(hostEndpoint)
                && !"catbox.moe".equals(hostEndpoint)) {
            throw new IOException("Host de subida no permitido: " + hostEndpoint);
        }
        if (cancelacion != null) cancelacion.comprobar();
        // Boundary aleatorio (no predecible por la hora).
        byte[] aleatorio = new byte[16];
        new java.security.SecureRandom().nextBytes(aleatorio);
        StringBuilder hex = new StringBuilder();
        for (byte b : aleatorio) hex.append(String.format(java.util.Locale.US, "%02x", b));
        String boundary = "----StickerBoundary" + hex;
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(120000);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        // Streaming por trozos: sin esto HttpURLConnection guarda
        // todo el cuerpo (hasta 50 MB) en memoria antes de enviar.
        connection.setChunkedStreamingMode(32 * 1024);
        connection.setRequestProperty("Content-Type",
                "multipart/form-data; boundary=" + boundary);
        connection.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36");
        boolean enviado = false;
        try {
            if (cancelacion != null) cancelacion.registrar(connection);
            try (OutputStream out = connection.getOutputStream()) {
                writeField(out, boundary, "reqtype", "fileupload");
                if (litterbox) writeField(out, boundary, "time", "72h");
                writeFile(out, boundary, fileField, file, cancelacion);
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
            if (cancelacion != null) cancelacion.comprobar();
            String body = stream == null ? "" : readAll(stream).trim();
            if (code < 200 || code >= 300 || !body.startsWith("https://")) {
                throw new IOException("El alojamiento respondió " + code
                        + (body.isEmpty() ? "" : ": "
                                + body.substring(0, Math.min(200, body.length()))));
            }
            // La URL devuelta debe ser del host esperado, sin credenciales
            // ni redirección a otro sitio.
            URL devuelta = new URL(body);
            String hostEsperado = litterbox ? "litter.catbox.moe" : "files.catbox.moe";
            if (!"https".equals(devuelta.getProtocol())
                    || devuelta.getUserInfo() != null
                    || !(hostEsperado.equals(devuelta.getHost())
                            || "catbox.moe".equals(devuelta.getHost())
                            || devuelta.getHost().endsWith(".catbox.moe"))) {
                throw new IOException("El alojamiento devolvió una URL no "
                        + "permitida: " + devuelta.getHost());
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
            check = new ConexionHttpsFijada(new URL(url), true);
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
            probe = new ConexionHttpsFijada(new URL(url), true);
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
                                  File file, Cancelacion cancelacion)
            throws IOException {
        String safeName = nombreSeguro(file.getName());
        out.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + field
                + "\"; filename=\"" + safeName + "\"\r\n"
                + "Content-Type: application/wastickers\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        long plazo = System.currentTimeMillis() + 300_000L;
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                if (cancelacion != null) cancelacion.comprobar();
                if (System.currentTimeMillis() > plazo) {
                    throw new IOException(
                            "Subida fuera de plazo (5 min)");
                }
                out.write(buffer, 0, read);
            }
        }
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    /** Nombre de archivo sin CR/LF, comillas ni rutas (cabecera). */
    static String nombreSeguro(String nombre) {
        String base = nombre == null ? "" : nombre
                .replace('\\', '/');
        int barra = base.lastIndexOf('/');
        if (barra >= 0) base = base.substring(barra + 1);
        base = base.replaceAll("[^A-Za-z0-9._-]", "_");
        if (base.length() > 120) base = base.substring(0, 120);
        return base.isEmpty() ? "pack.wastickers" : base;
    }

    private static String readAll(InputStream in) throws IOException {
        // Respuesta limitada: una URL no necesita más de 4 KB.
        try (InputStream stream = in) {
            byte[] datos = LecturaLimitada.leerHasta(stream, 4097);
            if (datos.length > 4096) {
                throw new IOException("Respuesta del alojamiento demasiado grande");
            }
            return new String(datos, StandardCharsets.UTF_8);
        }
    }
}
