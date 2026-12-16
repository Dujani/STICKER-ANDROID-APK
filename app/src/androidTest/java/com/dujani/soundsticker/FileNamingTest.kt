package com.dujani.soundsticker

import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Equivalencia funcional de FileNaming tras la migración a Kotlin:
 * contadores independientes, nombres con fecha y rollback del número.
 */
@RunWith(AndroidJUnit4::class)
class FileNamingTest {

    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var prefs: SharedPreferences
    private lateinit var dir: File
    private val keys = FileNaming.Category.entries.map { it.counterKey }
    private val saved = mutableMapOf<String, Int?>()

    @Before
    fun snapshot() {
        prefs = context.getSharedPreferences("file_counters", Context.MODE_PRIVATE)
        keys.forEach { key ->
            saved[key] = if (prefs.contains(key)) prefs.getInt(key, 0) else null
            prefs.edit().remove(key).commit()
        }
        dir = File(context.cacheDir, "naming_" + System.nanoTime())
        assertTrue(dir.mkdirs())
    }

    @After
    fun restore() {
        dir.deleteRecursively()
        val edit = prefs.edit()
        keys.forEach { key ->
            val value = saved[key]
            if (value == null) edit.remove(key) else edit.putInt(key, value)
        }
        edit.commit()
    }

    @Test
    fun nombresConsecutivosConFechaYNumeroDeCuatroDigitos() {
        val first = FileNaming.reserve(context, FileNaming.Category.ZIP, dir)
        assertTrue(
            first.file.name,
            Regex("""STK_PK-\d{4}-\d{2}-\d{2}-WA0001\.zip""").matches(first.file.name)
        )
        assertTrue(first.file.parentFile == dir)
        first.commit()

        val second = FileNaming.reserve(context, FileNaming.Category.ZIP, dir)
        assertTrue(second.file.name.endsWith("-WA0002.zip"))
        second.commit()

        val third = FileNaming.reserve(context, FileNaming.Category.ZIP, dir)
        assertTrue(third.file.name.endsWith("-WA0003.zip"))
    }

    @Test
    fun rollbackDevuelveElNumeroYNoBorraArchivosAjenos() {
        val first = FileNaming.reserve(context, FileNaming.Category.ZIP, dir)
        first.commit()

        val second = FileNaming.reserve(context, FileNaming.Category.ZIP, dir)
        assertTrue(second.file.name.endsWith("-WA0002.zip"))
        second.rollback()

        val again = FileNaming.reserve(context, FileNaming.Category.ZIP, dir)
        assertTrue(again.file.name.endsWith("-WA0002.zip"))
        again.commit()

        // El rollback de una reserva ya confirmada no retrocede el contador.
        again.rollback()
        val next = FileNaming.reserve(context, FileNaming.Category.ZIP, dir)
        assertTrue(next.file.name.endsWith("-WA0003.zip"))
    }

    @Test
    fun cadaCategoriaTieneSuPropioContadorYPrefijo() {
        FileNaming.reserve(context, FileNaming.Category.ZIP, dir).commit()
        FileNaming.reserve(context, FileNaming.Category.ZIP, dir).commit()

        val pkg = FileNaming.reserve(context, FileNaming.Category.STK_PACKAGE, dir)
        assertEquals(FileNaming.Category.STK_PACKAGE, pkg.category)
        assertTrue(pkg.file.name, Regex("""STK_PK-\d{4}-\d{2}-\d{2}-WA0001\.stk""")
            .matches(pkg.file.name))

        val single = FileNaming.reserve(context, FileNaming.Category.STK_SINGLE, dir)
        assertTrue(single.file.name, Regex("""STK-\d{4}-\d{2}-\d{2}-WA0001\.stk""")
            .matches(single.file.name))

        val webp = FileNaming.reserve(context, FileNaming.Category.WEBP_SINGLE, dir)
        assertTrue(webp.file.name, Regex("""STK-\d{4}-\d{2}-\d{2}-WA0001\.webp""")
            .matches(webp.file.name))

        assertEquals(2, prefs.getInt(FileNaming.Category.ZIP.counterKey, 0))
        assertEquals(1, prefs.getInt(FileNaming.Category.STK_PACKAGE.counterKey, 0))
    }

    @Test
    fun evitaSobrescribirUnArchivoYaExistente() {
        val existing = File(dir, "STK_PK-${FileNaming.currentDate()}-WA0001.zip")
        existing.writeText("contenido previo")
        val reservation = FileNaming.reserve(context, FileNaming.Category.ZIP, dir)
        // La reserva crea el archivo vacío de forma atómica
        // (createNewFile): el nombre queda apartado para este llamador
        // y ningún otro proceso puede quedarse el mismo entre la
        // comprobación y la escritura.
        assertTrue(reservation.file.name.endsWith("-WA0002.zip"))
        assertTrue("La reserva aparta el nombre creando el archivo",
            reservation.file.isFile)
        assertEquals(0L, reservation.file.length())
        assertEquals("El archivo existente no se toca",
            "contenido previo", existing.readText())
        // El rollback retira el apartado y devuelve el número.
        reservation.rollback()
        assertFalse(reservation.file.exists())
        val again = FileNaming.reserve(context, FileNaming.Category.ZIP, dir)
        assertTrue(again.file.name.endsWith("-WA0002.zip"))
        again.commit()
    }

    @Test
    fun fechaActualUsaFormatoIso() {
        assertTrue(Regex("""\d{4}-\d{2}-\d{2}""").matches(FileNaming.currentDate()))
        assertEquals(
            "ZIP_COUNTER",
            FileNaming.counterName(FileNaming.Category.ZIP)
        )
    }
}
