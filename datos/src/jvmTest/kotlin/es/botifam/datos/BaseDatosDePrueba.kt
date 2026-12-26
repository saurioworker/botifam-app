package es.botifam.datos

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import es.botifam.datos.db.BotiFamDatabase
import java.util.Properties

fun baseDatosEnMemoria(): BotiFamDatabase {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
    BotiFamDatabase.Schema.create(driver)
    return BotiFamDatabase(driver)
}
