package es.botifam.ui.botiquin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.botiquin.Existencias
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.comparable
import es.botifam.dominio.grupo.AjustesGrupo
import es.botifam.dominio.grupo.AntelacionCaducidad
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** P12 Botiquín y vista de medicamentos retirados (F003, F008). */
class BotiquinViewModel(
    private val gestion: GestionBotiquin,
    ajustes: AjustesGrupo,
) : ViewModel() {

    data class Fila(val medicamento: Medicamento, val existencias: Existencias)

    data class Retirado(val medicamento: Medicamento, val puedeBorrarse: Boolean)

    data class Estado(
        val activos: List<Fila> = emptyList(),
        val retirados: List<Retirado> = emptyList(),
        val cargado: Boolean = false,
    )

    val estado: StateFlow<Estado> = combine(
        gestion.observarMedicamentos(),
        gestion.observarEnvases(),
        ajustes.observar(),
    ) { meds, envases, grupo ->
        val hoy = gestion.hoy()
        val antelacion = (grupo?.antelacionCaducidad ?: AntelacionCaducidad.POR_DEFECTO).dias
        val ordenados = meds.sortedBy { comparable(it.nombreCompleto) }
        Estado(
            activos = ordenados.filter { it.retiradoEn == null }.map { Fila(it, Existencias.calcular(it, envases, hoy, antelacion)) },
            retirados = ordenados.filter { it.retiradoEn != null }.map { Retirado(it, gestion.puedeBorrarse(it.id)) },
            cargado = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Estado())

    /** Medicamento cuya reactivación se rechazó porque ya hay uno igual (BR-010a). */
    private val _reactivacionRechazada = MutableStateFlow<String?>(null)
    val reactivacionRechazada: StateFlow<String?> = _reactivacionRechazada.asStateFlow()

    /** Medicamento retirado cuyo borrado definitivo se está confirmando (BR-019a). */
    private val _confirmarBorrado = MutableStateFlow<Medicamento?>(null)
    val confirmarBorrado: StateFlow<Medicamento?> = _confirmarBorrado.asStateFlow()

    fun reactivar(m: Medicamento) {
        viewModelScope.launch {
            if (gestion.reactivar(m.id) == GestionBotiquin.Resultado.Repetido) _reactivacionRechazada.value = m.nombreCompleto
        }
    }

    fun cerrarAviso() {
        _reactivacionRechazada.value = null
    }

    fun pedirBorrado(m: Medicamento) {
        _confirmarBorrado.value = m
    }

    fun cancelarBorrado() {
        _confirmarBorrado.value = null
    }

    fun borrar() {
        val m = _confirmarBorrado.value ?: return
        _confirmarBorrado.value = null
        viewModelScope.launch { gestion.borrar(m.id) }
    }
}
