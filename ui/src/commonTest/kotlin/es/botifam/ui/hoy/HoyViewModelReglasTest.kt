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

    /** Reloj fijo que el test adelanta a mano, con zona cambiable para simular un cambio de zona (ADR-005). */
    private val reloj = object : Reloj {
        var instante: Instant = LocalDateTime(2026, 11, 14, 8, 5).toInstant(madrid)
        var tz: TimeZone = madrid
        override fun ahora() = instante
        override fun zona() = tz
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

        val vm = HoyViewModel(r.gestionTomas, r.gestionTratamientos, r.gestionMiembros, r.gestionBotiquin, r.ajustes, MutableStateFlow(null))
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
        val vm = HoyViewModel(r.gestionTomas, r.gestionTratamientos, r.gestionMiembros, r.gestionBotiquin, r.ajustes, MutableStateFlow(null))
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

    // ---------- Cambio de zona con Hoy abierto (BR-036c, D-100) ----------

    /** Zona inicial de desfase fijo, como Madrid en noviembre, para no depender del horario estacional. */
    private val inicial = TimeZone.of("UTC+01:00")

    /** Tres horas menos que [inicial]. */
    private val menosTres = TimeZone.of("UTC-02:00")

    /** Tres horas más que [inicial]. */
    private val masTres = TimeZone.of("UTC+04:00")

    private fun local(z: TimeZone, d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(z)

    /**
     * Given una pauta diaria a las 09:00 y a las 21:00 de Ana desde el día 14 (zona [inicial]), con 20 comprimidos,
     * y Hoy abierto a la hora local `hh:mm` del día 14. Las tomas las genera la ventana. Devuelve el ViewModel con
     * `estado` recogido en segundo plano.
     */
    private suspend fun TestScope.pautaDosVecesConHoyAbierto(r: RepositoriosEnMemoria, hh: Int, mm: Int = 0, antes: suspend () -> Unit = {}): HoyViewModel =
        pautaConHoyAbierto(r, listOf(LocalTime(9, 0), LocalTime(21, 0)), hh, mm, antes = antes)

    /**
     * Given una pauta diaria con `horas` de Ana desde el día 14 (zona [inicial]), con fecha de fin `fin` y 20
     * comprimidos, y Hoy abierto a la hora local `hh:mm` del día 14. Las tomas las genera la ventana a las 08:00.
     * `antes` se ejecuta tras generarlas y antes de abrir Hoy. Devuelve el ViewModel con `estado` recogido en
     * segundo plano.
     */
    private suspend fun TestScope.pautaConHoyAbierto(
        r: RepositoriosEnMemoria,
        horas: List<LocalTime>,
        hh: Int,
        mm: Int = 0,
        fin: LocalDate? = null,
        antes: suspend () -> Unit = {},
    ): HoyViewModel {
        reloj.tz = inicial
        reloj.instante = local(inicial, 14, 8)
        ConfiguracionInicial(r.grupo, r.ids).completar("Familia", "Ana")
        r.gestionBotiquin.crear(DatosMedicamento.crear("Paracetamol", "comprimido", "1 g", "", "", "").first!!)
        val med = r.medicamentosActuales.value.single()
        val miembro = r.miembrosActuales.value.single()
        r.botiquin.insertarEnvase(Envase("E", med.id, Cantidad.de(20), YearMonth(2027, 6), local(inicial, 1, 9)))
        r.tratamientos.insertar(
            Tratamiento(
                "t", miembro.id, med.id, LocalDate(2026, 11, 14), fin = fin,
                pauta = Pauta.HorariosDiarios(horas.map { Horario(it, Cantidad.de(1)) }),
            ),
        )
        r.gestionTomas.actualizarVentana()
        antes()
        reloj.instante = local(inicial, 14, hh, mm)
        val vm = HoyViewModel(r.gestionTomas, r.gestionTratamientos, r.gestionMiembros, r.gestionBotiquin, r.ajustes, MutableStateFlow(null))
        backgroundScope.launch { vm.estado.collect {} }
        return vm
    }

    /** Toma del tratamiento «t» prevista en `previsto`. */
    private fun tomaEn(r: RepositoriosEnMemoria, previsto: Instant) =
        r.tomasActuales.value.single { it.tratamientoId == "t" && it.previsto == previsto }

    /** El dispositivo cambia a `nueva` sin cerrar Hoy: el receptor recoloca las tomas con la zona anterior. */
    private suspend fun cambiarZona(r: RepositoriosEnMemoria, nueva: TimeZone) {
        val anterior = reloj.tz
        reloj.tz = nueva
        r.gestionTomas.recolocarPorCambioDeZona(anterior)
    }

    /**
     * También D-100, D-160. Escenario «Elegir hora tras un cambio de zona con Hoy abierto» de F007: a las 10:00, con
     * la de las 09:00 pendiente, se pasa a tres horas menos (07:00) y «Elegir hora» con las 08:00 da las 08:00 de hoy
     * en la nueva zona, sin error.
     */
    @Test
    fun br036c_elegirHoraTrasUnCambioDeZonaConHoyAbiertoUsaLaNuevaZona() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 10)
        val toma = tomaEn(r, local(inicial, 14, 9))
        cambiarZona(r, menosTres)

        vm.abrirPosponer(toma.id)
        vm.elegirHora(LocalTime(8, 0))

        val h = assertNotNull(vm.posponer.value, "la toma de las 09:00 se puede posponer")
        assertEquals(local(menosTres, 14, 8), h.elegida)
        assertNull(h.error)
    }

    /**
     * También D-100. Escenario «Hora real propuesta tras un cambio de zona con Hoy abierto» de F007: a las 10:00 se
     * pasa a tres horas menos y, al marcar como realizada la de las 09:00, la hora propuesta es las 07:00 de hoy.
     */
    @Test
    fun br036c_laHoraRealPropuestaTrasUnCambioDeZonaConHoyAbiertoEsLaDeLaNuevaZona() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 10)
        val toma = tomaEn(r, local(inicial, 14, 9))
        cambiarZona(r, menosTres)

        vm.abrir(assertNotNull(vm.estado.value.porId[toma.id]), realizar = true)

        val h = assertNotNull(vm.hoja.value)
        assertEquals(LocalTime(7, 0), h.hora)
        assertEquals(LocalDate(2026, 11, 14), h.fecha)
    }

    /**
     * También BR-036c, D-100. Escenario «Hora real indicada tras un cambio de zona con Hoy abierto» de F007: tras
     * pasar a tres horas menos a las 10:00 (07:00), las 08:00 se rechazan por futuras y las 06:30 se registran como
     * las 06:30 de la nueva zona.
     */
    @Test
    fun br043b_laHoraRealIndicadaTrasUnCambioDeZonaConHoyAbiertoSeInterpretaEnLaNuevaZona() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 10)
        val toma = tomaEn(r, local(inicial, 14, 9))
        cambiarZona(r, menosTres)
        vm.abrir(assertNotNull(vm.estado.value.porId[toma.id]), realizar = true)

        vm.editar { it.copy(hora = LocalTime(8, 0)) }
        vm.confirmar()
        assertEquals(ErrorValidacion.HoraRealFutura, assertNotNull(vm.hoja.value, "la hoja sigue abierta con el error").error)
        assertEquals(EstadoToma.Pendiente, r.tomasActuales.value.single { it.id == toma.id }.estado)

        vm.editar { it.copy(hora = LocalTime(6, 30)) }
        vm.confirmar()
        assertNull(vm.hoja.value)
        val registrada = r.tomasActuales.value.single { it.id == toma.id }
        assertEquals(EstadoToma.Realizada, registrada.estado)
        assertEquals(local(menosTres, 14, 6, 30), registrada.horaReal)
    }

    /**
     * También BR-036c, D-100, D-152. Escenario «Toma no pautada tras un cambio de zona con Hoy abierto» de F007: tras
     * pasar a tres horas menos a las 10:00 (07:00), una toma no pautada a las 08:00 se rechaza por futura y a las
     * 06:30 se registra a las 06:30 de la nueva zona.
     */
    @Test
    fun br088_unaTomaNoPautadaTrasUnCambioDeZonaConHoyAbiertoUsaLaNuevaZona() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 10)
        val med = r.medicamentosActuales.value.single().id
        val ana = r.miembrosActuales.value.single().id
        cambiarZona(r, menosTres)

        vm.abrirNoPautada()
        vm.editarNoPautada { it.copy(miembroId = ana, medicamentoId = med, hora = LocalTime(8, 0)) }
        vm.confirmarNoPautada()
        assertEquals(ErrorValidacion.HoraRealFutura, assertNotNull(vm.noPautada.value, "la hoja sigue abierta con el error").error)
        assertTrue(r.tratamientosActuales.value.none { it.aDemanda }, "no se registra ninguna toma no pautada")

        vm.editarNoPautada { it.copy(hora = LocalTime(6, 30)) }
        vm.confirmarNoPautada()
        assertNull(vm.noPautada.value)
        val aDemanda = r.tratamientosActuales.value.single { it.aDemanda }.id
        val noPautada = r.tomasActuales.value.single { it.tratamientoId == aDemanda }
        assertEquals(EstadoToma.Realizada, noPautada.estado)
        assertEquals(local(menosTres, 14, 6, 30), noPautada.horaReal)
    }

    /**
     * También BR-036c, D-100, D-160. Escenario «Posponer tras cruzar la medianoche por un cambio de zona» de F007: con
     * la de las 21:00 registrada, a las 23:00 se pasa a tres horas más; son las 02:00 del día siguiente y su toma de
     * las 09:00 ofrece «Posponer».
     */
    @Test
    fun br046b_trasCruzarLaMedianochePorUnCambioDeZonaLaTomaDelNuevoDiaOfrecePosponer() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 23) {
            reloj.instante = local(inicial, 14, 21)
            val de21 = tomaEn(r, local(inicial, 14, 21))
            assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.realizar(de21.id, local(inicial, 14, 21), null))
        }
        cambiarZona(r, masTres)

        assertEquals(LocalDate(2026, 11, 15), vm.estado.value.hoy)
        val de09 = tomaEn(r, local(masTres, 15, 9))
        assertTrue(assertNotNull(vm.estado.value.porId[de09.id], "la toma de las 09:00 del nuevo día está en Hoy").posponible)
    }

    // ---------- Hojas de Hoy abiertas durante un cambio de zona (BR-036c, D-238) ----------

    /**
     * El dispositivo cambia a `nueva` sin que el receptor conozca la zona anterior (la primera vez, sin zona
     * guardada): no se recoloca ninguna toma y solo se completa la ventana (BR-036c).
     */
    private suspend fun cambiarZonaSinAnterior(r: RepositoriosEnMemoria, nueva: TimeZone) {
        reloj.tz = nueva
        r.gestionTomas.recolocarPorCambioDeZona(null)
    }

    /** Tomas del tratamiento «t» que Hoy muestra en alguna de sus secciones. */
    private fun tomasDeTEnHoy(vm: HoyViewModel) = vm.estado.value.let { e ->
        (e.deHoy + e.deManana + e.sinResolver.flatMap { it.second }).filter { it.tratamiento.id == "t" }
    }

    /**
     * También D-238(1). Escenario «Hoja de registro abierta durante un cambio de zona» de F007: a las 10:00 la hoja de
     * registrar la de las 09:00 está abierta con la hora real 09:30; al pasar a tres horas menos muestra las 06:30 y,
     * al confirmar, la hora real registrada es las 06:30 de la nueva zona.
     */
    @Test
    fun br036c_laHojaDeRegistroAbiertaDuranteUnCambioDeZonaMuestraLaHoraRealEnLaNuevaZona() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 10)
        val toma = tomaEn(r, local(inicial, 14, 9))
        vm.abrir(assertNotNull(vm.estado.value.porId[toma.id]), realizar = true)
        vm.editar { it.copy(hora = LocalTime(9, 30)) }

        cambiarZona(r, menosTres)

        val h = assertNotNull(vm.hoja.value, "la hoja sigue abierta")
        assertEquals(LocalDate(2026, 11, 14), h.fecha)
        assertEquals(LocalTime(6, 30), h.hora)
        vm.confirmar()
        assertNull(vm.hoja.value)
        val registrada = r.tomasActuales.value.single { it.id == toma.id }
        assertEquals(EstadoToma.Realizada, registrada.estado)
        assertEquals(local(menosTres, 14, 6, 30), registrada.horaReal)
    }

    /**
     * También D-238(1)(3). Escenario «Hoja de registro abierta cuando un cambio de zona cruza la medianoche» de F007:
     * pauta a las 09:00 y a las 21:30; a las 22:00 la hoja de registrar la de las 21:30 está abierta con las 20:45 y
     * se pasa a tres horas más. Son las 01:00 del día 15, la toma figura prevista a las 00:30 de ese día y la hoja
     * propone la hora real 01:00 del día 15, porque las 20:45 (23:45 del día 14 en la nueva zona) ya no son de hoy.
     */
    @Test
    fun br036c_laHojaDeRegistroAbiertaCuandoUnCambioDeZonaCruzaLaMedianocheProponeLaHoraActual() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaConHoyAbierto(r, listOf(LocalTime(9, 0), LocalTime(21, 30)), 22)
        val toma = tomaEn(r, local(inicial, 14, 21, 30))
        vm.abrir(assertNotNull(vm.estado.value.porId[toma.id]), realizar = true)
        vm.editar { it.copy(hora = LocalTime(20, 45)) }

        cambiarZona(r, masTres)

        assertEquals(LocalDate(2026, 11, 15), vm.estado.value.hoy)
        val prevista = r.tomasActuales.value.single { it.id == toma.id }
        assertEquals(local(masTres, 15, 0, 30), prevista.previsto)
        assertTrue(vm.estado.value.deHoy.any { it.toma.id == toma.id }, "la toma figura en Hoy del día 15")
        val h = assertNotNull(vm.hoja.value, "la hoja sigue abierta")
        assertEquals(LocalDate(2026, 11, 15), h.fecha)
        assertEquals(LocalTime(1, 0), h.hora)
    }

    /**
     * También BR-036c, D-152, D-238(1). Escenario «Toma no pautada abierta durante un cambio de zona» de F007: a las
     * 10:00 la hoja de toma no pautada está abierta con las 09:30; al pasar a tres horas menos muestra las 06:30 y, al
     * confirmar, se registra a las 06:30 de la nueva zona.
     */
    @Test
    fun br088_laTomaNoPautadaAbiertaDuranteUnCambioDeZonaMuestraLaHoraEnLaNuevaZona() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 10)
        val med = r.medicamentosActuales.value.single().id
        val ana = r.miembrosActuales.value.single().id
        vm.abrirNoPautada()
        vm.editarNoPautada { it.copy(miembroId = ana, medicamentoId = med, hora = LocalTime(9, 30)) }

        cambiarZona(r, menosTres)

        assertEquals(LocalTime(6, 30), assertNotNull(vm.noPautada.value, "la hoja sigue abierta").hora)
        vm.confirmarNoPautada()
        assertNull(vm.noPautada.value)
        val aDemanda = r.tratamientosActuales.value.single { it.aDemanda }.id
        val noPautada = r.tomasActuales.value.single { it.tratamientoId == aDemanda }
        assertEquals(EstadoToma.Realizada, noPautada.estado)
        assertEquals(local(menosTres, 14, 6, 30), noPautada.horaReal)
    }

    /**
     * También BR-036c, D-238(3). Escenario «Toma no pautada abierta cuando un cambio de zona cruza la medianoche» de
     * F007: a las 22:00 la hoja está abierta con las 20:30 y se pasa a tres horas más. Son las 01:00 del día 15 y la
     * hoja propone las 01:00, porque las 20:30 (23:30 del día 14 en la nueva zona) ya no son de hoy.
     */
    @Test
    fun br088_laTomaNoPautadaAbiertaCuandoUnCambioDeZonaCruzaLaMedianocheProponeLaHoraActual() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 22)
        val med = r.medicamentosActuales.value.single().id
        val ana = r.miembrosActuales.value.single().id
        vm.abrirNoPautada()
        vm.editarNoPautada { it.copy(miembroId = ana, medicamentoId = med, hora = LocalTime(20, 30)) }

        cambiarZona(r, masTres)

        assertEquals(LocalDate(2026, 11, 15), vm.estado.value.hoy)
        assertEquals(LocalTime(1, 0), assertNotNull(vm.noPautada.value, "la hoja sigue abierta").hora)
    }

    /**
     * También BR-036c, D-160, D-238(1)(2). Escenario «Posponer con la hoja abierta durante un cambio de zona» de F007:
     * a las 10:00 la hoja de posponer la de las 09:00 está abierta con las 15:00 elegidas. Al pasar a tres horas menos
     * conserva el instante (las 12:00 en la nueva zona) sin error y, con el límite recalculado (la siguiente toma, a
     * las 21:00 de la nueva zona), elegir las 20:30 no da error y la toma pasa a las 20:30 de hoy en la nueva zona.
     */
    @Test
    fun br046b_posponerConLaHojaAbiertaDuranteUnCambioDeZonaRecalculaElLimiteEnLaNuevaZona() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 10)
        val toma = tomaEn(r, local(inicial, 14, 9))
        vm.abrirPosponer(toma.id)
        vm.elegirHora(LocalTime(15, 0))
        assertNull(assertNotNull(vm.posponer.value, "la toma de las 09:00 se puede posponer").error)

        cambiarZona(r, menosTres)

        val h = assertNotNull(vm.posponer.value, "la hoja sigue abierta")
        assertEquals(local(inicial, 14, 15), h.elegida)
        assertEquals(local(menosTres, 14, 12), h.elegida, "las 15:00 de antes son las 12:00 en la nueva zona")
        assertNull(h.error)
        vm.elegirHora(LocalTime(20, 30))
        assertNull(assertNotNull(vm.posponer.value, "la hoja sigue abierta").error, "las 20:30 quedan antes de la siguiente toma, a las 21:00")
        vm.confirmarPosponer()
        assertNull(vm.posponer.value)
        assertEquals(local(menosTres, 14, 20, 30), r.tomasActuales.value.single { it.id == toma.id }.previsto)
    }

    /**
     * También BR-046b, D-161, D-238(2). Escenario «Posponer con la hoja abierta cuando un cambio de zona cruza la
     * medianoche» de F007: pauta diaria a las 09:00 y, a las 22:00, la hoja de posponer la de hoy está abierta. Al
     * pasar a tres horas más son las 01:00 del día 15: la hoja se cierra y aparece «Esta toma ya no se puede posponer».
     */
    @Test
    fun br036c_posponerConLaHojaAbiertaCuandoUnCambioDeZonaCruzaLaMedianocheCierraLaHojaConElAviso() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaConHoyAbierto(r, listOf(LocalTime(9, 0)), 22)
        val toma = tomaEn(r, local(inicial, 14, 9))
        vm.abrirPosponer(toma.id)
        assertNotNull(vm.posponer.value, "a las 22:00 la toma de hoy se puede posponer")
        assertFalse(vm.noPosponible.value)

        cambiarZona(r, masTres)

        assertEquals(LocalDate(2026, 11, 15), vm.estado.value.hoy)
        assertNull(vm.posponer.value, "la hoja se cierra")
        assertTrue(vm.noPosponible.value, "aparece «Esta toma ya no se puede posponer»")
    }

    /**
     * También BR-036c, D-238(2). Escenario «Hora elegida fuera del límite tras un cambio de zona con la hoja abierta»
     * de F007: a las 10:00 la hoja de posponer la de las 09:00 está abierta con las 20:00 elegidas. Al pasar a tres
     * horas más son las 13:00 y la hoja conserva el instante, que son las 23:00, con el rechazo por pasar de la
     * siguiente toma, a las 21:00; esa hora no se puede confirmar.
     */
    @Test
    fun br046b_laHoraElegidaQueQuedaFueraDelLimiteTrasUnCambioDeZonaConLaHojaAbiertaSeRechaza() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaDosVecesConHoyAbierto(r, 10)
        val toma = tomaEn(r, local(inicial, 14, 9))
        vm.abrirPosponer(toma.id)
        vm.elegirHora(LocalTime(20, 0))
        assertNull(assertNotNull(vm.posponer.value, "la toma de las 09:00 se puede posponer").error)

        cambiarZona(r, masTres)

        val h = assertNotNull(vm.posponer.value, "la hoja sigue abierta")
        assertEquals(local(masTres, 14, 23), h.elegida)
        assertEquals(ErrorValidacion.HoraPosponerFueraDeLimite, h.error)
        vm.confirmarPosponer()
        assertEquals(local(inicial, 14, 9), r.tomasActuales.value.single { it.id == toma.id }.previsto, "la toma no se pospone")
    }

    /**
     * También D-100, D-238(4). Escenario «Hoy tras un cambio de zona que no recoloca ninguna toma» de F007: un único
     * tratamiento diario a las 09:00 que termina hoy, con su toma de hoy registrada; a las 23:00 se pasa a tres horas
     * más sin conocer la zona anterior, de modo que no cambia ninguna toma. Sin que avance el reloj de la pantalla,
     * Hoy muestra el día 15 y ninguna toma de ese tratamiento.
     *
     * Con la zona anterior conocida ([cambiarZona]), la recolocación actualiza la hora de la pauta de la toma
     * registrada (D-231) y el repositorio de tomas emite, así que Hoy se recalcula sin la señal de cambio de zona.
     * Este test usa el caso en el que no cambia ninguna toma, que solo se cumple con la señal.
     */
    @Test
    fun br036c_hoySeRecalculaTrasUnCambioDeZonaQueNoRecolocaNingunaToma() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaConHoyAbierto(r, listOf(LocalTime(9, 0)), 23, fin = LocalDate(2026, 11, 14)) {
            reloj.instante = local(inicial, 14, 9, 5)
            val de09 = tomaEn(r, local(inicial, 14, 9))
            assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.realizar(de09.id, local(inicial, 14, 9), null))
        }
        assertEquals(LocalDate(2026, 11, 14), vm.estado.value.hoy)
        assertEquals(1, tomasDeTEnHoy(vm).size, "antes del cambio, Hoy muestra la toma registrada")
        val tomasAntes = r.tomasActuales.value

        cambiarZonaSinAnterior(r, masTres)

        assertEquals(tomasAntes, r.tomasActuales.value, "no cambia ninguna toma")
        assertEquals(LocalDate(2026, 11, 15), vm.estado.value.hoy)
        assertTrue(tomasDeTEnHoy(vm).isEmpty(), "no aparece ninguna toma del tratamiento")
    }

    /**
     * También D-100, D-231, D-238(4). Escenario «Hoy tras un cambio de zona que no recoloca ninguna toma» de F007, con
     * la zona anterior conocida: la recolocación no mueve ninguna toma (solo ajusta la hora de la pauta de la
     * registrada) y, sin que avance el reloj de la pantalla, Hoy muestra el día 15 y ninguna toma de ese tratamiento.
     */
    @Test
    fun br036c_hoyMuestraElDiaSiguienteTrasUnCambioDeZonaSinTomasQueRecolocar() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaConHoyAbierto(r, listOf(LocalTime(9, 0)), 23, fin = LocalDate(2026, 11, 14)) {
            reloj.instante = local(inicial, 14, 9, 5)
            val de09 = tomaEn(r, local(inicial, 14, 9))
            assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.realizar(de09.id, local(inicial, 14, 9), null))
        }
        assertEquals(LocalDate(2026, 11, 14), vm.estado.value.hoy)

        cambiarZona(r, masTres)

        assertEquals(LocalDate(2026, 11, 15), vm.estado.value.hoy)
        assertTrue(tomasDeTEnHoy(vm).isEmpty(), "no aparece ninguna toma del tratamiento")
    }

    /**
     * También BR-036c, F006. Escenario «Cambio de zona hacia el este con la hora local de la toma en un día anterior»
     * de F005, con Hoy abierto: pauta diaria a las 23:30 y a las 18:00 del día 14 se pasa a ocho horas más (02:00 del
     * día 15). La toma de las 23:30 del día 14 pasa a las 23:30 del día 14 en la nueva zona, con su id, y aparece entre
     * las tomas sin resolver de días anteriores, en el día 14.
     */
    @Test
    fun d239_laTomaMovidaAUnDiaAnteriorApareceEntreLasSinResolverDeDiasAnteriores() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pautaConHoyAbierto(r, listOf(LocalTime(23, 30)), 18)
        val toma = tomaEn(r, local(inicial, 14, 23, 30))
        val masOcho = TimeZone.of("UTC+09:00")

        cambiarZona(r, masOcho)

        assertEquals(LocalDate(2026, 11, 15), vm.estado.value.hoy)
        val movida = assertNotNull(r.tomasActuales.value.singleOrNull { it.id == toma.id }, "la toma de las 23:30 del día 14 existe")
        assertEquals(local(masOcho, 14, 23, 30), movida.previsto)
        val delDia14 = vm.estado.value.sinResolver.singleOrNull { it.first == LocalDate(2026, 11, 14) }?.second.orEmpty()
        assertTrue(delDia14.any { it.toma.id == toma.id }, "la toma figura entre las sin resolver del día 14")
    }
}
