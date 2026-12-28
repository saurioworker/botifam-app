package es.botifam.ui

import java.io.File
import kotlin.test.assertTrue

/**
 * Lectura de los fuentes de `:ui` para los tests que comprueban cómo se usan las piezas comunes, con la misma técnica
 * que `UsoBotonContornoReglasTest`: rutas relativas al directorio de trabajo del test de Gradle (el del módulo, `ui/`)
 * y comentarios sustituidos por espacios, conservando los saltos de línea.
 *
 * Las llamadas se delimitan emparejando paréntesis y llaves sin analizar las cadenas: un paréntesis o una llave sueltos
 * dentro de una cadena desplazarían el final del bloque. Se acepta porque ninguna cadena de los archivos leídos los
 * lleva sueltos (las plantillas `${...}` están equilibradas).
 */
internal object FuentesDePrueba {
    val raiz = File("src/commonMain/kotlin/es/botifam/ui")

    /** Texto sin comentarios de [ruta], relativa a `es/botifam/ui` de `commonMain`. */
    fun leer(ruta: String): String = leerArchivo(File(raiz, ruta))

    /** Texto sin comentarios de [archivo], que debe existir. */
    fun leerArchivo(archivo: File): String {
        assertTrue(archivo.isFile, "No existe ${archivo.absolutePath}: el directorio de trabajo debe ser el del módulo ui/")
        return sinComentarios(archivo.readText())
    }

    /**
     * Cada llamada a [nombre] en [texto]: desde el nombre hasta el `)` de sus argumentos y, si la sigue una lambda
     * (`{ ... }`), hasta su `}`. No cuenta las definiciones (`fun Nombre(`) ni los nombres que solo terminan en
     * [nombre] (`FilledTonalButton(` no es `Button(`).
     */
    fun llamadas(texto: String, nombre: String): List<String> {
        val patron = Regex("""(?<![\w.])${Regex.escape(nombre)}\s*\(""")
        return patron.findAll(texto)
            .filterNot { m -> Regex("""\bfun\s+$""").containsMatchIn(texto.substring(maxOf(0, m.range.first - 20), m.range.first)) }
            .map { m ->
                val cierre = cierre(texto, m.range.last, '(', ')')
                var fin = cierre
                var i = cierre + 1
                while (i < texto.length && texto[i].isWhitespace()) i++
                if (i < texto.length && texto[i] == '{') fin = cierre(texto, i, '{', '}')
                texto.substring(m.range.first, fin + 1)
            }.toList()
    }

    /** Cuerpo (entre llaves, incluidas) de la función [nombre] de [texto], también si es una extensión (`fun X.nombre(`). */
    fun cuerpoFuncion(texto: String, nombre: String): String {
        val m = Regex("""\bfun\s+(?:[\w.]+\.)?${Regex.escape(nombre)}\s*\(""").find(texto)
            ?: throw AssertionError("No se encuentra la función $nombre")
        val finParametros = cierre(texto, m.range.last, '(', ')')
        val inicio = texto.indexOf('{', finParametros)
        val igual = texto.indexOf('=', finParametros)
        if (inicio < 0 || (igual in 0 until inicio)) throw AssertionError("La función $nombre no tiene cuerpo entre llaves")
        return texto.substring(inicio, cierre(texto, inicio, '{', '}') + 1)
    }

    /**
     * Argumentos entre paréntesis de [llamada] (un elemento de [llamadas]), separados por las comas de primer nivel y sin
     * espacios en los extremos. No incluye la lambda que sigue al `)`.
     */
    fun argumentos(llamada: String): List<String> {
        val abre = llamada.indexOf('(')
        val dentro = llamada.substring(abre + 1, cierre(llamada, abre, '(', ')'))
        val partes = mutableListOf<String>()
        var nivel = 0
        var inicio = 0
        dentro.forEachIndexed { i, ch ->
            when (ch) {
                '(', '{', '[' -> nivel++
                ')', '}', ']' -> nivel--
                ',' -> if (nivel == 0) { partes += dentro.substring(inicio, i); inicio = i + 1 }
            }
        }
        partes += dentro.substring(inicio)
        return partes.map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** Índice del carácter que cierra el [abre] de la posición [desde]. */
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

    /** Sustituye los comentarios por espacios y conserva los saltos de línea. */
    fun sinComentarios(texto: String): String {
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
