package com.srrotas.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.provider.Settings
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Janela flutuante canônica. 0.28 restaura o modo compacto no próprio
 * controller, sem reativar polishes/watchers visuais legados.
 *
 * Preserva as três últimas ofertas, expansão de detalhes, seleção para relatório,
 * Maps, continuidade de destino e estado operacional. A mudança desta versão é
 * visual: barra inferior por ícones e trilho opcional de mensagens rápidas.
 */
object JourneyBubbleController {
    private var root: LinearLayout? = null
    private var mainColumn: LinearLayout? = null
    private var panel: LinearLayout? = null
    private var bubble: ImageView? = null
    private var railHost: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var windowManager: WindowManager? = null
    private var appContext: Context? = null

    @Volatile private var expanded = false
    @Volatile private var messagesOpen = false
    @Volatile private var expandedOfferId: String? = null
    @Volatile private var deepExpandedOfferId: String? = null

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val replacementConfirmation = HudRideReplacementConfirmationV1()
    private val replacementConfirmationExpiry = Runnable {
        replacementConfirmation.clear()
        appContext?.let { rebuildPanel(it) }
    }
    private var watcherRunning = false
    private var lastVisualSignature: String? = null
    @Volatile private var addedAtUptime = 0L

    /**
     * Issue #10: a janela pode ser removida pelo sistema (SystemUI/WindowManager, permissão revista,
     * pressão de memória) sem que `root` seja zerado. Antes, show()/watcher só atualizavam a assinatura e
     * a janela nunca voltava até o processo morrer. Graça curta após addView: a view só fica anexada
     * no primeiro percurso de layout.
     */
    private const val ATTACH_GRACE_MS = 3_000L

    private fun detached(): Boolean {
        val view = root ?: return false
        return !view.isAttachedToWindow && android.os.SystemClock.uptimeMillis() - addedAtUptime > ATTACH_GRACE_MS
    }

    /** Janela existente e anexada (ou recém-adicionada). Seguro fora da thread principal (leitura). */
    fun isShowingAttached(): Boolean = root != null && !detached()

    /** Descarta referências de uma janela que o sistema já removeu, sem remover nada duplicado. */
    private fun discardDetached(context: Context): Boolean {
        if (!detached()) return false
        val stale = root
        stopWatcher()
        runCatching { (windowManager ?: context.getSystemService(WindowManager::class.java)).removeViewImmediate(stale) }
        clearFields()
        com.srrotas.app.r3lab.ReaderHeartbeat113.bubble(context, "reattached")
        LocalLog.append(context, "Menu flutuante removido pelo sistema: recriando")
        return true
    }

    private fun clearFields() {
        root = null
        mainColumn = null
        panel = null
        bubble = null
        railHost = null
        params = null
        windowManager = null
        appContext = null
        expanded = false
        messagesOpen = false
        expandedOfferId = null
        deepExpandedOfferId = null
        lastVisualSignature = null
    }

    fun radarUpdated(context: Context, localOfferId: String) {
        main.post {
            if (root == null || RadarDestinationContextV1.current(context)?.localOfferId != localOfferId) return@post
            rebuildPanel(context)
        }
    }

    fun show(context: Context) {
        val app = context.applicationContext
        if (!Settings.canDrawOverlays(app)) return
        if (!JourneyUiPreferences(app).enabled()) {
            hide(app)
            return
        }
        main.post {
            discardDetached(app)
            appContext = app
            if (root == null) create(app) else refreshNow(app)
            ensureWatcher()
            MessagePresetClient023.refreshIfDue(
                app,
                force = true,
            ) {
                if (messagesOpen) {
                    main.post { rebuildMessageRail(app) }
                }
            }
        }
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        if (!JourneyUiPreferences(app).enabled()) {
            hide(app)
            return
        }
        main.post {
            if (root != null) refreshNow(app)
            ensureWatcher()
        }
    }

    fun refreshOffer(context: Context) {
        if (!expanded) return
        val app = context.applicationContext
        main.post { if (root != null && expanded) rebuildPanel(app) }
    }

    fun hide(context: Context) {
        main.post {
            replacementConfirmation.clear()
            main.removeCallbacks(replacementConfirmationExpiry)
            val view = root ?: return@post
            runCatching {
                (windowManager ?: context.getSystemService(WindowManager::class.java)).removeView(view)
            }
            stopWatcher()
            root = null
            mainColumn = null
            panel = null
            bubble = null
            railHost = null
            params = null
            windowManager = null
            appContext = null
            expanded = false
            messagesOpen = false
            expandedOfferId = null
            deepExpandedOfferId = null
            lastVisualSignature = null
        }
    }

    fun collapse() {
        main.post {
            FloatingWindowChrome023.collapseJourneyMenu(panel)
            expanded = false
            messagesOpen = false
            expandedOfferId = null
            deepExpandedOfferId = null
            panel?.visibility = View.GONE
            railHost?.visibility = View.GONE
            appContext?.let { app ->
                root?.post {
                    clampToVisibleBounds(
                        app,
                        persist = true,
                    )
                }
            }
        }
    }

    private fun create(context: Context) {
        val prefs = JourneyUiPreferences(context)
        val wm = context.getSystemService(WindowManager::class.java)
        val position = prefs.position()
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = position.first
            y = position.second
        }

        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            clipChildren = false
            clipToPadding = false
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                    collapse(); true
                } else false
            }
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            clipChildren = false
            clipToPadding = false
        }
        outer.addView(column)

        val icon = ImageView(context).apply {
            setImageResource(R.drawable.srrotas_bubble_icon)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GreenHaloDrawableV1(context, bubbleSurface(context), true)
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            elevation = 0f
            translationZ = 0f
            stateListAnimator = null
            contentDescription = "Abrir menu do Sr. Rotas"
        }
        column.addView(icon)
        column.addView(SrUi023.pill(context, "Leitura limitada", "warn").apply {
            tag = "reader_health_notice"
            visibility = View.GONE
        })

        val detail = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            clipChildren = false
            clipToPadding = false
            background = UiKit.rounded(context, bubbleSurface(context), 20, bubbleLine(context), 1)
            setPadding(
                UiKit.dp(context, 12), UiKit.dp(context, 10),
                UiKit.dp(context, 12), UiKit.dp(context, 11),
            )
            elevation = 0f
            translationZ = 0f
            stateListAnimator = null
        }
        val screenWidthDp = (context.resources.displayMetrics.widthPixels / context.resources.displayMetrics.density).toInt()
        val panelWidthDp = min(336, (screenWidthDp - 20).coerceAtLeast(270))
        column.addView(
            detail,
            LinearLayout.LayoutParams(UiKit.dp(context, panelWidthDp), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiKit.dp(context, 6)
            },
        )

        val rail = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        outer.addView(
            rail,
            LinearLayout.LayoutParams(FloatingWindowChrome023.railWidthPx(context), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = FloatingWindowChrome023.railGapPx(context)
                topMargin = UiKit.dp(context, prefs.sizeDp() + 6)
            },
        )

        root = outer
        mainColumn = column
        panel = detail
        bubble = icon
        railHost = rail
        params = lp
        windowManager = wm

        applyBubbleStyle(context)
        installDrag(icon, context)

        icon.setOnClickListener {
            expanded = !expanded
            detail.visibility = if (expanded) View.VISIBLE else View.GONE
            if (!expanded) {
                messagesOpen = false
                rail.visibility = View.GONE
                outer.post {
                    clampToVisibleBounds(
                        context,
                        persist = true,
                    )
                }
            } else {
                rebuildPanel(context)
            }
        }
        icon.setOnLongClickListener {
            prefs.cycleSize()
            applyBubbleStyle(context)
            true
        }

        addedAtUptime = android.os.SystemClock.uptimeMillis()
        runCatching { wm.addView(outer, lp) }
            .onSuccess {
                outer.post { clampToVisibleBounds(context, persist = true) }
            }
            .onFailure {
                stopWatcher()
                root = null
                mainColumn = null
                panel = null
                bubble = null
                railHost = null
                params = null
                windowManager = null
                appContext = null
                expanded = false
                messagesOpen = false
                expandedOfferId = null
                deepExpandedOfferId = null
                lastVisualSignature = null
                com.srrotas.app.r3lab.ReaderHeartbeat113.bubble(context, "add_failed")
                LocalLog.append(context, "Menu flutuante indisponível: ${it.message}")
                return
            }

        refreshNow(context)
        ensureWatcher()
    }

    private fun refreshNow(context: Context) {
        if (!JourneyUiPreferences(context).enabled()) {
            hide(context)
            return
        }
        lastVisualSignature = currentVisualSignature(context)
        applyBubbleStyle(context)
        if (expanded) rebuildPanel(context)
        if (messagesOpen) rebuildMessageRail(context)
        root?.post { clampToVisibleBounds(context, persist = true) }
    }

    private fun applyBubbleStyle(context: Context) {
        val icon = bubble ?: return
        val detail = panel
        val prefs = JourneyUiPreferences(context)
        val settings = SettingsRepository(context).load()
        val size = UiKit.dp(context, prefs.sizeDp())
        icon.layoutParams = LinearLayout.LayoutParams(size, size)
        icon.alpha = prefs.opacityPercent() / 100f

        val screenWidthDp = (context.resources.displayMetrics.widthPixels / context.resources.displayMetrics.density).toInt()
        val railReserve = if (messagesOpen) 54 else 0
        val panelWidthDp = panelWidthFor(prefs.panelDensity(), screenWidthDp, railReserve,
            settings.hudCardSize.equals("large", ignoreCase = true))
        detail?.layoutParams = (detail?.layoutParams as? LinearLayout.LayoutParams)?.apply {
            width = UiKit.dp(context, panelWidthDp)
        }
        detail?.setPadding(
            panelDp(context, normal = 12, compact = 8, dense = 5),
            panelDp(context, normal = 10, compact = 6, dense = 4),
            panelDp(context, normal = 12, compact = 8, dense = 5),
            panelDp(context, normal = 11, compact = 7, dense = 4),
        )
        detail?.alpha = prefs.windowOpacityPercent() / 100f

        val colorBlind = settings.colorBlindMode
        val surface = when {
            colorBlind -> 0xFFFDFBF3.toInt()
            bubbleDark(context) -> 0xFF0A3440.toInt()
            else -> bubbleSurface(context)
        }
        val line = when {
            colorBlind -> 0xFFC9C2A4.toInt()
            bubbleDark(context) -> 0xFF31535D.toInt()
            else -> bubbleLine(context)
        }
        val rideActive=JourneyCoordinator.snapshot(context).isDoingRide
        val stateLine=when {
            settings.colorBlindMode && rideActive -> 0xFF17599C.toInt()
            settings.colorBlindMode -> 0xFF9A571C.toInt()
            rideActive -> 0xFF2A9D64.toInt()
            else -> 0xFFD3A338.toInt()
        }
        // The 23/10 report requires visible green halo even when no ride is active.
        // A previous condition disabled green outside an active ride.
        icon.background = GreenHaloDrawableV1(context, surface, !colorBlind)
        icon.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        icon.contentDescription = if(rideActive) {
            "Sr. Rotas: corrida em andamento. Abrir menu."
        } else {
            "Sr. Rotas: nenhuma corrida em andamento. Abrir menu."
        }
        val health = com.srrotas.app.r3lab.ReaderHealthMonitor113.noticeText(com.srrotas.app.r3lab.ReaderHealthMonitor113.last)
        mainColumn?.findViewWithTag<View>("reader_health_notice")?.apply {
            visibility = if (health == null) View.GONE else View.VISIBLE
            contentDescription = health
        }
        if (health != null) icon.contentDescription = "${icon.contentDescription} $health"
        detail?.background = UiKit.rounded(context, surface, 20, line, 1)
        railHost?.layoutParams = (railHost?.layoutParams as? LinearLayout.LayoutParams)?.apply {
            topMargin = UiKit.dp(context, prefs.sizeDp() + 6)
        }
        root?.requestLayout()
    }

    private fun ensureWatcher() {
        if (root == null || watcherRunning) return
        watcherRunning = true
        main.post(watcher)
    }

    private fun stopWatcher() {
        watcherRunning = false
        main.removeCallbacks(watcher)
    }

    private val watcher = object : Runnable {
        override fun run() {
            val context = appContext
            if (!watcherRunning || context == null || root == null) {
                watcherRunning = false
                return
            }
            if (discardDetached(context)) {
                // Recria UMA janela (root zerado → create); nunca duas.
                if (Settings.canDrawOverlays(context) && JourneyUiPreferences(context).enabled()) { appContext = context; create(context) }
                return
            }
            val current = currentVisualSignature(context)
            if (current != lastVisualSignature) refreshNow(context)
            MessagePresetClient023.refreshIfDue(context) {
                if (messagesOpen) {
                    main.post { rebuildMessageRail(context) }
                }
            }
            main.postDelayed(this, 350L)
        }
    }

    private fun currentVisualSignature(context: Context): String {
        val prefs = JourneyUiPreferences(context)
        val settings = SettingsRepository(context).load()
        return listOf(
            prefs.enabled(), prefs.offerCount(), prefs.textSize(), prefs.panelDensity(),
            prefs.sizeDp(), prefs.opacityPercent(), prefs.windowOpacityPercent(), prefs.windowThemeMode(), settings.hudCardSize,
            settings.hudTheme, settings.hudFontSize, settings.colorBlindMode,
            prefs.position().first, prefs.position().second, messagesOpen,
            JourneyCoordinator.snapshot(context).isDoingRide,
            MessagePresetStore023.syncedAt(context),
            com.srrotas.app.r3lab.ReaderHealthMonitor113.last?.reason,
            viewportSize(context).first,
            viewportSize(context).second,
        ).joinToString("|")
    }

    private fun rebuildPanel(context: Context) {
        val holder = panel ?: return
        holder.removeAllViews()
        com.srrotas.app.r3lab.ReaderHealthMonitor113.noticeText(com.srrotas.app.r3lab.ReaderHealthMonitor113.last)?.let { health ->
            holder.addView(UiKit.margin(UiKit.body(context, health, 11f), bottom = 7))
        }
        val p = UiKit.palette(context)
        val snapshot = JourneyCoordinator.snapshot(context)
        val prefs = JourneyUiPreferences(context)
        val store = LocalStore.get(context)
        val recent = store.recentOffers(12).filterNot { it.captureMethod.startsWith("historical-import/") }
        val active = snapshot.currentRide
        val sourceOffer = active?.let { store.offerByLocalId(it.localOfferId)?.takeIf { source -> source.journeyId == snapshot.journeyId } }
        val offers = HudDisplayOffersV1.select(recent, sourceOffer, prefs.offerCount()) { it.localId }
        if (expandedOfferId != null && offers.none { it.localId == expandedOfferId }) expandedOfferId = null
        if (active != null && sourceOffer == null) {
            holder.addView(SrUi023.pill(context, "Em curso", "good").apply {
                contentDescription = "Corrida em andamento; oferta original indisponível"
            })
            RadarContextualDiagnosticV1.hudCurrentRideSourceMissing()
        }

        if (offers.isEmpty()) {
            holder.addView(
                UiKit.margin(
                    UiKit.body(
                        context,
                        "As ${prefs.offerCount()} últimas ofertas aparecerão aqui durante a jornada.",
                        bubbleTextSp(context, 11f),
                    ),
                    bottom = 7,
                ),
            )
        } else {
            offers.forEachIndexed { index, offer ->
                holder.addView(offerRow(context, offer))
                if (index < offers.lastIndex) holder.addView(divider(context))
            }
        }
        holder.addView(divider(context))
        holder.addView(footerControls(context, snapshot))
        holder.post { clampToVisibleBounds(context, persist = true) }
    }

    private fun offerRow(context: Context, offer: RideOffer): View {
        val outcome = storeOutcome(context, offer.localId)
        val isOperationalRide = JourneyCoordinator.snapshot(context).currentRide?.let {
            it.status == RideOperationalStatus.DOING_RIDE && it.localOfferId == offer.localId
        } == true
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, panelDp(context, 7, 4), 0, panelDp(context, 7, 4))
        }
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiKit.rounded(context,
                if (isOperationalRide) activeRideSurfaceColor(context, offer.verdict) else bubbleSurfaceAlt(context),
                14, verdictColor(context, offer.verdict), 3)
            setPadding(
                panelDp(context, 10, 7),
                panelDp(context, 9, 6),
                panelDp(context, 8, 6),
                panelDp(context, 9, 6),
            )
        }
        top.addView(TextView(context).apply {
            text = "●"; textSize = 17f; setTextColor(verdictColor(context, offer.verdict)); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(panelDp(context, 28, 22), LinearLayout.LayoutParams.WRAP_CONTENT))
        top.addView(
            UiKit.title(context, serviceLabel(offer), bubbleTextSp(context, 14.5f)).apply {
                setSingleLine(true)
                ellipsize = android.text.TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            ),
        )
        top.addView(
            UiKit.title(context, "R$ ${money(offer.fare)}", bubbleTextSp(context, 15f)).apply {
                setTextColor(bubblePrimaryDark(context))
                gravity = Gravity.END
                setSingleLine(true)
            },
        )

        val isSelected = ReportSelection0211.isSelected(context, offer)
        if (isOperationalRide) {
            top.addView(TextView(context).apply {
                text = "●"
                textSize = 17f
                gravity = Gravity.CENTER
                setTextColor(UiKit.palette(context).good)
                contentDescription = "Corrida em andamento"
                isClickable = false
            }, LinearLayout.LayoutParams(panelDp(context, 22, 18), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val quick = TextView(context).apply {
            text = "✓"; textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (isSelected) bubblePrimaryDark(context) else bubbleInk(context))
            gravity = Gravity.CENTER
            setPadding(
                panelDp(context, 10, 6),
                panelDp(context, 3, 2),
                panelDp(context, 10, 6),
                panelDp(context, 3, 2),
            )
            background = if (isSelected) UiKit.rounded(context, Color.WHITE, 10, bubblePrimary(context), 2)
                else UiKit.rounded(context, Color.WHITE, 10, bubbleLine(context), 1)
            contentDescription = if (isSelected) "Remover dos relatórios" else "Selecionar para relatórios"
            setOnClickListener {
                ReportSelection0211.toggle(context, offer) {
                    expandedOfferId = offer.localId
                    rebuildPanel(context)
                }
            }
        }
        top.addView(quick)
        top.addView(TextView(context).apply {
            text = if (expandedOfferId == offer.localId) "⌃" else "⌄"
            textSize = 19f; gravity = Gravity.CENTER; setTextColor(bubbleInk(context))
            setPadding(panelDp(context, 6, 4), 0, panelDp(context, 2, 1), 0)
        })
        top.setOnClickListener {
            if (expandedOfferId == offer.localId) {
                expandedOfferId = null
                deepExpandedOfferId = null
            } else {
                expandedOfferId = offer.localId
                deepExpandedOfferId = null
            }
            rebuildPanel(context)
        }
        card.addView(top)
        if (expandedOfferId == offer.localId) card.addView(expandedOffer(context, offer, outcome))
        return card
    }

    /** Seleção operacional explícita, independente do checkmark de relatório. */
    private fun operationalRideControls(context: Context, offer: RideOffer, outcome: RideOutcome?): View {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val rideSnapshot = JourneyCoordinator.snapshot(context)
        val activeRide = rideSnapshot.currentRide
        val isThisRide =
            activeRide?.status == RideOperationalStatus.DOING_RIDE &&
                activeRide.localOfferId == offer.localId
        val canStartThisRide =
            rideSnapshot.journeyState == JourneyOperationalState.ACTIVE &&
                offer.journeyId == rideSnapshot.journeyId &&
                (outcome == null || outcome.status == RideOperationalStatus.OFFERED)

        when {
            isThisRide -> {
                val radarSpec = RadarDestinationContextV1.current(context)
                if (
                    RadarContextualFlagsV1.uiEnabled(context) &&
                    radarSpec?.localOfferId == offer.localId
                ) {
                    box.addView(
                        UiKit.margin(
                            compactButton(context, "Radar", true) {
                                RadarDestinationLauncherV1.openRadar(context)
                            },
                            top = panelDp(context, 7, 5),
                        ),
                    )
                }
            }
            canStartThisRide -> {
                box.addView(
                    UiKit.margin(
                        compactButton(context, when {
                            activeRide == null -> "ESTOU NESSA CORRIDA"
                            replacementConfirmation.isArmed(rideSnapshot.journeyId, activeRide.localOfferId, offer.localId, android.os.SystemClock.elapsedRealtime()) -> "CONFIRMAR TROCA"
                            else -> "TROCAR PARA ESTA CORRIDA"
                        }, true) {
                            val fresh = JourneyCoordinator.snapshot(context)
                            val freshJourneyId = fresh.journeyId ?: return@compactButton
                            if (fresh.journeyState != JourneyOperationalState.ACTIVE || fresh.journeyId != offer.journeyId) return@compactButton
                            val confirmation = replacementConfirmation.click(
                                freshJourneyId, fresh.currentRide?.localOfferId, offer.localId, android.os.SystemClock.elapsedRealtime(),
                            )
                            main.removeCallbacks(replacementConfirmationExpiry)
                            if (confirmation == HudRideReplacementConfirmationV1.Click.ARMED) {
                                main.postDelayed(replacementConfirmationExpiry, HudRideReplacementConfirmationV1.WINDOW_MS)
                                rebuildPanel(context)
                                return@compactButton
                            }
                            RadarContextualDiagnosticV1.rideMarkRequested(offer.localId)
                            val marked = JourneyCoordinator.markDoingRide(
                                context,
                                offer.localId,
                                "bubble_radar_vc90",
                                allowReplace = confirmation == HudRideReplacementConfirmationV1.Click.CONFIRMED,
                                expectedCurrentRideId = fresh.currentRide?.localOfferId,
                            )
                            if (marked != null) {
                                RadarContextualDiagnosticV1.rideMarkSucceeded(marked.localOfferId)
                                RadarContextualIntegrationV1.onOperationalStateChanged(context)
                            } else {
                                RadarContextualDiagnosticV1.rideMarkFailed(offer.localId)
                            }
                            rebuildPanel(context)
                        },
                        top = panelDp(context, 7, 5),
                    ),
                )
            }
        }

        if (isThisRide) box.addView(UiKit.margin(currentRideActions(context, offer.localId), top = panelDp(context, 6, 4)))
        return box
    }

    private fun currentRideActions(context: Context, localOfferId: String): View {
        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(compactButton(context, "REALIZADA", true) {
            if (JourneyCoordinator.snapshot(context).currentRide?.localOfferId != localOfferId) return@compactButton
            JourneyCoordinator.completeCurrentRide(context, "bubble_024")
            RadarContextualIntegrationV1.onOperationalStateChanged(context)
            rebuildPanel(context)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(compactButton(context, "NÃO REALIZADA", false) {
            if (JourneyCoordinator.snapshot(context).currentRide?.localOfferId != localOfferId) return@compactButton
            JourneyCoordinator.cancelCurrentRide(context, "bubble_024")
            RadarContextualIntegrationV1.onOperationalStateChanged(context)
            rebuildPanel(context)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = panelDp(context, 6, 4)
        })
        return actions
    }

    private fun expandedOffer(
        context: Context,
        offer: RideOffer,
        outcome: RideOutcome?,
    ): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                panelDp(context, 8, 6),
                panelDp(context, 8, 6),
                panelDp(context, 8, 6),
                panelDp(context, 3, 2),
            )
        }
        box.addView(operationalRideControls(context, offer, outcome))
        val ctx = offer.context

        box.addView(
            infoLine(
                context,
                "Destino",
                ctx?.destinationLabel?.takeIf(String::isNotBlank)
                    ?: "Destino não identificado",
            ),
        )

        FloatingOfferMetrics0334.build(
            context = context,
            offer = offer,
            surfaceColor = bubbleSurfaceAlt(context),
            inkColor = bubbleInk(context),
        )?.let { metricGrid ->
            box.addView(
                metricGrid,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = panelDp(context, 8, 5)
                },
            )
        }

        val pickupIntent = OfferMaps.searchIntent(
            ctx?.pickupLabel,
            ctx?.pickupLat,
            ctx?.pickupLng,
        )
        val destinationIntent = OfferMaps.searchIntent(
            ctx?.destinationLabel,
            ctx?.destinationLat,
            ctx?.destinationLng,
        )
        val combinedIntent = CombinedRoute0212.intent(ctx)

        box.addView(
            routeActions(
                context,
                pickupIntent,
                destinationIntent,
                combinedIntent,
            ),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = panelDp(context, 8, 6)
            },
        )

        val compactSignals = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val searchGrade = pickupGrade(context, offer)
        compactSignals.addView(
            compactSignal(
                context,
                "Busca",
                searchGrade.first,
                searchGrade.second,
            ),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )

        val continuity =
            DestinationContinuityClient0211.get(offer.localId)
        compactSignals.addView(
            compactSignal(
                context,
                "Prob. novas",
                continuity?.let { DestinationContinuityPresentation0211.levelLabel(it.level) }
                    ?: "Sem dados",
                1,
            ),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = panelDp(context, 6, 4)
            },
        )
        box.addView(
            compactSignals,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = panelDp(context, 7, 5)
            },
        )

        // BR-16: explicit shortcut for this card, not the most recent screenshot.
        box.addView(UiKit.margin(UiKit.secondaryButton(context, "Ver captura original") {
            collapse()
            OfferRescanActivityV1.openOriginal(context, offer.localId)
        }, top = panelDp(context, 6, 4)))

        val deepOpen = deepExpandedOfferId == offer.localId
        box.addView(
            TextView(context).apply {
                text = if (deepOpen) "MENOS DETALHES" else "MAIS DETALHES"
                textSize = bubbleTextSp(context, 9.5f)
                gravity = Gravity.CENTER
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(bubblePrimary(context))
                setPadding(
                    panelDp(context, 8, 6),
                    panelDp(context, 8, 6),
                    panelDp(context, 8, 6),
                    panelDp(context, 8, 6),
                )
                setOnClickListener {
                    deepExpandedOfferId =
                        if (deepOpen) null else offer.localId
                    rebuildPanel(context)
                }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = UiKit.dp(context, 3)
            },
        )

        if (deepOpen) {
            box.addView(
                deepDetails(context, offer, outcome),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        return box
    }

    internal fun panelWidthFor(density: JourneyUiPreferences.PanelDensity, widthDp: Int, railReserveDp: Int, large: Boolean): Int {
        val preferred = when (density) {
            JourneyUiPreferences.PanelDensity.COMPACT -> 224
            JourneyUiPreferences.PanelDensity.NORMAL -> 252
            JourneyUiPreferences.PanelDensity.SPACIOUS -> if (large) 336 else 286
        }
        return min(preferred, (widthDp - 16 - railReserveDp).coerceAtLeast(1))
    }

    internal fun routeActions(
        context: Context,
        pickupIntent: Intent?,
        destinationIntent: Intent?,
        combinedIntent: Intent?,
        layoutWidth: Int = panel?.layoutParams?.width ?: 0,
    ): View {
        val density = JourneyUiPreferences(context).panelDensity()
        val fontScale = context.resources.configuration.fontScale
        val stack = layoutWidth < UiKit.dp(context, 196) || fontScale > 1.15f
        val useTwoColumns = !stack && density != JourneyUiPreferences.PanelDensity.SPACIOUS

        fun button(
            label: String,
            intent: Intent?,
            primary: Boolean,
        ) = compactButton(
            context,
            label,
            primary,
            intent != null,
        ) {
            intent?.let {
                runCatching { context.startActivity(it) }
            }
        }

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL

            if (useTwoColumns) {
                val firstRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(
                        button("BUSCAR", pickupIntent, true),
                        LinearLayout.LayoutParams(
                            0,
                            panelDp(context, 44, 38),
                            1f,
                        ),
                    )
                    addView(
                        button("DESTINO", destinationIntent, false),
                        LinearLayout.LayoutParams(
                            0,
                            panelDp(context, 44, 38),
                            1f,
                        ).apply {
                            marginStart = panelDp(context, 6, 4)
                        },
                    )
                }
                addView(
                    firstRow,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
                addView(
                    button("BUSCA + DESTINO", combinedIntent, false),
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        panelDp(context, 44, 38),
                    ).apply {
                        topMargin = panelDp(context, 6, 4)
                    },
                )
            } else if (stack) {
                addView(button("BUSCAR", pickupIntent, true).apply { minHeight = UiKit.dp(context, 48) })
                addView(UiKit.margin(button("DESTINO", destinationIntent, false).apply { minHeight = UiKit.dp(context, 48) }, top = 4))
                addView(UiKit.margin(button("BUSCA + DESTINO", combinedIntent, false).apply { minHeight = UiKit.dp(context, 48) }, top = 4))
            } else {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                listOf(
                    Triple("BUSCAR", pickupIntent, true),
                    Triple("DESTINO", destinationIntent, false),
                    Triple("COMBINADO", combinedIntent, false),
                ).forEachIndexed { index, (label, intent, primary) ->
                    addView(
                        button(label, intent, primary),
                        LinearLayout.LayoutParams(
                            0,
                            panelDp(context, 44, 38),
                            1f,
                        ).apply {
                            if (index > 0) {
                                marginStart = panelDp(context, 5, 4)
                            }
                        },
                    )
                }
            }
        }
    }

    private fun compactSignal(
        context: Context,
        label: String,
        value: String,
        rank: Int,
    ): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = UiKit.rounded(
                context,
                bubbleSurfaceAlt(context),
                11,
                when (rank) {
                    2 -> UiKit.palette(context).good
                    0 -> UiKit.palette(context).bad
                    else -> UiKit.palette(context).warn
                },
                1,
            )
            setPadding(
                panelDp(context, 6, 4),
                panelDp(context, 6, 4),
                panelDp(context, 6, 4),
                panelDp(context, 6, 4),
            )
            addView(
                UiKit.body(context, label, bubbleTextSp(context, 8.5f)).apply {
                    gravity = Gravity.CENTER
                },
            )
            addView(
                UiKit.body(context, value, bubbleTextSp(context, 9.5f)).apply {
                    gravity = Gravity.CENTER
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(bubbleInk(context))
                    maxLines = 2
                },
            )
        }

    private fun deepDetails(
        context: Context,
        offer: RideOffer,
        outcome: RideOutcome?,
    ): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, panelDp(context, 5, 3), 0, 0)
            val ctx = offer.context

            addView(
                infoLine(
                    context,
                    "Busca / retirada",
                    ctx?.pickupLabel?.takeIf(String::isNotBlank)
                        ?: "Não identificado",
                ),
            )

            if (
                !ctx?.destinationLabel.isNullOrBlank() ||
                !ctx?.destinationCell.isNullOrBlank()
            ) {
                addView(
                    UiKit.margin(
                        destinationContinuityView(
                            context,
                            DestinationContinuityClient0211.get(offer.localId),
                        ),
                        top = if (JourneyUiPreferences(context).compactPanel()) 5 else 7,
                    ),
                )
            }

            addView(
                UiKit.margin(
                    UiKit.body(
                        context,
                        buildString {
                            offer.perKm?.let { append("R$ ${money(it)}/km") }
                            offer.perMinute?.let {
                                if (isNotEmpty()) append(" · ")
                                append("R$ ${money(it)}/min")
                            }
                            offer.perHour?.let {
                                if (isNotEmpty()) append(" · ")
                                append("R$ ${money(it)}/h")
                            }
                            offer.totalKm?.let {
                                if (isNotEmpty()) append("\n")
                                append("${money(it)} km")
                            }
                            offer.totalMinutes?.let { append(" · $it min") }
                            offer.estimatedProfit?.let {
                                append("\nLucro est.* R$ ${money(it)}")
                            }
                        }.ifBlank {
                            "Detalhes financeiros disponíveis no HUD."
                        },
                        bubbleTextSp(context, 10.5f),
                    ),
                    top = if (JourneyUiPreferences(context).compactPanel()) 5 else 7,
                ),
            )
        }

    private fun destinationContinuityView(context: Context, insight: DestinationContinuityInsight0211?): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.rounded(context, bubbleSurfaceAlt(context), 12, bubbleLine(context), 1)
            setPadding(
                panelDp(context, 9, 6),
                panelDp(context, 8, 5),
                panelDp(context, 9, 6),
                panelDp(context, 8, 5),
            )
            val color = when (insight?.level) {
                "high" -> UiKit.palette(context).good
                "medium" -> UiKit.palette(context).warn
                "low" -> UiKit.palette(context).bad
                else -> bubbleMuted(context)
            }
            addView(UiKit.body(context, insight?.let(DestinationContinuityPresentation0211::cardTitle) ?: "Nova corrida no destino: analisando…", bubbleTextSp(context, 11f)).apply {
                setTextColor(color); setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            addView(UiKit.body(context, insight?.let { value ->
                buildString {
                    value.regionLabel?.let { append("$it · ") }
                    append(DestinationContinuityPresentation0211.detail(value))
                }
            } ?: "Consultando região, dia e faixa de horário sem interromper o OCR.", bubbleTextSp(context, 9f)).apply { setTextColor(bubbleMuted(context)) })
        }

    /** 0.23: não trunca endereços; deixa o TextView quebrar linha naturalmente. */
    private fun infoLine(context: Context, label: String, value: String): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(UiKit.body(context, label, bubbleTextSp(context, 10f)).apply {
            setTextColor(bubblePrimary(context)); setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        addView(UiKit.body(context, value, bubbleTextSp(context, 12f)).apply { setTextColor(bubbleInk(context)) })
    }

    private fun footerControls(context: Context, snapshot: JourneyOperationalSnapshot): View {
        val active = snapshot.journeyState == JourneyOperationalState.ACTIVE
        val paused = snapshot.journeyState == JourneyOperationalState.PAUSED
        val bar = FloatingWindowChrome023.bottomBar(
            context = context,
            messagesOpen = messagesOpen,
            playEnabled = !active,
            pauseEnabled = active,
            stopEnabled = active || paused,
            actions = FloatingWindowChrome023.Actions(
                rescan = {
                    val selectedOffer = expandedOfferId ?: snapshot.currentRide?.localOfferId
                    collapse()
                    OfferRescanActivityV1.open(context, selectedOffer)
                },
                play = {
                    if (paused) JourneyCoordinator.resumeJourney(context) else openMainForStart(context)
                    rebuildPanel(context)
                },
                pause = {
                    JourneyCoordinator.pauseJourney(context)
                    rebuildPanel(context)
                },
                stop = {
                    JourneyCoordinator.endJourney(context, "bubble_023_end")
                    messagesOpen = false
                    railHost?.visibility = View.GONE
                    show(context)
                },
                history = {
                    context.startActivity(Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(MainActivity.EXTRA_BUBBLE_ACTION, MainActivity.BUBBLE_ACTION_HISTORY)
                    })
                },
                toggleMessages = {
                    messagesOpen = !messagesOpen
                    applyBubbleStyle(context)
                    if (messagesOpen) {
                        MessagePresetClient023.refreshIfDue(
                            context,
                            force = true,
                        ) {
                            main.post {
                                rebuildMessageRail(context)
                            }
                        }
                    }
                    rebuildMessageRail(context)
                    rebuildPanel(context)
                },
            ),
        )
        return bar
    }

    private fun rebuildMessageRail(context: Context) {
        val host = railHost ?: return
        host.removeAllViews()
        if (!expanded || !messagesOpen) {
            host.visibility = View.GONE
            return
        }
        host.visibility = View.VISIBLE
        val shortcuts = MessagePresetStore023.load(context)
        host.addView(
            FloatingWindowChrome023.messageRail(context, shortcuts) { shortcut ->
                MessageShortcutClipboard023.copy(context, shortcut)
            },
            LinearLayout.LayoutParams(FloatingWindowChrome023.railWidthPx(context), LinearLayout.LayoutParams.WRAP_CONTENT),
        )
    }

    private fun openMainForStart(context: Context) {
        context.startActivity(Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_BUBBLE_ACTION, MainActivity.BUBBLE_ACTION_START)
        })
        collapse()
    }

    private fun compactButton(context: Context, text: String, primary: Boolean, enabled: Boolean = true, action: () -> Unit): TextView {
        val p = UiKit.palette(context)
        return TextView(context).apply {
            this.text = text; textSize = bubbleTextSp(context, 10.5f); gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(
                panelDp(context, 8, 6),
                panelDp(context, 9, 6),
                panelDp(context, 8, 6),
                panelDp(context, 9, 6),
            )
            minHeight = panelDp(context, 38, 34)
            setTextColor(if (primary) Color.WHITE else p.ink)
            background = UiKit.rounded(
                context,
                if (primary) p.primaryDark else p.surface,
                if (JourneyUiPreferences(context).compactPanel()) 9 else 11,
                if (primary) p.primaryDark else p.line,
                1,
            )
            isEnabled = enabled; alpha = if (enabled) 1f else .4f
            setOnClickListener { if (enabled) action() }
        }
    }

    private fun bubbleTextSp(
        context: Context,
        base: Float,
    ): Float {
        val prefs = JourneyUiPreferences(context)
        val textScale = when (prefs.textSize()) {
            "small" -> 0.88f
            "large" -> 1.16f
            else -> 1f
        }
        val compactScale = if (prefs.compactPanel()) 0.92f else 1f
        return base * textScale * compactScale
    }

    private fun panelDp(
        context: Context,
        normal: Int,
        compact: Int,
        dense: Int = compact,
    ): Int = UiKit.dp(
        context,
        when (JourneyUiPreferences(context).panelDensity()) {
            JourneyUiPreferences.PanelDensity.SPACIOUS -> normal
            JourneyUiPreferences.PanelDensity.NORMAL -> compact
            JourneyUiPreferences.PanelDensity.COMPACT -> dense
        },
    )

    private fun divider(context: Context): View = View(context).apply {
        setBackgroundColor(bubbleLine(context))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
    }

    private fun storeOutcome(context: Context, localOfferId: String): RideOutcome? = LocalStore.get(context).rideOutcomeForOffer(localOfferId)

    private fun activeRideSurfaceColor(context: Context, verdict: String): Int {
        val surface = bubbleSurfaceAlt(context)
        val accent = verdictColor(context, verdict)
        val amount = 0.20f
        fun component(a: Int, b: Int) = (a * (1f - amount) + b * amount).toInt().coerceIn(0, 255)
        return Color.rgb(component(Color.red(surface), Color.red(accent)),
            component(Color.green(surface), Color.green(accent)),
            component(Color.blue(surface), Color.blue(accent)))
    }

    private fun verdictColor(context: Context, verdict: String): Int = when (verdict) {
        "boa" -> UiKit.palette(context).good
        "ruim" -> UiKit.palette(context).bad
        else -> UiKit.palette(context).warn
    }

    private fun bubbleDark(context: Context): Boolean = when (SettingsRepository(context).load().hudTheme.lowercase(Locale.ROOT)) {
        "dark" -> true
        "light" -> false
        else -> Appearance021.isDark(context)
    }
    private fun bubblePalette(context: Context): UiKit.Palette = UiKit.palette(bubbleDark(context))
    private fun bubbleSurface(context: Context): Int = bubblePalette(context).surface
    private fun bubbleSurfaceAlt(context: Context): Int = bubblePalette(context).surfaceAlt
    private fun bubbleInk(context: Context): Int = bubblePalette(context).ink
    private fun bubbleMuted(context: Context): Int = bubblePalette(context).muted
    private fun bubbleLine(context: Context): Int = bubblePalette(context).line
    private fun bubblePrimary(context: Context): Int = bubblePalette(context).primary
    private fun bubblePrimaryDark(context: Context): Int = if (bubbleDark(context)) bubblePalette(context).primary else bubblePalette(context).primaryDark

    private fun pickupGrade(context: Context, offer: RideOffer): Pair<String, Int> {
        val s = SettingsRepository(context).load()
        val grade = PickupPresentation0211.grade(offer.pickupKm, offer.pickupMinutes, s.maxPickupKm, Strategy021Store.load(context).maxPickupMinutes)
        return grade.label to grade.rank
    }

    private fun serviceLabel(offer: RideOffer): String {
        val raw = offer.serviceType.lowercase(Locale.ROOT).replace("_", "").replace("-", "")
        val service = when (raw) {
            "uberx" -> "UberX"
            "comfort", "ubercomfort" -> "Comfort"
            "black", "uberblack" -> "Black"
            "electric", "uberelectric" -> "Electric"
            "priority", "uberpriority" -> "Priority"
            "moto", "ubermoto" -> "Moto"
            "99pop", "pop" -> "99Pop"
            "99plus", "plus" -> "99Plus"
            "99moto" -> "99Moto"
            "99taxi", "taxi" -> "99Táxi"
            else -> offer.serviceType.takeIf { it.isNotBlank() && it != "unknown" }?.replaceFirstChar { it.uppercase() }
        }
        return service ?: when (offer.platform.lowercase(Locale.ROOT)) {
            "99" -> "99"
            "uber" -> "Uber"
            else -> "Oferta"
        }
    }

    private fun installDrag(icon: ImageView, context: Context) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        icon.setOnTouchListener { _, event ->
            val lp = params ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true

                    if (moved) {
                        val viewport = viewportSize(context)
                        // O gesto pertence ao botão. Não usamos a largura
                        // do painel expandido para limitar o alcance do botão,
                        // especialmente em tablets.
                        val contentWidth =
                            icon.width.takeIf { it > 0 }
                                ?: UiKit.dp(
                                    context,
                                    JourneyUiPreferences(context).sizeDp(),
                                )
                        val contentHeight =
                            icon.height.takeIf { it > 0 }
                                ?: contentWidth
                        val safe = OverlayBounds024.clamp(
                            startX + dx,
                            startY + dy,
                            viewport.first,
                            viewport.second,
                            contentWidth,
                            contentHeight,
                            UiKit.dp(context, 6),
                        )
                        lp.x = safe.x
                        lp.y = safe.y
                        runCatching {
                            root?.let {
                                windowManager?.updateViewLayout(it, lp)
                            }
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        clampToVisibleBounds(context, persist = true)
                    } else {
                        icon.performClick()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
    }

    /** Reposiciona um botão salvo fora da tela e reage a rotação/multi-window. */
    fun restorePosition(context: Context) {
        val app = context.applicationContext
        main.post {
            val position = JourneyUiPreferences(app).resetPosition()
            params?.let { lp ->
                lp.x = position.first
                lp.y = position.second
                clampToVisibleBounds(app, persist = true)
                root?.let { view ->
                    runCatching { windowManager?.updateViewLayout(view, lp) }
                }
            }
        }
    }

    private fun viewportSize(context: Context): Pair<Int, Int> {
        val wm = windowManager
            ?: context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // TYPE_APPLICATION_OVERLAY percorre o display. Em tablets,
            // currentWindowMetrics pode refletir somente a janela do app.
            // maximumWindowMetrics representa a área máxima do display.
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val metrics = context.resources.displayMetrics
            metrics.widthPixels to metrics.heightPixels
        }
    }

    private fun clampToVisibleBounds(
        context: Context,
        persist: Boolean,
    ) {
        val lp = params ?: return
        val view = root ?: return
        val viewport = viewportSize(context)
        val bubbleSize =
            bubble?.width?.takeIf { it > 0 }
                ?: UiKit.dp(context, JourneyUiPreferences(context).sizeDp())
        val contentWidth =
            if (expanded) {
                view.width.takeIf { it > 0 } ?: bubbleSize
            } else {
                bubbleSize
            }
        val contentHeight =
            if (expanded) {
                view.height.takeIf { it > 0 } ?: bubbleSize
            } else {
                bubbleSize
            }

        val safe = OverlayBounds024.clamp(
            x = lp.x,
            y = lp.y,
            viewportWidth = viewport.first,
            viewportHeight = viewport.second,
            contentWidth = contentWidth,
            contentHeight = contentHeight,
            margin = UiKit.dp(context, 6),
        )

        if (safe.x == lp.x && safe.y == lp.y) return
        lp.x = safe.x
        lp.y = safe.y
        runCatching { windowManager?.updateViewLayout(view, lp) }
        if (persist) {
            JourneyUiPreferences(context).savePosition(lp.x, lp.y)
        }
    }

    private fun money(value: Double): String = String.format(Locale("pt", "BR"), "%.2f", value)
}
