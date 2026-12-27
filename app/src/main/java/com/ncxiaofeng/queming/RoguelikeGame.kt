package com.ncxiaofeng.queming

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.min

/**
 * 8 张手牌横排点击 / 滑动选牌视图（最多选 5 张）。
 * 复用 PlayingCardView 木刻国风牌面，滑选升调音效与触感与其他牌桌一致。
 */
class RogueHandView(
    context: Context,
    private val onSelectionChanged: (Set<Int>) -> Unit,
    private val onLimitReached: () -> Unit = {}
) : FrameLayout(context) {

    private data class Slot(
        val card: RogueCard,
        val left: Float,
        val top: Float,
        val w: Float,
        val h: Float
    )

    private var cards: List<RogueCard> = emptyList()
    private var selectedIds: Set<Int> = emptySet()
    private var slots: List<Slot> = emptyList()
    private val cardCells = mutableListOf<FrameLayout>()
    private var lastW = -1
    private var lastH = -1

    private var dragStart = -1
    private var dragCur = -1
    private var dragSelect = true
    private var limitNotified = false

    init {
        isClickable = true
        isFocusable = true
        clipChildren = false
        clipToPadding = false
    }

    fun setHand(list: List<RogueCard>, selected: Set<Int>) {
        cards = list
        selectedIds = selected
        rebuild()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && (w != lastW || h != lastH) && cards.isNotEmpty()) {
            post { rebuild() }
        }
    }

    private fun rebuild() {
        removeAllViews()
        slots = emptyList()
        cardCells.clear()
        val n = cards.size
        if (n == 0) return
        lastW = width
        lastH = height
        val containerW = if (width > 0) width else resources.displayMetrics.widthPixels - context.dp(16)
        val availW = (containerW - context.dp(8)).coerceAtLeast(context.dp(180))
        val cardW = min(context.dp(62), (availW.toFloat() / (n + 0.35f)).toInt())
            .coerceAtLeast(context.dp(28))
        val step = ((availW - cardW).toFloat() / maxOf(1, n - 1)).coerceAtMost(cardW * 0.92f)
        val totalW = cardW + step * (n - 1)
        val startX = (containerW - totalW) / 2f
        val availH = if (height > 0) height - context.dp(8) else context.dp(96)
        val cardH = min((cardW * 1.42f).toInt(), availH).coerceAtLeast(context.dp(38))
        val top = ((if (height > 0) height else availH) - cardH) / 2f

        cards.forEachIndexed { idx, c ->
            val left = startX + idx * step
            val isSel = c.id in selectedIds
            val cell = FrameLayout(context).apply {
                isClickable = false
                isFocusable = false
                clipChildren = false
                clipToPadding = false
                elevation = (idx + 1).toFloat()
                translationY = if (isSel) -context.dp(10).toFloat() else 0f
                alpha = if (isSel) 1f else 0.96f
            }
            val visual = PlayingCard(
                id = c.id,
                rank = if (c.rank == 2) 15 else c.rank,
                suit = c.suit,
                isRed = c.isRed
            )
            cell.addView(
                PlayingCardView(context, visual, isSelected = isSel, faceDown = false, compact = false),
                FrameLayout.LayoutParams(cardW, cardH)
            )
            addView(cell, FrameLayout.LayoutParams(cardW, cardH).apply {
                leftMargin = left.toInt()
                topMargin = top.toInt()
            })
            slots = slots + Slot(c, left, top, cardW.toFloat(), cardH.toFloat())
            cardCells.add(cell)
        }
    }

    private fun hitSlot(x: Float, y: Float): Int {
        for (i in slots.lastIndex downTo 0) {
            val s = slots[i]
            if (x in s.left..(s.left + s.w) && y in s.top - context.dp(12)..(s.top + s.h)) return i
        }
        return -1
    }

    private fun updateDragHighlight() {
        val lo = minOf(dragStart, dragCur)
        val hi = maxOf(dragStart, dragCur)
        cardCells.forEachIndexed { idx, cell ->
            val inDrag = dragStart >= 0 && idx in lo..hi
            val effective = if (inDrag) dragSelect else (slots.getOrNull(idx)?.card?.id in selectedIds)
            cell.translationY = if (effective) -context.dp(10).toFloat() else 0f
            cell.alpha = if (inDrag) 0.88f else 1f
        }
    }

    private fun currentDragSelection(lo: Int, hi: Int): Set<Int> {
        val result = selectedIds.toMutableSet()
        val range = (lo..hi).map { slots[it].card.id }
        if (dragSelect) {
            for (id in range) {
                if (id !in result) {
                    if (result.size >= ROGUE_MAX_SELECT) {
                        if (!limitNotified) {
                            limitNotified = true
                            onLimitReached()
                        }
                        break
                    }
                    result.add(id)
                }
            }
        } else {
            result.removeAll(range.toSet())
        }
        return result
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (slots.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val idx = hitSlot(event.x, event.y)
                if (idx >= 0) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    dragStart = idx
                    dragCur = idx
                    dragSelect = slots[idx].card.id !in selectedIds
                    limitNotified = false
                    SoundFx.slideStep(1)
                    updateDragHighlight()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragStart >= 0) {
                    val idx = hitSlot(event.x, event.y)
                    if (idx >= 0 && idx != dragCur) {
                        dragCur = idx
                        SoundFx.slideStep(abs(idx - dragStart) + 1)
                        updateDragHighlight()
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragStart >= 0) {
                    val lo = minOf(dragStart, dragCur)
                    val hi = maxOf(dragStart, dragCur)
                    val next = if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        selectedIds
                    } else {
                        currentDragSelection(lo, hi)
                    }
                    dragStart = -1
                    dragCur = -1
                    limitNotified = false
                    SoundFx.card()
                    onSelectionChanged(next)
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }
}

/**
 * 横屏沉浸「木刻国风牌局肉鸽」牌桌：6 关目标分 + 印章三选一构筑 + 实时得分预览 +
 * 每日固定种子赛 / 随机新局。全出血绿绒铺满挖孔，仅内容层避让安全区。
 */
class RoguelikeTableView(
    context: Context,
    private val onBackLobby: () -> Unit = {},
    private val onToast: (String) -> Unit = {},
    private val onGameOver: (won: Boolean, desc: String, delta: Int) -> Unit = { _, _, _ -> }
) : FrameLayout(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var run: RogueRun = createRun(dailySeedOfToday())
    private var selectedIds: Set<Int> = emptySet()
    private var sortMode = 0 // 0=按点数，1=按花色
    private var rewardDialog: Dialog? = null
    private var rewardRunnable: Runnable? = null

    private val innerContainer = FrameLayout(context)
    private val floatLayer = FrameLayout(context)
    private val burstFx = BurstFxView(context)
    private val sealRow = LinearLayout(context)
    private lateinit var handView: RogueHandView
    private lateinit var tvStageTitle: TextView
    private lateinit var tvScore: TextView
    private lateinit var tvStageStatus: TextView
    private lateinit var tvPreview: TextView
    private lateinit var tvSealTriggers: TextView
    private lateinit var tvSeedInfo: TextView
    private lateinit var btnPlay: TextView
    private lateinit var btnDiscard: TextView
    private lateinit var btnClear: TextView
    private lateinit var btnMute: TextView

    /** 横屏挖孔安全区：绿绒背景全出血铺满物理屏，仅内部内容安全避让。 */
    fun setSafeAreaInsets(left: Int, right: Int) {
        setPadding(0, 0, 0, 0)
        innerContainer.setPadding(left.coerceAtLeast(0), 0, right.coerceAtLeast(0), 0)
    }

    /** 离桌时清理奖励弹窗与延迟任务，防止返回大厅后弹窗滞留。 */
    fun stopTimers() {
        rewardRunnable?.let { handler.removeCallbacks(it) }
        rewardRunnable = null
        try { rewardDialog?.dismiss() } catch (_: Exception) {}
        rewardDialog = null
        burstFx.clearAll()
        floatLayer.removeAllViews()
    }

    /** 头像/昵称更新统一入口（本玩法为单机无铭牌，保持接口与其他牌桌一致）。 */
    fun refreshProfile() {}

    fun startGame(modeId: String = "rogue-woodcut") {
        postDelayed({ GameTutorialUi.showFirstTimeTutorialIfNeeded(context, "rogue-woodcut") }, 260L)
        if (modeId == "rogue-daily") startDailyRun() else startRandomRun()
    }

    fun startDailyRun() {
        val seed = dailySeedOfToday()
        startWithSeed(seed, "📅 今日固定种子已开启：${todayLabel()}")
    }

    fun startRandomRun() {
        val seed = kotlin.random.Random.nextLong()
        startWithSeed(seed, "🎲 随机新局已开始 · 种子 $seed")
    }

    private fun startWithSeed(seed: Long, toast: String) {
        stopTimers()
        run = createRun(seed)
        selectedIds = emptySet()
        SoundFx.chip()
        onToast(toast)
        refreshAll()
    }

    private fun dailySeedOfToday(): Long {
        val cal = Calendar.getInstance()
        return dailySeed(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    private fun todayLabel(): String {
        val cal = Calendar.getInstance()
        return "%04d-%02d-%02d".format(
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    init {
        setPadding(0, 0, 0, 0)
        background = context.gradBg(0xFF145944.toInt(), 0xFF0A3226.toInt(), 0, 0x44D4AF37, 0)
        clipChildren = false
        clipToPadding = false
        addView(innerContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        innerContainer.addView(content, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        fun compactBtn(label: String, style: String, sp: Float, onClick: () -> Unit): TextView =
            context.makeStyledButton(label, style, sp, onClick).apply {
                setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
                includeFontPadding = false
                minHeight = 0
                minimumHeight = 0
            }

        // 1. 顶部精简栏：[🏠] [🔊] [❓] [🎴 木刻肉鸽 · 第 X/6 关] [当前分 / 目标分] --- [📅 每日种子] [🎲 随机新局]
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(8), context.dp(5), context.dp(8), context.dp(2))
        }
        topBar.addView(compactBtn("🏠", "dark", 11f) { onBackLobby() })
        btnMute = TextView(context).apply {
            text = if (SoundFx.muted) "🔇" else "🔊"
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            includeFontPadding = false
            setPadding(context.dp(7), context.dp(4), context.dp(7), context.dp(4))
            background = context.roundBg(0x66000000, 10, 0x55D4AF37, 1)
            setOnClickListener {
                SoundFx.muted = !SoundFx.muted
                text = if (SoundFx.muted) "🔇" else "🔊"
            }
        }
        topBar.addView(btnMute, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        topBar.addView(compactBtn("❓", "dark", 11f) {
            GameTutorialUi.showModeTutorial(context, "rogue-woodcut")
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        tvStageTitle = TextView(context).apply {
            setTextColor(Palette.TEXT_DARK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(8), context.dp(3), context.dp(8), context.dp(3))
            background = context.gradBg(0xFFF3D277.toInt(), 0xFFB8861B.toInt(), 99, 0xAAFFF2C6.toInt(), 1)
        }
        topBar.addView(tvStageTitle, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(5) })
        tvScore = TextView(context).apply {
            setTextColor(0xFFFDE047.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(8), context.dp(3), context.dp(8), context.dp(3))
            background = context.roundBg(0x33D4AF37, 99, 0x55D4AF37, 1)
        }
        topBar.addView(tvScore, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        topBar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        topBar.addView(compactBtn("📅 每日种子", "jade", 9.5f) { startDailyRun() })
        topBar.addView(compactBtn("🎲 随机新局", "dark", 9.5f) { startRandomRun() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        content.addView(topBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // 2. 木刻印章展示条（点击 Toast 查看词条效果）
        val sealBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(8), context.dp(2), context.dp(8), context.dp(2))
        }
        sealBar.addView(TextView(context).apply {
            text = "🖌️ 印章"
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            setPadding(0, 0, context.dp(6), 0)
        })
        sealRow.orientation = LinearLayout.HORIZONTAL
        sealRow.gravity = Gravity.CENTER_VERTICAL
        sealBar.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(sealRow)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        content.addView(sealBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // 3. 中央实时得分预览卡 + 金光飘字层
        val arena = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }
        burstFx.isClickable = false
        arena.addView(burstFx, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        val centerBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(16), context.dp(9), context.dp(16), context.dp(9))
            background = context.gradBg(0xEE10382B.toInt(), 0xEE071D16.toInt(), 14, 0x88D4AF37.toInt(), 1)
        }
        tvStageStatus = TextView(context).apply {
            setTextColor(0xFFFDE047.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
        }
        centerBox.addView(tvStageStatus)
        tvPreview = TextView(context).apply {
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setPadding(0, context.dp(6), 0, context.dp(3))
        }
        centerBox.addView(tvPreview)
        tvSealTriggers = TextView(context).apply {
            setTextColor(0xFFA7F3D0.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            includeFontPadding = false
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding(0, context.dp(1), 0, context.dp(2))
        }
        centerBox.addView(tvSealTriggers)
        tvSeedInfo = TextView(context).apply {
            setTextColor(Palette.TEXT_SUB)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            includeFontPadding = false
            isSingleLine = true
        }
        centerBox.addView(tvSeedInfo)
        arena.addView(centerBox, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { leftMargin = context.dp(8); rightMargin = context.dp(8) })
        arena.addView(floatLayer, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        content.addView(arena, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // 4. 底部 8 张手牌
        val handH = min(context.dp(118), (resources.displayMetrics.heightPixels * 0.30f).toInt())
            .coerceAtLeast(context.dp(82))
        handView = RogueHandView(context,
            onSelectionChanged = { next ->
                selectedIds = next
                handView.setHand(run.hand, selectedIds)
                refreshButtonsAndPreview()
            },
            onLimitReached = { onToast("每次最多选 5 张牌") }
        )
        content.addView(handView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, handH
        ))

        // 5. 操作栏：弃牌换牌 / 出牌 / 重选 / 按点数 / 按花色
        val actionBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(8), context.dp(2), context.dp(8), context.dp(5))
        }
        btnDiscard = compactBtn("🔄 弃牌换牌 (余3)", "jade", 10f) { discardSelected() }
        btnPlay = compactBtn("出牌 (余4)", "gold", 11.5f) { playSelected() }
        btnClear = compactBtn("重选", "dark", 10f) {
            selectedIds = emptySet()
            handView.setHand(run.hand, selectedIds)
            refreshButtonsAndPreview()
        }
        val btnSortRank = compactBtn("按点数", "dark", 9.5f) {
            sortMode = 0
            resortHand()
        }
        val btnSortSuit = compactBtn("按花色", "dark", 9.5f) {
            sortMode = 1
            resortHand()
        }
        actionBar.addView(btnDiscard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f)
            .apply { rightMargin = context.dp(4) })
        actionBar.addView(btnPlay, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.25f)
            .apply { rightMargin = context.dp(4) })
        actionBar.addView(btnClear, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = context.dp(4) })
        actionBar.addView(btnSortRank, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = context.dp(4) })
        actionBar.addView(btnSortSuit)
        content.addView(actionBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        setSafeAreaInsets(0, 0)
        refreshAll()
    }

    private fun resortHand() {
        val suitOrder = listOf("♠", "♥", "♣", "♦")
        when (sortMode) {
            0 -> run.hand.sortWith(compareByDescending<RogueCard> { it.rank }.thenBy { suitOrder.indexOf(it.suit) })
            else -> run.hand.sortWith(compareBy<RogueCard> { suitOrder.indexOf(it.suit) }.thenByDescending { it.rank })
        }
        SoundFx.slideStep(3)
        handView.setHand(run.hand, selectedIds)
    }

    private fun refreshAll() {
        tvStageTitle.text = "🎴 木刻肉鸽 · 第 ${run.stage}/6 关"
        tvScore.text = "${run.stageScore} / ${run.target} 分"
        tvSeedInfo.text = "种子 ${run.seed} · 印章 ${run.equippedSeals.size}/$ROGUE_MAX_SEALS · 累计 ${run.totalScore} 分"
        refreshSealStrip()
        resortHand()
        refreshButtonsAndPreview()
    }

    private fun refreshSealStrip() {
        sealRow.removeAllViews()
        if (run.equippedSeals.isEmpty()) {
            sealRow.addView(TextView(context).apply {
                text = "过关可三选一佩印，构筑基础分 / +倍率 / ×倍率"
                setTextColor(Palette.TEXT_SUB)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                includeFontPadding = false
                setPadding(context.dp(2), context.dp(2), context.dp(2), context.dp(2))
            })
            return
        }
        val colors = mapOf(
            "基础分" to 0xFF8A5A16.toInt(),
            "加倍" to 0xFF145944.toInt(),
            "乘倍" to 0xFF7B1E26.toInt(),
            "复合" to 0xFF4C1D62.toInt()
        )
        run.equippedSeals.forEachIndexed { idx, seal ->
            val cap = TextView(context).apply {
                text = "${seal.icon}${seal.name}"
                setTextColor(Palette.GOLD_LIGHT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                setTypeface(null, Typeface.BOLD)
                includeFontPadding = false
                isSingleLine = true
                setPadding(context.dp(7), context.dp(2), context.dp(7), context.dp(2))
                background = context.roundBg(
                    colors[seal.school] ?: 0x66000000, 99, 0x77D4AF37.toInt(), 1
                )
                setOnClickListener { onToast("${seal.icon} ${seal.name}：${seal.desc}") }
            }
            sealRow.addView(cap, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { if (idx > 0) leftMargin = context.dp(5) })
        }
    }

    private fun refreshButtonsAndPreview() {
        val canAct = run.status == RogueRunStatus.PLAYING && selectedIds.size in 1..ROGUE_MAX_SELECT
        btnPlay.setEnabledStyled(canAct && run.playsLeft > 0)
        btnDiscard.setEnabledStyled(canAct && run.discardsLeft > 0)
        btnClear.setEnabledStyled(selectedIds.isNotEmpty() && run.status == RogueRunStatus.PLAYING)
        btnPlay.text = "出牌 (余${run.playsLeft})"
        btnDiscard.text = "🔄 弃牌换牌 (余${run.discardsLeft})"
        tvStageStatus.text = "第 ${run.stage}/6 关 · 目标 ${run.target} 分 · 出牌 ${run.playsLeft} 次 · 弃牌 ${run.discardsLeft} 次"

        val preview = run.previewScore(selectedIds)
        if (preview == null) {
            tvPreview.text = when (run.status) {
                RogueRunStatus.CHOOSING_SEAL -> "🎁 通关赏印 · 请三选一"
                RogueRunStatus.WON -> "🏆 六关全通 · 木刻大成！"
                RogueRunStatus.LOST -> "🍵 出牌用尽 · 再接再厉"
                else -> "选 1~5 张牌，实时预览牌型倍率"
            }
            tvSealTriggers.text = "牌点计分：2~10 按点，J/Q/K=10，A=11 · 结算先加后乘"
            return
        }
        tvPreview.text = "【${preview.handName}】 基础分 ${preview.chips} × 倍率 ${formatRogueMult(preview.mult)} = 预估得分 ${preview.totalScore}"
        tvSealTriggers.text = if (preview.triggeredSeals.isEmpty()) {
            "未触发印章 · 牌点分 +${preview.rankChips}"
        } else {
            "印章触发：" + preview.triggeredSeals.joinToString(" · ") { "${it.sealName}(${it.detail})" }
        }
    }

    private fun discardSelected() {
        if (!run.discardCards(selectedIds)) return
        selectedIds = emptySet()
        SoundFx.slideStep(5)
        TableFx.vibrate(context, false)
        handView.setHand(run.hand, selectedIds)
        refreshButtonsAndPreview()
    }

    private fun playSelected() {
        val outcome = run.playCards(selectedIds) ?: return
        selectedIds = emptySet()
        val score = outcome.score
        val big = score.totalScore >= 400 || score.mult >= 8.0 ||
            score.handType in setOf(RogueHandType.FOUR_KIND, RogueHandType.STRAIGHT_FLUSH)
        if (big) SoundFx.bomb() else SoundFx.chip()
        TableFx.vibrate(context, big)
        burstFx.playStraightStreak("+${score.totalScore}")
        showFloatingScore("+${score.totalScore}", big)
        refreshAll()

        when {
            outcome.runWon -> finishRun(true, "6关全通 · 累计 ${run.totalScore} 分 · 佩印 ${run.equippedSeals.size} 枚")
            outcome.runLost -> finishRun(false, "止步第 ${run.stage}/6 关（${run.stageScore}/${run.target} 分）· 累计 ${run.totalScore} 分")
            outcome.stageCleared -> {
                val pending = Runnable { showSealRewardDialog() }
                rewardRunnable = pending
                handler.postDelayed(pending, 420L)
            }
        }
    }

    private fun showFloatingScore(text: String, big: Boolean) {
        val tv = TextView(context).apply {
            this.text = text
            setTextColor(if (big) 0xFFFFF59D.toInt() else Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 26f else 20f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            setShadowLayer(10f, 0f, 2f, 0xCC000000.toInt())
            gravity = Gravity.CENTER
        }
        floatLayer.addView(tv, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        tv.animate()
            .translationY(-context.dp(64).toFloat())
            .alpha(0f)
            .setDuration(950L)
            .withEndAction { floatLayer.removeView(tv) }
            .start()
    }

    private fun showSealRewardDialog() {
        rewardRunnable = null
        if (run.status != RogueRunStatus.CHOOSING_SEAL) return
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(14))
            setBackgroundColor(0xFF0A241B.toInt())
        }
        box.addView(TextView(context).apply {
            text = "第 ${run.stage} 关达标（${run.stageScore} / ${run.target} 分），择一枚木刻印章佩挂："
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, context.dp(10))
        })
        run.offer.forEach { seal ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(10), context.dp(9), context.dp(10), context.dp(9))
                background = context.gradBg(0xFF164032.toInt(), 0xFF0B241C.toInt(), 11, 0x99D4AF37.toInt(), 1)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (run.chooseSeal(seal.id)) {
                        SoundFx.win()
                        TableFx.vibrate(context, false)
                        rewardDialog?.dismiss()
                        rewardDialog = null
                        selectedIds = emptySet()
                        onToast("🖌️ 已佩挂「${seal.name}」· 进入第 ${run.stage}/6 关")
                        refreshAll()
                    }
                }
            }
            card.addView(TextView(context).apply {
                text = seal.icon
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setPadding(0, 0, context.dp(10), 0)
            })
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(context).apply {
                text = "${seal.name}  ·  ${seal.school}"
                setTextColor(Palette.GOLD_LIGHT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(context).apply {
                text = seal.desc
                setTextColor(Palette.TEXT_MAIN)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setPadding(0, context.dp(3), 0, 0)
            })
            card.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            box.addView(card, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = context.dp(8) })
        }
        rewardDialog = context.createQuemingDialog(
            title = "🎁 通关赏印 · 三选一",
            contentView = box,
            cancelable = false
        )
    }

    private fun finishRun(won: Boolean, desc: String) {
        StatsStore.recordGame(context, "rogue-woodcut", won, 1)
        if (won) SoundFx.win() else SoundFx.lose()
        val delta = if (won) 3000 + run.totalScore / 100 else run.stageIndex * 150
        onGameOver(won, desc, delta)
    }
}
