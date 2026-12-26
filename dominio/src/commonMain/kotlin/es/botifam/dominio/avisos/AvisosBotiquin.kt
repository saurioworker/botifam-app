package es.botifam.dominio.avisos

import es.botifam.dominio.botiquin.AvisoBotiquin
import es.botifam.dominio.botiquin.Envase
import es.botifam.dominio.botiquin.Existencias
import es.botifam.dominio.botiquin.Medicamento
import es.botifam.dominio.botiquin.RepositorioBotiquin
import es.botifam.dominio.comun.Reloj
import es.botifam.dominio.grupo.AntelacionCaducidad
import es.botifam.dominio.grupo.RepositorioGrupo
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

/** Un aviso del botiquín que puede notificarse, con su clave estable (D-089, BR-066b). */
data class AvisoNotificable(val clave: String, val medicamento: Medicamento, val aviso: AvisoBotiquin)

/** Marcas de los avisos del botiquín ya notificados; las guarda la base de datos (ADR-004). */
interface RepositorioMarcasAviso {
    suspend fun todas(): Set<String>

    suspend fun reemplazar(claves: Set<String>)
}

/**
 * Avisos de stock y caducidad notificados una vez, cuando aparecen (D-089, BR-066b, D-115):
 * - clave por medicamento (stock bajo) o por envase (caducidad próxima, envase caducado);
 * - con la app en primer plano no se notifica, pero se marca, porque el usuario ya lo ve;
 * - al desaparecer se borra la marca y se retira su notificación; si vuelve a aparecer, es nuevo.
 */
class GestionAvisosBotiquin(
    private val botiquin: RepositorioBotiquin,
    private val grupo: RepositorioGrupo,
    private val marcas: RepositorioMarcasAviso,
    private val reloj: Reloj,
) {
    data class Revision(val notificar: List<AvisoNotificable>, val retirar: Set<String>)

    suspend fun revisar(appVisible: Boolean): Revision {
        val hoy = reloj.ahora().toLocalDateTime(reloj.zona()).date
        val antelacion = (grupo.obtener()?.antelacionCaducidad ?: AntelacionCaducidad.POR_DEFECTO).dias
        val actuales = vigentes(botiquin.medicamentos(), botiquin.envasesDe(), hoy, antelacion)
        val anteriores = marcas.todas()
        val claves = actuales.map { it.clave }.toSet()
        marcas.reemplazar(claves)
        return Revision(
            notificar = if (appVisible) emptyList() else actuales.filter { it.clave !in anteriores },
            retirar = anteriores - claves,
        )
    }

    private suspend fun RepositorioBotiquin.envasesDe(): List<Envase> = medicamentos().flatMap { envasesDe(it.id) }

    companion object {
        /** Avisos vigentes de los medicamentos activos del botiquín (D-068). */
        fun vigentes(medicamentos: List<Medicamento>, envases: List<Envase>, hoy: LocalDate, antelacionDias: Int): List<AvisoNotificable> =
            medicamentos.filter { it.retiradoEn == null }.flatMap { m ->
                Existencias.calcular(m, envases, hoy, antelacionDias).avisos.map { a ->
                    val clave = when (a) {
                        is AvisoBotiquin.StockBajo -> "stock:${m.id}"
                        is AvisoBotiquin.CaducaPronto -> "pronto:${a.envase.id}"
                        is AvisoBotiquin.Caducado -> "caducado:${a.envase.id}"
                    }
                    AvisoNotificable(clave, m, a)
                }
            }
    }
}
