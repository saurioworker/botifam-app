package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** Tests de diseño interno de `Aplazamiento`: truncado de la base de los atajos y orden de los motivos. */
class AplazamientoTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val diaria = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad(1000)), Horario(LocalTime(21, 0), Cantidad(1000))))
    private fun tr(finalizadoEn: Instant? = null, suspensiones: List<Suspension> = emptyList()) =
        Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 1), finalizadoEn = finalizadoEn, pauta = diaria, suspensiones = suspensiones)
    private fun toma(previsto: Instant, estado: EstadoToma = EstadoToma.Pendiente) = Toma("a", "t", previsto, Cantidad(1000), "comprimido", estado)

    @Test
    fun laBaseDeLosAtajosSeTruncaAlMinutoSiLaHoraPrevistaYaPaso() {
        assertEquals(en(14, 12, 5), Aplazamiento.baseAtajos(toma(en(14, 9)), en(14, 12, 5) + 37.seconds))
    }

    @Test
    fun laBaseDeLosAtajosEsLaHoraPrevistaSiAunNoHaLlegado() {
        assertEquals(en(14, 20), Aplazamiento.baseAtajos(toma(en(14, 20)), en(14, 19) + 37.seconds))
    }

    @Test
    fun losMotivosSeCompruebanEnOrden() {
        val ahora = en(15, 22)
        val suspendido = tr(suspensiones = listOf(Suspension("s", en(15, 0))))
        val finalizadoYSuspendido = suspendido.copy(finalizadoEn = en(15, 1))
        fun motivo(t: Toma, tr: Tratamiento) = (Aplazamiento.opciones(t, tr, listOf(t), ahora, madrid) as OpcionesPosponer.NoPosible).motivo
        // Resuelta antes que finalizado; finalizado antes que suspendido; suspendido antes que de otro día;
        // de otro día antes que vencida.
        assertEquals(MotivoNoPosponible.Resuelta, motivo(toma(en(14, 9), EstadoToma.Omitida), finalizadoYSuspendido))
        assertEquals(MotivoNoPosponible.Finalizado, motivo(toma(en(14, 9)), finalizadoYSuspendido))
        assertEquals(MotivoNoPosponible.Suspendido, motivo(toma(en(14, 9)), suspendido))
        assertEquals(MotivoNoPosponible.NoEsDeHoy, motivo(toma(en(14, 9)), tr()))
        assertEquals(MotivoNoPosponible.Vencida, motivo(toma(en(15, 9)), tr()))
    }
}
