package es.botifam.dominio.avisos

import es.botifam.dominio.tomas.Aplazamiento
import es.botifam.dominio.tomas.EstadoToma
import es.botifam.dominio.tomas.OpcionesPosponer
import es.botifam.dominio.tomas.Toma
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/**
 * Toma listada en una alarma: su id y la hora prevista con que se listó. Si la hora prevista actual
 * es otra, la toma se pospuso (D-178(6)).
 */
data class TomaEnAlarma(val tomaId: String, val previsto: Instant)

/** Estado de una toma en la pantalla de alarma (D-178(3), UX-08). */
sealed interface EstadoEnAlarma {
    /** Pendiente con su hora listada; `puedePosponerse` = `Aplazamiento.opciones(...)` es `Posible` (D-178(9), (13)). */
    data class Pendiente(val puedePosponerse: Boolean) : EstadoEnAlarma

    /** Realizada, con su hora real. */
    data class Realizada(val horaReal: Instant) : EstadoEnAlarma

    data object Omitida : EstadoEnAlarma

    /** Pendiente con otra hora prevista: `nuevaHora` es la actual (D-160, D-178(6)). */
    data class Pospuesta(val nuevaHora: Instant) : EstadoEnAlarma
}

/** Toma guardada de una tarjeta, con su estado. */
data class EstadoTomaAlarma(val toma: Toma, val estado: EstadoEnAlarma)

/**
 * Resultado de revisar una notificación de alarma visible (D-178(1), (6)–(8), ADR-004).
 * @property pendientes las listadas que siguen en la alarma, en su orden; vacía si hay que retirarla.
 * @property silenciar alguna listada salió por resolverse, posponerse o eliminarse (no por vencer).
 */
data class RevisionAlarma(val pendientes: List<TomaEnAlarma>, val silenciar: Boolean)

/**
 * Tarjeta de la pantalla de alarma: la toma con la hora con que se listó y el instante de la alarma a la que
 * pertenece ahora (D-234(1), (8), (11)). Si una toma pospuesta vuelve a sonar, pasa a la alarma nueva.
 */
data class TomaEnPantalla(val toma: TomaEnAlarma, val alarma: Instant)

/**
 * Resultado de añadir una alarma a la pantalla (D-234(4), (8)).
 * @property mostradas la lista nueva, en orden de llegada.
 * @property nuevas ids de las tomas añadidas al final, en el orden de `pendientes`.
 * @property vueltas ids de las tomas que ya tenían tarjeta y vuelven a sonar en su sitio, con la hora y la alarma nuevas.
 */
data class AlarmaAnadida(val mostradas: List<TomaEnPantalla>, val nuevas: List<String>, val vueltas: List<String>)

/** Reglas de la alarma de toma ya publicada (BR-096, BR-097, D-178). Funciones puras. */
object AlarmaDeToma {
    /**
     * Tarjetas con que se abre la pantalla (D-178(8)): las de `listadas` cuya toma existe, está pendiente y
     * conserva la hora listada, en su orden. Incluye las ya vencidas.
     */
    fun alAbrir(listadas: List<TomaEnAlarma>, tomas: List<Toma>): List<TomaEnAlarma> {
        val toma = tomas.associateBy { it.id }
        return listadas.filter { l -> toma[l.tomaId]?.let { it.estado == EstadoToma.Pendiente && it.previsto == l.previsto } == true }
    }

    /**
     * Estado actual de cada tarjeta, en el orden de `mostradas`; las tomas que ya no existen no aparecen
     * (D-178(8)). Se comprueba en este orden: realizada → `Realizada(horaReal)`; omitida → `Omitida`;
     * pendiente con otra hora prevista → `Pospuesta(previsto)`; pendiente con la hora listada →
     * `Pendiente(Aplazamiento.opciones(toma, tratamiento, delTratamiento, ahora, zona) is Posible)`, falso
     * si el tratamiento no existe.
     */
    fun estados(
        mostradas: List<TomaEnAlarma>,
        tomas: List<Toma>,
        tratamientos: List<Tratamiento>,
        ahora: Instant,
        zona: TimeZone,
    ): List<EstadoTomaAlarma> {
        val toma = tomas.associateBy { it.id }
        val tratamiento = tratamientos.associateBy { it.id }
        val delTratamiento = tomas.groupBy { it.tratamientoId }
        return mostradas.mapNotNull { m ->
            val t = toma[m.tomaId] ?: return@mapNotNull null
            val estado = when {
                t.estado == EstadoToma.Realizada -> EstadoEnAlarma.Realizada(t.horaReal ?: t.previsto)
                t.estado == EstadoToma.Omitida -> EstadoEnAlarma.Omitida
                t.previsto != m.previsto -> EstadoEnAlarma.Pospuesta(t.previsto)
                else -> EstadoEnAlarma.Pendiente(
                    tratamiento[t.tratamientoId]?.let { tr ->
                        Aplazamiento.opciones(t, tr, delTratamiento[tr.id].orEmpty(), ahora, zona) is OpcionesPosponer.Posible
                    } ?: false,
                )
            }
            EstadoTomaAlarma(t, estado)
        }
    }

    /**
     * Qué sigue en la notificación de alarma (D-178(6)–(8), BR-096). Una listada sigue si existe, está
     * pendiente, conserva la hora listada y `ahora < PlanAvisos.vencimiento(...)`. `silenciar` es cierto si
     * alguna listada no existe (o no existe su tratamiento), o, sin haber vencido, está resuelta o tiene otra hora
     * prevista. Una que ha vencido (con la hora con que se listó) sale sin silenciar, aunque además esté resuelta
     * o pospuesta (respuesta 6A del plan). Pasar la medianoche, suspender, finalizar o cambiar la pauta no
     * la sacan ni silencian.
     */
    fun revisar(
        listadas: List<TomaEnAlarma>,
        tomas: List<Toma>,
        tratamientos: List<Tratamiento>,
        ahora: Instant,
        zona: TimeZone,
    ): RevisionAlarma {
        val toma = tomas.associateBy { it.id }
        val tratamiento = tratamientos.associateBy { it.id }
        val delTratamiento = tomas.groupBy { it.tratamientoId }
        var silenciar = false
        val pendientes = listadas.filter { l ->
            val t = toma[l.tomaId]
            val tr = t?.let { tratamiento[it.tratamientoId] }
            if (t == null || tr == null) {
                // Eliminada (o sin tratamiento): no tiene vencimiento calculable; sale y silencia (D-178(8)).
                silenciar = true
                return@filter false
            }
            // Vencida tal como se listó: sale sin silenciar aunque después se haya resuelto o pospuesto
            // (D-178(7); respuesta 6A del plan).
            if (ahora >= PlanAvisos.vencimiento(t.copy(previsto = l.previsto), tr, delTratamiento[tr.id].orEmpty(), zona)) {
                return@filter false
            }
            if (t.estado != EstadoToma.Pendiente || t.previsto != l.previsto) {
                // Resuelta o pospuesta: sale y silencia (D-178(6), (8)).
                silenciar = true
                return@filter false
            }
            true
        }
        return RevisionAlarma(pendientes, silenciar)
    }

    /** «Cerrar» en lugar de «Silenciar» (D-178(3), (6)): silenciada, o ninguna tarjeta `Pendiente`. */
    fun puedeCerrar(silenciada: Boolean, estados: List<EstadoEnAlarma>): Boolean =
        silenciada || estados.none { it is EstadoEnAlarma.Pendiente }

    /**
     * Añade a `mostradas` las `pendientes` de la alarma de `alarma` (ya filtradas con [alAbrir], D-234(9)). Una toma
     * sin tarjeta se añade al final. Una toma con tarjeta y otra hora listada se sustituye en su sitio por
     * `TomaEnPantalla(pendiente, alarma)` (D-234(8)). Una con la misma hora listada no cambia. No quita ninguna tarjeta.
     */
    fun anadir(mostradas: List<TomaEnPantalla>, alarma: Instant, pendientes: List<TomaEnAlarma>): AlarmaAnadida {
        val lista = mostradas.toMutableList()
        val nuevas = mutableListOf<String>()
        val vueltas = mutableListOf<String>()
        for (p in pendientes) {
            val i = lista.indexOfFirst { it.toma.tomaId == p.tomaId }
            when {
                i < 0 -> {
                    lista += TomaEnPantalla(p, alarma)
                    nuevas += p.tomaId
                }
                lista[i].toma.previsto != p.previsto -> {
                    lista[i] = TomaEnPantalla(p, alarma)
                    vueltas += p.tomaId
                }
            }
        }
        return AlarmaAnadida(lista, nuevas, vueltas)
    }

    /** Rótulo «Silenciada» con varias alarmas (D-234(11)): `alarmas` no está vacía y todas están en `silenciadas`. */
    fun silenciadaEnPantalla(alarmas: Collection<Instant>, silenciadas: Set<Instant>): Boolean =
        alarmas.isNotEmpty() && alarmas.all { it in silenciadas }

    /**
     * «Cerrar» con varias alarmas (D-234(11), D-178(3), (6)): agrupadas por alarma, cada una está en `silenciadas`
     * o no tiene ninguna tarjeta `Pendiente`. Con una sola alarma equivale a [puedeCerrar].
     * @param tarjetas instante de la alarma y estado de cada tarjeta presente.
     */
    fun puedeCerrarPantalla(tarjetas: List<Pair<Instant, EstadoEnAlarma>>, silenciadas: Set<Instant>): Boolean =
        tarjetas.groupBy({ it.first }, { it.second }).all { (alarma, estados) -> puedeCerrar(alarma in silenciadas, estados) }
}
