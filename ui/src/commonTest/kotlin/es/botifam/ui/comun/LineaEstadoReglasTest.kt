package es.botifam.ui.comun

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.ui.recursos.Res
import es.botifam.ui.recursos.ico_omitida
import es.botifam.ui.recursos.ico_realizada
import es.botifam.ui.recursos.ico_reloj
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Tests de reglas del icono y el color de la línea de estado de una toma (UX-08, sistema-visual §7 y §7.1, D-208(4),
 * D-209(2)), comunes a P02, P03, P18 y P21. Colores de `ColoresClaros` y `ColoresOscuros`; contrastes con la razón de
 * WCAG 2.2, como en [BotonContornoReglasTest].
 */
class LineaEstadoReglasTest {
    private val temas = listOf("claro" to ColoresClaros, "oscuro" to ColoresOscuros)

    /** También UX-08, §7: «Pendiente» lleva `ico_reloj`. */
    @Test
    fun d208_pendienteLlevaElReloj() {
        assertEquals(Res.drawable.ico_reloj, iconoEstadoToma(EstadoToma.Pendiente))
    }

    /** También UX-08, §7: «Realizada» lleva `ico_realizada` (✓). */
    @Test
    fun d208_realizadaLlevaLaMarca() {
        assertEquals(Res.drawable.ico_realizada, iconoEstadoToma(EstadoToma.Realizada))
    }

    /** También UX-08, §5, §7: «Omitida» lleva `ico_omitida` (círculo con raya), no un aspa. */
    @Test
    fun d208_omitidaLlevaIcoOmitida() {
        assertEquals(Res.drawable.ico_omitida, iconoEstadoToma(EstadoToma.Omitida))
    }

    /** También SV-4, §7.1, #46: «Pendiente» va en `onSurfaceVariant`, en los dos temas. */
    @Test
    fun d208_pendienteVaEnColorNeutro() {
        for ((nombre, c) in temas) {
            assertEquals(c.onSurfaceVariant, colorEstadoToma(c, EstadoToma.Pendiente), "tema $nombre")
        }
    }

    /** También §7, DV-C7: «Realizada» va en `primary`, en los dos temas. */
    @Test
    fun d208_realizadaVaEnColorPrimario() {
        for ((nombre, c) in temas) {
            assertEquals(c.primary, colorEstadoToma(c, EstadoToma.Realizada), "tema $nombre")
        }
    }

    /** También §7: «Omitida» va en `onSurfaceVariant`, en los dos temas. */
    @Test
    fun d208_omitidaVaEnColorNeutro() {
        for ((nombre, c) in temas) {
            assertEquals(c.onSurfaceVariant, colorEstadoToma(c, EstadoToma.Omitida), "tema $nombre")
        }
    }

    /** También SV-4, §7.1: ningún estado de toma va en ámbar (`tertiary`), que queda para los avisos. */
    @Test
    fun d208_ningunEstadoDeTomaVaEnAmbar() {
        for ((nombre, c) in temas) {
            for (e in EstadoToma.entries) {
                assertNotEquals(c.tertiary, colorEstadoToma(c, e), "tema $nombre, $e")
            }
        }
    }

    /**
     * También UX-26, §7: el color de cada estado alcanza 4,5:1 sobre la tarjeta (`surfaceContainerLowest`) y sobre
     * `surface`, en los dos temas.
     */
    @Test
    fun d208_elColorDeCadaEstadoAlcanza45a1SobreSuFondo() {
        for ((nombre, c) in temas) {
            for (e in EstadoToma.entries) {
                for ((fondo, color) in listOf("surfaceContainerLowest" to c.surfaceContainerLowest, "surface" to c.surface)) {
                    val ratio = contraste(colorEstadoToma(c, e), color)
                    assertTrue(ratio >= 4.5, "tema $nombre, $e sobre $fondo: $ratio:1")
                }
            }
        }
    }

    /** Razón de contraste de WCAG 2.2: (L1 + 0,05) / (L2 + 0,05), con L1 la luminancia mayor. */
    private fun contraste(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}
