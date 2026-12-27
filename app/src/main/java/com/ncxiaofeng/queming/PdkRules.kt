package com.ncxiaofeng.queming

/**
 * 正宗 16 张三人跑得快（经典跑得快）纯 Kotlin 规则引擎，零 Android 依赖。
 *
 * 牌组：48 张，去大小王、去 ♥2/♣2/♦2（仅留 ♠2）、去 ♠A；每人 16 张，黑桃 3 先出。
 * 核心不变量：有牌必管、下家报单顶大、平时须出三带二（仅最后一手全出完可少带）、
 * 报单免扣 / 全关翻倍 / 炸弹现结奖分。
 */
object PdkRules {
    private val SUITS = listOf("♠", "♥", "♣", "♦")

    /** 标准 48 张跑得快牌组：仅 1 张 ♠2、3 张 A、含 ♠3，无大小王。 */
    fun createDeck(): MutableList<PlayingCard> {
        val deck = mutableListOf<PlayingCard>()
        var uid = 1
        for (rank in 3..15) {
            for (suit in SUITS) {
                if (rank == 15 && suit != "♠") continue // 仅保留 ♠2
                if (rank == 14 && suit == "♠") continue // 去掉 ♠A
                deck.add(PlayingCard(uid++, rank, suit, suit == "♥" || suit == "♦"))
            }
        }
        return deck
    }

    fun hasSpadeThree(cards: List<PlayingCard>): Boolean =
        cards.any { it.rank == 3 && it.suit == "♠" }

    /**
     * 跑得快牌型识别；[handSize] 为出牌前手牌张数，仅当 cards.size == handSize 时允许最后一手特例。
     */
    fun analyzeCombo(cards: List<PlayingCard>, handSize: Int): CardCombo? {
        val n = cards.size
        if (n == 0 || handSize < n) return null
        if (n == 1) return CardCombo("single", cards[0].rank.toDouble(), 1, "单张")
        if (n == 2) {
            return if (cards[0].rank == cards[1].rank) {
                CardCombo("pair", cards[0].rank.toDouble(), 2, "对子")
            } else null
        }

        val freq = cards.groupingBy { it.rank }.eachCount()
        val ranks = freq.keys.sorted()

        if (n == 4 && freq.size == 1) return CardCombo("bomb", ranks[0].toDouble(), 4, "炸弹！")

        // 顺子：>= 5 张连续单牌，不含 2
        if (n >= 5 && ranks.size == n && ranks.last() < 15 && ranks.last() - ranks.first() == n - 1) {
            return CardCombo("straight", ranks.last().toDouble(), n, "顺子！")
        }
        // 连对：>= 2 对连续对子，不含 2
        if (n >= 4 && n % 2 == 0 && freq.size == n / 2 && freq.values.all { it == 2 } &&
            ranks.last() < 15 && ranks.last() - ranks.first() == n / 2 - 1
        ) {
            return CardCombo("pairStraight", ranks.last().toDouble(), n, "连对！")
        }
        // 三带二：5 张，3 张同点 + 任意 2 张副牌（不要求副牌是对子）
        if (n == 5) {
            ranks.firstOrNull { it < 15 && freq[it] == 3 }?.let {
                return CardCombo("triple2", it.toDouble(), 5, "三带二")
            }
        }
        // 飞机：>= 2 组连续三张 + 每组带 2 张任意副牌，不含 2
        val fullPlaneGroups = n / 5
        if (fullPlaneGroups >= 2 && n == fullPlaneGroups * 5) {
            for (start in 3..(15 - fullPlaneGroups)) {
                val end = start + fullPlaneGroups - 1
                if ((start..end).all { (freq[it] ?: 0) >= 3 }) {
                    return CardCombo("plane2", end.toDouble(), n, "飞机！")
                }
            }
        }

        // 仅最后一手全出完允许：三不带、三带一、飞机少带翅膀
        if (n == handSize) {
            if (n == 3 && freq.size == 1 && ranks[0] < 15) {
                return CardCombo("triple", ranks[0].toDouble(), 3, "三张")
            }
            if (n == 4) {
                ranks.firstOrNull { it < 15 && freq[it] == 3 }?.let {
                    return CardCombo("triple1", it.toDouble(), 4, "三带一")
                }
            }
            for (k in (n / 3) downTo 2) {
                if (n < k * 3 || n > k * 5 - 1) continue
                for (start in 3..(15 - k)) {
                    val end = start + k - 1
                    if ((start..end).all { (freq[it] ?: 0) >= 3 }) {
                        return CardCombo("planeTail", end.toDouble(), n, "飞机！")
                    }
                }
            }
        }
        return null
    }

    /** 炸弹压所有非炸弹；炸弹之间比点数；其余须同型同长度且点数更大。 */
    fun canBeat(curr: CardCombo, prev: CardCombo?): Boolean {
        if (prev == null) return true
        if (curr.type == "bomb") return prev.type != "bomb" || curr.main > prev.main
        if (prev.type == "bomb") return false
        return curr.type == prev.type && curr.len == prev.len && curr.main > prev.main
    }

    /** 下家报单时出单张必须顶大（出非单张不受限）。 */
    fun violatesSingleGuard(
        picked: List<PlayingCard>,
        hand: List<PlayingCard>,
        nextSeatHandSize: Int
    ): Boolean {
        if (nextSeatHandSize != 1 || picked.size != 1 || hand.isEmpty()) return false
        return picked[0].rank < hand.maxOf { it.rank }
    }

    /** 枚举手牌内所有可达合法组合；生成时优先取 ♠3 以覆盖首轮必含黑桃 3 的组合。 */
    private fun legalCandidates(hand: List<PlayingCard>): List<List<PlayingCard>> {
        val handSize = hand.size
        if (handSize == 0) return emptyList()
        val ordered = hand.sortedWith(compareBy<PlayingCard> { it.rank }.thenBy { if (it.suit == "♠") 0 else 1 })
        val byRank = ordered.groupBy { it.rank }
        val ranks = byRank.keys.sorted()
        val out = mutableListOf<List<PlayingCard>>()

        // 整手一次性出完（覆盖最后一手各种特例）
        out.add(ordered.toList())
        for (r in ranks) out.add(listOf(byRank[r]!!.first()))
        for (r in ranks) if (byRank[r]!!.size >= 2) out.add(byRank[r]!!.take(2))
        for (r in ranks) if (byRank[r]!!.size == 4) out.add(byRank[r]!!)

        for (start in 3..14) {
            val run = mutableListOf<PlayingCard>()
            for (r in start..14) {
                val c = byRank[r]
                if (c.isNullOrEmpty()) {
                    if (run.size >= 5) out.add(run.toList())
                    break
                }
                run.add(c.first())
                if (run.size >= 5) out.add(run.toList())
            }
        }
        for (start in 3..14) {
            val run = mutableListOf<PlayingCard>()
            for (r in start..14) {
                val c = byRank[r]
                if (c == null || c.size < 2) {
                    if (run.size >= 4) out.add(run.toList())
                    break
                }
                run.add(c[0]); run.add(c[1])
                if (run.size >= 4) out.add(run.toList())
            }
        }
        for (r in 3..14) {
            val t = byRank[r]
            if (t == null || t.size < 3) continue
            val kickers = ordered.filter { it.rank != r }
            for (pair in combinations(kickers, 2)) out.add(t.take(3) + pair)
        }
        for (start in 3..14) {
            val run = mutableListOf<PlayingCard>()
            val tripleRanks = mutableListOf<Int>()
            for (r in start..14) {
                val c = byRank[r]
                if (c == null || c.size < 3) break
                tripleRanks.add(r)
                run.addAll(c.take(3))
                val k = tripleRanks.size
                if (k < 2) continue
                val wings = k * 2
                val coreIds = run.map { it.id }.toSet()
                val kickers = ordered.filter { it.id !in coreIds }
                if (kickers.size >= wings) {
                    for (w in combinations(kickers, wings)) out.add(run.toList() + w)
                }
                val tailNeed = handSize - run.size
                if (tailNeed in 0..(wings - 1) && kickers.size >= tailNeed) {
                    for (w in combinations(kickers, tailNeed)) out.add(run.toList() + w)
                }
            }
        }
        if (handSize <= 4) {
            for (r in 3..14) {
                val t = byRank[r] ?: continue
                if (t.size < 3) continue
                if (handSize == 3) out.add(t.take(3))
                if (handSize == 4) {
                    for (w in combinations(ordered.filter { it.rank != r }, 1)) out.add(t.take(3) + w)
                }
            }
        }
        return out
    }

    private fun combinations(cards: List<PlayingCard>, size: Int): List<List<PlayingCard>> {
        if (size < 0 || size > cards.size) return emptyList()
        val out = mutableListOf<List<PlayingCard>>()
        val cur = mutableListOf<PlayingCard>()
        fun rec(start: Int) {
            if (cur.size == size) {
                out.add(cur.toList())
                return
            }
            for (i in start..(cards.size - (size - cur.size))) {
                cur.add(cards[i])
                rec(i + 1)
                cur.removeAt(cur.lastIndex)
            }
        }
        rec(0)
        return out
    }

    /**
     * 全链路有牌必管 & 智能选牌：
     * - 先手：首轮必含 ♠3，优先出多张牌型减少手数；下家报单且仅剩单张路径时顶大；
     * - 跟牌：同型可压优先，无同型必须用炸弹；跟单张且下家报单时必须顶大；
     *   只要存在合法可压牌绝不返回 null。
     */
    fun findMandatoryMove(
        hand: List<PlayingCard>,
        prev: CardCombo?,
        isFirstTurn: Boolean,
        nextSeatHandSize: Int
    ): List<PlayingCard>? {
        if (hand.isEmpty()) return null
        val legal = legalCandidates(hand).mapNotNull { cand ->
            val combo = analyzeCombo(cand, hand.size) ?: return@mapNotNull null
            if (violatesSingleGuard(cand, hand, nextSeatHandSize)) return@mapNotNull null
            cand to combo
        }.filter { (_, combo) -> canBeat(combo, prev) }

        if (prev == null) {
            var pool = legal
            if (isFirstTurn) pool = pool.filter { hasSpadeThree(it.first) }
            if (pool.isEmpty()) return null
            val multi = pool.filter { it.first.size > 1 && it.second.type != "bomb" }
            return when {
                multi.isNotEmpty() -> multi.maxByOrNull { it.first.size }?.first
                nextSeatHandSize == 1 -> pool.maxByOrNull { it.second.main }?.first
                else -> pool.minByOrNull { it.second.main }?.first
            }
        }

        if (legal.isEmpty()) return null
        val sameType = legal.filter { it.second.type != "bomb" }
        if (sameType.isNotEmpty()) {
            return if (prev.type == "single" && nextSeatHandSize == 1) {
                sameType.maxByOrNull { it.second.main }?.first
            } else {
                sameType.minByOrNull { it.second.main }?.first
            }
        }
        return legal.minByOrNull { it.second.main }?.first
    }

    /** 结算入口（与顶层 [calcSettlement] 等价，便于引擎统一从 PdkRules 调用）。 */
    fun calcSettlement(
        winnerSeat: Int,
        handSizes: IntArray,
        baseScore: Int = 120,
        bombCounts: IntArray = IntArray(3)
    ): PdkSettlement = com.ncxiaofeng.queming.calcSettlement(winnerSeat, handSizes, baseScore, bombCounts)
}

/** 跑得快结算：三家分差与全关（一张未出）被关门席位。 */
data class PdkSettlement(val seatDeltas: IntArray, val shutoutSeats: List<Int>)

/**
 * 正宗跑得快计分：
 * - 输家剩 1 张报单免扣，>= 16 张全关翻倍（rem * baseScore * 2），2..15 张按 rem * baseScore 扣；
 * - 赢家得分 = 两名输家扣分总和；
 * - 每打出 1 个炸弹向其余两家各收 baseScore * 5。
 */
fun calcSettlement(
    winnerSeat: Int,
    handSizes: IntArray,
    baseScore: Int = 120,
    bombCounts: IntArray = IntArray(3)
): PdkSettlement {
    val deltas = IntArray(3)
    val shutoutSeats = mutableListOf<Int>()
    for (s in 0..2) {
        if (s == winnerSeat) continue
        val rem = handSizes.getOrElse(s) { 0 }
        val penalty = when {
            rem <= 1 -> 0
            rem >= 16 -> {
                shutoutSeats.add(s)
                rem * baseScore * 2
            }
            else -> rem * baseScore
        }
        deltas[winnerSeat] += penalty
        deltas[s] -= penalty
    }
    val bombUnit = baseScore * 5
    for (s in 0..2) {
        val bombs = bombCounts.getOrElse(s) { 0 }
        if (bombs <= 0) continue
        val bonus = bombs * bombUnit
        deltas[s] += bonus * 2
        for (t in 0..2) if (t != s) deltas[t] -= bonus
    }
    return PdkSettlement(deltas, shutoutSeats.toList())
}
