package com.ncxiaofeng.queming

import kotlin.random.Random

/** 炸金花 AI 决策类型：弃牌 / 看牌并跟注 / 闷跟或跟注 / 加注 / 主动 1v1 比牌。 */
enum class ZjhAiAction {
    FOLD,
    LOOK_AND_CALL,
    CALL,
    RAISE,
    COMPARE
}

data class ZjhAiDecision(
    val action: ZjhAiAction,
    val note: String = ""
)

/**
 * 纯 Kotlin 炸金花策略 AI（零 Android 依赖）。
 *
 * 以真实 52 选 3 分布为基准：散牌 74.39%、对子 16.94%、金花 4.96%、
 * 顺子 3.26%、豹子 0.24%、顺金 0.22%。策略按暗牌闷打 / 看牌后牌力 /
 * 轮次与底注压力分层决策，拒绝机械固定概率弃牌。
 */
object ZjhAi {
    private fun zjhRank(rank: Int): Int = if (rank == 15) 2 else rank

    private fun pairRank(hand: List<PlayingCard>): Int {
        val r = hand.map { zjhRank(it.rank) }.sortedDescending()
        return if (r[0] == r[1]) r[0] else r[1]
    }

    fun decideAction(
        hand: List<PlayingCard>,
        looked: Boolean,
        round: Int,
        unitBet: Int,
        pot: Int,
        aliveCount: Int,
        rng: Random = Random.Default
    ): ZjhAiDecision {
        require(hand.size == 3) { "炸金花手牌必须为 3 张" }
        val r = round.coerceAtLeast(1)
        val ev = ZjhRules.eval(hand)
        val cost = if (looked) unitBet * 2 else unitBet
        val potOdds = cost.toFloat() / (pot + cost).coerceAtLeast(1)
        val highPressure = unitBet >= 300 || cost >= 600
        val canCompare = aliveCount >= 2
        val maxBet = unitBet >= 800

        // 1. 强牌（顺子 / 金花 / 顺金 / 豹子，共约 5.42%）：绝不弃牌，中后期主动加注施压
        if (ev.cat >= 2) {
            if (!looked) {
                // 低轮闷打阶段按概率看牌确认牌力，或继续闷跟制造迷惑
                val lookProb = if (ev.cat >= 3) 0.72f else 0.55f
                return if (rng.nextFloat() < lookProb) {
                    ZjhAiDecision(ZjhAiAction.LOOK_AND_CALL, "看牌确认强牌")
                } else {
                    ZjhAiDecision(ZjhAiAction.CALL, "暗牌闷跟")
                }
            }
            if (!maxBet) {
                val base = when {
                    ev.cat >= 4 -> 0.80f // 顺金 / 豹子
                    ev.cat == 3 -> 0.64f // 金花
                    else -> 0.44f        // 顺子
                }
                val roundFactor = if (r >= 3) 1.0f else 0.45f
                val pressureFactor = if (highPressure) 0.72f else 1.0f
                if (rng.nextFloat() < base * roundFactor * pressureFactor) {
                    return ZjhAiDecision(ZjhAiAction.RAISE, "强牌加注施压")
                }
            }
            return ZjhAiDecision(ZjhAiAction.CALL, "强牌稳跟")
        }

        // 2. 对子（16.94%）：大对子稳跟并适度加注，小对子中后期主动 1v1 比牌试探
        if (ev.cat == 1) {
            val pr = pairRank(hand)
            val bigPair = pr >= 11 // J+ 大对子
            if (!looked) {
                if (r <= 2) {
                    val lookProb = if (bigPair) 0.60f else 0.45f
                    return if (rng.nextFloat() < lookProb) {
                        ZjhAiDecision(ZjhAiAction.LOOK_AND_CALL, "看牌核对该子")
                    } else {
                        ZjhAiDecision(ZjhAiAction.CALL, "暗牌闷跟")
                    }
                }
                return ZjhAiDecision(ZjhAiAction.LOOK_AND_CALL, "看牌核对该子")
            }
            if (bigPair) {
                if (!maxBet && r >= 3) {
                    val raiseProb = (if (pr >= 13) 0.36f else 0.22f) * (if (highPressure) 0.65f else 1.0f)
                    if (rng.nextFloat() < raiseProb) {
                        return ZjhAiDecision(ZjhAiAction.RAISE, "大对子适度加注")
                    }
                }
                return ZjhAiDecision(ZjhAiAction.CALL, "大对子稳跟")
            }
            if (r >= 3 && canCompare) {
                val compareProb = if (r >= 5) 0.30f else 0.18f
                if (rng.nextFloat() < compareProb) {
                    return ZjhAiDecision(ZjhAiAction.COMPARE, "小对子 1v1 比牌试探")
                }
            }
            // 小对子仅在极后期高注额下小概率止损，不机械弃牌
            if (r >= 7 && unitBet >= 400 && rng.nextFloat() < 0.12f) {
                return ZjhAiDecision(ZjhAiAction.FOLD, "小对子高注止损")
            }
            return ZjhAiDecision(ZjhAiAction.CALL, "小对子跟注")
        }

        // 3. 散牌（74.39%）：其中不同花色 235 仅克豹子，其余仍按最小散牌看待
        val ranks = hand.map { zjhRank(it.rank) }.sortedDescending()
        val hi = ranks[0]
        val special235 = ZjhRules.isSpecial235(hand)

        if (!looked) {
            // 暗牌闷打阶段（1–2 轮）按概率继续闷跟或看牌，高注时收敛
            val blindBase = when {
                r <= 2 -> when {
                    hi >= 13 -> 0.72f
                    hi >= 11 -> 0.55f
                    else -> 0.38f
                }
                r <= 4 -> if (hi >= 13) 0.38f else 0.20f
                else -> 0.08f
            }
            val blindProb = (blindBase * (if (potOdds > 0.35f) 0.55f else 1.0f)).coerceIn(0f, 0.9f)
            val roll = rng.nextFloat()
            if (roll < blindProb) return ZjhAiDecision(ZjhAiAction.CALL, "暗牌闷跟")
            // 低轮（1–2 轮）闷跟成本极低，只闷跟或看牌，不直接弃牌
            if (r <= 2) return ZjhAiDecision(ZjhAiAction.LOOK_AND_CALL, "暗牌看牌")
            if (r <= 4 && roll < blindProb + 0.25f) {
                return ZjhAiDecision(ZjhAiAction.LOOK_AND_CALL, "暗牌看牌")
            }
            return ZjhAiDecision(ZjhAiAction.FOLD, "暗牌止损")
        }

        // 看牌后低轮 A/K 高牌偶发轻度诈唬（15%–20%）
        if (hi >= 13 && r <= 2 && unitBet <= 200 && rng.nextFloat() < 0.18f) {
            return if (rng.nextFloat() < 0.35f) {
                ZjhAiDecision(ZjhAiAction.RAISE, "A/K 高牌轻度诈唬加注")
            } else {
                ZjhAiDecision(ZjhAiAction.CALL, "A/K 高牌诈唬跟注")
            }
        }

        // 连续平滑的弃牌倾向：随轮次、单注与底池赔率变化，而非第 3 轮固定 45%
        val foldBase = when {
            r <= 2 -> 0.30f
            r == 3 -> 0.42f
            r == 4 -> 0.55f
            r == 5 -> 0.68f
            r == 6 -> 0.78f
            else -> 0.88f
        }
        val hiAdj = when {
            hi >= 13 -> -0.22f
            hi == 12 -> -0.10f
            hi <= 6 -> 0.07f
            else -> 0f
        }
        val betAdj = when {
            unitBet >= 400 -> 0.16f
            unitBet >= 200 -> 0.08f
            else -> -0.06f
        }
        val oddsAdj = when {
            potOdds < 0.18f -> -0.10f
            potOdds > 0.35f -> 0.08f
            else -> 0f
        }
        val specialAdj = if (special235) -0.04f else 0f
        val foldProb = (foldBase + hiAdj + betAdj + oddsAdj + specialAdj).coerceIn(0.04f, 0.96f)
        if (rng.nextFloat() < foldProb) {
            return ZjhAiDecision(ZjhAiAction.FOLD, "弱散牌止损")
        }
        if (r >= 3 && hi >= 13 && canCompare && rng.nextFloat() < 0.10f) {
            return ZjhAiDecision(ZjhAiAction.COMPARE, "高牌 1v1 试探")
        }
        return ZjhAiDecision(ZjhAiAction.CALL, "散牌跟注")
    }
}
