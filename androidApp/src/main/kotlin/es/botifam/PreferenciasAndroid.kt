package es.botifam

import android.app.Activity
import android.app.LocaleManager
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.ActivityCompat
import androidx.core.content.edit
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.LocaleListCompat
import es.botifam.dominio.comun.Formato
import es.botifam.ui.preferencias.AccionIdioma
import es.botifam.ui.preferencias.FONDO_DECORATIVO_POR_DEFECTO
import es.botifam.ui.preferencias.ModoTema
import es.botifam.ui.preferencias.PreferenciasDispositivo
import es.botifam.ui.preferencias.TamanoLetra
import es.botifam.ui.preferencias.accionIdiomaAlArrancar
import es.botifam.ui.preferencias.codigoIdioma
import es.botifam.ui.preferencias.escalaLetra
import java.util.Locale

/**
 * Preferencias de este dispositivo (D-129, D-130, D-179, D-182). El modo claro u oscuro se guarda aquí y se aplica con
 * AppCompat (y, desde Android 12, también a la pantalla de inicio). El idioma lo guarda el sistema (o AppCompat en
 * Android 12 o anterior) y la app guarda una copia aquí, que vuelve a aplicar al arrancar si el sistema la pierde
 * (D-229, [conservarIdioma]). El tamaño de letra se guarda aquí y lo aplican las actividades en `attachBaseContext` con [conTamanoLetra]. El fondo decorativo
 * se guarda aquí, sin recrear la actividad: cada pestaña lo lee al mostrarse (F013).
 */
class PreferenciasAndroid(private val context: Context) : PreferenciasDispositivo {
    private val prefs = context.getSharedPreferences("preferencias", Context.MODE_PRIVATE)

    override fun modoTema(): ModoTema =
        prefs.getString(CLAVE_TEMA, null)?.let { runCatching { ModoTema.valueOf(it) }.getOrNull() } ?: ModoTema.Sistema

    override fun fijarModoTema(modo: ModoTema) {
        prefs.edit { putString(CLAVE_TEMA, modo.name) }
        aplicarModoTema(context, modo)
    }

    override fun idioma(): String? =
        AppCompatDelegate.getApplicationLocales().takeUnless { it.isEmpty }?.get(0)?.language

    /** Guarda también la copia del idioma en "idioma", o la borra con «Idioma del sistema» (D-229(1)). */
    override fun fijarIdioma(codigo: String?) {
        val copia = codigoIdioma(codigo)
        prefs.edit { if (copia == null) remove(CLAVE_IDIOMA) else putString(CLAVE_IDIOMA, copia) }
        AppCompatDelegate.setApplicationLocales(if (codigo == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(codigo))
    }

    override fun tamanoLetra(): TamanoLetra = TamanoLetra.desdeClave(prefs.getString(CLAVE_LETRA, null))

    /**
     * Guarda `nivel.name` en "tamano_letra" y, si `context` es una actividad, `ActivityCompat.recreate`. Si el nivel
     * ya era el guardado no hace nada, para no recrear la pantalla (como el modo y el idioma).
     */
    override fun fijarTamanoLetra(nivel: TamanoLetra) {
        if (nivel == tamanoLetra()) return
        prefs.edit { putString(CLAVE_LETRA, nivel.name) }
        (context as? Activity)?.let(ActivityCompat::recreate)
    }

    /** `prefs.getBoolean("fondo_decorativo", FONDO_DECORATIVO_POR_DEFECTO)` (D-182). */
    override fun fondoDecorativo(): Boolean = prefs.getBoolean(CLAVE_FONDO, FONDO_DECORATIVO_POR_DEFECTO)

    /** `putBoolean("fondo_decorativo", activo)`; no recrea la actividad (F013). */
    override fun fijarFondoDecorativo(activo: Boolean) {
        prefs.edit { putBoolean(CLAVE_FONDO, activo) }
    }

    companion object {
        private const val CLAVE_TEMA = "modo_tema"
        private const val CLAVE_FONDO = "fondo_decorativo"
        private const val CLAVE_ZONA = "zona_horaria"
        private const val CLAVE_LETRA = "tamano_letra"
        private const val CLAVE_IDIOMA = "idioma"

        /**
         * Contexto base de una actividad con la escala de letra de D-179. Con `Normal` devuelve `base`; si no,
         * `base.createConfigurationContext` con `fontScale = escalaLetra(base.resources.configuration.fontScale, nivel)`.
         * Se llama desde `attachBaseContext`, antes de la primera imagen (F012, «Alcance»).
         *
         * La sustitución solo lleva la escala de letra: `Configuration()` deja sin definir todos los campos salvo la
         * escala, que se fija aquí, y `createConfigurationContext` aplica la sustitución sobre la configuración real con
         * `updateFrom`, que ignora los campos sin definir. Así no se fijan el ancho, la orientación, `uiMode` ni el
         * idioma del momento, y AppCompat sigue aplicando el modo y el idioma encima.
         */
        fun conTamanoLetra(base: Context): Context {
            val prefs = base.getSharedPreferences("preferencias", Context.MODE_PRIVATE)
            val nivel = TamanoLetra.desdeClave(prefs.getString(CLAVE_LETRA, null))
            if (nivel == TamanoLetra.Normal) return base
            val sustitucion = Configuration().apply {
                fontScale = escalaLetra(base.resources.configuration.fontScale, nivel)
            }
            return base.createConfigurationContext(sustitucion)
        }

        /**
         * Guarda la zona horaria actual y devuelve la que había guardada antes, para recolocar las tomas
         * eliminadas tras un cambio de zona (D-151).
         */
        fun cambiarZona(context: Context, actual: String): String? {
            val prefs = context.getSharedPreferences("preferencias", Context.MODE_PRIVATE)
            val anterior = prefs.getString(CLAVE_ZONA, null)
            prefs.edit { putString(CLAVE_ZONA, actual) }
            return anterior
        }

        fun guardarZonaSiFalta(context: Context, actual: String) {
            val prefs = context.getSharedPreferences("preferencias", Context.MODE_PRIVATE)
            if (!prefs.contains(CLAVE_ZONA)) prefs.edit { putString(CLAVE_ZONA, actual) }
        }
        private val CODIGOS = PreferenciasDispositivo.IDIOMAS.map { it.first }.toSet()

        /**
         * Aplica D-229(2) al arrancar: lee el primer locale del sistema para la app (`LocaleManagerCompat`) y la copia de
         * "idioma", calcula [accionIdiomaAlArrancar] y la ejecuta (reaplicar con `LocaleManager` en Android 13+ o AppCompat en
         * 12 o anterior; actualizar la copia; o nada). Devuelve la acción. Se llama al principio de `BotiFamApp.onCreate`.
         */
        fun conservarIdioma(context: Context): AccionIdioma {
            val prefs = context.getSharedPreferences("preferencias", Context.MODE_PRIVATE)
            // Sin actividades, AppCompatDelegate no llega al LocaleManager en Android 13+: se usa LocaleManagerCompat.
            val sistema = LocaleManagerCompat.getApplicationLocales(context).takeUnless { it.isEmpty }?.get(0)?.toLanguageTag()
            val accion = accionIdiomaAlArrancar(sistema, prefs.getString(CLAVE_IDIOMA, null))
            when (accion) {
                is AccionIdioma.Reaplicar ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        context.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(accion.codigo)
                    } else {
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(accion.codigo))
                    }
                is AccionIdioma.ActualizarCopia -> prefs.edit { putString(CLAVE_IDIOMA, accion.codigo) }
                AccionIdioma.Nada -> Unit
            }
            return accion
        }

        fun aplicarModoTema(context: Context, modo: ModoTema) {
            AppCompatDelegate.setDefaultNightMode(
                when (modo) {
                    ModoTema.Sistema -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    ModoTema.Claro -> AppCompatDelegate.MODE_NIGHT_NO
                    ModoTema.Oscuro -> AppCompatDelegate.MODE_NIGHT_YES
                },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
                    when (modo) {
                        ModoTema.Sistema -> UiModeManager.MODE_NIGHT_AUTO
                        ModoTema.Claro -> UiModeManager.MODE_NIGHT_NO
                        ModoTema.Oscuro -> UiModeManager.MODE_NIGHT_YES
                    },
                )
            }
        }

        /** Idioma con el que se escriben cantidades y unidades: el de la configuración, o español (D-129). */
        fun fijarFormato(locale: Locale?) {
            Formato.idioma = locale?.language?.takeIf { it in CODIGOS } ?: "es"
        }
    }
}
