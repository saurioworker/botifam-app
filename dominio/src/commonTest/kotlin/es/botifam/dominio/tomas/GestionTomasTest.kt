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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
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
    override suspend fun marcasEliminadas() = marcas.toList()
    override suspend fun moverMarca(tratamientoId: String, de: Instant, a: Instant) {
        marcas.replaceAll { if (it == tratamientoId to de) tratamientoId to a else it }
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
