package es.botifam.ui.comun

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests de diseño interno de las medidas de los iconos que acompañan a un texto (SV-3, §5.1). */
class ComponentesTest {
    private val tolerancia = 0.001f

    @Test
    fun laInterlineaEnSpMantieneLaProporcionDelEstilo() {
        // labelLarge: 12,6 sp con 18 sp de interlínea; con la letra a 24,6 dp, 24,6 × 18 / 12,6.
        val estilo = TextStyle(fontSize = 12.6.sp, lineHeight = 18.sp)
        assertEquals(24.6f * 18f / 12.6f, interlineaFinal(24.6f, estilo), tolerancia)
    }

    @Test
    fun laInterlineaEnEmSeMultiplicaPorLaLetra() {
        assertEquals(29.7f * 1.273f, interlineaFinal(29.7f, TextStyle(fontSize = 14.85.sp, lineHeight = 1.273.em)), tolerancia)
    }

    @Test
    fun unIconoMasAltoQueLaLineaBajaElTexto() {
        // Aviso de tomas sin resolver con letra normal: icono de 20 dp en una línea de 18 dp.
        val (icono, texto) = desplazamientosPrimeraLinea(interlinea = 18f, icono = 20f)
        assertEquals(0f, icono, tolerancia)
        assertEquals(1f, texto, tolerancia)
    }

    @Test
    fun unIconoMasBajoQueLaLineaSeCentraEnElla() {
        val (icono, texto) = desplazamientosPrimeraLinea(interlinea = 18f, icono = 16f)
        assertEquals(1f, icono, tolerancia)
        assertEquals(0f, texto, tolerancia)
    }

    @Test
    fun cabenJuntosSinNadaQueMedir() {
        kotlin.test.assertTrue(cabenJuntos(emptyList(), separacion = 8f, disponible = 0f))
    }
}
