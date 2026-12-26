package es.botifam.ui.historial

import es.botifam.dominio.tomas.EstadoToma
import es.botifam.ui.hoy.FilasDePrueba.fila
import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests internos de diseño de `Limpieza.kt`. Los de reglas están en `LimpiezaReglasTest`. */
class LimpiezaTest {
    @Test
    fun unTratamientoConRealizadasYOmitidasDaUnaSolaOpcion() {
        val filas = registros(
            listOf(
                fila(1, 8, EstadoToma.Realizada, tratamiento = "a"),
                fila(2, 8, EstadoToma.Omitida, tratamiento = "a"),
                fila(3, 8, EstadoToma.Pendiente, tratamiento = "a"),
            ),
        )
        assertEquals(listOf("a" to 2), tratamientosOfrecidos(filas, null).map { it.tratamiento.id to it.registros })
    }

    @Test
    fun sinRegistrosNoSeOfreceNingunTratamiento() {
        assertEquals(emptyList(), tratamientosOfrecidos(listOf(fila(3, 8, EstadoToma.Pendiente, tratamiento = "a")), null))
    }

    /** P23 y P18 sobre las mismas filas: los registros de cada tratamiento suman todos, sin duplicar ni perder. */
    @Test
    fun losHistorialesDeCadaTratamientoSumanElHistorialCompleto() {
        val todas = listOf(
            fila(1, 8, EstadoToma.Realizada, tratamiento = "a"),
            fila(2, 8, EstadoToma.Omitida, tratamiento = "b"),
            fila(3, 8, EstadoToma.Pendiente, tratamiento = "a"),
            fila(4, 8, EstadoToma.Realizada, tratamiento = "b"),
        )
        val porTratamiento = todas.map { it.toma.tratamientoId }.distinct().flatMap { deTratamiento(todas, it) }
        assertEquals(registros(todas).toSet(), porTratamiento.toSet())
        assertEquals(registros(todas).size, porTratamiento.size)
    }
}
