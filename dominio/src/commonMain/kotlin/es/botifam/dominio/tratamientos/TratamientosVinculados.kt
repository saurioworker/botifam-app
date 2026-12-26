package es.botifam.dominio.tratamientos

import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquin
import es.botifam.dominio.botiquin.TratamientosDeMedicamentos
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.miembros.RepositorioMiembros
import es.botifam.dominio.miembros.TratamientoActivo
import es.botifam.dominio.miembros.TratamientosDeMiembros
import es.botifam.dominio.tomas.RepositorioTomas
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.toLocalDateTime

/** Tratamientos no finalizados por miembro y por medicamento, con sus nombres (F002, F003). */
class TratamientosVinculados(
    private val tratamientos: RepositorioTratamientos,
    private val miembros: RepositorioMiembros,
    private val botiquin: RepositorioBotiquin,
    private val reloj: Reloj,
    /** Para saber si el «a demanda» de un medicamento tiene tomas (BR-019a, D-187(3)). */
    private val tomas: RepositorioTomas,
) : TratamientosDeMiembros, TratamientosDeMedicamentos {

    private fun hoy() = reloj.ahora().toLocalDateTime(reloj.zona()).date

    private fun activos(ts: List<Tratamiento>, ms: List<Miembro>, meds: List<Medicamento>): List<TratamientoActivo> {
        val hoy = hoy()
        val nombreMiembro = ms.associate { it.id to it.nombre.texto }
        val medicamento = meds.associateBy { it.id }
        return ts.filter { it.noFinalizado(hoy) && !it.aDemanda }.map { t ->
            val m = medicamento[t.medicamentoId]
            TratamientoActivo(t, nombreMiembro[t.miembroId].orEmpty(), m?.nombreCompleto.orEmpty(), m?.datos?.unidad.orEmpty())
        }
    }

    private fun observarActivos(clave: (Tratamiento) -> String): Flow<Map<String, List<TratamientoActivo>>> =
        combine(tratamientos.observar(), miembros.observar(), botiquin.observarMedicamentos()) { ts, ms, meds ->
            activos(ts, ms, meds).groupBy { clave(it.tratamiento) }
        }

    override fun observarActivos(): Flow<Map<String, List<TratamientoActivo>>> = observarActivos { it.miembroId }

    override fun observarActivosPorMedicamento(): Flow<Map<String, List<TratamientoActivo>>> = observarActivos { it.medicamentoId }

    private suspend fun activosAhora() = activos(tratamientos.todos(), miembros.todos(), botiquin.medicamentos())

    override suspend fun activosDe(miembroId: String): List<TratamientoActivo> =
        activosAhora().filter { it.tratamiento.miembroId == miembroId }

    override suspend fun activosDelMedicamento(medicamentoId: String): List<TratamientoActivo> =
        activosAhora().filter { it.tratamiento.medicamentoId == medicamentoId }

    override suspend fun loUsaAlgunTratamiento(medicamentoId: String): Boolean {
        val suyos = tratamientos.todos().filter { it.medicamentoId == medicamentoId }
        if (suyos.any { !it.aDemanda }) return true
        val aDemanda = suyos.map { it.id }.toSet()
        return aDemanda.isNotEmpty() && tomas.todas().any { it.tratamientoId in aDemanda }
    }
}
