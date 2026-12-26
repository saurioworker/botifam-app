package es.botifam

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri
import es.botifam.ui.acerca.Enlaces

/** [Enlaces] con `Intent.ACTION_VIEW` desde [actividad]; false si no hay ninguna app que abra la dirección. */
class EnlacesAndroid(private val actividad: Activity) : Enlaces {
    // Sin resolveActivity: no necesita <queries> en Android 11+; si no hay destino, startActivity lanza (D-227(4)).
    override fun abrir(direccion: String): Boolean = try {
        actividad.startActivity(Intent(Intent.ACTION_VIEW, direccion.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
