package es.botifam.ui.acerca

import es.botifam.ui.FuentesDePrueba
import java.io.File
import java.security.MessageDigest
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Tests de reglas de «Acerca de BotiFam» (F015, D-227): filas de licencias, títulos de las hojas, textos de licencia
 * incluidos, dirección y copyright, aviso sin navegador, cobertura de las dependencias de release, textos en los 8
 * idiomas y uso en la pantalla. Leen los archivos con rutas relativas al directorio de trabajo del test de Gradle (el del
 * módulo, `ui/`), como `RecursosReglasTest` y [FuentesDePrueba]. Lo propio de Android (abrir el navegador, TalkBack,
 * ajuste de línea, fondo) se comprueba en el móvil (plan.md, lista manual).
 */
class PantallaAcercaDeReglasTest {
    private val recursos = File("src/commonMain/composeResources")
    private val idiomas = listOf("values", "values-ca", "values-de", "values-en", "values-eu", "values-fr", "values-gl", "values-pt")

    private val inter = "Inter"
    private val compose = "Jetpack Compose, Compose Multiplatform, AndroidX"
    private val kotlin = "Kotlin, kotlinx (coroutines, datetime, serialization)"
    private val sqldelight = "SQLDelight"
    private val guava = "Guava ListenableFuture, JetBrains Annotations, JSpecify"
    private val ofl = "SIL Open Font License 1.1"
    private val apache = "Apache License 2.0"

    // --- 1. Filas de terceros ---

    /** También D-227(7). Escenario «Licencias de terceros completas» de F015: las cinco filas, en orden, con nombre y licencia exactos. */
    @Test
    fun f015_lasLicenciasDeTercerosSonLasCincoFilasEnOrden() {
        assertEquals(
            listOf(inter to ofl, compose to apache, kotlin to apache, sqldelight to apache, guava to apache),
            COMPONENTES.map { it.nombre to it.licencia },
        )
    }

    // --- 2. Texto de cada fila ---

    /** Escenario «Licencia de Inter» de F015: la fila de Inter abre el texto de la OFL. */
    @Test
    fun f015_laFilaDeInterAbreElTextoDeLaOfl() {
        assertEquals(TEXTO_OFL, COMPONENTES.single { it.nombre == inter }.texto)
    }

    /** También D-227(5). Escenario «Licencias de terceros completas» de F015: las cuatro filas de Apache abren el mismo texto de Apache 2.0. */
    @Test
    fun f015_lasFilasDeApacheAbrenElMismoTextoDeApache() {
        val filas = COMPONENTES.filter { it.licencia == apache }
        assertEquals(4, filas.size, "filas con $apache")
        filas.forEach { assertEquals(TEXTO_APACHE_2_0, it.texto, it.nombre) }
    }

    /** F015: «Cada fila de terceros abre el texto completo de su licencia»; ninguna queda sin texto ni apunta a un archivo inexistente. */
    @Test
    fun f015_ningunaFilaDeTercerosQuedaSinTexto() {
        for (c in COMPONENTES) {
            assertFalse(c.texto.isBlank(), "${c.nombre} sin texto")
            assertTrue(File(recursos, c.texto).isFile, "${c.nombre}: no existe ${File(recursos, c.texto).absolutePath}")
        }
    }

    // --- 3. Títulos de las hojas ---

    /** Escenarios «Licencia de Inter» y «Licencias de terceros completas» de F015 (D-227(7)): cada hoja de terceros se titula «nombre · licencia». */
    @Test
    fun f015_cadaHojaDeTercerosSeTitulaNombrePuntoLicencia() {
        for (c in COMPONENTES) assertEquals("${c.nombre} · ${c.licencia}", tituloHoja(c))
        assertEquals("Inter · SIL Open Font License 1.1", tituloHoja(COMPONENTES.single { it.nombre == inter }))
        assertEquals("SQLDelight · Apache License 2.0", tituloHoja(COMPONENTES.single { it.nombre == sqldelight }))
    }

    /** También D-227(3). Escenario «Texto completo de la GPLv3 sin conexión» de F015: la hoja de BotiFam se titula «BotiFam · GNU General Public License v3». */
    @Test
    fun f015_laHojaDeLaLicenciaDeBotifamSeTitulaConLaGplv3() {
        assertEquals("BotiFam · GNU General Public License v3", tituloHoja(LICENCIA_BOTIFAM))
    }

    /** También D-227(3). Escenario «Texto completo de la GPLv3 sin conexión» de F015: «Texto de la licencia» abre el texto de la GPLv3. */
    @Test
    fun f015_laLicenciaDeBotifamAbreElTextoDeLaGplv3() {
        assertEquals(TEXTO_GPL_3_0, LICENCIA_BOTIFAM.texto)
    }

    // --- 4. Recursos de licencia íntegros ---

    /** También D-227(3)(6). Escenario «Texto completo de la GPLv3 sin conexión» de F015: el texto incluido es el `LICENSE` raíz, byte a byte, el oficial. */
    @Test
    fun f015_elTextoDeLaGplv3IncluidoEsElOficialIntegro() {
        val incluido = archivo(TEXTO_GPL_3_0).readBytes()
        val raiz = File("../LICENSE")
        assertTrue(raiz.isFile, "No existe ${raiz.absolutePath}")
        assertTrue(incluido.contentEquals(raiz.readBytes()), "licencia_gpl_3_0.txt no es idéntico a LICENSE")
        assertEquals("3972dc9744f6499f0f9b2dbf76696f2ae7ad8af9b23dde66d6af86c9dfb36986", sha256(incluido))
    }

    /** También D-227(5)(6). Escenario «Licencias de terceros completas» de F015: el texto de Apache 2.0 incluido es el oficial íntegro, con el apéndice. */
    @Test
    fun f015_elTextoDeApacheIncluidoEsElOficialIntegro() {
        assertEquals("cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30", sha256(archivo(TEXTO_APACHE_2_0).readBytes()))
    }

    /** Escenario «Licencia de Inter» de F015: el texto de la OFL sigue incluido. */
    @Test
    fun f015_elTextoDeLaOflEstaIncluido() {
        assertTrue(archivo(TEXTO_OFL).readText().contains("SIL OPEN FONT LICENSE Version 1.1"), "licencia_inter.txt no es la OFL 1.1")
    }

    // --- 5. Dirección y copyright ---

    /** También D-227(7). Escenario «Abrir el código fuente» de F015: la dirección del código fuente. */
    @Test
    fun f015_laDireccionDelCodigoFuenteEsLaDelRepositorioPublico() {
        assertEquals("https://github.com/saurioworker/botifam-app", DIRECCION_CODIGO_FUENTE)
    }

    /** Escenario «Código fuente sin navegador» de F015 (D-227(3)): la dirección visible es la que se abre, sin «https://». */
    @Test
    fun f015_laDireccionVisibleEsLaAbiertaSinEsquema() {
        assertEquals("github.com/saurioworker/botifam-app", DIRECCION_CODIGO_FUENTE_VISIBLE)
        assertEquals(DIRECCION_CODIGO_FUENTE.removePrefix("https://"), DIRECCION_CODIGO_FUENTE_VISIBLE)
    }

    /** También D-223, D-227(7). Escenario «Licencia de BotiFam» de F015: el copyright, igual en los 8 idiomas. */
    @Test
    fun f015_elCopyrightEsElDeSaurioworker() {
        assertEquals("Copyright © 2026 saurioworker", COPYRIGHT_BOTIFAM)
    }

    // --- 6. Sin navegador ---

    /** Implementación falsa de [Enlaces]: anota las direcciones pedidas y responde con [respuesta]. */
    private class EnlacesFalsos(private val respuesta: () -> Boolean) : Enlaces {
        val pedidas = mutableListOf<String>()
        override fun abrir(direccion: String): Boolean { pedidas += direccion; return respuesta() }
    }

    /** También BR-101. Escenario «Abrir el código fuente» de F015 (D-227(3)(4)): se pide a otra app abrir la dirección del código fuente; si la abre, no hay aviso. */
    @Test
    fun f015_conNavegadorSeAbreLaDireccionYNoHayAviso() {
        val enlaces = EnlacesFalsos { true }
        assertFalse(avisoSinAppTrasPulsar(enlaces, avisoVisible = false))
        assertEquals(listOf(DIRECCION_CODIGO_FUENTE), enlaces.pedidas)
    }

    /** Escenario «Código fuente sin navegador» de F015 (D-227(4)): si ninguna app abre el enlace, se muestra el aviso. */
    @Test
    fun f015_sinAppParaAbrirElEnlaceSeMuestraElAviso() {
        val enlaces = EnlacesFalsos { false }
        assertTrue(avisoSinAppTrasPulsar(enlaces, avisoVisible = false))
        assertEquals(listOf(DIRECCION_CODIGO_FUENTE), enlaces.pedidas)
    }

    /** Escenario «Código fuente sin navegador» de F015 (D-227(4)): la app no falla aunque abrir el enlace lance; se muestra el aviso. */
    @Test
    fun f015_siAbrirElEnlaceLanzaLaAppNoFallaYMuestraElAviso() {
        val enlaces = EnlacesFalsos { throw IllegalStateException("sin actividad") }
        assertTrue(avisoSinAppTrasPulsar(enlaces, avisoVisible = false))
        assertEquals(listOf(DIRECCION_CODIGO_FUENTE), enlaces.pedidas)
    }

    /** Escenario «El mensaje sin navegador se mantiene» de F015 (D-227(4)): si el aviso ya estaba visible, sigue visible aunque ahora se abra. */
    @Test
    fun f015_elAvisoVisibleSeMantieneAunqueAhoraSeAbra() {
        val enlaces = EnlacesFalsos { true }
        assertTrue(avisoSinAppTrasPulsar(enlaces, avisoVisible = true))
        assertEquals(listOf(DIRECCION_CODIGO_FUENTE), enlaces.pedidas)
    }

    // --- 7. Cobertura de las dependencias de release ---

    /**
     * Grupos de Maven de `:androidApp:dependencies --configuration releaseRuntimeClasspath` del 2026-12-25 y la fila que
     * los cubre (F015: Room y WorkManager son AndroidX). La lista es fija: una dependencia nueva se revisa a mano al
     * cerrar el ciclo (plan.md, punto 9 de la lista manual).
     */
    private val gruposRelease = mapOf(
        "androidx.activity" to compose, "androidx.annotation" to compose, "androidx.appcompat" to compose,
        "androidx.arch.core" to compose, "androidx.autofill" to compose, "androidx.collection" to compose,
        "androidx.compose.animation" to compose, "androidx.compose.foundation" to compose, "androidx.compose.material" to compose,
        "androidx.compose.material3" to compose, "androidx.compose.runtime" to compose, "androidx.compose.ui" to compose,
        "androidx.concurrent" to compose, "androidx.core" to compose, "androidx.cursoradapter" to compose,
        "androidx.customview" to compose, "androidx.drawerlayout" to compose, "androidx.emoji2" to compose,
        "androidx.fragment" to compose, "androidx.graphics" to compose, "androidx.interpolator" to compose,
        "androidx.lifecycle" to compose, "androidx.loader" to compose, "androidx.navigation" to compose,
        "androidx.navigationevent" to compose, "androidx.profileinstaller" to compose, "androidx.resourceinspection" to compose,
        "androidx.room" to compose, "androidx.savedstate" to compose, "androidx.sqlite" to compose, "androidx.startup" to compose,
        "androidx.tracing" to compose, "androidx.vectordrawable" to compose, "androidx.versionedparcelable" to compose,
        "androidx.viewpager" to compose, "androidx.window" to compose, "androidx.work" to compose,
        "org.jetbrains.androidx.lifecycle" to compose, "org.jetbrains.androidx.navigation" to compose,
        "org.jetbrains.androidx.navigationevent" to compose, "org.jetbrains.androidx.savedstate" to compose,
        "org.jetbrains.compose.animation" to compose, "org.jetbrains.compose.annotation-internal" to compose,
        "org.jetbrains.compose.collection-internal" to compose, "org.jetbrains.compose.components" to compose,
        "org.jetbrains.compose.foundation" to compose, "org.jetbrains.compose.material" to compose,
        "org.jetbrains.compose.material3" to compose, "org.jetbrains.compose.runtime" to compose, "org.jetbrains.compose.ui" to compose,
        "org.jetbrains.kotlin" to kotlin, "org.jetbrains.kotlinx" to kotlin,
        "app.cash.sqldelight" to sqldelight,
        "com.google.guava" to guava, "org.jetbrains" to guava, "org.jspecify" to guava,
    )

    /** También D-227(5). Escenario «Licencias de terceros completas» de F015: cada grupo de release tiene su fila en la lista, con Apache License 2.0. */
    @Test
    fun f015_cadaDependenciaDeReleaseTieneSuFilaConSuLicencia() {
        val filas = COMPONENTES.associate { it.nombre to it.licencia }
        val sinFila = gruposRelease.filter { (_, fila) -> fila !in filas }.map { (g, fila) -> "$g → «$fila»" }
        assertTrue(sinFila.isEmpty(), "Grupos de release sin fila en COMPONENTES:\n" + sinFila.joinToString("\n"))
        gruposRelease.forEach { (g, fila) -> assertEquals(apache, filas.getValue(fila), "licencia de $g") }
    }

    // --- 9. Textos en los 8 idiomas ---

    /** Textos en español, exactos de F015 y D-227 (plan.md, «Textos»). */
    private val textosEs = mapOf(
        "acerca_aviso" to "BotiFam ayuda a recordar y registrar; no es un producto sanitario ni sustituye las indicaciones de tu médico o farmacéutico.",
        "acerca_licencia_titulo" to "Licencia",
        "acerca_licencia" to "BotiFam es software libre: puedes usarlo, estudiarlo, modificarlo y compartirlo según la Licencia Pública General de GNU, versión 3 o posterior (GPLv3). Se ofrece sin ninguna garantía.",
        "acerca_licencia_texto" to "Texto de la licencia",
        "acerca_licencia_texto_detalle" to "GNU General Public License v3, en inglés",
        "acerca_codigo_fuente" to "Código fuente",
        "acerca_abrir_navegador" to "Abrir en el navegador",
        "acerca_sin_app_enlaces" to "No hay ninguna app para abrir enlaces.",
    )

    /** También D-227(2)(3)(4). Escenarios «Aviso de que no es un producto sanitario» y «Licencia de BotiFam» de F015: los textos en español. */
    @Test
    fun f015_losTextosEnEspanolSonLosDeLaEspecificacion() {
        val cadenas = cadenas("values")
        textosEs.forEach { (clave, texto) -> assertEquals(texto, cadenas[clave], "values/$clave") }
    }

    /** También D-129, D-227(6), UX-31. Escenario «Textos traducidos» de F015: las 8 claves existen y no están vacías en los 8 idiomas. */
    @Test
    fun f015_losTextosDeAcercaDeEstanEnLosOchoIdiomas() {
        val faltan = idiomas.flatMap { idioma ->
            val cadenas = cadenas(idioma)
            textosEs.keys.filter { cadenas[it].isNullOrBlank() }.map { "$idioma/$it" }
        }
        assertTrue(faltan.isEmpty(), "Textos que faltan o están vacíos:\n" + faltan.joinToString("\n"))
    }

    /**
     * También D-129, UX-31. Escenario «Textos traducidos» de F015: fuera de `values`, ningún texto nuevo es la copia del
     * español. Se excluye `acerca_licencia_texto_detalle`, cuyo nombre de licencia es igual en todos (D-227(7)) y cuyo
     * «, en inglés» coincide en gallego.
     */
    @Test
    fun f015_losTextosDeAcercaDeNoSonCopiaDelEspanol() {
        val copias = idiomas.drop(1).flatMap { idioma ->
            val cadenas = cadenas(idioma)
            textosEs.filterKeys { it != "acerca_licencia_texto_detalle" }
                .filter { (clave, es) -> cadenas[clave] == es }.map { (clave, _) -> "$idioma/$clave" }
        }
        assertTrue(copias.isEmpty(), "Textos sin traducir (iguales al español):\n" + copias.joinToString("\n"))
    }

    /** También D-227(7). Escenario «Textos traducidos» de F015: el detalle de «Texto de la licencia» empieza por el nombre de la licencia, sin traducir. */
    @Test
    fun f015_elDetalleDelTextoDeLaLicenciaConservaElNombreEnLosOchoIdiomas() {
        for (idioma in idiomas) {
            val detalle = cadenas(idioma)["acerca_licencia_texto_detalle"]
            assertTrue(detalle?.startsWith("GNU General Public License v3") == true, "$idioma: «$detalle»")
        }
    }

    // --- 10. Uso en la pantalla ---

    private val pantalla by lazy { FuentesDePrueba.leer("acerca/PantallaAcercaDe.kt") }
    private val componentes by lazy { FuentesDePrueba.leer("comun/Componentes.kt") }

    /** Escenario «Contenido y orden» de F015: «Importante», «Licencia» y «Licencias de terceros», en este orden. */
    @Test
    fun f015_elBloqueLicenciaVaEntreImportanteYLicenciasDeTerceros() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(pantalla, "PantallaAcercaDe")
        fun posicion(clave: String) = Regex("""Res\.string\.$clave\b""").find(cuerpo)?.range?.first ?: -1
        val aviso = posicion("acerca_aviso")
        val licencia = posicion("acerca_licencia_titulo")
        val terceros = posicion("licencias_titulo")
        assertTrue(aviso >= 0 && licencia > aviso && terceros > licencia, "orden: aviso=$aviso, licencia=$licencia, terceros=$terceros")
    }

    /** También D-227(3), UX-29. Escenario «Licencia de BotiFam» de F015: el título «Licencia» es un encabezado y el bloque muestra el copyright. */
    @Test
    fun f015_elTituloLicenciaEsUnEncabezadoYElBloqueMuestraElCopyright() {
        val titulo = FuentesDePrueba.llamadas(pantalla, "Text").filter { "Res.string.acerca_licencia_titulo" in it }
        assertTrue(titulo.isNotEmpty(), "No hay un Text con acerca_licencia_titulo")
        assertTrue(titulo.all { "heading()" in it }, "El título «Licencia» no lleva heading(): $titulo")
        assertTrue("COPYRIGHT_BOTIFAM" in pantalla, "La pantalla no muestra COPYRIGHT_BOTIFAM")
    }

    /** F015: «Con TalkBack, cada fila se anuncia como un botón»: todas las `FilaNavegable` de «Acerca de» llevan `rol = Role.Button`. */
    @Test
    fun f015_lasFilasDeAcercaDeSeAnuncianComoBoton() {
        val filas = FuentesDePrueba.llamadas(pantalla, "FilaNavegable")
        assertTrue(filas.size >= 3, "Se esperan al menos tres FilaNavegable (texto de la licencia, código fuente, terceros): ${filas.size}")
        filas.forEach { assertTrue(Regex("""rol\s*=\s*Role\.Button""").containsMatchIn(it), "FilaNavegable sin rol = Role.Button:\n$it") }
    }

    /** También D-227(3). F015: «Código fuente» anuncia su acción como «Abrir en el navegador» y muestra la dirección visible. */
    @Test
    fun f015_laFilaCodigoFuenteAnunciaAbrirEnElNavegador() {
        val fila = filaCodigoFuente()
        assertTrue(Regex("""etiquetaAccion\s*=""").containsMatchIn(fila) && "acerca_abrir_navegador" in fila, "Sin etiquetaAccion con acerca_abrir_navegador:\n$fila")
        assertTrue("DIRECCION_CODIGO_FUENTE_VISIBLE" in fila, "La fila no muestra DIRECCION_CODIGO_FUENTE_VISIBLE")
    }

    /** También UX-28. Escenario «Dirección con letra muy grande» de F015: el texto de la dirección no limita líneas ni se corta con «…». */
    @Test
    fun f015_laDireccionNoSeCortaConPuntosSuspensivos() {
        val textos = FuentesDePrueba.llamadas(filaCodigoFuente(), "Text").filter { "DIRECCION_CODIGO_FUENTE_VISIBLE" in it }
        assertTrue(textos.isNotEmpty(), "No hay un Text con DIRECCION_CODIGO_FUENTE_VISIBLE")
        textos.forEach {
            assertFalse("maxLines" in it, "La dirección limita líneas:\n$it")
            assertFalse("Ellipsis" in it, "La dirección se corta con «…»:\n$it")
        }
    }

    /**
     * También D-227(4), UX-13, UX-08. Escenario «Código fuente sin navegador» de F015: bajo la dirección, el aviso con
     * `ico_aviso` y `acerca_sin_app_enlaces`, que TalkBack anuncia al aparecer (`liveRegion`).
     */
    @Test
    fun f015_elAvisoSinNavegadorVaEnLaFilaConIconoYSeAnuncia() {
        val fila = filaCodigoFuente()
        assertTrue("acerca_sin_app_enlaces" in fila, "El aviso no está en la fila «Código fuente»")
        assertTrue("ico_aviso" in fila, "El aviso no lleva ico_aviso")
        assertTrue("liveRegion" in fila, "El aviso no lleva liveRegion")
        assertTrue(fila.indexOf("DIRECCION_CODIGO_FUENTE_VISIBLE") < fila.indexOf("acerca_sin_app_enlaces"), "El aviso no va bajo la dirección")
    }

    /**
     * Escenarios «Código fuente sin navegador» y «El mensaje sin navegador se mantiene» de F015: la pantalla decide el
     * aviso con [avisoSinAppTrasPulsar] y lo guarda con `rememberSaveable` (hasta salir de la pantalla).
     */
    @Test
    fun f015_laPantallaDecideElAvisoConAvisoSinAppTrasPulsar() {
        assertTrue(Regex("""(?<![\w.])avisoSinAppTrasPulsar\s*\(""").containsMatchIn(filaCodigoFuente()), "«Código fuente» no usa avisoSinAppTrasPulsar")
        assertTrue("rememberSaveable" in FuentesDePrueba.cuerpoFuncion(pantalla, "PantallaAcercaDe"), "El aviso no se guarda con rememberSaveable")
    }

    /** También D-227(3)(7). F015: las hojas se titulan con [tituloHoja] y «Texto de la licencia» abre [LICENCIA_BOTIFAM]. */
    @Test
    fun f015_lasHojasUsanTituloHojaYLaLicenciaDeBotifam() {
        val hojas = FuentesDePrueba.llamadas(pantalla, "es.botifam.ui.comun.HojaCompleta") + FuentesDePrueba.llamadas(pantalla, "HojaCompleta")
        assertTrue(hojas.isNotEmpty(), "La pantalla no usa HojaCompleta")
        assertTrue(hojas.all { Regex("""(?<![\w.])tituloHoja\s*\(""").containsMatchIn(it) }, "Alguna HojaCompleta no usa tituloHoja:\n$hojas")
        assertTrue("LICENCIA_BOTIFAM" in pantalla, "La pantalla no usa LICENCIA_BOTIFAM")
    }

    /** También D-227(3). F015: `FilaNavegable` pasa `rol` y `etiquetaAccion` a `clickable` (role y onClickLabel). */
    @Test
    fun f015_filaNavegablePasaRolYEtiquetaAccionAClickable() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(componentes, "FilaNavegable")
        assertTrue(Regex("""role\s*=\s*rol\b""").containsMatchIn(cuerpo), "FilaNavegable no pasa role = rol")
        assertTrue(Regex("""onClickLabel\s*=\s*etiquetaAccion\b""").containsMatchIn(cuerpo), "FilaNavegable no pasa onClickLabel = etiquetaAccion")
    }

    /** La `FilaNavegable` de «Código fuente»: la que muestra la dirección visible. */
    private fun filaCodigoFuente(): String {
        val filas = FuentesDePrueba.llamadas(pantalla, "FilaNavegable").filter { "acerca_codigo_fuente" in it }
        assertEquals(1, filas.size, "Se espera una FilaNavegable con acerca_codigo_fuente")
        return filas.single()
    }

    // --- Utilidades ---

    private fun archivo(ruta: String): File {
        val f = File(recursos, ruta)
        assertTrue(f.isFile, "No existe ${f.absolutePath}: el directorio de trabajo debe ser el del módulo ui/")
        return f
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Cadenas de `values*`/strings.xml: nombre → texto. */
    private fun cadenas(idioma: String): Map<String, String> {
        val f = File(recursos, "$idioma/strings.xml")
        assertTrue(f.isFile, "No existe ${f.absolutePath}")
        val raiz: Element = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement
        return (0 until raiz.childNodes.length).map { raiz.childNodes.item(it) }
            .filter { it.nodeType == Node.ELEMENT_NODE && it.nodeName == "string" }
            .associate { (it as Element).getAttribute("name") to it.textContent }
    }
}
