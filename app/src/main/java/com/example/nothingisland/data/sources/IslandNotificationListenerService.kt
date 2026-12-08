package com.example.nothingisland.data.sources

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.data.MediaActionDelegate
import com.example.nothingisland.data.NotificationActionDelegate
import com.example.nothingisland.data.TimerActionDelegate
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandExpansion
import com.example.nothingisland.model.NotificationActionItem
import com.example.nothingisland.settings.SettingsRepository
import com.example.nothingisland.util.BitmapUtils
import com.example.nothingisland.util.OtpExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class IslandNotificationListenerService :
    NotificationListenerService(),
    MediaActionDelegate,
    NotificationActionDelegate,
    TimerActionDelegate {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var mediaTickerJob: Job? = null

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null

    private class TrackedNotificationRecord(
        val contentIntent: PendingIntent?,
        val actions: Array<Notification.Action>?
    )

    private val activeSbnMap = ConcurrentHashMap<String, TrackedNotificationRecord>()
    private val activeDownloadKeys = ConcurrentHashMap.newKeySet<String>()
    private val appIconCache = LruCache<String, Bitmap>(24)
    private var lastAlertSignature: String? = null
    private var lastAlertTimeMs: Long = 0L

    @Volatile
    private var cachedMediaArtSignature: String? = null
    @Volatile
    private var cachedMediaTitle: String? = null
    @Volatile
    private var cachedMediaArtist: String = ""
    @Volatile
    private var cachedMediaDurationMs: Long = 180_000L
    @Volatile
    private var cachedMediaArt: Bitmap? = null
    @Volatile
    private var cachedMediaAccentArgb: Int? = null

    private val ignoredPackages = setOf(
        "com.example.nothingisland",
        "android",
        "com.android.systemui"
    )

    private val navigationPackages = setOf(
        "com.google.android.apps.maps",
        "ru.yandex.yandexmaps",
        "ru.yandex.yandexnavi",
        "com.waze",
        "net.osmand"
    )

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushMediaUpdate(forceArtRefresh = false)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            clearCachedMediaMetadata()
            pushMediaUpdate(forceArtRefresh = true)
        }

        override fun onSessionDestroyed() {
            activeController = null
            clearCachedMediaMetadata()
            IslandRepository.updateMedia(null)
            stopMediaTicker()
        }
    }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attachToBestController(controllers.orEmpty())
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        SettingsRepository.init(this)
        IslandRepository.setNotificationListenerConnected(true)
        IslandRepository.mediaDelegate = this
        IslandRepository.notificationDelegate = this
        IslandRepository.timerDelegate = this

        val comp = ComponentName(this, IslandNotificationListenerService::class.java)
        val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        mediaSessionManager = msm

        runCatching {
            msm?.addOnActiveSessionsChangedListener(sessionsChangedListener, comp)
            val current = msm?.getActiveSessions(comp).orEmpty()
            attachToBestController(current)
        }

        // Sync already-active ongoing calls or timers immediately on connect
        runCatching {
            activeNotifications?.forEach { sbn ->
                processNotification(sbn, isInitialSync = true)
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        IslandRepository.setNotificationListenerConnected(false)
        cleanupMedia()
        if (IslandRepository.mediaDelegate === this) IslandRepository.mediaDelegate = null
        if (IslandRepository.notificationDelegate === this) IslandRepository.notificationDelegate = null
        if (IslandRepository.timerDelegate === this) IslandRepository.timerDelegate = null
    }

    override fun onDestroy() {
        cleanupMedia()
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        processNotification(sbn, isInitialSync = false)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        activeSbnMap.remove(sbn.key)
        activeDownloadKeys.remove(sbn.key)
        IslandRepository.removeNotification(sbn.key)
    }

    private fun processNotification(sbn: StatusBarNotification, isInitialSync: Boolean) {
        val pkg = sbn.packageName ?: return
        if (pkg in ignoredPackages) return

        val notification = sbn.notification ?: return
        val isSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        if (isSummary) return

        val alreadyTracked = activeSbnMap.containsKey(sbn.key)
        activeSbnMap[sbn.key] = TrackedNotificationRecord(
            contentIntent = notification.contentIntent,
            actions = notification.actions
        )
        val extras = notification.extras ?: return

        // 1. Calls
        if (notification.category == Notification.CATEGORY_CALL) {
            val caller = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: getAppLabel(pkg)
            val status = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: "ACTIVE CALL"
            IslandRepository.updateCall(
                IslandContent.ActiveCall(
                    key = sbn.key,
                    caller = caller,
                    statusLabel = status.uppercase().take(14),
                    packageName = pkg,
                    startTimeMs = sbn.postTime
                )
            )
            return
        }

        // 2. Missed calls -> Critical Red Alert
        if (notification.category == Notification.CATEGORY_MISSED_CALL && !isInitialSync) {
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "Missed Call"
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            IslandRepository.postCriticalAlert(
                IslandContent.CriticalAlert(
                    key = sbn.key,
                    title = title,
                    message = text,
                    badge = "MISSED"
                )
            )
            return
        }

        // 3. Timers / Alarms / Stopwatch
        val isStopwatchCategory = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            notification.category == Notification.CATEGORY_STOPWATCH
        val isTimerPkg = notification.category == Notification.CATEGORY_ALARM ||
            isStopwatchCategory ||
            pkg.contains("deskclock") ||
            pkg.contains("clock")
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 && isTimerPkg) {
            val label = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "Timer"
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            val parsedMs = parseMmSsToMs(text)
            val isPaused = text.contains("paused", ignoreCase = true) ||
                notification.actions.orEmpty().any {
                    it.title?.toString()?.contains("resume", ignoreCase = true) == true
                }
            if (parsedMs != null || text.isNotBlank()) {
                IslandRepository.updateTimer(
                    IslandContent.TimerEvent(
                        key = sbn.key,
                        label = label,
                        totalMs = parsedMs ?: 60_000L,
                        remainingMs = parsedMs ?: 0L,
                        isRunning = !isPaused,
                        isStopwatch = isStopwatchCategory,
                        packageName = pkg,
                        isSandbox = false
                    )
                )
            }
            return
        }

        // 4. Ongoing Navigation (Google Maps / Yandex Maps / Yandex Navigator / Waze)
        val isNavCategory = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            notification.category == Notification.CATEGORY_NAVIGATION
        } else {
            notification.category == "navigation"
        }
        val isNavigation = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 &&
            (isNavCategory || pkg in navigationPackages)
        if (isNavigation) {
            val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            val rawSub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
            if (rawTitle.isNotBlank() || rawText.isNotBlank()) {
                val combined = "$rawTitle $rawText"
                val distance = extractNavDistance(combined) ?: rawTitle.take(8).ifBlank { "NAV" }
                IslandRepository.updateNavigation(
                    IslandContent.NavigationEvent(
                        key = sbn.key,
                        appName = getAppLabel(pkg),
                        maneuver = rawTitle.ifBlank { "ROUTE ACTIVE" },
                        distance = distance,
                        streetOrEta = rawText.ifBlank { rawSub },
                        packageName = pkg,
                        isSandbox = false
                    )
                )
            }
            return
        }

        // 5. Live Download Progress (intercept EXTRA_PROGRESS_MAX > 0 before skipping ongoing events)
        if (notification.category != Notification.CATEGORY_TRANSPORT) {
            val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
            val progressCur = extras.getInt(Notification.EXTRA_PROGRESS, 0)
            val progressIndeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
            val dlTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val dlText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

            if (progressMax > 0) {
                activeDownloadKeys.add(sbn.key)
                val clamped = progressCur.coerceIn(0, progressMax)
                val looksCompleted = !progressIndeterminate && clamped >= progressMax
                val appName = getAppLabel(pkg)
                val iconBmp = appIconCache.get(pkg) ?: runCatching {
                    BitmapUtils.drawableToBitmap(packageManager.getApplicationIcon(pkg), 72)
                }.getOrNull()?.also { bmp -> appIconCache.put(pkg, bmp) }

                IslandRepository.updateDownload(
                    IslandContent.DownloadProgress(
                        key = sbn.key,
                        appName = appName,
                        title = dlTitle.ifBlank { dlText.ifBlank { appName } },
                        progress = clamped,
                        max = progressMax,
                        isIndeterminate = progressIndeterminate,
                        isCompleted = looksCompleted,
                        packageName = pkg,
                        appIcon = iconBmp,
                        isSandbox = false
                    )
                )
                if (looksCompleted) {
                    activeDownloadKeys.remove(sbn.key)
                }
                return
            } else if (activeDownloadKeys.remove(sbn.key)) {
                val combinedDl = "$dlTitle $dlText".lowercase()
                val completedHint = (notification.flags and Notification.FLAG_ONGOING_EVENT) == 0 ||
                    combinedDl.contains("complete") ||
                    combinedDl.contains("finished") ||
                    combinedDl.contains("downloaded") ||
                    combinedDl.contains("заверш") ||
                    combinedDl.contains("скачан")
                if (completedHint) {
                    IslandRepository.completeDownload(sbn.key, dlTitle.ifBlank { null })
                    return
                }
            }
        }

        // Skip persistent non-timer background notifications, blocked packages, and quiet updates
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if (notification.category == Notification.CATEGORY_TRANSPORT) return
        if (pkg in SettingsRepository.settings.value.blockedNotificationPackages) return
        if (alreadyTracked && (notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0) return
        if (isInitialSync) return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank() && bigText.isBlank()) return

        // Deduplicate rapid repeated updates from the same notification
        val bodyText = bigText.ifBlank { text }
        val sig = "$pkg|$title|$bodyText"
        val now = System.currentTimeMillis()
        if (sig == lastAlertSignature && now - lastAlertTimeMs < 1500L) return
        lastAlertSignature = sig
        lastAlertTimeMs = now

        val otpCode = if (SettingsRepository.settings.value.enableOtpDetection) {
            OtpExtractor.extractOtpCode(title = title, text = text, bigText = bigText)
        } else {
            null
        }

        val appName = getAppLabel(pkg)
        val iconBmp = appIconCache.get(pkg) ?: runCatching {
            BitmapUtils.drawableToBitmap(packageManager.getApplicationIcon(pkg), 72)
        }.getOrNull()?.also { bmp -> appIconCache.put(pkg, bmp) }

        val quickActions = notification.actions.orEmpty().mapIndexedNotNull { idx, action ->
            val label = action.title?.toString()?.trim().orEmpty()
            if (action.actionIntent != null && label.isNotBlank() && action.remoteInputs.isNullOrEmpty()) {
                NotificationActionItem(
                    title = label.uppercase().take(9),
                    actionIndex = idx
                )
            } else {
                null
            }
        }.take(2)
        val hasReply = notification.actions.orEmpty().any { action ->
            action.actionIntent != null && !action.remoteInputs.isNullOrEmpty()
        }

        IslandRepository.postNotification(
            IslandContent.NotificationAlert(
                key = sbn.key,
                appName = appName,
                title = title.ifBlank { appName },
                text = bodyText,
                packageName = pkg,
                appIcon = iconBmp,
                timestampMs = sbn.postTime,
                actions = quickActions,
                otpCode = otpCode,
                hasQuickReply = hasReply
            )
        )
    }

    // --- MediaActionDelegate ---

    override fun togglePlayPause() {
        val controller = activeController ?: return
        val state = controller.playbackState?.state
        if (state == PlaybackState.STATE_PLAYING) {
            controller.transportControls.pause()
        } else {
            controller.transportControls.play()
        }
    }

    override fun skipNext() {
        activeController?.transportControls?.skipToNext()
    }

    override fun skipPrevious() {
        activeController?.transportControls?.skipToPrevious()
    }

    override fun seekTo(positionMs: Long) {
        activeController?.transportControls?.seekTo(positionMs)
    }

    override fun openMediaApp(packageName: String) {
        launchPackage(packageName)
    }

    // --- NotificationActionDelegate ---

    override fun openNotification(key: String, packageName: String) {
        val pending = activeSbnMap[key]?.contentIntent
        if (pending != null) {
            sendPendingIntentSafely(pending) { launchPackage(packageName) }
        } else {
            launchPackage(packageName)
        }
    }

    override fun dismissNotification(key: String) {
        runCatching { cancelNotification(key) }
    }

    override fun triggerNotificationAction(key: String, actionIndex: Int) {
        val action = activeSbnMap[key]?.actions?.getOrNull(actionIndex) ?: return
        action.actionIntent?.let { sendPendingIntentSafely(it) }
    }

    override fun sendQuickReply(key: String, replyText: String) {
        val action = activeSbnMap[key]?.actions.orEmpty().firstOrNull {
            it.actionIntent != null && !it.remoteInputs.isNullOrEmpty()
        } ?: return
        val inputs = action.remoteInputs ?: return
        val fillIntent = Intent()
        val bundle = Bundle()
        for (input in inputs) {
            bundle.putCharSequence(input.resultKey, replyText)
        }
        RemoteInput.addResultsToIntent(inputs, fillIntent, bundle)
        sendPendingIntentSafely(action.actionIntent, fillIntent = fillIntent)
    }

    private fun extractNavDistance(text: String): String? {
        val match = Regex("""(\d+(?:[.,]\d+)?\s?(?:км|м|km|m|ft|mi))""", RegexOption.IGNORE_CASE).find(text)
        return match?.groupValues?.get(1)?.uppercase()?.replace(" ", "")?.take(7)
    }

    // --- TimerActionDelegate ---

    override fun togglePauseResume(key: String) {
        val actions = activeSbnMap[key]?.actions.orEmpty()
        val target = actions.firstOrNull { action ->
            val title = action.title?.toString().orEmpty()
            title.contains("pause", ignoreCase = true) ||
                title.contains("resume", ignoreCase = true) ||
                title.contains("start", ignoreCase = true) ||
                title.contains("пауз", ignoreCase = true) ||
                title.contains("продолж", ignoreCase = true)
        } ?: actions.firstOrNull()
        target?.actionIntent?.let { sendPendingIntentSafely(it) }
    }

    override fun resetOrDismiss(key: String) {
        val actions = activeSbnMap[key]?.actions.orEmpty()
        val target = actions.firstOrNull { action ->
            val title = action.title?.toString().orEmpty()
            title.contains("reset", ignoreCase = true) ||
                title.contains("stop", ignoreCase = true) ||
                title.contains("delete", ignoreCase = true) ||
                title.contains("dismiss", ignoreCase = true) ||
                title.contains("сброс", ignoreCase = true) ||
                title.contains("стоп", ignoreCase = true)
        }
        if (target?.actionIntent != null) {
            sendPendingIntentSafely(target.actionIntent)
        } else {
            dismissNotification(key)
        }
    }

    // --- Internals ---

    private fun attachToBestController(controllers: List<MediaController>) {
        val preferred = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull {
            val s = it.playbackState?.state
            s == PlaybackState.STATE_PAUSED || s == PlaybackState.STATE_BUFFERING
        }

        if (activeController?.sessionToken != preferred?.sessionToken) {
            activeController?.unregisterCallback(mediaCallback)
            activeController = preferred
            clearCachedMediaMetadata()
            preferred?.registerCallback(mediaCallback)
        }

        if (preferred == null) {
            stopMediaTicker()
            clearCachedMediaMetadata()
            IslandRepository.updateMedia(null)
        } else {
            pushMediaUpdate(forceArtRefresh = true)
        }
    }

    private fun clearCachedMediaMetadata() {
        cachedMediaArtSignature = null
        cachedMediaTitle = null
        cachedMediaArtist = ""
        cachedMediaDurationMs = 180_000L
        cachedMediaArt = null
        cachedMediaAccentArgb = null
    }

    private fun pushMediaUpdate(forceArtRefresh: Boolean = false) {
        val controller = activeController ?: return
        val playback = controller.playbackState
        val stateCode = playback?.state ?: PlaybackState.STATE_NONE
        if (stateCode == PlaybackState.STATE_NONE || stateCode == PlaybackState.STATE_STOPPED) {
            stopMediaTicker()
            clearCachedMediaMetadata()
            IslandRepository.updateMedia(null)
            return
        }

        val useCachedMeta = !forceArtRefresh &&
            cachedMediaTitle != null &&
            cachedMediaArtSignature != null &&
            cachedMediaArt?.isRecycled != true

        val title: String
        val artist: String
        val duration: Long
        val art: Bitmap?
        val accentArgb: Int?

        if (useCachedMeta) {
            title = cachedMediaTitle!!
            artist = cachedMediaArtist
            duration = cachedMediaDurationMs
            art = cachedMediaArt
            accentArgb = cachedMediaAccentArgb
        } else {
            val metadata = controller.metadata
            title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: getAppLabel(controller.packageName)
            artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: ""
            duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(1L) ?: 180_000L

            val artSignature = "${controller.packageName}|$title|$artist|$duration"
            if (!forceArtRefresh && artSignature == cachedMediaArtSignature && cachedMediaArt?.isRecycled != true) {
                art = cachedMediaArt
                accentArgb = cachedMediaAccentArgb
            } else {
                val rawArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                val scaled = rawArt?.let { BitmapUtils.scaleDownIfNeeded(it, 128) }
                val vibrant = scaled?.let { BitmapUtils.extractVibrantAccentColor(it) }
                cachedMediaArtSignature = artSignature
                cachedMediaArt = scaled
                cachedMediaAccentArgb = vibrant
                art = scaled
                accentArgb = vibrant
            }
            cachedMediaTitle = title
            cachedMediaArtist = artist
            cachedMediaDurationMs = duration
        }

        val isPlaying = stateCode == PlaybackState.STATE_PLAYING
        val currentPos = computeCurrentPosition(playback, duration)

        IslandRepository.updateMedia(
            IslandContent.MediaPlayback(
                title = title,
                artist = artist,
                packageName = controller.packageName,
                isPlaying = isPlaying,
                positionMs = currentPos,
                durationMs = duration,
                albumArt = art,
                albumAccentArgb = accentArgb,
                isSandbox = false
            )
        )

        if (isPlaying) {
            startMediaTicker()
        } else {
            stopMediaTicker()
        }
    }

    private fun computeCurrentPosition(playback: PlaybackState?, duration: Long): Long {
        if (playback == null) return 0L
        var pos = playback.position
        if (playback.state == PlaybackState.STATE_PLAYING && playback.lastPositionUpdateTime > 0L) {
            val delta = SystemClock.elapsedRealtime() - playback.lastPositionUpdateTime
            pos += (delta * playback.playbackSpeed).toLong()
        }
        return pos.coerceIn(0L, duration)
    }

    private fun startMediaTicker() {
        if (mediaTickerJob?.isActive == true) return
        mediaTickerJob = scope.launch {
            while (true) {
                val state = IslandRepository.uiState.value
                if (!state.isScreenInteractive) {
                    IslandRepository.uiState.first { it.isScreenInteractive }
                    if (activeController?.playbackState?.state == PlaybackState.STATE_PLAYING) {
                        pushMediaUpdate(forceArtRefresh = false)
                    } else {
                        break
                    }
                    continue
                }

                val needsPerSecondTick = state.expansion == IslandExpansion.EXPANDED ||
                    SettingsRepository.settings.value.rimProgressEnabled
                if (!needsPerSecondTick) {
                    IslandRepository.uiState.first {
                        !it.isScreenInteractive ||
                            it.expansion == IslandExpansion.EXPANDED ||
                            it.content !is IslandContent.MediaPlayback ||
                            SettingsRepository.settings.value.rimProgressEnabled
                    }
                    if (IslandRepository.uiState.value.isScreenInteractive &&
                        activeController?.playbackState?.state == PlaybackState.STATE_PLAYING
                    ) {
                        pushMediaUpdate(forceArtRefresh = false)
                    } else if (activeController?.playbackState?.state != PlaybackState.STATE_PLAYING) {
                        break
                    }
                    continue
                }

                val tickDelayMs = if (SettingsRepository.settings.value.ecoMode || state.isPowerSaveActive) {
                    2000L
                } else {
                    1000L
                }
                delay(tickDelayMs)
                if (!IslandRepository.uiState.value.isScreenInteractive) continue
                if (activeController?.playbackState?.state == PlaybackState.STATE_PLAYING) {
                    pushMediaUpdate(forceArtRefresh = false)
                } else {
                    break
                }
            }
        }
    }

    private fun stopMediaTicker() {
        mediaTickerJob?.cancel()
        mediaTickerJob = null
    }

    private fun cleanupMedia() {
        stopMediaTicker()
        activeController?.unregisterCallback(mediaCallback)
        activeController = null
        clearCachedMediaMetadata()
        activeSbnMap.clear()
        activeDownloadKeys.clear()
        runCatching { mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
    }

    private fun sendPendingIntentSafely(
        pending: PendingIntent,
        fillIntent: Intent? = null,
        onFailure: (() -> Unit)? = null
    ) {
        runCatching {
            val optsBundle = if (Build.VERSION.SDK_INT >= 36) {
                ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                    )
                }.toBundle()
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                }.toBundle()
            } else {
                null
            }

            if (fillIntent != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && optsBundle != null) {
                    pending.send(this, 0, fillIntent, null, null, null, optsBundle)
                } else {
                    pending.send(this, 0, fillIntent)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && optsBundle != null) {
                pending.send(optsBundle)
            } else {
                pending.send()
            }
        }.onFailure {
            onFailure?.invoke()
        }
    }

    private fun parseMmSsToMs(text: String): Long? {
        val hms = Regex("""(\d{1,2}):(\d{2}):(\d{2})""").find(text)
        if (hms != null) {
            val hrs = hms.groupValues[1].toLongOrNull() ?: return null
            val mins = hms.groupValues[2].toLongOrNull() ?: return null
            val secs = hms.groupValues[3].toLongOrNull() ?: return null
            return (hrs * 3600L + mins * 60L + secs) * 1000L
        }
        val match = Regex("""(\d{1,2}):(\d{2})""").find(text) ?: return null
        val mins = match.groupValues[1].toLongOrNull() ?: return null
        val secs = match.groupValues[2].toLongOrNull() ?: return null
        return (mins * 60L + secs) * 1000L
    }

    private fun getAppLabel(packageName: String): String {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(
                    packageName,
                    android.content.pm.PackageManager.ApplicationInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(packageName, 0)
            }
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName.substringAfterLast('.'))
    }

    private fun launchPackage(packageName: String) {
        runCatching {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launchIntent)
            }
        }
    }
}
