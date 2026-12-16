/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.util.Log

/**
 * Contrato público de packs de stickers de WhatsApp, según
 * https://github.com/WhatsApp/stickers (Android/README.md).
 *
 * No se inventan autoridades, columnas ni extras. La consulta de whitelist es
 * el único mecanismo público para comprobar si WhatsApp incorporó el pack.
 */
object WhatsAppStickerApi {

    const val ACTION_ENABLE_STICKER_PACK =
        "com.whatsapp.intent.action.ENABLE_STICKER_PACK"
    const val EXTRA_PACK_ID = "sticker_pack_id"
    const val EXTRA_PACK_AUTHORITY = "sticker_pack_authority"
    const val EXTRA_PACK_NAME = "sticker_pack_name"

    const val CONSUMER_PACKAGE = "com.whatsapp"
    const val BUSINESS_PACKAGE = "com.whatsapp.w4b"

    private const val WHITELIST_PROVIDER_SUFFIX =
        ".provider.sticker_whitelist_check"
    private const val WHITELIST_PATH = "is_whitelisted"
    private const val WHITELIST_AUTHORITY_PARAM = "authority"
    private const val WHITELIST_IDENTIFIER_PARAM = "identifier"
    private const val WHITELIST_RESULT_COLUMN = "result"

    const val WHITELIST_UNKNOWN = -1
    const val WHITELIST_NOT_ADDED = 0
    const val WHITELIST_ADDED = 1

    class Target(
        @JvmField val packageName: String,
        @JvmField val label: String,
        @JvmField val versionName: String,
        @JvmField val installed: Boolean,
        @JvmField val enabled: Boolean,
        @JvmField val addIntent: Boolean,
        @JvmField val whitelistProvider: Boolean
    )

    @JvmStatic
    fun targets(context: Context): List<Target> {
        val result = ArrayList<Target>()
        val pm = context.packageManager
        addTarget(context, pm, CONSUMER_PACKAGE, "WhatsApp Messenger", result)
        addTarget(context, pm, BUSINESS_PACKAGE, "WhatsApp Business", result)
        return result
    }

    private fun addTarget(
        context: Context,
        pm: PackageManager,
        pkg: String,
        fallbackLabel: String,
        out: MutableList<Target>
    ) {
        var installed = false
        var enabled = false
        var label = fallbackLabel
        var version = "N/D"
        try {
            val info = pm.getPackageInfo(pkg, 0)
            installed = true
            enabled = info.applicationInfo?.enabled == true
            info.applicationInfo?.let {
                label = pm.getApplicationLabel(it).toString()
            }
            info.versionName?.let { version = it }
        } catch (_: PackageManager.NameNotFoundException) {
        } catch (_: RuntimeException) {
        }
        var addIntent = false
        var whitelist = false
        if (installed) {
            try {
                val intent = Intent(ACTION_ENABLE_STICKER_PACK).setPackage(pkg)
                addIntent = pm.queryIntentActivities(intent, 0).isNotEmpty()
            } catch (_: RuntimeException) {
            }
            try {
                whitelist = pm.resolveContentProvider(
                    pkg + WHITELIST_PROVIDER_SUFFIX,
                    PackageManager.GET_META_DATA
                ) != null
            } catch (_: RuntimeException) {
            }
        }
        out.add(
            Target(pkg, label, version, installed, enabled, addIntent, whitelist)
        )
    }

    @JvmStatic
    fun buildAddIntent(packageName: String?, pack: StickerPackBuilder.Pack): Intent {
        val intent = Intent(ACTION_ENABLE_STICKER_PACK)
        if (packageName != null) intent.setPackage(packageName)
        intent.putExtra(EXTRA_PACK_ID, pack.id)
        intent.putExtra(EXTRA_PACK_AUTHORITY, StickerPackBuilder.AUTHORITY)
        intent.putExtra(EXTRA_PACK_NAME, pack.name)
        return intent
    }

    // El cursor se cierra con use {}; lint no lo ve (falso positivo B4).
    @SuppressLint("Recycle")
    @JvmStatic
    fun queryWhitelist(context: Context, packageName: String?, packId: String?): Int {
        if (packageName == null || packId == null) return WHITELIST_UNKNOWN
        try {
            val provider = context.packageManager.resolveContentProvider(
                packageName + WHITELIST_PROVIDER_SUFFIX,
                PackageManager.GET_META_DATA
            ) ?: return WHITELIST_UNKNOWN
            @Suppress("UNUSED_VARIABLE")
            val exists = provider
            val uri = Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT)
                .authority(packageName + WHITELIST_PROVIDER_SUFFIX)
                .appendPath(WHITELIST_PATH)
                .appendQueryParameter(WHITELIST_AUTHORITY_PARAM, StickerPackBuilder.AUTHORITY)
                .appendQueryParameter(WHITELIST_IDENTIFIER_PARAM, packId)
                .build()
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(WHITELIST_RESULT_COLUMN)
                    if (index < 0) return WHITELIST_UNKNOWN
                    return if (cursor.getInt(index) == 1) WHITELIST_ADDED
                    else WHITELIST_NOT_ADDED
                }
            }
        } catch (e: RuntimeException) {
            Log.w(
                "WAStickerApi",
                "whitelist $packageName id=$packId: ${e.javaClass.simpleName} ${e.message}"
            )
        }
        return WHITELIST_UNKNOWN
    }

    @JvmStatic
    fun statusLabel(value: Int): String = when (value) {
        WHITELIST_ADDED -> "AÑADIDO Y VERIFICADO"
        WHITELIST_NOT_ADDED -> "NO AÑADIDO"
        else -> "SIN VERIFICACIÓN PÚBLICA"
    }

    @JvmStatic
    fun describe(context: Context): String {
        val text = StringBuilder()
        for (target in targets(context)) {
            if (text.isNotEmpty()) text.append('\n')
            text.append(target.label).append(' ').append(target.versionName)
            if (!target.installed) {
                text.append(" · no instalado")
                continue
            }
            text.append(if (target.enabled) " · activo" else " · deshabilitado")
            text.append(if (target.addIntent) " · acepta packs" else " · no acepta packs")
            text.append(
                if (target.whitelistProvider) " · verificación disponible"
                else " · sin verificación"
            )
        }
        return text.toString()
    }
}
