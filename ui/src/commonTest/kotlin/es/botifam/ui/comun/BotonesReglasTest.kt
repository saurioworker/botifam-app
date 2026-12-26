package es.botifam.ui.comun

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests de reglas de las piezas comunes de botones del ciclo de botones y estados (S5, ciclo 1): la decisión de apilar
 * de [FilaBotones] (UX-32, D-180), ya con el icono dentro del botón (D-209(5)(7)), y el borde de los botones con tono
 * (D-208(1)(2), UX-26b). Los anchos de [cabenEnFila] son píxeles enteros; los contrastes, la razón de WCAG 2.2, como en
 * [BotonContornoReglasTest].
 */
class BotonesReglasTest {
    private val temas = listOf("claro" to ColoresClaros, "oscuro" to ColoresOscuros)

    /** También UX-32: dos botones que miden justo su parte, `(210 - 10) / 2 = 100`, caben en fila. */
    @Test
    fun d180_dosBotonesQueMidenJustoSuParteCabenEnFila() {
        assertTrue(cabenEnFila(listOf(100, 100), anchoDisponible = 210, separacion = 10))
    }

    /** También UX-32: si un botón pasa de su parte en un píxel, la fila no cabe y se apila. */
    @Test
    fun d180_unBotonQuePasaDeSuParteEnUnPixelNoCabe() {
        assertFalse(cabenEnFila(listOf(100, 101), anchoDisponible = 210, separacion = 10))
    }

    /** También UX-32: con un solo botón no hay separación que restar; cabe si no supera el ancho disponible. */
    @Test
    fun d180_unSoloBotonCabeHastaElAnchoDisponible() {
        assertTrue(cabenEnFila(listOf(300), anchoDisponible = 300, separacion = 10))
        assertFalse(cabenEnFila(listOf(301), anchoDisponible = 300, separacion = 10))
    }

    /** También UX-32: con tres botones se restan dos separaciones, `(320 - 2 × 10) / 3 = 100`. */
    @Test
    fun d180_conTresBotonesSeRestanDosSeparaciones() {
        assertTrue(cabenEnFila(listOf(100, 100, 100), anchoDisponible = 320, separacion = 10))
        assertFalse(cabenEnFila(listOf(100, 100, 100), anchoDisponible = 319, separacion = 10))
    }

    /** También UX-32: la separación cuenta; sin ella cabrían, con ella no. */
    @Test
    fun d180_laSeparacionSeDescuentaDelAnchoDisponible() {
        assertTrue(cabenEnFila(listOf(105, 105), anchoDisponible = 210, separacion = 0))
        assertFalse(cabenEnFila(listOf(105, 105), anchoDisponible = 210, separacion = 10))
    }

    /** Sin botones, la fila cabe (D-180). */
    @Test
    fun d180_sinBotonesLaFilaCabe() {
        assertTrue(cabenEnFila(emptyList(), anchoDisponible = 0, separacion = 10))
    }

    /**
     * También D-180, UX-32, §6.3: el icono se mide dentro del botón. «Erregistratu» en euskera cabe sin icono (≈ 133 dp
     * de 155) y deja de caber con los 24 dp de icono y hueco (≈ 157 de 155): la fila se apila (a 1 px por dp).
     */
    @Test
    fun d209_elIconoDelBotonPuedeHacerQueLaFilaSeApile() {
        val disponible = 155 * 2 + 10
        assertTrue(cabenEnFila(listOf(133, 112), disponible, separacion = 10))
        assertFalse(cabenEnFila(listOf(133 + 24, 112), disponible, separacion = 10))
    }

    /** También D-208(2), UX-26b: el borde de un botón con tono es `outline`, en los dos temas. */
    @Test
    fun d208_elBordeDeUnBotonConTonoEsOutline() {
        for ((nombre, c) in temas) {
            assertEquals(c.outline, colorBordeTono(c), "tema $nombre")
        }
    }

    /**
     * También D-208(2), UX-26b, sistema-visual §1.2 y §6.1: el borde del tono alcanza 3:1 frente a `surface` (altas
     * fijas, «Silenciar») y frente a la tarjeta (`surfaceContainerLowest`), en los dos temas.
     */
    @Test
    fun d208_elBordeDelTonoAlcanza3a1FrenteASusFondos() {
        for ((nombre, c) in temas) {
            for ((fondo, color) in listOf("surface" to c.surface, "surfaceContainerLowest" to c.surfaceContainerLowest)) {
                val ratio = contraste(colorBordeTono(c), color)
                assertTrue(ratio >= 3.0, "tema $nombre, $fondo: $ratio:1")
            }
        }
    }

    /**
     * También §6.1, UX-26: el texto de un botón con tono (`onSecondaryContainer` sobre `secondaryContainer`, iguales a
     * `onPrimaryContainer` y `primaryContainer`, §1.1) alcanza 4,5:1, en los dos temas.
     */
    @Test
    fun d208_elTextoDelTonoAlcanza45a1SobreSuRelleno() {
        for ((nombre, c) in temas) {
            assertEquals(c.primaryContainer, c.secondaryContainer, "tema $nombre: relleno del tono")
            assertEquals(c.onPrimaryContainer, c.onSecondaryContainer, "tema $nombre: texto del tono")
            val ratio = contraste(c.onSecondaryContainer, c.secondaryContainer)
            assertTrue(ratio >= 4.5, "tema $nombre: $ratio:1")
        }
    }

    /** Razón de contraste de WCAG 2.2: (L1 + 0,05) / (L2 + 0,05), con L1 la luminancia mayor. */
    private fun contraste(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}
