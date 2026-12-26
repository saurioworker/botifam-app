package es.botifam.dominio.miembros

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.GeneradorIds
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.comun.Validacion
import es.botifam.dominio.comun.comparable
import es.botifam.dominio.grupo.FranjaAlarma
import es.botifam.dominio.grupo.RepositorioGrupo
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toLocalDateTime

/** F002: alta, edición, retirada y reactivación de miembros. */
class GestionMiembros(
    private val miembros: RepositorioMiembros,
    private val grupo: RepositorioGrupo,
    private val tratamientos: TratamientosDeMiembros,
    private val ids: GeneradorIds,
    private val reloj: Reloj,
) {
    sealed interface Resultado {
        data class Hecho(val miembro: Miembro) : Resultado
        data class Rechazado(val error: ErrorValidacion) : Resultado
        /** No se retira el último miembro activo (BR-002, D-075). */
        data object UltimoMiembro : Resultado
        data object NoEncontrado : Resultado
    }

    fun observar(): Flow<List<Miembro>> = miembros.observar()

    fun observarTratamientosActivos(): Flow<Map<String, List<TratamientoActivo>>> = tratamientos.observarActivos()

    suspend fun obtener(id: String): Miembro? = miembros.todos().firstOrNull { it.id == id }

    suspend fun crear(nombre: String): Resultado {
        val valido = validar(nombre, excepto = null) ?: return rechazo(nombre)
        val grupoId = grupo.obtener()?.id ?: error("No hay grupo configurado")
        val miembro = Miembro(id = ids.nuevo(), grupoId = grupoId, nombre = valido)
        miembros.insertar(miembro)
        return Resultado.Hecho(miembro)
    }

    /** Editar el nombre no cambia sus asociaciones (F002). Un retirado no se edita (D-108). */
    suspend fun renombrar(id: String, nombre: String): Resultado {
        val miembro = obtener(id)?.takeIf { it.retiradoEn == null } ?: return Resultado.NoEncontrado
        val valido = validar(nombre, excepto = id) ?: return rechazo(nombre)
        val cambiado = miembro.copy(nombre = valido)
        miembros.actualizar(cambiado)
        return Resultado.Hecho(cambiado)
    }

    /**
     * Franja de alarma de un miembro (D-146): se guarda al cambiarla, como los ajustes (D-083); una franja
     * sin duración se rechaza y no se guarda.
     */
    suspend fun cambiarFranja(id: String, activa: Boolean, inicio: LocalTime, fin: LocalTime): ErrorValidacion? {
        val miembro = obtener(id)?.takeIf { it.retiradoEn == null } ?: return null
        return when (val v = FranjaAlarma.crear(activa, inicio, fin)) {
            is Validacion.Invalido -> v.error
            is Validacion.Valido -> {
                miembros.actualizar(miembro.copy(franja = v.valor))
                null
            }
        }
    }

    /** Si se puede retirar: hay otro miembro activo (BR-002). */
    suspend fun puedeRetirar(id: String): Boolean = miembros.todos().count { it.retiradoEn == null && it.id != id } > 0

    suspend fun tratamientosActivos(id: String): List<TratamientoActivo> = tratamientos.activosDe(id)

    /** Retira el miembro y finaliza sus tratamientos activos, ya mostrados al usuario (BR-006a, D-075). */
    suspend fun retirar(id: String): Resultado {
        val miembro = obtener(id)?.takeIf { it.retiradoEn == null } ?: return Resultado.NoEncontrado
        if (!puedeRetirar(id)) return Resultado.UltimoMiembro
        val ahora = reloj.ahora()
        miembros.retirar(id, ahora, ahora.toLocalDateTime(reloj.zona()).date)
        return Resultado.Hecho(miembro.copy(retiradoEn = ahora))
    }

    /** Reactivar no reabre tratamientos finalizados (BR-006b). No si su nombre ya está en uso (BR-003a). */
    suspend fun reactivar(id: String): Resultado {
        val miembro = obtener(id)?.takeIf { it.retiradoEn != null } ?: return Resultado.NoEncontrado
        if (nombreEnUso(miembro.nombre.texto, excepto = id)) return Resultado.Rechazado(ErrorValidacion.NombreEnUso)
        val activo = miembro.copy(retiradoEn = null)
        miembros.actualizar(activo)
        return Resultado.Hecho(activo)
    }

    private suspend fun validar(nombre: String, excepto: String?): Nombre? {
        val v = Nombre.crear(nombre) as? Validacion.Valido ?: return null
        return if (nombreEnUso(v.valor.texto, excepto)) null else v.valor
    }

    private fun rechazo(nombre: String): Resultado.Rechazado =
        when (val v = Nombre.crear(nombre)) {
            is Validacion.Invalido -> Resultado.Rechazado(v.error)
            is Validacion.Valido -> Resultado.Rechazado(ErrorValidacion.NombreEnUso)
        }

    private suspend fun nombreEnUso(nombre: String, excepto: String?): Boolean {
        val buscado = comparable(nombre)
        return miembros.todos().any { it.retiradoEn == null && it.id != excepto && comparable(it.nombre.texto) == buscado }
    }
}
