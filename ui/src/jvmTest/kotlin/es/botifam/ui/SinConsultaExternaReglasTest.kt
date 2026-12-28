package es.botifam.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Tests de reglas de BR-101 sobre la configuración de compilación: la app no hace ninguna consulta externa (D-225), así
 * que no declara bibliotecas de Google Play ni de los servicios de Google. Lee los archivos con rutas relativas al
 * directorio de trabajo del test de Gradle (el del módulo, `ui/`), como `FuentesDePrueba`.
 */
class SinConsultaExternaReglasTest {
    /** Grupos de Maven de Google Play y de los servicios de Google. */
    private val grupos = Regex("""com\.google\.android\.(play|gms)\b""")

    /** Texto de [ruta] sin los comentarios de TOML (desde `#` hasta el final de la línea). */
    private fun tomlSinComentarios(ruta: String): String {
        val archivo = File(ruta)
        assertTrue(archivo.isFile, "No existe ${archivo.absolutePath}: el directorio de trabajo debe ser el del módulo ui/")
        return archivo.readLines().joinToString("\n") { it.substringBefore('#') }
    }

    /** Líneas de [texto] que nombran un grupo de [grupos], con su número. */
    private fun declaraciones(texto: String): List<String> =
        texto.lines().mapIndexedNotNull { i, linea -> if (grupos.containsMatchIn(linea)) "${i + 1}: ${linea.trim()}" else null }

    /** También D-225. Ni el catálogo de versiones ni el módulo de la app declaran `com.google.android.play` o `com.google.android.gms`. */
    @Test
    fun br101_laAppNoDeclaraBibliotecasDeGooglePlayNiDeServiciosDeGoogle() {
        val catalogo = declaraciones(tomlSinComentarios("../gradle/libs.versions.toml"))
        val app = declaraciones(FuentesDePrueba.leerArchivo(File("../androidApp/build.gradle.kts")))
        assertTrue(catalogo.isEmpty(), "gradle/libs.versions.toml declara Google Play o servicios de Google: $catalogo")
        assertTrue(app.isEmpty(), "androidApp/build.gradle.kts declara Google Play o servicios de Google: $app")
    }

    /**
     * También D-227(3). Escenario «Sin permiso de Internet» de F015: el manifiesto de la app no declara
     * `android.permission.INTERNET`; «Código fuente» delega la consulta en otra app. El manifiesto combinado de release,
     * con los permisos que añadan las dependencias, lo comprueba la tarea `:androidApp:comprobarDependenciasRelease`
     * (D-233(3)).
     */
    @Test
    fun br101_elManifiestoNoDeclaraElPermisoDeInternet() {
        val manifiesto = FuentesDePrueba.leerArchivo(File("../androidApp/src/main/AndroidManifest.xml")).replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        assertTrue("android.permission.INTERNET" !in manifiesto, "AndroidManifest.xml declara android.permission.INTERNET")
    }
}
