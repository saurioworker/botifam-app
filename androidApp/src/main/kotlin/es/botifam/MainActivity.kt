package es.botifam

import android.content.Context
import android.content.Intent
import kotlin.time.Duration.Companion.seconds
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import es.botifam.avisos.Avisos
import es.botifam.avisos.AvisosBotiquinAndroid
import es.botifam.avisos.Notificaciones
import kotlinx.coroutines.launch
import es.botifam.ui.AccionPeticion
import es.botifam.ui.PeticionToma
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import es.botifam.ui.App
import es.botifam.ui.Dependencias

class MainActivity : AppCompatActivity() {
    private lateinit var dependencias: Dependencias

    /** Escala de letra de la app (D-179), desde la primera imagen (P00). */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(PreferenciasAndroid.conTamanoLetra(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as BotiFamApp
        PreferenciasAndroid.fijarFormato(resources.configuration.locales[0])
        val preferencias = PreferenciasAndroid(this)
        val reloj = es.botifam.dominio.comun.RelojDelSistema
        dependencias = Dependencias(
            configuracionInicial = app.configuracionInicial,
            ajustesGrupo = app.ajustesGrupo,
            gestionMiembros = app.gestionMiembros,
            gestionBotiquin = app.gestionBotiquin,
            gestionTratamientos = app.gestionTratamientos,
            gestionTomas = app.gestionTomas,
            gestionAvisos = app.gestionAvisos,
            reloj = reloj,
            permisos = PermisosAndroid(this),
            enlaces = EnlacesAndroid(this),
            preferencias = preferencias,
            compartido = app.estadoUi,
            version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
            presentacionMinima = if (savedInstanceState == null && desdeElIcono(intent)) PRESENTACION_MINIMA else kotlin.time.Duration.ZERO,
        )
        // Al abrir la app el filtro empieza en «Todos» (D-048); en una recreación se conserva.
        if (savedInstanceState == null) app.estadoUi.filtroMiembro.value = null
        atenderPeticion(intent)
        setContent { App(dependencias) }
    }

    /**
     * Al volver a primer plano se recalculan los avisos (ADR-004): un permiso, como el de alarmas
     * exactas, puede haber cambiado sin que cambie ningún dato.
     */
    override fun onResume() {
        super.onResume()
        (application as BotiFamApp).enPrimerPlano = true
        lifecycleScope.launch {
            Avisos.reconciliar(this@MainActivity)
            AvisosBotiquinAndroid.revisar(this@MainActivity)
        }
    }

    override fun onPause() {
        (application as BotiFamApp).enPrimerPlano = false
        super.onPause()
    }

    /**
     * Si la actividad se abre desde el icono de la app (acción MAIN con categoría LAUNCHER). Las notificaciones,
     * los avisos del botiquín y la alarma la abren con un intent explícito sin esa acción (D-204(2)).
     */
    private fun desdeElIcono(intent: Intent?): Boolean =
        intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        atenderPeticion(intent)
    }

    /**
     * «Realizada» u «Omitida» desde una notificación abren la hoja de esa toma en Hoy (D-088); «Posponer», la
     * hoja de posponer o el aviso de que ya no se puede (D-161).
     */
    private fun atenderPeticion(intent: Intent) {
        // Un aviso del botiquín abre el medicamento (D-089).
        intent.getStringExtra(AvisosBotiquinAndroid.EXTRA_MEDICAMENTO)?.let { dependencias.peticionMedicamento.value = it }
        val toma = intent.getStringExtra(Notificaciones.EXTRA_TOMA) ?: return
        val accion = intent.getStringExtra(Notificaciones.EXTRA_ACCION) ?: return
        val pedida = when (accion) {
            Notificaciones.ACCION_REALIZAR -> AccionPeticion.Realizar
            Notificaciones.ACCION_POSPONER -> AccionPeticion.Posponer
            else -> AccionPeticion.Omitir
        }
        dependencias.peticionToma.value = PeticionToma(toma, pedida)
    }

    private companion object {
        /** Tiempo mínimo de la presentación al abrir desde el icono (D-204(1)). */
        val PRESENTACION_MINIMA = 2.seconds
    }
}
