plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firma "casita". En GitHub Actions llega por variables de entorno; en Termux se puede usar MOCHI_KS.
val ksFile = System.getenv("MOCHI_KS") ?: rootProject.file("../firma/casita.keystore").path

android {
    namespace = "com.mochi.guide"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "com.mochi.guide"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("MOCHI_BUILD")?.toIntOrNull() ?: 0) + 100
        versionName = "0.54"
        // Claves incluidas (TMDB y MyAnimeList): llegan de los secretos de GitHub al compilar, nunca del repo.
        // Sin secreto quedan vacías y la app pide la clave como antes.
        fun clave(n: String) = (System.getenv(n) ?: "").filter { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }
        buildConfigField("String", "TMDB_KEY", "\"${clave("TMDB_API_KEY")}\"")
        buildConfigField("String", "MAL_CLIENT_ID", "\"${clave("MAL_CLIENT_ID")}\"")
        // Importar `qa-import.json` (capturas automáticas): solo en depuración y en la APK de los emuladores de GitHub
        // (la que se compila con ABIS x86 y nunca se publica). La APK de los aparatos (ARM) no lo trae.
        val qaImportar = (System.getenv("ABIS") ?: "").contains("x86")
        buildConfigField("boolean", "QA_IMPORTAR", qaImportar.toString())
        // Solo los procesadores reales (teléfono A55 de 64 bits y TV-Box de 32 bits): el traductor trae su parte nativa
        // para cada uno y con los cuatro la app pesaba 65 MB. Los emuladores de las capturas reciben su propia APK (ABIS).
        ndk { abiFilters += (System.getenv("ABIS") ?: "armeabi-v7a,arm64-v8a").split(",").map { it.trim() } }
    }
    signingConfigs {
        create("casita") {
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
            signingConfig = signingConfigs.getByName("casita")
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
    val bom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(bom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.palette:palette:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.google.mlkit:translate:17.0.3") // sinopsis en español, traducidas en el teléfono
    implementation("androidx.work:work-runtime-ktx:2.10.1") // avisos de episodios nuevos y estrenos
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8") // íconos de Ajustes (R8 deja solo los usados)
    implementation("androidx.graphics:graphics-shapes:1.0.1") // formas expresivas de los íconos de Ajustes
    implementation("androidx.compose.animation:animation")
    testImplementation("junit:junit:4.13.2")
}
