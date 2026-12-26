package es.botifam.dominio.grupo

import es.botifam.dominio.miembros.Miembro
import kotlinx.coroutines.flow.Flow

/** Acceso al grupo y a sus miembros; lo implementa el módulo de datos (ADR-006). */
interface RepositorioGrupo {
    /** El grupo de la instalación, o null si aún no se ha configurado. */
    suspend fun obtener(): Grupo?

    fun observar(): Flow<Grupo?>

    /** Crea el grupo y su primer miembro en una sola transacción (BR-002, ADR-003). */
    suspend fun crearConPrimerMiembro(grupo: Grupo, miembro: Miembro)

    suspend fun actualizar(grupo: Grupo)
}
