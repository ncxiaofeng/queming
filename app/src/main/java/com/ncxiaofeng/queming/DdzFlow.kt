package com.ncxiaofeng.queming

import kotlin.random.Random

/** 一次权威叫分的结果；[validScore] 为按规则修正后的实际叫分（0=不叫）。 */
data class DdzBidResult(
    val seat: Int,
    val rawScore: Int,
    val validScore: Int,
    val biddingEnded: Boolean,
    val landlord: Int,
    val winningBid: Int,
    val multiplier: Int
)

/** 一次权威加倍的结果；[validFactor] 规范化为 1 / 2 / 4。 */
data class DdzDoubleResult(
    val seat: Int,
    val rawFactor: Int,
    val validFactor: Int,
    val doublingEnded: Boolean,
    val multiplier: Int
)

/** 可序列化/可同步的完整叫分加倍状态，供断点存档与联机权威快照使用。 */
data class DdzFlowState(
    val startSeat: Int = 0,
    val turn: Int = 0,
    val phase: String = "bidding",
    val highestBid: Int = 0,
    val highestBidder: Int = -1,
    val bidsTaken: Int = 0,
    val seatBids: List<Int> = listOf(-1, -1, -1),
    val landlord: Int = -1,
    val winningBid: Int = 0,
    val multiplier: Int = 1,
    val doubledCount: Int = 0,
    val seatDoubles: List<Int> = listOf(0, 0, 0),
    val mingpaiMultiplier: Int = 1
)

/**
 * 标准三人斗地主「轮流叫分抢地主 -> 发底牌 -> 轮流加倍 -> 地主先出牌」纯 Kotlin 状态机。
 * 零 Android 依赖，单机与联机房主共用；联机客户端通过权威快照重建同一状态。
 *
 * 席位坐标始终为当前视角本地席位（房主/单机即房主绝对席位，客户端由 OnlineSeatMapper 映射）。
 */
class DdzBiddingFlow(startSeat: Int = Random.nextInt(3)) {

    /** 随机决定的首叫席位；3 家全不叫时由其兜底成为 1 分地主。 */
    var startSeat: Int = startSeat.coerceIn(0, 2)
        private set

    var turn: Int = this.startSeat

    var phase: String = "bidding"

    var highestBid: Int = 0
        private set

    var highestBidder: Int = -1
        private set

    var bidsTaken: Int = 0
        private set

    /** -1 未表态、0 不叫、1/2/3 叫分。 */
    var seatBids: IntArray = intArrayOf(-1, -1, -1)
        private set

    var landlord: Int = -1

    var winningBid: Int = 0
        private set

    var multiplier: Int = 1

    var doubledCount: Int = 0
        private set

    /** 各席位加倍倍数：0 未表态、1 不加倍、2 加倍、4 超级加倍。 */
    var seatDoubles: IntArray = intArrayOf(0, 0, 0)
        private set

    var mingpaiMultiplier: Int = 1
        private set

    /** 新开一局：随机首叫席位并重置全部叫分/加倍状态。 */
    fun reset(newStartSeat: Int = Random.nextInt(3)) {
        startSeat = newStartSeat.coerceIn(0, 2)
        turn = startSeat
        phase = "bidding"
        highestBid = 0
        highestBidder = -1
        bidsTaken = 0
        seatBids = intArrayOf(-1, -1, -1)
        landlord = -1
        winningBid = 0
        multiplier = 1
        doubledCount = 0
        seatDoubles = intArrayOf(0, 0, 0)
        mingpaiMultiplier = 1
    }

    /** 明牌仅在叫分阶段生效，额外 ×3 并随最终叫分计入倍率。 */
    fun setMingpai() {
        if (phase == "bidding") mingpaiMultiplier = 3
    }

    /**
     * 叫分推进：仅允许 [seat] == 当前轮次；非法分值（>0 且不高于当前最高分）自动修正为 0。
     * 3 分立即锁定地主，或 3 家表态完毕后由最高叫分者当地主（全不叫则首叫者兜底 1 分）。
     * 叫分结束时进入 doubling，turn = landlord，并清零加倍表态状态。
     */
    fun applyBid(seat: Int, score: Int): DdzBidResult? {
        if (phase != "bidding" || seat != turn || seat !in 0..2) return null
        val validScore = normalizeBid(score, highestBid)
        seatBids[seat] = validScore
        bidsTaken++
        if (validScore > highestBid) {
            highestBid = validScore
            highestBidder = seat
        }
        var ended = false
        if (highestBid >= 3 || bidsTaken >= 3) {
            if (highestBidder >= 0) {
                landlord = highestBidder
                winningBid = highestBid
            } else {
                landlord = startSeat
                winningBid = 1
            }
            multiplier = winningBid * mingpaiMultiplier
            phase = "doubling"
            turn = landlord
            doubledCount = 0
            seatDoubles = intArrayOf(0, 0, 0)
            ended = true
        } else {
            turn = nextSeat(seat)
        }
        return DdzBidResult(seat, score, validScore, ended, landlord, winningBid, multiplier)
    }

    /**
     * 轮流加倍：仅允许 [seat] == 当前轮次；[factor] 规范为 1 / 2 / 4。
     * 3 家表态完毕后自动进入 playing，turn = landlord（地主先出牌）。
     */
    fun applyDouble(seat: Int, factor: Int): DdzDoubleResult? {
        if (phase != "doubling" || seat != turn || seat !in 0..2) return null
        val validFactor = normalizeDouble(factor)
        seatDoubles[seat] = validFactor
        if (validFactor > 1) multiplier *= validFactor
        doubledCount++
        var ended = false
        if (doubledCount >= 3) {
            phase = "playing"
            turn = landlord
            ended = true
        } else {
            turn = nextSeat(seat)
        }
        return DdzDoubleResult(seat, factor, validFactor, ended, multiplier)
    }

    fun state(): DdzFlowState = DdzFlowState(
        startSeat = startSeat,
        turn = turn,
        phase = phase,
        highestBid = highestBid,
        highestBidder = highestBidder,
        bidsTaken = bidsTaken,
        seatBids = seatBids.toList(),
        landlord = landlord,
        winningBid = winningBid,
        multiplier = multiplier,
        doubledCount = doubledCount,
        seatDoubles = seatDoubles.toList(),
        mingpaiMultiplier = mingpaiMultiplier
    )

    /** 从权威快照或断点存档恢复完整状态（缺失字段由 [DdzFlowState] 默认值回退）。 */
    fun restore(s: DdzFlowState) {
        startSeat = s.startSeat.coerceIn(0, 2)
        turn = s.turn.coerceIn(0, 2)
        phase = s.phase
        highestBid = s.highestBid.coerceIn(0, 3)
        highestBidder = s.highestBidder
        bidsTaken = s.bidsTaken.coerceIn(0, 3)
        seatBids = intArrayOf(
            s.seatBids.getOrElse(0) { -1 },
            s.seatBids.getOrElse(1) { -1 },
            s.seatBids.getOrElse(2) { -1 }
        )
        landlord = s.landlord
        winningBid = s.winningBid.coerceIn(0, 3)
        multiplier = s.multiplier.coerceAtLeast(1)
        doubledCount = s.doubledCount.coerceIn(0, 3)
        seatDoubles = intArrayOf(
            s.seatDoubles.getOrElse(0) { 0 },
            s.seatDoubles.getOrElse(1) { 0 },
            s.seatDoubles.getOrElse(2) { 0 }
        )
        mingpaiMultiplier = if (s.mingpaiMultiplier == 3) 3 else 1
    }

    companion object {
        const val PHASE_BIDDING = "bidding"
        const val PHASE_DOUBLING = "doubling"
        const val PHASE_PLAYING = "playing"

        fun nextSeat(seat: Int): Int = (seat + 1) % 3

        fun isLegalBid(score: Int, highestBid: Int): Boolean =
            score == 0 || (score in 1..3 && score > highestBid)

        fun normalizeBid(score: Int, highestBid: Int): Int {
            val capped = score.coerceIn(0, 3)
            return if (capped > highestBid) capped else 0
        }

        fun normalizeDouble(factor: Int): Int = when {
            factor >= 4 -> 4
            factor >= 2 -> 2
            else -> 1
        }

        /** 手牌强度：大王/小王/2/A 与炸弹数量综合评估，用于纯 Kotlin AI 叫分与加倍建议。 */
        fun handStrength(ranks: List<Int>): Double {
            val freq = ranks.groupingBy { it }.eachCount()
            val bigJoker = freq[17] ?: 0
            val smallJoker = freq[16] ?: 0
            val twos = freq[15] ?: 0
            val aces = freq[14] ?: 0
            val bombs = freq.count { (r, c) -> c == 4 && r < 16 }
            var score = bigJoker * 2.5 + smallJoker * 1.5 + twos * 1.5 + aces * 0.7 + bombs * 3.0
            if (bigJoker > 0 && smallJoker > 0) score += 2.5 // 王炸
            return score
        }

        /** AI 叫分：严格高于 [highestBid] 或返回 0（不叫）。 */
        fun suggestBid(ranks: List<Int>, highestBid: Int): Int {
            val strength = handStrength(ranks)
            val desired = when {
                strength >= 11.0 -> 3
                strength >= 7.5 -> 2
                strength >= 4.5 -> 1
                else -> 0
            }
            return if (desired > highestBid) desired else 0
        }

        /** AI 加倍建议：牌力强时加倍 ×2，否则不加倍。 */
        fun suggestDouble(ranks: List<Int>): Int = if (handStrength(ranks) >= 8.0) 2 else 1
    }
}
