package es.botifam.ui.hoy

import es.botifam.ui.comun.esLetraGrande
import es.botifam.dominio.tomas.EstadoToma

/**
 * Reparto de Hoy en secciones (D-124, D-139): las pendientes atrasadas piden atención; las pendientes que
 * aún no han llegado son las próximas; las realizadas y omitidas, las ya registradas. Cada sección
 * conserva el orden por hora (BR-076). La vista de mañana es una sola lista, en `proximas`.
 */
internal data class SeccionesHoy(
    val atencion: List<HoyViewModel.Fila>,
    val proximas: List<HoyViewModel.Fila>,
    val registradas: List<HoyViewModel.Fila>,
)

internal fun seccionesHoy(filas: List<HoyViewModel.Fila>, esHoy: Boolean): SeccionesHoy {
    if (!esHoy) return SeccionesHoy(emptyList(), filas, emptyList())
    val pendientes = filas.filter { it.toma.estado == EstadoToma.Pendiente }
    return SeccionesHoy(
        atencion = pendientes.filter { it.atrasada },
        proximas = pendientes.filterNot { it.atrasada },
        registradas = filas.filter { it.toma.estado != EstadoToma.Pendiente },
    )
}

/** Recuento del resumen de las tomas ya registradas: realizadas y omitidas (y pendientes, si las hubiera). */
internal data class ResumenDia(val realizadas: Int, val omitidas: Int, val pendientes: Int)

internal fun resumenDia(filas: List<HoyViewModel.Fila>) = ResumenDia(
    filas.count { it.toma.estado == EstadoToma.Realizada },
    filas.count { it.toma.estado == EstadoToma.Omitida },
    filas.count { it.toma.estado == EstadoToma.Pendiente },
)

/** Lo que cambia en Hoy con letra grande (D-211(1)–(3)). Con escala < 1,5, todo false. */
internal data class DisposicionHoy(
    val soloFecha: Boolean,             // cabecera sin antetítulo ni «BotiFam»
    val avisoSoloPrimeraLinea: Boolean, // aviso de tomas sin resolver sin «Revisa el registro…»
    val altaAlFinal: Boolean,           // «+ Toma no pautada» al final del contenido
)

internal fun disposicionHoy(escala: Float): DisposicionHoy {
    val grande = esLetraGrande(escala)
    return DisposicionHoy(soloFecha = grande, avisoSoloPrimeraLinea = grande, altaAlFinal = grande)
}

/** Palabras de [texto], separadas por espacio normal o salto de línea, sin vacías; U+00A0 no separa (D-213(1)(5)). */
internal fun palabras(texto: String): List<String> = texto.split(' ', '\n').filter { it.isNotEmpty() }

/**
 * Si todas las filas de una tarjeta de `DatoToma` ponen la etiqueta encima (D-213(1)): true si alguna fila tiene
 * `palabraMasLarga[i] > columnaValor[i]` (tolerancia 1e-4 dp a favor de caber). Las dos listas tienen la misma
 * longitud. `columnaValor[i]` = ancho de la tarjeta − máx(etiqueta medida; 100 dp) − 12 dp.
 * @throws IllegalArgumentException si las longitudes no coinciden.
 */
internal fun etiquetasEncima(palabraMasLarga: List<Float>, columnaValor: List<Float>): Boolean {
    require(palabraMasLarga.size == columnaValor.size) { "Las listas deben tener la misma longitud" }
    return palabraMasLarga.indices.any { i -> palabraMasLarga[i] > columnaValor[i] + 1e-4f }
}
