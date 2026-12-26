package es.botifam.datos.grupo

import es.botifam.datos.baseDatosEnMemoria
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.valorValido
import es.botifam.dominio.grupo.AjustesGrupo
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.grupo.FranjaAlarma
import es.botifam.dominio.grupo.Grupo
import es.botifam.dominio.miembros.Miembro
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class RepositorioGrupoSqlTest {
    private val db = baseDatosEnMemoria()
    private val repo = RepositorioGrupoSql(db, Dispatchers.Unconfined)
    private var n = 0
    private val configuracion = ConfiguracionInicial(repo) { "id-${++n}" }

    @Test
    fun sinGrupoAlEmpezar() = runTest {
        assertNull(repo.obtener())
    }

    @Test
    fun creaGrupoYPrimerMiembroYLosLee() = runTest {
        val r = assertIs<ConfiguracionInicial.Resultado.Completada>(configuracion.completar("Familia García", "Ana"))
        assertEquals(r.grupo, repo.obtener())
        assertEquals(listOf("Ana"), db.miembroQueries.todos().executeAsList().map { it.nombre })
        assertEquals(r.grupo, repo.observar().first())
    }

    @Test
    fun laConfiguracionNoSeRepite() = runTest {
        configuracion.completar("Familia", "Ana")
        assertEquals(ConfiguracionInicial.Resultado.YaConfigurada, configuracion.completar("Otra", "Luis"))
        assertEquals(1, db.miembroQueries.todos().executeAsList().size)
    }

    @Test
    fun losAjustesSeGuardanYSeLeen() = runTest {
        configuracion.completar("Familia", "Ana")
        val ajustes = AjustesGrupo(repo)
        ajustes.cambiarEscalado(true, 20)
        ajustes.cambiarAntelacionCaducidad(60)
        val g = repo.obtener()!!
        assertTrue(g.escalado.activo)
        assertEquals(20, g.escalado.minutos)
        assertEquals(60, g.antelacionCaducidad.dias)
    }

    @Test
    fun siFallaElMiembroNoQuedaElGrupo() = runTest {
        val grupo = Grupo(id = "g", nombre = Nombre.crear("Familia").valorValido())
        val miembroHuerfano = Miembro(id = "m", grupoId = "otro", nombre = Nombre.crear("Ana").valorValido())
        assertFailsWith<Exception> { repo.crearConPrimerMiembro(grupo, miembroHuerfano) }
        assertNull(repo.obtener())
    }

    @Test
    fun elPrimerMiembroEmpiezaConLaFranjaPropuesta() = runTest {
        configuracion.completar("Familia", "Ana")
        val fila = db.miembroQueries.todos().executeAsOne()
        assertEquals(0L, fila.franja_activa)
        assertEquals(FranjaAlarma.PROPUESTA.inicio.aTexto(), fila.franja_inicio)
        assertEquals(FranjaAlarma.PROPUESTA.fin.aTexto(), fila.franja_fin)
    }
}
