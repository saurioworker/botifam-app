package es.botifam.ui.alarma

import es.botifam.ui.alarma.FaseTecla.Pulsar
import es.botifam.ui.alarma.FaseTecla.Repetir
import es.botifam.ui.alarma.FaseTecla.Soltar
import es.botifam.ui.alarma.TeclaAlarma.BajarVolumen
import es.botifam.ui.alarma.TeclaAlarma.Otra
import es.botifam.ui.alarma.TeclaAlarma.SubirVolumen
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests de reglas de los botones de volumen en la pantalla de alarma (P21, `BotonVolumenAlarma`): D-195, que
 * amplía BR-096 y D-178. Escenarios de F010 con «botón de volumen».
 *
 * Cada test usa una instancia nueva y comprueba la secuencia de decisiones. `silenciada` es el estado de la app
 * (D-195(1)); `aLaVista`, la pantalla de alarma en primer plano con la pantalla del móvil encendida (D-195(3)).
 * Lo que ocurre tras `silenciar` («Silenciada», «Cerrar», notificación sin acciones, sin escalado nuevo) lo
 * cubre la ruta de «Silenciar» (`AlarmaViewModelReglasTest`).
 */
class BotonVolumenAlarmaReglasTest {
    private val consumeYSilencia = DecisionTecla(consumir = true, silenciar = true)
    private val soloConsume = DecisionTecla(consumir = true, silenciar = false)
    private val sigueSuCurso = DecisionTecla(consumir = false, silenciar = false)

    /** Escenario «Silenciar con el botón de volumen», ejemplo «subir», de F010. También D-195(1), (2). */
    @Test
    fun br096_subirVolumenConLaAlarmaSonandoSilenciaYNoCambiaElVolumen() {
        val boton = BotonVolumenAlarma()

        val pulsar = boton.alRecibir(SubirVolumen, Pulsar, silenciada = false, aLaVista = true)
        val soltar = boton.alRecibir(SubirVolumen, Soltar, silenciada = true, aLaVista = true)

        assertEquals(listOf(consumeYSilencia, soloConsume), listOf(pulsar, soltar))
    }

    /** Escenario «Silenciar con el botón de volumen», ejemplo «bajar», de F010. También D-195(1), (2). */
    @Test
    fun br096_bajarVolumenConLaAlarmaSonandoSilenciaYNoCambiaElVolumen() {
        val boton = BotonVolumenAlarma()

        val pulsar = boton.alRecibir(BajarVolumen, Pulsar, silenciada = false, aLaVista = true)
        val soltar = boton.alRecibir(BajarVolumen, Soltar, silenciada = true, aLaVista = true)

        assertEquals(listOf(consumeYSilencia, soloConsume), listOf(pulsar, soltar))
    }

    /** Escenario «Mantener pulsado el botón de volumen» de F010: cuenta como una sola pulsación. También BR-096. */
    @Test
    fun d195_mantenerPulsadoSilenciaUnaVezYConsumeTodasLasRepeticiones() {
        val boton = BotonVolumenAlarma()

        val decisiones = buildList {
            add(boton.alRecibir(BajarVolumen, Pulsar, silenciada = false, aLaVista = true))
            repeat(5) { add(boton.alRecibir(BajarVolumen, Repetir, silenciada = true, aLaVista = true)) }
            add(boton.alRecibir(BajarVolumen, Soltar, silenciada = true, aLaVista = true))
        }

        assertEquals(listOf(consumeYSilencia) + List(6) { soloConsume }, decisiones)
        assertEquals(1, decisiones.count { it.silenciar })
    }

    /** Escenario «Botón de volumen con la alarma ya silenciada» de F010: el volumen actúa como de costumbre. D-195(3). */
    @Test
    fun d195_conLaAlarmaYaSilenciadaElBotonSigueSuCurso() {
        val boton = BotonVolumenAlarma()

        val decisiones = listOf(
            boton.alRecibir(BajarVolumen, Pulsar, silenciada = true, aLaVista = true),
            boton.alRecibir(BajarVolumen, Repetir, silenciada = true, aLaVista = true),
            boton.alRecibir(BajarVolumen, Soltar, silenciada = true, aLaVista = true),
        )

        assertEquals(List(3) { sigueSuCurso }, decisiones)
    }

    /**
     * Escenario «Botón de volumen con la alarma sin sonido y sin silenciar» de F010: la decisión depende del estado
     * de la app, no de si suena. También BR-096.
     */
    @Test
    fun d195_sinSonidoYSinSilenciarElBotonSilencia() {
        val boton = BotonVolumenAlarma()

        val pulsar = boton.alRecibir(SubirVolumen, Pulsar, silenciada = false, aLaVista = true)

        assertEquals(consumeYSilencia, pulsar)
    }

    /** Una pulsación nueva con la alarma ya silenciada por una anterior sigue su curso. D-195(3). */
    @Test
    fun d195_unaSegundaPulsacionTrasSilenciarSigueSuCurso() {
        val boton = BotonVolumenAlarma()
        boton.alRecibir(BajarVolumen, Pulsar, silenciada = false, aLaVista = true)
        boton.alRecibir(BajarVolumen, Soltar, silenciada = true, aLaVista = true)

        val segunda = listOf(
            boton.alRecibir(BajarVolumen, Pulsar, silenciada = true, aLaVista = true),
            boton.alRecibir(BajarVolumen, Soltar, silenciada = true, aLaVista = true),
        )

        assertEquals(listOf(sigueSuCurso, sigueSuCurso), segunda)
    }

    /**
     * Sin la pantalla de alarma a la vista (pantalla apagada, cortina desplegada u otra app delante) el botón sigue
     * su curso y no silencia. D-195(3). Escenario manual «Botón de volumen con solo la notificación de alarma».
     */
    @Test
    fun d195_sinLaPantallaALaVistaElBotonSigueSuCursoYNoSilencia() {
        val boton = BotonVolumenAlarma()

        val decisiones = listOf(
            boton.alRecibir(BajarVolumen, Pulsar, silenciada = false, aLaVista = false),
            boton.alRecibir(BajarVolumen, Repetir, silenciada = false, aLaVista = false),
            boton.alRecibir(BajarVolumen, Soltar, silenciada = false, aLaVista = false),
        )

        assertEquals(List(3) { sigueSuCurso }, decisiones)
    }

    /** Una pulsación capturada se consume hasta soltarla, aunque la pantalla deje de estar a la vista. D-195(2). */
    @Test
    fun d195_laPulsacionCapturadaSeConsumeHastaSoltarlaAunquePierdaLaVista() {
        val boton = BotonVolumenAlarma()

        val decisiones = listOf(
            boton.alRecibir(SubirVolumen, Pulsar, silenciada = false, aLaVista = true),
            boton.alRecibir(SubirVolumen, Repetir, silenciada = true, aLaVista = false),
            boton.alRecibir(SubirVolumen, Soltar, silenciada = true, aLaVista = false),
        )

        assertEquals(listOf(consumeYSilencia, soloConsume, soloConsume), decisiones)
    }

    /** Solo subir y bajar volumen cuentan: cualquier otra tecla sigue su curso en toda fase y estado. D-195(1). */
    @Test
    fun d195_otraTeclaSiempreSigueSuCurso() {
        val boton = BotonVolumenAlarma()
        val booleanos = listOf(false, true)

        for (fase in FaseTecla.entries) for (silenciada in booleanos) for (aLaVista in booleanos) {
            assertEquals(
                sigueSuCurso,
                boton.alRecibir(Otra, fase, silenciada, aLaVista),
                "Otra, $fase, silenciada=$silenciada, aLaVista=$aLaVista",
            )
        }
    }

    /** Subir y bajar se siguen por separado: la captura de una no afecta a la otra. D-195(2), (3). */
    @Test
    fun d195_subirYBajarSeSiguenPorSeparado() {
        val boton = BotonVolumenAlarma()

        val subirPulsar = boton.alRecibir(SubirVolumen, Pulsar, silenciada = false, aLaVista = true)
        val bajarPulsar = boton.alRecibir(BajarVolumen, Pulsar, silenciada = true, aLaVista = true)
        val subirSoltar = boton.alRecibir(SubirVolumen, Soltar, silenciada = true, aLaVista = true)
        val bajarSoltar = boton.alRecibir(BajarVolumen, Soltar, silenciada = true, aLaVista = true)

        assertEquals(listOf(consumeYSilencia, soloConsume), listOf(subirPulsar, subirSoltar))
        assertEquals(listOf(sigueSuCurso, sigueSuCurso), listOf(bajarPulsar, bajarSoltar))
    }

    /** No se consume una pulsación cuyo principio no se vio (Repetir o Soltar sin Pulsar previo). D-195(2), (3). */
    @Test
    fun d195_repetirOSoltarSinPulsarPrevioSigueSuCurso() {
        val decisiones = listOf(
            BotonVolumenAlarma().alRecibir(BajarVolumen, Repetir, silenciada = false, aLaVista = true),
            BotonVolumenAlarma().alRecibir(BajarVolumen, Soltar, silenciada = false, aLaVista = true),
            BotonVolumenAlarma().alRecibir(SubirVolumen, Repetir, silenciada = true, aLaVista = true),
            BotonVolumenAlarma().alRecibir(SubirVolumen, Soltar, silenciada = true, aLaVista = true),
        )

        assertEquals(List(4) { sigueSuCurso }, decisiones)
    }
}
