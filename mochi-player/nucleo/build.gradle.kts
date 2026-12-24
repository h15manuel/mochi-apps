// Núcleo: dueños del estado, reglas, base de datos y fuentes. Sin pantallas ni reproductor.
plugins {
    id("com.android.library")
    // Sin este complemento, Compose trataría los modelos de este módulo como «inestables» y redibujaría de más.
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mochi.nucleo"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 26
        // Claves incluidas: llegan de los secretos de GitHub al compilar, nunca del repo. Un solo lugar para toda la app.
        fun clave(n: String) = (System.getenv(n) ?: "").filter { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }
        buildConfigField("String", "TMDB_KEY", "\"${clave("TMDB_API_KEY")}\"")
        // ¿Es una versión de prueba? Entonces también busca versiones nuevas de prueba (se cambia en Ajustes › Actualizar).
        buildConfigField("boolean", "PRUEBA", (System.getenv("GITHUB_REF") != "refs/heads/main").toString())
        buildConfigField("String", "MAL_CLIENT_ID", "\"${clave("MAL_CLIENT_ID")}\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isReturnDefaultValues = false }
}

// DuenosTest lee el código de los tres módulos: si cambia, la prueba se vuelve a correr.
tasks.withType<Test>().configureEach {
    inputs.dir(rootProject.file("motor/src/main")).withPropertyName("motor")
    inputs.dir(rootProject.file("app/src/main")).withPropertyName("app")
}

dependencies {
    api(platform("androidx.compose:compose-bom:2026.09.00"))
    api("androidx.compose.runtime:runtime")
    api("androidx.compose.ui:ui-graphics")
    api("androidx.core:core-ktx:1.15.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    api("androidx.work:work-runtime-ktx:2.10.1") // avisos, importación y copias en segundo plano
    implementation("androidx.palette:palette:1.0.0")
    implementation("com.google.mlkit:translate:17.0.3") // sinopsis en español, traducidas en el aparato
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")   // Android trae org.json; en las pruebas de la JVM hace falta el real
}
