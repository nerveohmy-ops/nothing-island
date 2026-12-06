package com.example.nothingisland.settings

import android.content.Context
import android.content.SharedPreferences
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.model.CutoutMetrics
import com.example.nothingisland.model.IslandSettings
import com.example.nothingisland.model.IslandStyle
import com.example.nothingisland.model.IslandSwipeAction
import com.example.nothingisland.overlay.CutoutGeometry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SettingsRepository {
    private const val PREFS_NAME = "nothing_island_prefs"

    private const val KEY_ENABLED = "enabled"
    private const val KEY_ISLAND_STYLE = "island_style_v21"
    private const val KEY_OFFSET_X = "offset_x"
    private const val KEY_OFFSET_Y = "offset_y"
    private const val KEY_CUTOUT_GAP = "cutout_gap"
    private const val KEY_SCALE = "scale"
    private const val KEY_IDLE_W = "idle_w"
    private const val KEY_IDLE_H = "idle_h"
    private const val KEY_RADIUS = "corner_radius"
    private const val KEY_SHOW_IDLE = "show_when_idle"
    private const val KEY_RED_ACCENT = "use_red_accent"
    private const val KEY_MEDIA = "enable_media"
    private const val KEY_NOTIF = "enable_notifications"
    private const val KEY_TIMERS = "enable_timers"
    private const val KEY_CHARGING = "enable_charging"
    private const val KEY_BT = "enable_bluetooth"
    private const val KEY_CALLS = "enable_calls"
    private const val KEY_RINGER = "enable_ringer"
    private const val KEY_VOLUME = "enable_volume"
    private const val KEY_NAVIGATION = "enable_navigation"
    private const val KEY_PRIVACY = "enable_privacy"
    private const val KEY_DOWNLOADS = "enable_downloads"
    private const val KEY_OTP = "enable_otp_detection"
    private const val KEY_GLYPH_MATRIX = "enable_glyph_matrix"
    private const val KEY_AUDIO_VIZ = "enable_audio_visualizer"
    private const val KEY_NET_SPEED = "enable_network_speed"
    private const val KEY_GLYPH_BRIGHTNESS = "glyph_brightness"
    private const val KEY_GLYPH_NIGHT = "glyph_night_mode"
    private const val KEY_GLYPH_NIGHT_START = "glyph_night_start"
    private const val KEY_GLYPH_NIGHT_END = "glyph_night_end"
    private const val KEY_SMART_HANDOFF = "smart_handoff"
    private const val KEY_SMART_TOUCH_GUARD = "smart_touch_guard"
    private const val KEY_ALBUM_TINT = "dynamic_album_tint"
    private const val KEY_MUSIC_GLOW = "music_contour_glow"
    private const val KEY_RIM_PROGRESS = "rim_progress"
    private const val KEY_BOOT = "start_on_boot"
    private const val KEY_HIDE_LANDSCAPE = "hide_in_landscape"
    private const val KEY_ECO_MODE = "eco_mode"
    private const val KEY_COLLAPSE = "auto_collapse_sec"
    private const val KEY_SWIPE_H = "swipe_horizontal_action"
    private const val KEY_SWIPE_UP = "swipe_up_action"
    private const val KEY_BLOCKED_NOTIF_PKGS = "blocked_notif_pkgs"
    private const val KEY_TOUCH_GUARD_PKGS = "touch_guard_pkgs"
    private const val KEY_PINNED_NOTE = "pinned_note"

    private val _settings = MutableStateFlow(IslandSettings())
    val settings: StateFlow<IslandSettings> = _settings.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = p
            val loaded = loadFromPrefs(p)
            _settings.value = loaded
            IslandRepository.syncPinnedNoteFromSettings(loaded.pinnedNote)
        }
    }

    fun update(transform: (IslandSettings) -> IslandSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs?.let { saveToPrefs(it, next) }
        IslandRepository.applySettingsFilter(next)
    }

    fun resetToAutoCutout(metrics: CutoutMetrics) {
        val recommended = CutoutGeometry.calculateRecommendedCalibration(metrics)
        update { current ->
            current.copy(
                offsetXdp = recommended.offsetXdp,
                offsetYdp = recommended.offsetYdp,
                cutoutGapDp = recommended.cutoutGapDp,
                scale = 1.0f,
                idleWidthDp = recommended.idleWidthDp,
                idleHeightDp = recommended.idleHeightDp,
                cornerRadiusDp = 26f
            )
        }
    }

    private fun loadFromPrefs(p: SharedPreferences): IslandSettings {
        val styleName = p.getString(KEY_ISLAND_STYLE, IslandStyle.PURE_BLACK.name)
        val style = runCatching { IslandStyle.valueOf(styleName ?: "") }
            .getOrDefault(IslandStyle.PURE_BLACK)
        val swipeH = runCatching {
            IslandSwipeAction.valueOf(p.getString(KEY_SWIPE_H, IslandSwipeAction.DISMISS_OR_SKIP.name) ?: "")
        }.getOrDefault(IslandSwipeAction.DISMISS_OR_SKIP)
        val swipeU = runCatching {
            IslandSwipeAction.valueOf(p.getString(KEY_SWIPE_UP, IslandSwipeAction.DISMISS_OR_SKIP.name) ?: "")
        }.getOrDefault(IslandSwipeAction.DISMISS_OR_SKIP)

        return IslandSettings(
            enabled = p.getBoolean(KEY_ENABLED, true),
            islandStyle = style,
            offsetXdp = p.getFloat(KEY_OFFSET_X, 0f),
            offsetYdp = p.getFloat(KEY_OFFSET_Y, 6f),
            cutoutGapDp = p.getFloat(KEY_CUTOUT_GAP, 42f),
            scale = p.getFloat(KEY_SCALE, 1.0f),
            idleWidthDp = p.getFloat(KEY_IDLE_W, 112f),
            idleHeightDp = p.getFloat(KEY_IDLE_H, 32f),
            cornerRadiusDp = p.getFloat(KEY_RADIUS, 24f),
            showWhenIdle = p.getBoolean(KEY_SHOW_IDLE, true),
            useRedAccent = p.getBoolean(KEY_RED_ACCENT, true),
            enableMedia = p.getBoolean(KEY_MEDIA, true),
            enableNotifications = p.getBoolean(KEY_NOTIF, true),
            enableTimers = p.getBoolean(KEY_TIMERS, true),
            enableCharging = p.getBoolean(KEY_CHARGING, true),
            enableBluetooth = p.getBoolean(KEY_BT, true),
            enableCalls = p.getBoolean(KEY_CALLS, true),
            enableRinger = p.getBoolean(KEY_RINGER, true),
            enableVolume = p.getBoolean(KEY_VOLUME, true),
            enableNavigation = p.getBoolean(KEY_NAVIGATION, true),
            enablePrivacyIndicators = p.getBoolean(KEY_PRIVACY, true),
            enableDownloads = p.getBoolean(KEY_DOWNLOADS, true),
            enableOtpDetection = p.getBoolean(KEY_OTP, true),
            enableGlyphMatrix = p.getBoolean(KEY_GLYPH_MATRIX, true),
            enableAudioVisualizer = p.getBoolean(KEY_AUDIO_VIZ, true),
            enableNetworkSpeed = p.getBoolean(KEY_NET_SPEED, true),
            glyphMatrixBrightness = p.getInt(KEY_GLYPH_BRIGHTNESS, 100).coerceIn(20, 100),
            glyphNightModeEnabled = p.getBoolean(KEY_GLYPH_NIGHT, false),
            glyphNightStartHour = p.getInt(KEY_GLYPH_NIGHT_START, 23).coerceIn(0, 23),
            glyphNightEndHour = p.getInt(KEY_GLYPH_NIGHT_END, 7).coerceIn(0, 23),
            smartHandoff = p.getBoolean(KEY_SMART_HANDOFF, true),
            smartTouchGuard = p.getBoolean(KEY_SMART_TOUCH_GUARD, true),
            dynamicAlbumTint = p.getBoolean(KEY_ALBUM_TINT, true),
            musicContourGlow = p.getBoolean(KEY_MUSIC_GLOW, true),
            rimProgressEnabled = p.getBoolean(KEY_RIM_PROGRESS, true),
            startOnBoot = p.getBoolean(KEY_BOOT, true),
            hideInLandscape = p.getBoolean(KEY_HIDE_LANDSCAPE, true),
            ecoMode = p.getBoolean(KEY_ECO_MODE, false),
            autoCollapseSeconds = p.getInt(KEY_COLLAPSE, 5),
            swipeHorizontalAction = swipeH,
            swipeUpAction = swipeU,
            blockedNotificationPackages = p.getStringSet(KEY_BLOCKED_NOTIF_PKGS, emptySet())?.toSet() ?: emptySet(),
            touchGuardPackages = p.getStringSet(KEY_TOUCH_GUARD_PKGS, emptySet())?.toSet() ?: emptySet(),
            pinnedNote = p.getString(KEY_PINNED_NOTE, null)?.takeIf { it.isNotBlank() }
        )
    }

    private fun saveToPrefs(p: SharedPreferences, s: IslandSettings) {
        p.edit()
            .putBoolean(KEY_ENABLED, s.enabled)
            .putString(KEY_ISLAND_STYLE, s.islandStyle.name)
            .putFloat(KEY_OFFSET_X, s.offsetXdp)
            .putFloat(KEY_OFFSET_Y, s.offsetYdp)
            .putFloat(KEY_CUTOUT_GAP, s.cutoutGapDp)
            .putFloat(KEY_SCALE, s.scale)
            .putFloat(KEY_IDLE_W, s.idleWidthDp)
            .putFloat(KEY_IDLE_H, s.idleHeightDp)
            .putFloat(KEY_RADIUS, s.cornerRadiusDp)
            .putBoolean(KEY_SHOW_IDLE, s.showWhenIdle)
            .putBoolean(KEY_RED_ACCENT, s.useRedAccent)
            .putBoolean(KEY_MEDIA, s.enableMedia)
            .putBoolean(KEY_NOTIF, s.enableNotifications)
            .putBoolean(KEY_TIMERS, s.enableTimers)
            .putBoolean(KEY_CHARGING, s.enableCharging)
            .putBoolean(KEY_BT, s.enableBluetooth)
            .putBoolean(KEY_CALLS, s.enableCalls)
            .putBoolean(KEY_RINGER, s.enableRinger)
            .putBoolean(KEY_VOLUME, s.enableVolume)
            .putBoolean(KEY_NAVIGATION, s.enableNavigation)
            .putBoolean(KEY_PRIVACY, s.enablePrivacyIndicators)
            .putBoolean(KEY_DOWNLOADS, s.enableDownloads)
            .putBoolean(KEY_OTP, s.enableOtpDetection)
            .putBoolean(KEY_GLYPH_MATRIX, s.enableGlyphMatrix)
            .putBoolean(KEY_AUDIO_VIZ, s.enableAudioVisualizer)
            .putBoolean(KEY_NET_SPEED, s.enableNetworkSpeed)
            .putInt(KEY_GLYPH_BRIGHTNESS, s.glyphMatrixBrightness)
            .putBoolean(KEY_GLYPH_NIGHT, s.glyphNightModeEnabled)
            .putInt(KEY_GLYPH_NIGHT_START, s.glyphNightStartHour)
            .putInt(KEY_GLYPH_NIGHT_END, s.glyphNightEndHour)
            .putBoolean(KEY_SMART_HANDOFF, s.smartHandoff)
            .putBoolean(KEY_SMART_TOUCH_GUARD, s.smartTouchGuard)
            .putBoolean(KEY_ALBUM_TINT, s.dynamicAlbumTint)
            .putBoolean(KEY_MUSIC_GLOW, s.musicContourGlow)
            .putBoolean(KEY_RIM_PROGRESS, s.rimProgressEnabled)
            .putBoolean(KEY_BOOT, s.startOnBoot)
            .putBoolean(KEY_HIDE_LANDSCAPE, s.hideInLandscape)
            .putBoolean(KEY_ECO_MODE, s.ecoMode)
            .putInt(KEY_COLLAPSE, s.autoCollapseSeconds)
            .putString(KEY_SWIPE_H, s.swipeHorizontalAction.name)
            .putString(KEY_SWIPE_UP, s.swipeUpAction.name)
            .putStringSet(KEY_BLOCKED_NOTIF_PKGS, s.blockedNotificationPackages)
            .putStringSet(KEY_TOUCH_GUARD_PKGS, s.touchGuardPackages)
            .putString(KEY_PINNED_NOTE, s.pinnedNote)
            .apply()
    }
}
