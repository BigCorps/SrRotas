package com.srrotas.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeOcrOwnershipV1Test {
    @get:Rule val temp = TemporaryFolder()

    @Test fun ownerCompletingBeforeDeadlineReleasesImmediatelyAndOldCallbackCannotReleaseNextTask() {
        val directory = temp.newFolder()
        val owner = NativeOcrLockV1(directory) { 10 }
        val other = NativeOcrLockV1(directory) { 10 }
        val manual = owner.tryAcquire(NativeOcrLockV1.Kind.RESCAN, 0)!!
        assertEquals(NativeOcrLockV1.State.BUSY, other.state())
        assertNull(other.tryAcquire(NativeOcrLockV1.Kind.M1, 1))
        manual.complete()
        val next = other.tryAcquire(NativeOcrLockV1.Kind.M1, 2)!!
        manual.complete()
        assertNull(owner.tryAcquire(NativeOcrLockV1.Kind.R3, 3))
        next.complete()
        assertEquals(NativeOcrLockV1.State.IDLE, owner.state())
    }

    @Test fun orphanedOwnerBlocksSameBootEvenWithAnUnlockedFileAndRecoversAfterNewBoot() {
        val directory = temp.newFolder()
        val marker = directory.resolve("native-ocr-v1.owner")
        marker.writeText("10")
        var boot: Int? = 10
        val next = NativeOcrLockV1(directory) { boot }
        assertEquals(NativeOcrLockV1.State.UNCERTAIN, next.state())
        assertNull(next.tryAcquire(NativeOcrLockV1.Kind.M1, 1))
        boot = null
        assertNull(next.tryAcquire(NativeOcrLockV1.Kind.R3, 2))
        boot = 11
        val ticket = next.tryAcquire(NativeOcrLockV1.Kind.R3, 3)!!
        ticket.complete()
        assertFalse(marker.exists())
    }

    @Test fun terminatingAnActualProcessDropsKernelLockButDoesNotClearItsOwner() {
        val directory = temp.newFolder()
        val classPath = listOf(NativeOcrProcessProbe::class.java, NativeOcrLockV1::class.java,
            Unit::class.java, org.json.JSONObject::class.java)
            .map { java.io.File(requireNotNull(it.protectionDomain?.codeSource).location.toURI()).path }.distinct()
            .joinToString(java.io.File.pathSeparator)
        val process = ProcessBuilder(
            java.io.File(System.getProperty("java.home"), "bin/java").path,
            "-cp", classPath, NativeOcrProcessProbe::class.java.name, directory.path,
        ).redirectErrorStream(true).start()
        try {
            val ready = directory.resolve("probe-ready")
            val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10)
            while (!ready.exists() && process.isAlive && System.nanoTime() < deadline) Thread.sleep(10)
            assertTrue("child owns the lock", ready.exists())
            val contender = NativeOcrLockV1(directory) { 10 }
            assertEquals(NativeOcrLockV1.State.BUSY, contender.state())
            assertNull(contender.tryAcquire(NativeOcrLockV1.Kind.M1, 1))
            process.destroyForcibly()
            assertTrue(process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(NativeOcrLockV1.State.UNCERTAIN, contender.state())
            assertNull(contender.tryAcquire(NativeOcrLockV1.Kind.R3, 2))
        } finally { if (process.isAlive) process.destroyForcibly() }
    }

    @Test fun maintenanceBlocksEveryNativeKindAcrossCoordinatorsUntilTermination() {
        val dir = temp.newFolder()
        val reader = NativeOcrLockV1(dir, clock = { 100L }) { 10 }
        val restart = NativeOcrLockV1(dir, clock = { 100L }) { 10 }
        val native = reader.tryAcquire(NativeOcrLockV1.Kind.M1)!!
        assertNull(restart.tryRestart(100))
        native.complete()
        val maintenance = restart.tryRestart(100)!!
        try {
            assertEquals(NativeOcrLockV1.State.BUSY, reader.state())
            assertFalse(dir.resolve("native-ocr-v1.owner").exists())
            NativeOcrLockV1.Kind.entries.forEach { assertNull(reader.tryAcquire(it)) }
        } finally { maintenance.complete() }
        assertEquals(NativeOcrLockV1.State.IDLE, reader.state())
    }

    @Test fun kernelBootIdOrVerifiedMonotonicResetCanRecoverWithoutBootCounter() {
        val dir = temp.newFolder()
        val marker = dir.resolve("native-ocr-v1.owner")
        val first = "01234567-89ab-cdef-0123-456789abcdef"
        var current: String? = first
        val lock = NativeOcrLockV1(dir, bootId = { current }, clock = { 100L }) { null }
        marker.writeText("-1,R3,400,$first")
        assertNull(lock.tryAcquire(NativeOcrLockV1.Kind.RESCAN, 100))
        current = "ff234567-89ab-cdef-0123-456789abcdef"
        lock.tryAcquire(NativeOcrLockV1.Kind.RESCAN, 500)!!.complete()
        current = null
        marker.writeText("-1,M1,400,")
        assertNull(lock.tryAcquire(NativeOcrLockV1.Kind.RESCAN, 401))
        lock.tryAcquire(NativeOcrLockV1.Kind.RESCAN, 100)!!.complete()
    }

    @Test fun failedPublicationNeverAdmitsATaskAndPreservesPreviousMarker() {
        val dir = temp.newFolder()
        val marker = dir.resolve("native-ocr-v1.owner").apply { writeText("9,M1,400,") }
        dir.resolve("native-ocr-v1.owner.tmp").mkdir()
        val lock = NativeOcrLockV1(dir, clock = { 100L }) { 10 }
        assertNull(lock.tryAcquire(NativeOcrLockV1.Kind.RESCAN))
        assertEquals("9,M1,400,", marker.readText())
        lock.tryAcquire(NativeOcrLockV1.Kind.RESCAN)!!.complete()
        assertFalse(marker.exists())
    }

    @Test fun experimentalRescanYieldsToRecentOfficialCompletion() {
        var now = 1_000L
        val owner = NativeOcrLockV1(temp.newFolder(), clock = { now }) { 10 }
        owner.tryAcquire(NativeOcrLockV1.Kind.R3)!!.complete()
        now = 3_499L
        assertNull(owner.tryAcquire(NativeOcrLockV1.Kind.RESCAN, yieldToOfficial = true))
        val official = owner.tryAcquire(NativeOcrLockV1.Kind.M1)!!
        official.complete()
        now += 2_500
        owner.tryAcquire(NativeOcrLockV1.Kind.RESCAN, yieldToOfficial = true)!!.complete()
    }

    @Test fun serviceRetirementDefersCloseAndDoesNotReuseTheClient() {
        var closed = 0
        val old = OcrClientLifetimeV1(AutoCloseable { closed++ })
        assertNotNull(old.begin())
        old.retire()
        old.retire()
        assertEquals(0, closed)
        assertNull(old.begin())
        old.end()
        old.end()
        assertEquals(1, closed)
    }
}


object NativeOcrProcessProbe {
    @JvmStatic fun main(args: Array<String>) {
        val directory = java.io.File(args.single())
        val owner = NativeOcrLockV1(directory, clock = { 0L }) { 10 }
        checkNotNull(owner.tryAcquire(NativeOcrLockV1.Kind.RESCAN, 0))
        directory.resolve("probe-ready").createNewFile()
        System.`in`.read()
    }
}
