package es.botifam.dominio.miembros

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.grupo.RepositorioGrupoEnMemoria
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class GestionMiembrosTest {
    private val grupo = RepositorioGrupoEnMemoria()
    private val miembros = RepositorioMiembrosEnMemoria()
    private val tratamientos = TratamientosFalsos()
    private val reloj = RelojFijo()
    private var n = 0
    private val gestion = GestionMiembros(miembros, grupo, tratamientos, { "m${++n}" }, reloj)

    private suspend fun conAna(): Miembro {
        val r = assertIs<ConfiguracionInicial.Resultado.Completada>(ConfiguracionInicial(grupo) { "g" }.completar("Familia", "Ana"))
        miembros.insertar(r.miembro)
        return r.miembro
    }

    private suspend fun crear(nombre: String) = assertIs<GestionMiembros.Resultado.Hecho>(gestion.crear(nombre)).miembro

    @Test
    fun anadirMiembroAlGrupo() = runTest {
        conAna()
        val luis = crear("Luis")
        assertEquals("g", luis.grupoId)
        assertEquals(listOf("Ana", "Luis"), miembros.todos().map { it.nombre.texto })
    }

    @Test
    fun aliasVacioSeRechaza() = runTest {
        conAna()
        assertEquals(GestionMiembros.Resultado.Rechazado(ErrorValidacion.NombreVacio), gestion.crear("  "))
    }

    @Test
    fun nombreRepetidoSinDistinguirMayusculasNiAcentos() = runTest {
        conAna()
        crear("Luis")
        assertEquals(GestionMiembros.Resultado.Rechazado(ErrorValidacion.NombreEnUso), gestion.crear("luis"))
        assertEquals(GestionMiembros.Resultado.Rechazado(ErrorValidacion.NombreEnUso), gestion.crear("ÁNA"))
    }

    @Test
    fun editarConservaElIdentificador() = runTest {
        conAna()
        val luis = crear("Luis")
        val r = assertIs<GestionMiembros.Resultado.Hecho>(gestion.renombrar(luis.id, "Luis P."))
        assertEquals(luis.id, r.miembro.id)
        assertEquals("Luis P.", miembros.todos().first { it.id == luis.id }.nombre.texto)
    }

    @Test
    fun renombrarAlMismoNombreConOtraGrafiaSePermite() = runTest {
        conAna()
        val luis = crear("Luis")
        assertIs<GestionMiembros.Resultado.Hecho>(gestion.renombrar(luis.id, "LUIS"))
    }

    @Test
    fun noSeRetiraElUltimoMiembro() = runTest {
        val ana = conAna()
        assertFalse(gestion.puedeRetirar(ana.id))
        assertEquals(GestionMiembros.Resultado.UltimoMiembro, gestion.retirar(ana.id))
        assertNull(miembros.todos().single().retiradoEn)
    }

    @Test
    fun retirarGuardaLaFechaYNoCuentaComoActivo() = runTest {
        val ana = conAna()
        crear("Luis")
        assertTrue(gestion.puedeRetirar(ana.id))
        assertIs<GestionMiembros.Resultado.Hecho>(gestion.retirar(ana.id))
        assertEquals(reloj.instante, miembros.todos().first { it.id == ana.id }.retiradoEn)
    }

    @Test
    fun retirarDelegaEnElRepositorioConLaFechaDeHoy() = runTest {
        conAna()
        val luis = crear("Luis")
        gestion.retirar(luis.id)
        // La finalización de sus tratamientos ocurre en la misma transacción (D-110); se prueba en datos.
        assertEquals(listOf(luis.id to kotlinx.datetime.LocalDate(2026, 11, 14)), miembros.retiradosCon)
        assertNotNull(miembros.todos().first { it.id == luis.id }.retiradoEn)
    }

    @Test
    fun reactivarVuelveALaGestionOrdinaria() = runTest {
        conAna()
        val luis = crear("Luis")
        gestion.retirar(luis.id)
        assertIs<GestionMiembros.Resultado.Hecho>(gestion.reactivar(luis.id))
        assertNull(miembros.todos().first { it.id == luis.id }.retiradoEn)
    }

    @Test
    fun noSeReactivaSiSuNombreEstaEnUso() = runTest {
        conAna()
        val luis = crear("Luis")
        gestion.retirar(luis.id)
        crear("luis")
        assertEquals(GestionMiembros.Resultado.Rechazado(ErrorValidacion.NombreEnUso), gestion.reactivar(luis.id))
    }

    @Test
    fun unRetiradoNoSeEdita() = runTest {
        conAna()
        val luis = crear("Luis")
        gestion.retirar(luis.id)
        assertEquals(GestionMiembros.Resultado.NoEncontrado, gestion.renombrar(luis.id, "Otro"))
    }

    @Test
    fun cadaMiembroTieneSuFranjaQueSeGuardaAlCambiarla() = runTest {
        val ana = conAna()
        val luis = crear("Luis")
        // D-146: los nuevos empiezan desactivados con 23:00–07:00.
        assertEquals(es.botifam.dominio.grupo.FranjaAlarma.PROPUESTA, luis.franja)
        assertEquals(null, gestion.cambiarFranja(luis.id, true, kotlinx.datetime.LocalTime(22, 0), kotlinx.datetime.LocalTime(8, 0)))
        val guardados = miembros.todos().associateBy { it.id }
        assertTrue(guardados.getValue(luis.id).franja.activa)
        assertEquals(kotlinx.datetime.LocalTime(22, 0), guardados.getValue(luis.id).franja.inicio)
        assertFalse(guardados.getValue(ana.id).franja.activa)
        // Una franja sin duración se rechaza y no se guarda.
        assertEquals(
            es.botifam.dominio.comun.ErrorValidacion.FranjaSinDuracion,
            gestion.cambiarFranja(ana.id, true, kotlinx.datetime.LocalTime(8, 0), kotlinx.datetime.LocalTime(8, 0)),
        )
        assertFalse(miembros.todos().single { it.id == ana.id }.franja.activa)
    }
}
