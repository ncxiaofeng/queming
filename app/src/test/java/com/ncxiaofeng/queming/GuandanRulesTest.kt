package com.ncxiaofeng.queming

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 经典掼蛋纯 Kotlin 规则引擎与 2v2 配合 AI 的 JVM 单测。 */
class GuandanRulesTest {
    private val suits = listOf("♠", "♥", "♣", "♦")
    private var uid = 5000

    private fun c(rank: Int, suit: String): PlayingCard =
        PlayingCard(uid++, rank, suit, suit == "♥" || suit == "♦" || rank == 17)

    /** 按点数生成一手牌；同点数循环 4 花色两轮（两副牌最多 8 张）。 */
    private fun handOf(vararg ranks: Int): List<PlayingCard> {
        val used = mutableMapOf<Int, Int>()
        return ranks.map { r ->
            val idx = used.getOrDefault(r, 0)
            used[r] = idx + 1
            c(r, suits[idx % suits.size])
        }
    }

    private fun sameSuit(vararg ranks: Int, suit: String = "♠"): List<PlayingCard> =
        ranks.map { c(it, suit) }

    private fun wilds(count: Int, levelRank: Int): List<PlayingCard> =
        (1..count).map { c(levelRank, "♥") }

    /** 生成同点数的非逢人配牌；级牌跳过红桃，保证最多 6 张自然牌。 */
    private fun naturals(rank: Int, count: Int, levelRank: Int): List<PlayingCard> {
        val pool = if (rank == levelRank) listOf("♠", "♣", "♦") else suits
        return (0 until count).map { i -> c(rank, pool[i % pool.size]) }
    }

    @Test
    fun doubleDeckHas108UniqueCardsAnd27PerPlayer() {
        val deck = GuandanRules.createDoubleDeck()
        assertEquals(108, deck.size)
        assertEquals((1..108).toList(), deck.map { it.id })
        assertEquals(27, deck.size / 4)
        for (r in 3..15) {
            for (s in suits) {
                assertEquals(2, deck.count { it.rank == r && it.suit == s })
            }
        }
        assertEquals(2, deck.count { it.rank == 16 })
        assertEquals(2, deck.count { it.rank == 17 })
        assertEquals(13, GuandanRules.LEVEL_SEQUENCE.size)
        assertEquals(15, GuandanRules.LEVEL_SEQUENCE.first())
        assertEquals(14, GuandanRules.LEVEL_SEQUENCE.last())
    }

    @Test
    fun onlyHeartLevelRankIsWildAndJokersCanNeverBeWild() {
        assertTrue(GuandanRules.isWild(c(5, "♥"), 5))
        assertFalse(GuandanRules.isWild(c(5, "♠"), 5))
        assertFalse(GuandanRules.isWild(c(5, "♦"), 5))
        assertFalse(GuandanRules.isWild(c(5, "♣"), 5))
        assertFalse(GuandanRules.isWild(c(6, "♥"), 5))
        assertTrue(GuandanRules.isWild(c(15, "♥"), 15))
        assertFalse(GuandanRules.isWild(c(15, "♠"), 15))
        assertFalse(GuandanRules.isWild(c(16, "♥"), 15))
        assertFalse(GuandanRules.isWild(c(17, "♥"), 15))
        assertFalse(GuandanRules.isWild(PlayingCard(9001, 16, "🃏", false), 16))
        assertFalse(GuandanRules.isWild(PlayingCard(9002, 17, "👑", true), 17))
        // 逢人配不可与大小王组成对子或顺子
        assertNull(GuandanRules.analyzeCombo(listOf(wilds(1, 5).first(), c(17, "👑")), 5))
        assertNull(GuandanRules.analyzeCombo(listOf(c(4, "♠"), c(5, "♠"), c(6, "♠"), c(7, "♠"), c(16, "🃏")), 5))
    }

    @Test
    fun effectiveRankFollowsDynamicLevelOrder() {
        // 打 2：2 为级牌，大于 A，仅次于小王大王
        assertEquals(15, GuandanRules.effectiveRank(15, 15))
        assertEquals(14, GuandanRules.effectiveRank(14, 15))
        assertTrue(GuandanRules.effectiveRank(15, 15) > GuandanRules.effectiveRank(14, 15))
        assertTrue(GuandanRules.effectiveRank(16, 15) > GuandanRules.effectiveRank(15, 15))
        assertTrue(GuandanRules.effectiveRank(17, 15) > GuandanRules.effectiveRank(16, 15))
        // 打 5：5 大于 A，2 为最小
        assertEquals(15, GuandanRules.effectiveRank(5, 5))
        assertEquals(2, GuandanRules.effectiveRank(15, 5))
        assertTrue(GuandanRules.effectiveRank(5, 5) > GuandanRules.effectiveRank(14, 5))
        assertTrue(GuandanRules.effectiveRank(14, 5) > GuandanRules.effectiveRank(13, 5))
        assertTrue(GuandanRules.effectiveRank(13, 5) > GuandanRules.effectiveRank(3, 5))
        assertTrue(GuandanRules.effectiveRank(3, 5) > GuandanRules.effectiveRank(15, 5))
        // 打 A：A 为级牌
        assertTrue(GuandanRules.effectiveRank(14, 14) > GuandanRules.effectiveRank(13, 14))
    }

    @Test
    fun singlesPairsAndTriplesCompareByEffectiveRank() {
        val levelTwoAce = GuandanRules.analyzeCombo(handOf(14), 15)!!
        val levelTwoTwo = GuandanRules.analyzeCombo(handOf(15), 15)!!
        val smallJoker = GuandanRules.analyzeCombo(listOf(c(16, "🃏")), 15)!!
        val pairA = GuandanRules.analyzeCombo(handOf(14, 14), 15)!!
        val pairTwo = GuandanRules.analyzeCombo(handOf(15, 15), 15)!!
        val tripleK = GuandanRules.analyzeCombo(handOf(13, 13, 13), 15)!!
        val tripleTwo = GuandanRules.analyzeCombo(handOf(15, 15, 15), 15)!!
        assertTrue(GuandanRules.canBeat(levelTwoTwo, levelTwoAce))
        assertTrue(GuandanRules.canBeat(smallJoker, levelTwoTwo))
        assertFalse(GuandanRules.canBeat(levelTwoAce, levelTwoTwo))
        assertTrue(GuandanRules.canBeat(pairTwo, pairA))
        assertTrue(GuandanRules.canBeat(tripleTwo, tripleK))
        assertFalse(GuandanRules.canBeat(tripleK, tripleTwo))
        assertFalse(GuandanRules.canBeat(pairTwo, tripleK))
    }

    @Test
    fun fullBombLadderFourJokersBeatsSixBombBeatsStraightFlushBeatsFiveBombBeatsFourBombBeatsRegular() {
        val level = 5
        val fourJokers = GuandanRules.analyzeCombo(
            listOf(c(16, "🃏"), c(16, "🃏"), c(17, "👑"), c(17, "👑")), level
        )!!
        val sixBomb = GuandanRules.analyzeCombo(handOf(9, 9, 9, 9, 9, 9), level)!!
        val straightFlush = GuandanRules.analyzeCombo(sameSuit(10, 11, 12, 13, 14), level)!!
        val fiveBomb = GuandanRules.analyzeCombo(handOf(4, 4, 4, 4, 4), level)!!
        val fourBomb = GuandanRules.analyzeCombo(handOf(3, 3, 3, 3), level)!!
        val regular = GuandanRules.analyzeCombo(handOf(14, 14, 14, 15, 15, 15), level)!!

        assertEquals(GuandanComboType.FOUR_JOKERS, fourJokers.type)
        assertEquals(GuandanComboType.BOMB, sixBomb.type)
        assertEquals(6, sixBomb.length)
        assertEquals(GuandanComboType.STRAIGHT_FLUSH, straightFlush.type)
        assertEquals(GuandanComboType.BOMB, fiveBomb.type)
        assertEquals(5, fiveBomb.length)
        assertEquals(GuandanComboType.BOMB, fourBomb.type)
        assertEquals(GuandanComboType.PLATE, regular.type)

        val ladder = listOf(fourJokers, sixBomb, straightFlush, fiveBomb, fourBomb, regular)
        for (i in ladder.indices) {
            for (j in (i + 1) until ladder.size) {
                assertTrue("${ladder[i].type} 应压过 ${ladder[j].type}", GuandanRules.canBeat(ladder[i], ladder[j]))
                assertFalse("${ladder[j].type} 不应压过 ${ladder[i].type}", GuandanRules.canBeat(ladder[j], ladder[i]))
            }
        }
    }

    @Test
    fun bombsCompareByLengthThenEffectiveRankAndFourJokersBeatTenBomb() {
        val level = 15 // 打 2
        val bomb4 = GuandanRules.analyzeCombo(handOf(8, 8, 8, 8), level)!!
        val bomb5 = GuandanRules.analyzeCombo(handOf(8, 8, 8, 8, 8), level)!!
        val bomb6 = GuandanRules.analyzeCombo(handOf(8, 8, 8, 8, 8, 8), level)!!
        val bomb7 = GuandanRules.analyzeCombo(handOf(8, 8, 8, 8, 8, 8, 8), level)!!
        val bomb8 = GuandanRules.analyzeCombo(handOf(8, 8, 8, 8, 8, 8, 8, 8), level)!!
        val bomb9 = GuandanRules.analyzeCombo(naturals(8, 8, level) + wilds(1, level), level)!!
        val bomb10 = GuandanRules.analyzeCombo(naturals(8, 8, level) + wilds(2, level), level)!!
        val fourJokers = GuandanRules.analyzeCombo(
            listOf(c(16, "🃏"), c(16, "🃏"), c(17, "👑"), c(17, "👑")), level
        )!!
        val bombs = listOf(bomb4, bomb5, bomb6, bomb7, bomb8, bomb9, bomb10, fourJokers)
        for (i in bombs.indices) {
            for (j in (i + 1) until bombs.size) {
                assertTrue("第 ${j + 1} 级火力应压过第 ${i + 1} 级", GuandanRules.canBeat(bombs[j], bombs[i]))
                assertFalse(GuandanRules.canBeat(bombs[i], bombs[j]))
            }
        }
        // 同张数比有效点数：打 2 时的 2 炸大于 A 炸
        val aceBomb = GuandanRules.analyzeCombo(naturals(14, 4, level), level)!!
        val twoBomb = GuandanRules.analyzeCombo(naturals(15, 4, level), level)!!
        assertTrue(GuandanRules.canBeat(twoBomb, aceBomb))
        assertFalse(GuandanRules.canBeat(aceBomb, twoBomb))
    }

    @Test
    fun wildCompletesStraightFlushAndPrefersHighestInterpretation() {
        val level = 15 // 打 2，逢人配为 ♥2
        val sf = GuandanRules.analyzeCombo(
            sameSuit(10, 11, 12, 13) + wilds(1, level), level
        )!!
        assertEquals(GuandanComboType.STRAIGHT_FLUSH, sf.type)
        assertEquals(14, sf.rank)

        val sfTwoWilds = GuandanRules.analyzeCombo(
            sameSuit(11, 12, 13) + wilds(2, level), level
        )!!
        assertEquals(GuandanComboType.STRAIGHT_FLUSH, sfTwoWilds.type)
        assertEquals(14, sfTwoWilds.rank)

        // 同时可解释为同花顺与顺子时必须优先同花顺
        val ambiguous = GuandanRules.analyzeCombo(
            sameSuit(10, 11, 12, 13) + wilds(1, level), level
        )!!
        assertEquals(GuandanComboType.STRAIGHT_FLUSH, ambiguous.type)

        // A-2-3-4-5 同花顺使用自然序最小窗口
        val lowSf = GuandanRules.analyzeCombo(sameSuit(14, 15, 3, 4, 5), 5)!!
        assertEquals(GuandanComboType.STRAIGHT_FLUSH, lowSf.type)
        assertEquals(5, lowSf.rank)
        assertTrue(GuandanRules.canBeat(sf, lowSf))
    }

    @Test
    fun wildCompletesFiveAndSixBombsAndBeatsStraightFlush() {
        val level = 15 // 打 2
        val fiveBomb = GuandanRules.analyzeCombo(handOf(9, 9, 9, 9) + wilds(1, level), level)!!
        val sixBomb = GuandanRules.analyzeCombo(handOf(9, 9, 9, 9) + wilds(2, level), level)!!
        val sf = GuandanRules.analyzeCombo(sameSuit(10, 11, 12, 13, 14), level)!!
        assertEquals(GuandanComboType.BOMB, fiveBomb.type)
        assertEquals(5, fiveBomb.length)
        assertEquals(GuandanComboType.BOMB, sixBomb.type)
        assertEquals(6, sixBomb.length)
        assertFalse(GuandanRules.canBeat(fiveBomb, sf))
        assertTrue(GuandanRules.canBeat(sf, fiveBomb))
        assertTrue(GuandanRules.canBeat(sixBomb, sf))
        assertTrue(GuandanRules.canBeat(sixBomb, fiveBomb))
        assertFalse(GuandanRules.canBeat(sf, sixBomb))
    }

    @Test
    fun naturalA2345StraightAndTubePlateAreValid() {
        val level = 5 // 避免 A 与 2 成为逢人配
        val a2345Mixed = GuandanRules.analyzeCombo(
            listOf(c(14, "♠"), c(15, "♥"), c(3, "♣"), c(4, "♦"), c(5, "♠")), level
        )!!
        assertEquals(GuandanComboType.STRAIGHT, a2345Mixed.type)
        assertEquals(5, a2345Mixed.rank)
        val maxStraight = GuandanRules.analyzeCombo(
            listOf(c(10, "♠"), c(11, "♥"), c(12, "♣"), c(13, "♦"), c(14, "♠")), level
        )!!
        assertEquals(GuandanComboType.STRAIGHT, maxStraight.type)
        assertEquals(14, maxStraight.rank)
        assertTrue(GuandanRules.canBeat(maxStraight, a2345Mixed))

        val tube = GuandanRules.analyzeCombo(handOf(14, 14, 15, 15, 3, 3), level)!!
        assertEquals(GuandanComboType.TUBE, tube.type)
        assertEquals(3, tube.rank)

        val plate = GuandanRules.analyzeCombo(handOf(14, 14, 14, 15, 15, 15), level)!!
        assertEquals(GuandanComboType.PLATE, plate.type)
        assertEquals(2, plate.rank)
        assertFalse(GuandanRules.canBeat(plate, tube))
        assertFalse(GuandanRules.canBeat(tube, plate))
    }

    @Test
    fun tripleWithPairRequiresExactPairAndSupportsWild() {
        val level = 5
        val tp = GuandanRules.analyzeCombo(handOf(7, 7, 7, 4, 4), level)!!
        assertEquals(GuandanComboType.TRIPLE_WITH_PAIR, tp.type)
        assertEquals(7, tp.rank)
        val tpWild = GuandanRules.analyzeCombo(handOf(7, 7) + wilds(1, 5) + handOf(4, 4), level)!!
        assertEquals(GuandanComboType.TRIPLE_WITH_PAIR, tpWild.type)
        assertEquals(7, tpWild.rank)
        assertNull(GuandanRules.analyzeCombo(handOf(7, 7, 7, 4, 6), level))
        assertFalse(GuandanRules.canBeat(GuandanRules.analyzeCombo(handOf(6, 6, 6, 4, 4), level)!!, tp))
        assertTrue(GuandanRules.canBeat(GuandanRules.analyzeCombo(handOf(8, 8, 8, 4, 4), level)!!, tp))
    }

    @Test
    fun invalidCombosReturnNull() {
        val level = 5
        assertNull(GuandanRules.analyzeCombo(emptyList(), level))
        assertNull(GuandanRules.analyzeCombo(handOf(3, 4, 5, 6), level))
        assertNull(GuandanRules.analyzeCombo(handOf(3, 3, 5, 5, 7, 7), level))
        assertNull(GuandanRules.analyzeCombo(handOf(3, 3, 3, 5, 5, 5, 7), level))
        assertNull(GuandanRules.analyzeCombo(handOf(16, 16, 16), level))
        assertNull(GuandanRules.analyzeCombo(handOf(9, 10, 11, 12), level))
    }

    @Test
    fun teammateMappingIsSeatPlusTwo() {
        assertEquals(2, GuandanRules.teammateOf(0))
        assertEquals(3, GuandanRules.teammateOf(1))
        assertEquals(0, GuandanRules.teammateOf(2))
        assertEquals(1, GuandanRules.teammateOf(3))
    }

    @Test
    fun doubleDownGrantsThreeLevelsAndGeneratesTwoTributes() {
        val order = listOf(0, 2, 1, 3)
        val levels = intArrayOf(15, 15, 15, 15)
        val outcome = GuandanRules.calcRoundOutcome(order, levels)
        assertEquals(0, outcome.winningTeam)
        assertEquals(3, outcome.levelGain)
        assertEquals(GuandanRoundPattern.DOUBLE_DOWN, outcome.pattern)
        assertArrayEquals(intArrayOf(5, 15, 5, 15), outcome.updatedLevels)
        assertEquals(listOf(1 to 0, 3 to 2), outcome.tributeRequests.map { it.fromSeat to it.toSeat })

        val loser1 = listOf(c(15, "♥"), c(14, "♠"), c(13, "♦")) // ♥2 为逢人配
        val loser3 = listOf(c(12, "♠"), c(11, "♣"), c(16, "🃏"))
        val withCards = GuandanRules.calcRoundOutcome(order, levels, listOf(loser1, loser3))
        assertFalse(withCards.resisted)
        assertEquals(2, withCards.tributes.size)
        assertEquals(14, withCards.tributes[0].card!!.rank) // 排除 ♥2 逢人配，选 A
        assertEquals(16, withCards.tributes[1].card!!.rank) // 小王
    }

    @Test
    fun singleDownGrantsTwoLevelsAndOnlyLastSeatTributes() {
        val outcome = GuandanRules.calcRoundOutcome(listOf(0, 1, 2, 3), intArrayOf(15, 15, 15, 15))
        assertEquals(GuandanRoundPattern.SINGLE_DOWN, outcome.pattern)
        assertEquals(0, outcome.winningTeam)
        assertEquals(2, outcome.levelGain)
        assertArrayEquals(intArrayOf(4, 15, 4, 15), outcome.updatedLevels)
        assertEquals(listOf(3 to 0), outcome.tributeRequests.map { it.fromSeat to it.toSeat })
    }

    @Test
    fun holdLevelGrantsOneLevelAndNoTribute() {
        val outcome = GuandanRules.calcRoundOutcome(listOf(0, 1, 3, 2), intArrayOf(15, 15, 15, 15))
        assertEquals(GuandanRoundPattern.HOLD_LEVEL, outcome.pattern)
        assertEquals(1, outcome.levelGain)
        assertArrayEquals(intArrayOf(3, 15, 3, 15), outcome.updatedLevels)
        assertTrue(outcome.tributeRequests.isEmpty())
    }

    @Test
    fun twoBigJokersTriggerTributeResistance() {
        val handA = listOf(c(17, "👑"), c(3, "♠"))
        val handB = listOf(c(17, "👑"), c(4, "♠"))
        assertTrue(GuandanRules.canResistTribute(listOf(handA, handB)))
        assertFalse(GuandanRules.canResistTribute(listOf(handA, listOf(c(16, "🃏")))))
        val outcome = GuandanRules.calcRoundOutcome(
            listOf(0, 2, 1, 3),
            intArrayOf(15, 15, 15, 15),
            listOf(handA, handB)
        )
        assertTrue(outcome.resisted)
        assertTrue(outcome.tributes.isEmpty())
        assertEquals(2, outcome.tributeRequests.size)
    }

    @Test
    fun selectTributeCardExcludesWildAndUsesEffectiveRank() {
        val hand = listOf(c(15, "♥"), c(14, "♠"), c(15, "♠"), c(13, "♦"))
        val picked = GuandanRules.selectTributeCard(hand, 15)
        assertEquals(15, picked.rank)
        assertEquals("♠", picked.suit)
        val withJoker = GuandanRules.selectTributeCard(hand + c(17, "👑"), 15)
        assertEquals(17, withJoker.rank)
        val levelFive = GuandanRules.selectTributeCard(listOf(c(5, "♥"), c(14, "♠"), c(15, "♣"), c(5, "♦")), 5)
        assertEquals(5, levelFive.rank)
        assertEquals("♦", levelFive.suit)
    }

    @Test
    fun levelProgressionCapsAtAceAndThreeSeatOrderAppendsFourth() {
        val outcome = GuandanRules.calcRoundOutcome(listOf(0, 2, 1), intArrayOf(14, 15, 14, 15))
        assertEquals(GuandanRoundPattern.DOUBLE_DOWN, outcome.pattern)
        assertArrayEquals(intArrayOf(14, 15, 14, 15), outcome.updatedLevels)
        val teamOutcome = GuandanRules.calcRoundOutcome(listOf(1, 3, 0), intArrayOf(15, 3))
        assertEquals(1, teamOutcome.winningTeam)
        assertArrayEquals(intArrayOf(15, 6), teamOutcome.updatedLevels)
    }

    @Test
    fun aiYieldsToTeammateWhoControlsTheTrick() {
        val hand = handOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14) // 无炸弹，牌较多
        val prev = GuandanRules.analyzeCombo(listOf(c(3, "♠")), 5)!!
        val move = GuandanAi.findBestMove(
            hand = hand,
            prev = prev,
            levelRank = 5,
            mySeat = 0,
            lastPlayer = 2, // 队友 0&2
            handSizes = intArrayOf(12, 12, 10, 12)
        )
        assertNull(move)
    }

    @Test
    fun aiInterceptsWithBombWhenOpponentHasFiveOrFewerCards() {
        val hand = handOf(8, 8, 8, 8) + handOf(3, 4, 5, 6, 7) + handOf(12)
        val prev = GuandanRules.analyzeCombo(listOf(c(14, "♠")), 5)!!
        val move = GuandanAi.findBestMove(
            hand = hand,
            prev = prev,
            levelRank = 5,
            mySeat = 0,
            lastPlayer = 1, // 对手
            handSizes = intArrayOf(10, 4, 12, 12)
        )
        assertNotNull(move)
        val combo = GuandanRules.analyzeCombo(move!!, 5)!!
        assertEquals(GuandanComboType.BOMB, combo.type)
        assertTrue(GuandanRules.canBeat(combo, prev))
    }

    @Test
    fun aiLeadPrefersMultiCardCombosAndPreservesBombs() {
        val straight = listOf(c(3, "♠"), c(4, "♥"), c(5, "♣"), c(6, "♦"), c(7, "♠"))
        val hand = handOf(9, 9, 9, 9) + straight + handOf(12, 15)
        val move = GuandanAi.findBestMove(
            hand = hand,
            prev = null,
            levelRank = 5,
            mySeat = 0,
            lastPlayer = -1,
            handSizes = intArrayOf(11, 11, 11, 11)
        )
        assertNotNull(move)
        val combo = GuandanRules.analyzeCombo(move!!, 5)!!
        assertFalse(combo.isPower)
        assertEquals(GuandanComboType.STRAIGHT, combo.type)
        assertEquals(5, move.size)
    }

    @Test
    fun aiLeadKeepsStraightFlushIntact() {
        val sf = sameSuit(10, 11, 12, 13, 14)
        val hand = sf + handOf(4, 8, 12)
        val move = GuandanAi.findBestMove(
            hand = hand,
            prev = null,
            levelRank = 5,
            mySeat = 0,
            lastPlayer = -1,
            handSizes = intArrayOf(8, 8, 8, 8)
        )
        assertNotNull(move)
        val combo = GuandanRules.analyzeCombo(move!!, 5)!!
        assertEquals(GuandanComboType.SINGLE, combo.type)
        assertTrue(sf.none { it.id in move.map { card -> card.id } })
    }

    @Test
    fun findSpecialHighlightsDetectsStraightFlushesAndBombsWithWilds() {
        val sf = sameSuit(10, 11, 12, 13, 14)
        val fourNines = handOf(9, 9, 9, 9)
        val level = 15 // 打 2，♥2 为逢人配
        val hand = sf + fourNines + wilds(1, level) + listOf(c(3, "♠"))
        val highlights = GuandanAi.findSpecialHighlights(hand, level)
        assertTrue(highlights.straightFlushes.any { it.map { card -> card.id } == sf.map { card -> card.id } })
        assertTrue(highlights.bombs.any { it.map { card -> card.id } == fourNines.map { card -> card.id } })
        assertTrue(highlights.bombs.any { GuandanRules.analyzeCombo(it, level)?.length == 5 })
        assertTrue(highlights.all.all { GuandanRules.analyzeCombo(it, level)?.isPower == true })
    }
}
