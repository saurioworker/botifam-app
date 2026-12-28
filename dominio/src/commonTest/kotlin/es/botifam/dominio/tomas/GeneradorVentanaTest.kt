package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.PautaProgramada
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** Tests internos de [GeneradorVentana.horarioEnZona] (D-235): casos de diseño fuera de los escenarios. */
class GeneradorVentanaTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val lisboa = TimeZone.of("Europe/Lisbon")
    private val reikiavik = TimeZone.of("Atlantic/Reykjavik")
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad(1000))
    private fun t(pauta: Pauta, programada: PautaProgramada? = null) =
        Tratamiento("t", "m", "med", LocalDate(2026, 11, 1), pauta = pauta, programada = programada)
    private fun utc(s: String) = Instant.parse(s)

    /** 03:30 de Madrid del 28-03-2027: el instante de las 02:30 desplazadas por el adelanto estacional. */
    private val desplazada = utc("2027-03-28T01:30:00Z")

    @Test
    fun sinHuecoDaLoMismoQueLaHoraLocal() {
        val instante = LocalDateTime(2026, 11, 14, 8, 0).toInstant(madrid)
        assertEquals(
            LocalDateTime(2026, 11, 14, 8, 0).toInstant(lisboa),
            GeneradorVentana.horarioEnZona(t(Pauta.HorariosDiarios(listOf(h(8)))), instante, madrid, lisboa),
        )
    }

    @Test
    fun unInstanteQueNoEsDeNingunHorarioUsaLaHoraLocal() {
        // Las 03:30 de Madrid sin horario de las 02:30: pasan a las 03:30 de Reikiavik.
        assertEquals(utc("2027-03-28T03:30:00Z"), GeneradorVentana.horarioEnZona(t(Pauta.HorariosDiarios(listOf(h(8)))), desplazada, madrid, reikiavik))
    }

    @Test
    fun conCambioDePautaProgramadoUsaLaQueRigeEnElInstante() {
        val antes = Pauta.HorariosDiarios(listOf(h(2, 30)))
        val despues = Pauta.HorariosDiarios(listOf(h(9)))
        // Antes de la entrada en vigor rige la vigente, que tiene el horario de las 02:30.
        val tarde = PautaProgramada(despues, utc("2027-03-28T12:00:00Z"))
        assertEquals(utc("2027-03-28T02:30:00Z"), GeneradorVentana.horarioEnZona(t(antes, tarde), desplazada, madrid, reikiavik))
        // Desde la entrada en vigor rige la programada, sin ese horario.
        val pronto = PautaProgramada(despues, utc("2027-03-28T00:00:00Z"))
        assertEquals(utc("2027-03-28T03:30:00Z"), GeneradorVentana.horarioEnZona(t(antes, pronto), desplazada, madrid, reikiavik))
        // Y con la programada de las 02:30 en vigor, la vigente no cuenta.
        val programada0230 = PautaProgramada(antes, utc("2027-03-28T00:00:00Z"))
        assertEquals(utc("2027-03-28T02:30:00Z"), GeneradorVentana.horarioEnZona(t(despues, programada0230), desplazada, madrid, reikiavik))
    }

    @Test
    fun conHoraRepetidaPorElRetrasoReconoceLaPrimeraOcurrencia() {
        // 31-10-2027 en Madrid: las 02:30 se repiten (00:30 y 01:30 UTC); la ventana genera la primera.
        val p = t(Pauta.HorariosDiarios(listOf(h(2, 30))))
        assertEquals(utc("2027-10-31T02:30:00Z"), GeneradorVentana.horarioEnZona(p, utc("2027-10-31T00:30:00Z"), madrid, reikiavik))
        // La segunda no es la del horario: hora local, que también son las 02:30.
        assertEquals(utc("2027-10-31T02:30:00Z"), GeneradorVentana.horarioEnZona(p, utc("2027-10-31T01:30:00Z"), madrid, reikiavik))
        // De vuelta a Madrid, el horario de las 02:30 es la primera ocurrencia.
        assertEquals(utc("2027-10-31T00:30:00Z"), GeneradorVentana.horarioEnZona(p, utc("2027-10-31T02:30:00Z"), reikiavik, madrid))
    }

    @Test
    fun diasDeLaSemanaCicloYCalendarioElDiaDelSalto() {
        val dia = LocalDate(2027, 3, 28) // domingo
        val pautas = listOf(
            Pauta.DiasSemana(setOf(DayOfWeek.SUNDAY), listOf(h(2, 30))),
            Pauta.Ciclo(2, dia, mapOf(1 to listOf(h(2, 30)), 2 to emptyList())),
            Pauta.Calendario(setOf(dia), listOf(h(2, 30))),
        )
        pautas.forEach { assertEquals(utc("2027-03-28T02:30:00Z"), GeneradorVentana.horarioEnZona(t(it), desplazada, madrid, reikiavik), "$it") }
        // Si la pauta no tiene horarios ese día, hora local.
        val lunes = Pauta.DiasSemana(setOf(DayOfWeek.MONDAY), listOf(h(2, 30)))
        assertEquals(utc("2027-03-28T03:30:00Z"), GeneradorVentana.horarioEnZona(t(lunes), desplazada, madrid, reikiavik))
    }

    @Test
    fun conIntervaloUsaLaHoraLocal() {
        val p = t(Pauta.Intervalo(480, Cantidad(1000), desplazada))
        assertEquals(utc("2027-03-28T03:30:00Z"), GeneradorVentana.horarioEnZona(p, desplazada, madrid, reikiavik))
    }
}
