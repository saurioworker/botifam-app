import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Clave de firma de la versión de publicación, fuera del repositorio (D-215(6), D-217(2)).
// Sin este archivo, la versión de publicación se compila sin firmar.
val archivoFirma = file("${System.getProperty("user.home")}/botifam-publicacion/firma.properties")
val firma = Properties().apply { if (archivoFirma.exists()) archivoFirma.inputStream().use { load(it) } }

android {
    namespace = "es.botifam"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "es.botifam"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 2
        versionName = "1.0"
    }

    signingConfigs {
        if (archivoFirma.exists()) {
            create("publicacion") {
                storeFile = archivoFirma.parentFile.resolve(firma.getProperty("storeFile"))
                storePassword = firma.getProperty("storePassword")
                keyAlias = firma.getProperty("keyAlias")
                keyPassword = firma.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Optimización de AGP con R8: reducción de código y de recursos (D-228(1)).
            // Sin proguard-android.txt ni -dontoptimize; reglas propias solo si una prueba
            // demuestra que hacen falta (D-228(2)).
            optimization {
                enable = true
            }
            signingConfig = signingConfigs.findByName("publicacion")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Sin el bloque de metadatos de dependencias cifrado para Google: no se publica en Google Play.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(project(":dominio"))
    implementation(project(":datos"))
    implementation(project(":ui"))
    implementation(libs.androidx.activity.compose)
    // Idioma por app y modo claro/oscuro elegidos por el usuario en todas las versiones (D-129, D-130).
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core)
    implementation(libs.androidx.work.runtime)
}
