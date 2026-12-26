package es.botifam.dominio.comun

/**
 * Idioma con el que se escriben cantidades y unidades (D-129, D-131): separador decimal y plural de la
 * unidad. Lo fija la app al arrancar y al cambiar de idioma; por defecto, español.
 */
object Formato {
    /** Código ISO 639-1: es, gl, eu, ca, en, fr, de o pt. */
    @kotlin.concurrent.Volatile
    var idioma: String = "es"

    /** Coma decimal en todos los idiomas salvo en inglés, que usa punto (D-131). */
    val separadorDecimal: Char get() = if (idioma == "en") '.' else ','
}
