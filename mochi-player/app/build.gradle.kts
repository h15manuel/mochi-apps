plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firma «mochi». En GitHub Actions llega por variables de entorno; en Termux se puede usar MOCHI_KS.
val ksFile = System.getenv("MOCHI_KS") ?: rootProject.file("firma/mochi.keystore").path

android {
    namespace = "com.mochi.guide"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "com.mochi.player" // se instala encima de Mochi Player 5.7
        minSdk = 26
        targetSdk = 34
        versionCode = 60
        versionName = "6.0"
        // Importar `qa-import.json` (capturas automáticas): solo en depuración y en la APK de los emuladores de GitHub
        // (la que se compila con ABIS x86 y nunca se publica). La APK de los aparatos (ARM) no lo trae.
        val qaImportar = (System.getenv("ABIS") ?: "").contains("x86")
        buildConfigField("boolean", "QA_IMPORTAR", qaImportar.toString())
        // Solo los procesadores reales (teléfono A55 de 64 bits y TV-Box de 32 bits): el traductor trae su parte nativa
        // para cada uno y con los cuatro la app pesaba 65 MB. Los emuladores de las capturas reciben su propia APK (ABIS).
        ndk { abiFilters += (System.getenv("ABIS") ?: "armeabi-v7a,arm64-v8a").split(",").map { it.trim() } }
    }
    signingConfigs {
        create("mochi") {
            storeFile = file(ksFile)
            storePassword = System.getenv("MOCHI_KS_PASS") ?: ""
            keyAlias = System.getenv("MOCHI_KEY_ALIAS") ?: ""
            keyPassword = System.getenv("MOCHI_KEY_PASS") ?: ""
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("mochi")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    lint { checkReleaseBuilds = false; abortOnError = false }
}

dependencies {
    implementation(project(":nucleo"))
    implementation(project(":motor"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8") // íconos de Ajustes (R8 deja solo los usados)
    implementation("androidx.graphics:graphics-shapes:1.0.1") // formas expresivas de los íconos de Ajustes
    implementation("androidx.compose.animation:animation")
    testImplementation("junit:junit:4.13.2")
}
