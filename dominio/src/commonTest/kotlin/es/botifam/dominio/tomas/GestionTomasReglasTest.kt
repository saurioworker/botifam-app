package es.botifam.dominio.tomas

import es.botifam.dominio.avisos.AjustesAlarma
import es.botifam.dominio.avisos.PlanAvisos
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquinEnMemoria
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.miembros.RelojFijo
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.RepositorioTratamientosEnMemoria
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.valorValido
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.miembros.RepositorioMiembrosEnMemoria
import es.botifam.dominio.tratamientos.EliminacionTratamiento
import es.botifam.dominio.tratamientos.GestionTratamientos
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/**
 * Tests de reglas de registrar, omitir, corregir y eliminar tomas y de las tomas no pautadas (F007). Los dobles
 * (`RepositorioTomasEnMemoria`, `marcarPospuestas`) están en `GestionTomasTest.kt`.
 */
class GestionTomasReglasTest {
    private val reloj = RelojFijo(Instant.parse("2026-11-14T10:00:00Z")) // 11:00 en Madrid
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tratamientos = RepositorioTratamientosEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private var n = 0
    private val gestion = GestionTomas(tomas, tratamientos, botiquin, { "id${++n}" }, reloj)
    private val hoy = LocalDate(2026, 11, 14)

    @BeforeTest
    fun preparar() = runTest {
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("a", "ibu", Cantidad.de(2), YearMonth(2027, 1), Instant.parse("2026-11-01T00:00:00Z")))
        botiquin.insertarEnvase(Envase("b", "ibu", Cantidad.de(20), YearMonth(2028, 1), Instant.parse("2026-11-01T00:00:00Z")))
    }

    private suspend fun tratamiento(pauta: Pauta) =
        Tratamiento("t", "ana", "ibu", hoy, pauta = pauta).also { tratamientos.insertar(it) }

    /** ADR-002: la ventana copia dosis y unidad de la pauta y no duplica tomas. Escenario de F004. */
    @Test
    fun f004_actualizarLaVentanaCopiaDosisYUnidadYNoDuplica() = runTest {
        tratamiento(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad(500)))))
        gestion.actualizarVentana()
        gestion.actualizarVentana()
        assertEquals(3, tomas.todas().size)
        assertTrue(tomas.todas().all { it.unidad == "comprimido" && it.dosis == Cantidad(500) })
    }

    /** También BR-049. */
    @Test
    fun br055_realizarConsumeFefoYNoSeRegistraDosVeces() = runTest {
        tratamiento(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(3)))))
        gestion.actualizarVentana()
        val primera = tomas.todas().minBy { it.previsto }
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(primera.id, reloj.ahora(), null))
        assertEquals(listOf("a" to Cantidad.de(2), "b" to Cantidad.de(1)), tomas.consumos.map { it.envaseId to it.cantidad })
        assertEquals(Cantidad.de(19), botiquin.envasesDe("ibu").first { it.id == "b" }.cantidad)
        assertEquals(GestionTomas.Resultado.YaResuelta, gestion.realizar(primera.id, reloj.ahora(), null))
        assertEquals(2, tomas.consumos.size)
    }

    @Test
    fun br043b_horaRealFuturaSeRechaza() = runTest {
        tratamiento(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1)))))
        gestion.actualizarVentana()
        val r = gestion.realizar(tomas.todas().first().id, Instant.parse("2026-11-14T10:30:00Z"), null)
        assertEquals(GestionTomas.Resultado.Rechazado(ErrorValidacion.HoraRealFutura), r)
    }

    /** También BR-038. */
    @Test
    fun br045_omitirNoConsumeYEnIntervalosGeneraLaSiguiente() = runTest {
        tratamiento(Pauta.Intervalo(480, Cantidad.de(1), Instant.parse("2026-11-14T07:00:00Z")))
        gestion.actualizarVentana()
        val primera = tomas.todas().single()
        gestion.omitir(primera.id)
        assertTrue(tomas.consumos.isEmpty())
        val siguiente = tomas.todas().single { it.estado == EstadoToma.Pendiente }
        assertEquals(Instant.parse("2026-11-14T15:00:00Z"), siguiente.previsto)
    }

    /** También D-092, BR-038. */
    @Test
    fun br043b_enIntervalosLaHoraRealNoPuedeSerAnteriorALaPrevia() = runTest {
        tratamiento(Pauta.Intervalo(60, Cantidad.de(1), Instant.parse("2026-11-14T07:00:00Z")))
        gestion.actualizarVentana()
        gestion.realizar(tomas.todas().single().id, Instant.parse("2026-11-14T07:30:00Z"), null)
        val siguiente = tomas.todas().single { it.estado == EstadoToma.Pendiente } // 08:30 UTC
        val r = gestion.realizar(siguiente.id, Instant.parse("2026-11-14T07:20:00Z"), null)
        assertEquals(GestionTomas.Resultado.Rechazado(ErrorValidacion.HoraRealAnteriorALaPrevia), r)
        // El límite que se muestra es la hora real de la anterior; antes de la prevista sí se admite.
        assertEquals(Instant.parse("2026-11-14T07:30:00Z"), gestion.anclaPrevia(siguiente))
        assertEquals(null, gestion.validarHoraReal(siguiente, Instant.parse("2026-11-14T08:00:00Z")))
        assertIs<GestionTomas.Resultado.Hecho>(gestion.realizar(siguiente.id, Instant.parse("2026-11-14T09:00:00Z"), null))
    }

    @Test
    fun br056_stockIndicadoMarcaLaToma() = runTest {
        tratamiento(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1)))))
        gestion.actualizarVentana()
        val t = tomas.todas().minBy { it.previsto }
        gestion.realizar(t.id, reloj.ahora(), Cantidad.de(9))
        assertTrue(tomas.todas().first { it.id == t.id }.stockIndicado)
        assertEquals(Cantidad.de(9), botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas }.let { Cantidad(it) })
    }

    // ---------- Volver a pendiente (P05) ----------

    private suspend fun realizadaDeTres(): Toma {
        tratamiento(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(3)))))
        gestion.actualizarVentana()
        val t = tomas.todas().minBy { it.previsto }
        gestion.realizar(t.id, reloj.ahora(), null)
        return t
    }

    private suspend fun cantidad(id: String) = botiquin.envasesDe("ibu").first { it.id == id }.cantidad

    /** También BR-047, BR-048. */
    @Test
    fun br048a_revertirDevuelveCadaUnidadASuEnvase() = runTest {
        val t = realizadaDeTres() // a: 2 → 0, b: 20 → 19
        val r = assertNotNull(gestion.analizarReversion(t.id))
        assertFalse(r.preguntar)
        assertEquals(Cantidad.de(3), r.totalDevolver)
        assertTrue(gestion.volverAPendiente(t.id))
        assertEquals(Cantidad.de(2), cantidad("a"))
        assertEquals(Cantidad.de(20), cantidad("b"))
        val pendiente = tomas.todas().first { it.id == t.id }
        assertEquals(EstadoToma.Pendiente, pendiente.estado)
        assertEquals(null, pendiente.horaReal)
        assertTrue(tomas.consumos.isEmpty())
    }

    @Test
    fun br048a_conAjustePosteriorSePreguntaYSePuedeMantener() = runTest {
        val t = realizadaDeTres()
        reloj.instante = Instant.parse("2026-11-14T10:05:00Z")
        val b = botiquin.envasesDe("ibu").first { it.id == "b" }
        botiquin.actualizarEnvase(b.copy(cantidad = Cantidad.de(15), ajustadoEn = reloj.instante))
        assertTrue(assertNotNull(gestion.analizarReversion(t.id)).preguntar)
        gestion.volverAPendiente(t.id, devolver = false)
        assertEquals(Cantidad.CERO, cantidad("a"))
        assertEquals(Cantidad.de(15), cantidad("b"))
        assertEquals(EstadoToma.Pendiente, tomas.todas().first { it.id == t.id }.estado)
    }

    /** También BR-056. */
    @Test
    fun br048a_conStockIndicadoSePregunta() = runTest {
        tratamiento(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1)))))
        gestion.actualizarVentana()
        val t = tomas.todas().minBy { it.previsto }
        gestion.realizar(t.id, reloj.ahora(), Cantidad.de(9))
        assertTrue(assertNotNull(gestion.analizarReversion(t.id)).preguntar)
    }

    @Test
    fun br048a_unEnvaseRetiradoNoRecibeUnidadesYSeAdvierte() = runTest {
        val t = realizadaDeTres()
        val a = botiquin.envasesDe("ibu").first { it.id == "a" }
        botiquin.actualizarEnvase(a.copy(retiradoEn = reloj.instante))
        val r = assertNotNull(gestion.analizarReversion(t.id))
        assertEquals(listOf("a" to Cantidad.de(2)), r.perdidas.map { it.first.id to it.second })
        gestion.volverAPendiente(t.id)
        assertEquals(Cantidad.CERO, cantidad("a"))
        assertEquals(Cantidad.de(20), cantidad("b"))
    }

    /** También BR-045. */
    @Test
    fun br047_omitidaVuelveSinTocarExistencias() = runTest {
        tratamiento(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1)))))
        gestion.actualizarVentana()
        val t = tomas.todas().minBy { it.previsto }
        gestion.omitir(t.id)
        gestion.volverAPendiente(t.id)
        assertEquals(EstadoToma.Pendiente, tomas.todas().first { it.id == t.id }.estado)
        assertEquals(Cantidad.de(2), cantidad("a"))
    }

    @Test
    fun br047a_enIntervalosSoloLaUltimaYSeBorraLaSiguiente() = runTest {
        tratamiento(Pauta.Intervalo(60, Cantidad.de(1), Instant.parse("2026-11-14T07:00:00Z")))
        gestion.actualizarVentana()
        val primera = tomas.todas().single()
        gestion.omitir(primera.id)
        val segunda = tomas.todas().single { it.estado == EstadoToma.Pendiente }
        gestion.omitir(segunda.id)
        val tercera = tomas.todas().single { it.estado == EstadoToma.Pendiente }
        val bloqueo = assertNotNull(gestion.analizarReversion(primera.id))
        assertEquals(segunda.id, bloqueo.bloqueadaPor?.id)
        assertFalse(gestion.volverAPendiente(primera.id))
        assertTrue(gestion.volverAPendiente(segunda.id))
        assertTrue(tomas.todas().none { it.id == tercera.id })
        assertEquals(EstadoToma.Pendiente, tomas.todas().first { it.id == segunda.id }.estado)
    }

    /** También D-132, D-151, BR-085. */
    @Test
    fun br087_eliminarUnaPendienteFijaNoLaRegeneraNiConsume() = runTest {
        tratamiento(Pauta.HorariosDiarios(listOf(Horario(LocalTime(20, 0), Cantidad.de(1)))))
        gestion.actualizarVentana()
        val hoy20 = tomas.todas().minBy { it.previsto }
        assertTrue(gestion.eliminar(hoy20.id))
        assertTrue(tomas.todas().none { it.previsto == hoy20.previsto })
        assertTrue(tomas.consumos.isEmpty())
        assertEquals(2, tomas.todas().size) // mañana y pasado siguen
    }

    /** También D-151. */
    @Test
    fun br087_eliminarLaPendienteDeUnIntervaloSigueComoOmitida() = runTest {
        tratamiento(Pauta.Intervalo(480, Cantidad.de(1), Instant.parse("2026-11-14T07:00:00Z")))
        gestion.actualizarVentana()
        val primera = tomas.todas().single()
        assertTrue(gestion.eliminar(primera.id))
        // La siguiente, a su hora prevista más el intervalo; la eliminada no vuelve.
        assertEquals(listOf(Instant.parse("2026-11-14T15:00:00Z")), tomas.todas().map { it.previsto })
    }

    /** También D-132, D-151. */
    @Test
    fun br087_enUnIntervaloUnaPendienteDeAyerEliminadaNoReaparece() = runTest {
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 13), pauta = Pauta.Intervalo(480, Cantidad.de(1), Instant.parse("2026-11-13T07:00:00Z"))))
        gestion.actualizarVentana()
        val ayer = tomas.todas().single()
        gestion.eliminar(ayer.id)
        assertTrue(tomas.todas().none { it.previsto == ayer.previsto })
        assertEquals(Instant.parse("2026-11-13T15:00:00Z"), tomas.todas().single().previsto)
    }

    /** También BR-087, D-132. */
    @Test
    fun br047a_unaTomaEliminadaPosteriorImpideRevertirLaAnteriorEnUnIntervalo() = runTest {
        tratamiento(Pauta.Intervalo(60, Cantidad.de(1), Instant.parse("2026-11-14T07:00:00Z")))
        gestion.actualizarVentana()
        val primera = tomas.todas().single()
        gestion.omitir(primera.id)
        val segunda = tomas.todas().single { it.estado == EstadoToma.Pendiente }
        gestion.omitir(segunda.id)
        gestion.eliminar(segunda.id)
        assertNotNull(gestion.analizarReversion(primera.id)?.bloqueadaPor)
        assertFalse(gestion.volverAPendiente(primera.id))
    }

    /** También BR-085. */
    @Test
    fun br087_eliminarUnaRealizadaNoDevuelveExistencias() = runTest {
        tratamiento(Pauta.HorariosDiarios(listOf(Horario(LocalTime(8, 0), Cantidad.de(1)))))
        gestion.actualizarVentana()
        val primera = tomas.todas().minBy { it.previsto }
        gestion.realizar(primera.id, reloj.ahora(), null)
        val antes = botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas }
        gestion.eliminar(primera.id)
        assertEquals(antes, botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas })
        assertTrue(tomas.todas().none { it.previsto == primera.previsto })
    }

    /** También BR-055. */
    @Test
    fun br088_unaTomaNoPautadaSeRegistraRealizadaYDescuentaDelBotiquin() = runTest {
        val antes = botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas }
        val hora = Instant.parse("2026-11-14T09:30:00Z")
        assertEquals(GestionTomas.Resultado.Hecho, gestion.registrarNoPautada("ana", "ibu", Cantidad.de(1), hora, null, "Dolor de cabeza"))
        val t = tratamientos.todos().single()
        assertTrue(t.aDemanda)
        assertEquals(Pauta.ADemanda, t.pauta)
        val toma = tomas.todas().single()
        assertEquals(EstadoToma.Realizada, toma.estado)
        assertEquals(hora, toma.horaReal)
        assertEquals("Dolor de cabeza", toma.apunte)
        assertEquals(antes - 1000, botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas })
        // La ventana no genera tomas para el tratamiento «a demanda».
        gestion.actualizarVentana()
        assertEquals(1, tomas.todas().size)
    }

    @Test
    fun br088_dosTomasNoPautadasALaMismaHoraUsanElMismoTratamiento() = runTest {
        val hora = Instant.parse("2026-11-14T09:30:00Z")
        gestion.registrarNoPautada("ana", "ibu", Cantidad.de(1), hora, null)
        gestion.registrarNoPautada("ana", "ibu", Cantidad.de(1), hora, null)
        assertEquals(1, tratamientos.todos().size)
        assertEquals(2, tomas.todas().size)
    }

    @Test
    fun br088_unaTomaNoPautadaSoloDeHoyYNoFutura() = runTest {
        assertEquals(
            GestionTomas.Resultado.Rechazado(ErrorValidacion.HoraRealFutura),
            gestion.registrarNoPautada("ana", "ibu", Cantidad.de(1), Instant.parse("2026-11-14T10:30:00Z"), null),
        )
        assertEquals(
            GestionTomas.Resultado.Rechazado(ErrorValidacion.HoraNoDeHoy),
            gestion.registrarNoPautada("ana", "ibu", Cantidad.de(1), Instant.parse("2026-11-13T10:00:00Z"), null),
        )
        assertTrue(tomas.todas().isEmpty())
    }

    /** También BR-085, BR-087, D-154. */
    @Test
    fun br088_eliminarUnaTomaNoPautadaNoDevuelveLasUnidadesNiDejaMarca() = runTest {
        val antes = botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas }
        gestion.registrarNoPautada("ana", "ibu", Cantidad.de(1), Instant.parse("2026-11-14T09:30:00Z"), null)
        val despues = botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas }
        assertTrue(despues < antes)
        assertTrue(gestion.eliminar(tomas.todas().single().id))
        assertTrue(tomas.todas().isEmpty())
        assertTrue(tomas.marcas.isEmpty())
        assertEquals(despues, botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas })
    }

    /** También BR-085, D-154. Limpieza del historial de F011. */
    @Test
    fun br088_limpiarElHistorialConUnaNoPautadaNoDevuelveLasUnidadesNiDejaMarca() = runTest {
        gestion.registrarNoPautada("ana", "ibu", Cantidad.de(1), Instant.parse("2026-11-14T09:30:00Z"), null)
        val despues = botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas }
        assertEquals(1, gestion.eliminarDelHistorial(tomas.todas().map { it.id }))
        assertTrue(tomas.todas().isEmpty())
        assertTrue(tomas.marcas.isEmpty())
        assertEquals(despues, botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas })
    }
}

/** Tests de reglas del cambio de zona horaria (BR-036c). */
class CambioDeZonaReglasTest {
    private val reloj = es.botifam.dominio.miembros.RelojFijo(Instant.parse("2026-11-14T10:00:00Z"))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tratamientos = RepositorioTratamientosEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private var n = 0
    private val gestion = GestionTomas(tomas, tratamientos, botiquin, { "id${++n}" }, reloj)

    @Test
    fun br036c_lasPendientesFuturasDeHorarioFijoPasanALaHoraLocalDeLaNuevaZona() = runTest {
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        tratamientos.insertar(Tratamiento("fijo", "ana", "ibu", LocalDate(2026, 11, 14), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(20, 0), Cantidad.de(1))))))
        tratamientos.insertar(Tratamiento("int", "ana", "ibu", LocalDate(2026, 11, 14), pauta = Pauta.Intervalo(480, Cantidad.de(1), Instant.parse("2026-11-14T15:00:00Z"))))
        gestion.actualizarVentana()
        val intervaloAntes = tomas.todas().single { it.tratamientoId == "int" }.previsto
        reloj.tz = kotlinx.datetime.TimeZone.of("America/New_York")
        gestion.recolocarPorCambioDeZona()
        val fijas = tomas.todas().filter { it.tratamientoId == "fijo" }.map { it.previsto }
        // 20:00 en Nueva York (UTC-5) son las 01:00 UTC del día siguiente.
        assertTrue(Instant.parse("2026-11-15T01:00:00Z") in fijas)
        assertTrue(Instant.parse("2026-11-14T19:00:00Z") !in fijas) // las 20:00 de Madrid ya no están
        assertEquals(intervaloAntes, tomas.todas().single { it.tratamientoId == "int" }.previsto)
    }

    /** También BR-087, D-132, D-151. */
    @Test
    fun br036c_unaTomaFijaEliminadaNoReapareceTrasCambiarDeZona() = runTest {
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        tratamientos.insertar(Tratamiento("fijo", "ana", "ibu", LocalDate(2026, 11, 14), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(20, 0), Cantidad.de(1))))))
        gestion.actualizarVentana()
        val manana = tomas.todas().single { it.previsto == Instant.parse("2026-11-15T19:00:00Z") } // 20:00 de Madrid
        gestion.eliminar(manana.id)
        val madrid = reloj.tz
        reloj.tz = kotlinx.datetime.TimeZone.of("America/New_York")
        gestion.recolocarPorCambioDeZona(madrid)
        // Mañana a las 20:00 de Nueva York (01:00 UTC del 16) sigue eliminada; las demás se recolocan.
        val fijas = tomas.todas().map { it.previsto }
        assertTrue(Instant.parse("2026-11-16T01:00:00Z") !in fijas)
        assertTrue(Instant.parse("2026-11-15T01:00:00Z") in fijas)
    }
}

/**
 * Tests de reglas de posponer una toma con `GestionTomas` (BR-046b, D-160, D-161): cambio de hora, marca de
 * la hora de la pauta, rechazos y efecto en la ventana. Escenarios del apartado «Posponer» de F007.
 */
class PosponerTomaReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(14, 10))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomasRepo, tratamientos, botiquin, { "id${++n}" }, reloj)

    @BeforeTest
    fun preparar() = runTest {
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "ibu", Cantidad.de(20), YearMonth(2028, 1), Instant.parse("2026-11-01T00:00:00Z")))
    }

    private fun diaria(vararg horas: Int) = Pauta.HorariosDiarios(horas.map { Horario(LocalTime(it, 0), Cantidad.de(1)) })

    private suspend fun crear(pauta: Pauta) {
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 14), pauta = pauta))
        gestion.actualizarVentana()
    }

    private suspend fun tomaEn(instante: Instant) = tomasRepo.todas().single { it.previsto == instante }
    private suspend fun porId(id: String) = tomasRepo.todas().single { it.id == id }
    private suspend fun existencias() = botiquin.envasesDe("ibu").sumOf { it.cantidad.milesimas }

    /** Escenario «Posponer una toma atrasada» de F007. Posponer no cambia las existencias. */
    @Test
    fun br046b_posponerUnaTomaAtrasadaCambiaSuHoraYNoLasDemas() = runTest {
        crear(diaria(9, 21))
        val a = tomaEn(en(14, 9))
        val b = tomaEn(en(14, 21))
        val antes = existencias()
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(a.id, en(14, 12)))
        val pospuesta = porId(a.id)
        assertEquals(en(14, 12), pospuesta.previsto)
        assertEquals(EstadoToma.Pendiente, pospuesta.estado)
        assertEquals(b, porId(b.id))
        assertEquals(antes, existencias())
        assertTrue(tomasRepo.consumos.isEmpty())
    }

    /** D-160: con horario fijo, la hora de la pauta queda como marca interna de la toma pospuesta. */
    @Test
    fun br046b_conHorarioFijoLaTomaPospuestaConservaLaHoraDeLaPauta() = runTest {
        crear(diaria(9, 21))
        val a = tomaEn(en(14, 9))
        gestion.posponer(a.id, en(14, 12))
        assertEquals(en(14, 9), porId(a.id).previstoPauta)
    }

    /** Escenario «Volver a posponer» de F007: volver a posponer no añade marcas (D-160). */
    @Test
    fun br046b_volverAPosponerMantieneLaHoraDeLaPauta() = runTest {
        crear(diaria(9, 21))
        val a = tomaEn(en(14, 9))
        gestion.posponer(a.id, en(14, 12))
        reloj.instante = en(14, 12, 5)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(a.id, en(14, 13, 5)))
        assertEquals(en(14, 13, 5), porId(a.id).previsto)
        assertEquals(en(14, 9), porId(a.id).previstoPauta)
    }

    /** Escenario «Posponer en un intervalo» de F007: sin marca, y la siguiente se calcula desde la hora real. También BR-038, D-030. */
    @Test
    fun br046b_enUnIntervaloLaSiguienteSeCalculaDesdeLaHoraRealDeLaPospuesta() = runTest {
        reloj.instante = en(14, 9)
        crear(Pauta.Intervalo(480, Cantidad.de(1), en(14, 8)))
        val a = tomaEn(en(14, 8))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(a.id, en(14, 11)))
        assertEquals(null, porId(a.id).previstoPauta)
        reloj.instante = en(14, 11, 10)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(a.id, en(14, 11, 5), null))
        assertEquals(en(14, 19, 5), tomasRepo.todas().single { it.estado == EstadoToma.Pendiente }.previsto)
    }

    /** Escenario «Posponer pasada la medianoche» de F007. */
    @Test
    fun br046b_posponerPasadaLaMedianocheLlevaLaTomaAlDiaSiguiente() = runTest {
        reloj.instante = en(14, 22, 10)
        crear(diaria(22))
        val a = tomaEn(en(14, 22))
        val siguiente = tomaEn(en(15, 22))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(a.id, en(15, 0, 30)))
        gestion.actualizarVentana()
        assertEquals(en(15, 0, 30), porId(a.id).previsto)
        assertEquals(siguiente, porId(siguiente.id))
    }

    /** Escenario «La toma no vuelve a su hora original» de F007. También ADR-002. */
    @Test
    fun br046b_laTomaPospuestaNoVuelveAGenerarseEnSuHoraOriginal() = runTest {
        reloj.instante = en(14, 8)
        crear(diaria(9))
        gestion.posponer(tomaEn(en(14, 9)).id, en(14, 11))
        gestion.actualizarVentana()
        val previstos = tomasRepo.todas().map { it.previsto }
        assertTrue(en(14, 9) !in previstos)
        assertTrue(en(15, 9) in previstos)
    }

    /** Escenario «Toma pospuesta en Hoy» de F006: deja de estar atrasada y no queda ninguna toma a las 09:00. También BR-076, D-139. */
    @Test
    fun f006_unaTomaAtrasadaPospuestaDejaDeEstarAtrasada() = runTest {
        crear(diaria(9, 21))
        val a = tomaEn(en(14, 9))
        assertTrue(a.atrasada(reloj.ahora()))
        gestion.posponer(a.id, en(14, 12))
        gestion.actualizarVentana()
        assertFalse(porId(a.id).atrasada(reloj.ahora()))
        assertTrue(tomasRepo.todas().none { it.previsto == en(14, 9) })
    }

    /** Escenario «Atajos limitados por la siguiente toma» de F007: elegir las 14:00 se rechaza y la toma no cambia. */
    @Test
    fun br046b_posponerFueraDelLimiteSeRechaza() = runTest {
        reloj.instante = en(14, 12, 30)
        crear(diaria(8, 14))
        val a = tomaEn(en(14, 8))
        assertEquals(GestionTomas.Resultado.Rechazado(ErrorValidacion.HoraPosponerFueraDeLimite), gestion.posponer(a.id, en(14, 14)))
        assertEquals(a, porId(a.id))
    }

    /** No se puede adelantar (BR-046b). */
    @Test
    fun br046b_adelantarUnaTomaSeRechaza() = runTest {
        reloj.instante = en(14, 7)
        crear(diaria(9, 21))
        val a = tomaEn(en(14, 9))
        assertEquals(GestionTomas.Resultado.Rechazado(ErrorValidacion.HoraPosponerNoPosterior), gestion.posponer(a.id, en(14, 8)))
        assertEquals(a, porId(a.id))
    }

    /** Escenario «Toma vencida» de F007. También BR-046a, D-161. */
    @Test
    fun br046b_unaTomaVencidaNoSePospone() = runTest {
        reloj.instante = en(14, 14)
        crear(diaria(8, 14))
        val a = tomaEn(en(14, 8))
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.Vencida), gestion.opcionesPosponer(a.id))
        assertEquals(GestionTomas.Resultado.Rechazado(ErrorValidacion.TomaNoPosponible), gestion.posponer(a.id, en(14, 15)))
        assertEquals(en(14, 8), porId(a.id).previsto)
    }

    /** Escenario «Posponer desde el recordatorio de una toma ya registrada» de F010. También D-161. */
    @Test
    fun f010_unaTomaYaRegistradaNoSePosponeYSigueRealizada() = runTest {
        crear(diaria(9, 21))
        val a = tomaEn(en(14, 21))
        gestion.realizar(a.id, reloj.ahora(), null)
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.Resuelta), gestion.opcionesPosponer(a.id))
        assertEquals(GestionTomas.Resultado.Rechazado(ErrorValidacion.TomaNoPosponible), gestion.posponer(a.id, en(14, 22)))
        assertEquals(EstadoToma.Realizada, porId(a.id).estado)
    }

    /** D-161: una toma eliminada (o que nunca existió) no se pospone. */
    @Test
    fun f010_unaTomaEliminadaNoSePospone() = runTest {
        crear(diaria(9, 21))
        val a = tomaEn(en(14, 21))
        gestion.eliminar(a.id)
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.NoExiste), gestion.opcionesPosponer(a.id))
        assertEquals(GestionTomas.Resultado.Rechazado(ErrorValidacion.TomaNoPosponible), gestion.posponer(a.id, en(14, 22)))
    }

    /** F007: posponer no cambia el apunte. */
    @Test
    fun br046b_posponerNoCambiaElApunte() = runTest {
        crear(diaria(9, 21))
        val a = tomaEn(en(14, 9))
        gestion.cambiarApunte(a.id, "38,2 °C")
        gestion.posponer(a.id, en(14, 12))
        assertEquals("38,2 °C", porId(a.id).apunte)
    }

    /** F007: una toma pospuesta se elimina como cualquier otra y no vuelve a generarse, tampoco en la hora de la pauta. También D-151, D-160. */
    @Test
    fun br087_eliminarUnaTomaPospuestaNoLaRegeneraEnLaHoraDeLaPauta() = runTest {
        reloj.instante = en(14, 8)
        crear(diaria(9))
        val a = tomaEn(en(14, 9))
        gestion.posponer(a.id, en(14, 11))
        assertTrue(gestion.eliminar(a.id))
        gestion.actualizarVentana()
        val previstos = tomasRepo.todas().map { it.previsto }
        assertTrue(en(14, 9) !in previstos)
        assertTrue(en(14, 11) !in previstos)
    }

    /** Escenario «Toma pospuesta a mañana» de F007: antes de las 00:00 no se vuelve a posponer; después se registra. */
    @Test
    fun f007_unaTomaPospuestaAMananaSeRegistraDesdeLasCeroHoras() = runTest {
        reloj.instante = en(14, 22, 10)
        crear(diaria(22))
        val a = tomaEn(en(14, 22))
        gestion.posponer(a.id, en(15, 0, 30))
        reloj.instante = en(14, 23)
        assertEquals(OpcionesPosponer.NoPosible(MotivoNoPosponible.NoEsDeHoy), gestion.opcionesPosponer(a.id))
        reloj.instante = en(15, 0, 40)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(a.id, en(15, 0, 35), null))
    }
}

/** Tests de reglas del cambio de zona con una toma pospuesta (BR-036c, D-160, ADR-005). */
class CambioDeZonaConPospuestaReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    /** Tres horas menos que Madrid en noviembre (UTC-2, sin horario de verano). */
    private val georgiaDelSur = TimeZone.of("Atlantic/South_Georgia")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(14, 8))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomasRepo, tratamientos, botiquin, { "id${++n}" }, reloj)

    @BeforeTest
    fun preparar() = runTest {
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 14), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad.de(1))))))
        gestion.actualizarVentana()
    }

    private fun local(d: Int, hh: Int) = LocalDateTime(2026, 11, d, hh, 0).toInstant(georgiaDelSur)

    /**
     * Escenario «Cambio de zona con una toma pospuesta» de F007: la pospuesta futura sigue a las 11:00 hora local y
     * su marca se recoloca con ella aunque ya haya pasado, así que no aparece ninguna toma a las 09:00. También D-160.
     */
    @Test
    fun br036c_unaPospuestaFuturaConservaSuHoraLocalYSuMarcaSeRecoloca() = runTest {
        val a = tomasRepo.todas().single { it.previsto == en(14, 9) }
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(a.id, en(14, 11)))
        reloj.instante = en(14, 10)
        reloj.tz = georgiaDelSur
        gestion.recolocarPorCambioDeZona(madrid)
        val pospuesta = tomasRepo.todas().single { it.id == a.id }
        assertEquals(local(14, 11), pospuesta.previsto)
        assertEquals(local(14, 9), pospuesta.previstoPauta)
        val previstos = tomasRepo.todas().map { it.previsto }
        assertTrue(local(14, 9) !in previstos)
        assertTrue(local(15, 9) in previstos)
    }

    /**
     * BR-036c: una pospuesta ya atrasada no cambia al cambiar de zona, como las demás pasadas, y su horario de las
     * 09:00 no vuelve a generarse a las 09:00 hora local de la nueva zona. También D-160, D-231(1).
     */
    @Test
    fun br036c_unaPospuestaAtrasadaNoCambiaAlCambiarDeZona() = runTest {
        val a = tomasRepo.todas().single { it.previsto == en(14, 9) }
        gestion.posponer(a.id, en(14, 9, 30))
        reloj.instante = en(14, 10)
        reloj.tz = georgiaDelSur
        gestion.recolocarPorCambioDeZona(madrid)
        val pospuesta = tomasRepo.todas().single { it.id == a.id }
        assertEquals(en(14, 9, 30), pospuesta.previsto)
        assertTrue(tomasRepo.todas().none { it.tratamientoId == "t" && it.previsto == local(14, 9) })
    }
}

/**
 * Tests de reglas de una toma pospuesta ante un cambio de pauta, una suspensión o la finalización (F009, D-160):
 * se trata como cualquier pendiente de su nueva hora.
 */
class PospuestaYCambiosDeTratamientoReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(14, 8))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val repo = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private val miembros = RepositorioMiembrosEnMemoria()
    private var n = 0
    private val ids = { "id${++n}" }
    private val tratamientos = GestionTratamientos(repo, miembros, botiquin, ids, reloj)
    private val gestion = GestionTomas(tomasRepo, repo, botiquin, ids, reloj)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad.de(1))

    @BeforeTest
    fun preparar() = runTest {
        miembros.insertar(Miembro("ana", "g", Nombre.crear("Ana").valorValido()))
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "ibu", Cantidad.de(15), YearMonth(2028, 1), en(1, 0)))
        repo.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 10), pauta = Pauta.HorariosDiarios(listOf(h(9), h(21)))))
        gestion.actualizarVentana()
    }

    private suspend fun posponer(de: Instant, a: Instant) =
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(tomasRepo.todas().single { it.previsto == de }.id, a))
    private fun cambioDePauta(vararg horarios: Horario) = GestionTratamientos.Cambios("", "", false, null, Pauta.HorariosDiarios(horarios.toList()), null)
    private suspend fun previstosDeHoy() = tomasRepo.todas().map { it.previsto }.filter { it >= en(14, 0) && it < en(15, 0) }.sorted()

    /** Escenario «Cambio de pauta con una toma pospuesta» de F007: la pospuesta se borra y hoy hay una toma a las 10:30. También F009, D-160. */
    @Test
    fun f007_unCambioDePautaBorraLaTomaPospuestaComoLasDemasPendientes() = runTest {
        posponer(en(14, 9), en(14, 11))
        reloj.instante = en(14, 10)
        assertEquals(emptyList(), tratamientos.modificar("t", cambioDePauta(h(10, 30))))
        gestion.actualizarVentana()
        assertEquals(listOf(en(14, 10, 30)), previstosDeHoy())
    }

    /**
     * F009: un cambio de pauta borra las marcas de tomas pospuestas desde su entrada en vigor, para que la pauta nueva
     * genere tomas a esa hora; las de tomas eliminadas no cambian. También D-160, D-132.
     */
    @Test
    fun f009_unCambioDePautaSoloQuitaLasMarcasDeTomasPospuestas() = runTest {
        reloj.instante = en(14, 7)
        posponer(en(14, 9), en(14, 11))
        gestion.eliminar(tomasRepo.todas().single { it.previsto == en(14, 21) }.id)
        reloj.instante = en(14, 8)
        assertEquals(emptyList(), tratamientos.modificar("t", cambioDePauta(h(9), h(21), h(23))))
        gestion.actualizarVentana()
        assertEquals(listOf(en(14, 9), en(14, 23)), previstosDeHoy())
    }

    /** F009: al suspender, una toma pospuesta a una hora posterior se borra como las demás pendientes futuras. También D-160. */
    @Test
    fun f009_suspenderBorraUnaTomaPospuestaAUnaHoraFutura() = runTest {
        posponer(en(14, 9), en(14, 11))
        reloj.instante = en(14, 10)
        assertEquals(emptyList(), tratamientos.suspender("t", GestionTratamientos.PeticionSuspension(LocalDate(2026, 11, 14), null)))
        gestion.actualizarVentana()
        assertEquals(emptyList(), previstosDeHoy())
    }

    /** F009: al suspender, una toma pospuesta a una hora ya pasada queda pendiente, como las demás atrasadas. También D-119, D-160. */
    @Test
    fun f009_suspenderConservaUnaTomaPospuestaYaAtrasada() = runTest {
        posponer(en(14, 9), en(14, 9, 30))
        reloj.instante = en(14, 10)
        tratamientos.suspender("t", GestionTratamientos.PeticionSuspension(LocalDate(2026, 11, 14), null))
        gestion.actualizarVentana()
        assertEquals(listOf(en(14, 9, 30)), previstosDeHoy())
        assertEquals(EstadoToma.Pendiente, tomasRepo.todas().single { it.previsto == en(14, 9, 30) }.estado)
    }

    /** F009: al finalizar, una toma pospuesta a una hora posterior se borra como las demás pendientes futuras. También BR-026, D-160. */
    @Test
    fun f009_finalizarBorraUnaTomaPospuestaAUnaHoraFutura() = runTest {
        posponer(en(14, 9), en(14, 11))
        reloj.instante = en(14, 10)
        tratamientos.finalizar("t")
        gestion.actualizarVentana()
        assertEquals(emptyList(), previstosDeHoy())
    }
}

/**
 * Tests de reglas de eliminar un tratamiento finalizado desde su detalle (F009 «Eliminación»; BR-027a, BR-085,
 * D-186, D-187): qué borra, cuándo no se puede, cómo cambia la disponibilidad al resolver una toma y que intentar
 * volver a pendiente una de sus tomas no la cambia (D-198). El doble de tratamientos recibe las tomas y las
 * marcas del doble de tomas.
 */
class EliminarTratamientoReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(madrid)
    private val reloj = RelojFijo(en(14, 11))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomas.lista, tomas.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomas, tratamientos, botiquin, { "id${++n}" }, reloj)
    private val hoy = LocalDate(2026, 11, 14)
    private fun pauta(vararg horas: Int) = Pauta.HorariosDiarios(horas.map { Horario(LocalTime(it, 0), Cantidad.de(1)) })

    @BeforeTest
    fun preparar() = runTest {
        botiquin.insertarMedicamento(Medicamento("para", "g", DatosMedicamento("Paracetamol", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "para", Cantidad.de(20), YearMonth(2027, 1), Instant.parse("2026-11-01T00:00:00Z")))
        // «a» y «b»: dos tratamientos de Paracetamol de Ana, a las 08:00 y 09:00 y a las 10:00.
        tratamientos.insertar(Tratamiento("a", "ana", "para", hoy, pauta = pauta(8, 9)))
        tratamientos.insertar(Tratamiento("b", "ana", "para", hoy, pauta = pauta(10)))
        gestion.actualizarVentana()
    }

    private suspend fun tomaDe(tratamientoId: String, d: Int, hh: Int) =
        tomas.todas().single { it.tratamientoId == tratamientoId && it.previsto == en(d, hh) }

    private suspend fun de(tratamientoId: String) = tomas.todas().filter { it.tratamientoId == tratamientoId }

    private suspend fun aDemanda() = tratamientos.todos().single { it.aDemanda }.id

    /**
     * «a» con sus dos tomas de hoy resueltas (realizada y omitida), una marca de toma eliminada y finalizado a
     * las 11:00; «b» con una realizada; y una toma no pautada de Paracetamol de Ana.
     */
    private suspend fun finalizadoConHistorial() {
        gestion.realizar(tomaDe("a", 14, 8).id, en(14, 8), null)
        gestion.omitir(tomaDe("a", 14, 9).id)
        gestion.eliminar(tomaDe("a", 15, 8).id)
        assertTrue(("a" to en(15, 8)) in tomas.marcasEliminadas())
        gestion.realizar(tomaDe("b", 14, 10).id, en(14, 10), null)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.registrarNoPautada("ana", "para", Cantidad.de(1), en(14, 10, 30), null))
        tratamientos.finalizar("a", reloj.ahora())
    }

    /** También D-186. Escenario «Eliminar un tratamiento finalizado» de F009: dejan de existir el tratamiento y sus registros. */
    @Test
    fun br027a_eliminarUnFinalizadoBorraElTratamientoYTodasSusTomas() = runTest {
        finalizadoConHistorial()
        assertTrue(gestion.eliminarTratamiento("a"))
        assertTrue(tratamientos.todos().none { it.id == "a" })
        assertEquals(emptyList(), de("a"))
    }

    /** También D-132, D-186. Escenario «Eliminar un tratamiento finalizado» de F009: también sus marcas de tomas eliminadas. */
    @Test
    fun br027a_eliminarUnFinalizadoBorraSusMarcasDeTomasEliminadas() = runTest {
        finalizadoConHistorial()
        gestion.eliminarTratamiento("a")
        assertTrue(tomas.marcasEliminadas().none { it.first == "a" })
    }

    /** También BR-081, D-186. Escenario «Dos finalizados del mismo medicamento» de F009: el otro y su historial siguen igual. */
    @Test
    fun f009_eliminarUnFinalizadoNoCambiaOtroTratamientoDelMismoMiembroYMedicamento() = runTest {
        finalizadoConHistorial()
        tratamientos.finalizar("b", reloj.ahora())
        val otro = tratamientos.todos().single { it.id == "b" }
        val suHistorial = de("b")
        assertTrue(gestion.eliminarTratamiento("a"))
        assertEquals(otro, tratamientos.todos().single { it.id == "b" })
        assertEquals(suHistorial, de("b"))
    }

    /** También BR-088, D-152. Escenario «Las tomas no pautadas no se ven afectadas» de F009. */
    @Test
    fun f009_eliminarUnFinalizadoConservaLasTomasNoPautadasDelMismoMedicamento() = runTest {
        finalizadoConHistorial()
        val noPautadas = de(aDemanda())
        assertTrue(gestion.eliminarTratamiento("a"))
        assertEquals(noPautadas, de(aDemanda()))
    }

    /** También BR-027a, D-186. Escenario «Eliminar un tratamiento finalizado» de F009: las existencias no cambian. */
    @Test
    fun br085_eliminarUnTratamientoNoCambiaLasExistencias() = runTest {
        finalizadoConHistorial()
        val envases = botiquin.envasesDe("para")
        assertTrue(gestion.eliminarTratamiento("a"))
        assertEquals(envases, botiquin.envasesDe("para"))
    }

    /** También D-186. Escenario «Eliminar no disponible si no está finalizado» de F009: no se elimina nada. */
    @Test
    fun br027a_unTratamientoNoFinalizadoNoSeElimina() = runTest {
        gestion.realizar(tomaDe("a", 14, 8).id, en(14, 8), null)
        gestion.omitir(tomaDe("a", 14, 9).id)
        val antes = de("a")
        assertFalse(gestion.eliminarTratamiento("a"))
        assertTrue(tratamientos.todos().any { it.id == "a" })
        assertEquals(antes, de("a"))
    }

    /** También D-187(1). Escenario «Finalizado con tomas sin resolver» de F009: no se elimina nada. */
    @Test
    fun br027a_unFinalizadoConTomasSinResolverNoSeElimina() = runTest {
        gestion.realizar(tomaDe("a", 14, 8).id, en(14, 8), null)
        tratamientos.finalizar("a", reloj.ahora()) // la de las 09:00 sigue pendiente (atrasada)
        val antes = de("a")
        assertFalse(gestion.eliminarTratamiento("a"))
        assertTrue(tratamientos.todos().any { it.id == "a" })
        assertEquals(antes, de("a"))
    }

    /** También D-152, D-186. El «a demanda» no se elimina así, y sus tomas no pautadas siguen. */
    @Test
    fun br027a_elADemandaNoSeEliminaAsi() = runTest {
        finalizadoConHistorial()
        val id = aDemanda()
        assertFalse(gestion.eliminarTratamiento(id))
        assertTrue(tratamientos.todos().any { it.id == id })
        assertEquals(1, de(id).size)
    }

    /** También BR-085. Escenario «Eliminar un tratamiento sin historial» de F009: 0 registros y deja de existir. */
    @Test
    fun f009_unFinalizadoConSuHistorialLimpiadoSeEliminaConCeroRegistros() = runTest {
        finalizadoConHistorial()
        gestion.eliminarDelHistorial(de("a").map { it.id })
        assertEquals(EliminacionTratamiento.Posible(0), gestion.observarEliminacion("a").first())
        assertTrue(gestion.eliminarTratamiento("a"))
        assertTrue(tratamientos.todos().none { it.id == "a" })
    }

    /** También BR-027a, D-187(1). Escenario «Finalizado con tomas sin resolver» de F009, al registrar la pendiente. */
    @Test
    fun f009_eliminarSeHabilitaAlRegistrarLaTomaPendiente() = runTest {
        gestion.realizar(tomaDe("a", 14, 8).id, en(14, 8), null)
        tratamientos.finalizar("a", reloj.ahora())
        assertEquals(EliminacionTratamiento.TomasSinResolver, gestion.observarEliminacion("a").first())
        gestion.realizar(tomaDe("a", 14, 9).id, en(14, 9), null)
        assertEquals(EliminacionTratamiento.Posible(2), gestion.observarEliminacion("a").first())
    }

    /** También BR-027a, D-187(1). Escenario «Finalizado con tomas sin resolver» de F009, al omitir la pendiente. */
    @Test
    fun f009_eliminarSeHabilitaAlOmitirLaTomaPendiente() = runTest {
        gestion.realizar(tomaDe("a", 14, 8).id, en(14, 8), null)
        tratamientos.finalizar("a", reloj.ahora())
        assertEquals(EliminacionTratamiento.TomasSinResolver, gestion.observarEliminacion("a").first())
        gestion.omitir(tomaDe("a", 14, 9).id)
        assertEquals(EliminacionTratamiento.Posible(2), gestion.observarEliminacion("a").first())
    }

    /**
     * También BR-047, BR-027a, D-198. Escenario «Un tratamiento finalizado no ofrece «Volver a pendiente»» de F011
     * (sustituye a «Volver a pendiente una toma de un tratamiento finalizado»): la toma sigue realizada y «Eliminar»
     * del tratamiento sigue habilitado.
     */
    @Test
    fun f011_unTratamientoFinalizadoNoOfreceVolverAPendiente() = runTest {
        gestion.realizar(tomaDe("a", 14, 8).id, en(14, 8), null)
        gestion.realizar(tomaDe("a", 14, 9).id, en(14, 9), null)
        tratamientos.finalizar("a", en(14, 10))
        assertEquals(EliminacionTratamiento.Posible(2), gestion.observarEliminacion("a").first())
        assertFalse(gestion.volverAPendiente(tomaDe("a", 14, 9).id))
        assertEquals(EstadoToma.Realizada, tomaDe("a", 14, 9).estado)
        assertEquals(EliminacionTratamiento.Posible(2), gestion.observarEliminacion("a").first())
    }

    /** También D-187 (bloque). Escenario «Finalizado por fecha de fin» de F009: con el día actual del reloj. */
    @Test
    fun f009_eliminarSeHabilitaCuandoPasaLaFechaDeFin() = runTest {
        tratamientos.insertar(Tratamiento("c", "ana", "para", hoy, fin = hoy, pauta = pauta(8)))
        gestion.actualizarVentana()
        gestion.realizar(tomaDe("c", 14, 8).id, en(14, 8), null)
        assertEquals(EliminacionTratamiento.NoFinalizado, gestion.observarEliminacion("c").first())
        reloj.instante = en(15, 9)
        assertEquals(EliminacionTratamiento.Posible(1), gestion.observarEliminacion("c").first())
    }
}

/**
 * Tests de reglas de volver a pendiente una toma de un tratamiento finalizado (BR-047, D-198, D-199): la regla pura
 * `GestionTomas.admiteVolverAPendiente` y el rechazo en `analizarReversion` y `volverAPendiente`. Escenarios del
 * apartado «Omitir y corregir» de F007. Paracetamol de Ana, a las 09:00; el día actual es el 14 en Madrid.
 */
class VolverAPendienteFinalizadoReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(d: Int, hh: Int, mm: Int = 0, ss: Int = 0) = LocalDateTime(2026, 11, d, hh, mm, ss).toInstant(madrid)
    private fun dia(d: Int) = LocalDate(2026, 11, d)
    private val reloj = RelojFijo(en(14, 11))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomas.lista, tomas.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomas, tratamientos, botiquin, { "id${++n}" }, reloj)
    private val nueve = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad.de(1))))

    @BeforeTest
    fun preparar() = runTest {
        botiquin.insertarMedicamento(Medicamento("para", "g", DatosMedicamento("Paracetamol", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "para", Cantidad.de(20), YearMonth(2027, 1), Instant.parse("2026-11-01T00:00:00Z")))
    }

    // ---------- Regla pura (companion) ----------

    private fun paracetamol(fin: LocalDate? = null, finalizadoEn: Instant? = null, suspensiones: List<Suspension> = emptyList()) =
        Tratamiento("p", "ana", "para", dia(10), fin = fin, finalizadoEn = finalizadoEn, pauta = nueve, suspensiones = suspensiones)

    private fun toma(d: Int, estado: EstadoToma) =
        Toma("p-$d", "p", en(d, 9), Cantidad.de(1), "comprimido", estado, horaReal = if (estado == EstadoToma.Realizada) en(d, 9) else null)

    /** Suspendido desde el día 13 a las 12:00, hasta nuevo aviso. */
    private val suspension = Suspension("s", en(13, 12))

    /** También D-198(1). Escenario «Tratamiento finalizado sin volver a pendiente» de F007: finalizado hoy a las 10:00. */
    @Test
    fun br047_unaTomaDeUnTratamientoFinalizadoAManoNoAdmiteVolverAPendiente() {
        assertFalse(GestionTomas.admiteVolverAPendiente(toma(14, EstadoToma.Realizada), paracetamol(finalizadoEn = en(14, 10)), dia(14)))
    }

    /** También D-198(1): un tratamiento con su fecha de fin pasada está finalizado, como en la lista «Finalizados». */
    @Test
    fun br047_unaTomaDeUnTratamientoConLaFechaDeFinPasadaNoAdmiteVolverAPendiente() {
        assertFalse(GestionTomas.admiteVolverAPendiente(toma(13, EstadoToma.Realizada), paracetamol(fin = dia(13)), dia(14)))
    }

    /** También D-198(4). Escenario «Toma resuelta después de finalizar» de F007: tampoco una omitida. */
    @Test
    fun br047_unaOmitidaDeUnTratamientoFinalizadoNoAdmiteVolverAPendiente() {
        assertFalse(GestionTomas.admiteVolverAPendiente(toma(14, EstadoToma.Omitida), paracetamol(finalizadoEn = en(14, 10)), dia(14)))
    }

    /** También D-199 (bloque). Escenario «Último día de un tratamiento con fecha de fin» de F007: hoy es su fecha de fin. */
    @Test
    fun br047_elUltimoDiaDeUnTratamientoConFechaDeFinSusTomasAdmitenVolverAPendiente() {
        assertTrue(GestionTomas.admiteVolverAPendiente(toma(14, EstadoToma.Realizada), paracetamol(fin = dia(14)), dia(14)))
    }

    /** También D-199 (bloque). Escenario «Último día de un tratamiento con fecha de fin» de F007: desde el día siguiente, no. */
    @Test
    fun br047_desdeElDiaSiguienteASuFechaDeFinSusTomasNoAdmitenVolverAPendiente() {
        assertFalse(GestionTomas.admiteVolverAPendiente(toma(14, EstadoToma.Realizada), paracetamol(fin = dia(14)), dia(15)))
    }

    /** También D-199(2). Escenario «Suspendido con la fecha de fin pasada» de F007: fin ayer y suspendido. */
    @Test
    fun br047_unSuspendidoConLaFechaDeFinPasadaNoAdmiteVolverAPendiente() {
        val t = paracetamol(fin = dia(13), suspensiones = listOf(suspension))
        assertFalse(GestionTomas.admiteVolverAPendiente(toma(13, EstadoToma.Realizada), t, dia(14)))
    }

    /** También D-198(5), D-199(2). Escenario «Volver a pendiente en un tratamiento suspendido» de F007: sin fin y con fin futuro. */
    @Test
    fun br047_unSuspendidoSinFechaDeFinPasadaAdmiteVolverAPendiente() {
        assertTrue(GestionTomas.admiteVolverAPendiente(toma(13, EstadoToma.Realizada), paracetamol(suspensiones = listOf(suspension)), dia(14)))
        assertTrue(GestionTomas.admiteVolverAPendiente(toma(13, EstadoToma.Realizada), paracetamol(fin = dia(20), suspensiones = listOf(suspension)), dia(14)))
    }

    /** Regresión de F007 «Corregir realizada» y «Omitir»: en un tratamiento activo, una realizada y una omitida pueden volver a pendiente. */
    @Test
    fun br047_unaTomaResueltaDeUnTratamientoActivoAdmiteVolverAPendiente() {
        assertTrue(GestionTomas.admiteVolverAPendiente(toma(14, EstadoToma.Realizada), paracetamol(), dia(14)))
        assertTrue(GestionTomas.admiteVolverAPendiente(toma(14, EstadoToma.Omitida), paracetamol(), dia(14)))
    }

    /** BR-047: solo una realizada u omitida vuelve a pendiente; una pendiente no. */
    @Test
    fun br047_unaTomaPendienteNoAdmiteVolverAPendiente() {
        assertFalse(GestionTomas.admiteVolverAPendiente(toma(14, EstadoToma.Pendiente), paracetamol(), dia(14)))
    }

    // ---------- Con GestionTomas ----------

    private suspend fun crear(t: Tratamiento) {
        tratamientos.insertar(t)
        gestion.actualizarVentana()
    }

    private suspend fun tomaDe(d: Int) = tomas.todas().single { it.tratamientoId == "p" && it.previsto == en(d, 9) }
    private suspend fun existencias() = botiquin.envasesDe("para").single().cantidad

    /** Activo desde hoy con la toma de las 09:00 realizada a las 09:00 y finalizado hoy a las 10:00. */
    private suspend fun finalizadoConRealizada(): Toma {
        crear(Tratamiento("p", "ana", "para", dia(14), pauta = nueve))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaDe(14).id, en(14, 9), null))
        tratamientos.finalizar("p", en(14, 10))
        return tomaDe(14)
    }

    /**
     * También D-198(2), D-198(4). Escenario «Tratamiento finalizado sin volver a pendiente» de F007: volver a
     * pendiente se rechaza y la toma, su consumo y las existencias no cambian.
     */
    @Test
    fun br047_volverAPendienteUnaRealizadaDeUnFinalizadoSeRechazaSinCambiarNada() = runTest {
        val realizada = finalizadoConRealizada()
        val consumos = tomas.consumos.toList()
        assertEquals(Cantidad.de(19), existencias())
        assertFalse(gestion.volverAPendiente(realizada.id))
        assertEquals(realizada, tomaDe(14))
        assertEquals(consumos, tomas.consumos.toList())
        assertEquals(Cantidad.de(19), existencias())
    }

    /** También D-198(2), D-199(3): el análisis de la reversión indica el motivo del rechazo, sin devoluciones. */
    @Test
    fun br047_analizarLaReversionDeUnaTomaDeUnFinalizadoIndicaTratamientoFinalizado() = runTest {
        val realizada = finalizadoConRealizada()
        val r = assertNotNull(gestion.analizarReversion(realizada.id))
        assertTrue(r.tratamientoFinalizado)
        assertEquals(null, r.bloqueadaPor)
        assertEquals(emptyList(), r.devoluciones)
        assertEquals(emptyList(), r.perdidas)
    }

    /**
     * También D-187, D-198(4). Escenario «Toma resuelta después de finalizar» de F007: la toma de las 09:00 seguía
     * pendiente al finalizar a las 11:00; se omite y ya no vuelve a pendiente.
     */
    @Test
    fun br047_unaTomaOmitidaDespuesDeFinalizarNoVuelveAPendiente() = runTest {
        crear(Tratamiento("p", "ana", "para", dia(14), pauta = nueve))
        tratamientos.finalizar("p", en(14, 11))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.omitir(tomaDe(14).id))
        assertFalse(gestion.volverAPendiente(tomaDe(14).id))
        assertEquals(EstadoToma.Omitida, tomaDe(14).estado)
    }

    /** También D-199(5), D-128. Escenario «Toma resuelta después de finalizar» de F007: el apunte sigue siendo editable. */
    @Test
    fun f007_elApunteDeUnaTomaDeUnTratamientoFinalizadoSigueEditable() = runTest {
        val realizada = finalizadoConRealizada()
        assertEquals(null, gestion.cambiarApunte(realizada.id, "38,2 °C"))
        assertEquals("38,2 °C", tomaDe(14).apunte)
    }

    /** También D-199 (bloque). Escenario «Último día de un tratamiento con fecha de fin» de F007: a las 23:59:59 aún vuelve. */
    @Test
    fun br047_elUltimoDiaDeUnTratamientoConFechaDeFinLaTomaVuelveAPendiente() = runTest {
        crear(Tratamiento("p", "ana", "para", dia(14), fin = dia(14), pauta = nueve))
        gestion.realizar(tomaDe(14).id, en(14, 9), null)
        reloj.instante = en(14, 23, 59, 59)
        assertTrue(gestion.volverAPendiente(tomaDe(14).id))
        assertEquals(EstadoToma.Pendiente, tomaDe(14).estado)
    }

    /** También D-199 (bloque). Escenario «Último día de un tratamiento con fecha de fin» de F007: desde las 00:00 de mañana, no. */
    @Test
    fun br047_desdeLasCeroHorasDelDiaSiguienteASuFechaDeFinLaTomaNoVuelveAPendiente() = runTest {
        crear(Tratamiento("p", "ana", "para", dia(14), fin = dia(14), pauta = nueve))
        gestion.realizar(tomaDe(14).id, en(14, 9), null)
        reloj.instante = en(15, 0)
        assertFalse(gestion.volverAPendiente(tomaDe(14).id))
        assertEquals(EstadoToma.Realizada, tomaDe(14).estado)
    }

    /** Toma de ayer (día 13) realizada y tratamiento suspendido ayer a las 12:00; el reloj pasa a hoy a las 11:00. */
    private suspend fun suspendidoConRealizadaDeAyer(fin: LocalDate?): Toma {
        reloj.instante = en(13, 10)
        crear(Tratamiento("p", "ana", "para", dia(13), fin = fin, pauta = nueve))
        gestion.realizar(tomaDe(13).id, en(13, 9), null)
        tratamientos.suspender("p", suspension)
        reloj.instante = en(14, 11)
        return tomaDe(13)
    }

    /** También D-199(2). Escenario «Suspendido con la fecha de fin pasada» de F007. */
    @Test
    fun br047_volverAPendienteEnUnSuspendidoConLaFechaDeFinPasadaSeRechaza() = runTest {
        val realizada = suspendidoConRealizadaDeAyer(fin = dia(13))
        assertFalse(gestion.volverAPendiente(realizada.id))
        assertEquals(EstadoToma.Realizada, tomaDe(13).estado)
    }

    /** También D-198(5). Escenario «Volver a pendiente en un tratamiento suspendido» de F007 (regresión). */
    @Test
    fun br047_volverAPendienteEnUnSuspendidoSinFechaDeFinPasadaFunciona() = runTest {
        val realizada = suspendidoConRealizadaDeAyer(fin = null)
        assertTrue(gestion.volverAPendiente(realizada.id))
        assertEquals(EstadoToma.Pendiente, tomaDe(13).estado)
    }
}

/**
 * Tests de reglas del cambio de zona con la toma del día ya resuelta o atrasada (BR-036c, D-231): un horario de un
 * día que ya tenía su toma no vuelve a generarse ese día en la nueva zona. Escenarios del apartado «Cambio de zona
 * horaria» de F005. En noviembre, Lisboa está una hora por detrás de Madrid, Azores dos, Los Ángeles nueve y Moscú
 * dos por delante. Los avisos se comprueban con `PlanAvisos.calcular` sobre las tomas guardadas (ADR-004).
 */
class CambioDeZonaConTomaResueltaReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val lisboa = TimeZone.of("Europe/Lisbon")
    private val azores = TimeZone.of("Atlantic/Azores")
    private val losAngeles = TimeZone.of("America/Los_Angeles")
    private val moscu = TimeZone.of("Europe/Moscow")
    private fun en(zona: TimeZone, d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 11, d, hh, mm).toInstant(zona)
    private val reloj = RelojFijo(en(madrid, 14, 12, 0), madrid)
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val repo = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private val miembros = RepositorioMiembrosEnMemoria()
    private var n = 0
    private val ids = { "id${++n}" }
    private val tratamientos = GestionTratamientos(repo, miembros, botiquin, ids, reloj)
    private val gestion = GestionTomas(tomasRepo, repo, botiquin, ids, reloj)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad.de(1))
    private fun franja() =
        es.botifam.dominio.grupo.FranjaAlarma.crear(true, LocalTime(0, 0), LocalTime(23, 59)).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }
    private fun escalado() =
        es.botifam.dominio.grupo.Escalado.crear(true, 15).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }

    @BeforeTest
    fun preparar() = runTest {
        miembros.insertar(Miembro("ana", "g", Nombre.crear("Ana").valorValido()))
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "ibu", Cantidad.de(15), YearMonth(2028, 1), en(madrid, 1, 0)))
    }

    /** Tratamiento diario, con alarma, desde el día `inicio`, y su ventana en Madrid a la hora del reloj. */
    private suspend fun diaria(hh: Int, mm: Int, inicio: Int = 14) {
        repo.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, inicio), pauta = Pauta.HorariosDiarios(listOf(h(hh, mm))), conAlarma = true))
        gestion.actualizarVentana()
    }

    private suspend fun tomaEn(instante: Instant) = tomasRepo.todas().single { it.tratamientoId == "t" && it.previsto == instante }
    private suspend fun previstos() = tomasRepo.todas().filter { it.tratamientoId == "t" }.map { it.previsto }

    /** Cambia el reloj a `zona` en el instante `ahora` y aplica el cambio de zona desde `anterior`. */
    private suspend fun cambiarZona(ahora: Instant, anterior: TimeZone, zona: TimeZone) {
        reloj.instante = ahora
        reloj.tz = zona
        gestion.recolocarPorCambioDeZona(anterior)
    }

    private suspend fun avisos() = PlanAvisos.calcular(
        tomasRepo.todas(), repo.todos(), reloj.ahora(), reloj.zona(), AjustesAlarma(franja(), escalado()), alarmaDisponible = true,
    )

    /** La toma de hoy a las 12:30 de Madrid realizada a las 12:35, y a las 12:41 de Madrid el paso a Lisboa. */
    private suspend fun realizadaYAlOeste() {
        diaria(12, 30)
        reloj.instante = en(madrid, 14, 12, 35)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(madrid, 14, 12, 30)).id, en(madrid, 14, 12, 35), null))
        cambiarZona(en(madrid, 14, 12, 41), madrid, lisboa)
    }

    /**
     * Escenario «Cambio de zona hacia el oeste con la toma del día ya realizada» de F005: hoy no aparece otra toma a
     * las 12:30 de Lisboa, ni aviso ni alarma de hoy; mañana corresponde a las 12:30 de Lisboa; y una nueva
     * actualización de la ventana no la hace aparecer. También BR-036c, D-231(1)(2), ADR-004.
     */
    @Test
    fun d231_unaTomaRealizadaNoSeRepiteHoyAlCambiarDeZonaHaciaElOeste() = runTest {
        realizadaYAlOeste()
        assertTrue(en(lisboa, 14, 12, 30) !in previstos())
        val deHoy = tomasRepo.todas().filter { it.tratamientoId == "t" && it.previsto < en(lisboa, 15, 0) }.map { it.id }.toSet()
        assertTrue(avisos().none { it.tomaId in deHoy || it.instante == en(lisboa, 14, 12, 30) })
        assertTrue(en(lisboa, 15, 12, 30) in previstos())
        assertTrue(en(madrid, 15, 12, 30) !in previstos())
        gestion.actualizarVentana()
        assertTrue(en(lisboa, 14, 12, 30) !in previstos())
    }

    /**
     * Escenario «Cambio de zona hacia el oeste con la toma del día pospuesta y realizada» de F005: no aparece otra
     * toma hoy a las 12:30 ni a las 12:40 de Lisboa. También BR-036c, D-160, D-231(1).
     */
    @Test
    fun d231_unaTomaPospuestaYRealizadaNoSeRepiteHoyAlCambiarDeZona() = runTest {
        diaria(12, 30)
        reloj.instante = en(madrid, 14, 12, 32)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(tomaEn(en(madrid, 14, 12, 30)).id, en(madrid, 14, 12, 40)))
        reloj.instante = en(madrid, 14, 12, 40)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(madrid, 14, 12, 40)).id, en(madrid, 14, 12, 40), null))
        cambiarZona(en(madrid, 14, 12, 41), madrid, lisboa)
        assertTrue(en(lisboa, 14, 12, 30) !in previstos())
        assertTrue(en(lisboa, 14, 12, 40) !in previstos())
    }

    /**
     * Escenario «Cambio de zona hacia el oeste con la toma del día atrasada» de F005: la atrasada sigue en su instante
     * (11:30 de Lisboa), no aparece otra toma hoy a las 12:30 de Lisboa y no hay aviso ni alarma a esa hora.
     * También BR-036c, D-231(1)(3), ADR-004.
     */
    @Test
    fun d231_unaTomaAtrasadaSigueEnSuInstanteYNoSeRepiteHoyAlCambiarDeZona() = runTest {
        diaria(12, 30)
        cambiarZona(en(madrid, 14, 12, 41), madrid, lisboa)
        val atrasada = tomaEn(en(lisboa, 14, 11, 30))
        assertEquals(EstadoToma.Pendiente, atrasada.estado)
        assertTrue(en(lisboa, 14, 12, 30) !in previstos())
        assertTrue(avisos().none { it.instante == en(lisboa, 14, 12, 30) })
    }

    /**
     * Escenario «Cambio de zona hacia el oeste con la toma del día eliminada» de F005: aunque su marca ya ha pasado,
     * no aparece otra toma hoy a las 12:30 de Lisboa. También BR-087, D-132, D-151, D-231(1).
     */
    @Test
    fun d231_unaTomaEliminadaCuyaMarcaYaPasoNoReapareceHoyAlCambiarDeZona() = runTest {
        diaria(12, 30)
        reloj.instante = en(madrid, 14, 12, 35)
        assertTrue(gestion.eliminar(tomaEn(en(madrid, 14, 12, 30)).id))
        cambiarZona(en(madrid, 14, 12, 41), madrid, lisboa)
        assertTrue(en(lisboa, 14, 12, 30) !in previstos())
    }

    /**
     * Escenario «Cambio de zona hacia el oeste con la toma del día omitida» de F005: no aparece otra toma hoy a las
     * 12:30 de Lisboa. También BR-045, D-231(1).
     */
    @Test
    fun d231_unaTomaOmitidaNoSeRepiteHoyAlCambiarDeZona() = runTest {
        diaria(12, 30)
        reloj.instante = en(madrid, 14, 12, 35)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.omitir(tomaEn(en(madrid, 14, 12, 30)).id))
        cambiarZona(en(madrid, 14, 12, 41), madrid, lisboa)
        assertTrue(en(lisboa, 14, 12, 30) !in previstos())
    }

    /**
     * Escenario «Cambio de zona hacia el oeste que cruza el día» de F005: el 27 a las 08:30 de Madrid (las 23:30 del
     * 26 en Los Ángeles), con las tomas del 26 y el 27 realizadas, no aparece otra toma el 26 ni el 27 a las 08:00
     * de Los Ángeles, y el 28 corresponde a las 08:00 de Los Ángeles. También BR-036c, D-231(1).
     */
    @Test
    fun d231_unCambioDeZonaQueCruzaElDiaNoRepiteLasTomasRealizadas() = runTest {
        reloj.instante = en(madrid, 26, 8, 30)
        diaria(8, 0, inicio = 26)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(madrid, 26, 8)).id, en(madrid, 26, 8, 5), null))
        reloj.instante = en(madrid, 27, 8, 20)
        gestion.actualizarVentana()
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(madrid, 27, 8)).id, en(madrid, 27, 8, 10), null))
        cambiarZona(en(madrid, 27, 8, 30), madrid, losAngeles)
        assertTrue(en(losAngeles, 26, 8) !in previstos())
        assertTrue(en(losAngeles, 27, 8) !in previstos())
        assertTrue(en(losAngeles, 28, 8) in previstos())
    }

    /**
     * Escenario «Dos cambios de zona seguidos hacia el oeste» de F005: tras pasar de Lisboa a Azores a las 12:50 de
     * Lisboa, no aparece otra toma hoy a las 12:30 de Azores; y al volver a Madrid, hoy solo está la realizada.
     * También BR-036c, D-231(2).
     */
    @Test
    fun d231_dosCambiosDeZonaSeguidosYLaVueltaNoRepitenLaTomaRealizada() = runTest {
        realizadaYAlOeste()
        val realizada = tomaEn(en(madrid, 14, 12, 30))
        cambiarZona(en(lisboa, 14, 12, 50), lisboa, azores)
        assertTrue(en(azores, 14, 12, 30) !in previstos())
        cambiarZona(en(azores, 14, 12, 55), azores, madrid)
        val deHoy = tomasRepo.todas().filter { it.tratamientoId == "t" && it.previsto >= en(madrid, 14, 0) && it.previsto < en(madrid, 15, 0) }
        assertEquals(listOf(realizada.id), deHoy.map { it.id })
        assertEquals(EstadoToma.Realizada, deHoy.single().estado)
    }

    /**
     * Escenario «Toma resuelta que vuelve a pendiente tras el cambio de zona» de F005: queda atrasada en su instante
     * (11:30 de Lisboa) y, también tras completar la ventana, no aparece otra toma hoy a las 12:30 de Lisboa.
     * También BR-047, D-231(3).
     */
    @Test
    fun d231_unaTomaQueVuelveAPendienteTrasElCambioDeZonaQuedaAtrasadaYNoSeRepite() = runTest {
        realizadaYAlOeste()
        val realizada = tomaEn(en(madrid, 14, 12, 30))
        assertTrue(gestion.volverAPendiente(realizada.id))
        gestion.actualizarVentana()
        val atrasada = tomasRepo.todas().single { it.id == realizada.id }
        assertEquals(EstadoToma.Pendiente, atrasada.estado)
        assertEquals(en(lisboa, 14, 11, 30), atrasada.previsto)
        assertTrue(atrasada.previsto < reloj.ahora())
        assertTrue(en(lisboa, 14, 12, 30) !in previstos())
    }

    /**
     * Escenario «Cambio de pauta tras el cambio de zona con la toma del día ya realizada» de F005: a las 11:45 de
     * Lisboa la pauta cambia desde ese momento a las 12:30 y las 20:00, y hoy hay tomas a esas horas de Lisboa.
     * También BR-033, D-231(4).
     */
    @Test
    fun d231_unCambioDePautaTrasElCambioDeZonaGeneraSusTomasDeHoy() = runTest {
        realizadaYAlOeste()
        reloj.instante = en(lisboa, 14, 11, 45)
        val cambio = GestionTratamientos.Cambios("", "", true, null, Pauta.HorariosDiarios(listOf(h(12, 30), h(20))), null)
        assertEquals(emptyList(), tratamientos.modificar("t", cambio))
        gestion.actualizarVentana()
        assertTrue(en(lisboa, 14, 12, 30) in previstos())
        assertTrue(en(lisboa, 14, 20) in previstos())
    }

    /**
     * Escenario «Cambio de zona hacia el este con la toma del día pendiente» de F005: a las 11:00 de Madrid (13:00 de
     * Moscú), la toma pasa a las 12:30 de Moscú, ya atrasada. También BR-036c, D-231.
     */
    @Test
    fun br036c_alEsteLaTomaPendienteDelDiaPasaASuHoraLocalYaAtrasada() = runTest {
        reloj.instante = en(madrid, 14, 11)
        diaria(12, 30)
        cambiarZona(en(madrid, 14, 11), madrid, moscu)
        val toma = tomaEn(en(moscu, 14, 12, 30))
        assertEquals(EstadoToma.Pendiente, toma.estado)
        assertTrue(toma.previsto < reloj.ahora())
        assertTrue(en(madrid, 14, 12, 30) !in previstos())
    }
}

/**
 * Tests de reglas del cambio de zona con la toma del día desplazada por el adelanto estacional (BR-036c, D-235): su
 * horario es la hora de la pauta, no la desplazada. Escenarios del apartado «Cambio de zona horaria» de F005. El
 * 28-03-2027 Madrid adelanta la hora (las 02:30 no existen y la toma cae a las 03:30, 01:30 UTC, D-032, BR-036a);
 * Reikiavik sigue en UTC, dos horas menos ese día. Los avisos se comprueban con `PlanAvisos.calcular` (ADR-004).
 */
class CambioDeZonaConTomaDesplazadaReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val reikiavik = TimeZone.of("Atlantic/Reykjavik")
    private fun en(zona: TimeZone, d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2027, 3, d, hh, mm).toInstant(zona)
    private val reloj = RelojFijo(en(madrid, 28, 1, 0), madrid)
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val repo = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private val miembros = RepositorioMiembrosEnMemoria()
    private var n = 0
    private val ids = { "id${++n}" }
    private val gestion = GestionTomas(tomasRepo, repo, botiquin, ids, reloj)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad.de(1))
    private fun franja() =
        es.botifam.dominio.grupo.FranjaAlarma.crear(true, LocalTime(0, 0), LocalTime(23, 59)).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }
    private fun escalado() =
        es.botifam.dominio.grupo.Escalado.crear(true, 15).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }

    @BeforeTest
    fun preparar() = runTest {
        miembros.insertar(Miembro("ana", "g", Nombre.crear("Ana").valorValido()))
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "ibu", Cantidad.de(15), YearMonth(2028, 1), en(madrid, 1, 0)))
    }

    /** Tratamiento diario a las 02:30, con alarma, desde el 28, y su ventana en la zona y a la hora del reloj. */
    private suspend fun diaria0230() {
        repo.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2027, 3, 28), pauta = Pauta.HorariosDiarios(listOf(h(2, 30))), conAlarma = true))
        gestion.actualizarVentana()
    }

    private suspend fun tomaEn(instante: Instant) = tomasRepo.todas().single { it.tratamientoId == "t" && it.previsto == instante }
    private suspend fun previstos() = tomasRepo.todas().filter { it.tratamientoId == "t" }.map { it.previsto }

    /** Cambia el reloj a `zona` en el instante `ahora` y aplica el cambio de zona desde `anterior`. */
    private suspend fun cambiarZona(ahora: Instant, anterior: TimeZone, zona: TimeZone) {
        reloj.instante = ahora
        reloj.tz = zona
        gestion.recolocarPorCambioDeZona(anterior)
    }

    private suspend fun avisos() = PlanAvisos.calcular(
        tomasRepo.todas(), repo.todos(), reloj.ahora(), reloj.zona(), AjustesAlarma(franja(), escalado()), alarmaDisponible = true,
    )

    /** La toma de hoy, desplazada a las 03:30 de Madrid (01:30 UTC), comprobada antes de resolverla. */
    private suspend fun tomaDesplazadaDeHoy(): Toma {
        diaria0230()
        assertEquals(en(madrid, 28, 3, 30), en(madrid, 28, 2, 30)) // D-032: las 02:30 de Madrid no existen ese día
        assertEquals(Instant.parse("2027-03-28T01:30:00Z"), en(madrid, 28, 3, 30))
        return tomaEn(en(madrid, 28, 3, 30))
    }

    /**
     * Escenario «Cambio de zona con la toma del día desplazada por el adelanto estacional y realizada» de F005:
     * realizada a las 03:35 de Madrid y paso a Reikiavik a las 03:40 de Madrid; hoy no aparece otra toma a las 02:30
     * de Reikiavik, tampoco al completar de nuevo la ventana; mañana corresponde a las 02:30 de Reikiavik; y al volver a
     * Madrid hoy solo está la realizada. También BR-036c, BR-036a, D-032, D-231(1)(2), D-235(1)(2)(3).
     */
    @Test
    fun d235_unaTomaDesplazadaYRealizadaNoSeRepiteHoyAlCambiarDeZona() = runTest {
        val toma = tomaDesplazadaDeHoy()
        reloj.instante = en(madrid, 28, 3, 35)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(toma.id, en(madrid, 28, 3, 35), null))
        cambiarZona(en(madrid, 28, 3, 40), madrid, reikiavik)
        assertTrue(en(reikiavik, 28, 2, 30) !in previstos())
        assertTrue(en(reikiavik, 29, 2, 30) in previstos())
        gestion.actualizarVentana()
        assertTrue(en(reikiavik, 28, 2, 30) !in previstos())
        cambiarZona(en(reikiavik, 28, 1, 50), reikiavik, madrid)
        val deHoy = tomasRepo.todas().filter { it.tratamientoId == "t" && it.previsto >= en(madrid, 28, 0) && it.previsto < en(madrid, 29, 0) }
        assertEquals(listOf(toma.id), deHoy.map { it.id })
        assertEquals(EstadoToma.Realizada, deHoy.single().estado)
    }

    /**
     * Escenario «Cambio de zona con la toma del día desplazada por el adelanto estacional y atrasada» de F005: a las
     * 03:40 de Madrid la toma sigue pendiente; tras pasar a Reikiavik sigue en su instante (01:30 de Reikiavik), no
     * aparece otra toma hoy a las 02:30 de Reikiavik y no hay aviso ni alarma a esa hora. También BR-036c, BR-036a,
     * D-231(1)(3), D-235(1)(2), ADR-004.
     */
    @Test
    fun d235_unaTomaDesplazadaYAtrasadaSigueEnSuInstanteYNoSeRepiteHoy() = runTest {
        val toma = tomaDesplazadaDeHoy()
        cambiarZona(en(madrid, 28, 3, 40), madrid, reikiavik)
        val atrasada = tomaEn(en(reikiavik, 28, 1, 30))
        assertEquals(toma.id, atrasada.id)
        assertEquals(EstadoToma.Pendiente, atrasada.estado)
        assertTrue(en(reikiavik, 28, 2, 30) !in previstos())
        assertTrue(avisos().none { it.instante == en(reikiavik, 28, 2, 30) })
    }

    /**
     * Escenario «Cambio de zona con la toma del día desplazada por el adelanto estacional y omitida» de F005: hoy no
     * aparece otra toma a las 02:30 de Reikiavik. También BR-036c, BR-045, D-231(1), D-235(1)(2).
     */
    @Test
    fun d235_unaTomaDesplazadaYOmitidaNoSeRepiteHoyAlCambiarDeZona() = runTest {
        val toma = tomaDesplazadaDeHoy()
        reloj.instante = en(madrid, 28, 3, 35)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.omitir(toma.id))
        cambiarZona(en(madrid, 28, 3, 40), madrid, reikiavik)
        assertTrue(en(reikiavik, 28, 2, 30) !in previstos())
    }

    /**
     * Escenario «Cambio de zona con la toma del día desplazada por el adelanto estacional y eliminada» de F005: con la
     * marca que deja la eliminación, hoy no aparece otra toma a las 02:30 de Reikiavik ni hay aviso ni alarma a esa
     * hora. También BR-036c, BR-087, D-151, D-231(1), D-235(1)(2), ADR-004.
     */
    @Test
    fun d235_unaTomaDesplazadaYEliminadaNoReapareceHoyAlCambiarDeZona() = runTest {
        val toma = tomaDesplazadaDeHoy()
        reloj.instante = en(madrid, 28, 3, 35)
        assertTrue(gestion.eliminar(toma.id))
        cambiarZona(en(madrid, 28, 3, 40), madrid, reikiavik)
        assertTrue(en(reikiavik, 28, 2, 30) !in previstos())
        assertTrue(avisos().none { it.instante == en(reikiavik, 28, 2, 30) })
    }

    /**
     * Escenario «Cambio de zona con la toma del día desplazada por el adelanto estacional y pospuesta» de F005:
     * pospuesta a las 04:30 de Madrid, al pasar a Reikiavik a las 03:40 de Madrid pasa a las 04:30 de Reikiavik; hoy no
     * aparece otra toma a las 02:30 de Reikiavik ni hay aviso ni alarma a esa hora. También BR-036c, BR-046b, D-160,
     * D-235(1)(2), ADR-004.
     */
    @Test
    fun d235_unaTomaDesplazadaYPospuestaPasaASuHoraLocalYNoSeRepiteHoy() = runTest {
        val toma = tomaDesplazadaDeHoy()
        reloj.instante = en(madrid, 28, 3, 32)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(toma.id, en(madrid, 28, 4, 30)))
        cambiarZona(en(madrid, 28, 3, 40), madrid, reikiavik)
        val pospuesta = tomasRepo.todas().single { it.id == toma.id }
        assertEquals(en(reikiavik, 28, 4, 30), pospuesta.previsto)
        assertTrue(en(reikiavik, 28, 2, 30) !in previstos())
        assertTrue(avisos().none { it.instante == en(reikiavik, 28, 2, 30) })
    }

    /**
     * Escenario «Cambio de zona hacia una zona con adelanto estacional ese día» de F005: pauta de las 02:30 en
     * Reikiavik, realizada a las 02:35 y paso a Madrid a las 02:40 de Reikiavik; hoy no aparece otra toma a las 03:30
     * de Madrid, la hora a la que Madrid desplaza las 02:30, ni pendiente ni atrasada; mañana corresponde a las 02:30
     * de Madrid. Regresión. También BR-036c, BR-036a, D-032, D-231(1), D-235(1).
     */
    @Test
    fun d235_haciaUnaZonaConAdelantoEstacionalLaTomaRealizadaNoSeRepiteHoy() = runTest {
        reloj.instante = en(reikiavik, 28, 0, 0)
        reloj.tz = reikiavik
        diaria0230()
        val toma = tomaEn(en(reikiavik, 28, 2, 30))
        reloj.instante = en(reikiavik, 28, 2, 35)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(toma.id, en(reikiavik, 28, 2, 35), null))
        cambiarZona(en(reikiavik, 28, 2, 40), reikiavik, madrid)
        assertTrue(tomasRepo.todas().none { it.tratamientoId == "t" && it.id != toma.id && it.previsto == en(madrid, 28, 3, 30) })
        assertTrue(en(madrid, 29, 2, 30) in previstos())
    }
}

/**
 * Tests de reglas de las marcas de tomas eliminadas y el cambio de zona (BR-087, D-236, ADR-002). Escenarios
 * «Marcas de tomas eliminadas» de F011 y «Eliminar una atrasada de ayer antes de viajar al oeste» de F007. Hoy es el
 * 14-11-2026 en Madrid salvo que se diga otra cosa. En noviembre, Nueva York está seis horas por detrás de Madrid,
 * Lisboa una y Azores dos. Las marcas se leen con `marcasEliminadas()`; el doble imita el disparador de D-160.
 */
class MarcasDeTomasEliminadasReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val nuevaYork = TimeZone.of("America/New_York")
    private val lisboa = TimeZone.of("Europe/Lisbon")
    private val azores = TimeZone.of("Atlantic/Azores")
    private fun en(d: Int, hh: Int, mm: Int = 0, zona: TimeZone = madrid, mes: Int = 11) =
        LocalDateTime(2026, mes, d, hh, mm).toInstant(zona)
    private val reloj = RelojFijo(en(14, 11), madrid)
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val repo = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomasRepo, repo, botiquin, { "id${++n}" }, reloj)

    @BeforeTest
    fun preparar() = runTest {
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "ibu", Cantidad.de(50), YearMonth(2028, 1), en(1, 0, mes = 10)))
    }

    /** Tratamiento «t» diario a `hh:mm` desde `inicio`, y su ventana a la hora del reloj. */
    private suspend fun diaria(hh: Int, mm: Int, inicio: LocalDate) {
        repo.insertar(Tratamiento("t", "ana", "ibu", inicio, pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(hh, mm), Cantidad.de(1))))))
        gestion.actualizarVentana()
    }

    private suspend fun tomaEn(instante: Instant) = tomasRepo.todas().single { it.tratamientoId == "t" && it.previsto == instante }
    private suspend fun previstos() = tomasRepo.todas().filter { it.tratamientoId == "t" }.map { it.previsto }
    private suspend fun marcas() = tomasRepo.marcasEliminadas().filter { it.first == "t" }.map { it.second }

    /** Cambia el reloj a `zona` sin mover el instante y aplica el cambio de zona desde `anterior`, como el receptor. */
    private suspend fun cambiarZona(anterior: TimeZone, zona: TimeZone) {
        reloj.tz = zona
        gestion.recolocarPorCambioDeZona(anterior)
    }

    /** Pone el reloj en `instante` y completa la ventana, como al abrir la app ese día. */
    private suspend fun abrirEn(instante: Instant) {
        reloj.instante = instante
        gestion.actualizarVentana()
    }

    /** La toma diaria de las 23:00 del 13-11 realizada a las 23:05 y eliminada del historial a las 00:30 del 14-11. */
    private suspend fun realizadaDeAyerYEliminada() {
        reloj.instante = en(13, 22)
        diaria(23, 0, LocalDate(2026, 11, 13))
        reloj.instante = en(13, 23, 5)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(13, 23)).id, en(13, 23, 5), null))
        abrirEn(en(14, 0, 30))
        assertEquals(1, gestion.eliminarDelHistorial(listOf(tomaEn(en(13, 23)).id)))
    }

    /** La toma del 13-11 pospuesta de las 23:00 a las 23:30, realizada y eliminada del historial a las 00:30 del 14-11. */
    private suspend fun pospuestaDeAyerYEliminada() {
        reloj.instante = en(13, 22)
        diaria(23, 0, LocalDate(2026, 11, 13))
        reloj.instante = en(13, 23, 10)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(tomaEn(en(13, 23)).id, en(13, 23, 30)))
        reloj.instante = en(13, 23, 35)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(13, 23, 30)).id, en(13, 23, 35), null))
        abrirEn(en(14, 0, 30))
        assertEquals(1, gestion.eliminarDelHistorial(listOf(tomaEn(en(13, 23, 30)).id)))
    }

    /**
     * Escenario «Eliminar una toma de ayer antes de viajar al oeste» de F011: a las 00:30 de Madrid son las 18:30 del
     * 13-11 en Nueva York, y no aparece otra toma a las 23:00 del 13-11 de Nueva York (issue #74). También D-236(1),
     * D-231, BR-036c.
     */
    @Test
    fun br087_unaTomaDeAyerEliminadaNoReapareceTrasViajarAlOeste() = runTest {
        realizadaDeAyerYEliminada()
        cambiarZona(madrid, nuevaYork)
        assertTrue(en(13, 23, zona = nuevaYork) !in previstos())
    }

    /**
     * Escenario «Eliminar una toma pospuesta de ayer antes de viajar al oeste» de F011: no aparece otra toma el 13-11
     * a las 23:00 ni a las 23:30 de Nueva York. También D-236(1), D-160, D-231.
     */
    @Test
    fun br087_unaTomaPospuestaDeAyerEliminadaNoReapareceTrasViajarAlOeste() = runTest {
        pospuestaDeAyerYEliminada()
        cambiarZona(madrid, nuevaYork)
        assertTrue(en(13, 23, zona = nuevaYork) !in previstos())
        assertTrue(en(13, 23, 30, zona = nuevaYork) !in previstos())
    }

    /**
     * BR-087: una toma pospuesta de ayer (hoy − 1) eliminada deja marca de su hora prevista (23:30) y de su hora de la
     * pauta (23:00). Precondición del escenario «Eliminar una toma pospuesta de ayer antes de viajar al oeste» de
     * F011. También D-236(1), D-160.
     */
    @Test
    fun br087_unaTomaPospuestaDeAyerEliminadaDejaMarcaDeSuHoraPrevistaYDeSuHoraDeLaPauta() = runTest {
        pospuestaDeAyerYEliminada()
        assertEquals(setOf(en(13, 23), en(13, 23, 30)), marcas().toSet())
    }

    /**
     * Escenario «Eliminar tras dos cambios de zona» de F011: realizada la del 14-11 a las 12:30 de Madrid, paso a
     * Lisboa a las 12:41 de Madrid, eliminación y paso a Azores; no aparece otra toma a las 12:30 del 14-11 de Azores.
     * También D-236(1), D-231.
     */
    @Test
    fun f011_eliminarTrasDosCambiosDeZonaNoRegeneraLaToma() = runTest {
        diaria(12, 30, LocalDate(2026, 11, 14))
        reloj.instante = en(14, 12, 35)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(14, 12, 30)).id, en(14, 12, 35), null))
        reloj.instante = en(14, 12, 41)
        cambiarZona(madrid, lisboa)
        assertEquals(1, gestion.eliminarDelHistorial(listOf(tomaEn(en(14, 12, 30)).id)))
        reloj.instante = en(14, 12, 50)
        cambiarZona(lisboa, azores)
        assertTrue(en(14, 12, 30, zona = azores) !in previstos())
    }

    /** Escenario «Eliminar una toma de hace tres días» de F011: eliminada el 14-11 la del 11-11 (hoy − 3), no queda marca. También D-236(1). */
    @Test
    fun br087_unaTomaDeHaceTresDiasEliminadaNoDejaMarca() = runTest {
        reloj.instante = en(11, 10)
        diaria(9, 0, LocalDate(2026, 11, 11))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(11, 9)).id, en(11, 9, 5), null))
        abrirEn(en(14, 11))
        assertEquals(1, gestion.eliminarDelHistorial(listOf(tomaEn(en(11, 9)).id)))
        assertTrue(en(11, 9) !in marcas())
    }

    /**
     * BR-087: una toma pospuesta del 11-11 (hoy − 3) eliminada el 14-11 no deja marca, tampoco de su hora de la pauta
     * (09:00), justo después de eliminar. También D-236(1), D-160; decisión 1A del plan del ciclo. Variante del
     * escenario «Eliminar una toma de hace tres días» de F011.
     */
    @Test
    fun br087_unaTomaPospuestaDeHaceTresDiasEliminadaNoDejaMarcaDeSuHoraDeLaPauta() = runTest {
        reloj.instante = en(11, 9, 10)
        diaria(9, 0, LocalDate(2026, 11, 11))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(tomaEn(en(11, 9)).id, en(11, 9, 30)))
        reloj.instante = en(11, 9, 35)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(11, 9, 30)).id, en(11, 9, 35), null))
        abrirEn(en(14, 11))
        assertEquals(1, gestion.eliminarDelHistorial(listOf(tomaEn(en(11, 9, 30)).id)))
        assertTrue(marcas().none { it >= en(11, 0) && it < en(12, 0) }, "Marcas del 11-11: ${marcas()}")
    }

    /**
     * Escenario «Marca en el límite del margen» de F011: la toma de las 00:00 del 11-11 eliminada el 13-11 (hoy − 2)
     * deja marca, y al actualizar la ventana el 14-11 (11-11 = hoy − 3) se conserva. También D-236(1)(2), ADR-002.
     */
    @Test
    fun br087_laMarcaDeHoyMenosTresSeConservaAlActualizarLaVentana() = runTest {
        reloj.instante = en(11, 0, 30)
        diaria(0, 0, LocalDate(2026, 11, 11))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(11, 0)).id, en(11, 0, 10), null))
        abrirEn(en(13, 10))
        assertEquals(1, gestion.eliminarDelHistorial(listOf(tomaEn(en(11, 0)).id)))
        assertTrue(en(11, 0) in marcas(), "La toma de hoy − 2 debe dejar marca (precondición del escenario)")
        abrirEn(en(14, 10))
        assertTrue(en(11, 0) in marcas())
    }

    /**
     * Escenario «Marca fuera del margen» de F011: la toma de las 23:59 del 10-11 eliminada el 12-11 (hoy − 2) deja
     * marca, y al actualizar la ventana el 14-11 (10-11 = hoy − 4) se quita. También D-236(1)(2), ADR-002.
     */
    @Test
    fun br087_laMarcaAnteriorAHoyMenosTresSeQuitaAlActualizarLaVentana() = runTest {
        reloj.instante = en(10, 23, 59)
        diaria(23, 59, LocalDate(2026, 11, 10))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.omitir(tomaEn(en(10, 23, 59)).id))
        abrirEn(en(12, 10))
        assertEquals(1, gestion.eliminarDelHistorial(listOf(tomaEn(en(10, 23, 59)).id)))
        assertTrue(en(10, 23, 59) in marcas(), "La toma de hoy − 2 debe dejar marca (precondición del escenario)")
        abrirEn(en(14, 10))
        assertTrue(en(10, 23, 59) !in marcas())
    }

    /** El 25-10-2026, día del retraso estacional en Madrid, se elimina del historial la toma diaria de las 23:30 de ese día. */
    private suspend fun eliminadaElDiaDelCambioDeHora() {
        reloj.instante = en(25, 23, 0, mes = 10)
        diaria(23, 30, LocalDate(2026, 10, 25))
        reloj.instante = en(25, 23, 40, mes = 10)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(25, 23, 30, mes = 10)).id, en(25, 23, 35, mes = 10), null))
        assertEquals(1, gestion.eliminarDelHistorial(listOf(tomaEn(en(25, 23, 30, mes = 10)).id)))
    }

    /**
     * Escenario «Marca del día del cambio de hora» de F011, primera parte: al actualizar la ventana el 28-10
     * (25-10 = hoy − 3) la marca se conserva. También D-236(2), ADR-005.
     */
    @Test
    fun br087_laMarcaDelDiaDelCambioDeHoraSeConservaTresDiasDespues() = runTest {
        eliminadaElDiaDelCambioDeHora()
        abrirEn(en(28, 10, mes = 10))
        assertTrue(en(25, 23, 30, mes = 10) in marcas())
    }

    /**
     * Escenario «Marca del día del cambio de hora» de F011, segunda parte: al actualizar la ventana el 29-10
     * (25-10 = hoy − 4) la marca se quita. También D-236(2), ADR-005.
     */
    @Test
    fun br087_laMarcaDelDiaDelCambioDeHoraSeQuitaCuatroDiasDespues() = runTest {
        eliminadaElDiaDelCambioDeHora()
        abrirEn(en(28, 10, mes = 10))
        abrirEn(en(29, 10, mes = 10))
        assertTrue(en(25, 23, 30, mes = 10) !in marcas())
    }

    /**
     * Escenario «Limpiar el historial no deja marcas antiguas» de F011: la toma pospuesta y realizada del 05-11 se
     * elimina con todo el historial el 14-11 y no queda ninguna marca de ese día, tampoco la de su hora de la pauta,
     * justo después de eliminar (sin actualizar la ventana). También D-236(1)(2), D-079, D-160.
     */
    @Test
    fun f011_limpiarElHistorialNoDejaMarcasAntiguas() = runTest {
        reloj.instante = en(5, 9, 10)
        diaria(9, 0, LocalDate(2026, 11, 5))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(tomaEn(en(5, 9)).id, en(5, 9, 30)))
        reloj.instante = en(5, 9, 35)
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(tomaEn(en(5, 9, 30)).id, en(5, 9, 35), null))
        abrirEn(en(14, 11))
        val todas = tomasRepo.todas().map { it.id }
        assertTrue(gestion.eliminarDelHistorial(todas) >= 1)
        assertTrue(marcas().none { it >= en(5, 0) && it < en(6, 0) }, "Marcas del 05-11: ${marcas()}")
    }

    /**
     * Escenario «Marca antigua de un intervalo» de F011: la marca de la toma de las 22:00 del 05-11 de un intervalo de
     * 8 horas, eliminada ese día, se conserva al actualizar la ventana el 14-11. También D-236(2), D-151.
     */
    @Test
    fun br087_laMarcaAntiguaDeUnIntervaloSeConserva() = runTest {
        reloj.instante = en(5, 21)
        repo.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 5), pauta = Pauta.Intervalo(8 * 60, Cantidad.de(1), en(5, 22))))
        gestion.actualizarVentana()
        reloj.instante = en(5, 22, 10)
        assertTrue(gestion.eliminar(tomaEn(en(5, 22)).id))
        assertTrue(en(5, 22) in marcas(), "La toma eliminada de un intervalo debe dejar marca (precondición del escenario)")
        abrirEn(en(14, 10))
        assertTrue(en(5, 22) in marcas())
    }

    /**
     * Escenario «Eliminar una atrasada de ayer antes de viajar al oeste» de F007: la toma de las 23:00 del 13-11 sigue
     * pendiente y a las 00:30 del 14-11 se elimina desde Hoy; tras pasar a Nueva York (18:30 del 13-11) no aparece
     * otra toma a las 23:00 del 13-11 de Nueva York. También D-236(1), D-151, D-231.
     */
    @Test
    fun br087_unaAtrasadaDeAyerEliminadaDesdeHoyNoReapareceTrasViajarAlOeste() = runTest {
        reloj.instante = en(13, 22)
        diaria(23, 0, LocalDate(2026, 11, 13))
        abrirEn(en(14, 0, 30))
        assertTrue(gestion.eliminar(tomaEn(en(13, 23)).id))
        cambiarZona(madrid, nuevaYork)
        assertTrue(en(13, 23, zona = nuevaYork) !in previstos())
    }
}

/**
 * Tests de reglas del cambio de zona con una toma pendiente futura cuya hora local en la nueva zona ya ha pasado,
 * también en un día anterior a hoy (BR-036c, D-239): pasa a esa hora, queda atrasada y conserva su identificador
 * (ADR-005). Escenario «Cambio de zona hacia el este con la hora local de la toma en un día anterior» de F005 y
 * cadena de la issue #82. En diciembre, Madrid es UTC+1, Lisboa UTC+0, Moscú UTC+3, Tokio UTC+9, Bangkok UTC+7,
 * Noronha UTC−2, Bogotá UTC−5 y Nueva York UTC−5. Los avisos se comprueban con `PlanAvisos.calcular` (ADR-004).
 */
class CambioDeZonaConTomaDeUnDiaAnteriorReglasTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val lisboa = TimeZone.of("Europe/Lisbon")
    private val moscu = TimeZone.of("Europe/Moscow")
    private val tokio = TimeZone.of("Asia/Tokyo")
    private val bangkok = TimeZone.of("Asia/Bangkok")
    private val noronha = TimeZone.of("America/Noronha")
    private val bogota = TimeZone.of("America/Bogota")
    private val nuevaYork = TimeZone.of("America/New_York")
    private fun en(zona: TimeZone, d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 12, d, hh, mm).toInstant(zona)
    private val reloj = RelojFijo(en(madrid, 28, 18, 0), madrid)
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomasRepo = RepositorioTomasEnMemoria(botiquin)
    private val repo = RepositorioTratamientosEnMemoria(tomasRepo.lista, tomasRepo.marcas)
    private val miembros = RepositorioMiembrosEnMemoria()
    private var n = 0
    private val ids = { "id${++n}" }
    private val gestion = GestionTomas(tomasRepo, repo, botiquin, ids, reloj)
    private fun h(hh: Int, mm: Int = 0) = Horario(LocalTime(hh, mm), Cantidad.de(1))
    private fun franja() =
        es.botifam.dominio.grupo.FranjaAlarma.crear(true, LocalTime(0, 0), LocalTime(23, 59)).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }
    private fun escalado() =
        es.botifam.dominio.grupo.Escalado.crear(true, 15).let { (it as es.botifam.dominio.comun.Validacion.Valido).valor }

    @BeforeTest
    fun preparar() = runTest {
        miembros.insertar(Miembro("ana", "g", Nombre.crear("Ana").valorValido()))
        botiquin.insertarMedicamento(Medicamento("ibu", "g", DatosMedicamento("Ibuprofeno", "comprimido")))
        botiquin.insertarEnvase(Envase("e", "ibu", Cantidad.de(30), YearMonth(2028, 1), en(madrid, 1, 0)))
    }

    /** Tratamiento diario con `horarios`, con alarma, desde el 28-12, y su ventana en la zona y a la hora del reloj. */
    private suspend fun diaria(
        vararg horarios: Horario,
        suspensiones: List<Suspension> = emptyList(),
        programada: es.botifam.dominio.tratamientos.PautaProgramada? = null,
    ) {
        repo.insertar(
            Tratamiento(
                "t", "ana", "ibu", LocalDate(2026, 12, 28), pauta = Pauta.HorariosDiarios(horarios.toList()), conAlarma = true,
                suspensiones = suspensiones, programada = programada,
            ),
        )
        gestion.actualizarVentana()
    }

    private suspend fun tomaEn(instante: Instant) = tomasRepo.todas().single { it.tratamientoId == "t" && it.previsto == instante }
    private suspend fun toma(id: String) = assertNotNull(tomasRepo.todas().singleOrNull { it.id == id }, "la toma $id existe")
    private suspend fun previstos() = tomasRepo.todas().filter { it.tratamientoId == "t" }.map { it.previsto }

    /** Cambia el reloj a `zona` en el instante `ahora` y aplica el cambio de zona desde `anterior`. */
    private suspend fun cambiarZona(ahora: Instant, anterior: TimeZone, zona: TimeZone) {
        reloj.instante = ahora
        reloj.tz = zona
        gestion.recolocarPorCambioDeZona(anterior)
    }

    private suspend fun avisos() = PlanAvisos.calcular(
        tomasRepo.todas(), repo.todos(), reloj.ahora(), reloj.zona(), AjustesAlarma(franja(), escalado()), alarmaDisponible = true,
    )

    /**
     * Given del escenario de F005: pauta diaria a las 23:30 en Madrid y a las 18:00 del 28-12 la toma de ese día
     * pendiente; el dispositivo pasa a Tokio, donde son las 02:00 del 29-12. Devuelve los ids de las tomas de las
     * 23:30 del 28 y del 29 en Madrid.
     */
    private suspend fun alEsteConLaTomaDeLas2330(): Pair<String, String> {
        diaria(h(23, 30))
        val x = tomaEn(en(madrid, 28, 23, 30)).id
        val y = tomaEn(en(madrid, 29, 23, 30)).id
        cambiarZona(en(madrid, 28, 18), madrid, tokio)
        assertEquals(en(tokio, 29, 2), reloj.ahora())
        return x to y
    }

    /**
     * Escenario «Cambio de zona hacia el este con la hora local de la toma en un día anterior» de F005: la toma pasa a
     * las 23:30 del 28-12 de Tokio, con su id, ya atrasada y de un día anterior a hoy (sin resolver de días anteriores,
     * F006); la del 29-12 corresponde a las 23:30 de Tokio; y no queda ninguna a las 23:30 de Madrid del 28-12.
     * También BR-036c, ADR-005 (conservan su identificador).
     */
    @Test
    fun d239_laTomaPendienteFuturaPasaASuHoraLocalEnUnDiaAnteriorYaAtrasada() = runTest {
        val (x, y) = alEsteConLaTomaDeLas2330()
        val movida = toma(x)
        assertEquals(EstadoToma.Pendiente, movida.estado)
        assertEquals(en(tokio, 28, 23, 30), movida.previsto)
        assertTrue(movida.previsto < reloj.ahora(), "atrasada")
        assertTrue(gestion.dia(movida.previsto) < gestion.hoy(), "de un día anterior a hoy")
        assertEquals(en(tokio, 29, 23, 30), toma(y).previsto)
        assertTrue(en(madrid, 28, 23, 30) !in previstos())
    }

    /**
     * Escenario «Cambio de zona hacia el este con la hora local de la toma en un día anterior» de F005: no hay
     * recordatorio ni alarma a las 23:30 de Madrid del 28-12, y de la toma movida solo queda su aviso de toma
     * vencida, a las 23:30 del 29-12 de Tokio (hora de la toma siguiente). También D-239(5), BR-046a, ADR-004.
     */
    @Test
    fun d239_laTomaMovidaAUnDiaAnteriorSoloAvisaDeQueVenceALaHoraDeLaSiguiente() = runTest {
        val (x, _) = alEsteConLaTomaDeLas2330()
        val plan = avisos()
        assertTrue(plan.none { it.instante == en(madrid, 28, 23, 30) }, "nada a las 23:30 de Madrid del 28-12")
        assertEquals(
            listOf(es.botifam.dominio.avisos.Aviso(en(tokio, 29, 23, 30), es.botifam.dominio.avisos.TipoAviso.Vencida, x)),
            plan.filter { it.tomaId == x },
        )
    }

    /**
     * Escenario «Cambio de zona hacia el este con la hora local de la toma en un día anterior» de F005: si después el
     * dispositivo vuelve a Madrid (18:10 del 28-12), la toma del 28-12 conserva su instante, ya atrasada a las 15:30
     * de Madrid, y no aparece otra a las 23:30 del 28-12, tampoco al completar de nuevo la ventana. También BR-036c,
     * D-231(1)(2).
     */
    @Test
    fun d239_alVolverALaZonaAnteriorLaTomaMovidaConservaSuInstanteYNoSeRepite() = runTest {
        val (x, _) = alEsteConLaTomaDeLas2330()
        cambiarZona(en(madrid, 28, 18, 10), tokio, madrid)
        val atrasada = toma(x)
        assertEquals(EstadoToma.Pendiente, atrasada.estado)
        assertEquals(en(madrid, 28, 15, 30), atrasada.previsto)
        assertTrue(atrasada.previsto < reloj.ahora())
        assertTrue(en(madrid, 28, 23, 30) !in previstos())
        gestion.actualizarVentana()
        assertTrue(en(madrid, 28, 23, 30) !in previstos())
    }

    /**
     * Cadena de la issue #82: pauta diaria a las 17:00 y a las 23:30 desde el 28-12, a las 18:00 de Madrid; cambios a
     * Noronha y a Bogotá (17:00Z), a Tokio (17:01Z), a Bangkok (17:02Z) y a Madrid (17:05Z). En cada paso, la toma de
     * las 23:30 del 28 conserva su id: pasa a las 23:30 del 28 en Noronha, en Bogotá y en Tokio, y desde ahí, ya
     * pasada, conserva su instante; la de las 17:00 del 28, ya atrasada, no cambia; las del 29 están a las 17:00 y a
     * las 23:30 de la zona, con sus ids; y no aparece ninguna otra toma con horario del 28. También BR-036c, D-231(1)(2),
     * ADR-005 (conservan su identificador).
     */
    @Test
    fun d239_unaCadenaDeCambiosDeZonaConservaLasTomasYNoRepiteSusHorarios() = runTest {
        diaria(h(17), h(23, 30))
        val a = tomaEn(en(madrid, 28, 17)).id
        val x = tomaEn(en(madrid, 28, 23, 30)).id
        val a29 = tomaEn(en(madrid, 29, 17)).id
        val x29 = tomaEn(en(madrid, 29, 23, 30)).id

        suspend fun comprobar(zona: TimeZone, previstoDeX: Instant) {
            val paso = zona.id
            assertEquals(previstoDeX, toma(x).previsto, "$paso: la toma de las 23:30 del 28")
            assertEquals(EstadoToma.Pendiente, toma(x).estado, paso)
            assertEquals(en(madrid, 28, 17), toma(a).previsto, "$paso: la de las 17:00 del 28 no cambia")
            assertEquals(en(zona, 29, 17), toma(a29).previsto, "$paso: la de las 17:00 del 29")
            assertEquals(en(zona, 29, 23, 30), toma(x29).previsto, "$paso: la de las 23:30 del 29")
            assertEquals(listOf(a, x).sorted(), tomasRepo.todas().filter { it.tratamientoId == "t" && it.previsto < en(zona, 29, 17) }.map { it.id }.sorted(), "$paso: solo dos tomas con horario del 28")
        }

        cambiarZona(Instant.parse("2026-12-28T17:00:00Z"), madrid, noronha)
        comprobar(noronha, en(noronha, 28, 23, 30))
        cambiarZona(Instant.parse("2026-12-28T17:00:00Z"), noronha, bogota)
        comprobar(bogota, en(bogota, 28, 23, 30))
        cambiarZona(Instant.parse("2026-12-28T17:01:00Z"), bogota, tokio)
        comprobar(tokio, en(tokio, 28, 23, 30))
        assertTrue(gestion.dia(toma(x).previsto) < gestion.hoy(), "en Tokio es de un día anterior a hoy")
        cambiarZona(Instant.parse("2026-12-28T17:02:00Z"), tokio, bangkok)
        comprobar(bangkok, en(bangkok, 28, 21, 30))
        cambiarZona(Instant.parse("2026-12-28T17:05:00Z"), bangkok, madrid)
        comprobar(madrid, en(madrid, 28, 15, 30))
        assertTrue(en(madrid, 28, 23, 30) !in previstos())
        gestion.actualizarVentana()
        comprobar(madrid, en(madrid, 28, 15, 30))
    }

    /**
     * D-239(5): pauta diaria a las 22:00 y a las 23:30; a las 18:00 de Madrid del 28-12, paso a Tokio (02:00 del 29).
     * Las dos pasan a su hora del 28 en Tokio, atrasadas. La de las 22:00 ya venció al moverla (a las 23:30 de Tokio)
     * y no da ningún aviso; la de las 23:30 solo da su aviso de toma vencida, a las 22:00 del 29 de Tokio. También
     * BR-036c, BR-046a, ADR-004.
     */
    @Test
    fun d239_unaTomaYaVencidaAlMoverlaNoAvisaYLaOtraSoloAvisaDeQueVence() = runTest {
        diaria(h(22), h(23, 30))
        val de22 = tomaEn(en(madrid, 28, 22)).id
        val de2330 = tomaEn(en(madrid, 28, 23, 30)).id
        cambiarZona(en(madrid, 28, 18), madrid, tokio)
        assertEquals(en(tokio, 28, 22), toma(de22).previsto)
        assertEquals(en(tokio, 28, 23, 30), toma(de2330).previsto)
        val plan = avisos()
        assertTrue(plan.none { it.tomaId == de22 }, "la ya vencida no avisa")
        assertEquals(
            listOf(es.botifam.dominio.avisos.Aviso(en(tokio, 29, 22), es.botifam.dominio.avisos.TipoAviso.Vencida, de2330)),
            plan.filter { it.tomaId == de2330 },
        )
    }

    /**
     * Consecuencia de ADR-005 (las tomas conservan su identificador) en el escenario «Cambio de zona hacia el este con
     * la toma del día pendiente» de F005: a las 11:00 de Madrid, paso a Moscú; la toma pasa a las 12:30 de Moscú con
     * el mismo id. También BR-036c.
     */
    @Test
    fun d239_alEsteLaTomaMovidaConservaSuIdentificador() = runTest {
        reloj.instante = en(madrid, 28, 11)
        diaria(h(12, 30))
        val id = tomaEn(en(madrid, 28, 12, 30)).id
        cambiarZona(en(madrid, 28, 11), madrid, moscu)
        assertEquals(id, tomaEn(en(moscu, 28, 12, 30)).id)
    }

    /**
     * Consecuencia de ADR-005 (las tomas conservan su identificador), hacia el oeste: a las 18:00 de Madrid, con la
     * toma de las 20:00 pendiente, paso a Nueva York; la toma pasa a las 20:00 de Nueva York con el mismo id. También
     * BR-036c.
     */
    @Test
    fun d239_alOesteLaTomaFuturaMovidaConservaSuIdentificador() = runTest {
        diaria(h(20))
        val id = tomaEn(en(madrid, 28, 20)).id
        cambiarZona(en(madrid, 28, 18), madrid, nuevaYork)
        assertEquals(id, tomaEn(en(nuevaYork, 28, 20)).id)
    }

    /**
     * Decisión 1A del plan del ciclo (destino que no corresponde a la pauta): suspensión programada desde las 20:00
     * de Madrid del 28-12 hasta el 29-12 y la toma de las 19:00 pendiente; a las 12:00 de Madrid, paso a Lisboa. Las
     * 19:00 de Lisboa son las 20:00 de Madrid, ya en la suspensión: no queda ninguna toma del 28 ni ninguna en la
     * suspensión, y el 30 corresponde a las 19:00 de Lisboa. También BR-028, D-239(1), D-118.
     */
    @Test
    fun d239_unDestinoEnUnaSuspensionProgramadaNoDejaTomaEnLaSuspension() = runTest {
        reloj.instante = en(madrid, 28, 12)
        val suspension = Suspension("s", en(madrid, 28, 20), hasta = LocalDate(2026, 12, 29))
        diaria(h(19), suspensiones = listOf(suspension))
        assertTrue(en(madrid, 28, 19) in previstos()) // la toma de las 19:00 existe antes del cambio
        cambiarZona(en(madrid, 28, 12), madrid, lisboa)
        assertTrue(previstos().none { suspension.cubre(it, lisboa) }, "ninguna toma en la suspensión")
        assertTrue(previstos().none { it < en(lisboa, 29, 0) }, "ninguna toma del 28")
        assertTrue(en(lisboa, 30, 19) in previstos())
    }

    /**
     * Decisión 1A del plan del ciclo, variante con un cambio de pauta programado: pauta diaria a las 19:00 y, desde
     * las 20:00 de Madrid del 28-12, a las 21:00; a las 12:00 de Madrid, paso a Lisboa. Las 19:00 de Lisboa caen ya en
     * la pauta nueva: el 28 solo queda la toma de las 21:00 de Lisboa. También BR-033, D-095, D-239(1).
     */
    @Test
    fun d239_unDestinoTrasLaEntradaEnVigorDeUnCambioDePautaSigueLaPautaNueva() = runTest {
        reloj.instante = en(madrid, 28, 12)
        diaria(h(19), programada = es.botifam.dominio.tratamientos.PautaProgramada(Pauta.HorariosDiarios(listOf(h(21))), en(madrid, 28, 20)))
        assertTrue(en(madrid, 28, 19) in previstos()) // la toma de las 19:00 existe antes del cambio
        cambiarZona(en(madrid, 28, 12), madrid, lisboa)
        assertEquals(listOf(en(lisboa, 28, 21)), previstos().filter { it < en(lisboa, 29, 0) })
    }

    /**
     * Pauta diaria a las 08:00 y a las 16:00; la de las 08:00 del 28-12 se realiza y a las 09:00 de Madrid el
     * dispositivo pasa a Tokio (+8 h): las 16:00 de Tokio son el instante de la realizada.
     */
    private suspend fun realizadaYDestinoOcupado(): Pair<String, String> {
        reloj.instante = en(madrid, 28, 8, 5)
        diaria(h(8), h(16))
        val realizada = tomaEn(en(madrid, 28, 8)).id
        val de16 = tomaEn(en(madrid, 28, 16)).id
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(realizada, en(madrid, 28, 8, 5), null))
        assertEquals(en(madrid, 28, 8), en(tokio, 28, 16))
        cambiarZona(en(madrid, 28, 9), madrid, tokio)
        return realizada to de16
    }

    /**
     * Decisión 2A del plan del ciclo (choque con una toma que no se mueve): la toma de las 16:00 pasa a las 16:00 de
     * Tokio aunque allí esté la realizada; se conserva, con su id, pendiente y atrasada, separada de la realizada
     * menos de un segundo, y la realizada no cambia. También BR-036c, D-239(1), D-160, ADR-005.
     */
    @Test
    fun d239_unaTomaCuyoDestinoCoincideConUnaResueltaSeConservaJuntoAElla() = runTest {
        val (realizada, de16) = realizadaYDestinoOcupado()
        val movida = toma(de16)
        assertEquals(EstadoToma.Pendiente, movida.estado)
        assertTrue(movida.previsto > en(tokio, 28, 16) && movida.previsto < en(tokio, 28, 16, 0) + kotlin.time.Duration.parse("1s"), "junto a las 16:00 de Tokio: ${movida.previsto}")
        assertTrue(movida.previsto < reloj.ahora(), "atrasada")
        assertEquals(en(madrid, 28, 8), toma(realizada).previsto)
        assertEquals(EstadoToma.Realizada, toma(realizada).estado)
    }

    /**
     * Decisión 2A del plan del ciclo: la toma separada de la realizada sigue reconocida por su horario en un cambio
     * posterior. Al volver a Madrid a las 09:10, la toma conserva su instante y no aparece otra a las 16:00 de Madrid
     * del 28-12, tampoco al completar de nuevo la ventana. También D-231(1)(2), D-235(1), BR-036c.
     */
    @Test
    fun d231_unaTomaSeparadaDeUnaResueltaNoSeRepiteAlVolverALaZonaAnterior() = runTest {
        val (_, de16) = realizadaYDestinoOcupado()
        val instante = toma(de16).previsto
        cambiarZona(en(madrid, 28, 9, 10), tokio, madrid)
        assertEquals(instante, toma(de16).previsto)
        assertTrue(en(madrid, 28, 16) !in previstos())
        gestion.actualizarVentana()
        assertTrue(en(madrid, 28, 16) !in previstos())
    }
}
