package es.botifam.datos.botiquin

import es.botifam.datos.SinTratamientosDePrueba
import es.botifam.datos.baseDatosEnMemoria
import es.botifam.datos.grupo.RepositorioGrupoSql
import es.botifam.datos.miembros.RepositorioMiembrosSql
import es.botifam.datos.tomas.RepositorioTomasSql
import es.botifam.datos.tratamientos.RepositorioTratamientosSql
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import es.botifam.dominio.tratamientos.TratamientosVinculados
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/**
 * Tests de reglas del borrado definitivo de un medicamento retirado (BR-019a, D-187(3)) con la base de datos y el
 * criterio real (`TratamientosVinculados`): escenarios de F003 y los de F009 «Eliminación» sobre el botiquín.
 */
class RepositorioBotiquinSqlReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, 14, hh, mm).toInstant(madrid)
    private val db = baseDatosEnMemoria()
    private val io = Dispatchers.Unconfined
    private val reloj = object : Reloj {
        override fun ahora() = en(10)
        override fun zona() = madrid
    }
    private var n = 0
    private val ids = { "id-${++n}" }
    private val grupo = RepositorioGrupoSql(db, io)
    private val miembros = RepositorioMiembrosSql(db, io)
    private val botiquin = RepositorioBotiquinSql(db, io)
    private val tratamientos = RepositorioTratamientosSql(db, io, ids)
    private val tomas = RepositorioTomasSql(db, io)
    private val gestionTomas = GestionTomas(tomas, tratamientos, botiquin, ids, reloj)
    private val gestion = GestionBotiquin(botiquin, grupo, TratamientosVinculados(tratamientos, miembros, botiquin, reloj, tomas), ids, reloj)
    private lateinit var eva: String
    private lateinit var luis: String
    private lateinit var ibu: Medicamento

    @BeforeTest
    fun preparar() = runTest {
        ConfiguracionInicial(grupo, ids).completar("Familia", "Eva")
        eva = miembros.todos().single().id
        luis = assertIs<GestionMiembros.Resultado.Hecho>(GestionMiembros(miembros, grupo, SinTratamientosDePrueba, ids, reloj).crear("Luis")).miembro.id
        ibu = assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(
            gestion.crear(assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first)),
        ).valor
        gestion.anadirEnvase(ibu.id, "20", null)
    }

    /** Tratamiento de Ibuprofeno a las 21:00 desde hoy, sin tomas resueltas; al retirar el medicamento queda finalizado. */
    private suspend fun tratamiento(miembro: String): Tratamiento = assertIs<GestionTratamientos.Resultado.Creado>(
        GestionTratamientos(tratamientos, miembros, botiquin, ids, reloj).crear(
            GestionTratamientos.Borrador(miembro, ibu.id, LocalDate(2026, 11, 14), null, Pauta.HorariosDiarios(listOf(Horario(LocalTime(21, 0), Cantidad(1000))))),
        ),
    ).tratamiento

    private suspend fun noPautada(miembro: String) =
        assertEquals(GestionTomas.Resultado.Hecho, gestionTomas.registrarNoPautada(miembro, ibu.id, Cantidad(1000), en(9), null))

    /**
     * También D-187(3), D-188(1). Escenario «Borrar un medicamento que ningún tratamiento usa» de F003: su «a demanda»
     * se quedó sin registros al limpiar el historial; se ofrece el borrado y al confirmar deja de existir con él.
     */
    @Test
    fun br019a_unRetiradoCuyoADemandaNoTieneRegistrosSePuedeBorrar() = runTest {
        noPautada(eva)
        gestionTomas.eliminarDelHistorial(tomas.todas().map { it.id })
        gestion.retirar(ibu.id)
        assertTrue(gestion.puedeBorrarse(ibu.id))
        assertIs<GestionBotiquin.Resultado.Hecho<Unit>>(gestion.borrar(ibu.id))
        assertTrue(botiquin.medicamentos().isEmpty())
        assertTrue(tratamientos.todos().isEmpty())
    }

    /** También D-187(3). Escenario «Borrado no disponible» de F003: lo usa un tratamiento finalizado (por la retirada). */
    @Test
    fun br019a_unRetiradoQueUsaUnTratamientoFinalizadoNoSePuedeBorrar() = runTest {
        tratamiento(eva)
        gestion.retirar(ibu.id)
        assertFalse(gestion.puedeBorrarse(ibu.id))
    }

    /** También D-187(3). Escenario «Borrado no disponible por tomas no pautadas» de F003. */
    @Test
    fun br019a_unRetiradoConTomasNoPautadasNoSePuedeBorrar() = runTest {
        noPautada(eva)
        gestion.retirar(ibu.id)
        assertFalse(gestion.puedeBorrarse(ibu.id))
    }

    /** También BR-027a, D-186, D-187(3). Escenario «El medicamento pasa a poder borrarse» de F009. */
    @Test
    fun f009_trasEliminarElUnicoTratamientoQueLoUsabaElMedicamentoPuedeBorrarse() = runTest {
        val t = tratamiento(eva)
        gestion.retirar(ibu.id)
        assertTrue(gestionTomas.eliminarTratamiento(t.id))
        assertTrue(gestion.puedeBorrarse(ibu.id))
    }

    /** También BR-019a, D-187(3). Escenario «El medicamento sigue usado por otro tratamiento» de F009. */
    @Test
    fun f009_trasEliminarUnoElMedicamentoSigueUsadoPorElTratamientoDeOtroMiembro() = runTest {
        val deEva = tratamiento(eva)
        tratamiento(luis)
        gestion.retirar(ibu.id)
        assertTrue(gestionTomas.eliminarTratamiento(deEva.id))
        assertFalse(gestion.puedeBorrarse(ibu.id))
    }

    /** También BR-019a, BR-027a, D-187(3). Escenario «El medicamento sigue usado por tomas no pautadas» de F009. */
    @Test
    fun f009_trasEliminarElTratamientoElMedicamentoSigueUsadoPorTomasNoPautadas() = runTest {
        val t = tratamiento(eva)
        noPautada(eva)
        gestion.retirar(ibu.id)
        assertTrue(gestionTomas.eliminarTratamiento(t.id))
        assertFalse(gestion.puedeBorrarse(ibu.id))
    }
}
