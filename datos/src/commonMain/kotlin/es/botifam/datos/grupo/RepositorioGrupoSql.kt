package es.botifam.datos.grupo

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import es.botifam.datos.db.BotiFamDatabase
import es.botifam.datos.db.Grupo as FilaGrupo
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.valorValido
import es.botifam.dominio.grupo.AntelacionCaducidad
import es.botifam.dominio.grupo.Escalado
import es.botifam.dominio.grupo.FranjaAlarma
import es.botifam.dominio.grupo.Grupo
import es.botifam.dominio.grupo.RepositorioGrupo
import es.botifam.dominio.miembros.Miembro
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import es.botifam.datos.miembros.insertarMiembro
import kotlinx.datetime.LocalTime

class RepositorioGrupoSql(
    private val db: BotiFamDatabase,
    private val io: CoroutineContext,
) : RepositorioGrupo {

    override suspend fun obtener(): Grupo? = withContext(io) {
        db.grupoQueries.obtener().executeAsOneOrNull()?.aDominio()
    }

    override fun observar(): Flow<Grupo?> =
        db.grupoQueries.obtener(::filaADominio).asFlow().mapToOneOrNull(io)

    override suspend fun crearConPrimerMiembro(grupo: Grupo, miembro: Miembro): Unit = withContext(io) {
        db.transaction {
            db.grupoQueries.insertar(
                id = grupo.id,
                nombre = grupo.nombre.texto,
                franja_activa = SIN_USO.activa.aEntero(),
                franja_inicio = SIN_USO.inicio.aTexto(),
                franja_fin = SIN_USO.fin.aTexto(),
                escalado_activo = grupo.escalado.activo.aEntero(),
                escalado_minutos = grupo.escalado.minutos.toLong(),
                antelacion_caducidad_dias = grupo.antelacionCaducidad.dias.toLong(),
            )
            insertarMiembro(db, miembro)
        }
    }

    override suspend fun actualizar(grupo: Grupo): Unit = withContext(io) {
        db.grupoQueries.actualizar(
            nombre = grupo.nombre.texto,
            franja_activa = SIN_USO.activa.aEntero(),
            franja_inicio = SIN_USO.inicio.aTexto(),
            franja_fin = SIN_USO.fin.aTexto(),
            escalado_activo = grupo.escalado.activo.aEntero(),
            escalado_minutos = grupo.escalado.minutos.toLong(),
            antelacion_caducidad_dias = grupo.antelacionCaducidad.dias.toLong(),
            id = grupo.id,
        )
    }
}

/** Valor que se guarda en las columnas franja_* del grupo, que ya no se usan (D-146). */
private val SIN_USO = FranjaAlarma.PROPUESTA

private fun FilaGrupo.aDominio() = filaADominio(
    id, nombre, franja_activa, franja_inicio, franja_fin, escalado_activo, escalado_minutos, antelacion_caducidad_dias,
)

@Suppress("LongParameterList", "UNUSED_PARAMETER")
private fun filaADominio(
    id: String,
    nombre: String,
    franjaActiva: Long,
    franjaInicio: String,
    franjaFin: String,
    escaladoActivo: Long,
    escaladoMinutos: Long,
    antelacionDias: Long,
) = Grupo(
    id = id,
    nombre = Nombre.crear(nombre).valorValido(),
    escalado = Escalado.crear(escaladoActivo != 0L, escaladoMinutos.toInt()).valorValido(),
    antelacionCaducidad = AntelacionCaducidad.crear(antelacionDias.toInt()).valorValido(),
)

internal fun Boolean.aEntero(): Long = if (this) 1L else 0L

/** Hora local en texto `HH:mm` (ADR-005). */
internal fun LocalTime.aTexto(): String = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
