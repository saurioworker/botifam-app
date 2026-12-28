package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Tests de reglas de la ventana de tomas (ADR-002) y de la generación según cada pauta. */
class GeneradorVentanaReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun h(hh: Int, mm: Int = 0, d: Long = 1000) = Horario(LocalTime(hh, mm), Cantidad(d))
    private fun t(pauta: Pauta, inicio: LocalDate = LocalDate(2026, 11, 1), fin: LocalDate? = null, finalizado: Instant? = null) =
        Tratamiento("t", "m", "med", inicio, fin, finalizado, pauta = pauta)
    private fun local(i: Instant) = i.toLocalDateTime(madrid)
    private fun en(y: Int, mo: Int, d: Int, hh: Int, mm: Int = 0) = LocalDateTime(y, mo, d, hh, mm).toInstant(madrid)

    /** Ventana de tres días de ADR-002. Escenario de F004: el tratamiento genera las tomas de la ventana. */
    @Test
    fun f004_dosHorariosDiariosSonSeisTomasEnTresDias() {
        val r = GeneradorVentana.faltan(t(Pauta.HorariosDiarios(listOf(h(8), h(20)))), emptyList(), LocalDate(2026, 11, 14), madrid)
        assertEquals(6, r.size)
        assertEquals(LocalDateTime(2026, 11, 14, 8, 0), local(r.first().previsto))
        assertEquals(LocalDateTime(2026, 11, 16, 20, 0), local(r.last().previsto))
    }

    /** ADR-002: generar la ventana dos veces no duplica tomas. */
    @Test
    fun f004_esIdempotente() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(8))))
        val hoy = LocalDate(2026, 11, 14)
        val primeras = GeneradorVentana.faltan(tr, emptyList(), hoy, madrid).mapIndexed { i, p -> Toma("$i", "t", p.previsto, p.dosis, "comprimido") }
        assertTrue(GeneradorVentana.faltan(tr, primeras, hoy, madrid).isEmpty())
    }

    @Test
    fun br032a_diasDeLaSemana() {
        val r = GeneradorVentana.faltan(
            t(Pauta.DiasSemana(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), listOf(h(9)))), emptyList(), LocalDate(2026, 11, 16), madrid,
        ) // lunes 16, martes 17, miércoles 18
        assertEquals(listOf(16, 18), r.map { local(it.previsto).day })
    }

    @Test
    fun br039_cicloDeDosDiasDesdeSuReferencia() {
        val p = Pauta.Ciclo(2, LocalDate(2026, 11, 1), mapOf(1 to listOf(h(8)), 2 to emptyList()))
        val r = GeneradorVentana.faltan(t(p), emptyList(), LocalDate(2026, 11, 14), madrid) // 14 es día 2 (par)
        assertEquals(listOf(15), r.map { local(it.previsto).day })
        assertEquals(2, GeneradorVentana.diaDelCiclo(p, LocalDate(2026, 10, 31)))
    }

    @Test
    fun br039a_calendarioSoloEnLasFechasMarcadasConVariasTomas() {
        val p = Pauta.Calendario(setOf(LocalDate(2026, 11, 14), LocalDate(2026, 11, 16), LocalDate(2026, 12, 1)), listOf(h(8), h(20)))
        val r = GeneradorVentana.faltan(t(p), emptyList(), LocalDate(2026, 11, 14), madrid)
        assertEquals(
            listOf(LocalDateTime(2026, 11, 14, 8, 0), LocalDateTime(2026, 11, 14, 20, 0), LocalDateTime(2026, 11, 16, 8, 0), LocalDateTime(2026, 11, 16, 20, 0)),
            r.map { local(it.previsto) },
        )
        // Pasada la última fecha no hay tomas, aunque el tratamiento siga activo.
        assertTrue(GeneradorVentana.faltan(t(p), emptyList(), LocalDate(2026, 12, 2), madrid).isEmpty())
    }

    /** También BR-032a, D-058: horarios distintos según el día con un ciclo de 7 días. */
    @Test
    fun br039_cicloDeSieteDiasConHorariosDistintosPorDia() {
        // Referencia lunes 16-11: de lunes a viernes 08:00, sábado y domingo 10:00.
        val p = Pauta.Ciclo(7, LocalDate(2026, 11, 16), (1..7).associateWith { if (it <= 5) listOf(h(8)) else listOf(h(10)) })
        val r = GeneradorVentana.faltan(t(p), emptyList(), LocalDate(2026, 11, 20), madrid) // vie, sáb, dom
        assertEquals(listOf(8, 10, 10), r.map { local(it.previsto).hour })
    }

    /** También BR-026. */
    @Test
    fun br023a_nadaAntesDelInicioNiDespuesDelFin() {
        val r = GeneradorVentana.faltan(
            t(Pauta.HorariosDiarios(listOf(h(8))), inicio = LocalDate(2026, 11, 15), fin = LocalDate(2026, 11, 15)),
            emptyList(), LocalDate(2026, 11, 14), madrid,
        )
        assertEquals(listOf(15), r.map { local(it.previsto).day })
    }

    @Test
    fun br026_nadaDesdeLaFinalizacion() {
        val r = GeneradorVentana.faltan(
            t(Pauta.HorariosDiarios(listOf(h(8), h(20))), finalizado = en(2026, 11, 14, 12)), emptyList(), LocalDate(2026, 11, 14), madrid,
        )
        assertEquals(listOf(LocalDateTime(2026, 11, 14, 8, 0)), r.map { local(it.previsto) })
    }

    @Test
    fun br036a_horarioInexistentePorAdelantoDeHora() {
        // 29-03-2026: en Madrid se pasa de 02:00 a 03:00.
        val r = GeneradorVentana.faltan(t(Pauta.HorariosDiarios(listOf(h(2, 30))), inicio = LocalDate(2026, 3, 1)), emptyList(), LocalDate(2026, 3, 29), madrid)
        assertEquals(LocalTime(3, 30), local(r.first().previsto).time)
        assertEquals(LocalTime(2, 30), local(r[1].previsto).time)
    }

    @Test
    fun br036a_horarioRepetidoPorRetrasoDeHoraUnaSolaToma() {
        // 25-10-2026: en Madrid se vuelve de 03:00 a 02:00; las 02:30 ocurren dos veces.
        val r = GeneradorVentana.faltan(t(Pauta.HorariosDiarios(listOf(h(2, 30))), inicio = LocalDate(2026, 10, 1)), emptyList(), LocalDate(2026, 10, 25), madrid)
        assertEquals(3, r.size)
        assertEquals(Instant.parse("2026-10-25T00:30:00Z"), r.first().previsto) // primera ocurrencia (UTC+2)
    }

    /**
     * D-235(1): el 28-03-2027 la toma de las 02:30 de Madrid cae a las 03:30 (01:30 UTC); su horario en Reikiavik
     * son las 02:30 (02:30 UTC), no las 03:30. También BR-036a, BR-036c, D-032, D-231(1). Base de los escenarios
     * «Cambio de zona con la toma del día desplazada por el adelanto estacional…» de F005.
     */
    @Test
    fun d235_elHorarioDesplazadoPorElAdelantoEstacionalPasaALaHoraDeLaPautaEnLaNuevaZona() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(2, 30))), inicio = LocalDate(2027, 3, 1))
        val desplazada = LocalDateTime(2027, 3, 28, 3, 30).toInstant(madrid)
        assertEquals(Instant.parse("2027-03-28T01:30:00Z"), desplazada)
        assertEquals(
            Instant.parse("2027-03-28T02:30:00Z"),
            GeneradorVentana.horarioEnZona(tr, desplazada, madrid, TimeZone.of("Atlantic/Reykjavik")),
        )
    }

    /** También BR-038. */
    @Test
    fun br038a_intervaloSoloLaSiguiente() {
        val p = Pauta.Intervalo(480, Cantidad(1000), en(2026, 11, 14, 9))
        val tr = t(p)
        val hoy = LocalDate(2026, 11, 14)
        val primera = GeneradorVentana.faltan(tr, emptyList(), hoy, madrid)
        assertEquals(listOf(en(2026, 11, 14, 9)), primera.map { it.previsto })
        val pendiente = Toma("1", "t", primera.single().previsto, Cantidad(1000), "c")
        assertTrue(GeneradorVentana.faltan(tr, listOf(pendiente), hoy, madrid).isEmpty())
        val realizada = pendiente.copy(estado = EstadoToma.Realizada, horaReal = en(2026, 11, 14, 9, 30))
        assertEquals(listOf(en(2026, 11, 14, 17, 30)), GeneradorVentana.faltan(tr, listOf(realizada), hoy, madrid).map { it.previsto })
        val omitida = pendiente.copy(estado = EstadoToma.Omitida)
        assertEquals(listOf(en(2026, 11, 14, 17)), GeneradorVentana.faltan(tr, listOf(omitida), hoy, madrid).map { it.previsto })
    }

    /** También BR-038, D-029. */
    @Test
    fun br037_intervaloQueCruzaElCambioDeHora() {
        // Realizada a las 23:00 del 28-03; 8 h reales después son las 08:00 locales del 29 (D-029, C4).
        val p = Pauta.Intervalo(480, Cantidad(1000), en(2026, 3, 28, 23))
        val hecha = Toma("1", "t", en(2026, 3, 28, 23), Cantidad(1000), "c", EstadoToma.Realizada, en(2026, 3, 28, 23))
        val r = GeneradorVentana.faltan(t(p, inicio = LocalDate(2026, 3, 28)), listOf(hecha), LocalDate(2026, 3, 29), madrid)
        assertEquals(LocalDateTime(2026, 3, 29, 8, 0), local(r.single().previsto))
    }
}

/** Tests de reglas de la ventana con tomas pospuestas (BR-046b, D-160, ADR-002). */
class VentanaConTomaPospuestaReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)

    /** Escenarios «La toma no vuelve a su hora original» de F007 y «Toma pospuesta en Hoy» de F006: la hora de la pauta queda ocupada. */
    @Test
    fun br046b_unaTomaPospuestaOcupaLaHoraQueLeDabaLaPauta() {
        val t = Tratamiento("t", "m", "med", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad(1000)))))
        val pospuesta = Toma("a", "t", en(14, 11), Cantidad(1000), "comprimido", previstoPauta = en(14, 9))
        val r = GeneradorVentana.faltan(t, listOf(pospuesta), LocalDate(2026, 11, 14), madrid)
        assertEquals(listOf(en(15, 9), en(16, 9)), r.map { it.previsto })
    }
}
