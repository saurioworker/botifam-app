package es.botifam.ui.hoy

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.Tratamiento
import es.botifam.ui.RepositoriosEnMemoria
import es.botifam.ui.hoy.FilasDePrueba.miembro
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toInstant

/**
 * Tests de reglas de Hoy: el filtro común por miembro de Hoy, la consulta de tratamientos y el historial (BR-075),
 * la corrección de una toma desde su detalle (F007), cuándo ofrece «Volver a pendiente» (BR-047, D-198, D-199) y el
 * texto de la confirmación de eliminar una toma (D-151, D-199(1)). Hoy, Más › Historial y el historial de un
 * tratamiento (P23) usan este ViewModel y la misma hoja de detalle.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HoyViewModelReglasTest {
    private val ana = miembro("ana", "Ana")
    private val luis = miembro("luis", "Luis")
    private val marta = miembro("marta", "Marta", retirado = true)
    private val miembros = listOf(luis, marta, ana)

    /** También D-158. Escenario «Miembro retirado fuera del filtro» de F011. */
    @Test
    fun br075_elFiltroNoOfreceLosMiembrosRetirados() {
        assertEquals(setOf(ana, luis), miembrosDelFiltro(miembros).toSet())
    }

    /**
     * También D-108. Orden alfabético de `plan.md`, con el criterio de la lista de miembros de F002 (sin distinguir
     * mayúsculas ni acentos).
     */
    @Test
    fun br075_elFiltroOfreceLosMiembrosEnOrdenAlfabetico() {
        val alvaro = miembro("alvaro", "Álvaro")
        val bea = miembro("bea", "bea")
        assertEquals(listOf(alvaro, bea, luis), miembrosDelFiltro(listOf(luis, bea, alvaro)))
    }

    /** También D-048. Escenario «Filtro elegido en Hoy» de F011 y «Filtro común con tratamientos» de F006. */
    @Test
    fun br075_elFiltroVigenteEsElMiembroElegido() {
        assertEquals(ana, filtroVigente("ana", miembros))
    }

    /** También D-158. Escenario «Miembro retirado fuera del filtro» de F011: el filtro de un retirado equivale a «Todos». */
    @Test
    fun br075_elFiltroDeUnMiembroRetiradoEquivaleATodos() {
        assertNull(filtroVigente("marta", miembros))
    }

    /** También D-048: sin miembro elegido (al abrir la app), el filtro muestra todos. */
    @Test
    fun br075_sinMiembroElegidoElFiltroEsTodos() {
        assertNull(filtroVigente(null, miembros))
    }

    /** Firma de `plan.md`: un miembro que ya no existe equivale a «Todos». */
    @Test
    fun br075_elFiltroDeUnMiembroQueNoExisteEquivaleATodos() {
        assertNull(filtroVigente("borrado", miembros))
    }

    // ---------- Volver a pendiente desde el detalle (P05, F007) ----------

    private val madrid = TimeZone.of("Europe/Madrid")

    /** Reloj fijo que el test adelanta a mano (ADR-005). */
    private val reloj = object : Reloj {
        var instante: Instant = LocalDateTime(2026, 11, 14, 8, 5).toInstant(madrid)
        override fun ahora() = instante
        override fun zona() = madrid
    }

    /**
     * `HoyViewModel` lleva un pulso de 30 s que no termina. Con planificadores distintos para `Main` y para
     * `runTest`, el pulso no avanza y `runTest` no lo espera al terminar.
     */
    @BeforeTest
    fun prepararMain() = Dispatchers.setMain(UnconfinedTestDispatcher(planMain))

    /** Planificador de `Main`: avanzarlo dispara el pulso de 30 s de la pantalla. */
    private val planMain = TestCoroutineScheduler()

    @AfterTest
    fun limpiarMain() = Dispatchers.resetMain()

    /**
     * Given una toma de 2 unidades realizada a las 08:05 que consumió 1 unidad de E1 (1 → 0) y 1 de E2 (2 → 1);
     * And después, a las 10:00, E2 se ajustó manualmente a 7. Devuelve el ViewModel con el detalle de la toma abierto.
     */
    private suspend fun detalleTrasAjusteManual(r: RepositoriosEnMemoria): Pair<HoyViewModel, Toma> {
        ConfiguracionInicial(r.grupo, r.ids).completar("Familia", "Ana")
        r.gestionBotiquin.crear(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first!!)
        val med = r.medicamentosActuales.value.single()
        val miembro = r.miembrosActuales.value.single()
        val alta = LocalDateTime(2026, 11, 1, 9, 0).toInstant(madrid)
        // E1 caduca antes que E2: el consumo FEFO empieza por E1 (BR-055).
        r.botiquin.insertarEnvase(Envase("E1", med.id, Cantidad.de(1), YearMonth(2027, 1), alta))
        r.botiquin.insertarEnvase(Envase("E2", med.id, Cantidad.de(2), YearMonth(2027, 6), alta))
        val tratamiento = Tratamiento(
            "t", miembro.id, med.id, LocalDate(2026, 11, 14),
            pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(2)))),
        )
        r.tratamientos.insertar(tratamiento)
        val toma = Toma("toma", "t", LocalDateTime(2026, 11, 14, 8, 0).toInstant(madrid), Cantidad.de(2), "comprimido")
        r.tomas.insertarSiFaltan(listOf(toma))
        assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.realizar(toma.id, reloj.ahora(), null))
        assertEquals(Cantidad.CERO, existencias(r, "E1"))
        assertEquals(Cantidad.de(1), existencias(r, "E2"))
        reloj.instante = LocalDateTime(2026, 11, 14, 10, 0).toInstant(madrid)
        val e2 = r.envasesActuales.value.single { it.id == "E2" }
        r.botiquin.actualizarEnvase(e2.copy(cantidad = Cantidad.de(7), ajustadoEn = reloj.ahora()))

        val vm = HoyViewModel(r.gestionTomas, r.gestionTratamientos, r.gestionMiembros, r.gestionBotiquin, r.ajustes, MutableStateFlow(null), madrid)
        val realizada = r.tomasActuales.value.single { it.id == toma.id }
        vm.verDetalle(HoyViewModel.Fila(realizada, tratamiento, miembro, med, emptyList(), atrasada = false))
        return vm to realizada
    }

    private fun existencias(r: RepositoriosEnMemoria, envaseId: String) = r.envasesActuales.value.single { it.id == envaseId }.cantidad

    /** También D-037, D-175. Escenario «Revertir tras un ajuste manual — cancelar» de F007. */
    @Test
    fun br048a_cancelarLaPreguntaTrasUnAjusteManualDejaLaTomaRealizadaYLasExistenciasSinCambios() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val (vm, toma) = detalleTrasAjusteManual(r)

        vm.volverAPendiente()
        val pregunta = assertNotNull(vm.detalle.value?.reversion, "volver a pendiente debe preguntar si devolver o mantener (D-037)")
        assertTrue(pregunta.preguntar)
        vm.cerrarDialogo()

        assertNull(vm.detalle.value?.reversion)
        val despues = r.tomasActuales.value.single { it.id == toma.id }
        assertEquals(EstadoToma.Realizada, despues.estado)
        assertEquals(toma.horaReal, despues.horaReal)
        assertEquals(Cantidad.CERO, existencias(r, "E1"))
        assertEquals(Cantidad.de(7), existencias(r, "E2"))
    }

    // ---------- «Volver a pendiente» en un tratamiento finalizado (BR-047, D-198, D-199) ----------

    private fun en(d: Int, hh: Int, mm: Int = 0, ss: Int = 0) = LocalDateTime(2026, 11, d, hh, mm, ss).toInstant(madrid)

    /**
     * Paracetamol de Ana desde el día `inicio`, a las 09:00, con su toma «toma» del día `dia` insertada. Deja el
     * reloj en `ahora`. Devuelve el ViewModel con `estado` recogido en segundo plano.
     */
    private suspend fun TestScope.paracetamol(
        r: RepositoriosEnMemoria,
        dia: Int = 14,
        fin: LocalDate? = null,
        ahora: Instant = en(14, 11),
        realizar: Boolean = true,
        suspender: Boolean = false,
    ): HoyViewModel {
        reloj.instante = en(dia, 10)
        ConfiguracionInicial(r.grupo, r.ids).completar("Familia", "Ana")
        r.gestionBotiquin.crear(DatosMedicamento.crear("Paracetamol", "comprimido", "1 g", "", "", "").first!!)
        val med = r.medicamentosActuales.value.single()
        val miembro = r.miembrosActuales.value.single()
        r.botiquin.insertarEnvase(Envase("E", med.id, Cantidad.de(20), YearMonth(2027, 6), en(1, 9)))
        r.tratamientos.insertar(
            Tratamiento("t", miembro.id, med.id, LocalDate(2026, 11, dia), fin = fin, pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad.de(1))))),
        )
        r.tomas.insertarSiFaltan(listOf(Toma("toma", "t", en(dia, 9), Cantidad.de(1), "comprimido")))
        if (realizar) assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.realizar("toma", en(dia, 9), null))
        // Suspendido el mismo día a las 12:00, hasta nuevo aviso.
        if (suspender) r.tratamientos.suspender("t", Suspension("s", en(dia, 12)))
        reloj.instante = ahora
        val vm = HoyViewModel(r.gestionTomas, r.gestionTratamientos, r.gestionMiembros, r.gestionBotiquin, r.ajustes, MutableStateFlow(null), madrid)
        backgroundScope.launch { vm.estado.collect {} }
        return vm
    }

    private fun fila(vm: HoyViewModel) = assertNotNull(vm.estado.value.porId["toma"], "la toma debe estar en el estado de Hoy")
    private fun toma(r: RepositoriosEnMemoria) = r.tomasActuales.value.single { it.id == "toma" }

    /**
     * También D-198(1)(2)(3). Escenario «Tratamiento finalizado sin volver a pendiente» de F007: finalizado hoy a las
     * 10:00 con la toma de las 09:00 realizada.
     */
    @Test
    fun br047_laTomaDeUnTratamientoFinalizadoNoOfreceVolverAPendiente() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        reloj.instante = en(14, 10)
        val vm = paracetamol(r, ahora = en(14, 10))
        r.gestionTratamientos.finalizar("t")
        reloj.instante = en(14, 11)
        assertNotNull(fila(vm).tratamiento.finalizadoEn)
        assertFalse(fila(vm).admiteVolverAPendiente)
    }

    /** Regresión de F007 «Corregir realizada»: una realizada de un tratamiento activo ofrece «Volver a pendiente». */
    @Test
    fun br047_laTomaRealizadaDeUnTratamientoActivoOfreceVolverAPendiente() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val vm = paracetamol(RepositoriosEnMemoria(reloj))
        assertTrue(fila(vm).admiteVolverAPendiente)
    }

    /** También D-198(5). Escenario «Volver a pendiente en un tratamiento suspendido» de F007: toma de ayer, sin fecha de fin. */
    @Test
    fun br047_laTomaDeUnSuspendidoSinFechaDeFinPasadaOfreceVolverAPendiente() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val vm = paracetamol(RepositoriosEnMemoria(reloj), dia = 13, suspender = true)
        assertTrue(fila(vm).admiteVolverAPendiente)
    }

    /** También D-199(2). Escenario «Suspendido con la fecha de fin pasada» de F007: fecha de fin ayer y toma de ayer. */
    @Test
    fun br047_laTomaDeUnSuspendidoConLaFechaDeFinPasadaNoOfreceVolverAPendiente() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val vm = paracetamol(RepositoriosEnMemoria(reloj), dia = 13, fin = LocalDate(2026, 11, 13), suspender = true)
        assertFalse(fila(vm).admiteVolverAPendiente)
    }

    /** También D-152. Escenario «Toma no pautada» de F007: una toma no pautada no tiene «Volver a pendiente» (regresión). */
    @Test
    fun br088_unaTomaNoPautadaNoOfreceVolverAPendiente() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = paracetamol(r, realizar = false)
        val med = r.medicamentosActuales.value.single().id
        val ana = r.miembrosActuales.value.single().id
        assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.registrarNoPautada(ana, med, Cantidad.de(1), en(14, 10, 30), null))
        val aDemanda = r.tratamientosActuales.value.single { it.aDemanda }.id
        val noPautada = r.tomasActuales.value.single { it.tratamientoId == aDemanda }
        assertFalse(assertNotNull(vm.estado.value.porId[noPautada.id]).admiteVolverAPendiente)
    }

    /**
     * También D-141, D-199(4). Escenario «Omitir y finalizar por error» de F007: la toma queda omitida, el tratamiento
     * finalizado y la toma ya no ofrece «Volver a pendiente» ni vuelve a pendiente.
     */
    @Test
    fun br047_unaOmisionConOmitirYFinalizarNoVuelveAPendiente() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = paracetamol(r, realizar = false, ahora = en(14, 9, 30))
        vm.abrir(fila(vm), realizar = false)
        vm.pedirOmitirYFinalizar()
        vm.omitirYFinalizar()
        assertNull(vm.hoja.value)
        assertEquals(EstadoToma.Omitida, toma(r).estado)
        assertNotNull(r.tratamientosActuales.value.single { it.id == "t" }.finalizadoEn)
        assertFalse(fila(vm).admiteVolverAPendiente)
        assertFalse(r.gestionTomas.volverAPendiente("toma"))
        assertEquals(EstadoToma.Omitida, toma(r).estado)
    }

    /** También D-199(3): con la hoja abierta, al finalizar el tratamiento la hoja deja de ofrecer «Volver a pendiente». */
    @Test
    fun br047_conLaHojaAbiertaAlFinalizarElTratamientoDejaDeOfrecerVolverAPendiente() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = paracetamol(r)
        vm.verDetalle(fila(vm))
        assertTrue(assertNotNull(vm.detalle.value).fila.admiteVolverAPendiente)
        r.gestionTratamientos.finalizar("t")
        val d = assertNotNull(vm.detalle.value, "la hoja sigue abierta")
        assertNotNull(d.fila.tratamiento.finalizadoEn)
        assertFalse(d.fila.admiteVolverAPendiente)
    }

    /**
     * También D-199(3). Escenario «Hoja abierta cuando el tratamiento pasa a finalizado» de F007: fecha de fin hoy; al
     * llegar las 00:00 de mañana (con el pulso de la pantalla) la hoja deja de ofrecer «Volver a pendiente».
     */
    @Test
    fun br047_conLaHojaAbiertaALasCeroHorasDelDiaSiguienteASuFinDejaDeOfrecerVolverAPendiente() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = paracetamol(r, fin = LocalDate(2026, 11, 14), ahora = en(14, 23, 59, 50))
        vm.verDetalle(fila(vm))
        assertTrue(assertNotNull(vm.detalle.value).fila.admiteVolverAPendiente)
        reloj.instante = en(15, 0, 0, 20)
        planMain.advanceTimeBy(31_000)
        assertFalse(assertNotNull(vm.detalle.value, "la hoja sigue abierta").fila.admiteVolverAPendiente)
        assertEquals(EstadoToma.Realizada, toma(r).estado)
    }

    /**
     * También D-199(3), BR-087. Escenario «Hoja abierta cuando el tratamiento pasa a finalizado» de F007: si se pulsa
     * «Volver a pendiente» justo en el cambio de día (antes del pulso), la app muestra «Este tratamiento está
     * finalizado y no se puede modificar.» y la toma sigue realizada, sin cambiar las existencias.
     */
    @Test
    fun br047_pulsarVolverAPendienteJustoEnElCambioDeDiaMuestraTratamientoFinalizado() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = paracetamol(r, fin = LocalDate(2026, 11, 14), ahora = en(14, 23, 59, 50))
        vm.verDetalle(fila(vm))
        val antes = toma(r)
        reloj.instante = en(15, 0, 0, 5)
        vm.volverAPendiente()
        val d = assertNotNull(vm.detalle.value, "la hoja sigue abierta con el error")
        assertEquals(ErrorValidacion.TratamientoFinalizado, d.errorCorreccion)
        assertEquals(antes, toma(r))
        assertEquals(Cantidad.de(19), existencias(r, "E"))
    }

    /**
     * También BR-047, D-091. Escenario «Volver a pendiente desde el historial de un tratamiento» de F011 (regresión):
     * desde la hoja de una realizada de un tratamiento no finalizado, la toma vuelve a pendiente sin error.
     */
    @Test
    fun f011_volverAPendienteDesdeElHistorialDeUnTratamientoNoFinalizado() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = paracetamol(r)
        vm.verDetalle(fila(vm))
        vm.volverAPendiente()
        assertNull(vm.detalle.value?.errorCorreccion)
        assertEquals(EstadoToma.Pendiente, toma(r).estado)
        assertEquals(Cantidad.de(20), existencias(r, "E"))
    }

    // ---------- Texto de la confirmación de eliminar (F007 «Eliminar», D-151, D-199(1)) ----------

    /**
     * También D-199(1), D-151. Escenario «Eliminar una realizada de un tratamiento finalizado» de F007: «Se borrará del
     * historial. Las unidades descontadas no vuelven al botiquín. Es definitivo.» (texto de la no pautada).
     */
    @Test
    fun br087_eliminarUnaRealizadaDeUnFinalizadoUsaElTextoSinVolverAPendiente() {
        val f = FilasDePrueba.fila(14, 9, EstadoToma.Realizada, finalizado = true).copy(admiteVolverAPendiente = false)
        assertEquals(TextoEliminarToma.SinVolverAPendiente, textoEliminarToma(f))
    }

    /** También D-199(1). Escenario «Eliminar una realizada de un tratamiento finalizado» de F007, con la fila de Hoy. */
    @Test
    fun br087_laConfirmacionDeEliminarUnaRealizadaDeUnFinalizadoEnHoyUsaElTextoSinVolverAPendiente() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        reloj.instante = en(14, 10)
        val vm = paracetamol(r, ahora = en(14, 10))
        r.gestionTratamientos.finalizar("t")
        assertEquals(TextoEliminarToma.SinVolverAPendiente, textoEliminarToma(fila(vm)))
    }

    /** También D-151 (regresión): una realizada que admite volver a pendiente remite a «Volver a pendiente». */
    @Test
    fun br087_eliminarUnaRealizadaQueAdmiteVolverAPendienteUsaElTextoDeRealizada() {
        val f = FilasDePrueba.fila(14, 9, EstadoToma.Realizada).copy(admiteVolverAPendiente = true)
        assertEquals(TextoEliminarToma.Realizada, textoEliminarToma(f))
    }

    /** También D-152, D-154 (regresión). Escenario «Eliminar una toma no pautada» de F007. */
    @Test
    fun br087_eliminarUnaTomaNoPautadaUsaElTextoSinVolverAPendiente() {
        val f = FilasDePrueba.fila(14, 9, EstadoToma.Realizada, aDemanda = true)
        assertEquals(TextoEliminarToma.SinVolverAPendiente, textoEliminarToma(f))
    }

    /** También D-151 (regresión). Escenario «Eliminar una toma pendiente» de F007. */
    @Test
    fun br087_eliminarUnaPendienteUsaElTextoDePendiente() {
        assertEquals(TextoEliminarToma.Pendiente, textoEliminarToma(FilasDePrueba.fila(14, 9, EstadoToma.Pendiente)))
    }

    /** También D-151, D-199(1): una omitida usa su texto, también si el tratamiento está finalizado (solo cambia el de la realizada). */
    @Test
    fun br087_eliminarUnaOmitidaUsaElTextoDeOmitida() {
        assertEquals(TextoEliminarToma.Omitida, textoEliminarToma(FilasDePrueba.fila(14, 9, EstadoToma.Omitida).copy(admiteVolverAPendiente = true)))
        assertEquals(TextoEliminarToma.Omitida, textoEliminarToma(FilasDePrueba.fila(14, 9, EstadoToma.Omitida, finalizado = true)))
    }
}

