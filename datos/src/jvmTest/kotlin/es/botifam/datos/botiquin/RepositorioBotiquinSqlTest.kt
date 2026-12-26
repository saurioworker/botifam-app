package es.botifam.datos.botiquin

import es.botifam.datos.baseDatosEnMemoria
import es.botifam.datos.grupo.RepositorioGrupoSql
import es.botifam.datos.SinTratamientosDePrueba
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.ConfiguracionInicial
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth

class RepositorioBotiquinSqlTest {
    private val db = baseDatosEnMemoria()
    private val grupo = RepositorioGrupoSql(db, Dispatchers.Unconfined)
    private val repo = RepositorioBotiquinSql(db, Dispatchers.Unconfined)
    private val reloj = object : Reloj {
        override fun ahora() = Instant.parse("2026-11-14T10:00:00Z")
        override fun zona() = TimeZone.of("Europe/Madrid")
    }
    private var n = 0
    private val gestion = GestionBotiquin(repo, grupo, SinTratamientosDePrueba, { "id-${++n}" }, reloj)

    private suspend fun ibuprofeno(): Medicamento {
        ConfiguracionInicial(grupo) { "g" }.completar("Familia", "Ana")
        val datos = assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "Con comida", "10,5").first)
        return assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(gestion.crear(datos)).valor
    }

    @Test
    fun medicamentoYEnvasesSeGuardanYSeLeen() = runTest {
        val ibu = ibuprofeno()
        assertEquals(listOf(ibu), repo.observarMedicamentos().first())
        assertEquals(Cantidad(10_500), repo.medicamentos().single().datos.umbral)
        gestion.anadirEnvase(ibu.id, "120,5", YearMonth(2027, 3))
        val envase = repo.envasesDe(ibu.id).single()
        assertEquals(Cantidad(120_500), envase.cantidad)
        assertEquals(YearMonth(2027, 3), envase.caducidad)
        assertEquals("2027-03", db.envaseQueries.todos().executeAsOne().caducidad)
    }

    @Test
    fun retirarRetiraLosEnvasesEnLaMismaOperacion() = runTest {
        val ibu = ibuprofeno()
        gestion.anadirEnvase(ibu.id, "5", YearMonth(2027, 1))
        gestion.anadirEnvase(ibu.id, "0", null)
        gestion.retirar(ibu.id)
        assertNotNull(repo.medicamentos().single().retiradoEn)
        assertTrue(repo.envasesDe(ibu.id).all { it.retiradoEn != null })
        gestion.reactivar(ibu.id)
        assertNull(repo.medicamentos().single().retiradoEn)
        assertTrue(repo.envasesDe(ibu.id).all { it.retiradoEn != null })
    }

    @Test
    fun borrarEliminaElMedicamentoYSusEnvases() = runTest {
        val ibu = ibuprofeno()
        gestion.anadirEnvase(ibu.id, "5", YearMonth(2027, 1))
        gestion.retirar(ibu.id)
        gestion.borrar(ibu.id)
        assertTrue(repo.medicamentos().isEmpty())
        assertTrue(db.envaseQueries.todos().executeAsList().isEmpty())
    }

    @Test
    fun laBaseDeDatosRechazaUnaCantidadNegativa() = runTest {
        val ibu = ibuprofeno()
        assertFailsWith<Exception> {
            db.envaseQueries.insertar("x", ibu.id, -1, "2027-01", 0, null, null)
        }
    }
}
