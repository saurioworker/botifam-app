package es.botifam.dominio.avisos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.Toma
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

/** Tests de reglas del momento del recordatorio y del vencimiento de las tomas (BR-090b, BR-046a). */
class PlanAvisosReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private fun h(hh: Int) = Horario(LocalTime(hh, 0), Cantidad(1000))
    private fun t(pauta: Pauta, fin: LocalDate? = null) = Tratamiento("t", "m", "med", LocalDate(2026, 11, 1), fin, pauta = pauta)
    private fun toma(id: String, previsto: Instant, estado: EstadoToma = EstadoToma.Pendiente) =
        Toma(id, "t", previsto, Cantidad(1000), "comprimido", estado)

    /** También BR-090b, D-042, D-113. */
    @Test
    fun br046a_recordatorioYVencimientoAlLlegarLaSiguiente() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(8), h(20))))
        val tomas = listOf(toma("a", en(14, 8)), toma("b", en(14, 20)))
        val plan = PlanAvisos.calcular(tomas, listOf(tr), en(14, 7), madrid)
        assertEquals(
            setOf(
                Aviso(en(14, 8), TipoAviso.Recordatorio, "a"),
                Aviso(en(14, 20), TipoAviso.Recordatorio, "b"),
                Aviso(en(14, 20), TipoAviso.Vencida, "a"),
                Aviso(en(15, 8), TipoAviso.Vencida, "b"), // la siguiente aún no está generada: se calcula con la pauta
            ),
            plan.toSet(),
        )
    }

    /** También BR-046a, D-042. */
    @Test
    fun br090b_noSeAvisaLoQueYaPasoNiLoResuelto() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(8), h(20))))
        val tomas = listOf(toma("a", en(14, 8)), toma("b", en(14, 20), EstadoToma.Realizada))
        val plan = PlanAvisos.calcular(tomas, listOf(tr), en(14, 10), madrid)
        // Vence a la hora de la siguiente toma, aunque esta ya esté resuelta (D-042).
        assertEquals(listOf(Aviso(en(14, 20), TipoAviso.Vencida, "a")), plan)
    }

    /** También BR-090b. */
    @Test
    fun br046a_intervaloVenceConElIntervalo() {
        val tr = t(Pauta.Intervalo(480, Cantidad(1000), en(14, 9)))
        val plan = PlanAvisos.calcular(listOf(toma("a", en(14, 9))), listOf(tr), en(14, 8), madrid)
        assertEquals(listOf(Aviso(en(14, 9), TipoAviso.Recordatorio, "a"), Aviso(en(14, 17), TipoAviso.Vencida, "a")), plan)
    }

    /** También D-093. */
    @Test
    fun br046a_sinTomaSiguienteVenceA24Horas() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(8))), fin = LocalDate(2026, 11, 14))
        assertEquals(en(15, 8), PlanAvisos.vencimiento(toma("a", en(14, 8)), tr, emptyList(), madrid))
    }

    /** También D-113. */
    @Test
    fun br046a_diasDeLaSemanaVencenAlSiguienteDiaMarcado() {
        // Lunes y jueves 09:00: la del lunes 16 vence el jueves 19 a las 09:00.
        val tr = t(Pauta.DiasSemana(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), listOf(h(9))))
        assertEquals(en(19, 9), PlanAvisos.vencimiento(toma("a", en(16, 9)), tr, emptyList(), madrid))
    }
}

/** Tests de reglas de la alarma de toma, la franja y el escalado (BR-094, BR-094a, BR-095, BR-097, BR-098). */
class AlarmaDeTomaReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private fun h(hh: Int) = Horario(LocalTime(hh, 0), Cantidad(1000))
    private fun t(id: String, conAlarma: Boolean, vararg horas: Int) =
        Tratamiento(id, "m", "med", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(horas.map { h(it) }), conAlarma = conAlarma)
    private fun toma(id: String, tr: String, previsto: Instant) = Toma(id, tr, previsto, Cantidad(1000), "comprimido")
    private fun franja(activa: Boolean, ini: Int = 23, fin: Int = 7) =
        es.botifam.dominio.grupo.FranjaAlarma.crear(activa, LocalTime(ini, 0), LocalTime(fin, 0)).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }
    private fun escalado(activo: Boolean, min: Int = 15) =
        es.botifam.dominio.grupo.Escalado.crear(activo, min).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }
    private val ahora = en(14, 12)

    private fun plan(tomas: List<Toma>, ts: List<Tratamiento>, ajustes: AjustesAlarma, disponible: Boolean = true) =
        PlanAvisos.calcular(tomas, ts, ahora, madrid, ajustes, disponible).filter { it.tipo != TipoAviso.Vencida }

    /** También BR-095. */
    @Test
    fun br094_alarmaNocturnaDentroDeLaFranja() {
        val tr = t("t", true, 3)
        val r = plan(listOf(toma("a", "t", en(15, 3))), listOf(tr), AjustesAlarma(franja(true), escalado(false)))
        assertEquals(listOf(Aviso(en(15, 3), TipoAviso.Alarma, "a")), r)
    }

    /** También BR-095. */
    @Test
    fun br094_franjaDesactivadaOTratamientoSinMarcarOFueraDeLaFranjaEsRecordatorio() {
        val marcado = t("t", true, 3, 7)
        val sinMarcar = t("s", false, 23)
        val tomas = listOf(toma("a", "t", en(15, 3)), toma("b", "t", en(15, 7)), toma("c", "s", en(14, 23)))
        assertEquals(setOf(TipoAviso.Recordatorio), plan(tomas, listOf(marcado, sinMarcar), AjustesAlarma(franja(false), escalado(false))).map { it.tipo }.toSet())
        val conFranja = plan(tomas, listOf(marcado, sinMarcar), AjustesAlarma(franja(true), escalado(false))).associate { it.tomaId to it.tipo }
        assertEquals(TipoAviso.Alarma, conFranja["a"])
        assertEquals(TipoAviso.Recordatorio, conFranja["b"]) // las 07:00 quedan fuera (BR-095)
        assertEquals(TipoAviso.Recordatorio, conFranja["c"])
    }

    /** También BR-094a: sin alarma disponible tampoco hay escalado. */
    @Test
    fun br098_sinAlarmaDisponibleTodoEsRecordatorio() {
        val r = plan(listOf(toma("a", "t", en(15, 3))), listOf(t("t", true, 3)), AjustesAlarma(franja(true), escalado(true)), disponible = false)
        assertEquals(listOf(Aviso(en(15, 3), TipoAviso.Recordatorio, "a")), r)
    }

    @Test
    fun br094a_escaladoFueraDeLaFranja() {
        val r = plan(listOf(toma("a", "t", en(14, 13))), listOf(t("t", true, 13)), AjustesAlarma(franja(true), escalado(true, 15)))
        assertEquals(listOf(Aviso(en(14, 13), TipoAviso.Recordatorio, "a"), Aviso(en(14, 13, 15), TipoAviso.Alarma, "a")), r)
    }

    /** También BR-094. */
    @Test
    fun br094a_escaladoConLaFranjaDesactivadaYSinEscaladoDentroDeLaFranja() {
        val tomas = listOf(toma("a", "t", en(15, 3)))
        val sinFranja = plan(tomas, listOf(t("t", true, 3)), AjustesAlarma(franja(false), escalado(true, 15)))
        assertEquals(listOf(TipoAviso.Recordatorio, TipoAviso.Alarma), sinFranja.map { it.tipo })
        val conFranja = plan(tomas, listOf(t("t", true, 3)), AjustesAlarma(franja(true), escalado(true, 15)))
        assertEquals(listOf(Aviso(en(15, 3), TipoAviso.Alarma, "a")), conFranja) // ya suena como alarma: no escala
    }

    /** También BR-099: no hay escalado para una toma ya vencida. */
    @Test
    fun br094a_noEscalaSiVenceAntes() {
        // Cada hora: vence a la hora siguiente, antes de los 60 minutos de escalado.
        val tr = Tratamiento("t", "m", "med", LocalDate(2026, 11, 1), pauta = Pauta.Intervalo(30, Cantidad(1000), en(14, 13)), conAlarma = true)
        val r = plan(listOf(toma("a", "t", en(14, 13))), listOf(tr), AjustesAlarma(franja(false), escalado(true, 60)))
        assertEquals(listOf(TipoAviso.Recordatorio), r.map { it.tipo })
    }

    @Test
    fun br094a_unEscaladoPasadoNoVuelveASonar() {
        // Detenida a las 13:16: el escalado de las 13:15 ya pasó y no se reprograma (BR-094a).
        val r = PlanAvisos.calcular(listOf(toma("a", "t", en(14, 13))), listOf(t("t", true, 13)), en(14, 13, 16), madrid,
            AjustesAlarma(franja(false), escalado(true, 15)), true)
        assertTrue(r.none { it.tipo == TipoAviso.Alarma })
    }

    @Test
    fun br097_alarmasSimultaneasCompartenInstante() {
        val tomas = listOf(toma("a", "t", en(15, 3)), toma("b", "u", en(15, 3)))
        val r = plan(tomas, listOf(t("t", true, 3), t("u", true, 3)), AjustesAlarma(franja(true), escalado(false)))
        assertEquals(1, r.map { it.instante }.distinct().size)
        assertEquals(2, r.size)
    }

    /** También BR-094, D-146. */
    @Test
    fun br095_laFranjaEsDeCadaMiembro() {
        // D-146: a las 03:00, la toma de Ana (franja activa) suena como alarma; la de Luis (sin franja), no.
        val deAna = Tratamiento("ta", "ana", "med", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(h(3))), conAlarma = true)
        val deLuis = Tratamiento("tl", "luis", "med", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(h(3))), conAlarma = true)
        val ajustes = AjustesAlarma(franja(false), escalado(false), mapOf("ana" to franja(true), "luis" to franja(false)))
        val r = plan(listOf(toma("a", "ta", en(15, 3)), toma("l", "tl", en(15, 3))), listOf(deAna, deLuis), ajustes)
            .filter { it.instante == en(15, 3) }.associate { it.tomaId to it.tipo }
        assertEquals(mapOf("a" to TipoAviso.Alarma, "l" to TipoAviso.Recordatorio), r)
    }

    /**
     * Escenario «Silenciar una alarma de escalado» de F010 (reescrito, regresión): silenciada a las 10:16 la alarma
     * de escalado de las 10:15 de la toma de las 10:00, la toma sigue pendiente y no vuelve a escalar. También
     * D-047, D-178(5).
     */
    @Test
    fun br094a_trasSilenciarLaAlarmaDeEscaladoNoVuelveAEscalar() {
        val r = PlanAvisos.calcular(listOf(toma("a", "t", en(14, 10))), listOf(t("t", true, 10, 21)), en(14, 10, 16), madrid,
            AjustesAlarma(franja(false), escalado(true, 15)), true)
        assertTrue(r.none { it.tomaId == "a" && it.tipo == TipoAviso.Alarma })
    }

    /**
     * Escenario «Escalar de nuevo tras silenciar» de F010 (reescrito, regresión): silenciada la alarma de escalado
     * de las 09:15 y pospuesta la toma a las 11:00, vuelve a escalar a las 11:15. También D-161, D-178(5).
     */
    @Test
    fun br094a_trasSilenciarYPosponerLaTomaVuelveAEscalar() {
        val pospuesta = toma("a", "t", en(14, 11)).copy(previstoPauta = en(14, 9))
        val r = PlanAvisos.calcular(listOf(pospuesta, toma("b", "t", en(14, 21))), listOf(t("t", true, 9, 21)), en(14, 9, 20), madrid,
            AjustesAlarma(franja(false), escalado(true, 15)), true)
        assertEquals(listOf(Aviso(en(14, 11, 15), TipoAviso.Alarma, "a")), r.filter { it.tomaId == "a" && it.tipo == TipoAviso.Alarma })
    }
}

/**
 * Tests de reglas de los avisos de una toma pospuesta (BR-046a, BR-090b, BR-094, BR-094a, D-160, D-161):
 * vencimiento con la hora de la pauta, recordatorio, alarma y escalado a la nueva hora. Escenarios de F007 y F010.
 */
class AvisosDeTomaPospuestaReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private fun h(hh: Int) = Horario(LocalTime(hh, 0), Cantidad(1000))
    private fun t(pauta: Pauta, fin: LocalDate? = null, conAlarma: Boolean = false) =
        Tratamiento("t", "ana", "med", LocalDate(2026, 11, 1), fin, pauta = pauta, conAlarma = conAlarma)
    private fun toma(id: String, previsto: Instant, previstoPauta: Instant? = null, estado: EstadoToma = EstadoToma.Pendiente) =
        Toma(id, "t", previsto, Cantidad(1000), "comprimido", estado, previstoPauta = previstoPauta)
    private fun franja(activa: Boolean) =
        es.botifam.dominio.grupo.FranjaAlarma.crear(activa, LocalTime(23, 0), LocalTime(7, 0)).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }
    private fun escalado(activo: Boolean, min: Int = 15) =
        es.botifam.dominio.grupo.Escalado.crear(activo, min).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }

    /** Escenario «Posponer la siguiente no cambia el vencimiento de la anterior» de F007. También BR-046b, D-160. */
    @Test
    fun br046a_posponerLaSiguienteNoCambiaElVencimientoDeLaAnterior() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(7), h(9), h(11))))
        val siete = toma("a", en(14, 7))
        val del = listOf(siete, toma("b", en(14, 10, 30), previstoPauta = en(14, 9)), toma("c", en(14, 11)))
        assertEquals(en(14, 9), PlanAvisos.vencimiento(siete, tr, del, madrid))
    }

    /** BR-046a y nota de D-093 (C2, pregunta 1): sin toma siguiente, una pospuesta con horario fijo vence 24 h tras la hora de la pauta. */
    @Test
    fun br046a_unaPospuestaSinSiguienteVenceA24HorasDeLaHoraDeLaPauta() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(22))), fin = LocalDate(2026, 11, 14))
        val a = toma("a", en(14, 23, 30), previstoPauta = en(14, 22))
        assertEquals(en(15, 22), PlanAvisos.vencimiento(a, tr, listOf(a), madrid))
    }

    /** D-160: con horario fijo, el vencimiento de la pospuesta sigue siendo la hora de la siguiente; su aviso de vencida no se mueve. */
    @Test
    fun br046a_conHorarioFijoLaPospuestaVenceALaHoraDeLaSiguiente() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(9), h(21))))
        val a = toma("a", en(14, 12), previstoPauta = en(14, 9))
        val tomas = listOf(a, toma("b", en(14, 21)))
        assertEquals(en(14, 21), PlanAvisos.vencimiento(a, tr, tomas, madrid))
        assertEquals(listOf(Aviso(en(14, 21), TipoAviso.Vencida, "a")), PlanAvisos.calcular(tomas, listOf(tr), en(14, 9, 5), madrid).filter { it.tomaId == "a" && it.tipo == TipoAviso.Vencida })
    }

    /** BR-046a, D-160: en un intervalo, el vencimiento de la pospuesta es su nueva hora prevista más el intervalo. */
    @Test
    fun br046a_enUnIntervaloElVencimientoDeLaPospuestaAvanza() {
        val tr = t(Pauta.Intervalo(480, Cantidad(1000), en(14, 8)))
        val a = toma("a", en(14, 11))
        assertEquals(en(14, 19), PlanAvisos.vencimiento(a, tr, listOf(a), madrid))
    }

    /** Escenario «Última toma de un calendario» de F007: pospuesta a las 23:00, vence a las 23:00 de mañana. También D-093. */
    @Test
    fun br046a_laUltimaTomaDeUnCalendarioPospuestaVence24HorasTrasSuNuevaHora() {
        val tr = t(Pauta.Calendario(setOf(LocalDate(2026, 11, 14)), listOf(h(9), h(21))))
        val a = toma("a", en(14, 23), previstoPauta = en(14, 21))
        val del = listOf(toma("m", en(14, 9), estado = EstadoToma.Realizada), a)
        assertEquals(en(15, 23), PlanAvisos.vencimiento(a, tr, del, madrid))
    }

    /** Escenario «Recordatorio de una toma pospuesta» de F010: avisa a su nueva hora y no a la de la pauta (no es una repetición). También D-161. */
    @Test
    fun br090b_unaTomaPospuestaAvisaASuNuevaHora() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(9), h(21))))
        val tomas = listOf(toma("a", en(14, 11), previstoPauta = en(14, 9)), toma("b", en(14, 21)))
        val deA = PlanAvisos.calcular(tomas, listOf(tr), en(14, 8), madrid).filter { it.tomaId == "a" && it.tipo == TipoAviso.Recordatorio }
        assertEquals(listOf(Aviso(en(14, 11), TipoAviso.Recordatorio, "a")), deA)
    }

    /** Escenario «Toma pospuesta a la franja de alarma» de F010. También BR-095, D-161. */
    @Test
    fun br094_unaTomaPospuestaALaFranjaSuenaComoAlarma() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(22))), conAlarma = true)
        val tomas = listOf(toma("a", en(14, 23, 30), previstoPauta = en(14, 22)), toma("b", en(15, 22)))
        val r = PlanAvisos.calcular(tomas, listOf(tr), en(14, 22, 10), madrid, AjustesAlarma(franja(true), escalado(false)), true)
            .filter { it.tomaId == "a" && it.tipo != TipoAviso.Vencida }
        assertEquals(listOf(Aviso(en(14, 23, 30), TipoAviso.Alarma, "a")), r)
    }

    /** Escenario «Posponer detiene el escalado en curso» de F010: no suena a las 09:15 y sí a las 11:15. También D-161. */
    @Test
    fun br094a_posponerLlevaElEscaladoALaNuevaHora() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(9), h(21))), conAlarma = true)
        val tomas = listOf(toma("a", en(14, 11), previstoPauta = en(14, 9)), toma("b", en(14, 21)))
        val r = PlanAvisos.calcular(tomas, listOf(tr), en(14, 9, 5), madrid, AjustesAlarma(franja(false), escalado(true, 15)), true)
            .filter { it.tomaId == "a" && it.tipo == TipoAviso.Alarma }
        assertEquals(listOf(Aviso(en(14, 11, 15), TipoAviso.Alarma, "a")), r)
    }

    /** Escenario «Escalar de nuevo tras detener» de F010: detenida la alarma de las 09:15, la pospuesta vuelve a escalar. También D-161. */
    @Test
    fun br094a_trasDetenerElEscaladoUnaTomaPospuestaVuelveAEscalar() {
        val tr = t(Pauta.HorariosDiarios(listOf(h(9), h(21))), conAlarma = true)
        val tomas = listOf(toma("a", en(14, 11), previstoPauta = en(14, 9)), toma("b", en(14, 21)))
        val r = PlanAvisos.calcular(tomas, listOf(tr), en(14, 9, 20), madrid, AjustesAlarma(franja(false), escalado(true, 15)), true)
            .filter { it.tomaId == "a" && it.tipo == TipoAviso.Alarma }
        assertEquals(listOf(Aviso(en(14, 11, 15), TipoAviso.Alarma, "a")), r)
    }
    /**
     * Nota de D-093 (C2, pregunta 1): en un calendario, una pospuesta sin toma siguiente por una suspensión
     * programada, que no es la última toma de la última fecha marcada, vence 24 h tras su hora de la pauta y no
     * tras su hora pospuesta. Fechas 14 y 20, suspensión del 16 al 25: la de las 21:00 del 14, pospuesta a las
     * 23:00, vence el 15 a las 21:00. También BR-046b, D-160.
     */
    @Test
    fun br046a_enUnCalendarioUnaPospuestaSinSiguientePorSuspensionVence24HorasTrasLaHoraDeLaPauta() {
        val calendario = Pauta.Calendario(setOf(LocalDate(2026, 11, 14), LocalDate(2026, 11, 20)), listOf(h(9), h(21)))
        val suspension = es.botifam.dominio.tratamientos.Suspension("s", en(16, 0), hasta = LocalDate(2026, 11, 25))
        val tr = t(calendario).copy(suspensiones = listOf(suspension))
        val a = toma("a", en(14, 23), previstoPauta = en(14, 21))
        val del = listOf(toma("m", en(14, 9), estado = EstadoToma.Realizada), a)
        assertEquals(en(15, 21), PlanAvisos.vencimiento(a, tr, del, madrid))
    }

    /**
     * Nota de D-093 (C2, pregunta 1): en un calendario, una pospuesta sin toma siguiente por el fin del tratamiento,
     * que no es la última toma de la última fecha marcada, vence 24 h tras su hora de la pauta. Fechas 14 y 20, fin
     * el 17: la de las 21:00 del 14, pospuesta a las 23:00, vence el 15 a las 21:00. También BR-046b, D-160.
     */
    @Test
    fun br046a_enUnCalendarioUnaPospuestaSinSiguientePorElFinVence24HorasTrasLaHoraDeLaPauta() {
        val calendario = Pauta.Calendario(setOf(LocalDate(2026, 11, 14), LocalDate(2026, 11, 20)), listOf(h(9), h(21)))
        val tr = t(calendario, fin = LocalDate(2026, 11, 17))
        val a = toma("a", en(14, 23), previstoPauta = en(14, 21))
        val del = listOf(toma("m", en(14, 9), estado = EstadoToma.Realizada), a)
        assertEquals(en(15, 21), PlanAvisos.vencimiento(a, tr, del, madrid))
    }
}

/**
 * Tests de reglas de los avisos que el sistema emite con retraso (BR-092, D-177): la reconciliación no cancela
 * un instante que ya llegó y, al emitirse, solo se notifican las tomas que siguen pendientes, sin el
 * recordatorio de una toma ya vencida. Escenarios de F010.
 */
class AvisosRetrasadosReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad(1000))
    private fun t(id: String, vararg horarios: Horario, conAlarma: Boolean = false) =
        Tratamiento(id, "ana", "med", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(horarios.toList()), conAlarma = conAlarma)
    private fun toma(id: String, tr: String, previsto: Instant, estado: EstadoToma = EstadoToma.Pendiente, previstoPauta: Instant? = null) =
        Toma(id, tr, previsto, Cantidad(1000), "comprimido", estado, previstoPauta = previstoPauta)

    /** Diaria a las 09:00 y a las 14:00: la de las 09:00 vence a las 14:00. */
    private val diaria = t("t", h(9), h(14))
    private val nueve = toma("a", "t", en(14, 9))
    private val dos = toma("b", "t", en(14, 14))

    private fun instantes(tomas: List<Toma>, ahora: Instant) = PlanAvisos.calcular(tomas, listOf(diaria), ahora, madrid).map { it.instante }.toSet()

    /** Escenario «Recordatorio retrasado por el sistema» de F010. También D-177, ADR-004 punto 4. */
    @Test
    fun f010_laReconciliacionNoCancelaUnRecordatorioRetrasadoPorElSistema() {
        val tomas = listOf(nueve, dos)
        val anteriores = instantes(tomas, en(14, 8))
        val nuevos = instantes(tomas, en(14, 9, 2))
        assertEquals(emptySet(), PlanAvisos.instantesACancelar(anteriores, nuevos, en(14, 9, 2)))
    }

    /** Escenario «Recordatorio retrasado por el sistema» de F010. También BR-092, D-177. */
    @Test
    fun f010_alEmitirseUnRecordatorioRetrasadoSeNotificaLaTomaPendiente() {
        val avisos = PlanAvisos.alEmitir(en(14, 9), listOf(nueve, dos), listOf(diaria), en(14, 9, 5), madrid)
        assertEquals(listOf(Aviso(en(14, 9), TipoAviso.Recordatorio, "a")), avisos)
    }

    /** Escenario «Aviso de toma vencida retrasado» de F010. También BR-092, D-177, ADR-004 punto 4. */
    @Test
    fun f010_laReconciliacionNoCancelaUnAvisoDeTomaVencidaRetrasado() {
        val tomas = listOf(nueve, dos)
        val anteriores = instantes(tomas, en(14, 13))
        val nuevos = instantes(tomas, en(14, 14, 2))
        assertEquals(emptySet(), PlanAvisos.instantesACancelar(anteriores, nuevos, en(14, 14, 2)))
    }

    /**
     * Escenario «Aviso de toma vencida retrasado» de F010: al emitirse el instante de las 14:00 se notifica la
     * vencida de las 09:00, y también el recordatorio de las 14:00, que aún no ha vencido. También BR-092, D-177.
     */
    @Test
    fun f010_alEmitirseUnAvisoDeTomaVencidaRetrasadoSeNotificaLaToma() {
        val avisos = PlanAvisos.alEmitir(en(14, 14), listOf(nueve, dos), listOf(diaria), en(14, 14, 5), madrid)
        assertEquals(
            setOf(Aviso(en(14, 14), TipoAviso.Vencida, "a"), Aviso(en(14, 14), TipoAviso.Recordatorio, "b")),
            avisos.toSet(),
        )
    }

    /** Escenarios «Cambio de pauta» y «Suspensión» de F010 (regresión): un aviso futuro que sale del plan se cancela. También D-177. */
    @Test
    fun br092_seCancelaElAvisoFuturoQueSaleDelPlan() {
        // La toma cambia de las 08:00 a las 10:00 a las 07:00: se cancela el de las 08:00, no el nuevo de las 10:00.
        val cancelar = PlanAvisos.instantesACancelar(setOf(en(14, 8), en(14, 20)), setOf(en(14, 10), en(14, 20)), en(14, 7))
        assertEquals(setOf(en(14, 8)), cancelar)
    }

    /** Límite de D-177: un instante igual a ahora ya llegó y no se cancela. */
    @Test
    fun br092_unAvisoCuyoInstanteEsAhoraNoSeCancela() {
        assertEquals(emptySet(), PlanAvisos.instantesACancelar(setOf(en(14, 9)), emptySet(), en(14, 9)))
    }

    /**
     * Reloj atrasado (ADR-005): los instantes vuelven a ser futuros. El que sigue en el plan no se cancela; el que
     * ya no está en él, sí. También D-177.
     */
    @Test
    fun br092_conElRelojAtrasadoSoloSeCancelaLoFuturoQueSaleDelPlan() {
        val cancelar = PlanAvisos.instantesACancelar(setOf(en(14, 9), en(14, 9, 30)), setOf(en(14, 9)), en(14, 8, 50))
        assertEquals(setOf(en(14, 9, 30)), cancelar)
    }

    /** Escenarios «Recordatorio retrasado de una toma ya registrada» y «Toma ya realizada» de F010. También BR-092, D-177. */
    @Test
    fun f010_alEmitirseUnRecordatorioRetrasadoNoSeNotificaLaTomaYaRegistrada() {
        val tomas = listOf(nueve.copy(estado = EstadoToma.Realizada, horaReal = en(14, 9, 2)), dos)
        assertEquals(emptyList(), PlanAvisos.alEmitir(en(14, 9), tomas, listOf(diaria), en(14, 9, 5), madrid))
    }

    /** Escenario «Recordatorio retrasado de una toma pospuesta» de F010. También BR-092, D-161, D-177. */
    @Test
    fun f010_alEmitirseUnRecordatorioRetrasadoNoSeNotificaLaTomaPospuesta() {
        val tomas = listOf(toma("a", "t", en(14, 11), previstoPauta = en(14, 9)), dos)
        assertEquals(emptyList(), PlanAvisos.alEmitir(en(14, 9), tomas, listOf(diaria), en(14, 9, 5), madrid))
    }

    /** Escenario «Recordatorio retrasado de una toma pospuesta» de F010: a las 11:00 llega su recordatorio. También BR-090b, D-161. */
    @Test
    fun f010_laTomaPospuestaSeNotificaASuNuevaHora() {
        val tomas = listOf(toma("a", "t", en(14, 11), previstoPauta = en(14, 9)), dos)
        assertEquals(
            listOf(Aviso(en(14, 11), TipoAviso.Recordatorio, "a")),
            PlanAvisos.alEmitir(en(14, 11), tomas, listOf(diaria), en(14, 11), madrid),
        )
    }

    /** Escenario «Recordatorio retrasado de una toma eliminada» de F010: las demás tomas de ese instante se notifican. También BR-092, D-177. */
    @Test
    fun f010_alEmitirseUnRecordatorioRetrasadoNoSeNotificaLaTomaEliminada() {
        val otro = t("u", h(9))
        val deOtro = toma("c", "u", en(14, 9))
        val avisos = PlanAvisos.alEmitir(en(14, 9), listOf(dos, deOtro), listOf(diaria, otro), en(14, 9, 5), madrid)
        assertEquals(listOf(Aviso(en(14, 9), TipoAviso.Recordatorio, "c")), avisos)
    }

    /** Escenario «Recordatorio retrasado más allá del vencimiento» de F010: vence a las 09:10 y se emite a las 09:12. También BR-092, D-161, D-177. */
    @Test
    fun f010_unRecordatorioEmitidoTrasElVencimientoNoSeMuestra() {
        val tr = t("t", h(9), h(9, 10))
        val tomas = listOf(nueve, toma("b", "t", en(14, 9, 10)))
        assertEquals(emptyList(), PlanAvisos.alEmitir(en(14, 9), tomas, listOf(tr), en(14, 9, 12), madrid))
    }

    /** Escenario «Recordatorio retrasado más allá del vencimiento» de F010: la toma se notifica con el aviso de toma vencida. También BR-046a, D-177. */
    @Test
    fun f010_laTomaVencidaSeNotificaConElAvisoDeTomaVencida() {
        val tr = t("t", h(9), h(9, 10))
        val tomas = listOf(nueve, toma("b", "t", en(14, 9, 10)))
        assertEquals(
            setOf(Aviso(en(14, 9, 10), TipoAviso.Vencida, "a"), Aviso(en(14, 9, 10), TipoAviso.Recordatorio, "b")),
            PlanAvisos.alEmitir(en(14, 9, 10), tomas, listOf(tr), en(14, 9, 12), madrid).toSet(),
        )
    }

    /** Límite de BR-092 y BR-046a: con ahora igual al vencimiento la toma ya está vencida y su recordatorio no se muestra. También D-177. */
    @Test
    fun br092_conAhoraIgualAlVencimientoElRecordatorioNoSeMuestra() {
        val tr = t("t", h(9), h(9, 10))
        val tomas = listOf(nueve, toma("b", "t", en(14, 9, 10)))
        assertEquals(emptyList(), PlanAvisos.alEmitir(en(14, 9), tomas, listOf(tr), en(14, 9, 10), madrid))
    }

    /** Límite de BR-092: emitido con retraso pero antes del vencimiento, el recordatorio se muestra. También D-177. */
    @Test
    fun br092_unRecordatorioEmitidoAntesDelVencimientoSeMuestra() {
        val tr = t("t", h(9), h(9, 10))
        val tomas = listOf(nueve, toma("b", "t", en(14, 9, 10)))
        assertEquals(
            listOf(Aviso(en(14, 9), TipoAviso.Recordatorio, "a")),
            PlanAvisos.alEmitir(en(14, 9), tomas, listOf(tr), en(14, 9, 9), madrid),
        )
    }

    /**
     * BR-092 solo quita el recordatorio de una toma vencida: la alarma de toma no cambia en este ciclo (D-177,
     * plan del ciclo, pregunta 4 de C2). También BR-094.
     */
    @Test
    fun br092_laAlarmaDeTomaNoSeQuitaAlEmitirseTrasElVencimiento() {
        val tr = t("t", h(3), h(3, 10), conAlarma = true)
        val tomas = listOf(toma("a", "t", en(15, 3)), toma("b", "t", en(15, 3, 10)))
        val franja = es.botifam.dominio.grupo.FranjaAlarma.crear(true, LocalTime(23, 0), LocalTime(7, 0)).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }
        val escalado = es.botifam.dominio.grupo.Escalado.crear(false, 15).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }
        val avisos = PlanAvisos.alEmitir(en(15, 3), tomas, listOf(tr), en(15, 3, 12), madrid, AjustesAlarma(franja, escalado), alarmaDisponible = true)
        assertEquals(listOf(Aviso(en(15, 3), TipoAviso.Alarma, "a")), avisos)
    }
}

/**
 * Tests de reglas de la retirada de las notificaciones de toma de la bandeja (BR-090c, D-168, D-161): se
 * retiran por el efecto registrado (realizada, omitida, pospuesta o eliminada), no por tocarlas ni por abrir
 * la app. Escenarios de F010.
 */
class RetiradaDeNotificacionesReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private fun toma(id: String, previsto: Instant, estado: EstadoToma = EstadoToma.Pendiente, previstoPauta: Instant? = null) =
        Toma(id, "t", previsto, Cantidad(1000), "comprimido", estado, previstoPauta = previstoPauta)
    private fun recordatorio(id: String) = NotificacionToma(id, TipoAviso.Recordatorio)
    private fun vencida(id: String) = NotificacionToma(id, TipoAviso.Vencida)

    /** Escenario «Tocar el recordatorio no lo retira» de F010. También D-168. */
    @Test
    fun f010_tocarElRecordatorioNoLoRetira() {
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a")), listOf(toma("a", en(14, 9))), en(14, 9, 1))
        assertEquals(emptyList(), r)
    }

    /** Escenario «Tocar el aviso de toma vencida no lo retira» de F010. También D-168. */
    @Test
    fun f010_tocarElAvisoDeTomaVencidaNoLoRetira() {
        val r = PlanAvisos.aRetirar(listOf(vencida("a")), listOf(toma("a", en(14, 9)), toma("b", en(15, 9))), en(15, 9, 5))
        assertEquals(emptyList(), r)
    }

    /** Escenario «Abrir la app no retira el recordatorio» de F010: la reconciliación no retira el de una pendiente atrasada. También D-168. */
    @Test
    fun f010_abrirLaAppNoRetiraElRecordatorio() {
        val tomas = listOf(toma("a", en(14, 9)), toma("b", en(14, 21)))
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a")), tomas, en(14, 10))
        assertEquals(emptyList(), r)
    }

    /** Límite de BR-090c: una pendiente cuya hora es justo ahora no está pospuesta y conserva su recordatorio. También D-168. */
    @Test
    fun br090c_elRecordatorioDeUnaTomaCuyaHoraEsAhoraNoSeRetira() {
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a")), listOf(toma("a", en(14, 9))), en(14, 9))
        assertEquals(emptyList(), r)
    }

    /** Escenario «Registrar retira el recordatorio» de F010. También D-168. */
    @Test
    fun f010_registrarRetiraElRecordatorio() {
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a")), listOf(toma("a", en(14, 9), EstadoToma.Realizada)), en(14, 9, 10))
        assertEquals(listOf(recordatorio("a")), r)
    }

    /** Escenario «Resolver días después retira el aviso de toma vencida» de F010: lunes 16 a las 09:00, omitida el jueves 19. También D-168. */
    @Test
    fun f010_resolverDiasDespuesRetiraElAvisoDeTomaVencida() {
        val r = PlanAvisos.aRetirar(listOf(vencida("a")), listOf(toma("a", en(16, 9), EstadoToma.Omitida)), en(19, 10))
        assertEquals(listOf(vencida("a")), r)
    }

    /** Escenario «Eliminar la toma retira su recordatorio» de F010: las dos clases de notificación de la toma. También D-132, D-168. */
    @Test
    fun f010_eliminarLaTomaRetiraSuRecordatorio() {
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a"), vencida("a")), listOf(toma("b", en(14, 21))), en(14, 9, 10))
        assertEquals(listOf(recordatorio("a"), vencida("a")), r)
    }

    /** Escenario «Omitir las atrasadas al cambiar la pauta retira su recordatorio» de F010. También BR-033a, D-168. */
    @Test
    fun f010_omitirLasAtrasadasAlCambiarLaPautaRetiraSuRecordatorio() {
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a")), listOf(toma("a", en(14, 9), EstadoToma.Omitida)), en(14, 9, 30))
        assertEquals(listOf(recordatorio("a")), r)
    }

    /** Escenario «Registrar desde la alarma de escalado retira el recordatorio» de F010. También BR-094a, D-168. */
    @Test
    fun f010_registrarDesdeLaAlarmaDeEscaladoRetiraElRecordatorio() {
        val realizada = toma("a", en(14, 10), EstadoToma.Realizada).copy(horaReal = en(14, 10, 16))
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a")), listOf(realizada), en(14, 10, 16))
        assertEquals(listOf(recordatorio("a")), r)
    }

    /**
     * Escenario «Silenciar una alarma de escalado con el recordatorio en la bandeja» de F010 (regresión): silenciar
     * no cambia la toma, que sigue pendiente y atrasada, así que su recordatorio se conserva. También D-168, D-178(10).
     */
    @Test
    fun f010_silenciarUnaAlarmaDeEscaladoConservaElRecordatorio() {
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a")), listOf(toma("a", en(14, 10))), en(14, 10, 16))
        assertEquals(emptyList(), r)
    }

    /**
     * Escenario «Posponer desde la alarma de escalado retira el recordatorio» de F010 (regresión): la toma de las
     * 10:00, pospuesta a las 11:00 a las 10:16. También D-161, D-168, D-178(4).
     */
    @Test
    fun f010_posponerDesdeLaAlarmaDeEscaladoRetiraElRecordatorio() {
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a")), listOf(toma("a", en(14, 11), previstoPauta = en(14, 10))), en(14, 10, 16))
        assertEquals(listOf(recordatorio("a")), r)
    }

    /** Escenario «Posponer desde el recordatorio» de F010 (regresión): pospuesta de las 09:00 a las 11:00. También D-161, D-168. */
    @Test
    fun f010_posponerDesdeElRecordatorioLoRetira() {
        val r = PlanAvisos.aRetirar(listOf(recordatorio("a")), listOf(toma("a", en(14, 11), previstoPauta = en(14, 9))), en(14, 9, 5))
        assertEquals(listOf(recordatorio("a")), r)
    }

    /** BR-090c: se devuelven en el orden de la bandeja y solo las que sobran. También D-168. */
    @Test
    fun br090c_soloSeRetiranLasDeTomasResueltasEliminadasOPospuestas() {
        val tomas = listOf(
            toma("atrasada", en(14, 8)),
            toma("pospuesta", en(14, 11), previstoPauta = en(14, 9)),
            toma("hecha", en(14, 9), EstadoToma.Realizada),
            toma("omitida", en(13, 9), EstadoToma.Omitida),
        )
        val visibles = listOf(
            recordatorio("hecha"), recordatorio("atrasada"), vencida("eliminada"), vencida("atrasada"),
            recordatorio("pospuesta"), vencida("omitida"),
        )
        val r = PlanAvisos.aRetirar(visibles, tomas, en(14, 9, 5))
        assertEquals(listOf(recordatorio("hecha"), vencida("eliminada"), recordatorio("pospuesta"), vencida("omitida")), r)
    }

    /** La alarma de toma se retira por su cuenta (D-168, ADR-004): la retirada nunca incluye una alarma. También BR-090c. */
    @Test
    fun br090c_laRetiradaNuncaIncluyeLaAlarmaDeToma() {
        val tomas = listOf(toma("hecha", en(14, 9), EstadoToma.Realizada), toma("pospuesta", en(14, 11), previstoPauta = en(14, 9)))
        val visibles = listOf(
            NotificacionToma("hecha", TipoAviso.Alarma),
            NotificacionToma("eliminada", TipoAviso.Alarma),
            NotificacionToma("pospuesta", TipoAviso.Alarma),
        )
        assertEquals(emptyList(), PlanAvisos.aRetirar(visibles, tomas, en(14, 9, 5)))
    }

    /** Escenario «Deslizar el recordatorio» de F010: el aviso de toma vencida sigue en el plan sin depender de la bandeja. También D-168. */
    @Test
    fun f010_deslizarElRecordatorioNoImpideElAvisoDeTomaVencida() {
        val tr = Tratamiento("t", "ana", "med", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad(1000)), Horario(LocalTime(21, 0), Cantidad(1000)))))
        val tomas = listOf(toma("a", en(14, 9)), toma("b", en(14, 21)))
        val plan = PlanAvisos.calcular(tomas, listOf(tr), en(14, 9, 5), madrid)
        assertTrue(Aviso(en(14, 21), TipoAviso.Vencida, "a") in plan)
    }
}
