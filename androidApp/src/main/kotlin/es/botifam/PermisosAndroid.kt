package es.botifam

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import es.botifam.ui.permisos.EstadoPermisos
import es.botifam.ui.permisos.Permiso
import es.botifam.ui.permisos.Permisos

/**
 * Permisos en Android. Debe crearse en `onCreate` de la actividad, antes de que arranque,
 * porque registra los lanzadores de resultados.
 */
class PermisosAndroid(private val actividad: ComponentActivity) : Permisos {
    private var alTerminar: (() -> Unit)? = null

    private val pedirNotificaciones =
        actividad.registerForActivityResult(ActivityResultContracts.RequestPermission()) { pedirAlarmasExactas() }

    private val volverDeAjustesAlarmas =
        actividad.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { terminar() }

    override fun estado() = EstadoPermisos(
        notificaciones = notificacionesConcedidas(),
        alarmasExactas = alarmasExactasConcedidas(),
        pantallaCompleta = pantallaCompletaConcedida(),
    )

    override fun solicitarIniciales(alTerminar: () -> Unit) {
        this.alTerminar = alTerminar
        if (Build.VERSION.SDK_INT >= 33 && !notificacionesConcedidas()) {
            pedirNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            pedirAlarmasExactas()
        }
    }

    /** El permiso de alarmas exactas no tiene diálogo: se concede en una pantalla del sistema (ADR-004). */
    private fun pedirAlarmasExactas() {
        if (Build.VERSION.SDK_INT >= 31 && !alarmasExactasConcedidas()) {
            volverDeAjustesAlarmas.launch(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${actividad.packageName}".toUri()),
            )
        } else {
            terminar()
        }
    }

    private fun terminar() {
        alTerminar?.invoke()
        alTerminar = null
    }

    override fun abrirAjustes(permiso: Permiso) {
        val paquete = actividad.packageName
        val intent = when (permiso) {
            Permiso.Notificaciones ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, paquete)
            Permiso.AlarmasExactas ->
                if (Build.VERSION.SDK_INT >= 31) {
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:$paquete".toUri())
                } else {
                    detallesApp(paquete)
                }
            Permiso.PantallaCompleta ->
                if (Build.VERSION.SDK_INT >= 34) {
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, "package:$paquete".toUri())
                } else {
                    detallesApp(paquete)
                }
        }
        actividad.startActivity(intent)
    }

    private fun detallesApp(paquete: String) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$paquete".toUri())

    private fun notificacionesConcedidas(): Boolean =
        if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(actividad, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            actividad.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        }

    private fun alarmasExactasConcedidas(): Boolean =
        Build.VERSION.SDK_INT < 31 || actividad.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun pantallaCompletaConcedida(): Boolean =
        Build.VERSION.SDK_INT < 34 || actividad.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
}
