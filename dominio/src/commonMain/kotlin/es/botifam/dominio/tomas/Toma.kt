package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import kotlin.time.Instant

enum class EstadoToma { Pendiente, Realizada, Omitida }

/**
 * Ocurrencia concreta de un tratamiento (domain-model). Guarda una copia de la dosis y la unidad al
 * generarse, para conservar sus datos aunque la pauta cambie (ADR-002, regla 2).
 */
data class Toma(
    val id: String,
    val tratamientoId: String,
    val previsto: Instant,
    val dosis: Cantidad,
    val unidad: String,
    val estado: EstadoToma = EstadoToma.Pendiente,
    val horaReal: Instant? = null,
    /** Al confirmarla se indicaron las existencias restantes (BR-056, D-111). */
    val stockIndicado: Boolean = false,
    /** Apunte opcional del usuario, p. ej. la temperatura antes de la toma (D-128). Sin efecto en la app. */
    val apunte: String? = null,
    /**
     * Hora de la pauta en la zona actual de una toma con horario fijo, días de la semana, ciclo o calendario,
     * si no coincide con su hora prevista. La ponen posponer (D-160, BR-046b) y un cambio de zona, que la
     * lleva al instante de su horario en la nueva zona en las tomas que conservan su instante (D-231), también si
     * en la zona anterior se desplazó por el adelanto estacional (D-235). Es su marca
     * interna: la ventana no vuelve a generar la toma en esa hora, no cuenta como omitida ni como resuelta y no
     * se muestra. Si se vuelve a posponer, no cambia. Es nula si coincide con `previsto` o si es de intervalo,
     * donde no hay marca.
     */
    val previstoPauta: Instant? = null,
) {
    /**
     * Hora que le da la pauta en la zona actual: la original si se pospuso o la que dejó un cambio de zona (el
     * instante de su horario en la nueva zona, D-235); si no, la prevista (BR-046a, D-160, D-231).
     */
    val horaPauta: Instant get() = previstoPauta ?: previsto

    companion object {
        /** Longitud máxima del apunte (D-128). */
        const val APUNTE_MAX = 200

        /** Apunte normalizado: sin espacios sobrantes y nulo si queda vacío. */
        fun normalizarApunte(texto: String?): String? = texto?.trim()?.ifEmpty { null }
    }

    /** Pendiente cuya hora prevista ya pasó (F006): sigue pendiente, no se omite (BR-046). */
    fun atrasada(ahora: Instant) = estado == EstadoToma.Pendiente && previsto < ahora

    /** Instante desde el que se calcula la siguiente de un intervalo (BR-038, D-030). */
    val anclaIntervalo: Instant?
        get() = when (estado) {
            EstadoToma.Realizada -> horaReal
            EstadoToma.Omitida -> previsto
            EstadoToma.Pendiente -> null
        }
}

/**
 * Unidades descontadas a un envase por una toma realizada (ADR-007). `registradoEn` permite saber si el
 * envase se ajustó a mano después (D-037).
 */
data class Consumo(val tomaId: String, val envaseId: String, val cantidad: Cantidad, val registradoEn: Instant)
