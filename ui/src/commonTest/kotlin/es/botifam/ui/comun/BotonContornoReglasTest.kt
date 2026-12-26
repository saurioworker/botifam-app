package es.botifam.ui.comun

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests de reglas del borde de los botones con contorno (D-173, D-194, UX-19, UX-26b). El contraste se calcula con la
 * razón de WCAG 2.2, como en [FondoDecorativoReglasTest], para `ColoresClaros` y `ColoresOscuros`. Los botones
 * desactivados quedan fuera: UX-26b exige el 3:1 a la acción pulsable.
 */
class BotonContornoReglasTest {
    private val temas = listOf("claro" to ColoresClaros, "oscuro" to ColoresOscuros)

    /** También D-173, UX-26b: el borde de un botón con contorno normal es `outline`, en los dos temas. */
    @Test
    fun d194_elBordeDeUnBotonConContornoNormalEsOutline() {
        for ((nombre, c) in temas) {
            assertEquals(c.outline, colorBordeContorno(c, destructiva = false), "tema $nombre")
        }
    }

    /** También D-173, UX-19: el borde de una acción destructiva con contorno es `error`, en los dos temas. */
    @Test
    fun d194_elBordeDeUnaAccionDestructivaEsError() {
        for ((nombre, c) in temas) {
            assertEquals(c.error, colorBordeContorno(c, destructiva = true), "tema $nombre")
        }
    }

    /**
     * También D-194, UX-26b: el borde normal alcanza 3:1 frente a `surface`, `surfaceContainerLowest`,
     * `surfaceContainerHigh` y `secondaryContainer` (fondos medidos en spec.md del ciclo), en los dos temas.
     */
    @Test
    fun d173_elBordeNormalAlcanza3a1FrenteASusFondos() {
        for ((nombre, c) in temas) {
            val fondos = listOf(
                "surface" to c.surface,
                "surfaceContainerLowest" to c.surfaceContainerLowest,
                "surfaceContainerHigh" to c.surfaceContainerHigh,
                "secondaryContainer" to c.secondaryContainer,
            )
            comprobarContraste(nombre, c, destructiva = false, fondos)
        }
    }

    /**
     * También D-173, UX-19, UX-26b: el borde de las acciones destructivas alcanza 3:1 frente a `surface`,
     * `surfaceContainerLowest` y `surfaceContainerHigh`, en los dos temas.
     */
    @Test
    fun d194_elBordeDestructivoAlcanza3a1FrenteASusFondos() {
        for ((nombre, c) in temas) {
            val fondos = listOf(
                "surface" to c.surface,
                "surfaceContainerLowest" to c.surfaceContainerLowest,
                "surfaceContainerHigh" to c.surfaceContainerHigh,
            )
            comprobarContraste(nombre, c, destructiva = true, fondos)
        }
    }

    private fun comprobarContraste(tema: String, c: ColorScheme, destructiva: Boolean, fondos: List<Pair<String, Color>>) {
        val borde = colorBordeContorno(c, destructiva)
        for ((fondo, color) in fondos) {
            val ratio = contraste(borde, color)
            assertTrue(ratio >= 3.0, "tema $tema, destructiva $destructiva, $fondo: $ratio:1")
        }
    }

    /** Razón de contraste de WCAG 2.2: (L1 + 0,05) / (L2 + 0,05), con L1 la luminancia mayor. */
    private fun contraste(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}
