package es.botifam.dominio.grupo

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.GeneradorIds
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.Validacion
import es.botifam.dominio.miembros.Miembro

/** F001: crea el grupo y el primer miembro. Una instalación configurada no repite el proceso. */
class ConfiguracionInicial(
    private val repositorio: RepositorioGrupo,
    private val ids: GeneradorIds,
) {
    sealed interface Resultado {
        data class Completada(val grupo: Grupo, val miembro: Miembro) : Resultado
        data class Rechazada(
            val errorGrupo: ErrorValidacion?,
            val errorMiembro: ErrorValidacion?,
        ) : Resultado
        data object YaConfigurada : Resultado
    }

    suspend fun estaConfigurada(): Boolean = repositorio.obtener() != null

    suspend fun completar(nombreGrupo: String, nombreMiembro: String): Resultado {
        if (estaConfigurada()) return Resultado.YaConfigurada
        val grupo = Nombre.crear(nombreGrupo)
        val miembro = Nombre.crear(nombreMiembro)
        if (grupo !is Validacion.Valido || miembro !is Validacion.Valido) {
            return Resultado.Rechazada(
                errorGrupo = (grupo as? Validacion.Invalido)?.error,
                errorMiembro = (miembro as? Validacion.Invalido)?.error,
            )
        }
        val nuevoGrupo = Grupo(id = ids.nuevo(), nombre = grupo.valor)
        val primerMiembro = Miembro(id = ids.nuevo(), grupoId = nuevoGrupo.id, nombre = miembro.valor)
        repositorio.crearConPrimerMiembro(nuevoGrupo, primerMiembro)
        return Resultado.Completada(nuevoGrupo, primerMiembro)
    }
}
