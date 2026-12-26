package es.botifam.datos.botiquin

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import es.botifam.datos.db.BotiFamDatabase
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquin
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

class RepositorioBotiquinSql(
    private val db: BotiFamDatabase,
    private val io: CoroutineContext,
) : RepositorioBotiquin {
    private val m get() = db.medicamentoQueries
    private val e get() = db.envaseQueries

    override fun observarMedicamentos(): Flow<List<Medicamento>> = m.todos(::medicamento).asFlow().mapToList(io)

    override fun observarEnvases(): Flow<List<Envase>> = e.todos(::envase).asFlow().mapToList(io)

    override suspend fun medicamentos(): List<Medicamento> = withContext(io) { m.todos(::medicamento).executeAsList() }

    override suspend fun envasesDe(medicamentoId: String): List<Envase> =
        withContext(io) { e.de(medicamentoId, ::envase).executeAsList() }

    override suspend fun insertarMedicamento(medicamento: Medicamento): Unit = withContext(io) {
        val d = medicamento.datos
        m.insertar(
            medicamento.id, medicamento.grupoId, d.nombre, d.unidad, d.concentracion, d.presentacion,
            d.observaciones, d.umbral?.milesimas, medicamento.retiradoEn?.toEpochMilliseconds(),
        )
    }

    override suspend fun actualizarMedicamento(medicamento: Medicamento): Unit = withContext(io) {
        val d = medicamento.datos
        m.actualizar(d.nombre, d.unidad, d.concentracion, d.presentacion, d.observaciones, d.umbral?.milesimas, medicamento.id)
    }

    override suspend fun retirarMedicamento(id: String, en: Instant, hoy: LocalDate): Unit = withContext(io) {
        db.transaction {
            m.retirar(en.toEpochMilliseconds(), id)
            e.retirarDe(en.toEpochMilliseconds(), id)
            db.tratamientoQueries.finalizarDeMedicamento(en.toEpochMilliseconds(), id, hoy.toString())
            db.tomaQueries.borrarPendientesDeMedicamento(en.toEpochMilliseconds(), id)
        }
    }

    override suspend fun reactivarMedicamento(id: String): Unit = withContext(io) { m.reactivar(id) }

    override suspend fun borrarMedicamento(id: String): Unit = withContext(io) {
        db.transaction {
            // Sus «a demanda» sin tomas no lo usan (BR-019a, D-187(3)), pero su clave foránea impediría borrarlo.
            db.tratamientoQueries.borrarADemandaSinTomasDeMedicamento(id)
            m.borrar(id)
        }
    }

    override suspend fun insertarEnvase(envase: Envase): Unit = withContext(io) {
        e.insertar(
            envase.id, envase.medicamentoId, envase.cantidad.milesimas, envase.caducidad?.toString(),
            envase.altaEn.toEpochMilliseconds(), envase.ajustadoEn?.toEpochMilliseconds(), envase.retiradoEn?.toEpochMilliseconds(),
        )
    }

    override suspend fun actualizarEnvase(envase: Envase): Unit = withContext(io) {
        e.actualizar(
            envase.cantidad.milesimas, envase.caducidad?.toString(), envase.ajustadoEn?.toEpochMilliseconds(),
            envase.retiradoEn?.toEpochMilliseconds(), envase.id,
        )
    }
}

@Suppress("LongParameterList")
private fun medicamento(
    id: String, grupoId: String, nombre: String, unidad: String, concentracion: String?, presentacion: String?,
    observaciones: String?, umbral: Long?, retiradoEn: Long?,
) = Medicamento(
    id = id,
    grupoId = grupoId,
    datos = DatosMedicamento(nombre, unidad, concentracion, presentacion, observaciones, umbral?.let { Cantidad(it) }),
    retiradoEn = retiradoEn?.let { Instant.fromEpochMilliseconds(it) },
)

@Suppress("LongParameterList")
private fun envase(
    id: String, medicamentoId: String, cantidad: Long, caducidad: String?, altaEn: Long, ajustadoEn: Long?, retiradoEn: Long?,
) = Envase(
    id = id,
    medicamentoId = medicamentoId,
    cantidad = Cantidad(cantidad),
    caducidad = caducidad?.let { YearMonth.parse(it) },
    altaEn = Instant.fromEpochMilliseconds(altaEn),
    ajustadoEn = ajustadoEn?.let { Instant.fromEpochMilliseconds(it) },
    retiradoEn = retiradoEn?.let { Instant.fromEpochMilliseconds(it) },
)
