package com.ncxiaofeng.queming

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/**
 * 27 张手牌专用「同点数竖列堆叠」理牌视图。
 *
 * 按 [GuandanRules.effectiveRank] 降序分列，每列同点数 1~8 张垂直轻微错开叠放：
 * 列宽充裕、点单张与滑选整列均不误触，绝不把 27 张塞进单排水平扇形。
 * 红桃级牌「逢人配」叠加金色 ✨配 角标与柔光晕高亮。
 */
class GuandanHandView(
    context: Context,
    private val onToggleRange: (List<Int>, Int) -> Unit
) : FrameLayout(context) {

    private data class Column(val rank: Int, val effective: Int, val cards: List<PlayingCard>)
    private data class Slot(
        val card: PlayingCard,
        val col: Int,
        val left: Float,
        val top: Float,
        val w: Float,
        val h: Float
    )

    /** 逢人配金色柔光晕，垫在牌面下方形成角标光环。 */
    private class WildGlowView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 1f || h <= 1f) return
            val cx = w / 2f
            val cy = h / 2f
            paint.shader = RadialGradient(
                cx, cy, maxOf(w, h) * 0.60f,
                0x99FACC15.toInt(), 0x00FACC15.toInt(), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
        }
    }

    private var columns: List<Column> = emptyList()
    private var selectedIds: Set<Int> = emptySet()
    private var levelRank: Int = 15
    private var slots: List<Slot> = emptyList()
    private val cardCells = mutableListOf<FrameLayout>()
    private var lastBuiltW = -1
    private var lastBuiltH = -1

    private var dragStart = -1
    private var dragCur = -1
    private var dragSelect = false

    init {
        clipChildren = false
        clipToPadding = false
    }

    fun setHand(list: List<PlayingCard>, selected: Set<Int>, currentLevel: Int) {
        columns = list.groupBy { GuandanRules.effectiveRank(it.rank, currentLevel) }
            .map { (eff, cards) ->
                Column(
                    rank = cards.first().rank,
                    effective = eff,
                    cards = cards.sortedWith(
                        compareBy<PlayingCard> { CardRules.SUITS.indexOf(it.suit) }.thenBy { it.id }
                    )
                )
            }
            .sortedByDescending { it.effective }
        selectedIds = selected
        levelRank = currentLevel
        rebuild()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && (w != lastBuiltW || h != lastBuiltH) && columns.isNotEmpty()) {
            post { rebuild() }
        }
    }

    private fun rebuild() {
        removeAllViews()
        slots = emptyList()
        cardCells.clear()
        val nCols = columns.size
        if (nCols == 0) return
        lastBuiltW = width
        lastBuiltH = height

        val containerW = if (width > 0) width else (resources.displayMetrics.widthPixels - context.dp(16))
        val pad = context.dp(4)
        val availW = (containerW - pad * 2).coerceAtLeast(context.dp(180))
        val colStep = (availW.toFloat() / nCols).coerceAtLeast(context.dp(26).toFloat())
        val cardW = (colStep - context.dp(4)).coerceIn(context.dp(28).toFloat(), context.dp(50).toFloat())
        val availH = if (height > 0) (height - context.dp(10)) else context.dp(126)
        val cardH = minOf((cardW * 1.42f).toInt(), context.dp(64), (availH * 0.62f).toInt())
            .coerceAtLeast(context.dp(36))
        val maxStack = columns.maxOf { it.cards.size }
        val stepY = if (maxStack <= 1) 0f else
            ((availH - cardH).toFloat() / (maxStack - 1)).coerceIn(context.dp(6).toFloat(), context.dp(16).toFloat())
        val totalW = colStep * nCols
        val startX = ((containerW - totalW) / 2f).coerceAtLeast(0f)

        columns.forEachIndexed { ci, col ->
            val stackH = cardH + stepY * (col.cards.size - 1)
            val baseTop = (availH - stackH).coerceAtLeast(0f)
            col.cards.forEachIndexed { k, c ->
                val left = startX + ci * colStep + (colStep - cardW) / 2f
                val top = baseTop + k * stepY
                val isSel = c.id in selectedIds
                val isWild = GuandanRules.isWild(c, levelRank)

                val cell = FrameLayout(context).apply {
                    clipChildren = false
                    clipToPadding = false
                    elevation = (ci + k * 0.2f + 1f)
                    translationY = if (isSel) -context.dp(10).toFloat() else 0f
                }

                if (isWild) {
                    val glowPad = context.dp(4)
                    cell.addView(WildGlowView(context), FrameLayout.LayoutParams(
                        (cardW + glowPad * 2).toInt(), cardH + glowPad * 2
                    ).apply {
                        leftMargin = -glowPad
                        topMargin = -glowPad
                    })
                }

                cell.addView(
                    PlayingCardView(
                        context, c,
                        isLaizi = false,
                        isSelected = isSel,
                        faceDown = false,
                        compact = false
                    ),
                    FrameLayout.LayoutParams(cardW.toInt(), cardH)
                )

                if (isWild) {
                    val badge = TextView(context).apply {
                        text = "✨配"
                        setTextColor(Palette.TEXT_DARK)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
                        setTypeface(null, Typeface.BOLD)
                        includeFontPadding = false
                        isSingleLine = true
                        setPadding(context.dp(2), 0, context.dp(2), 0)
                        gravity = Gravity.CENTER
                        elevation = context.dp(4).toFloat()
                        background = context.gradBg(
                            0xFFFFF3B0.toInt(), 0xFFEAB308.toInt(), 7, 0xFFFDE68A.toInt(), 1
                        )
                    }
                    cell.addView(badge, FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, context.dp(13)
                    ).apply {
                        gravity = Gravity.TOP or Gravity.RIGHT
                        rightMargin = context.dp(1)
                        topMargin = context.dp(1)
                    })
                }

                addView(cell, FrameLayout.LayoutParams(cardW.toInt(), cardH).apply {
                    leftMargin = left.toInt()
                    topMargin = top.toInt()
                })
                slots = slots + Slot(c, ci, left, top, cardW.toFloat(), cardH.toFloat())
                cardCells.add(cell)
            }
        }
    }

    private fun hitSlot(x: Float, y: Float): Int {
        for (i in slots.lastIndex downTo 0) {
            val s = slots[i]
            if (x in s.left..(s.left + s.w) && y in s.top..(s.top + s.h)) return i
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
            cell.alpha = if (inDrag) 0.86f else 1f
        }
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
                    updateDragHighlight()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragStart >= 0) {
                    val idx = hitSlot(event.x, event.y)
                    if (idx >= 0 && idx != dragCur) {
                        dragCur = idx
                        SoundFx.slideStep(abs(slots[dragCur].col - slots[dragStart].col) + abs(dragCur - dragStart) / 4)
                        updateDragHighlight()
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragStart >= 0) {
                    val start = slots[dragStart]
                    val end = slots[dragCur]
                    val rangeIds = when {
                        dragStart == dragCur -> listOf(start.card.id)
                        start.col != end.col -> {
                            val loCol = minOf(start.col, end.col)
                            val hiCol = maxOf(start.col, end.col)
                            slots.filter { it.col in loCol..hiCol }.map { it.card.id }.distinct()
                        }
                        else -> (minOf(dragStart, dragCur)..maxOf(dragStart, dragCur)).map { slots[it].card.id }
                    }
                    val anchorId = start.card.id
                    dragStart = -1
                    dragCur = -1
                    updateDragHighlight()
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        SoundFx.card()
                        onToggleRange(rangeIds, anchorId)
                    }
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }
}

/**
 * 横屏沉浸式 4 人 2v2 经典掼蛋牌桌。
 *
 * 座位：底部 0（我）、右侧 1（右家对手）、顶部 2（对家队友）、左侧 3（左家对手）。
 * 复用 [GuandanRules] / [GuandanAi]，实现接风、进贡/还贡/抗贡与升级结算；
 * 联机采用房主绝对 4 席位坐标系（0=房主、1=远端真人、2=房主对家 AI、3=房主左家 AI），
 * 房主唯一权威广播 [broadcastDealSnapshot]，客户端按 [OnlineSeatMapper.hostToLocal] 映射本地视角；
 * 单机未结束局可导出 / 恢复 [GuandanCheckpoint] 轻量 JSON 断点。
 */
class GuandanTableView(
    context: Context,
    private val getNickname: () -> String = { "雅客" },
    private val getPeerNames: () -> List<String> = { emptyList() },
    private val getCoins: () -> Int = { 10000 },
    private val isOnline: () -> Boolean = { false },
    private val isHost: () -> Boolean = { false },
    private val onSendGameAction: (JSONObject) -> Unit = {},
    private val onBackLobby: () -> Unit = {},
    private val onToast: (String) -> Unit = {},
    private val onGameOver: (won: Boolean, desc: String, delta: Int) -> Unit = { _, _, _ -> }
) : FrameLayout(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var aiToken = 0
    private var aiRunnable: Runnable? = null
    private var bannerRunnable: Runnable? = null
    private var autoReturnRunnable: Runnable? = null

    private var roundNo = 1
    /** 0&2 甲队、1&3 乙队；初始打 2（15）。 */
    private var teamLevels = intArrayOf(15, 15)
    private var pendingOutcome: GuandanOutcome? = null
    private var lastFirstSeat = 0
    private val pendingReturnTargets = mutableListOf<Int>()

    private val hands = Array(4) { mutableListOf<PlayingCard>() }
    private var selectedIds: Set<Int> = emptySet()
    private var turn = 0
    private var lastCombo: GuandanCombo? = null
    private var lastPlayer = -1
    private val passedFlags = BooleanArray(4)
    private val playedCards = arrayOfNulls<List<PlayingCard>>(4)
    private val lastPlayedCards = arrayOfNulls<List<PlayingCard>>(4)
    private val finishOrder = mutableListOf<Int>()
    private var roundOver = false
    private var autoPlay = false
    private var myBombs = 0
    private var bannerText: String? = null
    private var highlightKind = ""
    private var highlightIndex = 0
    /** 本局轻量牌谱步进流（仅终局写入 .qmr，不参与任何玩法/联机/存档协议） */
    private val replaySteps = mutableListOf<ReplayStep>()

    /** 联机权威同步状态：客户端开局等待房主发牌，房主按 seq 单调递增广播全部席位状态。 */
    private var waitingSync = false
    private var syncSeq = 0
    private var lastSyncId = 0L
    private var finishedSyncSeq = -1L
    private var lastOutcomeDesc = ""
    private var lastOutcomeWinTeam = -1
    private var lastOutcomeGain = 0

    private val innerContainer = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }
    private val arena = FrameLayout(context)
    private val burstFx = BurstFxView(context)

    private val tvLevelInfo = TextView(context)
    private val tvLevelVs = TextView(context)
    private val btnMute = TextView(context)
    private lateinit var btnAuto: TextView
    private lateinit var btnReturnTribute: TextView
    private val tvBanner = TextView(context)
    private val tvCenterTrick = TextView(context)
    private val tvCenterTurn = TextView(context)
    private val seatPanels = arrayOfNulls<LinearLayout>(4)
    private val seatNames = arrayOfNulls<TextView>(4)
    private val seatCounts = arrayOfNulls<TextView>(4)
    private val seatAvatars = arrayOfNulls<AvatarView>(4)
    private val playedStrips = arrayOfNulls<LinearLayout>(4)
    private var myAvatar: AvatarView? = null
    private lateinit var handView: GuandanHandView
    private lateinit var btnPlay: TextView
    private lateinit var btnPass: TextView
    private lateinit var btnHint: TextView
    private lateinit var btnClear: TextView
    private lateinit var btnStraightFlush: TextView
    private lateinit var btnBomb: TextView

    private val currentLevelRank: Int get() = maxOf(teamLevels[0], teamLevels[1])

    /** 横屏挖孔安全区：绿绒背景全出血铺满物理屏，内容层安全避让。 */
    fun setSafeAreaInsets(left: Int, right: Int) {
        setPadding(0, 0, 0, 0)
        innerContainer.setPadding(left.coerceAtLeast(0), 0, right.coerceAtLeast(0), 0)
    }

    /** 包 3 联机/存档骨架：离桌时停止所有 AI、提示与还贡定时器。 */
    fun stopTimers() {
        aiToken++
        cancelAi()
        bannerRunnable?.let { handler.removeCallbacks(it) }
        bannerRunnable = null
        autoReturnRunnable?.let { handler.removeCallbacks(it) }
        autoReturnRunnable = null
        burstFx.clearAll()
    }

    /** 个人头像或昵称更新后刷新 4 家铭牌；在线昵称统一走 4 人局席位映射，不串台。 */
    fun refreshProfile() {
        myAvatar?.refresh()
        for (s in 1..3) seatAvatars[s]?.refresh()
        for (s in 0..3) {
            seatNames[s]?.text = if (s == 0) "${seatName(0)} (我)" else "${seatPosition(s)} ${seatName(s)}"
        }
    }

    /** 房主唯一权威状态快照：所有席位字段均为房主席位，seq 单调递增保证客户端按序覆盖。 */
    fun broadcastDealSnapshot() {
        if (!isOnline() || !isHost() || hands[0].isEmpty()) return
        fun enc(list: List<PlayingCard>) = JSONArray().apply {
            list.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("r", c.rank); put("s", c.suit); put("red", c.isRed)
                })
            }
        }
        val seq = ++syncSeq
        onSendGameAction(JSONObject().apply {
            put("action", "gd_sync")
            put("seq", seq); put("syncId", seq.toLong()); put("reset", seq == 1)
            put("levelRank", currentLevelRank)
            put("teamLevels", JSONArray().apply { teamLevels.forEach { put(it) } })
            put("hands", JSONArray().apply { for (s in 0..3) put(enc(hands[s])) })
            put("playedCards", JSONArray().apply { for (s in 0..3) put(enc(playedCards[s] ?: emptyList())) })
            put("passedFlags", JSONArray().apply { for (s in 0..3) put(passedFlags[s]) })
            put("finishOrder", JSONArray().apply { finishOrder.forEach { put(it) } })
            put("turn", turn)
            put("lastPlayer", lastPlayer)
            put("over", roundOver)
            put("outcomeDesc", lastOutcomeDesc)
            put("winTeam", lastOutcomeWinTeam)
            put("levelGain", lastOutcomeGain)
        })
    }

    fun onRemoteGameAction(obj: JSONObject) {
        when (obj.optString("action")) {
            "gd_sync_req" -> if (isOnline() && isHost()) broadcastDealSnapshot()
            "gd_sync" -> if (isOnline() && !isHost()) applyAuthoritativeSnapshot(obj)
            "gd_play_req", "gd_action_req" -> if (isOnline() && isHost()) handleRemotePlayRequest(obj)
        }
    }

    /** 客户端出牌 / 不出请求：请求中 seat 为房主席位 1，空 ids 表示「不出」。 */
    private fun sendActionReq(ids: List<Int>) {
        if (!isOnline() || isHost() || waitingSync || roundOver || turn != 0) return
        onSendGameAction(JSONObject().apply {
            put("action", "gd_play_req")
            put("seat", OnlineSeatMapper.localToHost(0, false, 4))
            put("ids", JSONArray().apply { ids.forEach { put(it) } })
        })
    }

    /** 房主校验远端真人（房主席位 1）的操作请求，严格校验牌型后权威执行，绝不代打。 */
    private fun handleRemotePlayRequest(obj: JSONObject) {
        if (!isOnline() || !isHost() || roundOver || waitingSync) return
        val reqSeat = OnlineSeatMapper.hostToLocal(obj.optInt("seat", 1), true, 4)
        if (reqSeat != 1 || turn != reqSeat) return
        val arr = obj.optJSONArray("ids")
        val ids = HashSet<Int>()
        if (arr != null) for (i in 0 until arr.length()) ids.add(arr.optInt(i))
        if (arr != null && arr.length() != ids.size) return
        if (ids.isEmpty()) {
            if (lastCombo == null) return
            applyPass(reqSeat)
            return
        }
        val picked = hands[reqSeat].filter { it.id in ids }
        if (picked.size != ids.size) return
        val combo = GuandanRules.analyzeCombo(picked, currentLevelRank) ?: return
        if (!GuandanRules.canBeat(combo, lastCombo)) return
        applyPlay(reqSeat, picked)
    }

    /** 客户端按 OnlineSeatMapper 将房主绝对席位映射为本地席位，完整覆盖本地牌桌状态。 */
    private fun applyAuthoritativeSnapshot(obj: JSONObject) {
        if (isOnline() && isHost()) return
        val sid = obj.optLong("seq", obj.optLong("syncId", 0L))
        val isReset = obj.optBoolean("reset", false)
        if (sid <= 0L || (!isReset && sid <= lastSyncId)) return
        val handsArr = obj.optJSONArray("hands") ?: return
        lastSyncId = sid
        val wasWaiting = waitingSync
        aiToken++
        cancelAi()
        bannerRunnable?.let { handler.removeCallbacks(it) }
        bannerRunnable = null
        autoReturnRunnable?.let { handler.removeCallbacks(it) }
        autoReturnRunnable = null
        fun mapSeat(hostSeat: Int): Int = OnlineSeatMapper.hostToLocal(hostSeat, false, 4)
        fun dec(arr: JSONArray?): MutableList<PlayingCard> {
            val out = mutableListOf<PlayingCard>()
            if (arr != null) for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(PlayingCard(o.getInt("id"), o.getInt("r"), o.getString("s"), o.getBoolean("red")))
            }
            return out
        }
        // teamLevels 为房主绝对队伍级别（0=房主队 {0,2}，1=远端队 {1,3}），客户端需翻转以「我方打X」在前
        val tl = obj.optJSONArray("teamLevels")
        val hostTeam0 = tl?.optInt(0) ?: teamLevels[1]
        val hostTeam1 = tl?.optInt(1) ?: teamLevels[0]
        teamLevels = intArrayOf(hostTeam1, hostTeam0)
        val playedArr = obj.optJSONArray("playedCards")
        val passedArr = obj.optJSONArray("passedFlags")
        for (h in 0..3) {
            val local = mapSeat(h)
            hands[local] = dec(handsArr.optJSONArray(h))
            playedCards[local] = dec(playedArr?.optJSONArray(h)).ifEmpty { null }
            lastPlayedCards[local] = playedCards[local]
            passedFlags[local] = passedArr?.optBoolean(h, false) ?: false
        }
        val hostLastPlayer = obj.optInt("lastPlayer", -1)
        lastPlayer = if (hostLastPlayer in 0..3) mapSeat(hostLastPlayer) else -1
        lastCombo = if (lastPlayer in 0..3) playedCards[lastPlayer]?.let {
            GuandanRules.analyzeCombo(it, currentLevelRank)
        } else null
        val hostTurn = obj.optInt("turn", -1)
        turn = if (hostTurn in 0..3) mapSeat(hostTurn) else -1
        finishOrder.clear()
        obj.optJSONArray("finishOrder")?.let { arr ->
            for (i in 0 until arr.length()) {
                val h = arr.optInt(i)
                if (h in 0..3) finishOrder.add(mapSeat(h))
            }
        }
        roundOver = obj.optBoolean("over", false)
        lastOutcomeDesc = obj.optString("outcomeDesc", "")
        lastOutcomeWinTeam = obj.optInt("winTeam", -1)
        lastOutcomeGain = obj.optInt("levelGain", 0)
        waitingSync = false
        bannerText = null
        selectedIds = selectedIds.filter { id -> hands[0].any { it.id == id } }.toSet()
        refreshProfile()
        renderAll()
        if (wasWaiting) onToast("📡 已与房主同步牌局")
        if (roundOver && sid != finishedSyncSeq) {
            finishedSyncSeq = sid
            val won = lastOutcomeWinTeam == 1
            val gain = lastOutcomeGain.coerceAtLeast(1)
            val delta = if (won) 200 + 200 * gain else -(100 + 150 * gain)
            ReplayStore.save(context, "gd-classic", won, delta, lastOutcomeDesc, replaySteps)
            onGameOver(won, lastOutcomeDesc, delta)
        }
        scheduleAiIfNeeded()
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

        // 1. 顶部精简栏：[🏠] [🔊] [❓] [经典掼蛋] [当前打 X · 红桃X逢人配] [我方 X级 vs 对方 Y级] --- [🤖 托管] [重开]
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(8), context.dp(5), context.dp(8), context.dp(3))
        }
        topBar.addView(compactBtn("🏠", "dark", 11f) { onBackLobby() })
        btnMute.apply {
            text = if (SoundFx.muted) "🔇" else "🔊"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(context.dp(7), context.dp(4), context.dp(7), context.dp(4))
            includeFontPadding = false
            setTextColor(Palette.GOLD_LIGHT)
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
            GameTutorialUi.showModeTutorial(context, "gd-classic")
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        topBar.addView(TextView(context).apply {
            text = "经典掼蛋"
            setTextColor(Palette.TEXT_DARK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(8), context.dp(3), context.dp(8), context.dp(3))
            background = context.gradBg(0xFFF3D277.toInt(), 0xFFB8861B.toInt(), 99, 0xAAFFF2C6.toInt(), 1)
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(5) })
        tvLevelInfo.apply {
            setTextColor(0xFFFDE047.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(7), context.dp(3), context.dp(7), context.dp(3))
            background = context.roundBg(0x33D4AF37, 99, 0x55D4AF37, 1)
        }
        topBar.addView(tvLevelInfo, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        tvLevelVs.apply {
            setTextColor(Palette.TEXT_SUB)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(7), context.dp(3), context.dp(7), context.dp(3))
            background = context.roundBg(0x66000000, 99, 0x44D4AF37, 1)
        }
        topBar.addView(tvLevelVs, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        topBar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        btnAuto = compactBtn("🤖 托管", "dark", 10f) {
            autoPlay = !autoPlay
            onToast(if (autoPlay) "已开启智能托管" else "已关闭托管，请亲自出牌")
            renderAll()
            scheduleAiIfNeeded()
        }
        topBar.addView(btnAuto, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        topBar.addView(compactBtn("重开", "dark", 10f) { restartMatch() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        content.addView(topBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // 2. 四家 2v2 牌桌区（上=队友、左/右=对手、下=我）
        arena.apply {
            clipChildren = false
            clipToPadding = false
            setPadding(context.dp(4), context.dp(2), context.dp(4), context.dp(2))
        }
        burstFx.isClickable = false
        arena.addView(burstFx, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val centerBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(12), context.dp(7), context.dp(12), context.dp(7))
            background = context.roundBg(0x88061F17.toInt(), 14, 0x55D4AF37, 1)
        }
        centerBox.addView(TextView(context).apply {
            text = "🂡 掼蛋 · 2v2"
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
        })
        tvCenterTrick.apply {
            setTextColor(Palette.TEXT_SUB)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            includeFontPadding = false
            isSingleLine = true
            setPadding(0, context.dp(3), 0, 0)
        }
        centerBox.addView(tvCenterTrick)
        tvCenterTurn.apply {
            setTextColor(0xFFFDE047.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            setPadding(0, context.dp(2), 0, 0)
        }
        centerBox.addView(tvCenterTurn)
        arena.addView(centerBox, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))

        fun buildSeatPanel(seat: Int, badge: String?, jadeBadge: Boolean): LinearLayout {
            val panel = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dp(6), context.dp(4), context.dp(6), context.dp(4))
                background = context.roundBg(0x88061F17.toInt(), 10, 0x44D4AF37, 1)
            }
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val avatar = if (seat == 0) AvatarView(context).also { myAvatar = it }
            else AvatarView(context, fixedPresetIdx = when (seat) {
                1 -> 1
                2 -> 9
                else -> 5
            })
            seatAvatars[seat] = avatar
            row.addView(avatar, LinearLayout.LayoutParams(context.dp(26), context.dp(26)))
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(context.dp(5), 0, 0, 0) }
            seatNames[seat] = TextView(context).apply {
                setTextColor(Palette.GOLD_LIGHT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setTypeface(null, Typeface.BOLD)
                includeFontPadding = false
                isSingleLine = true
                maxWidth = context.dp(96)
                ellipsize = TextUtils.TruncateAt.END
            }
            col.addView(seatNames[seat])
            seatCounts[seat] = TextView(context).apply {
                setTextColor(Palette.TEXT_SUB)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                includeFontPadding = false
                isSingleLine = true
            }
            col.addView(seatCounts[seat])
            row.addView(col)
            if (badge != null) {
                row.addView(TextView(context).apply {
                    text = badge
                    setTextColor(if (jadeBadge) Palette.TEXT_MAIN else 0xFFFFB4A2.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
                    setTypeface(null, Typeface.BOLD)
                    includeFontPadding = false
                    isSingleLine = true
                    setPadding(context.dp(5), context.dp(1), context.dp(5), context.dp(1))
                    background = if (jadeBadge) {
                        context.gradBg(Palette.JADE_TOP, Palette.JADE_BOT, 99, Palette.GOLD_MAIN, 1)
                    } else {
                        context.roundBg(0x66000000, 99, 0x77D4AF37, 1)
                    }
                }, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = context.dp(4) })
            }
            panel.addView(row)
            playedStrips[seat] = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(3), 0, 0)
            }
            panel.addView(playedStrips[seat])
            seatPanels[seat] = panel
            return panel
        }

        arena.addView(buildSeatPanel(2, "🤝 队友", true), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = context.dp(2) })
        arena.addView(buildSeatPanel(1, "对手", false), FrameLayout.LayoutParams(
            context.dp(122), FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL or Gravity.RIGHT
        ).apply { rightMargin = context.dp(2) })
        arena.addView(buildSeatPanel(3, "对手", false), FrameLayout.LayoutParams(
            context.dp(122), FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL or Gravity.LEFT
        ).apply { leftMargin = context.dp(2) })
        arena.addView(buildSeatPanel(0, "我", false), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = context.dp(2) })
        content.addView(arena, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // 3. 状态/进贡横幅
        val bannerBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(8), context.dp(2), context.dp(8), context.dp(2))
        }
        tvBanner.apply {
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setPadding(context.dp(9), context.dp(4), context.dp(9), context.dp(4))
            background = context.roundBg(0x66000000, 9, 0x55D4AF37, 1)
        }
        bannerBar.addView(tvBanner, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnReturnTribute = compactBtn("🤝 还贡", "jade", 10f) { returnTribute(false) }.apply {
            visibility = View.GONE
        }
        bannerBar.addView(btnReturnTribute, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(5) })
        content.addView(bannerBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // 4. 27 张专用竖列理牌视图 + 操作栏
        val handH = minOf(context.dp(142), (resources.displayMetrics.heightPixels * 0.36f).toInt())
            .coerceAtLeast(context.dp(100))
        handView = GuandanHandView(context) { ids, anchor ->
            selectedIds = applySlideSelection(selectedIds, ids, anchor)
            handView.setHand(hands[0], selectedIds, currentLevelRank)
            refreshButtons()
        }
        content.addView(handView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, handH
        ))

        val actionBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(8), context.dp(2), context.dp(8), context.dp(5))
        }
        btnStraightFlush = compactBtn("⚡ 同花顺", "dark", 10f) { cycleHighlight("sf") }
        btnBomb = compactBtn("💣 炸弹", "dark", 10f) { cycleHighlight("bomb") }
        btnHint = compactBtn("💡 提示", "jade", 10f) { showHint() }
        btnClear = compactBtn("重选", "dark", 10f) {
            selectedIds = emptySet()
            highlightKind = ""
            highlightIndex = 0
            handView.setHand(hands[0], selectedIds, currentLevelRank)
            refreshButtons()
        }
        btnPass = compactBtn("不出", "dark", 11f) { applyPass(0) }
        btnPlay = compactBtn("出牌", "gold", 11.5f) { playSelected() }

        actionBar.addView(btnStraightFlush)
        actionBar.addView(btnBomb, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        actionBar.addView(btnHint, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        actionBar.addView(btnClear, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = context.dp(4) })
        actionBar.addView(btnPass, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f)
            .apply { leftMargin = context.dp(6) })
        actionBar.addView(btnPlay, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.5f)
            .apply { leftMargin = context.dp(5) })
        content.addView(actionBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        setSafeAreaInsets(0, 0)
    }

    /** 开新局（保留双方等级与上局进贡结果）；「再来一局」由此进入。 */
    fun startGame(modeId: String = "gd-classic") {
        postDelayed({ GameTutorialUi.showFirstTimeTutorialIfNeeded(context, modeId) }, 260L)
        stopTimers()
        replaySteps.clear()
        roundOver = false
        finishOrder.clear()
        selectedIds = emptySet()
        lastCombo = null
        lastPlayer = -1
        passedFlags.fill(false)
        playedCards.fill(null)
        lastPlayedCards.fill(null)
        autoPlay = false
        bannerText = null
        highlightKind = ""
        highlightIndex = 0
        pendingReturnTargets.clear()
        myBombs = 0
        syncSeq = 0
        lastSyncId = 0L
        finishedSyncSeq = -1L
        lastOutcomeDesc = ""
        lastOutcomeWinTeam = -1
        lastOutcomeGain = 0

        if (isOnline() && !isHost()) {
            // 开局零竞态：客户端绝不本地洗牌/跑 AI，只清空旧牌桌并请求房主权威快照
            waitingSync = true
            bannerText = "📡 等待房主发牌同步..."
            refreshProfile()
            renderAll()
            onSendGameAction(JSONObject().apply { put("action", "gd_sync_req") })
            return
        }
        waitingSync = false
        val deck = GuandanRules.createDoubleDeck()
        for (i in deck.indices.reversed()) {
            val j = Random.nextInt(i + 1)
            val tmp = deck[i]
            deck[i] = deck[j]
            deck[j] = tmp
        }
        for (s in 0..3) hands[s].clear()
        deck.forEachIndexed { idx, card -> hands[idx % 4].add(card) }

        turn = if (pendingOutcome != null) lastFirstSeat else 0
        applyPendingTribute()
        refreshProfile()
        renderAll()
        if (isOnline() && isHost()) broadcastDealSnapshot()
        scheduleAiIfNeeded()
    }

    /** 从头重开整场升级赛（打 2 起、清空进贡挂账）。 */
    private fun restartMatch() {
        teamLevels = intArrayOf(15, 15)
        pendingOutcome = null
        lastFirstSeat = 0
        roundNo = 1
        startGame()
        onToast("已重开经典掼蛋 · 打 2 起")
    }

    private fun seatPosition(seat: Int): String = when (seat) {
        0 -> "我"
        1 -> "右家"
        2 -> "对家"
        3 -> "左家"
        else -> "座位$seat"
    }

    /** 联机昵称统一走 4 人局席位映射：客户端左座（本地 3 = 房主席位 0）显示房主昵称。 */
    private fun seatName(seat: Int): String = OnlineSeatMapper.seatDisplayName4(
        localSeat = seat,
        isOnline = isOnline(),
        isHost = isHost(),
        myName = getNickname(),
        peers = getPeerNames()
    )

    private fun levelLabel(rank: Int): String = CardRules.rankLabel(rank)

    private fun finishRankLabel(n: Int): String = when (n) {
        1 -> "头游"
        2 -> "二游"
        3 -> "三游"
        else -> "末游"
    }

    private fun nextActiveSeat(from: Int): Int {
        for (step in 1..4) {
            val s = (from + step) % 4
            if (hands[s].isNotEmpty()) return s
        }
        return from
    }

    private fun cancelAi() {
        aiRunnable?.let { handler.removeCallbacks(it) }
        aiRunnable = null
    }

    private fun scheduleAiIfNeeded() {
        cancelAi()
        if (roundOver || waitingSync) return
        val seat = turn
        val onlineClient = isOnline() && !isHost()
        if (onlineClient) {
            // 客户端永不驱动其他席位 AI；仅允许自己开启托管，通过 gd_play_req 交给房主裁决
            if (!autoPlay || seat != 0) return
        } else if (isOnline() && isHost()) {
            // 房主仅驱动补位 AI（房主席位 2/3）；轮到远端真人 seat 1 时静待请求，绝不代打
            if (seat != 0 && !OnlineSeatMapper.isHostAiSeat(seat, true, 4)) return
        }
        if (seat != 0 || autoPlay) {
            val token = aiToken
            val r = Runnable {
                aiRunnable = null
                if (token != aiToken || roundOver || waitingSync || turn != seat) return@Runnable
                if (onlineClient) {
                    if (!autoPlay || seat != 0) return@Runnable
                } else if (seat != 0 && !autoPlay) return@Runnable
                val sizes = IntArray(4) { hands[it].size }
                val move = GuandanAi.findBestMove(
                    hands[seat].toList(), lastCombo, currentLevelRank, seat, lastPlayer, sizes
                )
                if (onlineClient) {
                    sendActionReq(move?.map { it.id } ?: emptyList())
                } else if (move != null) {
                    if (!applyPlay(seat, move)) applyPass(seat)
                } else {
                    applyPass(seat)
                }
            }
            aiRunnable = r
            handler.postDelayed(r, if (autoPlay && seat == 0) 420L else 520L)
        }
    }

    private fun showBanner(text: String, durationMs: Long) {
        bannerRunnable?.let { handler.removeCallbacks(it) }
        bannerText = text
        refreshStatus()
        if (durationMs > 0) {
            val token = aiToken
            val r = Runnable {
                bannerRunnable = null
                if (token != aiToken) return@Runnable
                bannerText = null
                refreshStatus()
            }
            bannerRunnable = r
            handler.postDelayed(r, durationMs)
        }
    }

    /** 结算上一局挂账的进贡 / 抗贡，并按需开启「还贡」。 */
    private fun applyPendingTribute() {
        val outcome = pendingOutcome ?: return
        pendingOutcome = null
        if (outcome.resisted) {
            showBanner("👑 双大王抗贡！免进贡 · 打 ${levelLabel(currentLevelRank)}", 5000L)
            return
        }
        val requests = outcome.tributes.filter { it.card != null }.ifEmpty { outcome.tributeRequests }
        if (requests.isEmpty()) return
        val sb = StringBuilder("🎁 进贡：")
        requests.forEach { req ->
            val actual = try {
                GuandanRules.selectTributeCard(hands[req.fromSeat], currentLevelRank)
            } catch (_: Exception) {
                null
            } ?: return@forEach
            hands[req.fromSeat].removeAll { it.id == actual.id }
            hands[req.toSeat].add(actual)
            sb.append("${seatName(req.fromSeat)}→${seatName(req.toSeat)} ${levelLabel(actual.rank)}${actual.suit}；")
            if (req.toSeat == 0) pendingReturnTargets.add(req.fromSeat)
        }
        if (sb.length > 5) {
            if (pendingReturnTargets.isNotEmpty()) {
                sb.append("点击「🤝 还贡」或自动回礼 ≤10 最小非级牌")
                btnReturnTribute.visibility = View.VISIBLE
                scheduleAutoReturn(6000L)
            }
            showBanner(sb.toString().trimEnd('；'), 6000L)
        }
    }

    private fun scheduleAutoReturn(delay: Long) {
        autoReturnRunnable?.let { handler.removeCallbacks(it) }
        val token = aiToken
        val r = Runnable {
            autoReturnRunnable = null
            if (token != aiToken || pendingReturnTargets.isEmpty()) return@Runnable
            returnTribute(true)
        }
        autoReturnRunnable = r
        handler.postDelayed(r, delay)
    }

    /** 玩家还贡：优先挑选 ≤10 的最小非级牌；无合规牌时回最小非级牌。 */
    private fun returnTribute(auto: Boolean) {
        val target = pendingReturnTargets.firstOrNull() ?: return
        val level = currentLevelRank
        val card = hands[0]
            .filter { it.rank <= 10 && it.rank != level && !GuandanRules.isWild(it, level) }
            .minWithOrNull(compareBy<PlayingCard> { GuandanRules.effectiveRank(it.rank, level) }.thenBy { it.id })
            ?: hands[0]
                .filter { it.rank != level && !GuandanRules.isWild(it, level) }
                .minWithOrNull(compareBy<PlayingCard> { GuandanRules.effectiveRank(it.rank, level) }.thenBy { it.id })
        if (card == null) {
            pendingReturnTargets.clear()
            autoReturnRunnable?.let { handler.removeCallbacks(it) }
            autoReturnRunnable = null
            btnReturnTribute.visibility = View.GONE
            return
        }
        hands[0].removeAll { it.id == card.id }
        hands[target].add(card)
        pendingReturnTargets.removeAt(0)
        SoundFx.card()
        showBanner(
            "🤝 ${if (auto) "自动" else ""}还贡：我 → ${seatName(target)} ${levelLabel(card.rank)}${card.suit}",
            3500L
        )
        if (pendingReturnTargets.isEmpty()) {
            autoReturnRunnable?.let { handler.removeCallbacks(it) }
            autoReturnRunnable = null
            btnReturnTribute.visibility = View.GONE
        } else {
            btnReturnTribute.visibility = View.VISIBLE
            scheduleAutoReturn(4000L)
        }
        renderAll()
        if (isOnline() && isHost()) broadcastDealSnapshot()
    }

    private fun applyPlay(seat: Int, cards: List<PlayingCard>): Boolean {
        val combo = GuandanRules.analyzeCombo(cards, currentLevelRank) ?: return false
        if (!GuandanRules.canBeat(combo, lastCombo)) return false
        val ids = cards.map { it.id }.toSet()
        if (hands[seat].none { it.id in ids }) return false
        if (ids.any { id -> cards.count { it.id == id } > hands[seat].count { it.id == id } }) return false

        replaySteps.add(ReplayStep(
            seat,
            ReplayCodec.ACTION_PLAY,
            ReplayCodec.encodePlayPayload(
                ReplayCodec.guandanComboCode(combo.type),
                cards.size,
                combo.rank.coerceIn(0, 1023)
            )
        ))
        hands[seat].removeAll { it.id in ids }
        selectedIds = selectedIds - ids
        lastCombo = combo
        lastPlayer = seat
        playedCards[seat] = cards
        lastPlayedCards[seat] = cards
        passedFlags.fill(false)

        if (combo.isPower) {
            if (seat == 0) myBombs++
            SoundFx.bomb()
            burstFx.playBombExplosion()
            if (combo.type == GuandanComboType.STRAIGHT_FLUSH) burstFx.playStraightStreak("同花顺！")
            if (combo.type == GuandanComboType.FOUR_JOKERS) burstFx.playSpringCelebration("四大天王！")
        } else {
            SoundFx.card()
        }

        if (hands[seat].isEmpty()) {
            finishOrder.add(seat)
            showBanner("🏁 ${seatName(seat)} 出完 ${combo.label}，成为${finishRankLabel(finishOrder.size)}！", 2400L)
            if (finishOrder.size >= 3) {
                finishRound()
                return true
            }
        }
        turn = nextActiveSeat(seat)
        renderAll()
        if (isOnline() && isHost()) broadcastDealSnapshot()
        scheduleAiIfNeeded()
        return true
    }

    private fun applyPass(seat: Int): Boolean {
        if (lastCombo == null) {
            // 先手不可「不出」：AI 兜底出最小单张
            val smallest = hands[seat].minWithOrNull(
                compareBy<PlayingCard> { GuandanRules.effectiveRank(it.rank, currentLevelRank) }.thenBy { it.id }
            ) ?: return false
            return applyPlay(seat, listOf(smallest))
        }
        replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_PASS, 0))
        playedCards[seat] = null
        passedFlags[seat] = true
        SoundFx.card()
        val winner = lastPlayer
        val activeOthers = (0..3).filter { it != winner && hands[it].isNotEmpty() }
        val trickEnded = activeOthers.isNotEmpty() && activeOthers.all { passedFlags[it] }
        if (trickEnded) {
            playedCards.fill(null)
            passedFlags.fill(false)
            lastCombo = null
            lastPlayer = -1
            if (winner >= 0 && hands[winner].isEmpty()) {
                // 接风：出完者成为头游/二游且其余人全不要，牌权直接交给其队友先出
                val mate = GuandanRules.teammateOf(winner)
                turn = if (hands[mate].isNotEmpty()) mate else nextActiveSeat(winner)
                showBanner("🌬️ 队友接风！由 ${seatName(turn)} 先出", 3200L)
                burstFx.playStraightStreak("接风！")
            } else {
                turn = winner
            }
        } else {
            turn = nextActiveSeat(seat)
        }
        renderAll()
        if (isOnline() && isHost()) broadcastDealSnapshot()
        scheduleAiIfNeeded()
        return true
    }

    /** 前 3 人出完即按双下 +3 / 单下 +2 / 保级 +1 结算，并挂账下一局进贡。 */
    private fun finishRound() {
        roundOver = true
        cancelAi()
        // calcRoundOutcome 的 losingHands 按「败方座位」顺序索引（双下 2 手、单下 1 手）
        val order = if (finishOrder.size == 3) {
            finishOrder + (0..3).first { it !in finishOrder }
        } else {
            finishOrder.toList()
        }
        val losingSeats = when (GuandanRules.teammateOf(order[0])) {
            order[1] -> listOf(order[2], order[3])
            order[2] -> listOf(order[3])
            else -> emptyList()
        }
        val losingHands = losingSeats.map { s ->
            val rem = hands[s].toList()
            if (rem.isNotEmpty()) rem
            else lastPlayedCards[s]?.let { last ->
                listOf(last.firstOrNull { it.rank != 17 } ?: last.first())
            } ?: emptyList()
        }
        val outcome = try {
            GuandanRules.calcRoundOutcome(finishOrder, teamLevels, losingHands)
        } catch (_: Exception) {
            GuandanRules.calcRoundOutcome(finishOrder, teamLevels)
        }
        teamLevels = outcome.updatedLevels
        pendingOutcome = outcome
        lastFirstSeat = finishOrder[0]
        lastOutcomeWinTeam = outcome.winningTeam
        lastOutcomeGain = outcome.levelGain

        val won = outcome.winningTeam == 0
        val patternName = when (outcome.pattern) {
            GuandanRoundPattern.DOUBLE_DOWN -> "双下 +3"
            GuandanRoundPattern.SINGLE_DOWN -> "单下 +2"
            GuandanRoundPattern.HOLD_LEVEL -> "保级 +1"
        }
        val desc = "第 $roundNo 局 · $patternName · " +
            "${finishRankLabel(1)} ${seatName(finishOrder[0])} · ${finishRankLabel(2)} ${seatName(finishOrder[1])} · " +
            "我方打${levelLabel(teamLevels[0])} / 对方打${levelLabel(teamLevels[1])}"
        lastOutcomeDesc = desc
        roundNo++
        val delta = if (won) 200 + 200 * outcome.levelGain else -(100 + 150 * outcome.levelGain)
        StatsStore.recordGame(
            context, "gd-classic", won, outcome.levelGain,
            outcome.pattern == GuandanRoundPattern.DOUBLE_DOWN, false, myBombs
        )
        ReplayStore.save(context, "gd-classic", won, delta, desc, replaySteps)
        if (won) SoundFx.win() else SoundFx.lose()
        burstFx.playSpringCelebration(if (won) "大获全胜！" else "再接再厉")
        showBanner("🏁 $desc", 8000L)
        renderAll()
        onGameOver(won, desc, delta)
    }

    private fun playSelected() {
        if (turn != 0 || autoPlay || roundOver || waitingSync) return
        val sel = hands[0].filter { it.id in selectedIds }
        val combo = GuandanRules.analyzeCombo(sel, currentLevelRank)
        if (combo == null) {
            onToast("所选牌型不合法，请重新选择")
            return
        }
        if (!GuandanRules.canBeat(combo, lastCombo)) {
            onToast("压不过当前 ${lastCombo?.label ?: "牌型"}")
            return
        }
        if (isOnline() && !isHost()) {
            sendActionReq(sel.map { it.id })
            return
        }
        applyPlay(0, sel)
    }

    private fun cycleHighlight(kind: String) {
        val highlights = GuandanAi.findSpecialHighlights(hands[0], currentLevelRank)
        val pool = if (kind == "sf") highlights.straightFlushes else highlights.fourJokers + highlights.bombs
        if (pool.isEmpty()) {
            onToast(if (kind == "sf") "手牌中暂无同花顺" else "手牌中暂无炸弹或四大天王")
            return
        }
        if (highlightKind != kind) {
            highlightKind = kind
            highlightIndex = 0
        } else {
            highlightIndex = (highlightIndex + 1) % pool.size
        }
        val cards = pool[highlightIndex]
        selectedIds = cards.map { it.id }.toSet()
        val combo = GuandanRules.analyzeCombo(cards, currentLevelRank)
        onToast("${if (kind == "sf") "⚡ 同花顺" else "💣 炸弹"} ${highlightIndex + 1}/${pool.size}：${combo?.label ?: ""}")
        handView.setHand(hands[0], selectedIds, currentLevelRank)
        refreshButtons()
    }

    private fun showHint() {
        val sizes = IntArray(4) { hands[it].size }
        val move = GuandanAi.findBestMove(hands[0].toList(), lastCombo, currentLevelRank, 0, lastPlayer, sizes)
        if (move == null) {
            onToast(if (lastCombo == null) "💡 暂无出牌建议" else "💡 没有能压过的牌，建议「不出」")
            return
        }
        selectedIds = move.map { it.id }.toSet()
        val combo = GuandanRules.analyzeCombo(move, currentLevelRank)
        onToast("💡 建议出：${combo?.label ?: "？"}")
        handView.setHand(hands[0], selectedIds, currentLevelRank)
        refreshButtons()
    }

    private fun renderPlayedStrip(box: LinearLayout, cards: List<PlayingCard>?, passed: Boolean) {
        box.removeAllViews()
        if (passed) {
            box.addView(TextView(context).apply {
                text = "不出"
                setTextColor(0x99B5D6C9.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                includeFontPadding = false
            })
            return
        }
        if (cards.isNullOrEmpty()) return
        val w = context.dp(22)
        val h = context.dp(31)
        val overlap = if (cards.size > 5) -context.dp(11) else -context.dp(5)
        cards.forEachIndexed { idx, c ->
            box.addView(
                PlayingCardView(context, c, isLaizi = false, compact = true),
                LinearLayout.LayoutParams(w, h).apply { if (idx > 0) leftMargin = overlap }
            )
        }
    }

    private fun refreshStatus() {
        tvBanner.text = bannerText ?: when {
            waitingSync -> "📡 等待房主发牌同步..."
            roundOver -> "🏁 本局已结算 · 点击「再来一局」进入进贡与新局"
            turn == 0 && !autoPlay -> {
                if (lastCombo == null) "🌟 轮到你先出 · 同点数竖列理牌，点单张或滑选整列"
                else "👉 轮到你出牌 · 需压过 ${lastCombo?.label ?: ""}"
            }
            else -> "${seatName(turn)} 思考中… ${if (lastCombo != null) "（当前 ${lastCombo?.label ?: ""}）" else "（自由出牌）"}"
        }
        tvCenterTrick.text = if (lastCombo == null) "自由出牌" else "待压：${lastCombo?.label ?: ""}"
        tvCenterTurn.text = when {
            waitingSync -> "📡 等待同步"
            turn == 0 && !autoPlay -> "▼ 轮到你"
            turn == 2 -> "▲ 对家出牌"
            turn == 1 -> "▶ 右家出牌"
            turn == 3 -> "◀ 左家出牌"
            else -> "🤖 托管中"
        }
    }

    private fun refreshButtons() {
        val myTurn = turn == 0 && !autoPlay && !roundOver && !waitingSync
        val sel = hands[0].filter { it.id in selectedIds }
        val combo = GuandanRules.analyzeCombo(sel, currentLevelRank)
        val playable = combo != null && GuandanRules.canBeat(combo, lastCombo)
        btnPlay.text = when {
            combo == null -> "出牌"
            playable -> "出牌 · ${combo.label}"
            else -> "出牌 · ${combo.label}（压不过）"
        }
        btnPlay.setEnabledStyled(myTurn && playable)
        btnPass.setEnabledStyled(myTurn && lastCombo != null)
        btnHint.setEnabledStyled(myTurn)
        btnClear.setEnabledStyled(myTurn && sel.isNotEmpty())
        btnStraightFlush.setEnabledStyled(myTurn)
        btnBomb.setEnabledStyled(myTurn)
        btnAuto.setEnabledStyled(!waitingSync)
        btnAuto.text = if (autoPlay) "🤖 托管中" else "🤖 托管"
        btnAuto.background = if (autoPlay) {
            context.gradBg(Palette.JADE_TOP, Palette.JADE_BOT, 11, Palette.GOLD_MAIN, 1)
        } else {
            context.roundBg(0x66000000, 11, 0x55D4AF37, 1)
        }
    }

    private fun renderAll() {
        val lv = levelLabel(currentLevelRank)
        tvLevelInfo.text = "当前打 $lv · 红桃$lv 逢人配"
        tvLevelVs.text = "我方打${levelLabel(teamLevels[0])}级 vs 对方打${levelLabel(teamLevels[1])}级"
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        btnReturnTribute.visibility = if (pendingReturnTargets.isNotEmpty()) View.VISIBLE else View.GONE

        for (s in 0..3) {
            val rank = finishOrder.indexOf(s)
            val suffix = if (rank >= 0) " · ${finishRankLabel(rank + 1)}" else ""
            seatCounts[s]?.text = "🂠 ${hands[s].size} 张$suffix"
            seatPanels[s]?.background = if (turn == s && !roundOver) {
                context.roundBg(0x88124A36.toInt(), 10, Palette.GOLD_MAIN, 2)
            } else {
                context.roundBg(0x88061F17.toInt(), 10, 0x44D4AF37, 1)
            }
            playedStrips[s]?.let { renderPlayedStrip(it, playedCards[s], passedFlags[s]) }
        }
        handView.setHand(hands[0], selectedIds, currentLevelRank)
        refreshStatus()
        refreshButtons()
    }

    /** 仅导出单机、未结束的掼蛋快照；联机局、等待同步或已结算局返回 null。 */
    fun exportCheckpoint(): GuandanCheckpoint? {
        if (isOnline() || waitingSync || roundOver || hands[0].isEmpty()) return null
        return GuandanCheckpoint(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            mode = "gd-classic",
            savedAtMs = System.currentTimeMillis(),
            levelRank = currentLevelRank,
            teamLevels = teamLevels.toList(),
            hands = hands.map { it.toList() },
            playedCards = playedCards.map { it?.toList() },
            passedFlags = passedFlags.toList(),
            finishOrder = finishOrder.toList(),
            turn = turn,
            lastPlayer = lastPlayer,
            phase = if (roundOver) "over" else "playing"
        )
    }

    /** 恢复单机断点并完整刷新 4 家手牌、出牌痕迹、队伍等级与当前回合。 */
    fun restoreCheckpoint(cp: GameCheckpoint): Boolean {
        if (isOnline() || cp !is GuandanCheckpoint || cp.mode != "gd-classic") return false
        if (cp.teamLevels.size != 2 || cp.hands.size != 4 || cp.playedCards.size != 4 || cp.passedFlags.size != 4) {
            return false
        }
        stopTimers()
        aiToken++
        teamLevels = cp.teamLevels.toIntArray()
        for (s in 0..3) {
            hands[s].clear()
            hands[s].addAll(cp.hands[s])
            playedCards[s] = cp.playedCards[s]?.toList()
            lastPlayedCards[s] = playedCards[s]
            passedFlags[s] = cp.passedFlags[s]
        }
        finishOrder.clear()
        finishOrder.addAll(cp.finishOrder.filter { it in 0..3 }.distinct().take(3))
        turn = if (cp.turn in 0..3) cp.turn else 0
        lastPlayer = cp.lastPlayer
        lastCombo = if (lastPlayer in 0..3) playedCards[lastPlayer]?.let {
            GuandanRules.analyzeCombo(it, currentLevelRank)
        } else null
        roundOver = cp.phase == "over"
        waitingSync = false
        selectedIds = emptySet()
        autoPlay = false
        pendingOutcome = null
        pendingReturnTargets.clear()
        myBombs = 0
        bannerText = null
        highlightKind = ""
        highlightIndex = 0
        syncSeq = 0
        lastSyncId = 0L
        finishedSyncSeq = -1L
        lastOutcomeDesc = ""
        lastOutcomeWinTeam = -1
        lastOutcomeGain = 0
        refreshProfile()
        renderAll()
        scheduleAiIfNeeded()
        return true
    }
}
