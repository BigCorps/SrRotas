package com.srrotas.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/** Manual screenshot review in :rescan process, with recalculated preview only.
 * Never overwrites an official offer or calls the historical importer. */
class OfferRescanActivityV1 : Activity() {
    companion object {
        private const val PICK = 9701
        private const val EXTRA_VERIFIED_ORIGINAL = "verified_original"
        private val executor = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())
        @Volatile private var lastDrop: OfferDropDiagnosis109.Result? = null
        /** BR-16: only the exact, verified original for this recorded offer. */
        fun openOriginal(context: Context, offerId: String) {
            context.startActivity(Intent(context, OfferRescanActivityV1::class.java).apply {
                putExtra("offer_id", offerId)
                putExtra(EXTRA_VERIFIED_ORIGINAL, true)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
        fun open(context: Context, offerId: String?) {
            context.startActivity(Intent(context,OfferRescanActivityV1::class.java).apply {
                putExtra("offer_id",offerId)
                if(context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private lateinit var stateView: TextView
    private var state = RescanState109.AGUARDANDO
    private lateinit var preview: ImageView
    private lateinit var confirm: TextView
    private lateinit var choose: TextView
    private var bitmap: Bitmap? = null
    private var original: RideOffer? = null
    private var verifiedOriginalOnly = false
    private var generation = 0
    private var operation = false
    private var destroyed = false
    private var warning: Runnable? = null
    private var hardTimeout: Runnable? = null
    private var notice = "Selecione uma imagem da oferta para conferir."
    private lateinit var actions: LinearLayout
    private var queued = false
    private var resumed = false
    // vc111: janela de releitura concedida pelo processo principal durante a jornada.
    private var slotNonce: String? = null
    private var slotPolls = 0
    private val pollSlot = Runnable { checkSlot() }
    private val recheck = Runnable { recheckQueue() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UiKit.applySystemBars(this)
        original = intent.getStringExtra("offer_id")?.let { LocalStore.get(this).offerByLocalId(it) }
        verifiedOriginalOnly = intent.getBooleanExtra(EXTRA_VERIFIED_ORIGINAL, false)
        if (verifiedOriginalOnly) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@OfferRescanActivityV1,16),UiKit.dp(this@OfferRescanActivityV1,16),
                UiKit.dp(this@OfferRescanActivityV1,16),UiKit.dp(this@OfferRescanActivityV1,24))
            setBackgroundColor(SrUi023.palette(this@OfferRescanActivityV1).background)
        }
        val scroll = ScrollView(this).apply { addView(body); isFillViewport = true }
        setContentView(scroll)
        UiKit.applySafeArea(scroll)
        body.addView(SrUi023.title(this,"Revisar captura",22f))
        body.addView(SrUi023.body(this, (if (verifiedOriginalOnly) "Imagem original vinculada a esta oferta. " else "Selecione um print. ") +
            "A revisão recalcula os indicadores sem alterar os dados oficiais. Não precisa pausar a jornada; a releitura é feita entre corridas, com uma pausa curta da leitura oficial.", 12f))
        choose = UiKit.primaryButton(this,"Escolher imagem da galeria") { pick() }
        body.addView(UiKit.margin(choose,top=12))
        if (verifiedOriginalOnly) choose.visibility = android.view.View.GONE
        preview = ImageView(this).apply {
            adjustViewBounds = true
            maxHeight = UiKit.dp(this@OfferRescanActivityV1,320)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Prévia da imagem escolhida"
        }
        body.addView(UiKit.margin(preview,top=10))
        confirm = UiKit.secondaryButton(this,"Revisar leitura") { scan() }.apply { isEnabled = false }
        body.addView(UiKit.margin(confirm,top=8))
        stateView = SrUi023.title(this,RescanState109.AGUARDANDO.label,15f)
        body.addView(UiKit.margin(stateView,top=8))
        status = SrUi023.body(this,"",11f)
        body.addView(UiKit.margin(status,top=4))
        actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(actions)
        val technical=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            visibility=android.view.View.GONE
            addView(SrUi023.body(this@OfferRescanActivityV1,
                ScreenshotRescanComparisonV1.original(original),11f))
            addView(UiKit.secondaryButton(this@OfferRescanActivityV1,
                if(ScreenshotRescanGateV1.enabled(this@OfferRescanActivityV1))
                    "Desativar rescan (rollback)" else "Ativar rescan Field") {
                ScreenshotRescanGateV1.setEnabled(this@OfferRescanActivityV1,
                    !ScreenshotRescanGateV1.enabled(this@OfferRescanActivityV1))
                finish()
            })
        }
        body.addView(UiKit.secondaryButton(this,"Detalhes e opções técnicas") {
            technical.visibility=if(technical.visibility==android.view.View.VISIBLE)
                android.view.View.GONE else android.view.View.VISIBLE
        })
        body.addView(technical)
        body.addView(UiKit.secondaryButton(this,"Voltar") { finish() })
        val block = refreshSafety()
        if (verifiedOriginalOnly) {
            val offerId = original?.localId
            if (offerId == null) {
                notice = OriginalCaptureLookupV1.UNAVAILABLE
                refreshSafety()
            } else {
                val app = applicationContext
                loadBitmap("Captura original: integridade SHA-256 conferida. Nenhuma releitura foi executada.") {
                    val result = OriginalCaptureLookupV1.resolve(app, offerId)
                    val snapshot = result.snapshot ?: throw OriginalRescanUnavailable(result.reason)
                    snapshot.use { it.decodeBounded() } ?: throw OriginalRescanUnavailable("Não foi possível decodificar a captura original.")
                }
            }
            return
        }
        val linked = original?.localId?.let { PrivateScreenshotIndexV1.resolve(this,it) }
        val pendingFile = PendingRescanImage111.file(this)
        if(linked != null) load { linked.inputStream() }
        else if (pendingFile.exists()) { queued = true; notice = "Imagem pendente restaurada."; load { pendingFile.inputStream() } }
        else if(ScreenshotRescanGateV1.shouldAutoPick(block, false, savedInstanceState != null)) pick()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (!operation) refreshSafety()
    }

    override fun onPause() {
        resumed = false
        main.removeCallbacks(recheck)
        if (!operation) { main.removeCallbacks(pollSlot); releaseSlot() }
        super.onPause()
    }

    private fun refreshSafety(): ScreenshotRescanBlockV1? {
        // vc108: este processo sobrevive ao fim da jornada; sem recarregar, o bloqueio antigo
        // ("Jornada ativa") ficava preso na tela até o processo morrer.
        RescanProcessStateV108.reload(this)
        val precheck = ScreenshotRescanGateV1.precheck(this, slotNonce)
        val block = if (precheck == null && journeyActive() && !JourneyRescanSlot111.grantValidFor(this, slotNonce))
            ScreenshotRescanBlockV1.JOURNEY else precheck
        if (block != null && !operation && state != RescanState109.BLOQUEADA) setState(RescanState109.BLOQUEADA, block.name)
        else if (block == null && state == RescanState109.BLOQUEADA) setState(if (bitmap != null) RescanState109.PRONTA else RescanState109.AGUARDANDO, "unblocked")
        confirm.isEnabled = !operation && bitmap != null && block == null
        choose.isEnabled = !operation
        status.text = notice + if(block == null) "\nA releitura só começa após tocar em Revisar leitura." else
            "\nReleitura indisponível agora: " + block.message +
                if (queued) "\nNa fila: a releitura começa sozinha quando for seguro (esta tela aberta)." else ""
        renderQueue(block)
        return block
    }

    /** Fila controlada: só com imagem escolhida e pedido explícito; nunca concorre com o Reader. */
    private fun renderQueue(block: ScreenshotRescanBlockV1?) {
        actions.findViewWithTag<android.view.View>("queue")?.let(actions::removeView)
        actions.findViewWithTag<android.view.View>("now")?.let(actions::removeView)
        main.removeCallbacks(recheck)
        val waitable = block == ScreenshotRescanBlockV1.JOURNEY || block == ScreenshotRescanBlockV1.CAPTURE ||
            block == ScreenshotRescanBlockV1.OTHER_OCR
        if (operation || bitmap == null || !waitable) { if (block == null) queued = queued && bitmap != null; return }
        val journey = journeyActive()
        if (journey && slotNonce == null) actions.addView(UiKit.margin(UiKit.primaryButton(this, "Revisar sem pausar a jornada") {
            requestSlot()
        }.apply { tag = "now" }, top = 8))
        actions.addView(UiKit.margin(UiKit.secondaryButton(this, if (queued) "Cancelar fila" else "Revisar quando for seguro") {
            queued = !queued
            bitmap?.let { if (queued) savePending(it) else clearPending() }
            refreshSafety()
        }.apply { tag = "queue" }, top = 8))
        if (resumed) main.postDelayed(recheck, 4_000L)
    }

    private fun journeyActive() = runCatching { SettingsRepository(this).currentJourneyId().isNotBlank() }.getOrDefault(false)

    private fun recheckQueue() {
        if (destroyed || operation || !resumed) return
        val block = refreshSafety()
        if (block == null && queued && bitmap != null) { queued = false; scan() }
        else if (queued && bitmap != null && slotNonce == null && journeyActive() &&
            (block == ScreenshotRescanBlockV1.JOURNEY || block == ScreenshotRescanBlockV1.CAPTURE)) requestSlot()
    }

    /** vc111: pede ao processo principal uma janela curta; a resposta chega pelo arquivo do slot. */
    private fun requestSlot() {
        if (operation || !resumed || bitmap == null || slotNonce != null) return
        val nonce = java.util.UUID.randomUUID().toString()
        slotNonce = nonce; slotPolls = 0
        RescanTrace109.record(this, RescanState109.BLOQUEADA.name, "slot_requested")
        status.text = "Aguardando um intervalo da leitura oficial…"
        runCatching { JourneyRescanSlot111.request(this, nonce) }.onFailure { slotNonce = null; status.text = "Não foi possível solicitar a releitura. Tente novamente." }
        main.postDelayed(pollSlot, 250L)
    }

    private fun checkSlot() {
        val nonce = slotNonce ?: return
        if (destroyed || !resumed) { releaseSlot(); return }
        val slot = JourneyRescanSlot111.read(this)?.takeIf { it.nonce == nonce }
        when {
            slot?.state == "granted" -> {
                RescanTrace109.record(this, RescanState109.PRONTA.name, "slot_granted")
                if (refreshSafety() == null && bitmap != null) { queued = false; scan() }
                else { JourneyRescanSlot111.release(this, nonce); slotNonce = null; refreshSafety() }
            }
            slot?.state == "denied" -> {
                slotNonce = null
                val denial = runCatching { JourneyRescanSlot111.Denial.valueOf(slot.reason.orEmpty()) }.getOrNull()
                RescanTrace109.record(this, RescanState109.BLOQUEADA.name, "slot_denied_${slot.reason}")
                if (denial != JourneyRescanSlot111.Denial.DISABLED && denial != JourneyRescanSlot111.Denial.OCR_UNCERTAIN && bitmap != null) { queued = true; bitmap?.let(::savePending) }
                notice = "Imagem pendente. " + (denial?.message ?: "Releitura indisponível agora.")
                refreshSafety()
            }
            ++slotPolls > 16 -> {
                releaseSlot()
                notice = "A janela de releitura não foi liberada; a imagem segue pendente."
                queued = true; bitmap?.let(::savePending); refreshSafety()
            }
            else -> main.postDelayed(pollSlot, 250L)
        }
    }

    private fun releaseSlot() { slotNonce?.let { runCatching { JourneyRescanSlot111.release(applicationContext, it) } }; slotNonce = null }

    private fun pick() {
        if(operation || verifiedOriginalOnly) return
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE,false)
        },PICK)
    }

    @Deprecated("Compatibilidade sem AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(verifiedOriginalOnly || requestCode != PICK || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        if(uri.scheme != "content" || (data.clipData?.itemCount ?: 1) != 1) {
            status.text = "Escolha uma única imagem pelo seletor Android."
            return
        }
        // Temporary read grant only. No persistable grant, filesystem path or Gallery enumeration.
        val resolver = applicationContext.contentResolver
        load { requireNotNull(resolver.openInputStream(uri)) }
    }

    // Exact-original mode never restores or persists an unkeyed pending image.
    private fun savePending(image: Bitmap) { if (!verifiedOriginalOnly) PendingRescanImage111.save(this, image) }
    private fun clearPending() { if (!verifiedOriginalOnly) PendingRescanImage111.clear(this) }
    private class OriginalRescanUnavailable(message: String) : Exception(message)

    private fun load(open: () -> java.io.InputStream) = loadBitmap("Imagem aberta para comparação manual. Nenhuma leitura foi executada.") {
        ScreenshotRescanImageV1.decode(open())
    }

    private fun loadBitmap(successNotice: String, decode: () -> Bitmap) {
        operation = true; choose.isEnabled = false; confirm.isEnabled = false
        clearSupplement()
        status.text = "Abrindo imagem…"
        setState(RescanState109.PREPARANDO, "decode")
        val token = ++generation
        val weak = WeakReference(this)
        try { executor.execute {
            val result = runCatching { decode() }
            main.post {
                val activity = weak.get()
                if(activity == null || activity.destroyed || activity.generation != token) {
                    result.getOrNull()?.recycle()
                } else {
                    activity.operation = false; activity.choose.isEnabled = true
                    result.onSuccess { image ->
                        activity.preview.setImageDrawable(null)
                        activity.bitmap?.recycle()
                        activity.bitmap = image
                        activity.preview.setImageBitmap(image)
                        activity.notice = successNotice
                        activity.setState(RescanState109.PRONTA, "${image.width}x${image.height}")
                    }.onFailure {
                        activity.notice = if (activity.verifiedOriginalOnly) OriginalCaptureLookupV1.UNAVAILABLE +
                            ". " + ((it as? OriginalRescanUnavailable)?.message ?: "Não foi possível abrir a imagem verificada.")
                        else "Não foi possível abrir a imagem (limite 16 MB / 40 MP)."
                        activity.setState(RescanState109.FALHA, "decode_${it.javaClass.simpleName}")
                    }
                    activity.refreshSafety()
                }
            }
        } } catch (_: Exception) {
            operation = false
            notice = "Não foi possível agendar a abertura da imagem. Tente novamente."
            setState(RescanState109.FALHA, "decode_schedule")
            refreshSafety()
        }
    }

    private fun scan() {
        val image = bitmap ?: return
        if(operation) return
        val app = applicationContext
        val weak = WeakReference(this)
        val grantNonce = slotNonce
        val requestJourney = SettingsRepository(app).currentJourneyId()
        var nativeTicket: NativeOcrLockV1.Ticket? = null
        val originalIs99 = verifiedOriginalOnly && original?.sourcePackage == AppSignals.NINETY_NINE_PACKAGE
        val blocked = ScreenshotRescanExecutionV1.submit(
            acquire = {
                RescanProcessStateV108.reload(this)
                if (journeyActive() && !JourneyRescanSlot111.grantValidFor(this, grantNonce)) ScreenshotRescanBlockV1.JOURNEY
                else {
                    val gate = ScreenshotRescanGateV1.acquire(this, grantNonce)
                    if (gate != null) gate else {
                        nativeTicket = NativeOcrOwnershipV1.acquire(app, NativeOcrLockV1.Kind.RESCAN, yieldToOfficial = grantNonce != null)
                        if (nativeTicket != null) null else {
                            ScreenshotRescanGateV1.complete()
                            if (NativeOcrOwnershipV1.state(app) == NativeOcrLockV1.State.UNCERTAIN)
                                ScreenshotRescanBlockV1.NATIVE_UNCERTAIN else ScreenshotRescanBlockV1.OTHER_OCR
                        }
                    }
                }
            },
            release = {
                nativeTicket?.complete()
                ScreenshotRescanGateV1.complete()
                grantNonce?.let { runCatching { JourneyRescanSlot111.release(app, it) } }
            },
            prepare = { SettingsRepository(app).load() },
            transfer = {
                // Transfer first: destruction must never recycle the worker's input.
                bitmap = null
                preview.setImageDrawable(null)
                operation = true; confirm.isEnabled = false; choose.isEnabled = false
                status.text = if (requestJourney.isBlank()) "Revisando uma imagem localmente…"
                    else "Releitura experimental em andamento. O reconhecimento de novas ofertas pode ficar limitado até a conclusão."
                setState(RescanState109.PROCESSANDO, "ocr_started")
                warning = Runnable {
                    status.text = "O OCR da imagem ainda está em andamento. Aguarde a conclusão antes de pedir outra releitura."
                    RescanTrace109.record(applicationContext, RescanState109.PROCESSANDO.name, "ocr_slow_20s")
                }.also { main.postDelayed(it,20_000L) }
                // vc110: a tela nunca fica indefinidamente em "Processando". A exclusão do OCR
                // continua retida até o worker terminar de fato (não é liberada por tempo).
                hardTimeout = Runnable {
                    setState(RescanState109.FALHA, "ui_timeout_60s")
                    status.text = "A leitura excedeu 60 s. O OCR nativo ainda pode estar ocupado: novas leituras ficam bloqueadas até ele terminar. " +
                        "A captura continua amostrando. Se o OCR nunca concluir, reinicie o aparelho para voltar a interpretar ofertas. (Diagnóstico: rescan_trace_109)"
                }.also { main.postDelayed(it, 60_000L) }
            },
            executor = executor,
            work = { settings ->
                RescanProcessStateV108.reload(app)
                check(requestJourney == SettingsRepository(app).currentJourneyId() &&
                    ScreenshotRescanGateV1.nativeStartBlock(app, grantNonce) == null) { "rescan_authorization_expired" }
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val text = try {
                    val task = recognizer.process(InputImage.fromBitmap(image,0))
                    ScreenshotRescanExecutionV1.awaitCompletion { Tasks.await(task) }
                } finally {
                    runCatching { recognizer.close() }
                    nativeTicket?.complete()
                }
                val print = RescanSupplementV108.fingerprint(image)
                run {
                    RescanTrace109.record(app, RescanState109.PROCESSANDO.name, "ocr_done_${text.text.length}")
                    val offers = if (originalIs99) {
                        FlexibleDriverOfferParser.parseSpatial(
                            result = text,
                            platform = "99",
                            sourcePackage = AppSignals.NINETY_NINE_PACKAGE,
                            captureMethod = "diagnostic-rescan/99",
                            settings = settings,
                            frameWidth = image.width,
                            frameHeight = image.height,
                        )
                    } else {
                        // Mantém o caminho homologado da galeria e das capturas Uber.
                        val spatial = OfferSpatialIsolation0221.lines(text)
                        val parsed = SpatialOfferParser.parse(text, AppSignals.UBER_PACKAGE, "diagnostic-rescan", settings, image.width, image.height)
                        val candidates = parsed.ifEmpty {
                            UberSpatialParser0221.parseLines(spatial, text.text, settings, image.width, image.height)
                        }
                        candidates.map(OfferContextCompletion109::complete)
                    }
                    require(offers.size <= 1) { "multiple_cards" }
                    lastDrop = if (offers.isEmpty() && !originalIs99) runCatching {
                        OfferDropDiagnosis109.diagnose(OfferSpatialIsolation0221.lines(text), settings)
                    }.getOrNull() else null
                    offers.singleOrNull() to print
                }
            },
            dispose = { image.recycle() },
            deliver = { result -> main.post {
                val activity = weak.get()
                if (activity?.slotNonce == grantNonce) activity?.slotNonce = null
                if(activity != null && !activity.destroyed) {
                    activity.warning?.let(main::removeCallbacks); activity.warning = null
                    activity.hardTimeout?.let(main::removeCallbacks); activity.hardTimeout = null
                    activity.operation = false
                    result.fold(
                        onSuccess = { (fresh, _) -> if (fresh == null) activity.setState(RescanState109.SEM_RESULTADO, lastDrop?.let { "${it.stage}:${it.reason}" } ?: "no_offer")
                            else activity.setState(RescanState109.CONCLUIDA, "offer") },
                        onFailure = { activity.setState(RescanState109.FALHA, "ocr_${it.javaClass.simpleName}") },
                    )
                    activity.notice = result.fold(
                        onSuccess = { (fresh, print) ->
                            if (fresh == null) "Releitura concluída: nenhuma oferta reconhecida nesta imagem${RescanDropText109.describe(lastDrop)}. Nenhum dado oficial mudou."
                            else ScreenshotRescanComparisonV1.describe(activity.original,fresh) +
                                "\n\nPrévia recalculada; nenhum dado oficial foi sobrescrito ou sincronizado." +
                                (if (originalIs99) "" else activity.offerSupplement(fresh, print)) },
                        onFailure = { error -> ScreenshotRescanFailureV108.message(error) },
                    )
                    activity.refreshSafety()
                    result.getOrNull()?.first?.let { activity.showFresh(it, previewOnly = originalIs99) }
                }
            }; Unit },
        )
        if (blocked != null) {
            releaseSlot()
            notice = blocked.message
            if (blocked == ScreenshotRescanBlockV1.OTHER_OCR && journeyActive()) {
                queued = true
                savePending(image)
            }
            setState(RescanState109.BLOQUEADA, "submit_${blocked.name}")
            refreshSafety()
        }
        else clearPending()
    }

    /** vc110: oferta relida no card aprovado + Conferir / Completar / confirmação de corrida. */
    private fun showFresh(fresh: RideOffer, previewOnly: Boolean) {
        listOf("fresh_card", "check", "ride", "ride_note").forEach { tag -> actions.findViewWithTag<android.view.View>(tag)?.let(actions::removeView) }
        actions.addView(UiKit.margin(OfferCardView110.build(this, fresh).apply { tag = "fresh_card" }, top = 10), 0)
        actions.addView(UiKit.margin(UiKit.secondaryButton(this, "Conferir oferta") {
            status.visibility = if (status.visibility == android.view.View.VISIBLE) android.view.View.GONE else android.view.View.VISIBLE
        }.apply { tag = "check" }, top = 8), 1)
        status.visibility = android.view.View.GONE
        if (previewOnly) return
        val o = original
        val journeyExists = o?.journeyId?.let { LocalStore.get(this).journey(it) != null } == true
        if (!RescanRideDecision110.trustworthy(o, fresh, journeyExists)) {
            actions.addView(UiKit.margin(SrUi023.body(this, "Sem vínculo confiável com uma oferta e jornada registradas: somente conferência; nenhuma corrida é criada.", 10.5f)
                .apply { tag = "ride_note" }, top = 8))
            return
        }
        renderRideButton(o!!)
    }

    private fun renderRideButton(o: RideOffer) {
        actions.findViewWithTag<android.view.View>("ride")?.let(actions::removeView)
        val current = LocalStore.get(this).rideOutcomeForOffer(o.localId)
        val byRescan = current?.source == RescanRideDecision110.SOURCE
        val live = SettingsRepository(this).currentJourneyId() == o.journeyId
        val label = when {
            byRescan -> "Desfazer confirmação (${RideRecovery108.label(current?.status)})"
            current?.status == RideOperationalStatus.COMPLETED -> null
            live -> "Estou nessa corrida"
            else -> "Fiz essa corrida"
        }
        if (label == null) {
            actions.addView(UiKit.margin(SrUi023.body(this, "Esta oferta já consta como corrida realizada.", 10.5f).apply { tag = "ride" }, top = 8)); return
        }
        actions.addView(UiKit.margin(UiKit.primaryButton(this, label) {
            val kind = when { byRescan -> RescanRideDecision110.Kind.UNDO; live -> RescanRideDecision110.Kind.DOING_RIDE; else -> RescanRideDecision110.Kind.CONFIRM_COMPLETED }
            android.app.AlertDialog.Builder(this).setTitle(label)
                .setMessage(if (kind == RescanRideDecision110.Kind.UNDO) "Volta ao estado anterior registrado." else
                    "Registra pelo mecanismo oficial de correção de corrida, vinculado à oferta original (tarifa idêntica). Pode ser desfeito.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Confirmar") { _, _ ->
                    RescanRideDecision110.request(applicationContext, o.localId, o.fare, kind)
                    RescanTrace109.record(applicationContext, "RIDE_DECISION_REQUESTED", kind.name)
                    main.postDelayed({ if (!destroyed) renderRideButton(o) }, 900L)
                }.show()
        }.apply { tag = "ride" }, top = 8))
    }

    private fun setState(next: RescanState109, code: String = "") {
        state = next
        if (::stateView.isInitialized) stateView.text = next.label
        RescanTrace109.record(applicationContext, next.name, code)
    }

    /** Campos ausentes recuperados: só gravados no registro original após confirmação explícita. */
    private fun offerSupplement(fresh: RideOffer, print: String?): String {
        clearSupplement()
        val offerId = original?.localId ?: return "\n\nSem registro original vinculado: nada a completar."
        val proposals = RescanSupplementV108.proposals(original, fresh)
        if (proposals.isEmpty()) return "\n\nNenhum campo ausente pode ser completado com segurança por esta leitura."
        val confidence = fresh.context?.contextConfidence ?: 0.0
        val text = proposals.joinToString("\n") { "${it.label}: — → ${it.value}" }
        actions.addView(UiKit.margin(UiKit.primaryButton(this, "Completar ${proposals.size} campo(s) ausente(s)") {
            android.app.AlertDialog.Builder(this)
                .setTitle("Completar registro original?")
                .setMessage("$text\n\nSomente campos vazios serão preenchidos. Valores existentes, tempos, distâncias e tarifas não mudam; o histórico guarda o antes/depois.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Completar") { _, _ ->
                    val sent = runCatching { RescanSupplementV108.request(applicationContext, offerId, proposals, print, confidence) }.getOrDefault(false)
                    clearSupplement()
                    notice = if (sent) "Complemento enviado ao registro original:\n$text\nDados anteriores preservados no histórico de auditoria."
                        else "Não foi possível registrar o complemento. Nenhum dado mudou."
                    refreshSafety()
                }.show()
        }.apply { tag = "supplement" }, top = 8))
        return "\n\nCampos ausentes que esta leitura pode completar (requer confirmação):\n$text"
    }

    private fun clearSupplement() {
        if (::actions.isInitialized) actions.findViewWithTag<android.view.View>("supplement")?.let(actions::removeView)
    }

    override fun onDestroy() {
        main.removeCallbacks(recheck)
        main.removeCallbacks(pollSlot)
        if (!operation) releaseSlot()
        hardTimeout?.let(main::removeCallbacks); hardTimeout = null
        destroyed = true; generation++
        warning?.let(main::removeCallbacks); warning = null
        preview.setImageDrawable(null)
        bitmap?.recycle(); bitmap = null; original = null
        // Worker owns its image/lease until task completion, independent of Activity lifecycle.
        super.onDestroy()
    }
}

/** vc109 — explica em português a etapa em que a releitura não encontrou um card. */
internal object RescanDropText109 {
    fun describe(drop: OfferDropDiagnosis109.Result?): String = when (drop?.stage) {
        null, OfferDropDiagnosis109.Stage.NONE -> ""
        OfferDropDiagnosis109.Stage.FARE -> " (tarifa principal não reconhecida no print)"
        OfferDropDiagnosis109.Stage.ANCHOR -> " (sem botão/identificação de oferta Uber no recorte)"
        OfferDropDiagnosis109.Stage.SCREEN_GATE -> " (a tela não parece uma oferta)"
        OfferDropDiagnosis109.Stage.LEGS -> " (tempos/distâncias incompletos ou inconsistentes)"
        OfferDropDiagnosis109.Stage.DETECTOR, OfferDropDiagnosis109.Stage.PARSER -> " (card incompleto para leitura segura)"
        OfferDropDiagnosis109.Stage.INTEGRITY -> " (valores não passaram na verificação de integridade)"
    }
}
