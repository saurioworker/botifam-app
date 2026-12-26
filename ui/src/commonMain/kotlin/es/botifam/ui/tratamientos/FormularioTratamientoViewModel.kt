package es.botifam.ui.tratamientos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.comun.comparable
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.Tratamiento
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn

/**
 * P07 Nuevo tratamiento, P10 Modificar tratamiento (con `tratamientoId`) y P08 editor de pauta
 * (F004, F005, F009; D-056, D-064).
 */
class FormularioTratamientoViewModel(
    private val gestion: GestionTratamientos,
    miembros: GestionMiembros,
    botiquin: GestionBotiquin,
    private val reloj: Reloj,
    miembroInicial: String?,
    private val tratamientoId: String? = null,
    private val tomas: GestionTomas? = null,
) : ViewModel() {

    data class Estado(
        val miembroId: String?,
        val medicamentoId: String? = null,
        val inicio: LocalDate,
        val fin: LocalDate? = null,
        val pauta: Pauta? = null,
        val conAlarma: Boolean = false,
        val motivo: String = "",
        val observaciones: String = "",
        val errores: List<ErrorValidacion> = emptyList(),
        /** Editor de pauta abierto (P08). */
        val editor: EditorPautaEstado? = null,
        /** Aviso de mismo medicamento (BR-021a): el tratamiento existente. */
        val aviso: Tratamiento? = null,
        /** Hecho: creado (P07) o modificado (P10). */
        val creado: Boolean = false,
        /** P10: el tratamiento tal como estaba; nulo en P07. */
        val original: Tratamiento? = null,
        /** P10: día desde el que se aplica la nueva pauta; nulo es «desde ahora» (D-061). */
        val desdeDia: LocalDate? = null,
        /** P10: atrasadas que quedarían al aplicar la pauta desde ahora; abre la pregunta (D-033, D-116). */
        val atrasadas: List<Toma>? = null,
    ) {
        val edicion: Boolean get() = original != null

        /** La pauta del formulario difiere de la vigente: solo entonces se pregunta desde cuándo (D-061). */
        val pautaCambiada: Boolean get() = original != null && pauta != original.pauta
    }

    /** Miembros y medicamentos activos que se ofrecen (F004). */
    val opciones: StateFlow<Pair<List<Miembro>, List<Medicamento>>> = combine(miembros.observar(), botiquin.observarMedicamentos()) { ms, meds ->
        ms.filter { it.retiradoEn == null }.sortedBy { comparable(it.nombre.texto) } to
            meds.filter { it.retiradoEn == null }.sortedBy { comparable(it.nombreCompleto) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<Miembro>() to emptyList())

    private val _estado = MutableStateFlow(Estado(miembroId = miembroInicial, inicio = gestion.hoy()))
    val estado: StateFlow<Estado> = _estado.asStateFlow()

    init {
        if (tratamientoId != null) viewModelScope.launch {
            val t = gestion.obtener(tratamientoId) ?: return@launch
            _estado.update {
                it.copy(
                    miembroId = t.miembroId, medicamentoId = t.medicamentoId, inicio = t.inicio, fin = t.fin, pauta = t.pauta,
                    conAlarma = t.conAlarma, motivo = t.motivo.orEmpty(), observaciones = t.observaciones.orEmpty(), original = t,
                )
            }
        }
    }

    fun editar(cambio: (Estado) -> Estado) = _estado.update { cambio(it).copy(errores = emptyList()) }

    fun abrirEditor() = _estado.update { e ->
        val base = EditorPautaEstado.nuevo(e.inicio, reloj.ahora(), reloj.zona())
        e.copy(editor = e.pauta?.let { EditorPautaEstado.desde(it, base, reloj.zona()) } ?: base)
    }

    fun editarPauta(cambio: (EditorPautaEstado) -> EditorPautaEstado) =
        _estado.update { e -> e.copy(editor = e.editor?.let { cambio(it).copy(errores = emptyList()) }) }

    fun cerrarEditor() = _estado.update { it.copy(editor = null) }

    fun aceptarPauta() = _estado.update { e ->
        val ed = e.editor ?: return@update e
        val (pauta, errores) = ed.construir(reloj.zona(), e.inicio.atStartOfDayIn(reloj.zona()))
        if (pauta == null) e.copy(editor = ed.copy(errores = errores)) else e.copy(pauta = pauta, editor = null, errores = emptyList())
    }

    private fun borrador(e: Estado) = GestionTratamientos.Borrador(
        e.miembroId, e.medicamentoId, e.inicio, e.fin, e.pauta, e.motivo, e.observaciones, e.conAlarma,
    )

    private fun cambios(e: Estado) = GestionTratamientos.Cambios(
        e.motivo, e.observaciones, e.conAlarma, e.fin,
        pauta = e.pauta.takeIf { e.pautaCambiada },
        desde = e.desdeDia.takeIf { e.pautaCambiada },
    )

    fun guardar() {
        val e = _estado.value
        if (e.edicion) return guardarCambios(e)
        viewModelScope.launch {
            val errores = gestion.validar(borrador(e))
            if (errores.isNotEmpty()) {
                _estado.update { it.copy(errores = errores) }
                return@launch
            }
            val existente = gestion.yaTieneElMedicamento(e.miembroId!!, e.medicamentoId!!)
            if (existente != null) _estado.update { it.copy(aviso = existente) } else crear()
        }
    }

    /** P10: valida; si la pauta cambia desde ahora y quedan atrasadas, pregunta antes (D-033, D-116). */
    private fun guardarCambios(e: Estado) {
        val id = tratamientoId ?: return
        viewModelScope.launch {
            val c = cambios(e)
            val errores = gestion.validarCambios(id, c)
            if (errores.isNotEmpty()) {
                _estado.update { it.copy(errores = errores) }
                return@launch
            }
            val atrasadas = if (c.pauta != null && c.desde == null) tomas?.atrasadasDe(id).orEmpty() else emptyList()
            if (atrasadas.isNotEmpty()) _estado.update { it.copy(atrasadas = atrasadas) } else aplicar(c, omitirAtrasadas = false)
        }
    }

    /** Respuesta a la pregunta de atrasadas: conservarlas pendientes u omitirlas (D-033). */
    fun resolverAtrasadas(omitir: Boolean) {
        val c = cambios(_estado.value)
        _estado.update { it.copy(atrasadas = null) }
        viewModelScope.launch { aplicar(c, omitir) }
    }

    fun cancelarAtrasadas() = _estado.update { it.copy(atrasadas = null) }

    private suspend fun aplicar(c: GestionTratamientos.Cambios, omitirAtrasadas: Boolean) {
        val errores = gestion.modificar(tratamientoId!!, c, omitirAtrasadas)
        _estado.update { if (errores.isEmpty()) it.copy(creado = true) else it.copy(errores = errores) }
    }

    fun cancelarAviso() = _estado.update { it.copy(aviso = null) }

    fun crear() {
        val e = _estado.value
        viewModelScope.launch {
            when (val r = gestion.crear(borrador(e))) {
                is GestionTratamientos.Resultado.Creado -> _estado.update { it.copy(aviso = null, creado = true) }
                is GestionTratamientos.Resultado.Rechazado -> _estado.update { it.copy(aviso = null, errores = r.errores) }
            }
        }
    }
}
