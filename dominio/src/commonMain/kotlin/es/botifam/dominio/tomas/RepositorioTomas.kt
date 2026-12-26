package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Envase
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/**
 * Acceso a las tomas; lo implementa el módulo de datos (ADR-006).
 *
 * Cualquier borrado de una toma con `previstoPauta` (eliminar, borrarPendientes y los borrados de
 * RepositorioTratamientos, miembros y botiquín) deja una marca en [marcasEliminadas] con
 * (tratamientoId, previstoPauta) (D-160). En la base de datos lo garantiza un disparador.
 */
interface RepositorioTomas {
    fun observar(): Flow<List<Toma>>

    suspend fun todas(): List<Toma>

    /** Inserta las que no existan ya para ese tratamiento e instante (idempotente, ADR-002). */
    suspend fun insertarSiFaltan(tomas: List<Toma>)

    /**
     * Registra una toma resuelta con sus consumos y los envases modificados, y la siguiente de un
     * intervalo si la hay, en una sola transacción (ADR-003).
     */
    suspend fun resolver(toma: Toma, consumos: List<Consumo>, envases: List<Envase>, siguiente: Toma?)

    /**
     * Cambia la hora prevista de una toma pendiente y la hora de la pauta que conserva como marca
     * (D-160): al posponerla y al recolocarla tras un cambio de zona. No hace nada si la toma no está pendiente.
     */
    suspend fun cambiarPrevisto(tomaId: String, previsto: Instant, previstoPauta: Instant?)

    suspend fun consumosDe(tomaId: String): List<Consumo>

    /** Cambia el apunte de una toma, en cualquier estado (D-128). */
    suspend fun cambiarApunte(tomaId: String, apunte: String?)

    /** Borra tomas pendientes (para recolocarlas tras un cambio de zona, BR-036c). */
    suspend fun borrarPendientes(ids: List<String>)

    /**
     * Elimina tomas (resueltas o pendientes) y sus consumos, sin tocar envases (BR-085, F011, D-151). Las
     * de `marcar` dejan una marca (tratamiento y hora prevista) para no regenerarse (D-132).
     */
    suspend fun eliminar(ids: List<String>, marcar: Set<String>)

    /** Cambia la hora de una marca de toma eliminada, tras un cambio de zona (D-151). */
    suspend fun moverMarca(tratamientoId: String, de: kotlin.time.Instant, a: kotlin.time.Instant)

    /** Marcas de tomas eliminadas del historial (D-132): tratamiento y hora prevista. */
    suspend fun marcasEliminadas(): List<Pair<String, kotlin.time.Instant>>

    /**
     * Vuelve a pendiente una toma: la guarda, borra sus consumos, actualiza los envases a los que se
     * devuelven unidades y borra la siguiente de un intervalo que deja de estar determinada, en una
     * transacción (F007, BR-038a, ADR-003).
     */
    suspend fun revertir(toma: Toma, envases: List<Envase>, borrarSiguiente: String?)
}
