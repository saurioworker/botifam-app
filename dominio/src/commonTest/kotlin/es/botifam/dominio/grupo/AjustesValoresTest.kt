package es.botifam.dominio.grupo

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Validacion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalTime

class AjustesValoresTest {
    private fun franja(inicio: LocalTime, fin: LocalTime) =
        (FranjaAlarma.crear(true, inicio, fin) as Validacion.Valido).valor

    @Test
    fun franjaQueCruzaLaMedianoche() {
        val f = franja(LocalTime(23, 0), LocalTime(7, 0))
        assertTrue(f.contiene(LocalTime(2, 0)))
        assertTrue(f.contiene(LocalTime(23, 0)))
        assertFalse(f.contiene(LocalTime(7, 0)))
        assertFalse(f.contiene(LocalTime(22, 59)))
    }

    @Test
    fun franjaDentroDelMismoDia() {
        val f = franja(LocalTime(13, 0), LocalTime(16, 0))
        assertTrue(f.contiene(LocalTime(13, 0)))
        assertFalse(f.contiene(LocalTime(16, 0)))
        assertFalse(f.contiene(LocalTime(2, 0)))
    }

    @Test
    fun franjaConLaMismaHoraDeInicioYFinSeRechaza() {
        assertEquals(
            Validacion.Invalido(ErrorValidacion.FranjaSinDuracion),
            FranjaAlarma.crear(true, LocalTime(8, 0), LocalTime(8, 0)),
        )
    }

    @Test
    fun franjaPropuestaDesactivadaDe23a7() {
        assertFalse(FranjaAlarma.PROPUESTA.activa)
        assertEquals(LocalTime(23, 0), FranjaAlarma.PROPUESTA.inicio)
        assertEquals(LocalTime(7, 0), FranjaAlarma.PROPUESTA.fin)
    }

    @Test
    fun escaladoEntre5y60Minutos() {
        assertTrue(Escalado.crear(true, 5) is Validacion.Valido)
        assertTrue(Escalado.crear(true, 60) is Validacion.Valido)
        assertEquals(Validacion.Invalido(ErrorValidacion.EscaladoFueraDeLimites), Escalado.crear(true, 2))
        assertEquals(Validacion.Invalido(ErrorValidacion.EscaladoFueraDeLimites), Escalado.crear(true, 61))
    }

    @Test
    fun antelacionEntre1y180Dias() {
        assertTrue(AntelacionCaducidad.crear(1) is Validacion.Valido)
        assertTrue(AntelacionCaducidad.crear(180) is Validacion.Valido)
        assertEquals(Validacion.Invalido(ErrorValidacion.AntelacionFueraDeLimites), AntelacionCaducidad.crear(0))
        assertEquals(Validacion.Invalido(ErrorValidacion.AntelacionFueraDeLimites), AntelacionCaducidad.crear(181))
    }
}
