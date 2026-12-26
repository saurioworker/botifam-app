package es.botifam.dominio.tratamientos

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquinEnMemoria
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.valorValido
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.miembros.RelojFijo
import es.botifam.dominio.miembros.RepositorioMiembrosEnMemoria
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.RepositorioTomasEnMemoria
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

class CambiosTratamientoTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(14, 11)) // sábado 14-11, 11:00
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val repo = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private val miembros = RepositorioMiembrosEnMemoria()
    private var n = 0
    private val ids = { "id${++n}" }
    private val gestion = GestionTratamientos(repo, miembros, botiquin, ids, reloj)
    private val tomas = GestionTomas(tomasRepo, repo, botiquin, ids, reloj)
    private fun h(hh: Int) = Horario(LocalTime(hh, 0), Cantidad.de(1))
    private val ocho = Pauta.HorariosDiarios(listOf(h(8)))
    private val diez = Pauta.HorariosDiarios(listOf(h(10)))

    @BeforeTest
    fun preparar() = runTest {
        miembros.insertar(Miembro("ana", "g", Nombre.crear("Ana").valorValido()))
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "ibu", Cantidad.de(15), YearMonth(2028, 1), en(1, 0)))
        repo.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 10), pauta = ocho))
        tomas.actualizarVentana()
    }

    private fun horas() = tomasRepo.lista.value.sortedBy { it.previsto }.map { it.previsto.toLocalDateTime(madrid).let { l -> "${l.day} ${l.hour}:${l.minute.toString().padStart(2, '0')}" } + " " + it.estado.name.first() }
    private fun cambios(pauta: Pauta? = null, desde: LocalDate? = null, fin: LocalDate? = null) = GestionTratamientos.Cambios("", "", false, fin, pauta, desde)

    @Test
    fun cambiarHorarioDesdeMananaConservaElHistorialYRegeneraSinDuplicar() = runTest {
        // ADR-002, validación pendiente: regenerar tras un cambio de pauta sin duplicar tomas.
        val hoy = tomasRepo.lista.value.minBy { it.previsto }
        tomas.realizar(hoy.id, en(14, 8, 5), null)
        assertEquals(emptyList(), gestion.modificar("t", cambios(diez, desde = LocalDate(2026, 11, 15))))
        tomas.actualizarVentana()
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 R", "15 10:00 P", "16 10:00 P"), horas())
        // Al llegar el día 15 la programada pasa a vigente.
        reloj.instante = en(15, 0, 1)
        tomas.actualizarVentana()
        assertNull(repo.todos().single().programada)
        assertEquals(diez, repo.todos().single().pauta)
        assertEquals(listOf("14 8:00 R", "15 10:00 P", "16 10:00 P", "17 10:00 P"), horas())
    }

    @Test
    fun segundoCambioProgramadoSeRechazaYCancelarloVuelveALaVigente() = runTest {
        gestion.modificar("t", cambios(diez, desde = LocalDate(2026, 11, 15)))
        assertEquals(listOf(ErrorValidacion.CambioYaProgramado), gestion.modificar("t", cambios(ocho, desde = LocalDate(2026, 11, 16))))
        gestion.cancelarProgramada("t")
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 P", "15 8:00 P", "16 8:00 P"), horas())
    }

    @Test
    fun cambioDesdeAhoraConservandoOOmitiendoLasAtrasadas() = runTest {
        // A las 11:00 la toma de las 08:00 está atrasada.
        assertEquals(1, tomas.atrasadasDe("t").size)
        gestion.modificar("t", cambios(Pauta.HorariosDiarios(listOf(h(12)))), omitirAtrasadas = false)
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 P", "14 12:00 P", "15 12:00 P", "16 12:00 P"), horas())
        gestion.modificar("t", cambios(Pauta.HorariosDiarios(listOf(h(13)))), omitirAtrasadas = true)
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 O", "14 13:00 P", "15 13:00 P", "16 13:00 P"), horas())
        assertEquals(Cantidad.de(15), botiquin.envasesDe("ibu").single().cantidad) // omitir no consume
    }

    @Test
    fun adelantarYAmpliarElFin() = runTest {
        gestion.modificar("t", cambios(fin = LocalDate(2026, 11, 15)))
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 P", "15 8:00 P"), horas())
        gestion.modificar("t", cambios(fin = LocalDate(2026, 11, 20)))
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 P", "15 8:00 P", "16 8:00 P"), horas())
        assertEquals(listOf(ErrorValidacion.FinEnElPasado), gestion.validarCambios("t", cambios(fin = LocalDate(2026, 11, 13))))
    }

    @Test
    fun finalizarBorraLasFuturasNoCambiaExistenciasYNoSeModifica() = runTest {
        gestion.finalizar("t")
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 P"), horas()) // la atrasada sigue pendiente, sin resolver
        assertEquals(Tratamiento.Estado.Finalizado, repo.todos().single().estado(LocalDate(2026, 11, 14)))
        assertEquals(Cantidad.de(15), botiquin.envasesDe("ibu").single().cantidad)
        assertTrue(ErrorValidacion.TratamientoFinalizado in gestion.validarCambios("t", cambios(diez)))
    }

    @Test
    fun marcarLaAlarmaNoAlteraLasTomas() = runTest {
        val antes = tomasRepo.lista.value
        gestion.modificar("t", GestionTratamientos.Cambios("", "", true, null))
        assertEquals(antes, tomasRepo.lista.value)
        assertTrue(repo.todos().single().conAlarma)
    }

    @Test
    fun laFechaDeUnCambioProgramadoDebeSerPosteriorAHoy() = runTest {
        assertEquals(listOf(ErrorValidacion.FechaCambioNoPosterior), gestion.validarCambios("t", cambios(diez, desde = LocalDate(2026, 11, 14))))
        assertEquals(EstadoToma.Pendiente, tomasRepo.lista.value.first().estado)
    }

    @Test
    fun omitirYFinalizarDejaLaTomaOmitidaYSinPendientesNiCambioDeExistencias() = runTest {
        // D-141: omitir la toma de hoy y finalizar el tratamiento en ese momento.
        val antes = botiquin.envasesDe("ibu").single().cantidad
        val hoy8 = tomasRepo.lista.value.single { it.previsto == en(14, 8) }
        tomas.omitir(hoy8.id, "Ya no la necesita")
        gestion.finalizar("t")
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 O"), horas())
        assertEquals("Ya no la necesita", tomasRepo.lista.value.single().apunte)
        assertEquals(antes, botiquin.envasesDe("ibu").single().cantidad)
        assertEquals(en(14, 11), repo.todos().single().finalizadoEn)
    }
}
