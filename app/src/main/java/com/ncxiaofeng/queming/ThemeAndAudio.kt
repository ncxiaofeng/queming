package com.ncxiaofeng.queming

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object Palette {
    const val BG_DEEP = 0xFF071914.toInt()
    const val BG_CARD = 0xFF0D2B22.toInt()
    const val FELT_TOP = 0xFF13503E.toInt()
    const val FELT_BOT = 0xFF08261D.toInt()
    const val WOOD_TOP = 0xFF3D1D12.toInt()
    const val WOOD_BOT = 0xFF210E08.toInt()
    const val GOLD_LIGHT = 0xFFF8E3A3.toInt()
    const val GOLD_MAIN = 0xFFD4AF37.toInt()
    const val GOLD_DARK = 0xFF9A741C.toInt()
    const val JADE_TOP = 0xFF1F8E66.toInt()
    const val JADE_BOT = 0xFF115B40.toInt()
    const val CRIMSON_TOP = 0xFFB92B33.toInt()
    const val CRIMSON_BOT = 0xFF7B141A.toInt()
    const val IVORY_TOP = 0xFFFFFFFF.toInt()
    const val IVORY_BOT = 0xFFF2EBDC.toInt()
    const val LAIZI_TOP = 0xFFFFFDF0.toInt()
    const val LAIZI_BOT = 0xFFFBE7A6.toInt()
    const val TEXT_MAIN = 0xFFF5F0E4.toInt()
    const val TEXT_SUB = 0xFFB5D6C9.toInt()
    const val TEXT_DARK = 0xFF241205.toInt()
    const val BLACK_ALPHA = 0x66000000
}

fun Context.dp(v: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

fun Context.roundBg(
    fillColor: Int,
    radiusDp: Int = 12,
    strokeColor: Int = 0,
    strokeDp: Int = 1
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = dp(radiusDp).toFloat()
    setColor(fillColor)
    if (strokeColor != 0) setStroke(dp(strokeDp), strokeColor)
}

fun Context.gradBg(
    topColor: Int,
    botColor: Int,
    radiusDp: Int = 14,
    strokeColor: Int = 0x55D4AF37,
    strokeDp: Int = 1
): GradientDrawable = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(topColor, botColor)
).apply {
    cornerRadius = dp(radiusDp).toFloat()
    if (strokeColor != 0) setStroke(dp(strokeDp), strokeColor)
}

fun Context.makeStyledButton(
    label: String,
    style: String = "gold",
    textSizeSp: Float = 13f,
    onClick: () -> Unit
): TextView = TextView(this).apply {
    text = label
    gravity = Gravity.CENTER
    setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
    setTypeface(null, Typeface.BOLD)
    isSingleLine = true
    setPadding(dp(12), dp(9), dp(12), dp(9))
    when (style) {
        "gold" -> {
            setTextColor(Palette.TEXT_DARK)
            background = gradBg(0xFFF3D277.toInt(), 0xFFB8861B.toInt(), 11, 0xAAFFF2C6.toInt(), 1)
        }
        "jade" -> {
            setTextColor(Palette.TEXT_MAIN)
            background = gradBg(Palette.JADE_TOP, Palette.JADE_BOT, 11, 0x556EE7B7, 1)
        }
        "crimson" -> {
            setTextColor(Color.WHITE)
            background = gradBg(Palette.CRIMSON_TOP, Palette.CRIMSON_BOT, 11, 0x55FCA5A5, 1)
        }
        else -> {
            setTextColor(Palette.GOLD_LIGHT)
            background = roundBg(0x66000000, 11, 0x55D4AF37, 1)
        }
    }
    isClickable = true
    isFocusable = true
    setOnClickListener {
        if (isEnabled) onClick()
    }
}

fun View.setEnabledStyled(enabled: Boolean) {
    isEnabled = enabled
    alpha = if (enabled) 1f else 0.42f
}

data class GameModeInfo(
    val id: String,
    val cat: String,
    val title: String,
    val tag: String,
    val desc: String,
    val stake: String,
    val players: String,
    val emblem: String
)

val GAME_CATALOG = listOf(
    GameModeInfo("ddz-classic", "ddz", "经典三人斗地主", "经典必玩", "54张原汁原味叫分抢地主，顺子飞机炸弹王炸全支持", "底分 100", "3人局", "👑"),
    GameModeInfo("ddz-laizi", "ddz", "天地癞子斗地主", "万能百搭", "随机金底癞子牌，万能替代配顺子、软炸与纯癞炸", "底分 200", "3人局", "✨"),
    GameModeInfo("ddz-noshuffle", "ddz", "不洗牌·炸弹场", "高倍爽局", "聚合发牌起手多炸弹长顺子，连环轰炸倍数飙升", "底分 300", "3人局", "💣"),
    GameModeInfo("mj-sichuan", "mj", "四川血战到底", "川麻精髓", "108张万条筒开局定缺，仅碰杠不吃，血战到底", "底分 150", "4人局", "🌶️"),
    GameModeInfo("mj-guangdong", "mj", "广东推倒胡", "买马翻倍", "136张含风箭牌，节奏明快，胡牌翻开4张买马加倍", "底分 150", "4人局", "🐎"),
    GameModeInfo("mj-hongzhong", "mj", "红中癞子麻将", "百搭大胡", "112张含4张红中万能百搭，七对清一色轻松胡", "底分 200", "4人局", "🀄"),
    GameModeInfo("pdk-classic", "extra", "经典跑得快", "极速竞技", "16张牌红桃3先手，有牌必管，先出完手牌获胜", "底分 120", "3人局", "⚡"),
    GameModeInfo("zjh-classic", "extra", "欢乐炸金花", "心理博弈", "三张暗牌闷跟加注比胆识，豹子顺金一决高下", "底注 100", "3人局", "💎")
)

object SoundFx {
    @Volatile var muted: Boolean = false
    private const val SAMPLE_RATE = 22050

    private fun playTone(freqStart: Double, freqEnd: Double, durationMs: Int, volume: Double = 0.25) {
        if (muted) return
        thread(isDaemon = true) {
            try {
                val count = (SAMPLE_RATE * durationMs / 1000.0).toInt().coerceAtLeast(1)
                val pcm = ShortArray(count)
                var phase = 0.0
                for (i in 0 until count) {
                    val t = i.toDouble() / count
                    val freq = freqStart + (freqEnd - freqStart) * t
                    phase += 2.0 * PI * freq / SAMPLE_RATE
                    val env = exp(-4.5 * t)
                    pcm[i] = (sin(phase) * env * volume * Short.MAX_VALUE).toInt().toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(durationMs.toLong() + 40L)
                track.release()
            } catch (_: Exception) {}
        }
    }

    fun card() = playTone(560.0, 260.0, 55, 0.22)
    fun tile() = playTone(1180.0, 520.0, 48, 0.26)
    fun chip() = playTone(1700.0, 2150.0, 70, 0.18)
    fun bomb() = playTone(210.0, 48.0, 320, 0.35)
    fun win() {
        thread(isDaemon = true) {
            val notes = doubleArrayOf(523.0, 659.0, 784.0, 1046.0)
            for (n in notes) {
                playTone(n, n, 140, 0.22)
                try { Thread.sleep(95) } catch (_: Exception) {}
            }
        }
    }
    fun lose() {
        thread(isDaemon = true) {
            val notes = doubleArrayOf(392.0, 349.0, 311.0, 261.0)
            for (n in notes) {
                playTone(n, n, 150, 0.20)
                try { Thread.sleep(105) } catch (_: Exception) {}
            }
        }
    }
}
