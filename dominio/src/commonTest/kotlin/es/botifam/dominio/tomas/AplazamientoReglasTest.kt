package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.PautaProgramada
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/**
 * Tests de reglas del cálculo de posponer una toma (BR-046b, D-160): si se puede posponer, su límite, los
 * atajos y «Elegir hora». Escenarios del apartado «Posponer» de F007.
 */
class AplazamientoReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad(1000))
    private fun diaria(vararg horas: Int) = Pauta.HorariosDiarios(horas.map { h(it) })
    private fun tr(
        pauta: Pauta,
        inicio: LocalDate = LocalDate(2026, 11, 1),
        fin: LocalDate? = null,
        finalizadoEn: Instant? = null,
        suspensiones: List<Suspension> = emptyList(),
        programada: PautaProgramada? = null,
    ) = Tratamiento("t", "ana", "ibu", inicio, fin, finalizadoEn, pauta = pauta, programada = programada, suspensiones = suspensiones)
    private fun toma(id: String, previsto: Instant, estado: EstadoToma = EstadoToma.Pendiente, previstoPauta: Instant? = null) =
        Toma(id, "t", previsto, Cantidad(1000), "comprimido", estado, previstoPauta = previstoPauta)
    private fun posible(o: OpcionesPosponer) = assertIs<OpcionesPosponer.Posible>(o)
    private fun atajos(vararg pares: Pair<Duration, Instant>) = pares.map { (d, i) -> Atajo(d, i) }

    // ---------- Atajos ----------

    /** Escenario «Atajos desde la hora prevista» de F007: los cuatro atajos, en orden, desde la hora prevista. */
    @Test
    fun br046b_losAtajosSeCuentanDesdeLaHoraPrevistaSiAunNoHaLlegado() {
        val a = toma("a", en(14, 20))
        val del = listOf(toma("m", en(14, 8), EstadoToma.Realizada), a, toma("c", en(15, 8)))
        val o = posible(Aplazamiento.opciones(a, tr(diaria(8, 20)), del, en(14, 19), madrid))
        assertEquals(en(15, 8), o.limite)
        assertEquals(atajos(30.minutes to en(14, 20, 30), 1.hours to en(14, 21), 2.hours to en(14, 22), 3.hours to en(14, 23)), o.atajos)
    }

    /** Escenario «Posponer una toma atrasada» de F007: +2 h a las 10:00 da las 12:00. */
    @Test
    fun br046b_losAtajosDeUnaTomaAtrasadaSeCuentanDesdeAhora() {
        val a = toma("a", en(14, 9))
        val del = listOf(a, toma("b", en(14, 21)), toma("c", en(15, 9)))
        val o = posible(Aplazamiento.opciones(a, tr(diaria(9, 21)), del, en(14, 10), madrid))
        assertEquals(en(14, 21), o.limite)
        assertEquals(atajos(30.minutes to en(14, 10, 30), 1.hours to en(14, 11), 2.hours to en(14, 12), 3.hours to en(14, 13)), o.atajos)
    }

    /** Escenario «Atajos limitados por la siguiente toma» de F007: solo los que caben antes de las 14:00. */
    @Test
    fun br046b_soloSeOfrecenLosAtajosQueCabenEnElLimite() {
        val a = toma("a", en(14, 8))
        val del = listOf(a, toma("b", en(14, 14)))
        val o = posible(Aplazamiento.opciones(a, tr(diaria(8, 14)), del, en(14, 12, 30), madrid))
        assertEquals(en(14, 14), o.limite)
        assertEquals(atajos(30.minutes to en(14, 13), 1.hours to en(14, 13, 30)), o.atajos)
    }

    /** Escenario «Atajos limitados por la siguiente toma» de F007: «Elegir hora» a las 14:00 se rechaza (límite exclusivo). */
    @Test
    fun br046b_elegirLaHoraDeLaSiguienteTomaSeRechaza() {
        val a = toma("a", en(14, 8))
        val del = listOf(a, toma("b", en(14, 14)))
        val ahora = en(14, 12, 30)
        val limite = Aplazamiento.limite(a, tr(diaria(8, 14)), del, ahora, madrid)
        val elegida = Aplazamiento.horaElegida(LocalTime(14, 0), a, ahora, madrid)
        assertEquals(en(14, 14), elegida)
        assertEquals(ErrorValidacion.HoraPosponerFueraDeLimite, Aplazamiento.validar(elegida, a, limite, ahora))
    }

    /** Escenario «Volver a posponer» de F007: a las 12:05, +1 h da las 13:05; el límite sigue siendo la siguiente. */
    @Test
    fun br046b_volverAPosponerCuentaLosAtajosDesdeAhora() {
        val a = toma("a", en(14, 12), previstoPauta = en(14, 9))
        val del = listOf(a, toma("b", en(14, 21)))
        val o = posible(Aplazamiento.opciones(a, tr(diaria(9, 21)), del, en(14, 12, 5), madrid))
        assertEquals(en(14, 21), o.limite)
        assertEquals(atajos(30.minutes to en(14, 12, 35), 1.hours to en(14, 13, 5), 2.hours to en(14, 14, 5), 3.hours to en(14, 15, 5)), o.atajos)
    }

    /** Escenario «Límite por una suspensión programada» de F007. */
    @Test
    fun br046b_unaSuspensionProgramadaLimitaElAplazamiento() {
        val a = toma("a", en(14, 22))
        val t = tr(diaria(22), suspensiones = listOf(Suspension("s", en(15, 0))))
        val o = posible(Aplazamiento.opciones(a, t, listOf(a), en(14, 22, 30), madrid))
        assertEquals(en(15, 0), o.limite)
        assertEquals(atajos(30.minutes to en(14, 23), 1.hours to en(14, 23, 30)), o.atajos)
    }

    /** Escenario «Límite por el fin del tratamiento» de F007: el fin es a las 00:00 del día siguiente a su fecha de fin. */
    @Test
    fun br046b_elFinDelTratamientoLimitaElAplazamiento() {
        val a = toma("a", en(14, 22))
        val t = tr(diaria(22), fin = LocalDate(2026, 11, 14))
        val ahora = en(14, 22, 30)
        val limite = Aplazamiento.limite(a, t, listOf(a), ahora, madrid)
        assertEquals(en(15, 0), limite)
        val elegida = Aplazamiento.horaElegida(LocalTime(0, 30), a, ahora, madrid)
        assertEquals(en(15, 0, 30), elegida)
        assertEquals(ErrorValidacion.HoraPosponerFueraDeLimite, Aplazamiento.validar(elegida, a, limite, ahora))
    }

    /** Escenario «Límite por un cambio de pauta programado» de F007. */
    @Test
    fun br046b_unCambioDePautaProgramadoLimitaElAplazamiento() {
        val a = toma("a", en(14, 21))
        val t = tr(diaria(9, 21), programada = PautaProgramada(diaria(10), en(15, 0)))
        val del = listOf(toma("m", en(14, 9), EstadoToma.Realizada), a)
        val o = posible(Aplazamiento.opciones(a, t, del, en(14, 22), madrid))
        assertEquals(en(15, 0), o.limite)
        assertEquals(atajos(30.minutes to en(14, 22, 30), 1.hours to en(14, 23)), o.atajos)
    }

    // ---------- Intervalo y calendario ----------

    /** Escenario «Posponer en un intervalo» de F007: el límite es la hora prevista más el intervalo. */
    @Test
    fun br046b_enUnIntervaloElLimiteEsLaHoraPrevistaMasElIntervalo() {
        val a = toma("a", en(14, 8))
        val t = tr(Pauta.Intervalo(480, Cantidad(1000), en(14, 8)))
        val ahora = en(14, 9)
        val limite = Aplazamiento.limite(a, t, listOf(a), ahora, madrid)
        assertEquals(en(14, 16), limite)
        assertNull(Aplazamiento.validar(en(14, 11), a, limite, ahora))
    }

    /** Escenario «Posponer paso a paso en un intervalo» de F007: el límite avanza con cada aplazamiento. */
    @Test
    fun br046b_enUnIntervaloSePuedePosponerPasoAPaso() {
        val t = tr(Pauta.Intervalo(120, Cantidad(1000), en(14, 8)))
        val a = toma("a", en(14, 8))
        val primera = posible(Aplazamiento.opciones(a, t, listOf(a), en(14, 8, 30), madrid))
        assertEquals(atajos(30.minutes to en(14, 9), 1.hours to en(14, 9, 30)), primera.atajos)
        val pospuesta = a.copy(previsto = en(14, 9, 30))
        val segunda = posible(Aplazamiento.opciones(pospuesta, t, listOf(pospuesta), en(14, 9, 40), madrid))
        assertEquals(en(14, 11, 30), segunda.limite)
        assertEquals(atajos(30.minutes to en(14, 10, 10), 1.hours to en(14, 10, 40)), segunda.atajos)
    }

    /**
     * Escenario «Última toma de un calendario» de F007: el límite es su vencimiento, 24 h tras su hora prevista
     * actual, y avanza al posponer. También BR-046a, D-093.
     */
    @Test
    fun br046b_enLaUltimaTomaDeUnCalendarioElLimiteAvanzaConLaHoraPrevista() {
        val t = tr(Pauta.Calendario(setOf(LocalDate(2026, 11, 13), LocalDate(2026, 11, 14)), listOf(h(9), h(21))))
        val manana = toma("m", en(14, 9), EstadoToma.Realizada)
        val a = toma("a", en(14, 21))
        assertEquals(en(15, 21), Aplazamiento.limite(a, t, listOf(manana, a), en(14, 22), madrid))
        val pospuesta = a.copy(previsto = en(14, 23), previstoPauta = en(14, 21))
        assertEquals(en(15, 23), Aplazamiento.limite(pospuesta, t, listOf(manana, pospuesta), en(14, 22, 5), madrid))
    }

    // ---------- Elegir hora ----------

    /** Escenarios «Posponer pasada la medianoche» y «Elegir hora muestra la fecha» de F007: las 00:30 son de mañana. */
    @Test
    fun br046b_elegirUnaHoraPasadaLaMedianocheLaLlevaAlDiaSiguiente() {
        val a = toma("a", en(14, 22))
        val del = listOf(a, toma("b", en(15, 22)))
        val ahora = en(14, 22, 10)
        val elegida = Aplazamiento.horaElegida(LocalTime(0, 30), a, ahora, madrid)
        assertEquals(en(15, 0, 30), elegida)
        val limite = Aplazamiento.limite(a, tr(diaria(22)), del, ahora, madrid)
        assertEquals(en(15, 22), limite)
        assertNull(Aplazamiento.validar(elegida, a, limite, ahora))
    }

    /** Escenario «No se puede adelantar» de F007: las 08:00 antes de la toma de las 09:00 son las 08:00 de mañana. */
    @Test
    fun br046b_elegirUnaHoraAnteriorALaPrevistaSeInterpretaMananaYSeRechaza() {
        val a = toma("a", en(14, 9))
        val del = listOf(a, toma("b", en(14, 21)))
        val ahora = en(14, 7)
        val elegida = Aplazamiento.horaElegida(LocalTime(8, 0), a, ahora, madrid)
        assertEquals(en(15, 8), elegida)
        val limite = Aplazamiento.limite(a, tr(diaria(9, 21)), del, ahora, madrid)
        assertEquals(ErrorValidacion.HoraPosponerFueraDeLimite, Aplazamiento.validar(elegida, a, limite, ahora))
    }

    /** No se puede adelantar (BR-046b): una hora no posterior a la prevista se rechaza. */
    @Test
    fun br046b_unaHoraNoPosteriorALaPrevistaSeRechaza() {
        val a = toma("a", en(14, 9))
        val ahora = en(14, 7)
        assertEquals(ErrorValidacion.HoraPosponerNoPosterior, Aplazamiento.validar(en(14, 8, 30), a, en(14, 21), ahora))
        assertEquals(ErrorValidacion.HoraPosponerNoPosterior, Aplazamiento.validar(en(14, 9), a, en(14, 21), ahora))
    }

    /** BR-046b: una toma atrasada no se pospone a una hora ya pasada. */
    @Test
    fun br046b_unaHoraNoPosteriorAAhoraSeRechaza() {
        val a = toma("a", en(14, 9))
        assertEquals(ErrorValidacion.HoraPosponerNoPosterior, Aplazamiento.validar(en(14, 9, 30), a, en(14, 21), en(14, 10)))
    }

    /** Escenario «Elegir una hora ya pasada» de F007. */
    @Test
    fun br046b_elegirUnaHoraYaPasadaSeInterpretaManana() {
        val a = toma("a", en(14, 9))
        val del = listOf(a, toma("b", en(14, 21)))
        val ahora = en(14, 10)
        val limite = Aplazamiento.limite(a, tr(diaria(9, 21)), del, ahora, madrid)
        val pasada = Aplazamiento.horaElegida(LocalTime(9, 30), a, ahora, madrid)
        assertEquals(en(15, 9, 30), pasada)
        assertEquals(ErrorValidacion.HoraPosponerFueraDeLimite, Aplazamiento.validar(pasada, a, limite, ahora))
        val once = Aplazamiento.horaElegida(LocalTime(11, 0), a, ahora, madrid)
        assertEquals(en(14, 11), once)
        assertNull(Aplazamiento.validar(once, a, limite, ahora))
    }

    /** Escenario «Elegir hora en el cambio de hora de primavera» de F007. También BR-036a. */
    @Test
    fun br046b_elegirUnaHoraInexistenteLaDesplazaLaDuracionDelSalto() {
        // 29-03-2026: en Madrid se pasa de 02:00 a 03:00. Las 02:30 elegidas son las 03:30 (01:30 UTC).
        val dia = LocalDate(2026, 3, 29)
        val a = Toma("a", "t", LocalDateTime(dia, LocalTime(1, 0)).toInstant(madrid), Cantidad(1000), "comprimido")
        val ahora = LocalDateTime(dia, LocalTime(1, 10)).toInstant(madrid)
        val elegida = Aplazamiento.horaElegida(LocalTime(2, 30), a, ahora, madrid)
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), elegida)
        val limite = Aplazamiento.limite(a, tr(diaria(1), inicio = LocalDate(2026, 3, 1)), listOf(a), ahora, madrid)
        assertNull(Aplazamiento.validar(elegida, a, limite, ahora))
    }

    /** Escenario «Elegir hora en el cambio de hora de otoño» de F007. También BR-036a. */
    @Test
    fun br046b_elegirUnaHoraRepetidaTomaSuPrimeraOcurrencia() {
        // 25-10-2026: en Madrid se vuelve de 03:00 a 02:00. La primera vez que llegan las 02:30 son las 00:30 UTC.
        val dia = LocalDate(2026, 10, 25)
        val a = Toma("a", "t", LocalDateTime(dia, LocalTime(1, 0)).toInstant(madrid), Cantidad(1000), "comprimido")
        val ahora = LocalDateTime(dia, LocalTime(1, 10)).toInstant(madrid)
        assertEquals(Instant.parse("2026-10-25T00:30:00Z"), Aplazamiento.horaElegida(LocalTime(2, 30), a, ahora, madrid))
    }

    // ---------- Tomas que no se posponen ----------

    /** Escenario «Tratamiento suspendido» de F007. */
    @Test
    fun br046b_unaTomaDeUnTratamientoSuspendidoNoSePospone() {
        val a = toma("a", en(14, 9))
        val t = tr(diaria(9, 21), suspensiones = listOf(Suspension("s", en(14, 10))))
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.Suspendido), Aplazamiento.opciones(a, t, listOf(a), en(14, 11), madrid))
    }

    /** Escenario «Tratamiento finalizado» de F007. */
    @Test
    fun br046b_unaTomaDeUnTratamientoFinalizadoNoSePospone() {
        val a = toma("a", en(14, 9))
        val t = tr(diaria(9, 21), finalizadoEn = en(14, 10))
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.Finalizado), Aplazamiento.opciones(a, t, listOf(a), en(14, 11), madrid))
    }

    /** Escenario «Toma vencida» de F007: a las 14:00 ya llegó la siguiente. También BR-046a. */
    @Test
    fun br046b_unaTomaVencidaNoSePospone() {
        val a = toma("a", en(14, 8))
        val del = listOf(a, toma("b", en(14, 14)))
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.Vencida), Aplazamiento.opciones(a, tr(diaria(8, 14)), del, en(14, 14), madrid))
    }

    /** Escenario «Toma de mañana» de F007. También BR-078. */
    @Test
    fun br046b_unaTomaDeMananaNoSePospone() {
        val a = toma("a", en(15, 8))
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.NoEsDeHoy), Aplazamiento.opciones(a, tr(diaria(8)), listOf(a), en(14, 11), madrid))
    }

    /** Escenario «Toma pospuesta a mañana» de F007: hasta las 00:00 es de mañana y no se vuelve a posponer. */
    @Test
    fun br046b_unaTomaPospuestaAMananaNoSePosponeHoy() {
        val a = toma("a", en(15, 0, 30), previstoPauta = en(14, 22))
        val del = listOf(a, toma("b", en(15, 22)))
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.NoEsDeHoy), Aplazamiento.opciones(a, tr(diaria(22)), del, en(14, 23), madrid))
    }

    /** Escenario «Posponer desde un recordatorio caducado» de F010: la toma de las 23:30 de ayer no se pospone. También D-161. */
    @Test
    fun br046b_unaTomaDeAyerNoSePospone() {
        val a = toma("a", en(13, 23, 30))
        val del = listOf(a, toma("b", en(14, 23, 30)))
        val t = tr(Pauta.HorariosDiarios(listOf(h(23, 30))))
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.NoEsDeHoy), Aplazamiento.opciones(a, t, del, en(14, 0, 10), madrid))
    }

    /** Escenario «Posponer desde el recordatorio de una toma ya registrada» de F010. También D-161. */
    @Test
    fun br046b_unaTomaResueltaNoSePospone() {
        val a = toma("a", en(14, 9), EstadoToma.Realizada)
        val del = listOf(a, toma("b", en(14, 21)))
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.Resuelta), Aplazamiento.opciones(a, tr(diaria(9, 21)), del, en(14, 9, 30), madrid))
    }
}
