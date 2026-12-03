package com.srrotas.app.r3lab

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.os.SystemClock
import android.widget.Toast
import com.srrotas.app.MainActivity
import com.srrotas.app.NativeOcrOwnershipV1

/** The main process can terminate itself only while holding the same kernel lock as native OCR. */
object ReaderRestart113 {
    const val EXTRA_RESTARTED = "sr_reader_restarted_113"
    internal const val ENDPOINT = "reader_restart_endpoint"
    internal const val RESTART = IBinder.FIRST_CALL_TRANSACTION
    internal const val DESCRIPTOR = "com.srrotas.app.reader.restart"

    fun restart(activity: Activity) {
        val app = activity.applicationContext
        val endpoint = object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                if (code != RESTART) return super.onTransact(code, data, reply, flags)
                data.enforceInterface(DESCRIPTOR)
                if (getCallingUid() != Process.myUid()) return false
                val maintenance = NativeOcrOwnershipV1.maintenance(app) ?: return false
                try {
                    runCatching { R3LabTelemetry.persist(app, sync = true) }
                    val journey = com.srrotas.app.SettingsRepository(app).currentJourneyId()
                    if (R3Mode.fallbackActive(app, journey) && R3Mode.fallback(app)?.reason == "ocr_stuck") {
                        R3Mode.clearFallback(app, sync = true)
                    }
                    val prefs = app.getSharedPreferences("reader_health_113", Context.MODE_PRIVATE)
                    prefs.edit().putLong("restart_requested_at", System.currentTimeMillis())
                        .putInt("restart_requested_count", prefs.getInt("restart_requested_count", 0) + 1).commit()
                    Process.killProcess(Process.myPid())
                    // SIGKILL is delivered by the kernel. Keep the maintenance lock until process death.
                    while (true) SystemClock.sleep(1_000L)
                } catch (_: Exception) {
                    maintenance.complete()
                    return false
                }
            }
        }
        activity.startActivity(Intent(activity, ReaderRestartActivity113::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtras(Bundle().apply { putBinder(ENDPOINT, endpoint) })
        })
    }
}

/** Relaunch only after the process that owned the restart endpoint has actually died. */
class ReaderRestartActivity113 : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val endpoint = intent.extras?.getBinder(ReaderRestart113.ENDPOINT)
        if (endpoint == null) { finish(); return }
        val death = IBinder.DeathRecipient { runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                startActivity(Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra(MainActivity.EXTRA_BUBBLE_ACTION, MainActivity.BUBBLE_ACTION_NOW)
                    .putExtra(ReaderRestart113.EXTRA_RESTARTED, true))
                finish()
            }
        } }
        Thread({
            val request = Parcel.obtain()
            try {
                endpoint.linkToDeath(death, 0)
                request.writeInterfaceToken(ReaderRestart113.DESCRIPTOR)
                val accepting = endpoint.transact(ReaderRestart113.RESTART, request, null, 0)
                if (!accepting) {
                    endpoint.unlinkToDeath(death, 0)
                    runOnUiThread {
                        Toast.makeText(this, "OCR ocupado ou pendente. Aguarde a conclusão antes de reiniciar o leitor.", Toast.LENGTH_LONG).show()
                        finish()
                    }
                }
            } catch (_: android.os.DeadObjectException) {
                death.binderDied()
            } finally { request.recycle() }
        }, "reader-restart-request").start()
    }
}
