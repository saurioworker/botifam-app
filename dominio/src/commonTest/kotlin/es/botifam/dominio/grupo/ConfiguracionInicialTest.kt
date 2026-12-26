package es.botifam.dominio.grupo

import es.botifam.dominio.comun.ErrorValidacion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class ConfiguracionInicialTest {
    private val repo = RepositorioGrupoEnMemoria()
    private var n = 0
    private val caso = ConfiguracionInicial(repo) { "id-${++n}" }

    @Test
    fun primeraEjecucionSinGrupo() = runTest {
        assertFalse(caso.estaConfigurada())
    }

    @Test
    fun grupoDeUsoIndividualConUnMiembro() = runTest {
        val r = assertIs<ConfiguracionInicial.Resultado.Completada>(caso.completar("Mi casa", "Ana"))
        assertEquals("Ana", r.miembro.nombre.texto)
        assertEquals(r.grupo.id, r.miembro.grupoId)
        assertEquals(listOf(r.miembro), repo.miembros)
        assertTrue(caso.estaConfigurada())
    }

    @Test
    fun franjaYEscaladoDesactivadosYValoresPorDefecto() = runTest {
        val r = assertIs<ConfiguracionInicial.Resultado.Completada>(caso.completar("Familia", "Ana"))
        assertFalse(r.miembro.franja.activa) // la franja es de cada miembro (D-146)
        assertFalse(r.grupo.escalado.activo)
        assertEquals(15, r.grupo.escalado.minutos)
        assertEquals(30, r.grupo.antelacionCaducidad.dias)
    }

    @Test
    fun sinMiembroSeRechazaYNoSeCreaNada() = runTest {
        val r = assertIs<ConfiguracionInicial.Resultado.Rechazada>(caso.completar("Familia", "  "))
        assertNull(r.errorGrupo)
        assertEquals(ErrorValidacion.NombreVacio, r.errorMiembro)
        assertNull(repo.grupo.value)
    }

    @Test
    fun sinNombreDeGrupoSeRechaza() = runTest {
        val r = assertIs<ConfiguracionInicial.Resultado.Rechazada>(caso.completar("", "Ana"))
        assertEquals(ErrorValidacion.NombreVacio, r.errorGrupo)
        assertNull(repo.grupo.value)
    }

    @Test
    fun unaInstalacionConfiguradaNoRepiteElProceso() = runTest {
        caso.completar("Familia", "Ana")
        assertEquals(ConfiguracionInicial.Resultado.YaConfigurada, caso.completar("Otra", "Luis"))
        assertEquals(1, repo.miembros.size)
    }
}
