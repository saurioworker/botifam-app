package es.botifam.ui.alarma

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.avisos.AlarmaDeToma
import es.botifam.dominio.avisos.GestionAvisos
import es.botifam.dominio.avisos.TarjetaAlarma
import es.botifam.dominio.avisos.TomaEnAlarma
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.tomas.Aplazamiento
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.OpcionesPosponer
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.GestionTratamientos
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * ViewModel de P21 (ADR-006). `mostradas` son las tarjetas fijadas al abrir (`GestionAvisos.abrirAlarma`).
 * `silenciada` la aporta Android (estado de la notificación). `alSilenciar` silencia la alarma; se llama antes
 * de cualquier acción sobre una toma (D-178(2)).
 */
class AlarmaViewModel(
    private val tomas: GestionTomas,
    tratamientos: GestionTratamientos,
    private val avisos: GestionAvisos,
    private val zona: TimeZone,
    private val mostradas: List<TomaEnAlarma>,
    silenciada: StateFlow<Boolean>,
    private val alSilenciar: () -> Unit,
) : ViewModel() {
    /**
     * @property hoy día actual, para «hoy, HH:mm» o «mañana, HH:mm» y para la fecha de UX-07.
     * @property puedeCerrar `AlarmaDeToma.puedeCerrar(silenciada, estados)`.
     */
    data class Estado(
        val cargado: Boolean = false,
        val tarjetas: List<TarjetaAlarma> = emptyList(),
        val silenciada: Boolean = false,
        val puedeCerrar: Boolean = false,
        val hoy: LocalDate? = null,
    )

    /** Hoja de posponer abierta sobre la alarma (D-160, D-176, D-178(4)). */
    data class HojaPosponer(
        val tarjeta: TarjetaAlarma,
        val toma: Toma,
        val limite: Instant,
        val elegida: Instant? = null,
        val error: ErrorValidacion? = null,
    )

    /** Reloj de la pantalla: cada 30 s, para el vencimiento y la medianoche (D-178(13)), como Hoy. */
    private val pulso = flow {
        while (true) {
            emit(Unit)
            delay(30_000)
        }
    }

    /** Se incrementa tras cada acción, para recalcular aunque no cambien los datos. */
    private val recalculo = MutableStateFlow(0)

    /**
     * Se recalcula (`GestionAvisos.tarjetasAlarma`) cuando cambian las tomas o los tratamientos, con un pulso de
     * 30 s (vencimiento, medianoche) y tras cada acción (D-178(8), (13)).
     */
    val estado: StateFlow<Estado> = combine(tomas.observar(), tratamientos.observar(), silenciada, pulso, recalculo) { _, _, s, _, _ ->
        val tarjetas = avisos.tarjetasAlarma(mostradas)
        Estado(
            cargado = true,
            tarjetas = tarjetas,
            silenciada = s,
            puedeCerrar = AlarmaDeToma.puedeCerrar(s, tarjetas.map { it.estado }),
            hoy = tomas.ahora().toLocalDateTime(zona).date,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Estado())

    private val _posponer = MutableStateFlow<HojaPosponer?>(null)
    val posponer: StateFlow<HojaPosponer?> = _posponer.asStateFlow()

    /** Instante actual del reloj de la app (ADR-005), para la hora inicial del selector de la hoja. */
    internal fun ahora(): Instant = tomas.ahora()

    private fun recalcular() = recalculo.update { it + 1 }

    /** «Silenciar»: solo `alSilenciar` (BR-096). */
    fun silenciar() = alSilenciar()

    /** `alSilenciar` y `GestionTomas.realizar(tomaId, ahora, null)`. Con `YaResuelta` no registra nada (D-178(5), (8)). */
    fun realizar(tomaId: String) {
        alSilenciar()
        viewModelScope.launch {
            tomas.realizar(tomaId, tomas.ahora(), null)
            recalcular()
        }
    }

    /** `alSilenciar` y `GestionTomas.omitir(tomaId)`. */
    fun omitir(tomaId: String) {
        alSilenciar()
        viewModelScope.launch {
            tomas.omitir(tomaId)
            recalcular()
        }
    }

    /**
     * `alSilenciar`. Después, con `GestionTomas.opcionesPosponer(tomaId)` `Posible`, abre la hoja; si no, no la
     * abre y recalcula, y la tarjeta queda sin «Posponer» (D-178(13)).
     */
    fun abrirPosponer(tomaId: String) {
        alSilenciar()
        viewModelScope.launch {
            val opciones = tomas.opcionesPosponer(tomaId)
            val toma = tomas.observar().first().firstOrNull { it.id == tomaId }
            val tarjeta = avisos.tarjetasAlarma(mostradas).firstOrNull { it.tomaId == tomaId }
            _posponer.value = if (opciones is OpcionesPosponer.Posible && toma != null && tarjeta != null) {
                HojaPosponer(tarjeta, toma, opciones.limite)
            } else {
                null
            }
            recalcular()
        }
    }

    /** Como en Hoy: `Aplazamiento.horaElegida` y `Aplazamiento.validar` (D-160, D-176). */
    fun elegirHora(hora: LocalTime) {
        val h = _posponer.value ?: return
        val ahora = tomas.ahora()
        val elegida = Aplazamiento.horaElegida(hora, h.toma, ahora, zona)
        _posponer.value = h.copy(elegida = elegida, error = Aplazamiento.validar(elegida, h.toma, h.limite, ahora))
    }

    /** `GestionTomas.posponer`. Con `TomaNoPosponible`, cierra la hoja y recalcula; con otro error, lo muestra. */
    fun confirmarPosponer() {
        val h = _posponer.value ?: return
        val elegida = h.elegida ?: return
        viewModelScope.launch {
            when (val r = tomas.posponer(h.toma.id, elegida)) {
                is GestionTomas.Resultado.Rechazado -> if (r.error == ErrorValidacion.TomaNoPosponible) {
                    _posponer.value = null
                } else {
                    _posponer.update { it?.copy(error = r.error) }
                }
                else -> _posponer.value = null
            }
            recalcular()
        }
    }

    /** Cierra la hoja sin registrar nada; la alarma sigue silenciada. */
    fun cerrarPosponer() {
        _posponer.value = null
    }
}
