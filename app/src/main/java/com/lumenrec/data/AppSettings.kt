package com.lumenrec.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class AppSettings(
    val shortSide: Int = 1080,
    val fps: Int = 60,
    val bitrateMbps: Int = 16,
    val codec: String = "avc",          // "avc" | "hevc"
    val orientation: Int = 0,           // 0 auto, 1 retrato, 2 paisagem
    val internalAudio: Boolean = true,
    val mic: Boolean = false,
    val audioKbps: Int = 128,
    val countdown: Int = 3,
    val muteNotifications: Boolean = false,
    val floatingButton: Boolean = false,
    val folder: String = "LumenRec",
    val mascotName: String = "Lumen",
    val accent: Int = 0,
    val glow: Float = 0.8f,
    val tips: Boolean = true,
    val reactions: Boolean = true,
    val floatSizeDp: Int = 64,
)

object SettingsStore {
    private lateinit var prefs: SharedPreferences
    private val _flow = MutableStateFlow(AppSettings())
    val flow: StateFlow<AppSettings> = _flow

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("lumen_settings", Context.MODE_PRIVATE)
        _flow.value = load()
    }

    fun get(): AppSettings = _flow.value

    fun update(block: (AppSettings) -> AppSettings) {
        val n = block(_flow.value)
        _flow.value = n
        save(n)
    }

    private fun load(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            shortSide = prefs.getInt("shortSide", d.shortSide),
            fps = prefs.getInt("fps", d.fps),
            bitrateMbps = prefs.getInt("bitrateMbps", d.bitrateMbps),
            codec = prefs.getString("codec", d.codec) ?: d.codec,
            orientation = prefs.getInt("orientation", d.orientation),
            internalAudio = prefs.getBoolean("internalAudio", d.internalAudio),
            mic = prefs.getBoolean("mic", d.mic),
            audioKbps = prefs.getInt("audioKbps", d.audioKbps),
            countdown = prefs.getInt("countdown", d.countdown),
            muteNotifications = prefs.getBoolean("muteNotifications", d.muteNotifications),
            floatingButton = prefs.getBoolean("floatingButton", d.floatingButton),
            folder = prefs.getString("folder", d.folder) ?: d.folder,
            mascotName = prefs.getString("mascotName", d.mascotName) ?: d.mascotName,
            accent = prefs.getInt("accent", d.accent),
            glow = prefs.getFloat("glow", d.glow),
            tips = prefs.getBoolean("tips", d.tips),
            reactions = prefs.getBoolean("reactions", d.reactions),
            floatSizeDp = prefs.getInt("floatSizeDp", d.floatSizeDp),
        )
    }

    private fun save(s: AppSettings) {
        prefs.edit()
            .putInt("shortSide", s.shortSide).putInt("fps", s.fps).putInt("bitrateMbps", s.bitrateMbps)
            .putString("codec", s.codec).putInt("orientation", s.orientation)
            .putBoolean("internalAudio", s.internalAudio).putBoolean("mic", s.mic)
            .putInt("audioKbps", s.audioKbps).putInt("countdown", s.countdown)
            .putBoolean("muteNotifications", s.muteNotifications)
            .putBoolean("floatingButton", s.floatingButton).putString("folder", s.folder)
            .putString("mascotName", s.mascotName).putInt("accent", s.accent)
            .putFloat("glow", s.glow).putBoolean("tips", s.tips).putBoolean("reactions", s.reactions)
            .putInt("floatSizeDp", s.floatSizeDp)
            .apply()
    }
}
