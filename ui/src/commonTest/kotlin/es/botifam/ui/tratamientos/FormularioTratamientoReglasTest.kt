package es.botifam.ui.tratamientos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.tomas.EstadoToma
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** Tests de reglas del formulario de tratamiento: modificar la pauta (F009). */
@OptIn(ExperimentalCoroutinesApi::class)
class FormularioTratamientoReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")

    /** Las 12:00 del 14-11-2026 en Madrid: la nueva pauta, «desde ahora», entra en vigor a las 12:00 (ADR-005). */
    private val reloj = object : Reloj {
        override fun ahora() = LocalDateTime(2026, 11, 14, 12, 0).toInstant(madrid)
        override fun zona() = madrid
    }
    private val r = RepositoriosEnMemoria(reloj)
    private val pautaAnterior = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1))))
    private val tomaDeLas8 = Toma("toma-8", "t", LocalDateTime(2026, 11, 14, 8, 0).toInstant(madrid), Cantidad.de(1), "comprimido")

    @BeforeTest
    fun preparar() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        ConfiguracionInicial(r.grupo, r.ids).completar("Familia", "Ana")
        r.gestionBotiquin.crear(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first!!)
        r.tratamientos.insertar(
            Tratamiento("t", r.miembrosActuales.value.single().id, r.medicamentosActuales.value.single().id, LocalDate(2026, 11, 10), pauta = pautaAnterior),
        )
        // Given la toma de las 08:00 sigue pendiente.
        r.tomas.insertarSiFaltan(listOf(tomaDeLas8))
    }

    @AfterTest
    fun limpiar() = Dispatchers.resetMain()

    private fun modificar() = FormularioTratamientoViewModel(
        r.gestionTratamientos, r.gestionMiembros, r.gestionBotiquin, reloj, null, tratamientoId = "t", tomas = r.gestionTomas,
    )

    /** También D-033, D-116, BR-033b. Escenario «Cambio de pauta con atrasadas — cancelar» de F009. */
    @Test
    fun br033a_cancelarLaPreguntaDeAtrasadasNoAplicaElCambioYConservaElFormulario() = runTest {
        val vm = modificar()
        // And una nueva pauta (2 comprimidos a las 08:00) entra en vigor desde ahora, las 12:00.
        vm.abrirEditor()
        vm.editarPauta { it.copy(horarios = it.horarios.map { h -> h.copy(dosis = "2") }) }
        vm.aceptarPauta()
        vm.editar { it.copy(motivo = "Dolor de espalda", observaciones = "Con comida") }
        val pautaEscrita = vm.estado.value.pauta
        assertTrue(vm.estado.value.pautaCambiada, "la pauta del formulario debe diferir de la vigente")
        assertNotEquals(pautaAnterior, pautaEscrita)
        assertNull(vm.estado.value.desdeDia)

        vm.guardar()
        assertEquals(listOf(tomaDeLas8.id), vm.estado.value.atrasadas?.map { it.id }, "debe preguntar por la toma de las 08:00 (D-033)")
        // When el usuario cancela la pregunta de las atrasadas.
        vm.cancelarAtrasadas()

        // Then la pauta anterior sigue vigente.
        val tratamiento = r.tratamientosActuales.value.single()
        assertEquals(pautaAnterior, tratamiento.pauta)
        assertNull(tratamiento.programada)
        assertNull(tratamiento.motivo)
        assertNull(tratamiento.observaciones)
        // And la toma de las 08:00 sigue pendiente.
        assertEquals(tomaDeLas8, r.tomasActuales.value.single { it.id == tomaDeLas8.id })
        assertEquals(EstadoToma.Pendiente, r.tomasActuales.value.single { it.id == tomaDeLas8.id }.estado)
        // And el formulario conserva los cambios escritos.
        val e = vm.estado.value
        assertFalse(e.creado)
        assertNull(e.atrasadas)
        assertEquals(emptyList(), e.errores)
        assertEquals(pautaEscrita, e.pauta)
        assertTrue(e.pautaCambiada)
        assertEquals("Dolor de espalda", e.motivo)
        assertEquals("Con comida", e.observaciones)
    }
}
