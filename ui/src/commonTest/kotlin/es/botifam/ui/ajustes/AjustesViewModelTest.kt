package es.botifam.ui.ajustes

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.grupo.AjustesGrupo
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.grupo.Grupo
import es.botifam.dominio.grupo.RepositorioGrupo
import es.botifam.dominio.miembros.Miembro
import es.botifam.ui.permisos.EstadoPermisos
import es.botifam.ui.permisos.Permiso
import es.botifam.ui.permisos.Permisos
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class AjustesViewModelTest {
    private class Repo : RepositorioGrupo {
        val grupo = MutableStateFlow<Grupo?>(null)
        override suspend fun obtener() = grupo.value
        override fun observar() = grupo
        override suspend fun crearConPrimerMiembro(grupo: Grupo, miembro: Miembro) { this.grupo.value = grupo }
        override suspend fun actualizar(grupo: Grupo) { this.grupo.value = grupo }
    }

    private object SinPermisos : Permisos {
        override fun estado() = EstadoPermisos(notificaciones = true, alarmasExactas = true, pantallaCompleta = true)
        override fun solicitarIniciales(alTerminar: () -> Unit) = alTerminar()
        override fun abrirAjustes(permiso: Permiso) = Unit
    }

    private val repo = Repo()
    private lateinit var vm: AjustesViewModel

    @BeforeTest
    fun preparar() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        ConfiguracionInicial(repo) { "id" }.completar("Familia", "Ana")
        vm = AjustesViewModel(AjustesGrupo(repo), SinPermisos)
    }

    @AfterTest
    fun limpiar() = Dispatchers.resetMain()

    @Test
    fun escribirNoGuardaLosValoresIntermedios() {
        vm.editarDiasAntelacion("1")
        vm.editarDiasAntelacion("18")
        vm.editarDiasAntelacion("181")
        assertEquals(30, repo.grupo.value!!.antelacionCaducidad.dias)
        assertEquals(ErrorValidacion.AntelacionFueraDeLimites, vm.estado.value.errorAntelacion)
    }

    @Test
    fun confirmarUnValorInvalidoNoGuardaYRestauraElCampo() {
        vm.editarDiasAntelacion("181")
        vm.confirmarDiasAntelacion()
        assertEquals(30, repo.grupo.value!!.antelacionCaducidad.dias)
        assertEquals("30", vm.estado.value.diasAntelacion)
        assertNull(vm.estado.value.errorAntelacion)
    }

    @Test
    fun confirmarUnValorValidoLoGuarda() {
        vm.editarMinutosEscalado("20")
        vm.confirmarMinutosEscalado()
        assertEquals(20, repo.grupo.value!!.escalado.minutos)
        vm.editarNombre("  Casa  ")
        vm.confirmarNombre()
        assertEquals("Casa", repo.grupo.value!!.nombre.texto)
    }

    @Test
    fun escaladoFueraDeLimitesNoSeGuarda() {
        vm.editarMinutosEscalado("2")
        assertEquals(ErrorValidacion.EscaladoFueraDeLimites, vm.estado.value.errorEscalado)
        vm.confirmarMinutosEscalado()
        assertEquals(15, repo.grupo.value!!.escalado.minutos)
        assertEquals("15", vm.estado.value.minutosEscalado)
    }
}
