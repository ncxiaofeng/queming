package com.ncxiaofeng.queming

/**
 * 经典掼蛋（2v2、两副牌 108 张）纯 Kotlin 规则引擎。
 *
 * 本文件不引用任何 android.* 或 org.json.* 类型，可直接运行在 JVM 单测环境。
 */

/** 级牌推进序列：打 2 → 打 3 → ... → 打 K → 打 A。 */
val LEVEL_SEQUENCE: List<Int> = listOf(15, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14)

enum class GuandanComboType {
    SINGLE,
    PAIR,
    TRIPLE,
    TRIPLE_WITH_PAIR,
    STRAIGHT,
    TUBE,
    PLATE,
    BOMB,
    STRAIGHT_FLUSH,
    FOUR_JOKERS
}

data class GuandanCombo(
    val type: GuandanComboType,
    /** 比较主点数：单/对/三/三带二/炸弹为有效点数，顺子/木板/钢板/同花顺为最大自然点数。 */
    val rank: Int,
    val length: Int,
    val cards: List<PlayingCard> = emptyList(),
    val label: String = ""
) {
    /** 炸弹、同花顺、四大天王均属于「火力牌型」，可跨牌型压制。 */
    val isPower: Boolean
        get() = type == GuandanComboType.BOMB ||
            type == GuandanComboType.STRAIGHT_FLUSH ||
            type == GuandanComboType.FOUR_JOKERS
}

data class GuandanTribute(
    val fromSeat: Int,
    val toSeat: Int,
    val card: PlayingCard? = null
)

enum class GuandanRoundPattern {
    DOUBLE_DOWN,
    SINGLE_DOWN,
    HOLD_LEVEL
}

data class GuandanOutcome(
    val winningTeam: Int,
    val levelGain: Int,
    val updatedLevels: IntArray,
    val tributeRequests: List<GuandanTribute>,
    val tributes: List<GuandanTribute> = tributeRequests,
    val resisted: Boolean = false,
    val pattern: GuandanRoundPattern = GuandanRoundPattern.HOLD_LEVEL
) {
    val levelDelta: Int get() = levelGain
    val newLevels: IntArray get() = updatedLevels
}

private const val HEART = "♥"
private val GUANDAN_SUITS = listOf("♠", "♥", "♣", "♦")
/** 连牌型使用的自然序：A(1)-2(2)-3(3)-...-K(13)-A(14)。 */
private val NATURAL_LADDER = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14)

fun createDoubleDeck(): MutableList<PlayingCard> {
    val deck = mutableListOf<PlayingCard>()
    var uid = 1
    repeat(2) {
        for (r in 3..15) {
            for (s in GUANDAN_SUITS) {
                deck.add(PlayingCard(uid++, r, s, s == "♥" || s == "♦"))
            }
        }
        deck.add(PlayingCard(uid++, 16, "🃏", false))
        deck.add(PlayingCard(uid++, 17, "👑", true))
    }
    return deck
}

/** 仅红桃级牌为「逢人配」，可百搭任意非王牌，绝不可充当大小王。 */
fun isWild(card: PlayingCard, levelRank: Int): Boolean =
    card.rank == levelRank && card.suit == HEART && card.rank < 16

/**
 * 单牌/对子/三张/炸弹的动态比较点数：
 * 2(非级牌) < 3 < ... < K < A < 级牌 < 小王 < 大王
 */
fun effectiveRank(rank: Int, levelRank: Int): Int = when {
    rank == levelRank -> 15
    rank == 15 -> 2
    rank in 3..14 -> rank
    rank == 16 -> 16
    rank == 17 -> 17
    else -> rank
}

/** 自然序点数：A 既可作为 1（A-2-3-4-5），也可作为 14（10-J-Q-K-A）。 */
fun naturalRankOf(rank: Int): Int = when (rank) {
    14 -> 1
    15 -> 2
    in 3..13 -> rank
    else -> -1
}

private fun naturalMatches(rank: Int, slot: Int): Boolean {
    val n = naturalRankOf(rank)
    return when {
        n == 1 -> slot == 1 || slot == 14
        else -> n == slot
    }
}

private fun rankName(rank: Int): String = when (rank) {
    11 -> "J"
    12 -> "Q"
    13 -> "K"
    14 -> "A"
    15 -> "2"
    16 -> "小王"
    17 -> "大王"
    else -> rank.toString()
}

private fun labelOf(type: GuandanComboType, rank: Int, length: Int): String =
    when (type) {
        GuandanComboType.SINGLE -> "单张 ${rankName(rank)}"
        GuandanComboType.PAIR -> "对 ${rankName(rank)}"
        GuandanComboType.TRIPLE -> "三张 ${rankName(rank)}"
        GuandanComboType.TRIPLE_WITH_PAIR -> "三带二 ${rankName(rank)}"
        GuandanComboType.STRAIGHT -> "顺子（至 ${rankName(rank)}）"
        GuandanComboType.TUBE -> "木板（至 ${rankName(rank)}）"
        GuandanComboType.PLATE -> "钢板（至 ${rankName(rank)}）"
        GuandanComboType.BOMB -> "$length 炸 ${rankName(rank)}"
        GuandanComboType.STRAIGHT_FLUSH -> "同花顺 ${rankName(rank)}"
        GuandanComboType.FOUR_JOKERS -> "四大天王"
    }

private fun combo(
    type: GuandanComboType,
    rank: Int,
    length: Int,
    cards: List<PlayingCard>,
    levelRank: Int
): GuandanCombo {
    val suffix = if (cards.any { isWild(it, levelRank) }) "·配" else ""
    return GuandanCombo(type, rank, length, cards.toList(), labelOf(type, rank, length) + suffix)
}

/**
 * 按固定槽位（连续自然点数 × 每点张数）匹配连牌型，支持逢人配补缺。
 * 槽位顺序从大到小尝试，保证含逢人配时优先返回最大点数解释。
 */
private fun matchWindow(
    normals: List<PlayingCard>,
    wildCount: Int,
    slots: List<Int>,
    multiplicity: Int,
    suit: String?
): Boolean {
    if (normals.size + wildCount != slots.size * multiplicity) return false
    val remaining = IntArray(slots.size) { multiplicity }
    fun dfs(idx: Int): Boolean {
        if (idx == normals.size) return remaining.sum() <= wildCount
        val c = normals[idx]
        for (i in slots.indices) {
            if (remaining[i] == 0) continue
            if (suit != null && c.suit != suit) continue
            if (!naturalMatches(c.rank, slots[i])) continue
            remaining[i]--
            if (dfs(idx + 1)) return true
            remaining[i]++
        }
        return false
    }
    return dfs(0)
}

/** 依次枚举长度 [len] 的自然连续窗口，从大到小返回首个合法窗口。 */
private fun consecutiveWindows(len: Int): List<List<Int>> =
    (NATURAL_LADDER.size - len downTo 0).map { start ->
        NATURAL_LADDER.copyOfRange(start, start + len).toList()
    }

private fun analyzeFourJokers(normals: List<PlayingCard>, wildCount: Int, cards: List<PlayingCard>, levelRank: Int): GuandanCombo? {
    if (wildCount != 0 || cards.size != 4) return null
    if (normals.count { it.rank == 16 } == 2 && normals.count { it.rank == 17 } == 2) {
        return combo(GuandanComboType.FOUR_JOKERS, 18, 4, cards, levelRank)
    }
    return null
}

private fun analyzeBomb(normals: List<PlayingCard>, wildCount: Int, cards: List<PlayingCard>, levelRank: Int): GuandanCombo? {
    val n = cards.size
    if (n !in 4..10 || wildCount > 2) return null
    if (normals.any { it.rank >= 16 }) return null
    val targetRank = if (normals.isEmpty()) levelRank else normals[0].rank
    if (normals.any { it.rank != targetRank }) return null
    if (normals.size + wildCount != n) return null
    return combo(GuandanComboType.BOMB, effectiveRank(targetRank, levelRank), n, cards, levelRank)
}

private fun analyzeStraightFlush(
    normals: List<PlayingCard>,
    wildCount: Int,
    cards: List<PlayingCard>,
    levelRank: Int
): GuandanCombo? {
    if (cards.size != 5) return null
    for (window in consecutiveWindows(5)) {
        for (s in GUANDAN_SUITS) {
            if (matchWindow(normals, wildCount, window, 1, s)) {
                return combo(GuandanComboType.STRAIGHT_FLUSH, window.last(), 5, cards, levelRank)
            }
        }
    }
    return null
}

private fun analyzeStraight(
    normals: List<PlayingCard>,
    wildCount: Int,
    cards: List<PlayingCard>,
    levelRank: Int
): GuandanCombo? {
    if (cards.size != 5) return null
    for (window in consecutiveWindows(5)) {
        if (matchWindow(normals, wildCount, window, 1, null)) {
            return combo(GuandanComboType.STRAIGHT, window.last(), 5, cards, levelRank)
        }
    }
    return null
}

private fun analyzeTube(
    normals: List<PlayingCard>,
    wildCount: Int,
    cards: List<PlayingCard>,
    levelRank: Int
): GuandanCombo? {
    if (cards.size != 6) return null
    for (window in consecutiveWindows(3)) {
        if (matchWindow(normals, wildCount, window, 2, null)) {
            return combo(GuandanComboType.TUBE, window.last(), 6, cards, levelRank)
        }
    }
    return null
}

private fun analyzePlate(
    normals: List<PlayingCard>,
    wildCount: Int,
    cards: List<PlayingCard>,
    levelRank: Int
): GuandanCombo? {
    if (cards.size != 6) return null
    for (window in consecutiveWindows(2)) {
        if (matchWindow(normals, wildCount, window, 3, null)) {
            return combo(GuandanComboType.PLATE, window.last(), 6, cards, levelRank)
        }
    }
    return null
}

private fun analyzeTripleWithPair(
    normals: List<PlayingCard>,
    wildCount: Int,
    cards: List<PlayingCard>,
    levelRank: Int
): GuandanCombo? {
    if (cards.size != 5) return null
    if (normals.any { it.rank >= 16 }) return null
    val counts = normals.groupingBy { it.rank }.eachCount()
    val candidates = (3..15).sortedByDescending { effectiveRank(it, levelRank) }
    for (r3 in candidates) {
        val c3 = counts[r3] ?: 0
        if (c3 > 3) continue
        for (r2 in candidates) {
            if (r2 == r3) continue
            val c2 = counts[r2] ?: 0
            if (c2 > 2) continue
            if (counts.size != (if (c3 > 0) 1 else 0) + (if (c2 > 0) 1 else 0)) continue
            val need = (3 - c3) + (2 - c2)
            if (need == wildCount) {
                return combo(GuandanComboType.TRIPLE_WITH_PAIR, effectiveRank(r3, levelRank), 5, cards, levelRank)
            }
        }
    }
    return null
}

private fun analyzeTriple(
    normals: List<PlayingCard>,
    wildCount: Int,
    cards: List<PlayingCard>,
    levelRank: Int
): GuandanCombo? {
    if (cards.size != 3 || wildCount > 2) return null
    if (normals.any { it.rank >= 16 }) return null
    val targetRank = if (normals.isEmpty()) levelRank else normals[0].rank
    if (normals.any { it.rank != targetRank }) return null
    if (normals.size + wildCount != 3) return null
    return combo(GuandanComboType.TRIPLE, effectiveRank(targetRank, levelRank), 3, cards, levelRank)
}

private fun analyzePair(
    normals: List<PlayingCard>,
    wildCount: Int,
    cards: List<PlayingCard>,
    levelRank: Int
): GuandanCombo? {
    if (cards.size != 2 || wildCount > 2) return null
    val targetRank = if (normals.isEmpty()) levelRank else normals[0].rank
    if (normals.any { it.rank != targetRank }) return null
    if (normals.size + wildCount != 2) return null
    if (targetRank >= 16 && wildCount > 0) return null // 逢人配不可充当大小王
    return combo(GuandanComboType.PAIR, effectiveRank(targetRank, levelRank), 2, cards, levelRank)
}

/**
 * 完整牌型识别；当含逢人配的一手牌存在多种解释时，优先返回牌力阶梯更高的牌型。
 */
fun analyzeCombo(cards: List<PlayingCard>, levelRank: Int): GuandanCombo? {
    if (cards.isEmpty()) return null
    val wildCount = cards.count { isWild(it, levelRank) }
    val normals = cards.filter { !isWild(it, levelRank) }

    analyzeFourJokers(normals, wildCount, cards, levelRank)?.let { return it }
    analyzeBomb(normals, wildCount, cards, levelRank)?.let { return it }
    if (cards.size == 5) {
        analyzeStraightFlush(normals, wildCount, cards, levelRank)?.let { return it }
        analyzeStraight(normals, wildCount, cards, levelRank)?.let { return it }
        analyzeTripleWithPair(normals, wildCount, cards, levelRank)?.let { return it }
    }
    if (cards.size == 6) {
        analyzePlate(normals, wildCount, cards, levelRank)?.let { return it }
        analyzeTube(normals, wildCount, cards, levelRank)?.let { return it }
    }
    when (cards.size) {
        3 -> analyzeTriple(normals, wildCount, cards, levelRank)?.let { return it }
        2 -> analyzePair(normals, wildCount, cards, levelRank)?.let { return it }
        1 -> return combo(GuandanComboType.SINGLE, effectiveRank(cards[0].rank, levelRank), 1, cards, levelRank)
    }
    return null
}

/**
 * 火力阶梯：常规 < 4 炸 < 5 炸 < 同花顺 < 6 炸 < 7 炸 < 8+ 炸 < 四大天王。
 * 同阶梯的常规牌型必须同型且主点数更大；同级炸弹先比张数再比有效点数。
 */
fun powerTier(of: GuandanCombo): Int = when (of.type) {
    GuandanComboType.SINGLE,
    GuandanComboType.PAIR,
    GuandanComboType.TRIPLE,
    GuandanComboType.TRIPLE_WITH_PAIR,
    GuandanComboType.STRAIGHT,
    GuandanComboType.TUBE,
    GuandanComboType.PLATE -> 0
    GuandanComboType.BOMB -> when (of.length) {
        4 -> 1
        5 -> 2
        6 -> 4
        7 -> 5
        else -> 6
    }
    GuandanComboType.STRAIGHT_FLUSH -> 3
    GuandanComboType.FOUR_JOKERS -> 7
}

fun canBeat(curr: GuandanCombo, prev: GuandanCombo?): Boolean {
    if (prev == null) return true
    val ct = powerTier(curr)
    val pt = powerTier(prev)
    if (ct != pt) return ct > pt
    return when {
        pt == 0 -> curr.type == prev.type && curr.rank > prev.rank
        curr.type == GuandanComboType.BOMB && prev.type == GuandanComboType.BOMB ->
            if (curr.length != prev.length) curr.length > prev.length else curr.rank > prev.rank
        else -> curr.rank > prev.rank
    }
}

/** 0&2 为甲队，1&3 为乙队。 */
fun teammateOf(seat: Int): Int = (seat + 2) % 4

private fun teamOf(seat: Int): Int = seat % 2

private fun levelOf(teamLevels: IntArray, seat: Int): Int =
    if (teamLevels.size >= 4) teamLevels[seat] else teamLevels[teamOf(seat)]

private fun advanceLevel(current: Int, gain: Int): Int {
    val idx = LEVEL_SEQUENCE.indexOf(current).let { if (it < 0) 0 else it }
    return LEVEL_SEQUENCE[minOf(idx + gain, LEVEL_SEQUENCE.lastIndex)]
}

/** 选出合法最大进贡牌：排除红桃级牌逢人配，按 effectiveRank 最大选出。 */
fun selectTributeCard(hand: List<PlayingCard>, levelRank: Int): PlayingCard {
    return hand.filter { !isWild(it, levelRank) }
        .maxWithOrNull(compareBy<PlayingCard> { effectiveRank(it.rank, levelRank) }.thenBy { it.id })
        ?: throw IllegalArgumentException("进贡手牌中不存在非逢人配牌")
}

/** 败方合计持有 2 张及以上大王即触发「抗贡」。 */
fun canResistTribute(losingHands: List<List<PlayingCard>>): Boolean =
    losingHands.flatten().count { it.rank == 17 } >= 2

/**
 * 计算 2v2 单局结算：头游所在队胜，按双下 +3 / 单下 +2 / 保级 +1 推进级牌并生成进贡需求。
 * [finishOrder] 允许仅给出前 3 名（自动补第 4 名）；[losingHands] 可选，传入后自动判定抗贡并填充进贡牌。
 */
fun calcRoundOutcome(
    finishOrder: List<Int>,
    teamLevels: IntArray,
    losingHands: List<List<PlayingCard>>? = null
): GuandanOutcome {
    require(finishOrder.size in 3..4) { "完赛顺位需为 3 或 4 人" }
    require(finishOrder.all { it in 0..3 } && finishOrder.toSet().size == finishOrder.size) {
        "完赛顺位必须为互不重复的 0..3 座位号"
    }
    require(teamLevels.size == 2 || teamLevels.size >= 4) { "teamLevels 需为 2 队或 4 座位数" }
    val order = if (finishOrder.size == 3) {
        val missing = (0..3).first { it !in finishOrder }
        finishOrder + missing
    } else {
        finishOrder
    }
    val first = order[0]
    val winTeam = teamOf(first)
    val mate = teammateOf(first)
    val levelRankAtPlay = levelOf(teamLevels, first)

    val pattern: GuandanRoundPattern
    val gain: Int
    val requests: List<GuandanTribute>
    val losingSeats: List<Int>
    when (mate) {
        order[1] -> {
            pattern = GuandanRoundPattern.DOUBLE_DOWN
            gain = 3
            requests = listOf(GuandanTribute(order[2], order[0]), GuandanTribute(order[3], order[1]))
            losingSeats = listOf(order[2], order[3])
        }
        order[2] -> {
            pattern = GuandanRoundPattern.SINGLE_DOWN
            gain = 2
            requests = listOf(GuandanTribute(order[3], order[0]))
            losingSeats = listOf(order[3])
        }
        else -> {
            pattern = GuandanRoundPattern.HOLD_LEVEL
            gain = 1
            requests = emptyList()
            losingSeats = emptyList()
        }
    }

    val updated = teamLevels.copyOf()
    if (teamLevels.size >= 4) {
        for (s in 0..3) {
            if (teamOf(s) == winTeam) updated[s] = advanceLevel(teamLevels[s], gain)
        }
    } else {
        updated[winTeam] = advanceLevel(teamLevels[winTeam], gain)
    }

    val resisted = losingHands != null && requests.isNotEmpty() && canResistTribute(losingHands)
    val tributes = if (requests.isEmpty() || resisted) {
        emptyList()
    } else {
        requests.mapNotNull { req ->
            val hand = losingHands?.getOrNull(losingSeats.indexOf(req.fromSeat))
            if (hand == null) req else req.copy(card = selectTributeCard(hand, levelRankAtPlay))
        }
    }
    return GuandanOutcome(winTeam, gain, updated, requests, tributes, resisted, pattern)
}

/** 供调用方以 `GuandanRules.xxx(...)` 形式访问的门面对象。 */
object GuandanRules {
    val LEVEL_SEQUENCE: List<Int> = com.ncxiaofeng.queming.LEVEL_SEQUENCE

    fun createDoubleDeck(): MutableList<PlayingCard> = com.ncxiaofeng.queming.createDoubleDeck()
    fun isWild(card: PlayingCard, levelRank: Int): Boolean = com.ncxiaofeng.queming.isWild(card, levelRank)
    fun effectiveRank(rank: Int, levelRank: Int): Int = com.ncxiaofeng.queming.effectiveRank(rank, levelRank)
    fun naturalRankOf(rank: Int): Int = com.ncxiaofeng.queming.naturalRankOf(rank)
    fun analyzeCombo(cards: List<PlayingCard>, levelRank: Int): GuandanCombo? =
        com.ncxiaofeng.queming.analyzeCombo(cards, levelRank)
    fun powerTier(of: GuandanCombo): Int = com.ncxiaofeng.queming.powerTier(of)
    fun canBeat(curr: GuandanCombo, prev: GuandanCombo?): Boolean = com.ncxiaofeng.queming.canBeat(curr, prev)
    fun teammateOf(seat: Int): Int = com.ncxiaofeng.queming.teammateOf(seat)
    fun selectTributeCard(hand: List<PlayingCard>, levelRank: Int): PlayingCard =
        com.ncxiaofeng.queming.selectTributeCard(hand, levelRank)
    fun canResistTribute(losingHands: List<List<PlayingCard>>): Boolean =
        com.ncxiaofeng.queming.canResistTribute(losingHands)
    fun calcRoundOutcome(
        finishOrder: List<Int>,
        teamLevels: IntArray,
        losingHands: List<List<PlayingCard>>? = null
    ): GuandanOutcome = com.ncxiaofeng.queming.calcRoundOutcome(finishOrder, teamLevels, losingHands)
}
