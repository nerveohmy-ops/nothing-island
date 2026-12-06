package com.example.nothingisland.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.nothingisland.MainActivity
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandExpansion
import com.example.nothingisland.model.IslandSettings
import com.example.nothingisland.settings.SettingsRepository
import com.example.nothingisland.ui.theme.NothingIslandTheme
import com.example.nothingisland.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Hosts [DynamicIslandOverlay] inside [WindowManager] using fixed-bounds window sizing during
 * expand/collapse transitions so Compose runs pure-GPU 144 Hz spring animations without
 * triggering per-frame SurfaceFlinger window relayouts or rectangular WindowManager blur artifacts.
 */
class OverlayHostController(
    private val context: Context,
    private val windowType: Int
) {
    private val hostScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var shrinkJob: Job? = null

    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var idleHitView: View? = null
    private var idleHitParams: WindowManager.LayoutParams? = null
    private var attached = false

    private var currentWinW: Int = 0
    private var currentWinH: Int = 0

    @SuppressLint("ClickableViewAccessibility")
    fun attach(
        settings: IslandSettings,
        content: IslandContent,
        expansion: IslandExpansion,
        isHidden: Boolean = false
    ): Boolean {
        if (attached) {
            updateLayout(settings, content, expansion, isHidden)
            return true
        }

        val owner = OverlayLifecycleOwner()
        owner.onCreate()
        lifecycleOwner = owner

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        windowManager = wm

        val cutoutMetrics = CutoutGeometry.readFromContext(context)
        IslandRepository.updateCutoutMetrics(cutoutMetrics)

        val effectiveHidden = isHidden || !settings.enabled || (content is IslandContent.Idle && !settings.showWhenIdle)
        val isVisualIdle = content is IslandContent.Idle
        val (targetW, targetH) = computeTargetWindowPx(settings, content, expansion)
        currentWinW = targetW
        currentWinH = targetH

        val flags = computeFlags(expansion, nonTouchable = effectiveHidden || isVisualIdle)
        val params = WindowManager.LayoutParams(
            targetW,
            targetH,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = dpToPx(settings.offsetXdp)
            y = dpToPx(settings.offsetYdp - 8f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        layoutParams = params

        val view = ComposeView(context).apply {
            visibility = if (effectiveHidden) View.GONE else View.VISIBLE
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                    IslandRepository.collapseOnly()
                }
                false
            }
            setContent {
                val uiState by IslandRepository.uiState.collectAsState()
                val currentSettings by SettingsRepository.settings.collectAsState()
                val outsideClickSource = remember { MutableInteractionSource() }
                NothingIslandTheme {
                    val containerModifier = if (uiState.expansion == IslandExpansion.EXPANDED) {
                        Modifier
                            .fillMaxSize()
                            .padding(top = 8.dp)
                            .clickable(
                                interactionSource = outsideClickSource,
                                indication = null,
                                onClick = IslandRepository::collapseOnly
                            )
                    } else {
                        Modifier
                            .fillMaxSize()
                            .padding(top = 8.dp)
                    }
                    Box(
                        modifier = containerModifier,
                        contentAlignment = Alignment.TopCenter
                    ) {
                        DynamicIslandOverlay(
                            uiState = uiState,
                            settings = currentSettings,
                            onToggleExpand = { IslandRepository.toggleExpansion(context) },
                            onCollapseOrDismiss = IslandRepository::collapseOrDismiss,
                            onPlayPause = IslandRepository::onMediaPlayPause,
                            onNext = IslandRepository::onMediaNext,
                            onPrevious = IslandRepository::onMediaPrevious,
                            onSeek = IslandRepository::onMediaSeek,
                            onTimerPauseResume = IslandRepository::onTimerPauseResume,
                            onTimerReset = IslandRepository::onTimerResetOrDismiss,
                            onOpenApp = IslandRepository::onOpenContentApp,
                            onFocusSecondaryMedia = IslandRepository::focusSecondaryMedia,
                            onToggleTorch = { IslandRepository.toggleTorch(context) },
                            onCycleSound = { IslandRepository.cycleSoundMode(context) },
                            onStartQuickTimer = { IslandRepository.startQuickTimer(5) },
                            onStartPomodoro = { IslandRepository.startPomodoro() },
                            onStartQuickStopwatch = IslandRepository::startQuickStopwatch,
                            onLongPressQuickHub = { IslandRepository.openQuickGlanceOverActive(context) },
                            onCycleNotification = IslandRepository::cycleNotification,
                            onTriggerNotificationAction = IslandRepository::triggerNotificationAction,
                            onSendQuickReply = IslandRepository::sendNotificationQuickReply,
                            onCopyOtp = { key, code -> IslandRepository.copyOtpCode(context, key, code) },
                            onChangeMediaVolume = { pct -> IslandRepository.setMediaVolumeFromQuickHub(context, pct) },
                            onChangeBrightness = { pct -> IslandRepository.setBrightnessFromQuickHub(context, pct) },
                            onRequestWriteSettings = {
                                IslandRepository.collapseOnly()
                                PermissionHelper.openWriteSettings(context)
                            },
                            onPinNote = IslandRepository::pinNote,
                            onOpenNoteEditor = {
                                IslandRepository.collapseOnly()
                                openMainForNoteEditor()
                            },
                            onToggleTouchGuard = IslandRepository::toggleManualTouchGuard
                        )
                    }
                }
            }
        }

        val added = runCatching {
            wm.addView(view, params)
            true
        }.getOrDefault(false)

        if (!added) {
            owner.onDestroy()
            lifecycleOwner = null
            windowManager = null
            layoutParams = null
            return false
        }

        val scale = settings.scale.coerceIn(0.85f, 1.25f)
        val hitParams = WindowManager.LayoutParams(
            dpToPx(settings.idleWidthDp * scale),
            dpToPx(settings.idleHeightDp * scale),
            windowType,
            computeFlags(IslandExpansion.IDLE, nonTouchable = false),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = dpToPx(settings.offsetXdp)
            y = dpToPx(settings.offsetYdp)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val hitView = View(context).apply {
            setWillNotDraw(true)
            visibility = if (!effectiveHidden && isVisualIdle) View.VISIBLE else View.GONE
            setOnClickListener { v ->
                if (IslandRepository.uiState.value.isTouchGuardActive) {
                    // Anti-misclick: ignore single taps when Smart Touch Guard is active
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                } else {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    IslandRepository.toggleExpansion(context)
                }
            }
            setOnLongClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                if (IslandRepository.uiState.value.isTouchGuardActive) {
                    IslandRepository.setManualTouchGuard(false)
                }
                IslandRepository.openQuickGlanceOverActive(context)
                true
            }
        }
        val hitAdded = runCatching {
            wm.addView(hitView, hitParams)
            true
        }.getOrDefault(false)
        if (hitAdded) {
            idleHitView = hitView
            idleHitParams = hitParams
        }

        composeView = view
        attached = true
        owner.onStartResume()
        return true
    }

    private fun openMainForNoteEditor() {
        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_FOCUS_NOTE, true)
            }
            context.startActivity(intent)
        }
    }

    fun updateLayout(
        settings: IslandSettings,
        content: IslandContent,
        expansion: IslandExpansion,
        isHidden: Boolean = false
    ) {
        if (!attached) return
        val effectiveHidden = isHidden || !settings.enabled || (content is IslandContent.Idle && !settings.showWhenIdle)
        val isVisualIdle = content is IslandContent.Idle
        syncIdleHitWindow(settings, visible = !effectiveHidden && isVisualIdle)

        val view = composeView
        if (effectiveHidden) {
            shrinkJob?.cancel()
            view?.visibility = View.GONE
            applyWindowParams(
                widthPx = currentWinW.coerceAtLeast(1),
                heightPx = currentWinH.coerceAtLeast(1),
                xPx = dpToPx(settings.offsetXdp),
                yPx = dpToPx(settings.offsetYdp - 8f),
                flags = computeFlags(expansion, nonTouchable = true)
            )
            return
        }

        view?.visibility = View.VISIBLE
        val (targetW, targetH) = computeTargetWindowPx(settings, content, expansion)
        val newX = dpToPx(settings.offsetXdp)
        val newY = dpToPx(settings.offsetYdp - 8f)
        val newFlags = computeFlags(expansion, nonTouchable = isVisualIdle)

        val isGrowing = targetW > currentWinW || targetH > currentWinH
        if (isGrowing) {
            shrinkJob?.cancel()
            applyWindowParams(targetW, targetH, newX, newY, newFlags)
        } else if (targetW < currentWinW || targetH < currentWinH) {
            if (currentWinW > 0 && currentWinH > 0) {
                applyWindowParams(currentWinW, currentWinH, newX, newY, newFlags)
            }
            shrinkJob?.cancel()
            shrinkJob = hostScope.launch {
                delay(280L)
                if (attached) {
                    applyWindowParams(targetW, targetH, newX, newY, newFlags)
                }
            }
        } else {
            applyWindowParams(targetW, targetH, newX, newY, newFlags)
        }
    }

    private fun syncIdleHitWindow(settings: IslandSettings, visible: Boolean) {
        val hitView = idleHitView ?: return
        val hitParams = idleHitParams ?: return
        val scale = settings.scale.coerceIn(0.85f, 1.25f)
        val w = dpToPx(settings.idleWidthDp * scale)
        val h = dpToPx(settings.idleHeightDp * scale)
        val nx = dpToPx(settings.offsetXdp)
        val ny = dpToPx(settings.offsetYdp)
        hitView.visibility = if (visible) View.VISIBLE else View.GONE
        if (hitParams.width != w || hitParams.height != h || hitParams.x != nx || hitParams.y != ny) {
            hitParams.width = w
            hitParams.height = h
            hitParams.x = nx
            hitParams.y = ny
            runCatching { windowManager?.updateViewLayout(hitView, hitParams) }
        }
    }

    fun detach() {
        shrinkJob?.cancel()
        shrinkJob = null
        if (!attached) return
        attached = false

        idleHitView?.let { hv ->
            hv.setOnClickListener(null)
            hv.setOnLongClickListener(null)
            runCatching { windowManager?.removeViewImmediate(hv) }
                .onFailure { runCatching { windowManager?.removeView(hv) } }
        }
        idleHitView = null
        idleHitParams = null

        composeView?.let { view ->
            view.setOnTouchListener(null)
            runCatching { windowManager?.removeViewImmediate(view) }
                .onFailure { runCatching { windowManager?.removeView(view) } }
        }
        composeView = null
        layoutParams = null
        windowManager = null

        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
    }

    fun destroyScope() {
        detach()
        hostScope.cancel()
    }

    private fun applyWindowParams(
        widthPx: Int,
        heightPx: Int,
        xPx: Int,
        yPx: Int,
        flags: Int
    ) {
        val view = composeView ?: return
        val params = layoutParams ?: return
        if (params.width == widthPx &&
            params.height == heightPx &&
            params.x == xPx &&
            params.y == yPx &&
            params.flags == flags
        ) {
            return
        }
        params.width = widthPx
        params.height = heightPx
        params.x = xPx
        params.y = yPx
        params.flags = flags
        currentWinW = widthPx
        currentWinH = heightPx
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    private fun computeTargetWindowPx(
        settings: IslandSettings,
        content: IslandContent,
        expansion: IslandExpansion
    ): Pair<Int, Int> {
        val (wDp, hDp) = IslandDimensions.measureWindowDp(settings, content, expansion)
        return dpToPx(wDp) to dpToPx(hDp)
    }

    private fun computeFlags(expansion: IslandExpansion, nonTouchable: Boolean = false): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        if (nonTouchable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else if (expansion == IslandExpansion.EXPANDED) {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        }
        return flags
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics
        ).roundToInt()
    }
}

internal data class OverlaySyncSnapshot(
    val settings: IslandSettings,
    val content: IslandContent,
    val expansion: IslandExpansion,
    val accessibilityActive: Boolean,
    val isLandscape: Boolean
)
