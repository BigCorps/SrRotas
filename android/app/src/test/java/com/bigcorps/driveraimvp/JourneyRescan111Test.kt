package com.srrotas.app

import android.app.Application
import android.graphics.Bitmap
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import org.robolectric.annotation.Config
import java.io.File

/**
 * vc111 P1 — releitura com jornada ativa. Diagnóstico 34: `rescan_trace_109` registrou
 * BLOQUEADA/JOURNEY em todas as tentativas durante a jornada (só funcionou depois de encerrar).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class JourneyRescan111Test {
    private val app get() = RuntimeEnvironment.getApplication()
    @Before fun setUp() {
        File(app.filesDir, "journey_rescan_slot_111.json").delete()
        ScreenshotRescanGateV1.setJourneyExperiment(app, true)
        SettingsRepository(app).setCurrentJourney("journey-111", "2026-11-05T10:00:00Z")
    }
    @After fun tearDown() {
        JourneyRescanSlot111.read(app)?.let { JourneyRescanSlot111.finish(app, it.nonce, "test_finished") }
        ScreenshotRescanGateV1.setJourneyExperiment(app, false)
        SettingsRepository(app).setCurrentJourney("", "")
    }

    @Test fun onlyBetweenRidesAndNeverDuringHistoryScan() {
        assertNull(JourneyRescanSlot111.decide(rescanEnabled = true, rideInProgress = false, historyScanActive = false))
        assertEquals(JourneyRescanSlot111.Denial.RIDE_IN_PROGRESS, JourneyRescanSlot111.decide(true, true, false))
        assertEquals(JourneyRescanSlot111.Denial.HISTORY_SCAN, JourneyRescanSlot111.decide(true, false, true))
        assertEquals(JourneyRescanSlot111.Denial.DISABLED, JourneyRescanSlot111.decide(false, false, false))
        assertTrue(JourneyRescanSlot111.Denial.RIDE_IN_PROGRESS.message.contains("pendente"))
    }

    @Test fun changedFramesStillReachTheDetectorDuringManualOcr() {
        val detector = FrameChangeDetector()
        val a = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
        val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }
        val manual = NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.RESCAN)!!
        try {
            assertTrue(detector.evaluate(a, 1_000).process)
            assertTrue(detector.evaluate(b, 1_500).process)
            assertNull(NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.M1))
        } finally { manual.complete(); a.recycle(); b.recycle() }
    }

    @Test fun officialM1BeyondThreeSecondsAndR3InFlightPreventAuthorization() {
        for (kind in listOf(NativeOcrLockV1.Kind.M1, NativeOcrLockV1.Kind.R3)) {
            val official = NativeOcrOwnershipV1.acquire(app, kind)!!
            try {
                ShadowLooper.idleMainLooper(4, TimeUnit.SECONDS)
                JourneyRescanSlot111.onRequest(app, "nonce-official")
                assertEquals("OFFICIAL_BUSY", JourneyRescanSlot111.read(app)?.reason)
            } finally { official.complete() }
        }
        JourneyRescanSlot111.onRequest(app, "nonce-official")
        assertTrue(JourneyRescanSlot111.grantValidFor(app, "nonce-official"))
    }

    @Test fun grantBelongsToOneNonceAndOneJourneyAndDoesNotReserveTheEngine() {
        JourneyRescanSlot111.onRequest(app, "nonce-0001")
        val grant = JourneyRescanSlot111.read(app)!!
        assertTrue(JourneyRescanSlot111.grantValidFor(app, "nonce-0001"))
        assertFalse(JourneyRescanSlot111.grantValidFor(app, null))
        assertFalse(JourneyRescanSlot111.grantValidFor(app, "nonce-other"))
        assertFalse(JourneyRescanSlot111.grantValidFor(app, "nonce-0001", grant.expiresAtWallMs))
        assertNull(ScreenshotRescanGateV1.precheck(app, "nonce-0001"))
        JourneyRescanSlot111.onRequest(app, "nonce-other")
        JourneyRescanSlot111.finish(app, "nonce-other", "done")
        assertEquals(grant, JourneyRescanSlot111.read(app))
        val intervening = NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.R3)!!
        assertNull(NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.RESCAN))
        intervening.complete()
        SettingsRepository(app).setCurrentJourney("other-journey", "2026-11-05T11:00:00Z")
        assertFalse(JourneyRescanSlot111.grantValidFor(app, "nonce-0001"))
        assertEquals(ScreenshotRescanBlockV1.JOURNEY, ScreenshotRescanGateV1.precheck(app, "nonce-0001"))
    }

    @Test fun slotAndUiDeadlinesCannotReleaseTheNativeLease() {
        JourneyRescanSlot111.onRequest(app, "nonce-0002")
        val native = NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.RESCAN)!!
        try {
            ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS)
            assertEquals(NativeOcrLockV1.State.BUSY, NativeOcrOwnershipV1.state(app))
            ShadowLooper.idleMainLooper(8, TimeUnit.SECONDS)
            assertEquals("released", JourneyRescanSlot111.read(app)?.state)
            assertNull(NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.R3))
            ShadowLooper.idleMainLooper(48, TimeUnit.SECONDS)
            assertNull(NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.M1))
        } finally { native.complete() }
        assertEquals(NativeOcrLockV1.State.IDLE, NativeOcrOwnershipV1.state(app))
    }

    @Test fun rideStartingAfterGrantInvalidatesNativeStart() {
        JourneyRescanSlot111.onRequest(app, "nonce-late-ride")
        assertTrue(JourneyRescanSlot111.grantValidFor(app, "nonce-late-ride"))
        val store = LocalStore.get(app)
        store.updateRideOutcome("test-ride", "journey-111", RideOperationalStatus.DOING_RIDE, "test")
        try {
            assertEquals(ScreenshotRescanBlockV1.JOURNEY,
                ScreenshotRescanGateV1.nativeStartBlock(app, "nonce-late-ride"))
        } finally {
            store.updateRideOutcome("test-ride", "journey-111", RideOperationalStatus.CANCELLED, "test")
        }
    }

    @Test fun disablingRescanBlocksNewWorkWithoutReleasingExistingTask() {
        JourneyRescanSlot111.onRequest(app, "nonce-consent")
        val native = NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.RESCAN)!!
        try {
            ScreenshotRescanGateV1.setEnabled(app, false)
            assertEquals(ScreenshotRescanBlockV1.DISABLED, ScreenshotRescanGateV1.precheck(app, "nonce-consent"))
            assertNull(NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.M1))
        } finally {
            ScreenshotRescanGateV1.setEnabled(app, true)
            native.complete()
        }
    }

    @Test fun disablingExperimentLeavesTheGlobalRescanSettingAvailable() {
        ScreenshotRescanGateV1.setJourneyExperiment(app, false)
        assertTrue(ScreenshotRescanGateV1.enabled(app))
        assertEquals(ScreenshotRescanBlockV1.JOURNEY_EXPERIMENT_OFF, ScreenshotRescanGateV1.precheck(app))
        JourneyRescanSlot111.onRequest(app, "nonce-experiment-off")
        assertEquals("denied", JourneyRescanSlot111.read(app)?.state)
        assertNull(NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.RESCAN))
    }

    @Test fun pendingImageStaysPrivateUntilProcessed() {
        val bmp = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        PendingRescanImage111.save(app, bmp)
        assertTrue(PendingRescanImage111.file(app).exists())
        assertTrue(PendingRescanImage111.file(app).absolutePath.startsWith(app.filesDir.absolutePath))
        PendingRescanImage111.clear(app); assertFalse(PendingRescanImage111.file(app).exists())
    }

    @Test fun receiverIsExplicitNotExportedAndRescanUiUsesTheSlot() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/build.gradle.kts").exists() }
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains(".JourneyRescanReceiver111\" android:exported=\"false\""))
        val ui = File(root, "app/src/main/java/com/bigcorps/driveraimvp/OfferRescanActivityV1.kt").readText()
        assertTrue(ui.contains("JourneyRescanSlot111.request(") && ui.contains("JourneyRescanSlot111.release("))
        // Nenhuma segunda MediaProjection / captura.
        listOf("getMediaProjection", "createVirtualDisplay", "createScreenCaptureIntent").forEach {
            assertFalse(it, File(root, "app/src/main/java/com/bigcorps/driveraimvp/JourneyRescanSlot111.kt").readText().contains(it))
        }
    }
}
