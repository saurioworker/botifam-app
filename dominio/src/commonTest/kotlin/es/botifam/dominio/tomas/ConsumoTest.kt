package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.Envase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

class ConsumoTest {
    private val ahora = Instant.parse("2026-11-14T10:00:00Z")
    private fun e(id: String, u: Long, cad: YearMonth, alta: String = "2026-11-01T00:00:00Z") =
        Envase(id, "m", Cantidad(u * 1000), cad, Instant.parse(alta))
    private val a = e("a", 2, YearMonth(2027, 1))
    private val b = e("b", 20, YearMonth(2028, 1))

    @Test
    fun consumePrimeroElQueAntesCaducaYContinua() {
        val p = CalculoConsumo.planificar(Cantidad.de(3), listOf(a, b), null, ahora)
        assertEquals(listOf("a" to Cantidad.de(2), "b" to Cantidad.de(1)), p.consumos.map { it.first.id to it.second })
        assertEquals(Cantidad.de(19), p.quedan)
        assertFalse(p.insuficiente)
        assertTrue(p.envases.all { it.ajustadoEn == null })
    }

    @Test
    fun sinExistenciasSuficientesNoQuedaNegativo() {
        val p = CalculoConsumo.planificar(Cantidad.de(3), listOf(a), null, ahora)
        assertTrue(p.insuficiente)
        assertEquals(Cantidad.CERO, p.quedan)
        assertEquals(Cantidad.CERO, p.envases.single().cantidad)
    }

    @Test
    fun stockIndicadoMenorSeDescuentaEnOrdenFefo() {
        // Calculado: a=1, b=20 (21). Indicado 15: faltan 6 → a pasa a 0 y b a 15.
        val p = CalculoConsumo.planificar(Cantidad.de(1), listOf(a, b), Cantidad.de(15), ahora)
        val porId = p.envases.associateBy { it.id }
        assertEquals(Cantidad.CERO, porId.getValue("a").cantidad)
        assertEquals(Cantidad.de(15), porId.getValue("b").cantidad)
        assertEquals(ahora, porId.getValue("a").ajustadoEn)
        assertEquals(ahora, porId.getValue("b").ajustadoEn)
        assertEquals(Cantidad.de(15), p.quedan)
    }

    @Test
    fun stockIndicadoMayorSeSumaAlQueAntesCaduca() {
        val p = CalculoConsumo.planificar(Cantidad.de(1), listOf(a, b), Cantidad.de(25), ahora)
        val porId = p.envases.associateBy { it.id }
        assertEquals(Cantidad.de(5), porId.getValue("a").cantidad)
        assertEquals(ahora, porId.getValue("a").ajustadoEn)
        assertEquals(false, "b" in porId) // sin cambios: no se devuelve
        assertEquals(Cantidad.de(25), p.quedan)
    }

    @Test
    fun utilizablesExcluyeCaducadosYRetiradosYOrdenaFefo() {
        val caducado = e("c", 5, YearMonth(2026, 9))
        val retirado = e("r", 5, YearMonth(2026, 12)).copy(retiradoEn = ahora)
        val mismoMesMasNuevo = e("n", 5, YearMonth(2027, 1), alta = "2026-11-10T00:00:00Z")
        val r = CalculoConsumo.utilizables(listOf(b, mismoMesMasNuevo, caducado, retirado, a), "m", LocalDate(2026, 11, 14))
        assertEquals(listOf("a", "n", "b"), r.map { it.id })
    }
}
