package com.srrotas.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.io.File

/** Authorizes starting a manual scan for one journey. Native ownership has an independent lifetime. */
object JourneyRescanSlot111 {
    const val ACTION_REQUEST = "com.srrotas.app.rescan111.REQUEST"
    const val ACTION_RELEASE = "com.srrotas.app.rescan111.RELEASE"
    const val EXTRA_NONCE = "nonce"
    const val HOLD_MAX_MS = 12_000L
    private const val FILE = "journey_rescan_slot_111.json"

    enum class Denial(val message: String) {
        RIDE_IN_PROGRESS("Corrida em andamento: a imagem fica pendente e a releitura começa sozinha quando a corrida terminar (com esta tela aberta)."),
        HISTORY_SCAN("Digitalização do histórico em andamento: a releitura começa quando ela terminar."),
        OFFICIAL_BUSY("Leitura oficial ocupada neste instante. A tentativa fica na fila."),
        OCR_UNCERTAIN("O OCR anterior perdeu o processo antes de confirmar a conclusão. Reinicie o aparelho para retomar a leitura."),
        DISABLED("Rescan OCR desativado."),
    }

    data class Slot(val nonce: String, val state: String, val reason: String?, val expiresAtWallMs: Long, val journeyId: String = "", val expiresAtElapsedMs: Long = 0)

    /** Regra pura do processo principal. */
    fun decide(rescanEnabled: Boolean, rideInProgress: Boolean, historyScanActive: Boolean): Denial? = when {
        !rescanEnabled -> Denial.DISABLED
        rideInProgress -> Denial.RIDE_IN_PROGRESS
        historyScanActive -> Denial.HISTORY_SCAN
        else -> null
    }

    fun read(context: Context): Slot? = runCatching {
        val j = JSONObject(File(context.filesDir, FILE).readText())
        Slot(j.getString("nonce"), j.getString("state"), j.optString("reason").ifBlank { null }, j.optLong("expires_at"), j.optString("journey"), j.optLong("expires_elapsed"))
    }.getOrNull()

    internal fun write(context: Context, slot: Slot) = runCatching {
        val tmp = File(context.filesDir, "$FILE.tmp")
        tmp.writeText(JSONObject().put("nonce", slot.nonce).put("state", slot.state).put("reason", slot.reason ?: "")
            .put("expires_at", slot.expiresAtWallMs).put("journey", slot.journeyId).put("expires_elapsed", slot.expiresAtElapsedMs).toString())
        tmp.renameTo(File(context.filesDir, FILE))
    }

    fun grantValidFor(context: Context, nonce: String?, nowWallMs: Long = System.currentTimeMillis()): Boolean =
        nonce != null && read(context)?.let {
            it.nonce == nonce && it.state == "granted" && nowWallMs < it.expiresAtWallMs &&
                SystemClock.elapsedRealtime() < it.expiresAtElapsedMs &&
                it.journeyId == SettingsRepository(context).currentJourneyId()
        } == true

    fun request(context: Context, nonce: String) = context.sendBroadcast(Intent(context, JourneyRescanReceiver111::class.java)
        .setAction(ACTION_REQUEST).putExtra(EXTRA_NONCE, nonce))

    fun release(context: Context, nonce: String) = context.sendBroadcast(Intent(context, JourneyRescanReceiver111::class.java)
        .setAction(ACTION_RELEASE).putExtra(EXTRA_NONCE, nonce))

    // ---- processo principal
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var current: String? = null
    private val autoRelease = Runnable { current?.let { finish(appContext ?: return@Runnable, it, "deadline") } }
    @Volatile private var appContext: Context? = null

    internal fun onRequest(context: Context, nonce: String) {
        val app = context.applicationContext; appContext = app
        // A second screen must not replace a pending or granted slot or extend its deadline.
        // Its request times out and can retry after the current owner releases.
        if (current != null) { count("duplicate_slot_request"); return }
        val repo = SettingsRepository(app)
        val journey = repo.currentJourneyId()
        val ride = journey.isNotBlank() && runCatching { LocalStore.get(app).currentDoingRide(journey) != null }.getOrDefault(true)
        val denial = decide(ScreenshotRescanGateV1.enabled(app), ride, UberHistoryProjectionTap108.isActive())
            ?: (if (!ScreenshotRescanGateV1.journeyExperimentEnabled(app)) Denial.DISABLED else null)
            ?: when (NativeOcrOwnershipV1.state(app)) {
                NativeOcrLockV1.State.BUSY -> Denial.OFFICIAL_BUSY
                NativeOcrLockV1.State.UNCERTAIN -> Denial.OCR_UNCERTAIN
                NativeOcrLockV1.State.IDLE -> null
            }
        if (denial != null) {
            count("denied_${denial.name.lowercase()}")
            write(app, Slot(nonce, "denied", denial.name, 0L))
            return
        }
        current = nonce
        write(app, Slot(nonce, "granted", null, System.currentTimeMillis() + HOLD_MAX_MS,
            journey, SystemClock.elapsedRealtime() + HOLD_MAX_MS))
        main.removeCallbacks(autoRelease)
        main.postDelayed(autoRelease, HOLD_MAX_MS)
    }

    internal fun finish(context: Context, nonce: String, reason: String) {
        if (current != nonce) return
        current = null
        main.removeCallbacks(autoRelease)
        count("released_$reason")
        write(context.applicationContext, Slot(nonce, "released", reason, 0L))
    }

    private val counters = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun count(key: String) { counters.merge(key, 1L, Long::plus) }

    internal fun diagnostic(context: Context): JSONObject =
        (NativeOcrOwnershipV1.coordinator(context)?.diagnostic(SystemClock.elapsedRealtime())
            ?: JSONObject().put("state", "UNCERTAIN"))
            .put("schema", "sr-journey-rescan-111")
            .put("start_window_ms", HOLD_MAX_MS)
            .put("counters", JSONObject(counters.toMap()))

}

/** Receptor explícito, não exportado, no processo principal. */
class JourneyRescanReceiver111 : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val nonce = intent.getStringExtra(JourneyRescanSlot111.EXTRA_NONCE)?.takeIf { it.length in 8..64 } ?: return
        when (intent.action) {
            JourneyRescanSlot111.ACTION_REQUEST -> JourneyRescanSlot111.onRequest(context, nonce)
            JourneyRescanSlot111.ACTION_RELEASE -> JourneyRescanSlot111.finish(context, nonce, "done")
        }
    }
}
