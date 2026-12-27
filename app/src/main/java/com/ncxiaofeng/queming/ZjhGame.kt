package com.ncxiaofeng.queming

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

data class ZjhEval(val cat: Int, val name: String, val score: Long)

object ZjhRules {
    fun rankValue(rank: Int): Int = if (rank == 15) 2 else rank
    private fun zjhRank(rank: Int): Int = rankValue(rank)

    fun eval(cards: List<PlayingCard>): ZjhEval {
        val s = cards.sortedByDescending { zjhRank(it.rank) }
        val r = s.map { zjhRank(it.rank) }
        val sameSuit = s[0].suit == s[1].suit && s[1].suit == s[2].suit
        val wheelStraight = r[0] == 14 && r[1] == 3 && r[2] == 2
        val straight = (r[0] == r[1] + 1 && r[1] == r[2] + 1) || wheelStraight
        val triple = r[0] == r[1] && r[1] == r[2]
        val pair = r[0] == r[1] || r[1] == r[2]
        val (cat, name) = when {
            triple -> 5 to "豹子！"
            sameSuit && straight -> 4 to "顺金！"
            sameSuit -> 3 to "金花！"
            straight -> 2 to "顺子"
            pair -> 1 to "对子"
            else -> 0 to "单张"
        }
        // A-3-2 顺子/顺金按 3-2-1 计分；对子先比对子点数再比单张散牌，避免倒挂
        val cmp = when {
            (cat == 2 || cat == 4) && wheelStraight -> listOf(3, 2, 1)
            cat == 1 -> if (r[0] == r[1]) listOf(r[0], r[2], 0) else listOf(r[1], r[0], 0)
            else -> r
        }
        val score = cat * 1_000_000L + cmp[0] * 10_000L + cmp[1] * 100L + cmp[2]
        return ZjhEval(cat, name, score)
    }

    /** 不同花色的 2-3-5 散牌（金花不算）：唯一克制豹子的特殊牌型。 */
    fun isSpecial235(cards: List<PlayingCard>): Boolean {
        if (cards.size != 3 || eval(cards).cat != 0) return false
        val ranks = cards.map { zjhRank(it.rank) }.sorted()
        if (ranks != listOf(2, 3, 5)) return false
        return cards.map { it.suit }.toSet().size > 1
    }

    /**
     * 1v1 比牌：>0 表示 a 胜，<0 表示 b 胜，0 为平局。
     * 不同花色 235 仅对豹子（cat == 5）胜出；对阵其他牌型仍按普通最小散牌计分。
     */
    fun compareHands(a: List<PlayingCard>, b: List<PlayingCard>): Int {
        val ea = eval(a)
        val eb = eval(b)
        val a235 = isSpecial235(a)
        val b235 = isSpecial235(b)
        return when {
            a235 && eb.cat == 5 -> 1
            b235 && ea.cat == 5 -> -1
            else -> ea.score.compareTo(eb.score)
        }
    }

    /**
     * 多人摊牌结算（含三人全摊牌）返回胜者座位号。
     * 235 与豹子同时出现时先由 235 淘汰豹子，余下牌型按传统顺位比较；
     * 若余下仅剩 235，则 235 胜出。
     */
    fun resolveShowdown(hands: List<List<PlayingCard>>, folded: BooleanArray? = null): Int {
        val active = hands.indices.filter { folded == null || !folded[it] }
        require(active.isNotEmpty()) { "摊牌至少需要一名未弃牌玩家" }
        val evals = active.associateWith { eval(hands[it]) }
        val triples = active.filter { evals.getValue(it).cat == 5 }
        val special235 = active.filter { isSpecial235(hands[it]) }
        val contenders = if (triples.isNotEmpty() && special235.isNotEmpty()) {
            active - triples.toSet()
        } else {
            active
        }
        return contenders.maxByOrNull { evals.getValue(it).score }!!
    }
}

class ZjhTableView(
    context: Context,
    private val getNickname: () -> String,
    private val getCoins: () -> Int = { 10000 },
    private val onBackLobby: () -> Unit = {},
    private val getPeerNames: () -> List<String> = { emptyList() },
    private val isOnline: () -> Boolean = { false },
    private val isHost: () -> Boolean = { false },
    private val onSendGameAction: (JSONObject) -> Unit = {},
    private val onToast: (String) -> Unit = {},
    private val onGameOver: (won: Boolean, desc: String, delta: Int) -> Unit
) : LinearLayout(context) {

    private val hands = Array(3) { listOf<PlayingCard>() }
    private val bets = IntArray(3) { 100 }
    private val looked = BooleanArray(3)
    private val folded = BooleanArray(3)
    private var pot = 300
    private var unitBet = 100
    private var round = 1
    private var over = false
    private var turn = 0
    private var waitingSync = false
    private var syncSeq = 0
    private var lastSyncId = 0L
    private var finishedSyncSeq = -1L
    private var winnerSeat = -1
    private var resultDesc = ""
    private var pendingDealAnim = false
    private val handler = Handler(Looper.getMainLooper())
    private var aiToken = 0
    /** 本局轻量牌谱步进流（仅终局写入 .qmr，不参与任何玩法/联机/存档协议） */
    private val replaySteps = mutableListOf<ReplayStep>()

    private val btnMute = TextView(context)
    private val tvRound = TextView(context)

    private val tvOpp1Name = TextView(context)
    private val tvOpp1Status = TextView(context)
    private val tvOpp1Bet = TextView(context)
    private val opp1Cards = LinearLayout(context)

    private val tvOpp2Name = TextView(context)
    private val tvOpp2Status = TextView(context)
    private val tvOpp2Bet = TextView(context)
    private val opp2Cards = LinearLayout(context)

    private val tvPot = TextView(context)
    private val tvLog = TextView(context)

    private val playerCards = LinearLayout(context)
    private val tvPlayerType = TextView(context)

    private val playerAvatar = AvatarView(context)
    private val tvFooterPlayer = TextView(context)
    private val tvFooterCoins = TextView(context)

    private lateinit var btnLook: TextView
    private lateinit var btnCall: TextView
    private lateinit var btnRaise: TextView
    private lateinit var btnCompare: TextView
    private lateinit var btnFold: TextView

    private val topBar = LinearLayout(context)
    private val arena = LinearLayout(context)
    private val playerZone = LinearLayout(context)
    private val footerBar = LinearLayout(context)
    private val topBarBasePadH = context.dp(10)
    private val arenaBasePadH = context.dp(10)
    private val playerZoneBasePadH = context.dp(10)
    private val footerBasePadH = context.dp(12)
    private var safeLeft = 0
    private var safeRight = 0

    /** 横屏挖孔安全区：根节点与绿绒/底栏背景全出血，仅内部文字与按钮安全避让。 */
    fun setSafeAreaInsets(left: Int, right: Int) {
        safeLeft = left.coerceAtLeast(0)
        safeRight = right.coerceAtLeast(0)
        setPadding(0, 0, 0, 0)
        topBar.setPadding(topBarBasePadH + safeLeft, context.dp(5), topBarBasePadH + safeRight, context.dp(3))
        arena.setPadding(arenaBasePadH + safeLeft, context.dp(4), arenaBasePadH + safeRight, context.dp(4))
        playerZone.setPadding(playerZoneBasePadH + safeLeft, context.dp(2), playerZoneBasePadH + safeRight, context.dp(5))
        footerBar.setPadding(footerBasePadH + safeLeft, context.dp(4), footerBasePadH + safeRight, context.dp(4))
    }

    init {
        orientation = VERTICAL
        setPadding(0, 0, 0, 0)
        background = context.gradBg(0xFF145944.toInt(), 0xFF0A3226.toInt(), 0, 0x44D4AF37, 0)

        fun compactBtn(label: String, style: String, spSize: Float, onClick: () -> Unit): TextView =
            context.makeStyledButton(label, style, spSize, onClick).apply {
                setPadding(context.dp(9), context.dp(4), context.dp(9), context.dp(4))
                includeFontPadding = false
                minHeight = 0
                minimumHeight = 0
            }

        // 1. 顶部精简栏：[🏠] [🔊/🔇] [❓] [欢乐炸金花] [第 X/10 轮 · 单注 XXX] --- [重开]
        topBar.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(topBarBasePadH, context.dp(5), topBarBasePadH, context.dp(3))
        }
        val btnHome = compactBtn("🏠", "dark", 11f) { onBackLobby() }
        btnMute.apply {
            text = if (SoundFx.muted) "🔇" else "🔊"
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(context.dp(7), context.dp(4), context.dp(7), context.dp(4))
            includeFontPadding = false
            background = context.roundBg(0x66000000, 10, 0x55D4AF37, 1)
            setOnClickListener {
                SoundFx.muted = !SoundFx.muted
                text = if (SoundFx.muted) "🔇" else "🔊"
            }
        }
        val tvTitle = TextView(context).apply {
            text = "欢乐炸金花"
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(8), context.dp(3), context.dp(8), context.dp(3))
            background = context.roundBg(Palette.BLACK_ALPHA, 99, 0x66D4AF37, 1)
        }
        tvRound.apply {
            setTextColor(0xFFFDE047.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(8), context.dp(3), context.dp(8), context.dp(3))
            background = context.roundBg(0x33D4AF37, 99, 0x55D4AF37, 1)
        }
        val btnRestart = compactBtn("重开", "dark", 10.5f) { startGame() }

        topBar.addView(btnHome)
        topBar.addView(btnMute, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        topBar.addView(compactBtn("❓", "dark", 11f) {
            GameTutorialUi.showModeTutorial(context, "zjh-classic")
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        topBar.addView(tvTitle, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
        topBar.addView(tvRound, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(5) })
        topBar.addView(View(context), LayoutParams(0, 1, 1f))
        topBar.addView(btnRestart)
        addView(topBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // 2. 中间三栏牌桌区（weight = 1f）：[龙哥] | [总奖池 + 日志] | [十三妹]
        arena.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(arenaBasePadH, context.dp(4), arenaBasePadH, context.dp(4))
        }

        fun makeOppPanel(
            tvName: TextView,
            avatarPreset: Int,
            tvStatus: TextView,
            tvBet: TextView,
            cardBox: LinearLayout
        ): LinearLayout = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(8), context.dp(7), context.dp(8), context.dp(7))
            background = context.roundBg(0x88061F17.toInt(), 12, 0x55D4AF37, 1)

            val header = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            header.addView(AvatarView(context, fixedPresetIdx = avatarPreset), LayoutParams(context.dp(34), context.dp(34)))

            val metaCol = LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(context.dp(7), 0, 0, 0)
            }
            val nameRow = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            tvName.apply {
                setTextColor(Palette.GOLD_LIGHT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, Typeface.BOLD)
                includeFontPadding = false
                isSingleLine = true
            }
            nameRow.addView(tvName)
            tvStatus.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                setTypeface(null, Typeface.BOLD)
                includeFontPadding = false
                isSingleLine = true
                setPadding(context.dp(5), context.dp(1), context.dp(5), context.dp(1))
            }
            nameRow.addView(tvStatus, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(5) })

            tvBet.apply {
                setTextColor(0xFFFCD34D.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                includeFontPadding = false
                isSingleLine = true
                setPadding(0, context.dp(3), 0, 0)
            }
            metaCol.addView(nameRow)
            metaCol.addView(tvBet)
            header.addView(metaCol)
            addView(header)

            cardBox.apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, context.dp(6), 0, 0)
            }
            addView(cardBox)
        }

        val leftOpp = makeOppPanel(tvOpp1Name, 2, tvOpp1Status, tvOpp1Bet, opp1Cards)
        val rightOpp = makeOppPanel(tvOpp2Name, 10, tvOpp2Status, tvOpp2Bet, opp2Cards)

        val centerCol = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(context.dp(8), 0, context.dp(8), 0)
        }
        tvPot.apply {
            setTextColor(0xFFFEF08A.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
            background = context.gradBg(0xAA3D240B.toInt(), 0xAA1D1105.toInt(), 14, Palette.GOLD_MAIN, 2)
        }
        tvLog.apply {
            setTextColor(Palette.TEXT_MAIN)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setPadding(context.dp(10), context.dp(4), context.dp(10), context.dp(4))
            background = context.roundBg(0x66000000, 99, 0x44D4AF37, 1)
        }
        centerCol.addView(tvPot, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        centerCol.addView(tvLog, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(7) })

        arena.addView(leftOpp, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        arena.addView(centerCol, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.15f))
        arena.addView(rightOpp, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(arena, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        // 3. 玩家手牌与操作区：手牌 + 牌型提示 + 单行紧凑操作按钮
        playerZone.apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(playerZoneBasePadH, context.dp(2), playerZoneBasePadH, context.dp(5))
        }
        val handRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
        }
        playerCards.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
        }
        tvPlayerType.apply {
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(context.dp(10), context.dp(5), context.dp(10), context.dp(5))
            background = context.roundBg(0x77051E16, 10, 0x66D4AF37, 1)
        }
        handRow.addView(playerCards)
        handRow.addView(tvPlayerType, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(10) })
        playerZone.addView(handRow)

        val actionRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, context.dp(6), 0, 0)
        }
        val gap = context.dp(6)
        btnLook = compactBtn("👁️ 看牌", "jade", 11.5f) { look() }
        btnCall = compactBtn("跟注 100", "gold", 11.5f) { call(false) }
        btnRaise = compactBtn("加注 200", "gold", 11.5f) { call(true) }
        btnCompare = compactBtn("⚔️ 比牌", "jade", 11.5f) { onCompareClick() }
        btnFold = compactBtn("弃牌", "crimson", 11.5f) { fold() }

        listOf(btnLook, btnCall, btnRaise, btnCompare, btnFold).forEachIndexed { idx, b ->
            b.setPadding(context.dp(11), context.dp(6), context.dp(11), context.dp(6))
            actionRow.addView(b, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                if (idx > 0) leftMargin = gap
            })
        }
        playerZone.addView(actionRow)
        addView(playerZone, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // 4. 底部满宽深色金边信息栏：左侧玩家头像+昵称+已下注，中间金豆余额，右侧规则提示
        footerBar.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(footerBasePadH, context.dp(4), footerBasePadH, context.dp(4))
            background = context.roundBg(0xCC061913.toInt(), 0, 0x55D4AF37, 1)
        }
        footerBar.addView(playerAvatar, LayoutParams(context.dp(24), context.dp(24)))
        tvFooterPlayer.apply {
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(6), 0, 0, 0)
        }
        tvFooterCoins.apply {
            setTextColor(0xFFFCD34D.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isSingleLine = true
            setPadding(context.dp(10), 0, context.dp(10), 0)
        }
        val tvRuleTip = TextView(context).apply {
            text = "豹子 > 顺金 > 金花 > 顺子 > 对子 ｜ 235 吃豹子"
            setTextColor(Palette.TEXT_SUB)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            includeFontPadding = false
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        footerBar.addView(tvFooterPlayer)
        footerBar.addView(View(context), LayoutParams(0, 1, 1f))
        footerBar.addView(tvFooterCoins)
        footerBar.addView(View(context), LayoutParams(0, 1, 1f))
        footerBar.addView(tvRuleTip)
        addView(footerBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun refreshProfile() {
        playerAvatar.refresh()
        if (hands[0].isNotEmpty()) renderAll()
    }

    /** 联机昵称与单机默认昵称统一走 OnlineSeatMapper，避免客户端昵称错位。 */
    private fun seatName(localSeat: Int): String = OnlineSeatMapper.seatDisplayName(
        localSeat = localSeat,
        isOnline = isOnline(),
        isHost = isHost(),
        myName = getNickname(),
        peers = getPeerNames(),
        defaultSeat1 = "龙哥",
        defaultSeat2 = "十三妹"
    )

    /** 牌桌左右面板对应的本地席位：客户端左=2(房主)、右=1(补位AI)；单机/房主维持左=1、右=2。 */
    private fun seatForPanel(panel: Int): Int =
        if (isOnline() && !isHost()) 2 - panel else panel + 1

    private fun panelIndexForSeat(seat: Int): Int = when (seat) {
        seatForPanel(0) -> 0
        seatForPanel(1) -> 1
        else -> seat
    }

    private fun finishWithReplay(won: Boolean, desc: String, delta: Int) {
        ReplayStore.save(context, "zjh-classic", won, delta, desc, replaySteps)
        onGameOver(won, desc, delta)
    }

    private fun canAct(): Boolean = !over && !waitingSync && !folded[0] && turn == 0
    private fun canLook(): Boolean = !over && !waitingSync && !folded[0] && !looked[0]

    fun startGame() {
        handler.removeCallbacksAndMessages(null)
        replaySteps.clear()
        aiToken++
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        syncSeq = 0
        lastSyncId = 0L
        finishedSyncSeq = -1L
        winnerSeat = -1
        resultDesc = ""
        for (i in 0..2) { hands[i] = emptyList(); bets[i] = 100; looked[i] = false; folded[i] = false }
        pot = 300; unitBet = 100; round = 1; over = false; turn = 0
        pendingDealAnim = false

        if (isOnline() && !isHost()) {
            // 开局零竞态：客户端绝不本地洗牌/跑 AI，只清空旧牌桌并请求房主权威快照
            waitingSync = true
            tvLog.text = "📡 等待房主发牌同步..."
            renderAll()
            onSendGameAction(JSONObject().apply { put("action", "zjh_sync_req") })
            return
        }
        waitingSync = false
        val deck = CardRules.createDeck(false).shuffled()
        hands[0] = deck.subList(0, 3)
        hands[1] = deck.subList(3, 6)
        hands[2] = deck.subList(6, 9)
        pendingDealAnim = true
        SoundFx.chip()
        tvLog.text = "底注已下，轮到你行动"
        renderAll()
        if (isOnline() && isHost()) broadcastDealSnapshot()
    }

    private fun look() {
        if (isOnline() && !isHost()) {
            if (!canLook()) return
            sendActionReq("look")
            return
        }
        if (isOnline()) {
            if (!canLook()) return
            executeHostAction(0, "look")
            return
        }
        if (over || looked[0]) return
        looked[0] = true
        replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_LOOK, 0))
        SoundFx.card()
        tvLog.text = "你查看了手牌：${ZjhRules.eval(hands[0]).name}"
        renderAll()
    }

    private fun call(raise: Boolean) {
        if (isOnline() && !isHost()) {
            if (!canAct()) return
            sendActionReq(if (raise) "raise" else "call")
            return
        }
        if (isOnline()) {
            if (!canAct()) return
            executeHostAction(0, if (raise) "raise" else "call")
            return
        }
        if (over) return
        turn = 1
        if (raise) unitBet = minOf(800, unitBet * 2)
        replaySteps.add(ReplayStep(
            0,
            if (raise) ReplayCodec.ACTION_RAISE else ReplayCodec.ACTION_CALL,
            if (raise) unitBet else if (looked[0]) 1 else 0
        ))
        val cost = if (looked[0]) unitBet * 2 else unitBet
        bets[0] += cost; pot += cost
        SoundFx.chip()
        tvLog.text = if (raise) "你加注至单注 $unitBet，等待对手行动..." else "你跟注 $cost，等待对手行动..."
        renderAll()
        runAiTurns()
    }

    private fun fold() {
        if (isOnline() && !isHost()) {
            if (!canAct()) return
            sendActionReq("fold")
            return
        }
        if (isOnline()) {
            if (!canAct()) return
            executeHostAction(0, "fold")
            return
        }
        if (over) return
        handler.removeCallbacksAndMessages(null)
        aiToken++
        folded[0] = true; over = true; turn = -1
        replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_FOLD, 0))
        renderAll()
        SoundFx.lose()
        finishWithReplay(false, "你选择了弃牌止损。", -bets[0])
    }

    /** 点击「⚔️ 比牌」：两名未弃牌对手时弹窗指定 1v1 目标，仅剩一名则直接比牌。 */
    private fun onCompareClick() {
        if (isOnline()) {
            if (!canAct()) return
        } else if (over || folded[0]) return
        val targets = (1..2).filter { !folded[it] }.sortedBy { panelIndexForSeat(it) }
        if (targets.isEmpty()) return
        if (targets.size == 1) {
            resolveCompare(0, targets[0])
            return
        }
        // 复用全应用统一国风弹窗工厂（深绿金边卡片 + 金色标题栏 + 统一按钮栏）
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(4))
        }
        box.addView(TextView(context).apply {
            text = "与所选对手各投入双倍当前注额，胜者留局、败者弃牌"
            setTextColor(Palette.TEXT_SUB)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, context.dp(10))
        })

        lateinit var dlg: Dialog
        targets.forEach { seat ->
            val name = seatName(seat)
            box.addView(context.makeStyledButton("⚔️ 与 $name 比牌", "gold", 13f) {
                dlg.dismiss()
                resolveCompare(0, seat)
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = context.dp(7) })
        }

        dlg = context.createQuemingDialog(
            title = "⚔️ 指定 1v1 比牌对手",
            contentView = box,
            negativeText = "取消"
        )
    }

    /** 1v1 指定比牌：双方各扣除双倍当前注额，统一走 compareHands（含 235 吃豹子）。 */
    private fun resolveCompare(seatA: Int, seatB: Int) {
        if (over || folded[seatA] || folded[seatB] || seatA == seatB) return
        if (isOnline() && !isHost() && seatA == 0) {
            if (!canAct()) return
            sendActionReq("compare", seatB)
            return
        }
        if (isOnline()) {
            if (turn != seatA) return
            executeHostAction(seatA, "compare", seatB)
            return
        }
        handler.removeCallbacksAndMessages(null)
        aiToken++
        val costA = (if (looked[seatA]) unitBet * 2 else unitBet) * 2
        val costB = (if (looked[seatB]) unitBet * 2 else unitBet) * 2
        bets[seatA] += costA; pot += costA
        bets[seatB] += costB; pot += costB
        looked[seatA] = true; looked[seatB] = true
        val cmp = ZjhRules.compareHands(hands[seatA], hands[seatB])
        val winner = if (cmp >= 0) seatA else seatB
        val loser = if (cmp >= 0) seatB else seatA
        replaySteps.add(ReplayStep(seatA, ReplayCodec.ACTION_COMPARE, seatB + 1))
        folded[loser] = true
        val wEv = ZjhRules.eval(hands[winner])
        val lEv = ZjhRules.eval(hands[loser])
        tvLog.text = "⚔️ ${seatName(winner)}【${wEv.name}】 胜 ${seatName(loser)}【${lEv.name}】，${seatName(loser)} 弃牌"
        SoundFx.card(); TableFx.vibrate(context, winner == 0)
        if (winner == 0) SoundFx.win() else SoundFx.lose()
        renderAll()
        if (folded[0]) {
            over = true; turn = -1
            renderAll()
            finishWithReplay(false, "${tvLog.text}\n你比牌落败，止损离场。", -bets[0])
            return
        }
        if ((0..2).count { !folded[it] } == 1) {
            over = true; turn = -1
            renderAll()
            SoundFx.win()
            finishWithReplay(true, "${tvLog.text}\n你独揽奖池！", pot - bets[0])
            return
        }
        round++
        if (round > 10) { showdown(false); return }
        runAiTurns()
    }

    /** 顺序调度未弃牌 AI 的 ZjhAi 决策，并在本轮结束后进入下一轮（仅单机）。 */
    private fun runAiTurns() {
        if (over) return
        val token = ++aiToken
        val order = (0..2).filter { it != 0 && !folded[it] }
        turn = order.firstOrNull() ?: 0
        fun step(idx: Int) {
            if (over || token != aiToken) return
            if (idx >= order.size) {
                round++
                if ((0..2).count { !folded[it] } <= 1) { finishByFold(); return }
                if (round > 10) { showdown(false); return }
                turn = 0
                renderAll()
                return
            }
            handler.postDelayed({
                if (over || token != aiToken) return@postDelayed
                aiAct(order[idx]) { step(idx + 1) }
            }, 260L)
        }
        step(0)
    }

    private fun aiAct(seat: Int, onDone: () -> Unit) {
        if (over || folded[seat]) return
        val dec = ZjhAi.decideAction(
            hand = hands[seat],
            looked = looked[seat],
            round = round,
            unitBet = unitBet,
            pot = pot,
            aliveCount = (0..2).count { !folded[it] },
            rng = Random
        )
        val name = seatName(seat)
        when (dec.action) {
            ZjhAiAction.FOLD -> {
                folded[seat] = true
                replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_FOLD, 0))
                SoundFx.lose()
                tvLog.text = "$name 弃牌（${dec.note}）"
                renderAll()
                if ((0..2).count { !folded[it] } <= 1) finishByFold() else onDone()
            }
            ZjhAiAction.LOOK_AND_CALL -> {
                looked[seat] = true
                replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_LOOK, 0))
                replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_CALL, 1))
                val cost = unitBet * 2
                bets[seat] += cost; pot += cost
                SoundFx.card()
                tvLog.text = "$name 看牌并跟注 $cost"
                renderAll()
                onDone()
            }
            ZjhAiAction.CALL -> {
                replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_CALL, if (looked[seat]) 1 else 0))
                val cost = if (looked[seat]) unitBet * 2 else unitBet
                bets[seat] += cost; pot += cost
                SoundFx.chip()
                tvLog.text = "$name ${if (looked[seat]) "跟注" else "闷跟"} $cost"
                renderAll()
                onDone()
            }
            ZjhAiAction.RAISE -> {
                val next = minOf(800, unitBet * 2)
                unitBet = next
                replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_RAISE, next))
                val cost = if (looked[seat]) next * 2 else next
                bets[seat] += cost; pot += cost
                SoundFx.chip()
                tvLog.text = "$name 加注至单注 $next（投入 $cost）"
                renderAll()
                onDone()
            }
            ZjhAiAction.COMPARE -> {
                val target = (0..2).filter { it != seat && !folded[it] }.randomOrNull(Random)
                if (target == null) onDone() else resolveCompare(seat, target)
            }
        }
    }

    private fun finishByFold() {
        if (over) return
        val alive = (0..2).filter { !folded[it] }
        if (alive.size != 1) return
        over = true; turn = -1
        renderAll()
        if (alive[0] == 0) {
            SoundFx.win()
            finishWithReplay(true, "对手全部弃牌，你独揽奖池！", pot - bets[0])
        } else {
            SoundFx.lose()
            finishWithReplay(false, "你已弃牌，本局结束。", -bets[0])
        }
    }

    private fun showdown(allOppFolded: Boolean) {
        if (over) return
        over = true; turn = -1
        for (i in 0..2) looked[i] = true
        renderAll()
        if (allOppFolded) {
            SoundFx.win()
            finishWithReplay(true, "对手全部弃牌，你独揽奖池！", pot - bets[0])
            return
        }
        val evals = (0..2).map { ZjhRules.eval(hands[it]) }
        val winSeat = ZjhRules.resolveShowdown(hands.toList(), folded)
        replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_SHOWDOWN, winSeat))
        val won = winSeat == 0
        val delta = if (won) pot - bets[0] else -bets[0]
        if (won) SoundFx.win() else SoundFx.lose()
        val desc = "你【${evals[0].name}】 vs ${seatName(1)}【${evals[1].name}】 vs ${seatName(2)}【${evals[2].name}】\n${seatName(winSeat)} 获胜！"
        finishWithReplay(won, desc, delta)
    }

    // ---------------- 联机：客户端请求 / 房主权威推进与快照 ----------------

    /** 客户端把本地操作请求发给房主，所有席位字段统一转换为房主绝对席位。 */
    private fun sendActionReq(op: String, targetLocal: Int = -1) {
        onSendGameAction(JSONObject().apply {
            put("action", "zjh_action_req")
            put("op", op)
            put("seat", OnlineSeatMapper.localToHost(0, false, 3))
            if (op == "compare" && targetLocal in 1..2) {
                put("target", OnlineSeatMapper.zjhCompareTargetToHost(targetLocal, false, 3))
            }
        })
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
            put("action", "zjh_sync")
            put("seq", seq); put("syncId", seq.toLong()); put("reset", seq == 1)
            put("hands", JSONArray().apply { for (i in 0..2) put(enc(hands[i])) })
            put("bets", JSONArray().apply { for (i in 0..2) put(bets[i]) })
            put("looked", JSONArray().apply { for (i in 0..2) put(looked[i]) })
            put("folded", JSONArray().apply { for (i in 0..2) put(folded[i]) })
            put("pot", pot)
            put("unitBet", unitBet)
            put("round", round)
            put("turn", turn)
            put("over", over)
            put("winnerSeat", if (over) winnerSeat else -1)
            put("log", tvLog.text.toString())
            put("resultDesc", resultDesc)
        })
    }

    fun onRemoteGameAction(obj: JSONObject) {
        when (obj.optString("action")) {
            "zjh_sync_req" -> if (isHost()) broadcastDealSnapshot()
            "zjh_sync" -> if (!isHost()) applyAuthoritativeSnapshot(obj)
            "zjh_action_req" -> if (isHost()) handleRemoteAction(obj)
        }
    }

    /** 房主校验远端真人（房主席位 1）的操作请求并权威执行，绝不代打。 */
    private fun handleRemoteAction(obj: JSONObject) {
        if (!isOnline() || !isHost() || over || waitingSync) return
        val reqSeat = OnlineSeatMapper.hostToLocal(obj.optInt("seat", -1), true, 3)
        if (reqSeat != 1 || folded[1]) return
        val op = obj.optString("op")
        when (op) {
            "look" -> {
                if (looked[1]) return
                executeHostAction(1, "look")
            }
            "call", "raise", "fold" -> {
                if (turn != 1) return
                executeHostAction(1, op)
            }
            "compare" -> {
                if (turn != 1) return
                val target = obj.optInt("target", -1)
                if (target !in 0..2 || target == 1 || folded[target]) return
                executeHostAction(1, "compare", target)
            }
            else -> return
        }
    }

    /** 房主权威执行单个动作（房主席位坐标系），状态变更后推进轮次或结算并广播。 */
    private fun executeHostAction(seat: Int, op: String, target: Int = -1, aiNote: String? = null) {
        if (over || folded[seat]) return
        val name = seatName(seat)
        when (op) {
            "look" -> {
                if (looked[seat]) return
                looked[seat] = true
                replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_LOOK, 0))
                SoundFx.card()
                tvLog.text = if (seat == 0) "你查看了手牌：${ZjhRules.eval(hands[seat]).name}" else "$name 查看了手牌"
                renderAll()
                broadcastDealSnapshot()
            }
            "call", "raise", "look_and_call" -> {
                if (turn != seat) return
                if (op == "raise") unitBet = minOf(800, unitBet * 2)
                if (op == "look_and_call") {
                    looked[seat] = true
                    replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_LOOK, 0))
                }
                replaySteps.add(ReplayStep(
                    seat,
                    if (op == "raise") ReplayCodec.ACTION_RAISE else ReplayCodec.ACTION_CALL,
                    if (op == "raise") unitBet else if (looked[seat]) 1 else 0
                ))
                val cost = if (looked[seat]) unitBet * 2 else unitBet
                bets[seat] += cost; pot += cost
                SoundFx.chip()
                tvLog.text = when (op) {
                    "look_and_call" -> "$name 看牌并跟注 $cost"
                    "raise" -> if (seat == 0) "你加注至单注 $unitBet，等待对手行动..." else "$name 加注至单注 $unitBet（投入 $cost）"
                    else -> if (seat == 0) "你跟注 $cost，等待对手行动..." else "$name ${if (looked[seat]) "跟注" else "闷跟"} $cost"
                }
                renderAll()
                advanceHostTurn(seat)
            }
            "fold" -> {
                if (turn != seat) return
                folded[seat] = true
                replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_FOLD, 0))
                SoundFx.lose()
                tvLog.text = aiNote?.let { "$name 弃牌（$it）" }
                    ?: if (seat == 0) "你选择了弃牌止损。" else "$name 弃牌"
                renderAll()
                advanceHostTurn(seat)
            }
            "compare" -> {
                if (turn != seat || target !in 0..2 || target == seat || folded[target]) return
                val costA = (if (looked[seat]) unitBet * 2 else unitBet) * 2
                val costB = (if (looked[target]) unitBet * 2 else unitBet) * 2
                bets[seat] += costA; pot += costA
                bets[target] += costB; pot += costB
                looked[seat] = true; looked[target] = true
                val cmp = ZjhRules.compareHands(hands[seat], hands[target])
                val winner = if (cmp >= 0) seat else target
                val loser = if (cmp >= 0) target else seat
                replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_COMPARE, target + 1))
                folded[loser] = true
                val wEv = ZjhRules.eval(hands[winner])
                val lEv = ZjhRules.eval(hands[loser])
                tvLog.text = "⚔️ ${seatName(winner)}【${wEv.name}】 胜 ${seatName(loser)}【${lEv.name}】，${seatName(loser)} 弃牌"
                SoundFx.card(); TableFx.vibrate(context, winner == 0)
                if (winner == 0) SoundFx.win() else SoundFx.lose()
                renderAll()
                advanceHostTurn(seat)
            }
        }
    }

    /** 房主权威轮转：终局判定、跨轮递增，再交由 AI / 远端真人 / 房主自己行动。 */
    private fun advanceHostTurn(from: Int) {
        if (over) return
        val alive = (0..2).filter { !folded[it] }
        if (alive.size <= 1) {
            val winner = alive.firstOrNull() ?: -1
            val desc = when {
                winner == 0 -> "对手全部弃牌，你独揽奖池！"
                folded[0] -> "你已弃牌，本局结束。"
                else -> "${seatName(winner)} 获胜，你本局落败。"
            }
            finishOnlineGame(winner, desc)
            return
        }
        // 从 from 向后找到第一个未弃牌席位
        var cur = from
        for (step in 1..3) {
            val candidate = OnlineSeatMapper.nextHostSeat(from + step - 1, 3)
            if (!folded[candidate]) { cur = candidate; break }
        }
        if (cur <= from) round++
        if (round > 10) { performOnlineShowdown(); return }
        turn = cur
        when {
            OnlineSeatMapper.isHostAiSeat(turn, true, 3) -> scheduleHostAiTurn()
            OnlineSeatMapper.isRemoteHumanSeat(turn, true, 3) -> {
                tvLog.text = "等待 ${seatName(1)} 行动..."
                renderAll()
                broadcastDealSnapshot()
            }
            else -> {
                tvLog.text = "轮到你行动"
                renderAll()
                broadcastDealSnapshot()
            }
        }
    }

    /** 房主唯一调度补位 AI（房主席位 2），绝不驱动远端真人。 */
    private fun scheduleHostAiTurn() {
        val token = ++aiToken
        handler.postDelayed({
            if (over || token != aiToken || !isOnline() || !isHost() || turn != 2 || folded[2]) return@postDelayed
            aiActOnline(2)
        }, 260L)
    }

    private fun aiActOnline(seat: Int) {
        if (over || folded[seat]) return
        val dec = ZjhAi.decideAction(
            hand = hands[seat],
            looked = looked[seat],
            round = round,
            unitBet = unitBet,
            pot = pot,
            aliveCount = (0..2).count { !folded[it] },
            rng = Random
        )
        when (dec.action) {
            ZjhAiAction.FOLD -> executeHostAction(seat, "fold", aiNote = dec.note)
            ZjhAiAction.LOOK_AND_CALL -> executeHostAction(seat, "look_and_call")
            ZjhAiAction.CALL -> executeHostAction(seat, "call")
            ZjhAiAction.RAISE -> executeHostAction(seat, "raise")
            ZjhAiAction.COMPARE -> {
                val target = (0..2).filter { it != seat && !folded[it] }.randomOrNull(Random)
                if (target == null) advanceHostTurn(seat) else executeHostAction(seat, "compare", target)
            }
        }
    }

    private fun performOnlineShowdown() {
        if (over) return
        for (i in 0..2) looked[i] = true
        val alive = (0..2).filter { !folded[it] }
        val winSeat = if (alive.size == 1) alive[0] else ZjhRules.resolveShowdown(hands.toList(), folded)
        replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_SHOWDOWN, winSeat))
        val evals = (0..2).map { ZjhRules.eval(hands[it]) }
        val desc = "你【${evals[0].name}】 vs ${seatName(1)}【${evals[1].name}】 vs ${seatName(2)}【${evals[2].name}】\n${seatName(winSeat)} 获胜！"
        finishOnlineGame(winSeat, desc)
    }

    private fun finishOnlineGame(winner: Int, desc: String) {
        if (over) return
        handler.removeCallbacksAndMessages(null)
        aiToken++
        over = true; turn = -1
        winnerSeat = winner
        resultDesc = desc
        for (i in 0..2) looked[i] = true
        renderAll()
        val won = winner == 0
        if (won) SoundFx.win() else SoundFx.lose()
        finishWithReplay(won, desc, if (won) pot - bets[0] else -bets[0])
        broadcastDealSnapshot()
    }

    /** 客户端按 OnlineSeatMapper 将房主绝对席位映射为本地席位，完整覆盖本地牌桌状态。 */
    private fun applyAuthoritativeSnapshot(obj: JSONObject) {
        if (isHost()) return
        val sid = obj.optLong("seq", obj.optLong("syncId", 0L))
        val isReset = obj.optBoolean("reset", false)
        if (sid <= 0L || (!isReset && sid <= lastSyncId)) return
        lastSyncId = sid
        val wasWaiting = waitingSync
        handler.removeCallbacksAndMessages(null)
        aiToken++
        fun dec(arr: JSONArray?): List<PlayingCard> {
            val out = mutableListOf<PlayingCard>()
            if (arr != null) for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(PlayingCard(o.getInt("id"), o.getInt("r"), o.getString("s"), o.getBoolean("red")))
            }
            return out
        }
        fun mapSeat(hostSeat: Int): Int = OnlineSeatMapper.hostToLocal(hostSeat, false, 3)
        val handsArr = obj.optJSONArray("hands")
        val betsArr = obj.optJSONArray("bets")
        val lookedArr = obj.optJSONArray("looked")
        val foldedArr = obj.optJSONArray("folded")
        for (h in 0..2) {
            val local = mapSeat(h)
            hands[local] = dec(handsArr?.optJSONArray(h))
            bets[local] = betsArr?.optInt(h, bets[local]) ?: bets[local]
            looked[local] = lookedArr?.optBoolean(h, false) ?: false
            folded[local] = foldedArr?.optBoolean(h, false) ?: false
        }
        pot = obj.optInt("pot", pot)
        unitBet = obj.optInt("unitBet", unitBet)
        round = obj.optInt("round", round)
        val hostTurn = obj.optInt("turn", -1)
        turn = if (hostTurn in 0..2) mapSeat(hostTurn) else -1
        over = obj.optBoolean("over", false)
        waitingSync = false
        pendingDealAnim = false
        resultDesc = obj.optString("resultDesc", "")
        val hostWinner = obj.optInt("winnerSeat", -1)
        val winner = if (hostWinner in 0..2) mapSeat(hostWinner) else -1
        tvLog.text = if (turn == 0 && !over) "轮到你行动" else obj.optString("log", tvLog.text.toString())
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        renderAll()
        if (wasWaiting) onToast("📡 已与房主同步牌局")
        if (over && winner in 0..2 && sid != finishedSyncSeq) {
            finishedSyncSeq = sid
            val won = winner == 0
            val desc = if (resultDesc.contains(" vs ") && hands.all { it.size == 3 }) {
                val evals = (0..2).map { ZjhRules.eval(hands[it]) }
                "你【${evals[0].name}】 vs ${seatName(1)}【${evals[1].name}】 vs ${seatName(2)}【${evals[2].name}】\n${seatName(winner)} 获胜！"
            } else if (won) {
                "对手全部弃牌，你独揽奖池！"
            } else {
                "${seatName(winner)} 获胜，你本局落败。"
            }
            val delta = if (won) pot - bets[0] else -bets[0]
            if (won) SoundFx.win() else SoundFx.lose()
            finishWithReplay(won, desc, delta)
        }
    }

    private fun styleOppStatus(tv: TextView, isFolded: Boolean, isLooked: Boolean) {
        when {
            isFolded -> {
                tv.text = "已弃牌"
                tv.setTextColor(0xFFFCA5A5.toInt())
                tv.background = context.roundBg(0x667B141A, 99, 0x88FCA5A5.toInt(), 1)
            }
            isLooked -> {
                tv.text = "已看牌"
                tv.setTextColor(0xFFFEF08A.toInt())
                tv.background = context.roundBg(0x44D4AF37, 99, 0x88FACC15.toInt(), 1)
            }
            else -> {
                tv.text = "暗牌"
                tv.setTextColor(0xFF6EE7B7.toInt())
                tv.background = context.roundBg(0x55064E3B, 99, 0x666EE7B7, 1)
            }
        }
    }

    private fun renderMiniCards(
        box: LinearLayout,
        cards: List<PlayingCard>,
        reveal: Boolean,
        big: Boolean,
        animateDeal: Boolean = false,
        seatOffset: Int = 0
    ) {
        box.removeAllViews()
        val w = context.dp(if (big) 50 else 34)
        val h = context.dp(if (big) 70 else 48)
        val spacing = context.dp(if (big) 7 else 4)
        val interp = DecelerateInterpolator(1.5f)
        cards.forEachIndexed { idx, c ->
            val v = PlayingCardView(context, c, faceDown = !reveal, compact = !big).apply {
                elevation = context.dp(if (big) 3 else 1).toFloat()
            }
            box.addView(v, LayoutParams(w, h).apply { if (idx > 0) leftMargin = spacing })
            if (animateDeal) {
                v.alpha = 0f
                v.scaleX = 0.45f
                v.scaleY = 0.45f
                v.translationY = if (big) -context.dp(48).toFloat() else context.dp(36).toFloat()
                v.rotation = -10f + idx * 10f
                val delay = (idx * 3 + seatOffset) * 55L
                v.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .rotation(0f)
                    .setStartDelay(delay)
                    .setDuration(240L)
                    .setInterpolator(interp)
                    .withStartAction { if (seatOffset == 0) SoundFx.card() }
                    .start()
            }
        }
    }

    private fun renderAll() {
        val leftSeat = seatForPanel(0)
        val rightSeat = seatForPanel(1)
        tvRound.text = "第 ${minOf(10, round)}/10 轮 · 单注 $unitBet"
        tvOpp1Name.text = seatName(leftSeat)
        tvOpp2Name.text = seatName(rightSeat)
        styleOppStatus(tvOpp1Status, folded[leftSeat], looked[leftSeat])
        styleOppStatus(tvOpp2Status, folded[rightSeat], looked[rightSeat])
        tvOpp1Bet.text = "已注 ${bets[leftSeat]}"
        tvOpp2Bet.text = "已注 ${bets[rightSeat]}"
        tvPot.text = "💰 总奖池 $pot"

        val runDeal = pendingDealAnim
        pendingDealAnim = false
        renderMiniCards(opp1Cards, hands[leftSeat], over, false, runDeal, 1)
        renderMiniCards(opp2Cards, hands[rightSeat], over, false, runDeal, 2)
        renderMiniCards(playerCards, hands[0], looked[0] || over, true, runDeal, 0)

        val callCost = if (looked[0]) unitBet * 2 else unitBet
        val nextUnit = minOf(800, unitBet * 2)
        val raiseCost = if (looked[0]) nextUnit * 2 else nextUnit

        tvPlayerType.text = when {
            hands[0].isEmpty() -> "等待发牌"
            looked[0] || over -> "当前牌型\n${ZjhRules.eval(hands[0]).name}"
            else -> "暗牌闷打\n闷跟 $unitBet"
        }

        btnCall.text = "跟注 $callCost"
        btnRaise.text = "加注 $raiseCost"

        tvFooterPlayer.text = "${getNickname()} · 已注 ${bets[0]}"
        tvFooterCoins.text = "🪙 %,d".format(getCoins())

        val playerActive = !over && !waitingSync && !folded[0]
        val turnActive = playerActive && turn == 0
        btnLook.setEnabledStyled(playerActive && !looked[0])
        btnCall.setEnabledStyled(turnActive)
        btnRaise.setEnabledStyled(turnActive)
        btnCompare.setEnabledStyled(turnActive && (1..2).any { !folded[it] })
        btnFold.setEnabledStyled(turnActive)
    }

    /** 仅导出单机、未结束的炸金花快照；联机局或已结束局返回 null。 */
    fun exportCheckpoint(): ZjhCheckpoint? {
        if (isOnline() || over || hands[0].isEmpty()) return null
        return ZjhCheckpoint(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            mode = "zjh-classic",
            savedAtMs = System.currentTimeMillis(),
            hands = hands.map { it.toList() },
            bets = bets.toList(),
            looked = looked.toList(),
            folded = folded.toList(),
            pot = pot,
            unitBet = unitBet,
            round = round,
            log = tvLog.text.toString()
        )
    }

    /** 恢复断点并完整刷新三家手牌、下注、看牌/弃牌与操作栏。 */
    fun restoreCheckpoint(cp: GameCheckpoint): Boolean {
        if (isOnline() || cp !is ZjhCheckpoint || cp.mode != "zjh-classic") return false
        if (cp.hands.size != 3 || cp.bets.size != 3 || cp.looked.size != 3 || cp.folded.size != 3) return false
        handler.removeCallbacksAndMessages(null)
        aiToken++
        for (i in 0..2) {
            hands[i] = cp.hands[i].toList()
            bets[i] = cp.bets[i]
            looked[i] = cp.looked[i]
            folded[i] = cp.folded[i]
        }
        pot = cp.pot
        unitBet = cp.unitBet
        round = cp.round
        over = false
        turn = 0
        waitingSync = false
        winnerSeat = -1
        resultDesc = ""
        pendingDealAnim = false
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        tvLog.text = cp.log
        renderAll()
        return true
    }
}
