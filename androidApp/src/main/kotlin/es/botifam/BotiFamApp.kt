package es.botifam

import android.app.Application
import android.content.Context
import es.botifam.avisos.Avisos
import es.botifam.ui.preferencias.AccionIdioma
import java.util.Locale
import es.botifam.avisos.AvisosBotiquinAndroid
import es.botifam.datos.avisos.RepositorioMarcasAvisoSql
import es.botifam.dominio.avisos.GestionAvisosBotiquin
import es.botifam.avisos.Notificaciones
import es.botifam.avisos.TareaDiaria
import es.botifam.dominio.avisos.GestionAvisos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import es.botifam.datos.botiquin.RepositorioBotiquinSql
import es.botifam.datos.crearBaseDatos
import es.botifam.datos.grupo.RepositorioGrupoSql
import es.botifam.datos.miembros.RepositorioMiembrosSql
import es.botifam.datos.tomas.RepositorioTomasSql
import es.botifam.datos.tratamientos.RepositorioTratamientosSql
import es.botifam.dominio.comun.RelojDelSistema
import es.botifam.dominio.botiquin.GestionBotiquin
import es.botifam.dominio.comun.GeneradorUuid
import es.botifam.dominio.grupo.AjustesGrupo
import es.botifam.dominio.grupo.ConfiguracionInicial
import es.botifam.dominio.miembros.GestionMiembros
import es.botifam.dominio.tomas.GestionTomas
import es.botifam.dominio.tratamientos.GestionTratamientos
import es.botifam.dominio.tratamientos.TratamientosVinculados
import kotlinx.coroutines.Dispatchers

/** Contenedor de dependencias manual (ADR-006): cada pieza se crea una sola vez por proceso. */
class BotiFamApp : Application() {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Estado de la interfaz que sobrevive a la recreación de la actividad (filtro y peticiones). */
    val estadoUi = es.botifam.ui.EstadoCompartido()

    /** Un cambio de idioma con el proceso vivo cambia también el formato de las notificaciones (D-131). */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        PreferenciasAndroid.fijarFormato(newConfig.locales[0])
    }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        // Antes que nada, recupera el idioma si el sistema lo ha perdido (p. ej., tras reiniciar el teléfono, D-229(2)).
        val accionIdioma = PreferenciasAndroid.conservarIdioma(this)
        PreferenciasAndroid.aplicarModoTema(this, PreferenciasAndroid(this).modoTema())
        // Al reaplicar, la configuración aún tiene el idioma del sistema hasta onConfigurationChanged: el formato
        // de cantidades y fechas (D-131) se fija ya con el idioma reaplicado.
        PreferenciasAndroid.fijarFormato(
            (accionIdioma as? AccionIdioma.Reaplicar)?.let { Locale.forLanguageTag(it.codigo) } ?: resources.configuration.locales[0],
        )
        // Zona de referencia para recolocar las tomas eliminadas si cambia (D-151). Solo se guarda la
        // primera vez: si el proceso arranca por el aviso de cambio de zona, el receptor necesita la anterior.
        PreferenciasAndroid.guardarZonaSiFalta(this, java.util.TimeZone.getDefault().id)
        Notificaciones.crearCanales(this)
        TareaDiaria.programar(this)
        // Mientras el proceso vive, cualquier cambio en tomas, tratamientos, ajustes o miembros (su franja
        // de alarma, D-146) recalcula los avisos (ADR-004, BR-092); los cambios seguidos se agrupan.
        alcance.launch {
            combine(
                repositorioTomas.observar(), repositorioTratamientos.observar(), repositorioGrupo.observar(), repositorioMiembros.observar(),
            ) { _, _, _, _ -> }
                .debounce(800)
                .collect { Avisos.reconciliar(this@BotiFamApp) }
        }
        // Los avisos del botiquín se revisan ante cualquier cambio de medicamentos, envases o antelación (D-089).
        alcance.launch {
            combine(repositorioBotiquin.observarMedicamentos(), repositorioBotiquin.observarEnvases(), repositorioGrupo.observar()) { _, _, _ -> }
                .debounce(800)
                .collect { AvisosBotiquinAndroid.revisar(this@BotiFamApp) }
        }
    }

    val baseDatos by lazy { crearBaseDatos(this) }
    val repositorioGrupo by lazy { RepositorioGrupoSql(baseDatos, Dispatchers.IO) }
    val configuracionInicial by lazy { ConfiguracionInicial(repositorioGrupo, GeneradorUuid) }
    val ajustesGrupo by lazy { AjustesGrupo(repositorioGrupo) }
    val repositorioMiembros by lazy { RepositorioMiembrosSql(baseDatos, Dispatchers.IO) }
    val repositorioBotiquin by lazy { RepositorioBotiquinSql(baseDatos, Dispatchers.IO) }
    val repositorioTratamientos by lazy { RepositorioTratamientosSql(baseDatos, Dispatchers.IO, GeneradorUuid) }
    private val vinculados by lazy {
        TratamientosVinculados(repositorioTratamientos, repositorioMiembros, repositorioBotiquin, RelojDelSistema, repositorioTomas)
    }
    val gestionMiembros by lazy {
        GestionMiembros(repositorioMiembros, repositorioGrupo, vinculados, GeneradorUuid, RelojDelSistema)
    }
    val gestionBotiquin by lazy {
        GestionBotiquin(repositorioBotiquin, repositorioGrupo, vinculados, GeneradorUuid, RelojDelSistema)
    }
    val gestionTratamientos by lazy {
        GestionTratamientos(repositorioTratamientos, repositorioMiembros, repositorioBotiquin, GeneradorUuid, RelojDelSistema)
    }
    val repositorioTomas by lazy { RepositorioTomasSql(baseDatos, Dispatchers.IO) }
    val gestionTomas by lazy {
        GestionTomas(repositorioTomas, repositorioTratamientos, repositorioBotiquin, GeneradorUuid, RelojDelSistema)
    }
    val reloj = RelojDelSistema

    /** La actividad principal está en primer plano: los avisos del botiquín no se notifican (D-115). */
    @Volatile var enPrimerPlano = false
    val gestionAvisosBotiquin by lazy {
        GestionAvisosBotiquin(repositorioBotiquin, repositorioGrupo, RepositorioMarcasAvisoSql(baseDatos, Dispatchers.IO), RelojDelSistema)
    }
    val gestionAvisos by lazy {
        GestionAvisos(repositorioTomas, repositorioTratamientos, repositorioMiembros, repositorioBotiquin, repositorioGrupo, RelojDelSistema)
    }
}

val Context.botiFam: BotiFamApp get() = applicationContext as BotiFamApp
