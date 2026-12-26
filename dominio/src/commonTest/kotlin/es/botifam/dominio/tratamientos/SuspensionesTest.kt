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
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.RepositorioTomasEnMemoria
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** F009: suspensión, cancelación y reanudación (BR-028..029a; D-031, D-034, D-059, D-117..D-121). */
class SuspensionesTest {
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
    private val ocho = Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1))))
    private val cadaOcho = Pauta.Intervalo(8 * 60, Cantidad.de(1), en(14, 7))
    private fun dia(d: Int) = LocalDate(2026, 11, d)

    @BeforeTest
    fun preparar() = runTest {
        miembros.insertar(Miembro("ana", "g", Nombre.crear("Ana").valorValido()))
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "ibu", Cantidad.de(30), YearMonth(2028, 1), en(1, 0)))
    }

    private suspend fun con(pauta: Pauta, inicio: LocalDate = dia(10)) {
        repo.insertar(Tratamiento("t", "ana", "ibu", inicio, pauta = pauta))
        tomas.actualizarVentana()
    }

    private fun horas() = tomasRepo.lista.value.sortedBy { it.previsto }
        .map { it.previsto.toLocalDateTime(madrid).let { l -> "${l.day} ${l.hour}:${l.minute.toString().padStart(2, '0')}" } + " " + it.estado.name.first() }

    private suspend fun t() = repo.todos().single()

    @Test
    fun suspenderHoyHastaManianaIncluyeEseDiaYConservaLasAtrasadas() = runTest {
        con(ocho)
        assertEquals(listOf("14 8:00 P", "15 8:00 P", "16 8:00 P"), horas())
        assertEquals(emptyList(), gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(14), dia(15))))
        tomas.actualizarVentana()
        // La de hoy a las 08:00 ya estaba atrasada y sigue pendiente (D-119); el día 15 está incluido (D-117).
        assertEquals(listOf("14 8:00 P", "16 8:00 P"), horas())
        assertEquals(en(14, 11), t().suspensiones.single().desde) // hoy: desde ahora (D-118)
        assertTrue(t().suspendidoEn(en(15, 23), madrid))
        assertFalse(t().suspendidoEn(en(16, 0), madrid))
    }

    @Test
    fun soloUnaSuspensionYCancelarLaProgramadaPermiteOtra() = runTest {
        con(ocho)
        gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(16), dia(18)))
        assertEquals(en(16, 0), t().suspensiones.single().desde) // día posterior: desde las 00:00
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 P", "15 8:00 P"), horas())
        assertEquals(
            listOf(ErrorValidacion.SuspensionYaExiste),
            gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(20), null)),
        )
        // Una programada no se reanuda: se cancela (D-120).
        assertEquals(listOf(ErrorValidacion.SinSuspensionEnCurso), gestion.reanudar("t"))
        gestion.cancelarSuspension("t")
        assertTrue(t().suspensiones.isEmpty())
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 P", "15 8:00 P", "16 8:00 P"), horas())
        assertEquals(emptyList(), gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(20), null)))
    }

    @Test
    fun rechazaInicioPasadoYFinAnteriorAlInicio() = runTest {
        con(ocho)
        assertEquals(
            listOf(ErrorValidacion.InicioSuspensionPasado, ErrorValidacion.FinSuspensionAnterior),
            gestion.validarSuspension("t", GestionTratamientos.PeticionSuspension(dia(13), dia(12))),
        )
    }

    @Test
    fun sinFechaFinalNoHayTomasHastaReanudarYLuegoElSiguienteHorario() = runTest {
        con(ocho)
        gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(14), null))
        reloj.instante = en(16, 10, 30)
        tomas.actualizarVentana()
        assertEquals(listOf("14 8:00 P"), horas())
        assertNotNull(t().suspensionActual(reloj.instante, madrid))
        assertEquals(emptyList(), gestion.reanudar("t"))
        tomas.actualizarVentana()
        // Reanudado el 16 a las 10:30: la de las 08:00 de ese día no corresponde; sigue el siguiente horario.
        assertEquals(listOf("14 8:00 P", "17 8:00 P", "18 8:00 P"), horas())
        assertNull(t().suspensionActual(reloj.instante, madrid))
        assertEquals(1, t().suspensiones.size) // la pasada se conserva (BR-028a)
    }

    @Test
    fun intervaloConFechaFinalSeRetomaElDiaSiguienteALaHoraIndicada() = runTest {
        con(cadaOcho, inicio = dia(14))
        tomas.realizar(tomasRepo.lista.value.single().id, en(14, 7), null)
        tomas.actualizarVentana()
        assertEquals(listOf("14 7:00 R", "14 15:00 P"), horas())
        assertEquals(
            listOf(ErrorValidacion.SinHoraPrimeraToma),
            gestion.validarSuspension("t", GestionTratamientos.PeticionSuspension(dia(14), dia(15))),
        )
        gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(14), dia(15), LocalTime(9, 0)))
        tomas.actualizarVentana()
        // Suspensión hasta el 15 incluido: primera toma el 16 a las 09:00 sin otra acción (D-031, D-117).
        assertEquals(listOf("14 7:00 R", "16 9:00 P"), horas())
    }

    @Test
    fun reanudarUnIntervaloEnLaHoraIndicadaYSeguirDesdeLaReal() = runTest {
        con(cadaOcho, inicio = dia(14))
        tomas.realizar(tomasRepo.lista.value.single().id, en(14, 7), null)
        gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(14), null))
        tomas.actualizarVentana()
        assertEquals(listOf("14 7:00 R"), horas())
        reloj.instante = en(19, 10, 30) // jueves
        assertEquals(listOf(ErrorValidacion.PrimeraTomaEnElPasado), gestion.reanudar("t", en(19, 9)))
        assertEquals(emptyList(), gestion.reanudar("t", en(19, 14)))
        tomas.actualizarVentana()
        assertEquals(listOf("14 7:00 R", "19 14:00 P"), horas())
        reloj.instante = en(19, 14, 10)
        tomas.realizar(tomasRepo.lista.value.last().id, en(19, 14, 10), null)
        tomas.actualizarVentana()
        assertEquals(listOf("14 7:00 R", "19 14:00 R", "19 22:10 P"), horas())
    }

    @Test
    fun unSuspendidoSePuedeModificarYFinalizar() = runTest {
        con(ocho)
        gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(14), null))
        assertEquals(emptyList(), gestion.modificar("t", GestionTratamientos.Cambios("Dolor", "", false, null)))
        gestion.finalizar("t")
        assertNotNull(t().finalizadoEn)
        assertEquals(listOf(ErrorValidacion.TratamientoFinalizado), gestion.validarSuspension("t", GestionTratamientos.PeticionSuspension(dia(20), null)).take(1))
    }

    @Test
    fun unaAtrasadaAnteriorNoRetieneLaPrimeraTomaTrasReanudar() = runTest {
        con(cadaOcho, inicio = dia(14)) // la de las 07:00 queda pendiente y atrasada
        gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(14), null))
        reloj.instante = en(14, 22, 45)
        gestion.reanudar("t", en(14, 23))
        tomas.actualizarVentana()
        // La suspensión corta la serie (D-122): la atrasada sigue pendiente (D-119) y la nueva aparece.
        assertEquals(listOf("14 7:00 P", "14 23:00 P"), horas())
    }

    @Test
    fun unaPendienteSinSiguientePorSuspensionVenceA24Horas() = runTest {
        con(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1)), Horario(LocalTime(20, 0), Cantidad.de(1)))))
        val pendiente = tomasRepo.lista.value.minBy { it.previsto } // hoy 08:00, atrasada
        // Sin suspensión vencería con la siguiente, hoy a las 20:00.
        assertEquals(en(14, 20), es.botifam.dominio.avisos.PlanAvisos.vencimiento(pendiente, t(), emptyList(), madrid))
        gestion.suspender("t", GestionTratamientos.PeticionSuspension(dia(14), dia(15)))
        // La de las 20:00 cae en la suspensión: no hay siguiente y vence a las 24 horas (D-093).
        assertEquals(en(15, 8), es.botifam.dominio.avisos.PlanAvisos.vencimiento(pendiente, t(), emptyList(), madrid))
    }
}
