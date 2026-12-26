package es.botifam.dominio.avisos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** Tests de diseño interno de `AlarmaDeToma.revisar`: orden de evaluación del vencimiento. */
class AlarmaDeTomaTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad.de(1))
    private fun diaria(id: String, vararg horarios: Horario) =
        Tratamiento(id, "m", "med", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(horarios.toList()), conAlarma = true)

    /** Ana vence a las 03:30; Luis, a las 09:00. */
    private val deAna = diaria("ta", h(3), h(3, 30))
    private val deLuis = diaria("tl", h(3), h(9))
    private val a = Toma("a", "ta", en(14, 3), Cantidad.de(1), "comprimido")
    private val l = Toma("l", "tl", en(14, 3), Cantidad.de(1), "comprimido")
    private val enA = TomaEnAlarma("a", en(14, 3))
    private val enL = TomaEnAlarma("l", en(14, 3))

    @Test
    fun unaTomaYaVencidaQueSeResuelveSaleSinSilenciar() {
        // El aviso de vencida se retrasó: la toma de Ana sigue listada a las 03:40 y se realiza entonces.
        val realizada = a.copy(estado = EstadoToma.Realizada, horaReal = en(14, 3, 40))
        assertEquals(
            RevisionAlarma(listOf(enL), silenciar = false),
            AlarmaDeToma.revisar(listOf(enA, enL), listOf(realizada, l), listOf(deAna, deLuis), en(14, 3, 40), madrid),
        )
    }

    @Test
    fun unaTomaYaVencidaQueSePosponeSaleSinSilenciar() {
        val pospuesta = a.copy(previsto = en(14, 4), previstoPauta = en(14, 3))
        assertEquals(
            RevisionAlarma(listOf(enL), silenciar = false),
            AlarmaDeToma.revisar(listOf(enA, enL), listOf(pospuesta, l), listOf(deAna, deLuis), en(14, 3, 40), madrid),
        )
    }

    @Test
    fun unaTomaSinVencerQueSeResuelveSaleYSilencia() {
        val realizada = a.copy(estado = EstadoToma.Realizada, horaReal = en(14, 3, 10))
        assertEquals(
            RevisionAlarma(listOf(enL), silenciar = true),
            AlarmaDeToma.revisar(listOf(enA, enL), listOf(realizada, l), listOf(deAna, deLuis), en(14, 3, 10), madrid),
        )
    }

    @Test
    fun unaTomaEliminadaSilenciaAunqueHayaPasadoSuHora() {
        assertEquals(
            RevisionAlarma(listOf(enL), silenciar = true),
            AlarmaDeToma.revisar(listOf(enA, enL), listOf(l), listOf(deAna, deLuis), en(14, 3, 40), madrid),
        )
    }
}
