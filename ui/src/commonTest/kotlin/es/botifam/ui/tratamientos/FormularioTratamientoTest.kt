package es.botifam.ui.tratamientos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquin
import es.botifam.dominio.botiquin.TratamientosDeMedicamentos
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.grupo.Grupo
import es.botifam.dominio.grupo.RepositorioGrupo
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.miembros.RepositorioMiembros
import es.botifam.dominio.miembros.TratamientoActivo
import es.botifam.dominio.miembros.TratamientosDeMiembros
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.PautaProgramada
import es.botifam.dominio.tratamientos.RepositorioTratamientos
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class FormularioTratamientoTest {
    private val reloj = object : Reloj {
        override fun ahora() = Instant.parse("2026-11-14T12:00:00Z")
        override fun zona() = TimeZone.of("Europe/Madrid")
    }
    private val grupo = object : RepositorioGrupo {
        val g = MutableStateFlow<Grupo?>(null)
        override suspend fun obtener() = g.value
        override fun observar() = g
        override suspend fun crearConPrimerMiembro(grupo: Grupo, miembro: Miembro) { g.value = grupo; ms.value += miembro }
        override suspend fun actualizar(grupo: Grupo) { g.value = grupo }
    }
    private val ms = MutableStateFlow<List<Miembro>>(emptyList())
    private val miembros = object : RepositorioMiembros {
        override fun observar() = ms
        override suspend fun todos() = ms.value
        override suspend fun insertar(miembro: Miembro) { ms.value += miembro }
        override suspend fun actualizar(miembro: Miembro) {}
        override suspend fun retirar(id: String, en: Instant, hoy: LocalDate) {}
    }
    private val meds = MutableStateFlow<List<Medicamento>>(emptyList())
    private val botiquin = object : RepositorioBotiquin {
        override fun observarMedicamentos() = meds
        override fun observarEnvases() = MutableStateFlow(emptyList<Envase>())
        override suspend fun medicamentos() = meds.value
        override suspend fun envasesDe(medicamentoId: String) = emptyList<Envase>()
        override suspend fun insertarMedicamento(medicamento: Medicamento) { meds.value += medicamento }
        override suspend fun actualizarMedicamento(medicamento: Medicamento) {}
        override suspend fun retirarMedicamento(id: String, en: Instant, hoy: LocalDate) {}
        override suspend fun reactivarMedicamento(id: String) {}
        override suspend fun borrarMedicamento(id: String) {}
        override suspend fun insertarEnvase(envase: Envase) {}
        override suspend fun actualizarEnvase(envase: Envase) {}
    }
    private val ts = MutableStateFlow<List<Tratamiento>>(emptyList())
    private val repo = object : RepositorioTratamientos {
        override fun observar() = ts
        override suspend fun todos() = ts.value
        override suspend fun insertar(tratamiento: Tratamiento) { ts.value += tratamiento }
        private fun cambiar(id: String, f: (Tratamiento) -> Tratamiento) { ts.value = ts.value.map { if (it.id == id) f(it) else it } }
        override suspend fun actualizarDescriptivos(id: String, motivo: String?, observaciones: String?, conAlarma: Boolean) =
            cambiar(id) { it.copy(motivo = motivo, observaciones = observaciones, conAlarma = conAlarma) }
        override suspend fun cambiarFin(id: String, fin: LocalDate?, borrarDesde: Instant?) = cambiar(id) { it.copy(fin = fin) }
        override suspend fun cambiarPauta(id: String, pauta: Pauta, desde: Instant, omitirAtrasadas: Boolean) = cambiar(id) { it.copy(pauta = pauta, programada = null) }
        override suspend fun programarPauta(id: String, programada: PautaProgramada) = cambiar(id) { it.copy(programada = programada) }
        override suspend fun cancelarProgramada(id: String) = cambiar(id) { it.copy(programada = null) }
        override suspend fun promoverProgramada(id: String) = cambiar(id) { it.copy(pauta = it.programada!!.pauta, programada = null) }
        override suspend fun finalizar(id: String, en: Instant) = cambiar(id) { it.copy(finalizadoEn = en) }
        override suspend fun eliminar(id: String) { ts.value = ts.value.filterNot { it.id == id && !it.aDemanda } }
        override suspend fun suspender(id: String, suspension: Suspension) = cambiar(id) { it.copy(suspensiones = it.suspensiones + suspension) }
        override suspend fun cancelarSuspension(id: String, suspensionId: String) =
            cambiar(id) { t -> t.copy(suspensiones = t.suspensiones.filterNot { it.id == suspensionId }) }
        override suspend fun reanudar(id: String, suspensionId: String, en: Instant, primeraToma: Instant?) =
            cambiar(id) { t -> t.copy(suspensiones = t.suspensiones.map { if (it.id == suspensionId) it.copy(reanudadaEn = en, primeraToma = primeraToma) else it }) }
    }
    private val vacios = object : TratamientosDeMiembros, TratamientosDeMedicamentos {
        override fun observarActivos() = flowOf(emptyMap<String, List<TratamientoActivo>>())
        override suspend fun activosDe(miembroId: String) = emptyList<TratamientoActivo>()
        override fun observarActivosPorMedicamento() = flowOf(emptyMap<String, List<TratamientoActivo>>())
        override suspend fun activosDelMedicamento(medicamentoId: String) = emptyList<TratamientoActivo>()
        override suspend fun loUsaAlgunTratamiento(medicamentoId: String) = false
    }
    private var n = 0
    private val ids = { "id${++n}" }
    private val gestion = GestionTratamientos(repo, miembros, botiquin, ids, reloj)

    @BeforeTest
    fun preparar() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        ConfiguracionInicial(grupo, ids).completar("Familia", "Ana")
        GestionBotiquin(botiquin, grupo, vacios, ids, reloj).crear(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first!!)
    }

    @AfterTest
    fun limpiar() = Dispatchers.resetMain()

    private fun nuevo(modalidad: Modalidad): FormularioTratamientoViewModel {
        val vm = FormularioTratamientoViewModel(gestion, GestionMiembros(miembros, grupo, vacios, ids, reloj), GestionBotiquin(botiquin, grupo, vacios, ids, reloj), reloj, null)
        vm.editar { it.copy(miembroId = ms.value.single().id, medicamentoId = meds.value.single().id) }
        vm.abrirEditor()
        vm.editarPauta { it.copy(modalidad = modalidad) }
        vm.aceptarPauta()
        return vm
    }

    @Test
    fun segundoTratamientoConElMismoMedicamentoMuestraElAviso() = runTest {
        val primero = nuevo(Modalidad.Diaria)
        primero.guardar()
        assertTrue(primero.estado.value.creado, "errores: ${primero.estado.value.errores}")
        val segundo = nuevo(Modalidad.Intervalo)
        assertNotNull(segundo.estado.value.pauta, "errores del editor: ${segundo.estado.value.editor?.errores}")
        segundo.guardar()
        assertEquals(emptyList(), segundo.estado.value.errores)
        assertNotNull(segundo.estado.value.aviso)
        segundo.crear()
        assertEquals(2, ts.value.size)
    }

    private fun modificar(): FormularioTratamientoViewModel = FormularioTratamientoViewModel(
        gestion, GestionMiembros(miembros, grupo, vacios, ids, reloj), GestionBotiquin(botiquin, grupo, vacios, ids, reloj), reloj, null, ts.value.single().id,
    )

    @Test
    fun modificarCargaElTratamientoYNoPreguntaDesdeCuandoSiLaPautaNoCambia() = runTest {
        nuevo(Modalidad.Intervalo).guardar()
        val vm = modificar()
        assertTrue(vm.estado.value.edicion)
        // Abrir el editor y aceptar sin tocar nada no cuenta como cambio de pauta (D-061).
        vm.abrirEditor()
        vm.aceptarPauta()
        assertFalse(vm.estado.value.pautaCambiada)
        vm.editar { it.copy(motivo = "Dolor", fin = LocalDate(2026, 12, 1)) }
        vm.guardar()
        assertTrue(vm.estado.value.creado, "errores: ${vm.estado.value.errores}")
        assertEquals("Dolor", ts.value.single().motivo)
        assertEquals(LocalDate(2026, 12, 1), ts.value.single().fin)
    }

    @Test
    fun cambioDePautaProgramadoParaUnDiaPosterior() = runTest {
        nuevo(Modalidad.Diaria).guardar()
        val vm = modificar()
        vm.abrirEditor()
        vm.editarPauta { it.copy(horarios = it.horarios.map { h -> h.copy(dosis = "2") }) }
        vm.aceptarPauta()
        assertTrue(vm.estado.value.pautaCambiada)
        vm.editar { it.copy(desdeDia = vm.estado.value.inicio) }
        vm.guardar()
        assertEquals(listOf(ErrorValidacion.FechaCambioNoPosterior), vm.estado.value.errores)
        vm.editar { it.copy(desdeDia = LocalDate(2026, 12, 1)) }
        vm.guardar()
        assertTrue(vm.estado.value.creado, "errores: ${vm.estado.value.errores}")
        assertNotNull(ts.value.single().programada)
    }
}
