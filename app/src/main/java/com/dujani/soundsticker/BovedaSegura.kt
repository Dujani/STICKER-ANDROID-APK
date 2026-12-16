/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Bóveda criptográfica (fase 4): AES-256-GCM con etiqueta de 128 bits e IV
 * único por cifrado, clave en Android Keystore (nunca sale del almacén del
 * sistema). Solo se guarda el texto cifrado; el secreto se descifra solo en
 * memoria en el momento de usarlo y se borra el arreglo después. Persiste
 * entre actualizaciones con el mismo appId y la misma firma. Si la clave se
 * invalida (p. ej. cambio de bloqueo), el cifrado NO se borra: se informa y
 * se pide reconfigurar, conservando la evidencia.
 */
object BovedaSegura {

    const val ALIAS = "soundsticker_boveda_v1"
    private const val TRANSFORMACION = "AES/GCM/NoPadding"
    private const val ETIQUETA_BITS = 128
    private const val IV_BYTES = 12

    data class Cifrado(val ivBase64: String, val datosBase64: String)

    enum class EstadoBoveda { SIN_CLAVE, LISTA, CLAVE_INVALIDADA, ERROR }

    // -- Núcleo puro (probable en JVM con clave generada) ------------------

    fun cifrarConClave(clave: SecretKey, plano: ByteArray): Cifrado {
        val cipher = Cipher.getInstance(TRANSFORMACION)
        cipher.init(Cipher.ENCRYPT_MODE, clave)
        val iv = cipher.iv
        require(iv != null && iv.size == IV_BYTES) { "IV no válido" }
        val datos = cipher.doFinal(plano)
        return Cifrado(
            Base64.getEncoder().encodeToString(iv),
            Base64.getEncoder().encodeToString(datos)
        )
    }

    /** Devuelve null si el cifrado fue manipulado (falla la etiqueta GCM). */
    fun descifrarConClave(clave: SecretKey, cifrado: Cifrado): ByteArray? =
        runCatchingSeguro {
            val cipher = Cipher.getInstance(TRANSFORMACION)
            cipher.init(
                Cipher.DECRYPT_MODE, clave,
                GCMParameterSpec(
                    ETIQUETA_BITS,
                    Base64.getDecoder().decode(cifrado.ivBase64)
                )
            )
            cipher.doFinal(Base64.getDecoder().decode(cifrado.datosBase64))
        }.getOrNull()

    // -- Android Keystore ---------------------------------------------------

    fun estado(): EstadoBoveda = runCatchingSeguro {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(ALIAS)) {
            EstadoBoveda.SIN_CLAVE
        } else {
            // Probar la clave sin tocar ningún secreto guardado.
            val clave = ks.getKey(ALIAS, null) as? SecretKey
                ?: return EstadoBoveda.ERROR
            val prueba = cifrarConClave(clave, byteArrayOf(1))
            if (descifrarConClave(clave, prueba) != null) {
                EstadoBoveda.LISTA
            } else EstadoBoveda.ERROR
        }
    }.getOrElse { t ->
        if (t is KeyPermanentlyInvalidatedException) {
            EstadoBoveda.CLAVE_INVALIDADA
        } else EstadoBoveda.ERROR
    }

    private fun claveOCrear(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generador = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .setUnlockedDeviceRequired(false)
            .build()
        generador.init(spec)
        return generador.generateKey()
    }

    fun cifrar(plano: ByteArray): Cifrado = cifrarConClave(claveOCrear(), plano)

    /**
     * Descifra solo para el uso inmediato. Null = manipulación o clave
     * invalidada; el llamador debe alertar sin secretos y no borrar nada.
     */
    fun descifrar(cifrado: Cifrado): ByteArray? = runCatchingSeguro {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val clave = ks.getKey(ALIAS, null) as? SecretKey ?: return null
        descifrarConClave(clave, cifrado)
    }.getOrNull()

    /** Elimina la clave (solo al desvincular/eliminar por decisión del usuario). */
    fun eliminarClave() {
        runCatchingSeguro {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
        }
    }

    fun descripcion(context: Context): String = when (estado()) {
        EstadoBoveda.SIN_CLAVE ->
            "Bóveda no creada todavía. Se creará al guardar la configuración " +
                "validada (AES-256-GCM + Android Keystore)."
        EstadoBoveda.LISTA ->
            "Bóveda lista: AES-256-GCM, etiqueta de 128 bits, IV único por " +
                "cifrado, clave en Android Keystore. Solo se guarda texto " +
                "cifrado; persiste entre actualizaciones."
        EstadoBoveda.CLAVE_INVALIDADA ->
            "La clave de la bóveda fue invalidada por el sistema. El texto " +
                "cifrado se conserva (no se borró); hay que reconfigurar."
        EstadoBoveda.ERROR ->
            "Error comprobando la bóveda; no se afirma que funcione."
    }
}
