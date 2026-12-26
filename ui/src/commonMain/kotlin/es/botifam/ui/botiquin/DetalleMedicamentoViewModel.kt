package es.botifam.ui.botiquin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Existencias
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.grupo.AjustesGrupo
import es.botifam.dominio.grupo.AntelacionCaducidad
import es.botifam.dominio.miembros.TratamientoActivo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth

/** P13 Detalle de medicamento y hojas de envase (P15). */
class DetalleMedicamentoViewModel(
    private val gestion: GestionBotiquin,
    ajustes: AjustesGrupo,
    private val id: String,
) : ViewModel() {

    data class Datos(val medicamento: Medicamento?, val existencias: Existencias?, val cargado: Boolean)

    val datos: StateFlow<Datos> = combine(gestion.observarMedicamentos(), gestion.observarEnvases(), ajustes.observar()) { meds, envases, grupo ->
        val m = meds.firstOrNull { it.id == id }
        val antelacion = (grupo?.antelacionCaducidad ?: AntelacionCaducidad.POR_DEFECTO).dias
        Datos(m, m?.let { Existencias.calcular(it, envases, gestion.hoy(), antelacion) }, cargado = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Datos(null, null, cargado = false))

    /** Tratamientos no finalizados que lo usan (P13). */
    val tratamientos: StateFlow<List<TratamientoActivo>> = gestion.observarTratamientos()
        .map { it[id].orEmpty().sortedBy { t -> es.botifam.dominio.comun.comparable(t.miembro) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Hoja de envase abierta: nuevo (`envase` nulo) o ajuste de uno existente. */
    data class Hoja(
        val envase: Envase?,
        val cantidad: String = "",
        val mes: String = "",
        val anio: String = "",
        val errorCantidad: ErrorValidacion? = null,
        val errorCaducidad: ErrorValidacion? = null,
        val confirmarRetirada: Boolean = false,
    )

    private val _hoja = MutableStateFlow<Hoja?>(null)
    val hoja: StateFlow<Hoja?> = _hoja.asStateFlow()

    /** Tratamientos que se finalizarán, cuando el diálogo de retirada está abierto (BR-018). */
    private val _confirmarRetirada = MutableStateFlow<List<TratamientoActivo>?>(null)
    val confirmarRetirada: StateFlow<List<TratamientoActivo>?> = _confirmarRetirada.asStateFlow()

    fun abrirNuevoEnvase() {
        _hoja.value = Hoja(envase = null)
    }

    private var envaseTrasAltaPedido = false

    /** Tras dar de alta el medicamento se abre «Añadir envase» una sola vez (D-136), también si se recrea la pantalla. */
    fun abrirEnvaseTrasAlta() {
        if (envaseTrasAltaPedido) return
        envaseTrasAltaPedido = true
        abrirNuevoEnvase()
    }

    fun abrirEnvase(e: Envase) {
        _hoja.value = Hoja(
            envase = e,
            cantidad = e.cantidad.texto(),
            mes = e.caducidad?.month?.let { (it.ordinal + 1).toString() }.orEmpty(),
            anio = e.caducidad?.year?.toString().orEmpty(),
        )
    }

    fun cerrarHoja() {
        _hoja.value = null
    }

    fun editarHoja(cantidad: String? = null, mes: String? = null, anio: String? = null) = _hoja.update { h ->
        h?.copy(
            cantidad = cantidad ?: h.cantidad,
            mes = mes ?: h.mes,
            anio = anio ?: h.anio,
            errorCantidad = if (cantidad != null) null else h.errorCantidad,
            errorCaducidad = if (mes != null || anio != null) null else h.errorCaducidad,
        )
    }

    fun guardarHoja() {
        val h = _hoja.value ?: return
        val caducidad = leerCaducidad(h.mes, h.anio)
        if (caducidad == FECHA_INVALIDA) {
            _hoja.update { it?.copy(errorCaducidad = ErrorValidacion.CaducidadInvalida) }
            return
        }
        viewModelScope.launch {
            val error = if (h.envase == null) gestion.anadirEnvase(id, h.cantidad, caducidad).second
            else gestion.ajustarEnvase(h.envase, h.cantidad, caducidad)
            if (error == null) {
                _hoja.value = null
            } else {
                _hoja.update {
                    if (error == ErrorValidacion.CaducidadObligatoria) it?.copy(errorCaducidad = error) else it?.copy(errorCantidad = error)
                }
            }
        }
    }

    fun pedirRetiradaEnvase() = _hoja.update { it?.copy(confirmarRetirada = true) }

    fun cancelarRetiradaEnvase() = _hoja.update { it?.copy(confirmarRetirada = false) }

    fun retirarEnvase() {
        val e = _hoja.value?.envase ?: return
        _hoja.value = null
        viewModelScope.launch { gestion.retirarEnvase(e) }
    }

    fun pedirRetirada() {
        viewModelScope.launch { _confirmarRetirada.value = gestion.tratamientosActivos(id) }
    }

    fun cancelarRetirada() {
        _confirmarRetirada.value = null
    }

    fun retirar(alTerminar: () -> Unit) {
        _confirmarRetirada.value = null
        viewModelScope.launch {
            gestion.retirar(id)
            alTerminar()
        }
    }

    private companion object {
        val FECHA_INVALIDA = YearMonth(1, 1)

        /** Ambos vacíos: sin caducidad. Si no, mes 1..12 y año de cuatro cifras. */
        fun leerCaducidad(mes: String, anio: String): YearMonth? {
            if (mes.isBlank() && anio.isBlank()) return null
            val m = mes.trim().toIntOrNull()
            val a = anio.trim().takeIf { it.length == 4 }?.toIntOrNull()
            return if (m == null || m !in 1..12 || a == null || a < 2000) FECHA_INVALIDA else YearMonth(a, m)
        }
    }
}
