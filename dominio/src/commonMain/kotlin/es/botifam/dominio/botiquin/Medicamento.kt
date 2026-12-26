package es.botifam.dominio.botiquin

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Validacion
import es.botifam.dominio.comun.comparable
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.daysUntil

/** Producto del botiquín del grupo (F003). */
data class Medicamento(
    val id: String,
    val grupoId: String,
    val datos: DatosMedicamento,
    val retiradoEn: Instant? = null,
) {
    /** Nombre seguido de la concentración, si no la incluye ya (D-109). */
    val nombreCompleto: String
        get() = datos.concentracion
            ?.takeUnless { comparable(datos.nombre).contains(comparable(it)) }
            ?.let { "${datos.nombre} $it" }
            ?: datos.nombre

    /** Clave para BR-010a: nombre y concentración, sin mayúsculas ni acentos (D-137). */
    val clave: String
        get() = listOf(datos.nombre, datos.concentracion.orEmpty()).joinToString("|") { comparable(it) }
}

/** Datos editables de un medicamento, ya validados. */
data class DatosMedicamento(
    val nombre: String,
    val unidad: String,
    val concentracion: String? = null,
    /** Ya no se pide ni se muestra (D-137); se conservan los valores guardados antes. */
    val presentacion: String? = null,
    val observaciones: String? = null,
    val umbral: Cantidad? = null,
) {
    companion object {
        const val MAX_NOMBRE = 60
        const val MAX_UNIDAD = 20
        const val MAX_CORTO = 40
        const val MAX_OBSERVACIONES = 500

        /** Errores por campo; vacío si todo es válido. */
        data class Errores(
            val nombre: ErrorValidacion? = null,
            val unidad: ErrorValidacion? = null,
            val concentracion: ErrorValidacion? = null,
            val presentacion: ErrorValidacion? = null,
            val observaciones: ErrorValidacion? = null,
            val umbral: ErrorValidacion? = null,
        ) {
            val hayAlguno get() = listOf(nombre, unidad, concentracion, presentacion, observaciones, umbral).any { it != null }
        }

        fun crear(
            nombre: String,
            unidad: String,
            concentracion: String,
            presentacion: String,
            observaciones: String,
            umbral: String,
        ): Pair<DatosMedicamento?, Errores> {
            val umbralLeido = umbral.trim().takeIf { it.isNotEmpty() }?.let { Cantidad.leer(it) }
            val errores = Errores(
                nombre = obligatorio(nombre, MAX_NOMBRE, ErrorValidacion.NombreVacio),
                unidad = obligatorio(unidad, MAX_UNIDAD, ErrorValidacion.UnidadVacia) ?: sinNumero(unidad),
                concentracion = largo(concentracion, MAX_CORTO),
                presentacion = largo(presentacion, MAX_CORTO),
                observaciones = largo(observaciones, MAX_OBSERVACIONES),
                umbral = (umbralLeido as? Validacion.Invalido)?.error,
            )
            if (errores.hayAlguno) return null to errores
            return DatosMedicamento(
                nombre = nombre.trim(),
                unidad = unidad.trim(),
                concentracion = concentracion.trim().ifEmpty { null },
                presentacion = presentacion.trim().ifEmpty { null },
                observaciones = observaciones.trim().ifEmpty { null },
                umbral = (umbralLeido as? Validacion.Valido)?.valor,
            ) to errores
        }

        /** La unidad se escribe sin cantidad: «pastilla», no «1 pastilla» (D-138). */
        private fun sinNumero(unidad: String) =
            if (unidad.trim().firstOrNull()?.let { it.isDigit() || it in "½¼¾⅓⅔" } == true) ErrorValidacion.UnidadConNumero else null

        private fun obligatorio(texto: String, max: Int, vacio: ErrorValidacion) = when {
            texto.isBlank() -> vacio
            else -> largo(texto, max)
        }

        private fun largo(texto: String, max: Int) =
            if (texto.trim().length > max) ErrorValidacion.TextoDemasiadoLargo else null
    }
}

/** Unidad de inventario de un medicamento (F003, F008). */
data class Envase(
    val id: String,
    val medicamentoId: String,
    val cantidad: Cantidad,
    /** Mes y año de caducidad; obligatoria si hay existencias (BR-014, D-072). */
    val caducidad: YearMonth?,
    /** Instante de alta: desempate FEFO (BR-055, D-102). */
    val altaEn: Instant,
    /** Último ajuste manual de la cantidad (ADR-007, D-037). */
    val ajustadoEn: Instant? = null,
    val retiradoEn: Instant? = null,
) {
    /** Caducado al terminar el mes de caducidad (BR-014a). */
    fun caducado(hoy: LocalDate): Boolean = caducidad != null && hoy > ultimoDia(caducidad)

    /** Próximo a caducar: faltan los días de antelación o menos, sin haber caducado (F008, D-067). */
    fun caducaPronto(hoy: LocalDate, antelacionDias: Int): Boolean =
        caducidad != null && !caducado(hoy) && hoy.daysUntil(ultimoDia(caducidad)) <= antelacionDias

    companion object {
        fun validarCantidadYCaducidad(cantidad: String, caducidad: YearMonth?): Pair<Cantidad?, ErrorValidacion?> =
            when (val c = Cantidad.leer(cantidad)) {
                is Validacion.Invalido -> null to c.error
                is Validacion.Valido ->
                    if (c.valor.milesimas > 0 && caducidad == null) null to ErrorValidacion.CaducidadObligatoria
                    else c.valor to null
            }
    }
}

/** Último día del mes indicado. */
fun ultimoDia(mes: YearMonth): LocalDate = mes.lastDay
