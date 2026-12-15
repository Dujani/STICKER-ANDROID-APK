plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.dujani.soundsticker"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dujani.soundsticker"
        minSdk = 31
        targetSdk = 36
        versionCode = 203
        versionName = "2.65.64"
        testInstrumentationRunner = "com.dujani.soundsticker.SoundStickerTestRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        getByName("debug") {
            storeFile = File(System.getProperty("user.home"), ".android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
        // Publicada: no depurable y sin ganchos de prueba accesibles
        // (BuildConfig.DEBUG=false, FLAG_DEBUGGABLE apagado). Se firma con
        // la misma clave que las versiones anteriores para que Dujani
        // actualice directamente, sin reinstalar ni perder datos; cambiar
        // de clave exigiría desinstalar. Sin minificar: mismo
        // comportamiento y mismos nombres que la build conocida.
        getByName("release") {
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    lint {
        // Falla 137 localizada: el lint de AGP 8.10 escanea las
        // plataformas del SDK y muere con For input string: "37.0"
        // porque android-37.0 declara ApiLevel=37.0. La red de
        // seguridad es tools/lint-termux.sh, que ejecuta lintDebug
        // con una vista del SDK solo con android-36 y la línea base
        // app/lint-baseline.xml (errores previos documentados; un
        // error nuevo sí rompe). assembleRelease no lo ejecuta para
        // poder publicar desde Termux sin ese rodeo.
        checkReleaseBuilds = false
        baseline = file("lint-baseline.xml")
    }

    packaging {
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf(
            "META-INF/AL2.0",
            "META-INF/LGPL2.1",
            "META-INF/LICENSE*",
            "META-INF/NOTICE*"
        )
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.navigation:navigation-compose:2.9.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")

    // Shizuku: privilegio ADB/root sin pedir root a la app. La API y el
    // proveedor entregan el binder; el puente de la terminal está en
    // ShizukuBridgeProvider.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    implementation(platform("androidx.compose:compose-bom:2026.03.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    // MIUIX: sistema de componentes real para Temas → Estilo de interfaz.
    implementation("top.yukonga.miuix.kmp:miuix:0.8.8")

    implementation("androidx.media3:media3-exoplayer:1.5.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")

    androidTestImplementation(platform("androidx.compose:compose-bom:2026.03.01"))
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
