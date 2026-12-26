package es.botifam.dominio.tomas

import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.botiquin.Envase
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** Resultado de calcular el consumo de una toma realizada (F007, F008). */
data class PlanConsumo(
    /** Unidades descontadas a cada envase por el consumo automático (FEFO, BR-055). */
    val consumos: List<Pair<Envase, Cantidad>>,
    /** Envases con su cantidad nueva, incluido el ajuste por stock indicado (D-111). */
    val envases: List<Envase>,
    /** Utilizables tras la toma. */
    val quedan: Cantidad,
    /** No había existencias utilizables suficientes: se advierte sin bloquear (D-011, BR-059). */
    val insuficiente: Boolean,
)

object CalculoConsumo {
    /**
     * Consume la dosis de los envases utilizables por caducidad ascendente sin dejar negativos
     * (BR-055, BR-059). Si se indica `quedanIndicadas`, la diferencia con lo calculado se aplica en
     * orden FEFO y esos envases cuentan como ajustados a mano (BR-056, D-111). `utilizables` ya viene en
     * orden FEFO y sin retirados ni caducados.
     */
    fun planificar(dosis: Cantidad, utilizables: List<Envase>, quedanIndicadas: Cantidad?, ahora: Instant): PlanConsumo {
        var resto = dosis.milesimas
        val consumos = mutableListOf<Pair<Envase, Cantidad>>()
        val cantidades = utilizables.associate { it.id to it.cantidad.milesimas }.toMutableMap()
        for (e in utilizables) {
            if (resto <= 0) break
            val usa = minOf(resto, cantidades.getValue(e.id))
            if (usa > 0) {
                consumos += e to Cantidad(usa)
                cantidades[e.id] = cantidades.getValue(e.id) - usa
                resto -= usa
            }
        }
        val ajustados = mutableSetOf<String>()
        if (quedanIndicadas != null) {
            var diferencia = quedanIndicadas.milesimas - cantidades.values.sum()
            if (diferencia > 0 && utilizables.isNotEmpty()) {
                val primero = utilizables.first().id
                cantidades[primero] = cantidades.getValue(primero) + diferencia
                ajustados += primero
            } else {
                for (e in utilizables) {
                    if (diferencia >= 0) break
                    val quita = minOf(-diferencia, cantidades.getValue(e.id))
                    if (quita > 0) {
                        cantidades[e.id] = cantidades.getValue(e.id) - quita
                        ajustados += e.id
                        diferencia += quita
                    }
                }
            }
        }
        val nuevos = utilizables.mapNotNull { e ->
            val c = cantidades.getValue(e.id)
            when {
                e.id in ajustados -> e.copy(cantidad = Cantidad(c), ajustadoEn = ahora)
                c != e.cantidad.milesimas -> e.copy(cantidad = Cantidad(c))
                else -> null
            }
        }
        return PlanConsumo(consumos, nuevos, Cantidad(cantidades.values.sum()), insuficiente = resto > 0)
    }

    /** Envases utilizables en orden FEFO a una fecha (BR-055, BR-062). */
    fun utilizables(envases: List<Envase>, medicamentoId: String, hoy: LocalDate): List<Envase> =
        envases.filter { it.medicamentoId == medicamentoId && it.retiradoEn == null && !it.caducado(hoy) }
            .sortedWith(compareBy<Envase, LocalDate?>(nullsLast()) { e -> e.caducidad?.lastDay }.thenBy { it.altaEn })
}
