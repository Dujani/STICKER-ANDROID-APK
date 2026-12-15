package com.dujani.soundsticker

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Nombres y contadores persistentes e independientes para los cuatro tipos
 * de archivo exportables:
 *
 *   ZIP          STK_PK-AAAA-MM-DD-WA0001.zip
 *   STK_PACKAGE  STK_PK-AAAA-MM-DD-WA0001.stk
 *   STK_SINGLE   STK-AAAA-MM-DD-WA0001.stk
 *   WEBP_SINGLE  STK-AAAA-MM-DD-WA0001.webp
 *
 * Migrado de Java a Kotlin conservando `reserve`, `Reservation.file`,
 * `commit()` y `rollback()` para los llamadores Java de `UniversalZip`.
 */
object FileNaming {

    enum class Category(
        @JvmField val counterKey: String,
        @JvmField val prefix: String,
        @JvmField val extension: String
    ) {
        ZIP("ZIP_COUNTER", "STK_PK-", ".zip"),
        STK_PACKAGE("STK_PACKAGE_COUNTER", "STK_PK-", ".stk"),
        STK_SINGLE("STK_SINGLE_COUNTER", "STK-", ".stk"),
        WEBP_SINGLE("WEBP_SINGLE_COUNTER", "STK-", ".webp")
    }

    private const val PREFS = "file_counters"
    private val LOCK = Any()

    class Reservation internal constructor(
        @JvmField val file: File,
        @JvmField val category: Category,
        private val number: Int
    ) {
        private var committed = false
        private var context: Context? = null

        internal fun withContext(context: Context): Reservation {
            this.context = context
            return this
        }

        /** Marca la reserva como usada. El contador ya quedó guardado. */
        fun commit() {
            committed = true
        }

        /** Devuelve el número si el archivo no llegó a crearse. */
        fun rollback() {
            if (committed) return
            synchronized(LOCK) {
                val ctx = context ?: return
                val prefs: SharedPreferences = ctx.getSharedPreferences(
                    PREFS, Context.MODE_PRIVATE
                )
                if (prefs.getInt(category.counterKey, 0) == number) {
                    prefs.edit().putInt(
                        category.counterKey,
                        Math.max(0, number - 1)
                    ).commit()
                }
            }
            if (file.exists()) file.delete()
        }
    }

    /** Reserva el siguiente nombre libre. El llamador debe commit() o rollback(). */
    @JvmStatic
    fun reserve(context: Context, category: Category, directory: File?): Reservation {
        var dir = directory
        if (dir == null) dir = File(context.filesDir, "shared")
        if (!dir.isDirectory && !dir.mkdirs()) {
            throw IllegalStateException("No se pudo crear la carpeta de exportación")
        }
        synchronized(LOCK) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            var number = Math.max(0, prefs.getInt(category.counterKey, 0))
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            var file: File
            // 104: la reserva crea el archivo (createNewFile es
            // atómico); otro proceso/hilo ya no puede quedarse el
            // mismo nombre entre la comprobación y la escritura.
            while (true) {
                number++
                file = File(
                    dir,
                    category.prefix + date + "-WA" +
                        String.format(Locale.US, "%04d", number) + category.extension
                )
                if (file.createNewFile()) break
                if (number >= 999999) {
                    throw IllegalStateException(
                        "No quedan nombres libres para exportar"
                    )
                }
            }
            if (!prefs.edit().putInt(category.counterKey, number).commit()) {
                file.delete()
                throw IllegalStateException(
                    "No se pudo guardar el contador de exportación"
                )
            }
            return Reservation(file, category, number).withContext(context)
        }
    }

    @JvmStatic
    fun currentDate(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    @JvmStatic
    fun counterName(category: Category): String = category.counterKey
}
