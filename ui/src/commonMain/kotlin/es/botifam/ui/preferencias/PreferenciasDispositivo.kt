package es.botifam.ui.preferencias

/** Modo claro u oscuro elegido en este dispositivo (D-130). */
enum class ModoTema { Sistema, Claro, Oscuro }

/** El fondo decorativo está activado si el usuario no lo ha tocado (D-181(3), F013 «Fondo por defecto»). */
const val FONDO_DECORATIVO_POR_DEFECTO: Boolean = true

/**
 * Preferencias de este dispositivo, no del grupo familiar (D-129, D-130, D-179, D-182): idioma, modo claro u oscuro,
 * tamaño de letra y fondo decorativo.
 * Las guarda la plataforma; el idioma lo guarda el sistema y la app guarda además una copia, que vuelve a aplicar al
 * arrancar si el sistema lo ha perdido (D-229). Cambiar el idioma, el modo o el tamaño de letra recrea la pantalla con
 * la nueva configuración. El fondo decorativo no la recrea: se ve al volver a cualquier pestaña.
 */
interface PreferenciasDispositivo {
    fun modoTema(): ModoTema

    fun fijarModoTema(modo: ModoTema)

    /** Código del idioma que el sistema tiene para la app (es, gl, eu, ca, en, fr, de, pt) o nulo si se usa el del sistema. */
    fun idioma(): String?

    fun fijarIdioma(codigo: String?)

    /** Tamaño de letra elegido en este dispositivo; `Normal` si no se ha elegido (D-179). */
    fun tamanoLetra(): TamanoLetra

    /** Lo guarda y vuelve a mostrar la pantalla con el nuevo tamaño, sin «Guardar» (F012). */
    fun fijarTamanoLetra(nivel: TamanoLetra)

    /** Si las pestañas muestran el fondo decorativo; [FONDO_DECORATIVO_POR_DEFECTO] si no se ha tocado (D-182). */
    fun fondoDecorativo(): Boolean

    /** Lo guarda. Se ve al volver a cualquier pestaña, sin «Guardar» ni recrear la pantalla (F013). */
    fun fijarFondoDecorativo(activo: Boolean)

    companion object {
        /** Idiomas de la app (D-129), con su nombre en su propio idioma. */
        val IDIOMAS = listOf(
            "es" to "Español", "gl" to "Galego", "eu" to "Euskara", "ca" to "Català",
            "en" to "English", "fr" to "Français", "de" to "Deutsch", "pt" to "Português (Portugal)",
        )
    }
}

/** Qué hace la app con el idioma al arrancar (D-229(2)). */
sealed interface AccionIdioma {
    /** El sistema ha perdido el idioma de la app (está vacío) y hay copia: se vuelve a aplicar [codigo], el guardado. */
    data class Reaplicar(val codigo: String) : AccionIdioma

    /** El sistema tiene un idioma distinto del guardado, o no hay copia: gana el del sistema y la copia pasa a [codigo]. */
    data class ActualizarCopia(val codigo: String) : AccionIdioma

    /** Coinciden, o no hay idioma ni en el sistema ni en la copia. */
    data object Nada : AccionIdioma
}

/**
 * Código de idioma de una etiqueta de locale (D-229(1)(2)): la parte anterior al primer «-» o «_», en minúsculas
 * («pt-PT» → «pt», «en» → «en»). Nulo si la etiqueta es nula o está en blanco («Idioma del sistema»).
 */
fun codigoIdioma(etiqueta: String?): String? {
    if (etiqueta.isNullOrBlank()) return null
    return etiqueta.trim().split('-', '_').first().lowercase().ifEmpty { null }
}

/**
 * Regla de arranque de D-229(2). [sistema] es la etiqueta del primer locale que el sistema tiene para la app, nula o
 * vacía si no tiene ninguno; [guardado] es la copia de la app, nula si no hay. Se comparan solo los códigos de idioma
 * ([codigoIdioma]):
 * - sistema vacío y copia → `Reaplicar(copia)`;
 * - sistema no vacío y distinto de la copia, o sin copia → `ActualizarCopia(código del sistema)`;
 * - mismo código, o sistema vacío y sin copia → `Nada`.
 */
fun accionIdiomaAlArrancar(sistema: String?, guardado: String?): AccionIdioma {
    val delSistema = codigoIdioma(sistema)
    val copia = codigoIdioma(guardado)
    return when {
        delSistema == null -> if (copia != null) AccionIdioma.Reaplicar(copia) else AccionIdioma.Nada
        delSistema == copia -> AccionIdioma.Nada
        else -> AccionIdioma.ActualizarCopia(delSistema)
    }
}
