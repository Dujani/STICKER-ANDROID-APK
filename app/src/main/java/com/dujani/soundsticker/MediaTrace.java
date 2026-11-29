package com.dujani.soundsticker;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Registro local de operaciones multimedia para diagnóstico. */
public final class MediaTrace {

    private static final Object LOCK = new Object();
    private static final String FILE = "media_trace.log";

    private MediaTrace() {
    }

    public static String newOperation(String prefix) {
        return prefix + "-" + System.currentTimeMillis() + "-"
                + Integer.toHexString((int) (Math.random() * 0x7FFFFFFF));
    }

    public static void log(Context context, String operation, String message) {
        if (context == null) return;
        synchronized (LOCK) {
            try {
                File file = new File(context.getFilesDir(), FILE);
                if (file.length() > 512 * 1024) file.delete();
                try (FileOutputStream out = new FileOutputStream(file, true)) {
                    String time = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
                            .format(new Date());
                    String line = time + " [" + operation + "] " + message + "\n";
                    out.write(line.getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {
            }
        }
    }

    public static String path(Context context) {
        return new File(context.getFilesDir(), FILE).getAbsolutePath();
    }
}
