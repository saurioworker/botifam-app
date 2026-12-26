package es.botifam.ui.preferencias

/** Escala máxima de letra de la app: la misma que la mayor que se comprueba con la del sistema (D-179, UX-28). */
const val ESCALA_MAXIMA_LETRA: Float = 2f

/**
 * Nivel de tamaño de letra de la app en este dispositivo (D-170, D-179, F012). `factor` multiplica la
 * escala de letra del sistema. «Normal» es el valor por defecto.
 */
enum class TamanoLetra(val factor: Float) {
    Normal(1f),
    Grande(1.15f),
    MuyGrande(1.3f),
    ;

    companion object {
        /**
         * Nivel guardado a partir de su clave (`name`). Nulo o desconocido → `Normal` («Tamaño por defecto»).
         * `desdeClave(n.name) == n` para todo nivel («La preferencia se conserva»).
         */
        fun desdeClave(clave: String?): TamanoLetra = entries.firstOrNull { it.name == clave } ?: Normal
    }
}

/**
 * Escala de letra de la app (D-179): máx(sistema, mín(sistema × nivel.factor, ESCALA_MAXIMA_LETRA)).
 * Nunca baja de la del sistema ni pasa de 2, salvo que la del sistema ya sea mayor, en cuyo caso es la del sistema.
 * Con `Normal` devuelve exactamente `sistema`. `sistema` es `Configuration.fontScale` (1 = 100 %).
 */
fun escalaLetra(sistema: Float, nivel: TamanoLetra): Float =
    maxOf(sistema, minOf(sistema * nivel.factor, ESCALA_MAXIMA_LETRA))
