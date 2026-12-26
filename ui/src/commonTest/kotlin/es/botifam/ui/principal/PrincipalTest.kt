package es.botifam.ui.principal

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Tests de diseño interno de [tamanoEtiquetasBarra] (casos límite del plan del ciclo 2026-12-UI-barra-inferior). */
class PrincipalTest {
    private val anchos = listOf(2.0f, 6.5f, 4.5f, 2.2f)
    private val tolerancia = 1e-4f

    @Test
    fun conLaListaDeAnchosVaciaDevuelveElInicio() {
        assertEquals(14f, tamanoEtiquetasBarra(partida = 21.6f, anchosPorSp = emptyList(), anchoDisponible = 0f), tolerancia)
        assertEquals(10.8f, tamanoEtiquetasBarra(partida = 10.8f, anchosPorSp = emptyList(), anchoDisponible = 0f), tolerancia)
    }

    @Test
    fun rechazaPartidaOPasoNoPositivos() {
        assertFailsWith<IllegalArgumentException> { tamanoEtiquetasBarra(partida = 0f, anchosPorSp = anchos, anchoDisponible = 80f) }
        assertFailsWith<IllegalArgumentException> { tamanoEtiquetasBarra(partida = -1f, anchosPorSp = anchos, anchoDisponible = 80f) }
        assertFailsWith<IllegalArgumentException> { tamanoEtiquetasBarra(partida = 10.8f, anchosPorSp = anchos, anchoDisponible = 80f, paso = 0f) }
    }

    @Test
    fun conUnTopeFueraDeLaRejillaBajaDesdeElTope() {
        // 13,9 × 6,5 = 90,35 > 80; 13,9 − 7 × 0,25 = 12,15 → 78,975 ≤ 80 (12,4 → 80,6 no cabe).
        assertEquals(12.15f, tamanoEtiquetasBarra(partida = 21.6f, anchosPorSp = anchos, anchoDisponible = 80f, tope = 13.9f), tolerancia)
    }

    @Test
    fun unaEtiquetaDeAnchoCeroCabeConCualquierTamano() {
        assertEquals(14f, tamanoEtiquetasBarra(partida = 21.6f, anchosPorSp = listOf(0f), anchoDisponible = 0f), tolerancia)
    }

    @Test
    fun elEspaciadoYElInterlineadoPasanAEmConElMismoAspectoAlTamanoDePartida() {
        // labelMedium de Material 3 tras Tema.ajustar: 10,8 sp, interlineado 14,4 sp, espaciado 0,5 sp.
        val estilo = TextStyle(fontSize = 10.8.sp, lineHeight = 14.4.sp, letterSpacing = 0.5.sp).conMedidasProporcionales()
        assertTrue(estilo.letterSpacing.isEm)
        assertTrue(estilo.lineHeight.isEm)
        assertEquals(0.5f, estilo.letterSpacing.value * 10.8f, tolerancia)
        assertEquals(14.4f, estilo.lineHeight.value * 10.8f, tolerancia)
    }

    @Test
    fun elEstiloMedidoYElDibujadoTienenElMismoEspaciadoProporcional() {
        // A 100 sp (medida) y al tamaño común (dibujo) el espaciado en em es el mismo: el ancho escala con el tamaño.
        val estilo = TextStyle(fontSize = 10.8.sp, letterSpacing = 0.5.sp).conMedidasProporcionales()
        assertEquals(estilo.letterSpacing, estilo.copy(fontSize = 100.sp).letterSpacing)
        assertEquals(estilo.letterSpacing, estilo.copy(fontSize = 12.5.sp).letterSpacing)
    }

    @Test
    fun losValoresSinEspecificarOEnEmSeConservan() {
        val sinEspecificar = TextStyle(fontSize = 10.8.sp).conMedidasProporcionales()
        assertEquals(TextUnit.Unspecified, sinEspecificar.letterSpacing)
        assertEquals(TextUnit.Unspecified, sinEspecificar.lineHeight)
        val enEm = TextStyle(fontSize = 10.8.sp, letterSpacing = 0.05.em).conMedidasProporcionales()
        assertEquals(0.05.em, enEm.letterSpacing)
    }
}
