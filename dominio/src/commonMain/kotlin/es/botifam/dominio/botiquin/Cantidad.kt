package es.botifam.dominio.botiquin

import es.botifam.dominio.comun.ErrorValidacion
import es.botifam.dominio.comun.Validacion
import kotlin.jvm.JvmInline

/**
 * Cantidad de un envase, una dosis o un umbral, en milésimas de unidad para que la aritmética sea
 * exacta con fracciones (ADR-007). Se escribe con coma decimal y hasta tres decimales (D-109).
 */
@JvmInline
value class Cantidad(val milesimas: Long) : Comparable<Cantidad> {
    operator fun plus(otra: Cantidad) = Cantidad(milesimas + otra.milesimas)
    override fun compareTo(other: Cantidad) = milesimas.compareTo(other.milesimas)

    /** «1/2», «1 1/2», «3/4» si es un número de medios o cuartos; si no, [texto] (D-110). */
    fun textoFraccion(): String {
        val enteros = milesimas / 1000
        val fraccion = when (milesimas % 1000) {
            250L -> "1/4"
            500L -> "1/2"
            750L -> "3/4"
            else -> return texto()
        }
        return if (enteros == 0L) fraccion else "$enteros $fraccion"
    }

    /** «2,5», «10», «0,125» (en inglés, «2.5»; D-131). Sin ceros sobrantes. */
    fun texto(): String {
        val enteros = milesimas / 1000
        val resto = (milesimas % 1000).toString().padStart(3, '0').trimEnd('0')
        return if (resto.isEmpty()) "$enteros" else "$enteros${es.botifam.dominio.comun.Formato.separadorDecimal}$resto"
    }

    /** Si es exactamente una unidad, para el singular de la unidad. */
    val esUna get() = milesimas == 1000L

    companion object {
        val CERO = Cantidad(0)

        fun de(unidades: Int) = Cantidad(unidades * 1000L)

        private val FRACCIONES = mapOf("1/2" to 500L, "1/4" to 250L, "3/4" to 750L, "2/4" to 500L, "½" to 500L, "¼" to 250L, "¾" to 750L)

        /**
         * Admite coma o punto y fracciones de medios y cuartos («1/2», «1 1/2», «¾») (D-110); rechaza
         * negativos y más de tres decimales.
         */
        fun leer(texto: String): Validacion<Cantidad> {
            val limpio = texto.trim().replace(Regex("\\s+"), " ")
            leerFraccion(limpio)?.let { return Validacion.Valido(it) }
            if (limpio.contains('/')) return Validacion.Invalido(ErrorValidacion.CantidadInvalida)
            val t = limpio.replace('.', ',')
            if (t.startsWith("-")) return Validacion.Invalido(ErrorValidacion.CantidadNegativa)
            val partes = t.split(',')
            if (t.isEmpty() || partes.size > 2 || partes.any { p -> p.any { !it.isDigit() } } || partes[0].isEmpty()) {
                return Validacion.Invalido(ErrorValidacion.CantidadInvalida)
            }
            val decimales = partes.getOrElse(1) { "" }
            if (decimales.length > 3) return Validacion.Invalido(ErrorValidacion.DemasiadosDecimales)
            val enteros = partes[0].toLongOrNull()?.takeIf { it < 1_000_000_000 }
                ?: return Validacion.Invalido(ErrorValidacion.CantidadInvalida)
            return Validacion.Valido(Cantidad(enteros * 1000 + decimales.padEnd(3, '0').toLong()))
        }

        private fun leerFraccion(t: String): Cantidad? {
            val partes = t.split(' ')
            return when {
                partes.size == 1 -> FRACCIONES[partes[0]]?.let { Cantidad(it) }
                    ?: partes[0].takeIf { it.length > 1 && it.last() in "½¼¾" }?.let { p ->
                        val n = p.dropLast(1).toLongOrNull() ?: return null
                        Cantidad(n * 1000 + FRACCIONES.getValue(p.last().toString()))
                    }
                partes.size == 2 -> {
                    val n = partes[0].toLongOrNull()?.takeIf { it < 1_000_000 } ?: return null
                    val f = FRACCIONES[partes[1]] ?: return null
                    Cantidad(n * 1000 + f)
                }
                else -> null
            }
        }
    }
}
