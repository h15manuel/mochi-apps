// Base de diseño de las Mochi Apps. En otra app: copia esta carpeta como módulo «diseno» y agrega
// implementation(project(":diseno")) a la app. Las versiones de los complementos van en el build.gradle.kts de la raíz:
// com.android.library 9.5.1 y org.jetbrains.kotlin.plugin.compose 2.4.21.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mochi.diseno"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    api(platform("androidx.compose:compose-bom:2026.09.00"))
    api("androidx.compose.ui:ui")
    api("androidx.compose.foundation:foundation")
    api("androidx.compose.material3:material3")
    api("androidx.compose.animation:animation")
    api("androidx.activity:activity-compose:1.13.0")
    testImplementation("junit:junit:4.13.2")
}
