package es.botifam.ui.alarma

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.avisos.AlarmaDeToma
import es.botifam.dominio.avisos.GestionAvisos
import es.botifam.dominio.avisos.TarjetaAlarma
import es.botifam.dominio.avisos.TomaEnAlarma
import es.botifam.dominio.avisos.TomaEnPantalla
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.tomas.Aplazamiento
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.OpcionesPosponer
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.GestionTratamientos
import kotlin.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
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
 * ViewModel de P21 con todas las alarmas activas (D-234, ADR-006). `iniciales`, las tarjetas al abrir o restaurar.
 * `silenciadas`, los instantes de alarma silenciados (los aporta Android). `alSilenciar`, silencia los instantes
 * que recibe. «Silenciar», el volumen y cualquier acción la llaman con todas las alarmas de la pantalla (D-234(3), (12)).
 */
class AlarmaViewModel(
    private val tomas: GestionTomas,
    tratamientos: GestionTratamientos,
    private val avisos: GestionAvisos,
    private val zona: TimeZone,
    iniciales: List<TomaEnPantalla>,
    silenciadas: Flow<Set<Instant>>,
    private val alSilenciar: (Set<Instant>) -> Unit,
) : ViewModel() {

    /**
     * Pantalla de una sola alarma, la del instante de la primera de `mostradas` (constructor anterior, P5):
     * `silenciada` cierto equivale a ese instante en `silenciadas`, y `alSilenciar()` lo silencia.
     */
    constructor(
        tomas: GestionTomas,
        tratamientos: GestionTratamientos,
        avisos: GestionAvisos,
        zona: TimeZone,
        mostradas: List<TomaEnAlarma>,
        silenciada: StateFlow<Boolean>,
        alSilenciar: () -> Unit,
    ) : this(
        tomas, tratamientos, avisos, zona,
        mostradas.map { TomaEnPantalla(it, alarmaUnica(mostradas)) },
        silenciada.map { if (it) setOf(alarmaUnica(mostradas)) else emptySet() },
        { _ -> alSilenciar() },
    )

    /**
     * @property hoy día actual, para «hoy, HH:mm» o «mañana, HH:mm» y para la fecha de UX-07.
     * @property silenciada `AlarmaDeToma.silenciadaEnPantalla` (D-234(11)).
     * @property puedeCerrar `AlarmaDeToma.puedeCerrarPantalla` (D-234(11)).
     * @property sinToques la pantalla no atiende toques: desde que llega una tarjeta hasta [PAUSA_TOQUES_MS] después
     *   del desplazamiento (D-234(5), (14)).
     * @property desplazarA id de la toma hasta la que hay que desplazar la lista; nulo si no hay que desplazar.
     * @property anuncio tarjetas que TalkBack anuncia como «Nueva alarma» (D-234(6)); `numero` cambia en cada anuncio.
     */
    data class Estado(
        val cargado: Boolean = false,
        val tarjetas: List<TarjetaAlarma> = emptyList(),
        val silenciada: Boolean = false,
        val puedeCerrar: Boolean = false,
        val hoy: LocalDate? = null,
        val sinToques: Boolean = false,
        val desplazarA: String? = null,
        val anuncio: Anuncio? = null,
    )

    /** Anuncio de TalkBack de las tarjetas añadidas (D-234(6)). */
    data class Anuncio(val tarjetas: List<TarjetaAlarma>, val numero: Int)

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
     * Lo que llegó con la hoja de posponer abierta y se aplica al cerrarla (D-234(7), (14)).
     * @property destino la primera tarjeta llegada (nueva o vuelta); @property nuevas las añadidas, para anunciarlas.
     */
    private data class Aplazado(val destino: String, val nuevas: List<String>)

    /** Estado propio de la pantalla, aparte de los datos guardados. */
    private data class Pantalla(
        val mostradas: List<TomaEnPantalla>,
        val sinToques: Boolean = false,
        val desplazarA: String? = null,
        /** Ids que se anuncian y número del anuncio (D-234(6)). */
        val anuncio: Pair<List<String>, Int>? = null,
        val aplazado: Aplazado? = null,
    )

    private val pantalla = MutableStateFlow(Pantalla(iniciales))
    private val orden = Mutex()
    private var pausa: Job? = null
    private var numeroAnuncio = 0

    /** Últimos datos con que se calculó [estado]: ids de las tarjetas presentes y alarmas silenciadas. */
    private var presentes: Set<String>? = null
    private var silenciadasActuales: Set<Instant> = emptySet()

    /**
     * Se recalcula (`GestionAvisos.tarjetasAlarma`) cuando cambian las tomas, los tratamientos, las alarmas
     * silenciadas o la pantalla, con un pulso de 30 s (vencimiento, medianoche) y tras cada acción (D-178(8), (13)).
     */
    val estado: StateFlow<Estado> = combine(
        combine(tomas.observar(), tratamientos.observar(), pulso, recalculo) { _, _, _, _ -> },
        silenciadas,
        pantalla,
    ) { _, s, p ->
        val tarjetas = avisos.tarjetasAlarma(p.mostradas.map { it.toma })
        val alarmaDe = p.mostradas.associate { it.toma.tomaId to it.alarma }
        val ids = tarjetas.map { it.tomaId }.toSet()
        presentes = ids
        silenciadasActuales = s
        Estado(
            cargado = true,
            tarjetas = tarjetas,
            silenciada = AlarmaDeToma.silenciadaEnPantalla(tarjetas.mapNotNull { alarmaDe[it.tomaId] }, s),
            puedeCerrar = AlarmaDeToma.puedeCerrarPantalla(
                tarjetas.mapNotNull { t -> alarmaDe[t.tomaId]?.let { it to t.estado } },
                s,
            ),
            hoy = tomas.ahora().toLocalDateTime(zona).date,
            sinToques = p.sinToques,
            desplazarA = p.desplazarA,
            anuncio = p.anuncio?.let { (anunciadas, numero) ->
                tarjetas.filter { it.tomaId in anunciadas }.takeIf { it.isNotEmpty() }?.let { Anuncio(it, numero) }
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Estado())

    private val _posponer = MutableStateFlow<HojaPosponer?>(null)
    val posponer: StateFlow<HojaPosponer?> = _posponer.asStateFlow()

    /** Instante actual del reloj de la app (ADR-005), para la hora inicial del selector de la hoja. */
    internal fun ahora(): Instant = tomas.ahora()

    private fun recalcular() = recalculo.update { it + 1 }

    /** Tarjetas de la pantalla, en orden, con su alarma; para guardar el estado (#15). */
    val mostradas: StateFlow<List<TomaEnPantalla>> =
        pantalla.map { it.mostradas }.stateIn(viewModelScope, SharingStarted.Eagerly, iniciales)

    /** Tomas listadas de las tarjetas, en orden. */
    private fun listadas(): List<TomaEnAlarma> = pantalla.value.mostradas.map { it.toma }

    /**
     * Alarmas de las tarjetas presentes (D-234(3), (11)): las de las tomas que siguen existiendo, según el último
     * cálculo de [estado]; antes del primero, las de todas las tarjetas.
     */
    private fun alarmasPresentes(): Set<Instant> {
        val ids = presentes
        return pantalla.value.mostradas.filter { ids == null || it.toma.tomaId in ids }.map { it.alarma }.toSet()
    }

    private fun silenciarTodas() = alSilenciar(alarmasPresentes())

    /** Alarma que suena o se vuelve a leer: `GestionAvisos.abrirAlarma(listadas)` y `AlarmaDeToma.anadir` (D-234(1), (4), (7)–(9)). */
    fun anadirAlarma(instante: Instant, listadas: List<TomaEnAlarma>) {
        viewModelScope.launch {
            orden.withLock {
                val pendientes = avisos.abrirAlarma(listadas)
                val r = AlarmaDeToma.anadir(pantalla.value.mostradas, instante, pendientes)
                val destino = r.nuevas.firstOrNull() ?: r.vueltas.firstOrNull()
                if (destino == null) {
                    pantalla.update { it.copy(mostradas = r.mostradas) }
                } else if (_posponer.value != null) {
                    // Con la hoja abierta, la hoja no cambia: se aplica al cerrarla (D-234(7), (14)).
                    pantalla.update {
                        val previo = it.aplazado
                        it.copy(
                            mostradas = r.mostradas,
                            aplazado = Aplazado(previo?.destino ?: destino, previo?.nuevas.orEmpty() + r.nuevas),
                        )
                    }
                } else {
                    pantalla.update { llegada(it.copy(mostradas = r.mostradas), destino, r.nuevas) }
                }
            }
        }
    }

    /** Desplaza hasta `destino`, deja la pantalla sin toques y anuncia `nuevas` (D-234(4)–(6)). */
    private fun llegada(p: Pantalla, destino: String, nuevas: List<String>): Pantalla {
        pausa?.cancel()
        pausa = null
        return p.copy(
            sinToques = true,
            desplazarA = destino,
            anuncio = if (nuevas.isEmpty()) p.anuncio else nuevas to ++numeroAnuncio,
            aplazado = null,
        )
    }

    /** Aplica lo que llegó con la hoja abierta (D-234(14)). */
    private fun aplicarAplazado() {
        pantalla.update { p -> p.aplazado?.let { llegada(p, it.destino, it.nuevas) } ?: p }
    }

    /** La UI terminó el desplazamiento automático; `movida`, si la lista cambió de posición (D-234(5)). */
    fun desplazado(movida: Boolean) {
        pausa?.cancel()
        pausa = null
        if (!movida) {
            pantalla.update { it.copy(desplazarA = null, sinToques = false) }
            return
        }
        pantalla.update { it.copy(desplazarA = null) }
        pausa = viewModelScope.launch {
            delay(PAUSA_TOQUES_MS)
            pantalla.update { if (it.desplazarA == null) it.copy(sinToques = false) else it }
        }
    }

    private val sinToques: Boolean get() = pantalla.value.sinToques

    /** «Silenciar» (BR-096, D-234(3)): `alSilenciar` con todas las alarmas de la pantalla; nada si `sinToques`. */
    fun silenciar() {
        if (sinToques) return
        silenciarTodas()
    }

    /** Botón de volumen (D-195, D-234(3), (14)): como [silenciar], también con `sinToques`. */
    fun silenciarConVolumen() = silenciarTodas()

    /** Si el volumen debe tratarse como con la alarma silenciada (D-195(1)): el mismo cálculo que `Estado.silenciada`, con el estado actual. */
    fun todasSilenciadas(): Boolean = AlarmaDeToma.silenciadaEnPantalla(alarmasPresentes(), silenciadasActuales)

    /**
     * `alSilenciar` con todas las alarmas y `GestionTomas.realizar(tomaId, ahora, null)`. Con `YaResuelta` no
     * registra nada (D-178(5), (8)). Nada si `sinToques` (D-234(14)).
     */
    fun realizar(tomaId: String) {
        if (sinToques) return
        silenciarTodas()
        viewModelScope.launch {
            tomas.realizar(tomaId, tomas.ahora(), null)
            recalcular()
        }
    }

    /** `alSilenciar` con todas las alarmas y `GestionTomas.omitir(tomaId)`. Nada si `sinToques`. */
    fun omitir(tomaId: String) {
        if (sinToques) return
        silenciarTodas()
        viewModelScope.launch {
            tomas.omitir(tomaId)
            recalcular()
        }
    }

    /**
     * `alSilenciar` con todas las alarmas. Después, con `GestionTomas.opcionesPosponer(tomaId)` `Posible`, abre la
     * hoja; si no, no la abre y recalcula, y la tarjeta queda sin «Posponer» (D-178(13)). Nada si `sinToques`.
     */
    fun abrirPosponer(tomaId: String) {
        if (sinToques) return
        silenciarTodas()
        viewModelScope.launch {
            val opciones = tomas.opcionesPosponer(tomaId)
            val toma = tomas.observar().first().firstOrNull { it.id == tomaId }
            val tarjeta = avisos.tarjetasAlarma(listadas()).firstOrNull { it.tomaId == tomaId }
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

    /**
     * `alSilenciar` con todas las alarmas (D-234(12)) y `GestionTomas.posponer`. Con `TomaNoPosponible`, cierra la
     * hoja y recalcula; con otro error, lo muestra. Al cerrarse la hoja, aplica lo que llegó con ella abierta
     * (D-234(14)). Nada si `sinToques`.
     */
    fun confirmarPosponer() {
        if (sinToques) return
        val h = _posponer.value ?: return
        val elegida = h.elegida ?: return
        if (h.error == null) silenciarTodas()
        viewModelScope.launch {
            when (val r = tomas.posponer(h.toma.id, elegida)) {
                is GestionTomas.Resultado.Rechazado -> if (r.error == ErrorValidacion.TomaNoPosponible) {
                    _posponer.value = null
                } else {
                    _posponer.update { it?.copy(error = r.error) }
                }
                else -> _posponer.value = null
            }
            if (_posponer.value == null) aplicarAplazado()
            recalcular()
        }
    }

    /** Cierra la hoja sin registrar nada; la alarma sigue silenciada. Aplica lo que llegó con ella abierta (D-234(14)). */
    fun cerrarPosponer() {
        _posponer.value = null
        aplicarAplazado()
    }

    companion object {
        /** Medio segundo sin toques tras un desplazamiento automático (D-234(5)). */
        const val PAUSA_TOQUES_MS: Long = 500
    }
}

/** Instante de la alarma del constructor de una sola alarma: el de la primera listada. */
private fun alarmaUnica(mostradas: List<TomaEnAlarma>): Instant = mostradas.firstOrNull()?.previsto ?: Instant.DISTANT_PAST
