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
internal class NativeOcrLockV1(directory: File, private val boot: () -> Int?) {
    private val channel = RandomAccessFile(File(directory, "native-ocr-v1.lock"), "rw").channel
    private val journal = File(directory, "native-ocr-v1.owner")
    private var active: Owner? = null

    enum class Kind { M1, R3, RESCAN, AUXILIARY }
    enum class State { IDLE, BUSY, UNCERTAIN }
    private data class Owner(val kind: Kind, val started: Long, val lock: FileLock)

    class Ticket internal constructor(private val finish: () -> Unit) {
        private val finished = AtomicBoolean(false)
        fun complete() { if (finished.compareAndSet(false, true)) finish() }
    }

    @Synchronized fun state(): State {
        if (active != null) return State.BUSY
        val lock = try {
            channel.tryLock()
        } catch (_: java.nio.channels.OverlappingFileLockException) {
            return State.BUSY
        } catch (_: Exception) {
            return State.UNCERTAIN
        } ?: return State.BUSY
        return lock.use { if (priorOwnerUncertain()) State.UNCERTAIN else State.IDLE }
    }

    @Synchronized fun tryAcquire(kind: Kind, now: Long = SystemClock.elapsedRealtime()): Ticket? {
        if (active != null) return null
        val lock = runCatching { channel.tryLock() }.getOrNull() ?: return null
        try {
            if (priorOwnerUncertain()) {
                lock.release()
                return null
            }
            val bootCount = boot() ?: -1
            journal.outputStream().use {
                it.write("$bootCount,${kind.name},$now".toByteArray(Charsets.UTF_8))
            }
        } catch (_: Exception) {
            runCatching { lock.release() }
            return null
        }
        val acquired = Owner(kind, now, lock)
        active = acquired
        return Ticket { complete(acquired) }
    }

    // A dead process loses the OS lock, but that does not establish ML Kit completion.
    // Only a different verified device boot permits taking over an orphaned journal.
    private fun priorOwnerUncertain(): Boolean {
        if (!journal.exists()) return false
        val previous = runCatching { journal.readText().substringBefore(',').toInt() }.getOrNull()
        val current = boot()
        return previous == null || previous < 0 || current == null || previous == current
    }

    @Synchronized private fun complete(owner: Owner) {
        if (active !== owner) return
        try {
            if (!journal.delete() && journal.exists()) return
        } finally {
            active = null
            runCatching { owner.lock.release() }
        }
    }

    @Synchronized fun diagnostic(now: Long): JSONObject = JSONObject().apply {
        val observed = state()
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
            NativeOcrLockV1(app.noBackupFilesDir) { bootCount }.also { instance = it }
        }.getOrNull()
    }

    fun acquire(context: Context, kind: NativeOcrLockV1.Kind) = coordinator(context)?.tryAcquire(kind)
    fun state(context: Context) = coordinator(context)?.state() ?: NativeOcrLockV1.State.UNCERTAIN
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
