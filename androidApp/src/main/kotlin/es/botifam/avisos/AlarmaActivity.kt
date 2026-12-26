package es.botifam.avisos

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import es.botifam.PreferenciasAndroid
import es.botifam.botiFam
import es.botifam.dominio.avisos.TomaEnAlarma
import es.botifam.ui.alarma.AlarmaViewModel
import es.botifam.ui.alarma.BotonVolumenAlarma
import es.botifam.ui.alarma.FaseTecla
import es.botifam.ui.alarma.PantallaAlarma
import es.botifam.ui.alarma.TeclaAlarma
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Instant

/**
 * Pantalla de alarma (P21) sobre el bloqueo; enciende la pantalla (D-045). Las tarjetas son las tomas que lista
 * la notificación y siguen pendientes con su hora (D-178(8)); se quedan en la pantalla al resolverse, que solo se
 * cierra con «Cerrar» o «Atrás» (D-178(3)). «Atrás» no silencia.
 */
class AlarmaActivity : AppCompatActivity() {
    /** Escala de letra de la app (D-179), desde la primera imagen sobre el bloqueo. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(PreferenciasAndroid.conTamanoLetra(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Iconos de las barras según el tema de la app, también sobre el bloqueo, como MainActivity (SV-7, #45).
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        val ms = intent.getLongExtra(AlarmaToma.EXTRA_INSTANTE, -1L).takeIf { it > 0 } ?: AlarmaToma.instante(intent)
        if (ms == null) {
            finish()
            return
        }
        instante = ms
        val app = botiFam
        // Recreada (tema, idioma, tamaño de letra) o restaurada tras la muerte del proceso: conserva las tarjetas
        // que mostraba aunque la notificación ya se haya retirado; solo se cierra con «Cerrar» o «Atrás» (D-178(3)).
        val guardadas = savedInstanceState?.let(::leerMostradas)
        if (guardadas != null) {
            mostrar(ms, guardadas)
            return
        }
        val leida = AlarmaToma.leer(this, ms)
        if (leida == null) {
            // Sin notificación en la bandeja, o de la versión anterior (sin lista): no hay nada que mostrar.
            AlarmaToma.retirarSinLista(this, ms)
            finish()
            return
        }
        lifecycleScope.launch {
            val mostradas = app.gestionAvisos.abrirAlarma(leida.first)
            if (mostradas.isEmpty()) {
                finish()
                return@launch
            }
            mostrar(ms, mostradas)
        }
    }

    private var mostradas: List<TomaEnAlarma>? = null

    /** Instante de la notificación de alarma que muestra la pantalla (el `ms` de `onCreate`). */
    private var instante: Long = -1L

    /** Modelo de la pantalla; nulo hasta que se muestran las tarjetas (sin modelo, el volumen actúa como siempre). */
    private var modelo: AlarmaViewModel? = null

    private val volumen = BotonVolumenAlarma()

    /**
     * Botones de volumen (D-195): con la alarma sin silenciar y la pantalla a la vista, la primera pulsación silencia
     * por la misma ruta que «Silenciar» y se consume entera (bajada, repeticiones y soltar), sin cambiar ningún
     * volumen. Si no, la tecla sigue su curso. Se trata aquí, antes que Compose y que `PhoneWindow`.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val tecla = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> TeclaAlarma.SubirVolumen
            KeyEvent.KEYCODE_VOLUME_DOWN -> TeclaAlarma.BajarVolumen
            else -> TeclaAlarma.Otra
        }
        val fase = when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) FaseTecla.Pulsar else FaseTecla.Repetir
            KeyEvent.ACTION_UP -> FaseTecla.Soltar
            else -> null
        }
        if (tecla == TeclaAlarma.Otra || fase == null) return super.dispatchKeyEvent(event)
        val vm = modelo
        val encendida = getSystemService(PowerManager::class.java)?.isInteractive ?: true
        val decision = volumen.alRecibir(
            tecla, fase,
            silenciada = instante in AlarmaToma.silenciadas.value,
            aLaVista = vm != null && hasWindowFocus() && encendida,
        )
        if (decision.silenciar) vm?.silenciar()
        return if (decision.consumir) true else super.dispatchKeyEvent(event)
    }

    private fun mostrar(ms: Long, mostradas: List<TomaEnAlarma>) {
        this.mostradas = mostradas
        val vm = modelo(ms, mostradas)
        modelo = vm
        // La hoja de posponer lleva el fondo decorativo si el usuario lo tiene activado (D-214(1)).
        val fondo = es.botifam.PreferenciasAndroid(this).fondoDecorativo()
        setContent { PantallaAlarma(vm, botiFam.reloj.zona(), fondoDecorativo = fondo, alCerrar = ::finish) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val m = mostradas ?: return
        outState.putStringArray(GUARDADAS_IDS, m.map { it.tomaId }.toTypedArray())
        outState.putLongArray(GUARDADAS_PREVISTOS, m.map { it.previsto.toEpochMilliseconds() }.toLongArray())
    }

    private fun leerMostradas(estado: Bundle): List<TomaEnAlarma>? {
        val ids = estado.getStringArray(GUARDADAS_IDS) ?: return null
        val previstos = estado.getLongArray(GUARDADAS_PREVISTOS) ?: return null
        if (ids.size != previstos.size) return null
        return ids.indices.map { TomaEnAlarma(ids[it], Instant.fromEpochMilliseconds(previstos[it])) }
    }

    private fun modelo(ms: Long, mostradas: List<TomaEnAlarma>): AlarmaViewModel {
        val app = botiFam
        val contexto = applicationContext // no la actividad: el ViewModel puede sobrevivirla
        val fabrica = viewModelFactory {
            initializer {
                // Ámbito del ViewModel y no de la actividad: sobrevive a la recreación y se cancela al destruirse
                // el ViewModel (`addCloseable`).
                val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                val silenciada = AlarmaToma.silenciadas.map { ms in it }
                    .stateIn(ambito, SharingStarted.WhileSubscribed(), ms in AlarmaToma.silenciadas.value)
                AlarmaViewModel(
                    app.gestionTomas, app.gestionTratamientos, app.gestionAvisos, app.reloj.zona(), mostradas, silenciada,
                    alSilenciar = { AlarmaToma.silenciar(contexto, ms) },
                ).also { it.addCloseable { ambito.cancel() } }
            }
        }
        return ViewModelProvider(this, fabrica)[AlarmaViewModel::class.java]
    }

    private companion object {
        const val GUARDADAS_IDS = "es.botifam.alarma.mostradas.ids"
        const val GUARDADAS_PREVISTOS = "es.botifam.alarma.mostradas.previstos"
    }
}
