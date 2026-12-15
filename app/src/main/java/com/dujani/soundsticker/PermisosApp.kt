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

    fun todosArchivos(context: Context): Boolean =
        Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    fun contactos(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    /** Instalar la actualización descargada (fuentes desconocidas). */
    fun instalar(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 ||
            context.packageManager.canRequestPackageInstalls()

    fun abrirInstalar(context: Context) {
        runCatchingSeguro {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    "package:${context.packageName}".toUri()
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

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
    fun abrirAutoarranque(context: Context) {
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
                return
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                /* el fabricante no expone esta pantalla */
            }
        }
        try {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri()
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            /* sin actividad de ajustes */
        }
    }

    /** Permisos que aún se pueden pedir con un diálogo del sistema. */
    fun faltantesRuntime(context: Context): Array<String> {
        val lista = mutableListOf<String>()
        // Contactos NO es permiso «básico»: se pide solo al abrir el
        // selector de destinatarios, en su función.
        if (Build.VERSION.SDK_INT >= 33) {
            if (!notificaciones(context)) lista += Manifest.permission.POST_NOTIFICATIONS
            if (!medios(context)) lista += Manifest.permission.READ_MEDIA_VIDEO
            if (Build.VERSION.SDK_INT >= 34 &&
                context.checkSelfPermission(
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                lista += Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            }
        }
        return lista.toTypedArray()
    }

    /** Abre la pantalla del sistema para conceder acceso a todos los archivos. */
    fun abrirTodosArchivos(context: Context) {
        val paquete = "package:${context.packageName}".toUri()
        val intento = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            paquete
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intento)
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                /* el fabricante no expone esta pantalla */
            }
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            /* sin actividad de ajustes */
        }
    }

    /** Pide excluir la app de la optimización de batería. */
    fun pedirBateria(context: Context) {
        val paquete = "package:${context.packageName}".toUri()
        val directo = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            paquete
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(directo)
        } catch (t: Throwable) {
            if (t.esFatal()) throw t
            try {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (t: Throwable) {
                if (t.esFatal()) throw t
                /* el fabricante no expone esta pantalla */
            }
        }
    }
}
