package com.ncxiaofeng.queming

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.SoundPool
import android.speech.tts.TextToSpeech
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

data class QuickPhrase(val text: String, val clipKey: String?, val aiReply: String)

object QuickChatCatalog {
    val PHRASES = listOf(
        QuickPhrase("快点吧，我等到花儿都谢了！", "v_q1", "别催别催，正在算炸弹呢！"),
        QuickPhrase("你的牌打得也太好了！", "v_q2", "过奖过奖，承让啦！"),
        QuickPhrase("不要走，决战到天亮！", "v_q3", "奉陪到底，谁怕谁！"),
        QuickPhrase("和你合作真是太愉快了！", "v_q4", "默契满分，下把继续！"),
        QuickPhrase("各位，真不好意思，我得离开一会儿。", null, "没事，先开托管顶一会儿！"),
        QuickPhrase("别吵了，专心玩游戏吧！", null, "好嘞，看牌看牌！"),
        QuickPhrase("你是妹妹还是哥哥？", null, "牌桌无男女，赢牌靠手气！"),
        QuickPhrase("再来一局，决一胜负！", null, "来就来，底分翻倍！")
    )
}

/**
 * Hybrid Voice Engine:
 * - Zero-latency studio-quality OGG voice pack via SoundPool (assets/voice OGG clips)
 * - Automatic Android TextToSpeech fallback for specific card ranks & custom chat
 */
object VoiceEngine {
    private var soundPool: SoundPool? = null
    private val clipIds = HashMap<String, Int>()
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false

    private val CLIP_KEYS = listOf(
        "v_bomb", "v_rocket", "v_straight", "v_pass", "v_landlord",
        "v_hu", "v_q1", "v_q2", "v_q3", "v_q4", "v_last1", "v_last2",
        "v_plane", "v_pong"
    )

    fun init(ctx: Context) {
        if (soundPool == null) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val sp = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build()
            soundPool = sp
            for (k in CLIP_KEYS) {
                try {
                    val afd = ctx.assets.openFd("voice/$k.ogg")
                    clipIds[k] = sp.load(afd, 1)
                    afd.close()
                } catch (_: Exception) {}
            }
        }
        if (tts == null) {
            try {
                tts = TextToSpeech(ctx.applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        val res = tts?.setLanguage(Locale.SIMPLIFIED_CHINESE)
                        ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                    }
                }
            } catch (_: Exception) {}
        }
    }

    fun release() {
        try { soundPool?.release() } catch (_: Exception) {}
        soundPool = null
        clipIds.clear()
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        tts = null
        ttsReady = false
    }

    fun playClip(key: String, rate: Float = 1.0f): Boolean {
        if (SoundFx.muted) return true
        val id = clipIds[key] ?: return false
        val sp = soundPool ?: return false
        return sp.play(id, 1f, 1f, 1, 0, rate.coerceIn(0.88f, 1.12f)) != 0
    }

    fun speakTts(text: String, seat: Int = 0) {
        if (SoundFx.muted || !ttsReady) return
        try {
            val pitch = when (seat) {
                1 -> 1.12f
                2 -> 0.90f
                else -> 1.0f
            }
            tts?.setPitch(pitch)
            tts?.setSpeechRate(1.12f)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "qm_${System.currentTimeMillis()}")
        } catch (_: Exception) {}
    }

    private fun seatRate(seat: Int): Float = when (seat) {
        1 -> 1.06f
        2 -> 0.94f
        else -> 1.0f
    }

    fun playPass(seat: Int = 0) {
        if (!playClip("v_pass", seatRate(seat))) speakTts("不要", seat)
    }

    fun playLandlord(seat: Int = 0) {
        if (!playClip("v_landlord", seatRate(seat))) speakTts("抢地主！", seat)
    }

    fun playLowCard(remaining: Int, seat: Int = 0) {
        if (remaining == 1) {
            if (!playClip("v_last1", seatRate(seat))) speakTts("我只剩一张牌了！", seat)
        } else if (remaining == 2) {
            if (!playClip("v_last2", seatRate(seat))) speakTts("我只剩两张牌了！", seat)
        }
    }

    fun playHu(seat: Int = 0) {
        if (!playClip("v_hu", seatRate(seat))) speakTts("胡啦！", seat)
    }

    fun playPong(seat: Int = 0) {
        if (!playClip("v_pong", seatRate(seat))) speakTts("碰！", seat)
    }

    fun playQuickPhrase(phrase: QuickPhrase, seat: Int = 0) {
        if (phrase.clipKey != null && playClip(phrase.clipKey, seatRate(seat))) return
        speakTts(phrase.text, seat)
    }

    fun speakCombo(combo: CardCombo, cards: List<PlayingCard>, seat: Int = 0) {
        if (SoundFx.muted) return
        val r = seatRate(seat)
        when (combo.type) {
            "rocket" -> if (!playClip("v_rocket", r)) speakTts("王炸！", seat)
            "bomb" -> if (!playClip("v_bomb", r)) speakTts("炸弹！", seat)
            "straight" -> if (!playClip("v_straight", r)) speakTts("顺子！", seat)
            "plane", "plane1" -> if (!playClip("v_plane", r)) speakTts("飞机！", seat)
            "pairStraight" -> speakTts("连对！", seat)
            "single" -> {
                val lbl = spokenRank(cards.firstOrNull()?.rank ?: combo.main.toInt())
                speakTts(lbl, seat)
            }
            "pair" -> {
                val lbl = spokenRank(combo.main.toInt())
                speakTts("对$lbl", seat)
            }
            "triple" -> speakTts("三个${spokenRank(combo.main.toInt())}", seat)
            "triple1" -> speakTts("三带一", seat)
            "triple2" -> speakTts("三带二", seat)
            "four2" -> speakTts("四带二", seat)
        }
    }

    private fun spokenRank(rank: Int): String = when (rank) {
        11 -> "勾"
        12 -> "圈"
        13 -> "凯"
        14 -> "尖"
        15 -> "二"
        16 -> "小王"
        17 -> "大王"
        else -> rank.toString()
    }
}

/**
 * Reusable In-Game Quick Voice & Custom Chat Dialog (Tencent Happy Dou Dizhu style).
 */
fun Context.showQuickChatDialog(
    onSendPhrase: (QuickPhrase) -> Unit,
    onSendCustom: (String) -> Unit
) {
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setBackgroundColor(0xFF0A221A.toInt())
    }

    root.addView(TextView(this).apply {
        text = "💬 局内快捷语音 & 聊天"
        setTextColor(Palette.GOLD_LIGHT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTypeface(null, Typeface.BOLD)
        setPadding(0, 0, 0, dp(8))
    })

    lateinit var dlg: AlertDialog

    val scroll = ScrollView(this)
    val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    scroll.addView(listBox)

    QuickChatCatalog.PHRASES.forEach { p ->
        val tag = if (p.clipKey != null) "🎙️ " else "💬 "
        val item = TextView(this).apply {
            text = "$tag${p.text}"
            setTextColor(Palette.TEXT_MAIN)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(dp(11), dp(8), dp(11), dp(8))
            background = roundBg(0x66062E22, 9, 0x44D4AF37, 1)
            setOnClickListener {
                dlg.dismiss()
                onSendPhrase(p)
            }
        }
        listBox.addView(item, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(5)
        })
    }
    root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(185)))

    val inputRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(8), 0, 0)
    }
    val et = EditText(this).apply {
        hint = "输入自定义牌桌消息..."
        setHintTextColor(0x88B5D6C9.toInt())
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        isSingleLine = true
        setPadding(dp(10), dp(7), dp(10), dp(7))
        background = roundBg(0x77000000, 9, 0x55D4AF37, 1)
    }
    val btnSend = makeStyledButton("发送", "gold", 12f) {
        val msg = et.text.toString().trim().take(24)
        if (msg.isNotEmpty()) {
            dlg.dismiss()
            onSendCustom(msg)
        }
    }
    inputRow.addView(et, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
    inputRow.addView(btnSend)
    root.addView(inputRow)

    dlg = AlertDialog.Builder(this)
        .setView(root)
        .setNegativeButton("关闭", null)
        .create()
    dlg.show()
}
