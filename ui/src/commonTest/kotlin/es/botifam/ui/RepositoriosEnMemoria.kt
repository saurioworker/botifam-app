package es.botifam.ui

import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquin
import es.botifam.dominio.botiquin.TratamientosDeMedicamentos
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.AjustesGrupo
import es.botifam.dominio.grupo.Grupo
import es.botifam.dominio.grupo.RepositorioGrupo
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.miembros.Miembro
import es.botifam.dominio.miembros.RepositorioMiembros
import es.botifam.dominio.miembros.TratamientoActivo
import es.botifam.dominio.miembros.TratamientosDeMiembros
import es.botifam.dominio.tomas.Consumo
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tomas.RepositorioTomas
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.PautaProgramada
import es.botifam.dominio.tratamientos.RepositorioTratamientos
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.LocalDate

/**
 * Repositorios en memoria para probar los ViewModel de `ui` con el dominio real (ADR-006). Los de
 * `dominio/src/commonTest` no son visibles desde `ui`. Reloj y zona fijos los pone cada test (ADR-005).
 */
class RepositoriosEnMemoria(val reloj: Reloj) {
    private var n = 0
    val ids = { "id${++n}" }

    val grupoActual = MutableStateFlow<Grupo?>(null)
    val miembrosActuales = MutableStateFlow<List<Miembro>>(emptyList())
    val medicamentosActuales = MutableStateFlow<List<Medicamento>>(emptyList())
    val envasesActuales = MutableStateFlow<List<Envase>>(emptyList())
    val tratamientosActuales = MutableStateFlow<List<Tratamiento>>(emptyList())
    val tomasActuales = MutableStateFlow<List<Toma>>(emptyList())
    val consumosActuales = MutableStateFlow<List<Consumo>>(emptyList())
    private val marcas = MutableStateFlow<List<Pair<String, Instant>>>(emptyList())

    val grupo = object : RepositorioGrupo {
        override suspend fun obtener() = grupoActual.value
        override fun observar() = grupoActual
        override suspend fun crearConPrimerMiembro(grupo: Grupo, miembro: Miembro) {
            grupoActual.value = grupo
            miembrosActuales.value += miembro
        }
        override suspend fun actualizar(grupo: Grupo) { grupoActual.value = grupo }
    }

    val miembros = object : RepositorioMiembros {
        override fun observar() = miembrosActuales
        override suspend fun todos() = miembrosActuales.value
        override suspend fun insertar(miembro: Miembro) { miembrosActuales.value += miembro }
        override suspend fun actualizar(miembro: Miembro) {
            miembrosActuales.value = miembrosActuales.value.map { if (it.id == miembro.id) miembro else it }
        }
        override suspend fun retirar(id: String, en: Instant, hoy: LocalDate) {}
    }

    private fun guardarEnvases(envases: List<Envase>) {
        val porId = envases.associateBy { it.id }
        envasesActuales.value = envasesActuales.value.map { porId[it.id] ?: it } +
            envases.filter { e -> envasesActuales.value.none { it.id == e.id } }
    }

    val botiquin = object : RepositorioBotiquin {
        override fun observarMedicamentos() = medicamentosActuales
        override fun observarEnvases() = envasesActuales
        override suspend fun medicamentos() = medicamentosActuales.value
        override suspend fun envasesDe(medicamentoId: String) = envasesActuales.value.filter { it.medicamentoId == medicamentoId }
        override suspend fun insertarMedicamento(medicamento: Medicamento) { medicamentosActuales.value += medicamento }
        override suspend fun actualizarMedicamento(medicamento: Medicamento) {}
        override suspend fun retirarMedicamento(id: String, en: Instant, hoy: LocalDate) {}
        override suspend fun reactivarMedicamento(id: String) {}
        override suspend fun borrarMedicamento(id: String) {}
        override suspend fun insertarEnvase(envase: Envase) = guardarEnvases(listOf(envase))
        override suspend fun actualizarEnvase(envase: Envase) = guardarEnvases(listOf(envase))
    }

    private fun cambiarTratamiento(id: String, f: (Tratamiento) -> Tratamiento) {
        tratamientosActuales.value = tratamientosActuales.value.map { if (it.id == id) f(it) else it }
    }

    val tratamientos = object : RepositorioTratamientos {
        override fun observar() = tratamientosActuales
        override suspend fun todos() = tratamientosActuales.value
        override suspend fun insertar(tratamiento: Tratamiento) { tratamientosActuales.value += tratamiento }
        override suspend fun actualizarDescriptivos(id: String, motivo: String?, observaciones: String?, conAlarma: Boolean) =
            cambiarTratamiento(id) { it.copy(motivo = motivo, observaciones = observaciones, conAlarma = conAlarma) }
        override suspend fun cambiarFin(id: String, fin: LocalDate?, borrarDesde: Instant?) = cambiarTratamiento(id) { it.copy(fin = fin) }

        /** Como el repositorio real: las pendientes desde `desde` se borran y las atrasadas se omiten si se pide. */
        override suspend fun cambiarPauta(id: String, pauta: Pauta, desde: Instant, omitirAtrasadas: Boolean) {
            cambiarTratamiento(id) { it.copy(pauta = pauta, programada = null) }
            tomasActuales.value = tomasActuales.value.mapNotNull { t ->
                when {
                    t.tratamientoId != id || t.estado != EstadoToma.Pendiente -> t
                    t.previsto >= desde -> null
                    omitirAtrasadas -> t.copy(estado = EstadoToma.Omitida)
                    else -> t
                }
            }
        }
        override suspend fun programarPauta(id: String, programada: PautaProgramada) = cambiarTratamiento(id) { it.copy(programada = programada) }
        override suspend fun cancelarProgramada(id: String) = cambiarTratamiento(id) { it.copy(programada = null) }
        override suspend fun promoverProgramada(id: String) = cambiarTratamiento(id) { it.copy(pauta = it.programada!!.pauta, programada = null) }
        override suspend fun finalizar(id: String, en: Instant) = cambiarTratamiento(id) { it.copy(finalizadoEn = en) }
        /** Como el repositorio real (BR-027a): el tratamiento, sus tomas con sus consumos y sus marcas; nada si es «a demanda». */
        override suspend fun eliminar(id: String) {
            if (tratamientosActuales.value.none { it.id == id && !it.aDemanda }) return
            val suyas = tomasActuales.value.filter { it.tratamientoId == id }.map { it.id }.toSet()
            consumosActuales.value = consumosActuales.value.filterNot { it.tomaId in suyas }
            tomasActuales.value = tomasActuales.value.filterNot { it.id in suyas }
            marcas.value = marcas.value.filterNot { it.first == id }
            tratamientosActuales.value = tratamientosActuales.value.filterNot { it.id == id }
        }
        override suspend fun suspender(id: String, suspension: Suspension) = cambiarTratamiento(id) { it.copy(suspensiones = it.suspensiones + suspension) }
        override suspend fun cancelarSuspension(id: String, suspensionId: String) =
            cambiarTratamiento(id) { t -> t.copy(suspensiones = t.suspensiones.filterNot { it.id == suspensionId }) }
        override suspend fun reanudar(id: String, suspensionId: String, en: Instant, primeraToma: Instant?) =
            cambiarTratamiento(id) { t -> t.copy(suspensiones = t.suspensiones.map { if (it.id == suspensionId) it.copy(reanudadaEn = en, primeraToma = primeraToma) else it }) }
    }

    private fun guardarToma(toma: Toma) {
        tomasActuales.value = if (tomasActuales.value.any { it.id == toma.id }) {
            tomasActuales.value.map { if (it.id == toma.id) toma else it }
        } else {
            tomasActuales.value + toma
        }
    }

    val tomas = object : RepositorioTomas {
        override fun observar() = tomasActuales
        override suspend fun todas() = tomasActuales.value
        override suspend fun insertarSiFaltan(tomas: List<Toma>) {
            tomas.forEach { nueva ->
                if (tomasActuales.value.none { it.tratamientoId == nueva.tratamientoId && it.horaPauta == nueva.previsto }) guardarToma(nueva)
            }
        }
        override suspend fun resolver(toma: Toma, consumos: List<Consumo>, envases: List<Envase>, siguiente: Toma?) {
            guardarToma(toma)
            consumosActuales.value += consumos
            guardarEnvases(envases)
            siguiente?.let { guardarToma(it) }
        }
        override suspend fun cambiarPrevisto(tomaId: String, previsto: Instant, previstoPauta: Instant?) {
            tomasActuales.value = tomasActuales.value.map {
                if (it.id == tomaId && it.estado == EstadoToma.Pendiente) it.copy(previsto = previsto, previstoPauta = previstoPauta) else it
            }
        }
        override suspend fun moverPendientes(cambios: Map<String, Pair<Instant, Instant?>>) {
            // En bloque, como la transacción de la base de datos; falla si se rompe la unicidad (tratamiento, previsto).
            val resultado = tomasActuales.value.map { t ->
                val c = cambios[t.id]
                if (c != null && t.estado == EstadoToma.Pendiente) t.copy(previsto = c.first, previstoPauta = c.second) else t
            }
            check(resultado.groupBy { it.tratamientoId to it.previsto }.values.all { it.size == 1 }) {
                "UNIQUE (tratamiento_id, previsto)"
            }
            tomasActuales.value = resultado
        }
        override suspend fun consumosDe(tomaId: String) = consumosActuales.value.filter { it.tomaId == tomaId }
        override suspend fun cambiarApunte(tomaId: String, apunte: String?) {
            tomasActuales.value = tomasActuales.value.map { if (it.id == tomaId) it.copy(apunte = apunte) else it }
        }
        override suspend fun borrarPendientes(ids: List<String>) {
            tomasActuales.value = tomasActuales.value.filterNot { it.id in ids && it.estado == EstadoToma.Pendiente }
        }
        override suspend fun eliminar(ids: List<String>, marcar: Set<String>) {
            marcas.value += tomasActuales.value.filter { it.id in marcar }.map { it.tratamientoId to it.horaPauta }
            tomasActuales.value = tomasActuales.value.filterNot { it.id in ids }
            consumosActuales.value = consumosActuales.value.filterNot { it.tomaId in ids }
        }
        override suspend fun cambiarHorasPauta(cambios: Map<String, Instant?>) {
            tomasActuales.value = tomasActuales.value.map { if (it.id in cambios) it.copy(previstoPauta = cambios[it.id]) else it }
        }
        override suspend fun moverMarcas(cambios: Map<Pair<String, Instant>, Instant>) {
            val restantes = marcas.value.filterNot { it in cambios.keys }
            marcas.value = (restantes + cambios.map { (de, a) -> de.first to a }).distinct()
        }
        override suspend fun quitarMarcas(marcas: Collection<Pair<String, Instant>>) {
            val quitar = marcas.toSet()
            this@RepositoriosEnMemoria.marcas.value = this@RepositoriosEnMemoria.marcas.value.filterNot { it in quitar }
        }
        override suspend fun marcasEliminadas() = marcas.value
        override suspend fun revertir(toma: Toma, envases: List<Envase>, borrarSiguiente: String?) {
            guardarToma(toma)
            consumosActuales.value = consumosActuales.value.filterNot { it.tomaId == toma.id }
            guardarEnvases(envases)
            tomasActuales.value = tomasActuales.value.filterNot { it.id == borrarSiguiente }
        }
    }

    /** Sin tratamientos activos que listar: los ViewModel probados no los usan. */
    private val vinculados = object : TratamientosDeMiembros, TratamientosDeMedicamentos {
        override fun observarActivos() = flowOf(emptyMap<String, List<TratamientoActivo>>())
        override suspend fun activosDe(miembroId: String) = emptyList<TratamientoActivo>()
        override fun observarActivosPorMedicamento() = flowOf(emptyMap<String, List<TratamientoActivo>>())
        override suspend fun activosDelMedicamento(medicamentoId: String) = emptyList<TratamientoActivo>()
        override suspend fun loUsaAlgunTratamiento(medicamentoId: String) = false
    }

    val gestionTomas = GestionTomas(tomas, tratamientos, botiquin, ids, reloj)
    val gestionTratamientos = GestionTratamientos(tratamientos, miembros, botiquin, ids, reloj)
    val gestionMiembros = GestionMiembros(miembros, grupo, vinculados, ids, reloj)
    val gestionBotiquin = GestionBotiquin(botiquin, grupo, vinculados, ids, reloj)
    val ajustes = AjustesGrupo(grupo)
}
