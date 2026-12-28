package es.botifam.ui.comun

import es.botifam.ui.FuentesDePrueba
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Tests de reglas del uso de `FilaNavegable` en las pantallas (D-232(1)(4)), con la técnica de lectura de fuentes de
 * [FuentesDePrueba]. En cada pantalla afectada, cada llamada a `FilaNavegable` recibe una acción (su primer argumento
 * no es `null`) y ninguna pasa `rol =`, de modo que todas toman el rol de botón por defecto (D-232(2)). Se buscan
 * también las llamadas con nombre cualificado (`es.botifam.ui.comun.FilaNavegable(`), que usan Más y Miembros. Lo que
 * anuncia TalkBack se comprueba en el móvil.
 */
class UsoFilaNavegableReglasTest {

    /** Llamadas a `FilaNavegable` en [texto], con el nombre simple o el cualificado. */
    private fun filas(texto: String): List<String> =
        FuentesDePrueba.llamadas(texto, "FilaNavegable") + FuentesDePrueba.llamadas(texto, "es.botifam.ui.comun.FilaNavegable")

    /**
     * Comprueba que en el cuerpo de cada función de [funciones] de [ruta] hay al menos una `FilaNavegable` y que todas
     * tienen acción y no sustituyen el rol por defecto.
     */
    private fun compruebaFilasConRolPorDefecto(ruta: String, vararg funciones: String) {
        val texto = FuentesDePrueba.leer(ruta)
        for (funcion in funciones) {
            val llamadas = filas(FuentesDePrueba.cuerpoFuncion(texto, funcion))
            assertTrue(llamadas.isNotEmpty(), "$ruta, $funcion: no se encuentra ninguna FilaNavegable")
            llamadas.forEach { compruebaFila("$ruta, $funcion", it) }
        }
    }

    private fun compruebaFila(donde: String, llamada: String) {
        val argumentos = FuentesDePrueba.argumentos(llamada)
        assertTrue(argumentos.isNotEmpty(), "$donde: FilaNavegable sin acción:\n$llamada")
        val accion = argumentos.firstOrNull { Regex("""^alPulsar\s*=""").containsMatchIn(it) }?.substringAfter('=')?.trim()
            ?: argumentos.first()
        assertTrue(accion != "null", "$donde: FilaNavegable con acción null:\n$llamada")
        assertTrue(
            argumentos.none { Regex("""^rol\s*=""").containsMatchIn(it) },
            "$donde: FilaNavegable sustituye el rol por defecto con rol =:\n$llamada",
        )
    }

    /** También D-232(1)(2), UX-29. Las filas del menú Más se anuncian como botón. */
    @Test
    fun d232_lasFilasDeMasSeAnuncianComoBoton() {
        compruebaFilasConRolPorDefecto("principal/Principal.kt", "Mas")
        // La acción de cada fila sale del tercer elemento de cada opción: ninguno es null.
        val cuerpo = FuentesDePrueba.cuerpoFuncion(FuentesDePrueba.leer("principal/Principal.kt"), "Mas")
        val opciones = FuentesDePrueba.llamadas(cuerpo, "Triple")
        assertTrue(opciones.isNotEmpty(), "Mas: no se encuentran las opciones (Triple)")
        opciones.forEach { assertTrue(FuentesDePrueba.argumentos(it).last() != "null", "Mas: opción sin acción:\n$it") }
    }

    /** También D-232(1)(2), UX-29. Las filas de la lista del Botiquín se anuncian como botón. */
    @Test
    fun d232_lasFilasDelBotiquinSeAnuncianComoBoton() {
        compruebaFilasConRolPorDefecto("botiquin/PantallasBotiquin.kt", "PantallaBotiquin")
    }

    /**
     * También D-232(1)(2), UX-29. En el detalle de un medicamento, las filas de sus tratamientos y de sus envases se
     * anuncian como botón. La de envases está en `FilaEnvase`, cuya acción `alTocar` es de tipo no nulo.
     */
    @Test
    fun d232_lasFilasDelDetalleDelMedicamentoSeAnuncianComoBoton() {
        compruebaFilasConRolPorDefecto("botiquin/PantallasBotiquin.kt", "PantallaDetalleMedicamento", "FilaEnvase")
        val texto = FuentesDePrueba.leer("botiquin/PantallasBotiquin.kt")
        assertTrue(
            Regex("""\bfun\s+FilaEnvase\s*\([^)]*\balTocar\s*:\s*\(\)\s*->\s*Unit\s*\)""").containsMatchIn(texto),
            "FilaEnvase: alTocar no es de tipo no nulo () -> Unit",
        )
    }

    /** También D-232(1)(2), UX-29. Las filas de la lista de Tratamientos se anuncian como botón. */
    @Test
    fun d232_lasFilasDeTratamientosSeAnuncianComoBoton() {
        compruebaFilasConRolPorDefecto("tratamientos/PantallasTratamientos.kt", "PantallaTratamientos")
    }

    /** También D-232(1)(2), UX-29. Las filas de la lista de Miembros se anuncian como botón. */
    @Test
    fun d232_lasFilasDeMiembrosSeAnuncianComoBoton() {
        compruebaFilasConRolPorDefecto("miembros/PantallasMiembros.kt", "PantallaMiembros")
    }
}
