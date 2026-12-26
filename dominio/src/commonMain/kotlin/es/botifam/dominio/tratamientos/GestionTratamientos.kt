package es.botifam.dominio.tratamientos

import es.botifam.dominio.botiquin.RepositorioBotiquin
import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.GeneradorIds
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.miembros.RepositorioMiembros
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.plus
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

/** F004 y F009: alta, consulta, modificación, suspensión y finalización de tratamientos. */
class GestionTratamientos(
    private val repo: RepositorioTratamientos,
    private val miembros: RepositorioMiembros,
    private val botiquin: RepositorioBotiquin,
    private val ids: GeneradorIds,
    private val reloj: Reloj,
) {
    /** Datos del formulario (P07), antes de validar. */
    data class Borrador(
        val miembroId: String?,
        val medicamentoId: String?,
        val inicio: LocalDate,
        val fin: LocalDate?,
        val pauta: Pauta?,
        val motivo: String = "",
        val observaciones: String = "",
        val conAlarma: Boolean = false,
    )

    sealed interface Resultado {
        data class Creado(val tratamiento: Tratamiento) : Resultado
        data class Rechazado(val errores: List<ErrorValidacion>) : Resultado
    }

    fun observar(): Flow<List<Tratamiento>> = repo.observar()

    fun hoy(): LocalDate = reloj.ahora().toLocalDateTime(reloj.zona()).date

    suspend fun obtener(id: String): Tratamiento? = repo.todos().firstOrNull { it.id == id }

    /** Errores del borrador; vacío si puede crearse (F004, F005). */
    suspend fun validar(b: Borrador): List<ErrorValidacion> = buildList {
        val hoy = hoy()
        if (b.miembroId == null || miembros.todos().none { it.id == b.miembroId && it.retiradoEn == null }) {
            add(ErrorValidacion.MiembroNoDisponible)
        }
        // Un medicamento retirado no se ofrece para nuevos tratamientos (F004).
        if (b.medicamentoId == null || botiquin.medicamentos().none { it.id == b.medicamentoId && it.retiradoEn == null }) {
            add(ErrorValidacion.MedicamentoNoDisponible)
        }
        b.fin?.let {
            if (it < b.inicio) add(ErrorValidacion.FinAnteriorAlInicio)
            if (it < hoy) add(ErrorValidacion.FinEnElPasado)
        }
        if (b.pauta == null) add(ErrorValidacion.SinHorarios)
        else addAll(Pauta.validar(b.pauta, b.inicio.atStartOfDayIn(reloj.zona()), hoy, maxOf(hoy, b.inicio)))
    }.distinct()

    /** Si el miembro ya tiene un tratamiento no finalizado con ese medicamento: se advierte sin impedir (BR-021a). */
    suspend fun yaTieneElMedicamento(miembroId: String, medicamentoId: String): Tratamiento? {
        val hoy = hoy()
        return repo.todos().firstOrNull { it.miembroId == miembroId && it.medicamentoId == medicamentoId && it.noFinalizado(hoy) && !it.aDemanda }
    }

    /** Cambios de un tratamiento (P10). `pauta` nula si no cambia; `desde` nula es «desde ahora» (D-061). */
    data class Cambios(
        val motivo: String,
        val observaciones: String,
        val conAlarma: Boolean,
        val fin: LocalDate?,
        val pauta: Pauta? = null,
        val desde: LocalDate? = null,
    )

    /** Errores de unos cambios; vacío si pueden aplicarse (F009). */
    suspend fun validarCambios(id: String, c: Cambios): List<ErrorValidacion> = buildList {
        val t = obtener(id) ?: run { add(ErrorValidacion.TratamientoFinalizado); return@buildList }
        val hoy = hoy()
        if (!t.noFinalizado(hoy)) add(ErrorValidacion.TratamientoFinalizado)
        if (c.fin != t.fin) c.fin?.let {
            if (it < t.inicio) add(ErrorValidacion.FinAnteriorAlInicio)
            if (it < hoy) add(ErrorValidacion.FinEnElPasado)
        }
        if (c.pauta != null) {
            val desde = c.desde
            if (desde != null) {
                if (desde <= hoy) add(ErrorValidacion.FechaCambioNoPosterior)
                if (t.programada != null) add(ErrorValidacion.CambioYaProgramado)
            }
            val efectiva = desde?.atStartOfDayIn(reloj.zona()) ?: maxOf(reloj.ahora(), t.inicio.atStartOfDayIn(reloj.zona()))
            addAll(Pauta.validar(c.pauta, if (desde == null) t.inicio.atStartOfDayIn(reloj.zona()) else efectiva, hoy, desde ?: maxOf(hoy, t.inicio)))
        }
    }.distinct()

    /**
     * Aplica los cambios (F009): datos descriptivos y marca de alarma sin tocar tomas (BR-094); fecha de
     * fin (D-060); pauta desde ahora, omitiendo o conservando las atrasadas (D-033, D-116), o programada
     * para un día posterior (D-061, D-095). La ventana se completa después (ADR-002).
     */
    suspend fun modificar(id: String, c: Cambios, omitirAtrasadas: Boolean = false): List<ErrorValidacion> {
        val errores = validarCambios(id, c)
        if (errores.isNotEmpty()) return errores
        val t = obtener(id)!!
        val zona = reloj.zona()
        repo.actualizarDescriptivos(id, c.motivo.trim().ifEmpty { null }, c.observaciones.trim().ifEmpty { null }, c.conAlarma)
        if (c.fin != t.fin) repo.cambiarFin(id, c.fin, c.fin?.plus(DatePeriod(days = 1))?.atStartOfDayIn(zona))
        if (c.pauta != null) {
            val desde = c.desde
            if (desde == null) repo.cambiarPauta(id, c.pauta, reloj.ahora(), omitirAtrasadas)
            else repo.programarPauta(id, PautaProgramada(c.pauta, desde.atStartOfDayIn(zona)))
        }
        return emptyList()
    }

    /** Cancela el cambio de pauta programado antes de que entre en vigor (BR-033c). */
    suspend fun cancelarProgramada(id: String) {
        if (obtener(id)?.programada != null) repo.cancelarProgramada(id)
    }

    /**
     * Suspensión pedida en P11: desde un día (hoy o posterior), hasta un día incluido o hasta nuevo aviso,
     * y en intervalos con fecha final, la hora de la primera toma al reanudar (D-031, D-117).
     */
    data class PeticionSuspension(val desde: LocalDate, val hasta: LocalDate?, val horaPrimeraToma: LocalTime? = null)

    suspend fun validarSuspension(id: String, p: PeticionSuspension): List<ErrorValidacion> = buildList {
        val t = obtener(id) ?: run { add(ErrorValidacion.TratamientoFinalizado); return@buildList }
        val hoy = hoy()
        if (!t.noFinalizado(hoy)) add(ErrorValidacion.TratamientoFinalizado)
        if (t.suspensionActual(reloj.ahora(), reloj.zona()) != null) add(ErrorValidacion.SuspensionYaExiste)
        if (p.desde < hoy) add(ErrorValidacion.InicioSuspensionPasado)
        if (p.hasta != null && p.hasta < p.desde) add(ErrorValidacion.FinSuspensionAnterior)
        if (p.hasta != null && p.horaPrimeraToma == null && t.pautaEn(reloj.ahora()) is Pauta.Intervalo) add(ErrorValidacion.SinHoraPrimeraToma)
    }

    /** Suspende (BR-028): hoy, desde ahora; un día posterior, desde sus 00:00 (D-118). */
    suspend fun suspender(id: String, p: PeticionSuspension): List<ErrorValidacion> {
        val errores = validarSuspension(id, p)
        if (errores.isNotEmpty()) return errores
        val t = obtener(id)!!
        val zona = reloj.zona()
        val desde = if (p.desde == hoy()) reloj.ahora() else p.desde.atStartOfDayIn(zona)
        val intervalo = t.pautaEn(desde) is Pauta.Intervalo
        val primera = p.hasta?.takeIf { intervalo }?.let { h -> p.horaPrimeraToma?.let { h.plus(DatePeriod(days = 1)).atTime(it).toInstant(zona) } }
        repo.suspender(id, Suspension(ids.nuevo(), desde, p.hasta, primera))
        return emptyList()
    }

    /** Cancela la suspensión programada, que aún no ha empezado (BR-028b, D-059). */
    suspend fun cancelarSuspension(id: String) {
        val t = obtener(id) ?: return
        val s = t.suspensionActual(reloj.ahora(), reloj.zona())?.takeIf { it.programada(reloj.ahora()) } ?: return
        repo.cancelarSuspension(id, s.id)
    }

    /**
     * Reanuda ahora la suspensión en curso (BR-029, D-120). En intervalos, `primeraToma` es la primera toma
     * (por defecto, ahora; D-031); no puede ser anterior a la reanudación.
     */
    suspend fun reanudar(id: String, primeraToma: kotlin.time.Instant? = null): List<ErrorValidacion> {
        val t = obtener(id) ?: return listOf(ErrorValidacion.TratamientoFinalizado)
        val ahora = reloj.ahora()
        val s = t.suspensionActual(ahora, reloj.zona())?.takeUnless { it.programada(ahora) }
            ?: return listOf(ErrorValidacion.SinSuspensionEnCurso)
        val intervalo = t.pautaEn(ahora) is Pauta.Intervalo
        val primera = if (intervalo) primeraToma ?: ahora else null
        // El selector trabaja en minutos: el minuto en curso cuenta como «ahora».
        if (primera != null && primera < ahora - kotlin.time.Duration.parse("1m")) return listOf(ErrorValidacion.PrimeraTomaEnElPasado)
        repo.reanudar(id, s.id, ahora, primera)
        return emptyList()
    }

    /** Finaliza ahora; es definitivo y no cambia existencias (BR-026, BR-026a, D-035). */
    suspend fun finalizar(id: String) {
        val t = obtener(id) ?: return
        if (t.noFinalizado(hoy())) repo.finalizar(id, reloj.ahora())
    }

    suspend fun crear(b: Borrador): Resultado {
        val errores = validar(b)
        if (errores.isNotEmpty()) return Resultado.Rechazado(errores)
        val t = Tratamiento(
            id = ids.nuevo(),
            miembroId = b.miembroId!!,
            medicamentoId = b.medicamentoId!!,
            inicio = b.inicio,
            fin = b.fin,
            motivo = b.motivo.trim().ifEmpty { null },
            observaciones = b.observaciones.trim().ifEmpty { null },
            conAlarma = b.conAlarma,
            pauta = b.pauta!!,
        )
        repo.insertar(t)
        // La generación de las tomas de la ventana (ADR-002) se añade con F006.
        return Resultado.Creado(t)
    }
}
