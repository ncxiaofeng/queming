package com.ncxiaofeng.queming

/**
 * 纯 Kotlin 麻将分层 AI 与规则辅助：零 Android / org.json 依赖，可直接 JVM 单测。
 * 牌型内部统一映射为 34 槽紧凑整数数组（万 0..8、条 9..17、筒 18..26、字 27..33）。
 */
object MahjongAi {

    private const val SLOT_COUNT = 34
    private const val MELD_LIMIT = 4

    fun tileIndex(t: MjTile): Int = when (t.suit) {
        "wan" -> t.v - 1
        "tiao" -> 9 + t.v - 1
        "tong" -> 18 + t.v - 1
        "zi" -> 27 + t.v - 1
        else -> -1
    }

    private fun codeOf(idx: Int): String = when {
        idx < 9 -> "wan_${idx + 1}"
        idx < 18 -> "tiao_${idx - 8}"
        idx < 27 -> "tong_${idx - 17}"
        else -> "zi_${idx - 26}"
    }

    private fun laiziIndex(laiziCode: String?): Int =
        if (laiziCode == null) -1 else when {
            laiziCode.startsWith("wan_") -> laiziCode.substring(4).toIntOrNull()?.minus(1) ?: -1
            laiziCode.startsWith("tiao_") -> 9 + (laiziCode.substring(5).toIntOrNull()?.minus(1) ?: -2)
            laiziCode.startsWith("tong_") -> 18 + (laiziCode.substring(5).toIntOrNull()?.minus(1) ?: -2)
            laiziCode.startsWith("zi_") -> 27 + (laiziCode.substring(3).toIntOrNull()?.minus(1) ?: -2)
            else -> -1
        }

    private fun toCounts(hand: List<MjTile>, laiziIdx: Int): Pair<IntArray, Int> {
        val c = IntArray(SLOT_COUNT)
        var wild = 0
        for (t in hand) {
            val idx = tileIndex(t)
            if (idx < 0) continue
            if (idx == laiziIdx) wild++ else c[idx]++
        }
        return c to wild
    }

    /**
     * 向听数：-1 已胡、0 听牌、1 一向听……
     * 标准型 8 - 2*melds - tatsu - pair（计入 meldCount，melds + tatsu <= 4，癞子百搭补偿）；
     * 无副露时另算七对子 6 - pairCount，取最小值。
     */
    fun computeShanten(hand: List<MjTile>, meldCount: Int = 0, laiziCode: String? = null): Int {
        val lz = laiziIndex(laiziCode)
        val (c, wild) = toCounts(hand, lz)
        val melds = meldCount.coerceIn(0, MELD_LIMIT)
        val standard = standardShanten(c, melds, wild)
        if (melds != 0) return standard
        val sevenPairs = sevenPairsShanten(c, wild, hand.size)
        return minOf(standard, sevenPairs)
    }

    private fun sevenPairsShanten(c: IntArray, wild: Int, handSize: Int): Int {
        var pairs = 0
        var singles = 0
        for (n in c) {
            pairs += n / 2
            if (n % 2 == 1) singles++
        }
        val pairWithWild = minOf(wild, singles)
        pairs += pairWithWild + (wild - pairWithWild) / 2
        pairs = minOf(pairs, minOf(7, handSize / 2))
        return 6 - pairs
    }

    private fun standardShanten(c: IntArray, meldsFixed: Int, wild: Int): Int =
        dfsShanten(c, 0, wild, meldsFixed, 0, 0)

    /** 递归枚举 面子 / 搭子 / 雀头；未使用的牌视为浮张。 */
    private fun dfsShanten(
        c: IntArray, idx: Int, wild: Int, melds: Int, taatsu: Int, head: Int
    ): Int {
        if (idx >= SLOT_COUNT) {
            var best = 8 - 2 * melds - taatsu - head
            // 剩余癞子可组成纯癞子面子 / 搭子 / 雀头（须真实消耗癞子）
            for (useMelds in 0..(wild / 3)) {
                val leftW = wild - useMelds * 3
                val m = melds + useMelds
                if (m > MELD_LIMIT) continue
                for (useHead in 0..1) {
                    if (useHead == 1 && head == 1) continue
                    for (useTaatsu in 0..1) {
                        if (leftW < (useHead + useTaatsu) * 2) continue
                        val t = taatsu + useTaatsu
                        if (m + t > MELD_LIMIT) continue
                        best = minOf(best, 8 - 2 * m - t - (head or useHead))
                    }
                }
            }
            return best
        }
        // 已不可能优于 -1，直接剪枝
        if (8 - 2 * melds - taatsu - head <= -1) return -1
        // 浮张（当前牌不参与任何面子/搭子）
        var best = dfsShanten(c, idx + 1, wild, melds, taatsu, head)
        if (best <= -1) return -1
        val n = c[idx]
        val groups = melds + taatsu
        val canAddGroup = groups < MELD_LIMIT
        val canAddHead = head == 0

        if (canAddGroup || canAddHead) {
            // 刻子 / 杠面子（癞子补缺；纯癞子面子留给终点统一处理）
            if (canAddGroup && n > 0 && n + wild >= 3) {
                val need = (3 - n).coerceAtLeast(0)
                if (need <= wild) {
                    val take = minOf(n, 3)
                    c[idx] -= take
                    best = minOf(best, dfsShanten(c, if (c[idx] > 0) idx else idx + 1,
                        wild - need, melds + 1, taatsu, head))
                    c[idx] += take
                }
            }
            // 顺子（仅数牌，不跨花色）
            if (canAddGroup && idx < 27 && idx % 9 <= 6) {
                val t0 = if (n > 0) 1 else 0
                val t1 = if (c[idx + 1] > 0) 1 else 0
                val t2 = if (c[idx + 2] > 0) 1 else 0
                val need = 3 - t0 - t1 - t2
                if (need <= wild) {
                    c[idx] -= t0; c[idx + 1] -= t1; c[idx + 2] -= t2
                    best = minOf(best, dfsShanten(c, if (c[idx] > 0) idx else idx + 1,
                        wild - need, melds + 1, taatsu, head))
                    c[idx] += t0; c[idx + 1] += t1; c[idx + 2] += t2
                }
            }
            // 对子：可作雀头，也可作搭子（纯癞子对子留给终点统一处理）
            if (n > 0 && n + wild >= 2) {
                val need = (2 - n).coerceAtLeast(0)
                if (need <= wild) {
                    val take = minOf(n, 2)
                    c[idx] -= take
                    val next = if (c[idx] > 0) idx else idx + 1
                    if (canAddGroup) best = minOf(best, dfsShanten(c, next, wild - need, melds, taatsu + 1, head))
                    if (canAddHead) best = minOf(best, dfsShanten(c, next, wild - need, melds, taatsu, 1))
                    c[idx] += take
                }
            }
            // 两面 / 边张搭子
            if (canAddGroup && idx < 27 && idx % 9 <= 7) {
                val t0 = if (n > 0) 1 else 0
                val t1 = if (c[idx + 1] > 0) 1 else 0
                val need = 2 - t0 - t1
                if (need <= wild) {
                    c[idx] -= t0; c[idx + 1] -= t1
                    best = minOf(best, dfsShanten(c, if (c[idx] > 0) idx else idx + 1,
                        wild - need, melds, taatsu + 1, head))
                    c[idx] += t0; c[idx + 1] += t1
                }
            }
            // 嵌张搭子
            if (canAddGroup && idx < 27 && idx % 9 <= 6) {
                val t0 = if (n > 0) 1 else 0
                val t2 = if (c[idx + 2] > 0) 1 else 0
                val need = 2 - t0 - t2
                if (need <= wild) {
                    c[idx] -= t0; c[idx + 2] -= t2
                    best = minOf(best, dfsShanten(c, if (c[idx] > 0) idx else idx + 1,
                        wild - need, melds, taatsu + 1, head))
                    c[idx] += t0; c[idx + 2] += t2
                }
            }
        }
        return best
    }

    private data class DiscardEval(
        val order: Int, val shanten: Int, val ukeire: Int, val shape: Int, val safety: Int
    )

    /**
     * 牌效 + 防放铳综合选牌：
     * ① 川麻定缺优先（缺门中先切孤张）；② 除非全手癞子，绝不切癞子；
     * ③ 向听数 → 有效进张(Ukeire) → 搭子质量(保两面、切孤张/边张) → 牌河熟张安全度。
     */
    fun chooseDiscard(
        hand: List<MjTile>,
        meldCount: Int,
        queSuit: String?,
        laiziCode: String?,
        seenCounts: Map<String, Int>,
        recentDiscards: List<MjTile>
    ): MjTile {
        require(hand.isNotEmpty()) { "手牌不能为空" }
        val lz = laiziIndex(laiziCode)
        val queCandidates = if (queSuit == null) emptyList() else
            hand.filter { it.suit == queSuit && (lz < 0 || tileIndex(it) != lz) }
        if (queCandidates.isNotEmpty()) {
            val counts = toCounts(hand.filter { it.suit == queSuit }, lz).first
            return queCandidates.minWith(
                compareBy<MjTile> { queIsolation(it, counts) }
                    .thenBy { hand.indexOf(it) }
            )
        }
        val normal = if (lz >= 0) hand.filter { tileIndex(it) != lz } else hand
        val candidates = if (normal.isEmpty()) hand else normal
        if (candidates.size == 1) return candidates.first()

        val (fullCounts, _) = toCounts(hand, lz)
        val allowed = allowedDrawSlots(fullCounts, seenCounts, lz)
        val riverCodes = recentDiscards.map { it.code }.toSet()
        val melds = meldCount.coerceIn(0, MELD_LIMIT)

        var best: DiscardEval? = null
        for ((order, cand) in candidates.withIndex()) {
            val ci = tileIndex(cand)
            if (ci < 0) continue
            val (after, wildAfter) = toCounts(candidates.filter { it.id != cand.id }, lz)
            val sh = standardShanten(after.copyOf(), melds, wildAfter)
            val ukeire = countUkeire(after, wildAfter, melds, sh, seenCounts, allowed, lz)
            val shape = shapeValue(after) - ryanmenBreakPenalty(ci, after)
            val safety = safetyScore(cand, seenCounts, riverCodes)
            val ev = DiscardEval(order, sh, ukeire, shape, safety)
            val cur = best
            if (cur == null || isBetter(ev, cur)) best = ev
        }
        return best?.let { candidates[it.order] } ?: candidates.first()
    }

    private fun queIsolation(t: MjTile, queCounts: IntArray): Int {
        // 定缺牌均不可用于和牌，优先切孤张（无同点、无相邻搭子关联）
        val idx = tileIndex(t)
        if (idx < 0 || idx >= SLOT_COUNT) return 0
        var score = 4 * queCounts[idx]
        if (idx < 27) {
            if (idx % 9 <= 7) score += 2 * queCounts[idx + 1]
            if (idx >= 1 && idx % 9 != 0) score += 2 * queCounts[idx - 1]
            if (idx % 9 <= 6) score += queCounts[idx + 2]
        }
        return score
    }

    /** 推定本局可能出现的进张牌种，避免红中癞子局把不存在的字牌计入进张。 */
    private fun allowedDrawSlots(handCounts: IntArray, seenCounts: Map<String, Int>, lz: Int): IntArray {
        var hasAnyZi = lz >= 27
        for (i in 27..33) {
            if (handCounts[i] > 0 || (seenCounts[codeOf(i)] ?: 0) > 0) { hasAnyZi = true; break }
        }
        val honorEnd = if (hasAnyZi) 34 else if (lz in 27..33) lz + 1 else 27
        val out = IntArray(27 + (honorEnd - 27))
        for (i in 0 until 27) out[i] = i
        for (i in 27 until honorEnd) out[i] = i
        return out
    }

    private fun countUkeire(
        after: IntArray, wild: Int, melds: Int, baseShanten: Int,
        seenCounts: Map<String, Int>, allowed: IntArray, lz: Int
    ): Int {
        var total = 0
        for (idx in allowed) {
            val code = codeOf(idx)
            val inHand = if (idx == lz) wild else after[idx]
            val used = maxOf(seenCounts[code] ?: 0, inHand)
            val rem = (4 - used).coerceAtLeast(0)
            if (rem == 0) continue
            val sh: Int
            if (idx == lz) {
                sh = standardShanten(after, melds, wild + 1)
            } else {
                after[idx]++
                sh = standardShanten(after, melds, wild)
                after[idx]--
            }
            if (sh < baseShanten) total += rem
        }
        return total
    }

    private fun shapeValue(c: IntArray): Int {
        var s = 0
        for (i in 0 until SLOT_COUNT) {
            val n = c[i]
            if (n == 0) continue
            if (n >= 2) s += 6
            if (n >= 3) s += 5
            if (i < 27) {
                if (i % 9 <= 7 && c[i + 1] > 0) s += 5
                if (i % 9 <= 6 && c[i + 2] > 0) s += 2
            }
            if (i < 27) {
                val v = i % 9 + 1
                if (v in 3..7) s += 1
            }
        }
        return s
    }

    /** 拆掉两面搭子（如 3-4 中的 3 且 5 在手）额外扣分。 */
    private fun ryanmenBreakPenalty(discardIdx: Int, after: IntArray): Int {
        if (discardIdx >= 27) return 0
        val v = discardIdx % 9 + 1
        if (v !in 3..7) return 0
        val left = after[discardIdx - 1] > 0
        val right = after[discardIdx + 1] > 0
        return if (left && right) 10 else 0
    }

    private fun safetyScore(tile: MjTile, seenCounts: Map<String, Int>, riverCodes: Set<String>): Int {
        val seen = seenCounts[tile.code] ?: 0
        var s = 0
        if (tile.code in riverCodes) s += 40
        when {
            seen >= 3 -> s += 30
            seen == 2 -> s += 12
            seen == 1 -> s += 4
        }
        if (tile.suit == "zi") {
            if (seen == 0) s -= 4
        } else {
            if (tile.v in 4..6 && seen == 0) s -= 12
            if (tile.v == 1 || tile.v == 9) s += 3
        }
        return s
    }

    private fun isBetter(a: DiscardEval, b: DiscardEval): Boolean =
        when {
            a.shanten != b.shanten -> a.shanten < b.shanten
            a.ukeire != b.ukeire -> a.ukeire > b.ukeire
            a.shape != b.shape -> a.shape > b.shape
            else -> a.safety > b.safety
        }

    /** 不碰定缺、不拆癞子，仅碰后向听数严格降低或维持听牌时碰。 */
    fun shouldPong(
        hand: List<MjTile>, meldCount: Int, tile: MjTile,
        queSuit: String?, laiziCode: String?
    ): Boolean {
        if (queSuit != null && tile.suit == queSuit) return false
        if (laiziCode != null && tile.code == laiziCode) return false
        val lz = laiziIndex(laiziCode)
        val idx = tileIndex(tile)
        if (idx < 0 || idx == lz) return false
        val matched = hand.filter { tileIndex(it) == idx }
        if (matched.size < 2) return false
        val before = computeShanten(hand, meldCount, laiziCode)
        val rest = hand.toMutableList().apply { removeAll { it.id in matched.take(2).map { m -> m.id }.toSet() } }
        val after = computeShanten(rest, meldCount + 1, laiziCode)
        return after < before || (before == 0 && after == 0)
    }

    /**
     * 杠牌判定：默认明杠（手里 3 张 + 他家打出）；
     * isBuKong = true 时为补杠/巴杠（手里 1 张 + 已有碰），不破坏听牌或降低向听即可。
     * 手里 4 张同牌时自动按暗杠判定（不拆癞子、不杠定缺）。
     */
    fun shouldKong(
        hand: List<MjTile>, meldCount: Int, tile: MjTile,
        queSuit: String?, laiziCode: String?, isBuKong: Boolean = false
    ): Boolean {
        if (queSuit != null && tile.suit == queSuit) return false
        if (laiziCode != null && tile.code == laiziCode) return false
        val lz = laiziIndex(laiziCode)
        val idx = tileIndex(tile)
        if (idx < 0 || idx == lz) return false
        val same = hand.filter { tileIndex(it) == idx }
        val before = computeShanten(hand, meldCount, laiziCode)
        val restIds: Set<Int>
        val afterMelds: Int
        when {
            isBuKong -> {
                if (same.isEmpty() || meldCount < 1) return false
                restIds = setOf(same.first().id)
                afterMelds = meldCount
            }
            same.size >= 4 -> {
                restIds = same.take(4).map { it.id }.toSet()
                afterMelds = meldCount + 1
            }
            same.size >= 3 -> {
                restIds = same.take(3).map { it.id }.toSet()
                afterMelds = meldCount + 1
            }
            else -> return false
        }
        val rest = hand.filterNot { it.id in restIds }
        val after = computeShanten(rest, afterMelds, laiziCode)
        return after <= before
    }

    /**
     * 一炮多响 / 抢杠胡共用的胡牌席位检索：
     * 自放炮者下家起顺时针，跳过放炮者、已胡席位与定缺该花色者。
     */
    fun findMultiHuSeats(
        discarderSeat: Int,
        tile: MjTile,
        hands: List<List<MjTile>>,
        winners: Set<Int>,
        queSuits: List<String?>,
        laiziCode: String?
    ): List<Int> {
        val out = mutableListOf<Int>()
        for (step in 1..4) {
            val seat = (discarderSeat + step) % 4
            if (seat == discarderSeat || seat in winners || seat >= hands.size) continue
            if (seat < queSuits.size && queSuits[seat] != null && tile.suit == queSuits[seat]) continue
            val hand = hands[seat]
            if (hand.isEmpty()) continue
            if (MjRules.canHu(hand + tile, queSuits.getOrNull(seat), laiziCode)) out.add(seat)
        }
        return out
    }
}
