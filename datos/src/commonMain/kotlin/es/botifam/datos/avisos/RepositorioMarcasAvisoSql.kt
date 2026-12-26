package es.botifam.datos.avisos

import es.botifam.datos.db.BotiFamDatabase
import es.botifam.dominio.avisos.RepositorioMarcasAviso
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.withContext

class RepositorioMarcasAvisoSql(
    private val db: BotiFamDatabase,
    private val io: CoroutineContext,
) : RepositorioMarcasAviso {
    override suspend fun todas(): Set<String> = withContext(io) { db.avisoNotificadoQueries.todas().executeAsList().toSet() }

    override suspend fun reemplazar(claves: Set<String>): Unit = withContext(io) {
        db.transaction {
            db.avisoNotificadoQueries.borrarTodas()
            claves.forEach { db.avisoNotificadoQueries.insertar(it) }
        }
    }
}
