package es.botifam.dominio.grupo

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.Validacion
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalTime

/**
 * Ajustes del grupo (F001, P20). Cada cambio se guarda al hacerlo (D-083); un valor inválido se
 * rechaza y no se guarda. La reconciliación de avisos (BR-094) se añadirá con F010.
 */
class AjustesGrupo(private val repositorio: RepositorioGrupo) {

    fun observar(): Flow<Grupo?> = repositorio.observar()

    suspend fun cambiarNombre(texto: String): ErrorValidacion? =
        aplicar(Nombre.crear(texto)) { grupo, nombre -> grupo.copy(nombre = nombre) }

    suspend fun cambiarEscalado(activo: Boolean, minutos: Int): ErrorValidacion? =
        aplicar(Escalado.crear(activo, minutos)) { grupo, escalado -> grupo.copy(escalado = escalado) }

    suspend fun cambiarAntelacionCaducidad(dias: Int): ErrorValidacion? =
        aplicar(AntelacionCaducidad.crear(dias)) { grupo, antelacion -> grupo.copy(antelacionCaducidad = antelacion) }

    private suspend fun <T> aplicar(validacion: Validacion<T>, cambio: (Grupo, T) -> Grupo): ErrorValidacion? {
        val grupo = repositorio.obtener() ?: error("No hay grupo configurado")
        return when (validacion) {
            is Validacion.Invalido -> validacion.error
            is Validacion.Valido -> {
                repositorio.actualizar(cambio(grupo, validacion.valor))
                null
            }
        }
    }
}
