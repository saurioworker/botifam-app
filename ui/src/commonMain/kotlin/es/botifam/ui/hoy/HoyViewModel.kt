package es.botifam.ui.hoy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.botiquin.AvisoBotiquin
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.Existencias
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Validacion
import es.botifam.dominio.comun.comparable
import es.botifam.dominio.grupo.AjustesGrupo
import es.botifam.dominio.grupo.AntelacionCaducidad
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.tomas.Aplazamiento
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.OpcionesPosponer
import es.botifam.dominio.tomas.PlanConsumo
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.ui.AccionPeticion
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * P02 Hoy, P03 tomas sin resolver y P04 registrar u omitir (F006, F007). La zona es la actual del dispositivo,
 * `tomas.zona()`, leída en cada cálculo (BR-036c, D-100).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HoyViewModel(
    private val tomas: GestionTomas,
    private val tratamientos: GestionTratamientos,
    miembros: GestionMiembros,
    botiquin: GestionBotiquin,
    ajustes: AjustesGrupo,
    filtro: MutableStateFlow<String?>,
) : ViewModel() {
    data class Fila(
        val toma: Toma,
        val tratamiento: es.botifam.dominio.tratamientos.Tratamiento,
        val miembro: Miembro,
        val medicamento: Medicamento,
        val avisos: List<AvisoBotiquin>,
        val atrasada: Boolean,
        /**
         * `Aplazamiento.opciones(...)` es `Posible` con el pulso de la pantalla: muestra «Posponer» en la
         * tarjeta y en P05 (D-160, D-139). Por defecto `false`, para no romper los usos actuales.
         */
        val posponible: Boolean = false,
        /**
         * P05 ofrece «Volver a pendiente»: no es una toma no pautada (D-152) y
         * `GestionTomas.admiteVolverAPendiente(toma, tratamiento, hoy)` con el día de la pantalla (D-198, D-199).
         * Vale `false` por defecto, como `posponible`.
         */
        val admiteVolverAPendiente: Boolean = false,
    )

    /**
     * Hoja de posponer (D-160).
     * @property elegida instante de «Elegir hora», pendiente de confirmar; nulo si no se ha elegido.
     * @property error error de la última elección o del intento de posponer.
     */
    data class HojaPosponer(
        val fila: Fila,
        val limite: Instant,
        val elegida: Instant? = null,
        val error: ErrorValidacion? = null,
    )

    data class Estado(
        val hoy: LocalDate? = null,
        val miembros: List<Miembro> = emptyList(),
        val filtro: Miembro? = null,
        val deHoy: List<Fila> = emptyList(),
        val deManana: List<Fila> = emptyList(),
        /** Pendientes de días anteriores, por día (D-094, BR-071a). */
        val sinResolver: List<Pair<LocalDate, List<Fila>>> = emptyList(),
        /** Todas las tomas, sin filtro, para atender peticiones desde notificaciones. */
        val porId: Map<String, Fila> = emptyMap(),
        /** Medicamentos activos del botiquín y sus existencias utilizables, para la toma no pautada (D-152). */
        val medicamentos: List<Medicamento> = emptyList(),
        val utilizables: Map<String, Cantidad> = emptyMap(),
        /** Zona con la que se calculó el estado (D-100). Cambia con la zona, para que la pantalla se dibuje de nuevo (D-238(1)(4)). */
        val zona: TimeZone? = null,
    )

    /**
     * Reloj de la pantalla: cada 30 s, para las atrasadas y el cambio de día. Con cada cambio de zona vuelve a
     * empezar y emite enseguida la hora actual, para recalcular Hoy sin esperar (D-238(4)).
     */
    private val pulso = tomas.observarCambiosDeZona().onStart { emit(Unit) }.flatMapLatest {
        flow {
            while (true) {
                emit(tomas.ahora())
                delay(30_000)
            }
        }
    }

    /**
     * Atiende una petición desde una notificación cuando la toma está cargada (D-088). «Posponer» espera a
     * que Hoy esté cargado y abre la hoja o, si la toma ya no se puede posponer, el aviso (D-161).
     */
    fun atender(peticion: es.botifam.ui.PeticionToma, alAtender: () -> Unit) {
        if (peticion.accion == AccionPeticion.Posponer) {
            if (estado.value.hoy == null) return
            alAtender()
            abrirPosponer(peticion.tomaId)
            return
        }
        val fila = estado.value.porId[peticion.tomaId] ?: return
        alAtender()
        if (fila.toma.estado == EstadoToma.Pendiente) abrir(fila, peticion.accion == AccionPeticion.Realizar) else verDetalle(fila)
    }

    init {
        // Al cambiar de día con la app abierta se completa la ventana (D-111).
        viewModelScope.launch {
            pulso.map { tomas.dia(it) }.distinctUntilChanged().collect { tomas.actualizarVentana() }
        }
    }

    private val datos = combine(tratamientos.observar(), miembros.observar(), botiquin.observarMedicamentos(), botiquin.observarEnvases(), ajustes.observar()) {
            ts, ms, meds, envases, grupo -> Datos(ts.associateBy { it.id }, ms, meds.associateBy { it.id }, envases, grupo?.antelacionCaducidad ?: AntelacionCaducidad.POR_DEFECTO)
    }

    private data class Datos(
        val tratamientos: Map<String, es.botifam.dominio.tratamientos.Tratamiento>,
        val miembros: List<Miembro>,
        val medicamentos: Map<String, Medicamento>,
        val envases: List<es.botifam.dominio.botiquin.Envase>,
        val antelacion: AntelacionCaducidad,
    )

    val estado: StateFlow<Estado> = combine(tomas.observar(), datos, filtro, pulso) { ts, d, filtroPedido, ahora ->
        val hoy = tomas.dia(ahora)
        // Un miembro retirado no se ofrece en el filtro: equivale a «Todos».
        val vigente = filtroVigente(filtroPedido, d.miembros)
        val idFiltro = vigente?.id
        val miembro = d.miembros.associateBy { it.id }
        val existencias = d.medicamentos.mapValues { (_, m) -> Existencias.calcular(m, d.envases, hoy, d.antelacion.dias) }
        val avisos = existencias.mapValues { it.value.avisos }
        val delTratamiento = ts.groupBy { it.tratamientoId }
        val todas = ts.mapNotNull { t ->
            val tr = d.tratamientos[t.tratamientoId] ?: return@mapNotNull null
            val m = miembro[tr.miembroId] ?: return@mapNotNull null
            val med = d.medicamentos[tr.medicamentoId] ?: return@mapNotNull null
            // «Posponer» se ofrece en las pendientes de hoy que aún no han vencido (D-160, BR-046b).
            val posponible = t.estado == EstadoToma.Pendiente &&
                Aplazamiento.opciones(t, tr, delTratamiento[tr.id].orEmpty(), ahora, tomas.zona()) is OpcionesPosponer.Posible
            // «Volver a pendiente»: no en una no pautada (D-152) ni en un tratamiento finalizado (D-198, D-199).
            val admite = !tr.aDemanda && GestionTomas.admiteVolverAPendiente(t, tr, hoy)
            Fila(t, tr, m, med, avisos[med.id].orEmpty(), t.atrasada(ahora), posponible, admite)
        }
        val filas = todas.filter { idFiltro == null || it.tratamiento.miembroId == idFiltro }
        // Orden: hora prevista y, a igual hora, miembro y medicamento (D-049).
        val orden = compareBy<Fila>({ it.toma.previsto }, { comparable(it.miembro.nombre.texto) }, { comparable(it.medicamento.nombreCompleto) })
        val porDia = filas.groupBy { tomas.dia(it.toma.previsto) }
        val manana = hoy.plus(DatePeriod(days = 1))
        Estado(
            hoy = hoy,
            miembros = miembrosDelFiltro(d.miembros),
            filtro = vigente,
            deHoy = porDia[hoy].orEmpty().sortedWith(orden),
            deManana = porDia[manana].orEmpty().sortedWith(orden),
            sinResolver = filas.filter { it.toma.estado == EstadoToma.Pendiente && tomas.dia(it.toma.previsto) < hoy }
                .groupBy { tomas.dia(it.toma.previsto) }.toSortedMap().map { (dia, l) -> dia to l.sortedWith(orden) },
            porId = todas.associateBy { it.toma.id },
            medicamentos = d.medicamentos.values.filter { it.retiradoEn == null }.sortedBy { comparable(it.nombreCompleto) },
            utilizables = existencias.mapValues { it.value.utilizables },
            zona = tomas.zona(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Estado())

    // ---------- Detalle y corrección (P05) ----------

    data class Detalle(
        val fila: Fila,
        val consumos: List<Pair<es.botifam.dominio.botiquin.Envase?, es.botifam.dominio.tomas.Consumo>> = emptyList(),
        /** Diálogo abierto: pregunta de existencias, aviso de envase retirado o bloqueo del intervalo. */
        val reversion: GestionTomas.Reversion? = null,
        val avisoRetirados: GestionTomas.Reversion? = null,
        /** Texto del apunte mientras se edita (D-128); nulo si no se está editando. */
        val apunteEditado: String? = null,
        val errorApunte: ErrorValidacion? = null,
        /** Confirmación de «Eliminar del historial» abierta (F011, D-134). */
        val confirmarEliminar: Boolean = false,
        /**
         * Rechazo de «Volver a pendiente» porque el tratamiento pasó a finalizado: `TratamientoFinalizado`, que
         * se muestra junto a la acción (D-199(3), UX-13). Nulo si no hay rechazo.
         */
        val errorCorreccion: ErrorValidacion? = null,
    )

    fun pedirEliminar() = _detalle.update { it?.copy(confirmarEliminar = true) }

    fun cancelarEliminar() = _detalle.update { it?.copy(confirmarEliminar = false) }

    /**
     * Elimina la toma del detalle en cualquier estado (D-151, D-134): definitiva y sin tocar existencias
     * (BR-083..086). Una pendiente equivale a omitirla y eliminarla.
     */
    fun eliminarToma() {
        val d = _detalle.value ?: return
        _detalle.value = null
        viewModelScope.launch { tomas.eliminar(d.fila.toma.id) }
    }

    /** Elimina varios registros (limpieza, P19) y avisa al terminar. */
    fun eliminarRegistros(ids: Collection<String>, alTerminar: () -> Unit) {
        viewModelScope.launch {
            tomas.eliminarDelHistorial(ids)
            alTerminar()
        }
    }

    fun editarApunte() = _detalle.update { it?.copy(apunteEditado = it.fila.toma.apunte.orEmpty(), errorApunte = null) }

    fun escribirApunte(texto: String) = _detalle.update { it?.copy(apunteEditado = texto, errorApunte = null) }

    fun cancelarApunte() = _detalle.update { it?.copy(apunteEditado = null, errorApunte = null) }

    fun guardarApunte() {
        val d = _detalle.value ?: return
        val texto = d.apunteEditado ?: return
        viewModelScope.launch {
            val error = tomas.cambiarApunte(d.fila.toma.id, texto)
            _detalle.update { actual ->
                actual?.let {
                    if (error != null) it.copy(errorApunte = error)
                    else it.copy(
                        fila = it.fila.copy(toma = it.fila.toma.copy(apunte = es.botifam.dominio.tomas.Toma.normalizarApunte(texto))),
                        apunteEditado = null,
                    )
                }
            }
        }
    }

    private val _detalle = MutableStateFlow<Detalle?>(null)

    /**
     * Mientras el detalle está abierto, `detalle.value.fila.tratamiento` y `fila.admiteVolverAPendiente` siguen
     * a `estado` (al finalizar el tratamiento o al cambiar de día, con el pulso de la pantalla), sin cambiar la
     * toma ni el apunte en edición (D-199(3)).
     */
    val detalle: StateFlow<Detalle?> = _detalle.asStateFlow()

    init {
        // Solo mientras hay detalle abierto se sigue su fila en `estado` (D-199(3)).
        viewModelScope.launch {
            _detalle.map { it?.fila?.toma?.id }.distinctUntilChanged()
                .flatMapLatest { id -> if (id == null) emptyFlow() else estado.map { it.porId[id] } }
                .filterNotNull()
                .collect { f ->
                    _detalle.update { d ->
                        if (d == null || d.fila.toma.id != f.toma.id) d
                        else d.copy(fila = d.fila.copy(tratamiento = f.tratamiento, admiteVolverAPendiente = f.admiteVolverAPendiente))
                    }
                }
        }
    }

    fun verDetalle(fila: Fila) {
        _detalle.value = Detalle(fila)
        viewModelScope.launch { _detalle.update { it?.copy(consumos = tomas.consumosConEnvase(fila.toma)) } }
    }

    fun cerrarDetalle() {
        _detalle.value = null
    }

    /**
     * Volver a pendiente sin confirmación previa salvo los diálogos de D-036, D-037 y D-043 (D-054). Si
     * `analizarReversion` devuelve `tratamientoFinalizado`, pone `errorCorreccion = TratamientoFinalizado` y la
     * toma no cambia (D-199(3)).
     */
    fun volverAPendiente() {
        val d = _detalle.value ?: return
        viewModelScope.launch {
            val r = tomas.analizarReversion(d.fila.toma.id) ?: return@launch
            if (r.tratamientoFinalizado) _detalle.update { it?.copy(errorCorreccion = ErrorValidacion.TratamientoFinalizado) }
            else if (r.bloqueadaPor != null || r.preguntar) _detalle.update { it?.copy(reversion = r) }
            else ejecutar(r, devolver = true)
        }
    }

    fun responder(devolver: Boolean) {
        val r = _detalle.value?.reversion ?: return
        viewModelScope.launch { ejecutar(r, devolver) }
    }

    fun cerrarDialogo() = _detalle.update { it?.copy(reversion = null) }

    fun cerrarAvisoRetirados() {
        _detalle.value = null
    }

    private suspend fun ejecutar(r: GestionTomas.Reversion, devolver: Boolean) {
        if (!tomas.volverAPendiente(r.toma.id, devolver)) {
            // Rechazada después de abrir el diálogo (p. ej., tras el cambio de día): se muestra el motivo si el
            // tratamiento está finalizado (D-199(3)); en otro caso, se cierra la hoja como antes.
            if (tomas.analizarReversion(r.toma.id)?.tratamientoFinalizado == true) {
                _detalle.update { it?.copy(reversion = null, errorCorreccion = ErrorValidacion.TratamientoFinalizado) }
            } else {
                _detalle.value = null
            }
            return
        }
        // Si había unidades en envases retirados, se advierte tras volver a pendiente (D-043).
        if (devolver && r.perdidas.isNotEmpty()) _detalle.update { it?.copy(reversion = null, avisoRetirados = r) }
        else _detalle.value = null
    }

    // ---------- Hoja de registro (P04) ----------

    data class Hoja(
        val fila: Fila,
        val realizar: Boolean,
        val fecha: LocalDate,
        val hora: LocalTime,
        val indicar: Boolean = false,
        val quedan: String = "",
        val plan: PlanConsumo? = null,
        val error: ErrorValidacion? = null,
        val confirmarInsuficiente: Boolean = false,
        /** Apunte opcional (D-128); parte del que ya tuviera la toma. */
        val apunte: String = "",
        /** Límite que incumple la hora real (ahora, o la toma anterior del intervalo), para el mensaje. */
        val limiteHora: Instant? = null,
        /** Confirmación de «Omitir y finalizar el tratamiento» abierta (D-141). */
        val confirmarFinalizar: Boolean = false,
    )

    private val _hoja = MutableStateFlow<Hoja?>(null)
    val hoja: StateFlow<Hoja?> = _hoja.asStateFlow()

    fun abrir(fila: Fila, realizar: Boolean) {
        val ahora = tomas.ahora().toLocalDateTime(tomas.zona())
        _hoja.value = Hoja(fila, realizar, ahora.date, LocalTime(ahora.hour, ahora.minute), apunte = fila.toma.apunte.orEmpty())
        recalcular()
    }

    fun cerrar() {
        _hoja.value = null
    }

    fun pedirOmitirYFinalizar() = _hoja.update { it?.copy(confirmarFinalizar = true) }

    fun cancelarFinalizar() = _hoja.update { it?.copy(confirmarFinalizar = false) }

    /**
     * Omite la toma (con su apunte) y finaliza su tratamiento en este momento (D-141): definitivo, sin
     * cambiar existencias; dejan de generarse tomas y avisos (BR-026, D-035).
     */
    fun omitirYFinalizar() {
        val h = _hoja.value ?: return
        viewModelScope.launch {
            when (val r = tomas.omitir(h.fila.toma.id, h.apunte)) {
                is GestionTomas.Resultado.Rechazado -> _hoja.update { it?.copy(error = r.error, confirmarFinalizar = false) }
                else -> {
                    tratamientos.finalizar(h.fila.tratamiento.id)
                    tomas.actualizarVentana()
                    _hoja.value = null
                }
            }
        }
    }

    fun editar(cambio: (Hoja) -> Hoja) {
        _hoja.update { it?.let { h -> cambio(h).copy(error = null, confirmarInsuficiente = false) } }
        recalcular()
    }

    private fun quedanIndicadas(h: Hoja): Cantidad? =
        if (!h.indicar) null else (Cantidad.leer(h.quedan) as? Validacion.Valido)?.valor

    private fun recalcular() {
        val h = _hoja.value ?: return
        if (!h.realizar) return
        viewModelScope.launch {
            val plan = tomas.previsualizar(h.fila.toma, quedanIndicadas(h))
            _hoja.update { it?.copy(plan = plan) }
        }
    }

    /** Confirma la hoja; si faltan existencias, primero advierte sin bloquear (D-011). */
    fun confirmar(aunqueFalten: Boolean = false) {
        val h = _hoja.value ?: return
        viewModelScope.launch {
            val r = if (h.realizar) {
                if (h.indicar && quedanIndicadas(h) == null) {
                    _hoja.update { it?.copy(error = ErrorValidacion.CantidadInvalida) }
                    return@launch
                }
                val horaReal = h.fecha.atTime(h.hora).toInstant(tomas.zona())
                tomas.validarHoraReal(h.fila.toma, horaReal)?.let { e ->
                    val limite = if (e == ErrorValidacion.HoraRealFutura) tomas.ahora() else tomas.anclaPrevia(h.fila.toma)
                    _hoja.update { it?.copy(error = e, limiteHora = limite) }
                    return@launch
                }
                if (!aunqueFalten && !h.indicar && h.plan?.insuficiente == true) {
                    _hoja.update { it?.copy(confirmarInsuficiente = true) }
                    return@launch
                }
                tomas.realizar(h.fila.toma.id, horaReal, quedanIndicadas(h), h.apunte)
            } else {
                tomas.omitir(h.fila.toma.id, h.apunte)
            }
            when (r) {
                is GestionTomas.Resultado.Rechazado -> _hoja.update { it?.copy(error = r.error, confirmarInsuficiente = false) }
                else -> _hoja.value = null
            }
        }
    }

    // ---------- Toma no pautada (D-152) ----------

    /** Hoja de una toma no pautada: quién, qué, cuánto y a qué hora de hoy; sin días anteriores. */
    data class NoPautada(
        val miembroId: String? = null,
        val medicamentoId: String? = null,
        val dosis: String = "1",
        val hora: LocalTime,
        val indicar: Boolean = false,
        val quedan: String = "",
        val apunte: String = "",
        val error: ErrorValidacion? = null,
        /** Faltan existencias: se advierte sin bloquear (D-011), con las utilizables que hay. */
        val confirmarInsuficiente: Cantidad? = null,
    )

    private val _posponer = MutableStateFlow<HojaPosponer?>(null)
    val posponer: StateFlow<HojaPosponer?> = _posponer.asStateFlow()

    /** Aviso «Esta toma ya no se puede posponer» abierto (D-161). */
    private val _noPosponible = MutableStateFlow(false)
    val noPosponible: StateFlow<Boolean> = _noPosponible.asStateFlow()

    /** Abre la hoja si `GestionTomas.opcionesPosponer` lo permite; si no, abre el aviso `noPosponible`. */
    fun abrirPosponer(tomaId: String) {
        viewModelScope.launch {
            val opciones = tomas.opcionesPosponer(tomaId)
            val fila = estado.value.porId[tomaId]
            if (opciones is OpcionesPosponer.Posible && fila != null) {
                _posponer.value = HojaPosponer(fila, opciones.limite)
            } else {
                _posponer.value = null
                _noPosponible.value = true
            }
        }
    }

    /** Calcula `elegida` con `Aplazamiento.horaElegida` y la valida con `Aplazamiento.validar`. */
    fun elegirHora(hora: LocalTime) {
        val h = _posponer.value ?: return
        val ahora = tomas.ahora()
        val elegida = Aplazamiento.horaElegida(hora, h.fila.toma, ahora, tomas.zona())
        _posponer.value = h.copy(elegida = elegida, error = Aplazamiento.validar(elegida, h.fila.toma, h.limite, ahora))
    }

    /** Pospone a `elegida`. Con `TomaNoPosponible`, cierra la hoja y abre el aviso. */
    fun confirmarPosponer() {
        val elegida = _posponer.value?.elegida ?: return
        posponerA(elegida)
    }

    private fun posponerA(nueva: Instant) {
        val h = _posponer.value ?: return
        viewModelScope.launch {
            when (val r = tomas.posponer(h.fila.toma.id, nueva)) {
                is GestionTomas.Resultado.Rechazado -> if (r.error == ErrorValidacion.TomaNoPosponible) {
                    _posponer.value = null
                    _noPosponible.value = true
                } else {
                    _posponer.update { it?.copy(error = r.error) }
                }
                else -> _posponer.value = null
            }
        }
    }

    fun cerrarPosponer() {
        _posponer.value = null
    }

    fun cerrarNoPosponible() {
        _noPosponible.value = false
    }

    private val _noPautada = MutableStateFlow<NoPautada?>(null)
    val noPautada: StateFlow<NoPautada?> = _noPautada.asStateFlow()

    fun abrirNoPautada() {
        val e = estado.value
        val ahora = tomas.ahora().toLocalDateTime(tomas.zona())
        // Se propone el miembro del filtro o, si solo hay uno, ese.
        val miembro = e.filtro?.id ?: e.miembros.singleOrNull()?.id
        _noPautada.value = NoPautada(miembroId = miembro, hora = LocalTime(ahora.hour, ahora.minute))
    }

    fun cerrarNoPautada() {
        _noPautada.value = null
    }

    fun editarNoPautada(cambio: (NoPautada) -> NoPautada) =
        _noPautada.update { it?.let { n -> cambio(n).copy(error = null, confirmarInsuficiente = null) } }

    fun confirmarNoPautada(aunqueFalten: Boolean = false) {
        val n = _noPautada.value ?: return
        fun fallo(e: ErrorValidacion) = _noPautada.update { it?.copy(error = e, confirmarInsuficiente = null) }
        val miembro = n.miembroId ?: return fallo(ErrorValidacion.MiembroNoDisponible)
        val medicamento = n.medicamentoId ?: return fallo(ErrorValidacion.MedicamentoNoDisponible)
        val dosis = (Cantidad.leer(n.dosis) as? Validacion.Valido)?.valor?.takeIf { it.milesimas > 0 } ?: return fallo(ErrorValidacion.DosisInvalida)
        val quedan = if (n.indicar) (Cantidad.leer(n.quedan) as? Validacion.Valido)?.valor ?: return fallo(ErrorValidacion.CantidadInvalida) else null
        val disponibles = estado.value.utilizables[medicamento] ?: Cantidad.CERO
        if (!aunqueFalten && !n.indicar && disponibles < dosis) {
            _noPautada.update { it?.copy(confirmarInsuficiente = disponibles) }
            return
        }
        val horaReal = tomas.dia(tomas.ahora()).atTime(n.hora).toInstant(tomas.zona())
        viewModelScope.launch {
            when (val r = tomas.registrarNoPautada(miembro, medicamento, dosis, horaReal, quedan, n.apunte)) {
                is GestionTomas.Resultado.Rechazado -> fallo(r.error)
                else -> _noPautada.value = null
            }
        }
    }

    // ---------- Hojas abiertas durante un cambio de zona (D-238) ----------

    /** Última zona que ha visto el ViewModel: la de su creación o la de la última señal de cambio de zona. */
    private var zonaVista: TimeZone = tomas.zona()

    init {
        viewModelScope.launch { tomas.observarCambiosDeZona().collect { alCambiarDeZona() } }
    }

    /**
     * Ajusta las hojas abiertas a la nueva zona (D-238(1)–(3)): las horas de registro y de la toma no pautada
     * muestran el mismo instante en la nueva zona o, si ya no es de hoy, la hora actual; la hoja de posponer
     * recalcula su límite y valida de nuevo la hora elegida, o se cierra con el aviso si ya no se puede posponer.
     */
    private fun alCambiarDeZona() {
        val nueva = tomas.zona()
        if (nueva == zonaVista) return
        val anterior = zonaVista
        zonaVista = nueva
        val ahora = tomas.ahora()
        val ahoraLocal = ahora.toLocalDateTime(nueva)
        val horaActual = LocalTime(ahoraLocal.hour, ahoraLocal.minute)
        val hoy = ahoraLocal.date

        _hoja.value?.takeIf { it.realizar }?.let { h ->
            val local = h.fecha.atTime(h.hora).toInstant(anterior).toLocalDateTime(nueva)
            val ajustada = if (tomas.dia(h.fila.toma.previsto) == hoy && local.date != hoy) {
                h.copy(fecha = hoy, hora = horaActual, error = null, limiteHora = null)
            } else {
                h.copy(fecha = local.date, hora = LocalTime(local.hour, local.minute))
            }
            _hoja.update { actual -> if (actual === h) ajustada else actual }
            recalcular()
        }

        _noPautada.value?.let { n ->
            val instante = ahora.toLocalDateTime(anterior).date.atTime(n.hora).toInstant(anterior)
            val local = instante.toLocalDateTime(nueva)
            val ajustada = if (local.date != hoy) n.copy(hora = horaActual, error = null)
            else n.copy(hora = LocalTime(local.hour, local.minute))
            _noPautada.update { actual -> if (actual === n) ajustada else actual }
        }

        _posponer.value?.let { h ->
            viewModelScope.launch {
                val opciones = tomas.opcionesPosponer(h.fila.toma.id)
                if (_posponer.value?.fila?.toma?.id != h.fila.toma.id) return@launch
                if (opciones is OpcionesPosponer.Posible) {
                    _posponer.update { actual ->
                        actual?.copy(
                            limite = opciones.limite,
                            error = actual.elegida?.let { Aplazamiento.validar(it, actual.fila.toma, opciones.limite, tomas.ahora()) },
                        )
                    }
                } else {
                    _posponer.value = null
                    _noPosponible.value = true
                }
            }
        }
    }
}

/** Miembros que ofrece el filtro común, además de «Todos»: los no retirados, en orden alfabético (BR-075, D-158). */
internal fun miembrosDelFiltro(miembros: List<Miembro>): List<Miembro> =
    miembros.filter { it.retiradoEn == null }.sortedBy { comparable(it.nombre.texto) }

/**
 * Miembro vigente del filtro común: el pedido si existe y no está retirado; si no, nulo, que equivale a
 * «Todos» (BR-075, D-158).
 */
internal fun filtroVigente(idPedido: String?, miembros: List<Miembro>): Miembro? =
    idPedido?.let { id -> miembros.firstOrNull { it.id == id && it.retiradoEn == null } }

/** Texto del cuerpo de la confirmación de eliminar una toma (F007 «Eliminar», D-151, D-199(1)). */
internal enum class TextoEliminarToma { Pendiente, Omitida, Realizada, SinVolverAPendiente }

/**
 * `SinVolverAPendiente` (texto `eliminar_texto_no_pautada`) para una toma no pautada o para una realizada cuya
 * fila no admite volver a pendiente (tratamiento finalizado, D-199(1)). En los demás casos, el estado de la toma.
 */
internal fun textoEliminarToma(fila: HoyViewModel.Fila): TextoEliminarToma = when {
    fila.tratamiento.aDemanda -> TextoEliminarToma.SinVolverAPendiente
    fila.toma.estado == EstadoToma.Pendiente -> TextoEliminarToma.Pendiente
    fila.toma.estado == EstadoToma.Omitida -> TextoEliminarToma.Omitida
    !fila.admiteVolverAPendiente -> TextoEliminarToma.SinVolverAPendiente
    else -> TextoEliminarToma.Realizada
}
