package es.botifam.datos.tratamientos

import es.botifam.datos.SinTratamientosDePrueba
import es.botifam.datos.baseDatosEnMemoria
import es.botifam.datos.botiquin.RepositorioBotiquinSql
import es.botifam.datos.grupo.RepositorioGrupoSql
import es.botifam.datos.miembros.RepositorioMiembrosSql
import es.botifam.datos.tomas.RepositorioTomasSql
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
import es.botifam.dominio.tratamientos.PautaProgramada
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
 * Tests de reglas de los cambios de tratamiento con una toma pospuesta (F009, D-160): un cambio de pauta quita las
 * marcas de tomas pospuestas desde su entrada en vigor, y la que se borra deja su marca.
 */
class RepositorioTratamientosSqlReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val db = baseDatosEnMemoria()
    private val io = Dispatchers.Unconfined
    private val reloj = object : Reloj {
        override fun ahora() = en(14, 10)
        override fun zona() = madrid
    }
    private var n = 0
    private val ids = { "id-${++n}" }
    private val grupo = RepositorioGrupoSql(db, io)
    private val miembros = RepositorioMiembrosSql(db, io)
    private val botiquin = RepositorioBotiquinSql(db, io)
    private val repo = RepositorioTratamientosSql(db, io, ids)
    private val tomas = RepositorioTomasSql(db, io)
    private val gestion = GestionTomas(tomas, repo, botiquin, ids, reloj)
    private lateinit var t: Tratamiento
    private val diaria = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad(1000)), Horario(LocalTime(21, 0), Cantidad(1000))))

    @BeforeTest
    fun preparar() = runTest {
        ConfiguracionInicial(grupo, ids).completar("Familia", "Ana")
        val gb = GestionBotiquin(botiquin, grupo, SinTratamientosDePrueba, ids, reloj)
        val ibu = assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(
            gb.crear(assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first)),
        ).valor
        t = assertIs<GestionTratamientos.Resultado.Creado>(
            GestionTratamientos(repo, miembros, botiquin, ids, reloj).crear(
                GestionTratamientos.Borrador(miembros.todos().single().id, ibu.id, LocalDate(2026, 11, 14), null, diaria),
            ),
        ).tratamiento
        gestion.actualizarVentana()
    }

    private suspend fun tomaEn(instante: Instant) = tomas.todas().single { it.previsto == instante }

    /** Pospone con la consulta: la nueva hora y la hora de la pauta como marca. */
    private fun posponer(toma: Toma, a: Instant) =
        db.tomaQueries.cambiarPrevisto(a.toEpochMilliseconds(), toma.previsto.toEpochMilliseconds(), toma.id)

    private val otraPauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(10, 30), Cantidad(1000))))

    /**
     * Escenario «Cambio de pauta con una toma pospuesta» de F007: la pospuesta se borra como las demás pendientes
     * futuras y su hora de la pauta, anterior al cambio, queda como marca. También D-160.
     */
    @Test
    fun f009_cambiarLaPautaBorraLaPospuestaYConservaSuMarcaAnteriorAlCambio() = runTest {
        val nueve = tomaEn(en(14, 9))
        posponer(nueve, en(14, 11))
        repo.cambiarPauta(t.id, otraPauta, en(14, 10), omitirAtrasadas = false)
        assertTrue(tomas.todas().none { it.id == nueve.id })
        assertTrue((t.id to en(14, 9)) in tomas.marcasEliminadas())
    }

    /** F009: un cambio de pauta quita las marcas de tomas pospuestas desde su entrada en vigor, también de una resuelta. También D-160. */
    @Test
    fun f009_cambiarLaPautaQuitaLasMarcasPospuestasDesdeSuEntradaEnVigor() = runTest {
        val veintiuna = tomaEn(en(14, 21))
        posponer(veintiuna, en(14, 22))
        db.tomaQueries.actualizar("Realizada", en(14, 10).toEpochMilliseconds(), 0L, null, veintiuna.id)
        repo.cambiarPauta(t.id, otraPauta, en(14, 10), omitirAtrasadas = false)
        assertNull(tomas.todas().single { it.id == veintiuna.id }.previstoPauta)
    }

    /** F009: un cambio de pauta programado quita las marcas de tomas pospuestas desde su entrada en vigor. También D-160. */
    @Test
    fun f009_programarUnaPautaQuitaLasMarcasPospuestasDesdeSuEntradaEnVigor() = runTest {
        val veintiuna = tomaEn(en(14, 21))
        posponer(veintiuna, en(14, 22))
        db.tomaQueries.actualizar("Realizada", en(14, 10).toEpochMilliseconds(), 0L, null, veintiuna.id)
        repo.programarPauta(t.id, PautaProgramada(otraPauta, en(14, 20)))
        assertNull(tomas.todas().single { it.id == veintiuna.id }.previstoPauta)
    }

    /** F009: una marca de toma pospuesta posterior al cambio de pauta no queda en las marcas de tomas eliminadas. También D-160. */
    @Test
    fun f009_cambiarLaPautaNoDejaMarcaDeUnaPospuestaPosteriorAlCambio() = runTest {
        val veintiuna = tomaEn(en(14, 21))
        posponer(veintiuna, en(14, 22))
        repo.cambiarPauta(t.id, otraPauta, en(14, 10), omitirAtrasadas = false)
        assertEquals(emptyList(), tomas.marcasEliminadas())
    }

    /** F009: suspender borra la pospuesta futura como las demás pendientes y deja su marca. También D-160. */
    @Test
    fun f009_suspenderDejaLaMarcaDeLaPospuestaBorrada() = runTest {
        val nueve = tomaEn(en(14, 9))
        posponer(nueve, en(14, 11))
        repo.suspender(t.id, Suspension("s", en(14, 10)))
        assertTrue(tomas.todas().none { it.id == nueve.id })
        assertTrue((t.id to en(14, 9)) in tomas.marcasEliminadas())
    }

    /** F009: finalizar borra la pospuesta futura como las demás pendientes y deja su marca. También BR-026, D-160. */
    @Test
    fun f009_finalizarDejaLaMarcaDeLaPospuestaBorrada() = runTest {
        val nueve = tomaEn(en(14, 9))
        posponer(nueve, en(14, 11))
        repo.finalizar(t.id, en(14, 10))
        assertTrue(tomas.todas().none { it.id == nueve.id })
        assertTrue((t.id to en(14, 9)) in tomas.marcasEliminadas())
    }
}

/**
 * Tests de reglas de `eliminar` un tratamiento con la base de datos y las claves foráneas activadas (F009
 * «Eliminación»; BR-027a, BR-081, BR-085, D-186): borra todo lo del tratamiento, en orden explícito para que el
 * disparador `toma_pospuesta_borrada` (D-160) no falle, y no toca otros tratamientos ni los envases.
 */
class EliminarTratamientoSqlReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val db = baseDatosEnMemoria()
    private val io = Dispatchers.Unconfined
    private val reloj = object : Reloj {
        override fun ahora() = en(14, 10)
        override fun zona() = madrid
    }
    private var n = 0
    private val ids = { "id-${++n}" }
    private val grupo = RepositorioGrupoSql(db, io)
    private val miembros = RepositorioMiembrosSql(db, io)
    private val botiquin = RepositorioBotiquinSql(db, io)
    private val repo = RepositorioTratamientosSql(db, io, ids)
    private val tomas = RepositorioTomasSql(db, io)
    private val gestion = GestionTomas(tomas, repo, botiquin, ids, reloj)
    private lateinit var a: Tratamiento
    private lateinit var b: Tratamiento
    private lateinit var pospuesta: Toma
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad(1000))

    /**
     * Ana tiene dos tratamientos de Ibuprofeno y tomas no pautadas de él. «a» (08:00, 09:00 y 21:00) tiene una
     * toma pospuesta de las 08:00 a las 09:30 y después realizada (con consumo), la de las 09:00 omitida, una marca
     * de toma eliminada, una suspensión, un cambio de pauta programado con calendario, y se finaliza a las 10:00.
     * «b» (08:30) tiene una toma realizada con consumo.
     */
    @BeforeTest
    fun preparar() = runTest {
        ConfiguracionInicial(grupo, ids).completar("Familia", "Ana")
        val ana = miembros.todos().single().id
        val gb = GestionBotiquin(botiquin, grupo, SinTratamientosDePrueba, ids, reloj)
        val ibu = assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(
            gb.crear(assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first)),
        ).valor
        gb.anadirEnvase(ibu.id, "20", YearMonth(2027, 1))
        val gt = GestionTratamientos(repo, miembros, botiquin, ids, reloj)
        fun crear(vararg horarios: Horario) = GestionTratamientos.Borrador(ana, ibu.id, LocalDate(2026, 11, 14), null, Pauta.HorariosDiarios(horarios.toList()))
        a = assertIs<GestionTratamientos.Resultado.Creado>(gt.crear(crear(h(8), h(9), h(21)))).tratamiento
        b = assertIs<GestionTratamientos.Resultado.Creado>(gt.crear(crear(h(8, 30)))).tratamiento
        gestion.actualizarVentana()

        val ocho = tomas.todas().single { it.tratamientoId == a.id && it.previsto == en(14, 8) }
        db.tomaQueries.cambiarPrevisto(en(14, 9, 30).toEpochMilliseconds(), en(14, 8).toEpochMilliseconds(), ocho.id)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(ocho.id, en(14, 9, 40), null))
        pospuesta = tomas.todas().single { it.id == ocho.id }
        gestion.omitir(tomas.todas().single { it.tratamientoId == a.id && it.previsto == en(14, 9) }.id)
        gestion.eliminar(tomas.todas().single { it.tratamientoId == a.id && it.previsto == en(15, 8) }.id)
        repo.suspender(a.id, Suspension("s-a", en(20, 0), LocalDate(2026, 11, 21)))
        repo.programarPauta(a.id, PautaProgramada(Pauta.Calendario(setOf(LocalDate(2026, 11, 25)), listOf(h(8))), en(22, 0)))
        gestion.realizar(tomas.todas().single { it.tratamientoId == b.id && it.previsto == en(14, 8, 30) }.id, en(14, 9), null)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.registrarNoPautada(ana, ibu.id, Cantidad(1000), en(14, 9, 50), null))
        repo.finalizar(a.id, en(14, 10))

        // Lo que hay que borrar existe antes de eliminar.
        assertTrue(pautasDe(a.id).size == 2 && horariosDe(a.id).isNotEmpty() && fechasDe(a.id).isNotEmpty())
        assertTrue(db.suspensionQueries.todas().executeAsList().any { it.tratamiento_id == a.id })
        assertTrue(consumosDe(a.id).isNotEmpty() && marcasDe(a.id).isNotEmpty())
        assertEquals(setOf(EstadoToma.Realizada, EstadoToma.Omitida), tomas.todas().filter { it.tratamientoId == a.id }.map { it.estado }.toSet())
    }

    private fun pautasDe(id: String) =
        (db.pautaQueries.vigentes().executeAsList() + db.pautaQueries.programadas().executeAsList()).filter { it.tratamiento_id == id }

    private fun horariosDe(id: String): List<Any> {
        val pautas = pautasDe(id).map { it.id }.toSet()
        return db.pautaQueries.horarios().executeAsList().filter { it.pauta_id in pautas }
    }

    private fun fechasDe(id: String): List<Any> {
        val pautas = pautasDe(id).map { it.id }.toSet()
        return db.pautaQueries.fechas().executeAsList().filter { it.pauta_id in pautas }
    }

    private fun tomasDe(id: String) = db.tomaQueries.todas().executeAsList().filter { it.tratamiento_id == id }
    private fun consumosDe(id: String) = tomasDe(id).flatMap { db.tomaQueries.consumosDe(it.id).executeAsList() }
    private fun marcasDe(id: String) = db.tomaBorradaQueries.todas().executeAsList().filter { it.tratamiento_id == id }

    /** Todas las filas de un tratamiento en cada tabla, para comparar antes y después. */
    private fun filasDe(id: String) = listOf(
        db.tratamientoQueries.todos().executeAsList().filter { it.id == id },
        pautasDe(id), horariosDe(id), fechasDe(id),
        db.suspensionQueries.todas().executeAsList().filter { it.tratamiento_id == id },
        tomasDe(id), consumosDe(id), marcasDe(id),
    )

    /** También D-186. Escenario «Eliminar un tratamiento finalizado» de F009: no queda nada del tratamiento en ninguna tabla. */
    @Test
    fun br027a_eliminarBorraElTratamientoSusPautasSuspensionesTomasConsumosYMarcas() = runTest {
        repo.eliminar(a.id)
        assertEquals(List(8) { emptyList<Any>() }, filasDe(a.id))
    }

    /** También D-160. Una toma pospuesta y después resuelta conserva su hora de la pauta: borrarla no deja una marca huérfana ni falla. */
    @Test
    fun br027a_eliminarConUnaTomaPospuestaYaResueltaNoDejaMarca() = runTest {
        assertEquals(en(14, 8), pospuesta.previstoPauta)
        assertEquals(EstadoToma.Realizada, pospuesta.estado)
        repo.eliminar(a.id)
        assertEquals(emptyList(), marcasDe(a.id))
        assertTrue(tomas.todas().none { it.id == pospuesta.id })
    }

    /** También BR-081, D-186. Escenarios «Eliminar un tratamiento finalizado» y «Dos finalizados del mismo medicamento» de F009. */
    @Test
    fun br027a_eliminarNoCambiaOtroTratamientoDelMismoMiembroNiSuHistorial() = runTest {
        repo.finalizar(b.id, en(14, 10))
        val otro = filasDe(b.id)
        repo.eliminar(a.id)
        assertEquals(otro, filasDe(b.id))
    }

    /** También BR-088, D-152. Escenario «Las tomas no pautadas no se ven afectadas» de F009. */
    @Test
    fun f009_eliminarConservaLasTomasNoPautadasDelMismoMedicamento() = runTest {
        val aDemanda = repo.todos().single { it.aDemanda }.id
        val noPautadas = filasDe(aDemanda)
        repo.eliminar(a.id)
        assertEquals(noPautadas, filasDe(aDemanda))
        assertFalse(tomasDe(aDemanda).isEmpty())
    }

    /** También BR-027a, D-186. Escenario «Eliminar un tratamiento finalizado» de F009: las existencias no cambian. */
    @Test
    fun br085_eliminarUnTratamientoNoCambiaLosEnvases() = runTest {
        val envases = db.envaseQueries.todos().executeAsList()
        repo.eliminar(a.id)
        assertEquals(envases, db.envaseQueries.todos().executeAsList())
    }
}
