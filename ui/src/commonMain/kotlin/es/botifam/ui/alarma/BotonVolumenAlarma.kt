package es.botifam.ui.alarma

/** Tecla que recibe la pantalla de alarma, sin depender de Android (D-195). Solo subir y bajar volumen cuentan. */
enum class TeclaAlarma { SubirVolumen, BajarVolumen, Otra }

/**
 * Fase de un evento de tecla: [Pulsar] es la primera bajada de una pulsación; [Repetir], cada repetición mientras
 * se mantiene; [Soltar], el final, también si el sistema lo cancela.
 */
enum class FaseTecla { Pulsar, Repetir, Soltar }

/**
 * Qué hacer con un evento de tecla en la pantalla de alarma.
 * @property consumir el evento no sigue su curso: no llega al sistema y no cambia ningún volumen (D-195(2)).
 * @property silenciar hay que silenciar la alarma por la misma ruta que «Silenciar» (D-195(1), BR-096).
 */
data class DecisionTecla(val consumir: Boolean, val silenciar: Boolean)

/**
 * Botones de volumen en la pantalla de alarma (D-195). Guarda, para cada botón, si su pulsación en curso empezó
 * con la alarma sin silenciar y la pantalla a la vista ("capturada").
 * - [FaseTecla.Pulsar] con `aLaVista` y sin `silenciada`: captura la pulsación; `DecisionTecla(true, true)`.
 *   Con `silenciada` o sin `aLaVista`: no la captura; `DecisionTecla(false, false)`.
 * - [FaseTecla.Repetir]: `DecisionTecla(capturada, false)`, aunque la alarma ya esté silenciada (una pulsación
 *   mantenida cuenta como una).
 * - [FaseTecla.Soltar]: `DecisionTecla(capturada, false)`, y la pulsación termina.
 * - [TeclaAlarma.Otra]: siempre `DecisionTecla(false, false)`.
 * Subir y bajar se siguen por separado. `silenciada` es el estado de la app, no si suena (D-195(1)); `aLaVista`
 * es la pantalla de alarma en primer plano, con foco y con la pantalla del móvil encendida (D-195(3)).
 */
class BotonVolumenAlarma {
    /** Teclas cuya pulsación en curso se capturó al pulsarlas. */
    private val capturadas = mutableSetOf<TeclaAlarma>()

    fun alRecibir(tecla: TeclaAlarma, fase: FaseTecla, silenciada: Boolean, aLaVista: Boolean): DecisionTecla {
        if (tecla == TeclaAlarma.Otra) return DecisionTecla(consumir = false, silenciar = false)
        return when (fase) {
            FaseTecla.Pulsar ->
                if (aLaVista && !silenciada) {
                    capturadas += tecla
                    DecisionTecla(consumir = true, silenciar = true)
                } else {
                    capturadas -= tecla
                    DecisionTecla(consumir = false, silenciar = false)
                }
            FaseTecla.Repetir -> DecisionTecla(consumir = tecla in capturadas, silenciar = false)
            FaseTecla.Soltar -> DecisionTecla(consumir = capturadas.remove(tecla), silenciar = false)
        }
    }
}
