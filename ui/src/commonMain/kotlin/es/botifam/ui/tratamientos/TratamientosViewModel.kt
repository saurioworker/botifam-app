package es.botifam.ui.tratamientos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.comun.comparable
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.Tratamiento
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** P06 Lista de tratamientos (F004, D-055): pestañas, filtro por miembro y orden (D-063). */
class TratamientosViewModel(
    tratamientos: GestionTratamientos,
    miembros: GestionMiembros,
    botiquin: GestionBotiquin,
    private val filtro: MutableStateFlow<String?>,
) : ViewModel() {

    data class Fila(val tratamiento: Tratamiento, val miembro: Miembro, val medicamento: Medicamento)

    data class Estado(
        val miembros: List<Miembro> = emptyList(),
        val filtro: Miembro? = null,
        val activos: List<Fila> = emptyList(),
        val finalizados: List<Fila> = emptyList(),
        val hoy: kotlinx.datetime.LocalDate? = null,
    )

    val estado: StateFlow<Estado> = combine(
        tratamientos.observar(), miembros.observar(), botiquin.observarMedicamentos(), filtro,
    ) { ts, ms, meds, idFiltro ->
        val hoy = tratamientos.hoy()
        // Un miembro retirado deja de ofrecerse en el filtro: se vuelve a «Todos».
        if (idFiltro != null && ms.none { it.id == idFiltro && it.retiradoEn == null }) filtro.value = null
        val miembro = ms.associateBy { it.id }
        val medicamento = meds.associateBy { it.id }
        // Los tratamientos «a demanda» de las tomas no pautadas no figuran aquí (D-152).
        val filas = ts
            .filter { !it.aDemanda && (idFiltro == null || it.miembroId == idFiltro) }
            .mapNotNull { t ->
                val m = miembro[t.miembroId] ?: return@mapNotNull null
                val med = medicamento[t.medicamentoId] ?: return@mapNotNull null
                Fila(t, m, med)
            }
            .sortedWith(compareBy({ comparable(it.miembro.nombre.texto) }, { comparable(it.medicamento.nombreCompleto) }))
        Estado(
            miembros = ms.filter { it.retiradoEn == null }.sortedBy { comparable(it.nombre.texto) },
            filtro = idFiltro?.let { miembro[it] },
            activos = filas.filter { it.tratamiento.noFinalizado(hoy) },
            finalizados = filas.filterNot { it.tratamiento.noFinalizado(hoy) },
            hoy = hoy,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Estado())

    fun filtrar(miembroId: String?) {
        filtro.value = miembroId
    }
}
