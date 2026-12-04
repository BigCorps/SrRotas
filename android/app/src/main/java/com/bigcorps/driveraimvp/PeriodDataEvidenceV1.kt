package com.srrotas.app

import android.content.Context
import java.time.Instant

/** Positive local observations only. They never change canonical financial metrics. */
internal object PeriodDataEvidenceV1 {
    enum class Action { SYNC, REVIEW, JOURNEYS }
    data class Guidance(val text: String, val action: Action? = null)
    data class Period(val from: Instant, val to: Instant) {
        fun contains(value: String?): Boolean = parseInstant(value)?.let { it >= from && it < to } == true
    }

    private fun parseInstant(value: String?): Instant? =
        value?.let { runCatching { Instant.parse(it) }.getOrNull() }

    fun period(from: String?, to: String?): Period? {
        val start = parseInstant(from) ?: return null
        val end = parseInstant(to) ?: return null
        return if (start < end) Period(start, end) else null
    }

    fun inspect(context: Context, period: Period, offers: Boolean, rides: Boolean): List<Guidance> = buildList {
        val args = arrayOf(period.from.toString(), period.to.toString())
        fun count(sql: String): Int = runCatching {
            LocalStore.get(context).readableDatabase.rawQuery(sql, args).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
        }.getOrDefault(0)

        if (offers) {
            val unsent = count("""SELECT COUNT(*) FROM local_offers WHERE sync_state=0
                AND capture_method NOT LIKE 'historical-import/%'
                AND julianday(observed_at)>=julianday(?) AND julianday(observed_at)<julianday(?)""")
            if (unsent > 0) add(Guidance("$unsent oferta(s) observada(s) no período ainda estão na fila local de sincronização.", Action.SYNC))
        }
        if (rides) {
            val unsent = count("""SELECT COUNT(*) FROM local_ride_outcomes WHERE sync_state=0 AND status='COMPLETED'
                AND julianday(completed_at)>=julianday(?) AND julianday(completed_at)<julianday(?)""")
            if (unsent > 0) add(Guidance("$unsent corrida(s) concluída(s) no período ainda estão na fila local de sincronização.", Action.SYNC))
            val open = count("""SELECT COUNT(*) FROM local_ride_outcomes WHERE status='DOING_RIDE'
                AND julianday(started_at)>=julianday(?) AND julianday(started_at)<julianday(?)""")
            if (open > 0) add(Guidance("$open corrida(s) iniciada(s) no período ainda constam em andamento neste aparelho.", Action.JOURNEYS))
            val awaiting = HistoryReviewStore109.load(context)?.rides.orEmpty().count {
                it.rideStatus == UberCompletedRide026.STATUS_COMPLETED && period.contains(it.occurredAt)
            }
            if (awaiting > 0) add(Guidance("$awaiting registro(s) digitalizado(s) do período aguardam conferência neste aparelho.", Action.REVIEW))
            val imported = runCatching { UberDigitizationStore026.get(context).ridesBetween(args[0], args[1]).size }.getOrDefault(0)
            if (imported > 0) add(Guidance("O aparelho tem $imported registro(s) digitalizado(s) no período. Isso comprova digitalização desses registros, com cobertura do restante desconhecida."))
        }
        if (isEmpty()) add(Guidance("Os dados consultados não permitem distinguir um período sem atividade de um período com registros faltantes."))
    }
}
