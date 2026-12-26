package es.botifam.datos

import es.botifam.dominio.botiquin.TratamientosDeMedicamentos
import es.botifam.dominio.miembros.TratamientoActivo
import es.botifam.dominio.miembros.TratamientosDeMiembros
import kotlinx.coroutines.flow.flowOf

/** Para probar miembros y botiquín sin tratamientos. */
object SinTratamientosDePrueba : TratamientosDeMiembros, TratamientosDeMedicamentos {
    override fun observarActivos() = flowOf(emptyMap<String, List<TratamientoActivo>>())
    override suspend fun activosDe(miembroId: String) = emptyList<TratamientoActivo>()
    override fun observarActivosPorMedicamento() = flowOf(emptyMap<String, List<TratamientoActivo>>())
    override suspend fun activosDelMedicamento(medicamentoId: String) = emptyList<TratamientoActivo>()
    override suspend fun loUsaAlgunTratamiento(medicamentoId: String) = false
}
