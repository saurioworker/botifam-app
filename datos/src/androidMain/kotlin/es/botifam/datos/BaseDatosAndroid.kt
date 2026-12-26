package es.botifam.datos

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import es.botifam.datos.db.BotiFamDatabase

/**
 * Crea la base de datos de la app. Debe llamarse una sola vez por proceso (ADR-003):
 * modo WAL y claves foráneas activadas en cada conexión.
 */
fun crearBaseDatos(context: Context): BotiFamDatabase {
    val driver = AndroidSqliteDriver(
        schema = BotiFamDatabase.Schema,
        context = context,
        name = "botifam.db",
        callback = object : AndroidSqliteDriver.Callback(BotiFamDatabase.Schema) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                super.onConfigure(db)
                db.setForeignKeyConstraintsEnabled(true)
                db.enableWriteAheadLogging()
            }
        },
    )
    return BotiFamDatabase(driver)
}
