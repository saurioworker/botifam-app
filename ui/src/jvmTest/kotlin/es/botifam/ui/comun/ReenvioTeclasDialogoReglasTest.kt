package es.botifam.ui.comun

import es.botifam.ui.FuentesDePrueba
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Tests de reglas sobre el código fuente del reenvío de teclas de las ventanas de diálogo (`ReenvioTeclasDialogo`), con
 * la técnica de [UsoBotonContornoReglasTest] ([FuentesDePrueba]): con la hoja de posponer de la alarma o su selector de
 * hora abiertos, el botón de volumen silencia igual que en la pantalla de alarma (D-234(7), D-195). Que no cambie
 * ningún volumen y que con la cortina desplegada actúe como siempre se comprueba en el móvil.
 */
class ReenvioTeclasDialogoReglasTest {

    /**
     * Escenario «Llega otra alarma con la hoja de posponer abierta» de F010: la hoja a pantalla completa, que se
     * abre en su propia ventana (`Dialog`), reenvía sus teclas desde dentro del contenido del `Dialog`. También D-195.
     */
    @Test
    fun d234_laHojaDePosponerReenviaLasTeclasDeSuVentana() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(FuentesDePrueba.leer("comun/HojaCompleta.kt"), "HojaCompleta")
        val dialogo = FuentesDePrueba.llamadas(cuerpo, "Dialog").singleOrNull() ?: fail("HojaCompleta no abre un único Dialog:\n$cuerpo")
        assertTrue(
            Regex("""(?<![\w.])ReenvioTeclasDialogo\s*\(\s*\)""").containsMatchIn(dialogo),
            "HojaCompleta no llama a ReenvioTeclasDialogo() dentro del Dialog:\n$dialogo",
        )
    }

    /**
     * D-234(7), «o su selector de hora»: el selector de hora (`DialogoHora`), que también abre su propia ventana, reenvía
     * sus teclas. También D-195.
     */
    @Test
    fun d234_elSelectorDeHoraReenviaLasTeclasDeSuVentana() {
        val cuerpo = FuentesDePrueba.cuerpoFuncion(FuentesDePrueba.leer("comun/Selectores.kt"), "DialogoHora")
        assertTrue(
            Regex("""(?<![\w.])ReenvioTeclasDialogo\s*\(\s*\)""").containsMatchIn(cuerpo),
            "DialogoHora no llama a ReenvioTeclasDialogo():\n$cuerpo",
        )
    }

    /**
     * D-234(7), D-195(2), (3): en Android, el reenvío toma el reenvío de la pantalla (`LocalReenvioTeclas`), escucha las
     * teclas de la ventana del diálogo (`setOnKeyListener` sobre el `Dialog` de `DialogWindowProvider`) y deja de
     * escucharlas al salir.
     */
    @Test
    fun d234_enAndroidElReenvioPasaLasTeclasDeLaVentanaDelDialogo() {
        val android = FuentesDePrueba.leerArchivo(File("src/androidMain/kotlin/es/botifam/ui/comun/HojaCompleta.android.kt"))
        val cuerpo = FuentesDePrueba.cuerpoFuncion(android, "ReenvioTeclasDialogo")
        assertTrue("LocalReenvioTeclas.current" in cuerpo, "ReenvioTeclasDialogo no lee LocalReenvioTeclas:\n$cuerpo")
        assertTrue("DialogWindowProvider" in cuerpo, "ReenvioTeclasDialogo no obtiene la ventana del diálogo:\n$cuerpo")
        assertTrue("setOnKeyListener" in cuerpo, "ReenvioTeclasDialogo no escucha las teclas del diálogo:\n$cuerpo")
        assertTrue("onDispose" in cuerpo, "ReenvioTeclasDialogo no deja de escuchar al salir:\n$cuerpo")
    }
}
