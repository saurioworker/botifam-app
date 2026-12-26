package es.botifam.ui.comun

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Test de regresión de D-173 y D-194 (UX-26b): `OutlinedButton` de Material solo se usa dentro de `comun/Botones.kt`,
 * en `BotonContorno`; el resto de la interfaz usa `BotonContorno`, que fija el borde. Lee los fuentes de
 * `src/commonMain/kotlin`, relativos al directorio de trabajo del test de Gradle (el del módulo, `ui/`).
 *
 * Antes de buscar se quitan los comentarios (`//` y `/* */`, también KDoc) conservando los saltos de línea, para que
 * las menciones en la documentación no den falsos positivos y los números de línea sigan siendo los del archivo. No se
 * analizan las cadenas: un `//` dentro de una cadena podría ocultar el resto de la línea, un falso negativo que se
 * acepta porque ningún uso real de `OutlinedButton(` va detrás de una cadena con `//` en la misma línea.
 */
class UsoBotonContornoReglasTest {
    private val raiz = File("src/commonMain/kotlin")
    private val permitido = "es/botifam/ui/comun/Botones.kt"
    private val uso = Regex("""\bOutlinedButton\s*\(""")

    /** También D-194, UX-26b: ningún archivo salvo `comun/Botones.kt` llama a `OutlinedButton(`. */
    @Test
    fun d173_soloBotonesKtUsaOutlinedButton() {
        assertTrue(raiz.isDirectory, "No existe ${raiz.absolutePath}: el directorio de trabajo debe ser el del módulo ui/")
        val archivos = raiz.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(archivos.isNotEmpty(), "No hay archivos .kt en ${raiz.absolutePath}")
        assertTrue(archivos.any { it.relativeTo(raiz).invariantSeparatorsPath == permitido }, "No se encuentra $permitido")

        val usos = archivos
            .filter { it.relativeTo(raiz).invariantSeparatorsPath != permitido }
            .flatMap { archivo ->
                sinComentarios(archivo.readText()).lines().mapIndexedNotNull { i, linea ->
                    if (uso.containsMatchIn(linea)) "${archivo.relativeTo(raiz).invariantSeparatorsPath}:${i + 1}" else null
                }
            }
        if (usos.isNotEmpty()) {
            fail("OutlinedButton( fuera de $permitido (usar BotonContorno), ${usos.size} usos:\n" + usos.joinToString("\n"))
        }
    }

    /** Sustituye los comentarios por espacios y conserva los saltos de línea. */
    private fun sinComentarios(texto: String): String {
        val sb = StringBuilder(texto.length)
        var i = 0
        var bloque = 0
        var linea = false
        while (i < texto.length) {
            val ch = texto[i]
            val sig = if (i + 1 < texto.length) texto[i + 1] else '\u0000'
            when {
                linea -> {
                    if (ch == '\n') { linea = false; sb.append(ch) } else sb.append(' ')
                    i++
                }
                bloque > 0 -> {
                    if (ch == '/' && sig == '*') { bloque++; sb.append("  "); i += 2 }
                    else if (ch == '*' && sig == '/') { bloque--; sb.append("  "); i += 2 }
                    else { sb.append(if (ch == '\n') '\n' else ' '); i++ }
                }
                ch == '/' && sig == '/' -> { linea = true; sb.append("  "); i += 2 }
                ch == '/' && sig == '*' -> { bloque = 1; sb.append("  "); i += 2 }
                else -> { sb.append(ch); i++ }
            }
        }
        return sb.toString()
    }
}
