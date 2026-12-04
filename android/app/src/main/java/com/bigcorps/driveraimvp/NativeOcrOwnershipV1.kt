package com.srrotas.app

import android.content.Context
import android.provider.Settings
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.util.concurrent.atomic.AtomicBoolean

/** One open descriptor per process. Closing other descriptors for this inode can drop POSIX locks. */
internal class NativeOcrLockV1(directory: File, private val bootId: () -> String? = { null }, private val clock: () -> Long = SystemClock::elapsedRealtime, private val boot: () -> Int?) {
    private val channel = RandomAccessFile(File(directory, "native-ocr-v1.lock"), "rw").channel
    private val journal = File(directory, "native-ocr-v1.owner")
    private val staging = File(directory, "native-ocr-v1.owner.tmp")
    private val officialIdle = File(directory, "native-ocr-v1.official")
    private var active: Owner? = null

    enum class Kind { M1, R3, RESCAN, AUXILIARY }
    enum class State { IDLE, BUSY, UNCERTAIN }
    private data class Owner(val kind: Kind, val started: Long, val lock: FileLock)

    class Ticket internal constructor(private val finish: () -> Unit) {
        private val finished = AtomicBoolean(false)
        fun complete() { if (finished.compareAndSet(false, true)) finish() }
    }

    @Synchronized fun state(now: Long? = null): State {
        if (active != null) return State.BUSY
        val lock = try {
            channel.tryLock()
        } catch (_: java.nio.channels.OverlappingFileLockException) {
            return State.BUSY
        } catch (_: Exception) {
            return State.UNCERTAIN
        } ?: return State.BUSY
        return lock.use { if (priorOwnerUncertain(now)) State.UNCERTAIN else State.IDLE }
    }

    @Synchronized fun tryAcquire(
        kind: Kind,
        now: Long = clock(),
        yieldToOfficial: Boolean = false,
    ): Ticket? {
        if (active != null) return null
        val lock = runCatching { channel.tryLock() }.getOrNull() ?: return null
        try {
            if (priorOwnerUncertain(now) || (yieldToOfficial && officialRecentlyActive(now))) {
                lock.release()
                return null
            }
            // The task is submitted only after publishing a complete record. The OS lock inode stays fixed.
            val marker = "${boot() ?: -1},${kind.name},$now,${bootId().orEmpty()}"
            writeAtomically(marker)
            val acquired = Owner(kind, now, lock)
            active = acquired
            return Ticket { complete(acquired) }
        } catch (_: Exception) {
            runCatching { lock.release() }
            return null
        }
    }

    /** A maintenance lock has no native task and must never create an orphaned OCR marker. */
    @Synchronized fun tryRestart(now: Long): Ticket? {
        if (active != null) return null
        val lock = runCatching { channel.tryLock() }.getOrNull() ?: return null
        if (runCatching { priorOwnerUncertain(now) }.getOrDefault(true)) {
            lock.release()
            return null
        }
        return Ticket { synchronized(this) { lock.release() } }
    }

    private fun writeAtomically(marker: String, target: File = journal) {
        try {
            staging.writeText(marker)
            check(staging.renameTo(target)) { "native_ocr_marker_write_failed" }
        } finally { staging.delete() }
    }

    private fun priorOwnerUncertain(now: Long?): Boolean {
        if (!journal.exists()) return false
        val previous = runCatching { journal.readText().trim().split(',') }.getOrNull() ?: return true
        val previousCounter = previous.firstOrNull()?.toIntOrNull() ?: return true
        val previousId = previous.getOrNull(3)?.takeIf(::validBootId)
        val currentId = bootId()?.takeIf(::validBootId)
        if (previousId != null && currentId != null) return previousId == currentId
        val currentCounter = boot()
        if (previousCounter >= 0 && currentCounter != null) return currentCounter <= previousCounter
        val started = previous.getOrNull(2)?.toLongOrNull()
        return now == null || started == null || started <= now
    }

    private fun validBootId(value: String) =
        value.length == 36 && runCatching { java.util.UUID.fromString(value).toString() == value }.getOrDefault(false)

    private fun officialRecentlyActive(now: Long): Boolean {
        if (!officialIdle.exists()) return false
        return runCatching {
            val ended = officialIdle.readText().toLong()
            ended in 0..now && now - ended < 2_500L
        }.getOrDefault(true)
    }

    @Synchronized private fun complete(owner: Owner) {
        if (active !== owner) return
        try {
            if (owner.kind == Kind.M1 || owner.kind == Kind.R3) {
                // Same lock serializes this advisory stamp and admission. Failure defers experimental replay.
                runCatching { writeAtomically(clock().toString(), officialIdle) }
            }
            journal.delete()
        } finally {
            active = null
            runCatching { owner.lock.release() }
        }
    }

    @Synchronized fun diagnostic(now: Long): JSONObject = JSONObject().apply {
        val observed = state(now)
        put("state", observed.name)
        if (observed == State.BUSY) {
            val fields = runCatching { journal.readText().split(',') }.getOrNull()
            val kind = active?.kind?.name ?: fields?.getOrNull(1)?.takeIf { name -> Kind.entries.any { it.name == name } }
            val started = active?.started ?: fields?.getOrNull(2)?.toLongOrNull()
            put("owner", kind)
            if (started != null && started in 0..now) put("age_ms", now - started)
        }
    }
}

internal object NativeOcrOwnershipV1 {
    @Volatile private var instance: NativeOcrLockV1? = null

    @Synchronized fun coordinator(context: Context): NativeOcrLockV1? {
        instance?.let { return it }
        val app = context.applicationContext
        return runCatching {
            val bootCount = runCatching { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT) }.getOrNull()
            val kernelBoot = runCatching { File("/proc/sys/kernel/random/boot_id").readText().trim() }.getOrNull()
            NativeOcrLockV1(app.noBackupFilesDir, bootId = { kernelBoot }) { bootCount }.also { instance = it }
        }.getOrNull()
    }

    fun acquire(context: Context, kind: NativeOcrLockV1.Kind, yieldToOfficial: Boolean = false): NativeOcrLockV1.Ticket? {
        val activeRescan = kind == NativeOcrLockV1.Kind.RESCAN &&
            (yieldToOfficial || SettingsRepository(context).currentJourneyId().isNotBlank())
        if (activeRescan && !ScreenshotRescanGateV1.journeyExperimentEnabled(context)) return null
        return coordinator(context)?.tryAcquire(kind, yieldToOfficial = activeRescan)
    }
    fun maintenance(context: Context) = coordinator(context)?.tryRestart(SystemClock.elapsedRealtime())
    fun state(context: Context) = coordinator(context)?.state(SystemClock.elapsedRealtime()) ?: NativeOcrLockV1.State.UNCERTAIN
}

/** Service replacement retires the recognizer. The outstanding task closes it on completion. */
internal class OcrClientLifetimeV1<T : AutoCloseable>(private val client: T) {
    private var inUse = false
    private var retired = false

    @Synchronized fun begin(): T? {
        if (retired || inUse) return null
        inUse = true
        return client
    }

    @Synchronized fun end() {
        if (!inUse) return
        inUse = false
        if (retired) runCatching { client.close() }
    }

    @Synchronized fun retire() {
        if (retired) return
        retired = true
        if (!inUse) runCatching { client.close() }
    }
}
