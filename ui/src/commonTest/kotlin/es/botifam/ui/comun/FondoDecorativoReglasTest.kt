package es.botifam.ui.comun

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests de reglas del fondo decorativo (F013, D-181, D-182, D-183, D-184, UX-00c, UX-26). Las opacidades son `Float`
 * y se comparan con una tolerancia de 0,0001. La opacidad de los motivos cercanos es del 15 % en tema claro y del 13 %
 * en oscuro (D-196(11), que sustituye el rango 6, 8 o 10 % de D-182(4)).
 */
class FondoDecorativoReglasTest {
    private val tolerancia = 0.0001f

    /** Los dos temas: (nombre, colores, oscuro, opacidad de los cercanos según D-196(11)). */
    private val temas = listOf(
        Tema("claro", ColoresClaros, oscuro = false, cercano = 0.15f),
        Tema("oscuro", ColoresOscuros, oscuro = true, cercano = 0.13f),
    )

    /** También D-196(11), D-183(4): en tema claro los motivos cercanos van al 15 %. */
    @Test
    fun f013_elPlanoCercanoVaAl15PorCientoEnTemaClaro() {
        assertEquals(0.15f, opacidadFondo(PlanoFondo.Cercano, oscuro = false), tolerancia)
    }

    /** También D-196(11), D-183(4): en tema oscuro los motivos cercanos van al 13 %. */
    @Test
    fun f013_elPlanoCercanoVaAl13PorCientoEnTemaOscuro() {
        assertEquals(0.13f, opacidadFondo(PlanoFondo.Cercano, oscuro = true), tolerancia)
    }

    /** También D-183(4), D-196(11): los motivos medios van a 0,7 de la opacidad de los cercanos (15 % y 13 %), en los dos temas. */
    @Test
    fun f013_elPlanoMedioVaAl70PorCientoDelCercano() {
        for (tema in temas) {
            assertEquals(tema.cercano * 0.7f, opacidadFondo(PlanoFondo.Medio, tema.oscuro), tolerancia, "tema ${tema.nombre}")
        }
    }

    /** También D-183(4), D-196(11): los motivos lejanos van a 0,45 de la opacidad de los cercanos (15 % y 13 %), en los dos temas. */
    @Test
    fun f013_elPlanoLejanoVaAl45PorCientoDelCercano() {
        for (tema in temas) {
            assertEquals(tema.cercano * 0.45f, opacidadFondo(PlanoFondo.Lejano, tema.oscuro), tolerancia, "tema ${tema.nombre}")
        }
    }

    /** También D-181(4), D-183(4): más tenue cuanto más lejano. */
    @Test
    fun f013_laOpacidadBajaDelPlanoCercanoAlLejano() {
        for (tema in temas) {
            val cercano = opacidadFondo(PlanoFondo.Cercano, tema.oscuro)
            val medio = opacidadFondo(PlanoFondo.Medio, tema.oscuro)
            val lejano = opacidadFondo(PlanoFondo.Lejano, tema.oscuro)
            assertTrue(cercano > medio && medio > lejano, "tema ${tema.nombre}: $cercano, $medio, $lejano")
        }
    }

    /** También D-181(4), D-183(4): los cercanos tienen el trazo algo más grueso; medio y lejano, el mismo. */
    @Test
    fun f013_elPlanoCercanoTieneElTrazoMasGrueso() {
        assertTrue(PlanoFondo.Cercano.trazo > PlanoFondo.Medio.trazo)
        assertTrue(PlanoFondo.Cercano.trazo > PlanoFondo.Lejano.trazo)
        assertEquals(PlanoFondo.Medio.trazo, PlanoFondo.Lejano.trazo)
    }

    /**
     * También UX-26, D-181(2), D-183(2)(4), D-196(11)(4). Escenarios «Cabecera sobre el fondo», «Día sin tomas» y «Vacío
     * con filtro» de F013: con la opacidad de los cercanos que da [opacidadFondo] en cada tema (15 % en claro, 13 % en
     * oscuro), `onSurface` y `onSurfaceVariant` alcanzan 4,5:1 sobre el peor píxel del fondo (`outline` a esa opacidad
     * compuesto sobre `background`).
     */
    @Test
    fun f013_losTextosSobreElFondoAlcanzan4coma5ConLaOpacidadDeCadaTema() {
        for (tema in temas) {
            comprobarContraste(tema, opacidadFondo(PlanoFondo.Cercano, tema.oscuro))
        }
    }

    /** También D-208(8), D-212(4), SV-8. Escenario «Fondo más tenue con letra grande» de F013: con escala 1,3, 0,15 en claro y 0,13 en oscuro. */
    @Test
    fun f013_conEscala1coma3LosCercanosConservanSuOpacidad() {
        assertEquals(0.15f, opacidadFondo(PlanoFondo.Cercano, oscuro = false, escala = 1.3f), tolerancia)
        assertEquals(0.13f, opacidadFondo(PlanoFondo.Cercano, oscuro = true, escala = 1.3f), tolerancia)
    }

    /** También D-208(8), D-212(4), SV-8. Escenario «Fondo más tenue con letra grande» de F013: con escala 1,5, 0,11 en claro y 0,09 en oscuro. */
    @Test
    fun f013_conEscala1coma5LosCercanosSonMasTenues() {
        assertEquals(0.11f, opacidadFondo(PlanoFondo.Cercano, oscuro = false, escala = 1.5f), tolerancia)
        assertEquals(0.09f, opacidadFondo(PlanoFondo.Cercano, oscuro = true, escala = 1.5f), tolerancia)
    }

    /**
     * También D-183(4), D-208(8), SV-8. Escenario «Fondo más tenue con letra grande» de F013: con escala 1,5, los medios y
     * los lejanos conservan su proporción (×0,7 y ×0,45) sobre 0,11 en claro y 0,09 en oscuro.
     */
    @Test
    fun f013_conLetraGrandeMediosYLejanosConservanSuProporcion() {
        for ((oscuro, cercano) in listOf(false to 0.11f, true to 0.09f)) {
            assertEquals(cercano * 0.7f, opacidadFondo(PlanoFondo.Medio, oscuro, escala = 1.5f), tolerancia, "oscuro=$oscuro, medio")
            assertEquals(cercano * 0.45f, opacidadFondo(PlanoFondo.Lejano, oscuro, escala = 1.5f), tolerancia, "oscuro=$oscuro, lejano")
        }
    }

    private fun comprobarContraste(tema: Tema, opacidad: Float) {
        val c = tema.colores
        val peorPixel = c.outline.copy(alpha = opacidad).compositeOver(c.background)
        for ((nombre, texto) in listOf("onSurface" to c.onSurface, "onSurfaceVariant" to c.onSurfaceVariant)) {
            val ratio = contraste(texto, peorPixel)
            assertTrue(ratio >= 4.5, "tema ${tema.nombre}, opacidad $opacidad, $nombre: $ratio:1")
        }
    }

    /** Razón de contraste de WCAG 2.2: (L1 + 0,05) / (L2 + 0,05), con L1 la luminancia mayor. */
    private fun contraste(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private class Tema(val nombre: String, val colores: ColorScheme, val oscuro: Boolean, val cercano: Float)
}
