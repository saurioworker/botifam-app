package es.botifam.avisos

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import es.botifam.PreferenciasAndroid
import es.botifam.botiFam
import es.botifam.dominio.avisos.AlarmaDeToma
import es.botifam.dominio.avisos.TomaEnAlarma
import es.botifam.dominio.avisos.TomaEnPantalla
import es.botifam.ui.alarma.AlarmaViewModel
import es.botifam.ui.alarma.BotonVolumenAlarma
import es.botifam.ui.alarma.FaseTecla
import es.botifam.ui.alarma.PantallaAlarma
import es.botifam.ui.alarma.TeclaAlarma
import es.botifam.ui.comun.LocalReenvioTeclas
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlin.time.Instant

/**
 * Pantalla de alarma (P21) sobre el bloqueo; enciende la pantalla (D-045). Muestra a la vez las tomas pendientes de
 * todas las notificaciones de alarma de la bandeja (D-234(1)), sea cual sea la que se tocó (UX-38), y añade las de
 * cada alarma que suena con la pantalla abierta (D-234(4)). Las tarjetas se quedan en la pantalla al resolverse, que
 * solo se cierra con «Cerrar» o «Atrás» (D-178(3)). «Atrás» no silencia.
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
        val app = botiFam
        // Recreada (tema, idioma, tamaño de letra) o restaurada tras la muerte del proceso: conserva las tarjetas
        // que mostraba aunque la notificación ya se haya retirado; solo se cierra con «Cerrar» o «Atrás» (D-178(3)).
        val guardado = savedInstanceState?.let(::leerGuardado)
        if (guardado != null) {
            // La notificación visible manda; el estado guardado solo cuenta para las ya retiradas (#15).
            AlarmaToma.leerTodas(this)
            AlarmaToma.recordarSilenciadas(this, guardado.silenciadas)
            mostrar(guardado.mostradas)
            return
        }
        // Tocar cualquier notificación abre todas las alarmas, por instante (D-234(1), (4); plan, P2A).
        val visibles = AlarmaToma.leerTodas(this)
        if (visibles.isEmpty()) {
            // Sin notificación en la bandeja, o de la versión anterior (sin lista): no hay nada que mostrar.
            finish()
            return
        }
        lifecycleScope.launch {
            var mostradas = emptyList<TomaEnPantalla>()
            for (a in visibles) {
                val pendientes = app.gestionAvisos.abrirAlarma(a.listadas)
                mostradas = AlarmaDeToma.anadir(mostradas, Instant.fromEpochMilliseconds(a.instante), pendientes).mostradas
            }
            if (mostradas.isEmpty()) {
                finish()
                return@launch
            }
            mostrar(mostradas)
        }
    }

    /**
     * Con la pantalla abierta (`singleTop`), tocar otra notificación o su aviso de pantalla completa trae aquí el intent
     * nuevo; se vuelve a leer la bandeja (D-234(1), (4)).
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        reconciliar()
    }

    /** Modelo de la pantalla; nulo hasta que se muestran las tarjetas (sin modelo, el volumen actúa como siempre). */
    private var modelo: AlarmaViewModel? = null

    /** Una sola instancia para la pantalla y las ventanas de diálogo: mantener pulsado cuenta como una (D-195(2)). */
    private val volumen = BotonVolumenAlarma()

    /**
     * Botones de volumen (D-195, D-234(3), (7), (14)): con alguna alarma de la pantalla sin silenciar y la ventana que
     * recibe la tecla a la vista, la primera pulsación silencia todas las alarmas de la pantalla, también durante el
     * medio segundo sin toques, y se consume entera (bajada, repeticiones y soltar), sin cambiar ningún volumen. Si no,
     * la tecla sigue su curso. `conFoco`, si la ventana que la recibe (la pantalla o un diálogo suyo) tiene el foco.
     * Devuelve si la consume.
     */
    private fun tratarTecla(event: KeyEvent, conFoco: Boolean): Boolean {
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
        if (tecla == TeclaAlarma.Otra || fase == null) return false
        val vm = modelo
        val encendida = getSystemService(PowerManager::class.java)?.isInteractive ?: true
        val decision = volumen.alRecibir(
            tecla, fase,
            silenciada = vm?.todasSilenciadas() ?: false,
            aLaVista = vm != null && conFoco && encendida,
        )
        if (decision.silenciar) vm?.silenciarConVolumen()
        return decision.consumir
    }

    /** Se trata aquí, antes que Compose y que `PhoneWindow` (D-195). */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        tratarTecla(event, hasWindowFocus()) || super.dispatchKeyEvent(event)

    private fun mostrar(mostradas: List<TomaEnPantalla>) {
        val vm = modelo(mostradas)
        modelo = vm
        // La hoja de posponer lleva el fondo decorativo si el usuario lo tiene activado (D-214(1)).
        val fondo = es.botifam.PreferenciasAndroid(this).fondoDecorativo()
        setContent {
            // La hoja de posponer y su selector de hora pasan aquí las teclas de su ventana (D-234(7)).
            CompositionLocalProvider(LocalReenvioTeclas provides ::tratarTecla) {
                PantallaAlarma(vm, botiFam.reloj.zona(), fondoDecorativo = fondo, alCerrar = ::finish)
            }
        }
        // Cada vuelta a primer plano vuelve a leer la bandeja, por las alarmas que sonaron con la pantalla detenida; y
        // cada alarma que suena con la pantalla en primer plano se añade con los datos de su aviso, sin esperar a que su
        // notificación figure en la bandeja: la tarjeta llega aunque el aviso de pantalla completa no relance la
        // actividad con el móvil en uso (D-234(1), (4)). La relectura se hace ya suscrita: una alarma que suene entre
        // las dos cosas llega por el flujo, aunque su notificación aún no figure en la bandeja; si llega por las dos
        // vías, no se duplica (#68).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                AlarmaToma.llegadas.onSubscription { reconciliar() }.collect { llegada -> anadirLlegada(llegada) }
            }
        }
    }

    /** Añade a la pantalla las alarmas visibles, por instante; las que ya muestra no cambian (D-234(4), (8), (9)). */
    private fun reconciliar() {
        val vm = modelo ?: return
        AlarmaToma.leerTodas(this).forEach { vm.anadirAlarma(Instant.fromEpochMilliseconds(it.instante), it.listadas) }
    }

    /** Añade la alarma que acaba de sonar; si ya se muestra, no cambia nada (D-234(1), (4)). */
    private fun anadirLlegada(llegada: AlarmaToma.AlarmaVisible) {
        modelo?.anadirAlarma(Instant.fromEpochMilliseconds(llegada.instante), llegada.listadas)
    }

    /** Guarda, por tarjeta y en orden, la toma, la hora listada y su alarma, y las alarmas silenciadas de la pantalla (#15). */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val m = modelo?.mostradas?.value ?: return
        val alarmas = m.map { it.alarma.toEpochMilliseconds() }
        outState.putStringArray(GUARDADAS_IDS, m.map { it.toma.tomaId }.toTypedArray())
        outState.putLongArray(GUARDADAS_PREVISTOS, m.map { it.toma.previsto.toEpochMilliseconds() }.toLongArray())
        outState.putLongArray(GUARDADAS_ALARMAS, alarmas.toLongArray())
        val silenciadas = AlarmaToma.silenciadas.value
        outState.putLongArray(GUARDADAS_SILENCIADAS, alarmas.distinct().filter { it in silenciadas }.toLongArray())
    }

    /** Estado guardado de la pantalla: sus tarjetas y los instantes de alarma silenciados. */
    private class Guardado(val mostradas: List<TomaEnPantalla>, val silenciadas: List<Long>)

    private fun leerGuardado(estado: Bundle): Guardado? {
        val ids = estado.getStringArray(GUARDADAS_IDS) ?: return null
        val previstos = estado.getLongArray(GUARDADAS_PREVISTOS) ?: return null
        val alarmas = estado.getLongArray(GUARDADAS_ALARMAS) ?: return null
        if (ids.size != previstos.size || ids.size != alarmas.size) return null
        val mostradas = ids.indices.map {
            TomaEnPantalla(TomaEnAlarma(ids[it], Instant.fromEpochMilliseconds(previstos[it])), Instant.fromEpochMilliseconds(alarmas[it]))
        }
        return Guardado(mostradas, estado.getLongArray(GUARDADAS_SILENCIADAS)?.toList().orEmpty())
    }

    private fun modelo(mostradas: List<TomaEnPantalla>): AlarmaViewModel {
        val app = botiFam
        val contexto = applicationContext // no la actividad: el ViewModel puede sobrevivirla
        val fabrica = viewModelFactory {
            initializer {
                AlarmaViewModel(
                    app.gestionTomas, app.gestionTratamientos, app.gestionAvisos, app.reloj.zona(),
                    iniciales = mostradas,
                    silenciadas = AlarmaToma.silenciadas.map { s -> s.map(Instant::fromEpochMilliseconds).toSet() },
                    alSilenciar = { instantes -> instantes.forEach { AlarmaToma.silenciar(contexto, it.toEpochMilliseconds()) } },
                )
            }
        }
        return ViewModelProvider(this, fabrica)[AlarmaViewModel::class.java]
    }

    private companion object {
        const val GUARDADAS_IDS = "es.botifam.alarma.mostradas.ids"
        const val GUARDADAS_PREVISTOS = "es.botifam.alarma.mostradas.previstos"
        const val GUARDADAS_ALARMAS = "es.botifam.alarma.mostradas.alarmas"
        const val GUARDADAS_SILENCIADAS = "es.botifam.alarma.silenciadas"
    }
}
