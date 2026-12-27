package com.ncxiaofeng.queming

import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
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

/** 自适应高度但不超过实时屏幕安全上限的内容滚动容器，防止竖转横旋转瞬间高度溢出把按钮挤出屏幕。 */
private class QuemingScrollContent(context: Context) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val dm = resources.displayMetrics
        val liveH = dm.heightPixels
        val liveLandscape = dm.widthPixels > dm.heightPixels ||
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val liveMaxH = minOf(
            (liveH * if (liveLandscape) 0.54f else 0.68f).toInt(),
            liveH - context.dp(160)
        ).coerceAtLeast(context.dp(100))
        val mode = MeasureSpec.getMode(heightMeasureSpec)
        val size = MeasureSpec.getSize(heightMeasureSpec)
        val cappedSpec = if (mode == MeasureSpec.UNSPECIFIED ||
            (mode == MeasureSpec.AT_MOST && size > liveMaxH)
        ) {
            MeasureSpec.makeMeasureSpec(liveMaxH, MeasureSpec.AT_MOST)
        } else {
            heightMeasureSpec
        }
        super.onMeasure(widthMeasureSpec, cappedSpec)
    }
}

/**
 * 全应用统一的国风木刻深绿金边弹窗工厂。
 * 彻底规避系统原生弹窗的灰底标题栏与灰色按钮栏：无标题、透明窗体背景、
 * 深绿渐变金边卡片 + 金色标题栏 + 自适应滚动内容 + makeStyledButton 按钮栏。
 */
fun Context.createQuemingDialog(
    title: String,
    contentView: View,
    positiveText: String? = null,
    positiveStyle: String = "gold",
    onPositive: ((Dialog) -> Unit)? = null,
    negativeText: String? = null,
    negativeStyle: String = "dark",
    onNegative: ((Dialog) -> Unit)? = null,
    cancelable: Boolean = true,
    autoDismissOnPositive: Boolean = true
): Dialog {
    val dialog = Dialog(this)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.setCancelable(cancelable)
    dialog.setCanceledOnTouchOutside(cancelable)

    val metrics = resources.displayMetrics
    val screenW = metrics.widthPixels
    val screenH = metrics.heightPixels
    val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val chromeH = dp(150) // 标题栏 + 按钮栏 + 上下留白预留
    val contentMaxH = minOf((screenH * if (isLandscape) 0.66f else 0.70f).toInt(), screenH - chromeH)
        .coerceAtLeast(dp(120))
    val windowWidth = if (isLandscape) {
        dp(440).coerceAtMost(screenW - dp(32))
    } else {
        (screenW * 0.90f).toInt().coerceAtMost(dp(480))
    }

    (contentView.parent as? ViewGroup)?.removeView(contentView)

    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = gradBg(0xFF0E2C22.toInt(), 0xFF071913.toInt(), 16, 0x99D4AF37.toInt(), 1)
        setPadding(dp(2), dp(2), dp(2), dp(2))
    }

    // 顶部国风标题栏：金色加粗标题 + 1px 淡金分割线
    card.addView(TextView(this).apply {
        text = title
        setTextColor(Palette.GOLD_LIGHT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(10))
    }, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ))
    card.addView(View(this).apply { setBackgroundColor(0x55D4AF37) },
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))

    // 中间内容：自适应高度 ScrollView；若调用方已传 ScrollView 则直接复用
    val contentSlot: View = if (contentView is ScrollView) {
        contentView
    } else {
        QuemingScrollContent(this).apply {
            addView(contentView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }
    card.addView(contentSlot, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ))

    // 底部统一按钮栏：金色主按钮 + 深色/翡翠次按钮
    val btnPositive = positiveText?.let {
        makeStyledButton(it, positiveStyle, 13f) {
            onPositive?.invoke(dialog)
            if (autoDismissOnPositive) dialog.dismiss()
        }
    }
    val btnNegative = negativeText?.let {
        makeStyledButton(it, negativeStyle, 13f) {
            onNegative?.invoke(dialog)
            dialog.dismiss()
        }
    }
    if (btnPositive != null || btnNegative != null) {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(12))
        }
        if (btnNegative != null && btnPositive != null) {
            bar.addView(btnNegative, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = dp(6) })
            bar.addView(btnPositive, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(6) })
        } else {
            bar.addView(btnPositive ?: btnNegative, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        card.addView(bar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    dialog.setContentView(card, FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT,
        FrameLayout.LayoutParams.WRAP_CONTENT,
        Gravity.CENTER
    ))
    dialog.show()

    // 竖屏约屏宽 90%，横屏最大 440dp 居中，避免横屏被拉成宽幕
    dialog.window?.apply {
        val lp = attributes
        lp.width = windowWidth
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT
        lp.gravity = Gravity.CENTER
        lp.dimAmount = 0.72f
        attributes = lp
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }
    if (contentView is ScrollView) {
        contentView.post {
            if (contentView.height > contentMaxH) {
                contentView.layoutParams.height = contentMaxH
                contentView.requestLayout()
            }
        }
    }
    // 轻量柔和入场：淡入 + 微缩放（150ms）
    card.alpha = 0f
    card.scaleX = 0.94f
    card.scaleY = 0.94f
    card.animate()
        .alpha(1f).scaleX(1f).scaleY(1f)
        .setDuration(150L)
        .setInterpolator(DecelerateInterpolator())
        .start()
    return dialog
}

/** 纯文案国风弹窗便捷入口，供规则速览、发现新版本、断点续局等直接调用。 */
fun Context.createQuemingMessageDialog(
    title: String,
    message: String,
    positiveText: String? = "知道了",
    positiveStyle: String = "gold",
    onPositive: ((Dialog) -> Unit)? = null,
    negativeText: String? = null,
    negativeStyle: String = "dark",
    onNegative: ((Dialog) -> Unit)? = null,
    cancelable: Boolean = true,
    autoDismissOnPositive: Boolean = true
): Dialog = createQuemingDialog(
    title = title,
    contentView = TextView(this).apply {
        text = message
        setTextColor(Palette.TEXT_MAIN)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setLineSpacing(dp(3).toFloat(), 1f)
        setPadding(dp(16), dp(14), dp(16), dp(14))
    },
    positiveText = positiveText,
    positiveStyle = positiveStyle,
    onPositive = onPositive,
    negativeText = negativeText,
    negativeStyle = negativeStyle,
    onNegative = onNegative,
    cancelable = cancelable,
    autoDismissOnPositive = autoDismissOnPositive
)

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
    GameModeInfo("pdk-classic", "extra", "经典跑得快", "极速竞技", "16张牌黑桃3先手，有牌必管，报单顶大，先出完手牌获胜", "底分 120", "3人局", "⚡"),
    GameModeInfo("zjh-classic", "extra", "欢乐炸金花", "心理博弈", "三张暗牌闷跟加注比胆识，豹子顺金一决高下", "底注 100", "3人局", "💎"),
    GameModeInfo("gd-classic", "extra", "经典掼蛋", "2v2组队", "两副牌108张，逢人配百搭、同花顺炸弹、进贡升级", "打2起 · 升级赛", "4人2v2", "🂡"),
    GameModeInfo("rogue-woodcut", "extra", "木刻牌局肉鸽", "无肝构筑", "6关印章倍率构筑，单局10分钟爽感，支持每日固定种子赛", "单机肉鸽", "1人闯关", "🎴")
)

/**
 * 纯 Kotlin 音效合成辅助：不依赖任何 android.* 类，可直接用于 JVM 单测。
 * 所有音效在 SoundFx.init 时一次性预合成 PCM16 单声道 WAV，避免播放期间新建线程与 AudioTrack。
 */
object AudioSynth {
    const val SAMPLE_RATE = 22050

    /** 生成标准 44 字节 RIFF/WAVE PCM16 单声道字节数组（小端序）。 */
    fun encodeWavPcm16Mono(pcm: ShortArray, sampleRate: Int): ByteArray {
        val dataSize = pcm.size * 2
        val out = ByteArray(44 + dataSize)
        fun putAscii(offset: Int, s: String) {
            for (i in s.indices) out[offset + i] = s[i].code.toByte()
        }
        fun putIntLe(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v ushr 8) and 0xFF).toByte()
            out[offset + 2] = ((v ushr 16) and 0xFF).toByte()
            out[offset + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        fun putShortLe(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v ushr 8) and 0xFF).toByte()
        }

        putAscii(0, "RIFF")
        putIntLe(4, 36 + dataSize)
        putAscii(8, "WAVE")
        putAscii(12, "fmt ")
        putIntLe(16, 16)               // PCM fmt chunk size
        putShortLe(20, 1)              // audioFormat = PCM
        putShortLe(22, 1)              // channels = mono
        putIntLe(24, sampleRate)
        putIntLe(28, sampleRate * 2)   // byteRate = sampleRate * channels * bytesPerSample
        putShortLe(32, 2)              // blockAlign
        putShortLe(34, 16)             // bitsPerSample
        putAscii(36, "data")
        putIntLe(40, dataSize)
        for (i in pcm.indices) {
            val v = pcm[i].toInt()
            out[44 + i * 2] = (v and 0xFF).toByte()
            out[44 + i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        return out
    }

    /** 将滑牌步数映射为单调递增、严格钳位在 [1.0f, 1.8f] 的 SoundPool 播放速率。 */
    fun slidePitchRate(step: Int): Float {
        val clamped = step.coerceIn(0, 8)
        return 1.0f + clamped * 0.10f
    }

    internal fun synthTone(
        freqStart: Double,
        freqEnd: Double,
        durationMs: Int,
        volume: Double = 0.25,
        sampleRate: Int = SAMPLE_RATE
    ): ShortArray {
        val count = (sampleRate.toDouble() * durationMs / 1000.0).toInt().coerceAtLeast(1)
        val pcm = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = freqStart + (freqEnd - freqStart) * t
            phase += 2.0 * PI * freq / sampleRate
            val env = exp(-4.5 * t)
            pcm[i] = (sin(phase) * env * volume * Short.MAX_VALUE).toInt().toShort()
        }
        return pcm
    }

    internal fun synthMelody(
        notes: DoubleArray,
        noteDurationMs: Int,
        gapMs: Int,
        volume: Double = 0.22,
        sampleRate: Int = SAMPLE_RATE
    ): ShortArray {
        val noteSamples = (sampleRate.toDouble() * noteDurationMs / 1000.0).toInt().coerceAtLeast(1)
        val gapSamples = (sampleRate.toDouble() * gapMs / 1000.0).toInt().coerceAtLeast(0)
        val total = notes.size * (noteSamples + gapSamples)
        val pcm = ShortArray(total)
        var cursor = 0
        for (freq in notes) {
            val seg = synthTone(freq, freq, noteDurationMs, volume, sampleRate)
            for (s in seg) {
                if (cursor < total) pcm[cursor++] = s
            }
            cursor += gapSamples
        }
        return pcm.copyOfRange(0, cursor.coerceAtMost(total))
    }
}

/**
 * 基于 SoundPool 的零线程抖动音效：init 时预加载全部 WAV，播放时直接 soundPool.play。
 * 未调用 init() 或样本尚未加载完成时静默安全跳过。
 */
object SoundFx {
    @Volatile var muted: Boolean = false
    private const val MAX_STREAMS = 6
    private const val SOUND_COUNT = 6

    @Volatile private var initialized = false
    @Volatile private var soundsReady = false
    @Volatile private var cardId = 0
    @Volatile private var tileId = 0
    @Volatile private var chipId = 0
    @Volatile private var bombId = 0
    @Volatile private var winId = 0
    @Volatile private var loseId = 0
    private var soundPool: SoundPool? = null
    private val pendingWavFiles = HashMap<Int, File>()
    private val loadedCount = AtomicInteger(0)

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val pool = try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            SoundPool.Builder()
                .setMaxStreams(MAX_STREAMS)
                .setAudioAttributes(attrs)
                .build()
        } catch (_: Exception) {
            return
        }
        soundPool = pool
        initialized = true
        soundsReady = false
        loadedCount.set(0)
        pendingWavFiles.clear()
        pool.setOnLoadCompleteListener { _, soundId, status ->
            synchronized(this) {
                val f = pendingWavFiles.remove(soundId)
                if (f != null) {
                    try { f.delete() } catch (_: Exception) {}
                }
                if (status == 0 && loadedCount.incrementAndGet() >= SOUND_COUNT) {
                    soundsReady = true
                }
            }
        }
        try {
            loadSound(pool, context, "card", AudioSynth.synthTone(560.0, 260.0, 55, 0.22)) { cardId = it }
            loadSound(pool, context, "tile", AudioSynth.synthTone(1180.0, 520.0, 48, 0.26)) { tileId = it }
            loadSound(pool, context, "chip", AudioSynth.synthTone(1700.0, 2150.0, 70, 0.18)) { chipId = it }
            loadSound(pool, context, "bomb", AudioSynth.synthTone(210.0, 48.0, 320, 0.35)) { bombId = it }
            loadSound(
                pool, context, "win",
                AudioSynth.synthMelody(doubleArrayOf(523.0, 659.0, 784.0, 1046.0), 140, 45, 0.22)
            ) { winId = it }
            loadSound(
                pool, context, "lose",
                AudioSynth.synthMelody(doubleArrayOf(392.0, 349.0, 311.0, 261.0), 150, 45, 0.20)
            ) { loseId = it }
        } catch (_: Exception) {
            // 预加载失败时静默降级为无音效，绝不影响牌局
        }
    }

    private fun loadSound(pool: SoundPool, context: Context, key: String, pcm: ShortArray, assign: (Int) -> Unit) {
        val wav = File(context.cacheDir, "queming_fx_$key.wav")
        FileOutputStream(wav).use { it.write(AudioSynth.encodeWavPcm16Mono(pcm, AudioSynth.SAMPLE_RATE)) }
        val id = pool.load(wav.absolutePath, 1)
        if (id > 0) pendingWavFiles[id] = wav
        assign(id)
    }

    @Synchronized
    fun release() {
        try { soundPool?.release() } catch (_: Exception) {}
        soundPool = null
        pendingWavFiles.clear()
        loadedCount.set(0)
        cardId = 0
        tileId = 0
        chipId = 0
        bombId = 0
        winId = 0
        loseId = 0
        soundsReady = false
        initialized = false
    }

    private fun playId(id: Int, rate: Float = 1.0f) {
        if (muted || !soundsReady || id <= 0) return
        try {
            soundPool?.play(id, 1.0f, 1.0f, 0, 0, rate)
        } catch (_: Exception) {}
    }

    fun card() = playId(cardId)
    fun tile() = playId(tileId)
    fun chip() = playId(chipId)
    fun bomb() = playId(bombId)
    fun win() = playId(winId)
    fun lose() = playId(loseId)

    /** 滑牌升调音阶：随滑选距离升高播放速率，驱动同一张 card 样本。 */
    fun slideStep(step: Int) = playId(cardId, AudioSynth.slidePitchRate(step))
}
