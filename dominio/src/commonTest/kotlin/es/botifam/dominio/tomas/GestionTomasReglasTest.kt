package es.botifam.dominio.tomas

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

    /** BR-036c: una pospuesta ya atrasada no cambia al cambiar de zona, como las demás pasadas. También D-160. */
    @Test
    fun br036c_unaPospuestaAtrasadaNoCambiaAlCambiarDeZona() = runTest {
        val a = tomasRepo.todas().single { it.previsto == en(14, 9) }
        gestion.posponer(a.id, en(14, 9, 30))
        reloj.instante = en(14, 10)
        reloj.tz = georgiaDelSur
        gestion.recolocarPorCambioDeZona(madrid)
        val pospuesta = tomasRepo.todas().single { it.id == a.id }
        assertEquals(en(14, 9, 30), pospuesta.previsto)
        assertEquals(en(14, 9), pospuesta.previstoPauta)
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
