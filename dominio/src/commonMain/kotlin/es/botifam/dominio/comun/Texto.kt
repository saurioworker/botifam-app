package es.botifam.dominio.comun

private val SIN_ACENTO = mapOf(
    'á' to 'a', 'à' to 'a', 'â' to 'a', 'ä' to 'a', 'ã' to 'a',
    'é' to 'e', 'è' to 'e', 'ê' to 'e', 'ë' to 'e',
    'í' to 'i', 'ì' to 'i', 'î' to 'i', 'ï' to 'i',
    'ó' to 'o', 'ò' to 'o', 'ô' to 'o', 'ö' to 'o', 'õ' to 'o',
    'ú' to 'u', 'ù' to 'u', 'û' to 'u', 'ü' to 'u',
    'ç' to 'c',
)

/**
 * Forma comparable de un texto: en minúsculas y sin acentos (D-108). La «ñ» se conserva, porque en
 * español es otra letra.
 */
fun comparable(texto: String): String =
    texto.trim().lowercase().map { SIN_ACENTO[it] ?: it }.joinToString("")
