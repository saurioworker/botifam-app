package es.botifam.dominio.grupo

import es.botifam.dominio.comun.ErrorValidacion
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalTime

class AjustesGrupoTest {
    private val repo = RepositorioGrupoEnMemoria()
    private val ajustes = AjustesGrupo(repo)

    @BeforeTest
    fun configurar() = runTest {
        ConfiguracionInicial(repo) { "id" }.completar("Familia", "Ana")
    }

    @Test
    fun unValorInvalidoNoSeGuarda() = runTest {
        assertEquals(ErrorValidacion.EscaladoFueraDeLimites, ajustes.cambiarEscalado(true, 2))
        assertEquals(Escalado.POR_DEFECTO, repo.grupo.value!!.escalado)
        assertEquals(ErrorValidacion.AntelacionFueraDeLimites, ajustes.cambiarAntelacionCaducidad(181))
        assertEquals(30, repo.grupo.value!!.antelacionCaducidad.dias)
    }

    @Test
    fun cambiarElNombreQuitaEspacios() = runTest {
        assertNull(ajustes.cambiarNombre("  Casa  "))
        assertEquals("Casa", repo.grupo.value!!.nombre.texto)
        assertEquals(ErrorValidacion.NombreVacio, ajustes.cambiarNombre(" "))
        assertEquals("Casa", repo.grupo.value!!.nombre.texto)
    }
}
