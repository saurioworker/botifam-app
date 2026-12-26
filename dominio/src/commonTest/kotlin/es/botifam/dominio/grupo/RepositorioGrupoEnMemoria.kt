package es.botifam.dominio.grupo

import es.botifam.dominio.miembros.Miembro
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class RepositorioGrupoEnMemoria : RepositorioGrupo {
    val grupo = MutableStateFlow<Grupo?>(null)
    val miembros = mutableListOf<Miembro>()

    override suspend fun obtener(): Grupo? = grupo.value
    override fun observar(): Flow<Grupo?> = grupo
    override suspend fun crearConPrimerMiembro(grupo: Grupo, miembro: Miembro) {
        this.grupo.value = grupo
        miembros += miembro
    }
    override suspend fun actualizar(grupo: Grupo) {
        this.grupo.value = grupo
    }
}
