package com.ncxiaofeng.queming

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Persistent Career Statistics & Bankruptcy Relief Store (战绩簿 & 破产低保).
 */
object StatsStore {
    private const val PREF = "queming_stats_v3"

    fun recordGame(
        ctx: Context,
        modeId: String,
        won: Boolean,
        mult: Int = 1,
        wasSpring: Boolean = false,
        wasHu: Boolean = false,
        bombsPlayed: Int = 0
    ) {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val total = sp.getInt("total_games", 0) + 1
        val wins = sp.getInt("total_wins", 0) + if (won) 1 else 0
        val streak = if (won) sp.getInt("cur_streak", 0) + 1 else 0
        val bestStreak = maxOf(sp.getInt("best_streak", 0), streak)
        val maxMult = maxOf(sp.getInt("max_mult", 1), mult)
        val springs = sp.getInt("total_springs", 0) + if (wasSpring) 1 else 0
        val hus = sp.getInt("total_hus", 0) + if (wasHu) 1 else 0
        val bombs = sp.getInt("total_bombs", 0) + bombsPlayed

        val mGames = sp.getInt("m_${modeId}_g", 0) + 1
        val mWins = sp.getInt("m_${modeId}_w", 0) + if (won) 1 else 0

        sp.edit()
            .putInt("total_games", total)
            .putInt("total_wins", wins)
            .putInt("cur_streak", streak)
            .putInt("best_streak", bestStreak)
            .putInt("max_mult", maxMult)
            .putInt("total_springs", springs)
            .putInt("total_hus", hus)
            .putInt("total_bombs", bombs)
            .putInt("m_${modeId}_g", mGames)
            .putInt("m_${modeId}_w", mWins)
            .apply()
    }

    /**
     * Grants 3,000 relief coins when user drops below 500 coins (up to 3 times per day).
     * Returns granted amount (3000) or 0 if not eligible / daily cap reached.
     */
    fun tryClaimBankruptcyRelief(ctx: Context, currentCoins: Int): Int {
        if (currentCoins >= 500) return 0
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val lastDay = sp.getString("relief_day", "")
        val used = if (lastDay == today) sp.getInt("relief_count", 0) else 0
        if (used >= 3) return 0
        sp.edit()
            .putString("relief_day", today)
            .putInt("relief_count", used + 1)
            .apply()
        return 3000
    }

    fun getReliefRemainingToday(ctx: Context): Int {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val used = if (sp.getString("relief_day", "") == today) sp.getInt("relief_count", 0) else 0
        return (3 - used).coerceAtLeast(0)
    }

    fun showStatsDialog(ctx: Context, nickname: String, coins: Int) {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val total = sp.getInt("total_games", 0)
        val wins = sp.getInt("total_wins", 0)
        val rate = if (total > 0) (wins * 100 / total) else 0
        val bestStreak = sp.getInt("best_streak", 0)
        val maxMult = sp.getInt("max_mult", 1)
        val springs = sp.getInt("total_springs", 0)
        val hus = sp.getInt("total_hus", 0)
        val bombs = sp.getInt("total_bombs", 0)

        val scroll = ScrollView(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(16), ctx.dp(14), ctx.dp(16), ctx.dp(14))
            setBackgroundColor(0xFF0A221A.toInt())
        }
        scroll.addView(root)

        root.addView(TextView(ctx).apply {
            text = "🏆 雀鸣战绩簿 · $nickname"
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, ctx.dp(10))
        })

        // KPI Row 1
        fun makeKpiRow(items: List<Pair<String, String>>): LinearLayout {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEachIndexed { idx, (label, value) ->
                val cell = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(ctx.dp(6), ctx.dp(8), ctx.dp(6), ctx.dp(8))
                    background = ctx.roundBg(0x66062E22, 10, 0x55D4AF37, 1)
                }
                cell.addView(TextView(ctx).apply {
                    text = value
                    setTextColor(Palette.GOLD_LIGHT)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTypeface(null, Typeface.BOLD)
                })
                cell.addView(TextView(ctx).apply {
                    text = label
                    setTextColor(Palette.TEXT_SUB)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                })
                row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) leftMargin = ctx.dp(6)
                })
            }
            return row
        }

        root.addView(makeKpiRow(listOf(
            "总场次" to "$total 局",
            "胜率" to "$rate%",
            "最高连胜" to "$bestStreak 连胜",
            "当前金豆" to "%,d".format(coins)
        )), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = ctx.dp(8) })

        root.addView(makeKpiRow(listOf(
            "最大倍率" to "×$maxMult",
            "春天/反春" to "$springs 次",
            "麻将胡牌" to "$hus 次",
            "打出炸弹" to "$bombs 次"
        )), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = ctx.dp(12) })

        root.addView(TextView(ctx).apply {
            text = "各玩法明细"
            setTextColor(Palette.TEXT_SUB)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(0, 0, 0, ctx.dp(6))
        })

        GAME_CATALOG.forEach { m ->
            val g = sp.getInt("m_${m.id}_g", 0)
            val w = sp.getInt("m_${m.id}_w", 0)
            val r = if (g > 0) "${w * 100 / g}%" else "--"
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ctx.dp(10), ctx.dp(6), ctx.dp(10), ctx.dp(6))
                background = ctx.roundBg(0x44000000, 8, 0x33D4AF37, 1)
            }
            row.addView(TextView(ctx).apply {
                text = "${m.emblem} ${m.title}"
                setTextColor(Palette.TEXT_MAIN)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(ctx).apply {
                text = "${w}胜/${g}局  ($r)"
                setTextColor(Palette.GOLD_LIGHT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            })
            root.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = ctx.dp(4) })
        }

        val leftRelief = getReliefRemainingToday(ctx)
        root.addView(TextView(ctx).apply {
            text = "💡 破产保护：金豆低于 500 时自动发放 3,000 救济金（今日剩余 $leftRelief/3 次）"
            setTextColor(0xFF86EFAC.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(0, ctx.dp(8), 0, 0)
        })

        AlertDialog.Builder(ctx)
            .setView(scroll)
            .setPositiveButton("确定", null)
            .show()
    }
}

/**
 * Haptic Feedback + Particle / Comet / Fireworks Overlay View for Big Plays!
 */
object TableFx {
    @Suppress("DEPRECATION")
    fun vibrate(ctx: Context, heavy: Boolean) {
        try {
            val dur = if (heavy) 85L else 35L
            val amp = if (heavy) 210 else 110
            if (Build.VERSION.SDK_INT >= 31) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(dur, amp))
            } else {
                val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
                if (Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createOneShot(dur, amp))
                } else {
                    v.vibrate(dur)
                }
            }
        } catch (_: Exception) {}
    }
}

class BurstFxView(context: Context) : View(context) {
    private data class Particle(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        var size: Float, var color: Int,
        var alpha: Float = 1f, var decay: Float = 0.025f
    )

    private val particles = mutableListOf<Particle>()
    private var ringProgress = -1f
    private var ringColor = 0xFFFACC15.toInt()
    private var streakProgress = -1f
    private var streakLabel = ""
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFEF08A.toInt()
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
        setShadowLayer(12f, 0f, 3f, 0xCC000000.toInt())
    }
    private var running = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            var active = false
            val it = particles.iterator()
            while (it.hasNext()) {
                val p = it.next()
                p.x += p.vx
                p.y += p.vy
                p.vy += 0.28f
                p.alpha -= p.decay
                if (p.alpha <= 0f) it.remove() else active = true
            }
            if (ringProgress >= 0f) {
                ringProgress += 0.055f
                if (ringProgress > 1f) ringProgress = -1f else active = true
            }
            if (streakProgress >= 0f) {
                streakProgress += 0.048f
                if (streakProgress > 1.25f) streakProgress = -1f else active = true
            }
            invalidate()
            if (active) postDelayed(this, 16L) else running = false
        }
    }

    init {
        isClickable = false
        isFocusable = false
    }

    private fun startLoop() {
        if (!running) {
            running = true
            post(tickRunnable)
        }
    }

    fun clearAll() {
        removeCallbacks(tickRunnable)
        particles.clear()
        ringProgress = -1f
        streakProgress = -1f
        running = false
        invalidate()
    }

    fun playBombExplosion() {
        val cx = width / 2f
        val cy = height * 0.44f
        if (cx <= 0f || cy <= 0f) return
        val colors = intArrayOf(0xFFEF4444.toInt(), 0xFFF97316.toInt(), 0xFFFACC15.toInt(), 0xFFFEF08A.toInt())
        repeat(42) {
            val ang = Random.nextDouble(0.0, Math.PI * 2)
            val spd = Random.nextDouble(4.0, 15.0)
            particles.add(Particle(
                cx, cy,
                (cos(ang) * spd).toFloat(),
                (sin(ang) * spd - 2.0).toFloat(),
                Random.nextDouble(5.0, 14.0).toFloat(),
                colors[Random.nextInt(colors.size)],
                1f,
                Random.nextDouble(0.022, 0.042).toFloat()
            ))
        }
        ringProgress = 0f
        ringColor = 0xFFF97316.toInt()
        startLoop()
    }

    fun playStraightStreak(label: String) {
        if (width <= 0 || height <= 0) return
        streakProgress = 0f
        streakLabel = label
        val colors = intArrayOf(0xFFFACC15.toInt(), 0xFF34D399.toInt(), 0xFFFEF08A.toInt())
        repeat(24) {
            particles.add(Particle(
                Random.nextFloat() * width,
                height * 0.40f + Random.nextFloat() * height * 0.14f,
                Random.nextDouble(3.0, 8.0).toFloat(),
                Random.nextDouble(-2.5, 1.5).toFloat(),
                Random.nextDouble(4.0, 9.0).toFloat(),
                colors[Random.nextInt(colors.size)],
                1f,
                0.032f
            ))
        }
        startLoop()
    }

    fun playSpringCelebration(label: String) {
        if (width <= 0 || height <= 0) return
        streakProgress = 0f
        streakLabel = label
        val colors = intArrayOf(0xFFF472B6.toInt(), 0xFFFACC15.toInt(), 0xFF34D399.toInt(), 0xFFFEF08A.toInt(), 0xFFFB7185.toInt())
        repeat(56) {
            particles.add(Particle(
                Random.nextFloat() * width,
                Random.nextFloat() * height * 0.35f,
                Random.nextDouble(-3.5, 3.5).toFloat(),
                Random.nextDouble(1.0, 6.0).toFloat(),
                Random.nextDouble(6.0, 13.0).toFloat(),
                colors[Random.nextInt(colors.size)],
                1f,
                0.018f
            ))
        }
        ringProgress = 0f
        ringColor = 0xFFFACC15.toInt()
        startLoop()
    }

    fun playHuFireworks() {
        val cx = width / 2f
        val cy = height * 0.42f
        if (cx <= 0f || cy <= 0f) return
        val colors = intArrayOf(0xFFFACC15.toInt(), 0xFFFEF08A.toInt(), 0xFF34D399.toInt(), 0xFFEF4444.toInt(), 0xFF38BDF8.toInt())
        repeat(54) {
            val ang = Random.nextDouble(0.0, Math.PI * 2)
            val spd = Random.nextDouble(3.5, 14.0)
            particles.add(Particle(
                cx, cy,
                (cos(ang) * spd).toFloat(),
                (sin(ang) * spd - 2.5).toFloat(),
                Random.nextDouble(5.0, 12.0).toFloat(),
                colors[Random.nextInt(colors.size)],
                1f,
                Random.nextDouble(0.018, 0.034).toFloat()
            ))
        }
        ringProgress = 0f
        ringColor = 0xFFFACC15.toInt()
        startLoop()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (ringProgress in 0f..1f) {
            val cx = width / 2f
            val cy = height * 0.44f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (1f - ringProgress) * 14f + 2f
            paint.color = ringColor
            paint.alpha = ((1f - ringProgress) * 210).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, ringProgress * minOf(width, height) * 0.55f, paint)
        }
        if (streakProgress in 0f..1.25f) {
            val cy = height * 0.44f
            val xHead = streakProgress * width * 1.1f
            val tailLen = width * 0.42f
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                xHead - tailLen, cy, xHead, cy,
                intArrayOf(0x00FACC15, 0xBBFACC15.toInt(), 0xEEFEF08A.toInt()),
                null, Shader.TileMode.CLAMP
            )
            val bandH = context.dp(34).toFloat()
            canvas.drawRect(xHead - tailLen, cy - bandH / 2f, xHead, cy + bandH / 2f, paint)
            paint.shader = null
            if (streakLabel.isNotEmpty()) {
                textPaint.textSize = context.dp(22).toFloat()
                textPaint.alpha = (if (streakProgress < 0.85f) 255 else ((1.25f - streakProgress) / 0.4f * 255).toInt()).coerceIn(0, 255)
                canvas.drawText(streakLabel, width / 2f, cy + context.dp(8).toFloat(), textPaint)
            }
        }
        paint.style = Paint.Style.FILL
        paint.shader = null
        particles.forEach { p ->
            paint.color = p.color
            paint.alpha = (p.alpha * 255).toInt().coerceIn(0, 255)
            canvas.drawCircle(p.x, p.y, p.size, paint)
        }
    }
}
