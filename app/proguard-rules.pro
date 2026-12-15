# Reglas R8 de la versión publicada.
# Conserva lo invocado por JNI o reflexión; el resto se minifica.

# Terminal integrada: métodos nativos JNI (nombres exactos en la .so).
-keep class com.termux.terminal.JNI { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Workers de WorkManager: se instancian por reflexión con
# (Context, WorkerParameters).
-keep class * extends androidx.work.ListenableWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Enums persistidos por nombre (valueOf) en configuración e historial.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Componentes del manifiesto y Application.
-keep class com.dujani.soundsticker.SoundStickerApplication { *; }

# Trazas legibles en informes de diagnóstico (sin nombres de clase
# ofuscados en el mensaje: se conserva fuente y línea).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
