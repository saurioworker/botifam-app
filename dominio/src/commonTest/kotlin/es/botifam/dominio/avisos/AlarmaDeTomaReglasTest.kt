package es.botifam.dominio.avisos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/**
 * Tests de reglas de la alarma de toma ya publicada (`AlarmaDeToma`): qué tarjetas abre la pantalla, el estado
 * de cada una, qué sigue en la notificación y cuándo se silencia, y «Cerrar» (BR-096, BR-097, D-178). Con varias
 * alarmas en la pantalla: añadir tarjetas, rótulo «Silenciada» y «Cerrar» (D-234). Escenarios de F010.
 *
 * El nombre de la clase no es `AlarmaDeTomaReglasTest` porque ya existe una clase con ese nombre en
 * `PlanAvisosReglasTest.kt` (tests de la franja y el escalado de `PlanAvisos`).
 */
class AlarmaDeTomaPublicadaReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad.de(1))
    private fun diaria(id: String, miembro: String, vararg horarios: Horario) =
        Tratamiento(id, miembro, "med", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(horarios.toList()), conAlarma = true)
    private fun toma(
        id: String,
        tr: String,
        previsto: Instant,
        estado: EstadoToma = EstadoToma.Pendiente,
        previstoPauta: Instant? = null,
        horaReal: Instant? = null,
    ) = Toma(id, tr, previsto, Cantidad.de(1), "comprimido", estado, horaReal = horaReal, previstoPauta = previstoPauta)

    /** Ana: diaria a las 03:00, sin fecha de fin. Su toma del 14 vence el 15 a las 03:00. */
    private val deAna = diaria("ta", "ana", h(3))

    /** Luis: diaria a las 03:00 y a las 09:00. Su toma de las 03:00 vence a las 09:00. */
    private val deLuis = diaria("tl", "luis", h(3), h(9))

    /** Ana, con pauta distinta: diaria a las 03:00 y a las 03:30. Su toma de las 03:00 vence a las 03:30. */
    private val deAnaCorta = diaria("ta", "ana", h(3), h(3, 30))

    /** Ana: diaria a las 23:30, sin fecha de fin. Su toma del 14 vence el 15 a las 23:30. */
    private val nocturna = diaria("tn", "ana", h(23, 30))

    /** Diaria a las 09:00 y a las 21:00, para la alarma de escalado de la toma de las 09:00. */
    private val deManana = diaria("te", "ana", h(9), h(21))

    private val a = toma("a", "ta", en(14, 3))
    private val l = toma("l", "tl", en(14, 3))
    private val enA = TomaEnAlarma("a", en(14, 3))
    private val enL = TomaEnAlarma("l", en(14, 3))
    private val compartida = listOf(enA, enL)

    // ---------- alAbrir ----------

    /** Escenario «Cerrar con tomas pendientes» de F010: al tocar la notificación se abre con la toma pendiente. También BR-096, D-178(3). */
    @Test
    fun f010_alReabrirTrasCerrarConLaTomaPendienteSeMuestraLaToma() {
        assertEquals(listOf(enA), AlarmaDeToma.alAbrir(listOf(enA), listOf(a)))
    }

    /** Escenario «Reabrir la alarma tras resolver una toma» de F010. También BR-096, D-178(8). */
    @Test
    fun f010_alReabrirTrasRegistrarUnaTomaDesdeHoySoloSeMuestraLaPendiente() {
        val realizada = a.copy(estado = EstadoToma.Realizada, horaReal = en(14, 3, 10))
        assertEquals(listOf(enL), AlarmaDeToma.alAbrir(compartida, listOf(realizada, l)))
    }

    /** BR-096, D-178(6), (8): al reabrir no aparecen la pospuesta (otra hora prevista), la omitida ni la eliminada. */
    @Test
    fun br096_alReabrirNoAparecenLasPospuestasOmitidasNiEliminadas() {
        val pospuesta = a.copy(previsto = en(14, 4), previstoPauta = en(14, 3))
        val omitida = toma("o", "te", en(14, 3), EstadoToma.Omitida)
        val listadas = compartida + TomaEnAlarma("o", en(14, 3))
        assertEquals(emptyList(), AlarmaDeToma.alAbrir(listadas, listOf(pospuesta, omitida)))
    }

    /** BR-096, D-178(8): las tarjetas conservan el orden de la notificación. */
    @Test
    fun br096_alReabrirSeConservaElOrdenDeLaNotificacion() {
        assertEquals(listOf(enL, enA), AlarmaDeToma.alAbrir(listOf(enL, enA), listOf(a, l)))
    }

    // ---------- estados ----------

    private fun estados(mostradas: List<TomaEnAlarma>, tomas: List<Toma>, tratamientos: List<Tratamiento>, ahora: Instant) =
        AlarmaDeToma.estados(mostradas, tomas, tratamientos, ahora, madrid)

    /**
     * Escenario «Alarma compartida» de F010: una tarjeta por toma, cada una pendiente y con «Posponer». También
     * BR-097, BR-046b, D-178(9).
     */
    @Test
    fun br097_cadaTomaDeLaAlarmaCompartidaTieneSuTarjetaPendiente() {
        assertEquals(
            listOf(EstadoTomaAlarma(a, EstadoEnAlarma.Pendiente(true)), EstadoTomaAlarma(l, EstadoEnAlarma.Pendiente(true))),
            estados(compartida, listOf(a, l), listOf(deAna, deLuis), en(14, 3, 1)),
        )
    }

    /**
     * Escenarios «Registrar desde la alarma», «Registrar después de silenciar» y «Alarma compartida» de F010: la
     * tarjeta de Ana muestra «Realizada» con su hora real; la de Luis sigue pendiente. También BR-097, D-178(3), (5).
     */
    @Test
    fun br096_laTarjetaDeUnaRealizadaMuestraSuHoraReal() {
        val realizada = a.copy(estado = EstadoToma.Realizada, horaReal = en(14, 3, 2))
        assertEquals(
            listOf(EstadoTomaAlarma(realizada, EstadoEnAlarma.Realizada(en(14, 3, 2))), EstadoTomaAlarma(l, EstadoEnAlarma.Pendiente(true))),
            estados(compartida, listOf(realizada, l), listOf(deAna, deLuis), en(14, 3, 2)),
        )
    }

    /** Escenario «La pantalla de alarma refleja lo registrado por otra vía» de F010. También D-178(8). */
    @Test
    fun f010_laTarjetaDeUnaTomaOmitidaPorOtraViaMuestraOmitida() {
        val omitida = a.copy(estado = EstadoToma.Omitida)
        assertEquals(
            EstadoEnAlarma.Omitida,
            estados(compartida, listOf(omitida, l), listOf(deAna, deLuis), en(14, 3, 5)).first { it.toma.id == "a" }.estado,
        )
    }

    /** Escenario «Posponer desde la alarma» de F010: pospuesta a las 04:00. También D-160, D-178(3), (6). */
    @Test
    fun f010_laTarjetaDeUnaTomaPospuestaMuestraLaNuevaHora() {
        val pospuesta = a.copy(previsto = en(14, 4), previstoPauta = en(14, 3))
        assertEquals(
            listOf(EstadoTomaAlarma(pospuesta, EstadoEnAlarma.Pospuesta(en(14, 4)))),
            estados(listOf(enA), listOf(pospuesta), listOf(deAna), en(14, 3, 2)),
        )
    }

    /** Escenario «Toma de la alarma pospuesta a mañana» de F010: la de las 23:30, pospuesta a las 00:30. También D-160, D-178(3), (11). */
    @Test
    fun f010_laTarjetaDeUnaTomaPospuestaAMananaMuestraLaHoraDeManana() {
        val pospuesta = toma("n", "tn", en(15, 0, 30), previstoPauta = en(14, 23, 30))
        assertEquals(
            listOf(EstadoTomaAlarma(pospuesta, EstadoEnAlarma.Pospuesta(en(15, 0, 30)))),
            estados(listOf(TomaEnAlarma("n", en(14, 23, 30))), listOf(pospuesta), listOf(nocturna), en(14, 23, 32)),
        )
    }

    /**
     * Escenarios «Toma de la alarma que no se puede posponer», «Suspender con la pantalla de alarma abierta» y
     * «Posponer cuando ya no es válido» de F010: con el tratamiento de Luis suspendido desde ahora, su tarjeta
     * sigue pendiente sin «Posponer»; la de Ana conserva «Posponer». También BR-046b, D-161, D-178(9), (13).
     */
    @Test
    fun br046b_unaTomaDeUnTratamientoSuspendidoQuedaPendienteSinPosponer() {
        val suspendido = deLuis.copy(suspensiones = listOf(Suspension("s", en(14, 3, 10))))
        assertEquals(
            listOf(EstadoTomaAlarma(a, EstadoEnAlarma.Pendiente(true)), EstadoTomaAlarma(l, EstadoEnAlarma.Pendiente(false))),
            estados(compartida, listOf(a, l), listOf(deAna, suspendido), en(14, 3, 20)),
        )
    }

    /** D-178(13): finalizar el tratamiento con la pantalla abierta quita «Posponer» a su tarjeta. También BR-046b. */
    @Test
    fun br046b_unaTomaDeUnTratamientoFinalizadoQuedaPendienteSinPosponer() {
        val finalizado = deLuis.copy(finalizadoEn = en(14, 3, 10))
        assertEquals(
            EstadoEnAlarma.Pendiente(false),
            estados(compartida, listOf(a, l), listOf(deAna, finalizado), en(14, 3, 20)).first { it.toma.id == "l" }.estado,
        )
    }

    /** Escenario «La toma vence con la pantalla de alarma abierta» de F010: vence a las 03:30. También BR-046a, BR-046b, D-178(13). */
    @Test
    fun f010_unaTomaVencidaConLaPantallaAbiertaSiguePendienteSinPosponer() {
        assertEquals(
            listOf(EstadoTomaAlarma(a, EstadoEnAlarma.Pendiente(false))),
            estados(listOf(enA), listOf(a), listOf(deAnaCorta), en(14, 3, 30)),
        )
    }

    /** Escenario «La toma pasa la medianoche con la pantalla de alarma abierta» de F010. También BR-046b, D-178(13). */
    @Test
    fun f010_alPasarLaMedianocheLaTarjetaPierdePosponer() {
        val n = toma("n", "tn", en(14, 23, 30))
        assertEquals(
            listOf(EstadoTomaAlarma(n, EstadoEnAlarma.Pendiente(false))),
            estados(listOf(TomaEnAlarma("n", en(14, 23, 30))), listOf(n), listOf(nocturna), en(15, 0, 0)),
        )
    }

    /** Escenario «La toma pasa la medianoche con la pantalla de alarma abierta» de F010: un minuto antes aún se puede posponer. También BR-046b. */
    @Test
    fun f010_antesDeLaMedianocheLaTarjetaConservaPosponer() {
        val n = toma("n", "tn", en(14, 23, 30))
        assertEquals(
            listOf(EstadoTomaAlarma(n, EstadoEnAlarma.Pendiente(true))),
            estados(listOf(TomaEnAlarma("n", en(14, 23, 30))), listOf(n), listOf(nocturna), en(14, 23, 59)),
        )
    }

    /** D-178(8): las tarjetas siguen el orden de la pantalla y la de una toma eliminada desaparece. */
    @Test
    fun br096_lasTarjetasConservanSuOrdenYDesapareceLaEliminada() {
        val mostradas = listOf(enL, TomaEnAlarma("eliminada", en(14, 3)), enA)
        assertEquals(listOf("l", "a"), estados(mostradas, listOf(a, l), listOf(deAna, deLuis), en(14, 3, 5)).map { it.toma.id })
    }

    /** D-178(3), (8): una toma pospuesta que después se realiza por otra vía muestra «Realizada». También BR-096. */
    @Test
    fun br096_unaPospuestaRealizadaDespuesMuestraRealizada() {
        val realizada = a.copy(previsto = en(14, 4), previstoPauta = en(14, 3), estado = EstadoToma.Realizada, horaReal = en(14, 4, 5))
        assertEquals(
            EstadoEnAlarma.Realizada(en(14, 4, 5)),
            estados(listOf(enA), listOf(realizada), listOf(deAna), en(14, 4, 5)).single().estado,
        )
    }

    /** BR-047, D-178(8): una realizada que vuelve a pendiente muestra de nuevo su tarjeta pendiente. */
    @Test
    fun br047_unaRealizadaQueVuelveAPendienteMuestraPendiente() {
        assertEquals(
            EstadoEnAlarma.Pendiente(true),
            estados(listOf(enA), listOf(a), listOf(deAna), en(14, 3, 20)).single().estado,
        )
    }

    /** D-178(9): sin su tratamiento no se cumplen las condiciones de posponer; la tarjeta sigue pendiente, sin «Posponer». También BR-046b. */
    @Test
    fun br046b_unaTomaSinTratamientoNoOfrecePosponer() {
        assertEquals(
            EstadoEnAlarma.Pendiente(false),
            estados(listOf(enL), listOf(l), listOf(deAna), en(14, 3, 5)).single().estado,
        )
    }

    // ---------- revisar ----------

    private fun revisar(listadas: List<TomaEnAlarma>, tomas: List<Toma>, tratamientos: List<Tratamiento>, ahora: Instant) =
        AlarmaDeToma.revisar(listadas, tomas, tratamientos, ahora, madrid)

    /** Escenario «Registrar desde Hoy mientras suena la alarma» de F010: la alarma se silencia y solo lista a Luis. También BR-097, D-178(8). */
    @Test
    fun f010_registrarDesdeHoyMientrasSuenaSilenciaYSoloQuedaLuis() {
        val realizada = a.copy(estado = EstadoToma.Realizada, horaReal = en(14, 3, 5))
        assertEquals(RevisionAlarma(listOf(enL), silenciar = true), revisar(compartida, listOf(realizada, l), listOf(deAna, deLuis), en(14, 3, 5)))
    }

    /** Escenario «Alarma compartida» de F010: con Ana realizada y Luis omitido, la notificación se retira. También BR-097. */
    @Test
    fun br097_resueltasLasDosTomasLaNotificacionSeRetira() {
        val realizada = a.copy(estado = EstadoToma.Realizada, horaReal = en(14, 3, 2))
        val omitida = l.copy(estado = EstadoToma.Omitida)
        assertEquals(RevisionAlarma(emptyList(), silenciar = true), revisar(compartida, listOf(realizada, omitida), listOf(deAna, deLuis), en(14, 3, 3)))
    }

    /** Escenario «Posponer desde la alarma» de F010: la toma pospuesta sale de la notificación. También D-178(6). */
    @Test
    fun f010_laTomaPospuestaDesdeLaAlarmaSaleDeLaNotificacion() {
        val pospuesta = a.copy(previsto = en(14, 4), previstoPauta = en(14, 3))
        assertEquals(RevisionAlarma(listOf(enL), silenciar = true), revisar(compartida, listOf(pospuesta, l), listOf(deAna, deLuis), en(14, 3, 2)))
    }

    /**
     * Escenario «Posponer desde el recordatorio una toma de la alarma» de F010: la alarma de escalado de las 09:15
     * de la toma de las 09:00, pospuesta a las 11:00, se retira. También D-161, D-178(6), (8).
     */
    @Test
    fun f010_posponerDesdeElRecordatorioRetiraLaAlarma() {
        val pospuesta = toma("e", "te", en(14, 11), previstoPauta = en(14, 9))
        assertEquals(
            RevisionAlarma(emptyList(), silenciar = true),
            revisar(listOf(TomaEnAlarma("e", en(14, 9))), listOf(pospuesta, toma("f", "te", en(14, 21))), listOf(deManana), en(14, 9, 20)),
        )
    }

    /**
     * Escenarios «La toma de la alarma vence», «La toma vence mientras suena la alarma» y «La toma vence con la
     * pantalla de alarma abierta» de F010: con `ahora` igual al vencimiento (03:30), la toma sale y la notificación
     * se retira sin silenciar. También BR-046a, D-178(7), (13).
     */
    @Test
    fun f010_alVencerLaUnicaTomaLaNotificacionSeRetiraSinSilenciar() {
        assertEquals(RevisionAlarma(emptyList(), silenciar = false), revisar(listOf(enA), listOf(a), listOf(deAnaCorta), en(14, 3, 30)))
    }

    /** Límite de BR-046a: un minuto antes del vencimiento la toma sigue en la alarma. También D-178(7). */
    @Test
    fun br046a_antesDelVencimientoLaTomaSigueEnLaAlarma() {
        assertEquals(RevisionAlarma(listOf(enA), silenciar = false), revisar(listOf(enA), listOf(a), listOf(deAnaCorta), en(14, 3, 29)))
    }

    /**
     * Escenario «Vence una toma de una alarma compartida» de F010: a las 03:30 vence la de Ana; la alarma sigue
     * sonando y solo lista a Luis. También BR-096, BR-097, D-178(7), (13).
     */
    @Test
    fun f010_venceUnaTomaDeUnaAlarmaCompartidaYSigueSonandoConLaOtra() {
        assertEquals(RevisionAlarma(listOf(enL), silenciar = false), revisar(compartida, listOf(a, l), listOf(deAnaCorta, deLuis), en(14, 3, 30)))
    }

    /** Escenario «La toma de la alarma pasa la medianoche sin vencer» de F010. También D-178(7). */
    @Test
    fun f010_laTomaQuePasaLaMedianocheSinVencerSigueEnLaAlarma() {
        val enN = TomaEnAlarma("n", en(14, 23, 30))
        assertEquals(RevisionAlarma(listOf(enN), silenciar = false), revisar(listOf(enN), listOf(toma("n", "tn", en(14, 23, 30))), listOf(nocturna), en(15, 0, 0)))
    }

    /** Escenario «Suspender con la pantalla de alarma abierta» de F010: la alarma sigue sonando con las dos tomas. También D-178(13). */
    @Test
    fun f010_suspenderElTratamientoNoSacaLaTomaNiSilencia() {
        val suspendido = deLuis.copy(suspensiones = listOf(Suspension("s", en(14, 3, 10))))
        assertEquals(RevisionAlarma(compartida, silenciar = false), revisar(compartida, listOf(a, l), listOf(deAna, suspendido), en(14, 3, 20)))
    }

    /** D-178(13): finalizar el tratamiento no saca la toma ni silencia la alarma. También BR-096. */
    @Test
    fun br096_finalizarElTratamientoNoSacaLaTomaNiSilencia() {
        val finalizado = deLuis.copy(finalizadoEn = en(14, 3, 10))
        assertEquals(RevisionAlarma(compartida, silenciar = false), revisar(compartida, listOf(a, l), listOf(deAna, finalizado), en(14, 3, 20)))
    }

    /** D-178(13): cambiar la pauta (la de Luis pasa a las 03:00 y a las 12:00) no saca la toma ni silencia la alarma. También BR-096. */
    @Test
    fun br096_cambiarLaPautaNoSacaLaTomaNiSilencia() {
        val cambiado = deLuis.copy(pauta = Pauta.HorariosDiarios(listOf(h(3), h(12))))
        assertEquals(RevisionAlarma(compartida, silenciar = false), revisar(compartida, listOf(a, l), listOf(deAna, cambiado), en(14, 3, 20)))
    }

    /** BR-096, D-178(8): eliminar una toma por otra vía la saca de la notificación y silencia la alarma. */
    @Test
    fun br096_unaTomaEliminadaSaleYSilencia() {
        assertEquals(RevisionAlarma(listOf(enA), silenciar = true), revisar(compartida, listOf(a), listOf(deAna, deLuis), en(14, 3, 5)))
    }

    /** BR-096, D-178(8): una toma cuyo tratamiento ya no existe se trata como eliminada. */
    @Test
    fun br096_unaTomaSinTratamientoSeTrataComoEliminada() {
        assertEquals(RevisionAlarma(listOf(enA), silenciar = true), revisar(compartida, listOf(a, l), listOf(deAna), en(14, 3, 5)))
    }

    /** BR-096: sin cambios en las tomas, la notificación sigue igual y suena. */
    @Test
    fun br096_sinCambiosLaAlarmaSigueIgual() {
        assertEquals(RevisionAlarma(compartida, silenciar = false), revisar(compartida, listOf(a, l), listOf(deAna, deLuis), en(14, 3, 5)))
    }

    // ---------- puedeCerrar ----------

    /** Escenario «Silenciar sin registrar» de F010: silenciada, con la toma pendiente, el botón fijo es «Cerrar». También BR-096, D-178(3). */
    @Test
    fun f010_trasSilenciarSinRegistrarSeOfreceCerrar() {
        assertTrue(AlarmaDeToma.puedeCerrar(true, listOf(EstadoEnAlarma.Pendiente(true))))
    }

    /** Escenario «Cerrar con tomas pendientes» de F010: silenciada, con una toma sin «Posponer», también se ofrece «Cerrar». También D-178(3). */
    @Test
    fun f010_silenciadaConTomasPendientesSeOfreceCerrar() {
        assertTrue(AlarmaDeToma.puedeCerrar(true, listOf(EstadoEnAlarma.Pendiente(false), EstadoEnAlarma.Omitida)))
    }

    /** BR-096, D-178(3): sin silenciar y con alguna toma pendiente, el botón fijo es «Silenciar». */
    @Test
    fun br096_sonandoConUnaTomaPendienteNoSeOfreceCerrar() {
        assertFalse(AlarmaDeToma.puedeCerrar(false, listOf(EstadoEnAlarma.Realizada(en(14, 3, 2)), EstadoEnAlarma.Pendiente(false))))
    }

    /** Escenario «Cerrar con todas las tomas resueltas» de F010. También BR-096, D-178(3). */
    @Test
    fun f010_conTodasLasTomasResueltasSeOfreceCerrar() {
        assertTrue(AlarmaDeToma.puedeCerrar(false, listOf(EstadoEnAlarma.Realizada(en(14, 3, 2)))))
    }

    /** D-178(6): una toma pospuesta cuenta como resuelta para «Cerrar». También BR-096. */
    @Test
    fun br096_unaPospuestaCuentaComoResueltaParaCerrar() {
        assertTrue(AlarmaDeToma.puedeCerrar(false, listOf(EstadoEnAlarma.Pospuesta(en(14, 4)), EstadoEnAlarma.Omitida)))
    }

    /** D-178(3), (8): sin tarjetas (todas eliminadas) no queda ninguna pendiente y se ofrece «Cerrar». */
    @Test
    fun br096_sinTarjetasSeOfreceCerrar() {
        assertTrue(AlarmaDeToma.puedeCerrar(false, emptyList()))
    }

    // ---------- Varias alarmas en la pantalla: anadir, silenciadaEnPantalla y puedeCerrarPantalla (D-234) ----------

    /** Alarmas de las 03:00 y de las 03:30 del sábado 14-11. */
    private val a300 = en(14, 3)
    private val a330 = en(14, 3, 30)
    private val luis330 = TomaEnAlarma("l", a330)
    private val pedro330 = TomaEnAlarma("p", a330)
    private fun enPantalla(toma: TomaEnAlarma, alarma: Instant) = TomaEnPantalla(toma, alarma)

    /**
     * Escenario «Llega otra alarma con la pantalla abierta» de F010: la tarjeta de Luis (03:30) se añade al final,
     * debajo de la de Ana (03:00), y cuenta como nueva. También D-234(1), (4).
     */
    @Test
    fun br097_unaAlarmaQueLlegaConLaPantallaAbiertaAnadeSuTarjetaAlFinal() {
        assertEquals(
            AlarmaAnadida(listOf(enPantalla(enA, a300), enPantalla(luis330, a330)), nuevas = listOf("l"), vueltas = emptyList()),
            AlarmaDeToma.anadir(listOf(enPantalla(enA, a300)), a330, listOf(luis330)),
        )
    }

    /**
     * Escenario «Tocar una notificación abre todas las alarmas» de F010: al abrir, desde una pantalla vacía, las
     * tarjetas de las 03:00 y de las 03:30 quedan en el orden en que se añaden sus alarmas. También D-234(1), (4).
     */
    @Test
    fun d234_alAbrirConVariasAlarmasLasTarjetasSiguenElOrdenDeSusAlarmas() {
        val primera = AlarmaDeToma.anadir(emptyList(), a300, listOf(enA))
        val segunda = AlarmaDeToma.anadir(primera.mostradas, a330, listOf(luis330))
        assertEquals(listOf("a"), primera.nuevas)
        assertEquals(listOf(enPantalla(enA, a300), enPantalla(luis330, a330)), segunda.mostradas)
    }

    /** D-234(4): las tomas de una alarma que llega se añaden al final en el orden de su notificación. También BR-097. */
    @Test
    fun d234_lasTomasDeUnaAlarmaQueLlegaSeAnadenEnSuOrden() {
        val r = AlarmaDeToma.anadir(listOf(enPantalla(enA, a300)), a330, listOf(pedro330, luis330))
        assertEquals(listOf("a", "p", "l"), r.mostradas.map { it.toma.tomaId })
        assertEquals(listOf("p", "l"), r.nuevas)
    }

    /**
     * Escenario «Una toma pospuesta vuelve a sonar con su tarjeta en la pantalla» de F010: Ana (03:00), pospuesta a
     * las 03:30, vuelve a sonar; su única tarjeta sigue en su sitio, con la hora y la alarma nuevas, y cuenta como
     * vuelta, no como nueva. También D-234(8).
     */
    @Test
    fun d234_unaTomaPospuestaQueVuelveASonarConservaSuSitio() {
        val anaPospuesta = TomaEnAlarma("a", a330)
        assertEquals(
            AlarmaAnadida(listOf(enPantalla(anaPospuesta, a330), enPantalla(enL, a300)), nuevas = emptyList(), vueltas = listOf("a")),
            AlarmaDeToma.anadir(listOf(enPantalla(enA, a300), enPantalla(enL, a300)), a330, listOf(anaPospuesta)),
        )
    }

    /** D-234(8): en una misma alarma puede volver una toma pospuesta y llegar otra nueva; cada toma tiene una sola tarjeta. */
    @Test
    fun d234_enUnaMismaAlarmaPuedenVolverUnasTomasYLlegarOtras() {
        val anaPospuesta = TomaEnAlarma("a", a330)
        assertEquals(
            AlarmaAnadida(
                listOf(enPantalla(anaPospuesta, a330), enPantalla(enL, a300), enPantalla(pedro330, a330)),
                nuevas = listOf("p"), vueltas = listOf("a"),
            ),
            AlarmaDeToma.anadir(listOf(enPantalla(enA, a300), enPantalla(enL, a300)), a330, listOf(anaPospuesta, pedro330)),
        )
    }

    /** D-234(8): volver a leer una alarma que ya está en la pantalla, con las mismas horas listadas, no la cambia. */
    @Test
    fun d234_unaAlarmaQueYaEstaEnLaPantallaNoLaCambia() {
        val mostradas = listOf(enPantalla(enA, a300), enPantalla(luis330, a330))
        assertEquals(AlarmaAnadida(mostradas, emptyList(), emptyList()), AlarmaDeToma.anadir(mostradas, a330, listOf(luis330)))
    }

    /**
     * Escenario «Vence la toma de una alarma mientras otra suena con la pantalla abierta» de F010: retirada la
     * notificación de las 03:00, volver a leer la de las 03:30 no quita la tarjeta de Ana. También D-234(9).
     */
    @Test
    fun d234_anadirUnaAlarmaNoQuitaLasTarjetasDeOtras() {
        val mostradas = listOf(enPantalla(enA, a300), enPantalla(luis330, a330))
        assertEquals(mostradas, AlarmaDeToma.anadir(mostradas, a330, listOf(luis330)).mostradas)
        assertEquals(mostradas, AlarmaDeToma.anadir(mostradas, a330, emptyList()).mostradas)
    }

    /**
     * Escenario «Tocar una notificación abre todas las alarmas», ejemplo silenciada/silenciada, de F010: la pantalla
     * indica «Silenciada». También D-234(11).
     */
    @Test
    fun d234_conTodasLasAlarmasDeLaPantallaSilenciadasSeIndicaSilenciada() {
        assertTrue(AlarmaDeToma.silenciadaEnPantalla(listOf(a300, a330), setOf(a300, a330)))
    }

    /**
     * Escenarios «Tocar una notificación abre todas las alarmas», ejemplo silenciada/sonando, «Llega otra alarma con
     * la pantalla silenciada» y «Una alarma silenciada desde su notificación y otra sonando» de F010: con una alarma
     * sonando, la pantalla no indica «Silenciada». También D-234(3), (11).
     */
    @Test
    fun d234_conUnaAlarmaDeLaPantallaSonandoNoSeIndicaSilenciada() {
        assertFalse(AlarmaDeToma.silenciadaEnPantalla(listOf(a300, a330), setOf(a300)))
    }

    /** Escenario «Tocar una notificación abre todas las alarmas», ejemplo sonando/sonando, de F010. También D-234(11). */
    @Test
    fun d234_conTodasLasAlarmasSonandoNoSeIndicaSilenciada() {
        assertFalse(AlarmaDeToma.silenciadaEnPantalla(listOf(a300, a330), emptySet()))
    }

    /** D-234(11): sin alarmas en la pantalla no se indica «Silenciada», aunque haya otras silenciadas. */
    @Test
    fun d234_sinAlarmasEnLaPantallaNoSeIndicaSilenciada() {
        assertFalse(AlarmaDeToma.silenciadaEnPantalla(emptyList(), setOf(a300)))
    }

    /** D-234(11): una alarma silenciada que no está en la pantalla no cuenta para el rótulo. */
    @Test
    fun d234_unaAlarmaSilenciadaQueNoEstaEnLaPantallaNoCuenta() {
        assertFalse(AlarmaDeToma.silenciadaEnPantalla(listOf(a330), setOf(a300)))
    }

    private val pendiente = EstadoEnAlarma.Pendiente(true)

    /**
     * Escenarios «Tocar una notificación abre todas las alarmas», ejemplo silenciada/silenciada, y «Silenciar en la
     * pantalla silencia todas las alarmas que muestra» de F010: el botón fijo es «Cerrar». También D-234(11), D-178(3).
     */
    @Test
    fun d234_conTodasLasAlarmasSilenciadasSeOfreceCerrar() {
        assertTrue(AlarmaDeToma.puedeCerrarPantalla(listOf(a300 to pendiente, a330 to pendiente), setOf(a300, a330)))
    }

    /**
     * Escenarios «Tocar una notificación abre todas las alarmas», ejemplo silenciada/sonando, «Llega otra alarma con
     * la pantalla silenciada» y «Una alarma silenciada desde su notificación y otra sonando» de F010: el botón fijo
     * es «Silenciar». También D-234(3), (11).
     */
    @Test
    fun d234_conUnaAlarmaSonandoConTomasPendientesNoSeOfreceCerrar() {
        assertFalse(AlarmaDeToma.puedeCerrarPantalla(listOf(a300 to pendiente, a330 to pendiente), setOf(a300)))
    }

    /** Escenario «Tocar una notificación abre todas las alarmas», ejemplo sonando/sonando, de F010. También D-234(11). */
    @Test
    fun d234_conTodasLasAlarmasSonandoNoSeOfreceCerrar() {
        assertFalse(AlarmaDeToma.puedeCerrarPantalla(listOf(a300 to pendiente, a330 to pendiente), emptySet()))
    }

    /** D-234(11): una alarma con todas sus tomas resueltas y otra silenciada ofrecen «Cerrar». También D-178(3). */
    @Test
    fun d234_unaAlarmaResueltaYOtraSilenciadaOfrecenCerrar() {
        assertTrue(AlarmaDeToma.puedeCerrarPantalla(listOf(a300 to EstadoEnAlarma.Realizada(en(14, 3, 32)), a330 to pendiente), setOf(a330)))
    }

    /**
     * Escenario «Resolver por otra vía una toma de una de las alarmas de la pantalla» de F010: la de las 03:00 queda
     * silenciada y resuelta, pero la de las 03:30 suena con su toma pendiente; el botón fijo es «Silenciar».
     * También D-234(10), (11).
     */
    @Test
    fun d234_resueltaPorOtraViaUnaAlarmaYOtraSonandoNoSeOfreceCerrar() {
        assertFalse(AlarmaDeToma.puedeCerrarPantalla(listOf(a300 to EstadoEnAlarma.Realizada(en(14, 3, 32)), a330 to pendiente), setOf(a300)))
    }

    /** D-234(11), D-178(6): una toma pospuesta cuenta como resuelta en su alarma, también con varias alarmas. */
    @Test
    fun d234_unaPospuestaCuentaComoResueltaEnSuAlarma() {
        assertTrue(AlarmaDeToma.puedeCerrarPantalla(listOf(a300 to EstadoEnAlarma.Pospuesta(en(14, 4)), a330 to EstadoEnAlarma.Omitida), emptySet()))
    }

    /** D-234(11): con una sola alarma, «Cerrar» se decide como hasta ahora (D-178(3), (6)). También BR-096. */
    @Test
    fun d234_conUnaSolaAlarmaCerrarSeDecideComoAntes() {
        val casos = listOf(
            listOf<EstadoEnAlarma>(pendiente),
            listOf(EstadoEnAlarma.Pendiente(false), EstadoEnAlarma.Omitida),
            listOf(EstadoEnAlarma.Realizada(en(14, 3, 2))),
            listOf(EstadoEnAlarma.Pospuesta(en(14, 4)), pendiente),
            emptyList(),
        )
        for (estados in casos) for (silenciada in listOf(true, false)) {
            assertEquals(
                AlarmaDeToma.puedeCerrar(silenciada, estados),
                AlarmaDeToma.puedeCerrarPantalla(estados.map { a300 to it }, if (silenciada) setOf(a300) else emptySet()),
                "silenciada = $silenciada, estados = $estados",
            )
        }
    }
}
