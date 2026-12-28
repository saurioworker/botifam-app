package es.botifam.dominio.tratamientos

import kotlinx.coroutines.flow.Flow

/** Acceso a los tratamientos con su pauta vigente; lo implementa el módulo de datos (ADR-006, ADR-007). */
interface RepositorioTratamientos {
    fun observar(): Flow<List<Tratamiento>>

    suspend fun todos(): List<Tratamiento>

    suspend fun insertar(tratamiento: Tratamiento)

    /*
     * Las operaciones siguientes cambian el tratamiento y, en la misma transacción, borran sus tomas
     * pendientes que dejan de corresponder; la ventana las regenera después (ADR-002, ADR-003).
     */

    /** Motivo, observaciones y marca de alarma: no alteran tomas (F009, BR-094). */
    suspend fun actualizarDescriptivos(id: String, motivo: String?, observaciones: String?, conAlarma: Boolean)

    /** Nueva fecha de fin: borra las pendientes desde `borrarDesde` (el día siguiente al fin). */
    suspend fun cambiarFin(id: String, fin: kotlinx.datetime.LocalDate?, borrarDesde: kotlin.time.Instant?)

    /**
     * Sustituye la pauta vigente desde `desde`: borra las pendientes posteriores y, si se pide, omite
     * las atrasadas de la pauta anterior (D-033, BR-033a). Anula cualquier cambio programado.
     * Antes de borrar, quita `previstoPauta` de las tomas cuya `previstoPauta >= desde`: un cambio de pauta
     * borra las marcas de tomas pospuestas desde su entrada en vigor; las anteriores quedan (D-160, F009).
     * También anula, en tomas de cualquier estado, la exclusión que dejó un cambio de zona (D-231(4)).
     */
    suspend fun cambiarPauta(id: String, pauta: Pauta, desde: kotlin.time.Instant, omitirAtrasadas: Boolean)

    /**
     * Programa un cambio de pauta: borra las pendientes desde su entrada en vigor (D-061, D-095). Antes,
     * quita `previstoPauta` desde `programada.desde`, en tomas de cualquier estado, como [cambiarPauta]
     * (D-160, D-231(4), F009).
     */
    suspend fun programarPauta(id: String, programada: PautaProgramada)

    /** Cancela el cambio programado: borra las pendientes que ya seguían la pauta programada (BR-033c). */
    suspend fun cancelarProgramada(id: String)

    /** La programada pasa a vigente y la anterior se borra (ADR-007). */
    suspend fun promoverProgramada(id: String)

    /** Registra una suspensión y borra las pendientes desde su inicio; las atrasadas se conservan (BR-028, D-119). */
    suspend fun suspender(id: String, suspension: Suspension)

    /** Borra una suspensión programada que aún no ha empezado (BR-028b, D-059). */
    suspend fun cancelarSuspension(id: String, suspensionId: String)

    /**
     * Da por terminada la suspensión en `en` (D-120) y, en intervalos, fija la primera toma (D-031);
     * borra las pendientes desde `en`, que la ventana recalcula.
     */
    suspend fun reanudar(id: String, suspensionId: String, en: kotlin.time.Instant, primeraToma: kotlin.time.Instant?)

    /** Finaliza en el instante dado y borra las pendientes posteriores (BR-026, D-102). */
    suspend fun finalizar(id: String, en: kotlin.time.Instant)

    /**
     * Borra el tratamiento con sus pautas (vigente y programada, con horarios y fechas), suspensiones, tomas
     * con sus consumos y marcas de tomas eliminadas, en una transacción (BR-027a, ADR-003). No toca envases
     * ni otros tratamientos. No hace nada si no existe o es «a demanda». Las condiciones de BR-027a las
     * comprueba quien llama.
     */
    suspend fun eliminar(id: String)
}
