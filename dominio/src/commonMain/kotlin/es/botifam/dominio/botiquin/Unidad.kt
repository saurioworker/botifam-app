package es.botifam.dominio.botiquin

private val SIN_TILDE = mapOf('á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u')

/**
 * Plural de una unidad escrita en singular, con las reglas del español (D-109):
 * vocal sin tilde → +s («cápsula» → «cápsulas»); «-ión» → «-iones»; consonante → +es («inhalador» →
 * «inhaladores»); «-z» → «-ces». No cambian las abreviaturas (con mayúsculas, dígitos, punto o de
 * hasta tres letras sin vocal, como «ml» o «UI»), las terminadas en s o x («dosis») ni las de varias palabras
 * cuya primera palabra se pluraliza («gota oftálmica» → «gotas oftálmicas» no se intenta: se pluraliza solo la
 * primera palabra).
 */
fun pluralUnidad(unidad: String, idioma: String = es.botifam.dominio.comun.Formato.idioma): String {
    val t = unidad.trim()
    if (t.isEmpty()) return t
    val palabras = t.split(' ')
    val primera = palabras.first()
    return (listOf(pluralPalabra(primera, idioma)) + palabras.drop(1)).joinToString(" ")
}

internal fun pluralPalabra(p: String, idioma: String = es.botifam.dominio.comun.Formato.idioma): String {
    val esAbreviatura = p.any { it.isDigit() || it == '.' || it == '/' } ||
        (p.length > 1 && p.drop(1).any { it.isUpperCase() }) ||
        (p.length <= 3 && p.none { it.lowercaseChar() in "aeiouáéíóúàèòïü" })
    if (esAbreviatura) return p
    val u = p.last().lowercaseChar()
    val min = p.lowercase()
    // Reglas sencillas por idioma (D-131); la unidad la escribe el usuario en su idioma.
    when (idioma) {
        // En euskera el sustantivo no se pluraliza tras un numeral («2 pilula»).
        "eu" -> return p
        "en" -> return when {
            u == 's' || u == 'x' || u == 'z' || min.endsWith("ch") || min.endsWith("sh") -> p + "es"
            u == 'y' && min.length > 1 && min[min.length - 2] !in "aeiou" -> p.dropLast(1) + "ies"
            else -> p + "s"
        }
        "fr" -> return when {
            u == 's' || u == 'x' || u == 'z' -> p
            min.endsWith("al") -> p.dropLast(2) + "aux"
            min.endsWith("eau") || min.endsWith("au") || min.endsWith("eu") -> p + "x"
            else -> p + "s"
        }
        "de" -> return when {
            u == 'e' -> p + "n"
            min.endsWith("el") || min.endsWith("er") -> p + "n"
            else -> p
        }
        "ca" -> return when {
            u == 'a' -> p.dropLast(1) + "es"
            u == 's' || u == 'x' -> p
            u == 'ç' -> p + "os"
            else -> p + "s"
        }
        // Portugués: «-ão» → «-ões», «-m» → «-ns», «-al/-ol/-ul» → «-ais/-óis/-uis», «-el» → «-éis», «-il» → «-is».
        "pt" -> return when {
            u == 's' || u == 'x' -> p
            min.endsWith("ão") -> p.dropLast(2) + "ões"
            u == 'm' -> p.dropLast(1) + "ns"
            min.endsWith("al") || min.endsWith("ul") -> p.dropLast(1) + "is"
            min.endsWith("ol") -> p.dropLast(2) + "óis"
            min.endsWith("el") -> p.dropLast(2) + "éis"
            min.endsWith("il") -> p.dropLast(1) + "s"
            u == 'r' || u == 'z' -> p + "es"
            else -> p + "s"
        }
        "gl" -> return when {
            u == 's' || u == 'x' -> p
            u in "aeiouáéíóú" || u == 'n' -> p + "s"
            min.endsWith("l") -> p.dropLast(1) + "is"
            else -> p + "es"
        }
    }
    return when {
        u == 's' || u == 'x' -> p
        p.lowercase().endsWith("ión") -> p.dropLast(3) + p.takeLast(3).map { SIN_TILDE[it] ?: it }.joinToString("") + "es"
        u == 'z' -> p.dropLast(1) + "ces"
        u in "aeiou" -> p + "s"
        u in "áéíóú" -> p + "s"
        else -> p + "es"
    }
}

/**
 * «1 comprimido», «1/2 comprimido», «1 1/2 comprimidos», «2,5 ml», «10 comprimidos». Las unidades
 * contables usan fracciones de medios y cuartos; las abreviaturas, decimales (D-110). Hasta una unidad,
 * en singular.
 */
fun cantidadConUnidad(cantidad: Cantidad, unidad: String, idioma: String = es.botifam.dominio.comun.Formato.idioma): String {
    // Sin unidad (p. ej. aún no se ha elegido el medicamento), solo el número.
    if (unidad.isBlank()) return cantidad.textoFraccion()
    val primera = unidad.trim().split(' ').first()
    // Contable si en español admite plural (las abreviaturas no); decide fracción o decimal (D-110).
    val contable = pluralPalabra(primera, "es") != primera || primera.lowercase().last() in "sx"
    val numero = if (contable) cantidad.textoFraccion() else cantidad.texto()
    return "$numero ${if (cantidad.milesimas in 1..1000) unidad else pluralUnidad(unidad, idioma)}"
}
