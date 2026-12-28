package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.RepositorioBotiquin
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.GeneradorIds
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.tratamientos.EliminacionTratamiento
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.RepositorioTratamientos
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Ventana de tomas (ADR-002) y registro de realizadas y omitidas desde Hoy (F006, F007). */
class GestionTomas(
    private val tomas: RepositorioTomas,
    private val tratamientos: RepositorioTratamientos,
    private val botiquin: RepositorioBotiquin,
    private val ids: GeneradorIds,
    private val reloj: Reloj,
) {
    fun observar(): Flow<List<Toma>> = tomas.observar()

    /**
     * Emite al terminar cada `recolocarPorCambioDeZona`, ya con las tomas recolocadas, también si la recolocación falla.
     * Sin repetición: quien se suscribe después no recibe las señales anteriores (D-238(4)).
     */
    fun observarCambiosDeZona(): Flow<Unit> = cambiosDeZona.asSharedFlow()

    private val cambiosDeZona = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun ahora(): Instant = reloj.ahora()

    /** Zona actual del dispositivo, leída del reloj en cada llamada (D-100, ADR-005). */
    fun zona(): TimeZone = reloj.zona()

    fun hoy(): LocalDate = reloj.ahora().toLocalDateTime(reloj.zona()).date

    fun dia(instante: Instant): LocalDate = instante.toLocalDateTime(reloj.zona()).date

    /**
     * Completa la ventana de todos los tratamientos (D-111). Idempotente. Antes de generar, quita las marcas de
     * tomas eliminadas que no son de intervalo con instante anterior a hoy − 3 días a las 00:00 en la zona actual (D-236(2)).
     */
    suspend fun actualizarVentana() {
        // Un cambio de pauta programado que ya ha entrado en vigor pasa a vigente (ADR-007).
        val ahora = reloj.ahora()
        tratamientos.todos().filter { t -> t.programada?.let { it.desde <= ahora } == true }.forEach { tratamientos.promoverProgramada(it.id) }
        val hoy = hoy()
        // Reparación: un tratamiento finalizado no conserva pendientes posteriores a su finalización
        // (BR-026). Corrige los datos que dejó la retirada de miembros o medicamentos antes de borrarlas.
        val finalizadoEn = tratamientos.todos().mapNotNull { t -> t.finalizadoEn?.let { t.id to it } }.toMap()
        val sobrantes = tomas.todas().filter { t -> t.estado == EstadoToma.Pendiente && finalizadoEn[t.tratamientoId]?.let { t.previsto >= it } == true }
        if (sobrantes.isNotEmpty()) tomas.borrarPendientes(sobrantes.map { it.id })
        limpiarMarcas()
        val porTratamiento = (tomas.todas() + marcas()).groupBy { it.tratamientoId }
        val nuevas = tratamientos.todos().flatMap { t -> nuevasDe(t, porTratamiento[t.id].orEmpty(), hoy) }
        if (nuevas.isNotEmpty()) tomas.insertarSiFaltan(nuevas)
    }

    /**
     * Tras un cambio de zona horaria (BR-036c, D-100, D-151, D-160, D-231, D-235, D-239, ADR-002, ADR-005):
     * - con `anterior` conocida y distinta de la actual, las pendientes futuras de horario fijo, días de la semana,
     *   ciclo o calendario se mueven y conservan su id (ADR-005), en una transacción ([RepositorioTomas.moverPendientes]):
     *   - una no pospuesta pasa al instante de su horario en la nueva zona, aunque allí ya haya pasado, también en un
     *     día anterior a hoy: queda atrasada (D-239(1));
     *   - una pospuesta conserva su hora local pospuesta en la nueva zona, y su hora de la pauta pasa al instante de
     *     su horario en la nueva zona (D-160);
     *   - si el destino coincide con el instante de otra toma del tratamiento, se separa 1 ms; una no pospuesta
     *     separada guarda su horario en `previstoPauta`, para que se siga reconociendo (D-231, D-235);
     *   - una no pospuesta cuyo destino no corresponde a la pauta (fuera de su vigencia, en una suspensión o al otro
     *     lado de la entrada en vigor de un cambio de pauta programado) se borra y la ventana genera lo que
     *     corresponda (BR-028, BR-033);
     *   - las demás tomas de esas modalidades conservan su instante, pero su hora de la pauta (`previstoPauta`)
     *     pasa al instante de su horario en la nueva zona (nula si coincide con `previsto`), para que ese horario
     *     no vuelva a generarse ese día, también tras varios cambios seguidos;
     *   - las marcas de tomas eliminadas de esas modalidades pasan al instante de su horario en la nueva zona,
     *     aunque ya hayan pasado.
     *   El instante del horario lo da `GeneradorVentana.horarioEnZona`: si la hora de la pauta se desplazó por el
     *   adelanto estacional de la zona anterior, cuenta el horario, no la hora desplazada (D-235).
     *   Solo cambian las horas de la pauta y las marcas cuya fecha local en `anterior` es de `hoy − 2 días` o
     *   posterior.
     * - sin `anterior`, o si coincide con la actual, las pendientes futuras de esas modalidades que no están
     *   pospuestas se borran y la ventana las regenera desde hoy a su hora local en la zona actual, y no se recoloca
     *   nada más (D-231(5), D-239(4));
     * - las de intervalo no cambian.
     */
    suspend fun recolocarPorCambioDeZona(anterior: TimeZone? = null) {
        try {
            recolocar(anterior)
        } finally {
            // La interfaz se recalcula y ajusta sus hojas sin esperar al pulso, también si la recolocación falla (D-238(4)).
            cambiosDeZona.tryEmit(Unit)
        }
    }

    private suspend fun recolocar(anterior: TimeZone?) {
        val ahora = reloj.ahora()
        val zona = reloj.zona()
        // Ni las de intervalo ni las no pautadas de un tratamiento «a demanda» siguen la hora local (BR-036c).
        val fijos = tratamientos.todos().filter { it.pauta !is Pauta.Intervalo && it.pauta !is Pauta.ADemanda && !it.aDemanda }
            .associateBy { it.id }
        val (futuras, conservan) = tomas.todas().filter { it.tratamientoId in fijos }
            .partition { it.estado == EstadoToma.Pendiente && it.previsto > ahora }
        if (anterior == null || anterior == zona) {
            // Sin la zona anterior no se pueden recolocar: se borran y la ventana las regenera desde hoy (D-239(4)).
            val mover = futuras.filter { it.previstoPauta == null }
            if (mover.isNotEmpty()) tomas.borrarPendientes(mover.map { it.id })
            actualizarVentana()
            return
        }
        fun enNuevaZona(instante: Instant) = instante.toLocalDateTime(anterior).toInstant(zona)
        // El horario de la pauta en la nueva zona, aunque en la anterior se desplazara por el adelanto (D-235).
        fun horarioEnNuevaZona(tratamientoId: String, instante: Instant) =
            GeneradorVentana.horarioEnZona(fijos.getValue(tratamientoId), instante, anterior, zona)
        // El mayor cambio de zona es de 26 h: «hoy» retrocede como mucho dos días de calendario.
        val limite = ahora.toLocalDateTime(anterior).date.minus(2, DateTimeUnit.DAY)
        fun reciente(instante: Instant) = instante.toLocalDateTime(anterior).date >= limite
        // Destino de cada pendiente futura: (previsto, previstoPauta), o nulo si no corresponde a la pauta (1A).
        val destinos = futuras.associate { f ->
            val t = fijos.getValue(f.tratamientoId)
            f.id to if (f.previstoPauta != null) {
                enNuevaZona(f.previsto) to horarioEnNuevaZona(f.tratamientoId, f.previstoPauta)
            } else {
                horarioEnNuevaZona(f.tratamientoId, f.previsto)
                    .takeIf { GeneradorVentana.vigente(t, it, zona) && t.pautaEn(it) == t.pautaEn(f.previsto) }
                    ?.let { it to null }
            }
        }
        // Si el destino queda ocupado por otra toma del tratamiento que no se mueve o por un destino ya asignado
        // (UNIQUE), se separa 1 ms; una no pospuesta separada guarda su horario en previstoPauta (D-231, D-235).
        val ocupados = conservan.groupBy { it.tratamientoId }.mapValues { (_, ts) -> ts.map { it.previsto }.toMutableSet() }.toMutableMap()
        val cambios = futuras.sortedBy { it.previsto }.mapNotNull { f ->
            val (destino, pauta) = destinos[f.id] ?: return@mapNotNull null
            val enUso = ocupados.getOrPut(f.tratamientoId) { mutableSetOf() }
            var previsto = destino
            while (previsto in enUso) previsto += 1.milliseconds
            enUso += previsto
            f.id to (previsto to (pauta ?: destino.takeIf { it != previsto }))
        }.toMap()
        val borrar = futuras.filter { destinos[it.id] == null }.map { it.id }
        if (borrar.isNotEmpty()) tomas.borrarPendientes(borrar)
        if (cambios.isNotEmpty()) tomas.moverPendientes(cambios)
        // Las que conservan su instante (resueltas o atrasadas) ocupan su horario en la nueva zona, para que la
        // ventana no lo vuelva a generar ese día (D-231(1)(2)(3), D-235).
        val horasPauta = conservan.filter { reciente(it.horaPauta) }.mapNotNull { t ->
            val nueva = horarioEnNuevaZona(t.tratamientoId, t.horaPauta).takeIf { it != t.previsto }
            if (nueva == t.previstoPauta) null else t.id to nueva
        }.toMap()
        if (horasPauta.isNotEmpty()) tomas.cambiarHorasPauta(horasPauta)
        // Las marcas de tomas eliminadas pasan a su horario en la nueva zona, aunque ya hayan pasado, para que
        // la toma eliminada no reaparezca (D-151, D-231(1), D-235).
        val marcas = tomas.marcasEliminadas().filter { (t, previsto) -> t in fijos && reciente(previsto) }
            .associateWith { (t, previsto) -> horarioEnNuevaZona(t, previsto) }.filter { (de, a) -> de.second != a }
        if (marcas.isNotEmpty()) tomas.moverMarcas(marcas)
        actualizarVentana()
    }

    private suspend fun nuevasDe(t: Tratamiento, existentes: List<Toma>, hoy: LocalDate): List<Toma> {
        val faltan = GeneradorVentana.faltan(t, existentes, hoy, reloj.zona(), reloj.ahora())
        if (faltan.isEmpty()) return emptyList()
        val unidad = botiquin.medicamentos().firstOrNull { it.id == t.medicamentoId }?.datos?.unidad.orEmpty()
        return faltan.map { Toma(ids.nuevo(), t.id, it.previsto, it.dosis, unidad) }
    }

    /** Pendientes atrasadas de un tratamiento, que un cambio de pauta desde ahora conserva u omite (D-033). */
    suspend fun atrasadasDe(tratamientoId: String): List<Toma> {
        val ahora = reloj.ahora()
        return tomas.todas().filter { it.tratamientoId == tratamientoId && it.estado == EstadoToma.Pendiente && it.previsto < ahora }
            .sortedBy { it.previsto }
    }

    /** Lo que ocurriría al realizar la toma: consumo y existencias resultantes (P04). */
    suspend fun previsualizar(toma: Toma, quedanIndicadas: Cantidad?): PlanConsumo {
        val t = tratamientos.todos().first { it.id == toma.tratamientoId }
        val utilizables = CalculoConsumo.utilizables(botiquin.envasesDe(t.medicamentoId), t.medicamentoId, hoy())
        return CalculoConsumo.planificar(toma.dosis, utilizables, quedanIndicadas, reloj.ahora())
    }

    /** Límites de la hora real: no futura y, en un intervalo, no anterior a la toma previa (D-092). */
    suspend fun validarHoraReal(toma: Toma, horaReal: Instant): ErrorValidacion? {
        if (horaReal > reloj.ahora()) return ErrorValidacion.HoraRealFutura
        val previa = anclaPrevia(toma)
        if (previa != null && horaReal < previa) return ErrorValidacion.HoraRealAnteriorALaPrevia
        return null
    }

    /**
     * En un intervalo, el instante mínimo de la hora real: la hora real de la toma anterior de la serie
     * o su hora prevista si se omitió (D-092). Nulo si la pauta no es de intervalo o no hay anterior.
     */
    suspend fun anclaPrevia(toma: Toma): Instant? {
        val t = tratamientos.todos().first { it.id == toma.tratamientoId }
        if (t.pauta !is Pauta.Intervalo) return null
        return tomas.todas().filter { it.tratamientoId == t.id && it.previsto < toma.previsto }
            .maxByOrNull { it.previsto }?.anclaIntervalo
    }

    sealed interface Resultado {
        data object Hecho : Resultado
        data class Rechazado(val error: ErrorValidacion) : Resultado
        /** Ya estaba resuelta: no se registra dos veces (BR-049). */
        data object YaResuelta : Resultado
    }

    /** Realizar: consume FEFO, aplica el stock indicado y, en intervalos, genera la siguiente (F007). */
    suspend fun realizar(tomaId: String, horaReal: Instant, quedanIndicadas: Cantidad?, apunte: String? = null): Resultado {
        val toma = tomas.todas().firstOrNull { it.id == tomaId } ?: return Resultado.YaResuelta
        if (toma.estado != EstadoToma.Pendiente) return Resultado.YaResuelta
        validarHoraReal(toma, horaReal)?.let { return Resultado.Rechazado(it) }
        validarApunte(apunte)?.let { return Resultado.Rechazado(it) }
        val plan = previsualizar(toma, quedanIndicadas)
        if (quedanIndicadas != null && plan.consumos.isEmpty() && plan.envases.isEmpty() && quedanIndicadas.milesimas > 0) {
            return Resultado.Rechazado(ErrorValidacion.SinEnvaseUtilizable)
        }
        val resuelta = toma.copy(
            estado = EstadoToma.Realizada, horaReal = horaReal, stockIndicado = quedanIndicadas != null,
            apunte = Toma.normalizarApunte(apunte) ?: toma.apunte,
        )
        tomas.resolver(resuelta, plan.consumos.map { (e, c) -> Consumo(toma.id, e.id, c, reloj.ahora()) }, plan.envases, siguiente(resuelta))
        return Resultado.Hecho
    }

    /**
     * Toma no pautada (D-152): un miembro toma un medicamento fuera de pauta, hoy y no en el futuro. Se
     * guarda como toma realizada del tratamiento «a demanda» de ese miembro y medicamento, que se crea la
     * primera vez, y descuenta del botiquín como al confirmar una toma (BR-055, BR-056).
     */
    suspend fun registrarNoPautada(
        miembroId: String,
        medicamentoId: String,
        dosis: Cantidad,
        horaReal: Instant,
        quedanIndicadas: Cantidad?,
        apunte: String? = null,
    ): Resultado {
        if (horaReal > reloj.ahora()) return Resultado.Rechazado(ErrorValidacion.HoraRealFutura)
        if (dia(horaReal) != hoy()) return Resultado.Rechazado(ErrorValidacion.HoraNoDeHoy)
        if (dosis.milesimas <= 0) return Resultado.Rechazado(ErrorValidacion.DosisInvalida)
        validarApunte(apunte)?.let { return Resultado.Rechazado(it) }
        val medicamento = botiquin.medicamentos().firstOrNull { it.id == medicamentoId && it.retiradoEn == null }
            ?: return Resultado.Rechazado(ErrorValidacion.MedicamentoNoDisponible)
        val t = tratamientos.todos().firstOrNull { it.aDemanda && it.miembroId == miembroId && it.medicamentoId == medicamentoId && it.finalizadoEn == null }
            ?: Tratamiento(ids.nuevo(), miembroId, medicamentoId, hoy(), pauta = Pauta.ADemanda, aDemanda = true).also { tratamientos.insertar(it) }
        // Dos tomas no pautadas del mismo tratamiento no pueden compartir instante (UNIQUE): se separan 1 ms.
        val ocupados = tomas.todas().filter { it.tratamientoId == t.id }.map { it.previsto }.toSet()
        var previsto = horaReal
        while (previsto in ocupados) previsto += 1.milliseconds
        val toma = Toma(ids.nuevo(), t.id, previsto, dosis, medicamento.datos.unidad)
        tomas.insertarSiFaltan(listOf(toma))
        val r = realizar(toma.id, horaReal, quedanIndicadas, apunte)
        if (r != Resultado.Hecho) tomas.eliminar(listOf(toma.id), emptySet())
        return r
    }

    /**
     * Si la toma se puede posponer ahora y con qué opciones (BR-046b, D-160, D-161). Si no existe,
     * devuelve `NoPosible(NoExiste)`; si existe, delega en `Aplazamiento.opciones` con el reloj y la zona actuales.
     */
    suspend fun opcionesPosponer(tomaId: String): OpcionesPosponer {
        val todas = tomas.todas()
        val toma = todas.firstOrNull { it.id == tomaId } ?: return OpcionesPosponer.NoPosible(MotivoNoPosponible.NoExiste)
        val t = tratamientos.todos().firstOrNull { it.id == toma.tratamientoId } ?: return OpcionesPosponer.NoPosible(MotivoNoPosponible.NoExiste)
        return Aplazamiento.opciones(toma, t, todas.filter { it.tratamientoId == t.id }, reloj.ahora(), reloj.zona())
    }

    /**
     * Pospone una toma a `nueva` (BR-046b, D-160). Devuelve:
     * - `Rechazado(TomaNoPosponible)` si `opcionesPosponer` no la permite;
     * - `Rechazado(HoraPosponerNoPosterior | HoraPosponerFueraDeLimite)` según `Aplazamiento.validar`;
     * - `Hecho`: guarda `previsto = nueva` y, salvo en intervalo, `previstoPauta = toma.horaPauta`, de modo que
     *   volver a posponer no añade marcas. No cambia la pauta, las demás tomas, el apunte ni las existencias,
     *   y no pide confirmación. Los avisos se reconcilian solos al cambiar las tomas (ADR-004, D-161).
     */
    suspend fun posponer(tomaId: String, nueva: Instant): Resultado {
        val opciones = opcionesPosponer(tomaId) as? OpcionesPosponer.Posible
            ?: return Resultado.Rechazado(ErrorValidacion.TomaNoPosponible)
        val todas = tomas.todas()
        val toma = todas.first { it.id == tomaId }
        Aplazamiento.validar(nueva, toma, opciones.limite, reloj.ahora())?.let { return Resultado.Rechazado(it) }
        // El límite queda antes de la siguiente toma, pero el instante no puede repetirse en el tratamiento (UNIQUE).
        if (todas.any { it.id != toma.id && it.tratamientoId == toma.tratamientoId && it.previsto == nueva }) {
            return Resultado.Rechazado(ErrorValidacion.HoraPosponerFueraDeLimite)
        }
        val t = tratamientos.todos().first { it.id == toma.tratamientoId }
        tomas.cambiarPrevisto(toma.id, nueva, if (t.pauta is Pauta.Intervalo) null else toma.horaPauta)
        return Resultado.Hecho
    }

    /** Omitir no cambia las existencias (BR-045). */
    suspend fun omitir(tomaId: String, apunte: String? = null): Resultado {
        val toma = tomas.todas().firstOrNull { it.id == tomaId } ?: return Resultado.YaResuelta
        if (toma.estado != EstadoToma.Pendiente) return Resultado.YaResuelta
        validarApunte(apunte)?.let { return Resultado.Rechazado(it) }
        val resuelta = toma.copy(estado = EstadoToma.Omitida, apunte = Toma.normalizarApunte(apunte) ?: toma.apunte)
        tomas.resolver(resuelta, emptyList(), emptyList(), siguiente(resuelta))
        return Resultado.Hecho
    }

    /** Error del apunte, o nulo si es válido (D-128). */
    fun validarApunte(apunte: String?): ErrorValidacion? =
        ErrorValidacion.TextoDemasiadoLargo.takeIf { (Toma.normalizarApunte(apunte)?.length ?: 0) > Toma.APUNTE_MAX }

    /** Añade, cambia o borra el apunte de una toma desde su detalle (P05, D-128). */
    suspend fun cambiarApunte(tomaId: String, apunte: String?): ErrorValidacion? {
        validarApunte(apunte)?.let { return it }
        tomas.cambiarApunte(tomaId, Toma.normalizarApunte(apunte))
        return null
    }

    /** Consumos de una toma con su envase, para el detalle (P05). */
    suspend fun consumosConEnvase(toma: Toma): List<Pair<Envase?, Consumo>> {
        val t = tratamientos.todos().firstOrNull { it.id == toma.tratamientoId } ?: return emptyList()
        val envases = botiquin.envasesDe(t.medicamentoId).associateBy { it.id }
        return tomas.consumosDe(toma.id).map { envases[it.envaseId] to it }
    }

    /** Análisis de volver a pendiente una toma (P05), antes de hacerlo. */
    data class Reversion(
        val toma: Toma,
        /** En un intervalo, la toma posterior ya resuelta que impide corregir esta (D-036). */
        val bloqueadaPor: Toma? = null,
        /** Unidades que vuelven a envases no retirados (D-037). */
        val devoluciones: List<Pair<Envase, Cantidad>> = emptyList(),
        /** Unidades de envases retirados, que no se devuelven y se advierten (D-043). */
        val perdidas: List<Pair<Envase, Cantidad>> = emptyList(),
        /** Hubo un ajuste manual posterior o se indicó el stock: se pregunta si devolver (D-037, BR-048a). */
        val preguntar: Boolean = false,
        /**
         * El tratamiento de la toma está finalizado el día actual (a mano o con su fecha de fin pasada, también si
         * está suspendido): la toma no vuelve a pendiente (BR-047, D-198, D-199). Tiene precedencia sobre el
         * bloqueo del intervalo; si es `true`, `bloqueadaPor` es nulo y no hay devoluciones ni pérdidas.
         */
        val tratamientoFinalizado: Boolean = false,
    ) {
        val totalDevolver: Cantidad get() = Cantidad(devoluciones.sumOf { it.second.milesimas })
    }

    /**
     * Analiza volver a pendiente la toma. Nulo si no existe o está pendiente. Si su tratamiento está
     * finalizado hoy, devuelve `Reversion(toma, tratamientoFinalizado = true)` (D-198, D-199).
     */
    suspend fun analizarReversion(tomaId: String): Reversion? {
        val toma = tomas.todas().firstOrNull { it.id == tomaId } ?: return null
        if (toma.estado == EstadoToma.Pendiente) return null
        val t = tratamientos.todos().first { it.id == toma.tratamientoId }
        // Un tratamiento finalizado no admite volver a pendiente; tiene precedencia sobre el bloqueo (D-198, D-199).
        if (!admiteVolverAPendiente(toma, t, hoy())) return Reversion(toma, tratamientoFinalizado = true)
        if (t.pauta is Pauta.Intervalo) {
            // Una toma eliminada posterior también fija la serie (D-151): cuenta como resuelta.
            val posterior = (tomas.todas() + marcas()).filter { it.tratamientoId == t.id && it.previsto > toma.previsto && it.estado != EstadoToma.Pendiente }
                .minByOrNull { it.previsto }
            if (posterior != null) return Reversion(toma, bloqueadaPor = posterior)
        }
        if (toma.estado == EstadoToma.Omitida) return Reversion(toma)
        val envases = botiquin.envasesDe(t.medicamentoId).associateBy { it.id }
        val pares = tomas.consumosDe(toma.id).mapNotNull { c -> envases[c.envaseId]?.let { it to c } }
        val (retirados, vigentes) = pares.partition { (e, _) -> e.retiradoEn != null }
        val ajustePosterior = vigentes.any { (e, c) -> e.ajustadoEn != null && e.ajustadoEn > c.registradoEn }
        return Reversion(
            toma,
            devoluciones = vigentes.map { (e, c) -> e to c.cantidad },
            perdidas = retirados.map { (e, c) -> e to c.cantidad },
            preguntar = ajustePosterior || toma.stockIndicado,
        )
    }

    /**
     * Vuelve a pendiente una toma realizada u omitida (F007, D-014). `devolver` decide si las unidades
     * vuelven a sus envases cuando se preguntó (D-037); sin pregunta, se devuelven. Sin confirmación
     * previa aparte de esos diálogos (D-054). Devuelve `false` y no cambia nada si no existe, está
     * pendiente, la bloquea una posterior del intervalo (D-036) o su tratamiento está finalizado
     * (BR-047, D-198, D-199).
     */
    suspend fun volverAPendiente(tomaId: String, devolver: Boolean = true): Boolean {
        val r = analizarReversion(tomaId) ?: return false
        if (r.bloqueadaPor != null || r.tratamientoFinalizado) return false
        val envases = if (devolver) r.devoluciones.map { (e, c) -> e.copy(cantidad = e.cantidad + c) } else emptyList()
        val t = tratamientos.todos().first { it.id == r.toma.tratamientoId }
        // En un intervalo, la siguiente pendiente deja de estar determinada (BR-038a).
        val siguiente = if (t.pauta is Pauta.Intervalo) {
            tomas.todas().filter { it.tratamientoId == t.id && it.previsto > r.toma.previsto && it.estado == EstadoToma.Pendiente }
                .minByOrNull { it.previsto }?.id
        } else {
            null
        }
        tomas.revertir(r.toma.copy(estado = EstadoToma.Pendiente, horaReal = null, stockIndicado = false), envases, siguiente)
        return true
    }

    /** En un intervalo, la siguiente toma desde la resuelta (BR-038, D-111). */
    private suspend fun siguiente(resuelta: Toma): Toma? {
        val t = tratamientos.todos().first { it.id == resuelta.tratamientoId }
        if (t.pauta !is Pauta.Intervalo) return null
        val existentes = (tomas.todas() + marcas()).filter { it.tratamientoId == t.id }.map { if (it.id == resuelta.id) resuelta else it }
        return nuevasDe(t, existentes, hoy()).firstOrNull()
    }

    /**
     * Las marcas de tomas eliminadas cuentan como tomas omitidas a su hora prevista: la ventana no las
     * vuelve a generar y la serie de un intervalo continúa desde ellas (D-132).
     */
    private suspend fun marcas(): List<Toma> = tomas.marcasEliminadas().map { (tratamientoId, previsto) ->
        Toma("marca:$tratamientoId:${previsto.toEpochMilliseconds()}", tratamientoId, previsto, es.botifam.dominio.botiquin.Cantidad.CERO, "", EstadoToma.Omitida)
    }

    /**
     * Elimina del historial tomas realizadas u omitidas (F011, BR-083..086): definitivo, sin devolver
     * existencias ni cambiar tratamientos. Ignora las pendientes. Dejan marca las de hoy − 2 días o posterior en
     * la zona actual y todas las de intervalo, salvo las no pautadas (D-236(1), D-154). Después quita las marcas
     * antiguas (D-236(2)). Devuelve cuántas se eliminaron.
     */
    suspend fun eliminarDelHistorial(ids: Collection<String>): Int {
        val resueltas = tomas.todas().filter { it.id in ids && it.estado != EstadoToma.Pendiente }
        if (resueltas.isNotEmpty()) {
            eliminarConMarcas(resueltas)
            limpiarMarcas()
        }
        return resueltas.size
    }

    /**
     * Elimina una toma desde Hoy, en cualquier estado (D-151). Una pendiente equivale a omitirla y
     * eliminarla: desaparece sin constancia y, en un intervalo, la serie sigue desde su hora prevista.
     * No devuelve existencias, tampoco si es no pautada (BR-085, D-154). Deja marca con el mismo criterio que
     * [eliminarDelHistorial] (D-236(1)). Después se completa la ventana.
     */
    suspend fun eliminar(tomaId: String): Boolean {
        val toma = tomas.todas().firstOrNull { it.id == tomaId } ?: return false
        eliminarConMarcas(listOf(toma))
        actualizarVentana()
        return true
    }

    /**
     * Si el tratamiento puede eliminarse, recalculado cada vez que cambian sus tomas o los tratamientos,
     * con el día actual (F009, D-187). Emite nulo si el tratamiento no existe.
     */
    fun observarEliminacion(tratamientoId: String): Flow<EliminacionTratamiento?> =
        combine(tomas.observar(), tratamientos.observar()) { lista, todos ->
            todos.firstOrNull { it.id == tratamientoId }?.let { EliminacionTratamiento.de(it, lista, hoy()) }
        }

    /**
     * Elimina el tratamiento si `EliminacionTratamiento.de(...)` es `Posible` en este momento (BR-027a,
     * D-186). Devuelve si se eliminó. No cambia existencias (BR-085) ni deja tomas sin resolver ni avisos
     * que retirar (D-187(1)).
     */
    suspend fun eliminarTratamiento(tratamientoId: String): Boolean {
        val t = tratamientos.todos().firstOrNull { it.id == tratamientoId } ?: return false
        if (EliminacionTratamiento.de(t, tomas.todas(), hoy()) !is EliminacionTratamiento.Posible) return false
        tratamientos.eliminar(tratamientoId)
        return true
    }

    /**
     * Qué instantes eliminados dejan marca para no regenerarse (D-132, D-236(1)): los de hoy − 2 días o posterior
     * en la zona actual y, en los intervalos, todos, porque la serie se calcula desde la última toma (D-151). Las
     * no pautadas nunca: su tratamiento «a demanda» no genera tomas (D-154). Hoy − 2 cubre el mayor retroceso de
     * «hoy» al cambiar de zona (BR-087).
     */
    private suspend fun criterioDeMarca(): (String, Instant) -> Boolean {
        val desde = hoy().minus(2, DateTimeUnit.DAY).atStartOfDayIn(reloj.zona())
        val todos = tratamientos.todos()
        val intervalos = todos.filter { it.pauta is Pauta.Intervalo }.map { it.id }.toSet()
        val aDemanda = todos.filter { it.aDemanda }.map { it.id }.toSet()
        return { tratamientoId, instante -> tratamientoId !in aDemanda && (instante >= desde || tratamientoId in intervalos) }
    }

    /**
     * Elimina las tomas dejando marca según [criterioDeMarca]. La hora de la pauta de una pospuesta la marca
     * siempre el repositorio (D-160); si no cumple el criterio y no estaba ya marcada, se quita justo después
     * (D-236(1), decisión 1A del ciclo).
     */
    private suspend fun eliminarConMarcas(eliminadas: List<Toma>) {
        val deja = criterioDeMarca()
        val previas = tomas.marcasEliminadas().toSet()
        tomas.eliminar(eliminadas.map { it.id }, eliminadas.filter { deja(it.tratamientoId, it.previsto) }.map { it.id }.toSet())
        val sobrantes = eliminadas.mapNotNull { t -> t.previstoPauta?.let { t.tratamientoId to it } }
            .filter { (t, p) -> !deja(t, p) && (t to p) !in previas }
        if (sobrantes.isNotEmpty()) tomas.quitarMarcas(sobrantes)
    }

    /**
     * Quita las marcas de tomas eliminadas anteriores a hoy − 3 días a las 00:00 en la zona actual, salvo las de
     * los tratamientos cuya pauta vigente es de intervalo (D-236(2), D-151, ADR-002). El día de más sobre el umbral
     * de [criterioDeMarca] conserva las marcas que un cambio de zona aún puede recolocar.
     */
    private suspend fun limpiarMarcas() {
        val limite = hoy().minus(3, DateTimeUnit.DAY).atStartOfDayIn(reloj.zona())
        val intervalos = tratamientos.todos().filter { it.pauta is Pauta.Intervalo }.map { it.id }.toSet()
        val antiguas = tomas.marcasEliminadas().filter { (t, p) -> t !in intervalos && p < limite }
        if (antiguas.isNotEmpty()) tomas.quitarMarcas(antiguas)
    }

    companion object {
        /**
         * Regla de BR-047, D-198 y D-199: la toma está realizada u omitida y su tratamiento no está finalizado
         * el día `hoy` según `Tratamiento.estado(hoy)` (finalizado a mano o con `fin < hoy`, aunque esté
         * suspendido). El último día del tratamiento (`fin == hoy`) devuelve `true`. No comprueba el bloqueo
         * del intervalo (D-036) ni si es una toma no pautada (D-152).
         */
        fun admiteVolverAPendiente(toma: Toma, tratamiento: Tratamiento, hoy: LocalDate): Boolean =
            toma.estado != EstadoToma.Pendiente && tratamiento.estado(hoy) != Tratamiento.Estado.Finalizado
    }
}
