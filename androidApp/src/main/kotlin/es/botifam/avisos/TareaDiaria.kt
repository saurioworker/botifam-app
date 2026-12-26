package es.botifam.avisos

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.botifam.botiFam
import java.util.concurrent.TimeUnit

/** Tarea diaria: completa la ventana y reprograma los avisos aunque la app no se abra (ADR-002, ADR-004). */
class TareaDiaria(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Log.i(TAG, "Tarea diaria")
        applicationContext.botiFam.gestionTomas.actualizarVentana()
        Avisos.reconciliar(applicationContext)
        // Una caducidad próxima aparece con el paso del tiempo (D-089).
        AvisosBotiquinAndroid.revisar(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NOMBRE = "tarea-diaria"

        fun programar(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NOMBRE, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<TareaDiaria>(1, TimeUnit.DAYS).build(),
            )
        }
    }
}
