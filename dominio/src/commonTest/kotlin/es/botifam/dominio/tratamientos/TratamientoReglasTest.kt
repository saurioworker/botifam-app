package es.botifam.dominio.tratamientos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.Toma
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/**
 * Tests de reglas de si un tratamiento puede eliminarse (`EliminacionTratamiento.de`, BR-027a, D-186, D-187) y del
 * fin del periodo con que se identifica (`Tratamiento.finDelPeriodo`, D-188). Apartado «Eliminación» de F009.
 */
class TratamientoReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val hoy = LocalDate(2026, 9, 20)
    private fun en(mes: Int, d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, mes, d, hh, mm).toInstant(madrid)
    private val diaria = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1))))

    private fun tratamiento(
        inicio: LocalDate = LocalDate(2026, 9, 1),
        fin: LocalDate? = null,
        finalizadoEn: Instant? = null,
        suspensiones: List<Suspension> = emptyList(),
        aDemanda: Boolean = false,
        id: String = "t",
    ) = Tratamiento(
        id, "ana", "para", inicio, fin, finalizadoEn,
        pauta = if (aDemanda) Pauta.ADemanda else diaria, suspensiones = suspensiones, aDemanda = aDemanda,
    )

    private val finalizadoAMano = tratamiento(finalizadoEn = en(9, 19, 12))

    private var n = 0
    private fun toma(estado: EstadoToma, previsto: Instant = en(9, 2, 8), tratamientoId: String = "t") = Toma(
        "toma-${++n}", tratamientoId, previsto, Cantidad.de(1), "comprimido", estado,
        horaReal = if (estado == EstadoToma.Realizada) previsto else null,
    )

    // ---------- EliminacionTratamiento.de ----------

    /** También D-186. Escenario «Eliminar un tratamiento finalizado» de F009: cuenta las realizadas y omitidas. */
    @Test
    fun br027a_unFinalizadoAManoSinTomasSinResolverPuedeEliminarseConSusRegistros() {
        val tomas = listOf(toma(EstadoToma.Realizada, en(9, 2, 8)), toma(EstadoToma.Omitida, en(9, 3, 8)), toma(EstadoToma.Realizada, en(9, 4, 8)))
        assertEquals(EliminacionTratamiento.Posible(3), EliminacionTratamiento.de(finalizadoAMano, tomas, hoy))
    }

    /** Escenario «Eliminar un tratamiento con un registro» de F009. */
    @Test
    fun f009_unFinalizadoConUnRegistroCuentaUnRegistro() {
        assertEquals(EliminacionTratamiento.Posible(1), EliminacionTratamiento.de(finalizadoAMano, listOf(toma(EstadoToma.Omitida)), hoy))
    }

    /** También BR-085. Escenario «Eliminar un tratamiento sin historial» de F009. */
    @Test
    fun f009_unFinalizadoSinHistorialPuedeEliminarseConCeroRegistros() {
        assertEquals(EliminacionTratamiento.Posible(0), EliminacionTratamiento.de(finalizadoAMano, emptyList(), hoy))
    }

    /** También D-187 (bloque). Escenario «Finalizado por fecha de fin» de F009. */
    @Test
    fun f009_unoConFechaDeFinAyerSinFinalizarAManoPuedeEliminarse() {
        val t = tratamiento(fin = LocalDate(2026, 9, 19))
        assertEquals(EliminacionTratamiento.Posible(1), EliminacionTratamiento.de(t, listOf(toma(EstadoToma.Realizada)), hoy))
    }

    /** Límite de BR-027a: con fecha de fin hoy aún no está finalizado. Escenario «Eliminar no disponible si no está finalizado» de F009. */
    @Test
    fun f009_unoConFechaDeFinHoyNoPuedeEliminarse() {
        assertEquals(EliminacionTratamiento.NoFinalizado, EliminacionTratamiento.de(tratamiento(fin = hoy), emptyList(), hoy))
    }

    /** También D-186. Escenario «Eliminar no disponible si no está finalizado» de F009. */
    @Test
    fun br027a_unActivoNoPuedeEliminarse() {
        assertEquals(EliminacionTratamiento.NoFinalizado, EliminacionTratamiento.de(tratamiento(), listOf(toma(EstadoToma.Realizada)), hoy))
    }

    /** También D-186. Escenario «Eliminar no disponible si no está finalizado» de F009. */
    @Test
    fun br027a_unSuspendidoNoPuedeEliminarse() {
        val t = tratamiento(suspensiones = listOf(Suspension("s", en(9, 15, 0))))
        assertEquals(EliminacionTratamiento.NoFinalizado, EliminacionTratamiento.de(t, emptyList(), hoy))
    }

    /** También D-186, D-057. */
    @Test
    fun br027a_unPendienteDeInicioNoPuedeEliminarse() {
        assertEquals(EliminacionTratamiento.NoFinalizado, EliminacionTratamiento.de(tratamiento(inicio = LocalDate(2026, 9, 25)), emptyList(), hoy))
    }

    /** También D-187(1). Escenario «Finalizado con tomas sin resolver» de F009: una toma de hoy aún pendiente. */
    @Test
    fun br027a_unFinalizadoConUnaPendienteDeHoyNoPuedeEliminarse() {
        val t = tratamiento(finalizadoEn = en(9, 20, 10))
        val tomas = listOf(toma(EstadoToma.Realizada, en(9, 19, 8)), toma(EstadoToma.Pendiente, en(9, 20, 8)))
        assertEquals(EliminacionTratamiento.TomasSinResolver, EliminacionTratamiento.de(t, tomas, hoy))
    }

    /** También D-187(1). Escenario «Finalizado con tomas sin resolver» de F009: una atrasada de un día anterior. */
    @Test
    fun br027a_unFinalizadoConUnaAtrasadaNoPuedeEliminarse() {
        assertEquals(EliminacionTratamiento.TomasSinResolver, EliminacionTratamiento.de(finalizadoAMano, listOf(toma(EstadoToma.Pendiente, en(9, 10, 8))), hoy))
    }

    /** También D-187(1) y bloque: finalizado por fecha de fin con una pendiente de su último día. */
    @Test
    fun br027a_unFinalizadoPorFechaConUnaPendienteDeSuUltimoDiaNoPuedeEliminarse() {
        val t = tratamiento(fin = LocalDate(2026, 9, 19))
        assertEquals(EliminacionTratamiento.TomasSinResolver, EliminacionTratamiento.de(t, listOf(toma(EstadoToma.Pendiente, en(9, 19, 8))), hoy))
    }

    /** Solo cuentan las tomas del propio tratamiento: las de otro, pendientes o resueltas, no bloquean ni suman. */
    @Test
    fun br027a_lasTomasDeOtroTratamientoNoCuentan() {
        val tomas = listOf(toma(EstadoToma.Realizada), toma(EstadoToma.Pendiente, en(9, 20, 8), "otro"), toma(EstadoToma.Omitida, en(9, 3, 8), "otro"))
        assertEquals(EliminacionTratamiento.Posible(1), EliminacionTratamiento.de(finalizadoAMano, tomas, hoy))
    }

    /** También D-152, D-186. El «a demanda» de las tomas no pautadas no se elimina así, aunque esté finalizado. */
    @Test
    fun br027a_elADemandaNoSeEliminaAsi() {
        val t = tratamiento(aDemanda = true, finalizadoEn = en(9, 19, 12))
        assertEquals(EliminacionTratamiento.ADemanda, EliminacionTratamiento.de(t, listOf(toma(EstadoToma.Realizada)), hoy))
    }

    /** Precedencia de BR-027a: el «a demanda» se distingue antes que su estado o sus tomas. */
    @Test
    fun br027a_elADemandaActivoConPendientesSigueSiendoADemanda() {
        val t = tratamiento(aDemanda = true)
        assertEquals(EliminacionTratamiento.ADemanda, EliminacionTratamiento.de(t, listOf(toma(EstadoToma.Pendiente, en(9, 20, 8))), hoy))
    }

    /** Precedencia de BR-027a: no estar finalizado se indica antes que las tomas sin resolver. También D-186. */
    @Test
    fun br027a_unActivoConPendientesNoEstaFinalizado() {
        assertEquals(EliminacionTratamiento.NoFinalizado, EliminacionTratamiento.de(tratamiento(), listOf(toma(EstadoToma.Pendiente, en(9, 20, 8))), hoy))
    }

    // ---------- Tratamiento.finDelPeriodo ----------

    /** D-188(3). Escenario «Dos finalizados del mismo medicamento» de F009: finalizado por su fecha de fin. */
    @Test
    fun d188_conFechaDeFinSinFinalizarAManoElFinEsSuFechaDeFin() {
        assertEquals(LocalDate(2026, 9, 15), tratamiento(inicio = LocalDate(2026, 9, 10), fin = LocalDate(2026, 9, 15)).finDelPeriodo(madrid))
    }

    /** D-188(3). Escenario «Periodo de un finalizado a mano» de F009. */
    @Test
    fun d188_unFinalizadoAManoSinFechaDeFinTerminaElDiaEnQueSeFinalizo() {
        assertEquals(LocalDate(2026, 9, 20), tratamiento(finalizadoEn = en(9, 20, 18)).finDelPeriodo(madrid))
    }

    /** D-188(4). Escenario «Periodo de un finalizado a mano antes de su fecha de fin» de F009. */
    @Test
    fun d188_unFinalizadoAManoAntesDeSuFechaDeFinTerminaElDiaEnQueSeFinalizo() {
        val t = tratamiento(fin = LocalDate(2026, 9, 30), finalizadoEn = en(9, 10, 12))
        assertEquals(LocalDate(2026, 9, 10), t.finDelPeriodo(madrid))
    }

    /** D-188(4), límite: finalizado después de su fecha de fin (por retirada), el fin sigue siendo la fecha de fin. */
    @Test
    fun d188_unFinalizadoDespuesDeSuFechaDeFinTerminaEnSuFechaDeFin() {
        val t = tratamiento(fin = LocalDate(2026, 9, 5), finalizadoEn = en(9, 10, 12))
        assertEquals(LocalDate(2026, 9, 5), t.finDelPeriodo(madrid))
    }

    /** D-188(4): si se finalizó antes de empezar, ese día es el fin (y quien lo muestra lo usa también como inicio). */
    @Test
    fun d188_unFinalizadoAntesDeEmpezarTerminaElDiaEnQueSeFinalizo() {
        val t = tratamiento(inicio = LocalDate(2026, 9, 10), fin = LocalDate(2026, 9, 30), finalizadoEn = en(9, 5, 12))
        assertEquals(LocalDate(2026, 9, 5), t.finDelPeriodo(madrid))
    }

    /** D-188(3), ADR-005: el día de la finalización es el de la zona dada, también cerca de medianoche. */
    @Test
    fun d188_elDiaEnQueSeFinalizoSeTomaEnLaZonaDada() {
        val t = tratamiento(finalizadoEn = Instant.parse("2026-09-19T22:30:00Z")) // 20 sep a las 00:30 en Madrid
        assertEquals(LocalDate(2026, 9, 20), t.finDelPeriodo(madrid))
        assertEquals(LocalDate(2026, 9, 19), t.finDelPeriodo(TimeZone.UTC))
    }

    /** D-188(3): un activo sin fecha de fin no tiene fin («sin fin»). */
    @Test
    fun d188_unActivoSinFechaDeFinNoTieneFin() {
        assertNull(tratamiento().finDelPeriodo(madrid))
    }
}
