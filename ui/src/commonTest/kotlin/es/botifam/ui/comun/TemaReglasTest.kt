package es.botifam.ui.comun

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests de reglas de letra grande del tema (F012, D-208(5), D-212(1)(4); sistema-visual §2.0, §2.1): el umbral común de
 * «letra grande» y el tope de ×1,5 de los títulos sobre el tamaño final. Los tamaños son `Float` en dp y se comparan con
 * una tolerancia de 0,001. En la JVM la conversión sp → dp es lineal (`Density(1f, escala)`), como en Android 8–13; el
 * valor no lineal de Android 14 o posterior se comprueba en el móvil.
 */
class TemaReglasTest {
    private val tolerancia = 0.001f

    /** Tamaño final dibujado, en dp, de [estilo] en [densidad]. */
    private fun dibujado(estilo: TextStyle, densidad: Density): Float = with(densidad) { estilo.fontSize.toDp().value }

    /** Tipografía con los tamaños de base del tema (Material 3 al 90 %), solo con los estilos que usan los escenarios. */
    private val base = Typography(
        titleLarge = TextStyle(fontSize = 19.8.sp, lineHeight = 25.2.sp),
        titleMedium = TextStyle(fontSize = 14.4.sp, lineHeight = 21.6.sp),
        headlineMedium = TextStyle(fontSize = 25.2.sp, lineHeight = 32.4.sp),
    )

    /** También D-212(4), §2.0. Escenario «Umbral de letra grande» de F012: con escala efectiva 1,495 no es letra grande. */
    @Test
    fun f012_conEscala1coma495NoSeAplicaLaLetraGrande() {
        assertFalse(esLetraGrande(1.495f))
    }

    /** También D-212(4), §2.0. Escenario «Umbral de letra grande» de F012: con escala efectiva 1,5 es letra grande. */
    @Test
    fun f012_conEscala1coma5SeAplicaLaLetraGrande() {
        assertTrue(esLetraGrande(1.5f))
    }

    /** También D-208(5), D-212(1)(4). Escenario «Tope de los títulos sobre el tamaño final» de F012: 19,8 sp a 33,6 dp → 29,7 dp. */
    @Test
    fun f012_elTituloQuePasaDeSuTopeSeDibujaA1coma5VecesSuBase() {
        assertEquals(29.7f, tamanoConTope(baseSp = 19.8f, finalDp = 33.6f), tolerancia)
    }

    /** También D-212(4). Escenario «Título por debajo de su tope» de F012: headlineMedium 25,2 sp a 36,4 dp → 36,4 dp (tope 37,8). */
    @Test
    fun f012_elTituloPorDebajoDeSuTopeConservaSuTamanoFinal() {
        assertEquals(36.4f, tamanoConTope(baseSp = 25.2f, finalDp = 36.4f), tolerancia)
    }

    /** También D-212(4). Escenario «Tope de los títulos con escala lineal» de F012: 19,8 sp a 39,6 dp → 29,7 dp. */
    @Test
    fun f012_elTopeDeLosTitulosSeAplicaConEscalaLineal() {
        assertEquals(29.7f, tamanoConTope(baseSp = 19.8f, finalDp = 39.6f), tolerancia)
    }

    /**
     * También D-212(1)(4), H3. Escenario «Tope de los títulos con escala lineal» de F012, en la tipografía: con escala 2,
     * `titleLarge` (19,8 sp, 39,6 dp sin tope) se dibuja a 29,7 dp.
     */
    @Test
    fun f012_laTipografiaDibujaTitleLargeConSuTopeConEscala2() {
        val densidad = Density(1f, 2f)
        assertEquals(29.7f, dibujado(base.conTopes(densidad).titleLarge, densidad), tolerancia)
    }

    /**
     * También D-212(4). Escenario «Título por debajo de su tope» de F012, en la tipografía: con la escala que lleva
     * `headlineMedium` (25,2 sp) a 36,4 dp, se dibuja a 36,4 dp.
     */
    @Test
    fun f012_laTipografiaNoCambiaUnTituloPorDebajoDeSuTope() {
        val densidad = Density(1f, 36.4f / 25.2f)
        assertEquals(36.4f, dibujado(base.conTopes(densidad).headlineMedium, densidad), tolerancia)
    }

    /**
     * También D-208(5), D-212(1), §2.1. Escenario «Estilos sin tope» de F012: `titleMedium` (14,4 sp) con escala 2 se
     * dibuja a 28,8 dp, sin tope.
     */
    @Test
    fun f012_titleMediumNoTieneTope() {
        val densidad = Density(1f, 2f)
        val conTopes = base.conTopes(densidad)
        assertEquals(28.8f, dibujado(conTopes.titleMedium, densidad), tolerancia)
        assertEquals(base.titleMedium, conTopes.titleMedium)
    }
}
