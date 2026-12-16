package com.dujani.soundsticker

import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * Batería 2.65.11: 120 generaciones INDIVIDUALES con el vídeo real de
 * Dujani (Gollum, 46,03 s, HE-AAC 44,1 kHz estéreo) reutilizado
 * repetitivamente: 30×5 s, 30×10 s, 30×20 s, 30×30 s, una a una por la
 * ruta real de la app (MP4 intermedio → WebP animado 512×512 → Ogg/Opus
 * → par validado), liberando recursos entre cada una. Inicios rotados
 * cubriendo todo el vídeo, incluida la zona antes muda (>22,6 s) y el
 * final. Por sticker se registra en CSV: duraciones WebP/Ogg, RMS/pico
 * del Ogg decodificado completo frente al tramo original equivalente,
 * códec, tamaños, hash EXIF, sincronía, estado y error.
 * El vídeo se copia a /sdcard/Download/p0_gollum.mp4; no va al repo.
 */
@RunWith(AndroidJUnit4::class)
class VideoReal120Test {

    @Before fun soloArm64() = EntornoPrueba.requiereArm64()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun intermedio(): File {
        val fuente = EntornoPrueba.videoReal(context)
        // Material real de Dujani, no va al repo ni se sustituye por
        // sintético (la prueba es sobre ese HE-AAC concreto): sin el
        // archivo se omite con causa, no se declara fallo ni éxito.
        assumeTrue(
            "Requiere el vídeo real en ${fuente.absolutePath} " +
                "(no forma parte del repositorio)",
            fuente.isFile
        )
        // Nombre por ventana de 30 min: dentro de una corrida se comparte
        // el intermedio; en una corrida posterior la huella cambia y la
        // caché de packs no devuelve generaciones viejas sin regenerar.
        val ventana = System.currentTimeMillis() / (30 * 60 * 1000L)
        val destino = File(context.cacheDir, "vr120-intermedio-$ventana.mp4")
        if (!destino.isFile || destino.length() == 0L) {
            val temporal = File(context.cacheDir, "vr120-intermedio-${System.nanoTime()}.tmp.mp4")
            val resultado = StickerTranscoder.transcode(
                context, Uri.fromFile(fuente), temporal, false,
                46_100_000L, 0L, null, CropSettings.center(), null
            )
            Log.i("VideoReal120", "intermedio durUs=${resultado.durationUs} " +
                "peak=${resultado.audioPeak} bytes=${temporal.length()}")
            check(temporal.renameTo(destino)) { "no se pudo guardar el intermedio" }
        }
        return destino
    }

    private fun escenario(segundos: Int) {
        val fuenteReal = EntornoPrueba.videoReal(context)
        val intermedio = intermedio()
        // Nivel del original por ventanas de 250 ms para comparar cada Ogg
        // con su tramo equivalente del vídeo de Dujani.
        val analisis = AudioWindowAnalyzer.analyze(
            context, Uri.fromFile(fuenteReal), 0L, 46_100L)
        check(analisis.error.isEmpty()) { "análisis original: ${analisis.error}" }

        val csv = StringBuilder(
            "escenario,numero,inicio_ms,webp_esperado_ms,webp_ms,ogg_ms," +
                "rms_original_dbfs,rms_ogg_dbfs,pico_ogg,codec,tamano_webp," +
                "tamano_ogg,hash_exif,sincronia,estado,error\n"
        )
        val fallos = mutableListOf<String>()
        val pares = mutableListOf<Pair<File, File>>()
        val maxInicioMs = 46_030L - segundos * 1000L - 100L
        val inicioTotal = System.currentTimeMillis()
        // Rango opcional por argumentos de instrumentación
        // (-e vr120_desde N -e vr120_hasta M): en el clon del teléfono
        // el proceso murió a mitad de escenario sin marcar fallo, así
        // que la corrida real se hace en tandas con las mismas
        // aserciones por sticker. Sin argumentos, 1..30 como siempre.
        val argumentos = InstrumentationRegistry.getArguments()
        val desde = argumentos.getString("vr120_desde")?.toIntOrNull() ?: 1
        val hasta = argumentos.getString("vr120_hasta")?.toIntOrNull() ?: 30
        check(desde in 1..30 && hasta in desde..30) {
            "rango vr120 inválido: $desde-$hasta"
        }
        for (i in desde..hasta) {
            val t0 = System.currentTimeMillis()
            var error = ""
            var webpMs = 0L
            var oggMs = 0L
            var webpBytes = 0L
            var oggBytes = 0L
            var rmsOriginal = -120.0
            var rmsOgg = -120.0
            var picoOgg = 0
            var hashOk = false
            // Inicios rotados de 0 al máximo posible: cubre la zona antes
            // muda (>22,6 s) y el final del vídeo en cada escenario.
            val inicioMs = if (maxInicioMs <= 0) 0L else
                ((i - 1) * maxInicioMs / 29L + (i - 1) * 37L).coerceAtMost(maxInicioMs)
            try {
                val segmento = StickerPlan.Segment(
                    1, segundos, inicioMs, inicioMs + segundos * 1000L)
                val pack = StickerPackBuilder.buildAnimatedSegments(
                    context, intermedio, "vr120-${segundos}s-$i",
                    listOf(segmento), 0L, null)
                val dir = StickerPackBuilder.dir(context, pack.id)
                val webp = File(dir, pack.stickers[0].fileName)
                webpMs = SoundStickerWriter.duracionMs(webp)
                val oggTemp = File(context.cacheDir,
                    "vr120_${segundos}_${i}_${System.nanoTime()}.ogg")
                val informe = OpusEncoder.encodeReport(
                    intermedio, oggTemp, inicioMs * 1000L, webpMs * 1000L)
                check(informe.ok) { "OpusEncoder: ${informe.motivo}" }
                val sound = SoundStickerWriter.create(
                    context, webp, oggTemp, pack.id, pack.name, pack.publisher,
                    "sound_sticker_1")
                val webpEnPack = File(dir, sound.webp.name)
                val oggEnPack = File(dir, sound.ogg.name)
                sound.webp.copyTo(webpEnPack, overwrite = true)
                sound.ogg.copyTo(oggEnPack, overwrite = true)
                oggTemp.delete()
                pares.add(webpEnPack to oggEnPack)
                webpBytes = webpEnPack.length()
                oggBytes = oggEnPack.length()
                val valido = OggOpusValidator.validar(oggEnPack)
                oggMs = valido.durationMs
                hashOk = SoundStickerWriter.sha256Declarado(webpEnPack) ==
                    SoundStickerWriter.sha256Base64(oggEnPack)
                val errorPar = SoundStickerWriter.validarPar(webpEnPack, oggEnPack)
                val decodificado = AudioProbe.decodificarCompleto(oggEnPack)
                rmsOgg = decodificado.rmsDbfs
                picoOgg = decodificado.peak
                rmsOriginal = analisis.rmsDbfs(inicioMs, inicioMs + webpMs)
                // Ventanas mudas dentro del Ogg: ninguna ventana de 500 ms
                // puede caer a silencio si el original suena en todo el tramo.
                val ventanaMuda = decodificado.windowRmsDbfs.any { it < -50.0 }
                when {
                    errorPar != null -> error = errorPar
                    !hashOk -> error = "hash EXIF distinto del Ogg"
                    webpBytes > 510_976L -> error = "WebP $webpBytes > 499 KB"
                    webpMs != segundos * 1000L ->
                        error = "duración WebP $webpMs ms"
                    oggMs != webpMs ->
                        error = "audio $oggMs ms != sticker $webpMs ms"
                    !decodificado.ok -> error = "Ogg no decodifica: ${decodificado.error}"
                    rmsOgg < -40.0 -> error = "Ogg mudo rms=$rmsOgg"
                    abs(rmsOgg - rmsOriginal) > 3.0 ->
                        error = "nivel Ogg $rmsOgg vs original $rmsOriginal dBFS"
                    ventanaMuda -> error = "ventana muda dentro del Ogg"
                }
            } catch (e: Exception) {
                error = "${e.javaClass.simpleName}: ${e.message}"
            }
            val ok = error.isEmpty()
            if (!ok) fallos.add("$i: $error")
            csv.appendLine(
                "${segundos}s,$i,$inicioMs,${segundos * 1000},$webpMs,$oggMs," +
                    String.format(Locale.US, "%.1f,%.1f", rmsOriginal, rmsOgg) +
                    ",$picoOgg,audio/opus,$webpBytes,$oggBytes," +
                    "${if (hashOk) "OK" else "FALLO"}," +
                    "${if (abs(oggMs - webpMs) <= 60L) "OK" else "FALLO"}," +
                    "${if (ok) "OK" else "FALLO"},${error.replace(',', ';')}"
            )
            Log.i("VideoReal120",
                "STICKER %02d/30 %ds inicio=%d webpMs=%d oggMs=%d rmsOrig=%.1f rmsOgg=%.1f %s %dms"
                    .format(i, segundos, inicioMs, webpMs, oggMs, rmsOriginal,
                        rmsOgg, if (ok) "OK" else "FALLO $error",
                        System.currentTimeMillis() - t0))
            // CSV incremental: si el proceso muere, queda lo ya medido.
            File(context.filesDir, "vr120-${segundos}s-$desde-$hasta.csv")
                .writeText(csv.toString())
            // Liberar recursos entre generaciones: la siguiente parte de cero.
            System.gc()
        }
        for ((indice, par) in pares.withIndex()) {
            if (!par.first.isFile || !par.second.isFile) {
                fallos.add("final: falta par ${indice + 1} (borrado)")
            }
        }
        val archivoCsv = File(context.filesDir, "vr120-${segundos}s-$desde-$hasta.csv")
        archivoCsv.writeText(csv.toString())
        Log.i("VideoReal120", "ESCENARIO ${segundos}s total " +
            "${System.currentTimeMillis() - inicioTotal} ms fallos=$fallos csv=${archivoCsv.absolutePath}")
        assertTrue("Escenario ${segundos}s fallos: $fallos\n$csv", fallos.isEmpty())
    }

    @Test fun escenario30x5s() = escenario(5)
    @Test fun escenario30x10s() = escenario(10)
    @Test fun escenario30x20s() = escenario(20)
    @Test fun escenario30x30s() = escenario(30)
}
