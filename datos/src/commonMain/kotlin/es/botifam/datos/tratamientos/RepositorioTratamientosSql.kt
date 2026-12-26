package es.botifam.datos.tratamientos

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import es.botifam.datos.db.BotiFamDatabase
import es.botifam.datos.db.Horario as FilaHorario
import es.botifam.datos.db.Pauta as FilaPauta
import es.botifam.datos.db.Pauta_fecha as FilaFecha
import es.botifam.datos.db.Suspension as FilaSuspension
import es.botifam.datos.db.Tratamiento as FilaTratamiento
import es.botifam.dominio.botiquin.Cantidad
import es.botifam.dominio.comun.GeneradorIds
import es.botifam.dominio.tratamientos.Horario
import es.botifam.dominio.tratamientos.Pauta
import es.botifam.dominio.tratamientos.PautaProgramada
import es.botifam.dominio.tratamientos.Suspension
import es.botifam.dominio.tratamientos.RepositorioTratamientos
import es.botifam.dominio.tratamientos.Tratamiento
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

class RepositorioTratamientosSql(
    private val db: BotiFamDatabase,
    private val io: CoroutineContext,
    private val ids: GeneradorIds,
) : RepositorioTratamientos {
    private val t get() = db.tratamientoQueries
    private val p get() = db.pautaQueries
    private val s get() = db.suspensionQueries

    override fun observar(): Flow<List<Tratamiento>> = combine(
        t.todos().asFlow().mapToList(io),
        p.vigentes().asFlow().mapToList(io),
        p.programadas().asFlow().mapToList(io),
        combine(p.horarios().asFlow().mapToList(io), p.fechas().asFlow().mapToList(io), ::Pair),
        s.todas().asFlow().mapToList(io),
    ) { filas, vigentes, programadas, (horarios, fechas), suspensiones -> componer(filas, vigentes, programadas, horarios, fechas, suspensiones) }

    override suspend fun todos(): List<Tratamiento> = withContext(io) {
        componer(
            t.todos().executeAsList(), p.vigentes().executeAsList(), p.programadas().executeAsList(), p.horarios().executeAsList(),
            p.fechas().executeAsList(), s.todas().executeAsList(),
        )
    }

    override suspend fun actualizarDescriptivos(id: String, motivo: String?, observaciones: String?, conAlarma: Boolean): Unit = withContext(io) {
        t.actualizarDescriptivos(motivo, observaciones, if (conAlarma) 1L else 0L, id)
    }

    override suspend fun cambiarFin(id: String, fin: LocalDate?, borrarDesde: Instant?): Unit = withContext(io) {
        db.transaction {
            t.cambiarFin(fin?.toString(), id)
            borrarDesde?.let { db.tomaQueries.borrarPendientesDesde(id, it.toEpochMilliseconds()) }
        }
    }

    override suspend fun cambiarPauta(id: String, pauta: Pauta, desde: Instant, omitirAtrasadas: Boolean): Unit = withContext(io) {
        db.transaction {
            p.borrarDe(id, 0)
            p.borrarDe(id, 1)
            insertarPauta(id, pauta)
            // Antes de borrar: las marcas de tomas pospuestas desde el cambio desaparecen (D-160, F009).
            db.tomaQueries.quitarMarcasPospuestasDesde(id, desde.toEpochMilliseconds())
            db.tomaQueries.borrarPendientesDesde(id, desde.toEpochMilliseconds())
            if (omitirAtrasadas) db.tomaQueries.omitirPendientes(id)
        }
    }

    override suspend fun programarPauta(id: String, programada: PautaProgramada): Unit = withContext(io) {
        db.transaction {
            p.borrarDe(id, 0)
            insertarPauta(id, programada.pauta, programada.desde)
            db.tomaQueries.quitarMarcasPospuestasDesde(id, programada.desde.toEpochMilliseconds())
            db.tomaQueries.borrarPendientesDesde(id, programada.desde.toEpochMilliseconds())
        }
    }

    override suspend fun cancelarProgramada(id: String): Unit = withContext(io) {
        val desde = p.programadas().executeAsList().firstOrNull { it.tratamiento_id == id }?.efectiva_desde ?: return@withContext
        db.transaction {
            p.borrarDe(id, 0)
            db.tomaQueries.borrarPendientesDesde(id, desde)
        }
    }

    override suspend fun promoverProgramada(id: String): Unit = withContext(io) {
        db.transaction {
            p.borrarDe(id, 1)
            p.hacerVigente(id)
        }
    }

    override suspend fun suspender(id: String, suspension: Suspension): Unit = withContext(io) {
        db.transaction {
            s.insertar(
                suspension.id, id, suspension.desde.toEpochMilliseconds(), suspension.hasta?.toString(),
                suspension.primeraToma?.toEpochMilliseconds(), suspension.reanudadaEn?.toEpochMilliseconds(),
            )
            db.tomaQueries.borrarPendientesDesde(id, suspension.desde.toEpochMilliseconds())
        }
    }

    override suspend fun cancelarSuspension(id: String, suspensionId: String): Unit = withContext(io) {
        s.borrar(suspensionId, id)
    }

    override suspend fun reanudar(id: String, suspensionId: String, en: Instant, primeraToma: Instant?): Unit = withContext(io) {
        db.transaction {
            s.reanudar(en.toEpochMilliseconds(), primeraToma?.toEpochMilliseconds(), suspensionId, id)
            db.tomaQueries.borrarPendientesDesde(id, en.toEpochMilliseconds())
        }
    }

    override suspend fun finalizar(id: String, en: Instant): Unit = withContext(io) {
        db.transaction {
            t.finalizar(en.toEpochMilliseconds(), id)
            db.tomaQueries.borrarPendientesDesde(id, en.toEpochMilliseconds())
        }
    }

    /** Borrado en una transacción y en orden explícito, sin depender de la cascada (BR-027a, ADR-003). */
    override suspend fun eliminar(id: String): Unit = withContext(io) {
        db.transaction {
            // No existe o es «a demanda»: no se toca nada, tampoco sus tomas.
            if (t.todos().executeAsList().none { it.id == id && it.a_demanda == 0L }) return@transaction
            // Tomas antes que marcas: el disparador toma_pospuesta_borrada inserta marcas al borrarlas (D-160).
            db.tomaQueries.borrarConsumosDeTratamiento(id)
            db.tomaQueries.borrarDeTratamiento(id)
            db.tomaBorradaQueries.borrarDeTratamiento(id)
            s.borrarDeTratamiento(id)
            p.borrarDe(id, 0)
            p.borrarDe(id, 1)
            t.borrar(id)
        }
    }

    override suspend fun insertar(tratamiento: Tratamiento): Unit = withContext(io) {
        db.transaction {
            with(tratamiento) {
                t.insertar(
                    id, miembroId, medicamentoId, inicio.toString(), fin?.toString(), finalizadoEn?.toEpochMilliseconds(),
                    motivo, observaciones, if (conAlarma) 1L else 0L, if (aDemanda) 1L else 0L,
                )
            }
            insertarPauta(tratamiento.id, tratamiento.pauta)
        }
    }

    /** Inserta una pauta: vigente si `desde` es nulo; programada desde ese instante si no (ADR-007). */
    private fun insertarPauta(tratamientoId: String, pauta: Pauta, desde: Instant? = null) {
        val id = ids.nuevo()
        val vigente = if (desde == null) 1L else 0L
        val efectiva = desde?.toEpochMilliseconds()
        fun horarios(lista: List<Horario>, dia: Long = 0) =
            lista.forEach { p.insertarHorario(id, dia, it.hora.aTexto(), it.dosis.milesimas) }
        when (pauta) {
            is Pauta.HorariosDiarios -> {
                p.insertarPauta(id, tratamientoId, vigente, efectiva, DIARIA, null, null, null, null, null, null)
                horarios(pauta.horarios)
            }
            is Pauta.DiasSemana -> {
                val mascara = pauta.dias.fold(0L) { m, d -> m or (1L shl (d.ordinal)) }
                p.insertarPauta(id, tratamientoId, vigente, efectiva, SEMANAL, mascara, null, null, null, null, null)
                horarios(pauta.horarios)
            }
            is Pauta.Intervalo -> p.insertarPauta(
                id, tratamientoId, vigente, efectiva, INTERVALO, null, pauta.minutos.toLong(), pauta.dosis.milesimas,
                pauta.primeraToma.toEpochMilliseconds(), null, null,
            )
            is Pauta.Ciclo -> {
                p.insertarPauta(id, tratamientoId, vigente, efectiva, CICLO, null, null, null, null, pauta.dias.toLong(), pauta.referencia.toString())
                pauta.porDia.forEach { (dia, lista) -> horarios(lista, dia.toLong()) }
            }
            is Pauta.ADemanda -> p.insertarPauta(id, tratamientoId, vigente, efectiva, A_DEMANDA, null, null, null, null, null, null)
            is Pauta.Calendario -> {
                p.insertarPauta(id, tratamientoId, vigente, efectiva, CALENDARIO, null, null, null, null, null, null)
                horarios(pauta.horarios)
                pauta.fechas.forEach { p.insertarFecha(id, it.toString()) }
            }
        }
    }

    private companion object {
        const val DIARIA = "DIARIA"
        const val SEMANAL = "SEMANAL"
        const val INTERVALO = "INTERVALO"
        const val CICLO = "CICLO"
        const val CALENDARIO = "CALENDARIO"
        const val A_DEMANDA = "A_DEMANDA"

        fun componer(
            filas: List<FilaTratamiento>,
            pautas: List<FilaPauta>,
            programadas: List<FilaPauta>,
            horarios: List<FilaHorario>,
            fechas: List<FilaFecha>,
            suspensiones: List<FilaSuspension>,
        ): List<Tratamiento> {
            val fechasDe = fechas.groupBy({ it.pauta_id }, { LocalDate.parse(it.fecha) })
            val suspensionesDe = suspensiones.groupBy { it.tratamiento_id }
            val pautaDe = pautas.associateBy { it.tratamiento_id }
            val programadaDe = programadas.associateBy { it.tratamiento_id }
            val horariosDe = horarios.groupBy { it.pauta_id }
            return filas.mapNotNull { f ->
                val fp = pautaDe[f.id] ?: return@mapNotNull null
                Tratamiento(
                    id = f.id,
                    miembroId = f.miembro_id,
                    medicamentoId = f.medicamento_id,
                    inicio = LocalDate.parse(f.inicio),
                    fin = f.fin?.let { LocalDate.parse(it) },
                    finalizadoEn = f.finalizado_en?.let { Instant.fromEpochMilliseconds(it) },
                    motivo = f.motivo,
                    observaciones = f.observaciones,
                    conAlarma = f.con_alarma != 0L,
                    aDemanda = f.a_demanda != 0L,
                    pauta = pauta(fp, horariosDe[fp.id].orEmpty(), fechasDe[fp.id].orEmpty()),
                    programada = programadaDe[f.id]?.let { pp ->
                        PautaProgramada(pauta(pp, horariosDe[pp.id].orEmpty(), fechasDe[pp.id].orEmpty()), Instant.fromEpochMilliseconds(pp.efectiva_desde!!))
                    },
                    suspensiones = suspensionesDe[f.id].orEmpty().map { fs ->
                        Suspension(
                            fs.id, Instant.fromEpochMilliseconds(fs.desde), fs.hasta?.let { LocalDate.parse(it) },
                            fs.primera_toma?.let { Instant.fromEpochMilliseconds(it) }, fs.reanudada_en?.let { Instant.fromEpochMilliseconds(it) },
                        )
                    },
                )
            }
        }

        fun pauta(f: FilaPauta, horarios: List<FilaHorario>, fechas: List<LocalDate>): Pauta {
            fun lista(h: List<FilaHorario>) = h.map { Horario(LocalTime.parse(it.hora), Cantidad(it.dosis)) }.sortedBy { it.hora }
            return when (f.modalidad) {
                DIARIA -> Pauta.HorariosDiarios(lista(horarios))
                SEMANAL -> Pauta.DiasSemana(
                    DayOfWeek.entries.filter { (f.dias_semana!! shr it.ordinal) and 1L == 1L }.toSet(),
                    lista(horarios),
                )
                INTERVALO -> Pauta.Intervalo(
                    f.intervalo_minutos!!.toInt(), Cantidad(f.dosis_intervalo!!), Instant.fromEpochMilliseconds(f.primera_toma!!),
                )
                CICLO -> Pauta.Ciclo(
                    f.ciclo_dias!!.toInt(),
                    LocalDate.parse(f.ciclo_referencia!!),
                    (1..f.ciclo_dias.toInt()).associateWith { d -> lista(horarios.filter { it.dia_ciclo == d.toLong() }) },
                )
                CALENDARIO -> Pauta.Calendario(fechas.toSet(), lista(horarios))
                A_DEMANDA -> Pauta.ADemanda
                else -> error("Modalidad desconocida: ${f.modalidad}")
            }
        }

        fun LocalTime.aTexto() = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
    }
}
