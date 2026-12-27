package com.ncxiaofeng.queming

/**
 * 经典掼蛋 2v2 队友配合 AI 与一键高亮扫描。
 *
 * 纯 Kotlin 实现，不引用任何 android.* 或 org.json.* 类型。
 */

/** 手牌中所有同花顺、炸弹与四大天王候选，供牌桌「⚡ 同花顺 / 💣 炸弹」一键选牌提示。 */
data class GuandanHighlights(
    val straightFlushes: List<List<PlayingCard>> = emptyList(),
    val bombs: List<List<PlayingCard>> = emptyList(),
    val fourJokers: List<List<PlayingCard>> = emptyList()
) {
    val all: List<List<PlayingCard>> get() = fourJokers + bombs + straightFlushes
    val isEmpty: Boolean get() = all.isEmpty()
}

private val AI_SUITS = listOf("♠", "♥", "♣", "♦")

private fun cardKey(cards: List<PlayingCard>): String =
    cards.map { it.id }.sorted().joinToString(",")

private fun subsets(items: List<PlayingCard>, k: Int, limit: Int = 128): List<List<PlayingCard>> {
    if (k < 0 || k > items.size) return emptyList()
    if (k == 0) return listOf(emptyList())
    val result = mutableListOf<List<PlayingCard>>()
    val chosen = mutableListOf<PlayingCard>()
    fun dfs(start: Int) {
        if (result.size >= limit) return
        if (chosen.size == k) {
            result.add(chosen.toList())
            return
        }
        for (i in start..(items.size - (k - chosen.size))) {
            chosen.add(items[i])
            dfs(i + 1)
            chosen.removeAt(chosen.lastIndex)
            if (result.size >= limit) return
        }
    }
    dfs(0)
    return result
}

/** 枚举连续自然点数槽位上所有可组成的牌（含逢人配补缺）。 */
private fun windowMoves(
    hand: List<PlayingCard>,
    levelRank: Int,
    slots: List<Int>,
    multiplicity: Int,
    suit: String?,
    onCandidate: (List<PlayingCard>) -> Unit
) {
    val wilds = hand.filter { isWild(it, levelRank) }
    val maxWild = minOf(2, wilds.size)
    val bySlot = slots.map { slot ->
        hand.filter {
            !isWild(it, levelRank) &&
                (suit == null || it.suit == suit) &&
                naturalMatchesAi(it.rank, slot)
        }
    }
    val chosen = mutableListOf<PlayingCard>()
    var emitted = 0
    fun dfs(slotIdx: Int, availableWilds: List<PlayingCard>) {
        if (emitted >= 96) return
        if (slotIdx == slots.size) {
            onCandidate(chosen.toList())
            emitted++
            return
        }
        val slotCards = bySlot[slotIdx]
        for (m in 0..minOf(multiplicity, slotCards.size)) {
            val needWild = multiplicity - m
            if (needWild > availableWilds.size) continue
            for (natSub in subsets(slotCards, m, 24)) {
                for (wildSub in subsets(availableWilds, needWild, 6)) {
                    chosen.addAll(natSub)
                    chosen.addAll(wildSub)
                    dfs(slotIdx + 1, availableWilds.filter { w -> wildSub.none { it.id == w.id } })
                    repeat(natSub.size + wildSub.size) { chosen.removeAt(chosen.lastIndex) }
                    if (emitted >= 96) return
                }
            }
        }
    }
    dfs(0, wilds.take(maxWild))
}

private fun naturalMatchesAi(rank: Int, slot: Int): Boolean {
    val n = naturalRankOf(rank)
    return when {
        n == 1 -> slot == 1 || slot == 14
        else -> n == slot
    }
}

private fun aiWindows(len: Int): List<List<Int>> {
    val ladder = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14)
    return (ladder.size - len downTo 0).map { start -> ladder.copyOfRange(start, start + len).toList() }
}

fun findSpecialHighlights(hand: List<PlayingCard>, levelRank: Int): GuandanHighlights {
    val wilds = hand.filter { isWild(it, levelRank) }
    val sfSeen = HashSet<String>()
    val bombSeen = HashSet<String>()
    val straightFlushes = mutableListOf<List<PlayingCard>>()
    val bombs = mutableListOf<List<PlayingCard>>()
    val fourJokers = mutableListOf<List<PlayingCard>>()

    // 同花顺：每个 5 连自然点数窗口 × 4 花色，穷举自然牌与逢人配的组合。
    for (window in aiWindows(5)) {
        for (s in AI_SUITS) {
            windowMoves(hand, levelRank, window, 1, s) { cards ->
                if (analyzeCombo(cards, levelRank)?.type == GuandanComboType.STRAIGHT_FLUSH &&
                    sfSeen.add(cardKey(cards))
                ) {
                    straightFlushes.add(cards)
                }
            }
        }
    }

    // 炸弹：同点数 4~10 张（含逢人配补齐）。
    val maxWild = minOf(2, wilds.size)
    for (r in (3..15).sortedByDescending { effectiveRank(it, levelRank) }) {
        val naturals = hand.filter { it.rank == r && !isWild(it, levelRank) }
        var perRank = 0
        for (wUsed in 0..maxWild) {
            val wildSubsets = subsets(wilds, wUsed, 6)
            for (natCount in maxOf(0, 4 - wUsed)..minOf(10 - wUsed, naturals.size)) {
                val natSubsets = subsets(naturals, natCount, 96)
                for (wSub in wildSubsets) {
                    for (nSub in natSubsets) {
                        if (perRank >= 160) break
                        val cards = nSub + wSub
                        if (cards.size !in 4..10) continue
                        if (analyzeCombo(cards, levelRank)?.type == GuandanComboType.BOMB &&
                            bombSeen.add(cardKey(cards))
                        ) {
                            bombs.add(cards)
                            perRank++
                        }
                    }
                    if (perRank >= 160) break
                }
                if (perRank >= 160) break
            }
            if (perRank >= 160) break
        }
    }

    // 四大天王。
    val smallJokers = hand.filter { it.rank == 16 }.take(2)
    val bigJokers = hand.filter { it.rank == 17 }.take(2)
    if (smallJokers.size == 2 && bigJokers.size == 2) {
        val cards = smallJokers + bigJokers
        if (analyzeCombo(cards, levelRank)?.type == GuandanComboType.FOUR_JOKERS) {
            fourJokers.add(cards)
        }
    }

    straightFlushes.sortByDescending { analyzeCombo(it, levelRank)?.rank ?: 0 }
    bombs.sortWith(
        compareByDescending<List<PlayingCard>> { it.size }
            .thenByDescending { analyzeCombo(it, levelRank)?.rank ?: 0 }
    )
    return GuandanHighlights(straightFlushes, bombs, fourJokers)
}

private data class AiMove(
    val cards: List<PlayingCard>,
    val combo: GuandanCombo,
    val protectedUsed: Int,
    val wildUsed: Int
)

private fun buildMoves(hand: List<PlayingCard>, levelRank: Int, highlights: GuandanHighlights): List<AiMove> {
    val wilds = hand.filter { isWild(it, levelRank) }
    val byRank = hand.filter { !isWild(it, levelRank) }.groupBy { it.rank }
    val protectedIds = highlights.all.flatMap { it.map { c -> c.id } }.toSet()
    val seen = HashSet<String>()
    val moves = mutableListOf<AiMove>()

    fun add(cards: List<PlayingCard>) {
        val combo = analyzeCombo(cards, levelRank) ?: return
        if (!seen.add(cardKey(cards))) return
        moves.add(
            AiMove(
                cards = cards,
                combo = combo,
                protectedUsed = cards.count { it.id in protectedIds },
                wildUsed = cards.count { isWild(it, levelRank) }
            )
        )
    }

    highlights.fourJokers.forEach(::add)
    highlights.bombs.forEach(::add)
    highlights.straightFlushes.forEach(::add)

    hand.forEach { add(listOf(it)) }

    for (r in 3..17) {
        val pool = byRank[r].orEmpty() + wilds
        subsets(pool, 2, 64).forEach(::add)
    }
    for (r in 3..15) {
        val pool = byRank[r].orEmpty() + wilds
        subsets(pool, 3, 64).forEach(::add)
    }

    // 三带二：按主三张与副对子分配逢人配。
    val maxWild = minOf(2, wilds.size)
    for (r3 in 3..15) for (r2 in 3..15) {
        if (r3 == r2) continue
        val tNats = byRank[r3].orEmpty()
        val pNats = byRank[r2].orEmpty()
        for (w3 in 0..maxWild) {
            if (tNats.size < 3 - w3) continue
            for (w2 in 0..(maxWild - w3)) {
                if (pNats.size < 2 - w2) continue
                add(tNats.take(3 - w3) + pNats.take(2 - w2) + wilds.take(w3 + w2))
            }
        }
    }

    for (window in aiWindows(5)) {
        windowMoves(hand, levelRank, window, 1, null) { add(it) }
    }
    for (window in aiWindows(3)) {
        windowMoves(hand, levelRank, window, 2, null) { add(it) }
    }
    for (window in aiWindows(2)) {
        windowMoves(hand, levelRank, window, 3, null) { add(it) }
    }
    return moves
}

private fun leadScore(move: AiMove): Int {
    val typeBonus = when (move.combo.type) {
        GuandanComboType.PLATE -> 62
        GuandanComboType.TUBE -> 56
        GuandanComboType.STRAIGHT -> 50
        GuandanComboType.TRIPLE_WITH_PAIR -> 42
        GuandanComboType.TRIPLE -> 24
        GuandanComboType.PAIR -> 12
        else -> 0
    }
    val lengthBonus = if (move.cards.size >= 5) 12 else 0
    return typeBonus + lengthBonus - move.wildUsed * 36 - move.protectedUsed * 30 - move.combo.rank * 2
}

private val weakestPowerComparator = compareBy<AiMove> { powerTier(it.combo) }
    .thenBy { it.combo.length }
    .thenBy { it.combo.rank }
    .thenBy { it.wildUsed }
    .thenBy { it.protectedUsed }

private val weakestSameTypeComparator = compareBy<AiMove> { it.combo.rank }
    .thenBy { it.wildUsed }
    .thenBy { it.protectedUsed }
    .thenBy { it.cards.size }

/**
 * 2v2 队友配合决策：
 * - 先手优先走顺子/木板/钢板/三带二或小对/小单，保留炸弹与同花顺；
 * - 队友占牌权时倾向过牌让队友控场；
 * - 任一对手余牌 <= 5 时果断动用炸弹/同花顺拦截。
 */
fun findBestMove(
    hand: List<PlayingCard>,
    prev: GuandanCombo?,
    levelRank: Int,
    mySeat: Int,
    lastPlayer: Int,
    handSizes: IntArray
): List<PlayingCard>? {
    if (hand.isEmpty()) return null
    val highlights = findSpecialHighlights(hand, levelRank)
    val moves = buildMoves(hand, levelRank, highlights)
    if (prev == null) {
        val leads = moves.filter { !it.combo.isPower }
        return leads.maxWithOrNull(compareBy<AiMove> { leadScore(it) }
            .thenByDescending { it.cards.size })?.cards
    }

    val mate = teammateOf(mySeat)
    if (lastPlayer == mate) return null

    val beating = moves.filter { canBeat(it.combo, prev) }
    if (beating.isEmpty()) return null

    val opponents = listOf((mySeat + 1) % 4, (mySeat + 3) % 4)
    val opponentAboutToFinish = opponents.any { handSizes.getOrElse(it) { 99 } <= 5 }
    if (opponentAboutToFinish) {
        val powers = beating.filter { it.combo.isPower }
        if (powers.isNotEmpty()) return powers.minWithOrNull(weakestPowerComparator)?.cards
        return beating.minWithOrNull(weakestSameTypeComparator)?.cards
    }

    val sameType = beating.filter { it.combo.type == prev.type && !it.combo.isPower }
    val clean = sameType.filter { it.protectedUsed == 0 && it.wildUsed == 0 }
    val followable = if (clean.isNotEmpty()) clean else sameType
    if (followable.isNotEmpty()) return followable.minWithOrNull(weakestSameTypeComparator)?.cards

    if (prev.isPower) {
        val counter = beating.filter { it.combo.isPower && !(it.combo.type == GuandanComboType.FOUR_JOKERS && prev.type != GuandanComboType.FOUR_JOKERS) }
        return counter.minWithOrNull(weakestPowerComparator)?.cards
    }
    return null
}

/** 供调用方以 `GuandanAi.xxx(...)` 形式访问的门面对象。 */
object GuandanAi {
    fun findBestMove(
        hand: List<PlayingCard>,
        prev: GuandanCombo?,
        levelRank: Int,
        mySeat: Int,
        lastPlayer: Int,
        handSizes: IntArray
    ): List<PlayingCard>? = com.ncxiaofeng.queming.findBestMove(hand, prev, levelRank, mySeat, lastPlayer, handSizes)

    fun findSpecialHighlights(hand: List<PlayingCard>, levelRank: Int): GuandanHighlights =
        com.ncxiaofeng.queming.findSpecialHighlights(hand, levelRank)
}
