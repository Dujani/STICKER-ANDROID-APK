import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.dujani.soundsticker"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.dujani.soundsticker"
        minSdk = 31
        // Android 17 (API 37): cambios de comportamiento revisados
        // y adaptados en docs/ANDROID-17.md (red local, audio en
        // segundo plano, pantallas grandes, CT/ECH por defecto).
        // compileSdk sigue en 37.1 y minSdk en 31: en Android 16
        // (RedMagic 10 Pro) no se pierde nada.
        targetSdk = 37
        versionCode = 283
        versionName = "2.65.144"
        testInstrumentationRunner = "com.dujani.soundsticker.SoundStickerTestRunner"
        // Timeout por prueba instrumentada (residual 138): un cuelgue
        // falla esa prueba a los 120 s en vez de colgar toda la suite.
        testInstrumentationRunnerArguments["timeout_msec"] = "120000"
        // Cada prueba en su proceso: un crash no detiene la suite.
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        // Etiqueta visible por variante: debug/release conservan
        // @string/app_name; la variante pruebas se distingue.
        manifestPlaceholders["appLabel"] = "@string/app_name"
        manifestPlaceholders["appLinkHost"] = "dujani.github.io"
        manifestPlaceholders["stickerScheme"] = "stickerapp"
    }

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
    }

    // La variante pruebas comparte las librerías sonda de debug
    // (libexecprobe/libprober) para las pruebas nativas en el clon;
    // release no las incluye.
    sourceSets {
        create("pruebas") {
            jniLibs.srcDir("src/debug/jniLibs")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Firma: desde la 2.65.130 se firma con la clave nueva del
    // propietario (~/claves/dujani-apps.jks, alias dujani), por
    // decisión expresa suya aunque no actualice encima de las
    // versiones firmadas con la clave anterior. Las contraseñas se
    // leen de ~/claves/firma.properties, fuera del repositorio y
    // nunca se imprimen ni se confirman. Si esa clave no existe se
    // usa el archivo histórico ~/.android/firma-soundsticker.properties.
    // En CI (emulador de GitHub Actions) no existe la firma local ni
    // debe existir: con -PciSinFirmaPublicada el debug se firma con
    // la clave debug estándar solo para pruebas instrumentadas en
    // emulador. Sin esa propiedad el comportamiento es el de
    // siempre: sin archivo de firma, la compilación se detiene.
    val ciSinFirmaPublicada =
        project.findProperty("ciSinFirmaPublicada") != null &&
            (project.findProperty("ciSinFirmaPublicada") as String?)
                ?.lowercase() != "false"
    val hogar = System.getProperty("user.home")
    val claveNueva = File(hogar, "claves/dujani-apps.jks")
    val propsClaveNueva = File(hogar, "claves/firma.properties")
    val propsFirma = File(hogar, ".android/firma-soundsticker.properties")
    val usarClaveNueva = claveNueva.isFile && propsClaveNueva.isFile
    val hayFirmaPublicada = usarClaveNueva || propsFirma.isFile
    if (!hayFirmaPublicada && !ciSinFirmaPublicada) {
        throw GradleException(
            "Falta la firma local fuera del repositorio " +
                "(~/claves/dujani-apps.jks y ~/claves/firma.properties). " +
                "Restaura la copia de seguridad de la firma " +
                "antes de compilar la versión publicada."
        )
    }
    signingConfigs {
        if (hayFirmaPublicada) {
            create("publicada") {
                if (usarClaveNueva) {
                    val props = Properties()
                    propsClaveNueva.inputStream().use { props.load(it) }
                    storeFile = claveNueva
                    storePassword = props.getProperty("storePassword")
                    keyAlias = "dujani"
                    keyPassword = props.getProperty("keyPassword")
                } else {
                    val props = Properties()
                    propsFirma.inputStream().use { props.load(it) }
                    storeFile = File(props.getProperty("storeFile"))
                    storePassword = props.getProperty("storePassword")
                    keyAlias = props.getProperty("keyAlias")
                    keyPassword = props.getProperty("keyPassword")
                }
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (hayFirmaPublicada) {
                signingConfig = signingConfigs.getByName("publicada")
            }
        }
        // Clon aislado para pruebas instrumentadas en un dispositivo
        // real sin tocar la app instalada: paquete propio
        // (com.dujani.soundsticker.pruebas), datos propios y etiqueta
        // distinta. clearPackageData del orquestador solo borra los
        // datos del clon. Nunca se publica: no es una release.
        create("pruebas") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".pruebas"
            versionNameSuffix = "-pruebas"
            manifestPlaceholders["appLabel"] = "LABORATORIO PRUEBAS"
            // El clon no intercepta enlaces de la app real.
            manifestPlaceholders["appLinkHost"] = "pruebas.invalid"
            manifestPlaceholders["stickerScheme"] = "stickerapp-pruebas"
            matchingFallbacks += listOf("debug")
        }
        // Publicada: no depurable y sin ganchos de prueba accesibles
        // (BuildConfig.DEBUG=false, FLAG_DEBUGGABLE apagado). Desde la
        // 2.65.130 se firma con la clave nueva del propietario: no
        // actualiza encima de la clave anterior y exige reinstalar.
        // Minificada con R8 (reglas en proguard-rules.pro).
        getByName("release") {
            if (hayFirmaPublicada) {
                signingConfig = signingConfigs.getByName("publicada")
            }
            isDebuggable = false
            // Minificación y reducción de recursos activadas: el APK
            // publicado ya no expone nombres ni código muerto. Las
            // reglas de app/proguard-rules.pro conservan lo que se
            // invoca por JNI/reflexión (terminal, workers, enums).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    lint {
        // El lint de AGP escanea las plataformas del SDK y muere con
        // For input string: "37.0" porque android-37.0 declara
        // ApiLevel=37.0. La red de seguridad es tools/lint-termux.sh,
        // que ejecuta lint con una vista del SDK solo con android-37.1.
        // Sin línea base: la deuda anterior quedó corregida y cualquier
        // aviso nuevo se ve en el informe. assembleRelease no lo
        // ejecuta para poder publicar desde Termux sin ese rodeo.
        checkReleaseBuilds = false
    }

    // El idioma se cambia dentro de la app (LocaleManager) y la
    // distribución es APK directo, no bundle de Play: sin división por
    // idioma, todos los idiomas viajan siempre en el APK
    // (AppBundleLocaleChanges).
    bundle {
        language {
            enableSplit = false
        }
    }

    packaging {
        jniLibs.useLegacyPackaging = true
        // Filament solo arm64-v8a (la app es ARM64): fuera x86/x86_64/v7a.
        jniLibs.excludes += setOf(
            "lib/x86/libfilament*.so", "lib/x86/libgltfio*.so",
            "lib/x86_64/libfilament*.so", "lib/x86_64/libgltfio*.so",
            "lib/armeabi-v7a/libfilament*.so", "lib/armeabi-v7a/libgltfio*.so"
        )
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
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")

    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    // MIUIX: sistema de componentes real para Temas → Estilo de interfaz.
    implementation("top.yukonga.miuix.kmp:miuix:0.8.8")

    // Motor 3D real SceneView + Filament (Apache-2.0), integrado
    // fisicamente en la APK (nativas arm64 + materiales): atomo de
    // cabecera de la interfaz original, con respaldo 2D.
    implementation("io.github.sceneview:sceneview:4.81.0")

    implementation("androidx.media3:media3-exoplayer:1.11.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")

    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestUtil("androidx.test:orchestrator:1.6.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    "pruebasImplementation"("androidx.compose.ui:ui-test-manifest")
}
// La suite instrumentada también debe poder correr contra el clon
// (connectedPruebasAndroidTest) sin cambiar el build type de prueba
// por defecto (debug), que es el que usa el workflow de CI.
androidComponents {
    beforeVariants(selector().withBuildType("pruebas")) { variante ->
        variante.enableAndroidTest = true
    }
}
