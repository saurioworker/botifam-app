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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth

class RepositorioTomasSqlTest {
    private val db = baseDatosEnMemoria()
    private val io = Dispatchers.Unconfined
    private val reloj = object : Reloj {
        override fun ahora() = Instant.parse("2026-11-14T10:00:00Z")
        override fun zona() = TimeZone.of("Europe/Madrid")
    }
    private var n = 0
    private val ids = { "id-${++n}" }
    private val grupo = RepositorioGrupoSql(db, io)
    private val miembros = RepositorioMiembrosSql(db, io)
    private val botiquin = RepositorioBotiquinSql(db, io)
    private val tratamientos = RepositorioTratamientosSql(db, io, ids)
    private val repo = RepositorioTomasSql(db, io)
    private val gestion = GestionTomas(repo, tratamientos, botiquin, ids, reloj)
    private lateinit var ibu: Medicamento

    @BeforeTest
    fun preparar() = runTest {
        ConfiguracionInicial(grupo, ids).completar("Familia", "Ana")
        val gb = GestionBotiquin(botiquin, grupo, SinTratamientosDePrueba, ids, reloj)
        ibu = assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(
            gb.crear(assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first)),
        ).valor
        gb.anadirEnvase(ibu.id, "2", YearMonth(2027, 1))
        gb.anadirEnvase(ibu.id, "20", YearMonth(2028, 1))
    }

    private suspend fun crear(pauta: Pauta) = GestionTratamientos(tratamientos, miembros, botiquin, ids, reloj).crear(
        GestionTratamientos.Borrador(miembros.todos().single().id, ibu.id, LocalDate(2026, 11, 14), null, pauta),
    )

    @Test
    fun laVentanaSeGuardaUnaSolaVez() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(1000)), Horario(LocalTime(20, 0), Cantidad(500)))))
        gestion.actualizarVentana()
        gestion.actualizarVentana()
        val tomas = repo.observar().first()
        assertEquals(6, tomas.size)
        assertTrue(tomas.all { it.unidad == "comprimido" })
    }

    @Test
    fun realizarGuardaConsumosYEnvasesEnUnaTransaccion() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(3000)))))
        gestion.actualizarVentana()
        val primera = repo.todas().minBy { it.previsto }
        gestion.realizar(primera.id, reloj.ahora(), null)
        val guardada = repo.todas().first { it.id == primera.id }
        assertEquals(EstadoToma.Realizada, guardada.estado)
        assertEquals(reloj.ahora(), guardada.horaReal)
        assertEquals(listOf(2000L, 1000L), db.tomaQueries.consumosDe(primera.id).executeAsList().sortedByDescending { it.cantidad }.map { it.cantidad })
        assertEquals(listOf(0L, 19_000L), botiquin.envasesDe(ibu.id).map { it.cantidad.milesimas }.sorted())
    }

    @Test
    fun volverAPendienteDevuelveYBorraConsumosEnUnaTransaccion() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(3000)))))
        gestion.actualizarVentana()
        val primera = repo.todas().minBy { it.previsto }
        gestion.realizar(primera.id, reloj.ahora(), null)
        assertEquals(2, repo.consumosDe(primera.id).size)
        assertTrue(gestion.volverAPendiente(primera.id))
        assertEquals(EstadoToma.Pendiente, repo.todas().first { it.id == primera.id }.estado)
        assertTrue(repo.consumosDe(primera.id).isEmpty())
        assertEquals(listOf(2_000L, 20_000L), botiquin.envasesDe(ibu.id).map { it.cantidad.milesimas }.sorted())
    }

    @Test
    fun elApunteSeGuardaSeCambiaYSobreviveALaReversion() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(1000)))))
        gestion.actualizarVentana()
        val primera = repo.todas().minBy { it.previsto }
        gestion.realizar(primera.id, reloj.ahora(), null, "38,2 °C")
        assertEquals("38,2 °C", repo.todas().first { it.id == primera.id }.apunte)
        gestion.cambiarApunte(primera.id, "38,0 °C")
        assertTrue(gestion.volverAPendiente(primera.id))
        assertEquals("38,0 °C", repo.observar().first().first { it.id == primera.id }.apunte)
    }

    @Test
    fun eliminarUnaPendienteLaMarcaYUnaMarcaSePuedeMover() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(20, 0), Cantidad(1000)))))
        gestion.actualizarVentana()
        val pendiente = repo.todas().minBy { it.previsto }
        assertTrue(gestion.eliminar(pendiente.id))
        assertTrue(repo.todas().none { it.previsto == pendiente.previsto })
        assertEquals(listOf(pendiente.tratamientoId to pendiente.previsto), repo.marcasEliminadas())
        val otra = Instant.parse("2026-11-20T10:00:00Z")
        repo.moverMarcas(mapOf((pendiente.tratamientoId to pendiente.previsto) to otra))
        assertEquals(listOf(pendiente.tratamientoId to otra), repo.marcasEliminadas())
    }

    @Test
    fun cambiarHorasPautaAfectaATomasResueltasYAdmiteNulo() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(1000)), Horario(LocalTime(20, 0), Cantidad(1000)))))
        gestion.actualizarVentana()
        val (realizada, omitida) = repo.todas().sortedBy { it.previsto }.take(2)
        repo.resolver(realizada.copy(estado = EstadoToma.Realizada, horaReal = reloj.ahora()), emptyList(), emptyList(), null)
        repo.resolver(omitida.copy(estado = EstadoToma.Omitida), emptyList(), emptyList(), null)
        val una = Instant.parse("2026-11-14T09:00:00Z")
        val otra = Instant.parse("2026-11-14T21:00:00Z")
        repo.cambiarHorasPauta(mapOf(realizada.id to una, omitida.id to otra, "no-existe" to una))
        assertEquals(una, repo.todas().single { it.id == realizada.id }.previstoPauta)
        assertEquals(otra, repo.todas().single { it.id == omitida.id }.previstoPauta)
        assertEquals(realizada.previsto, repo.todas().single { it.id == realizada.id }.previsto)
        assertEquals(EstadoToma.Omitida, repo.todas().single { it.id == omitida.id }.estado)
        repo.cambiarHorasPauta(mapOf(realizada.id to null))
        assertEquals(null, repo.todas().single { it.id == realizada.id }.previstoPauta)
    }

    @Test
    fun moverMarcasNoPierdeUnaMarcaCuyoDestinoEsElOrigenDeOtra() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(20, 0), Cantidad(1000)))))
        val t = tratamientos.todos().single().id
        val once = Instant.parse("2026-11-15T10:00:00Z")
        val doce = Instant.parse("2026-11-15T11:00:00Z")
        val trece = Instant.parse("2026-11-15T12:00:00Z")
        db.tomaBorradaQueries.marcar(t, once.toEpochMilliseconds())
        db.tomaBorradaQueries.marcar(t, doce.toEpochMilliseconds())
        repo.moverMarcas(mapOf((t to once) to doce, (t to doce) to trece))
        assertEquals(setOf(t to doce, t to trece), repo.marcasEliminadas().toSet())
    }

    @Test
    fun quitarMarcasQuitaSoloLasIndicadas() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(20, 0), Cantidad(1000)))))
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(20, 0), Cantidad(1000)))))
        val (t, u) = tratamientos.todos().map { it.id }
        val once = Instant.parse("2026-11-15T10:00:00Z")
        val doce = Instant.parse("2026-11-15T11:00:00Z")
        listOf(t to once, t to doce, u to once).forEach { (id, i) -> db.tomaBorradaQueries.marcar(id, i.toEpochMilliseconds()) }
        // La de otro tratamiento con la misma hora se conserva; la que no existe se ignora.
        repo.quitarMarcas(listOf(t to once, u to doce))
        assertEquals(setOf(t to doce, u to once), repo.marcasEliminadas().toSet())
        repo.quitarMarcas(emptyList())
        assertEquals(2, repo.marcasEliminadas().size)
    }

    @Test
    fun eliminarUnaTomaRealizadaConHoraDeLaPautaDejaSuMarca() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(1000)))))
        gestion.actualizarVentana()
        val primera = repo.todas().minBy { it.previsto }
        repo.resolver(primera.copy(estado = EstadoToma.Realizada, horaReal = reloj.ahora()), emptyList(), emptyList(), null)
        val pauta = Instant.parse("2026-11-14T08:00:00Z")
        repo.cambiarHorasPauta(mapOf(primera.id to pauta))
        repo.eliminar(listOf(primera.id), emptySet())
        assertEquals(listOf(primera.tratamientoId to pauta), repo.marcasEliminadas())
    }

    @Test
    fun eliminarDelHistorialBorraConsumosMarcaLaDeHoyYNoDevuelveExistencias() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(1000)))))
        gestion.actualizarVentana()
        val primera = repo.todas().minBy { it.previsto }
        gestion.realizar(primera.id, reloj.ahora(), null)
        val antes = botiquin.envasesDe(ibu.id).map { it.cantidad.milesimas }.sorted()
        assertEquals(1, gestion.eliminarDelHistorial(listOf(primera.id)))
        assertTrue(repo.todas().none { it.id == primera.id })
        assertTrue(db.tomaQueries.consumosDe(primera.id).executeAsList().isEmpty())
        assertEquals(antes, botiquin.envasesDe(ibu.id).map { it.cantidad.milesimas }.sorted())
        assertEquals(listOf(primera.tratamientoId to primera.previsto), repo.marcasEliminadas())
        gestion.actualizarVentana()
        assertTrue(repo.todas().none { it.previsto == primera.previsto })
    }

    @Test
    fun volverAPendienteEnIntervaloBorraLaSiguiente() = runTest {
        crear(Pauta.Intervalo(480, Cantidad(1000), Instant.parse("2026-11-14T07:00:00Z")))
        gestion.actualizarVentana()
        val primera = repo.todas().single()
        gestion.omitir(primera.id)
        assertEquals(2, repo.todas().size)
        gestion.volverAPendiente(primera.id)
        assertEquals(listOf(primera.id), repo.todas().map { it.id })
    }

    @Test
    fun moverPendientesIntercambiaDosInstantesSinRomperLaUnicidadYConservaLosDatos() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(1000)), Horario(LocalTime(20, 0), Cantidad(500)))))
        gestion.actualizarVentana()
        val (a, b) = repo.todas().sortedBy { it.previsto }.drop(2).take(2)
        repo.cambiarApunte(a.id, "nota")
        val pauta = Instant.parse("2026-11-15T07:00:00Z")
        // El destino de cada una es el origen de la otra (D-239(1)).
        repo.moverPendientes(mapOf(a.id to (b.previsto to pauta), b.id to (a.previsto to null)))
        val movidaA = repo.todas().single { it.id == a.id }
        val movidaB = repo.todas().single { it.id == b.id }
        assertEquals(b.previsto, movidaA.previsto)
        assertEquals(pauta, movidaA.previstoPauta)
        assertEquals(a.dosis, movidaA.dosis)
        assertEquals("nota", movidaA.apunte)
        assertEquals(EstadoToma.Pendiente, movidaA.estado)
        assertEquals(a.previsto, movidaB.previsto)
        assertEquals(null, movidaB.previstoPauta)
        assertEquals(b.dosis, movidaB.dosis)
        assertEquals(6, repo.todas().size)
    }

    @Test
    fun moverPendientesIgnoraLasResueltasYLosIdsQueNoExisten() = runTest {
        crear(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(1000)), Horario(LocalTime(20, 0), Cantidad(1000)))))
        gestion.actualizarVentana()
        val (resuelta, pendiente) = repo.todas().sortedBy { it.previsto }.take(2)
        repo.resolver(resuelta.copy(estado = EstadoToma.Omitida), emptyList(), emptyList(), null)
        val destino = Instant.parse("2026-11-14T15:00:00Z")
        val otro = Instant.parse("2026-11-14T16:00:00Z")
        repo.moverPendientes(mapOf(resuelta.id to (otro to null), pendiente.id to (destino to null), "no-existe" to (otro to null)))
        assertEquals(resuelta.previsto, repo.todas().single { it.id == resuelta.id }.previsto)
        assertEquals(destino, repo.todas().single { it.id == pendiente.id }.previsto)
        assertTrue(repo.todas().none { it.previsto.toEpochMilliseconds() < 0 })
    }

    @Test
    fun omitirUnIntervaloGuardaLaSiguiente() = runTest {
        crear(Pauta.Intervalo(480, Cantidad(1000), Instant.parse("2026-11-14T07:00:00Z")))
        gestion.actualizarVentana()
        gestion.omitir(repo.todas().single().id)
        assertEquals(listOf(EstadoToma.Omitida, EstadoToma.Pendiente), repo.todas().sortedBy { it.previsto }.map { it.estado })
        assertTrue(db.tomaQueries.consumosDe(repo.todas().minBy { it.previsto }.id).executeAsList().isEmpty())
    }
}
