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

/**
 * 起点状态锁定滑选：ACTION_DOWN 时起点牌未选中，则覆盖区间统一变为选中；
 * 起点牌已选中，则覆盖区间统一变为取消选中。区间外的选中状态保持不变。
 */
fun applySlideSelection(
    currentSelected: Set<Int>,
    rangeIds: List<Int>,
    anchorId: Int
): Set<Int> {
    val select = anchorId !in currentSelected
    val result = currentSelected.toMutableSet()
    for (id in rangeIds) {
        if (select) result.add(id) else result.remove(id)
    }
    return result
}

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
    private val onToggleRange: (List<Int>, Int) -> Unit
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
    private var dragSelectTarget = false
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
            val effectiveSel = if (inDrag) dragSelectTarget else isSel
            v.alpha = if (inDrag) 0.80f else 1f
            v.translationY = if (effectiveSel) -context.dp(14).toFloat() else 0f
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
                    dragSelectTarget = cards[idx].id !in selectedIds
                    updateDragHighlight()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragStartIdx >= 0) {
                    val idx = hitIndex(event.x)
                    if (idx >= 0 && idx != dragCurIdx) {
                        dragCurIdx = idx
                        SoundFx.slideStep(kotlin.math.abs(dragCurIdx - dragStartIdx))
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
                    val anchorId = cards[dragStartIdx].id
                    dragStartIdx = -1
                    dragCurIdx = -1
                    updateDragHighlight()
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        SoundFx.card()
                        onToggleRange(ids, anchorId)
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
    /** 标准三人叫分/加倍权威状态机；单机与联机房主唯一推进，客户端由权威快照重建。 */
    private val flow = DdzBiddingFlow()
    private var landlord: Int
        get() = flow.landlord
        set(value) { flow.landlord = value }
    private var turn: Int
        get() = flow.turn
        set(value) { flow.turn = value }
    private var phase: String
        get() = flow.phase
        set(value) { flow.phase = value }
    private var baseScore = 100
    private var multiplier: Int
        get() = flow.multiplier
        set(value) { flow.multiplier = value }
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
    /** 本局轻量牌谱步进流（仅终局写入 .qmr，不参与任何玩法/联机/存档协议） */
    private val replaySteps = mutableListOf<ReplayStep>()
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
    private val pdkBombCounts = IntArray(3)
    private var myBombsPlayed = 0
    private var lastSyncId = 0L
    private var lastBidScore = 0
    private var syncSeq = 0
    private var finishedSyncSeq = -1L
    private var safeLeft = 0
    private var safeRight = 0
    private val feltBasePadH: Int = context.dp(10)
    private val footerBasePadH: Int = context.dp(12)
    private val felt = LinearLayout(context)
    private val footerBar = LinearLayout(context)

    /** 横屏挖孔安全区：根节点与绿绒背景保持 0 padding 全出血，仅内部内容与底栏文字避让。 */
    fun setSafeAreaInsets(left: Int, right: Int) {
        safeLeft = left.coerceAtLeast(0)
        safeRight = right.coerceAtLeast(0)
        setPadding(0, 0, 0, 0)
        felt.setPadding(feltBasePadH + safeLeft, context.dp(6), feltBasePadH + safeRight, 0)
        footerBar.setPadding(footerBasePadH + safeLeft, context.dp(4), footerBasePadH + safeRight, context.dp(4))
        (footerBar.layoutParams as? LinearLayout.LayoutParams)?.apply {
            leftMargin = -felt.paddingLeft
            rightMargin = -felt.paddingRight
        }
        val leftBubbleLp = tvLeftBubble.layoutParams as? FrameLayout.LayoutParams
        leftBubbleLp?.leftMargin = context.dp(14) + safeLeft
        val rightBubbleLp = tvRightBubble.layoutParams as? FrameLayout.LayoutParams
        rightBubbleLp?.rightMargin = context.dp(14) + safeRight
    }

    init {
        setPadding(0, 0, 0, 0)
        background = context.gradBg(0xFF145944.toInt(), 0xFF0A3226.toInt(), 0, 0x44D4AF37, 0)
        clipChildren = false
        clipToPadding = false

        felt.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(feltBasePadH, context.dp(6), feltBasePadH, 0)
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

        // 1. Commercial Top Bar: [🏠] [🔊] [❓] [底牌 3张] [模式/倍率/癞子] --- [📊 记牌] [🤖 托管] [💬] [重发]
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
        topBar.addView(compactBtn("❓", "dark", 11f) {
            GameTutorialUi.showModeTutorial(context, mode)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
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
        handFan = SingleRowHandView(context) { rangeIds, anchorId ->
            // 点任意手牌即可随时取消本机托管（含叫分/加倍/出牌阶段）
            if (autoPlay) toggleAutoPlay(false)
            if (phase != "playing") return@SingleRowHandView
            val next = applySlideSelection(selectedIds, rangeIds, anchorId)
            selectedIds.clear()
            selectedIds.addAll(next)
            refreshSelectionUI()
        }
        felt.addView(handFan, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(102)))

        // 5. Commercial Full-Width Dark-Gold Footer Bar (like reference screenshot!)
        footerBar.apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(footerBasePadH, context.dp(4), footerBasePadH, context.dp(4))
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
                val onlineClient = isOnline() && !isHost()
                when {
                    phase == "bidding" && turn == 0 && !isDealing -> if (onlineClient) requestBid(0) else bid(0)
                    phase == "doubling" && turn == 0 -> if (onlineClient) requestDouble(1) else chooseDouble(1)
                    phase == "playing" && turn == 0 && !isDealing -> {
                        val prev = if (lastPlayer == 0) null else lastCombo
                        val move = if (mode == "pdk-classic") {
                            PdkRules.findMandatoryMove(hands[0], prev, firstPdk, hands[1].size)
                        } else if (prev == null) {
                            CardRules.findSmartMove(hands[0], null, laiziRank, firstPdk, 0, landlord, lastPlayer, intArrayOf(hands[0].size, hands[1].size, hands[2].size))
                        } else null
                        selectedIds.clear()
                        if (onlineClient) requestPlay(move ?: emptyList())
                        else executePlay(0, move ?: emptyList())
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

    private fun seatName(i: Int): String = OnlineSeatMapper.seatDisplayName(
        localSeat = i,
        isOnline = isOnline(),
        isHost = isHost(),
        myName = getNickname(),
        peers = getPeerNames()
    )

    fun startGame(modeId: String) {
        stopTimers()
        mode = modeId
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        selectedIds.clear()
        replaySteps.clear()
        flow.reset() // 随机决定首叫席位，重置叫分/加倍全部状态
        lastBidScore = 0
        lastCombo = null; lastPlayer = -1; passCount = 0
        for (i in 0..2) { playedCards[i] = null; passedFlags[i] = false }
        laiziRank = null; firstPdk = false
        mingpai = false; playCounts.fill(0); pdkBombCounts.fill(0); myBombsPlayed = 0
        isDealing = true; triggerDropIds = emptySet(); seenCounts.fill(0)
        if (autoPlay) toggleAutoPlay(false)

        val isPdk = modeId == "pdk-classic"
        baseScore = when (modeId) {
            "ddz-noshuffle" -> 300; "ddz-laizi" -> 200; "pdk-classic" -> 120; else -> 100
        }
        tvMode.text = GAME_CATALOG.find { it.id == modeId }?.title ?: "斗地主"
        dipaiBox.visibility = if (isPdk) View.GONE else View.VISIBLE
        syncSeq = 0
        lastSyncId = 0
        finishedSyncSeq = -1

        if (isOnline() && !isHost()) {
            // 开局零竞态：客户端绝不本地随机洗牌/发牌/跑 AI，只清空旧牌桌并主动请求房主权威快照
            for (i in 0..2) hands[i].clear()
            dipai = emptyList()
            isDealing = false
            phase = "waiting_sync"
            turn = 0
            tvPrompt.text = "📡 等待房主发牌同步..."
            renderAll()
            onSendGameAction(JSONObject().apply { put("action", "card_sync_req") })
            return
        }

        if (isPdk) {
            val deck = PdkRules.createDeck().shuffled().toMutableList()
            hands[0] = CardRules.sortCards(deck.subList(0, 16).toMutableList())
            hands[1] = CardRules.sortCards(deck.subList(16, 32).toMutableList())
            hands[2] = CardRules.sortCards(deck.subList(32, 48).toMutableList())
            dipai = emptyList(); phase = "playing"; firstPdk = true
            turn = hands.indexOfFirst { PdkRules.hasSpadeThree(it) }.let { if (it < 0) 0 else it }
            tvPrompt.text = "正在发牌..."
            renderAll()
            runOneByOneDeal {
                if (isOnline() && isHost()) broadcastDealSnapshot()
                scheduleNextTurn()
                if (turn == 0) tvPrompt.text = "你持有黑桃3，滑动或点击选牌出牌！"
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
            // phase/turn 由 flow.reset() 统一初始化为 bidding / 随机首叫席位
            tvPrompt.text = "正在发牌..."
            renderAll()
            runOneByOneDeal {
                if (isOnline() && isHost()) broadcastDealSnapshot()
                scheduleBidding()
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
        if (isOnline() && !isHost()) {
            requestBid(3)
            return
        }
        mingpai = true
        flow.setMingpai()
        SoundFx.win()
        TableFx.vibrate(context, false)
        burstFx.playStraightStreak("明牌 ×3")
        showBanner("☀️ 明牌 ×3！")
        VoiceEngine.speakTts("明牌！三倍！", 0)
        bid(3)
    }

    /** 客户端仅发送叫分请求，由房主权威结算并广播完整快照（含地主绝对席位与底牌归属）。 */
    private fun requestBid(score: Int) {
        if (phase != "bidding" || isDealing || turn != 0) return
        replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_BID, score))
        onSendGameAction(JSONObject().apply {
            put("action", "card_bid_req")
            put("seat", OnlineSeatMapper.localToHost(0, isHost(), 3))
            put("score", score)
        })
        tvPrompt.text = "📡 等待房主确认叫分..."
        renderActionBar()
    }

    /** 客户端仅发送加倍请求，由房主权威结算并广播。 */
    private fun requestDouble(factor: Int) {
        if (phase != "doubling" || turn != 0) return
        replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_DOUBLE, factor))
        onSendGameAction(JSONObject().apply {
            put("action", "card_double_req")
            put("seat", OnlineSeatMapper.localToHost(0, isHost(), 3))
            put("factor", factor)
        })
        tvPrompt.text = "📡 等待房主确认加倍..."
        renderActionBar()
    }

    /** 客户端仅发送出牌/不出请求，由房主校验后广播权威牌桌状态。 */
    private fun requestPlay(cards: List<PlayingCard>) {
        if (phase != "playing" || turn != 0 || isDealing) return
        onSendGameAction(JSONObject().apply {
            put("action", "card_play_req")
            put("seat", OnlineSeatMapper.localToHost(0, isHost(), 3))
            put("ids", JSONArray(cards.map { it.id }))
        })
        stopTurnClock()
        tvPrompt.text = "📡 等待房主确认出牌..."
        renderActionBar()
    }

    /** 仅单机非 0 席位与联机房主侧补位 AI（席位 2）可由本机驱动；客户端与远端真人席位永不驱动。 */
    private fun canRunLocalAiAt(seat: Int): Boolean {
        if (seat !in 1..2) return false
        return if (isOnline()) OnlineSeatMapper.isHostAiSeat(seat, isHost(), 3) else true
    }

    /** 联机时只有房主执行权威叫分；房主席位 1 只接受客户端 card_bid_req，席位 2 由房主 AI 决策。 */
    private fun bid(score: Int, fromRemote: Boolean = false) {
        if (phase != "bidding" || isDealing) return
        if (isOnline()) {
            if (!isHost()) return
            if (turn == 1 && !fromRemote) return
            if (turn !in 0..2) return
        }
        val result = flow.applyBid(turn, score) ?: return
        replaySteps.add(ReplayStep(result.seat, ReplayCodec.ACTION_BID, result.validScore))
        stopTurnClock()
        SoundFx.chip()
        lastBidScore = result.validScore
        if (result.validScore > 0) VoiceEngine.playLandlord(result.seat) else VoiceEngine.playPass(result.seat)
        if (result.biddingEnded) {
            // 叫分结束：3 张底牌归入地主手牌并排序亮出，进入轮流加倍
            triggerDropIds = dipai.map { it.id }.toSet()
            hands[result.landlord].addAll(dipai)
            CardRules.sortCards(hands[result.landlord])
            tvPrompt.text = if (result.validScore > 0) {
                if (result.landlord == 0) "你成为地主（${result.winningBid}分）！是否加倍？"
                else "${seatName(result.landlord)} 叫${result.winningBid}分抢得地主！"
            } else {
                if (result.landlord == 0) "三家均不叫，你以1分兜底成为地主！是否加倍？"
                else "三家均不叫，${seatName(result.landlord)} 以1分兜底成为地主！"
            }
            if (isOnline() && isHost()) broadcastDealSnapshot()
            scheduleDoubling()
        } else {
            tvPrompt.text = if (result.validScore > 0) "${seatName(result.seat)} 叫${result.validScore}分" else "${seatName(result.seat)} 不叫"
            if (isOnline() && isHost()) broadcastDealSnapshot()
            scheduleBidding()
        }
    }

    /** 联机时只有房主执行权威加倍并广播快照；3 家表态完后由地主先出牌。 */
    private fun chooseDouble(factor: Int, fromRemote: Boolean = false) {
        if (phase != "doubling") return
        if (isOnline()) {
            if (!isHost()) return
            if (turn == 1 && !fromRemote) return
        }
        val result = flow.applyDouble(turn, factor) ?: return
        replaySteps.add(ReplayStep(turn, ReplayCodec.ACTION_DOUBLE, result.validFactor))
        stopTurnClock()
        if (result.validFactor > 1) {
            SoundFx.win()
            TableFx.vibrate(context, result.validFactor >= 4)
            val lbl = if (result.validFactor >= 4) "超级加倍 ×4！" else "加倍 ×2！"
            showBanner(lbl)
            burstFx.playStraightStreak(lbl)
            VoiceEngine.speakTts(lbl, 0)
        } else {
            SoundFx.chip()
        }
        if (isOnline() && isHost()) broadcastDealSnapshot()
        if (result.doublingEnded) scheduleNextTurn() else scheduleDoubling()
    }

    /** 本机托管叫分：仅在轮到本地席位时评估合法叫分（0 或高于当前最高分）。 */
    private fun runAutoBid() {
        if (!autoPlay || phase != "bidding" || turn != 0 || isDealing) return
        val score = DdzBiddingFlow.suggestBid(hands[0].map { it.rank }, flow.highestBid)
        if (isOnline() && !isHost()) requestBid(score) else bid(score)
    }

    /** 本机托管加倍：仅在轮到本地席位时决定是否加倍。 */
    private fun runAutoDouble() {
        if (!autoPlay || phase != "doubling" || turn != 0) return
        val factor = DdzBiddingFlow.suggestDouble(hands[0].map { it.rank })
        if (isOnline() && !isHost()) requestDouble(factor) else chooseDouble(factor)
    }

    private fun scheduleBidding() {
        if (phase != "bidding" || isDealing) return
        renderAll()
        tvPrompt.text = if (turn == 0) "请叫分（可明牌×3翻倍）" else "等待 ${seatName(turn)} 叫分..."
        if (turn == 0) {
            startTurnClock(15)
            if (autoPlay) handler.postDelayed({ runAutoBid() }, 450L)
            return
        }
        // 客户端绝不驱动任何其他席位的本地 AI；房主席位 1 等待远端 card_bid_req
        val seat = turn
        if (canRunLocalAiAt(seat)) {
            handler.postDelayed({
                if (phase != "bidding" || turn != seat || isDealing) return@postDelayed
                val score = DdzBiddingFlow.suggestBid(hands[seat].map { it.rank }, flow.highestBid)
                bid(score)
            }, 650L)
        }
    }

    private fun scheduleDoubling() {
        if (phase != "doubling") return
        renderAll()
        tvPrompt.text = if (turn == 0) "请选择是否加倍" else "等待 ${seatName(turn)} 选择加倍..."
        if (turn == 0) {
            startTurnClock(10)
            if (autoPlay) handler.postDelayed({ runAutoDouble() }, 450L)
            return
        }
        // 客户端绝不驱动任何其他席位的本地 AI；房主席位 1 等待远端 card_double_req
        val seat = turn
        if (canRunLocalAiAt(seat)) {
            handler.postDelayed({
                if (phase != "doubling" || turn != seat) return@postDelayed
                chooseDouble(DdzBiddingFlow.suggestDouble(hands[seat].map { it.rank }))
            }, 650L)
        }
    }

    /** 统一调度下一回合：客户端零本地 AI；房主绝不把远端真人 seat 1 当 AI 托管。 */
    private fun scheduleNextTurn() {
        if (phase != "playing" || isDealing) return
        if (isOnline() && !isHost()) {
            tvPrompt.text = if (turn == 0) "轮到你出牌（支持滑动连选）" else "等待 ${seatName(turn)} 出牌..."
            renderAll()
            if (turn == 0) {
                startTurnClock(15)
                if (autoPlay) handler.postDelayed({ runAutoPlayTurn() }, 450L)
            }
            return
        }
        if (isOnline() && isHost() && turn == 1) {
            tvPrompt.text = "等待 ${seatName(1)} 出牌..."
            renderAll()
            return
        }
        tvPrompt.text = if (turn == 0) "轮到你出牌（支持滑动连选）" else "等待 ${seatName(turn)} 出牌..."
        renderAll()
        if (turn != 0) handler.postDelayed({ aiPlay() }, 780)
        else {
            startTurnClock(15)
            if (autoPlay && phase == "playing") handler.postDelayed({ runAutoPlayTurn() }, 450L)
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
        val move = if (mode == "pdk-classic") {
            PdkRules.findMandatoryMove(hands[0], prev, firstPdk, hands[1].size)
        } else {
            CardRules.findSmartMove(hands[0], prev, laiziRank, firstPdk, 0, landlord, lastPlayer, intArrayOf(hands[0].size, hands[1].size, hands[2].size))
        }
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
        if (mode == "pdk-classic" && PdkRules.findMandatoryMove(hands[0], lastCombo, false, hands[1].size) != null) {
            onToast("跑得快规则：有牌必管！可点「提示」"); return
        }
        selectedIds.clear()
        if (isOnline() && !isHost()) requestPlay(emptyList()) else executePlay(0, emptyList())
    }

    private fun playerPlay() {
        if (phase != "playing" || turn != 0 || isDealing) return
        val picked = hands[0].filter { selectedIds.contains(it.id) }
        if (picked.isEmpty()) { onToast("请点击或滑动选牌"); return }
        val isPdk = mode == "pdk-classic"
        if (isPdk) {
            if (firstPdk && !PdkRules.hasSpadeThree(picked)) { onToast("跑得快首轮必须包含黑桃3"); return }
        } else if (firstPdk && picked.none { it.rank == 3 && it.suit == "♥" }) {
            onToast("跑得快首轮必须包含红桃3"); return
        }
        val combo = if (isPdk) PdkRules.analyzeCombo(picked, hands[0].size) else CardRules.analyzeCombo(picked, laiziRank)
        if (combo == null) {
            if (isPdk && PdkRules.analyzeCombo(picked, picked.size) != null) {
                onToast("跑得快平时须出三带二（仅最后一手可少带）")
            } else {
                onToast("当前所选牌型不合法")
            }
            return
        }
        val prev = if (lastPlayer == 0) null else lastCombo
        val beats = if (isPdk) PdkRules.canBeat(combo, prev) else CardRules.canBeat(combo, prev)
        if (!beats) { onToast("所选牌型无法大过上家"); return }
        if (isPdk && PdkRules.violatesSingleGuard(picked, hands[0], hands[1].size)) {
            onToast("下家报单，出单张必须顶大！"); return
        }
        selectedIds.clear()
        if (isOnline() && !isHost()) requestPlay(picked) else executePlay(0, picked, combo)
    }

    private fun executePlay(seat: Int, cards: List<PlayingCard>, pre: CardCombo? = null, fromRemote: Boolean = false) {
        if (isOnline() && !isHost() && !fromRemote) return
        if (seat == 0) stopTurnClock()
        if (cards.isEmpty()) {
            replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_PASS, 0))
            playedCards[seat] = null; passedFlags[seat] = true; passCount++
            if (passCount >= 2) {
                // 两家连过开启新轮次：重置先手并清空上一轮牌桌与「不要」气泡
                lastCombo = null; lastPlayer = -1; passCount = 0
                for (i in 0..2) { playedCards[i] = null; passedFlags[i] = false }
            }
            SoundFx.card()
            VoiceEngine.playPass(seat)
        } else {
            val isPdk = mode == "pdk-classic"
            val combo = pre ?: (if (isPdk) PdkRules.analyzeCombo(cards, hands[seat].size) else CardRules.analyzeCombo(cards, laiziRank))!!
            replaySteps.add(ReplayStep(
                seat,
                ReplayCodec.ACTION_PLAY,
                ReplayCodec.encodePlayPayload(
                    ReplayCodec.cardComboCode(combo.type),
                    cards.size,
                    combo.main.toInt().coerceIn(0, 1023)
                )
            ))
            val ids = cards.map { it.id }.toSet()
            hands[seat].removeAll { it.id in ids }
            cards.forEach { if (it.rank in 3..17) seenCounts[it.rank]++ }
            playedCards[seat] = CardRules.sortCards(cards.toMutableList())
            passedFlags[seat] = false; lastCombo = combo; lastPlayer = seat; passCount = 0; firstPdk = false

            playCounts[seat]++
            if (combo.type == "bomb" || combo.type == "rocket") {
                if (isPdk) pdkBombCounts[seat]++ else multiplier *= 2
                SoundFx.bomb(); showBanner(combo.label)
                burstFx.playBombExplosion(); TableFx.vibrate(context, true)
                if (seat == 0) myBombsPlayed++
            } else if (combo.type in listOf("straight", "pairStraight", "plane", "plane1", "plane2", "planeTail")) {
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
        turn = OnlineSeatMapper.nextHostSeat(seat, 3)
        if (lastPlayer == turn) {
            for (i in 0..2) { playedCards[i] = null; passedFlags[i] = false }
            lastCombo = null
        }
        if (isOnline() && isHost()) broadcastDealSnapshot()
        scheduleNextTurn()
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
            onToast("已开启 AI 托管，点任意牌或再点托管可随时接管")
            // 房主与客户端各自独立托管：仅在轮到本地席位（turn == 0）时自动操作，绝不驱动其他席位 AI
            if (!isDealing && turn == 0) {
                when (phase) {
                    "bidding" -> handler.postDelayed({ runAutoBid() }, 450L)
                    "doubling" -> handler.postDelayed({ runAutoDouble() }, 450L)
                    "playing" -> handler.postDelayed({ runAutoPlayTurn() }, 450L)
                }
            }
        }
    }

    private fun runAutoPlayTurn() {
        if (!autoPlay || phase != "playing" || turn != 0 || isDealing) return
        val prev = if (lastPlayer == 0) null else lastCombo
        val move = if (mode == "pdk-classic") {
            PdkRules.findMandatoryMove(hands[0], prev, firstPdk, hands[1].size)
        } else {
            CardRules.findSmartMove(hands[0], prev, laiziRank, firstPdk, 0, landlord, lastPlayer, intArrayOf(hands[0].size, hands[1].size, hands[2].size))
        }
        selectedIds.clear()
        if (isOnline() && !isHost()) requestPlay(move ?: emptyList()) else executePlay(0, move ?: emptyList())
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
        // 客户端绝不运行任何本地 AI；房主也绝不把远端真人（房主席位 1）当 AI 自动出牌
        if (isOnline() && (!isHost() || !OnlineSeatMapper.isHostAiSeat(turn, isHost(), 3))) return
        val seat = turn
        val prev = if (lastPlayer == seat) null else lastCombo
        val move = if (mode == "pdk-classic") {
            PdkRules.findMandatoryMove(hands[seat], prev, firstPdk, hands[(seat + 1) % 3].size)
        } else {
            CardRules.findSmartMove(hands[seat], prev, laiziRank, firstPdk, seat, landlord, lastPlayer, intArrayOf(hands[0].size, hands[1].size, hands[2].size))
        }
        executePlay(seat, move ?: emptyList())
    }

    /** 房主唯一权威状态快照：所有席位字段均为房主绝对席位，seq 单调递增保证客户端按序覆盖。 */
    fun broadcastDealSnapshot() {
        if (!isOnline() || !isHost()) return
        fun enc(list: List<PlayingCard>) = JSONArray().apply {
            list.forEach { c -> put(JSONObject().apply { put("id", c.id); put("r", c.rank); put("s", c.suit); put("red", c.isRed) }) }
        }
        val seq = ++syncSeq
        onSendGameAction(JSONObject().apply {
            put("action", "card_sync")
            put("seq", seq); put("syncId", seq.toLong()); put("reset", seq == 1)
            put("mode", mode)
            put("phase", phase)
            put("turn", turn)
            put("landlord", landlord)
            put("mult", multiplier)
            put("laizi", laiziRank ?: -1)
            put("baseScore", baseScore)
            put("firstPdk", firstPdk)
            put("lastPlayer", lastPlayer)
            put("passCount", passCount)
            put("winner", if (phase == "over") lastWinnerSeat else -1)
            put("h0", enc(hands[0])); put("h1", enc(hands[1])); put("h2", enc(hands[2]))
            put("dipai", enc(dipai))
            put("p0", enc(playedCards[0] ?: emptyList()))
            put("p1", enc(playedCards[1] ?: emptyList()))
            put("p2", enc(playedCards[2] ?: emptyList()))
            put("passed", JSONArray().apply { for (s in 0..2) put(passedFlags[s]) })
            put("playCounts", JSONArray().apply { for (s in 0..2) put(playCounts[s]) })
            if (mode == "pdk-classic") put("pdkBombs", JSONArray().apply { pdkBombCounts.forEach { put(it) } })
            // 叫分/加倍权威状态（均为房主绝对席位），确保双端按钮禁用、倒计时、轮次提示与底牌亮出一致
            put("bidStartSeat", flow.startSeat)
            put("highestBid", flow.highestBid)
            put("highestBidder", flow.highestBidder)
            put("bidsTaken", flow.bidsTaken)
            put("seatBids", JSONArray().apply { flow.seatBids.forEach { put(it) } })
            put("winningBid", flow.winningBid)
            put("doubledCount", flow.doubledCount)
            put("seatDoubles", JSONArray().apply { flow.seatDoubles.forEach { put(it) } })
        })
    }

    fun onRemoteGameAction(obj: JSONObject) {
        when (obj.optString("action")) {
            "card_sync_req" -> if (isHost()) broadcastDealSnapshot()
            "card_sync" -> if (!isHost()) applyAuthoritativeSnapshot(obj)
            "card_bid_req" -> {
                if (!isHost() || phase != "bidding") return
                val reqHostSeat = OnlineSeatMapper.hostToLocal(obj.optInt("seat", 1), true, 3)
                if (reqHostSeat == 1 && turn == 1) bid(obj.optInt("score", 0), fromRemote = true)
            }
            "card_double_req" -> {
                if (!isHost() || phase != "doubling") return
                val reqHostSeat = OnlineSeatMapper.hostToLocal(obj.optInt("seat", 1), true, 3)
                if (reqHostSeat == 1 && turn == 1) chooseDouble(obj.optInt("factor", 1), fromRemote = true)
            }
            "card_play_req", "card_play" -> handleRemotePlayRequest(obj)
        }
    }

    /** 房主校验远端真人（房主席位 1）的出牌请求，权威执行后广播完整快照。 */
    private fun handleRemotePlayRequest(obj: JSONObject) {
        if (!isHost() || phase != "playing" || isDealing) return
        val reqSeat = OnlineSeatMapper.hostToLocal(obj.optInt("seat", 1), true, 3)
        if (reqSeat != 1 || turn != reqSeat) return
        val arr = obj.optJSONArray("ids")
        val ids = HashSet<Int>()
        if (arr != null) for (i in 0 until arr.length()) ids.add(arr.optInt(i))
        val picked = hands[reqSeat].filter { it.id in ids }
        val prev = if (lastPlayer == reqSeat) null else lastCombo
        val handSizes = intArrayOf(hands[0].size, hands[1].size, hands[2].size)
        val isPdk = mode == "pdk-classic"
        val nextSize = hands[(reqSeat + 1) % 3].size
        val fallbackMove = if (isPdk) {
            PdkRules.findMandatoryMove(hands[reqSeat], prev, firstPdk, nextSize)
        } else {
            CardRules.findSmartMove(hands[reqSeat], prev, laiziRank, firstPdk, reqSeat, landlord, lastPlayer, handSizes)
        }
        if (picked.isEmpty()) {
            val canPass = lastCombo != null && lastPlayer != reqSeat &&
                (!isPdk || PdkRules.findMandatoryMove(hands[reqSeat], lastCombo, false, nextSize) == null)
            if (canPass) executePlay(reqSeat, emptyList(), fromRemote = true)
            else executePlay(reqSeat, fallbackMove ?: listOf(hands[reqSeat].first()), fromRemote = true)
            return
        }
        val combo = if (isPdk) PdkRules.analyzeCombo(picked, hands[reqSeat].size) else CardRules.analyzeCombo(picked, laiziRank)
        val legal = combo != null &&
            (if (isPdk) PdkRules.canBeat(combo, prev) else CardRules.canBeat(combo, prev)) &&
            (if (isPdk) {
                (!firstPdk || PdkRules.hasSpadeThree(picked)) &&
                    !PdkRules.violatesSingleGuard(picked, hands[reqSeat], nextSize)
            } else {
                (!firstPdk || picked.any { it.rank == 3 && it.suit == "♥" })
            })
        if (!legal) {
            onToast("远端出牌不合法，已按最小可出牌代打")
            executePlay(reqSeat, fallbackMove ?: emptyList(), fromRemote = true)
        } else {
            executePlay(reqSeat, picked, combo, fromRemote = true)
        }
    }

    /** 客户端按 OnlineSeatMapper 将房主绝对席位映射为本地席位，完整覆盖本地牌桌状态。 */
    private fun applyAuthoritativeSnapshot(obj: JSONObject) {
        val sid = obj.optLong("seq", obj.optLong("syncId", 0L))
        val isReset = obj.optBoolean("reset", false)
        if (sid <= 0L || (!isReset && sid <= lastSyncId)) return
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
        fun mapSeat(hostSeat: Int): Int = OnlineSeatMapper.hostToLocal(hostSeat, isHost(), 3)
        val isFirstSync = phase == "waiting_sync"
        stopTimers()
        selectedIds.clear()
        mode = obj.optString("mode", mode)
        baseScore = obj.optInt("baseScore", baseScore)
        firstPdk = obj.optBoolean("firstPdk", false)
        val lz = obj.optInt("laizi", -1)
        laiziRank = if (lz > 0) lz else null
        dipai = dec(obj.optJSONArray("dipai"))
        for (h in 0..2) {
            val local = mapSeat(h)
            hands[local] = dec(obj.optJSONArray("h$h"))
            playedCards[local] = dec(obj.optJSONArray("p$h")).let { if (it.isEmpty()) null else it }
            playCounts[local] = if (playedCards[local] == null) 0 else 1
        }
        val passed = obj.optJSONArray("passed")
        val counts = obj.optJSONArray("playCounts")
        for (h in 0..2) {
            passedFlags[mapSeat(h)] = passed?.optBoolean(h) ?: false
            if (counts != null) playCounts[mapSeat(h)] = counts.optInt(h, playCounts[mapSeat(h)])
        }
        if (mode == "pdk-classic") {
            obj.optJSONArray("pdkBombs")?.let { arr ->
                for (h in 0..2) pdkBombCounts[mapSeat(h)] = arr.optInt(h, 0)
            }
        }
        seenCounts.fill(0)
        for (s in 0..2) playedCards[s]?.forEach { if (it.rank in 3..17) seenCounts[it.rank]++ }
        val hostSeatBids = IntArray(3) { -1 }
        obj.optJSONArray("seatBids")?.let { arr ->
            for (h in 0 until minOf(3, arr.length())) hostSeatBids[h] = arr.optInt(h, -1)
        }
        val hostSeatDoubles = IntArray(3)
        obj.optJSONArray("seatDoubles")?.let { arr ->
            for (h in 0 until minOf(3, arr.length())) hostSeatDoubles[h] = arr.optInt(h, 0)
        }
        // 按 OnlineSeatMapper 映射全部席位相关字段，客户端按钮禁用/倒计时/轮次提示与房主完全一致
        flow.restore(DdzFlowState(
            startSeat = mapSeat(obj.optInt("bidStartSeat", 0)),
            turn = mapSeat(obj.optInt("turn", 0)),
            phase = obj.optString("phase", "playing"),
            highestBid = obj.optInt("highestBid", 0),
            highestBidder = mapSeat(obj.optInt("highestBidder", -1)),
            bidsTaken = obj.optInt("bidsTaken", 0),
            seatBids = (0..2).map { hostSeatBids[OnlineSeatMapper.localToHost(it, isHost(), 3)] },
            landlord = mapSeat(obj.optInt("landlord", -1)),
            winningBid = obj.optInt("winningBid", 0),
            multiplier = obj.optInt("mult", 1),
            doubledCount = obj.optInt("doubledCount", 0),
            seatDoubles = (0..2).map { hostSeatDoubles[OnlineSeatMapper.localToHost(it, isHost(), 3)] }
        ))
        lastPlayer = mapSeat(obj.optInt("lastPlayer", -1))
        isDealing = false
        lastCombo = if (lastPlayer in 0..2) playedCards[lastPlayer]?.let { played ->
            if (mode == "pdk-classic") PdkRules.analyzeCombo(played, hands[lastPlayer].size + played.size)
            else CardRules.analyzeCombo(played, laiziRank)
        } else null
        passCount = obj.optInt("passCount", 0)
        renderAll()
        if (isFirstSync) onToast("📡 已与房主同步牌局")
        when (phase) {
            "bidding" -> scheduleBidding()
            "doubling" -> scheduleDoubling()
            "playing" -> scheduleNextTurn()
            "over" -> {
                val winner = mapSeat(obj.optInt("winner", -1))
                if (winner in 0..2 && sid != finishedSyncSeq) {
                    finishedSyncSeq = sid
                    finishGame(winner)
                }
            }
        }
    }

    private var lastWinnerSeat = -1

    private fun finishGame(winnerSeat: Int) {
        stopTurnClock()
        phase = "over"
        lastWinnerSeat = winnerSeat
        val isPdk = mode == "pdk-classic"
        val won: Boolean
        var desc: String
        var delta: Int
        var wasSpring = false
        if (isPdk) {
            won = winnerSeat == 0
            val settlement = PdkRules.calcSettlement(
                winnerSeat = winnerSeat,
                handSizes = intArrayOf(hands[0].size, hands[1].size, hands[2].size),
                baseScore = baseScore,
                bombCounts = pdkBombCounts
            )
            delta = settlement.seatDeltas[0]
            val remainSummary = (0..2).joinToString(" · ") { s ->
                val shutoutTag = if (s in settlement.shutoutSeats) " 🔒全关翻倍" else ""
                "${seatName(s)} 余 ${hands[s].size} 张$shutoutTag"
            }
            val bombTotal = pdkBombCounts.sum()
            val bombSummary = if (bombTotal > 0) " · 💥炸弹 $bombTotal 次现结" else ""
            val headline = if (won) "你率先出完手牌，拿下本局！" else "${seatName(winnerSeat)} 率先出完手牌。"
            desc = "$headline $remainSummary$bombSummary"
        } else {
            val lWon = winnerSeat == landlord
            val isSpring = lWon && (0..2).filter { it != landlord }.all { playCounts[it] == 0 }
            val isAntiSpring = !lWon && landlord in 0..2 && playCounts[landlord] <= 1
            if ((isSpring || isAntiSpring) && (!isOnline() || isHost())) {
                // 客户端倍数直接采用房主权威值，绝不二次翻倍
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
            delta = baseScore * multiplier * if (won) 1 else -1
        }
        if (isOnline() && isHost()) {
            // 结算倍数确定后广播最终权威快照，确保双端地主/倍数/胜负完全一致
            broadcastDealSnapshot()
        }
        renderAll()
        StatsStore.recordGame(context, mode, won, multiplier, wasSpring, false, myBombsPlayed)
        ReplayStore.save(context, mode, won, delta, desc, replaySteps)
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
        btnAutoPlay.isEnabled = true
        if (phase == "waiting_sync") {
            actionBar.addView(TextView(context).apply {
                text = "📡 等待房主发牌同步..."; setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            })
        } else if (isDealing) {
            actionBar.addView(TextView(context).apply {
                text = "🃏 正在发牌中..."; setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            })
        } else if (phase == "bidding") {
            if (turn == 0) {
                listOf(0 to "不叫", 1 to "1分", 2 to "2分", 3 to "3分抢地主").forEachIndexed { idx, (sc, lbl) ->
                    val style = when (sc) { 0 -> "crimson"; 3 -> "gold"; else -> "jade" }
                    val b = context.makeStyledButton(lbl, style, 11.5f) {
                        if (isOnline() && !isHost()) requestBid(sc) else bid(sc)
                    }.apply {
                        setPadding(context.dp(11), context.dp(5), context.dp(11), context.dp(5)); includeFontPadding = false; minHeight = 0; minimumHeight = 0
                        setEnabledStyled(DdzBiddingFlow.isLegalBid(sc, flow.highestBid))
                    }
                    actionBar.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (idx > 0) leftMargin = gap })
                }
                if (!mingpai && !(isOnline() && !isHost())) {
                    val bm = context.makeStyledButton("☀️ 明牌×3", "gold", 11.5f) { toggleMingpai() }.apply {
                        setPadding(context.dp(11), context.dp(5), context.dp(11), context.dp(5)); includeFontPadding = false; minHeight = 0; minimumHeight = 0
                    }
                    actionBar.addView(bm, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = gap })
                }
            } else {
                actionBar.addView(TextView(context).apply {
                    text = "等待 ${seatName(turn)} 叫分..."; setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                })
            }
        } else if (phase == "doubling") {
            if (turn == 0) {
                listOf(1 to "不加倍", 2 to "加倍 ×2", 4 to "🔥 超级加倍 ×4").forEachIndexed { idx, (fac, lbl) ->
                    val style = when (fac) { 1 -> "dark"; 2 -> "jade"; else -> "gold" }
                    val b = context.makeStyledButton(lbl, style, 12f) {
                        if (isOnline() && !isHost()) requestDouble(fac) else chooseDouble(fac)
                    }.apply {
                        setPadding(context.dp(13), context.dp(5), context.dp(13), context.dp(5)); includeFontPadding = false; minHeight = 0; minimumHeight = 0
                    }
                    actionBar.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (idx > 0) leftMargin = gap })
                }
            } else {
                actionBar.addView(TextView(context).apply {
                    text = "等待 ${seatName(turn)} 选择加倍..."; setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                })
            }
        } else if (phase == "playing" && turn == 0) {
            val picked = hands[0].filter { it.id in selectedIds }
            val isPdk = mode == "pdk-classic"
            val combo = if (isPdk) PdkRules.analyzeCombo(picked, hands[0].size) else CardRules.analyzeCombo(picked, laiziRank)
            val prev = if (lastPlayer == 0) null else lastCombo
            val validPlay = if (isPdk) {
                combo != null && PdkRules.canBeat(combo, prev) &&
                    (!firstPdk || PdkRules.hasSpadeThree(picked)) &&
                    !PdkRules.violatesSingleGuard(picked, hands[0], hands[1].size)
            } else {
                combo != null && CardRules.canBeat(combo, prev) && (!firstPdk || picked.any { it.rank == 3 && it.suit == "♥" })
            }

            val mustBeat = isPdk && lastCombo != null && lastPlayer != 0 &&
                PdkRules.findMandatoryMove(hands[0], lastCombo, false, hands[1].size) != null
            val canPass = lastCombo != null && lastPlayer != 0 && !mustBeat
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
                text = if (isOnline() && isHost() && phase == "playing" && turn == 1) "等待 ${seatName(1)} 出牌..." else "对手思考出牌中..."
                setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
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
        if (phase == "bidding" || phase == "waiting_sync") {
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

    /** 仅导出单机、未结束的牌局快照；联机局或已结束局返回 null。 */
    fun exportCheckpoint(): CardCheckpoint? {
        if (isOnline() || phase == "idle" || phase == "over") return null
        return CardCheckpoint(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            mode = mode,
            savedAtMs = System.currentTimeMillis(),
            hands = hands.map { it.toList() },
            dipai = dipai.toList(),
            phase = phase,
            landlord = landlord,
            turn = turn,
            baseScore = baseScore,
            multiplier = multiplier,
            laiziRank = laiziRank,
            lastCombo = lastCombo,
            lastPlayer = lastPlayer,
            passCount = passCount,
            playedCards = playedCards.map { it?.toList() },
            passedFlags = passedFlags.toList(),
            firstPdk = firstPdk,
            seenCounts = seenCounts.toList(),
            playCounts = playCounts.toList(),
            myBombsPlayed = myBombsPlayed,
            mingpai = mingpai,
            bidScore = lastBidScore,
            autoPlay = autoPlay,
            bidStartSeat = flow.startSeat,
            highestBid = flow.highestBid,
            highestBidder = flow.highestBidder,
            bidsTaken = flow.bidsTaken,
            seatBids = flow.seatBids.toList(),
            doubledCount = flow.doubledCount,
            seatDoubles = flow.seatDoubles.toList(),
            winningBid = flow.winningBid,
            mingpaiMultiplier = flow.mingpaiMultiplier
        )
    }

    /** 恢复断点并刷新界面、重启当前回合/AI 调度与倒计时。 */
    fun restoreCheckpoint(cp: GameCheckpoint): Boolean {
        if (cp !is CardCheckpoint || isOnline() || cp.mode != mode) return false
        if (cp.hands.size != 3 || cp.playedCards.size != 3 || cp.passedFlags.size != 3 ||
            cp.seenCounts.size != 18 || cp.playCounts.size != 3 || cp.turn !in 0..2 ||
            cp.phase !in setOf("bidding", "doubling", "playing")) return false
        stopTimers()
        selectedIds.clear()
        for (i in 0..2) {
            hands[i] = cp.hands[i].toMutableList()
            playedCards[i] = cp.playedCards[i]?.toList()
            passedFlags[i] = cp.passedFlags[i]
            playCounts[i] = cp.playCounts[i]
        }
        dipai = cp.dipai.toList()
        phase = cp.phase
        landlord = cp.landlord
        turn = cp.turn
        baseScore = cp.baseScore
        multiplier = cp.multiplier
        laiziRank = cp.laiziRank
        lastCombo = cp.lastCombo
        lastPlayer = cp.lastPlayer
        passCount = cp.passCount
        firstPdk = cp.firstPdk
        for (i in 0..17) seenCounts[i] = cp.seenCounts[i]
        myBombsPlayed = cp.myBombsPlayed
        mingpai = cp.mingpai
        lastBidScore = cp.bidScore
        autoPlay = cp.autoPlay
        // 旧版存档缺少叫分/加倍字段时由默认值安全回退，保证 schemaVersion=1 向后兼容
        flow.restore(DdzFlowState(
            startSeat = cp.bidStartSeat,
            turn = cp.turn,
            phase = cp.phase,
            highestBid = cp.highestBid,
            highestBidder = cp.highestBidder,
            bidsTaken = cp.bidsTaken,
            seatBids = cp.seatBids,
            landlord = cp.landlord,
            winningBid = cp.winningBid,
            multiplier = cp.multiplier,
            doubledCount = cp.doubledCount,
            seatDoubles = cp.seatDoubles,
            mingpaiMultiplier = cp.mingpaiMultiplier
        ))
        isDealing = false
        triggerDropIds = emptySet()
        dealOverlay.removeAllViews()
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        btnAutoPlay.text = if (autoPlay) "🤖 托管中" else "🤖 托管"
        btnAutoPlay.setTextColor(if (autoPlay) Palette.TEXT_DARK else Palette.GOLD_LIGHT)
        btnAutoPlay.background = if (autoPlay) {
            context.gradBg(0xFFF3D277.toInt(), 0xFFB8861B.toInt(), 11, 0xAAFFF2C6.toInt(), 1)
        } else {
            context.roundBg(0x66000000, 11, 0x55D4AF37, 1)
        }
        btnAutoPlay.setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
        tvMode.text = GAME_CATALOG.find { it.id == mode }?.title ?: "斗地主"
        dipaiBox.visibility = if (mode == "pdk-classic") View.GONE else View.VISIBLE
        tvPrompt.text = when (phase) {
            "bidding" -> "请叫分（可明牌×3翻倍）"
            "doubling" -> "请选择是否加倍"
            else -> if (turn == 0) "轮到你出牌（支持滑动连选）" else "等待 ${seatName(turn)} 出牌..."
        }
        renderAll()
        resumeCardSchedule()
        return true
    }

    private fun resumeCardSchedule() {
        when (phase) {
            "bidding" -> scheduleBidding()
            "doubling" -> scheduleDoubling()
            "playing" -> scheduleNextTurn()
        }
    }
}
