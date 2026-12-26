package es.botifam.dominio.botiquin

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.GeneradorIds
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.RepositorioGrupo
import es.botifam.dominio.miembros.TratamientoActivo
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime

/** F003 y la parte de F008 que no depende de las tomas: medicamentos, envases y existencias (D-109). */
class GestionBotiquin(
    private val repo: RepositorioBotiquin,
    private val grupo: RepositorioGrupo,
    private val tratamientos: TratamientosDeMedicamentos,
    private val ids: GeneradorIds,
    private val reloj: Reloj,
) {
    sealed interface Resultado<out T> {
        data class Hecho<T>(val valor: T) : Resultado<T>
        data object Repetido : Resultado<Nothing>
        data object NoEncontrado : Resultado<Nothing>
    }

    fun observarMedicamentos(): Flow<List<Medicamento>> = repo.observarMedicamentos()

    fun observarEnvases(): Flow<List<Envase>> = repo.observarEnvases()

    fun observarTratamientos(): Flow<Map<String, List<TratamientoActivo>>> = tratamientos.observarActivosPorMedicamento()

    /** Fecha local actual en la zona del dispositivo (ADR-005). */
    fun hoy(): LocalDate = reloj.ahora().toLocalDateTime(reloj.zona()).date

    suspend fun obtener(id: String): Medicamento? = repo.medicamentos().firstOrNull { it.id == id }

    suspend fun crear(datos: DatosMedicamento): Resultado<Medicamento> {
        val grupoId = grupo.obtener()?.id ?: error("No hay grupo configurado")
        val nuevo = Medicamento(id = ids.nuevo(), grupoId = grupoId, datos = datos)
        if (repetido(nuevo)) return Resultado.Repetido
        repo.insertarMedicamento(nuevo)
        return Resultado.Hecho(nuevo)
    }

    suspend fun editar(id: String, datos: DatosMedicamento): Resultado<Medicamento> {
        val actual = obtener(id)?.takeIf { it.retiradoEn == null } ?: return Resultado.NoEncontrado
        val cambiado = actual.copy(datos = datos)
        if (repetido(cambiado)) return Resultado.Repetido
        repo.actualizarMedicamento(cambiado)
        return Resultado.Hecho(cambiado)
    }

    suspend fun tratamientosActivos(id: String): List<TratamientoActivo> = tratamientos.activosDelMedicamento(id)

    /** Retira el medicamento aunque tenga existencias (BR-015) y finaliza sus tratamientos activos (BR-018). */
    suspend fun retirar(id: String): Resultado<Unit> {
        obtener(id)?.takeIf { it.retiradoEn == null } ?: return Resultado.NoEncontrado
        repo.retirarMedicamento(id, reloj.ahora(), hoy())
        return Resultado.Hecho(Unit)
    }

    /** Vuelve sin envases (D-070) y sin reabrir tratamientos (BR-019). No si choca con uno activo (BR-010a). */
    suspend fun reactivar(id: String): Resultado<Unit> {
        val m = obtener(id)?.takeIf { it.retiradoEn != null } ?: return Resultado.NoEncontrado
        if (repetido(m)) return Resultado.Repetido
        repo.reactivarMedicamento(id)
        return Resultado.Hecho(Unit)
    }

    /** Solo un retirado que no usa ningún tratamiento existente (BR-019a, D-187(3)). */
    suspend fun puedeBorrarse(id: String): Boolean =
        obtener(id)?.retiradoEn != null && !tratamientos.loUsaAlgunTratamiento(id)

    suspend fun borrar(id: String): Resultado<Unit> {
        if (!puedeBorrarse(id)) return Resultado.NoEncontrado
        repo.borrarMedicamento(id)
        return Resultado.Hecho(Unit)
    }

    /** Añadir un envase es también reponer (D-074, BR-053): no cambia los demás. */
    suspend fun anadirEnvase(medicamentoId: String, cantidad: String, caducidad: YearMonth?): Pair<Envase?, ErrorValidacion?> {
        val (c, error) = Envase.validarCantidadYCaducidad(cantidad, caducidad)
        if (c == null) return null to error
        obtener(medicamentoId)?.takeIf { it.retiradoEn == null } ?: return null to null
        val envase = Envase(ids.nuevo(), medicamentoId, c, caducidad, altaEn = reloj.ahora())
        repo.insertarEnvase(envase)
        return envase to null
    }

    /** Ajuste manual de la cantidad o corrección de la caducidad (BR-057); registra el instante del ajuste. */
    suspend fun ajustarEnvase(envase: Envase, cantidad: String, caducidad: YearMonth?): ErrorValidacion? {
        val (c, error) = Envase.validarCantidadYCaducidad(cantidad, caducidad)
        if (c == null) return error
        repo.actualizarEnvase(envase.copy(cantidad = c, caducidad = caducidad, ajustadoEn = reloj.ahora()))
        return null
    }

    /** Retirar y eliminar un envase son lo mismo; no se deshace (BR-057a, D-069). */
    suspend fun retirarEnvase(envase: Envase) {
        repo.actualizarEnvase(envase.copy(retiradoEn = reloj.ahora()))
    }

    private suspend fun repetido(m: Medicamento): Boolean =
        repo.medicamentos().any { it.retiradoEn == null && it.id != m.id && it.clave == m.clave }
}
