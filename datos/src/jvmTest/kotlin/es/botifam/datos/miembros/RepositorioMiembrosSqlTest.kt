package es.botifam.datos.miembros

import es.botifam.datos.baseDatosEnMemoria
import es.botifam.datos.grupo.RepositorioGrupoSql
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.grupo.FranjaAlarma
import es.botifam.dominio.miembros.GestionMiembros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

class RepositorioMiembrosSqlTest {
    private val db = baseDatosEnMemoria()
    private val grupo = RepositorioGrupoSql(db, Dispatchers.Unconfined)
    private val repo = RepositorioMiembrosSql(db, Dispatchers.Unconfined)
    private val instante = Instant.parse("2026-11-14T10:00:00Z")
    private val reloj = object : Reloj {
        override fun ahora() = instante
        override fun zona() = TimeZone.of("Europe/Madrid")
    }
    private var n = 0
    private val gestion = GestionMiembros(repo, grupo, es.botifam.datos.SinTratamientosDePrueba, { "id-${++n}" }, reloj)

    @Test
    fun altaRetiradaYReactivacionSeGuardan() = runTest {
        ConfiguracionInicial(grupo) { "id-${++n}" }.completar("Familia", "Ana")
        val luis = assertIs<GestionMiembros.Resultado.Hecho>(gestion.crear("Luis")).miembro
        assertEquals(listOf("Ana", "Luis"), repo.observar().first().map { it.nombre.texto }.sorted())

        gestion.retirar(luis.id)
        assertEquals(instante, repo.todos().first { it.id == luis.id }.retiradoEn)
        assertEquals(instante.toEpochMilliseconds(), db.miembroQueries.todos().executeAsList().first { it.id == luis.id }.retirado_en)

        gestion.reactivar(luis.id)
        assertEquals(null, repo.todos().first { it.id == luis.id }.retiradoEn)
    }

    @Test
    fun renombrarConservaElGrupoYElIdentificador() = runTest {
        ConfiguracionInicial(grupo) { "id-${++n}" }.completar("Familia", "Ana")
        val luis = assertIs<GestionMiembros.Resultado.Hecho>(gestion.crear("Luis")).miembro
        gestion.renombrar(luis.id, "Luis P.")
        val guardado = repo.todos().first { it.id == luis.id }
        assertEquals("Luis P.", guardado.nombre.texto)
        assertEquals(luis.grupoId, guardado.grupoId)
    }

    @Test
    fun laFranjaDeCadaMiembroSeGuardaYSeLee() = runTest {
        ConfiguracionInicial(grupo) { "id-${++n}" }.completar("Familia", "Ana")
        val luis = assertIs<GestionMiembros.Resultado.Hecho>(gestion.crear("Luis")).miembro
        assertNull(gestion.cambiarFranja(luis.id, true, LocalTime(22, 30), LocalTime(6, 45)))
        val guardado = repo.todos().first { it.id == luis.id }.franja
        assertTrue(guardado.activa)
        assertEquals(LocalTime(22, 30), guardado.inicio)
        assertEquals(LocalTime(6, 45), guardado.fin)
        assertEquals("22:30", db.miembroQueries.todos().executeAsList().first { it.id == luis.id }.franja_inicio)
        assertEquals(FranjaAlarma.PROPUESTA, repo.todos().first { it.id != luis.id }.franja)
    }
}
