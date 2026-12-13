package com.ncxiaofeng.queming

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

data class PlayingCard(val id: Int, val rank: Int, val suit: String, val isRed: Boolean)
data class CardCombo(val type: String, val main: Double, val len: Int, val label: String)

object CardRules {
    val SUITS = listOf("♠", "♥", "♣", "♦")

    fun rankLabel(r: Int): String = when (r) {
        in 3..10 -> r.toString()
        11 -> "J"
        12 -> "Q"
        13 -> "K"
        14 -> "A"
        15 -> "2"
        16 -> "小王"
        17 -> "大王"
        else -> r.toString()
    }

    fun createDeck(includeJokers: Boolean = true): MutableList<PlayingCard> {
        val list = mutableListOf<PlayingCard>()
        var uid = 1
        for (r in 3..15) {
            for (s in SUITS) {
                list.add(PlayingCard(uid++, r, s, s == "♥" || s == "♦"))
            }
        }
        if (includeJokers) {
            list.add(PlayingCard(uid++, 16, "🃏", false))
            list.add(PlayingCard(uid, 17, "👑", true))
        }
        return list
    }

    fun sortCards(cards: MutableList<PlayingCard>): MutableList<PlayingCard> {
        cards.sortWith(compareByDescending<PlayingCard> { it.rank }.thenBy { SUITS.indexOf(it.suit) })
        return cards
    }

    fun analyzeCombo(cards: List<PlayingCard>, laiziRank: Int? = null): CardCombo? {
        val n = cards.size
        if (n == 0) return null
        if (n == 2 && cards.any { it.rank == 16 } && cards.any { it.rank == 17 }) {
            return CardCombo("rocket", 17.0, 2, "王炸！")
        }
        val laiziCount = if (laiziRank != null) cards.count { it.rank == laiziRank } else 0
        val normals = if (laiziRank != null) cards.filter { it.rank != laiziRank } else cards
        val freq = mutableMapOf<Int, Int>()
        normals.forEach { freq[it.rank] = (freq[it.rank] ?: 0) + 1 }
        val unique = freq.keys.sorted()

        if (n == 1) return CardCombo("single", cards[0].rank.toDouble(), 1, "单张")
        if (n == 2) {
            if (unique.size == 1 && normals.none { it.rank >= 16 }) return CardCombo("pair", unique[0].toDouble(), 2, "对子")
            if (laiziCount == 2 && laiziRank != null) return CardCombo("pair", laiziRank.toDouble(), 2, "对子")
            return null
        }
        if (n == 3) {
            if (unique.size == 1 && normals.none { it.rank >= 16 }) return CardCombo("triple", unique[0].toDouble(), 3, "三张")
            if (laiziCount == 3 && laiziRank != null) return CardCombo("triple", laiziRank.toDouble(), 3, "三张")
            return null
        }
        if (n == 4) {
            if (laiziCount == 4) return CardCombo("bomb", 18.0, 4, "纯癞炸弹！")
            if (unique.size == 1 && normals.none { it.rank >= 16 }) {
                val isSoft = laiziCount > 0
                return CardCombo("bomb", unique[0] + if (isSoft) 0.0 else 0.5, 4, if (isSoft) "软炸弹！" else "炸弹！")
            }
            for (r in unique) {
                if (r >= 16) continue
                val need = maxOf(0, 3 - (freq[r] ?: 0))
                if (need <= laiziCount) return CardCombo("triple1", r.toDouble(), 4, "三带一")
            }
            return null
        }
        if (n == 5) {
            for (r in unique) {
                if (r >= 16) continue
                val need3 = maxOf(0, 3 - (freq[r] ?: 0))
                if (need3 <= laiziCount) {
                    val rem = laiziCount - need3
                    val others = unique.filter { it != r }
                    if (others.size == 1 && others[0] < 16 && (freq[others[0]] ?: 0) + rem == 2) {
                        return CardCombo("triple2", r.toDouble(), 5, "三带二")
                    }
                    if (others.isEmpty() && rem == 2) return CardCombo("triple2", r.toDouble(), 5, "三带二")
                }
            }
        }
        if (n >= 5 && normals.none { it.rank >= 15 } && unique.all { (freq[it] ?: 0) == 1 }) {
            for (start in 3..(15 - n)) {
                val end = start + n - 1
                if (unique.all { it in start..end }) return CardCombo("straight", end.toDouble(), n, "顺子！")
            }
        }
        if (n >= 6 && n % 2 == 0 && normals.none { it.rank >= 15 } && unique.all { (freq[it] ?: 0) <= 2 }) {
            val pairs = n / 2
            for (start in 3..(15 - pairs)) {
                val end = start + pairs - 1
                if (unique.all { it in start..end }) {
                    var need = 0
                    for (r in start..end) need += 2 - (freq[r] ?: 0)
                    if (need == laiziCount) return CardCombo("pairStraight", end.toDouble(), n, "连对！")
                }
            }
        }
        if (n == 6) {
            for (r in unique) {
                if (r >= 16) continue
                if (maxOf(0, 4 - (freq[r] ?: 0)) <= laiziCount) return CardCombo("four2", r.toDouble(), 6, "四带二")
            }
        }
        if (n >= 6) {
            for (k in (n / 3) downTo 2) {
                if (n != k * 3 && n != k * 4 && n != k * 5) continue
                for (start in (15 - k) downTo 3) {
                    val end = start + k - 1
                    var need = 0
                    var ok = true
                    for (r in start..end) {
                        val c = freq[r] ?: 0
                        if (c > 3) { ok = false; break }
                        need += 3 - c
                    }
                    if (ok && need <= laiziCount) {
                        val wings = n - k * 3
                        if (wings == 0) return CardCombo("plane", end.toDouble(), n, "飞机！")
                        if (wings == k) return CardCombo("plane1", end.toDouble(), n, "飞机带翅膀！")
                    }
                }
            }
        }
        return null
    }

    fun canBeat(play: CardCombo?, prev: CardCombo?): Boolean {
        if (play == null) return false
        if (prev == null) return true
        if (play.type == "rocket") return true
        if (prev.type == "rocket") return false
        if (play.type == "bomb" && prev.type != "bomb") return true
        if (play.type != prev.type || play.len != prev.len) return false
        return play.main > prev.main
    }

    fun findBestMove(hand: List<PlayingCard>, prev: CardCombo?, laiziRank: Int?, isFirstPdk: Boolean): List<PlayingCard>? {
        val sorted = hand.sortedBy { it.rank }
        if (isFirstPdk) {
            sorted.find { it.rank == 3 && it.suit == "♥" }?.let { return listOf(it) }
        }
        val byRank = sorted.groupBy { it.rank }
        val ranks = byRank.keys.sorted()

        if (prev == null) {
            val run = mutableListOf<PlayingCard>()
            for (r in 3..14) {
                val list = byRank[r]
                if (!list.isNullOrEmpty()) run.add(list[0])
                else {
                    if (run.size >= 5) return run.toList()
                    run.clear()
                }
            }
            if (run.size >= 5) return run.toList()
            for (r in ranks) {
                if ((byRank[r]?.size ?: 0) == 3 && r < 15) {
                    val kicker = ranks.find { it != r && (byRank[it]?.size ?: 0) == 1 }
                    return if (kicker != null) byRank[r]!! + byRank[kicker]!![0] else byRank[r]!!
                }
            }
            for (r in ranks) {
                if ((byRank[r]?.size ?: 0) == 2 && r < 15) return byRank[r]!!
            }
            return listOf(sorted[0])
        }

        when (prev.type) {
            "single" -> {
                for (r in ranks) if (r > prev.main && byRank[r]!!.size == 1) return listOf(byRank[r]!![0])
                for (r in ranks) if (r > prev.main) return listOf(byRank[r]!![0])
            }
            "pair" -> for (r in ranks) if (r > prev.main && byRank[r]!!.size >= 2 && r < 16) return byRank[r]!!.take(2)
            "triple" -> for (r in ranks) if (r > prev.main && byRank[r]!!.size >= 3 && r < 16) return byRank[r]!!.take(3)
            "triple1" -> for (r in ranks) if (r > prev.main && byRank[r]!!.size >= 3 && r < 16) {
                val k = sorted.find { it.rank != r }
                if (k != null) return byRank[r]!!.take(3) + k
            }
            "triple2" -> for (r in ranks) if (r > prev.main && byRank[r]!!.size >= 3 && r < 16) {
                val p = ranks.find { it != r && (byRank[it]?.size ?: 0) >= 2 && it < 16 }
                if (p != null) return byRank[r]!!.take(3) + byRank[p]!!.take(2)
            }
            "straight" -> {
                val len = prev.len
                for (end in (prev.main.toInt() + 1)..14) {
                    val start = end - len + 1
                    if (start < 3) continue
                    val pick = mutableListOf<PlayingCard>()
                    var ok = true
                    for (r in start..end) {
                        val l = byRank[r]
                        if (!l.isNullOrEmpty()) pick.add(l[0]) else { ok = false; break }
                    }
                    if (ok) return pick
                }
            }
            "pairStraight" -> {
                val pairs = prev.len / 2
                for (end in (prev.main.toInt() + 1)..14) {
                    val start = end - pairs + 1
                    if (start < 3) continue
                    val pick = mutableListOf<PlayingCard>()
                    var ok = true
                    for (r in start..end) {
                        val l = byRank[r]
                        if (l != null && l.size >= 2) { pick.add(l[0]); pick.add(l[1]) } else { ok = false; break }
                    }
                    if (ok) return pick
                }
            }
        }
        if (prev.type != "rocket") {
            for (r in ranks) {
                if (byRank[r]!!.size == 4) {
                    val bomb = analyzeCombo(byRank[r]!!, laiziRank)
                    if (canBeat(bomb, prev)) return byRank[r]!!
                }
            }
            val sj = sorted.find { it.rank == 16 }
            val bj = sorted.find { it.rank == 17 }
            if (sj != null && bj != null) return listOf(sj, bj)
        }
        return null
    }

    /**
     * v3.0.0 Smart Dou Dizhu AI:
     * - Combo partitioning (prefer straights, pairStraights, triples+kicker, pairs)
     * - Bomb/rocket conservation (avoid wasting bombs on low plays unless opponent <= 5 cards)
     * - Farmer cooperation (don't overtake teammate's strong play; feed smallest single on teammate 报单; block opponent 报单)
     */
    fun findSmartMove(
        hand: List<PlayingCard>,
        prev: CardCombo?,
        laiziRank: Int?,
        isFirstPdk: Boolean,
        mySeat: Int,
        landlordSeat: Int,
        lastPlayerSeat: Int,
        handSizes: IntArray
    ): List<PlayingCard>? {
        val sorted = hand.sortedBy { it.rank }
        if (sorted.isEmpty()) return null
        if (isFirstPdk) {
            sorted.find { it.rank == 3 && it.suit == "♥" }?.let { return listOf(it) }
        }

        val isFarmer = landlordSeat in 0..2 && mySeat != landlordSeat
        val isTeammateLast = isFarmer && lastPlayerSeat in 0..2 && lastPlayerSeat != landlordSeat && lastPlayerSeat != mySeat
        val mateSeat = if (isFarmer) (0..2).firstOrNull { it != mySeat && it != landlordSeat } ?: -1 else -1
        val oppMinCards = (0..2).filter { it != mySeat && (!isFarmer || it == landlordSeat) }
            .minOfOrNull { handSizes.getOrElse(it) { 17 } } ?: 17

        // One-shot win check!
        val fullCombo = analyzeCombo(sorted, laiziRank)
        if (fullCombo != null && canBeat(fullCombo, prev)) return sorted

        val byRank = sorted.groupBy { it.rank }
        val ranks = byRank.keys.sorted()
        val bombRanks = ranks.filter { (byRank[it]?.size ?: 0) == 4 }.toSet()

        if (prev == null) {
            // Farmer cooperation: if teammate has 1 card left (报单), feed smallest single!
            if (mateSeat >= 0 && handSizes.getOrElse(mateSeat) { 17 } == 1) {
                return listOf(sorted.first())
            }
            // 1. Prefer 5+ straight (without breaking bombs)
            val run = mutableListOf<PlayingCard>()
            for (r in 3..14) {
                val list = byRank[r]
                if (!list.isNullOrEmpty() && r !in bombRanks) run.add(list[0])
                else {
                    if (run.size >= 5) return run.toList()
                    run.clear()
                }
            }
            if (run.size >= 5) return run.toList()

            // 2. Prefer 3+ pairStraight (without breaking bombs)
            val pRun = mutableListOf<PlayingCard>()
            for (r in 3..14) {
                val list = byRank[r]
                if (list != null && list.size >= 2 && r !in bombRanks) { pRun.add(list[0]); pRun.add(list[1]) }
                else {
                    if (pRun.size >= 6) return pRun.toList()
                    pRun.clear()
                }
            }
            if (pRun.size >= 6) return pRun.toList()

            // 3. Prefer triple + smallest single/pair kicker (< 2)
            for (r in ranks) {
                if ((byRank[r]?.size ?: 0) == 3 && r < 15) {
                    val sKicker = ranks.find { it != r && (byRank[it]?.size ?: 0) == 1 && it < 15 }
                    if (sKicker != null) return byRank[r]!! + byRank[sKicker]!![0]
                    val pKicker = ranks.find { it != r && (byRank[it]?.size ?: 0) == 2 && it < 15 }
                    if (pKicker != null) return byRank[r]!! + byRank[pKicker]!!
                    return byRank[r]!!
                }
            }
            // 4. Prefer pair (< 2)
            for (r in ranks) {
                if ((byRank[r]?.size ?: 0) == 2 && r < 15) return byRank[r]!!
            }
            // 5. If opponent has 1 card left (报单), lead highest single to block!
            if (oppMinCards == 1) {
                val nonBomb = sorted.filter { it.rank !in bombRanks }
                return listOf(nonBomb.lastOrNull() ?: sorted.last())
            }
            // 6. Smallest non-bomb single
            return listOf(sorted.firstOrNull { it.rank !in bombRanks } ?: sorted.first())
        }

        // Farmer cooperation: don't overtake teammate's strong play or when teammate is nearly out
        if (isTeammateLast) {
            val mateCards = handSizes.getOrElse(lastPlayerSeat) { 17 }
            if (prev.type == "bomb" || prev.type == "rocket" || prev.main >= 13.0 || mateCards <= 3) {
                return null
            }
        }

        // Normal follow (avoid breaking bombs)
        when (prev.type) {
            "single" -> {
                if (oppMinCards == 1) {
                    // Block opponent 报单 with highest single
                    for (r in ranks.reversed()) {
                        if (r > prev.main && r !in bombRanks) return listOf(byRank[r]!![0])
                    }
                }
                for (r in ranks) if (r > prev.main && byRank[r]!!.size == 1) return listOf(byRank[r]!![0])
                for (r in ranks) if (r > prev.main && r !in bombRanks) return listOf(byRank[r]!![0])
            }
            "pair" -> {
                for (r in ranks) if (r > prev.main && byRank[r]!!.size == 2 && r < 16) return byRank[r]!!
                for (r in ranks) if (r > prev.main && byRank[r]!!.size >= 2 && r !in bombRanks && r < 16) return byRank[r]!!.take(2)
            }
            "triple" -> for (r in ranks) if (r > prev.main && byRank[r]!!.size == 3 && r < 16) return byRank[r]!!
            "triple1" -> for (r in ranks) if (r > prev.main && byRank[r]!!.size == 3 && r < 16) {
                val k = sorted.find { it.rank != r && it.rank !in bombRanks && it.rank < 16 } ?: sorted.find { it.rank != r }
                if (k != null) return byRank[r]!! + k
            }
            "triple2" -> for (r in ranks) if (r > prev.main && byRank[r]!!.size == 3 && r < 16) {
                val p = ranks.find { it != r && (byRank[it]?.size ?: 0) == 2 && it < 16 }
                    ?: ranks.find { it != r && (byRank[it]?.size ?: 0) >= 2 && it !in bombRanks && it < 16 }
                if (p != null) return byRank[r]!! + byRank[p]!!.take(2)
            }
            "straight" -> {
                val len = prev.len
                for (end in (prev.main.toInt() + 1)..14) {
                    val start = end - len + 1
                    if (start < 3) continue
                    val pick = mutableListOf<PlayingCard>()
                    var ok = true
                    for (r in start..end) {
                        val l = byRank[r]
                        if (!l.isNullOrEmpty() && r !in bombRanks) pick.add(l[0]) else { ok = false; break }
                    }
                    if (ok) return pick
                }
            }
            "pairStraight" -> {
                val pairs = prev.len / 2
                for (end in (prev.main.toInt() + 1)..14) {
                    val start = end - pairs + 1
                    if (start < 3) continue
                    val pick = mutableListOf<PlayingCard>()
                    var ok = true
                    for (r in start..end) {
                        val l = byRank[r]
                        if (l != null && l.size >= 2 && r !in bombRanks) { pick.add(l[0]); pick.add(l[1]) } else { ok = false; break }
                    }
                    if (ok) return pick
                }
            }
        }

        // Bomb/Rocket conservation: only bomb if strategically warranted!
        val shouldBomb = !isTeammateLast && (
            oppMinCards <= 5 ||
            sorted.size <= 6 ||
            prev.type == "bomb" ||
            prev.len >= 5 ||
            prev.main >= 15.0
        )
        if (shouldBomb && prev.type != "rocket") {
            for (r in ranks) {
                if (byRank[r]!!.size == 4) {
                    val bomb = analyzeCombo(byRank[r]!!, laiziRank)
                    if (canBeat(bomb, prev)) return byRank[r]!!
                }
            }
            val sj = sorted.find { it.rank == 16 }
            val bj = sorted.find { it.rank == 17 }
            if (sj != null && bj != null) return listOf(sj, bj)
        }
        return null
    }
}

/**
 * Single-row, zero-clipping, slide-to-select card hand container!
 * Automatically computes exact overlap step so 1..20 cards ALWAYS fit cleanly in one row.
 */
class SingleRowHandView(
    context: Context,
    private val onToggleRange: (List<Int>) -> Unit
) : FrameLayout(context) {
    private var cards: List<PlayingCard> = emptyList()
    private var selectedIds: Set<Int> = emptySet()
    private var laiziRank: Int? = null
    private var cardW = context.dp(56)
    private var cardH = context.dp(82)
    private var startX = 0f
    private var stepX = 0f

    private var dragStartIdx = -1
    private var dragCurIdx = -1
    private var lastBuiltWidth = -1
    private var pendingDealAnim = false
    private var pendingDropIds: Set<Int> = emptySet()
    private val cardViews = mutableListOf<View>()

    init {
        clipChildren = false
        clipToPadding = false
    }

    var hiddenForDeal = false

    fun setHand(
        list: List<PlayingCard>,
        selected: Set<Int>,
        laizi: Int?,
        animateDeal: Boolean = false,
        dropInIds: Set<Int> = emptySet()
    ) {
        cards = list
        selectedIds = selected
        laiziRank = laizi
        hiddenForDeal = animateDeal
        if (dropInIds.isNotEmpty()) pendingDropIds = dropInIds
        rebuild()
    }

    fun getSlotMetrics(index: Int): FloatArray {
        val left = startX + index * stepX
        val baseTop = if (height > 0) (height - cardH - context.dp(2)).coerceAtLeast(context.dp(14)) else context.dp(16)
        return floatArrayOf(left, baseTop.toFloat(), cardW.toFloat(), cardH.toFloat())
    }

    fun revealCard(index: Int) {
        val v = cardViews.getOrNull(index) ?: return
        v.visibility = View.VISIBLE
        v.alpha = 1f
        v.scaleX = 1.06f
        v.scaleY = 1.06f
        v.animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
    }

    fun revealAllCards() {
        hiddenForDeal = false
        cardViews.forEach {
            it.visibility = View.VISIBLE
            it.alpha = 1f
            it.scaleX = 1f
            it.scaleY = 1f
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != lastBuiltWidth && cards.isNotEmpty()) {
            post { rebuild() }
        }
    }

    private fun rebuild() {
        removeAllViews()
        cardViews.clear()
        val n = cards.size
        if (n == 0) return
        lastBuiltWidth = width

        val containerW = if (width > 0) width else (resources.displayMetrics.widthPixels - context.dp(32))
        val availW = (containerW - context.dp(12)).coerceAtLeast(context.dp(200))
        cardW = context.dp(58).coerceAtMost(maxOf(context.dp(44), availW / 10))
        val maxCardH = if (height > 0) (height - context.dp(18)).coerceAtLeast(context.dp(56)) else context.dp(84)
        cardH = (cardW * 1.42f).toInt().coerceAtMost(maxCardH)

        val maxStep = cardW * 0.64f
        stepX = if (n > 1) min(maxStep, (availW - cardW).toFloat() / (n - 1)).coerceAtLeast(context.dp(14).toFloat()) else 0f
        val totalW = cardW + stepX * (n - 1)
        startX = ((containerW - totalW) / 2f).coerceAtLeast(context.dp(4).toFloat())
        val baseTop = if (height > 0) (height - cardH - context.dp(2)).coerceAtLeast(context.dp(14)) else context.dp(16)

        val dropIds = if (!hiddenForDeal && width > 0) pendingDropIds else emptySet()
        if (dropIds.isNotEmpty()) pendingDropIds = emptySet()
        val dealInterp = DecelerateInterpolator(1.6f)

        cards.forEachIndexed { idx, c ->
            val isLaizi = laiziRank != null && c.rank == laiziRank
            val isSel = c.id in selectedIds
            val targetLeft = (startX + idx * stepX).toInt()
            val targetTy = if (isSel) -context.dp(14).toFloat() else 0f
            val v = PlayingCardView(context, c, isLaizi = isLaizi, isSelected = isSel, faceDown = false, compact = false).apply {
                elevation = context.dp(2 + idx / 5).toFloat()
                translationY = targetTy
                if (hiddenForDeal) visibility = View.INVISIBLE
            }
            val lp = LayoutParams(cardW, cardH).apply {
                leftMargin = targetLeft
                topMargin = baseTop
            }
            addView(v, lp)
            cardViews.add(v)

            if (!hiddenForDeal && c.id in dropIds) {
                v.alpha = 0.2f
                v.scaleX = 0.72f
                v.scaleY = 0.72f
                v.translationY = -context.dp(75).toFloat()
                v.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(targetTy)
                    .setStartDelay(60L)
                    .setDuration(300L)
                    .setInterpolator(dealInterp)
                    .start()
            }
        }
    }

    private fun hitIndex(x: Float): Int {
        val n = cards.size
        if (n == 0) return -1
        for (i in (n - 1) downTo 0) {
            val left = startX + i * stepX
            val right = left + cardW
            if (x in left..right) return i
        }
        return -1
    }

    private fun updateDragHighlight() {
        val lo = minOf(dragStartIdx, dragCurIdx)
        val hi = maxOf(dragStartIdx, dragCurIdx)
        cardViews.forEachIndexed { idx, v ->
            val inDrag = dragStartIdx >= 0 && idx in lo..hi
            val isSel = cards.getOrNull(idx)?.id in selectedIds
            v.alpha = if (inDrag) 0.80f else 1f
            v.translationY = when {
                inDrag && isSel -> -context.dp(8).toFloat()
                inDrag -> -context.dp(8).toFloat()
                isSel -> -context.dp(14).toFloat()
                else -> 0f
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (cards.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val idx = hitIndex(event.x)
                if (idx >= 0) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    dragStartIdx = idx
                    dragCurIdx = idx
                    updateDragHighlight()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragStartIdx >= 0) {
                    val idx = hitIndex(event.x)
                    if (idx >= 0 && idx != dragCurIdx) {
                        dragCurIdx = idx
                        SoundFx.card()
                        updateDragHighlight()
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragStartIdx >= 0) {
                    val lo = minOf(dragStartIdx, dragCurIdx)
                    val hi = maxOf(dragStartIdx, dragCurIdx)
                    val ids = (lo..hi).map { cards[it].id }
                    dragStartIdx = -1
                    dragCurIdx = -1
                    updateDragHighlight()
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        SoundFx.card()
                        onToggleRange(ids)
                    }
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }
}

class CardTableView(
    context: Context,
    private val getNickname: () -> String,
    private val getCoins: () -> Int = { 10000 },
    private val getPeerNames: () -> List<String>,
    private val isOnline: () -> Boolean = { false },
    private val isHost: () -> Boolean = { false },
    private val onSendGameAction: (JSONObject) -> Unit = {},
    private val onBackLobby: () -> Unit = {},
    private val onToast: (String) -> Unit,
    private val onSendTableChat: (String) -> Unit,
    private val onGameOver: (won: Boolean, desc: String, delta: Int) -> Unit
) : FrameLayout(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var mode = "ddz-classic"
    private val hands = Array(3) { mutableListOf<PlayingCard>() }
    private var dipai = listOf<PlayingCard>()
    private val selectedIds = mutableSetOf<Int>()
    private var landlord = -1
    private var turn = 0
    private var phase = "idle"
    private var baseScore = 100
    private var multiplier = 1
    private var laiziRank: Int? = null
    private var lastCombo: CardCombo? = null
    private var lastPlayer = -1
    private var passCount = 0
    private val playedCards = Array<List<PlayingCard>?>(3) { null }
    private val passedFlags = BooleanArray(3)
    private var firstPdk = false
    private var isDealing = false
    private var dealToken = 0
    private var triggerDropIds: Set<Int> = emptySet()
    private val dealOverlay = FrameLayout(context)
    private var autoPlay = false
    private val bubbleHideRunnables = arrayOfNulls<Runnable>(3)
    private var showCounter = false
    private val seenCounts = IntArray(18) // counts of played cards by rank 3..17
    private val cardCounterBar = LinearLayout(context)
    private lateinit var btnAutoPlay: TextView
    private lateinit var btnCounter: TextView
    private val tvLeftBubble = TextView(context)
    private val tvRightBubble = TextView(context)
    private val tvBottomBubble = TextView(context)

    private val tvMode = TextView(context)
    private val tvMult = TextView(context)
    private val tvLaizi = TextView(context)
    private val dipaiBox = LinearLayout(context)
    private val tvLeftInfo = TextView(context)
    private val tvRightInfo = TextView(context)
    private val leftPlayedBox = LinearLayout(context)
    private val rightPlayedBox = LinearLayout(context)
    private val tvPrompt = TextView(context)
    private val tvBanner = TextView(context)
    private val bottomPlayedBox = LinearLayout(context)
    private val actionBar = LinearLayout(context)
    private val handFan: SingleRowHandView
    private val playerAvatar = AvatarView(context)
    private val tvBottomInfo = TextView(context)
    private val tvFooterCoins = TextView(context)
    private val btnMute = TextView(context)
    private val tvClock = TextView(context)
    private val burstFx = BurstFxView(context)
    private var clockLeft = 0
    private var clockRunnable: Runnable? = null
    private var mingpai = false
    private val playCounts = IntArray(3)
    private var myBombsPlayed = 0
    private var lastSyncId = 0L

    init {
        setPadding(0, 0, 0, 0)
        background = context.gradBg(0xFF145944.toInt(), 0xFF0A3226.toInt(), 0, 0x44D4AF37, 0)
        clipChildren = false
        clipToPadding = false

        val felt = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(10), context.dp(6), context.dp(10), 0)
            clipChildren = false
            clipToPadding = false
        }
        addView(felt, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        fun compactBtn(label: String, style: String, spSize: Float, onClick: () -> Unit): TextView =
            context.makeStyledButton(label, style, spSize, onClick).apply {
                setPadding(context.dp(9), context.dp(4), context.dp(9), context.dp(4))
                includeFontPadding = false
                minHeight = 0
                minimumHeight = 0
            }

        // 1. Commercial Top Bar: [🏠] [🔊] [底牌 3张] [模式/倍率/癞子] --- [📊 记牌] [🤖 托管] [💬] [重发]
        val topBar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val btnHome = compactBtn("🏠", "dark", 11f) { onBackLobby() }
        btnMute.apply {
            text = if (SoundFx.muted) "🔇" else "🔊"
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(context.dp(7), context.dp(4), context.dp(7), context.dp(4)); includeFontPadding = false
            background = context.roundBg(0x66000000, 10, 0x55D4AF37, 1)
            setOnClickListener {
                SoundFx.muted = !SoundFx.muted
                text = if (SoundFx.muted) "🔇" else "🔊"
            }
        }
        dipaiBox.apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(6), context.dp(2), context.dp(6), context.dp(2))
            background = context.roundBg(0x66000000, 8, 0x66D4AF37, 1)
        }
        tvMode.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); setTypeface(null, Typeface.BOLD)
            setPadding(context.dp(7), context.dp(3), context.dp(7), context.dp(3)); includeFontPadding = false
            background = context.roundBg(Palette.BLACK_ALPHA, 99, 0x66D4AF37, 1)
        }
        tvMult.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(context.dp(7), context.dp(3), context.dp(7), context.dp(3)); includeFontPadding = false
            background = context.roundBg(0x33D4AF37, 99, 0x55D4AF37, 1)
        }
        tvLaizi.apply {
            setTextColor(0xFFFEF08A.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); setTypeface(null, Typeface.BOLD)
            setPadding(context.dp(7), context.dp(3), context.dp(7), context.dp(3)); includeFontPadding = false
            background = context.roundBg(0x44FACC15, 99, 0xAAFEF08A.toInt(), 1); visibility = View.GONE
        }
        btnCounter = compactBtn("📊 记牌", "dark", 10.5f) {
            showCounter = !showCounter
            cardCounterBar.visibility = if (showCounter) View.VISIBLE else View.GONE
            updateCounterBar()
        }
        btnAutoPlay = compactBtn("🤖 托管", "dark", 10.5f) {
            toggleAutoPlay(!autoPlay)
        }
        val btnChat = compactBtn("💬", "jade", 11f) { openTableChat() }
        val btnRestart = compactBtn("重发", "dark", 10.5f) { startGame(mode) }

        topBar.addView(btnHome)
        topBar.addView(btnMute, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        topBar.addView(dipaiBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
        topBar.addView(tvMode, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
        topBar.addView(tvMult, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        topBar.addView(tvLaizi, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        topBar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        topBar.addView(btnCounter)
        topBar.addView(btnAutoPlay, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        topBar.addView(btnChat, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        topBar.addView(btnRestart, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        felt.addView(topBar)

        // 2. Wide Open Middle Arena: [Left Seat + Played] | [Center Prompt + Self Played] | [Played + Right Seat]
        val arena = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, context.dp(6), 0, context.dp(2))
            clipChildren = false
            clipToPadding = false
            setOnClickListener {
                if (selectedIds.isNotEmpty()) {
                    selectedIds.clear()
                    refreshSelectionUI()
                }
            }
        }

        // Left Opponent Seat (Avatar badge on left, played cards right beside it!)
        val leftRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.START or Gravity.CENTER_VERTICAL; clipChildren = false }
        val leftBadge = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            minimumWidth = context.dp(82)
            setPadding(context.dp(6), context.dp(5), context.dp(6), context.dp(5))
            background = context.roundBg(0x99071F17.toInt(), 10, 0x66D4AF37, 1)
        }
        leftBadge.addView(AvatarView(context, fixedPresetIdx = 3), LinearLayout.LayoutParams(context.dp(34), context.dp(34)))
        tvLeftInfo.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f); gravity = Gravity.CENTER
            includeFontPadding = false; maxLines = 4
            setLineSpacing(context.dp(1).toFloat(), 1f)
            setPadding(0, context.dp(3), 0, 0)
        }
        leftBadge.addView(tvLeftInfo, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        leftPlayedBox.apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.START or Gravity.CENTER_VERTICAL; minimumHeight = context.dp(52) }
        leftRow.addView(leftBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        leftRow.addView(leftPlayedBox, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = context.dp(6) })

        // Center Trick Area
        val centerCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; clipChildren = false }
        tvPrompt.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); includeFontPadding = false
            setPadding(context.dp(12), context.dp(3), context.dp(12), context.dp(3))
            background = context.roundBg(0x77000000, 99, 0x55D4AF37, 1)
        }
        bottomPlayedBox.apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; minimumHeight = context.dp(54); setPadding(0, context.dp(4), 0, 0) }
        tvClock.apply {
            setTextColor(0xFFFEF08A.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            setPadding(context.dp(9), context.dp(2), context.dp(9), context.dp(2))
            background = context.roundBg(0xBB061F18.toInt(), 99, 0xFFFACC15.toInt(), 1)
            visibility = View.GONE
        }
        val promptRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        promptRow.addView(tvPrompt)
        promptRow.addView(tvClock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
        centerCol.addView(promptRow)
        centerCol.addView(bottomPlayedBox)

        // Right Opponent Seat (Played cards on inner side, Avatar badge on far right!)
        val rightRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END or Gravity.CENTER_VERTICAL; clipChildren = false }
        val rightBadge = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            minimumWidth = context.dp(82)
            setPadding(context.dp(6), context.dp(5), context.dp(6), context.dp(5))
            background = context.roundBg(0x99071F17.toInt(), 10, 0x66D4AF37, 1)
        }
        rightBadge.addView(AvatarView(context, fixedPresetIdx = 0), LinearLayout.LayoutParams(context.dp(34), context.dp(34)))
        tvRightInfo.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f); gravity = Gravity.CENTER
            includeFontPadding = false; maxLines = 4
            setLineSpacing(context.dp(1).toFloat(), 1f)
            setPadding(0, context.dp(3), 0, 0)
        }
        rightBadge.addView(tvRightInfo, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        rightPlayedBox.apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END or Gravity.CENTER_VERTICAL; minimumHeight = context.dp(52) }
        rightRow.addView(rightPlayedBox, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = context.dp(6) })
        rightRow.addView(rightBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        arena.addView(leftRow, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.05f))
        arena.addView(centerCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.3f))
        arena.addView(rightRow, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.05f))
        felt.addView(arena, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // 3. Action Buttons Row (large crisp buttons just above hand fan!)
        actionBar.apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, context.dp(2), 0, context.dp(4)) }
        felt.addView(actionBar)

        // 4. Lush Single-Row Slide-to-Select Hand Fan (102dp tall!)
        handFan = SingleRowHandView(context) { toggledIds ->
            if (phase != "playing") return@SingleRowHandView
            if (autoPlay) toggleAutoPlay(false)
            for (id in toggledIds) {
                if (id in selectedIds) selectedIds.remove(id) else selectedIds.add(id)
            }
            refreshSelectionUI()
        }
        felt.addView(handFan, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(102)))

        // 5. Commercial Full-Width Dark-Gold Footer Bar (like reference screenshot!)
        val footerBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(12), context.dp(4), context.dp(12), context.dp(4))
            background = context.roundBg(0xCC061913.toInt(), 0, 0x55D4AF37, 1)
        }
        footerBar.addView(playerAvatar, LinearLayout.LayoutParams(context.dp(24), context.dp(24)))
        tvBottomInfo.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); setTypeface(null, Typeface.BOLD)
            includeFontPadding = false; setPadding(context.dp(6), 0, 0, 0)
        }
        tvFooterCoins.apply {
            setTextColor(0xFFFCD34D.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); setTypeface(null, Typeface.BOLD)
            includeFontPadding = false; setPadding(context.dp(14), 0, context.dp(14), 0)
        }
        val tvTip = TextView(context).apply {
            text = "滑动连选 · 点空白取消"
            setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); includeFontPadding = false
        }
        footerBar.addView(tvBottomInfo)
        footerBar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        footerBar.addView(tvFooterCoins)
        footerBar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        footerBar.addView(tvTip)
        felt.addView(footerBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = -context.dp(10); rightMargin = -context.dp(10)
        })

        // Floating Overlay: Card Counter Bar (记牌器) anchored cleanly at top-center below topBar!
        cardCounterBar.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(context.dp(8), context.dp(3), context.dp(8), context.dp(3))
            background = context.roundBg(0xEE051E16.toInt(), 10, Palette.GOLD_MAIN, 1)
            elevation = context.dp(12).toFloat()
            visibility = View.GONE
            setOnClickListener {
                showCounter = false
                visibility = View.GONE
            }
        }
        addView(cardCounterBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = context.dp(38)
        })

        // Floating Overlays: Combo Banner & Chat Bubbles
        tvBanner.apply {
            setTextColor(0xFFFDE047.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); setTypeface(null, Typeface.BOLD)
            setPadding(context.dp(16), context.dp(5), context.dp(16), context.dp(5))
            background = context.roundBg(0xCC061C15.toInt(), 99, Palette.GOLD_MAIN, 1)
            elevation = context.dp(11).toFloat()
            visibility = View.GONE
        }
        addView(tvBanner, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply {
            topMargin = context.dp(66)
        })

        fun styleBubble(tv: TextView) = tv.apply {
            setTextColor(Palette.TEXT_DARK); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); setTypeface(null, Typeface.BOLD)
            setPadding(context.dp(9), context.dp(4), context.dp(9), context.dp(4))
            background = context.roundBg(0xFFF8E3A3.toInt(), 10, Palette.GOLD_MAIN, 1)
            elevation = context.dp(11).toFloat()
            visibility = View.GONE
        }
        styleBubble(tvLeftBubble)
        styleBubble(tvRightBubble)
        styleBubble(tvBottomBubble)
        addView(tvLeftBubble, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            leftMargin = context.dp(14); topMargin = context.dp(42)
        })
        addView(tvRightBubble, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            rightMargin = context.dp(14); topMargin = context.dp(42)
        })
        addView(tvBottomBubble, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = context.dp(136)
        })

        dealOverlay.apply {
            clipChildren = false
            clipToPadding = false
            isClickable = false
            isFocusable = false
        }
        addView(dealOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(burstFx, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    fun stopTimers() {
        dealToken++
        isDealing = false
        handler.removeCallbacksAndMessages(null)
        dealOverlay.removeAllViews()
        for (i in 0..2) bubbleHideRunnables[i] = null
        stopTurnClock()
        burstFx.clearAll()
        listOf(tvLeftBubble, tvRightBubble, tvBottomBubble).forEach {
            it.animate().cancel(); it.visibility = View.GONE
        }
    }

    private fun stopTurnClock() {
        clockRunnable?.let { handler.removeCallbacks(it) }
        clockRunnable = null
        tvClock.visibility = View.GONE
    }

    private fun startTurnClock(seconds: Int = 15) {
        stopTurnClock()
        clockLeft = seconds
        tvClock.visibility = View.VISIBLE
        fun tick() {
            tvClock.text = "⏰ ${clockLeft}s"
            tvClock.setTextColor(if (clockLeft <= 5) 0xFFFCA5A5.toInt() else 0xFFFEF08A.toInt())
            if (clockLeft <= 0) {
                stopTurnClock()
                when {
                    phase == "bidding" && !isDealing -> bid(0)
                    phase == "doubling" -> chooseDouble(1)
                    phase == "playing" && turn == 0 && !isDealing -> {
                        val prev = if (lastPlayer == 0) null else lastCombo
                        val move = if (prev == null) CardRules.findSmartMove(hands[0], null, laiziRank, firstPdk, 0, landlord, lastPlayer, intArrayOf(hands[0].size, hands[1].size, hands[2].size)) else null
                        selectedIds.clear()
                        executePlay(0, move ?: emptyList())
                    }
                }
                return
            }
            clockLeft--
            val r = Runnable { tick() }
            clockRunnable = r
            handler.postDelayed(r, 1000L)
        }
        tick()
    }
    fun refreshProfile() {
        playerAvatar.refresh()
        if (hands[0].isNotEmpty()) renderAll()
    }

    private fun seatName(i: Int): String {
        val peers = getPeerNames()
        return when (i) {
            0 -> getNickname()
            1 -> peers.getOrNull(0) ?: "竹林散人"
            else -> peers.getOrNull(1) ?: "青衣居士"
        }
    }

    fun startGame(modeId: String) {
        stopTimers()
        mode = modeId
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        selectedIds.clear()
        landlord = -1
        lastCombo = null; lastPlayer = -1; passCount = 0
        for (i in 0..2) { playedCards[i] = null; passedFlags[i] = false }
        multiplier = 1; laiziRank = null; firstPdk = false
        mingpai = false; playCounts.fill(0); myBombsPlayed = 0
        isDealing = true; triggerDropIds = emptySet(); seenCounts.fill(0)
        if (autoPlay) toggleAutoPlay(false)

        val isPdk = modeId == "pdk-classic"
        baseScore = when (modeId) {
            "ddz-noshuffle" -> 300; "ddz-laizi" -> 200; "pdk-classic" -> 120; else -> 100
        }
        tvMode.text = GAME_CATALOG.find { it.id == modeId }?.title ?: "斗地主"
        dipaiBox.visibility = if (isPdk) View.GONE else View.VISIBLE

        if (isPdk) {
            val deck = CardRules.createDeck(false).filter {
                !(it.rank == 15 && it.suit != "♠") && !(it.rank == 14 && it.suit == "♠")
            }.shuffled().toMutableList()
            hands[0] = CardRules.sortCards(deck.subList(0, 16).toMutableList())
            hands[1] = CardRules.sortCards(deck.subList(16, 32).toMutableList())
            hands[2] = CardRules.sortCards(deck.subList(32, 48).toMutableList())
            dipai = emptyList(); phase = "playing"; firstPdk = true
            turn = hands.indexOfFirst { h -> h.any { it.rank == 3 && it.suit == "♥" } }.let { if (it < 0) 0 else it }
            tvPrompt.text = "正在发牌..."
            renderAll()
            runOneByOneDeal {
                tvPrompt.text = if (turn == 0) "你持有红桃3，滑动或点击选牌出牌！" else "${seatName(turn)} 持有红桃3先出"
                renderActionBar()
                if (isOnline() && isHost()) broadcastDealSnapshot()
                if (turn != 0) handler.postDelayed({ aiPlay() }, 700)
                else {
                    startTurnClock(15)
                    if (autoPlay && phase == "playing") handler.postDelayed({ runAutoPlayTurn() }, 550)
                }
            }
        } else {
            val deck = if (modeId == "ddz-noshuffle") {
                CardRules.createDeck(true).chunked(4).shuffled().flatten().toMutableList()
            } else {
                CardRules.createDeck(true).shuffled().toMutableList()
            }
            hands[0] = CardRules.sortCards(deck.subList(0, 17).toMutableList())
            hands[1] = CardRules.sortCards(deck.subList(17, 34).toMutableList())
            hands[2] = CardRules.sortCards(deck.subList(34, 51).toMutableList())
            dipai = deck.subList(51, 54).toList()
            if (modeId == "ddz-laizi") laiziRank = Random.nextInt(3, 16)
            phase = "bidding"; turn = 0
            tvPrompt.text = "正在发牌..."
            renderAll()
            runOneByOneDeal {
                if (isOnline() && isHost()) broadcastDealSnapshot()
                tvPrompt.text = "请叫地主（可明牌×3翻倍）"
                renderActionBar()
                startTurnClock(15)
                if (autoPlay && phase == "bidding") handler.postDelayed({ bid(1) }, 500)
            }
        }
    }

    private fun runOneByOneDeal(onComplete: () -> Unit) {
        val token = ++dealToken
        dealOverlay.removeAllViews()
        handFan.setHand(hands[0], selectedIds, laiziRank, animateDeal = true)

        fun startWhenReady(retries: Int) {
            if (token != dealToken) return
            // Wait until landscape layout has completed so the user actually sees the deal!
            if ((width <= 0 || height <= 0 || handFan.width <= 0 || width < height) && retries > 0) {
                handler.postDelayed({ startWhenReady(retries - 1) }, 70L)
                return
            }
            // Extra 220ms pause after rotation settles so the animation is 100% visible
            handler.postDelayed({
                if (token != dealToken) return@postDelayed
                executeDealSequence(token, onComplete)
            }, 220L)
        }
        startWhenReady(20)
    }

    private fun executeDealSequence(token: Int, onComplete: () -> Unit) {
        if (token != dealToken) return
        dealOverlay.removeAllViews()

        val total = hands[0].size
        if (total == 0) {
            isDealing = false
            onComplete()
            return
        }

        // Compute center deck position on the overlay
        val deckW = context.dp(46)
        val deckH = context.dp(64)
        val deckX = (dealOverlay.width - deckW) / 2f
        val deckY = (dealOverlay.height * 0.34f - deckH / 2f).coerceAtLeast(context.dp(34).toFloat())

        // Visual stacked card deck in the center of the table
        val deckStack = FrameLayout(context)
        for (layer in 0..2) {
            val back = PlayingCardView(context, null, faceDown = true, compact = false).apply {
                elevation = context.dp(4 + layer).toFloat()
            }
            deckStack.addView(back, FrameLayout.LayoutParams(deckW, deckH).apply {
                leftMargin = context.dp(layer * 2)
                topMargin = context.dp((2 - layer) * 2)
            })
        }
        dealOverlay.addView(deckStack, FrameLayout.LayoutParams(deckW + context.dp(8), deckH + context.dp(8)).apply {
            leftMargin = deckX.toInt()
            topMargin = deckY.toInt()
        })

        // Compute handFan offset relative to dealOverlay
        val ovLoc = IntArray(2)
        val fanLoc = IntArray(2)
        val leftLoc = IntArray(2)
        val rightLoc = IntArray(2)
        dealOverlay.getLocationInWindow(ovLoc)
        handFan.getLocationInWindow(fanLoc)
        tvLeftInfo.getLocationInWindow(leftLoc)
        tvRightInfo.getLocationInWindow(rightLoc)
        val fanOffX = (fanLoc[0] - ovLoc[0]).toFloat()
        val fanOffY = (fanLoc[1] - ovLoc[1]).toFloat()
        val leftTargetX = (leftLoc[0] - ovLoc[0] + tvLeftInfo.width / 2f - deckW * 0.35f)
        val leftTargetY = (leftLoc[1] - ovLoc[1] + tvLeftInfo.height / 2f - deckH * 0.35f)
        val rightTargetX = (rightLoc[0] - ovLoc[0] + tvRightInfo.width / 2f - deckW * 0.35f)
        val rightTargetY = (rightLoc[1] - ovLoc[1] + tvRightInfo.height / 2f - deckH * 0.35f)

        val interp = DecelerateInterpolator(1.4f)
        val stepMs = 62L
        val flyMs = 195L

        for (i in 0 until total) {
            handler.postDelayed({
                if (token != dealToken) return@postDelayed
                val m = handFan.getSlotMetrics(i)
                val targetX = fanOffX + m[0]
                val targetY = fanOffY + m[1]
                val cardW = m[2].toInt().coerceAtLeast(context.dp(40))
                val cardH = m[3].toInt().coerceAtLeast(context.dp(56))

                // 1. Flying card from center deck -> player's hand slot i
                val flyer = PlayingCardView(context, null, faceDown = true, compact = false).apply {
                    elevation = context.dp(10).toFloat()
                    x = deckX + (deckW - cardW) / 2f
                    y = deckY + (deckH - cardH) / 2f
                    scaleX = 0.68f
                    scaleY = 0.68f
                    rotation = -14f + (i % 5) * 6f
                }
                dealOverlay.addView(flyer, FrameLayout.LayoutParams(cardW, cardH))
                if (i % 2 == 0) SoundFx.card()

                flyer.animate()
                    .x(targetX)
                    .y(targetY)
                    .scaleX(1f)
                    .scaleY(1f)
                    .rotation(0f)
                    .setDuration(flyMs)
                    .setInterpolator(interp)
                    .withEndAction {
                        dealOverlay.removeView(flyer)
                        if (token == dealToken) handFan.revealCard(i)
                    }
                    .start()

                // 2. Simultaneously toss mini cards to left & right opponents every 2nd tick
                if (i % 2 == 0) {
                    val oppCardW = context.dp(26)
                    val oppCardH = context.dp(36)
                    listOf(leftTargetX to leftTargetY, rightTargetX to rightTargetY).forEachIndexed { oi, (ox, oy) ->
                        val oppFlyer = PlayingCardView(context, null, faceDown = true, compact = true).apply {
                            elevation = context.dp(7).toFloat()
                            x = deckX + (deckW - oppCardW) / 2f
                            y = deckY + (deckH - oppCardH) / 2f
                            rotation = if (oi == 0) -18f else 18f
                        }
                        dealOverlay.addView(oppFlyer, FrameLayout.LayoutParams(oppCardW, oppCardH))
                        oppFlyer.animate()
                            .x(ox)
                            .y(oy)
                            .alpha(0.15f)
                            .rotation(0f)
                            .setDuration(flyMs)
                            .setInterpolator(interp)
                            .withEndAction { dealOverlay.removeView(oppFlyer) }
                            .start()
                    }
                }
            }, i * stepMs)
        }

        // Finish dealing: fade out central deck stack & enable actions
        val finishMs = total * stepMs + flyMs + 60L
        handler.postDelayed({
            if (token != dealToken) return@postDelayed
            handFan.revealAllCards()
            deckStack.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(180L).withEndAction {
                dealOverlay.removeAllViews()
            }.start()
            isDealing = false
            onComplete()
        }, finishMs)
    }

    private fun toggleMingpai() {
        if (phase != "bidding" || isDealing || mingpai) return
        mingpai = true
        multiplier *= 3
        SoundFx.win()
        TableFx.vibrate(context, false)
        burstFx.playStraightStreak("明牌 ×3")
        showBanner("☀️ 明牌 ×3！")
        VoiceEngine.speakTts("明牌！三倍！", 0)
        bid(3)
    }

    private fun bid(score: Int, fromRemote: Boolean = false) {
        if (phase != "bidding" || isDealing) return
        stopTurnClock()
        SoundFx.chip()
        val baseMul = if (mingpai) 3 else 1
        if (score > 0) {
            VoiceEngine.playLandlord(0)
            landlord = 0; multiplier = score * baseMul
            triggerDropIds = dipai.map { it.id }.toSet()
            hands[0].addAll(dipai); CardRules.sortCards(hands[0])
            tvPrompt.text = "你成为地主（${score}分）！是否加倍？"
        } else {
            VoiceEngine.playPass(0)
            landlord = if (Random.nextBoolean()) 1 else 2; multiplier = 2 * baseMul
            hands[landlord].addAll(dipai); CardRules.sortCards(hands[landlord])
            tvPrompt.text = "${seatName(landlord)} 抢得地主！是否加倍？"
        }
        if (!fromRemote && isOnline()) {
            onSendGameAction(JSONObject().apply {
                put("action", "card_bid"); put("score", score); put("landlord", landlord); put("mult", multiplier)
            })
        }
        phase = "doubling"; turn = landlord
        renderAll()
        startTurnClock(10)
        if (autoPlay) handler.postDelayed({ chooseDouble(1) }, 500)
    }

    private fun chooseDouble(factor: Int, fromRemote: Boolean = false) {
        if (phase != "doubling") return
        stopTurnClock()
        if (factor > 1) {
            multiplier *= factor
            SoundFx.win()
            TableFx.vibrate(context, factor >= 4)
            val lbl = if (factor >= 4) "超级加倍 ×4！" else "加倍 ×2！"
            showBanner(lbl)
            burstFx.playStraightStreak(lbl)
            VoiceEngine.speakTts(lbl, 0)
        } else {
            SoundFx.chip()
        }
        if (!fromRemote && isOnline()) {
            onSendGameAction(JSONObject().apply { put("action", "card_double"); put("factor", factor) })
        }
        phase = "playing"; turn = landlord
        tvPrompt.text = if (turn == 0) "轮到你出牌（支持滑动连选）" else "等待 ${seatName(turn)} 出牌..."
        renderAll()
        if (turn != 0) handler.postDelayed({ aiPlay() }, 820)
        else {
            startTurnClock(15)
            if (autoPlay && phase == "playing") handler.postDelayed({ runAutoPlayTurn() }, 550)
        }
    }

    private fun showBanner(msg: String) {
        tvBanner.text = "✨ $msg ✨"
        tvBanner.visibility = View.VISIBLE
        handler.postDelayed({ tvBanner.visibility = View.GONE }, 1250)
    }

    private fun refreshSelectionUI() {
        if (!isDealing) {
            handFan.setHand(hands[0], selectedIds, laiziRank, animateDeal = false, dropInIds = triggerDropIds)
            triggerDropIds = emptySet()
        }
        renderActionBar()
    }

    private fun playerHint() {
        if (phase != "playing" || turn != 0 || isDealing) return
        val prev = if (lastPlayer == 0) null else lastCombo
        val move = CardRules.findSmartMove(hands[0], prev, laiziRank, firstPdk, 0, landlord, lastPlayer, intArrayOf(hands[0].size, hands[1].size, hands[2].size))
        selectedIds.clear()
        if (move != null) {
            move.forEach { selectedIds.add(it.id) }
            SoundFx.card()
            refreshSelectionUI()
        } else {
            onToast("没有大过上家的牌，请点「不出」")
        }
    }

    private fun playerPass() {
        if (phase != "playing" || turn != 0 || isDealing) return
        if (lastCombo == null || lastPlayer == 0) { onToast("你是先手，必须出牌"); return }
        if (mode == "pdk-classic" && CardRules.findBestMove(hands[0], lastCombo, null, false) != null) {
            onToast("跑得快规则：有牌必管！可点「提示」"); return
        }
        selectedIds.clear()
        executePlay(0, emptyList())
    }

    private fun playerPlay() {
        if (phase != "playing" || turn != 0 || isDealing) return
        val picked = hands[0].filter { selectedIds.contains(it.id) }
        if (picked.isEmpty()) { onToast("请点击或滑动选牌"); return }
        if (firstPdk && picked.none { it.rank == 3 && it.suit == "♥" }) { onToast("跑得快首轮必须包含红桃3"); return }
        val combo = CardRules.analyzeCombo(picked, laiziRank)
        if (combo == null) { onToast("当前所选牌型不合法"); return }
        val prev = if (lastPlayer == 0) null else lastCombo
        if (!CardRules.canBeat(combo, prev)) { onToast("所选牌型无法大过上家"); return }
        selectedIds.clear()
        executePlay(0, picked, combo)
    }

    private fun executePlay(seat: Int, cards: List<PlayingCard>, pre: CardCombo? = null, fromRemote: Boolean = false) {
        if (seat == 0) stopTurnClock()
        if (!fromRemote && seat == 0 && isOnline()) {
            onSendGameAction(JSONObject().apply {
                put("action", "card_play"); put("seat", seat)
                put("ids", JSONArray(cards.map { it.id }))
            })
        }
        if (cards.isEmpty()) {
            playedCards[seat] = null; passedFlags[seat] = true; passCount++
            if (passCount >= 2) { lastCombo = null; lastPlayer = -1; passCount = 0 }
            SoundFx.card()
            VoiceEngine.playPass(seat)
        } else {
            val combo = pre ?: CardRules.analyzeCombo(cards, laiziRank)!!
            val ids = cards.map { it.id }.toSet()
            hands[seat].removeAll { it.id in ids }
            cards.forEach { if (it.rank in 3..17) seenCounts[it.rank]++ }
            playedCards[seat] = CardRules.sortCards(cards.toMutableList())
            passedFlags[seat] = false; lastCombo = combo; lastPlayer = seat; passCount = 0; firstPdk = false

            playCounts[seat]++
            if (combo.type == "bomb" || combo.type == "rocket") {
                multiplier *= 2; SoundFx.bomb(); showBanner(combo.label)
                burstFx.playBombExplosion(); TableFx.vibrate(context, true)
                if (seat == 0) myBombsPlayed++
            } else if (combo.type in listOf("straight", "pairStraight", "plane", "plane1")) {
                SoundFx.card(); showBanner(combo.label)
                burstFx.playStraightStreak(combo.label); TableFx.vibrate(context, false)
            } else SoundFx.card()

            val rem = hands[seat].size
            if (rem == 0) {
                VoiceEngine.speakCombo(combo, cards, seat)
                finishGame(seat); return
            } else if (rem == 1 || rem == 2) {
                if (combo.type in listOf("rocket", "bomb", "straight", "plane", "plane1")) {
                    VoiceEngine.speakCombo(combo, cards, seat)
                    handler.postDelayed({ VoiceEngine.playLowCard(rem, seat) }, 750L)
                } else {
                    VoiceEngine.playLowCard(rem, seat)
                }
            } else {
                VoiceEngine.speakCombo(combo, cards, seat)
            }
        }
        turn = (seat + 1) % 3
        if (lastPlayer == turn) {
            for (i in 0..2) { playedCards[i] = null; passedFlags[i] = false }
            lastCombo = null
        }
        tvPrompt.text = if (turn == 0) "轮到你出牌（支持滑动连选）" else "等待 ${seatName(turn)} 出牌..."
        renderAll()
        if (turn != 0) handler.postDelayed({ aiPlay() }, 780)
        else {
            startTurnClock(15)
            if (autoPlay && phase == "playing") handler.postDelayed({ runAutoPlayTurn() }, 550)
        }
    }

    private fun toggleAutoPlay(enable: Boolean) {
        autoPlay = enable
        btnAutoPlay.text = if (autoPlay) "🤖 托管中" else "🤖 托管"
        btnAutoPlay.setTextColor(if (autoPlay) Palette.TEXT_DARK else Palette.GOLD_LIGHT)
        btnAutoPlay.background = if (autoPlay) {
            context.gradBg(0xFFF3D277.toInt(), 0xFFB8861B.toInt(), 11, 0xAAFFF2C6.toInt(), 1)
        } else {
            context.roundBg(0x66000000, 11, 0x55D4AF37, 1)
        }
        btnAutoPlay.setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
        if (autoPlay) {
            onToast("已开启 AI 托管，点任意牌可随时接管")
            if (!isDealing) {
                if (phase == "bidding") handler.postDelayed({ bid(1) }, 450)
                else if (phase == "playing" && turn == 0) handler.postDelayed({ runAutoPlayTurn() }, 450)
            }
        }
    }

    private fun runAutoPlayTurn() {
        if (!autoPlay || phase != "playing" || turn != 0 || isDealing) return
        val prev = if (lastPlayer == 0) null else lastCombo
        val move = CardRules.findSmartMove(hands[0], prev, laiziRank, firstPdk, 0, landlord, lastPlayer, intArrayOf(hands[0].size, hands[1].size, hands[2].size))
        selectedIds.clear()
        executePlay(0, move ?: emptyList())
    }

    private fun openTableChat() {
        context.showQuickChatDialog(
            onSendPhrase = { phrase ->
                VoiceEngine.playQuickPhrase(phrase, 0)
                showChatBubble(0, phrase.text)
                onSendTableChat(phrase.text)
                // Contextual AI banter only in offline single-player rooms
                if (getPeerNames().isEmpty()) {
                    val replySeat = if (Random.nextBoolean()) 1 else 2
                    handler.postDelayed({
                        showChatBubble(replySeat, phrase.aiReply)
                        VoiceEngine.speakTts(phrase.aiReply, replySeat)
                    }, 950L)
                }
            },
            onSendCustom = { msg ->
                VoiceEngine.speakTts(msg, 0)
                showChatBubble(0, msg)
                onSendTableChat(msg)
            }
        )
    }

    fun showChatBubble(seat: Int, text: String) {
        val idx = seat.coerceIn(0, 2)
        val tv = when (idx) {
            2 -> tvLeftBubble
            1 -> tvRightBubble
            else -> tvBottomBubble
        }
        bubbleHideRunnables[idx]?.let { handler.removeCallbacks(it) }
        tv.animate().cancel()
        tv.text = "💬 $text"
        tv.visibility = View.VISIBLE
        tv.alpha = 0f
        tv.animate().alpha(1f).setDuration(150L).start()
        val hide = Runnable {
            tv.animate().alpha(0f).setDuration(250L).withEndAction { tv.visibility = View.GONE }.start()
        }
        bubbleHideRunnables[idx] = hide
        handler.postDelayed(hide, 3200L)
    }

    private fun updateCounterBar() {
        if (!showCounter) return
        cardCounterBar.removeAllViews()
        val isPdk = mode == "pdk-classic"
        val myCounts = IntArray(18)
        hands[0].forEach { if (it.rank in 3..17) myCounts[it.rank]++ }

        val cols = if (isPdk) {
            listOf("2" to 15, "A" to 14, "K" to 13, "Q" to 12, "J" to 11, "10" to 10, "9" to 9, "8" to 8, "7" to 7, "6" to 6, "5" to 5, "4" to 4, "3" to 3)
        } else {
            listOf("王" to 16, "2" to 15, "A" to 14, "K" to 13, "Q" to 12, "J" to 11, "10" to 10, "9" to 9, "8" to 8, "7" to 7, "6" to 6, "5" to 5, "4" to 4, "3" to 3)
        }

        cols.forEach { (lbl, r) ->
            val rem = if (r == 16) {
                (2 - seenCounts[16] - seenCounts[17] - myCounts[16] - myCounts[17]).coerceAtLeast(0)
            } else {
                val deckTotal = if (isPdk && r == 15) 1 else if (isPdk && r == 14) 3 else 4
                (deckTotal - seenCounts[r] - myCounts[r]).coerceAtLeast(0)
            }
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                addView(TextView(context).apply {
                    text = lbl; setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); includeFontPadding = false
                })
                addView(TextView(context).apply {
                    text = rem.toString()
                    setTextColor(if (rem > 0) Palette.GOLD_LIGHT else 0x55B5D6C9)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); setTypeface(null, Typeface.BOLD); includeFontPadding = false
                })
            }
            cardCounterBar.addView(cell, LinearLayout.LayoutParams(context.dp(24), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun aiPlay() {
        if (phase != "playing" || turn == 0) return
        val seat = turn
        val prev = if (lastPlayer == seat) null else lastCombo
        val move = CardRules.findSmartMove(hands[seat], prev, laiziRank, firstPdk, seat, landlord, lastPlayer, intArrayOf(hands[0].size, hands[1].size, hands[2].size))
        executePlay(seat, move ?: emptyList())
    }

    fun broadcastDealSnapshot() {
        if (!isOnline() || !isHost()) return
        fun enc(list: List<PlayingCard>) = JSONArray().apply {
            list.forEach { c -> put(JSONObject().apply { put("id", c.id); put("r", c.rank); put("s", c.suit); put("red", c.isRed) }) }
        }
        onSendGameAction(JSONObject().apply {
            put("action", "card_sync")
            put("syncId", System.currentTimeMillis())
            put("mode", mode)
            put("phase", phase)
            put("turn", turn)
            put("landlord", landlord)
            put("mult", multiplier)
            put("laizi", laiziRank ?: -1)
            put("h0", enc(hands[0])); put("h1", enc(hands[1])); put("h2", enc(hands[2]))
            put("dipai", enc(dipai))
        })
    }

    fun onRemoteGameAction(obj: JSONObject) {
        when (obj.optString("action")) {
            "card_sync" -> {
                if (isHost()) return
                val sid = obj.optLong("syncId", 0L)
                if (sid > 0L && sid == lastSyncId) return
                lastSyncId = sid
                fun dec(arr: JSONArray?): MutableList<PlayingCard> {
                    val out = mutableListOf<PlayingCard>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            out.add(PlayingCard(o.getInt("id"), o.getInt("r"), o.getString("s"), o.getBoolean("red")))
                        }
                    }
                    return out
                }
                stopTimers()
                selectedIds.clear()
                mode = obj.optString("mode", mode)
                hands[0] = dec(obj.optJSONArray("h1"))
                hands[1] = dec(obj.optJSONArray("h2"))
                hands[2] = dec(obj.optJSONArray("h0"))
                dipai = dec(obj.optJSONArray("dipai"))
                val lz = obj.optInt("laizi", -1)
                laiziRank = if (lz > 0) lz else null
                multiplier = obj.optInt("mult", 1)
                landlord = obj.optInt("landlord", -1)
                phase = obj.optString("phase", "bidding")
                turn = obj.optInt("turn", 0)
                tvPrompt.text = when (phase) {
                    "bidding" -> "请叫地主（可明牌×3翻倍）"
                    "doubling" -> "请选择是否加倍"
                    else -> if (turn == 0) "轮到你出牌" else "等待 ${seatName(turn)} 出牌"
                }
                onToast("📡 已与房主同步牌局")
                renderAll()
            }
            "card_bid" -> {
                if (phase == "bidding") bid(obj.optInt("score", 0), fromRemote = true)
            }
            "card_double" -> {
                if (phase == "doubling") chooseDouble(obj.optInt("factor", 1), fromRemote = true)
            }
            "card_play" -> {
                val rSeat = obj.optInt("seat", 1)
                val localSeat = if (rSeat == 0) 2 else 1
                val arr = obj.optJSONArray("ids")
                val ids = mutableSetOf<Int>()
                if (arr != null) for (i in 0 until arr.length()) ids.add(arr.getInt(i))
                val cards = hands[localSeat].filter { it.id in ids }
                if (phase == "playing") executePlay(localSeat, cards, fromRemote = true)
            }
        }
    }

    private fun finishGame(winnerSeat: Int) {
        stopTurnClock()
        phase = "over"
        val isPdk = mode == "pdk-classic"
        val won: Boolean
        var desc: String
        var wasSpring = false
        if (isPdk) {
            won = winnerSeat == 0
            desc = if (won) "你率先出完手牌，拿下本局！" else "${seatName(winnerSeat)} 率先出完手牌。"
        } else {
            val lWon = winnerSeat == landlord
            val isSpring = lWon && (0..2).filter { it != landlord }.all { playCounts[it] == 0 }
            val isAntiSpring = !lWon && landlord in 0..2 && playCounts[landlord] <= 1
            if (isSpring || isAntiSpring) {
                wasSpring = true
                multiplier *= 2
                val tag = if (isSpring) "🌸 春天 ×2！" else "⚡ 反春天 ×2！"
                burstFx.playSpringCelebration(tag)
                TableFx.vibrate(context, true)
                VoiceEngine.speakTts(if (isSpring) "春天！全场翻倍！" else "反春天！翻倍！", winnerSeat)
            }
            won = (landlord == 0 && lWon) || (landlord != 0 && !lWon)
            val springSuffix = if (isSpring) " · 🌸春天翻倍" else if (isAntiSpring) " · ⚡反春天翻倍" else ""
            desc = if (lWon) "地主 ${seatName(landlord)} 获胜（${multiplier}倍$springSuffix）" else "农民联手获胜（${multiplier}倍$springSuffix）"
        }
        renderAll()
        val delta = baseScore * multiplier * if (won) 1 else -1
        StatsStore.recordGame(context, mode, won, multiplier, wasSpring, false, myBombsPlayed)
        if (won) SoundFx.win() else SoundFx.lose()
        onGameOver(won, desc, delta)
    }

    private fun buildSmallCard(c: PlayingCard): View {
        val isLaizi = laiziRank != null && c.rank == laiziRank
        return PlayingCardView(context, c, isLaizi = isLaizi, isSelected = false, faceDown = false, compact = true).apply {
            elevation = context.dp(2).toFloat()
            layoutParams = LinearLayout.LayoutParams(context.dp(38), context.dp(52))
        }
    }

    private fun renderPlayedBox(box: LinearLayout, seat: Int) {
        box.removeAllViews()
        if (passedFlags[seat]) {
            box.addView(TextView(context).apply {
                text = "不要"; setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setPadding(context.dp(9), context.dp(3), context.dp(9), context.dp(3))
                background = context.roundBg(0x66000000, 99, 0x33FFFFFF, 1)
            })
        } else {
            val list = playedCards[seat] ?: return
            list.forEachIndexed { idx, c ->
                val v = buildSmallCard(c)
                val lp = v.layoutParams as LinearLayout.LayoutParams
                if (idx > 0) lp.leftMargin = -context.dp(15)
                box.addView(v, lp)
            }
        }
    }

    private fun renderActionBar() {
        actionBar.removeAllViews()
        val gap = context.dp(8)
        if (isDealing) {
            actionBar.addView(TextView(context).apply {
                text = "🃏 正在发牌中..."; setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            })
        } else if (phase == "bidding") {
            listOf(0 to "不叫", 1 to "1分", 2 to "2分", 3 to "3分抢地主").forEachIndexed { idx, (sc, lbl) ->
                val style = when (sc) { 0 -> "crimson"; 3 -> "gold"; else -> "jade" }
                val b = context.makeStyledButton(lbl, style, 11.5f) { bid(sc) }.apply {
                    setPadding(context.dp(11), context.dp(5), context.dp(11), context.dp(5)); includeFontPadding = false; minHeight = 0; minimumHeight = 0
                }
                actionBar.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (idx > 0) leftMargin = gap })
            }
            if (!mingpai) {
                val bm = context.makeStyledButton("☀️ 明牌×3", "gold", 11.5f) { toggleMingpai() }.apply {
                    setPadding(context.dp(11), context.dp(5), context.dp(11), context.dp(5)); includeFontPadding = false; minHeight = 0; minimumHeight = 0
                }
                actionBar.addView(bm, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = gap })
            }
        } else if (phase == "doubling") {
            listOf(1 to "不加倍", 2 to "加倍 ×2", 4 to "🔥 超级加倍 ×4").forEachIndexed { idx, (fac, lbl) ->
                val style = when (fac) { 1 -> "dark"; 2 -> "jade"; else -> "gold" }
                val b = context.makeStyledButton(lbl, style, 12f) { chooseDouble(fac) }.apply {
                    setPadding(context.dp(13), context.dp(5), context.dp(13), context.dp(5)); includeFontPadding = false; minHeight = 0; minimumHeight = 0
                }
                actionBar.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (idx > 0) leftMargin = gap })
            }
        } else if (phase == "playing" && turn == 0) {
            val picked = hands[0].filter { it.id in selectedIds }
            val combo = CardRules.analyzeCombo(picked, laiziRank)
            val prev = if (lastPlayer == 0) null else lastCombo
            val validPlay = combo != null && CardRules.canBeat(combo, prev) && (!firstPdk || picked.any { it.rank == 3 && it.suit == "♥" })

            val canPass = lastCombo != null && lastPlayer != 0
            val bPass = context.makeStyledButton("不出", "crimson", 12f) { playerPass() }.apply { setEnabledStyled(canPass) }
            val bHint = context.makeStyledButton("💡 提示", "jade", 12f) { playerHint() }
            val bClear = context.makeStyledButton("重选", "dark", 12f) { selectedIds.clear(); refreshSelectionUI() }.apply { setEnabledStyled(selectedIds.isNotEmpty()) }
            val playLabel = if (combo != null && validPlay) "出牌 (${combo.label.replace("！", "")})" else "出牌"
            val bPlay = context.makeStyledButton(playLabel, "gold", 12.5f) { playerPlay() }.apply { setEnabledStyled(validPlay) }

            listOf(bPass, bHint, bClear, bPlay).forEachIndexed { idx, b ->
                b.setPadding(context.dp(12), context.dp(5), context.dp(12), context.dp(5))
                b.includeFontPadding = false; b.minHeight = 0; b.minimumHeight = 0
                actionBar.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (idx > 0) leftMargin = gap })
            }
        } else {
            actionBar.addView(TextView(context).apply {
                text = "对手思考出牌中..."; setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            })
        }
    }

    private fun renderAll() {
        tvMult.text = "底分 $baseScore · ${multiplier}倍"
        if (laiziRank != null) {
            tvLaizi.visibility = View.VISIBLE; tvLaizi.text = "✨ 癞:${CardRules.rankLabel(laiziRank!!)}"
        } else tvLaizi.visibility = View.GONE

        dipaiBox.removeAllViews()
        dipaiBox.addView(TextView(context).apply { text = "底牌 "; setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f) })
        if (phase == "bidding") {
            repeat(3) {
                dipaiBox.addView(PlayingCardView(context, null, faceDown = true, compact = true), LinearLayout.LayoutParams(context.dp(17), context.dp(23)).apply { leftMargin = context.dp(2) })
            }
        } else {
            dipai.forEach { c ->
                dipaiBox.addView(PlayingCardView(context, c, faceDown = false, compact = true), LinearLayout.LayoutParams(context.dp(20), context.dp(26)).apply { leftMargin = context.dp(2) })
            }
        }

        val lRole = if (landlord == 2) "\n[地主]" else ""
        val rRole = if (landlord == 1) "\n[地主]" else ""
        val bRole = if (landlord == 0) " [地主]" else ""
        fun warnInline(sz: Int) = if (phase == "playing" && sz == 1) " 🔥报单" else if (phase == "playing" && sz == 2) " ⚠️报双" else ""
        fun warnLine(sz: Int) = if (phase == "playing" && sz == 1) "\n🔥报单" else if (phase == "playing" && sz == 2) "\n⚠️报双" else ""
        tvLeftInfo.text = "${seatName(2)}$lRole\n余 ${hands[2].size} 张${warnLine(hands[2].size)}"
        tvRightInfo.text = "${seatName(1)}$rRole\n余 ${hands[1].size} 张${warnLine(hands[1].size)}"
        tvBottomInfo.text = "${seatName(0)}$bRole · 余牌 ${hands[0].size}${warnInline(hands[0].size)}"
        tvFooterCoins.text = "🪙 %,d  ·  倍 %d".format(getCoins(), multiplier)
        updateCounterBar()

        renderPlayedBox(leftPlayedBox, 2)
        renderPlayedBox(rightPlayedBox, 1)
        renderPlayedBox(bottomPlayedBox, 0)
        handFan.setHand(hands[0], selectedIds, laiziRank)
        renderActionBar()
    }
}
