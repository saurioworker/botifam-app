package es.botifam.dominio.botiquin

import es.botifam.dominio.miembros.TratamientoActivo
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

/** Acceso a medicamentos y envases; lo implementa el módulo de datos (ADR-006). */
interface RepositorioBotiquin {
    /** Todos los medicamentos, retirados incluidos. */
    fun observarMedicamentos(): Flow<List<Medicamento>>

    /** Todos los envases, retirados incluidos. */
    fun observarEnvases(): Flow<List<Envase>>

    suspend fun medicamentos(): List<Medicamento>

    suspend fun envasesDe(medicamentoId: String): List<Envase>

    suspend fun insertarMedicamento(medicamento: Medicamento)

    suspend fun actualizarMedicamento(medicamento: Medicamento)

    /**
     * Retira el medicamento y sus envases no retirados, y finaliza sus tratamientos no finalizados a
     * fecha `hoy`, en una transacción (D-070, BR-018, D-110, ADR-003).
     */
    suspend fun retirarMedicamento(id: String, en: Instant, hoy: LocalDate)

    suspend fun reactivarMedicamento(id: String)

    /**
     * Borra el medicamento con sus envases y, en la misma transacción, sus tratamientos «a demanda» sin
     * tomas (BR-019a, D-187(3)).
     */
    suspend fun borrarMedicamento(id: String)

    suspend fun insertarEnvase(envase: Envase)

    suspend fun actualizarEnvase(envase: Envase)
}

/** Tratamientos de cada medicamento (F003). */
interface TratamientosDeMedicamentos {
    fun observarActivosPorMedicamento(): Flow<Map<String, List<TratamientoActivo>>>

    suspend fun activosDelMedicamento(medicamentoId: String): List<TratamientoActivo>

    /**
     * Si lo usa algún tratamiento existente: uno pautado en cualquier estado, o el «a demanda» si tiene
     * alguna toma. Decide si se ofrece el borrado definitivo (BR-019a, D-187(3)). Sustituye a `seHaUsado`.
     */
    suspend fun loUsaAlgunTratamiento(medicamentoId: String): Boolean
}
