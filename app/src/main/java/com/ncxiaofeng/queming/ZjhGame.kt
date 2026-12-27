package com.ncxiaofeng.queming

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.random.Random

data class ZjhEval(val cat: Int, val name: String, val score: Long)

object ZjhRules {
    private fun zjhRank(rank: Int): Int = if (rank == 15) 2 else rank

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
}

class ZjhTableView(
    context: Context,
    private val getNickname: () -> String,
    private val getCoins: () -> Int = { 10000 },
    private val onBackLobby: () -> Unit = {},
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
    private var pendingDealAnim = false

    private val btnMute = TextView(context)
    private val tvRound = TextView(context)

    private val tvOpp1Status = TextView(context)
    private val tvOpp1Bet = TextView(context)
    private val opp1Cards = LinearLayout(context)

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

        // 1. 顶部精简栏：[🏠] [🔊/🔇] [欢乐炸金花] [第 X/10 轮 · 单注 XXX] --- [重开]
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
            name: String,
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
            nameRow.addView(TextView(context).apply {
                text = name
                setTextColor(Palette.GOLD_LIGHT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, Typeface.BOLD)
                includeFontPadding = false
                isSingleLine = true
            })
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

        val leftOpp = makeOppPanel("龙哥", 2, tvOpp1Status, tvOpp1Bet, opp1Cards)
        val rightOpp = makeOppPanel("十三妹", 10, tvOpp2Status, tvOpp2Bet, opp2Cards)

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
        btnCompare = compactBtn("⚔️ 比牌开牌", "jade", 11.5f) { showdown(false) }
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
            text = "豹子 > 顺金 > 金花 > 顺子 > 对子"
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

    fun startGame() {
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        val deck = CardRules.createDeck(false).shuffled()
        hands[0] = deck.subList(0, 3)
        hands[1] = deck.subList(3, 6)
        hands[2] = deck.subList(6, 9)
        for (i in 0..2) { bets[i] = 100; looked[i] = false; folded[i] = false }
        pot = 300; unitBet = 100; round = 1; over = false
        pendingDealAnim = true
        SoundFx.chip()
        tvLog.text = "底注已下，轮到你行动"
        renderAll()
    }

    private fun look() {
        if (over || looked[0]) return
        looked[0] = true
        SoundFx.card()
        tvLog.text = "你查看了手牌：${ZjhRules.eval(hands[0]).name}"
        renderAll()
    }

    private fun call(raise: Boolean) {
        if (over) return
        if (raise) unitBet = minOf(800, unitBet * 2)
        val cost = if (looked[0]) unitBet * 2 else unitBet
        bets[0] += cost; pot += cost
        SoundFx.chip()

        for (i in 1..2) {
            if (folded[i]) continue
            val ev = ZjhRules.eval(hands[i])
            if (round >= 3 && ev.cat == 0 && Random.nextFloat() < 0.45f) {
                folded[i] = true
            } else {
                if (!looked[i] && Random.nextFloat() < 0.4f) looked[i] = true
                val aiCost = if (looked[i]) unitBet * 2 else unitBet
                bets[i] += aiCost; pot += aiCost
            }
        }
        round++
        if (folded[1] && folded[2]) { showdown(true); return }
        if (round > 10) { showdown(false); return }
        tvLog.text = if (raise) "你加注至单注 $unitBet，对手已跟进" else "你跟注 $cost，进入第 $round 轮"
        renderAll()
    }

    private fun fold() {
        if (over) return
        folded[0] = true; over = true
        renderAll()
        SoundFx.lose()
        onGameOver(false, "你选择了弃牌止损。", -bets[0])
    }

    private fun showdown(allOppFolded: Boolean) {
        if (over) return
        over = true
        for (i in 0..2) looked[i] = true
        renderAll()
        if (allOppFolded) {
            SoundFx.win()
            onGameOver(true, "对手全部弃牌，你独揽奖池！", pot - bets[0])
            return
        }
        val evals = (0..2).map { it to ZjhRules.eval(hands[it]) }
        val winSeat = evals.filter { !folded[it.first] }.maxByOrNull { it.second.score }!!.first
        val names = arrayOf(getNickname(), "龙哥", "十三妹")
        val won = winSeat == 0
        val delta = if (won) pot - bets[0] else -bets[0]
        if (won) SoundFx.win() else SoundFx.lose()
        val desc = "你【${evals[0].second.name}】 vs 龙哥【${evals[1].second.name}】 vs 十三妹【${evals[2].second.name}】\n${names[winSeat]} 获胜！"
        onGameOver(won, desc, delta)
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
        tvRound.text = "第 ${minOf(10, round)}/10 轮 · 单注 $unitBet"
        styleOppStatus(tvOpp1Status, folded[1], looked[1])
        styleOppStatus(tvOpp2Status, folded[2], looked[2])
        tvOpp1Bet.text = "已注 ${bets[1]}"
        tvOpp2Bet.text = "已注 ${bets[2]}"
        tvPot.text = "💰 总奖池 $pot"

        val runDeal = pendingDealAnim
        pendingDealAnim = false
        renderMiniCards(opp1Cards, hands[1], over, false, runDeal, 1)
        renderMiniCards(opp2Cards, hands[2], over, false, runDeal, 2)
        renderMiniCards(playerCards, hands[0], looked[0] || over, true, runDeal, 0)

        val callCost = if (looked[0]) unitBet * 2 else unitBet
        val nextUnit = minOf(800, unitBet * 2)
        val raiseCost = if (looked[0]) nextUnit * 2 else nextUnit

        tvPlayerType.text = if (looked[0] || over) {
            "当前牌型\n${ZjhRules.eval(hands[0]).name}"
        } else {
            "暗牌闷打\n闷跟 $unitBet"
        }

        btnCall.text = "跟注 $callCost"
        btnRaise.text = "加注 $raiseCost"

        tvFooterPlayer.text = "${getNickname()} · 已注 ${bets[0]}"
        tvFooterCoins.text = "🪙 %,d".format(getCoins())

        btnLook.setEnabledStyled(!looked[0] && !over)
        btnCall.setEnabledStyled(!over)
        btnRaise.setEnabledStyled(!over)
        btnCompare.setEnabledStyled(!over)
        btnFold.setEnabledStyled(!over)
    }

    /** 仅导出单机、未结束的炸金花快照；已结束局返回 null。 */
    fun exportCheckpoint(): ZjhCheckpoint? {
        if (over || hands[0].isEmpty()) return null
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
        if (cp !is ZjhCheckpoint || cp.mode != "zjh-classic") return false
        if (cp.hands.size != 3 || cp.bets.size != 3 || cp.looked.size != 3 || cp.folded.size != 3) return false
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
        pendingDealAnim = false
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        tvLog.text = cp.log
        renderAll()
        return true
    }
}
