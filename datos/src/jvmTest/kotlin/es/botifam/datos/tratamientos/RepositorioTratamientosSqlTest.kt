package es.botifam.datos.tratamientos

import es.botifam.datos.SinTratamientosDePrueba
import es.botifam.datos.baseDatosEnMemoria
import es.botifam.datos.botiquin.RepositorioBotiquinSql
import es.botifam.datos.grupo.RepositorioGrupoSql
import es.botifam.datos.miembros.RepositorioMiembrosSql
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

class RepositorioTratamientosSqlTest {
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
    private val repo = RepositorioTratamientosSql(db, io, ids)
    private val gestion = GestionTratamientos(repo, miembros, botiquin, ids, reloj)
    private lateinit var anaId: String
    private lateinit var luisId: String
    private lateinit var ibu: Medicamento
    private val hoy = LocalDate(2026, 11, 14)

    @BeforeTest
    fun preparar() = runTest {
        ConfiguracionInicial(grupo, ids).completar("Familia", "Ana")
        anaId = miembros.todos().single().id
        val gm = GestionMiembros(miembros, grupo, SinTratamientosDePrueba, ids, reloj)
        luisId = assertIs<GestionMiembros.Resultado.Hecho>(gm.crear("Luis")).miembro.id
        val datos = assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "400 mg", "", "", "").first)
        ibu = assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(
            GestionBotiquin(botiquin, grupo, SinTratamientosDePrueba, ids, reloj).crear(datos),
        ).valor
    }

    private suspend fun crear(pauta: Pauta, miembro: String = anaId, inicio: LocalDate = hoy, fin: LocalDate? = null): Tratamiento =
        assertIs<GestionTratamientos.Resultado.Creado>(
            gestion.crear(GestionTratamientos.Borrador(miembro, ibu.id, inicio, fin, pauta, motivo = "Dolor", conAlarma = true)),
        ).tratamiento

    private fun h(hh: Int, milesimas: Long = 1000) = Horario(LocalTime(hh, 0), Cantidad(milesimas))

    @Test
    fun lasCincoModalidadesSeGuardanYSeLeen() = runTest {
        val pautas = listOf(
            Pauta.HorariosDiarios(listOf(h(8), h(20, 500))),
            Pauta.DiasSemana(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY, DayOfWeek.SUNDAY), listOf(h(9))),
            Pauta.Intervalo(450, Cantidad(1000), Instant.parse("2026-11-14T14:00:00Z")),
            Pauta.Ciclo(2, LocalDate(2026, 11, 14), mapOf(1 to listOf(h(8)), 2 to listOf(h(8, 500), h(21)))),
            Pauta.Calendario(setOf(LocalDate(2026, 11, 14), LocalDate(2026, 11, 15), LocalDate(2026, 12, 7)), listOf(h(9), h(21))),
        )
        val creados = pautas.map { crear(it) }
        assertEquals(creados.toSet(), repo.todos().toSet())
        assertEquals(creados.toSet(), repo.observar().first().toSet())
        assertEquals(true, repo.todos().first().conAlarma)
    }

    @Test
    fun retirarUnMiembroFinalizaSusTratamientosNoFinalizados() = runTest {
        val vigente = crear(Pauta.HorariosDiarios(listOf(h(8))), miembro = luisId)
        val futuro = crear(Pauta.HorariosDiarios(listOf(h(9))), miembro = luisId, inicio = LocalDate(2026, 11, 20))
        val deAna = crear(Pauta.HorariosDiarios(listOf(h(8))))
        miembros.retirar(luisId, reloj.ahora(), hoy)
        val porId = repo.todos().associateBy { it.id }
        assertEquals(reloj.ahora(), porId.getValue(vigente.id).finalizadoEn)
        assertEquals(reloj.ahora(), porId.getValue(futuro.id).finalizadoEn)
        assertNull(porId.getValue(deAna.id).finalizadoEn)
        assertNotNull(miembros.todos().first { it.id == luisId }.retiradoEn)
    }

    @Test
    fun retirarUnMedicamentoFinalizaSusTratamientosEnLaMismaOperacion() = runTest {
        val t = crear(Pauta.HorariosDiarios(listOf(h(8))))
        // Una pendiente atrasada (antes de retirar) y otra posterior.
        val antes = Instant.parse("2026-11-14T07:00:00Z")
        val despues = Instant.parse("2026-11-14T19:00:00Z")
        for ((id, previsto) in listOf("p1" to antes, "p2" to despues)) {
            db.tomaQueries.insertarSiFalta(id, t.id, previsto.toEpochMilliseconds(), 1000, "comprimido", "Pendiente", null, 0)
        }
        botiquin.retirarMedicamento(ibu.id, reloj.ahora(), hoy)
        assertEquals(Tratamiento.Estado.Finalizado, repo.todos().single { it.id == t.id }.estado(hoy))
        assertNotNull(botiquin.medicamentos().single().retiradoEn)
        // Las posteriores a la retirada se borran; la atrasada se conserva (D-102, BR-026).
        assertEquals(listOf("p1"), db.tomaQueries.todas().executeAsList().map { it.id })
    }

    @Test
    fun unTratamientoYaTerminadoNoSeMarcaAlRetirar() = runTest {
        // Creado con fin pasado directamente en la base de datos: ya está finalizado por fecha.
        db.tratamientoQueries.insertar("viejo", anaId, ibu.id, "2026-09-01", "2026-09-05", null, null, null, 0, 0)
        db.pautaQueries.insertarPauta("p-viejo", "viejo", 1, null, "DIARIA", null, null, null, null, null, null)
        db.pautaQueries.insertarHorario("p-viejo", 0, "08:00", 1000)
        miembros.retirar(anaId, reloj.ahora(), hoy)
        assertNull(repo.todos().single { it.id == "viejo" }.finalizadoEn)
    }

    @Test
    fun eliminarUnoInexistenteOADemandaNoHaceNada() = runTest {
        val t = crear(Pauta.HorariosDiarios(listOf(h(8))))
        val aDemanda = Tratamiento("d", anaId, ibu.id, hoy, pauta = Pauta.ADemanda, aDemanda = true)
        repo.insertar(aDemanda)
        val antes = repo.todos()
        repo.eliminar("no-existe")
        repo.eliminar(aDemanda.id)
        assertEquals(antes, repo.todos())
        repo.eliminar(t.id)
        assertEquals(listOf(aDemanda.id), repo.observar().first().map { it.id })
    }
}

class CambiosTratamientoSqlTest {
    private val db = es.botifam.datos.baseDatosEnMemoria()
    private val io = kotlinx.coroutines.Dispatchers.Unconfined
    private val zona = TimeZone.of("Europe/Madrid")
    private var ahora = kotlinx.datetime.LocalDateTime(2026, 11, 14, 11, 0).toInstant(zona)
    private val reloj = object : es.botifam.dominio.comun.Reloj {
        override fun ahora() = this@CambiosTratamientoSqlTest.ahora
        override fun zona() = this@CambiosTratamientoSqlTest.zona
    }
    private var n = 0
    private val ids = { "id-${++n}" }
    private val miembros = RepositorioMiembrosSql(db, io)
    private val botiquin = RepositorioBotiquinSql(db, io)
    private val repo = RepositorioTratamientosSql(db, io, ids)
    private val tomasRepo = es.botifam.datos.tomas.RepositorioTomasSql(db, io)
    private val gestion = GestionTratamientos(repo, miembros, botiquin, ids, reloj)
    private val tomas = es.botifam.dominio.tomas.GestionTomas(tomasRepo, repo, botiquin, ids, reloj)
    private fun h(hh: Int) = Horario(LocalTime(hh, 0), Cantidad(1000))
    private lateinit var tid: String

    @BeforeTest
    fun preparar() = runTest {
        ConfiguracionInicial(RepositorioGrupoSql(db, io), ids).completar("Familia", "Ana")
        val med = assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(
            GestionBotiquin(botiquin, RepositorioGrupoSql(db, io), SinTratamientosDePrueba, ids, reloj)
                .crear(assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "", "", "", "").first)),
        ).valor
        tid = assertIs<GestionTratamientos.Resultado.Creado>(
            gestion.crear(GestionTratamientos.Borrador(miembros.todos().single().id, med.id, LocalDate(2026, 11, 10), null, Pauta.HorariosDiarios(listOf(h(8))))),
        ).tratamiento.id
        tomas.actualizarVentana()
    }

    private suspend fun horas() = tomasRepo.todas().sortedBy { it.previsto }.map { it.previsto.toLocalDateTime(zona).let { l -> "${l.day} ${l.hour} ${it.estado.name.first()}" } }

    @Test
    fun programarPromoverYRegenerarSinDuplicarEnLaBaseDeDatos() = runTest {
        gestion.modificar(tid, GestionTratamientos.Cambios("", "", false, null, Pauta.HorariosDiarios(listOf(h(10))), LocalDate(2026, 11, 15)))
        tomas.actualizarVentana(); tomas.actualizarVentana()
        assertEquals(listOf("14 8 P", "15 10 P", "16 10 P"), horas())
        assertNotNull(repo.todos().single().programada)
        ahora = kotlinx.datetime.LocalDateTime(2026, 11, 15, 0, 5).toInstant(zona)
        tomas.actualizarVentana()
        assertNull(repo.todos().single().programada)
        assertEquals(listOf("14 8 P", "15 10 P", "16 10 P", "17 10 P"), horas())
    }

    @Test
    fun cambiarPautaYaOmitirAtrasadasYFinalizar() = runTest {
        gestion.modificar(tid, GestionTratamientos.Cambios("Dolor", "", true, null, Pauta.HorariosDiarios(listOf(h(12)))), omitirAtrasadas = true)
        tomas.actualizarVentana()
        assertEquals(listOf("14 8 O", "14 12 P", "15 12 P", "16 12 P"), horas())
        assertEquals("Dolor", repo.todos().single().motivo)
        gestion.finalizar(tid)
        assertEquals(listOf("14 8 O"), horas())
    }
}

class SuspensionesSqlTest {
    private val db = baseDatosEnMemoria()
    private val io = Dispatchers.Unconfined
    private val zona = TimeZone.of("Europe/Madrid")
    private var ahora = kotlinx.datetime.LocalDateTime(2026, 11, 14, 11, 0).toInstant(zona)
    private val reloj = object : Reloj {
        override fun ahora() = this@SuspensionesSqlTest.ahora
        override fun zona() = this@SuspensionesSqlTest.zona
    }
    private var n = 0
    private val ids = { "id-${++n}" }
    private val miembros = RepositorioMiembrosSql(db, io)
    private val botiquin = RepositorioBotiquinSql(db, io)
    private val repo = RepositorioTratamientosSql(db, io, ids)
    private val tomasRepo = es.botifam.datos.tomas.RepositorioTomasSql(db, io)
    private val gestion = GestionTratamientos(repo, miembros, botiquin, ids, reloj)
    private val tomas = es.botifam.dominio.tomas.GestionTomas(tomasRepo, repo, botiquin, ids, reloj)
    private lateinit var tid: String

    @BeforeTest
    fun preparar() = runTest {
        ConfiguracionInicial(RepositorioGrupoSql(db, io), ids).completar("Familia", "Ana")
        val med = assertIs<GestionBotiquin.Resultado.Hecho<Medicamento>>(
            GestionBotiquin(botiquin, RepositorioGrupoSql(db, io), SinTratamientosDePrueba, ids, reloj)
                .crear(assertNotNull(DatosMedicamento.crear("Ibuprofeno", "comprimido", "", "", "", "").first)),
        ).valor
        val pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(1000))))
        tid = assertIs<GestionTratamientos.Resultado.Creado>(
            gestion.crear(GestionTratamientos.Borrador(miembros.todos().single().id, med.id, LocalDate(2026, 11, 10), null, pauta)),
        ).tratamiento.id
        tomas.actualizarVentana()
    }

    private suspend fun dias() = tomasRepo.todas().sortedBy { it.previsto }.map { it.previsto.toLocalDateTime(zona).day }

    @Test
    fun suspenderCancelarYReanudarSeGuardanYAfectanALasTomas() = runTest {
        assertEquals(listOf(14, 15, 16), dias())
        gestion.suspender(tid, GestionTratamientos.PeticionSuspension(LocalDate(2026, 11, 15), LocalDate(2026, 11, 15)))
        tomas.actualizarVentana()
        assertEquals(listOf(14, 16), dias())
        val s = repo.todos().single().suspensiones.single()
        assertEquals(LocalDate(2026, 11, 15), s.hasta)
        gestion.cancelarSuspension(tid)
        tomas.actualizarVentana()
        assertTrue(repo.todos().single().suspensiones.isEmpty())
        assertEquals(listOf(14, 15, 16), dias())

        gestion.suspender(tid, GestionTratamientos.PeticionSuspension(LocalDate(2026, 11, 14), null))
        tomas.actualizarVentana()
        assertEquals(listOf(14), dias())
        ahora = kotlinx.datetime.LocalDateTime(2026, 11, 15, 9, 0).toInstant(zona)
        assertEquals(emptyList(), gestion.reanudar(tid))
        tomas.actualizarVentana()
        assertEquals(listOf(14, 16, 17), dias())
        assertEquals(ahora, repo.todos().single().suspensiones.single().reanudadaEn)
    }
}

