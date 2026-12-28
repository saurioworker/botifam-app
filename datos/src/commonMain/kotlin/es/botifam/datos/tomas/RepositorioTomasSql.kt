package es.botifam.datos.tomas

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import es.botifam.datos.db.BotiFamDatabase
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.tomas.Consumo
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.RepositorioTomas
import es.botifam.dominio.tomas.Toma
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class RepositorioTomasSql(
    private val db: BotiFamDatabase,
    private val io: CoroutineContext,
) : RepositorioTomas {
    private val q get() = db.tomaQueries

    override fun observar(): Flow<List<Toma>> = q.todas(::toma).asFlow().mapToList(io)

    override suspend fun todas(): List<Toma> = withContext(io) { q.todas(::toma).executeAsList() }

    override suspend fun insertarSiFaltan(tomas: List<Toma>): Unit = withContext(io) {
        db.transaction { tomas.forEach { insertar(it) } }
    }

    private fun insertar(t: Toma) = q.insertarSiFalta(
        t.id, t.tratamientoId, t.previsto.toEpochMilliseconds(), t.dosis.milesimas, t.unidad, t.estado.name,
        t.horaReal?.toEpochMilliseconds(), if (t.stockIndicado) 1L else 0L,
    )

    override suspend fun resolver(toma: Toma, consumos: List<Consumo>, envases: List<Envase>, siguiente: Toma?): Unit = withContext(io) {
        db.transaction {
            q.actualizar(toma.estado.name, toma.horaReal?.toEpochMilliseconds(), if (toma.stockIndicado) 1L else 0L, toma.apunte, toma.id)
            consumos.forEach { q.insertarConsumo(it.tomaId, it.envaseId, it.cantidad.milesimas, it.registradoEn.toEpochMilliseconds()) }
            envases.forEach { e ->
                db.envaseQueries.actualizar(
                    e.cantidad.milesimas, e.caducidad?.toString(), e.ajustadoEn?.toEpochMilliseconds(), e.retiradoEn?.toEpochMilliseconds(), e.id,
                )
            }
            siguiente?.let { insertar(it) }
        }
    }

    override suspend fun cambiarPrevisto(tomaId: String, previsto: Instant, previstoPauta: Instant?): Unit = withContext(io) {
        q.cambiarPrevisto(previsto.toEpochMilliseconds(), previstoPauta?.toEpochMilliseconds(), tomaId)
    }

    override suspend fun moverPendientes(cambios: Map<String, Pair<Instant, Instant?>>): Unit = withContext(io) {
        // Dos pasadas en una transacción, como moverMarcas: primero se apartan todas las tomas a −(destino), que no
        // coincide con ningún instante real ni entre sí, y después se colocan en su destino. Así el destino de una
        // puede ser el origen de otra sin romper UNIQUE (tratamiento_id, previsto) (D-239(1), ADR-003).
        // `cambiarPrevisto` solo actúa sobre pendientes: las demás quedan intactas en las dos pasadas.
        db.transaction {
            cambios.forEach { (id, c) -> q.cambiarPrevisto(-c.first.toEpochMilliseconds(), c.second?.toEpochMilliseconds(), id) }
            cambios.forEach { (id, c) -> q.cambiarPrevisto(c.first.toEpochMilliseconds(), c.second?.toEpochMilliseconds(), id) }
        }
    }

    override suspend fun consumosDe(tomaId: String): List<Consumo> = withContext(io) {
        q.consumosDe(tomaId).executeAsList().map {
            Consumo(it.toma_id, it.envase_id, Cantidad(it.cantidad), Instant.fromEpochMilliseconds(it.registrado_en))
        }
    }

    override suspend fun borrarPendientes(ids: List<String>): Unit = withContext(io) {
        db.transaction { ids.forEach { q.borrarPendiente(it) } }
    }

    override suspend fun eliminar(ids: List<String>, marcar: Set<String>): Unit = withContext(io) {
        db.transaction {
            val todas = q.todas(::toma).executeAsList().associateBy { it.id }
            ids.mapNotNull { todas[it] }.forEach { t ->
                q.borrarConsumosDe(t.id)
                q.borrar(t.id)
                if (t.id in marcar) db.tomaBorradaQueries.marcar(t.tratamientoId, t.previsto.toEpochMilliseconds())
            }
        }
    }

    override suspend fun cambiarHorasPauta(cambios: Map<String, Instant?>): Unit = withContext(io) {
        db.transaction { cambios.forEach { (id, pauta) -> q.cambiarPrevistoPauta(pauta?.toEpochMilliseconds(), id) } }
    }

    override suspend fun moverMarcas(cambios: Map<Pair<String, Instant>, Instant>): Unit = withContext(io) {
        // Primero se quitan todas las de origen y después se insertan las de destino, para no perder una marca
        // cuyo destino coincide con el origen de otra (D-151, D-231).
        db.transaction {
            cambios.keys.forEach { (t, de) -> db.tomaBorradaQueries.desmarcar(t, de.toEpochMilliseconds()) }
            cambios.forEach { (de, a) -> db.tomaBorradaQueries.marcar(de.first, a.toEpochMilliseconds()) }
        }
    }

    override suspend fun quitarMarcas(marcas: Collection<Pair<String, Instant>>): Unit = withContext(io) {
        db.transaction { marcas.forEach { (t, previsto) -> db.tomaBorradaQueries.desmarcar(t, previsto.toEpochMilliseconds()) } }
    }

    override suspend fun marcasEliminadas(): List<Pair<String, Instant>> = withContext(io) {
        db.tomaBorradaQueries.todas().executeAsList().map { it.tratamiento_id to Instant.fromEpochMilliseconds(it.previsto) }
    }

    override suspend fun cambiarApunte(tomaId: String, apunte: String?): Unit = withContext(io) {
        q.cambiarApunte(apunte, tomaId)
    }

    override suspend fun revertir(toma: Toma, envases: List<Envase>, borrarSiguiente: String?): Unit = withContext(io) {
        db.transaction {
            q.actualizar(toma.estado.name, toma.horaReal?.toEpochMilliseconds(), if (toma.stockIndicado) 1L else 0L, toma.apunte, toma.id)
            q.borrarConsumosDe(toma.id)
            envases.forEach { e ->
                db.envaseQueries.actualizar(
                    e.cantidad.milesimas, e.caducidad?.toString(), e.ajustadoEn?.toEpochMilliseconds(), e.retiradoEn?.toEpochMilliseconds(), e.id,
                )
            }
            borrarSiguiente?.let { q.borrar(it) }
        }
    }
}

@Suppress("LongParameterList")
private fun toma(
    id: String, tratamientoId: String, previsto: Long, dosis: Long, unidad: String, estado: String, horaReal: Long?, stockIndicado: Long,
    apunte: String?, previstoPauta: Long?,
) = Toma(
    id = id,
    tratamientoId = tratamientoId,
    previsto = Instant.fromEpochMilliseconds(previsto),
    dosis = Cantidad(dosis),
    unidad = unidad,
    estado = EstadoToma.valueOf(estado),
    horaReal = horaReal?.let { Instant.fromEpochMilliseconds(it) },
    stockIndicado = stockIndicado != 0L,
    apunte = apunte,
    previstoPauta = previstoPauta?.let { Instant.fromEpochMilliseconds(it) },
)
