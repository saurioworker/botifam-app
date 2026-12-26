package es.botifam.dominio.avisos

import es.botifam.dominio.grupo.FranjaAlarma
import es.botifam.dominio.botiquin.RepositorioBotiquin
import es.botifam.dominio.botiquin.cantidadConUnidad
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.RepositorioGrupo
import es.botifam.dominio.miembros.RepositorioMiembros
import es.botifam.dominio.tomas.RepositorioTomas
import es.botifam.dominio.tratamientos.RepositorioTratamientos
import kotlin.time.Instant
import kotlinx.datetime.toLocalDateTime

/** Datos para mostrar el aviso de una toma: lo que identifica a miembro, medicamento, dosis y hora (F010). */
data class ContenidoAviso(
    val aviso: Aviso,
    val miembro: String,
    val medicamento: String,
    val dosis: String,
    /** Hora prevista local «HH:mm». */
    val hora: String,
)

/**
 * Lo que muestra una tarjeta de P21 (UX-03): miembro, medicamento con concentración, dosis con unidad,
 * hora prevista actual (la nueva si se pospuso) y estado.
 */
data class TarjetaAlarma(
    val tomaId: String,
    val miembro: String,
    val medicamento: String,
    val dosis: String,
    val previsto: Instant,
    val estado: EstadoEnAlarma,
)

/** Lectura del plan de avisos y de lo que hay que notificar en un instante (F010). */
class GestionAvisos(
    private val tomas: RepositorioTomas,
    private val tratamientos: RepositorioTratamientos,
    private val miembros: RepositorioMiembros,
    private val botiquin: RepositorioBotiquin,
    private val grupo: RepositorioGrupo,
    private val reloj: Reloj,
) {
    private suspend fun ajustes() = grupo.obtener()?.let { g ->
        AjustesAlarma(FranjaAlarma.PROPUESTA, g.escalado, miembros.todos().associate { it.id to it.franja })
    }

    suspend fun plan(alarmaDisponible: Boolean): List<Aviso> =
        PlanAvisos.calcular(tomas.todas(), tratamientos.todos(), reloj.ahora(), reloj.zona(), ajustes(), alarmaDisponible)

    /**
     * Si la alarma de toma se usaría: la franja o el escalado están activados y algún tratamiento no
     * finalizado está marcado (BR-098). Sirve para informar cuando falta un permiso (D-114).
     */
    suspend fun seUsaAlarma(): Boolean {
        val g = grupo.obtener() ?: return false
        val franjaActiva = miembros.todos().filter { it.franja.activa }.map { it.id }.toSet()
        val hoy = reloj.ahora().toLocalDateTime(reloj.zona()).date
        // Se usaría si un tratamiento con alarma no finalizado tiene franja activa en su miembro o hay escalado.
        return tratamientos.todos().any { it.conAlarma && it.noFinalizado(hoy) && (g.escalado.activo || it.miembroId in franjaActiva) }
    }

    /**
     * Avisos que se notifican al emitirse `instante`, con su contenido: `PlanAvisos.alEmitir` con las tomas
     * guardadas y `reloj.ahora()`. No avisa de tomas resueltas, pospuestas o eliminadas, ni del recordatorio
     * de una toma ya vencida (D-177).
     */
    suspend fun dePara(instante: Instant, alarmaDisponible: Boolean): List<ContenidoAviso> {
        val todas = tomas.todas()
        val ts = tratamientos.todos()
        val avisos = PlanAvisos.alEmitir(instante, todas, ts, reloj.ahora(), reloj.zona(), ajustes(), alarmaDisponible)
        if (avisos.isEmpty()) return emptyList()
        val toma = todas.associateBy { it.id }
        val tratamiento = ts.associateBy { it.id }
        val todosMiembros = miembros.todos()
        val miembro = todosMiembros.associate { it.id to it.nombre.texto }
        val medicamento = botiquin.medicamentos().associateBy { it.id }
        return avisos.mapNotNull { a ->
            val t = toma[a.tomaId] ?: return@mapNotNull null
            val tr = tratamiento[t.tratamientoId] ?: return@mapNotNull null
            val hora = t.previsto.toLocalDateTime(reloj.zona()).time
            ContenidoAviso(
                a, miembro[tr.miembroId].orEmpty(), medicamento[tr.medicamentoId]?.nombreCompleto.orEmpty(),
                cantidadConUnidad(t.dosis, t.unidad), "${hora.hour.toString().padStart(2, '0')}:${hora.minute.toString().padStart(2, '0')}",
            )
        }
    }

    /** `PlanAvisos.aRetirar(visibles, tomas guardadas, reloj.ahora())` (D-168). */
    suspend fun aRetirar(visibles: List<NotificacionToma>): List<NotificacionToma> =
        PlanAvisos.aRetirar(visibles, tomas.todas(), reloj.ahora())

    /** `AlarmaDeToma.alAbrir(listadas, tomas guardadas)` (D-178(8)). */
    suspend fun abrirAlarma(listadas: List<TomaEnAlarma>): List<TomaEnAlarma> =
        AlarmaDeToma.alAbrir(listadas, tomas.todas())

    /**
     * `AlarmaDeToma.estados` con las tomas y los tratamientos guardados, `reloj.ahora()` y `reloj.zona()`,
     * con los nombres como en `dePara`. Una tarjeta cuyo miembro o medicamento no se encuentra lleva el texto vacío.
     */
    suspend fun tarjetasAlarma(mostradas: List<TomaEnAlarma>): List<TarjetaAlarma> {
        val ts = tratamientos.todos()
        val estados = AlarmaDeToma.estados(mostradas, tomas.todas(), ts, reloj.ahora(), reloj.zona())
        if (estados.isEmpty()) return emptyList()
        val tratamiento = ts.associateBy { it.id }
        val miembro = miembros.todos().associate { it.id to it.nombre.texto }
        val medicamento = botiquin.medicamentos().associateBy { it.id }
        return estados.map { (t, estado) ->
            val tr = tratamiento[t.tratamientoId]
            TarjetaAlarma(
                t.id, tr?.let { miembro[it.miembroId] }.orEmpty(), tr?.let { medicamento[it.medicamentoId] }?.nombreCompleto.orEmpty(),
                cantidadConUnidad(t.dosis, t.unidad), t.previsto, estado,
            )
        }
    }

    /** `AlarmaDeToma.revisar` con las tomas y los tratamientos guardados y el reloj (D-178(6)–(8)). */
    suspend fun revisarAlarma(listadas: List<TomaEnAlarma>): RevisionAlarma =
        AlarmaDeToma.revisar(listadas, tomas.todas(), tratamientos.todos(), reloj.ahora(), reloj.zona())
}
