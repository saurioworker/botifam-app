package es.botifam.datos.miembros

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import es.botifam.datos.db.BotiFamDatabase
import es.botifam.datos.grupo.aEntero
import es.botifam.datos.grupo.aTexto
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.valorValido
import es.botifam.dominio.grupo.FranjaAlarma
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.miembros.RepositorioMiembros
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

class RepositorioMiembrosSql(
    private val db: BotiFamDatabase,
    private val io: CoroutineContext,
) : RepositorioMiembros {

    override fun observar(): Flow<List<Miembro>> = db.miembroQueries.todos(::fila).asFlow().mapToList(io)

    override suspend fun todos(): List<Miembro> = withContext(io) { db.miembroQueries.todos(::fila).executeAsList() }

    override suspend fun insertar(miembro: Miembro): Unit = withContext(io) {
        insertarMiembro(db, miembro)
    }

    override suspend fun actualizar(miembro: Miembro): Unit = withContext(io) {
        db.miembroQueries.actualizar(
            nombre = miembro.nombre.texto,
            retirado_en = miembro.retiradoEn?.toEpochMilliseconds(),
            franja_activa = miembro.franja.activa.aEntero(),
            franja_inicio = miembro.franja.inicio.aTexto(),
            franja_fin = miembro.franja.fin.aTexto(),
            id = miembro.id,
        )
    }

    override suspend fun retirar(id: String, en: Instant, hoy: LocalDate): Unit = withContext(io) {
        db.transaction {
            db.miembroQueries.retirar(en.toEpochMilliseconds(), id)
            db.tratamientoQueries.finalizarDeMiembro(en.toEpochMilliseconds(), id, hoy.toString())
            db.tomaQueries.borrarPendientesDeMiembro(en.toEpochMilliseconds(), id)
        }
    }
}

/** Inserta un miembro con su franja de alarma (D-146); lo usan también el alta del grupo. */
internal fun insertarMiembro(db: BotiFamDatabase, miembro: Miembro) {
    db.miembroQueries.insertar(
        id = miembro.id,
        grupo_id = miembro.grupoId,
        nombre = miembro.nombre.texto,
        retirado_en = miembro.retiradoEn?.toEpochMilliseconds(),
        franja_activa = miembro.franja.activa.aEntero(),
        franja_inicio = miembro.franja.inicio.aTexto(),
        franja_fin = miembro.franja.fin.aTexto(),
    )
}

@Suppress("LongParameterList")
private fun fila(
    id: String,
    grupoId: String,
    nombre: String,
    retiradoEn: Long?,
    franjaActiva: Long,
    franjaInicio: String,
    franjaFin: String,
) = Miembro(
    id = id,
    grupoId = grupoId,
    nombre = Nombre.crear(nombre).valorValido(),
    retiradoEn = retiradoEn?.let { Instant.fromEpochMilliseconds(it) },
    franja = FranjaAlarma.crear(franjaActiva != 0L, LocalTime.parse(franjaInicio), LocalTime.parse(franjaFin)).valorValido(),
)
