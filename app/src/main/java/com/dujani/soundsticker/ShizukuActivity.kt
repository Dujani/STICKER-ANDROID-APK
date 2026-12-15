package com.dujani.soundsticker

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Pantalla de diagnóstico con Shizuku.
 *
 * Se puede abrir desde la terminal con `sticker shizuku panel`. El diálogo de
 * permiso lo muestra Shizuku; esta pantalla solo lo solicita y explica el
 * resultado. No se declara «concedido» hasta que Shizuku lo confirma.
 *
 * Migrada a Kotlin + Jetpack Compose (fase 1) conservando los mismos textos,
 * botones, acciones, permiso y estados que la versión de vistas clásicas:
 * fondo animado global, tarjeta con degradado y contorno, textos
 * seleccionables en mayúsculas de presentación y tipografía global. La
 * lógica sigue en [ShizukuEngine] y [ShizukuBridge], sin tocar.
 */
class ShizukuActivity : ComponentActivity() {

    private var estadoTexto by mutableStateOf("Comprobando…")
    private var salidaTexto by mutableStateOf("Sin lecturas todavía.")

    // 121: una sola lectura viva; la nueva cancela la anterior y un
    // resultado viejo nunca tapa al nuevo (token de generación).
    private var trabajoLectura: Job? = null
    private var generacionLectura = 0
    private var leyendo by mutableStateOf(false)
    private var trabajoEstado: Job? = null
    private var generacionEstado = 0

    private val escuchaPermiso = Shizuku.OnRequestPermissionResultListener { codigo, resultado ->
        if (codigo == ShizukuEngine.CODIGO_PERMISO) {
            actualizarEstado()
            val texto = if (resultado == PackageManager.PERMISSION_GRANTED) {
                "Permiso de Shizuku concedido."
            } else {
                "Permiso de Shizuku denegado."
            }
            Toast.makeText(this, texto, Toast.LENGTH_LONG).show()
            if (resultado == PackageManager.PERMISSION_GRANTED) {
                salidaTexto = "Permiso concedido. Ya puedes leer props, logcat y ajustes."
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.cargarBloqueante(this)
        StyleConfigStore.aplicarBarrasDeEstilo(this)
        setContent {
            AppTypographyScope {
                MiuixAppTheme {
                    PantallaShizuku()
                }
            }
        }
        Shizuku.addRequestPermissionResultListener(escuchaPermiso)
        actualizarEstado()
        if (intent.getBooleanExtra("solicitar", false)) {
            window.decorView.post { pedirPermiso() }
        }
    }

    override fun onResume() {
        super.onResume()
        // Sin recrear la actividad al cambiar el tema: Compose observa la
        // paleta, la tipografía, el contorno y el estilo en tiempo real.
        StyleConfigStore.aplicarBarrasDeEstilo(this)
        AppearanceStore.iniciar(this)
        // 122: al volver de la app de Shizuku (iniciar/conceder allí) el
        // estado se refresca solo, sin pulsar «Actualizar estado».
        actualizarEstado()
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(escuchaPermiso)
        } catch (_: Throwable) {
            // Sin binder no hay escucha que quitar.
        }
        super.onDestroy()
    }

    @Composable
    private fun PantallaShizuku() {
        val context = LocalContext.current
        val palette = rememberLabPalette()
        val apariencia by AppearanceStore.estado.collectAsState()
        val estiloActual by StyleConfigStore.estado.collectAsState()
        val escala = apariencia.typography.sizeSp / UiText.FUNCTION_SP
        val tamanoTitulo = 24f * escala
        val tamanoDescripcion = apariencia.typography.descriptionsSp * escala
        val tamanoFuncion = apariencia.typography.functionsSp * escala
        val tamanoSalida = 11.5f * escala

        Box(Modifier.fillMaxSize()) {
            GlobalAnimatedBackground(palette)
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                val forma = RoundedCornerShape(
                    (20f * ThemeManager.cornerScale(context)).dp
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(forma)
                        .background(superficie(context, palette))
                        .then(bordeClasico(palette.stroke, forma))
                        .padding(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconoLaboratorioAnimado(palette)
                        Text(
                            UiText.mayusculas("Shizuku").toString(),
                            color = Color(palette.text),
                            fontSize = tamanoTitulo.sp,
                            lineHeight = (tamanoTitulo * 1.3f).sp,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                    Text(
                        UiText.mayusculas(
                            "Lectura de propiedades, logcat y ajustes con el privilegio real " +
                                "que tenga Shizuku (ADB o root). No se inventan datos."
                        ).toString(),
                        color = Color(palette.muted),
                        fontSize = tamanoDescripcion.sp,
                        lineHeight = (tamanoDescripcion * 1.3f).sp,
                        modifier = Modifier.padding(top = 6.dp, bottom = 14.dp)
                    )

                    Spacer(Modifier.height(8.dp))
                    SuperficieTexto(
                        texto = estadoTexto,
                        palette = palette,
                        tamano = tamanoDescripcion,
                        colorTexto = Color(palette.text)
                    )
                    Spacer(Modifier.height(8.dp))

                    BotonShizuku("Solicitar permiso", palette, tamanoFuncion) {
                        pedirPermiso()
                    }
                    BotonShizuku("Actualizar estado", palette, tamanoFuncion) {
                        actualizarEstado()
                    }
                    BotonShizuku("Propiedades y A/B", palette, tamanoFuncion, !leyendo) {
                        ejecutar("propiedades") { ShizukuEngine.props() }
                    }
                    BotonShizuku("Logcat de WhatsApp", palette, tamanoFuncion, !leyendo) {
                        ejecutar("logcat") { ShizukuEngine.logcatWhatsApp(500) }
                    }
                    BotonShizuku("Preferencias y ajustes", palette, tamanoFuncion, !leyendo) {
                        ejecutar("preferencias") { ShizukuEngine.prefs(this@ShizukuActivity) }
                    }
                    BotonShizuku("Diagnóstico completo", palette, tamanoFuncion, !leyendo) {
                        ejecutar("diagnóstico") { ShizukuEngine.diagnostico(this@ShizukuActivity) }
                    }
                    BotonShizuku(
                        "Guardar diagnóstico en registros",
                        palette,
                        tamanoFuncion,
                        !leyendo
                    ) {
                        ejecutar("guardar diagnóstico") {
                            val f = ShizukuEngine.guardarDiagnostico(this@ShizukuActivity)
                            "Guardado en:\n${f.absolutePath}\n\n" + f.readText().take(4000)
                        }
                    }
                    BotonShizuku("Abrir Shizuku", palette, tamanoFuncion) {
                        abrirShizuku()
                    }

                    Spacer(Modifier.height(8.dp))
                    SuperficieTexto(
                        texto = salidaTexto,
                        palette = palette,
                        tamano = tamanoSalida,
                        colorTexto = Color(palette.text)
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        // La lectura de estiloActual mantiene viva la suscripción anterior.
        check(estiloActual.isNotEmpty() || estiloActual.isEmpty())
    }

    @Composable
    private fun SuperficieTexto(
        texto: String,
        palette: ThemeManager.Palette,
        tamano: Float,
        colorTexto: Color
    ) {
        val context = LocalContext.current
        val forma = RoundedCornerShape(
            (14f * ThemeManager.cornerScale(context)).dp
        )
        Box(
            Modifier
                .fillMaxWidth()
                .clip(forma)
                .background(superficie(context, palette))
                .then(bordeClasico(palette.stroke, forma))
                .padding(12.dp)
        ) {
            SelectionContainer {
                Text(
                    UiText.mayusculas(texto).toString(),
                    color = colorTexto,
                    fontSize = tamano.sp,
                    lineHeight = (tamano * 1.3f).sp
                )
            }
        }
    }

    @Composable
    private fun BotonShizuku(
        texto: String,
        palette: ThemeManager.Palette,
        tamanoFuncion: Float,
        enabled: Boolean = true,
        onClick: () -> Unit
    ) {
        val context = LocalContext.current
        val forma = RoundedCornerShape(
            StyleConfigStore.controlRadius(context, 14f)
                .times(ThemeManager.cornerScale(context)).dp
        )
        val colorTexto = if (
            androidx.core.graphics.ColorUtils.calculateLuminance(palette.accent) > 0.5
        ) {
            Color.Black
        } else {
            Color.White
        }
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(
                    min = StyleConfigStore.controlHeightBaseDp(context, 46).dp
                )
                .clip(forma)
                .background(
                    Color(
                        StyleConfigStore.conOpacidadTarjeta(context, palette.accent)
                    ).copy(alpha = if (enabled) 1f else 0.45f)
                )
                .clickable(
                    enabled = enabled,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = colorTexto),
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                UiText.mayusculas(texto).toString(),
                color = colorTexto,
                fontSize = tamanoFuncion.sp,
                lineHeight = (tamanoFuncion * 1.3f).sp,
                textAlign = TextAlign.Start
            )
        }
    }

    /** Degradado de tarjeta clásico: tarjeta → fondo, con opacidad elegida. */
    private fun superficie(
        context: android.content.Context,
        palette: ThemeManager.Palette
    ): Brush = Brush.linearGradient(
        colors = listOf(
            Color(StyleConfigStore.conOpacidadTarjeta(context, palette.card)),
            Color(StyleConfigStore.conOpacidadTarjeta(context, palette.bg))
        ),
        start = Offset.Zero,
        end = Offset.Infinite
    )

    private fun actualizarEstado() {
        val generacion = ++generacionEstado
        trabajoEstado?.cancel()
        trabajoEstado = lifecycleScope.launch {
            val texto = withContext(Dispatchers.IO) {
                runCatching { ShizukuEngine.estado(this@ShizukuActivity) }
                    .getOrElse {
                        if (it is CancellationException) throw it
                        "ERROR: ${it.message}"
                    }
            }
            if (generacion == generacionEstado) estadoTexto = texto
        }
    }

    private fun pedirPermiso() {
        try {
            if (ShizukuEngine.permisoConcedido()) {
                salidaTexto = "El permiso ya está concedido."
                actualizarEstado()
                return
            }
            ShizukuEngine.solicitarPermiso()
            salidaTexto = "Esperando la respuesta de Shizuku…"
        } catch (t: Throwable) {
            salidaTexto = "No se pudo solicitar el permiso: ${t.message}\n\n" +
                "Abre Shizuku, pulsa Iniciar y vuelve a intentarlo."
        }
    }

    private fun ejecutar(titulo: String, bloque: () -> String) {
        // 121: cancelar la lectura anterior y descartar su resultado
        // aunque el motor bloqueante no se interrumpa al instante.
        val generacion = ++generacionLectura
        trabajoLectura?.cancel()
        leyendo = true
        salidaTexto = "Leyendo $titulo…"
        trabajoLectura = lifecycleScope.launch {
            try {
                val texto = withContext(Dispatchers.IO) {
                    runCatching(bloque).getOrElse {
                        if (it is CancellationException) throw it
                        "ERROR: ${it.message ?: it.javaClass.simpleName}"
                    }
                }
                if (generacion == generacionLectura) salidaTexto = texto
            } finally {
                if (generacion == generacionLectura) leyendo = false
            }
        }
    }

    private fun abrirShizuku() {
        val intent = packageManager.getLaunchIntentForPackage(ShizukuEngine.PAQUETE)
        if (intent == null) {
            Toast.makeText(this, "Shizuku no está instalado.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            Toast.makeText(this, "No se pudo abrir Shizuku: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }
}

/**
 * Contorno global con la misma fórmula que la vista clásica
 * ([OutlineIntensity]): grosor elegido en dp e intensidad como alfa.
 * A 0 en cualquiera de los dos controles no se dibuja nada.
 */
@Composable
private fun bordeClasico(colorBase: Int, forma: Shape): Modifier {
    val apariencia by AppearanceStore.estado.collectAsState()
    if (apariencia.outlineIntensity <= 0 || apariencia.outlineThickness <= 0) {
        return Modifier
    }
    return Modifier.border(
        apariencia.outlineThickness.dp,
        Color(OutlineIntensity.color(colorBase)),
        forma
    )
}
