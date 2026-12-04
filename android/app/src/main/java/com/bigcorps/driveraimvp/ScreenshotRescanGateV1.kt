package com.srrotas.app

import android.app.ActivityManager
import android.content.Context
import android.widget.Toast

/** Conservative process-wide exclusion; no changes to live workers. Once a foreign OCR
 * has been requested, its outstanding ML Kit tasks cannot be proven drained: require a
 * manually restarted process. Never release a rescan lease on a UI timeout/destroy. */
internal enum class ScreenshotRescanBlockV1(val message: String) {
    DISABLED("Rescan OCR desativado."),
    JOURNEY_EXPERIMENT_OFF("Releitura na jornada está desativada. Você pode visualizar a captura original ou habilitar a função experimental em Configurações."),
    JOURNEY("Jornada ativa: a releitura aguarda um intervalo da leitura oficial, sem corrida em andamento."),
    CAPTURE("Captura em andamento: somente visualização; nenhuma captura foi interrompida."),
    OTHER_OCR("Outro OCR em andamento. Aguarde a conclusão antes de reler."),
    RESTART("Reinício de processo necessário: após encerrar a jornada, force a parada do app nas configurações Android e reabra para reler."),
    NATIVE_UNCERTAIN("O OCR anterior perdeu o processo antes de confirmar a conclusão. Reinicie o aparelho para retomar a leitura."),
    MODE("Releitura disponível somente em M1."),
    UNKNOWN("Não foi possível verificar a segurança do OCR; somente visualização."),
}

internal class ScreenshotRescanLeaseV1 {
    var foreignRequested = false; private set
    var busy = false; private set
    @Synchronized fun foreignStart(): Boolean {
        if(busy) return false
        foreignRequested = true
        return true
    }
    @Synchronized fun precheck(check: () -> ScreenshotRescanBlockV1?): ScreenshotRescanBlockV1? =
        check() ?: when {
            busy -> ScreenshotRescanBlockV1.OTHER_OCR
            foreignRequested -> ScreenshotRescanBlockV1.RESTART
            else -> null
        }
    @Synchronized fun acquireChecked(check: () -> ScreenshotRescanBlockV1?): ScreenshotRescanBlockV1? {
        val blocked = precheck(check)
        if (blocked == null) busy = true
        return blocked
    }
    @Synchronized fun complete() { busy = false }
}

object ScreenshotRescanGateV1 {
    private val lease = ScreenshotRescanLeaseV1()
    fun enabled(context: Context) =
        context.getSharedPreferences("field_rescan_v1",0).getBoolean("enabled",true)
    private fun journeyOptIn(context: Context) = java.io.File(context.noBackupFilesDir, "journey-rescan-experimental")
    fun journeyExperimentEnabled(context: Context): Boolean = runCatching { journeyOptIn(context).isFile }.getOrDefault(false)
    fun setJourneyExperiment(context: Context, enabled: Boolean): Boolean = runCatching {
        val file = journeyOptIn(context)
        if (enabled) file.isFile || file.createNewFile() else !file.exists() || file.delete()
    }.getOrDefault(false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences("field_rescan_v1",0).edit().putBoolean("enabled",enabled).apply()
    }
    fun allowForeignStart(context: Context): Boolean {
        if(lease.foreignStart()) return true
        Toast.makeText(context,"Aguarde o Foto / Rescan terminar antes de iniciar leitura.",Toast.LENGTH_LONG).show()
        return false
    }
    fun seed(context: Context) {
        if(SettingsRepository(context).currentJourneyId().isNotBlank()) lease.foreignStart()
    }
    @Suppress("DEPRECATION")
    private fun safety(context: Context, nonce: String?): ScreenshotRescanBlockV1? = try {
        val repo = SettingsRepository(context)
        // vc111: janela concedida pelo processo principal (sem corrida, Reader oficial em pausa curta).
        val granted = repo.currentJourneyId().isNotBlank() && JourneyRescanSlot111.grantValidFor(context, nonce)
        val services = context.getSystemService(ActivityManager::class.java).getRunningServices(Int.MAX_VALUE)
        when {
            !enabled(context) -> ScreenshotRescanBlockV1.DISABLED
            repo.currentJourneyId().isNotBlank() && !journeyExperimentEnabled(context) -> ScreenshotRescanBlockV1.JOURNEY_EXPERIMENT_OFF
            repo.currentJourneyId().isNotBlank() && !granted -> ScreenshotRescanBlockV1.JOURNEY
            services.any { it.service.className.endsWith("UberDigitizationCaptureService026") } -> ScreenshotRescanBlockV1.CAPTURE
            !granted && (repo.isProjectionActive() || services.any { it.service.className.endsWith("MediaProjectionOcrService") }) ->
                ScreenshotRescanBlockV1.CAPTURE
            ReaderLab027036.mode(context) != ReaderLab027036.MODE_M1 -> ScreenshotRescanBlockV1.MODE
            else -> null
        }
    } catch (_: Exception) { ScreenshotRescanBlockV1.UNKNOWN }
    /** Revalidate after taking the shared lock, before creating any native task. */
    internal fun nativeStartBlock(context: Context, nonce: String?): ScreenshotRescanBlockV1? {
        safety(context, nonce)?.let { return it }
        return runCatching {
            val journey = SettingsRepository(context).currentJourneyId()
            if (journey.isNotBlank() && LocalStore.get(context).currentDoingRide(journey) != null)
                ScreenshotRescanBlockV1.JOURNEY else null
        }.getOrElse { ScreenshotRescanBlockV1.UNKNOWN }
    }

    internal fun precheck(context: Context, nonce: String? = null) = lease.precheck { safety(context, nonce) }
    internal fun acquire(context: Context, nonce: String? = null) = lease.acquireChecked { safety(context, nonce) }
    fun complete() = lease.complete()
    internal fun shouldAutoPick(block: ScreenshotRescanBlockV1?, linked: Boolean, restoring: Boolean) =
        block == null && !linked && !restoring
}
