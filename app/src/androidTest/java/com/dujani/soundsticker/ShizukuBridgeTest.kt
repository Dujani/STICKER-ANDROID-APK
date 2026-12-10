package com.dujani.soundsticker

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Shizuku real: servicio, permiso y lecturas.
 *
 * Requiere Shizuku instalado, iniciado y con permiso para esta app. Si no lo
 * está, la prueba falla con un mensaje explícito; no se salta en silencio.
 */
@RunWith(AndroidJUnit4::class)
class ShizukuBridgeTest {

    private lateinit var context: Context

    @Before
    fun preparar() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(
            "Shizuku no está instalado (moe.shizuku.privileged.api).",
            ShizukuEngine.instalado(context)
        )
        assertTrue(
            "El servicio de Shizuku no responde. Abre Shizuku y pulsa Iniciar.",
            ShizukuEngine.esperarBinder(5000)
        )
        assertTrue(
            "La app no tiene permiso de Shizuku. Ejecuta `sticker shizuku pedir` " +
                "y concede el diálogo de Shizuku.",
            ShizukuEngine.permisoConcedido()
        )
    }

    @Test
    fun estadoReflejaPrivilegioReal() {
        val texto = ShizukuEngine.estado(context)
        assertTrue(texto.contains("Servicio:       activo"))
        assertTrue(texto.contains("Permiso app:    CONCEDIDO"))
        assertTrue(texto.contains("ADB (UID 2000)") || texto.contains("ROOT (UID 0)"))
    }

    @Test
    fun leePropiedadesYRanuraAb() {
        val texto = ShizukuEngine.props()
        assertTrue(texto.contains("ro.product.model"))
        assertTrue(texto.contains("ro.build.version.release"))
        assertTrue(texto.contains("ro.boot.slot_suffix"))
    }

    @Test
    fun logcatDevuelveLineasReales() {
        val resultado = ShizukuEngine.ejecutar("logcat -d -v time -t 5")
        assertFalse(resultado.salida.startsWith("ERROR:"))
        assertTrue("logcat no devolvió texto", resultado.salida.isNotBlank())
    }

    @Test
    fun prefsLeeAjustesYMetadatos() {
        val texto = ShizukuEngine.prefs(context)
        assertTrue(texto.contains("Ajustes globales"))
        assertTrue(texto.contains("Ajustes seguros"))
        assertTrue(texto.contains("Metadatos de WhatsApp"))
        assertTrue(texto.contains("Privilegio actual: UID"))
    }

    @Test
    fun proveedorEscribeArchivoDeSalida() {
        val uri = Uri.parse("content://com.dujani.soundsticker.shizuku.bridge")
        val bundle = context.contentResolver.call(uri, "estado", null, null)
        assertNotNull("El proveedor no respondió", bundle)
        val ruta = bundle!!.getString("ruta")
        assertNotNull("El proveedor no devolvió la ruta", ruta)
        val archivo = File(ruta!!)
        assertTrue("El archivo del proveedor no existe", archivo.isFile)
        assertTrue(archivo.readText().contains("SHIZUKU"))
    }

    @Test
    fun shellBloqueaComandosDeEscritura() {
        val texto = ShizukuEngine.shellSeguro("rm -rf /data/local/tmp/no-permitido")
        assertTrue(texto.startsWith("ERROR:"))
    }
}
