package es.botifam.ui.arranque

import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.valorValido
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.grupo.Grupo
import es.botifam.dominio.grupo.RepositorioGrupo
import es.botifam.dominio.miembros.Miembro
import es.botifam.ui.arranque.ArranqueViewModel.Etapa
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/** D-204: tiempo mínimo de la presentación (P00). Escenarios de «Presentación» de F001. */
@OptIn(ExperimentalCoroutinesApi::class)
class PresentacionReglasTest {
    private val planificador = TestCoroutineScheduler()

    @BeforeTest
    fun antes() = Dispatchers.setMain(StandardTestDispatcher(planificador))

    @AfterTest
    fun despues() = Dispatchers.resetMain()

    /** Grupo ya configurado; la carga tarda [carga] y falla mientras [fallos] sea mayor que cero. */
    private class Repositorio(val carga: Duration, var fallos: Int = 0) : RepositorioGrupo {
        override suspend fun obtener(): Grupo? {
            delay(carga)
            if (fallos > 0) { fallos--; error("fallo de carga") }
            return GRUPO
        }
        override fun observar() = flowOf(GRUPO)
        override suspend fun crearConPrimerMiembro(grupo: Grupo, miembro: Miembro) = Unit
        override suspend fun actualizar(grupo: Grupo) = Unit
    }

    private companion object {
        val GRUPO = Grupo("g", Nombre.crear("Familia").valorValido())
    }

    private fun vm(repositorio: Repositorio, minima: Duration) =
        ArranqueViewModel(ConfiguracionInicial(repositorio) { "id" }, minima)

    /** Escenario «Presentación al abrir desde el icono». */
    @Test
    fun d204_desdeElIconoLaPresentacionDuraDosSegundos() = runTest(planificador) {
        val vm = vm(Repositorio(carga = 100.milliseconds), 2.seconds)
        advanceTimeBy(1_999.milliseconds); runCurrent()
        assertEquals(Etapa.Cargando, vm.etapa.value)
        advanceTimeBy(1.milliseconds); runCurrent()
        assertEquals(Etapa.Principal, vm.etapa.value)
    }

    /** Escenario «Presentación con carga lenta»: sin espera añadida. */
    @Test
    fun d204_conCargaLentaDuraLoQueLaCarga() = runTest(planificador) {
        val vm = vm(Repositorio(carga = 3.seconds), 2.seconds)
        advanceTimeBy(2_999.milliseconds); runCurrent()
        assertEquals(Etapa.Cargando, vm.etapa.value)
        advanceTimeBy(1.milliseconds); runCurrent()
        assertEquals(Etapa.Principal, vm.etapa.value)
    }

    /** Escenario «Cerrar la presentación con un toque»: con los datos cargados, el toque abre Hoy. */
    @Test
    fun d204_unToqueConLosDatosCargadosLaCierra() = runTest(planificador) {
        val vm = vm(Repositorio(carga = 100.milliseconds), 2.seconds)
        advanceTimeBy(500.milliseconds); runCurrent()
        vm.tocarPresentacion(); runCurrent()
        assertEquals(Etapa.Principal, vm.etapa.value)
    }

    /** Escenario «Cerrar la presentación con un toque»: antes de cargar los datos, el toque no hace nada. */
    @Test
    fun d204_unToqueAntesDeCargarNoHaceNada() = runTest(planificador) {
        val vm = vm(Repositorio(carga = 1.seconds), 2.seconds)
        advanceTimeBy(500.milliseconds); runCurrent()
        vm.tocarPresentacion()
        advanceTimeBy(1_000.milliseconds); runCurrent()
        assertEquals(Etapa.Cargando, vm.etapa.value)
        advanceTimeBy(500.milliseconds); runCurrent()
        assertEquals(Etapa.Principal, vm.etapa.value)
    }

    /** Escenario «Sin espera al abrir desde una notificación»: sin tiempo mínimo, Hoy se abre al cargar. */
    @Test
    fun d204_sinTiempoMinimoSeAbreAlCargar() = runTest(planificador) {
        val vm = vm(Repositorio(carga = 100.milliseconds), Duration.ZERO)
        advanceTimeBy(100.milliseconds); runCurrent()
        assertEquals(Etapa.Principal, vm.etapa.value)
    }

    /** Escenario «Fallo al cargar los datos» (D-086): el fallo se muestra en cuanto ocurre, sin esperar. */
    @Test
    fun d204_elFalloSeMuestraSinEsperar() = runTest(planificador) {
        val vm = vm(Repositorio(carga = 100.milliseconds, fallos = 1), 2.seconds)
        advanceTimeBy(100.milliseconds); runCurrent()
        assertEquals(Etapa.ErrorCarga, vm.etapa.value)
    }

    /** Escenario «Reintentar sin espera». */
    @Test
    fun d204_reintentarNoVuelveAEsperar() = runTest(planificador) {
        val vm = vm(Repositorio(carga = 100.milliseconds, fallos = 1), 2.seconds)
        advanceTimeBy(100.milliseconds); runCurrent()
        vm.cargar()
        advanceTimeBy(100.milliseconds); runCurrent()
        assertEquals(Etapa.Principal, vm.etapa.value)
    }
}
