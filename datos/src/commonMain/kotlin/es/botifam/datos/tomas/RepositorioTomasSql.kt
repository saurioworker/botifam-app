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

    override suspend fun moverMarca(tratamientoId: String, de: Instant, a: Instant): Unit = withContext(io) {
        db.transaction {
            db.tomaBorradaQueries.desmarcar(tratamientoId, de.toEpochMilliseconds())
            db.tomaBorradaQueries.marcar(tratamientoId, a.toEpochMilliseconds())
        }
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
