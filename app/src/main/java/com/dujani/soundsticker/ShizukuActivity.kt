package com.dujani.soundsticker

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Pantalla de diagnóstico con Shizuku.
 *
 * Se puede abrir desde la terminal con `sticker shizuku panel`. El diálogo de
 * permiso lo muestra Shizuku; esta pantalla solo lo solicita y explica el
 * resultado. No se declara «concedido» hasta que Shizuku lo confirma.
 */
class ShizukuActivity : ComponentActivity() {

    private lateinit var estadoView: TextView
    private lateinit var salidaView: TextView
    private var firmaTema = 0

    private val escuchaPermiso = Shizuku.OnRequestPermissionResultListener { codigo, resultado ->
        if (codigo == ShizukuEngine.CODIGO_PERMISO) {
            actualizarEstado()
            val texto = if (resultado == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                "Permiso de Shizuku concedido."
            } else {
                "Permiso de Shizuku denegado."
            }
            Toast.makeText(this, texto, Toast.LENGTH_LONG).show()
            if (resultado == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                salidaView.text = "Permiso concedido. Ya puedes leer props, logcat y ajustes."
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceStore.cargarBloqueante(this)
        val palette = ThemeManager.load(this)
        StyleConfigStore.aplicarBarrasDeEstilo(this)
        setContentView(construirUi(palette))
        firmaTema = firmaTema()
        UiText.aplicar(findViewById(android.R.id.content))
        AppearanceStore.escalar(findViewById(android.R.id.content))
        Shizuku.addRequestPermissionResultListener(escuchaPermiso)
        actualizarEstado()
        if (intent.getBooleanExtra("solicitar", false)) {
            salidaView.post { pedirPermiso() }
        }
    }

    override fun onResume() {
        super.onResume()
        StyleConfigStore.aplicarBarrasDeEstilo(this)
        if (firmaTema() != firmaTema) {
            firmaTema = firmaTema()
            recreate()
            return
        }
        AppearanceStore.iniciar(this)
        UiText.aplicar(findViewById(android.R.id.content))
        AppearanceStore.escalar(findViewById(android.R.id.content))
    }

    private fun firmaTema(): Int {
        val p = ThemeManager.load(this)
        var firma = 17
        for (color in intArrayOf(
            p.bg, p.card, p.stroke, p.text, p.muted, p.accent,
            p.green, p.amber, p.red
        )) firma = firma * 31 + color
        firma = firma * 31 + ThemeManager.getUiStyle(this)
        firma = firma * 31 + ThemeManager.getMode(this)
        // Opciones personalizadas y tipografía: al cambiarlas en TEMAS y
        // volver, la pantalla se reconstruye con los valores nuevos.
        firma = firma * 31 + StyleConfigStore.signature(this).hashCode()
        val tipo = AppearanceStore.estado.value.typography
        firma = firma * 31 + tipo.sizeSp.hashCode()
        firma = firma * 31 + tipo.family.hashCode()
        firma = firma * 31 + tipo.weight
        firma = firma * 31 + tipo.functionsSp.hashCode()
        firma = firma * 31 + tipo.descriptionsSp.hashCode()
        return firma
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(escuchaPermiso)
        } catch (_: Throwable) {
            // Sin binder no hay escucha que quitar.
        }
        super.onDestroy()
    }

    private fun superficie(palette: ThemeManager.Palette, radio: Float) =
        android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                StyleConfigStore.conOpacidadTarjeta(this, palette.card),
                StyleConfigStore.conOpacidadTarjeta(this, palette.bg)
            )
        ).apply {
            cornerRadius = radio * resources.displayMetrics.density *
                ThemeManager.cornerScale(this@ShizukuActivity)
            setStroke(
                (OutlineIntensity.ancho(1f) *
                    resources.displayMetrics.density).toInt(),
                OutlineIntensity.color(palette.stroke)
            )
        }

    private fun construirUi(palette: ThemeManager.Palette): android.widget.FrameLayout {
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = superficie(palette, 20f)
        }

        raiz.addView(TextView(this).apply {
            text = "Shizuku"
            textSize = 24f
            setTextColor(palette.text)
            setTypeface(typeface, Typeface.BOLD)
        })

        raiz.addView(TextView(this).apply {
            text = "Lectura de propiedades, logcat y ajustes con el privilegio real " +
                "que tenga Shizuku (ADB o root). No se inventan datos."
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(0, dp(6), 0, dp(14))
            tag = UiText.DESCRIPCION
        })

        estadoView = TextView(this).apply {
            text = "Comprobando…"
            textSize = 13f
            setTextColor(palette.text)
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = superficie(palette, 14f)
            tag = UiText.DESCRIPCION
        }
        raiz.addView(estadoView, LayoutParamsGrande())

        raiz.addView(boton("Solicitar permiso") { pedirPermiso() })
        raiz.addView(boton("Actualizar estado") { actualizarEstado() })
        raiz.addView(boton("Propiedades y A/B") {
            ejecutar("propiedades") { ShizukuEngine.props() }
        })
        raiz.addView(boton("Logcat de WhatsApp") {
            ejecutar("logcat") { ShizukuEngine.logcatWhatsApp(500) }
        })
        raiz.addView(boton("Preferencias y ajustes") {
            ejecutar("preferencias") { ShizukuEngine.prefs(this) }
        })
        raiz.addView(boton("Diagnóstico completo") {
            ejecutar("diagnóstico") { ShizukuEngine.diagnostico(this) }
        })
        raiz.addView(boton("Guardar diagnóstico en registros") {
            ejecutar("guardar diagnóstico") {
                val f = ShizukuEngine.guardarDiagnostico(this)
                "Guardado en:\n${f.absolutePath}\n\n" + f.readText().take(4000)
            }
        })
        raiz.addView(boton("Abrir Shizuku") { abrirShizuku() })

        salidaView = TextView(this).apply {
            text = "Sin lecturas todavía."
            textSize = 11.5f
            setTextColor(palette.text)
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = superficie(palette, 14f)
        }
        raiz.addView(salidaView, LayoutParamsGrande())

        val scroll = ScrollView(this).apply { addView(raiz) }
        val shell = android.widget.FrameLayout(this)
        val fondo = GlobalBackgroundView(this, palette)
        val desenfoque = StyleConfigStore.blurDp(this)
        if (desenfoque > 0) {
            runCatching {
                val px = desenfoque * 0.8f * resources.displayMetrics.density
                fondo.setRenderEffect(
                    android.graphics.RenderEffect.createBlurEffect(
                        px, px, android.graphics.Shader.TileMode.CLAMP
                    )
                )
            }
        }
        shell.addView(
            fondo,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        shell.addView(
            scroll,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(14), dp(14), dp(14), dp(14)) }
        )
        return shell
    }

    private fun boton(texto: String, accion: () -> Unit): Button =
        Button(this).apply {
            text = texto
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            val p = ThemeManager.load(this@ShizukuActivity)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(
                    StyleConfigStore.conOpacidadTarjeta(
                        this@ShizukuActivity, p.accent
                    )
                )
                cornerRadius = StyleConfigStore.controlRadius(
                    this@ShizukuActivity, 14f
                ) * resources.displayMetrics.density *
                    ThemeManager.cornerScale(this@ShizukuActivity)
            }
            minHeight = dp(StyleConfigStore.controlHeightDp(this@ShizukuActivity, 46))
            tag = UiText.FUNCION
            typeface = AppearanceStore.fuenteActual(this@ShizukuActivity)
            setTextColor(if (androidx.core.graphics.ColorUtils.calculateLuminance(p.accent) > 0.5) {
                android.graphics.Color.BLACK
            } else {
                android.graphics.Color.WHITE
            })
            setOnClickListener { accion() }
        }

    private fun actualizarEstado() {
        lifecycleScope.launch {
            val texto = withContext(Dispatchers.IO) {
                runCatching { ShizukuEngine.estado(this@ShizukuActivity) }
                    .getOrElse { "ERROR: ${it.message}" }
            }
            estadoView.text = texto
        }
    }

    private fun pedirPermiso() {
        try {
            if (ShizukuEngine.permisoConcedido()) {
                salidaView.text = "El permiso ya está concedido."
                actualizarEstado()
                return
            }
            ShizukuEngine.solicitarPermiso()
            salidaView.text = "Esperando la respuesta de Shizuku…"
        } catch (t: Throwable) {
            salidaView.text = "No se pudo solicitar el permiso: ${t.message}\n\n" +
                "Abre Shizuku, pulsa Iniciar y vuelve a intentarlo."
        }
    }

    private fun ejecutar(titulo: String, bloque: () -> String) {
        salidaView.text = "Leyendo $titulo…"
        lifecycleScope.launch {
            val texto = withContext(Dispatchers.IO) {
                runCatching(bloque).getOrElse { "ERROR: ${it.message ?: it.javaClass.simpleName}" }
            }
            salidaView.text = texto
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

    private fun dp(valor: Int): Int =
        (valor * resources.displayMetrics.density).toInt()

    private fun LayoutParamsGrande(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(8), 0, dp(8)) }
}
