plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.lectorvoz"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.lectorvoz"
        minSdk = 29          // Android 10: el OnePlus 8 salió con él y terminó en Android 13
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.1"
        // El OnePlus 8 (Snapdragon 865) es arm64: solo esa arquitectura (el APK pesa la mitad).
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // La clave de firma NO está en el repositorio (es público). Si existe android/keystore/lector-voz.jks se
    // usa; si no, se firma con la clave de depuración de cada PC (sirve para instalar, no para actualizar
    // una instalación firmada con la clave oficial).
    val claveOficial = rootProject.file("keystore/lector-voz.jks")
    signingConfigs {
        if (claveOficial.exists()) create("propia") {
            storeFile = claveOficial
            storePassword = System.getenv("LECTOR_VOZ_CLAVE") ?: "lector-voz"
            keyAlias = "lector-voz"
            keyPassword = System.getenv("LECTOR_VOZ_CLAVE") ?: "lector-voz"
        }
    }
    val firma = if (claveOficial.exists()) signingConfigs.getByName("propia") else signingConfigs.getByName("debug")
    buildTypes {
        getByName("debug") { signingConfig = firma }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = firma
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    packaging {
        jniLibs { useLegacyPackaging = false }
        // Datos de criptografía poscuántica de BouncyCastle: PdfBox no los usa (3,6 MB).
        resources { excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF", "org/bouncycastle/pqc/**") }
    }
    // Diccionarios de espeak-ng de idiomas que ninguna voz del catálogo usa (~13 MB). Las voces Piper son
    // todas en español; Supertonic no usa espeak-ng.
    androidResources {
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:!CVS:!thumbs.db:!picasa.ini:!*~:" +
            "!ru_dict:!cmn_dict:!lb_dict:!yue_dict:!ar_dict:!ia_dict:!fa_dict:!da_dict:!ta_dict"
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    // Motor de voz neuronal sin conexión (Piper / Supertonic) — AAR oficial de GitHub, ver gw.sh.
    implementation(files("libs/sherpa-onnx-2.0.3.aar"))
    implementation("com.github.csukuangfj.piper-phonemize:piper-phonemize:v1.6.1")

    // Formatos de libro
    implementation("org.jsoup:jsoup:1.21.2")                       // EPUB, HTML, FB2
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")         // texto de PDF
    implementation("org.apache.commons:commons-compress:1.28.0")    // .tar.bz2 de las voces

    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-service:2.10.0")
    implementation("androidx.media:media:1.7.0")                    // MediaSession: pantalla de bloqueo y auriculares
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
}

// Copia el APK firmado a android/dist/lector-voz-<versión>.apk
val copiarApk by tasks.registering(Copy::class) {
    from(layout.buildDirectory.dir("outputs/apk/release")) { include("*.apk") }
    into(rootProject.layout.projectDirectory.dir("dist"))
    rename { "lector-voz-" + android.defaultConfig.versionName + ".apk" }
}
tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(copiarApk) }
