/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Papelera persistente del Centro de archivos.
 *
 * Solo acepta archivos gestionados por la app (files/shared, files/stickerpacks
 * y files/motion). Los originales importados (files/imported_media) no se
 * tocan. El índice trash.json permite restaurar incluso tras reiniciar.
 */
public final class TrashManager {

    private static final String TRASH_DIR = "trash";
    private static final String INDEX = "trash.json";
    private static final Object LOCK = new Object();

    public enum ConflictPolicy {
        KEEP_BOTH,
        REPLACE,
        CANCEL
    }

    public static final class Entry {
        public String id;
        public String trashName;
        public String originalPath;
        public String displayName;
        public String mime;
        public long size;
        public long deletedAt;
        public long lastModified;

        public File trashFile(Context context) {
            // Solo basename: un índice manipulado no apunta fuera
            // de la papelera con «../».
            String base = trashName == null ? "" : trashName
                    .replace('\\', '/');
            int barra = base.lastIndexOf('/');
            if (barra >= 0) base = base.substring(barra + 1);
            return new File(trashDir(context), base);
        }

        public File targetFile(Context context) {
            return new File(context.getFilesDir(), originalPath);
        }
    }

    public static final class Result {
        public int ok;
        public int failed;
        public final List<String> errors = new ArrayList<>();

        public String summary() {
            if (failed == 0) {
                return ok + (ok == 1 ? " archivo" : " archivos") + " correctamente";
            }
            return ok + " correctos, " + failed + " con error"
                    + (errors.isEmpty() ? "" : ": " + errors.get(0));
        }
    }

    private TrashManager() {
    }

    public static File trashDir(Context context) {
        File dir = new File(context.getFilesDir(), TRASH_DIR);
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    public static boolean isManaged(Context context, File file) {
        if (file == null || !file.isFile()) return false;
        try {
            File files = context.getFilesDir().getCanonicalFile();
            File target = file.getCanonicalFile();
            String root = files.getAbsolutePath() + File.separator;
            String path = target.getAbsolutePath();
            if (!path.startsWith(root)) return false;
            String relative = path.substring(root.length()).replace('\\', '/');
            if (relative.startsWith("imported_media/")) return false;
            if (relative.startsWith("trash/")) return false;
            return relative.startsWith("shared/")
                    || relative.startsWith("stickerpacks/")
                    || relative.startsWith("motion/");
        } catch (IOException e) {
            return false;
        }
    }

    public static Entry moveToTrash(Context context, File file) throws IOException {
        // Operación completa bajo el mismo candado: dos movimientos
        // simultáneos no se pisan el índice entre leer y escribir.
        synchronized (LOCK) {
            return moveToTrashSinCandado(context, file);
        }
    }

    private static Entry moveToTrashSinCandado(Context context, File file)
            throws IOException {
        if (!isManaged(context, file)) {
            throw new IOException("El archivo no pertenece al Centro de archivos");
        }
        if (file.length() <= 0) throw new IOException("El archivo está vacío");
        File trash = trashDir(context);
        String safe = StickerPackShare.safeFileName(file.getName());
        String id;
        File destination;
        // UUID + reserva atómica del nombre destino.
        while (true) {
            id = java.util.UUID.randomUUID().toString().replace("-", "");
            destination = new File(trash, id + "_" + safe);
            if (destination.createNewFile()) break;
        }
        long size = file.length();
        long modified = file.lastModified();

        // Copia verificada primero; el original solo se borra cuando la
        // copia de la papelera está completa. Ante cualquier discrepancia
        // se conserva el original (nunca se pierde la única copia).
        copy(file, destination);
        if (!destination.isFile() || destination.length() != size) {
            destination.delete();
            throw new IOException(
                "La copia a la papelera quedó incompleta; el original se conserva");
        }
        if (!file.delete()) {
            destination.delete();
            throw new IOException("No se pudo quitar el archivo original");
        }

        Entry entry = new Entry();
        entry.id = id;
        entry.trashName = destination.getName();
        entry.originalPath = relativePath(context, file);
        entry.displayName = file.getName();
        entry.mime = StickerPackShare.mimeFor(file);
        entry.size = size;
        entry.deletedAt = System.currentTimeMillis();
        entry.lastModified = modified;

        List<Entry> entries = readIndex(context);
        entries.add(entry);
        try {
            writeIndex(context, entries);
        } catch (IOException e) {
            // Devolver el archivo a su sitio copiándolo y verificando; la
            // copia de la papelera solo se borra tras verificar el retorno.
            // Si tampoco se puede, la copia queda en la papelera y list()
            // la recupera escaneando: nunca se pierde.
            File target = new File(context.getFilesDir(), entry.originalPath);
            try {
                if (!target.exists()) {
                    copy(destination, target);
                    if (target.length() == size) destination.delete();
                }
            } catch (IOException ignored) {
                // Queda en la papelera, recuperable por escaneo.
            }
            throw e;
        }
        return entry;
    }

    public static List<Entry> list(Context context) {
        synchronized (LOCK) {
            List<Entry> entries = readIndex(context);
            boolean changed = false;
            List<Entry> valid = new ArrayList<>();
            java.util.Set<String> registrados = new java.util.HashSet<>();
            for (Entry entry : entries) {
                if (entry.trashName == null || entry.originalPath == null) {
                    changed = true;
                    continue;
                }
                File file = entry.trashFile(context);
                if (!file.isFile()) {
                    changed = true;
                    continue;
                }
                if (entry.size <= 0) entry.size = file.length();
                // Discrepancia de tamaño: se conserva la entrada y la copia
                // tal cual (puede ser la única), actualizando el tamaño.
                if (entry.size != file.length()) {
                    entry.size = file.length();
                    changed = true;
                }
                registrados.add(entry.trashName);
                valid.add(entry);
            }
            // Reparación por escaneo: archivos de la papelera sin entrada
            // (índice corrupto/borrado o fallo al registrar) vuelven a la
            // lista en vez de quedar huérfanos e invisibles.
            File[] hijos = trashDir(context).listFiles();
            if (hijos != null) {
                for (File hijo : hijos) {
                    if (!hijo.isFile() || hijo.getName().equals(INDEX)
                            || hijo.getName().startsWith(INDEX + ".")
                            || registrados.contains(hijo.getName())) {
                        continue;
                    }
                    Entry entry = new Entry();
                    String nombre = hijo.getName();
                    int guion = nombre.indexOf('_');
                    entry.id = guion > 0 ? nombre.substring(0, guion)
                            : String.valueOf(hijo.lastModified());
                    entry.trashName = nombre;
                    entry.displayName = guion > 0 && guion + 1 < nombre.length()
                            ? nombre.substring(guion + 1) : nombre;
                    entry.originalPath = "shared/" + entry.displayName;
                    entry.mime = StickerPackShare.mimeFor(hijo);
                    entry.size = hijo.length();
                    entry.deletedAt = hijo.lastModified();
                    entry.lastModified = hijo.lastModified();
                    valid.add(entry);
                    changed = true;
                }
            }
            if (changed) {
                try {
                    writeIndex(context, valid);
                } catch (IOException ignored) {
                }
            }
            Collections.sort(valid, (a, b) -> Long.compare(b.deletedAt, a.deletedAt));
            return valid;
        }
    }

    public static Result restore(Context context, List<Entry> selected,
                                 ConflictPolicy policy) {
        synchronized (LOCK) {
            return restoreSinCandado(context, selected, policy);
        }
    }

    private static Result restoreSinCandado(Context context,
                                            List<Entry> selected,
                                            ConflictPolicy policy) {
        Result result = new Result();
        for (Entry entry : selected) {
            try {
                restoreOne(context, entry, policy == null ? ConflictPolicy.KEEP_BOTH : policy);
                result.ok++;
            } catch (Exception e) {
                result.failed++;
                result.errors.add(entry.displayName + ": "
                        + (e.getMessage() == null ? e.getClass().getSimpleName()
                        : e.getMessage()));
            }
        }
        return result;
    }

    private static void restoreOne(Context context, Entry entry, ConflictPolicy policy)
            throws IOException {
        if (policy == ConflictPolicy.CANCEL) throw new IOException("Cancelado");
        File source = entry.trashFile(context);
        if (!source.isFile()) throw new IOException("El archivo ya no está en la papelera");
        File target = new File(context.getFilesDir(), entry.originalPath).getCanonicalFile();
        if (!isAllowedTarget(context, target)) {
            throw new IOException("Ruta de restauración no permitida");
        }
        File respaldo = null;
        if (target.exists()) {
            if (policy == ConflictPolicy.REPLACE) {
                if (!target.isFile()) {
                    throw new IOException("No se pudo reemplazar el archivo existente");
                }
                // El existente se aparta, no se borra: si la restauración
                // falla, vuelve a su sitio.
                respaldo = new File(target.getParentFile(),
                        target.getName() + ".respaldo-" + System.nanoTime());
                copy(target, respaldo);
                if (!target.delete()) {
                    respaldo.delete();
                    throw new IOException("No se pudo reemplazar el archivo existente");
                }
            } else {
                target = uniqueTarget(target);
            }
        }
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            if (respaldo != null) {
                copy(respaldo, target);
                respaldo.delete();
            }
            throw new IOException("No se pudo crear la carpeta de destino");
        }
        long tamanoReal = source.length();
        try {
            // Copia verificada; la papelera conserva su copia hasta el final.
            copy(source, target);
            if (!target.isFile() || target.length() != tamanoReal) {
                target.delete();
                throw new IOException(
                    "La restauración quedó incompleta; la copia sigue en la papelera");
            }
        } catch (IOException e) {
            if (respaldo != null && !target.exists()) {
                try {
                    copy(respaldo, target);
                } catch (IOException ignored) {
                }
            }
            if (respaldo != null && target.isFile()
                    && target.length() == respaldo.length()) {
                respaldo.delete();
            }
            throw e;
        }
        if (respaldo != null) respaldo.delete();
        if (!source.delete()) {
            // Restaurado y verificado; si la copia no se puede quitar, se
            // informa pero no se borra lo restaurado.
            throw new IOException(
                "Restaurado, pero no se pudo quitar la copia de la papelera");
        }
        target.setLastModified(entry.lastModified > 0
                ? entry.lastModified : System.currentTimeMillis());
        removeIndexEntry(context, entry.id);
    }

    public static Result deletePermanently(Context context, List<Entry> selected) {
        synchronized (LOCK) {
            return deleteSinCandado(context, selected);
        }
    }

    private static Result deleteSinCandado(Context context,
                                           List<Entry> selected) {
        Result result = new Result();
        for (Entry entry : selected) {
            File file = entry.trashFile(context);
            boolean deleted = !file.exists() || file.delete();
            if (deleted) {
                result.ok++;
                removeIndexEntry(context, entry.id);
            } else {
                result.failed++;
                result.errors.add(entry.displayName + ": no se pudo eliminar");
            }
        }
        return result;
    }

    public static Result empty(Context context) {
        return deletePermanently(context, list(context));
    }

    private static boolean isAllowedTarget(Context context, File target) throws IOException {
        File files = context.getFilesDir().getCanonicalFile();
        String root = files.getAbsolutePath() + File.separator;
        String path = target.getCanonicalPath();
        if (!path.startsWith(root)) return false;
        String relative = path.substring(root.length()).replace('\\', '/');
        return relative.startsWith("shared/")
                || relative.startsWith("stickerpacks/")
                || relative.startsWith("motion/");
    }

    private static File uniqueTarget(File target) {
        String name = target.getName();
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0 && name.length() - dot <= 12) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        File parent = target.getParentFile();
        for (int i = 1; i < 10000; i++) {
            File candidate = new File(parent, base + " (restaurado " + i + ")" + ext);
            // Reserva atómica: el nombre queda creado y nadie lo pisa
            // entre la comprobación y la copia (que lo trunca).
            try {
                if (candidate.createNewFile()) return candidate;
            } catch (IOException ignored) {
            }
        }
        File candidate = new File(parent,
                base + " (restaurado " + System.nanoTime() + ")" + ext);
        try {
            candidate.createNewFile();
        } catch (IOException ignored) {
        }
        return candidate;
    }

    private static String relativePath(Context context, File file) throws IOException {
        File files = context.getFilesDir().getCanonicalFile();
        String root = files.getAbsolutePath() + File.separator;
        String path = file.getCanonicalPath();
        if (!path.startsWith(root)) throw new IOException("Archivo fuera de la app");
        return path.substring(root.length()).replace('\\', '/');
    }

    private static List<Entry> readIndex(Context context) {
        List<Entry> entries = new ArrayList<>();
        File index = new File(trashDir(context), INDEX);
        if (!index.isFile()) return entries;
        try (InputStream in = new FileInputStream(index)) {
            // (el escaneo de list() recupera lo que un índice corrupto oculte)
            byte[] data = LecturaLimitada.leerHasta(in, 4 * 1024 * 1024);
            JSONArray array = new JSONArray(new String(data,
                    java.nio.charset.StandardCharsets.UTF_8));
            for (int i = 0; i < array.length(); i++) {
                JSONObject json = array.getJSONObject(i);
                Entry entry = new Entry();
                entry.id = json.optString("id", "");
                entry.trashName = json.optString("trashName", "");
                entry.originalPath = json.optString("originalPath", "");
                entry.displayName = json.optString("displayName", "");
                entry.mime = json.optString("mime", "application/octet-stream");
                entry.size = json.optLong("size", 0);
                entry.deletedAt = json.optLong("deletedAt", 0);
                entry.lastModified = json.optLong("lastModified", 0);
                if (!entry.id.isEmpty() && !entry.trashName.isEmpty()) entries.add(entry);
            }
        } catch (Exception corrupto) {
            // Índice corrupto: se aparta una copia para diagnóstico y el
            // escaneo de list() reconstruye las entradas desde los archivos.
            try {
                File apartado = new File(trashDir(context),
                        INDEX + ".corrupto-" + System.currentTimeMillis());
                if (!index.renameTo(apartado)) {
                    copy(index, apartado);
                }
            } catch (Exception ignored) {
            }
            return new ArrayList<>();
        }
        return entries;
    }

    private static void writeIndex(Context context, List<Entry> entries) throws IOException {
        synchronized (LOCK) {
            JSONArray array = new JSONArray();
            for (Entry entry : entries) {
                JSONObject json = new JSONObject();
                try {
                    json.put("id", entry.id);
                    json.put("trashName", entry.trashName);
                    json.put("originalPath", entry.originalPath);
                    json.put("displayName", entry.displayName);
                    json.put("mime", entry.mime);
                    json.put("size", entry.size);
                    json.put("deletedAt", entry.deletedAt);
                    json.put("lastModified", entry.lastModified);
                } catch (Exception ignored) {
                }
                array.put(json);
            }
            File dir = trashDir(context);
            File temp = new File(dir, INDEX + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(array.toString().getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));
                out.flush();
            }
            File index = new File(dir, INDEX);
            if (!temp.renameTo(index)) {
                copy(temp, index);
                temp.delete();
            }
        }
    }

    private static void removeIndexEntry(Context context, String id) {
        synchronized (LOCK) {
            List<Entry> entries = readIndex(context);
            List<Entry> next = new ArrayList<>();
            for (Entry entry : entries) {
                if (!entry.id.equals(id)) next.add(entry);
            }
            try {
                writeIndex(context, next);
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * Copia verificada por SHA-256 y con fsync: el tamaño igual no
     * basta para declarar la copia buena antes de borrar el original.
     */
    private static void copy(File from, File to) throws IOException {
        java.security.MessageDigest hashOrigen;
        java.security.MessageDigest hashDestino;
        try {
            hashOrigen = java.security.MessageDigest.getInstance("SHA-256");
            hashDestino = java.security.MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 no disponible", e);
        }
        try (InputStream in = new FileInputStream(from);
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                hashOrigen.update(buffer, 0, read);
                out.write(buffer, 0, read);
            }
            out.flush();
            out.getFD().sync();
        }
        try (InputStream in = new FileInputStream(to)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                hashDestino.update(buffer, 0, read);
            }
        }
        if (!to.isFile() || to.length() != from.length()
                || !java.security.MessageDigest.isEqual(
                        hashOrigen.digest(), hashDestino.digest())) {
            to.delete();
            throw new IOException("La copia quedó incompleta o corrupta");
        }
    }
}
