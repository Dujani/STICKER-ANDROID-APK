package com.dujani.soundsticker

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Ejecuta la CLI real dentro del proceso de la app y comprueba que el canal
 * terminal → receptor → administrador → archivo de estado funciona de punta
 * a punta. No usa `adb shell run-as`: el guion se interpreta en el mismo
 * dominio y UID que la terminal integrada.
 */
@RunWith(AndroidJUnit4::class)
class WhatsAppSegundoPlanoCliTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private var deseadoPrevio = true
    private var recuperacionPrevia = true
    private var estadoRegistrado = false

    @Before
    fun recordarEstado() {
        EntornoPrueba.requiereArm64()
        val ajustes = runBlocking { WhatsAppFondoStore.preparar(context) }
        deseadoPrevio = ajustes.deseado
        recuperacionPrevia = ajustes.recuperacion
        estadoRegistrado = true
    }

    @After
    fun restaurarEstado() {
        // Si la guarda ARM omitió la prueba, @After corre igualmente:
        // sin estado registrado no se toca la elección del usuario
        // (antes guardaba los valores por defecto deseado=true).
        if (!estadoRegistrado) return
        val actual = runBlocking { WhatsAppFondoStore.preparar(context) }
        runBlocking {
            WhatsAppFondoStore.guardar(
                context,
                actual.copy(
                    deseado = deseadoPrevio,
                    recuperacion = recuperacionPrevia
                )
            )
        }
    }

    private fun ejecutar(vararg argumentos: String): String {
        val spec = TerminalEnvironment.prepare(context)
        val home = File(context.filesDir, "terminal")
        val guion = File(home, "bin/sticker.sh")
        assertTrue("Falta el guion de la CLI: $guion", guion.isFile)
        // Mismo intérprete y entorno que la terminal, con el motor Node
        // disponible: algunos subcomandos (perfil) lo necesitan de verdad.
        val proceso = EntornoPrueba.proceso(spec, home, *argumentos).start()
        val salida = proceso.inputStream.bufferedReader().readText()
        assertTrue("La CLI no terminó a tiempo", proceso.waitFor(90, TimeUnit.SECONDS))
        return salida
    }

    @Test
    fun estadoImprimeElArchivoRealDeLaAplicacion() {
        WhatsAppFondoManager.inspeccionar(context)
        val salida = ejecutar("whatsapp", "segundo-plano", "estado")
        assertTrue("Salida inesperada:\n$salida", salida.contains("Estado:"))
        assertTrue("Salida inesperada:\n$salida", salida.contains("Persistencia:"))
        val archivo = File(WhatsAppFondo.almacen(context), "segundo_plano.txt")
        assertTrue("La app no escribió el estado", archivo.isFile)
    }

    @Test
    fun diagnosticoMuestraServicioPermisosYArchivos() {
        WhatsAppFondoManager.inspeccionar(context)
        val salida = ejecutar("whatsapp", "segundo-plano", "diagnostico")
        assertTrue("Salida inesperada:\n$salida", salida.contains("DIAGNÓSTICO"))
        assertTrue("Salida inesperada:\n$salida", salida.contains("Servicio:"))
        assertTrue("Salida inesperada:\n$salida", salida.contains("Notificaciones:"))
        assertTrue("Salida inesperada:\n$salida", salida.contains("Credenciales:"))
    }

    @Test
    fun activarSinSesionNoMienteYDiceDetenido() {
        org.junit.Assume.assumeFalse(
            "Requiere que no haya una sesión vinculada",
            WhatsAppFondo.vinculado(context)
        )
        val salida = ejecutar("whatsapp", "segundo-plano", "activar")
        assertTrue("Salida inesperada:\n$salida", salida.contains("Estado: DETENIDO"))
        assertTrue(
            "Debe explicar por qué no se activó:\n$salida",
            salida.contains("sin sesión", ignoreCase = true) ||
                salida.contains("Sin sesión", ignoreCase = false) ||
                salida.contains("vincula", ignoreCase = true)
        )
    }

    @Test
    fun elBotonDetenerDeLaNotificacionDesactivaLaRecuperacion() {
        // La acción real de la notificación llega al servicio, no al panel.
        runBlocking {
            val actual = WhatsAppFondoStore.preparar(context)
            WhatsAppFondoStore.guardar(
                context,
                actual.copy(
                    deseado = true,
                    recuperacion = true,
                    ultimoEstado = EstadoSegundoPlano.ACTIVADO.name,
                    ultimoError = ""
                )
            )
        }
        context.startService(
            Intent(context, WhatsAppFondoService::class.java)
                .setAction(WhatsAppFondoService.ACCION_DETENER)
        )
        val limite = System.currentTimeMillis() + 20_000L
        var ajustes = runBlocking { WhatsAppFondoStore.preparar(context) }
        // Los indicadores persistidos pueden pasar a false antes de que el
        // servicio termine de verdad (detenerTodo se ejecuta en el hilo
        // principal y mata el proceso Node). Hay que esperar también a que el
        // servicio deje de estar activo, sin alargar el límite del producto.
        while (System.currentTimeMillis() < limite &&
            (ajustes.deseado || ajustes.recuperacion ||
                WhatsAppFondoManager.servicioActivo(context))
        ) {
            Thread.sleep(150)
            ajustes = runBlocking { WhatsAppFondoStore.preparar(context) }
        }
        assertFalse("DETENER debe guardar deseado=false", ajustes.deseado)
        assertFalse("DETENER debe guardar recuperacion=false", ajustes.recuperacion)
        assertFalse(
            "El servicio no debe quedar activo",
            WhatsAppFondoManager.servicioActivo(context)
        )
    }

    @Test
    fun elPerfilPersonalizadoDeLaAppLoSigueLaCli() {
        val original = WhatsAppPerfil.leer(context)
        try {
            val guardado = WhatsAppPerfil.guardar(
                context,
                WhatsAppPerfil.Perfil("Mi equipo", "Linux")
            )
            assertTrue(guardado.isSuccess)
            val salida = ejecutar("whatsapp", "perfil")
            assertTrue(
                "La CLI no lee el perfil escrito por la app:\n$salida",
                salida.contains("Navegador:    Mi equipo")
            )
            assertTrue(
                "La CLI no lee el sistema escrito por la app:\n$salida",
                salida.contains("Sistema:      Linux")
            )
        } finally {
            WhatsAppPerfil.guardar(context, original)
        }
    }

    @Test
    fun elReinicioNoReactivaSiElUsuarioLoDesactivo() {
        // El reinicio se simula desde un estado detenido: si otro test dejó el
        // servicio vivo, esta prueba no debe atribuírselo a la recuperación.
        runBlocking { WhatsAppFondoManager.detener(context) }
        runBlocking {
            val actual = WhatsAppFondoStore.preparar(context)
            WhatsAppFondoStore.guardar(
                context,
                actual.copy(deseado = false, recuperacion = false)
            )
        }
        BootReceiver.recuperarBloqueante(context)
        val ajustes = runBlocking { WhatsAppFondoStore.preparar(context) }
        assertFalse("El reinicio no debe reactivar el deseo", ajustes.deseado)
        assertFalse("El reinicio no debe reactivar la recuperación", ajustes.recuperacion)
        assertFalse(
            "No debe quedar un servicio activo",
            WhatsAppFondoManager.servicioActivo(context)
        )
        val estado = File(WhatsAppFondo.almacen(context), "segundo_plano.txt").readText()
        assertTrue(estado, estado.contains("estado=DETENIDO"))
    }

    @Test
    fun elReinicioSinSesionNoInventaUnaConexion() {
        org.junit.Assume.assumeFalse(
            "Requiere que no haya una sesión vinculada",
            WhatsAppFondo.vinculado(context)
        )
        runBlocking {
            val actual = WhatsAppFondoStore.preparar(context)
            WhatsAppFondoStore.guardar(
                context,
                actual.copy(deseado = true, recuperacion = true)
            )
        }
        BootReceiver.recuperarBloqueante(context)
        val limite = System.currentTimeMillis() + 10_000L
        var estado = ""
        while (System.currentTimeMillis() < limite) {
            estado = File(WhatsAppFondo.almacen(context), "segundo_plano.txt").readText()
            if (estado.contains("Sin sesión vinculada")) break
            Thread.sleep(200)
        }
        assertTrue(
            "Debe explicar que no hay sesión:\n$estado",
            estado.contains("Sin sesión vinculada") || estado.contains("sin-sesion")
        )
        assertFalse(
            "No debe quedar un servicio activo sin sesión",
            WhatsAppFondoManager.servicioActivo(context)
        )
    }

    @Test
    fun detenerSinServicioConfirmaDetenido() {
        val salida = ejecutar("whatsapp", "segundo-plano", "detener")
        assertTrue("Salida inesperada:\n$salida", salida.contains("Estado: DETENIDO"))
        val archivo = File(WhatsAppFondo.almacen(context), "segundo_plano.txt")
        assertTrue(archivo.readText().contains("estado=DETENIDO"))
    }
}
