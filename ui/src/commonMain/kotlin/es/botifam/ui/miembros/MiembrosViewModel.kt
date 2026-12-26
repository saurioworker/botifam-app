package es.botifam.ui.miembros

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.comun.comparable
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.miembros.TratamientoActivo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** P16 Lista de miembros y vista de retirados (F002). */
class MiembrosViewModel(private val gestion: GestionMiembros) : ViewModel() {

    data class Fila(val miembro: Miembro, val tratamientos: List<TratamientoActivo>)

    data class Estado(
        val activos: List<Fila> = emptyList(),
        val retirados: List<Fila> = emptyList(),
        val cargado: Boolean = false,
    )

    val estado: StateFlow<Estado> = combine(gestion.observar(), gestion.observarTratamientosActivos()) { miembros, tratamientos ->
        val filas = miembros
            .sortedBy { comparable(it.nombre.texto) }
            .map { Fila(it, tratamientos[it.id].orEmpty()) }
        Estado(
            activos = filas.filter { it.miembro.retiradoEn == null },
            retirados = filas.filter { it.miembro.retiradoEn != null },
            cargado = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Estado())

    /** Nombre del miembro cuya reactivación se rechazó por tener un nombre en uso (BR-003a). */
    private val _reactivacionRechazada = MutableStateFlow<String?>(null)
    val reactivacionRechazada: StateFlow<String?> = _reactivacionRechazada.asStateFlow()

    fun reactivar(miembro: Miembro) {
        viewModelScope.launch {
            if (gestion.reactivar(miembro.id) is GestionMiembros.Resultado.Rechazado) {
                _reactivacionRechazada.value = miembro.nombre.texto
            }
        }
    }

    fun cerrarAviso() {
        _reactivacionRechazada.value = null
    }
}
