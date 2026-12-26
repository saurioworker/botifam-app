package es.botifam.ui.botiquin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.botiquin.DatosMedicamento
import es.botifam.dominio.botiquin.GestionBotiquin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** P14 Alta y edición de medicamento (F003). `id` nulo es un alta. */
class FormularioMedicamentoViewModel(
    private val gestion: GestionBotiquin,
    private val id: String?,
) : ViewModel() {

    data class Estado(
        val esAlta: Boolean,
        val nombre: String = "",
        val unidad: String = "",
        val concentracion: String = "",
        val presentacion: String = "",
        val umbral: String = "",
        val observaciones: String = "",
        val errores: DatosMedicamento.Companion.Errores = DatosMedicamento.Companion.Errores(),
        val repetido: Boolean = false,
        /** Tras guardar: id del medicamento, para abrir su detalle tras el alta (D-074). */
        val guardado: String? = null,
    )

    private val _estado = MutableStateFlow(Estado(esAlta = id == null))
    val estado: StateFlow<Estado> = _estado.asStateFlow()

    init {
        if (id != null) {
            viewModelScope.launch {
                gestion.obtener(id)?.datos?.let { d ->
                    _estado.update {
                        it.copy(
                            nombre = d.nombre, unidad = d.unidad, concentracion = d.concentracion.orEmpty(),
                            presentacion = d.presentacion.orEmpty(), umbral = d.umbral?.texto().orEmpty(),
                            observaciones = d.observaciones.orEmpty(),
                        )
                    }
                }
            }
        }
    }

    /** Al editar se retiran los errores mostrados: se vuelven a comprobar al guardar. */
    fun editar(cambio: (Estado) -> Estado) = _estado.update { cambio(it).copy(repetido = false, errores = DatosMedicamento.Companion.Errores()) }

    fun guardar() {
        val e = _estado.value
        val (datos, errores) = DatosMedicamento.crear(e.nombre, e.unidad, e.concentracion, e.presentacion, e.observaciones, e.umbral)
        if (datos == null) {
            _estado.update { it.copy(errores = errores) }
            return
        }
        viewModelScope.launch {
            val r = if (id == null) gestion.crear(datos) else gestion.editar(id, datos)
            _estado.update {
                when (r) {
                    is GestionBotiquin.Resultado.Hecho -> it.copy(guardado = r.valor.id, errores = errores)
                    GestionBotiquin.Resultado.Repetido -> it.copy(repetido = true, errores = errores)
                    GestionBotiquin.Resultado.NoEncontrado -> it.copy(guardado = id)
                }
            }
        }
    }
}
