package es.botifam.datos.migraciones

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import es.botifam.datos.db.BotiFamDatabase
import java.io.File
import java.nio.file.Files
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Las migraciones conservan los datos del usuario (D-135): se parte del esquema congelado de cada versión. */
class MigracionesTest {
    private val copia = Files.createTempFile("botifam-v1", ".db").toFile()

    @AfterTest
    fun borrar() {
        copia.delete()
    }

    private fun abrirVersion1(): JdbcSqliteDriver = abrirVersion(1)

    private fun abrirVersion(n: Int): JdbcSqliteDriver {
        File("src/commonMain/sqldelight/databases/$n.db").copyTo(copia, overwrite = true)
        return JdbcSqliteDriver("jdbc:sqlite:${copia.absolutePath}", Properties().apply { put("foreign_keys", "true") })
    }

    @Test
    fun de1a2LaFranjaDelGrupoPasaACadaMiembro() {
        val driver = abrirVersion1()
        driver.execute(
            null,
            """INSERT INTO grupo(id, nombre, franja_activa, franja_inicio, franja_fin, escalado_activo, escalado_minutos, antelacion_caducidad_dias)
               VALUES ('g', 'Familia', 1, '22:30', '06:45', 1, 10, 30)""",
            0,
        )
        driver.execute(null, "INSERT INTO miembro(id, grupo_id, nombre, retirado_en) VALUES ('a', 'g', 'Ana', NULL)", 0)
        driver.execute(null, "INSERT INTO miembro(id, grupo_id, nombre, retirado_en) VALUES ('l', 'g', 'Luis', 1000)", 0)

        BotiFamDatabase.Schema.migrate(driver, 1, 2)

        val db = BotiFamDatabase(driver)
        val miembros = db.miembroQueries.todos().executeAsList().sortedBy { it.id }
        assertEquals(listOf("Ana", "Luis"), miembros.map { it.nombre })
        assertEquals(listOf(null, 1000L), miembros.map { it.retirado_en })
        miembros.forEach {
            assertEquals(1L, it.franja_activa)
            assertEquals("22:30", it.franja_inicio)
            assertEquals("06:45", it.franja_fin)
        }
        assertEquals(10L, db.grupoQueries.obtener().executeAsOne().escalado_minutos)
        driver.close()
    }

    @Test
    fun de2a3LasPautasExistentesSeConservanYSeAdmitenFechas() {
        val driver = abrirVersion(2)
        driver.execute(
            null,
            """INSERT INTO grupo(id, nombre, franja_activa, franja_inicio, franja_fin, escalado_activo, escalado_minutos, antelacion_caducidad_dias)
               VALUES ('g', 'Familia', 0, '23:00', '07:00', 0, 15, 30)""",
            0,
        )
        driver.execute(null, "INSERT INTO miembro(id, grupo_id, nombre, retirado_en) VALUES ('a', 'g', 'Ana', NULL)", 0)
        driver.execute(
            null,
            """INSERT INTO medicamento(id, grupo_id, nombre, unidad, concentracion)
               VALUES ('med', 'g', 'Paracetamol', 'comprimido', '1 g')""",
            0,
        )
        driver.execute(
            null,
            """INSERT INTO tratamiento(id, miembro_id, medicamento_id, inicio, fin, finalizado_en, motivo, observaciones, con_alarma)
               VALUES ('t', 'a', 'med', '2026-11-14', NULL, NULL, NULL, NULL, 0)""",
            0,
        )
        driver.execute(null, "INSERT INTO pauta(id, tratamiento_id, vigente, modalidad) VALUES ('p', 't', 1, 'DIARIA')", 0)
        driver.execute(null, "INSERT INTO horario(pauta_id, dia_ciclo, hora, dosis) VALUES ('p', 0, '08:00', 1000)", 0)

        BotiFamDatabase.Schema.migrate(driver, 2, 3)

        val db = BotiFamDatabase(driver)
        assertEquals(listOf("DIARIA"), db.pautaQueries.vigentes().executeAsList().map { it.modalidad })
        assertEquals(listOf("08:00"), db.pautaQueries.horarios().executeAsList().map { it.hora })
        db.pautaQueries.insertarFecha("p", "2026-12-01")
        assertEquals(listOf("2026-12-01"), db.pautaQueries.fechas().executeAsList().map { it.fecha })
        driver.close()
    }

    @Test
    fun de3a4LosTratamientosExistentesNoSonADemanda() {
        val driver = abrirVersion(3)
        driver.execute(
            null,
            """INSERT INTO grupo(id, nombre, franja_activa, franja_inicio, franja_fin, escalado_activo, escalado_minutos, antelacion_caducidad_dias)
               VALUES ('g', 'Familia', 0, '23:00', '07:00', 0, 15, 30)""",
            0,
        )
        driver.execute(null, "INSERT INTO miembro(id, grupo_id, nombre) VALUES ('a', 'g', 'Ana')", 0)
        driver.execute(null, "INSERT INTO medicamento(id, grupo_id, nombre, unidad) VALUES ('med', 'g', 'Aspirina', 'comprimido')", 0)
        driver.execute(null, "INSERT INTO tratamiento(id, miembro_id, medicamento_id, inicio, con_alarma) VALUES ('t', 'a', 'med', '2026-11-14', 1)", 0)

        BotiFamDatabase.Schema.migrate(driver, 3, 4)

        val t = BotiFamDatabase(driver).tratamientoQueries.todos().executeAsOne()
        assertEquals(0L, t.a_demanda)
        assertEquals(1L, t.con_alarma)
        driver.close()
    }

    @Test
    fun de4a5LasTomasExistentesNoEstanPospuestasYBorrarUnaPospuestaDejaSuMarca() {
        val driver = abrirVersion(4)
        driver.execute(
            null,
            """INSERT INTO grupo(id, nombre, franja_activa, franja_inicio, franja_fin, escalado_activo, escalado_minutos, antelacion_caducidad_dias)
               VALUES ('g', 'Familia', 0, '23:00', '07:00', 0, 15, 30)""",
            0,
        )
        driver.execute(null, "INSERT INTO miembro(id, grupo_id, nombre) VALUES ('a', 'g', 'Ana')", 0)
        driver.execute(null, "INSERT INTO medicamento(id, grupo_id, nombre, unidad) VALUES ('med', 'g', 'Aspirina', 'comprimido')", 0)
        driver.execute(null, "INSERT INTO tratamiento(id, miembro_id, medicamento_id, inicio, con_alarma) VALUES ('t', 'a', 'med', '2026-11-14', 0)", 0)
        driver.execute(
            null,
            """INSERT INTO toma(id, tratamiento_id, previsto, dosis, unidad, estado, hora_real, stock_indicado, apunte)
               VALUES ('x', 't', 1000, 1000, 'comprimido', 'Pendiente', NULL, 0, '38 °C')""",
            0,
        )

        BotiFamDatabase.Schema.migrate(driver, 4, 5)

        val db = BotiFamDatabase(driver)
        val toma = db.tomaQueries.todas().executeAsOne()
        assertEquals(1000L, toma.previsto)
        assertEquals("38 °C", toma.apunte)
        assertEquals(null, toma.previsto_pauta)
        // Tras migrar, el disparador deja la hora de la pauta de una toma pospuesta borrada (D-160).
        db.tomaQueries.cambiarPrevisto(5000L, 1000L, "x")
        db.tomaQueries.borrar("x")
        assertEquals(listOf("t" to 1000L), db.tomaBorradaQueries.todas().executeAsList().map { it.tratamiento_id to it.previsto })
        driver.close()
    }
}
