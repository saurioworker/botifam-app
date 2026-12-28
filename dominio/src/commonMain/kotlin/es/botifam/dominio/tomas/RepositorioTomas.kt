package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Envase
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/**
 * Acceso a las tomas; lo implementa el módulo de datos (ADR-006).
 *
 * Cualquier borrado de una toma con `previstoPauta` (eliminar, borrarPendientes y los borrados de
 * RepositorioTratamientos, miembros y botiquín) deja una marca en [marcasEliminadas] con
 * (tratamientoId, previstoPauta) (D-160). En la base de datos lo garantiza un disparador. `previstoPauta` lo
 * ponen posponer (D-160) y un cambio de zona ([cambiarHorasPauta], D-231; [moverPendientes], D-239). Qué tomas
 * eliminadas dejan marca y cuándo se quitan las antiguas lo decide la gestión de tomas, no el repositorio (D-236).
 *
 * Tras un cambio de zona con la zona anterior conocida, las pendientes futuras se mueven con [moverPendientes] y
 * conservan su id (ADR-005, D-239); [borrarPendientes] queda para el caso sin zona anterior y para las tomas cuyo
 * destino no corresponde a la pauta.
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

    /**
     * Cambia a la vez la hora prevista y la hora de la pauta de varias tomas pendientes tras un cambio de zona
     * (BR-036c, D-160, D-239), en una transacción. Clave: id de la toma. Valor: (nueva hora prevista, nueva hora de
     * la pauta o nulo). Conserva el id, el estado, la dosis, la unidad y el apunte. Primero aparta todas las tomas y
     * después las coloca, para que el destino de una pueda coincidir con el origen de otra sin romper la unicidad
     * (tratamiento, previsto). Ignora los ids que no existen o que no están pendientes. Quien llama garantiza que los
     * destinos no coinciden entre sí ni con otras tomas del mismo tratamiento.
     */
    suspend fun moverPendientes(cambios: Map<String, Pair<Instant, Instant?>>)

    suspend fun consumosDe(tomaId: String): List<Consumo>

    /** Cambia el apunte de una toma, en cualquier estado (D-128). */
    suspend fun cambiarApunte(tomaId: String, apunte: String?)

    /**
     * Borra tomas pendientes: las posteriores a la finalización de un tratamiento (BR-026) y, tras un cambio de zona,
     * las que la ventana regenera (BR-036c): sin zona anterior (D-239(4)) o cuyo destino no corresponde a la pauta.
     */
    suspend fun borrarPendientes(ids: List<String>)

    /**
     * Elimina tomas (resueltas o pendientes) y sus consumos, sin tocar envases (BR-085, F011, D-151). Las
     * de `marcar` dejan una marca (tratamiento y hora prevista) para no regenerarse (D-132). Qué tomas se
     * marcan lo decide quien llama (D-236(1)).
     */
    suspend fun eliminar(ids: List<String>, marcar: Set<String>)

    /**
     * Cambia la hora de la pauta (`previstoPauta`) de tomas en cualquier estado, en una transacción, tras un
     * cambio de zona (D-231). Clave: id de la toma. Valor: la nueva hora de la pauta, o nulo si coincide con su
     * hora prevista. No cambia `previsto`, el estado ni los consumos. Ignora los ids que no existen.
     */
    suspend fun cambiarHorasPauta(cambios: Map<String, Instant?>)

    /**
     * Cambia a la vez la hora de varias marcas de tomas eliminadas tras un cambio de zona (D-151, D-231).
     * Clave: (tratamientoId, hora actual de la marca). Valor: la nueva hora. En una transacción, quita
     * todas las de origen y después inserta las de destino, para no perder una marca cuyo destino coincide
     * con el origen de otra. Si dos destinos coinciden, queda una sola marca.
     */
    suspend fun moverMarcas(cambios: Map<Pair<String, Instant>, Instant>)

    /**
     * Quita a la vez varias marcas de tomas eliminadas (tratamientoId, hora), en una transacción (D-236(2)).
     * Ignora las que no existen. No toca las tomas.
     */
    suspend fun quitarMarcas(marcas: Collection<Pair<String, Instant>>)

    /** Marcas de tomas eliminadas del historial (D-132): tratamiento y hora prevista. */
    suspend fun marcasEliminadas(): List<Pair<String, kotlin.time.Instant>>

    /**
     * Vuelve a pendiente una toma: la guarda, borra sus consumos, actualiza los envases a los que se
     * devuelven unidades y borra la siguiente de un intervalo que deja de estar determinada, en una
     * transacción (F007, BR-038a, ADR-003).
     */
    suspend fun revertir(toma: Toma, envases: List<Envase>, borrarSiguiente: String?)
}
