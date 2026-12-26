package es.botifam.ui.miembros

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.grupo.FranjaAlarma
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.miembros.TratamientoActivo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime

/** P17 Alta, edición y retirada de un miembro (F002). `id` nulo es un alta. */
class FormularioMiembroViewModel(
    private val gestion: GestionMiembros,
    private val id: String?,
) : ViewModel() {

    data class Estado(
        val esAlta: Boolean,
        val nombre: String = "",
        val error: ErrorValidacion? = null,
        val puedeRetirar: Boolean = false,
        /** Franja de alarma del miembro (D-146): solo al editar; se guarda al cambiarla. */
        val franja: FranjaAlarma? = null,
        val errorFranja: ErrorValidacion? = null,
        /** Diálogo de retirada abierto, con los tratamientos activos que se finalizarán (BR-006a). */
        val confirmarRetirada: List<TratamientoActivo>? = null,
        val terminado: Boolean = false,
    )

    private val _estado = MutableStateFlow(Estado(esAlta = id == null))
    val estado: StateFlow<Estado> = _estado.asStateFlow()

    init {
        if (id != null) {
            viewModelScope.launch {
                val miembro = gestion.obtener(id)
                if (miembro == null || miembro.retiradoEn != null) {
                    _estado.update { it.copy(terminado = true) }
                } else {
                    _estado.update {
                        it.copy(
                            nombre = miembro.nombre.texto,
                            puedeRetirar = gestion.puedeRetirar(id),
                            franja = miembro.franja,
                        )
                    }
                }
            }
        }
    }

    fun editar(texto: String) = _estado.update { it.copy(nombre = texto, error = null) }

    private var guardandoFranja: Job? = null

    fun cambiarFranja(activa: Boolean, inicio: LocalTime, fin: LocalTime) {
        val id = id ?: return
        val anterior = guardandoFranja
        guardandoFranja = viewModelScope.launch {
            anterior?.join()
            val error = gestion.cambiarFranja(id, activa, inicio, fin)
            _estado.update {
                if (error != null) it.copy(errorFranja = error)
                else it.copy(franja = gestion.obtener(id)?.franja ?: it.franja, errorFranja = null)
            }
        }
    }

    fun guardar() {
        val nombre = _estado.value.nombre
        viewModelScope.launch {
            // El nombre se guarda sobre el miembro ya actualizado con su franja.
            guardandoFranja?.join()
            val r = if (id == null) gestion.crear(nombre) else gestion.renombrar(id, nombre)
            _estado.update {
                when (r) {
                    is GestionMiembros.Resultado.Rechazado -> it.copy(error = r.error)
                    else -> it.copy(terminado = true)
                }
            }
        }
    }

    fun pedirRetirada() {
        val id = id ?: return
        viewModelScope.launch {
            val tratamientos = gestion.tratamientosActivos(id)
            _estado.update { it.copy(confirmarRetirada = tratamientos) }
        }
    }

    fun cancelarRetirada() = _estado.update { it.copy(confirmarRetirada = null) }

    fun retirar() {
        val id = id ?: return
        viewModelScope.launch {
            gestion.retirar(id)
            _estado.update { it.copy(confirmarRetirada = null, terminado = true) }
        }
    }
}
