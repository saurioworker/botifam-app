package es.botifam.ui.ajustes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.Validacion
import es.botifam.dominio.grupo.AntelacionCaducidad
import es.botifam.dominio.grupo.Escalado
import es.botifam.dominio.grupo.AjustesGrupo
import es.botifam.dominio.grupo.Grupo
import es.botifam.ui.permisos.EstadoPermisos
import es.botifam.ui.permisos.Permisos
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * P20 Ajustes del grupo. Los cambios se aplican sin acción de guardar (D-083): interruptores y horas
 * al momento, y los campos de texto al confirmarlos. Un valor inválido muestra su error y no se guarda.
 */
class AjustesViewModel(
    private val ajustes: AjustesGrupo,
    private val permisos: Permisos,
) : ViewModel() {

    data class Estado(
        val grupo: Grupo? = null,
        val nombre: String = "",
        val minutosEscalado: String = "",
        val diasAntelacion: String = "",
        val errorNombre: ErrorValidacion? = null,
        val errorEscalado: ErrorValidacion? = null,
        val errorAntelacion: ErrorValidacion? = null,
        val permisos: EstadoPermisos? = null,
    )

    private val _estado = MutableStateFlow(Estado())
    val estado: StateFlow<Estado> = _estado.asStateFlow()

    init {
        viewModelScope.launch {
            val inicial = ajustes.observar().filterNotNull().first()
            _estado.update {
                it.copy(
                    nombre = inicial.nombre.texto,
                    minutosEscalado = inicial.escalado.minutos.toString(),
                    diasAntelacion = inicial.antelacionCaducidad.dias.toString(),
                )
            }
            ajustes.observar().filterNotNull().collect { g -> _estado.update { it.copy(grupo = g) } }
        }
        refrescarPermisos()
    }

    /** Se llama al volver a la pantalla, porque los permisos se cambian en los ajustes del dispositivo. */
    fun refrescarPermisos() {
        _estado.update { it.copy(permisos = permisos.estado()) }
    }

    fun abrirAjustes(permiso: es.botifam.ui.permisos.Permiso) = permisos.abrirAjustes(permiso)

    // Campos de texto (nombre, minutos y días): mientras se escribe solo se valida; se guarda al
    // confirmar el campo (al salir de él o con «Hecho»). Un valor inválido no se guarda y el
    // campo vuelve al último valor guardado.

    fun editarNombre(texto: String) =
        _estado.update { it.copy(nombre = texto, errorNombre = Nombre.crear(texto).error()) }

    fun confirmarNombre() {
        val e = _estado.value
        val grupo = e.grupo ?: return
        if (e.errorNombre != null) {
            _estado.update { it.copy(nombre = grupo.nombre.texto, errorNombre = null) }
        } else if (e.nombre.trim() != grupo.nombre.texto) {
            viewModelScope.launch { ajustes.cambiarNombre(e.nombre) }
            _estado.update { it.copy(nombre = e.nombre.trim()) }
        }
    }

    fun cambiarEscaladoActivo(activo: Boolean) {
        val grupo = _estado.value.grupo ?: return
        viewModelScope.launch { ajustes.cambiarEscalado(activo, grupo.escalado.minutos) }
    }

    fun editarMinutosEscalado(texto: String) = _estado.update {
        it.copy(minutosEscalado = texto, errorEscalado = validarEntero(texto) { n -> Escalado.crear(true, n) })
    }

    fun confirmarMinutosEscalado() {
        val e = _estado.value
        val grupo = e.grupo ?: return
        val minutos = e.minutosEscalado.trim().toIntOrNull()
        if (e.errorEscalado != null || minutos == null) {
            _estado.update { it.copy(minutosEscalado = grupo.escalado.minutos.toString(), errorEscalado = null) }
        } else if (minutos != grupo.escalado.minutos) {
            viewModelScope.launch { ajustes.cambiarEscalado(grupo.escalado.activo, minutos) }
        }
    }

    fun editarDiasAntelacion(texto: String) = _estado.update {
        it.copy(diasAntelacion = texto, errorAntelacion = validarEntero(texto) { n -> AntelacionCaducidad.crear(n) })
    }

    fun confirmarDiasAntelacion() {
        val e = _estado.value
        val grupo = e.grupo ?: return
        val dias = e.diasAntelacion.trim().toIntOrNull()
        if (e.errorAntelacion != null || dias == null) {
            _estado.update { it.copy(diasAntelacion = grupo.antelacionCaducidad.dias.toString(), errorAntelacion = null) }
        } else if (dias != grupo.antelacionCaducidad.dias) {
            viewModelScope.launch { ajustes.cambiarAntelacionCaducidad(dias) }
        }
    }

    /** Al abandonar la pantalla se confirman los campos que se estuvieran editando. */
    fun confirmarTodo() {
        confirmarNombre()
        confirmarMinutosEscalado()
        confirmarDiasAntelacion()
    }
}

private fun Validacion<*>.error(): ErrorValidacion? = (this as? Validacion.Invalido)?.error

private fun validarEntero(texto: String, validar: (Int) -> Validacion<*>): ErrorValidacion? {
    val n = texto.trim().toIntOrNull() ?: Int.MIN_VALUE
    return validar(n).error()
}
