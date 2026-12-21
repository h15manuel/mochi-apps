// Motor: el reproductor de Mochi Player (Java), sus sitios, IPTV, cartelera y las puertas para la IA y las otras Mochi Apps.
plugins { id("com.android.library") }

android {
    namespace = "com.mochi.player"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 26
        // QA=1 suma la fuente falsa de qa/ (solo pruebas; lo que se publica nunca la trae y GitHub lo comprueba).
        val qa = System.getenv("QA") == "1"
        buildConfigField("String", "FUENTE_QA", if (qa) "\"com.mochi.player.FuentePrueba\"" else "\"\"")
    }
    if (System.getenv("QA") == "1") sourceSets["main"].java.srcDir("../qa/java")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation(project(":nucleo"))
    // Las mismas versiones que la 5.7 traía en libs/.
    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-rtsp:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")   // Android trae org.json; en las pruebas de la JVM hace falta el real
}
