package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.RepositorioBotiquinEnMemoria
import es.botifam.dominio.miembros.RelojFijo
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.RepositorioTratamientosEnMemoria
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class RepositorioTomasEnMemoria(private val botiquin: RepositorioBotiquinEnMemoria) : RepositorioTomas {
    val lista = MutableStateFlow<List<Toma>>(emptyList())
    val consumos = mutableListOf<Consumo>()
    override fun observar() = lista
    override suspend fun todas() = lista.value
    override suspend fun insertarSiFaltan(tomas: List<Toma>) {
        val ya = lista.value.map { it.tratamientoId to it.previsto }.toSet()
        lista.value += tomas.filter { (it.tratamientoId to it.previsto) !in ya }
    }
    override suspend fun resolver(toma: Toma, consumos: List<Consumo>, envases: List<Envase>, siguiente: Toma?) {
        lista.value = lista.value.map { if (it.id == toma.id) toma else it }
        this.consumos += consumos
        envases.forEach { botiquin.actualizarEnvase(it) }
        siguiente?.let { insertarSiFaltan(listOf(it)) }
    }
    override suspend fun consumosDe(tomaId: String) = consumos.filter { it.tomaId == tomaId }
    override suspend fun cambiarApunte(tomaId: String, apunte: String?) { lista.value = lista.value.map { if (it.id == tomaId) it.copy(apunte = apunte) else it } }
    override suspend fun cambiarPrevisto(tomaId: String, previsto: Instant, previstoPauta: Instant?) {
        lista.value = lista.value.map { if (it.id == tomaId && it.estado == EstadoToma.Pendiente) it.copy(previsto = previsto, previstoPauta = previstoPauta) else it }
    }
    override suspend fun moverPendientes(cambios: Map<String, Pair<Instant, Instant?>>) {
        // En bloque, como la transacción de la base de datos; falla si se rompe la unicidad (tratamiento, previsto).
        val resultado = lista.value.map { t ->
            val c = cambios[t.id]
            if (c != null && t.estado == EstadoToma.Pendiente) t.copy(previsto = c.first, previstoPauta = c.second) else t
        }
        check(resultado.groupBy { it.tratamientoId to it.previsto }.values.all { it.size == 1 }) {
            "UNIQUE (tratamiento_id, previsto)"
        }
        lista.value = resultado
    }
    override suspend fun borrarPendientes(ids: List<String>) {
        val borradas = lista.value.filter { it.id in ids && it.estado == EstadoToma.Pendiente }
        marcarPospuestas(marcas, borradas)
        lista.value = lista.value - borradas.toSet()
    }
    val marcas = mutableListOf<Pair<String, Instant>>()
    override suspend fun eliminar(ids: List<String>, marcar: Set<String>) {
        val borradas = lista.value.filter { it.id in ids }
        borradas.filter { it.id in marcar }.forEach { marcas += it.tratamientoId to it.previsto }
        marcarPospuestas(marcas, borradas)
        lista.value = lista.value.filterNot { it.id in ids }
        consumos.removeAll { it.tomaId in ids }
    }
    override suspend fun quitarMarcas(marcas: Collection<Pair<String, Instant>>) {
        val quitar = marcas.toSet()
        this.marcas.removeAll { it in quitar }
    }
    override suspend fun marcasEliminadas() = marcas.toList()
    override suspend fun cambiarHorasPauta(cambios: Map<String, Instant?>) {
        lista.value = lista.value.map { if (it.id in cambios) it.copy(previstoPauta = cambios[it.id]) else it }
    }
    override suspend fun moverMarcas(cambios: Map<Pair<String, Instant>, Instant>) {
        // En bloque, como la transacción de la base de datos: primero se quitan todas las de origen.
        marcas.removeAll { it in cambios.keys }
        cambios.forEach { (de, a) -> if ((de.first to a) !in marcas) marcas += de.first to a }
    }
    override suspend fun revertir(toma: Toma, envases: List<Envase>, borrarSiguiente: String?) {
        marcarPospuestas(marcas, lista.value.filter { it.id == borrarSiguiente })
        lista.value = lista.value.map { if (it.id == toma.id) toma else it }.filterNot { it.id == borrarSiguiente }
        consumos.removeAll { it.tomaId == toma.id }
        envases.forEach { botiquin.actualizarEnvase(it) }
    }
}

/**
 * Imita el disparador `toma_pospuesta_borrada` (D-160): al borrar una toma pospuesta, por cualquier motivo,
 * su hora de la pauta queda como marca de toma eliminada, sin repetirla (`INSERT OR IGNORE`).
 */
fun marcarPospuestas(marcas: MutableList<Pair<String, Instant>>, borradas: List<Toma>) {
    borradas.forEach { t -> t.previstoPauta?.let { p -> if ((t.tratamientoId to p) !in marcas) marcas += t.tratamientoId to p } }
}


/** Tests de diseño interno de la recolocación de una toma pospuesta tras un cambio de zona (D-160). */
class RecolocacionDePospuestaTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val georgiaDelSur = TimeZone.of("Atlantic/South_Georgia")
    private fun en(hh: Int, zona: TimeZone = madrid) = LocalDateTime(2026, 11, 14, hh, 0).toInstant(zona)

    @Test
    fun siElInstanteQuedaOcupadoSeSeparaUnMilisegundo() = runTest {
        val reloj = RelojFijo(en(8))
        val botiquin = RepositorioBotiquinEnMemoria()
        val tomas = RepositorioTomasEnMemoria(botiquin)
        val tratamientos = RepositorioTratamientosEnMemoria(tomas.lista, tomas.marcas)
        var n = 0
        val gestion = GestionTomas(tomas, tratamientos, botiquin, { "id${++n}" }, reloj)
        val pauta = Pauta.HorariosDiarios(listOf(9, 14).map { Horario(LocalTime(it, 0), Cantidad.de(1)) })
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 14), pauta = pauta))
        gestion.actualizarVentana()
        // La de las 14:00 se registra antes de su hora: conserva su hora prevista.
        val catorce = tomas.todas().single { it.previsto == en(14) }
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(catorce.id, en(8), null))
        val nueve = tomas.todas().single { it.previsto == en(9) }
        assertEquals(GestionTomas.Resultado.Hecho, gestion.posponer(nueve.id, en(11)))
        reloj.instante = en(10)
        reloj.tz = georgiaDelSur
        gestion.recolocarPorCambioDeZona(madrid)
        // Las 11:00 en Georgia del Sur son las 14:00 de Madrid, ocupadas por la toma realizada.
        val pospuesta = tomas.todas().single { it.id == nueve.id }
        assertEquals(en(11, georgiaDelSur) + 1.milliseconds, pospuesta.previsto)
        assertEquals(en(9, georgiaDelSur), pospuesta.previstoPauta)
    }
}

/** Precedencia del rechazo por tratamiento finalizado sobre el bloqueo del intervalo en `analizarReversion` (D-198, D-036). */
class ReversionDeFinalizadoTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private fun en(hh: Int) = LocalDateTime(2026, 11, 14, hh, 0).toInstant(madrid)

    @Test
    fun enUnIntervaloFinalizadoLaMarcaDeFinalizadoSustituyeAlBloqueo() = runTest {
        val reloj = RelojFijo(en(13))
        val botiquin = RepositorioBotiquinEnMemoria()
        val tomas = RepositorioTomasEnMemoria(botiquin)
        val tratamientos = RepositorioTratamientosEnMemoria(tomas.lista, tomas.marcas)
        var n = 0
        val gestion = GestionTomas(tomas, tratamientos, botiquin, { "id${++n}" }, reloj)
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 14), pauta = Pauta.Intervalo(120, Cantidad.de(1), en(8))))
        tomas.insertarSiFaltan(listOf(Toma("ocho", "t", en(8), Cantidad.de(1), "comprimido"), Toma("diez", "t", en(10), Cantidad.de(1), "comprimido")))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.omitir("ocho"))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.omitir("diez"))
        // Activo: la de las 08:00 la bloquea la de las 10:00.
        assertNotNull(assertNotNull(gestion.analizarReversion("ocho")).bloqueadaPor)
        tratamientos.finalizar("t", en(11))
        val r = assertNotNull(gestion.analizarReversion("ocho"))
        assertTrue(r.tratamientoFinalizado)
        assertNull(r.bloqueadaPor)
    }
}

/**
 * Tests de diseño interno de la hora de la pauta y las marcas tras un cambio de zona (D-231): qué tomas y
 * marcas cambian, el límite de `hoy − 2 días` y el movimiento en bloque de las marcas.
 */
class HoraPautaPorCambioDeZonaTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val lisboa = TimeZone.of("Europe/Lisbon")
    private fun en(d: Int, hh: Int, mm: Int = 0, zona: TimeZone = madrid) = LocalDateTime(2026, 11, d, hh, mm).toInstant(zona)
    private val reloj = RelojFijo(en(14, 12), madrid)
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomas.lista, tomas.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomas, tratamientos, botiquin, { "id${++n}" }, reloj)
    private fun diaria(vararg horas: Int) = Pauta.HorariosDiarios(horas.map { Horario(LocalTime(it, 30), Cantidad.de(1)) })
    private fun realizada(id: String, t: String, previsto: Instant) =
        Toma(id, t, previsto, Cantidad.de(1), "comprimido", EstadoToma.Realizada, horaReal = previsto)

    private suspend fun cambiarZona(anterior: TimeZone?, zona: TimeZone) {
        reloj.tz = zona
        gestion.recolocarPorCambioDeZona(anterior)
    }

    @Test
    fun sinZonaAnteriorOConLaMismaNoCambiaNingunaHoraDeLaPautaNiMarca() = runTest {
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 10), pauta = diaria(12)))
        tomas.insertarSiFaltan(listOf(realizada("r", "t", en(14, 12, 30))))
        tomas.marcas += "t" to en(13, 12, 30)
        cambiarZona(null, lisboa)
        assertNull(tomas.todas().single { it.id == "r" }.previstoPauta)
        assertEquals(listOf("t" to en(13, 12, 30)), tomas.marcasEliminadas())
        cambiarZona(lisboa, lisboa)
        assertNull(tomas.todas().single { it.id == "r" }.previstoPauta)
        assertEquals(listOf("t" to en(13, 12, 30)), tomas.marcasEliminadas())
    }

    @Test
    fun lasDeIntervaloYLasDeUnTratamientoADemandaNoRecibenHoraDeLaPauta() = runTest {
        tratamientos.insertar(Tratamiento("i", "ana", "ibu", LocalDate(2026, 11, 14), pauta = Pauta.Intervalo(480, Cantidad.de(1), en(14, 8))))
        tratamientos.insertar(Tratamiento("d", "ana", "ibu", LocalDate(2026, 11, 14), pauta = Pauta.ADemanda, aDemanda = true))
        tomas.insertarSiFaltan(listOf(realizada("ri", "i", en(14, 8)), realizada("rd", "d", en(14, 9))))
        cambiarZona(madrid, lisboa)
        assertTrue(tomas.todas().filter { it.id in setOf("ri", "rd") }.all { it.previstoPauta == null })
    }

    @Test
    fun lasTomasYMarcasAnterioresAAnteayerNoCambian() = runTest {
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 10), pauta = diaria(12)))
        tomas.insertarSiFaltan(listOf(realizada("once", "t", en(11, 12, 30)), realizada("doce", "t", en(12, 12, 30))))
        tomas.marcas += listOf("t" to en(11, 8), "t" to en(12, 8))
        cambiarZona(madrid, lisboa)
        assertNull(tomas.todas().single { it.id == "once" }.previstoPauta)
        assertEquals(en(12, 12, 30, lisboa), tomas.todas().single { it.id == "doce" }.previstoPauta)
        assertEquals(setOf("t" to en(11, 8), "t" to en(12, 8, zona = lisboa)), tomas.marcasEliminadas().toSet())
    }

    @Test
    fun alVolverALaZonaInicialLaHoraDeLaPautaQuedaNula() = runTest {
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 10), pauta = diaria(12)))
        tomas.insertarSiFaltan(listOf(realizada("r", "t", en(14, 12, 30))))
        cambiarZona(madrid, lisboa)
        assertEquals(en(14, 12, 30, lisboa), tomas.todas().single { it.id == "r" }.previstoPauta)
        cambiarZona(lisboa, madrid)
        assertNull(tomas.todas().single { it.id == "r" }.previstoPauta)
    }

    @Test
    fun lasMarcasEnCadenaNoSePierden() = runTest {
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 10), pauta = diaria(11, 12)))
        // De Madrid a Lisboa, la marca de las 11:30 de Madrid pasa al instante de la de las 12:30 de Madrid.
        tomas.marcas += listOf("t" to en(15, 11, 30), "t" to en(15, 12, 30))
        cambiarZona(madrid, lisboa)
        assertEquals(setOf("t" to en(15, 11, 30, lisboa), "t" to en(15, 12, 30, lisboa)), tomas.marcasEliminadas().toSet())
    }
}

/** Tests internos de D-235: cadena de cambios de zona con la toma desplazada por el adelanto estacional. */
class HorarioDesplazadoEnCadenaTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val lisboa = TimeZone.of("Europe/Lisbon")
    private val reikiavik = TimeZone.of("Atlantic/Reykjavik")
    private val reloj = RelojFijo(Instant.parse("2027-03-28T10:00:00Z"), madrid)
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomas.lista, tomas.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomas, tratamientos, botiquin, { "id${++n}" }, reloj)

    private suspend fun cambiarZona(anterior: TimeZone, zona: TimeZone) {
        reloj.tz = zona
        gestion.recolocarPorCambioDeZona(anterior)
    }

    @Test
    fun madridReikiavikLisboaNoReapareceLaTomaYAlFinalLaHoraDeLaPautaQuedaNula() = runTest {
        tratamientos.insertar(
            Tratamiento("t", "ana", "ibu", LocalDate(2027, 3, 1), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(2, 30), Cantidad.de(1))))),
        )
        // Las 02:30 de Madrid del 28-03-2027 caen a las 03:30 (01:30 UTC), y se realizó a esa hora.
        val previsto = Instant.parse("2027-03-28T01:30:00Z")
        tomas.insertarSiFaltan(listOf(Toma("r", "t", previsto, Cantidad.de(1), "comprimido", EstadoToma.Realizada, horaReal = previsto)))
        gestion.actualizarVentana()
        suspend fun delDia() = tomas.todas().filter { it.previsto < reloj.instante }

        cambiarZona(madrid, reikiavik)
        assertEquals(Instant.parse("2027-03-28T02:30:00Z"), tomas.todas().single { it.id == "r" }.previstoPauta)
        assertEquals(listOf("r"), delDia().map { it.id })

        // En Lisboa las 02:30 son las 01:30 UTC (su salto es a las 01:00): coincide con `previsto`.
        cambiarZona(reikiavik, lisboa)
        assertNull(tomas.todas().single { it.id == "r" }.previstoPauta)
        assertEquals(listOf("r"), delDia().map { it.id })
    }
}

/** Tests de diseño interno de la señal de cambio de zona (D-238(4)). */
@OptIn(ExperimentalCoroutinesApi::class)
class SenalCambioDeZonaTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val lisboa = TimeZone.of("Europe/Lisbon")
    private val reloj = RelojFijo(LocalDateTime(2026, 11, 14, 10, 0).toInstant(madrid))
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomas.lista, tomas.marcas)

    private fun gestion(repo: RepositorioTomas = tomas): GestionTomas {
        var n = 0
        return GestionTomas(repo, tratamientos, botiquin, { "id${++n}" }, reloj)
    }

    @Test
    fun recolocarEmiteUnaVezYActualizarLaVentanaNoEmite() = runTest {
        val g = gestion()
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 11, 14), pauta = Pauta.HorariosDiarios(listOf(Horario(LocalTime(9, 0), Cantidad.de(1))))))
        var senales = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { g.observarCambiosDeZona().collect { senales++ } }

        g.actualizarVentana()
        assertEquals(0, senales)
        reloj.tz = lisboa
        g.recolocarPorCambioDeZona(madrid)
        assertEquals(1, senales)
        g.recolocarPorCambioDeZona(null)
        assertEquals(2, senales)
    }

    @Test
    fun recolocarEmiteTambienSiFalla() = runTest {
        val falla = object : RepositorioTomas by tomas {
            override suspend fun todas(): List<Toma> = error("fallo de prueba")
        }
        val g = gestion(falla)
        var senales = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { g.observarCambiosDeZona().collect { senales++ } }

        assertFailsWith<IllegalStateException> { g.recolocarPorCambioDeZona(madrid) }
        assertEquals(1, senales)
    }

    @Test
    fun quienSeSuscribeDespuesNoRecibeLasSenalesAnteriores() = runTest {
        val g = gestion()
        g.recolocarPorCambioDeZona(null)
        var senales = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { g.observarCambiosDeZona().collect { senales++ } }
        assertEquals(0, senales)
    }
}

/**
 * Tests de diseño interno del movimiento de las pendientes futuras tras un cambio de zona (D-239, decisión 2A del
 * ciclo): movimiento en bloque cuando el destino de una es el origen de otra, separación de 1 ms frente a una toma
 * que no se mueve y rama con la misma zona.
 */
class MovimientoDePendientesPorCambioDeZonaTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val tokio = TimeZone.of("Asia/Tokyo")
    private fun en(zona: TimeZone, d: Int, hh: Int, mm: Int = 0) = LocalDateTime(2026, 12, d, hh, mm).toInstant(zona)
    private val reloj = RelojFijo(en(madrid, 28, 7), madrid)
    private val botiquin = RepositorioBotiquinEnMemoria()
    private val tomas = RepositorioTomasEnMemoria(botiquin)
    private val tratamientos = RepositorioTratamientosEnMemoria(tomas.lista, tomas.marcas)
    private var n = 0
    private val gestion = GestionTomas(tomas, tratamientos, botiquin, { "id${++n}" }, reloj)

    private suspend fun ochoYDieciseis() {
        val pauta = Pauta.HorariosDiarios(listOf(8, 16).map { Horario(LocalTime(it, 0), Cantidad.de(1)) })
        tratamientos.insertar(Tratamiento("t", "ana", "ibu", LocalDate(2026, 12, 28), pauta = pauta))
        gestion.actualizarVentana()
    }

    private suspend fun cambiarZona(ahora: Instant, anterior: TimeZone, zona: TimeZone) {
        reloj.instante = ahora
        reloj.tz = zona
        gestion.recolocarPorCambioDeZona(anterior)
    }

    private suspend fun idEn(instante: Instant) = tomas.todas().single { it.previsto == instante }.id
    private suspend fun toma(id: String) = tomas.todas().single { it.id == id }

    @Test
    fun elDestinoDeUnaPuedeSerElOrigenDeOtraYAmbasConservanSuId() = runTest {
        ochoYDieciseis()
        val ocho = idEn(en(madrid, 28, 8))
        val dieciseis = idEn(en(madrid, 28, 16))
        // Las 16:00 de Tokio del 28 son las 08:00 de Madrid: el origen de la otra.
        assertEquals(en(madrid, 28, 8), en(tokio, 28, 16))
        cambiarZona(en(madrid, 28, 7), madrid, tokio)
        assertEquals(en(tokio, 28, 8), toma(ocho).previsto)
        assertEquals(en(tokio, 28, 16), toma(dieciseis).previsto)
        assertNull(toma(ocho).previstoPauta)
        assertNull(toma(dieciseis).previstoPauta)
    }

    @Test
    fun frenteAUnaTomaQueNoSeMueveSeSeparaUnMilisegundoYGuardaSuHorario() = runTest {
        reloj.instante = en(madrid, 28, 8, 5)
        ochoYDieciseis()
        val ocho = idEn(en(madrid, 28, 8))
        val dieciseis = idEn(en(madrid, 28, 16))
        assertEquals(GestionTomas.Resultado.Hecho, gestion.realizar(ocho, en(madrid, 28, 8, 5), null))
        cambiarZona(en(madrid, 28, 9), madrid, tokio)
        assertEquals(en(tokio, 28, 16) + 1.milliseconds, toma(dieciseis).previsto)
        assertEquals(en(tokio, 28, 16), toma(dieciseis).previstoPauta)
        assertEquals(en(madrid, 28, 8), toma(ocho).previsto)
        gestion.actualizarVentana()
        // Solo la realizada y la separada; la ventana no genera otra a las 16:00 de Tokio.
        assertEquals(setOf(ocho, dieciseis), tomas.todas().filter { it.previsto >= en(tokio, 28, 16) && it.previsto < en(tokio, 28, 16, 1) }.map { it.id }.toSet())
        cambiarZona(en(madrid, 28, 9, 10), tokio, madrid)
        assertTrue(tomas.todas().none { it.previsto == en(madrid, 28, 16) })
        gestion.actualizarVentana()
        assertTrue(tomas.todas().none { it.previsto == en(madrid, 28, 16) })
    }

    @Test
    fun conLaMismaZonaLasPendientesFuturasSeRegeneranComoAntes() = runTest {
        ochoYDieciseis()
        val antes = tomas.todas().filter { it.previsto > reloj.ahora() }
        cambiarZona(en(madrid, 28, 7), madrid, madrid)
        val despues = tomas.todas().filter { it.previsto > reloj.ahora() }
        assertEquals(antes.map { it.previsto }.toSet(), despues.map { it.previsto }.toSet())
        assertTrue(despues.none { t -> antes.any { it.id == t.id } }, "se borran y se regeneran con ids nuevos")
    }
}
