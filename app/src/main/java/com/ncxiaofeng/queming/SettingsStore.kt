package com.ncxiaofeng.queming

import android.content.Context

/**
 * 统一持久化设置中心：SharedPreferences("queming_settings") 与运行期开关双向同步。
 * 所有项均在 MainActivity.onCreate 通过 applyAll 载入，并在设置弹窗中即时生效。
 */
object SettingsStore {
    private const val PREFS_NAME = "queming_settings"
    private const val KEY_SOUND_MUTED = "sound_muted"
    private const val KEY_VOICE_ENABLED = "voice_enabled"
    private const val KEY_VIBRATION_ENABLED = "vibration_enabled"
    private const val KEY_HIGH_CONTRAST_SENIOR = "high_contrast_senior"

    @Volatile private var soundMuted: Boolean = false
    @Volatile private var voiceEnabled: Boolean = true
    @Volatile private var vibrationEnabled: Boolean = true
    @Volatile private var highContrastSenior: Boolean = false

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 启动时一次性载入持久设置并同步至全局运行期开关。 */
    fun applyAll(context: Context) {
        val p = prefs(context)
        soundMuted = p.getBoolean(KEY_SOUND_MUTED, false)
        voiceEnabled = p.getBoolean(KEY_VOICE_ENABLED, true)
        vibrationEnabled = p.getBoolean(KEY_VIBRATION_ENABLED, true)
        highContrastSenior = p.getBoolean(KEY_HIGH_CONTRAST_SENIOR, false)
        syncRuntime()
    }

    private fun syncRuntime() {
        SoundFx.muted = soundMuted
        VoiceEngine.enabled = voiceEnabled
        TableFx.vibrationEnabled = vibrationEnabled
        CardVisualConfig.highContrastSenior = highContrastSenior
    }

    fun isSoundMuted(): Boolean = soundMuted

    fun setSoundMuted(context: Context, muted: Boolean) {
        soundMuted = muted
        prefs(context).edit().putBoolean(KEY_SOUND_MUTED, muted).apply()
        syncRuntime()
    }

    fun isVoiceEnabled(): Boolean = voiceEnabled

    fun setVoiceEnabled(context: Context, enabled: Boolean) {
        voiceEnabled = enabled
        prefs(context).edit().putBoolean(KEY_VOICE_ENABLED, enabled).apply()
        syncRuntime()
    }

    fun isVibrationEnabled(): Boolean = vibrationEnabled

    fun setVibrationEnabled(context: Context, enabled: Boolean) {
        vibrationEnabled = enabled
        prefs(context).edit().putBoolean(KEY_VIBRATION_ENABLED, enabled).apply()
        syncRuntime()
    }

    fun isHighContrastSenior(): Boolean = highContrastSenior

    fun setHighContrastSenior(context: Context, enabled: Boolean) {
        highContrastSenior = enabled
        prefs(context).edit().putBoolean(KEY_HIGH_CONTRAST_SENIOR, enabled).apply()
        syncRuntime()
    }
}
