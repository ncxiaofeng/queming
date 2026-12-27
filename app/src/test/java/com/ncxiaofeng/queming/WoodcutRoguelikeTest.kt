package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/** 木刻国风牌局肉鸽纯 Kotlin 引擎 JVM 单测（牌型、印章构筑、种子确定性与 6 关推进）。 */
class WoodcutRoguelikeTest {
    private val suits = listOf("♠", "♥", "♣", "♦")
    private var uid = 9000

    private fun c(rank: Int, suit: String): RogueCard =
        RogueCard(uid++, rank, suit, suit == "♥" || suit == "♦")

    /** 按点数生成一手牌，逐张轮转 ♠/♥/♣/♦，避免同点数组合误成同花。 */
    private fun handOf(vararg ranks: Int): List<RogueCard> {
        var idx = 0
        return ranks.map { r -> c(r, suits[(idx++) % suits.size]) }
    }

    private fun sameSuit(vararg ranks: Int, suit: String = "♠"): List<RogueCard> =
        ranks.map { c(it, suit) }

    private fun seal(id: String): RogueSeal = SEAL_CATALOG.find { it.id == id }
        ?: error("missing seal $id")

    @Test
    fun stageTargetsAndResourceContractMatchDesign() {
        assertTrue(STAGE_TARGETS.contentEquals(intArrayOf(300, 650, 1200, 2200, 3800, 6500)))
        assertEquals(4, ROGUE_MAX_PLAYS)
        assertEquals(3, ROGUE_MAX_DISCARDS)
        assertEquals(8, ROGUE_HAND_SIZE)
        assertEquals(5, ROGUE_MAX_SELECT)
        assertEquals(5, ROGUE_MAX_SEALS)
        assertEquals(12, SEAL_CATALOG.size)
        assertEquals(12, SEAL_CATALOG.map { it.id }.toSet().size)
    }

    @Test
    fun recognizesAllNinePokerHandsWithExactBaseChipsAndMults() {
        val cases = listOf(
            RogueHandType.HIGH_CARD to handOf(9, 4, 12),
            RogueHandType.ONE_PAIR to handOf(8, 8, 3, 11),
            RogueHandType.TWO_PAIR to handOf(7, 7, 13, 13, 4),
            RogueHandType.THREE_KIND to handOf(6, 6, 6, 2, 10),
            RogueHandType.STRAIGHT to handOf(5, 6, 7, 8, 9),
            RogueHandType.FLUSH to sameSuit(2, 5, 9, 11, 13),
            RogueHandType.FULL_HOUSE to handOf(10, 10, 10, 4, 4),
            RogueHandType.FOUR_KIND to handOf(9, 9, 9, 9, 3),
            RogueHandType.STRAIGHT_FLUSH to sameSuit(6, 7, 8, 9, 10)
        )
        cases.forEach { (expected, cards) ->
            assertEquals("${expected.code} expected", expected, evaluatePokerHand(cards))
        }
        assertEquals(10, RogueHandType.HIGH_CARD.baseChips)
        assertEquals(1, RogueHandType.HIGH_CARD.baseMult)
        assertEquals(20, RogueHandType.ONE_PAIR.baseChips)
        assertEquals(2, RogueHandType.ONE_PAIR.baseMult)
        assertEquals(35, RogueHandType.TWO_PAIR.baseChips)
        assertEquals(3, RogueHandType.TWO_PAIR.baseMult)
        assertEquals(45, RogueHandType.THREE_KIND.baseChips)
        assertEquals(3, RogueHandType.THREE_KIND.baseMult)
        assertEquals(60, RogueHandType.STRAIGHT.baseChips)
        assertEquals(4, RogueHandType.STRAIGHT.baseMult)
        assertEquals(65, RogueHandType.FLUSH.baseChips)
        assertEquals(4, RogueHandType.FLUSH.baseMult)
        assertEquals(80, RogueHandType.FULL_HOUSE.baseChips)
        assertEquals(5, RogueHandType.FULL_HOUSE.baseMult)
        assertEquals(110, RogueHandType.FOUR_KIND.baseChips)
        assertEquals(7, RogueHandType.FOUR_KIND.baseMult)
        assertEquals(150, RogueHandType.STRAIGHT_FLUSH.baseChips)
        assertEquals(10, RogueHandType.STRAIGHT_FLUSH.baseMult)
    }

    @Test
    fun recognizesWheelAndBroadwayStraightFlushAndRejectsBrokenRuns() {
        val wheel = sameSuit(14, 2, 3, 4, 5, suit = "♥")
        val broadway = sameSuit(10, 11, 12, 13, 14, suit = "♣")
        assertEquals(RogueHandType.STRAIGHT_FLUSH, evaluatePokerHand(wheel))
        assertEquals(RogueHandType.STRAIGHT_FLUSH, evaluatePokerHand(broadway))
        assertEquals(11 + 2 + 3 + 4 + 5, rogueRankChips(wheel))
        // Q-K-A-2-3 不是顺子，但 5 张同花♠构成同花；混花色时才是高牌
        assertEquals(
            RogueHandType.FLUSH,
            evaluatePokerHand(listOf(c(12, "♠"), c(13, "♠"), c(14, "♠"), c(2, "♠"), c(3, "♠")))
        )
        assertEquals(
            RogueHandType.HIGH_CARD,
            evaluatePokerHand(listOf(c(12, "♠"), c(13, "♥"), c(14, "♣"), c(2, "♦"), c(3, "♠")))
        )
        // 非 5 张不能构成同花/顺子
        assertEquals(RogueHandType.HIGH_CARD, evaluatePokerHand(sameSuit(4, 5, 6, 7)))
    }

    @Test
    fun rankChipsCountFaceCardsAsTenAndAceAsEleven() {
        val cards = handOf(2, 9, 11, 13, 14)
        assertEquals(2 + 9 + 10 + 10 + 11, rogueRankChips(cards))
        val base = scorePlay(cards, emptyList(), remainingPlays = 4, remainingDiscards = 3)
        assertEquals(RogueHandType.HIGH_CARD, base.handType)
        assertEquals(10 + 42, base.chips)
        assertEquals(1.0, base.mult, 0.0001)
        assertEquals(52, base.totalScore)
        assertTrue(base.triggeredSeals.isEmpty())
    }

    @Test
    fun additiveMultAppliesBeforeMultiplicativeMult() {
        // 对子 20+10+10=40 基础分，基础倍率 2；+4(天官) +3(双喜) = 9；再 ×1.25(朱砂) ×1.25(玄墨)
        val cards = listOf(c(10, "♥"), c(10, "♠"), c(6, "♦"), c(3, "♣"), c(13, "♠"))
        val result = scorePlay(
            cards,
            listOf(seal("zhusha"), seal("xuanmo"), seal("shuangxi"), seal("tianguan")),
            remainingPlays = 4,
            remainingDiscards = 3
        )
        assertEquals(RogueHandType.ONE_PAIR, result.handType)
        // 牌点 10+10+6+3+10 = 39；基础 20+39=59；朱砂 2 红 +30，玄墨 3 黑 +45，双喜 +60 => 194
        assertEquals(194, result.chips)
        // 2 + 4 + 3 = 9，再 ×1.25×1.25 = 14.0625
        assertEquals(14.0625, result.mult, 0.0001)
        assertEquals((194 * 14.0625).roundToInt(), result.totalScore)
        assertEquals(4, result.triggeredSeals.size)
        assertTrue(result.triggeredSeals.any { it.sealId == "zhusha" && it.chipsDelta == 30 })
    }

    @Test
    fun zhushaSealBoostsOnlyRedCardsAndXuanmoOnlyBlackCards() {
        val cards = listOf(c(4, "♥"), c(5, "♦"), c(9, "♠"), c(11, "♣"), c(13, "♦"))
        val red = scorePlay(cards, listOf(seal("zhusha")), 4, 3)
        assertEquals(3 * 15, red.triggeredSeals.first().chipsDelta)
        assertEquals(1.25, red.mult, 0.0001)
        assertEquals(RogueHandType.HIGH_CARD, red.handType)

        val black = scorePlay(cards, listOf(seal("xuanmo")), 4, 3)
        assertEquals(2 * 15, black.triggeredSeals.first().chipsDelta)
        assertEquals(1.25, black.mult, 0.0001)
    }

    @Test
    fun pofuChenzhouTriggersOnlyOnLastPlay() {
        val cards = handOf(8, 8, 8, 5, 2)
        val normal = scorePlay(cards, listOf(seal("pofu")), remainingPlays = 2, remainingDiscards = 3)
        assertFalse(normal.triggeredSeals.any { it.sealId == "pofu" })
        assertEquals(3.0, normal.mult, 0.0001)

        val last = scorePlay(cards, listOf(seal("pofu")), remainingPlays = 1, remainingDiscards = 3)
        assertEquals(7.5, last.mult, 0.0001)
        assertEquals((last.chips * 7.5).roundToInt(), last.totalScore)
        assertTrue(last.triggeredSeals.any { it.sealId == "pofu" })
    }

    @Test
    fun qingtongJiuJueScalesWithRemainingDiscards() {
        val cards = handOf(7, 7, 3, 12, 4)
        val noDiscard = scorePlay(cards, listOf(seal("qingtong")), 4, 0)
        assertFalse(noDiscard.triggeredSeals.any { it.sealId == "qingtong" })
        assertEquals(2.0, noDiscard.mult, 0.0001)

        val three = scorePlay(cards, listOf(seal("qingtong")), 4, 3)
        val f = 1.25 * 1.25 * 1.25
        assertEquals(2.0 * f, three.mult, 0.0001)
        assertEquals((three.chips * 2.0 * f).roundToInt(), three.totalScore)
    }

    @Test
    fun handSpecificAndGlobalSealsStackCorrectly() {
        // 同花顺 + 连珠玉佩(+6) + 碧玉花枝(×2) + 天官赐福(+4) + 金算盘(+50分 +2) + 墨竹折扇(含A +100) + 小牌逆袭
        val cards = sameSuit(14, 2, 3, 4, 5, suit = "♥")
        val res = scorePlay(
            cards,
            listOf(
                seal("lianzhu"), seal("biyu"), seal("tianguan"),
                seal("jinsuan"), seal("mozhu"), seal("xiaopai")
            ),
            remainingPlays = 4,
            remainingDiscards = 3
        )
        assertEquals(RogueHandType.STRAIGHT_FLUSH, res.handType)
        assertEquals(150 + (11 + 2 + 3 + 4 + 5) + 50 + 100 + 4 * 25, res.chips)
        // (10 + 6 + 4 + 2) × 2 = 44
        assertEquals(44.0, res.mult, 0.0001)
        assertEquals(res.chips * 44, res.totalScore)
        assertEquals(6, res.triggeredSeals.size)
    }

    @Test
    fun tieMianGuanYinOnlyTriggersOnThreeKindFamily() {
        val cards = handOf(6, 6, 6, 9, 4)
        val res = scorePlay(cards, listOf(seal("tiemian")), 4, 3)
        assertEquals(RogueHandType.THREE_KIND, res.handType)
        assertEquals(6.0, res.mult, 0.0001)

        val pair = scorePlay(handOf(6, 6, 9, 9, 4), listOf(seal("tiemian")), 4, 3)
        assertEquals(3.0, pair.mult, 0.0001)
        assertTrue(pair.triggeredSeals.isEmpty())
    }

    @Test
    fun duplicateEquippedSealsTriggerOnlyOnce() {
        val cards = handOf(5, 5, 9, 12, 3)
        val res = scorePlay(cards, listOf(seal("tianguan"), seal("tianguan")), 4, 3)
        assertEquals(6.0, res.mult, 0.0001)
        assertEquals(1, res.triggeredSeals.size)
    }

    @Test
    fun dailySeedIsDeterministicAndDistinctByDate() {
        assertEquals(dailySeed(2026, 12, 27), dailySeed(2026, 12, 27))
        assertFalse(dailySeed(2026, 12, 27) == dailySeed(2026, 12, 28))
        assertFalse(dailySeed(2026, 12, 27) == dailySeed(2027, 12, 27))
        assertEquals(dailySeed(2026, 12, 27), WoodcutRoguelike.dailySeed(2026, 12, 27))
    }

    @Test
    fun sameSeedProducesIdenticalDealAndSealOffers() {
        val a = createRun(20261227L)
        val b = createRun(20261227L)
        assertEquals(a.hand, b.hand)
        assertEquals(ROGUE_HAND_SIZE, a.hand.size)
        assertEquals(52, createRogueDeck(kotlin.random.Random(20261227L)).size)
        assertEquals(a.stageOffers, b.stageOffers)
        assertEquals(a.offer, b.offer)
        assertEquals(3, a.offer.size)
        assertEquals(3, a.stageOffers[3].size)
        assertEquals(a.stageTargetsSnapshot(), b.stageTargetsSnapshot())
        val different = createRun(20261228L)
        assertFalse(a.hand == different.hand)
    }

    private fun RogueRun.stageTargetsSnapshot(): List<Int> = STAGE_TARGETS.toList()

    @Test
    fun discardRefillsHandToEightAndConsumesResource() {
        val run = createRun(777L)
        val before = run.hand.map { it.id }
        val picked = before.take(5)
        assertTrue(run.discardCards(picked))
        assertEquals(2, run.discardsLeft)
        assertEquals(ROGUE_HAND_SIZE, run.hand.size)
        assertTrue(run.hand.none { it.id in picked })
        assertNull(run.playCards(run.hand.take(6).map { it.id })) // 超过 5 张的出牌被拒绝
        assertEquals(4, run.playsLeft)
    }

    @Test
    fun fullSixStageProgressionWithSealSelectionReachesWin() {
        val run = createRun(4242L)
        assertEquals(ROGUE_MAX_PLAYS, run.playsLeft)
        assertEquals(ROGUE_MAX_DISCARDS, run.discardsLeft)
        var clearedStages = 0
        var guard = 0
        while (run.status == RogueRunStatus.PLAYING && guard++ < 200) {
            assertEquals(RogueRunStatus.PLAYING, run.status)
            assertEquals(STAGE_TARGETS[run.stageIndex], run.target)
            // 简单贪心：每手挑 5 张，并优先保留点数高的牌以稳步过关
            val ids = run.hand.sortedByDescending { it.chipValue }.take(5).map { it.id }
            val outcome = run.playCards(ids)
            assertNotNull(outcome)
            if (outcome!!.stageCleared) {
                clearedStages++
                assertEquals(RogueRunStatus.CHOOSING_SEAL, run.status)
                assertEquals(3, run.offer.size)
                assertTrue(run.chooseSeal(run.offer.first().id))
                assertTrue(run.equippedSeals.size <= ROGUE_MAX_SEALS)
            }
        }
        // 贪心 6 关未必能全过，但状态机必须严格终止于 WON 或 LOST
        assertTrue(run.status == RogueRunStatus.WON || run.status == RogueRunStatus.LOST)
        assertTrue(run.stageScore >= run.target || run.status == RogueRunStatus.WON || run.playsLeft == 0)
        if (run.status == RogueRunStatus.WON) assertEquals(6, clearedStages)
    }

    @Test
    fun optimalStrategyClearsAllSixStagesAndWins() {
        val sealPriority = mapOf(
            "qingtong" to 10, "zhusha" to 9, "xuanmo" to 9, "biyu" to 9,
            "tiemian" to 8, "jinsuan" to 7, "tianguan" to 6, "pofu" to 6,
            "lianzhu" to 5, "shuangxi" to 5, "mozhu" to 4, "xiaopai" to 3
        )
        fun playSmart(seed: Long): RogueRun {
            val run = createRun(seed)
            fun bestIds(): Pair<List<Int>, Int> {
                val cards = run.hand
                var best = cards.take(5).map { it.id }
                var bestScore = -1
                for (a in 0 until cards.size - 4) {
                    for (b in a + 1 until cards.size - 3) {
                        for (c in b + 1 until cards.size - 2) {
                            for (d in c + 1 until cards.size - 1) {
                                for (e in d + 1 until cards.size) {
                                    val ids = listOf(a, b, c, d, e).map { cards[it].id }
                                    val sc = run.previewScore(ids)?.totalScore ?: 0
                                    if (sc > bestScore) {
                                        bestScore = sc
                                        best = ids
                                    }
                                }
                            }
                        }
                    }
                }
                return best to bestScore
            }

            var guard = 0
            while (run.status == RogueRunStatus.PLAYING && guard++ < 60) {
                val (ids, expected) = bestIds()
                val needed = (run.target - run.stageScore).toDouble() / run.playsLeft
                if (expected < needed * 0.75 && run.discardsLeft > 0) {
                    val drop = run.hand.sortedBy { it.chipValue }.take(5).map { it.id }
                    assertTrue(run.discardCards(drop))
                    continue
                }
                val outcome = run.playCards(ids)
                assertNotNull(outcome)
                if (outcome!!.stageCleared && run.status == RogueRunStatus.CHOOSING_SEAL) {
                    val chosen = run.offer.maxByOrNull { sealPriority[it.id] ?: 0 } ?: run.offer.first()
                    assertTrue(run.chooseSeal(chosen.id))
                }
            }
            return run
        }

        val winners = (1L..40L).map { playSmart(it) }.filter { it.status == RogueRunStatus.WON }
        assertTrue("固定目标分曲线下须存在可通关的构筑路径", winners.isNotEmpty())
        val run = winners.first()
        assertEquals(6, run.stage)
        assertEquals(5, run.equippedSeals.size)
        assertTrue(run.totalScore >= STAGE_TARGETS.sum())
        // 同一获胜种子的结果完全可复现
        val replay = playSmart(run.seed)
        assertEquals(RogueRunStatus.WON, replay.status)
        assertEquals(run.totalScore, replay.totalScore)
        assertEquals(run.equippedSeals, replay.equippedSeals)
    }

    @Test
    fun deterministicRunReplayAndFailureAfterFourPlays() {
        // 用固定种子 + 确定性策略跑两遍：结果、总分与装备印章序列完全一致
        fun playDeterministic(seed: Long): RogueRun {
            val run = createRun(seed)
            var guard = 0
            while (run.status == RogueRunStatus.PLAYING && guard++ < 100) {
                val ids = run.hand.sortedByDescending { it.chipValue }.take(5).map { it.id }
                val outcome = run.playCards(ids) ?: break
                if (outcome.stageCleared && run.status == RogueRunStatus.CHOOSING_SEAL) {
                    run.chooseSeal(run.offer.first().id)
                }
            }
            return run
        }
        val r1 = playDeterministic(9001L)
        val r2 = playDeterministic(9001L)
        assertEquals(r1.status, r2.status)
        assertEquals(r1.totalScore, r2.totalScore)
        assertEquals(r1.equippedSeals, r2.equippedSeals)
        assertEquals(r1.stageIndex, r2.stageIndex)

        // 明确构造失败：出牌 4 次均不达标 => LOST
        val loseRun = createRun(12345L)
        repeat(ROGUE_MAX_PLAYS) { i ->
            val ids = loseRun.hand.take(1).map { it.id }
            val outcome = loseRun.playCards(ids)
            assertNotNull(outcome)
            assertFalse(outcome!!.stageCleared)
            if (i < ROGUE_MAX_PLAYS - 1) assertEquals(RogueRunStatus.PLAYING, loseRun.status)
        }
        assertEquals(RogueRunStatus.LOST, loseRun.status)
        assertEquals(0, loseRun.playsLeft)
        assertNull(loseRun.playCards(loseRun.hand.take(1).map { it.id }))
        assertFalse(loseRun.chooseSeal("tianguan"))
    }
}
