package es.botifam.dominio.miembros

import es.botifam.dominio.comun.Reloj
import kotlinx.datetime.LocalDate
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.TimeZone

class RepositorioMiembrosEnMemoria : RepositorioMiembros {
    val lista = MutableStateFlow<List<Miembro>>(emptyList())
    override fun observar(): Flow<List<Miembro>> = lista
    override suspend fun todos() = lista.value
    override suspend fun insertar(miembro: Miembro) { lista.value = lista.value + miembro }
    override suspend fun actualizar(miembro: Miembro) { lista.value = lista.value.map { if (it.id == miembro.id) miembro else it } }
    val retiradosCon = mutableListOf<Pair<String, LocalDate>>()
    override suspend fun retirar(id: String, en: Instant, hoy: LocalDate) {
        retiradosCon += id to hoy
        lista.value = lista.value.map { if (it.id == id) it.copy(retiradoEn = en) else it }
    }
}

class TratamientosFalsos(var activos: Map<String, List<TratamientoActivo>> = emptyMap()) : TratamientosDeMiembros {
    override fun observarActivos() = flowOf(activos)
    override suspend fun activosDe(miembroId: String) = activos[miembroId].orEmpty()
}

class RelojFijo(var instante: Instant = Instant.parse("2026-11-14T10:00:00Z"), var tz: TimeZone = TimeZone.of("Europe/Madrid")) : Reloj {
    override fun ahora() = instante
    override fun zona() = tz
}
