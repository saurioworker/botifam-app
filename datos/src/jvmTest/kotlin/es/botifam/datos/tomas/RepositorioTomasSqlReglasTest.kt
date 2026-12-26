package es.botifam.datos.tomas

import es.botifam.datos.SinTratamientosDePrueba
import es.botifam.datos.baseDatosEnMemoria
import es.botifam.datos.botiquin.RepositorioBotiquinSql
import es.botifam.datos.grupo.RepositorioGrupoSql
import es.botifam.datos.miembros.RepositorioMiembrosSql
import es.botifam.datos.tratamientos.RepositorioTratamientosSql
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toInstant

/**
 * Tests de reglas de la persistencia de una toma pospuesta (D-160, BR-046b): cambio de hora y marca que deja al
 * borrarse por cualquier vía (disparador `toma_pospuesta_borrada`).
 */
class RepositorioTomasSqlReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val db = baseDatosEnMemoria()
    private val io = Dispatchers.Unconfined
    private val reloj = object : Reloj {
        override fun ahora() = en(14, 8)
        override fun zona() = madrid
    }
    private var n = 0
    private val ids = { "id-${++n}" }
    private val grupo = RepositorioGrupoSql(db, io)
    private val miembros = RepositorioMiembrosSql(db, io)
    private val botiquin = RepositorioBotiquinSql(db, io)
    private val tratamientos = RepositorioTratamientosSql(db, io, ids)
    private val repo = RepositorioTomasSql(db, io)
    private val gestion = GestionTomas(repo, tratamientos, botiquin, ids, reloj)
    private lateinit var a: Toma

    @BeforeTest
    fun preparar() = runTest {
        ConfiguracionInicial(grupo, ids).completar("Familia", "Ana")
        val gb = GestionBotiquin(botiquin, grupo, SinTratamientosDePrueba, ids, reloj)
        val ibu = assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(
            gb.crear(assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first)),
        ).valor
        GestionTratamientos(tratamientos, miembros, botiquin, ids, reloj).crear(
            GestionTratamientos.Borrador(
                miembros.todos().single().id, ibu.id, LocalDate(2026, 11, 14), null,
                Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad(1000)), Horario(LocalTime(21, 0), Cantidad(1000)))),
            ),
        )
        gestion.actualizarVentana()
        a = repo.todas().single { it.previsto == en(14, 9) }
    }

    /** Pospone directamente con la consulta, sin pasar por `RepositorioTomasSql.cambiarPrevisto`. */
    private fun posponerConConsulta(toma: Toma, a: Instant) =
        db.tomaQueries.cambiarPrevisto(a.toEpochMilliseconds(), toma.previsto.toEpochMilliseconds(), toma.id)

    /** D-160: posponer guarda la nueva hora y la hora de la pauta como marca. */
    @Test
    fun br046b_cambiarPrevistoGuardaLaNuevaHoraYLaDeLaPauta() = runTest {
        repo.cambiarPrevisto(a.id, en(14, 11), en(14, 9))
        val pospuesta = repo.todas().single { it.id == a.id }
        assertEquals(en(14, 11), pospuesta.previsto)
        assertEquals(en(14, 9), pospuesta.previstoPauta)
    }

    /** BR-046b: solo se pospone una toma pendiente; una resuelta no cambia. */
    @Test
    fun br046b_cambiarPrevistoNoCambiaUnaTomaResuelta() = runTest {
        gestion.realizar(a.id, en(14, 8), null)
        val realizada = repo.todas().single { it.id == a.id }
        repo.cambiarPrevisto(a.id, en(14, 11), en(14, 9))
        assertEquals(realizada, repo.todas().single { it.id == a.id })
        assertEquals(EstadoToma.Realizada, realizada.estado)
    }

    /** F007: eliminar una toma pospuesta deja la marca en la hora de la pauta para que no se regenere. También BR-087, D-151. */
    @Test
    fun br087_eliminarUnaTomaPospuestaDejaLaMarcaEnLaHoraDeLaPauta() = runTest {
        posponerConConsulta(a, en(14, 11))
        repo.eliminar(listOf(a.id), emptySet())
        assertTrue((a.tratamientoId to en(14, 9)) in repo.marcasEliminadas())
    }

    /** D-160: borrar una pendiente pospuesta por cualquier vía (aquí, el borrado de pendientes) deja la marca. También BR-036c. */
    @Test
    fun br046b_borrarUnaPendientePospuestaDejaLaMarcaEnLaHoraDeLaPauta() = runTest {
        posponerConConsulta(a, en(14, 11))
        repo.borrarPendientes(listOf(a.id))
        assertEquals(listOf(a.tratamientoId to en(14, 9)), repo.marcasEliminadas())
    }

    /** D-160: la gestión de tomas, al eliminar la pospuesta, tampoco la regenera en la hora de la pauta. También BR-087. */
    @Test
    fun br087_unaTomaPospuestaEliminadaNoReapareceEnLaHoraDeLaPauta() = runTest {
        posponerConConsulta(a, en(14, 11))
        gestion.eliminar(a.id)
        gestion.actualizarVentana()
        assertTrue(repo.todas().none { it.previsto == en(14, 9) })
    }
}
