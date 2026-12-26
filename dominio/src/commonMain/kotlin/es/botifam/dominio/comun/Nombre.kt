package es.botifam.dominio.comun

import kotlin.jvm.JvmInline

/**
 * Nombre del grupo o de un miembro: sin espacios exteriores, no vacío y de 40 caracteres
 * como máximo (D-080, D-105).
 */
@JvmInline
value class Nombre private constructor(val texto: String) {
    override fun toString(): String = texto

    companion object {
        const val LONGITUD_MAXIMA = 40

        fun crear(texto: String): Validacion<Nombre> {
            val limpio = texto.trim()
            return when {
                limpio.isEmpty() -> Validacion.Invalido(ErrorValidacion.NombreVacio)
                limpio.length > LONGITUD_MAXIMA -> Validacion.Invalido(ErrorValidacion.NombreDemasiadoLargo)
                else -> Validacion.Valido(Nombre(limpio))
            }
        }
    }
}
