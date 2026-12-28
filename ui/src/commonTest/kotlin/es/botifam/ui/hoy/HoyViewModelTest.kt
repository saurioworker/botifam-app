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
import es.botifam.dominio.tratamientos.Tratamiento
import es.botifam.ui.RepositoriosEnMemoria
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
 * Diseño interno del detalle de una toma (P05): seguimiento de la fila abierta y rechazo tras un diálogo (D-199(3)); y
 * hojas de Hoy que no cambian con un cambio de zona (D-238(1)).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HoyViewModelTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0, ss: Int = 0) = LocalDateTime(2026, 11, d, hh, mm, ss).toInstant(madrid)

    private val reloj = object : Reloj {
        var instante: Instant = en(14, 10)
        var tz: TimeZone = madrid
        override fun ahora() = instante
        override fun zona() = tz
    }

    private val planMain = TestCoroutineScheduler()

    @BeforeTest
    fun prepararMain() = Dispatchers.setMain(UnconfinedTestDispatcher(planMain))

    @AfterTest
    fun limpiarMain() = Dispatchers.resetMain()

    /** Paracetamol de Ana del día 14 (fin opcional) con la toma de las 09:00 realizada; `quedan` la marca como stock indicado. */
    private suspend fun TestScope.preparar(r: RepositoriosEnMemoria, fin: LocalDate?, quedan: Cantidad?, ahora: Instant): HoyViewModel {
        reloj.instante = en(14, 10)
        ConfiguracionInicial(r.grupo, r.ids).completar("Familia", "Ana")
        r.gestionBotiquin.crear(DatosMedicamento.crear("Paracetamol", "comprimido", "1 g", "", "", "").first!!)
        val med = r.medicamentosActuales.value.single()
        val miembro = r.miembrosActuales.value.single()
        r.botiquin.insertarEnvase(Envase("E", med.id, Cantidad.de(20), YearMonth(2027, 6), en(1, 9)))
        r.tratamientos.insertar(
            Tratamiento("t", miembro.id, med.id, LocalDate(2026, 11, 14), fin = fin, pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad.de(1))))),
        )
        r.tomas.insertarSiFaltan(listOf(Toma("toma", "t", en(14, 9), Cantidad.de(1), "comprimido")))
        assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.realizar("toma", en(14, 9), quedan))
        reloj.instante = ahora
        val vm = HoyViewModel(r.gestionTomas, r.gestionTratamientos, r.gestionMiembros, r.gestionBotiquin, r.ajustes, MutableStateFlow(null))
        backgroundScope.launch { vm.estado.collect {} }
        return vm
    }

    private fun existencias(r: RepositoriosEnMemoria) = r.envasesActuales.value.single { it.id == "E" }.cantidad

    @Test
    fun alFinalizarConLaHojaAbiertaSeConservaElApunteEnEdicion() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = preparar(r, fin = null, quedan = null, ahora = en(14, 11))
        vm.verDetalle(assertNotNull(vm.estado.value.porId["toma"]))
        vm.editarApunte()
        vm.escribirApunte("38,2 °C")
        assertTrue(assertNotNull(vm.detalle.value).fila.admiteVolverAPendiente)
        r.gestionTratamientos.finalizar("t")
        val d = assertNotNull(vm.detalle.value)
        assertFalse(d.fila.admiteVolverAPendiente)
        assertEquals("38,2 °C", d.apunteEditado)
        assertEquals(EstadoToma.Realizada, d.fila.toma.estado)
    }

    @Test
    fun responderAlDialogoDeExistenciasTrasElCambioDeDiaMuestraTratamientoFinalizado() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        // Con el stock indicado, volver a pendiente pregunta si devolver (BR-048a).
        val vm = preparar(r, fin = LocalDate(2026, 11, 14), quedan = Cantidad.de(15), ahora = en(14, 23, 59, 50))
        vm.verDetalle(assertNotNull(vm.estado.value.porId["toma"]))
        vm.volverAPendiente()
        assertTrue(assertNotNull(vm.detalle.value?.reversion).preguntar)
        val antes = existencias(r)
        reloj.instante = en(15, 0, 0, 5)
        vm.responder(true)
        val d = assertNotNull(vm.detalle.value, "la hoja sigue abierta con el error")
        assertEquals(ErrorValidacion.TratamientoFinalizado, d.errorCorreccion)
        assertNull(d.reversion)
        assertEquals(EstadoToma.Realizada, r.tomasActuales.value.single { it.id == "toma" }.estado)
        assertEquals(antes, existencias(r))
    }

    /** Paracetamol de Ana del día 14 con su toma de las 09:00 pendiente y Hoy abierto a las 10:00. */
    private suspend fun TestScope.pendienteDeLas9(r: RepositoriosEnMemoria): HoyViewModel {
        ConfiguracionInicial(r.grupo, r.ids).completar("Familia", "Ana")
        r.gestionBotiquin.crear(DatosMedicamento.crear("Paracetamol", "comprimido", "1 g", "", "", "").first!!)
        val med = r.medicamentosActuales.value.single()
        val miembro = r.miembrosActuales.value.single()
        r.botiquin.insertarEnvase(Envase("E", med.id, Cantidad.de(20), YearMonth(2027, 6), en(1, 9)))
        r.tratamientos.insertar(
            Tratamiento("t", miembro.id, med.id, LocalDate(2026, 11, 14), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad.de(1))))),
        )
        r.tomas.insertarSiFaltan(listOf(Toma("toma", "t", en(14, 9), Cantidad.de(1), "comprimido")))
        reloj.instante = en(14, 10)
        val vm = HoyViewModel(r.gestionTomas, r.gestionTratamientos, r.gestionMiembros, r.gestionBotiquin, r.ajustes, MutableStateFlow(null))
        backgroundScope.launch { vm.estado.collect {} }
        return vm
    }

    /** D-238(1): la hoja de omitir no lleva hora, así que un cambio de zona no cambia su fecha ni su hora. */
    @Test
    fun laHojaDeOmitirNoCambiaConUnCambioDeZona() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pendienteDeLas9(r)
        vm.abrir(assertNotNull(vm.estado.value.porId["toma"]), realizar = false)
        val antes = assertNotNull(vm.hoja.value)

        reloj.tz = TimeZone.of("UTC-02:00")
        r.gestionTomas.recolocarPorCambioDeZona(madrid)

        val despues = assertNotNull(vm.hoja.value, "la hoja sigue abierta")
        assertEquals(antes.fecha, despues.fecha)
        assertEquals(antes.hora, despues.hora)
    }

    /** Una señal sin cambio de zona (la misma que ya vio el ViewModel) no toca la hoja de registro abierta. */
    @Test
    fun unaSenalSinCambioDeZonaNoCambiaLaHojaDeRegistro() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pendienteDeLas9(r)
        vm.abrir(assertNotNull(vm.estado.value.porId["toma"]), realizar = true)
        vm.editar { it.copy(hora = LocalTime(9, 30)) }

        r.gestionTomas.recolocarPorCambioDeZona(madrid)

        assertEquals(LocalTime(9, 30), assertNotNull(vm.hoja.value).hora)
    }

    /** `Estado.zona` sigue la zona del dispositivo tras el cambio, para que la pantalla se dibuje de nuevo (D-238(1)(4)). */
    @Test
    fun elEstadoLlevaLaZonaNuevaTrasElCambio() = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) {
        val r = RepositoriosEnMemoria(reloj)
        val vm = pendienteDeLas9(r)
        assertEquals(madrid, vm.estado.value.zona)
        val nueva = TimeZone.of("UTC-02:00")

        reloj.tz = nueva
        r.gestionTomas.recolocarPorCambioDeZona(madrid)

        assertEquals(nueva, vm.estado.value.zona)
    }
}
