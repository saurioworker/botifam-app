package es.botifam.avisos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import es.botifam.botiFam
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Llega un instante con avisos: se notifican las tomas que siguen pendientes (F010). Aunque el sistema lo
 * emita con retraso, `dePara` recalcula con el estado actual: no avisa de tomas resueltas, pospuestas o
 * eliminadas, ni del recordatorio de una toma ya vencida (D-177, BR-092).
 */
class AvisoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val instante = Avisos.instante(intent) ?: return
        enSegundoPlano {
            // Las alarmas de toma tienen su propio receptor.
            val avisos = context.botiFam.gestionAvisos.dePara(instante, Avisos.alarmaDisponible(context))
                .filter { it.aviso.tipo != es.botifam.dominio.avisos.TipoAviso.Alarma }
            Log.i(TAG, "Aviso de $instante: ${avisos.size} tomas")
            Notificaciones.mostrar(context, avisos)
            Avisos.reconciliar(context)
        }
    }
}

/** Llega la hora de una alarma de toma (D-044, D-047). */
class AlarmaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ms = AlarmaToma.instante(intent) ?: return
        enSegundoPlano { AlarmaToma.sonar(context, ms) }
    }
}

/**
 * «Silenciar» desde la notificación de la alarma (BR-096, D-178(1)). Cualquier acción recibida se trata como
 * «Silenciar», también «Realizada», «Omitida» o «Detener» de una notificación publicada por la versión anterior.
 */
class AccionAlarmaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ms = AlarmaToma.instante(intent) ?: return
        Log.i(TAG, "Acción ${AlarmaToma.accion(intent)} de la alarma de toma: se silencia")
        AlarmaToma.silenciar(context, ms)
    }
}

/**
 * Reinicio, actualización de la app, cambio del permiso de alarmas exactas y cambios de hora o de
 * zona: se completa la ventana y se reconstruyen los avisos (ADR-004, ADR-005).
 */
class SistemaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i(TAG, "Reconstrucción por ${intent.action}")
        enSegundoPlano {
            val tomas = context.botiFam.gestionTomas
            if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
                val anterior = es.botifam.PreferenciasAndroid.cambiarZona(context, java.util.TimeZone.getDefault().id)
                tomas.recolocarPorCambioDeZona(anterior?.let { runCatching { kotlinx.datetime.TimeZone.of(it) }.getOrNull() })
            } else {
                tomas.actualizarVentana()
            }
            Avisos.reconciliar(context)
        }
    }
}

private fun BroadcastReceiver.enSegundoPlano(trabajo: suspend () -> Unit) {
    val resultado = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            trabajo()
        } catch (e: Exception) {
            Log.e(TAG, "Fallo en segundo plano", e)
        } finally {
            resultado.finish()
        }
    }
}
