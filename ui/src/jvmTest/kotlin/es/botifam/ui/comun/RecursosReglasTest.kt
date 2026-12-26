package es.botifam.ui.comun

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Tests de reglas de los recursos del ciclo de botones y estados: las cadenas de estado de la alarma sin símbolo
 * (D-209(2), UX-08) en los 8 idiomas y el icono `ico_silenciar` (D-208(2), D-209(1), sistema-visual §5 y §5.2).
 * Leen `src/commonMain/composeResources`, relativo al directorio de trabajo del test de Gradle (el del módulo, `ui/`).
 */
class RecursosReglasTest {
    private val recursos = File("src/commonMain/composeResources")
    private val idiomas = listOf("values", "values-ca", "values-de", "values-en", "values-eu", "values-fr", "values-gl", "values-pt")
    private val claves = listOf("realizada_a", "omitida", "alarma_pospuesta_hoy", "alarma_pospuesta_manana")
    private val simbolos = listOf("✓", "✕", "◷")

    /**
     * Texto esperado de cada cadena: el anterior al ciclo sin el símbolo inicial ni el espacio que lo seguía; el resto,
     * incluido `%1$s`, no cambia (D-209(2); en español, «Realizada %1$s», «Omitida», «Pospuesta: hoy, %1$s»,
     * «Pospuesta: mañana, %1$s», plan.md).
     */
    private val esperadas = mapOf(
        "values" to listOf("Realizada %1\$s", "Omitida", "Pospuesta: hoy, %1\$s", "Pospuesta: mañana, %1\$s"),
        "values-ca" to listOf("Feta a les %1\$s", "Omesa", "Ajornada: avui, %1\$s", "Ajornada: demà, %1\$s"),
        "values-de" to listOf("Eingenommen um %1\$s", "Ausgelassen", "Verschoben: heute, %1\$s", "Verschoben: morgen, %1\$s"),
        "values-en" to listOf("Taken %1\$s", "Skipped", "Postponed: today, %1\$s", "Postponed: tomorrow, %1\$s"),
        "values-eu" to listOf("Hartuta: %1\$s", "Saltatuta", "Geroratuta: gaur, %1\$s", "Geroratuta: bihar, %1\$s"),
        "values-fr" to listOf("Effectuée à %1\$s", "Sautée", "Reportée : aujourd’hui, %1\$s", "Reportée : demain, %1\$s"),
        "values-gl" to listOf("Feita ás %1\$s", "Omitida", "Pospoñida: hoxe, %1\$s", "Pospoñida: mañá, %1\$s"),
        "values-pt" to listOf("Realizada %1\$s", "Omitida", "Adiada: hoje, %1\$s", "Adiada: amanhã, %1\$s"),
    )

    /** También UX-08: `realizada_a`, `omitida`, `alarma_pospuesta_hoy` y `alarma_pospuesta_manana` no llevan ✓, ✕ ni ◷, en los 8 idiomas. */
    @Test
    fun d209_lasCadenasDeEstadoDeLaAlarmaNoLlevanSimbolo() {
        val conSimbolo = idiomas.flatMap { idioma ->
            val cadenas = cadenas(idioma)
            claves.mapNotNull { clave ->
                val texto = cadenas[clave] ?: return@mapNotNull "$idioma/$clave: no existe"
                if (simbolos.any { it in texto }) "$idioma/$clave: «$texto»" else null
            }
        }
        assertTrue(conSimbolo.isEmpty(), "Cadenas de estado con símbolo:\n" + conSimbolo.joinToString("\n"))
    }

    /** También UX-31: al quitar el símbolo, el resto del texto de las 4 cadenas, con `%1$s`, no cambia, en los 8 idiomas. */
    @Test
    fun d209_lasCadenasDeEstadoDeLaAlarmaConservanElRestoDelTexto() {
        for (idioma in idiomas) {
            val cadenas = cadenas(idioma)
            claves.zip(esperadas.getValue(idioma)).forEach { (clave, esperada) ->
                assertEquals(esperada, cadenas[clave], "$idioma/$clave")
            }
        }
    }

    /** También UX-08: ninguna cadena de la app lleva ✓, ✕ ni ◷ como carácter; el estado se dibuja con su icono. */
    @Test
    fun d209_ningunaCadenaLlevaElSimboloDeUnEstado() {
        val conSimbolo = idiomas.flatMap { idioma ->
            cadenas(idioma).filterValues { t -> simbolos.any { it in t } }.map { (clave, t) -> "$idioma/$clave: «$t»" }
        }
        assertTrue(conSimbolo.isEmpty(), "Cadenas con símbolo de estado:\n" + conSimbolo.joinToString("\n"))
    }

    /** También D-208(2), §5.2: existe `ico_silenciar.xml`, vector de 24 × 24 como el resto de iconos `ico_*`. */
    @Test
    fun d209_icoSilenciarEsUnVectorDe24() {
        val v = icoSilenciar()
        assertEquals("vector", v.tagName)
        assertEquals("24", v.getAttribute("android:viewportWidth"))
        assertEquals("24", v.getAttribute("android:viewportHeight"))
    }

    /**
     * También §5, §5.2, D-197: todos los trazos de `ico_silenciar` son de 2,8, con extremos redondeados y sin relleno,
     * como `ico_campana`.
     */
    @Test
    fun d209_icoSilenciarUsaElTrazoDeLaCampana() {
        val trazos = descendientes(icoSilenciar(), "path")
        assertTrue(trazos.isNotEmpty(), "ico_silenciar no tiene trazos")
        for (p in trazos) {
            val d = p.getAttribute("android:pathData")
            assertEquals("2.8", p.getAttribute("android:strokeWidth"), "grosor de $d")
            assertEquals("round", p.getAttribute("android:strokeLineCap"), "extremos de $d")
            val relleno = p.getAttribute("android:fillColor")
            assertTrue(relleno.isEmpty() || relleno.length == 9 && relleno.startsWith("#00"), "relleno de $d: $relleno")
        }
    }

    /**
     * También §5.2: el hueco alrededor de la raya es un recorte (`<clip-path>`) de la propia campana, no un trazo del
     * color del fondo. Los trazos de `ico_campana` van dentro de un `<group>` con `<clip-path>`, y la raya, fuera de él.
     */
    @Test
    fun d209_elHuecoDeLaRayaEsUnRecorteDeLaCampana() {
        val v = icoSilenciar()
        val grupos = descendientes(v, "group").filter { g -> hijos(g, "clip-path").isNotEmpty() }
        assertTrue(grupos.isNotEmpty(), "ico_silenciar no tiene un <group> con <clip-path>")
        grupos.flatMap { hijos(it, "clip-path") }.forEach {
            assertFalse(it.getAttribute("android:pathData").isBlank(), "<clip-path> sin pathData")
        }
        val campana = descendientes(raizXml(File(recursos, "drawable/ico_campana.xml")), "path").map { it.getAttribute("android:pathData") }
        val recortados = grupos.flatMap { descendientes(it, "path") }.map { it.getAttribute("android:pathData") }.toSet()
        for (d in campana) assertTrue(d in recortados, "El trazo de la campana $d no está dentro del grupo recortado")
        val fuera = descendientes(v, "path").map { it.getAttribute("android:pathData") }.filter { it !in recortados }
        assertTrue(fuera.isNotEmpty(), "La raya debe ir fuera del grupo recortado")
    }

    private fun icoSilenciar(): Element = raizXml(File(recursos, "drawable/ico_silenciar.xml"))

    /** Cadenas de `values*`/strings.xml: nombre → texto. */
    private fun cadenas(idioma: String): Map<String, String> {
        val raiz = raizXml(File(recursos, "$idioma/strings.xml"))
        return hijos(raiz, "string").associate { it.getAttribute("name") to it.textContent }
    }

    private fun raizXml(archivo: File): Element {
        assertTrue(archivo.isFile, "No existe ${archivo.absolutePath}: el directorio de trabajo debe ser el del módulo ui/")
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(archivo).documentElement
    }

    private fun hijos(e: Element, nombre: String): List<Element> =
        (0 until e.childNodes.length).map { e.childNodes.item(it) }
            .filter { it.nodeType == Node.ELEMENT_NODE && it.nodeName == nombre }.map { it as Element }

    private fun descendientes(e: Element, nombre: String): List<Element> {
        val lista = e.getElementsByTagName(nombre)
        return (0 until lista.length).map { lista.item(it) as Element }
    }
}
