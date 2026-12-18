package com.dujani.soundsticker

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Detección de actualizaciones contra el formato real de GitHub Releases:
 * el caso que falló en producción (instalada 2.65.3, publicado v2.65.4).
 */
@RunWith(AndroidJUnit4::class)
class ActualizacionesTest {

    private val digest = "sha256:" + "a".repeat(64)

    private fun release(
        tag: String,
        asset: String = "StickerWhatsappAndroid-${tag.removePrefix("v")}-release.apk",
        draft: Boolean = false,
        prerelease: Boolean = false,
        digestAsset: String = digest,
        size: Long = 91_385_909
    ): JSONObject = JSONObject()
        .put("tag_name", tag)
        .put("draft", draft)
        .put("prerelease", prerelease)
        .put("body", "Notas de $tag")
        .put("published_at", "2026-12-13T19:58:14Z")
        .put(
            "assets", JSONArray().put(
                JSONObject()
                    .put("name", asset)
                    .put("browser_download_url", "https://github.com/Dujani/STICKER-ANDROID-APK/releases/download/$tag/$asset")
                    .put("size", size)
                    .put("digest", digestAsset)
            )
        )

    private fun json(vararg releases: JSONObject): String =
        JSONArray().apply { releases.forEach { put(it) } }.toString()

    @Test
    fun detectaLaActualizacionPublicada() {
        val info = Actualizaciones.analizarReleases(
            json(release("v2.65.4"), release("v2.65.3")),
            "2.65.3",
            listOf("arm64-v8a")
        )
        assertNotNull(info)
        assertEquals("2.65.4", info!!.version)
        assertEquals("StickerWhatsappAndroid-2.65.4-release.apk", info.apkNombre)
        assertEquals("a".repeat(64), info.sha256)
    }

    @Test
    fun sinActualizacionSiYaEsLaUltima() {
        assertNull(
            Actualizaciones.analizarReleases(
                json(release("v2.65.4"), release("v2.65.3")),
                "2.65.4",
                listOf("arm64-v8a")
            )
        )
    }

    @Test
    fun ignoraDraftPrereleaseYSinDigest() {
        assertNull(
            Actualizaciones.analizarReleases(
                json(
                    release("v2.66.0", draft = true),
                    release("v2.65.9", prerelease = true),
                    release("v2.65.8", digestAsset = "")
                ),
                "2.65.4",
                listOf("arm64-v8a")
            )
        )
    }

    @Test
    fun eligeLaMasNuevaYElApkCompatible() {
        val multi = JSONObject()
            .put("tag_name", "v2.65.5")
            .put("draft", false)
            .put("prerelease", false)
            .put("body", "")
            .put("published_at", "2026-12-14T00:00:00Z")
            .put(
                "assets", JSONArray()
                    .put(
                        JSONObject()
                            .put("name", "app-x86_64.apk")
                            .put("browser_download_url", "https://github.com/Dujani/STICKER-ANDROID-APK/releases/download/v2.65.5/app-x86_64.apk")
                            .put("size", 1000)
                            .put("digest", digest)
                    )
                    .put(
                        JSONObject()
                            .put("name", "StickerWhatsappAndroid-2.65.5-release.apk")
                            .put("browser_download_url", "https://github.com/Dujani/STICKER-ANDROID-APK/releases/download/v2.65.5/StickerWhatsappAndroid-2.65.5-release.apk")
                            .put("size", 2000)
                            .put("digest", digest)
                    )
            )
        val info = Actualizaciones.analizarReleases(
            json(release("v2.65.4"), multi),
            "2.65.3",
            listOf("arm64-v8a")
        )
        assertNotNull(info)
        assertEquals("2.65.5", info!!.version)
        assertEquals("StickerWhatsappAndroid-2.65.5-release.apk", info.apkNombre)
    }

    @Test
    fun comparacionSemanticaDeVersiones() {
        assertTrue(Actualizaciones.compararVersiones("v2.65.4", "2.65.3")!! > 0)
        assertTrue(Actualizaciones.compararVersiones("2.65.3", "v2.65.4")!! < 0)
        assertEquals(0, Actualizaciones.compararVersiones("v2.65.4", "2.65.4"))
        assertTrue(Actualizaciones.compararVersiones("2.66.0", "2.65.99")!! > 0)
        assertNull(Actualizaciones.compararVersiones("sin-numeros", "2.65.4"))
    }

    @Test
    fun porcentajeDescargaDeCeroACien() {
        assertEquals(0, Actualizaciones.porcentajeDescarga(0, 1000))
        assertEquals(50, Actualizaciones.porcentajeDescarga(500, 1000))
        assertEquals(99, Actualizaciones.porcentajeDescarga(999, 1000))
        assertEquals(100, Actualizaciones.porcentajeDescarga(1000, 1000))
        assertEquals(100, Actualizaciones.porcentajeDescarga(1500, 1000))
        assertEquals(0, Actualizaciones.porcentajeDescarga(10, 0))
    }

    @Test
    fun entrePaginasEligeLaMasRecienteAunqueSalteNumeros() {
        val info = Actualizaciones.analizarPaginas(
            listOf(
                json(release("v2.65.133")),
                json(release("v2.65.140"), release("v2.65.132"))
            ),
            "2.65.132",
            listOf("arm64-v8a")
        )
        assertNotNull(info)
        assertEquals("2.65.140", info!!.version)
    }
}
