package es.botifam.dominio.grupo

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Nombre
import es.botifam.dominio.comun.Validacion
import kotlinx.datetime.LocalTime

/** Raíz organizativa de la instalación (domain-model, BR-001). */
data class Grupo(
    val id: String,
    val nombre: Nombre,
    val escalado: Escalado = Escalado.POR_DEFECTO,
    val antelacionCaducidad: AntelacionCaducidad = AntelacionCaducidad.POR_DEFECTO,
)

/**
 * Franja de alarma en hora local (BR-095), de cada miembro (D-146). Desactivada por defecto (D-044); cuando nunca se ha
 * activado conserva las horas propuestas, 23:00–07:00 (D-105).
 */
@ConsistentCopyVisibility
data class FranjaAlarma private constructor(
    val activa: Boolean,
    val inicio: LocalTime,
    val fin: LocalTime,
) {
    /** Dentro si es igual o posterior al inicio y anterior al fin; cruza la medianoche si inicio > fin. */
    fun contiene(hora: LocalTime): Boolean =
        if (inicio < fin) hora >= inicio && hora < fin else hora >= inicio || hora < fin

    companion object {
        val PROPUESTA = FranjaAlarma(activa = false, inicio = LocalTime(23, 0), fin = LocalTime(7, 0))

        fun crear(activa: Boolean, inicio: LocalTime, fin: LocalTime): Validacion<FranjaAlarma> =
            if (inicio == fin) Validacion.Invalido(ErrorValidacion.FranjaSinDuracion)
            else Validacion.Valido(FranjaAlarma(activa, inicio, fin))
    }
}

/** Escalado a alarma: desactivado por defecto, 15 minutos, entre 5 y 60 (D-047, D-081). */
@ConsistentCopyVisibility
data class Escalado private constructor(val activo: Boolean, val minutos: Int) {
    companion object {
        val LIMITES = 5..60
        val POR_DEFECTO = Escalado(activo = false, minutos = 15)

        fun crear(activo: Boolean, minutos: Int): Validacion<Escalado> =
            if (minutos !in LIMITES) Validacion.Invalido(ErrorValidacion.EscaladoFueraDeLimites)
            else Validacion.Valido(Escalado(activo, minutos))
    }
}

/** Antelación del aviso de próxima caducidad: 30 días por defecto, entre 1 y 180 (D-067, D-105). */
@ConsistentCopyVisibility
data class AntelacionCaducidad private constructor(val dias: Int) {
    companion object {
        val LIMITES = 1..180
        val POR_DEFECTO = AntelacionCaducidad(30)

        fun crear(dias: Int): Validacion<AntelacionCaducidad> =
            if (dias !in LIMITES) Validacion.Invalido(ErrorValidacion.AntelacionFueraDeLimites)
            else Validacion.Valido(AntelacionCaducidad(dias))
    }
}
