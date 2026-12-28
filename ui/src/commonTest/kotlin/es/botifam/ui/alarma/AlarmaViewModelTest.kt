package es.botifam.ui.alarma

import es.botifam.dominio.avisos.GestionAvisos
import es.botifam.dominio.avisos.TomaEnAlarma
import es.botifam.dominio.avisos.TomaEnPantalla
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import es.botifam.ui.RepositoriosEnMemoria
import es.botifam.ui.hoy.FilasDePrueba.miembro
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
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
import kotlinx.datetime.toInstant

/** Tests de diseño interno de `AlarmaViewModel` (plan del ciclo 2026-12-F010-alarmas-unidas): orden y anuncios. */
@OptIn(ExperimentalCoroutinesApi::class)
class AlarmaViewModelTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, 14, hh, mm).toInstant(madrid)

    private val reloj = object : Reloj {
        override fun ahora() = en(3, 50)
        override fun zona() = madrid
    }

    private val r = RepositoriosEnMemoria(reloj)
    private val avisos = GestionAvisos(r.tomas, r.tratamientos, r.miembros, r.botiquin, r.grupo, reloj)
    private val a300 = en(3)
    private val a330 = en(3, 30)
    private val a340 = en(3, 40)

    @BeforeTest
    fun preparar() {
        Dispatchers.setMain(UnconfinedTestDispatcher(TestCoroutineScheduler()))
        r.miembrosActuales.value = listOf(miembro("ana", "Ana"), miembro("luis", "Luis"), miembro("eva", "Eva"))
        r.medicamentosActuales.value = listOf(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        fun t(id: String, miembro: String, h: Int, m: Int) =
            Tratamiento(id, miembro, "ibu", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(h, m), Cantidad.de(1)))), conAlarma = true)
        r.tratamientosActuales.value = listOf(t("ta", "ana", 3, 0), t("tl", "luis", 3, 30), t("te", "eva", 3, 40))
        r.tomasActuales.value = listOf(
            Toma("a", "ta", a300, Cantidad.de(1), "comprimido"),
            Toma("l", "tl", a330, Cantidad.de(1), "comprimido"),
            Toma("e", "te", a340, Cantidad.de(1), "comprimido"),
        )
    }

    @AfterTest
    fun limpiarMain() = Dispatchers.resetMain()

    private fun TestScope.pantalla(): AlarmaViewModel {
        val vm = AlarmaViewModel(
            r.gestionTomas, r.gestionTratamientos, avisos, madrid,
            iniciales = listOf(TomaEnPantalla(TomaEnAlarma("a", a300), a300)),
            silenciadas = MutableStateFlow<Set<Instant>>(emptySet()),
            alSilenciar = {},
        )
        backgroundScope.launch { vm.estado.collect {} }
        backgroundScope.launch { vm.mostradas.collect {} }
        return vm
    }

    private fun prueba(cuerpo: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) { cuerpo() }

    @Test
    fun dosLlegadasSeguidasSeAnadenEnElOrdenDeLasLlamadas() = prueba {
        val vm = pantalla()
        vm.anadirAlarma(a340, listOf(TomaEnAlarma("e", a340)))
        vm.anadirAlarma(a330, listOf(TomaEnAlarma("l", a330)))
        assertEquals(listOf("a", "e", "l"), vm.mostradas.value.map { it.toma.tomaId })
        assertEquals(listOf(a300, a340, a330), vm.mostradas.value.map { it.alarma })
    }

    @Test
    fun elNumeroDelAnuncioCambiaEnCadaAnuncio() = prueba {
        val vm = pantalla()
        vm.anadirAlarma(a330, listOf(TomaEnAlarma("l", a330)))
        val primero = assertNotNull(vm.estado.value.anuncio)
        vm.desplazado(movida = false)
        vm.anadirAlarma(a340, listOf(TomaEnAlarma("e", a340)))
        val segundo = assertNotNull(vm.estado.value.anuncio)
        assertEquals(listOf("e"), segundo.tarjetas.map { it.tomaId })
        assertNotEquals(primero.numero, segundo.numero)
    }
}
