import com.android.build.api.artifact.SingleArtifact
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.w3c.dom.Element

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
        versionCode = 3
        versionName = "1.1"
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

// Lista de licencias de las dependencias de release y permiso de Internet (D-233(2)(3), BR-101).
// Compara los grupos de Maven externos de releaseRuntimeClasspath con licencias-release.txt y
// comprueba que el manifiesto combinado de release no declara android.permission.INTERNET.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        tasks.register<ComprobarDependenciasRelease>("comprobarDependenciasRelease") {
            group = "verification"
            description = "Comprueba licencias-release.txt frente a las dependencias de release y que el manifiesto " +
                "combinado de release no pide Internet (D-233, BR-101)."
            lista.set(layout.projectDirectory.file("licencias-release.txt"))
            // Mismo grafo que :androidApp:dependencies --configuration releaseRuntimeClasspath, BOM incluidos.
            grupos.set(
                variant.runtimeConfiguration.incoming.resolutionResult.rootComponent
                    .map { ComprobarDependenciasRelease.gruposExternos(it) },
            )
            manifiesto.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            resultado.set(layout.buildDirectory.file("comprobaciones/dependencias-release.txt"))
        }
    }
}

/** Comprueba la lista de licencias de release y el permiso de Internet del manifiesto combinado (D-233(2)(3), BR-101). */
@CacheableTask
abstract class ComprobarDependenciasRelease : DefaultTask() {
    /** `androidApp/licencias-release.txt` (D-233(1)). */
    @get:InputFile @get:PathSensitive(PathSensitivity.RELATIVE) abstract val lista: RegularFileProperty

    /** Grupos de Maven externos del grafo resuelto de `releaseRuntimeClasspath`. */
    @get:Input abstract val grupos: SetProperty<String>

    /** Manifiesto combinado de release (`SingleArtifact.MERGED_MANIFEST`). */
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val manifiesto: RegularFileProperty

    /** Marca de resultado, para que la tarea quede al día y se pueda guardar en la caché. */
    @get:OutputFile abstract val resultado: RegularFileProperty

    @TaskAction
    fun comprobar() {
        // Misma regla que el test de licencias (D-233(1)(5)): se ignoran las líneas en blanco y las que empiezan
        // por #; el grupo es el texto anterior al primer « = », sin espacios a los lados. El formato y los grupos
        // repetidos los valida el test, no esta tarea.
        val anotados = lista.get().asFile.readLines()
            .filterNot { it.isBlank() || it.startsWith("#") }
            .map { it.substringBefore(" = ").trim() }
            .toSortedSet()
        val reales = grupos.get().toSortedSet()
        val sinAnotar = reales - anotados
        val sobrantes = anotados - reales
        val conInternet = declaraInternet(manifiesto.get().asFile)

        val errores = buildList {
            if (sinAnotar.isNotEmpty()) add(
                "Dependencias de release sin anotar en androidApp/licencias-release.txt. Revisa su licencia y añade " +
                    "una línea «grupo = fila» (D-233(6)):\n" + sinAnotar.joinToString("\n") { "  - $it" },
            )
            if (sobrantes.isNotEmpty()) add(
                "Grupos de androidApp/licencias-release.txt que ya no son dependencias de release; quítalos de la lista:\n" +
                    sobrantes.joinToString("\n") { "  - $it" },
            )
            if (conInternet) add(
                "El manifiesto combinado de release declara android.permission.INTERNET; la app no hace consultas " +
                    "externas (BR-101, D-233(3)): ${manifiesto.get().asFile.absolutePath}",
            )
        }
        if (errores.isNotEmpty()) throw GradleException(errores.joinToString("\n"))

        resultado.get().asFile.apply {
            parentFile.mkdirs()
            writeText("${reales.size} grupos anotados; sin android.permission.INTERNET\n")
        }
    }

    /** `uses-permission` o `uses-permission-sdk-23` con `android:name="android.permission.INTERNET"` (D-233(3)). */
    private fun declaraInternet(archivo: File): Boolean {
        val android = "http://schemas.android.com/apk/res/android"
        val fabrica = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val raiz = fabrica.newDocumentBuilder().parse(archivo).documentElement
        return listOf("uses-permission", "uses-permission-sdk-23").any { etiqueta ->
            val nodos = raiz.getElementsByTagName(etiqueta)
            (0 until nodos.length).any { (nodos.item(it) as Element).getAttributeNS(android, "name") == "android.permission.INTERNET" }
        }
    }

    companion object {
        /** Grupos de los módulos de Maven del grafo resuelto, sin la raíz ni los módulos del proyecto (D-233(1)). */
        fun gruposExternos(raiz: ResolvedComponentResult): Set<String> {
            val grupos = sortedSetOf<String>()
            val vistos = mutableSetOf<ResolvedComponentResult>()
            val pendientes = ArrayDeque(listOf(raiz))
            while (pendientes.isNotEmpty()) {
                val componente = pendientes.removeFirst()
                if (!vistos.add(componente)) continue
                (componente.id as? ModuleComponentIdentifier)?.let { grupos += it.group }
                componente.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { pendientes += it.selected }
            }
            return grupos
        }
    }
}
