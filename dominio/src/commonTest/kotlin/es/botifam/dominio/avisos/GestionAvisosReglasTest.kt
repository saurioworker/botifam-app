package es.botifam.dominio.avisos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.cantidadConUnidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquinEnMemoria
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.valorValido
import es.botifam.dominio.grupo.RepositorioGrupoEnMemoria
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.miembros.RelojFijo
import es.botifam.dominio.miembros.RepositorioMiembrosEnMemoria
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.RepositorioTomasEnMemoria
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.RepositorioTratamientosEnMemoria
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toInstant

/** Tests de reglas de la lectura de avisos para retirar recordatorios (D-161, ADR-004). */
class GestionAvisosReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(14, 9, 5))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private val gestion = GestionAvisos(tomas, RepositorioTratamientosEnMemoria(), RepositorioMiembrosEnMemoria(), botiquin, RepositorioGrupoEnMemoria(), reloj)
    private fun toma(id: String, previsto: Instant, estado: EstadoToma = EstadoToma.Pendiente, previstoPauta: Instant? = null) =
        Toma(id, "t", previsto, Cantidad(1000), "comprimido", estado, previstoPauta = previstoPauta)

    /**
     * Escenario «Posponer desde el recordatorio» de F010: al posponer la toma de las 09:00 a las 11:00, su
     * recordatorio desaparece porque su hora aún no ha llegado; también el de una toma de mañana. El de la
     * atrasada se conserva y el de la realizada se retira por estar resuelta. También BR-090c, D-161, D-168.
     */
    @Test
    fun f010_seRetiranLosRecordatoriosDePospuestasYResueltasPeroNoLosDeLasAtrasadas() = runTest {
        tomas.lista.value = listOf(
            toma("atrasada", en(14, 8)),
            toma("pospuesta", en(14, 11), previstoPauta = en(14, 9)),
            toma("manana", en(15, 9)),
            toma("hecha", en(14, 9), EstadoToma.Realizada),
        )
        val visibles = listOf("atrasada", "pospuesta", "manana", "hecha").map { NotificacionToma(it, TipoAviso.Recordatorio) }
        assertEquals(
            listOf("pospuesta", "manana", "hecha").map { NotificacionToma(it, TipoAviso.Recordatorio) },
            gestion.aRetirar(visibles),
        )
    }
}

/**
 * Tests de reglas de la retirada de notificaciones de toma y de la emisión retrasada tras registrar, omitir,
 * eliminar, cambiar la pauta, suspender o finalizar (BR-090c, BR-092, D-168, D-177), de punta a punta con los
 * dobles en memoria. Escenarios de F010.
 */
class AvisosTrasCambiosReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(14, 8)) // sábado 14-11, 08:00
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val repo = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private val miembros = RepositorioMiembrosEnMemoria()
    private var n = 0
    private val ids = { "id${++n}" }
    private val tratamientos = GestionTratamientos(repo, miembros, botiquin, ids, reloj)
    private val tomas = GestionTomas(tomasRepo, repo, botiquin, ids, reloj)
    private val avisos = GestionAvisos(tomasRepo, repo, miembros, botiquin, RepositorioGrupoEnMemoria(), reloj)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad.de(1))
    private fun tomaDe(instante: Instant) = tomasRepo.lista.value.first { it.tratamientoId == "t" && it.previsto == instante }
    private fun recordatorio(id: String) = NotificacionToma(id, TipoAviso.Recordatorio)
    private fun vencida(id: String) = NotificacionToma(id, TipoAviso.Vencida)

    @BeforeTest
    fun preparar() = runTest {
        miembros.insertar(Miembro("ana", "g", Nombre.crear("Ana").valorValido()))
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "ibu", Cantidad.de(30), YearMonth(2028, 1), en(1, 0)))
        // Diaria a las 09:00 y a las 21:00: la de las 09:00 vence a las 21:00.
        repo.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 10), pauta = Pauta.HorariosDiarios(listOf(h(9), h(21)))))
        tomas.actualizarVentana()
    }

    /** Escenario «Registrar retira el recordatorio» de F010. También D-168. */
    @Test
    fun f010_registrarDesdeHoyRetiraElRecordatorio() = runTest {
        val id = tomaDe(en(14, 9)).id
        reloj.instante = en(14, 9, 10)
        assertEquals(GestionTomas.Resultado.Hecho, tomas.realizar(id, en(14, 9, 5), null))
        assertEquals(listOf(recordatorio(id)), avisos.aRetirar(listOf(recordatorio(id))))
    }

    /** Escenario «Cancelar la confirmación mantiene el recordatorio» de F010: sin registrar, la toma sigue pendiente. También D-168. */
    @Test
    fun f010_cancelarLaConfirmacionMantieneElRecordatorio() = runTest {
        val id = tomaDe(en(14, 9)).id
        reloj.instante = en(14, 9, 10)
        assertEquals(emptyList(), avisos.aRetirar(listOf(recordatorio(id))))
    }

    /** Escenario «Resolver días después retira el aviso de toma vencida» de F010: la del lunes 16, omitida el jueves 19. También D-168. */
    @Test
    fun f010_resolverDiasDespuesRetiraElAvisoDeTomaVencida() = runTest {
        reloj.instante = en(16, 8)
        tomas.actualizarVentana()
        val id = tomaDe(en(16, 9)).id
        reloj.instante = en(19, 10)
        assertEquals(GestionTomas.Resultado.Hecho, tomas.omitir(id))
        assertEquals(listOf(vencida(id)), avisos.aRetirar(listOf(vencida(id))))
    }

    /** Escenario «Eliminar la toma retira su recordatorio» de F010. También D-151, D-168. */
    @Test
    fun f010_eliminarLaTomaRetiraSuRecordatorio() = runTest {
        val id = tomaDe(en(14, 9)).id
        reloj.instante = en(14, 9, 10)
        assertTrue(tomas.eliminar(id))
        assertEquals(listOf(recordatorio(id)), avisos.aRetirar(listOf(recordatorio(id))))
    }

    /** Escenario «Omitir las atrasadas al cambiar la pauta retira su recordatorio» de F010. También BR-033a, D-116, D-168. */
    @Test
    fun f010_omitirLasAtrasadasAlCambiarLaPautaRetiraSuRecordatorio() = runTest {
        val id = tomaDe(en(14, 9)).id
        reloj.instante = en(14, 9, 30)
        val cambios = GestionTratamientos.Cambios("", "", false, null, Pauta.HorariosDiarios(listOf(h(10), h(21))))
        assertEquals(emptyList(), tratamientos.modificar("t", cambios, omitirAtrasadas = true))
        assertEquals(EstadoToma.Omitida, tomaDe(en(14, 9)).estado)
        assertEquals(listOf(recordatorio(id)), avisos.aRetirar(listOf(recordatorio(id))))
    }

    /** Escenario «Suspender conserva el recordatorio de la toma atrasada» de F010. También D-119, D-168. */
    @Test
    fun f010_suspenderConservaElRecordatorioDeLaTomaAtrasada() = runTest {
        val id = tomaDe(en(14, 9)).id
        reloj.instante = en(14, 9, 30)
        assertEquals(emptyList(), tratamientos.suspender("t", GestionTratamientos.PeticionSuspension(LocalDate(2026, 11, 14), null)))
        assertEquals(EstadoToma.Pendiente, tomaDe(en(14, 9)).estado)
        assertEquals(emptyList(), avisos.aRetirar(listOf(recordatorio(id))))
    }

    /** Escenario «Finalizar conserva el recordatorio de la toma atrasada» de F010. También D-119, D-168. */
    @Test
    fun f010_finalizarConservaElRecordatorioDeLaTomaAtrasada() = runTest {
        val id = tomaDe(en(14, 9)).id
        reloj.instante = en(14, 9, 30)
        tratamientos.finalizar("t")
        assertEquals(EstadoToma.Pendiente, tomaDe(en(14, 9)).estado)
        assertEquals(emptyList(), avisos.aRetirar(listOf(recordatorio(id))))
    }

    /**
     * Escenario «Volver a pendiente no repone el recordatorio» de F010: corregida a pendiente a las 09:20, el
     * plan no tiene el recordatorio de las 09:00 y sí su aviso de toma vencida. También BR-047, D-168.
     */
    @Test
    fun f010_volverAPendienteNoReponeElRecordatorioPeroSiElAvisoDeTomaVencida() = runTest {
        val id = tomaDe(en(14, 9)).id
        reloj.instante = en(14, 9, 5)
        assertEquals(GestionTomas.Resultado.Hecho, tomas.realizar(id, en(14, 9, 5), null))
        reloj.instante = en(14, 9, 20)
        assertTrue(tomas.volverAPendiente(id))
        assertEquals(listOf(Aviso(en(14, 21), TipoAviso.Vencida, id)), avisos.plan(false).filter { it.tomaId == id })
    }

    /**
     * Escenario «Recordatorio retrasado más allá del vencimiento» de F010: al emitirse a las 09:12 el instante de
     * las 09:00, no se notifica el recordatorio de la toma que venció a las 09:10, y sí el de otra toma de ese
     * instante que aún no ha vencido. También BR-092, D-177.
     */
    @Test
    fun f010_alEmitirseTrasElVencimientoNoSeNotificaElRecordatorio() = runTest {
        repo.insertar(Tratamiento("u", "ana", "ibu", LocalDate(2026, 11, 10), pauta = Pauta.HorariosDiarios(listOf(h(9), h(9, 10)))))
        tomasRepo.lista.value += listOf(
            Toma("u9", "u", en(14, 9), Cantidad.de(1), "comprimido"),
            Toma("u910", "u", en(14, 9, 10), Cantidad.de(1), "comprimido"),
        )
        val id = tomaDe(en(14, 9)).id
        reloj.instante = en(14, 9, 12)
        assertEquals(listOf(Aviso(en(14, 9), TipoAviso.Recordatorio, id)), avisos.dePara(en(14, 9), false).map { it.aviso })
    }
}

/**
 * Tests de reglas de la alarma de toma ya publicada leída con los datos guardados y el reloj (`GestionAvisos`:
 * `abrirAlarma`, `tarjetasAlarma`, `revisarAlarma`), de punta a punta con los dobles en memoria (BR-096, BR-097,
 * D-178). Escenarios de F010.
 */
class AlarmaEnGestionAvisosReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(14, 3, 2), madrid) // sábado 14-11, 03:02
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val repo = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private val miembros = RepositorioMiembrosEnMemoria()
    private var n = 0
    private val ids = { "id${++n}" }
    private val tratamientos = GestionTratamientos(repo, miembros, botiquin, ids, reloj)
    private val tomas = GestionTomas(tomasRepo, repo, botiquin, ids, reloj)
    private val avisos = GestionAvisos(tomasRepo, repo, miembros, botiquin, RepositorioGrupoEnMemoria(), reloj)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad.de(1))
    private val enA = TomaEnAlarma("a", en(14, 3))
    private val enL = TomaEnAlarma("l", en(14, 3))
    private val compartida = listOf(enA, enL)
    private fun toma(id: String) = tomasRepo.lista.value.single { it.id == id }

    /**
     * Alarma compartida de las 03:00: Ana (ibuprofeno 400 mg, diaria a las 03:00, sin fin) y Luis (paracetamol,
     * diaria a las 03:00 y a las 09:00).
     */
    @BeforeTest
    fun preparar() = runTest {
        miembros.insertar(Miembro("ana", "g", Nombre.crear("Ana").valorValido()))
        miembros.insertar(Miembro("luis", "g", Nombre.crear("Luis").valorValido()))
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido", "400 mg")))
        botiquin.insertarMedicamento(Medicamento("par", "g", DatosMedicamento("Paracetamol", "comprimido")))
        botiquin.insertarEnvase(Envase("e1", "ibu", Cantidad.de(30), YearMonth(2028, 1), en(1, 0)))
        botiquin.insertarEnvase(Envase("e2", "par", Cantidad.de(30), YearMonth(2028, 1), en(1, 0)))
        repo.insertar(Tratamiento("ta", "ana", "ibu", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(h(3))), conAlarma = true))
        repo.insertar(Tratamiento("tl", "luis", "par", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(h(3), h(9))), conAlarma = true))
        tomasRepo.lista.value = listOf(
            Toma("a", "ta", en(14, 3), Cantidad.de(1), "comprimido"),
            Toma("l", "tl", en(14, 3), Cantidad.de(1), "comprimido"),
        )
    }

    /** Escenario «Reabrir la alarma tras resolver una toma» de F010: Ana registrada desde Hoy. También D-178(8). */
    @Test
    fun f010_alReabrirTrasRegistrarDesdeHoySoloSeMuestraLaDeLuis() = runTest {
        assertEquals(GestionTomas.Resultado.Hecho, tomas.realizar("a", en(14, 3, 2), null))
        assertEquals(listOf(enL), avisos.abrirAlarma(compartida))
    }

    /**
     * Escenario «Alarma compartida» de F010: una tarjeta por toma, con miembro, medicamento con concentración,
     * dosis con unidad, hora prevista y estado. También BR-097, D-178(9), UX-03.
     */
    @Test
    fun br097_laAlarmaCompartidaTieneUnaTarjetaPorTomaConSusDatos() = runTest {
        val dosis = cantidadConUnidad(Cantidad.de(1), "comprimido")
        assertEquals(
            listOf(
                TarjetaAlarma("a", "Ana", "Ibuprofeno 400 mg", dosis, en(14, 3), EstadoEnAlarma.Pendiente(true)),
                TarjetaAlarma("l", "Luis", "Paracetamol", dosis, en(14, 3), EstadoEnAlarma.Pendiente(true)),
            ),
            avisos.tarjetasAlarma(compartida),
        )
    }

    /** Escenario «Alarma compartida» de F010: «Realizada» en la tarjeta de Ana solo afecta a la toma de Ana. También BR-097, D-178(5). */
    @Test
    fun br097_realizarLaTomaDeAnaSoloCambiaSuTarjeta() = runTest {
        assertEquals(GestionTomas.Resultado.Hecho, tomas.realizar("a", en(14, 3, 2), null))
        assertEquals(
            listOf(EstadoEnAlarma.Realizada(en(14, 3, 2)), EstadoEnAlarma.Pendiente(true)),
            avisos.tarjetasAlarma(compartida).map { it.estado },
        )
    }

    /** Escenario «Posponer desde la alarma» de F010: la tarjeta muestra la hora nueva (04:00) y el estado pospuesta. También D-160, D-178(3). */
    @Test
    fun f010_laTarjetaDeLaTomaPospuestaMuestraLaHoraNueva() = runTest {
        assertEquals(GestionTomas.Resultado.Hecho, tomas.posponer("a", en(14, 4)))
        val tarjeta = avisos.tarjetasAlarma(listOf(enA)).single()
        assertEquals(en(14, 4), tarjeta.previsto)
        assertEquals(EstadoEnAlarma.Pospuesta(en(14, 4)), tarjeta.estado)
    }

    /** Escenario «Registrar desde Hoy mientras suena la alarma» de F010: se silencia y solo queda Luis. También BR-096, D-178(8). */
    @Test
    fun f010_registrarDesdeHoyMientrasSuenaSilenciaYSoloQuedaLuis() = runTest {
        assertEquals(GestionTomas.Resultado.Hecho, tomas.realizar("a", en(14, 3, 2), null))
        assertEquals(RevisionAlarma(listOf(enL), silenciar = true), avisos.revisarAlarma(compartida))
    }

    /** Escenario «Suspender con la pantalla de alarma abierta» de F010: la alarma sigue sonando con las dos tomas. También D-178(13). */
    @Test
    fun f010_suspenderElTratamientoDeLuisNoSilenciaLaAlarma() = runTest {
        reloj.instante = en(14, 3, 10)
        assertEquals(emptyList(), tratamientos.suspender("tl", GestionTratamientos.PeticionSuspension(LocalDate(2026, 11, 14), null)))
        assertEquals(EstadoToma.Pendiente, toma("l").estado)
        assertEquals(RevisionAlarma(compartida, silenciar = false), avisos.revisarAlarma(compartida))
    }

    /** Escenario «Suspender con la pantalla de alarma abierta» de F010: la tarjeta de Luis pierde «Posponer». También BR-046b, D-178(13). */
    @Test
    fun f010_suspenderElTratamientoDeLuisQuitaPosponerASuTarjeta() = runTest {
        reloj.instante = en(14, 3, 10)
        assertEquals(emptyList(), tratamientos.suspender("tl", GestionTratamientos.PeticionSuspension(LocalDate(2026, 11, 14), null)))
        assertEquals(
            listOf(EstadoEnAlarma.Pendiente(true), EstadoEnAlarma.Pendiente(false)),
            avisos.tarjetasAlarma(compartida).map { it.estado },
        )
    }

    /** Escenario «La toma de la alarma vence» de F010: con el reloj en su vencimiento (15-11, 03:00), se retira sin silenciar. También BR-046a, D-178(7). */
    @Test
    fun f010_alVencerLaTomaDeAnaLaNotificacionSeRetiraSinSilenciar() = runTest {
        reloj.instante = en(15, 3)
        assertEquals(RevisionAlarma(emptyList(), silenciar = false), avisos.revisarAlarma(listOf(enA)))
    }
}
