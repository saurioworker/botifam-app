import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Interfaz común con Compose Multiplatform (ADR-006). Accede a los datos solo a través del dominio.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    android {
        namespace = "es.botifam.ui"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        androidResources { enable = true }
    }
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":dominio"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.backhandler)
            implementation(libs.compose.material3)
            implementation(libs.compose.components.resources)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.lifecycle.runtime.compose)
            implementation(libs.navigation.compose)
        }
        // WindowCompat para el color de los iconos de las barras en las hojas (SV-7, D-209(3)(4)).
        androidMain.dependencies {
            implementation(libs.androidx.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

// Archivos que los tests de :ui leen como texto (FuentesDePrueba y lecturas con File): se declaran como
// entradas para que :ui:jvmTest se vuelva a ejecutar cuando solo cambian ellos (issue #65). Las fuentes del
// propio módulo también, porque un cambio solo de comentarios no cambia lo compilado y src/androidMain no
// entra en la compilación JVM. Al añadir una lectura nueva en un test, añade aquí su archivo o carpeta.
// La lista de licencias de release puede no existir (D-233(5)).
tasks.named<Test>("jvmTest") {
    inputs.files(
        layout.projectDirectory.file("../androidApp/licencias-release.txt"),
        layout.projectDirectory.file("../androidApp/build.gradle.kts"),
        layout.projectDirectory.file("../androidApp/src/main/AndroidManifest.xml"),
        layout.projectDirectory.file("../androidApp/src/main/kotlin/es/botifam/avisos/AlarmaActivity.kt"),
        layout.projectDirectory.file("../androidApp/src/main/kotlin/es/botifam/avisos/AlarmaToma.kt"),
        layout.projectDirectory.file("../gradle/libs.versions.toml"),
        layout.projectDirectory.file("../LICENSE"),
    ).withPropertyName("archivosLeidosFueraDelModulo").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(
        layout.projectDirectory.dir("src/commonMain"),
        layout.projectDirectory.dir("src/androidMain"),
    ).withPropertyName("fuentesLeidasComoTexto").withPathSensitivity(PathSensitivity.RELATIVE)
}

// Textos en recursos de Compose (español), no en el código.
compose.resources {
    packageOfResClass = "es.botifam.ui.recursos"
    publicResClass = false
}
