package es.botifam.ui.preferencias

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests de reglas de las preferencias de este dispositivo (F013, D-181, D-182, D-229). */
class PreferenciasDispositivoReglasTest {
    /** También D-181(3), D-182. Escenario «Fondo por defecto» de F013: sin tocar el ajuste, el fondo está activado. */
    @Test
    fun f013_elFondoDecorativoEstaActivadoPorDefecto() {
        assertTrue(FONDO_DECORATIVO_POR_DEFECTO)
    }

    // D-229(1): qué se guarda al elegir el idioma.

    /** D-229(1): «Idioma del sistema» guarda la ausencia de idioma. */
    @Test
    fun d229_elegirIdiomaDelSistemaGuardaAusenciaDeIdioma() {
        assertNull(codigoIdioma(null))
    }

    /** D-229(1): una etiqueta en blanco equivale a «Idioma del sistema». */
    @Test
    fun d229_etiquetaEnBlancoGuardaAusenciaDeIdioma() {
        assertNull(codigoIdioma(""))
    }

    /** También D-229(2): se guarda solo el código de idioma del primer locale. */
    @Test
    fun d229_elegirUnIdiomaConRegionGuardaSoloElCodigoDeIdioma() {
        assertEquals("pt", codigoIdioma("pt-PT"))
    }

    /** También D-229(2). */
    @Test
    fun d229_elegirUnIdiomaSinRegionGuardaEseCodigo() {
        assertEquals("en", codigoIdioma("en"))
    }

    // D-229(2): regla de arranque, ramas principales.

    /** D-229(2), primera rama: el sistema ha perdido el idioma (vacío) y hay copia; se vuelve a aplicar la copia. */
    @Test
    fun d229_sistemaVacioConCopiaReaplicaLaCopia() {
        assertEquals(AccionIdioma.Reaplicar("en"), accionIdiomaAlArrancar("", "en"))
    }

    /** D-229(2), primera rama, con el sistema sin ningún locale (nulo). */
    @Test
    fun d229_sistemaSinLocaleConCopiaReaplicaLaCopia() {
        assertEquals(AccionIdioma.Reaplicar("en"), accionIdiomaAlArrancar(null, "en"))
    }

    /** D-229(2), segunda rama: el sistema no está vacío y es distinto de la copia; gana el del sistema. */
    @Test
    fun d229_sistemaDistintoDeLaCopiaActualizaLaCopiaAlDelSistema() {
        assertEquals(AccionIdioma.ActualizarCopia("de"), accionIdiomaAlArrancar("de", "fr"))
    }

    /** D-229(2), segunda rama: con región en el sistema, la copia pasa a ser solo el código de idioma. */
    @Test
    fun d229_sistemaConRegionDistintoDeLaCopiaGuardaSoloElCodigo() {
        assertEquals(AccionIdioma.ActualizarCopia("pt"), accionIdiomaAlArrancar("pt-PT", "es"))
    }

    /** D-229(2), tercera rama: si coinciden, no hace nada. */
    @Test
    fun d229_sistemaIgualALaCopiaNoHaceNada() {
        assertEquals(AccionIdioma.Nada, accionIdiomaAlArrancar("en", "en"))
    }

    /** D-229(2): «pt-PT» y «pt» son el mismo idioma; se comparan solo los códigos. */
    @Test
    fun d229_mismoCodigoDeIdiomaConRegionDistintaNoHaceNada() {
        assertEquals(AccionIdioma.Nada, accionIdiomaAlArrancar("pt-PT", "pt"))
    }

    // D-229(2): casos límite.

    /** D-229(2), caso límite 1: sistema vacío y nada guardado; no hace nada. */
    @Test
    fun d229_sistemaVacioSinCopiaNoHaceNada() {
        assertEquals(AccionIdioma.Nada, accionIdiomaAlArrancar("", null))
    }

    /** D-229(2), caso límite 1, con el sistema sin ningún locale (nulo). */
    @Test
    fun d229_sistemaSinLocaleSinCopiaNoHaceNada() {
        assertEquals(AccionIdioma.Nada, accionIdiomaAlArrancar(null, null))
    }

    /** D-229(2), caso límite 2: quien eligió idioma antes de esta versión; gana el del sistema y se crea la copia. */
    @Test
    fun d229_sistemaConIdiomaSinCopiaCreaLaCopia() {
        assertEquals(AccionIdioma.ActualizarCopia("en"), accionIdiomaAlArrancar("en", null))
    }

    /** D-229(2), caso límite 2, con región: la copia nueva es solo el código de idioma. */
    @Test
    fun d229_sistemaConRegionSinCopiaCreaLaCopiaConElCodigo() {
        assertEquals(AccionIdioma.ActualizarCopia("pt"), accionIdiomaAlArrancar("pt-PT", null))
    }

    // D-229(1)+(2): elegir, perder el idioma al reiniciar y arrancar.

    /** También D-229(1). Se elige «Français», el reinicio vacía el idioma del sistema y al arrancar se reaplica. */
    @Test
    fun d229_idiomaElegidoYPerdidoAlReiniciarSeReaplica() {
        assertEquals(AccionIdioma.Reaplicar("fr"), accionIdiomaAlArrancar(null, codigoIdioma("fr")))
    }

    /** También D-229(1). Se elige «Idioma del sistema» y se reinicia: no hay nada que reaplicar. */
    @Test
    fun d229_idiomaDelSistemaElegidoYReinicioNoHaceNada() {
        assertEquals(AccionIdioma.Nada, accionIdiomaAlArrancar(null, codigoIdioma(null)))
    }
}
