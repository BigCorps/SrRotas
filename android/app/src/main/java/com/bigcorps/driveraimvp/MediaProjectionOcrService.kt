package com.srrotas.app

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Motor principal do Sr. Rotas.
 *
 * 0.26.3 reforça a confiabilidade de campo:
 * - watchdog fora da thread que ele vigia;
 * - recuperação de worker morto, surface sem frames e OCR sem progresso;
 * - callback do ImageReader protegido contra exceções que matariam o looper;
 * - perda da MediaProjection não encerra automaticamente a jornada.
 */
class MediaProjectionOcrService : Service() {
    companion object {
        const val ACTION_START = "com.srrotas.app.action.START_PROJECTION"
        const val ACTION_STOP = "com.srrotas.app.action.STOP_PROJECTION"
        const val ACTION_MARK_FAILURE = "com.srrotas.app.action.MARK_READER_FAILURE"
        const val ACTION_RECOVER = "com.srrotas.app.action.RECOVER_READER"
        const val EXTRA_FORCE_FRESH_PROJECTION = "force_fresh_projection"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "sr_rotas_projection"
        private const val NOTIFICATION_ID = 2701
        private const val FRAME_SAMPLE_INTERVAL_MS = 250L
        private const val OCR_MAX_LONG_EDGE = 2100
        private const val CANDIDATE_DIAGNOSTIC_INTERVAL_MS = 1_500L
        private const val REJECTED_LOG_INTERVAL_MS = 10_000L
        private const val SEMANTIC_GAP_TIMEOUT_MS = 12_000L
        private const val SEMANTIC_RECOVERY_COOLDOWN_MS = 15_000L
    }

    private lateinit var repo: SettingsRepository
    private lateinit var dispatcher: OfferDispatcher
    private lateinit var projectionManager: MediaProjectionManager
    private lateinit var recognizer: OcrClientLifetimeV1<TextRecognizer>
    private val ocrBusy = AtomicBoolean(false)
    private val frameChangeDetector = FrameChangeDetector()
    private val performance = OcrPerformanceTracker()
    private lateinit var reliability: OfferEngineReliability0270
    private val frameLock = Any()

    /** Independente do HandlerThread de captura: continua vivo se o worker falhar. */
    private val watchdogHandler = Handler(Looper.getMainLooper())

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var worker: Handler? = null
    private var pendingFirstBitmap: Bitmap? = null
    private var pendingLatestBitmap: Bitmap? = null
    private var sessionJourneyId: String? = null

    @Volatile private var releasing = false
    @Volatile private var captureWidth = 1
    @Volatile private var captureHeight = 1
    @Volatile private var captureDensity = 1
    @Volatile private var capturedContentVisible = true
    @Volatile private var lastImageSeenAt = 0L
    @Volatile private var lastOcrCompletedAt = 0L
    @Volatile private var ocrStartedAt = 0L
    @Volatile private var ocrGeneration = 0L
    @Volatile private var lastRecoveryAt = 0L
    @Volatile private var lastWorkerHeartbeatAt = 0L
    @Volatile private var semanticGapStartedAt = 0L
    @Volatile private var lastSemanticRecoveryAt = 0L

    private var lastFrameAt = 0L
    private var lastRawFingerprint = 0
    private var lastCandidateDiagnosticAt = 0L
    private var lastRejectedLogAt = 0L
    private var scaleLogged = false

    private val captureHealthWatchdog = object : Runnable {
        override fun run() {
            if (releasing || projection == null) return

            val now = SystemClock.elapsedRealtime()
            reliability.checkpoint()
            val currentJourney = repo.currentJourneyId().takeIf(String::isNotBlank)
            val ownsJourney =
                sessionJourneyId != null && sessionJourneyId == currentJourney

            val workerResponsive =
                workerThread?.isAlive == true &&
                    lastWorkerHeartbeatAt > 0L &&
                    now - lastWorkerHeartbeatAt <= CaptureHealthPolicy025.NO_FRAME_TIMEOUT_MS

            val action = CaptureHealthPolicy025.decide(
                CaptureHealthPolicy025.Snapshot(
                    nowMs = now,
                    projectionActive = projection != null,
                    journeyOwned = ownsJourney,
                    screenInteractive = isScreenInteractive(),
                    // isAlive não detecta looper bloqueado; o pulso do próprio
                    // worker precisa estar recente para a captura ser saudável.
                    workerAlive = workerResponsive,
                    lastImageSeenAtMs = lastImageSeenAt,
                    lastOcrCompletedAtMs = lastOcrCompletedAt,
                    ocrBusy = ocrBusy.get(),
                    ocrStartedAtMs = ocrStartedAt,
                    lastRecoveryAtMs = lastRecoveryAt,
                ),
            )

            when (action) {
                CaptureHealthPolicy025.Action.REBUILD_CAPTURE_WORKER ->
                    rebuildCaptureWorker("watchdog_worker_dead")
                CaptureHealthPolicy025.Action.REARM_CAPTURE_SURFACE ->
                    rearmCaptureSurface("watchdog_no_frames")
                CaptureHealthPolicy025.Action.RESET_OCR_PIPELINE ->
                    resetOcrPipeline(
                        if (ocrBusy.get()) "watchdog_ocr_stall"
                        else "watchdog_ocr_no_progress",
                    )
                CaptureHealthPolicy025.Action.NONE -> Unit
            }

            if (
                action == CaptureHealthPolicy025.Action.NONE &&
                semanticGapStartedAt > 0L &&
                now - semanticGapStartedAt >= SEMANTIC_GAP_TIMEOUT_MS &&
                now - lastSemanticRecoveryAt >= SEMANTIC_RECOVERY_COOLDOWN_MS
            ) {
                // 0.29: OCR vivo + parser sem oferta completa é gap semântico,
                // não stall do ML Kit. O diagnóstico 0.28 mostrou 94 resets sem
                // falha técnica de OCR. Preservamos o recognizer e deixamos o
                // watchdog técnico acima agir apenas em stall/no-progress reais.
                lastSemanticRecoveryAt = now
                semanticGapStartedAt = now
                LocalLog.append(
                    this@MediaProjectionOcrService,
                    "0.29 · gap semântico observado; pipeline OCR preservado.",
                )
            }

            if (!releasing && projection != null) {
                watchdogHandler.postDelayed(
                    this,
                    CaptureHealthPolicy025.CHECK_INTERVAL_MS,
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        repo = SettingsRepository(this)
        dispatcher = OfferDispatcher(this)
        reliability = OfferEngineReliability0270(this)
        projectionManager = getSystemService(MediaProjectionManager::class.java)
        recognizer = newRecognizer()
        RadarHudTrace024.install(this)
        JourneyCoordinator.hydrateRuntime(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                releaseProjection("user_stop")
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_MARK_FAILURE -> {
                markReaderFailure("notification")
                return START_NOT_STICKY
            }
            ACTION_RECOVER -> {
                FieldCaptureRecoveryDiagnosticV1.record("technical_recovery_requested")
                manualRecoverReader("notification")
                return START_NOT_STICKY
            }
            ACTION_START -> startProjectionFromIntent(intent)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        // Destruição do serviço/callback do Android não transforma falha de
        // captura em encerramento de jornada. A mesma jornada pode ser recuperada.
        releaseProjection("service_destroyed", endJourneyIfOwned = false)
        ShadowOfferRecovery027033.cancelPending()
        if (::recognizer.isInitialized) runCatching { recognizer.retire() }
        super.onDestroy()
    }

    private fun startProjectionFromIntent(intent: Intent) {
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val resultData = getResultData(intent)
        val consentAuthorized = resultCode == Activity.RESULT_OK && resultData != null
        // Reconhece startForegroundService com consentimento, antes da corrida de encerramento.
        // Uma projection existente já possui seu próprio lifecycle foreground.
        if (FieldCaptureLifecycleV1.shouldAcknowledgeForeground(consentAuthorized, projection != null)) {
            startAsForeground()
        }
        val requestedJourney = repo.currentJourneyId().takeIf(String::isNotBlank)
        val forceFresh = intent.getBooleanExtra(EXTRA_FORCE_FRESH_PROJECTION, false)
        val journeyOpen = requestedJourney != null &&
            LocalStore.get(this).journey(requestedJourney)?.takeIf { it.endedAt == null } != null
        // Consentimento cancelado/inválido não desmonta uma sessão ainda existente.
        val freshRejected = (forceFresh || projection == null) && !FieldCaptureLifecycleV1.freshAuthorizationValid(
            journeyOpen = journeyOpen,
            resultAuthorized = resultCode == Activity.RESULT_OK,
            hasResultData = resultData != null,
        )
        if (freshRejected) {
            if (FieldCaptureLifecycleV1.shouldStopAfterRejectedFresh(freshRejected, projection != null)) {
                FieldCaptureRecoveryDiagnosticV1.record("fresh_projection_rejected_no_session")
                // minSdk 26: remove também a notificação do foreground recém-reconhecido.
                if (consentAuthorized) stopForeground(Service.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }
        if (FieldCaptureLifecycleV1.reuseExisting(forceFresh, projection != null, sessionJourneyId == requestedJourney)) return
        if (resultData == null) {
            LocalLog.append(this, "MediaProjection sem resultData")
            CaptureHealthState0263.markInactive(this, "missing_result_data")
            stopSelf()
            return
        }
        if (resultCode != Activity.RESULT_OK) {
            LocalLog.append(this, "MediaProjection não autorizado: resultCode=$resultCode")
            CaptureHealthState0263.markInactive(this, "not_authorized")
            stopSelf()
            return
        }
        if (projection != null) {
            releaseProjection("projection_superseded", endJourneyIfOwned = false)
            if (forceFresh) FieldCaptureRecoveryDiagnosticV1.record("fresh_projection_replaced")
        }
        releasing = false
        sessionJourneyId = requestedJourney

        frameChangeDetector.reset()
        performance.reset()
        DismissedOfferRegistry0221.reset()
        lastFrameAt = 0L
        lastRawFingerprint = 0
        lastCandidateDiagnosticAt = 0L
        lastRejectedLogAt = 0L
        scaleLogged = false
        capturedContentVisible = true
        ocrStartedAt = 0L
        lastRecoveryAt = 0L
        lastWorkerHeartbeatAt = 0L
        semanticGapStartedAt = 0L
        lastSemanticRecoveryAt = 0L
        ShadowOfferRecovery027033.resetForJourney()
        OfferAdmissionGate029.resetRuntime()
        ReaderAutoFailure027033.reset()

        val metrics = resources.displayMetrics
        captureWidth = metrics.widthPixels.coerceAtLeast(1)
        captureHeight = metrics.heightPixels.coerceAtLeast(1)
        captureDensity = metrics.densityDpi.coerceAtLeast(1)

        val thread = newWorkerThread()
        val handler = Handler(thread.looper)
        workerThread = thread
        worker = handler

        val mediaProjection = runCatching {
            projectionManager.getMediaProjection(resultCode, resultData)
        }.onFailure {
            LocalLog.append(this, "Falha ao obter MediaProjection: ${it.message}")
        }.getOrNull()

        if (mediaProjection == null) {
            thread.quitSafely()
            workerThread = null
            worker = null
            CaptureHealthState0263.markInactive(this, "projection_unavailable")
            stopSelf()
            return
        }
        projection = mediaProjection

        mediaProjection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    if (!FieldCaptureLifecycleV1.currentCallback(mediaProjection, projection)) {
                        FieldCaptureRecoveryDiagnosticV1.record("stale_projection_callback_ignored")
                        return
                    }
                    LocalLog.append(
                        this@MediaProjectionOcrService,
                        "MediaProjection encerrada pelo sistema/usuário · jornada preservada para recuperação",
                    )
                    releaseProjection(
                        "projection_stopped_by_system",
                        endJourneyIfOwned = false,
                    )
                    stopSelf()
                }

                override fun onCapturedContentResize(width: Int, height: Int) {
                    if (!FieldCaptureLifecycleV1.currentCallback(mediaProjection, projection)) return
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
                    if (width <= 0 || height <= 0) return
                    if (virtualDisplay == null) {
                        captureWidth = width
                        captureHeight = height
                    } else {
                        reconfigureCapturedContent(width, height)
                    }
                }

                override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
                    if (!FieldCaptureLifecycleV1.currentCallback(mediaProjection, projection)) return
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        capturedContentVisible = isVisible
                        LocalLog.append(
                            this@MediaProjectionOcrService,
                            "Conteúdo compartilhado ${if (isVisible) "visível" else "oculto"} · OCR permanece monitorado",
                        )
                    }
                }
            },
            Handler(Looper.getMainLooper()),
        )

        val reader = createReader(captureWidth, captureHeight, handler)
        imageReader = reader
        virtualDisplay = runCatching {
            mediaProjection.createVirtualDisplay(
                "SrRotas-OCR",
                captureWidth,
                captureHeight,
                captureDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler,
            )
        }.onFailure {
            LocalLog.append(this, "Falha ao criar VirtualDisplay: ${it.message}")
        }.getOrNull()

        if (virtualDisplay == null) {
            runCatching { reader.close() }
            imageReader = null
            releaseProjection("virtual_display_start_failed", endJourneyIfOwned = !forceFresh)
            stopSelf()
            return
        }

        val now = SystemClock.elapsedRealtime()
        lastImageSeenAt = now
        lastOcrCompletedAt = now
        lastWorkerHeartbeatAt = now
        armWorkerHeartbeat(handler)
        repo.setProjectionActive(true)
        CaptureHealthState0263.markActive(this, sessionJourneyId)
        if (forceFresh) FieldCaptureRecoveryDiagnosticV1.record("fresh_projection_started")
        reliability.begin(
            journeyId = sessionJourneyId,
            width = captureWidth,
            height = captureHeight,
        )
        watchdogHandler.removeCallbacks(captureHealthWatchdog)
        watchdogHandler.postDelayed(
            captureHealthWatchdog,
            CaptureHealthPolicy025.CHECK_INTERVAL_MS,
        )

        LocalLog.append(
            this,
            "Jornada MediaProjection iniciada: ${captureWidth}x${captureHeight} @ ${captureDensity}dpi · sessão=${sessionJourneyId?.take(8) ?: "?"} · watchdog=0.26.3 independente",
        )
        sendBroadcast(Intent(AppSignals.ACTION_CAPTURE_UPDATED).setPackage(packageName))
    }

    private fun newWorkerThread(): HandlerThread =
        HandlerThread("SrRotasProjection").also { it.start() }

    /**
     * Pulso executado no próprio worker. O watchdog da main thread compara o
     * horário deste pulso; se o looper ficar bloqueado, a thread pode continuar
     * viva, mas será tratada como não responsiva e reconstruída.
     */
    private fun armWorkerHeartbeat(handler: Handler) {
        handler.post(
            object : Runnable {
                override fun run() {
                    if (worker !== handler || projection == null || releasing) return
                    lastWorkerHeartbeatAt = SystemClock.elapsedRealtime()
                    handler.postDelayed(this, 2_000L)
                }
            },
        )
    }

    private fun createReader(width: Int, height: Int, handler: Handler): ImageReader =
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).also { reader ->
            reader.setOnImageAvailableListener(
                { available ->
                    runCatching { onImage(available, width, height) }
                        .onFailure {
                            LocalLog.append(
                                this,
                                "ImageReader protegido após exceção: ${it.javaClass.simpleName} · ${it.message}",
                            )
                        }
                },
                handler,
            )
        }

    private fun reconfigureCapturedContent(width: Int, height: Int) {
        val handler = worker ?: return
        val expectedProjection = projection ?: return
        handler.post {
            if (!FieldCaptureLifecycleV1.currentCallback(expectedProjection, projection)) return@post
            if (width == captureWidth && height == captureHeight) return@post

            synchronized(frameLock) { recyclePendingLocked() }
            frameChangeDetector.reset()
            val old = imageReader
            val replacement =
                runCatching { createReader(width, height, handler) }
                    .getOrNull() ?: return@post

            val changed = runCatching {
                virtualDisplay?.resize(width, height, captureDensity)
                virtualDisplay?.setSurface(replacement.surface)
            }.onFailure {
                LocalLog.append(this, "Falha ao redimensionar captura: ${it.message}")
            }.isSuccess

            if (!changed) {
                runCatching { replacement.close() }
                return@post
            }

            imageReader = replacement
            captureWidth = width
            captureHeight = height
            reliability.captureResized(width, height)
            lastImageSeenAt = SystemClock.elapsedRealtime()
            lastFrameAt = 0L
            old?.setOnImageAvailableListener(null, null)
            runCatching { old?.close() }
            LocalLog.append(this, "Captura ajustada: ${width}x${height}")
        }
    }

    /**
     * Recria somente ImageReader/surface, preservando MediaProjection e jornada.
     */
    private fun rearmCaptureSurface(reason: String) {
        val handler = worker ?: return
        if (workerThread?.isAlive != true || projection == null || virtualDisplay == null || releasing) {
            return
        }

        val old = imageReader
        val replacement = runCatching {
            createReader(captureWidth, captureHeight, handler)
        }.onFailure {
            LocalLog.append(this, "Watchdog não criou novo ImageReader: ${it.message}")
        }.getOrNull() ?: return

        val swapped = runCatching {
            virtualDisplay?.setSurface(replacement.surface)
        }.onFailure {
            LocalLog.append(this, "Watchdog não rearmou surface: ${it.message}")
        }.isSuccess

        if (!swapped) {
            runCatching { replacement.close() }
            return
        }

        imageReader = replacement
        old?.setOnImageAvailableListener(null, null)
        runCatching { old?.close() }
        synchronized(frameLock) { recyclePendingLocked() }
        frameChangeDetector.reset()
        lastFrameAt = 0L
        lastImageSeenAt = SystemClock.elapsedRealtime()
        lastRecoveryAt = lastImageSeenAt
        reliability.recovery("surface_rearm", reason)
        LocalLog.append(
            this,
            "Watchdog 0.26.3 rearmou captura sem encerrar jornada · $reason · visibilidade=$capturedContentVisible",
        )
    }

    /**
     * Se o próprio HandlerThread morrer, um watchdog hospedado nele jamais roda.
     * Por isso a 0.26.3 reconstrói worker + ImageReader a partir da main thread.
     */
    private fun rebuildCaptureWorker(reason: String) {
        if (projection == null || virtualDisplay == null || releasing) return

        val oldReader = imageReader
        val oldThread = workerThread
        val newThread = newWorkerThread()
        val newHandler = Handler(newThread.looper)
        val replacement = runCatching {
            createReader(captureWidth, captureHeight, newHandler)
        }.onFailure {
            LocalLog.append(this, "Watchdog não recriou worker/ImageReader: ${it.message}")
        }.getOrNull()

        if (replacement == null) {
            newThread.quitSafely()
            return
        }

        val swapped = runCatching {
            virtualDisplay?.setSurface(replacement.surface)
        }.onFailure {
            LocalLog.append(this, "Watchdog não ligou surface ao novo worker: ${it.message}")
        }.isSuccess

        if (!swapped) {
            runCatching { replacement.close() }
            newThread.quitSafely()
            return
        }

        synchronized(frameLock) {
            ocrGeneration += 1L
            recyclePendingLocked()
            ocrBusy.set(false)
            ocrStartedAt = 0L
        }

        workerThread = newThread
        worker = newHandler
        imageReader = replacement
        lastWorkerHeartbeatAt = SystemClock.elapsedRealtime()
        armWorkerHeartbeat(newHandler)

        oldReader?.setOnImageAvailableListener(null, null)
        runCatching { oldReader?.close() }
        runCatching { oldThread?.quitSafely() }

        frameChangeDetector.reset()
        val now = SystemClock.elapsedRealtime()
        lastFrameAt = 0L
        lastImageSeenAt = now
        lastOcrCompletedAt = now
        lastRecoveryAt = now
        reliability.recovery("worker_rebuild", reason)
        LocalLog.append(
            this,
            "Watchdog 0.26.3 reconstruiu thread de captura sem encerrar jornada · $reason",
        )
    }

    /**
     * Recupera um Task do ML Kit que não concluiu/progrediu em tempo anormal.
     */
    private fun resetOcrPipeline(reason: String) {
        if (projection == null || releasing) return
        if (NativeOcrOwnershipV1.state(this) != NativeOcrLockV1.State.IDLE) {
            lastRecoveryAt = SystemClock.elapsedRealtime()
            reliability.recovery("ocr_wait_native", reason)
            return
        }

        val oldRecognizer = synchronized(frameLock) {
            val previous = recognizer
            ocrGeneration += 1L
            recognizer = newRecognizer()
            recyclePendingLocked()
            ocrBusy.set(false)
            ocrStartedAt = 0L
            previous
        }
        runCatching { oldRecognizer.retire() }
        frameChangeDetector.reset()
        lastFrameAt = 0L
        val now = SystemClock.elapsedRealtime()
        lastOcrCompletedAt = now
        lastRecoveryAt = now
        reliability.recovery("ocr_reset", reason)
        LocalLog.append(
            this,
            "Watchdog 0.26.3 reiniciou pipeline OCR sem encerrar jornada · $reason",
        )
    }

    private fun markReaderFailure(source: String) {
        reliability.markFailure(source)
        LocalLog.append(
            this,
            "0.27.0-alpha2 · falha de leitura registrada manualmente · origem=$source",
        )
    }

    /**
     * Recuperação manual sem encerrar a jornada e sem solicitar novamente
     * MediaProjection enquanto a autorização atual continuar válida.
     *
     * Não limpa histórico, OfferDeduplicator nem corridas realizadas.
     */
    private fun manualRecoverReader(source: String) {
        markReaderFailure("before_recovery:$source")

        if (projection == null || virtualDisplay == null || releasing) {
            reliability.recovery("manual_recovery_unavailable", source)
            LocalLog.append(
                this,
                "0.27.0-alpha2 · recuperação manual indisponível: captura não está ativa",
            )
            return
        }

        val now = SystemClock.elapsedRealtime()
        val workerResponsive =
            workerThread?.isAlive == true &&
                lastWorkerHeartbeatAt > 0L &&
                now - lastWorkerHeartbeatAt <= CaptureHealthPolicy025.NO_FRAME_TIMEOUT_MS

        // Reinicia sempre o recognizer/fila. Se o worker também estiver
        // degradado, reconstrói a thread em seguida.
        resetOcrPipeline("manual_recovery:$source")
        if (workerResponsive) {
            rearmCaptureSurface("manual_recovery:$source")
        } else {
            rebuildCaptureWorker("manual_recovery:$source")
        }

        reliability.recovery("manual_recovery", source)
        CaptureHealthState0263.heartbeat(this, sessionJourneyId)
        sendBroadcast(Intent(AppSignals.ACTION_CAPTURE_UPDATED).setPackage(packageName))
        LocalLog.append(
            this,
            "0.27.0-alpha2 · leitura reiniciada sem encerrar jornada · origem=$source",
        )
    }

    private fun onImage(reader: ImageReader, expectedWidth: Int, expectedHeight: Int) {
        val frameGeneration = synchronized(frameLock) {
            if (reader !== imageReader || projection == null) return
            ocrGeneration
        }
        var image: Image? = null
        try {
            val acquired = reader.acquireLatestImage() ?: return
            image = acquired
            val now = SystemClock.elapsedRealtime()
            lastImageSeenAt = now
            reliability.frameSeen()

            if (now - lastFrameAt < FRAME_SAMPLE_INTERVAL_MS) return
            lastFrameAt = now
            performance.sampled()
            reliability.sampled()

            val source = runCatching {
                imageToBitmap(acquired, expectedWidth, expectedHeight)
            }.onFailure {
                LocalLog.append(this, "Falha convertendo frame: ${it.message}")
            }.getOrNull() ?: return

            val changeDecision = synchronized(frameLock) {
                if (frameGeneration != ocrGeneration || projection == null) {
                    source.recycle()
                    return
                }
                frameChangeDetector.evaluate(source)
            }
            reliability.detector(changeDecision)
            if (!changeDecision.process) {
                performance.unchanged()
                source.recycle()
                return
            }
            queueOrProcess(prepareForOcr(source), frameGeneration)
        } catch (error: Throwable) {
            LocalLog.append(
                this,
                "Frame isolado descartado sem derrubar captura: ${error.javaClass.simpleName} · ${error.message}",
            )
        } finally {
            runCatching { image?.close() }
        }
    }

    private fun prepareForOcr(source: Bitmap): Bitmap {
        val longEdge = maxOf(source.width, source.height)
        if (longEdge <= OCR_MAX_LONG_EDGE) return source
        val scale = OCR_MAX_LONG_EDGE.toFloat() / longEdge.toFloat()
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = runCatching {
            Bitmap.createScaledBitmap(source, width, height, true)
        }.getOrNull() ?: return source
        if (scaled !== source) {
            if (!scaleLogged) {
                scaleLogged = true
                LocalLog.append(
                    this,
                    "OCR otimizado: ${source.width}x${source.height} -> ${scaled.width}x${scaled.height}",
                )
            }
            source.recycle()
        }
        return scaled
    }

    private fun queueOrProcess(bitmap: Bitmap, generation: Long) {
        synchronized(frameLock) {
            if (projection == null || generation != ocrGeneration) {
                bitmap.recycle()
                return
            }
            if (ocrBusy.get()) {
                // RC3.3: latest-frame-wins. Evita fila velha de OCR quando ML Kit
                // demora; o frame mais recente substitui qualquer pendente.
                pendingFirstBitmap?.recycle()
                pendingFirstBitmap = null
                pendingLatestBitmap?.recycle()
                pendingLatestBitmap = bitmap
                performance.queued(true)
                reliability.queued(true)
                return
            }
            ocrBusy.set(true)
        }
        processBitmap(bitmap, generation)
    }

    private val m1Temporal = UberM1TemporalRecoveryV1()

    private fun processBitmap(bitmap: Bitmap, generation: Long, retryUntil: Long = SystemClock.elapsedRealtime() + 2_500L) {
        val startedAt = SystemClock.elapsedRealtime()
        val ownership = NativeOcrOwnershipV1.acquire(this, NativeOcrLockV1.Kind.M1)
        if (ownership == null) {
            val handler = worker
            val canRetry = handler != null && startedAt < retryUntil &&
                NativeOcrOwnershipV1.state(this) == NativeOcrLockV1.State.BUSY
            synchronized(frameLock) {
                if (generation != ocrGeneration || projection == null) {
                    bitmap.recycle()
                    return
                }
                if (canRetry && handler!!.postDelayed({ retryPendingOcr(generation, retryUntil) }, 250L)) {
                    if (pendingLatestBitmap == null) pendingLatestBitmap = bitmap else bitmap.recycle()
                } else {
                    recyclePendingLocked()
                    bitmap.recycle()
                    ocrBusy.set(false)
                    ocrStartedAt = 0L
                    frameChangeDetector.reset()
                }
            }
            return
        }
        val settings = try { repo.load() } catch (_: Exception) {
            ownership.complete()
            finishOcr(bitmap, generation)
            return
        }
        var lifetime: OcrClientLifetimeV1<TextRecognizer>? = null
        val task = try {
            synchronized(frameLock) {
                if (generation != ocrGeneration || projection == null) null else {
                    val owner = recognizer
                    val client = owner.begin()
                    if (client == null) null else {
                        lifetime = owner
                        ocrStartedAt = startedAt
                        client.process(InputImage.fromBitmap(bitmap, 0))
                    }
                }
            }
        } catch (error: Exception) {
            LocalLog.append(this, "OCR M1 não iniciou: ${error.javaClass.simpleName}")
            null
        }
        if (task == null) {
            lifetime?.end()
            ownership.complete()
            finishOcr(bitmap, generation)
            return
        }
        RadarHudTrace024.record(RadarHudTrace024.Stage.FRAME_CAPTURED, mapOf("width" to bitmap.width, "height" to bitmap.height))
        reliability.ocrStarted(bitmap.width, bitmap.height)
        var detectedOffers = 0
        task
            .addOnSuccessListener { result ->
                if (generation != ocrGeneration || projection == null) return@addOnSuccessListener

                RadarHudTrace024.recordOcr(
                    chars = result.text.length,
                    blocks = result.textBlocks.size,
                    rawText = result.text,
                )

                val spatialLines = OfferSpatialIsolation0221.lines(result)
                val fareLines = spatialLines.filter {
                    FlexibleDriverOfferParser.primaryFare(it.text) != null
                }
                val nonEmptyClusters = fareLines.count { fareLine ->
                    OfferSpatialIsolation0221.clusterAroundFare(
                        lines = spatialLines,
                        fareLine = fareLine,
                        frameWidth = bitmap.width,
                        frameHeight = bitmap.height,
                    ).isNotEmpty()
                }
                RadarHudTrace024.record(
                    RadarHudTrace024.Stage.SPATIAL_DIAGNOSTIC,
                    mapOf(
                        "lines" to spatialLines.size,
                        "fare_lines" to fareLines.size,
                        "clusters" to nonEmptyClusters,
                        "geometry_pairs" to FlexibleDriverOfferParser.geometryCount(result.text),
                        "uber_anchor" to OfferSpatialIsolation0221.hasUberOfferAnchor(result.text),
                        "99_anchor" to OfferSpatialIsolation0221.has99OfferAnchor(result.text),
                        "navigation_noise" to OfferSpatialIsolation0221.navigationNoise(spatialLines),
                    ),
                )

                var routed = DriverPlatformOfferRouter.parse(
                    result = result,
                    settings = settings,
                    frameWidth = bitmap.width,
                    frameHeight = bitmap.height,
                )
                // Recovery M1 usa somente as linhas do MESMO OCR já recebido.
                // Sem Reader2, segundo TextRecognizer, Bitmap ou bypass de gates.
                val canRecover = routed.platform == "uber" && routed.candidate && routed.offers.isEmpty() && !routed.ownApp
                val temporalFares = if (canRecover) MoneyRoleResolver030.primarySpatialFareLines(spatialLines) else emptyList()
                val temporalFare = temporalFares.singleOrNull()
                val temporalCluster = temporalFare?.let {
                    OfferSpatialIsolation0221.clusterAroundFare(spatialLines, it, bitmap.width, bitmap.height)
                }.orEmpty()
                val temporalText = temporalCluster.joinToString("\n") { it.text }
                val temporalAt = SystemClock.elapsedRealtime()
                val temporal = m1Temporal.observe(UberM1TemporalRecoveryV1.Frame(
                    scope = repo.currentJourneyId().takeIf(String::isNotBlank)?.let { "$it|$generation" }.orEmpty(),
                    at = temporalAt, width = bitmap.width, height = bitmap.height,
                    candidate = canRecover,
                    anchor = OfferSpatialIsolation0221.hasExplicitUberCardAnchor(temporalText) &&
                        !OfferSpatialIsolation0221.has99OfferAnchor(result.text),
                    navigationNoise = canRecover && OfferSpatialIsolation0221.navigationNoise(spatialLines),
                    fares = temporalFares.mapNotNull { FlexibleDriverOfferParser.primaryFare(it.text) },
                    fareX = temporalFare?.box?.centerX()?.toDouble() ?: 0.0,
                    fareY = temporalFare?.box?.centerY()?.toDouble() ?: 0.0,
                    lines = temporalCluster.map { UberM1TemporalRecoveryV1.Line(it.text,
                        it.box.left, it.box.top, it.box.right, it.box.bottom) },
                ))
                if (temporal.buffered > 0) watchdogHandler.postDelayed({ m1Temporal.expire(temporalAt) }, 2_001L)
                val temporalOffers = temporal.lines?.let { merged ->
                    val text = merged.joinToString("\n") { it.text }
                    val spatial = merged.map { SpatialOcrLine(it.text,
                        android.graphics.Rect(it.left, it.top, it.right, it.bottom)) }
                    OfferParser.parse(
                        rawText = text, sourcePackage = AppSignals.UBER_PACKAGE,
                        captureMethod = "media-projection-ocr/uber-m1-temporal",
                        settings = settings, confidence = 0.80,
                        offerType = if (text.contains("selecionar", true) || text.contains("radar de viagens", true)) "radar" else "exclusive",
                    )?.let { listOf(OfferContextExtractor0221.attach(it.copy(platform = "uber"), spatial)) }
                }.orEmpty()
                if (temporalOffers.isNotEmpty()) routed = routed.copy(offers = temporalOffers, reason = "m1_temporal_recovery")
                if (temporal.attempted > 0) RadarHudTrace024.record(RadarHudTrace024.Stage.M1_TEMPORAL_DIAGNOSTIC, mapOf(
                    "m1_temporal_attempts" to temporal.attempted,
                    "m1_temporal_frames_buffered" to temporal.buffered,
                    "m1_temporal_recovered_candidates" to if (temporal.lines != null) 1 else 0,
                    "m1_temporal_conflict_skips" to temporal.conflict,
                    "m1_temporal_stale_skips" to temporal.stale,
                ))
                RadarHudTrace024.recordRoute(
                    platform = routed.platform,
                    candidate = routed.candidate,
                    ownApp = routed.ownApp,
                    reason = routed.reason,
                    offers = routed.offers.size,
                )
                reliability.route(
                    platform = routed.platform,
                    candidate = routed.candidate,
                    ownApp = routed.ownApp,
                    reason = routed.reason,
                    offers = routed.offers.size,
                )
                if (routed.ownApp) return@addOnSuccessListener

                val offers = routed.offers
                detectedOffers = offers.size
                val integrity = offers.associateWith(OfferIntegrityGate027033::assess)
                val completeOffers = integrity.filterValues { it.ready }.keys.toList()
                val incompleteOffers = integrity.filterValues { !it.ready }.keys.toList()
                if (temporalOffers.isNotEmpty()) RadarHudTrace024.record(
                    RadarHudTrace024.Stage.M1_TEMPORAL_DIAGNOSTIC, mapOf(
                        "m1_temporal_recovered_offers" to completeOffers.size,
                        "m1_temporal_integrity_rejects" to incompleteOffers.size,
                    ),
                )

                if (offers.isNotEmpty()) {
                    val shadowResults = offers.map(HistoricalOfferShadowValidator0270::evaluate)
                    reliability.shadowEvaluation(
                        offerCount = offers.size,
                        tailOfferCount = shadowResults.count { it.tailSignals.isNotEmpty() },
                        inconsistentOfferCount = shadowResults.count { it.consistencySignals.isNotEmpty() },
                        signals = shadowResults.flatMap { it.allSignals },
                    )
                }

                if (completeOffers.isNotEmpty()) {
                    semanticGapStartedAt = 0L
                    completeOffers.forEach {
                        RadarHudTrace024.recordOffer(RadarHudTrace024.Stage.PARSED, it, routed.reason)
                    }
                    RadarHudTrace024.record(
                        RadarHudTrace024.Stage.DISPATCH_INPUT,
                        mapOf(
                            "platform" to (routed.platform ?: ""),
                            "offers" to completeOffers.size,
                            "blocked_incomplete" to incompleteOffers.size,
                            "reason" to routed.reason.take(120),
                        ),
                    )
                    val dispatchStarted = SystemClock.elapsedRealtime()
                    dispatcher.submitStabilized(completeOffers)
                    performance.dispatchCompleted(SystemClock.elapsedRealtime() - dispatchStarted)
                    if (settings.privateScreenshotEnabled) {
                        completeOffers.maxByOrNull { it.confidence }
                            ?.let { PrivateScreenshotStore.save(this, bitmap, it) }
                    }
                }

                val needsRecovery = incompleteOffers.isNotEmpty() || (completeOffers.isEmpty() && routed.candidate)
                if (needsRecovery) {
                    if (semanticGapStartedAt <= 0L) semanticGapStartedAt = SystemClock.elapsedRealtime()
                    val flags = incompleteOffers
                        .flatMap { integrity[it]?.flags.orEmpty() }
                        .distinct()
                        .take(5)
                    RadarHudTrace024.record(
                        RadarHudTrace024.Stage.PARSE_REJECTED,
                        mapOf(
                            "platform" to (routed.platform ?: ""),
                            "reason" to "rc33_integrity:${flags.joinToString(",")}".take(120),
                            "chars" to result.text.length,
                            "blocked_offers" to incompleteOffers.size,
                        ),
                    )
                    val method = routed.platform?.let { "media-projection-ocr/$it" } ?: "media-projection-ocr"
                    saveCandidateDiagnosticOnce(result.text, method)
                    val known = completeOffers.map { it.dedupeKey }.toSet()
                    val journeyAtSubmit = repo.currentJourneyId().takeIf(String::isNotBlank)
                    ShadowOfferRecovery027033.submit(
                        context = this,
                        source = bitmap,
                        settings = settings,
                        journeyId = journeyAtSubmit,
                        reason = (flags.firstOrNull() ?: routed.reason).take(90),
                    ) { recovered ->
                        watchdogHandler.post {
                            val currentJourney = repo.currentJourneyId().takeIf(String::isNotBlank)
                            if (projection == null || currentJourney != journeyAtSubmit) return@post
                            val fresh = recovered.filter { it.dedupeKey !in known && OfferIntegrityGate027033.assess(it).ready }
                            if (fresh.isNotEmpty()) {
                                semanticGapStartedAt = 0L
                                fresh.forEach {
                                    RadarHudTrace024.recordOffer(
                                        RadarHudTrace024.Stage.PARSED,
                                        it,
                                        "rc33_shadow_recovered",
                                    )
                                }
                                dispatcher.submitStabilized(fresh)
                                LocalLog.append(
                                    this@MediaProjectionOcrService,
                                    "0.29 recuperou ${fresh.size} oferta(s) completa(s) por caminho compatível.",
                                )
                            }
                        }
                    }
                } else if (completeOffers.isEmpty()) {
                    logRejectedFrame(routed.reason, result.text.length)
                }
            }
            .addOnFailureListener {
                if (generation != ocrGeneration) return@addOnFailureListener
                RadarHudTrace024.record(
                    RadarHudTrace024.Stage.OCR_FAIL,
                    mapOf("error" to (it.message ?: "unknown").take(120)),
                )
                reliability.ocrFailed()
                LocalLog.append(this, "OCR MediaProjection falhou: ${it.message}")
            }
            .addOnCompleteListener {
                try {
                    if (generation != ocrGeneration) return@addOnCompleteListener
                    lastOcrCompletedAt = SystemClock.elapsedRealtime()
                    val ocrDurationMs = lastOcrCompletedAt - startedAt
                    performance.ocrCompleted(
                        ocrDurationMs,
                        detectedOffers,
                    )
                    reliability.ocrCompleted(
                        durationMs = ocrDurationMs,
                        detectedOffers = detectedOffers,
                    )
                    val currentJourney = repo.currentJourneyId().takeIf(String::isNotBlank)
                    if (projection != null && sessionJourneyId != null && sessionJourneyId == currentJourney) {
                        CaptureHealthState0263.heartbeat(this, sessionJourneyId)
                    }
                } finally {
                    lifetime?.end()
                    ownership.complete()
                    finishOcr(bitmap, generation)
                }
            }
    }

    private fun retryPendingOcr(generation: Long, retryUntil: Long) {
        val next = synchronized(frameLock) {
            if (generation != ocrGeneration || projection == null) return
            if (SystemClock.elapsedRealtime() >= retryUntil) {
                recyclePendingLocked()
                ocrBusy.set(false)
                ocrStartedAt = 0L
                frameChangeDetector.reset()
                return
            }
            pendingLatestBitmap.also { pendingLatestBitmap = null }
        }
        next?.let { processBitmap(it, generation, retryUntil) }
    }

    private fun finishOcr(bitmap: Bitmap, generation: Long) {
        if (!bitmap.isRecycled) bitmap.recycle()
        if (generation != ocrGeneration) return

        var next: Bitmap? = null
        synchronized(frameLock) {
            if (generation != ocrGeneration) return@synchronized
            if (projection == null) {
                recyclePendingLocked()
                ocrBusy.set(false)
                ocrStartedAt = 0L
            } else when {
                pendingLatestBitmap != null -> {
                    next = pendingLatestBitmap
                    pendingLatestBitmap = null
                }
                else -> {
                    ocrBusy.set(false)
                    ocrStartedAt = 0L
                }
            }
        }
        next?.let {
            if (projection != null && generation == ocrGeneration) {
                processBitmap(it, generation)
            } else {
                it.recycle()
                ocrBusy.set(false)
                ocrStartedAt = 0L
            }
        }
    }

    private fun imageToBitmap(image: Image, width: Int, height: Int): Bitmap {
        val plane = image.planes.first()
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + (rowPadding / pixelStride)
        val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        if (paddedWidth == width) return padded
        val cropped = Bitmap.createBitmap(padded, 0, 0, width, height)
        padded.recycle()
        return cropped
    }

    private fun saveCandidateDiagnosticOnce(raw: String, method: String) {
        val sanitized = DriverOcrNormalizer.sanitize(raw)
        if (sanitized.isBlank()) return
        val fp = sanitized.hashCode()
        val now = SystemClock.elapsedRealtime()
        if (fp == lastRawFingerprint ||
            now - lastCandidateDiagnosticAt < CANDIDATE_DIAGNOSTIC_INTERVAL_MS
        ) return
        lastRawFingerprint = fp
        lastCandidateDiagnosticAt = now
        dispatcher.saveDiagnostic(sanitized, method)
    }

    private fun logRejectedFrame(label: String, chars: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRejectedLogAt < REJECTED_LOG_INTERVAL_MS) return
        lastRejectedLogAt = now
        LocalLog.append(this, "FRAME ignorado · $label · $chars caracteres")
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val flags =
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            flags,
        )
        val markFailure = PendingIntent.getService(
            this,
            2702,
            Intent(this, MediaProjectionOcrService::class.java)
                .setAction(ACTION_MARK_FAILURE),
            flags,
        )
        val recoverReader = PendingIntent.getService(
            this,
            2703,
            Intent(this, MediaProjectionOcrService::class.java)
                .setAction(ACTION_RECOVER),
            flags,
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(R.string.projection_notification_title))
            .setContentText(
                "Leitura ativa · registre a falha ou reinicie sem encerrar a jornada.",
            )
            .setContentIntent(pending)
            .addAction(
                android.R.drawable.ic_menu_info_details,
                "Registrar falha",
                markFailure,
            )
            .addAction(
                android.R.drawable.ic_media_play,
                "Reiniciar leitura",
                recoverReader,
            )
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.projection_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Mantém a jornada de análise OCR ativa."
                    setShowBadge(false)
                },
            )
        }
    }

    private fun releaseProjection(reason: String, endJourneyIfOwned: Boolean = true) {
        m1Temporal.clear()
        if (releasing) return
        releasing = true

        val ownedJourney = sessionJourneyId
        val currentJourney = repo.currentJourneyId().takeIf(String::isNotBlank)
        val ownsCurrentJourney = ownedJourney != null && ownedJourney == currentJourney

        if (ownsCurrentJourney || currentJourney == null) {
            repo.setProjectionActive(false)
        }
        CaptureHealthState0263.markInactive(this, reason)

        watchdogHandler.removeCallbacks(captureHealthWatchdog)
        worker?.removeCallbacks(captureHealthWatchdog)
        imageReader?.setOnImageAvailableListener(null, null)
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null

        val currentProjection = projection
        projection = null
        runCatching { currentProjection?.stop() }

        synchronized(frameLock) {
            ocrGeneration += 1L
            recyclePendingLocked()
            ocrBusy.set(false)
            ocrStartedAt = 0L
        }
        workerThread?.quitSafely()
        workerThread = null
        worker = null
        lastWorkerHeartbeatAt = 0L
        frameChangeDetector.reset()
        ShadowOfferRecovery027033.cancelPending()
        semanticGapStartedAt = 0L

        if (ownsCurrentJourney) {
            dispatcher.flushStabilized()
        }
        reliability.end(reason)
        LocalLog.append(this, performance.snapshot().logLine())
        dispatcher.hideOverlay()

        if (endJourneyIfOwned && ownsCurrentJourney) {
            JourneyCoordinator.endJourney(this, reason)
            LocalLog.append(
                this,
                "Jornada encerrada pela sessão ${ownedJourney?.take(8) ?: "?"}: $reason",
            )
        } else if (ownsCurrentJourney) {
            LocalLog.append(
                this,
                "Captura encerrada sem finalizar jornada ${ownedJourney?.take(8) ?: "?"} · motivo=$reason",
            )
        } else if (ownedJourney != null && currentJourney != null && ownedJourney != currentJourney) {
            LocalLog.append(
                this,
                "Sessão OCR antiga ${ownedJourney.take(8)} encerrada sem afetar a jornada nova ${currentJourney.take(8)}",
            )
        }

        sessionJourneyId = null
        sendBroadcast(Intent(AppSignals.ACTION_CAPTURE_UPDATED).setPackage(packageName))
    }

    private fun recyclePendingLocked() {
        pendingFirstBitmap?.recycle()
        pendingLatestBitmap?.recycle()
        pendingFirstBitmap = null
        pendingLatestBitmap = null
    }

    private fun isScreenInteractive(): Boolean =
        runCatching { getSystemService(PowerManager::class.java).isInteractive }
            .getOrDefault(true)

    @Suppress("DEPRECATION")
    private fun getResultData(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }

    private fun newRecognizer() = OcrClientLifetimeV1(TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS))
}
