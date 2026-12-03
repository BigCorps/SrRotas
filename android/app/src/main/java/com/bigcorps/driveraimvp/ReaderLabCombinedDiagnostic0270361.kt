package com.srrotas.app

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import org.json.JSONObject

object ReaderLabCombinedDiagnostic0270361 {
    fun build(context:Context):String {
        val base=runCatching {
            JSONObject(DiagnosticBundle.build(context,includeRawOcr=false))
        }.getOrElse {
            JSONObject().put("diagnostic_base_error",it.message?:"unknown")
        }
        val lab=ReaderLab027036.snapshot(context)

        base.put(
            "reader_lab_0270361",
            JSONObject().apply {
                put("mode",lab.mode)
                put("m1_seen",lab.m1Seen)
                put("m2_seen",lab.m2Seen)
                put("matched",lab.matched)
                put("m1_only",lab.m1Only)
                put("m2_only",lab.m2Only)
                put("m1_complete",lab.m1Complete)
                put("m2_complete",lab.m2Complete)
                put("m1_core_points",lab.m1CorePoints)
                put("m2_core_points",lab.m2CorePoints)
                put("latest",lab.latest)
                put("accessibility_enabled",lab.accessibilityEnabled)
                put("m2_health",ReaderLabTelemetry0270361.toJson(context))
                put(
                    "gallery_note",
                    "Abrir screenshots na Galeria não aciona o AccessibilityService do Uber; M2 legado é medido com Uber real em primeiro plano.",
                )
            },
        )

        base.put("offer_integrity_028",OfferIntegrityGuard028.toJson(context))
        base.put("offer_admission_029",OfferAdmissionGate029.toJson(context))
        base.put("offer_admission_030",OfferAdmissionGate030.toJson(context))
        base.put("reader2_shadow_030",Reader2Shadow030.toJson(context))
        base.put("reader2_money_shadow_030_field2",Reader2MoneyShadow030.toJson())
        base.put("reader2_parallel_031",Reader2Parallel031.toJson())
        base.put("reader2_accumulator_032",Reader2Accumulator032.toJson())
        base.put("reader2_consensus_0321",Reader2Consensus0321.toJson())
        base.put("capture_resilience_0311",CaptureResilience0311.toJson(context))
        base.put("capture_recovery_notification_0332",DiagnosticNotification0270.toJson(context))
        base.put("crash_observability_0332",BetaTelemetry.crashDiagnostic(context))
        base.put("journey_metrics_sync_0333",JourneyMetricsClient026.toJson(context))
        base.put("screenshot_storage_033",PrivateScreenshotStore.toJson(context))
        base.put("active_assistant_0336",ActiveAssistantTelemetry0336.toJson(context))
        base.put("radar_contextual_v1",RadarContextualDiagnosticV1.toJson(context))
        // Issue #10: saúde contemporânea do leitor da jornada (R3/M1, HUD, avisos). Só códigos e idades.
        base.put("reader_health_113",runCatching{com.srrotas.app.r3lab.ReaderHeartbeat113.toJson(context,com.srrotas.app.r3lab.ReaderHealthRules113.evaluate(com.srrotas.app.r3lab.ReaderHealthMonitor113.inputs(context)))}.getOrElse{JSONObject().put("error",it.javaClass.simpleName)})
        base.put("access_resolver_10b",AccessResolver10B.toJson(context))
        base.put("exposure_queue_repair_0338",ExposureQueueRepair0338.toJson(context))
        base.put("rescan_trace_109",RescanTrace109.toJson(context))
        base.put("reader_timeline_110",ReaderTimeline110.toJson())
        // BR-08/09/10: apenas códigos de estado e contadores agregados da
        // captura R3. Não exportar texto OCR, imagem, endereços nem frame IDs.
        base.put("r3_capture_quality_1126", runCatching {
            // Também recupera contadores persistidos após reinício do processo.
            com.srrotas.app.r3lab.R3LabTelemetry.load(context)
            JSONObject().apply {
                put("state", com.srrotas.app.r3lab.R3LabTelemetry.state)
                put("last_block", com.srrotas.app.r3lab.R3LabTelemetry.lastBlock)
                put("counters", JSONObject(com.srrotas.app.r3lab.R3LabTelemetry.snapshot()))
                put("pipeline", com.srrotas.app.r3lab.R3LabTelemetry.progressJson())
                put("note", "Contadores de quadros/candidatos não são contagens de ofertas reais.")
            }
        }.getOrElse { JSONObject().put("error", it.javaClass.simpleName) })
        base.put("journey_rescan_111",JourneyRescanSlot111.diagnostic(context))
        base.put("reader_evidence_111",ReaderEvidence111.toJson(context))
        base.put("known_sample_110",KnownSample110.toJson(context))
        return base.toString(2)
    }

    fun share(context:Context) {
        val uri=DiagnosticShareProvider0270.prepare(context,build(context))
        val send=Intent(Intent.ACTION_SEND).apply {
            type="application/json"
            putExtra(Intent.EXTRA_SUBJECT,"Diagnóstico Sr. Rotas ${BuildConfig.VERSION_NAME} · Field")
            putExtra(
                Intent.EXTRA_TEXT,
                "Diagnóstico técnico do Sr. Rotas com Radar Contextual e Access Resolver em anexo.",
            )
            putExtra(Intent.EXTRA_STREAM,uri)
            clipData=ClipData.newUri(context.contentResolver,"Diagnóstico Sr. Rotas Field",uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser=Intent.createChooser(send,"Compartilhar diagnóstico do Sr. Rotas")
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if(context !is Activity)chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}
