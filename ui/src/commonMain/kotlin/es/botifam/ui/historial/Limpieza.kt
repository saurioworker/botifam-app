package es.botifam.ui.historial

import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.comparable
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.Tratamiento
import es.botifam.ui.hoy.HoyViewModel
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

/** Alcance de la limpieza del historial (F011, BR-084, D-079). */
internal enum class Alcance { AntesDe, Tratamiento, Todo }

/**
 * Cuándo ocurrió un registro del historial (D-155): una realizada, a su hora real; una omitida, a su hora
 * prevista. Decide el día de su tarjeta, el orden y la limpieza por fecha.
 */
internal fun momento(t: Toma): Instant = if (t.estado == EstadoToma.Realizada) t.horaReal ?: t.previsto else t.previsto

/** Registros del historial: tomas realizadas y omitidas, de la más reciente a la más antigua (BR-080, D-155). */
internal fun registros(todas: Collection<HoyViewModel.Fila>): List<HoyViewModel.Fila> =
    todas.filter { it.toma.estado != EstadoToma.Pendiente }.sortedByDescending { momento(it.toma) }

/**
 * Registros de un tratamiento (P23, D-185): sus tomas realizadas y omitidas, de la más reciente a la más
 * antigua según `momento` (D-155), sin filtro de miembro. Recibe todas las filas, en cualquier estado.
 */
internal fun deTratamiento(todas: Collection<HoyViewModel.Fila>, tratamientoId: String): List<HoyViewModel.Fila> =
    registros(todas.filter { it.toma.tratamientoId == tratamientoId })

/**
 * Registros del miembro elegido en el filtro común; con `miembroId` nulo («Todos»), todos, incluidos los
 * de miembros retirados (BR-075, D-077, D-158). Conserva el orden de entrada.
 */
internal fun deMiembro(registros: List<HoyViewModel.Fila>, miembroId: String?): List<HoyViewModel.Fila> =
    if (miembroId == null) registros else registros.filter { it.tratamiento.miembroId == miembroId }

/**
 * Registros que elimina una limpieza, siempre dentro del filtro común (BR-084, D-158): con `miembroId`, solo
 * los de ese miembro; con nulo («Todos»), los de todos, retirados incluidos.
 * - [Alcance.AntesDe]: los ocurridos antes de las 00:00 de `fecha` en `zona` (D-155).
 * - [Alcance.Tratamiento]: los de `tratamientoId`; vacío si es nulo o si el tratamiento es de otro miembro.
 * - [Alcance.Todo]: todos los del filtro (D-079).
 * Nunca incluye pendientes. `fecha` se ignora salvo en `AntesDe` y `tratamientoId` salvo en `Tratamiento`.
 */
internal fun seleccionLimpieza(
    registros: List<HoyViewModel.Fila>,
    miembroId: String?,
    alcance: Alcance,
    fecha: LocalDate,
    tratamientoId: String?,
    zona: TimeZone,
): List<HoyViewModel.Fila> {
    val delFiltro = deMiembro(registros, miembroId).filter { it.toma.estado != EstadoToma.Pendiente }
    return when (alcance) {
        Alcance.AntesDe -> delFiltro.filter { momento(it.toma) < fecha.atStartOfDayIn(zona) }
        Alcance.Tratamiento -> if (tratamientoId == null) emptyList() else delFiltro.filter { it.tratamiento.id == tratamientoId }
        Alcance.Todo -> delFiltro
    }
}

/**
 * Un tratamiento que ofrece la limpieza «El historial de un tratamiento» (BR-084, D-158, D-159).
 * @property registros número de registros del historial de ese tratamiento (> 0).
 * @property noPautadas `true` si es el tratamiento implícito «a demanda» de las tomas no pautadas (D-152):
 *   se muestra con el distintivo «No pautadas» (BR-088, D-159).
 */
internal data class OpcionTratamiento(
    val tratamiento: Tratamiento,
    val miembro: Miembro,
    val medicamento: Medicamento,
    val registros: Int,
) {
    val noPautadas: Boolean get() = tratamiento.aDemanda
}

/**
 * Tratamientos que ofrece el selector de la limpieza por tratamiento: los que tienen registros dentro del
 * filtro común (`miembroId`; nulo = «Todos»), activos o finalizados, pautados o «a demanda», también de
 * miembros retirados con «Todos» (BR-084, BR-088, D-158, D-159). Uno por tratamiento, con su recuento.
 * Orden: medicamento, miembro y, a igualdad, el pautado antes que el «a demanda».
 */
internal fun tratamientosOfrecidos(registros: List<HoyViewModel.Fila>, miembroId: String?): List<OpcionTratamiento> =
    deMiembro(registros, miembroId).filter { it.toma.estado != EstadoToma.Pendiente }
        .groupBy { it.tratamiento.id }
        .map { (_, filas) -> filas.first().let { OpcionTratamiento(it.tratamiento, it.miembro, it.medicamento, filas.size) } }
        .sortedWith(
            compareBy(
                { comparable(it.medicamento.nombreCompleto) },
                { comparable(it.miembro.nombre.texto) },
                { it.noPautadas },
            ),
        )

/** A quién afecta una limpieza: lo que nombran la explicación de P19 y su confirmación (BR-084, D-158). */
internal sealed interface Afectado {
    /** Filtro en «Todos»: «de todos los miembros», retirados incluidos. */
    data object TodosLosMiembros : Afectado

    /** Miembro elegido en el filtro común: «de Ana». */
    data class DeMiembro(val miembro: Miembro) : Afectado

    /**
     * Limpieza de un tratamiento: el tratamiento con su miembro, «Aspirina de Ana», con cualquier filtro; si
     * `opcion.noPautadas`, con el distintivo: «Aspirina de Ana · No pautadas» (D-159).
     */
    data class DeTratamiento(val opcion: OpcionTratamiento) : Afectado
}

/** Lo que nombra la explicación de P19: el miembro del filtro común o todos los miembros (D-158). */
internal fun afectadoDelFiltro(filtro: Miembro?): Afectado =
    if (filtro == null) Afectado.TodosLosMiembros else Afectado.DeMiembro(filtro)

/**
 * Lo que nombra la confirmación (BR-084, D-158): con [Alcance.Tratamiento], `DeTratamiento(tratamiento)`
 * aunque el filtro esté en «Todos»; con [Alcance.AntesDe] y [Alcance.Todo], `afectadoDelFiltro(filtro)`.
 * Precondición: `tratamiento` no nulo si `alcance` es `Tratamiento` (la confirmación solo se abre con una
 * selección no vacía).
 */
internal fun afectadoConfirmacion(alcance: Alcance, filtro: Miembro?, tratamiento: OpcionTratamiento?): Afectado =
    when (alcance) {
        Alcance.Tratamiento -> Afectado.DeTratamiento(requireNotNull(tratamiento) { "La limpieza por tratamiento necesita un tratamiento" })
        Alcance.AntesDe, Alcance.Todo -> afectadoDelFiltro(filtro)
    }
