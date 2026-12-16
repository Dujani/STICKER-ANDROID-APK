/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import androidx.core.content.edit
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/**
 * Idiomas admitidos por la app. El nombre nativo se muestra en el selector
 * para que cada persona reconozca su idioma aunque la interfaz esté en otro.
 */
enum class AppLanguage(val tag: String, val nativeName: String) {
    SPANISH("es", "Español"),
    ENGLISH("en", "English"),
    PORTUGUESE("pt", "Português"),
    FRENCH("fr", "Français"),
    GERMAN("de", "Deutsch"),
    ITALIAN("it", "Italiano"),
    RUSSIAN("ru", "Русский"),
    HINDI("hi", "हिन्दी"),
    ARABIC("ar", "العربية"),
    CHINESE("zh", "简体中文"),
    JAPANESE("ja", "日本語"),
    KOREAN("ko", "한국어");

    companion object {
        @JvmStatic
        fun fromTag(tag: String?): AppLanguage? =
            values().firstOrNull { it.tag.equals(tag, ignoreCase = true) }
    }
}

/**
 * Idioma de la interfaz con detección del idioma del sistema.
 *
 * - Sin preferencia guardada, o con `system`, se usa el idioma del sistema si
 *   está entre los 12 admitidos; si no, se mantiene el español.
 * - `wrap(context)` aplica el idioma al Context de cada Activity, de modo que
 *   `getString`, `stringResource` y la dirección RTL se resuelvan de verdad.
 */
object LocaleManager {

    private const val PREFS = "app_locale"
    private const val KEY_LANGUAGE = "language"
    private const val SYSTEM = "system"

    @JvmStatic
    fun savedTag(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, SYSTEM) ?: SYSTEM

    @JvmStatic
    fun isSystem(context: Context): Boolean = savedTag(context) == SYSTEM

    /** Idioma efectivo: preferencia guardada o idioma del sistema admitido. */
    @JvmStatic
    fun current(context: Context): AppLanguage {
        val tag = savedTag(context)
        if (tag != SYSTEM) {
            AppLanguage.fromTag(tag)?.let { return it }
        }
        return systemLanguage()
    }

    /**
     * Idioma real del sistema. Se lee de `Resources.getSystem()` y no de
     * `Locale.getDefault()`, porque este último ya puede estar modificado por
     * el idioma elegido en la app (por ejemplo al volver a SISTEMA).
     */
    @JvmStatic
    fun systemLanguage(): AppLanguage {
        val language = try {
            Resources.getSystem().configuration.locales[0].language
        } catch (e: Exception) {
            Locale.getDefault().language
        }
        return resolveSystem(language)
    }

    /** Resuelve una etiqueta del sistema a uno de los 12 idiomas. */
    @JvmStatic
    fun resolveSystem(languageTag: String?): AppLanguage =
        AppLanguage.fromTag(languageTag) ?: AppLanguage.SPANISH

    /** Guarda el idioma; `null` significa seguir al sistema. */
    @JvmStatic
    fun set(context: Context, language: AppLanguage?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit { putString(KEY_LANGUAGE, language?.tag ?: SYSTEM) }
    }

    /** Devuelve un Context con el idioma y la dirección (RTL) aplicados. */
    @JvmStatic
    fun wrap(base: Context): Context {
        val language = current(base)
        val locale = Locale.forLanguageTag(language.tag)
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }
}
