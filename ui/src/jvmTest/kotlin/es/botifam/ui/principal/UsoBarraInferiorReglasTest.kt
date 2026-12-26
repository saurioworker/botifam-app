package es.botifam.ui.principal

import es.botifam.ui.FuentesDePrueba
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Tests de reglas sobre el código fuente de la barra inferior (`principal/Principal.kt`), con la técnica de
 * [FuentesDePrueba]: cubren los escenarios de F012 que no son función pura, «Barra inferior, sin cortes» y «… el tamaño no
 * cambia al cambiar de pestaña» (D-207, D-210), tal como los fija plan.md. Que se vean enteras, en una línea y del mismo
 * tamaño en los ocho idiomas se comprueba en el móvil (intent.md, comprobación de pantallas de F012).
 */
class UsoBarraInferiorReglasTest {
    private val principal by lazy { FuentesDePrueba.leer("principal/Principal.kt") }

    /** Bloque de la llamada a `NavigationBar(` (sin contar `NavigationBarItem(`), que debe ser única. */
    private val barra by lazy {
        val llamadas = FuentesDePrueba.llamadas(principal, "NavigationBar")
        assertEquals(1, llamadas.size, "Se esperaba una sola llamada a NavigationBar(")
        llamadas.single()
    }

    /** Lambda del `forEach` de las pestañas dentro de la barra, de `{` a `}`. */
    private val bucle by lazy {
        val i = barra.indexOf("forEach")
        assertTrue(i >= 0, "La barra no recorre las pestañas con forEach")
        val inicio = barra.indexOf('{', i)
        var nivel = 0
        var fin = -1
        for (j in inicio until barra.length) {
            when (barra[j]) {
                '{' -> nivel++
                '}' -> { nivel--; if (nivel == 0) { fin = j; break } }
            }
        }
        assertTrue(fin > inicio, "Sin cierre para el forEach de las pestañas")
        barra.substring(inicio, fin + 1)
    }

    /** También D-210(3), UX-35. Escenario «Barra inferior, sin cortes» de F012: ninguna etiqueta se corta con «…». */
    @Test
    fun d207_laBarraNoCortaLasEtiquetasConPuntosSuspensivos() {
        assertFalse("Ellipsis" in barra, "La barra sigue usando TextOverflow.Ellipsis")
    }

    /**
     * También D-210(2)(5). Escenarios «… sin cortes» y «… el tamaño no cambia al cambiar de pestaña» de F012: la barra no
     * reduce cada etiqueta por su cuenta con `autoSize`, sino que usa el tamaño común.
     */
    @Test
    fun d207_laBarraNoAjustaCadaEtiquetaPorSuCuenta() {
        assertFalse(Regex("""\bautoSize\b""").containsMatchIn(barra), "La barra sigue usando autoSize")
        assertFalse("TextAutoSize" in barra, "La barra sigue usando TextAutoSize")
    }

    /** Escenario «Barra inferior, sin cortes» de F012: cada etiqueta ocupa una sola línea, sin partirse. */
    @Test
    fun d207_cadaEtiquetaVaEnUnaSolaLineaSinPartirse() {
        val textos = FuentesDePrueba.llamadas(barra, "Text")
        assertTrue(textos.isNotEmpty(), "La barra no tiene etiquetas Text(")
        textos.forEach { texto ->
            assertTrue(Regex("""\bmaxLines\s*=\s*1\b""").containsMatchIn(texto), "Etiqueta sin maxLines = 1: $texto")
            assertTrue(Regex("""\bsoftWrap\s*=\s*false\b""").containsMatchIn(texto), "Etiqueta sin softWrap = false: $texto")
        }
    }

    /**
     * También D-207(1), UX-35. Escenario «Barra inferior, el tamaño no cambia al cambiar de pestaña» de F012: el tamaño
     * común se calcula una sola vez con [tamanoEtiquetasBarra], fuera del recorrido de las pestañas.
     */
    @Test
    fun d210_elTamanoComunSeCalculaUnaVezParaTodaLaBarra() {
        assertEquals(1, FuentesDePrueba.llamadas(principal, "tamanoEtiquetasBarra").size, "Se esperaba una sola llamada a tamanoEtiquetasBarra(")
        assertFalse("tamanoEtiquetasBarra(" in bucle, "tamanoEtiquetasBarra se llama dentro del forEach de las pestañas")
    }

    /**
     * También D-196(8). Escenario «Barra inferior, el tamaño no cambia al cambiar de pestaña» de F012: las etiquetas se
     * miden en negrita (`FontWeight.Bold`) y la medición no depende de cuál es la elegida.
     */
    @Test
    fun d210_lasEtiquetasSeMidenEnNegritaSinDependerDeLaElegida() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(principal, "BarraInferior")
        val medicion = cuerpo.replace(barra, "")
        assertTrue("tamanoEtiquetasBarra(" in medicion, "El tamaño común no se calcula en BarraInferior antes de la barra")
        assertTrue("FontWeight.Bold" in medicion, "La medición de las etiquetas no usa FontWeight.Bold")
        assertFalse(Regex("""\belegida\b""").containsMatchIn(medicion), "La medición depende de la pestaña elegida")
    }

    /**
     * Escenario «Barra inferior, el tamaño no cambia al cambiar de pestaña» de F012: el tamaño de letra de cada etiqueta
     * no depende de que esté elegida (la elegida solo cambia la negrita y la raya, D-196(8)).
     */
    @Test
    fun d210_elTamanoDeLaEtiquetaNoDependeDeLaElegida() {
        val textos = FuentesDePrueba.llamadas(bucle, "Text")
        assertTrue(textos.isNotEmpty(), "La barra no tiene etiquetas Text(")
        textos.forEach { texto ->
            val tamano = Regex("""\bfontSize\s*=\s*([^,\n]+)""").find(texto)
            assertNotNull(tamano, "La etiqueta no fija fontSize con el tamaño común: $texto")
            assertFalse(Regex("""\belegida\b""").containsMatchIn(tamano.groupValues[1]), "fontSize depende de la elegida: $texto")
        }
    }
}
