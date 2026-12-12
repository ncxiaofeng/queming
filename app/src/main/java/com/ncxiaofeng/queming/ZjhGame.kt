package com.ncxiaofeng.queming

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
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
        val straight = (r[0] == r[1] + 1 && r[1] == r[2] + 1) || (r[0] == 14 && r[1] == 3 && r[2] == 2)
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
        val score = cat * 1_000_000L + r[0] * 10_000L + r[1] * 100L + r[2]
        return ZjhEval(cat, name, score)
    }
}

class ZjhTableView(
    context: Context,
    private val getNickname: () -> String,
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

    private val tvRound = TextView(context)
    private val tvOpp1 = TextView(context)
    private val tvOpp2 = TextView(context)
    private val opp1Cards = LinearLayout(context)
    private val opp2Cards = LinearLayout(context)
    private val tvPot = TextView(context)
    private val tvLog = TextView(context)
    private val playerCards = LinearLayout(context)
    private val playerAvatar = AvatarView(context)
    private val tvPlayerType = TextView(context)
    private lateinit var btnLook: TextView
    private lateinit var btnCall: TextView
    private lateinit var btnRaise: TextView
    private lateinit var btnCompare: TextView
    private lateinit var btnFold: TextView

    init {
        orientation = VERTICAL
        setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(10))
        background = context.gradBg(Palette.WOOD_TOP, Palette.WOOD_BOT, 16, 0x66D4AF37, 2)

        val felt = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(8))
            background = context.gradBg(Palette.FELT_TOP, Palette.FELT_BOT, 12, 0x44D4AF37, 1)
        }
        addView(felt, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val topBar = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        tvRound.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTypeface(null, Typeface.BOLD)
            setPadding(context.dp(10), context.dp(4), context.dp(10), context.dp(4))
            background = context.roundBg(Palette.BLACK_ALPHA, 99, 0x66D4AF37, 1)
        }
        topBar.addView(context.makeStyledButton("🏠", "dark", 11f) { onBackLobby() }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { rightMargin = context.dp(6) })
        topBar.addView(tvRound)
        topBar.addView(View(context), LayoutParams(0, 1, 1f))
        topBar.addView(context.makeStyledButton("新开一局", "dark", 11f) { startGame() })
        felt.addView(topBar)

        // Opponents
        val oppRow = LinearLayout(context).apply { orientation = HORIZONTAL; setPadding(0, context.dp(12), 0, context.dp(12)) }
        fun makeOppCard(tv: TextView, box: LinearLayout): LinearLayout = LinearLayout(context).apply {
            orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(8))
            background = context.roundBg(0x66062018, 12, 0x44D4AF37, 1)
            tv.setTextColor(Palette.TEXT_MAIN); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); tv.gravity = Gravity.CENTER
            box.orientation = HORIZONTAL; box.gravity = Gravity.CENTER; box.setPadding(0, context.dp(6), 0, 0)
            addView(tv); addView(box)
        }
        oppRow.addView(makeOppCard(tvOpp1, opp1Cards), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = context.dp(5) })
        oppRow.addView(makeOppCard(tvOpp2, opp2Cards), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = context.dp(5) })
        felt.addView(oppRow)

        // Central Pot
        tvPot.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(context.dp(20), context.dp(10), context.dp(20), context.dp(10))
            background = context.roundBg(0x77000000, 14, Palette.GOLD_MAIN, 2)
        }
        felt.addView(tvPot, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })

        tvLog.apply {
            setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); gravity = Gravity.CENTER
            setPadding(context.dp(12), context.dp(6), context.dp(12), context.dp(10))
        }
        felt.addView(tvLog)

        // Player cards
        playerCards.apply { orientation = HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, context.dp(4), 0, context.dp(6)) }
        felt.addView(playerCards)

        val playerMeta = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER
            setPadding(0, 0, 0, context.dp(6))
        }
        playerMeta.addView(playerAvatar, LayoutParams(context.dp(24), context.dp(24)))
        tvPlayerType.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL; setPadding(context.dp(7), 0, 0, 0)
        }
        playerMeta.addView(tvPlayerType)
        felt.addView(playerMeta)

        // Action Buttons (single compact landscape row)
        val rowA = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, context.dp(4), 0, 0) }
        val gap = context.dp(7)
        btnLook = context.makeStyledButton("👁️ 看牌", "jade", 12f) { look() }
        btnCall = context.makeStyledButton("跟注", "gold", 12f) { call(false) }
        btnRaise = context.makeStyledButton("加注 ×2", "gold", 12f) { call(true) }
        btnCompare = context.makeStyledButton("⚔️ 比牌开牌", "jade", 12f) { showdown(false) }
        btnFold = context.makeStyledButton("弃牌", "crimson", 12f) { fold() }

        listOf(btnLook, btnCall, btnRaise, btnCompare, btnFold).forEachIndexed { idx, b ->
            rowA.addView(b, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { if (idx > 0) leftMargin = gap })
        }
        felt.addView(rowA)
    }

    fun refreshProfile() { playerAvatar.refresh(); if (hands[0].isNotEmpty()) renderAll() }

    fun startGame() {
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

    private fun renderMiniCards(box: LinearLayout, cards: List<PlayingCard>, reveal: Boolean, big: Boolean, animateDeal: Boolean = false, seatOffset: Int = 0) {
        box.removeAllViews()
        val w = context.dp(if (big) 54 else 36)
        val h = context.dp(if (big) 76 else 50)
        val interp = DecelerateInterpolator(1.5f)
        cards.forEachIndexed { idx, c ->
            val v = PlayingCardView(context, c, faceDown = !reveal, compact = !big).apply {
                elevation = context.dp(if (big) 3 else 1).toFloat()
            }
            box.addView(v, LayoutParams(w, h).apply { if (idx > 0) leftMargin = context.dp(6) })
            if (animateDeal) {
                v.alpha = 0f
                v.scaleX = 0.45f
                v.scaleY = 0.45f
                v.translationY = if (big) -context.dp(64).toFloat() else context.dp(50).toFloat()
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
        tvRound.text = "欢乐炸金花 · 第 ${minOf(10, round)}/10 轮"
        tvOpp1.text = "🎩 龙哥 (${if (folded[1]) "已弃" else if (looked[1]) "已看" else "闷牌"})\n下注 ${bets[1]}"
        tvOpp2.text = "💃 十三妹 (${if (folded[2]) "已弃" else if (looked[2]) "已看" else "闷牌"})\n下注 ${bets[2]}"
        tvPot.text = "🪙 奖池 $pot\n单注 $unitBet"
        val runDeal = pendingDealAnim
        pendingDealAnim = false
        renderMiniCards(opp1Cards, hands[1], over, false, runDeal, 1)
        renderMiniCards(opp2Cards, hands[2], over, false, runDeal, 2)
        renderMiniCards(playerCards, hands[0], looked[0] || over, true, runDeal, 0)

        tvPlayerType.text = if (looked[0] || over) {
            "你的牌型：${ZjhRules.eval(hands[0]).name}（已下注 ${bets[0]}）"
        } else {
            "暗牌中 · 已下注 ${bets[0]}（闷跟 $unitBet）"
        }
        btnLook.setEnabledStyled(!looked[0] && !over)
        btnCall.setEnabledStyled(!over)
        btnRaise.setEnabledStyled(!over)
        btnCompare.setEnabledStyled(!over)
        btnFold.setEnabledStyled(!over)
    }
}
