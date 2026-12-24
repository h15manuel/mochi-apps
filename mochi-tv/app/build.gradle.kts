plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firma "casita" (la misma de siempre: así el APK se actualiza sin desinstalar).
// En GitHub Actions llega por variables de entorno; en Termux se puede usar MOCHI_KS.
val ksFile = System.getenv("MOCHI_KS") ?: rootProject.file("../firma/casita.keystore").path

android {
    namespace = "com.mochi.twitch"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "com.mochi.twitch"
        minSdk = 26
        targetSdk = 33
        versionCode = (System.getenv("MOCHI_BUILD")?.toIntOrNull() ?: 0) + 100
        versionName = "5.14"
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
    buildFeatures { compose = true }
    lint { checkReleaseBuilds = false; abortOnError = false }
}

// NOVEDADES.md va dentro del APK: así la app muestra qué trae la versión instalada.
abstract class CopiarNovedades : DefaultTask() {
    @get:InputFile abstract val origen: RegularFileProperty
    @get:OutputDirectory abstract val destino: DirectoryProperty
    @TaskAction fun copiar() { origen.get().asFile.copyTo(destino.file("novedades.md").get().asFile, overwrite = true) }
}
val novedades = tasks.register<CopiarNovedades>("copiarNovedades") { origen.set(rootProject.file("NOVEDADES.md")) }
androidComponents { onVariants { it.sources.assets?.addGeneratedSourceDirectory(novedades, CopiarNovedades::destino) } }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(bom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.15.0")
    // Solo para el J-PAKE de la vinculación con código; R8 deja únicamente esas clases.
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")   // el de Android no funciona en las pruebas del computador
}
