package com.srrotas.app

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PeriodDataEvidenceV1Test {
    @Test fun countRequiresAnExplicitRecordInsideTheHalfOpenPeriod() {
        val app = RuntimeEnvironment.getApplication()
        val from = "2026-11-26T00:00:00Z"
        val to = "2026-11-27T00:00:00Z"
        val period = PeriodDataEvidenceV1.period(from, to)!!
        assertTrue(period.contains(from))
        assertFalse(period.contains(to))
        assertFalse(period.contains(null))
        assertNull(PeriodDataEvidenceV1.period(to, from))
        fun read() = PeriodDataEvidenceV1.inspect(app, period, offers = false, rides = true)
        assertNull(read().single().action)
        val ride = UberCompletedRide026("evidence-in", to, from, 22.0, "uberx", null, null, 0.8, null, null)
        try {
            HistoryReviewStore109.save(app, listOf(ride, ride.copy(sourceKey = "evidence-out", occurredAt = to)), 1, 1)
            val review = read().single { it.action == PeriodDataEvidenceV1.Action.REVIEW }
            assertTrue(review.text.startsWith("1 registro"))
        } finally { HistoryReviewStore109.clear(app) }
    }
}
