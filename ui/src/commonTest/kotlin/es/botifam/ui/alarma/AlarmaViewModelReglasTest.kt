package es.botifam.ui.alarma

import es.botifam.dominio.avisos.EstadoEnAlarma
import es.botifam.dominio.avisos.GestionAvisos
import es.botifam.dominio.avisos.TomaEnAlarma
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Reloj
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
import kotlinx.datetime.toInstant

/**
 * Tests de reglas de la pantalla de alarma (P21, `AlarmaViewModel`): acciones por toma, «Silenciar», hoja de
 * posponer y estado de las tarjetas (BR-096, BR-097, D-178). Escenarios de F010.
 *
 * Alarma compartida de las 03:00 del sábado 14-11: Ana (ibuprofeno, diaria a las 03:00, sin fecha de fin) y
 * Luis (paracetamol, diaria a las 03:00 y a las 09:00). `alSilenciar` cuenta las llamadas y, como haría
 * Android, marca la alarma como silenciada.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AlarmaViewModelReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)

    /** Reloj fijo que el test adelanta a mano (ADR-005). */
    private val reloj = object : Reloj {
        var instante: Instant = en(14, 3, 1)
        override fun ahora() = instante
        override fun zona() = madrid
    }

    private val r = RepositoriosEnMemoria(reloj)
    private val avisos = GestionAvisos(r.tomas, r.tratamientos, r.miembros, r.botiquin, r.grupo, reloj)
    private val enA = TomaEnAlarma("a", en(14, 3))
    private val enL = TomaEnAlarma("l", en(14, 3))
    private val silenciada = MutableStateFlow(false)
    private var silenciados = 0
    private fun h(hh: Int) = Horario(LocalTime(hh, 0), Cantidad.de(1))
    private fun toma(id: String) = r.tomasActuales.value.single { it.id == id }

    /**
     * `AlarmaViewModel` lleva un pulso de 30 s que no termina. Como en `HoyViewModelReglasTest`, `Main` y `runTest`
     * usan planificadores distintos, para que el pulso no avance y `runTest` no lo espere al terminar.
     */
    @BeforeTest
    fun preparar() {
        Dispatchers.setMain(UnconfinedTestDispatcher(TestCoroutineScheduler()))
        r.miembrosActuales.value = listOf(miembro("ana", "Ana"), miembro("luis", "Luis"))
        r.medicamentosActuales.value = listOf(
            Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")),
            Medicamento("par", "g", DatosMedicamento("Paracetamol", "comprimido")),
        )
        r.tratamientosActuales.value = listOf(
            Tratamiento("ta", "ana", "ibu", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(h(3))), conAlarma = true),
            Tratamiento("tl", "luis", "par", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(h(3), h(9))), conAlarma = true),
        )
        r.tomasActuales.value = listOf(
            Toma("a", "ta", en(14, 3), Cantidad.de(1), "comprimido"),
            Toma("l", "tl", en(14, 3), Cantidad.de(1), "comprimido"),
        )
    }

    @AfterTest
    fun limpiarMain() = Dispatchers.resetMain()

    /** Crea el ViewModel de la pantalla abierta y se suscribe a su estado. */
    private fun TestScope.pantalla(mostradas: List<TomaEnAlarma> = listOf(enA, enL)): AlarmaViewModel {
        val vm = AlarmaViewModel(
            r.gestionTomas, r.gestionTratamientos, avisos, madrid, mostradas, silenciada,
            alSilenciar = { silenciados++; silenciada.value = true },
        )
        backgroundScope.launch { vm.estado.collect {} }
        backgroundScope.launch { vm.posponer.collect {} }
        return vm
    }

    private fun AlarmaViewModel.estadoDe(tomaId: String) =
        assertNotNull(estado.value.tarjetas.firstOrNull { it.tomaId == tomaId }, "la pantalla no tiene la tarjeta de $tomaId").estado

    private fun pruebaVm(cuerpo: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) { cuerpo() }

    /**
     * Escenario «Alarma compartida» de F010: al sonar, una tarjeta por toma, cada una con sus acciones, y el botón
     * fijo «Silenciar». También BR-097, D-165, D-178(3).
     */
    @Test
    fun br097_alSonarLaPantallaMuestraUnaTarjetaPorTomaYSilenciar() = pruebaVm {
        val vm = pantalla()
        val e = vm.estado.value
        assertTrue(e.cargado)
        assertEquals(listOf("a", "l"), e.tarjetas.map { it.tomaId })
        assertEquals(listOf("Ana", "Luis"), e.tarjetas.map { it.miembro })
        assertEquals(listOf<EstadoEnAlarma>(EstadoEnAlarma.Pendiente(true), EstadoEnAlarma.Pendiente(true)), e.tarjetas.map { it.estado })
        assertFalse(e.silenciada)
        assertFalse(e.puedeCerrar)
        assertEquals(LocalDate(2026, 11, 14), e.hoy)
    }

    /**
     * Escenario «Registrar desde la alarma» de F010: «Realizada» silencia la alarma y registra la toma sin
     * confirmación, con la hora real del momento. También BR-096, D-178(2), (5).
     */
    @Test
    fun br096_realizadaDesdeLaAlarmaSilenciaYRegistraConLaHoraDelMomento() = pruebaVm {
        val vm = pantalla()
        reloj.instante = en(14, 3, 2)
        vm.realizar("a")
        assertEquals(1, silenciados)
        assertEquals(EstadoToma.Realizada, toma("a").estado)
        assertEquals(en(14, 3, 2), toma("a").horaReal)
        assertEquals(EstadoEnAlarma.Realizada(en(14, 3, 2)), vm.estadoDe("a"))
    }

    /**
     * Escenario «Alarma compartida» de F010: «Realizada» en la tarjeta de Ana solo registra la de Ana; la de Luis
     * sigue pendiente con sus acciones. También BR-097, D-178(5).
     */
    @Test
    fun br097_cadaAccionAfectaSoloASuToma() = pruebaVm {
        val vm = pantalla()
        vm.realizar("a")
        assertEquals(EstadoToma.Pendiente, toma("l").estado)
        assertEquals(EstadoEnAlarma.Pendiente(true), vm.estadoDe("l"))
    }

    /**
     * Escenario «Alarma compartida» de F010: tras «Omitida» en la de Luis, las dos tarjetas están resueltas y el
     * botón fijo es «Cerrar». También BR-097, D-178(3).
     */
    @Test
    fun br097_omitidaEnLaOtraTarjetaLaRegistraYOfreceCerrar() = pruebaVm {
        val vm = pantalla()
        vm.realizar("a")
        vm.omitir("l")
        assertEquals(EstadoToma.Omitida, toma("l").estado)
        assertEquals(EstadoEnAlarma.Omitida, vm.estadoDe("l"))
        assertTrue(vm.estado.value.puedeCerrar)
    }

    /**
     * Escenario «Silenciar sin registrar» de F010: la toma sigue pendiente con sus acciones, la pantalla indica
     * «Silenciada» y el botón pasa a «Cerrar». También BR-096, D-178(3).
     */
    @Test
    fun br096_silenciarNoRegistraYOfreceCerrar() = pruebaVm {
        val vm = pantalla(listOf(enA))
        vm.silenciar()
        assertEquals(1, silenciados)
        assertEquals(EstadoToma.Pendiente, toma("a").estado)
        assertEquals(EstadoEnAlarma.Pendiente(true), vm.estadoDe("a"))
        assertTrue(vm.estado.value.silenciada)
        assertTrue(vm.estado.value.puedeCerrar)
    }

    /** Escenario «Registrar después de silenciar» de F010: la tarjeta muestra «Realizada». También BR-096, D-178(3), (5). */
    @Test
    fun f010_registrarDespuesDeSilenciarMuestraRealizada() = pruebaVm {
        silenciada.value = true
        val vm = pantalla(listOf(enA))
        reloj.instante = en(14, 3, 5)
        vm.realizar("a")
        assertEquals(EstadoToma.Realizada, toma("a").estado)
        assertEquals(EstadoEnAlarma.Realizada(en(14, 3, 5)), vm.estadoDe("a"))
    }

    /**
     * Escenario «Posponer desde la alarma» de F010: «Posponer» silencia la alarma y abre la hoja de esa toma
     * dentro de la pantalla. También BR-096, D-178(2), (4).
     */
    @Test
    fun br096_posponerSilenciaYAbreLaHojaDeEsaToma() = pruebaVm {
        val vm = pantalla()
        vm.abrirPosponer("a")
        assertEquals(1, silenciados)
        val hoja = assertNotNull(vm.posponer.value)
        assertEquals("a", hoja.tarjeta.tomaId)
        assertEquals("a", hoja.toma.id)
    }

    /**
     * Escenario «Posponer desde la alarma» de F010: pospuesta a las 04:00, la tarjeta muestra la hora 04:00 y el
     * estado pospuesta. También D-160, D-178(3), (6).
     */
    @Test
    fun f010_posponerALas4LaTarjetaMuestraPospuesta() = pruebaVm {
        val vm = pantalla()
        vm.abrirPosponer("a")
        vm.elegirHora(LocalTime(4, 0))
        vm.confirmarPosponer()
        assertNull(vm.posponer.value)
        assertEquals(en(14, 4), toma("a").previsto)
        val tarjeta = assertNotNull(vm.estado.value.tarjetas.firstOrNull { it.tomaId == "a" }, "la pantalla no tiene la tarjeta de a")
        assertEquals(en(14, 4), tarjeta.previsto)
        assertEquals(EstadoEnAlarma.Pospuesta(en(14, 4)), tarjeta.estado)
    }

    /**
     * Escenario «Cancelar la hoja de posponer de la alarma» de F010: cancelar no registra nada; la toma sigue
     * pendiente con sus acciones y la alarma sigue silenciada. También D-160, D-178(4).
     */
    @Test
    fun f010_cancelarLaHojaDePosponerNoRegistraNada() = pruebaVm {
        val vm = pantalla()
        vm.abrirPosponer("a")
        vm.cerrarPosponer()
        assertNull(vm.posponer.value)
        assertEquals(1, silenciados)
        assertEquals(en(14, 3), toma("a").previsto)
        assertNull(toma("a").previstoPauta)
        assertEquals(EstadoEnAlarma.Pendiente(true), vm.estadoDe("a"))
        assertTrue(vm.estado.value.silenciada)
    }

    /**
     * D-160, D-178(9): en la hoja de la alarma, una hora en el límite (las 03:00 de mañana, vencimiento de la de
     * Ana) se rechaza como en Hoy, y al confirmar no se pospone. También BR-046b.
     */
    @Test
    fun br046b_unaHoraEnElLimiteSeRechazaEnLaHojaDeLaAlarma() = pruebaVm {
        val vm = pantalla()
        vm.abrirPosponer("a")
        vm.elegirHora(LocalTime(3, 0))
        assertEquals(en(15, 3), vm.posponer.value?.elegida)
        assertEquals(ErrorValidacion.HoraPosponerFueraDeLimite, vm.posponer.value?.error)
        vm.confirmarPosponer()
        assertEquals(en(14, 3), toma("a").previsto)
        assertEquals(EstadoEnAlarma.Pendiente(true), vm.estadoDe("a"))
    }

    /**
     * Escenario «Posponer cuando ya no es válido» de F010: con el tratamiento de Luis ya suspendido, «Posponer»
     * silencia la alarma, no abre la hoja y la tarjeta queda sin «Posponer». También D-178(2), (13).
     */
    @Test
    fun f010_posponerCuandoYaNoEsValidoSilenciaYNoAbreLaHoja() = pruebaVm {
        val vm = pantalla()
        r.tratamientosActuales.value = r.tratamientosActuales.value.map {
            if (it.id == "tl") it.copy(suspensiones = listOf(Suspension("s", en(14, 3, 1)))) else it
        }
        reloj.instante = en(14, 3, 2)
        vm.abrirPosponer("l")
        assertEquals(1, silenciados)
        assertNull(vm.posponer.value)
        assertEquals(EstadoEnAlarma.Pendiente(false), vm.estadoDe("l"))
    }

    /**
     * Escenario «Acción sobre una toma ya resuelta» de F010: Ana ya está realizada por otra vía; «Omitida» no
     * registra nada y la tarjeta muestra «Realizada». También BR-047, D-178(8).
     */
    @Test
    fun f010_omitirUnaTomaYaRealizadaNoRegistraNada() = pruebaVm {
        val vm = pantalla()
        assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.realizar("a", en(14, 3, 1), null))
        reloj.instante = en(14, 3, 2)
        vm.omitir("a")
        assertEquals(EstadoToma.Realizada, toma("a").estado)
        assertEquals(en(14, 3, 1), toma("a").horaReal)
        assertEquals(EstadoEnAlarma.Realizada(en(14, 3, 1)), vm.estadoDe("a"))
    }

    /**
     * Escenario «La pantalla de alarma refleja lo registrado por otra vía» de F010: sin tocar la pantalla, la
     * tarjeta de Ana pasa a «Omitida». También D-178(8).
     */
    @Test
    fun f010_laTarjetaReflejaLaOmitidaPorOtraVia() = pruebaVm {
        val vm = pantalla()
        assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.omitir("a"))
        assertEquals(EstadoEnAlarma.Omitida, vm.estadoDe("a"))
        assertEquals(EstadoEnAlarma.Pendiente(true), vm.estadoDe("l"))
    }

    /**
     * Escenario «Suspender con la pantalla de alarma abierta» de F010: al suspenderse el tratamiento de Luis,
     * su tarjeta pierde «Posponer» en el momento, sin silenciar la alarma. También D-178(13).
     */
    @Test
    fun f010_suspenderConLaPantallaAbiertaQuitaPosponerSinSilenciar() = pruebaVm {
        val vm = pantalla()
        r.tratamientosActuales.value = r.tratamientosActuales.value.map {
            if (it.id == "tl") it.copy(suspensiones = listOf(Suspension("s", en(14, 3, 1)))) else it
        }
        assertEquals(EstadoEnAlarma.Pendiente(false), vm.estadoDe("l"))
        assertEquals(0, silenciados)
        assertFalse(vm.estado.value.puedeCerrar)
    }
}
