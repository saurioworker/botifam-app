package es.botifam.ui.alarma

import es.botifam.dominio.avisos.EstadoEnAlarma
import es.botifam.dominio.avisos.GestionAvisos
import es.botifam.dominio.avisos.TomaEnAlarma
import es.botifam.dominio.avisos.TomaEnPantalla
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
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

/**
 * Tests de reglas de la pantalla de alarma con varias alarmas (P21, constructor de `AlarmaViewModel` con
 * `iniciales`, D-234): una sola pantalla para todas las alarmas activas, «Silenciar», el volumen y las acciones
 * silencian todas las que muestra, llegadas con la pantalla abierta, medio segundo sin toques, hoja de posponer
 * abierta y anuncio de TalkBack (BR-097, BR-096, BR-094a). Escenarios nuevos de F010.
 *
 * Alarmas del sábado 14-11: la de las 03:00, con la toma de Ana (ibuprofeno, diaria a las 03:00), y la de las 03:30,
 * con la de Luis (paracetamol, diaria a las 03:30 y a las 09:00). El reloj empieza a las 03:31, con las dos sonando.
 * `alSilenciar` anota los instantes que recibe y, como haría Android, los marca como silenciados.
 *
 * `Main` usa su propio planificador ([principal]), distinto del de `runTest`, para que el pulso de 30 s no avance
 * solo; el medio segundo sin toques (D-234(5)) se hace pasar a mano con [pasan].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AlarmaViewModelVariasAlarmasReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)

    /** Reloj fijo que el test adelanta a mano (ADR-005). */
    private val reloj = object : Reloj {
        var instante: Instant = en(14, 3, 31)
        override fun ahora() = instante
        override fun zona() = madrid
    }

    private val r = RepositoriosEnMemoria(reloj)
    private val avisos = GestionAvisos(r.tomas, r.tratamientos, r.miembros, r.botiquin, r.grupo, reloj)
    private val principal = TestCoroutineScheduler()

    private val a300 = en(14, 3)
    private val a330 = en(14, 3, 30)
    private val enA = TomaEnAlarma("a", a300)
    private val enL = TomaEnAlarma("l", a330)
    private val deAna = TomaEnPantalla(enA, a300)
    private val deLuis = TomaEnPantalla(enL, a330)
    private val silenciadas = MutableStateFlow<Set<Instant>>(emptySet())
    private val silenciados = mutableListOf<Set<Instant>>()
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad.de(1))
    private fun toma(id: String) = r.tomasActuales.value.single { it.id == id }

    @BeforeTest
    fun preparar() {
        Dispatchers.setMain(UnconfinedTestDispatcher(principal))
        r.miembrosActuales.value = listOf(miembro("ana", "Ana"), miembro("luis", "Luis"))
        r.medicamentosActuales.value = listOf(
            Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")),
            Medicamento("par", "g", DatosMedicamento("Paracetamol", "comprimido")),
        )
        r.tratamientosActuales.value = listOf(
            Tratamiento("ta", "ana", "ibu", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(h(3))), conAlarma = true),
            Tratamiento("tl", "luis", "par", LocalDate(2026, 11, 1), pauta = Pauta.HorariosDiarios(listOf(h(3, 30), h(9))), conAlarma = true),
        )
        r.tomasActuales.value = listOf(
            Toma("a", "ta", a300, Cantidad.de(1), "comprimido"),
            Toma("l", "tl", a330, Cantidad.de(1), "comprimido"),
        )
    }

    @AfterTest
    fun limpiarMain() = Dispatchers.resetMain()

    /** Crea el ViewModel de la pantalla abierta (o restaurada) con `iniciales` y se suscribe a su estado. */
    private fun TestScope.pantalla(iniciales: List<TomaEnPantalla> = listOf(deAna, deLuis)): AlarmaViewModel {
        val vm = AlarmaViewModel(
            r.gestionTomas, r.gestionTratamientos, avisos, madrid,
            iniciales = iniciales,
            silenciadas = silenciadas,
            alSilenciar = { instantes -> silenciados += instantes; silenciadas.update { it + instantes } },
        )
        backgroundScope.launch { vm.estado.collect {} }
        backgroundScope.launch { vm.posponer.collect {} }
        backgroundScope.launch { vm.mostradas.collect {} }
        return vm
    }

    /** Pasan [ms] milisegundos en el reloj de la app y en el planificador de `Main`. */
    private fun pasan(ms: Long) {
        reloj.instante += ms.milliseconds
        principal.advanceTimeBy(ms)
        principal.runCurrent()
    }

    /** Llega la alarma de las 03:30 con la toma de Luis. */
    private fun AlarmaViewModel.llegaLuis() = anadirAlarma(a330, listOf(enL))

    private fun AlarmaViewModel.ids() = estado.value.tarjetas.map { it.tomaId }

    private fun AlarmaViewModel.estadoDe(tomaId: String) =
        assertNotNull(estado.value.tarjetas.firstOrNull { it.tomaId == tomaId }, "la pantalla no tiene la tarjeta de $tomaId").estado

    private fun pruebaVm(cuerpo: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(TestCoroutineScheduler())) { cuerpo() }

    // ---------- Abrir con varias alarmas ----------

    /**
     * Escenario «Tocar una notificación abre todas las alarmas», ejemplo sonando/sonando, de F010: la pantalla muestra
     * las tomas pendientes de las dos alarmas, sin «Silenciada» y con «Silenciar». También D-234(1), (11), UX-38.
     */
    @Test
    fun br097_laPantallaMuestraLasTomasDeTodasLasAlarmasActivas() = pruebaVm {
        val vm = pantalla()
        val e = vm.estado.value
        assertTrue(e.cargado)
        assertEquals(listOf("a", "l"), e.tarjetas.map { it.tomaId })
        assertEquals(listOf("Ana", "Luis"), e.tarjetas.map { it.miembro })
        assertFalse(e.silenciada)
        assertFalse(e.puedeCerrar)
        assertFalse(e.sinToques)
    }

    /** Escenario «Tocar una notificación abre todas las alarmas», ejemplo silenciada/silenciada, de F010. También D-234(11). */
    @Test
    fun d234_conTodasLasAlarmasSilenciadasLaPantallaIndicaSilenciadaYOfreceCerrar() = pruebaVm {
        silenciadas.value = setOf(a300, a330)
        val vm = pantalla()
        assertTrue(vm.estado.value.silenciada)
        assertTrue(vm.estado.value.puedeCerrar)
    }

    /** Escenario «Tocar una notificación abre todas las alarmas», ejemplo silenciada/sonando, de F010. También D-234(11). */
    @Test
    fun d234_conUnaAlarmaSonandoLaPantallaNoIndicaSilenciadaYOfreceSilenciar() = pruebaVm {
        silenciadas.value = setOf(a300)
        val vm = pantalla()
        assertFalse(vm.estado.value.silenciada)
        assertFalse(vm.estado.value.puedeCerrar)
    }

    /**
     * Parte comprobable en el ViewModel del escenario «La pantalla de alarma restaurada conserva su estado» de F010
     * (#15): las tarjetas restauradas siguen el orden guardado, aunque no sea el de sus instantes, y `mostradas`
     * devuelve las mismas para volver a guardarlas. También D-234(4).
     */
    @Test
    fun d234_lasTarjetasRestauradasConservanSuOrden() = pruebaVm {
        val vm = pantalla(listOf(deLuis, deAna))
        assertEquals(listOf("l", "a"), vm.ids())
        assertEquals(listOf(deLuis, deAna), vm.mostradas.value)
    }

    /**
     * Escenario «Una alarma silenciada desde su notificación y otra sonando» de F010: silenciar la de las 03:00 desde
     * su notificación no silencia la de las 03:30; la pantalla no indica «Silenciada» y sigue con «Silenciar».
     * También D-234(2), (11).
     */
    @Test
    fun d234_silenciarUnaAlarmaDesdeSuNotificacionMantieneSilenciarEnLaPantalla() = pruebaVm {
        val vm = pantalla()
        silenciadas.value = setOf(a300)
        assertEquals(emptyList(), silenciados)
        assertFalse(vm.estado.value.silenciada)
        assertFalse(vm.estado.value.puedeCerrar)
    }

    // ---------- Silenciar, volumen y acciones (D-234(3)) ----------

    /**
     * Escenario «Silenciar en la pantalla silencia todas las alarmas que muestra» de F010: las dos dejan de sonar,
     * la pantalla indica «Silenciada», el botón fijo es «Cerrar» y las tomas siguen pendientes. También BR-096, D-234(3).
     */
    @Test
    fun br097_silenciarEnLaPantallaSilenciaTodasLasAlarmasQueMuestra() = pruebaVm {
        val vm = pantalla()
        vm.silenciar()
        assertEquals(listOf(setOf(a300, a330)), silenciados)
        assertTrue(vm.estado.value.silenciada)
        assertTrue(vm.estado.value.puedeCerrar)
        assertEquals(EstadoToma.Pendiente, toma("a").estado)
        assertEquals(EstadoToma.Pendiente, toma("l").estado)
    }

    /** Escenario «El botón de volumen silencia todas las alarmas de la pantalla» de F010. También D-195, D-234(3). */
    @Test
    fun d234_elBotonDeVolumenSilenciaTodasLasAlarmasDeLaPantalla() = pruebaVm {
        val vm = pantalla()
        vm.silenciarConVolumen()
        assertEquals(listOf(setOf(a300, a330)), silenciados)
        assertTrue(vm.estado.value.silenciada)
    }

    /**
     * Escenario «Una acción en la pantalla silencia todas las alarmas que muestra» de F010: «Realizada» en la de Ana
     * solo registra la de Ana, silencia las dos alarmas y la de Luis sigue pendiente con sus acciones.
     * También BR-096, D-234(3), D-178(2).
     */
    @Test
    fun br097_realizadaEnLaPantallaSilenciaTodasLasAlarmasQueMuestra() = pruebaVm {
        val vm = pantalla()
        vm.realizar("a")
        assertEquals(listOf(setOf(a300, a330)), silenciados)
        assertEquals(EstadoToma.Realizada, toma("a").estado)
        assertEquals(EstadoToma.Pendiente, toma("l").estado)
        assertEquals(EstadoEnAlarma.Pendiente(true), vm.estadoDe("l"))
    }

    /** D-234(3): «Omitida» en una tarjeta silencia todas las alarmas de la pantalla. También BR-096, BR-094a. */
    @Test
    fun d234_omitidaEnLaPantallaSilenciaTodasLasAlarmas() = pruebaVm {
        val vm = pantalla()
        vm.omitir("l")
        assertEquals(listOf(setOf(a300, a330)), silenciados)
        assertEquals(EstadoToma.Omitida, toma("l").estado)
        assertEquals(EstadoEnAlarma.Pendiente(true), vm.estadoDe("a"))
    }

    /** D-234(3): «Posponer» en una tarjeta silencia todas las alarmas de la pantalla y abre la hoja de esa toma. También BR-096. */
    @Test
    fun d234_posponerEnLaPantallaSilenciaTodasLasAlarmas() = pruebaVm {
        val vm = pantalla()
        vm.abrirPosponer("a")
        assertEquals(listOf(setOf(a300, a330)), silenciados)
        assertEquals("a", vm.posponer.value?.toma?.id)
    }

    /**
     * D-195(1), D-234(11): con todas las alarmas de la pantalla silenciadas, el volumen actúa como con la alarma
     * silenciada. Escenario de regresión «Botón de volumen con la alarma ya silenciada» de F010.
     */
    @Test
    fun d195_conTodasLasAlarmasSilenciadasElVolumenActuaComoSiempre() = pruebaVm {
        silenciadas.value = setOf(a300, a330)
        val vm = pantalla()
        assertTrue(vm.todasSilenciadas())
    }

    /** D-195(1), D-234(3), (11): con una alarma de la pantalla sonando, el volumen la silencia. */
    @Test
    fun d195_conUnaAlarmaDeLaPantallaSonandoElVolumenSilencia() = pruebaVm {
        silenciadas.value = setOf(a300)
        val vm = pantalla()
        assertFalse(vm.todasSilenciadas())
    }

    // ---------- Llegadas con la pantalla abierta ----------

    /**
     * Escenario «Llega otra alarma con la pantalla abierta» de F010: la tarjeta de Luis se añade al final, debajo de
     * la de Ana, y queda en `mostradas` con su alarma. También D-234(1), (4).
     */
    @Test
    fun d234_llegaOtraAlarmaYSuTarjetaSeAnadeAlFinal() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        assertEquals(listOf("a", "l"), vm.ids())
        assertEquals(listOf(deAna, deLuis), vm.mostradas.value)
    }

    /** Escenario «Llega otra alarma con la pantalla abierta» de F010: la pantalla se desplaza hasta la tarjeta de Luis. También D-234(4). */
    @Test
    fun d234_alLlegarOtraAlarmaLaPantallaSeDesplazaHastaSuTarjeta() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        assertEquals("l", vm.estado.value.desplazarA)
    }

    /**
     * Escenario «Llega otra alarma con la pantalla silenciada» de F010: la pantalla deja de indicar «Silenciada» y
     * el botón fijo vuelve a ser «Silenciar», sin volver a silenciar nada. También D-234(3), (11).
     */
    @Test
    fun d234_llegaOtraAlarmaConLaPantallaSilenciadaYLaPantallaVuelveASonar() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.silenciar()
        assertTrue(vm.estado.value.silenciada)
        vm.llegaLuis()
        assertEquals(listOf("a", "l"), vm.ids())
        assertFalse(vm.estado.value.silenciada)
        assertFalse(vm.estado.value.puedeCerrar)
        assertEquals(listOf(setOf(a300)), silenciados)
    }

    /**
     * D-234(9): al añadir una alarma solo entran sus tomas pendientes con la hora listada; si la de Luis ya se
     * registró, no se añade ni se desplaza la pantalla. También D-178(8).
     */
    @Test
    fun d234_alAnadirUnaAlarmaSoloEntranSusTomasPendientes() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.realizar("l", en(14, 3, 30), null))
        vm.llegaLuis()
        assertEquals(listOf("a"), vm.ids())
        assertNull(vm.estado.value.desplazarA)
        assertFalse(vm.estado.value.sinToques)
    }

    /** D-234(8): volver a leer una alarma que ya está en la pantalla no añade tarjetas, no desplaza ni la anuncia. */
    @Test
    fun d234_volverALeerUnaAlarmaYaMostradaNoCambiaLaPantalla() = pruebaVm {
        val vm = pantalla()
        vm.llegaLuis()
        assertEquals(listOf("a", "l"), vm.ids())
        assertNull(vm.estado.value.desplazarA)
        assertFalse(vm.estado.value.sinToques)
        assertNull(vm.estado.value.anuncio)
    }

    /**
     * Parte comprobable en el ViewModel del escenario «TalkBack anuncia una alarma nueva en la pantalla» de F010: se
     * anuncia la tarjeta de Luis, con su hora (03:30), miembro, medicamento y dosis. También D-234(6).
     */
    @Test
    fun d234_alAnadirseUnaTarjetaSeAnunciaComoNuevaAlarma() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        val anuncio = assertNotNull(vm.estado.value.anuncio, "no hay anuncio de la tarjeta nueva")
        val luis = anuncio.tarjetas.single()
        assertEquals("l", luis.tomaId)
        assertEquals("Luis", luis.miembro)
        assertEquals(a330, luis.previsto)
        assertTrue(luis.medicamento.isNotEmpty() && luis.dosis.isNotEmpty())
    }

    // ---------- Medio segundo sin toques (D-234(5), (14)) ----------

    /** D-234(5), (14): desde que llega la tarjeta y mientras la pantalla se desplaza, «Realizada» no registra nada (plan, P3A). */
    @Test
    fun d234_mientrasLaPantallaSeDesplazaRealizadaNoRegistraNada() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        assertTrue(vm.estado.value.sinToques)
        vm.realizar("a")
        assertEquals(EstadoToma.Pendiente, toma("a").estado)
        assertEquals(emptyList(), silenciados)
    }

    /**
     * Escenario «Toques justo después de añadirse una tarjeta» de F010: «Realizada» en la de Ana antes de medio
     * segundo desde el desplazamiento no registra nada y la alarma de las 03:30 sigue sonando. También D-234(5), (14).
     */
    @Test
    fun d234_antesDeMedioSegundoTrasElDesplazamientoRealizadaNoRegistraNada() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        vm.desplazado(movida = true)
        pasan(AlarmaViewModel.PAUSA_TOQUES_MS - 1)
        assertTrue(vm.estado.value.sinToques)
        vm.realizar("a")
        assertEquals(EstadoToma.Pendiente, toma("a").estado)
        assertEquals(emptyList(), silenciados)
    }

    /** Escenario «Toques justo después de añadirse una tarjeta» de F010: «Silenciar» antes de medio segundo no silencia. También D-234(14). */
    @Test
    fun d234_antesDeMedioSegundoTrasElDesplazamientoSilenciarNoSilencia() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        vm.desplazado(movida = true)
        pasan(AlarmaViewModel.PAUSA_TOQUES_MS - 1)
        vm.silenciar()
        assertEquals(emptyList(), silenciados)
        assertFalse(vm.estado.value.silenciada)
    }

    /** D-234(14): «Omitida» antes de medio segundo desde el desplazamiento no registra nada. */
    @Test
    fun d234_antesDeMedioSegundoTrasElDesplazamientoOmitidaNoRegistraNada() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        vm.desplazado(movida = true)
        pasan(AlarmaViewModel.PAUSA_TOQUES_MS - 1)
        vm.omitir("a")
        assertEquals(EstadoToma.Pendiente, toma("a").estado)
        assertEquals(emptyList(), silenciados)
    }

    /** D-234(14): «Posponer» antes de medio segundo desde el desplazamiento no abre la hoja ni silencia. */
    @Test
    fun d234_antesDeMedioSegundoTrasElDesplazamientoPosponerNoAbreLaHoja() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        vm.desplazado(movida = true)
        pasan(AlarmaViewModel.PAUSA_TOQUES_MS - 1)
        vm.abrirPosponer("a")
        assertNull(vm.posponer.value)
        assertEquals(emptyList(), silenciados)
    }

    /**
     * Escenario «Toques justo después de añadirse una tarjeta» de F010: el botón de volumen antes de medio segundo sí
     * silencia, y silencia todas las alarmas de la pantalla. También D-195, D-234(3), (14).
     */
    @Test
    fun d234_antesDeMedioSegundoTrasElDesplazamientoElVolumenSilencia() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        vm.desplazado(movida = true)
        pasan(AlarmaViewModel.PAUSA_TOQUES_MS - 1)
        vm.silenciarConVolumen()
        assertEquals(listOf(setOf(a300, a330)), silenciados)
    }

    /** Escenario «Toques justo después de añadirse una tarjeta» de F010: pasado medio segundo, «Realizada» registra la toma de Ana. También D-234(5). */
    @Test
    fun d234_pasadoMedioSegundoTrasElDesplazamientoRealizadaRegistraLaToma() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        vm.desplazado(movida = true)
        pasan(AlarmaViewModel.PAUSA_TOQUES_MS)
        assertFalse(vm.estado.value.sinToques)
        vm.realizar("a")
        assertEquals(EstadoToma.Realizada, toma("a").estado)
    }

    /** D-234(4), (5): al terminar el desplazamiento, la pantalla ya no tiene que desplazarse. */
    @Test
    fun d234_alTerminarElDesplazamientoSeBorraElDestino() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        vm.desplazado(movida = true)
        assertNull(vm.estado.value.desplazarA)
    }

    /** D-234(5): si la lista no tuvo que moverse, no hay medio segundo sin toques (plan, P3A). */
    @Test
    fun d234_sinMovimientoDeLaListaNoHayPausaDeToques() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.llegaLuis()
        vm.desplazado(movida = false)
        assertFalse(vm.estado.value.sinToques)
        vm.realizar("a")
        assertEquals(EstadoToma.Realizada, toma("a").estado)
    }

    // ---------- Hoja de posponer abierta (D-234(7), (12), (14)) ----------

    /**
     * Escenario «Llega otra alarma con la hoja de posponer abierta» de F010: suena la de las 03:30 y la hoja de Ana
     * sigue abierta. También D-234(7).
     */
    @Test
    fun d234_llegaOtraAlarmaConLaHojaDePosponerAbiertaYLaHojaSigueAbierta() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.abrirPosponer("a")
        vm.llegaLuis()
        assertEquals("a", vm.posponer.value?.toma?.id)
        assertFalse(vm.estado.value.silenciada)
        assertFalse(vm.todasSilenciadas())
    }

    /**
     * D-234(7), (12), (14): con la hoja abierta, lo que llega no desplaza la pantalla ni bloquea los toques, para que
     * la hoja se pueda confirmar; el desplazamiento espera a que se cierre.
     */
    @Test
    fun d234_conLaHojaAbiertaLoQueLlegaNoDesplazaNiBloqueaLosToques() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.abrirPosponer("a")
        vm.llegaLuis()
        assertNull(vm.estado.value.desplazarA)
        assertFalse(vm.estado.value.sinToques)
    }

    /**
     * Escenario «Llega otra alarma con la hoja de posponer abierta» de F010: el botón de volumen silencia la de las
     * 03:30. También D-195, D-234(7).
     */
    @Test
    fun d234_conLaHojaAbiertaElVolumenSilenciaLaAlarmaQueLlego() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.abrirPosponer("a")
        vm.llegaLuis()
        vm.silenciarConVolumen()
        assertTrue(a330 in silenciados.last(), "el volumen no silenció la alarma de las 03:30: $silenciados")
        assertTrue(vm.todasSilenciadas())
    }

    /**
     * Escenario «Llega otra alarma con la hoja de posponer abierta» de F010: al cancelar la hoja, la tarjeta de Luis
     * está al final, la pantalla se desplaza hasta ella y no atiende toques. También D-234(7), (14).
     */
    @Test
    fun d234_alCancelarLaHojaLaPantallaSeDesplazaHastaLaTarjetaQueLlego() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.abrirPosponer("a")
        vm.llegaLuis()
        vm.cerrarPosponer()
        assertEquals(listOf("a", "l"), vm.ids())
        assertEquals("l", vm.estado.value.desplazarA)
        assertTrue(vm.estado.value.sinToques)
    }

    /**
     * Escenario «Llega otra alarma con la hoja de posponer abierta» de F010: durante medio segundo después del
     * desplazamiento la pantalla no responde a los toques. También D-234(5), (14).
     */
    @Test
    fun d234_trasCancelarLaHojaElDesplazamientoBloqueaLosToquesMedioSegundo() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.abrirPosponer("a")
        vm.llegaLuis()
        vm.cerrarPosponer()
        vm.desplazado(movida = true)
        pasan(AlarmaViewModel.PAUSA_TOQUES_MS - 1)
        vm.realizar("l")
        assertEquals(EstadoToma.Pendiente, toma("l").estado)
    }

    /** D-234(12): cancelar la hoja de posponer no silencia nada; la alarma que llegó sigue sonando. */
    @Test
    fun d234_cancelarLaHojaNoSilenciaNada() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.abrirPosponer("a")
        vm.llegaLuis()
        vm.cerrarPosponer()
        assertEquals(listOf(setOf(a300)), silenciados)
        assertFalse(vm.estado.value.silenciada)
    }

    /**
     * Escenario «Llega otra alarma con la hoja de posponer abierta» de F010, con TalkBack: la tarjeta que llegó con la
     * hoja abierta se anuncia al cerrarla (plan, P4(a)A). También D-234(6), (14).
     */
    @Test
    fun d234_conLaHojaAbiertaLaTarjetaQueLlegaSeAnunciaAlCerrarla() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.abrirPosponer("a")
        vm.llegaLuis()
        assertNull(vm.estado.value.anuncio)
        vm.cerrarPosponer()
        assertEquals(listOf("l"), vm.estado.value.anuncio?.tarjetas?.map { it.tomaId })
    }

    /**
     * Escenario «Confirmar la hoja de posponer silencia las alarmas que llegaron con ella abierta» de F010: Ana queda
     * pospuesta, la de las 03:30 deja de sonar y Luis sigue pendiente con sus acciones. También D-234(12), BR-094a.
     */
    @Test
    fun d234_confirmarLaHojaSilenciaLasAlarmasQueLlegaronConEllaAbierta() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.abrirPosponer("a")
        vm.llegaLuis()
        vm.elegirHora(LocalTime(4, 0))
        vm.confirmarPosponer()
        assertEquals(en(14, 4), toma("a").previsto)
        assertEquals(setOf(a300, a330), silenciados.last())
        assertEquals(EstadoToma.Pendiente, toma("l").estado)
        assertEquals(EstadoEnAlarma.Pendiente(true), vm.estadoDe("l"))
    }

    /** D-234(14): al confirmar la hoja, la pantalla se desplaza hasta la tarjeta que llegó con ella abierta. */
    @Test
    fun d234_alConfirmarLaHojaLaPantallaSeDesplazaHastaLaTarjetaQueLlego() = pruebaVm {
        val vm = pantalla(listOf(deAna))
        vm.abrirPosponer("a")
        vm.llegaLuis()
        vm.elegirHora(LocalTime(4, 0))
        vm.confirmarPosponer()
        assertNull(vm.posponer.value)
        assertEquals("l", vm.estado.value.desplazarA)
    }

    // ---------- Toma pospuesta que vuelve a sonar (D-234(8)) ----------

    private val a345 = en(14, 3, 45)

    /** Ana pospuesta a las 03:45 desde la alarma y, a las 03:45, su alarma suena. */
    private fun AlarmaViewModel.vuelveAna() {
        abrirPosponer("a")
        elegirHora(LocalTime(3, 45))
        confirmarPosponer()
        assertEquals(a345, toma("a").previsto, "la toma de Ana no quedó pospuesta a las 03:45")
        reloj.instante = a345
        anadirAlarma(a345, listOf(TomaEnAlarma("a", a345)))
    }

    /**
     * Escenario «Una toma pospuesta vuelve a sonar con su tarjeta en la pantalla» de F010: una sola tarjeta de Ana,
     * en su sitio, «Pendiente» con sus acciones. También D-234(8).
     */
    @Test
    fun d234_unaTomaPospuestaQueVuelveASonarVuelveAPendienteEnSuSitio() = pruebaVm {
        val vm = pantalla()
        vm.vuelveAna()
        assertEquals(listOf("a", "l"), vm.ids())
        assertEquals(EstadoEnAlarma.Pendiente(true), vm.estadoDe("a"))
    }

    /** Escenario «Una toma pospuesta vuelve a sonar con su tarjeta en la pantalla» de F010: la pantalla se desplaza hasta ella. También D-234(8). */
    @Test
    fun d234_laPantallaSeDesplazaHastaLaTomaQueVuelveASonar() = pruebaVm {
        val vm = pantalla()
        vm.vuelveAna()
        assertEquals("a", vm.estado.value.desplazarA)
    }

    /** D-234(3), (8), (11): la tarjeta que vuelve pasa a su alarma nueva, que suena: la pantalla deja de indicar «Silenciada». */
    @Test
    fun d234_unaTomaQueVuelveASonarPasaASuAlarmaNuevaYLaPantallaSuena() = pruebaVm {
        val vm = pantalla()
        vm.vuelveAna()
        assertEquals(listOf(TomaEnPantalla(TomaEnAlarma("a", a345), a345), deLuis), vm.mostradas.value)
        assertFalse(vm.estado.value.silenciada)
        assertFalse(vm.estado.value.puedeCerrar)
    }

    /** D-234(6): la tarjeta que vuelve a sonar en su sitio no se anuncia como alarma nueva (plan, P4(b)A). */
    @Test
    fun d234_unaTomaQueVuelveASonarNoSeAnunciaComoNueva() = pruebaVm {
        val vm = pantalla()
        vm.vuelveAna()
        assertNull(vm.estado.value.anuncio)
    }

    // ---------- Por otra vía y al vencer (D-234(9), (10)) ----------

    /**
     * Escenario «Resolver por otra vía una toma de una de las alarmas de la pantalla» de F010: registrar la de Ana
     * desde Hoy no silencia desde la pantalla; la de las 03:30 sigue sonando, la tarjeta de Ana muestra su estado y el
     * botón fijo es «Silenciar». La de las 03:00 la silencia Android (`AlarmaToma.revisar`). También D-234(10), (11).
     */
    @Test
    fun d234_resolverPorOtraViaUnaTomaNoSilenciaLasDemasAlarmas() = pruebaVm {
        val vm = pantalla()
        reloj.instante = en(14, 3, 32)
        assertEquals(GestionTomas.Resultado.Hecho, r.gestionTomas.realizar("a", en(14, 3, 32), null))
        silenciadas.value = setOf(a300)
        assertEquals(emptyList(), silenciados)
        assertEquals(EstadoEnAlarma.Realizada(en(14, 3, 32)), vm.estadoDe("a"))
        assertFalse(vm.estado.value.silenciada)
        assertFalse(vm.estado.value.puedeCerrar)
    }

    /**
     * Escenario «Vence la toma de una alarma mientras otra suena con la pantalla abierta» de F010: con la de las
     * 03:00 silenciada, vence la toma de Ana (su pauta pasa a tener otra toma a las 03:40); su tarjeta sigue, la de
     * las 03:30 sigue sonando y la toma se puede registrar. También D-234(9), D-178(13).
     */
    @Test
    fun d234_laTarjetaDeUnaTomaVencidaSigueYSePuedeRegistrarMientrasOtraSuena() = pruebaVm {
        silenciadas.value = setOf(a300)
        val vm = pantalla()
        reloj.instante = en(14, 3, 41)
        r.tratamientosActuales.value = r.tratamientosActuales.value.map {
            if (it.id == "ta") it.copy(pauta = Pauta.HorariosDiarios(listOf(h(3), h(3, 40)))) else it
        }
        assertEquals(EstadoEnAlarma.Pendiente(false), vm.estadoDe("a"))
        assertEquals(emptyList(), silenciados)
        assertFalse(vm.estado.value.silenciada)
        vm.realizar("a")
        assertEquals(EstadoToma.Realizada, toma("a").estado)
    }
}
