package es.botifam.ui.comun

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests de reglas del antetítulo con letra grande (F012, SV-5, D-196(1), D-212(4)): tope de ×1,5 sobre el tamaño final
 * y medidas en proporción a la letra. El antetítulo parte de `labelMedium` del tema (10,8 sp con interlínea de 14,4 sp,
 * Material 3 al 90 %) con un espaciado entre letras de 1,5 sp. En la JVM la conversión sp → dp es lineal. Tolerancia de
 * 0,001 dp y, en las proporciones, de 0,001.
 */
class CabeceraReglasTest {
    private val tolerancia = 0.001f
    private val labelMedium = TextStyle(fontSize = 10.8.sp, lineHeight = 14.4.sp, letterSpacing = 0.45.sp)

    /** Medida final en dp de [medida] (en sp o en em) con la letra final [letraDp]. */
    private fun Density.finalDp(medida: TextUnit, letraDp: Float): Float =
        if (medida.isEm) medida.value * letraDp else medida.toDp().value

    /**
     * También SV-5, D-212(4). Escenario «Tope del antetítulo» de F012: base 10,8 sp, final 21,6 dp (escala 2) → se
     * dibuja a 16,2 dp.
     */
    @Test
    fun f012_elAntetituloSeDibujaA16coma2dpConEscala2() {
        val densidad = Density(1f, 2f)
        val estilo = estiloAntetitulo(labelMedium, densidad)
        assertEquals(16.2f, with(densidad) { estilo.fontSize.toDp().value }, tolerancia)
    }

    /**
     * También SV-5, D-212(4). Escenario «Tope del antetítulo» de F012: con el tope, la interlínea (14,4 / 10,8) y el
     * espaciado entre letras (1,5 / 10,8) siguen en proporción a la letra dibujada.
     */
    @Test
    fun f012_elAntetituloConTopeConservaLaProporcionDeInterlineaYEspaciado() {
        val densidad = Density(1f, 2f)
        val estilo = estiloAntetitulo(labelMedium, densidad)
        val letra = with(densidad) { estilo.fontSize.toDp().value }
        assertEquals(14.4f / 10.8f, densidad.finalDp(estilo.lineHeight, letra) / letra, tolerancia, "interlínea")
        assertEquals(1.5f / 10.8f, densidad.finalDp(estilo.letterSpacing, letra) / letra, tolerancia, "espaciado entre letras")
    }

    /**
     * También D-196(1), SV-5. Escenario «Tope del antetítulo» de F012, por debajo del tope: con escala 1 el antetítulo
     * se dibuja como hoy, a 10,8 dp con espaciado entre letras de 1,5 sp.
     */
    @Test
    fun f012_elAntetituloPorDebajoDelTopeSeDibujaComoHoy() {
        val densidad = Density(1f, 1f)
        val estilo = estiloAntetitulo(labelMedium, densidad)
        val letra = with(densidad) { estilo.fontSize.toDp().value }
        assertEquals(10.8f, letra, tolerancia)
        assertEquals(1.5f, densidad.finalDp(estilo.letterSpacing, letra), tolerancia)
    }
}
