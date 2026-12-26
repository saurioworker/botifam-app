package es.botifam.dominio.miembros

import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

/** Acceso a los miembros del grupo; lo implementa el módulo de datos (ADR-006). */
interface RepositorioMiembros {
    /** Todos los miembros, retirados incluidos. */
    fun observar(): Flow<List<Miembro>>

    suspend fun todos(): List<Miembro>

    suspend fun insertar(miembro: Miembro)

    suspend fun actualizar(miembro: Miembro)

    /**
     * Retira el miembro y finaliza, en la misma transacción, sus tratamientos no finalizados a fecha
     * `hoy` (BR-006a, D-110, ADR-003).
     */
    suspend fun retirar(id: String, en: Instant, hoy: LocalDate)
}

/** Tratamiento no finalizado, con los nombres necesarios para mostrarlo (F002, F003). */
data class TratamientoActivo(
    val tratamiento: Tratamiento,
    val miembro: String,
    val medicamento: String,
    val unidad: String,
) {
    val id get() = tratamiento.id
}

/** Tratamientos no finalizados de cada miembro (F002). */
interface TratamientosDeMiembros {
    fun observarActivos(): Flow<Map<String, List<TratamientoActivo>>>

    suspend fun activosDe(miembroId: String): List<TratamientoActivo>
}
