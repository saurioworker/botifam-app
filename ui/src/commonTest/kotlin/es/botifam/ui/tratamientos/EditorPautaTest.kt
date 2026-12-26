package es.botifam.ui.tratamientos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.tratamientos.Pauta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

class EditorPautaTest {
    private val zona = TimeZone.of("Europe/Madrid")
    private val inicio = Instant.parse("2026-11-13T23:00:00Z") // 14-11 00:00 en Madrid
    private val base = EditorPautaEstado.nuevo(LocalDate(2026, 11, 14), Instant.parse("2026-11-14T10:00:00Z"), zona)

    @Test
    fun horariosConFracciones() {
        val ed = base.copy(horarios = listOf(FilaHorario(LocalTime(8, 0), "1"), FilaHorario(LocalTime(20, 0), "1/2")))
        val (pauta, errores) = ed.construir(zona, inicio)
        assertEquals(emptyList(), errores)
        val p = assertIs<Pauta.HorariosDiarios>(pauta)
        assertEquals(listOf(Cantidad(1000), Cantidad(500)), p.horarios.map { it.dosis })
    }

    @Test
    fun dosisIlegibleSeRechaza() {
        val (pauta, errores) = base.copy(horarios = listOf(FilaHorario(LocalTime(8, 0), "medio"))).construir(zona, inicio)
        assertNull(pauta)
        assertEquals(listOf(ErrorValidacion.DosisInvalida), errores)
    }

    @Test
    fun semanalSinDiasSeRechaza() {
        val (_, errores) = base.copy(modalidad = Modalidad.Semanal).construir(zona, inicio)
        assertEquals(listOf(ErrorValidacion.SinDias), errores)
        val (pauta, _) = base.copy(modalidad = Modalidad.Semanal, dias = setOf(DayOfWeek.MONDAY)).construir(zona, inicio)
        assertIs<Pauta.DiasSemana>(pauta)
    }

    @Test
    fun intervaloConPrimeraTomaEnLaZonaLocal() {
        val ed = base.copy(modalidad = Modalidad.Intervalo, horas = "7", minutos = "30", primeraHora = LocalTime(15, 0))
        val p = assertIs<Pauta.Intervalo>(ed.construir(zona, inicio).first)
        assertEquals(450, p.minutos)
        assertEquals(Instant.parse("2026-11-14T14:00:00Z"), p.primeraToma)
        assertEquals(listOf(ErrorValidacion.IntervaloNulo), base.copy(modalidad = Modalidad.Intervalo, horas = "0", minutos = "0").construir(zona, inicio).second)
    }

    @Test
    fun primeraTomaAnteriorAlInicioSeRechaza() {
        val ed = base.copy(modalidad = Modalidad.Intervalo, primeraFecha = LocalDate(2026, 11, 13))
        assertEquals(listOf(ErrorValidacion.PrimeraTomaAnteriorAlInicio), ed.construir(zona, inicio).second)
    }

    @Test
    fun cicloDeDosDiasConUnDiaSinTomas() {
        val ed = base.copy(modalidad = Modalidad.Ciclo, cicloDias = "2")
        val p = assertIs<Pauta.Ciclo>(ed.construir(zona, inicio).first)
        assertEquals(2, p.dias)
        assertEquals(emptyList(), p.porDia.getValue(2))
    }

    @Test
    fun volverAEditarConservaLaPauta() {
        val original = Pauta.Intervalo(480, Cantidad(500), Instant.parse("2026-11-14T14:00:00Z"))
        val ed = EditorPautaEstado.desde(original, base, zona)
        assertEquals("1/2", ed.dosisIntervalo)
        assertEquals(original, ed.construir(zona, inicio).first)
    }

    @Test
    fun calendarioConVariasTomasLosDiasMarcados() {
        val dias = setOf(LocalDate(2026, 11, 16), LocalDate(2026, 11, 17), LocalDate(2026, 12, 14))
        val ed = base.copy(
            modalidad = Modalidad.Calendario, fechas = dias,
            horarios = listOf(FilaHorario(LocalTime(8, 0), "1"), FilaHorario(LocalTime(20, 0), "1")),
        )
        val p = assertIs<Pauta.Calendario>(ed.construir(zona, inicio).first)
        assertEquals(dias, p.fechas)
        assertEquals(2, p.horarios.size)
        assertEquals(p, EditorPautaEstado.desde(p, base, zona).construir(zona, inicio).first)
        // Sin días marcados desde hoy no hay pauta.
        val pasado = base.copy(modalidad = Modalidad.Calendario, fechas = setOf(LocalDate(2026, 11, 10)))
        assertEquals(listOf(ErrorValidacion.CalendarioSinDiasFuturos), pasado.construir(zona, inicio).second)
    }
}
