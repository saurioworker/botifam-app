package es.botifam.dominio.comun

import kotlin.test.Test
import kotlin.test.assertEquals

class NombreTest {
    @Test
    fun quitaLosEspaciosExteriores() {
        val nombre = Nombre.crear("  Familia García  ")
        assertEquals("Familia García", (nombre as Validacion.Valido).valor.texto)
    }

    @Test
    fun rechazaElNombreVacioOSoloConEspacios() {
        assertEquals(Validacion.Invalido(ErrorValidacion.NombreVacio), Nombre.crear(""))
        assertEquals(Validacion.Invalido(ErrorValidacion.NombreVacio), Nombre.crear("   "))
    }

    @Test
    fun admiteCuarentaCaracteresYRechazaCuarentaYUno() {
        assertEquals("a".repeat(40), (Nombre.crear("a".repeat(40)) as Validacion.Valido).valor.texto)
        assertEquals(Validacion.Invalido(ErrorValidacion.NombreDemasiadoLargo), Nombre.crear("a".repeat(41)))
    }
}
