/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker

import android.Manifest
import androidx.core.net.toUri
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import java.io.File

/**
 * Permisos que necesita la app para funcionar sin recortes:
 *
 * · Notificaciones: la notificación fija del servicio en segundo plano.
 * · Vídeos: leer los vídeos elegidos con el selector del sistema.
 * · Todos los archivos: la terminal y el buscador trabajan con /sdcard.
 * · Batería: evita que Android suspenda la sesión de WhatsApp.
 *
 * Ninguno se concede en silencio: se piden con los diálogos del sistema.
 */
object PermisosApp {

    fun notificaciones(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun medios(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Acceso parcial a vídeos (Android 14+): el usuario eligió solo
     * algunos. No es el permiso completo ni su ausencia; el panel lo
     * muestra como PARCIAL y los básicos no lo vuelven a pedir.
     */
    fun mediosParcial(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 34 && !medios(context) &&
            context.checkSelfPermission(
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ) == PackageManager.PERMISSION_GRANTED

    fun todosArchivos(context: Context): Boolean =
        Environment.isExternalStorageManager()

    /**
     * Red local (Android 17, API 37): sin ACCESS_LOCAL_NETWORK el
     * sistema bloquea la LAN a toda la app, incluida la terminal
     * integrada. En Android 16 y anteriores no existe el permiso
     * y el acceso es el de siempre: se devuelve true para que el
     * panel no lo marque pendiente donde no aplica.
     */
    fun redLocal(context: Context): Boolean =
        Build.VERSION.SDK_INT < 37 ||
            context.checkSelfPermission(
                Manifest.permission.ACCESS_LOCAL_NETWORK
            ) == PackageManager.PERMISSION_GRANTED

    fun contactos(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    /** Instalar la actualización descargada (fuentes desconocidas). */
    fun instalar(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /** @return false si el sistema no expuso la pantalla (se avisa). */
    fun abrirInstalar(context: Context): Boolean =
        runCatchingSeguro {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    "package:${context.packageName}".toUri()
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)

    fun bateria(context: Context): Boolean {
        val gestor = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false
        return gestor.isIgnoringBatteryOptimizations(context.packageName)
    }

    private const val ARCHIVO_ARRANQUE = "arranque_recibido.txt"

    /** Deja constancia de que el sistema entregó BOOT_COMPLETED en este arranque. */
    fun registrarArranqueRecibido(context: Context) {
        runCatchingSeguro {
            val carpeta = WhatsAppFondo.almacen(context)
            carpeta.mkdirs()
            File(carpeta, ARCHIVO_ARRANQUE).writeText(
                "${ArranqueJob.bootId()}\n${System.currentTimeMillis()}"
            )
        }
    }

    /**
     * ¿El sistema entregó BOOT_COMPLETED en el arranque actual? Si es falso,
     * el ROM está filtrando el aviso y la app solo puede recuperarse cuando
     * el sistema se lo permite o cuando el usuario la abre.
     */
    fun autoarranqueRecibido(context: Context): Boolean {
        val texto = runCatchingSeguro {
            File(WhatsAppFondo.almacen(context), ARCHIVO_ARRANQUE).readText()
        }.getOrNull() ?: return false
        val lineas = texto.lineSequence().toList()
        val guardado = lineas.getOrNull(0).orEmpty()
        val actual = ArranqueJob.bootId()
        if (guardado.isNotEmpty() && actual.isNotEmpty()) return guardado == actual
        val sello = lineas.getOrNull(1)?.toLongOrNull() ?: return false
        return sello >= ArranqueJob.bootWall() - 60_000L
    }

    /**
     * Abre la pantalla del fabricante donde se permite el autoarranque. Si el
     * ROM no expone esa pantalla, abre la ficha de la app para que el usuario
     * llegue a «Batería» o «Inicio automático» desde ahí.
     */
    /** @return false si ninguna pantalla de ajustes se pudo abrir. */
    fun abrirAutoarranque(context: Context): Boolean {
        val candidatos = listOf(
            ComponentName(
                "com.zte.powersavemode",
                "com.zte.powersavemode.appspowersave.AppManagerActivity"
            ),
            ComponentName(
                "com.zte.powersavemode",
                "com.zte.powersavemode.appspowersave.RestrictedAppsActivity"
            )
        )
        for (componente in candidatos) {
            try {
                context.startActivity(
                    Intent().setComponent(componente)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return true
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                /* el fabricante no expone esta pantalla */
            }
        }
        return try {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri()
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            /* sin actividad de ajustes */
            false
        }
    }

    /**
     * Permisos que aún se pueden pedir con un diálogo del sistema.
     * Con acceso parcial a vídeos ya concedido no se vuelve a pedir:
     * antes READ_MEDIA_VISUAL_USER_SELECTED quedaba «faltante» aunque
     * vídeos y notificaciones estuvieran concedidos, y el botón de
     * básicos nunca llegaba a «concedidos» en algunos sistemas.
     */
    fun faltantesRuntime(context: Context): Array<String> {
        val lista = mutableListOf<String>()
        // Contactos NO es permiso «básico»: se pide solo al abrir el
        // selector de destinatarios, en su función.
        // Red local: solo existe en Android 17+; en versiones
        // anteriores ni se declara concedido ni se pide.
        if (Build.VERSION.SDK_INT >= 37 && !redLocal(context)) {
            lista += Manifest.permission.ACCESS_LOCAL_NETWORK
        }
        if (Build.VERSION.SDK_INT >= 33) {
            if (!notificaciones(context)) {
                lista += Manifest.permission.POST_NOTIFICATIONS
            }
            if (!medios(context) && !mediosParcial(context)) {
                lista += Manifest.permission.READ_MEDIA_VIDEO
                if (Build.VERSION.SDK_INT >= 34) {
                    lista +=
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                }
            }
        }
        return lista.toTypedArray()
    }

    /**
     * Abre la pantalla del sistema para conceder acceso a todos los
     * archivos. @return false si el sistema no la expuso (se avisa en
     * el panel en vez de no hacer nada al tocar).
     */
    fun abrirTodosArchivos(context: Context): Boolean {
        val paquete = "package:${context.packageName}".toUri()
        val intento = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            paquete
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intento)
            true
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                /* el fabricante no expone esta pantalla */
                false
            }
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            /* sin actividad de ajustes */
            false
        }
    }

    /**
     * Pide la exención de batería para ESTA app con el diálogo directo
     * del sistema (antes abría la lista general y había que buscar la
     * app entre todas). Si el fabricante no expone el diálogo, cae a
     * la lista general. La app se distribuye por GitHub, no por Play,
     * así que la restricción de política de Play no aplica; el permiso
     * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS va declarado en el manifiesto.
     * @return false si ninguna pantalla se pudo abrir.
     */
    fun pedirBateria(context: Context): Boolean {
        val directo = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            "package:${context.packageName}".toUri()
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(directo)
            return true
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            /* el fabricante no expone el diálogo directo */
        }
        return runCatchingSeguro {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }
}
