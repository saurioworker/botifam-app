package es.botifam.dominio.botiquin

import kotlinx.datetime.LocalDate

/** Avisos de un medicamento (F008, BR-063..066a). No se descartan: duran mientras dure su causa (D-068). */
sealed interface AvisoBotiquin {
    /** Utilizables por debajo o igual al umbral (BR-063). */
    data class StockBajo(val utilizables: Cantidad, val umbral: Cantidad) : AvisoBotiquin
    /** Un envase con unidades caduca dentro de la antelación del grupo (BR-064). */
    data class CaducaPronto(val envase: Envase) : AvisoBotiquin
    /** Un envase caducado conserva unidades (BR-065). */
    data class Caducado(val envase: Envase) : AvisoBotiquin
}

/** Existencias y avisos de un medicamento a una fecha (F008). Solo cuentan los envases no retirados. */
data class Existencias(
    val fisicas: Cantidad,
    val utilizables: Cantidad,
    /** Envases no retirados por caducidad ascendente y, a igualdad, por fecha de alta (FEFO, BR-055). */
    val envases: List<Envase>,
    val avisos: List<AvisoBotiquin>,
) {
    /** Marca de la lista: sin existencias utilizables (D-071). */
    val sinExistencias get() = utilizables.milesimas == 0L

    companion object {
        fun calcular(medicamento: Medicamento, envases: List<Envase>, hoy: LocalDate, antelacionDias: Int): Existencias {
            val vigentes = envases
                .filter { it.medicamentoId == medicamento.id && it.retiradoEn == null }
                .sortedWith(compareBy<Envase, LocalDate?>(nullsLast()) { e -> e.caducidad?.let { ultimoDia(it) } }.thenBy { it.altaEn })
            val fisicas = vigentes.fold(Cantidad.CERO) { a, e -> a + e.cantidad }
            val utilizables = vigentes.filterNot { it.caducado(hoy) }.fold(Cantidad.CERO) { a, e -> a + e.cantidad }
            val conUnidades = vigentes.filter { it.cantidad.milesimas > 0 }
            val avisos = buildList {
                medicamento.datos.umbral?.let { if (utilizables <= it) add(AvisoBotiquin.StockBajo(utilizables, it)) }
                conUnidades.filter { it.caducado(hoy) }.forEach { add(AvisoBotiquin.Caducado(it)) }
                conUnidades.filter { it.caducaPronto(hoy, antelacionDias) }.forEach { add(AvisoBotiquin.CaducaPronto(it)) }
            }
            return Existencias(fisicas, utilizables, vigentes, avisos)
        }
    }
}
