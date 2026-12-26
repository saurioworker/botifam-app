package es.botifam.ui.comun

import es.botifam.ui.FuentesDePrueba
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests de reglas sobre el código fuente del fondo decorativo en las pantallas completas y de «Limpiar» abajo en P18
 * (D-214), con la técnica de [FuentesDePrueba]. Cubren los escenarios de F013 «Pantallas completas con fondo», «Alarma y
 * su hoja de posponer con fondo», «Pantallas sin fondo» y «Fondo desactivado en pantallas completas», y los de F011
 * «“Limpiar” abajo» y «“Limpiar” sin registros». Cómo se ve (motivos, contraste, letra máxima) se comprueba en el móvil.
 */
class UsoFondoReglasTest {
    private val principal by lazy { FuentesDePrueba.leer("principal/Principal.kt") }
    private val hoja by lazy { FuentesDePrueba.leer("comun/HojaCompleta.kt") }
    private val alarma by lazy { FuentesDePrueba.leer("alarma/PantallaAlarma.kt") }
    private val historial by lazy { FuentesDePrueba.leer("historial/PantallasHistorial.kt") }
    private val cabecera by lazy { FuentesDePrueba.leer("comun/Cabecera.kt") }
    private val botones by lazy { FuentesDePrueba.leer("comun/Botones.kt") }

    /** Llamadas a [nombre] (también con prefijo de paquete, sin contar `fun nombre(`) con su posición en [texto]. */
    private fun llamadas(texto: String, nombre: String): List<IntRange> =
        Regex("""(?<!\w)${Regex.escape(nombre)}\s*\(""").findAll(texto)
            .filterNot { m -> Regex("""\bfun\s+$""").containsMatchIn(texto.substring(maxOf(0, m.range.first - 20), m.range.first)) }
            .map { m ->
                var fin = cierre(texto, m.range.last, '(', ')')
                var i = fin + 1
                while (i < texto.length && texto[i].isWhitespace()) i++
                if (i < texto.length && texto[i] == '{') fin = cierre(texto, i, '{', '}')
                m.range.first..fin
            }.toList()

    private fun cierre(texto: String, desde: Int, abre: Char, cierra: Char): Int {
        var nivel = 0
        for (i in desde until texto.length) {
            when (texto[i]) {
                abre -> nivel++
                cierra -> { nivel--; if (nivel == 0) return i }
            }
        }
        throw AssertionError("Sin cierre para '$abre' en la posición $desde")
    }

    /** Cuerpo de la función [nombre], también genérica (`fun <T> nombre(`), que [FuentesDePrueba.cuerpoFuncion] no reconoce. */
    private fun cuerpo(texto: String, nombre: String): String {
        val m = Regex("""\bfun\s+<[^>]+>\s+${Regex.escape(nombre)}\s*\(""").find(texto) ?: return FuentesDePrueba.cuerpoFuncion(texto, nombre)
        val inicio = texto.indexOf('{', cierre(texto, m.range.last, '(', ')'))
        return texto.substring(inicio, cierre(texto, inicio, '{', '}') + 1)
    }

    /** Bloques de [nombre] llamado solo con una lambda (`Tarjeta { ... }`), que [llamadas] no recoge. */
    private fun soloLambda(texto: String, nombre: String): List<IntRange> =
        Regex("""(?<!\w)${Regex.escape(nombre)}\s*\{""").findAll(texto).map { m -> m.range.first..cierre(texto, m.range.last, '{', '}') }.toList()

    /** Bloque de `composable(<ruta>)` en Principal.kt. */
    private fun ruta(ruta: String): String {
        val r = llamadas(principal, "composable").firstOrNull { principal.substring(it).startsWith("composable($ruta)") }
            ?: throw AssertionError("No se encuentra composable($ruta)")
        return principal.substring(r)
    }

    /** También D-214(1). «Pantallas completas con fondo»: cada hoja dibuja el fondo si lo lleva la pantalla de origen. */
    @Test
    fun d214_laHojaCompletaLlevaElFondoDeLaPantallaDeOrigen() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(hoja, "HojaCompleta")
        assertTrue(Regex("""FondoDecorativo\s*\(\s*LocalFondoActivo\.current""").containsMatchIn(cuerpo), "HojaCompleta no usa FondoDecorativo(LocalFondoActivo.current)")
    }

    /**
     * También D-214(1)(2). «Pantallas completas con fondo» y «Fondo desactivado en pantallas completas»: los formularios y
     * Limpieza van en `FondoPestana`, que sigue la preferencia del usuario.
     */
    @Test
    fun d214_losFormulariosYLimpiezaVanEnFondoPestana() {
        val rutas = listOf(
            "RUTA_TRAT_NUEVO", "\"\$RUTA_TRAT/{id}/modificar\"", "RUTA_MED_NUEVO", "\"\$RUTA_MED_EDITAR/{id}\"",
            "RUTA_MIEMBRO_NUEVO", "\"\$RUTA_MIEMBRO_EDITAR/{id}\"", "RUTA_LIMPIAR",
        )
        rutas.forEach { assertTrue("FondoPestana(" in ruta(it), "La ruta $it no va en FondoPestana") }
        val fondoPestana = FuentesDePrueba.cuerpoFuncion(principal, "FondoPestana")
        assertTrue("fondoDecorativo()" in fondoPestana, "FondoPestana no lee la preferencia fondoDecorativo()")
    }

    /**
     * También D-214(1)(2). «Alarma y su hoja de posponer con fondo» y «Fondo desactivado en pantallas completas»: P21 dibuja
     * el fondo según la preferencia, que provee también a la hoja de posponer; la actividad lee la preferencia del usuario.
     */
    @Test
    fun d214_laAlarmaYSuHojaDePosponerLlevanElFondo() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(alarma, "PantallaAlarma")
        assertTrue(Regex("""(?<![\w.])FondoDecorativo\s*\(\s*fondoDecorativo\s*\)""").containsMatchIn(cuerpo), "P21 debe dibujar FondoDecorativo(fondoDecorativo)")
        val provisiones = llamadas(cuerpo, "CompositionLocalProvider").map { cuerpo.substring(it) }
            .filter { "LocalFondoActivo provides fondoDecorativo" in it }
        assertEquals(1, provisiones.size, "PantallaAlarma debe proveer LocalFondoActivo una vez")
        assertTrue("HojaPosponerToma(" in provisiones.single(), "LocalFondoActivo no envuelve a HojaPosponerToma")
        val actividad = FuentesDePrueba.leerArchivo(File("../androidApp/src/main/kotlin/es/botifam/avisos/AlarmaActivity.kt"))
        assertTrue(Regex("""fondoDecorativo\s*=\s*\w+""").containsMatchIn(actividad), "AlarmaActivity no pasa fondoDecorativo a PantallaAlarma")
        assertTrue(".fondoDecorativo()" in actividad, "AlarmaActivity no lee la preferencia fondoDecorativo()")
    }

    /**
     * También D-214(5). «Pantallas completas con fondo»: los botones con relleno o con tono que se deshabilitan sobre el
     * fondo usan [contenedorDesactivadoOpaco], que compone el color de desactivado sobre `surface`.
     */
    @Test
    fun d214_losBotonesDeshabilitadosSonOpacos() {
        // Función de expresión (`= ...`): se lee desde su firma hasta la siguiente línea en blanco.
        val inicio = botones.indexOf("fun contenedorDesactivadoOpaco(")
        assertTrue(inicio >= 0, "No se encuentra contenedorDesactivadoOpaco")
        val opaco = botones.substring(inicio, botones.indexOf("\n\n", inicio))
        assertTrue(Regex("""compositeOver\(\s*MaterialTheme\.colorScheme\.surface\s*\)""").containsMatchIn(opaco), "contenedorDesactivadoOpaco no compone sobre surface")
        val usos = listOf(
            "hoy/Posponer.kt" to "HojaPosponerToma",
            "historial/PantallasHistorial.kt" to "PantallaLimpiarHistorial",
            "comun/Botones.kt" to "ConBotonInferior",
            "comun/Botones.kt" to "BotonTono",
        )
        usos.forEach { (ruta, funcion) ->
            val cuerpo = FuentesDePrueba.cuerpoFuncion(FuentesDePrueba.leer(ruta), funcion)
            assertTrue(Regex("""disabledContainerColor\s*=\s*(?:[\w.]+\.)?contenedorDesactivadoOpaco\(\)""").containsMatchIn(cuerpo), "$funcion: el botón deshabilitado no es opaco")
        }
    }

    /** También D-214(2). «Pantallas sin fondo»: el arranque (P00, P01) no dibuja el fondo. */
    @Test
    fun d214_elArranqueNoLlevaFondo() {
        val arranque = File(FuentesDePrueba.raiz, "arranque").walk().filter { it.extension == "kt" }.map { FuentesDePrueba.leerArchivo(it) }.toList()
        assertTrue(arranque.isNotEmpty(), "No se encuentran los fuentes de arranque/")
        arranque.forEach { assertFalse(Regex("""\b(FondoDecorativo|FondoPestana|LocalFondoActivo)\b""").containsMatchIn(it), "El arranque no debe llevar fondo") }
    }

    /**
     * También D-214(3), D-183(3). «Pantallas completas con fondo»: en formularios, Limpieza, Ajustes y hojas, los campos de
     * texto, los botones con contorno y los selectores que no van en una tarjeta, un diálogo, una fila de lista o una
     * superficie de color llevan relleno opaco (`camposSobreFondo()` o `containerColor`).
     */
    @Test
    fun d214_losControlesSobreElFondoLlevanRelleno() {
        val funciones = mapOf(
            "tratamientos/PantallasTratamientos.kt" to listOf("PantallaFormularioTratamiento", "EditorPautaPantalla", "Horarios", "Dosis", "Numero", "Desplegable"),
            "miembros/PantallasMiembros.kt" to listOf("PantallaFormularioMiembro", "SeccionFranja"),
            "botiquin/PantallasBotiquin.kt" to listOf("PantallaFormularioMedicamento", "Campo"),
            "hoy/PantallaHoy.kt" to listOf("CampoApunte"),
            "comun/Selectores.kt" to listOf("CampoHora"),
            "historial/PantallasHistorial.kt" to listOf("PantallaLimpiarHistorial"),
            "ajustes/PantallaAjustes.kt" to listOf("PantallaAjustes", "CampoNumero", "FilaPermiso"),
        )
        val bloques = mutableListOf<Pair<String, String>>()
        funciones.forEach { (ruta, nombres) ->
            val texto = FuentesDePrueba.leer(ruta)
            nombres.forEach { bloques += "$ruta · $it" to cuerpo(texto, it) }
        }
        // Todas las hojas a pantalla completa.
        FuentesDePrueba.raiz.walk().filter { it.extension == "kt" && it.name != "HojaCompleta.kt" }.forEach { f ->
            val texto = FuentesDePrueba.leerArchivo(f)
            llamadas(texto, "HojaCompleta").forEach { bloques += "${f.name} · HojaCompleta" to texto.substring(it) }
        }
        assertTrue(bloques.count { it.first.endsWith("HojaCompleta") } >= 9, "Faltan hojas a pantalla completa en la búsqueda")

        val contenedores = listOf("Tarjeta", "ListaEnTarjeta", "AlertDialog", "DatePickerDialog", "Surface", "ListItem")
        val controles = mapOf(
            "OutlinedTextField" to "camposSobreFondo()", "BotonContorno" to "containerColor", "OutlinedIconButton" to "containerColor",
            "SelectorFecha" to "containerColor", "SelectorHoraBoton" to "containerColor",
        )
        val fallos = mutableListOf<String>()
        var revisados = 0
        bloques.forEach { (donde, bloque) ->
            val excluidos = contenedores.flatMap { llamadas(bloque, it) + soloLambda(bloque, it) }
            controles.forEach { (control, relleno) ->
                llamadas(bloque, control).filter { r -> excluidos.none { r.first in it } }.forEach { r ->
                    revisados++
                    val llamada = bloque.substring(r)
                    // Solo los argumentos, no el contenido de la lambda.
                    val argumentos = llamada.substring(0, cierre(llamada, llamada.indexOf('('), '(', ')') + 1)
                    if (relleno !in argumentos) fallos += "$donde: $control sin $relleno: ${argumentos.lineSequence().first().trim()}"
                }
            }
        }
        assertTrue(revisados >= 30, "Se esperaban al menos 30 controles sobre el fondo; hay $revisados")
        assertTrue(fallos.isEmpty(), fallos.joinToString("\n"))
    }

    /** También D-214(4). «“Limpiar” abajo» y «“Limpiar” sin registros»: P18 usa el botón fijo abajo, sin «+» y habilitado solo con registros. */
    @Test
    fun d214_limpiarEsElBotonFijoAbajoDeP18() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(historial, "PantallaHistorial")
        val llamada = FuentesDePrueba.llamadas(cuerpo, "ConBotonInferior").singleOrNull()
            ?: throw AssertionError("PantallaHistorial debe usar ConBotonInferior una vez")
        assertTrue("Res.string.historial_limpiar" in llamada, "El botón de abajo de P18 no es «Limpiar»")
        assertTrue(Regex("""conMas\s*=\s*false""").containsMatchIn(llamada), "«Limpiar» no debe llevar «+»")
        assertTrue(Regex("""habilitado\s*=\s*registros\(e\)\.isNotEmpty\(\)""").containsMatchIn(llamada), "«Limpiar» debe estar deshabilitado sin registros")
        assertFalse("BotonTono(" in cuerpo, "«Limpiar» ya no va en la cabecera")
    }

    /** También D-214(4). `ConBotonInferior` dibuja el «+» solo con conMas y pasa habilitado al botón. */
    @Test
    fun d214_elBotonInferiorAdmiteSinMasYDeshabilitado() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(botones, "ConBotonInferior")
        assertTrue(Regex("""if\s*\(\s*conMas\s*\)\s*Text\(\s*"\+"""").containsMatchIn(cuerpo), "El «+» no depende de conMas")
        assertTrue(Regex("""enabled\s*=\s*habilitado""").containsMatchIn(cuerpo), "El botón no usa habilitado")
    }

    /** También D-214(4), que sustituye a D-213(3). «“Limpiar” abajo»: la cabecera de las pantallas con «‹» no tiene acción. */
    @Test
    fun d214_laCabeceraNoTieneAccion() {
        val firma = Regex("""\bfun\s+Cabecera\s*\(""").find(cabecera) ?: throw AssertionError("No se encuentra Cabecera")
        val parametros = cabecera.substring(firma.range.last, cierre(cabecera, firma.range.last, '(', ')') + 1)
        assertFalse(Regex("""\baccion\b""").containsMatchIn(parametros), "Cabecera no debe tener el parámetro accion")
        assertFalse("SEPARACION_TITULO_ACCION" in cabecera, "La disposición de D-213(3) debe desaparecer")
    }
}
