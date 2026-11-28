package com.dujani.soundsticker;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Nombres y contadores persistentes e independientes para los cuatro tipos
 * de archivo exportables:
 *
 *   ZIP          STK_PK-AAAA-MM-DD-WA0001.zip
 *   STK_PACKAGE  STK_PK-AAAA-MM-DD-WA0001.stk
 *   STK_SINGLE   STK-AAAA-MM-DD-WA0001.stk
 *   WEBP_SINGLE  STK-AAAA-MM-DD-WA0001.webp
 */
public final class FileNaming {

    public enum Category {
        ZIP("ZIP_COUNTER", "STK_PK-", ".zip"),
        STK_PACKAGE("STK_PACKAGE_COUNTER", "STK_PK-", ".stk"),
        STK_SINGLE("STK_SINGLE_COUNTER", "STK-", ".stk"),
        WEBP_SINGLE("WEBP_SINGLE_COUNTER", "STK-", ".webp");

        final String counterKey;
        final String prefix;
        final String extension;

        Category(String counterKey, String prefix, String extension) {
            this.counterKey = counterKey;
            this.prefix = prefix;
            this.extension = extension;
        }
    }

    private static final String PREFS = "file_counters";
    private static final Object LOCK = new Object();

    private FileNaming() {
    }

    public static final class Reservation {
        public final File file;
        public final Category category;
        private final int number;
        private boolean committed;

        Reservation(File file, Category category, int number) {
            this.file = file;
            this.category = category;
            this.number = number;
        }

        /** Marca la reserva como usada. El contador ya quedó guardado. */
        public void commit() {
            committed = true;
        }

        /** Devuelve el número si el archivo no llegó a crearse. */
        public void rollback() {
            if (committed) return;
            synchronized (LOCK) {
                Context ctx = context;
                if (ctx == null) return;
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS,
                        Context.MODE_PRIVATE);
                if (prefs.getInt(category.counterKey, 0) == number) {
                    prefs.edit().putInt(category.counterKey,
                            Math.max(0, number - 1)).commit();
                }
            }
            if (file.exists()) file.delete();
        }

        // El contexto se guarda para poder hacer rollback sin cambiar la API.
        private Context context;

        Reservation withContext(Context context) {
            this.context = context;
            return this;
        }
    }

    /** Reserva el siguiente nombre libre. El llamador debe commit() o rollback(). */
    public static Reservation reserve(Context context, Category category, File directory) {
        if (directory == null) directory = new File(context.getFilesDir(), "shared");
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IllegalStateException("No se pudo crear la carpeta de exportación");
        }
        synchronized (LOCK) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS,
                    Context.MODE_PRIVATE);
            int number = Math.max(0, prefs.getInt(category.counterKey, 0));
            String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    .format(new Date());
            File file;
            do {
                number++;
                file = new File(directory, category.prefix + date
                        + "-WA" + String.format(Locale.US, "%04d", number)
                        + category.extension);
            } while (file.exists() && number < 999999);
            prefs.edit().putInt(category.counterKey, number).commit();
            return new Reservation(file, category, number).withContext(context);
        }
    }

    public static String currentDate() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static String counterName(Category category) {
        return category.counterKey;
    }
}
