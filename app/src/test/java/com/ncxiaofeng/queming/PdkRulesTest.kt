package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 正宗 16 张跑得快规则引擎的纯 JVM 单测。 */
class PdkRulesTest {
    private val suits = listOf("♠", "♥", "♣", "♦")
    private var uid = 1000

    private fun card(rank: Int, suit: String): PlayingCard =
        PlayingCard(uid++, rank, suit, suit == "♥" || suit == "♦")

    /** 按点数生成一手牌，同点数依次取 ♠/♥/♣/♦。 */
    private fun handOf(vararg ranks: Int): List<PlayingCard> {
        val used = mutableMapOf<Int, Int>()
        return ranks.map { r ->
            val idx = used.getOrDefault(r, 0)
            used[r] = idx + 1
            card(r, suits[idx % suits.size])
        }
    }

    @Test
    fun deckHas48CardsWithOnlyOneSpadeTwoThreeAcesAndSpadeThree() {
        val deck = PdkRules.createDeck()
        assertEquals(48, deck.size)
        assertEquals(48, deck.map { it.id }.toSet().size)
        assertTrue(deck.all { it.rank in 3..15 })
        assertFalse(deck.any { it.rank >= 16 })
        assertEquals(listOf("♠"), deck.filter { it.rank == 15 }.map { it.suit })
        assertEquals(3, deck.count { it.rank == 14 })
        assertTrue(deck.filter { it.rank == 14 }.none { it.suit == "♠" })
        assertTrue(PdkRules.hasSpadeThree(deck))
        assertEquals("♠", deck.first { it.rank == 3 && it.suit == "♠" }.suit)
        assertFalse(PdkRules.hasSpadeThree(listOf(card(3, "♥"), card(4, "♦"))))
        assertTrue(PdkRules.hasSpadeThree(handOf(3, 4, 5)))
    }

    @Test
    fun recognizesSinglesPairsStraightsPairStraightsAndBombs() {
        assertEquals("single", PdkRules.analyzeCombo(handOf(9), 16)?.type)
        assertEquals("pair", PdkRules.analyzeCombo(handOf(8, 8), 16)?.type)
        assertEquals(8.0, PdkRules.analyzeCombo(handOf(8, 8), 16)!!.main, 0.001)

        val straight = PdkRules.analyzeCombo(handOf(3, 4, 5, 6, 7), 16)
        assertEquals("straight", straight?.type)
        assertEquals(5, straight?.len)
        assertEquals(7.0, straight?.main!!, 0.001)

        val pairStraight = PdkRules.analyzeCombo(handOf(3, 3, 4, 4), 16)
        assertEquals("pairStraight", pairStraight?.type)
        assertEquals(4, pairStraight?.len)
        assertEquals(4.0, pairStraight?.main!!, 0.001)

        val threePairs = PdkRules.analyzeCombo(handOf(3, 3, 4, 4, 5, 5), 16)
        assertEquals("pairStraight", threePairs?.type)
        assertEquals(6, threePairs?.len)

        val bomb = PdkRules.analyzeCombo(handOf(7, 7, 7, 7), 16)
        assertEquals("bomb", bomb?.type)
        assertEquals(7.0, bomb?.main!!, 0.001)
    }

    @Test
    fun rejectsShortStraightsAndRunsContainingTwo() {
        assertNull(PdkRules.analyzeCombo(handOf(3, 4, 5, 6), 16))
        assertNull(PdkRules.analyzeCombo(handOf(3, 4, 5, 6, 7, 15), 16))
        assertNull(PdkRules.analyzeCombo(handOf(14, 14, 15, 15), 16))
        assertNull(PdkRules.analyzeCombo(handOf(3, 3, 5, 5), 16))
        assertNull(PdkRules.analyzeCombo(handOf(9, 10), 16))
    }

    @Test
    fun triple2AllowsAnyTwoKickersButNotTripleOrTriple1BeforeLastHand() {
        val loose = PdkRules.analyzeCombo(handOf(7, 7, 7, 3, 9), 16)
        assertEquals("triple2", loose?.type)
        assertEquals(7.0, loose?.main!!, 0.001)

        val paired = PdkRules.analyzeCombo(handOf(7, 7, 7, 4, 4), 16)
        assertEquals("triple2", paired?.type)

        assertNull("平时不允许三不带", PdkRules.analyzeCombo(handOf(7, 7, 7), 16))
        assertNull("平时不允许三带一", PdkRules.analyzeCombo(handOf(7, 7, 7, 3), 16))
        assertNull("平时不允许三带二含2主牌", PdkRules.analyzeCombo(handOf(15, 15, 15, 3, 4), 16))
    }

    @Test
    fun lastHandAllowsTripleTriple1AndPlaneWithMissingWings() {
        val triple = PdkRules.analyzeCombo(handOf(7, 7, 7), 3)
        assertEquals("triple", triple?.type)
        assertEquals(7.0, triple?.main!!, 0.001)
        assertNull("三不带仅最后一手合法", PdkRules.analyzeCombo(handOf(7, 7, 7), 4))

        val triple1 = PdkRules.analyzeCombo(handOf(7, 7, 7, 4), 4)
        assertEquals("triple1", triple1?.type)
        assertNull("三带一仅最后一手合法", PdkRules.analyzeCombo(handOf(7, 7, 7, 4), 5))

        val planeTail = PdkRules.analyzeCombo(handOf(3, 3, 3, 4, 4, 4, 9), 7)
        assertEquals("planeTail", planeTail?.type)
        assertEquals(4.0, planeTail?.main!!, 0.001)
        assertNull("少带飞机仅最后一手合法", PdkRules.analyzeCombo(handOf(3, 3, 3, 4, 4, 4, 9), 8))
    }

    @Test
    fun plane2RequiresTwoConsecutiveTriplesWithTwoWingsEach() {
        val plane2 = PdkRules.analyzeCombo(handOf(3, 3, 3, 4, 4, 4, 5, 6, 7, 8), 16)
        assertEquals("plane2", plane2?.type)
        assertEquals(10, plane2?.len)
        assertEquals(4.0, plane2?.main!!, 0.001)

        assertNull("非连续三张不是飞机", PdkRules.analyzeCombo(handOf(3, 3, 3, 5, 5, 5, 6, 7, 8, 9), 16))
        assertNull("飞机连续三张不可包含2", PdkRules.analyzeCombo(handOf(14, 14, 14, 15, 15, 15, 3, 4, 5, 6), 16))
        assertNull("少一个翅膀时平时不合法", PdkRules.analyzeCombo(handOf(3, 3, 3, 4, 4, 4, 5, 6, 7), 16))
    }

    @Test
    fun canBeatFollowsBombAndSameTypeLengthRules() {
        val single3 = PdkRules.analyzeCombo(handOf(3), 16)!!
        val single9 = PdkRules.analyzeCombo(handOf(9), 16)!!
        val pair4 = PdkRules.analyzeCombo(handOf(4, 4), 16)!!
        val bomb7 = PdkRules.analyzeCombo(handOf(7, 7, 7, 7), 16)!!
        val bomb9 = PdkRules.analyzeCombo(handOf(9, 9, 9, 9), 16)!!
        val bomb3 = PdkRules.analyzeCombo(handOf(3, 3, 3, 3), 16)!!

        assertTrue(PdkRules.canBeat(single3, null))
        assertTrue(PdkRules.canBeat(single9, single3))
        assertFalse(PdkRules.canBeat(single3, single9))
        assertFalse(PdkRules.canBeat(pair4, single3))
        assertTrue(PdkRules.canBeat(bomb7, single9))
        assertTrue(PdkRules.canBeat(bomb7, pair4))
        assertTrue(PdkRules.canBeat(bomb9, bomb7))
        assertFalse(PdkRules.canBeat(bomb3, bomb7))
        assertFalse(PdkRules.canBeat(single9, bomb3))
    }

    @Test
    fun singleGuardForbidsSmallSingleButAllowsTopSingleAndNonSingles() {
        val fullHand = handOf(3, 9, 14)
        assertTrue(PdkRules.violatesSingleGuard(listOf(fullHand[0]), fullHand, 1))
        assertFalse(PdkRules.violatesSingleGuard(listOf(fullHand[2]), fullHand, 1))
        assertFalse(PdkRules.violatesSingleGuard(handOf(3, 3), fullHand, 1))
        assertFalse(PdkRules.violatesSingleGuard(listOf(fullHand[0]), fullHand, 2))
    }

    @Test
    fun mandatoryMoveForcesBombWhenPairCannotBeBeatenOtherwise() {
        val hand = handOf(3, 4, 5, 6, 7, 7, 7, 7)
        val prev = PdkRules.analyzeCombo(handOf(10, 10), 16)!!
        val move = PdkRules.findMandatoryMove(hand, prev, isFirstTurn = false, nextSeatHandSize = 2)
        assertNotNull("有炸弹必须管牌，绝不能返回 null", move)
        val combo = PdkRules.analyzeCombo(move!!, hand.size)
        assertEquals("bomb", combo?.type)
        assertTrue(PdkRules.canBeat(combo!!, prev))
    }

    @Test
    fun mandatoryMoveFirstTurnIncludesSpadeThreeAndPrefersMultiCardCombo() {
        val spadeThree = card(3, "♠")
        val hand = listOf(spadeThree, card(3, "♥"), card(4, "♠"), card(4, "♥"), card(5, "♠"), card(5, "♥"), card(12, "♠"))
        val move = PdkRules.findMandatoryMove(hand, null, isFirstTurn = true, nextSeatHandSize = 16)
        assertNotNull(move)
        assertTrue("首轮必须包含黑桃3", PdkRules.hasSpadeThree(move!!))
        assertTrue("优先出多张牌型减少手数", move.size > 1)
        assertNotNull(PdkRules.analyzeCombo(move, hand.size))
    }

    @Test
    fun mandatoryMoveFollowSingleUsesHighestSingleWhenNextSeatReportsOne() {
        val hand = handOf(4, 9, 14)
        val prev = PdkRules.analyzeCombo(handOf(3), 16)!!
        val move = PdkRules.findMandatoryMove(hand, prev, isFirstTurn = false, nextSeatHandSize = 1)
        assertNotNull(move)
        assertEquals(1, move!!.size)
        assertEquals(14, move[0].rank)
        assertFalse(PdkRules.violatesSingleGuard(move, hand, 1))
    }

    @Test
    fun mandatoryMoveNeverReturnsNullWhenSameTypeBeatExists() {
        val hand = handOf(3, 4, 4, 5, 5, 8, 9, 10, 11, 12)
        val prevPair = PdkRules.analyzeCombo(handOf(4, 4), 16)!!
        val pairMove = PdkRules.findMandatoryMove(hand, prevPair, isFirstTurn = false, nextSeatHandSize = 3)
        assertNotNull(pairMove)
        assertEquals("pair", PdkRules.analyzeCombo(pairMove!!, hand.size)?.type)

        val prevStraight = PdkRules.analyzeCombo(handOf(3, 4, 5, 6, 7), 16)!!
        val straightMove = PdkRules.findMandatoryMove(hand, prevStraight, isFirstTurn = false, nextSeatHandSize = 3)
        assertNotNull(straightMove)
        assertEquals("straight", PdkRules.analyzeCombo(straightMove!!, hand.size)?.type)

        assertNull(PdkRules.findMandatoryMove(hand, PdkRules.analyzeCombo(handOf(14, 14, 14, 14), 16)!!, false, 3))
    }

    @Test
    fun settlementAppliesSingleExemptionFullShutoutDoubleAndBombBonus() {
        val noBombs = calcSettlement(0, intArrayOf(0, 1, 16))
        assertEquals(listOf(2), noBombs.shutoutSeats)
        assertEquals(3840, noBombs.seatDeltas[0]) // 16 * 120 * 2
        assertEquals(0, noBombs.seatDeltas[1])    // 报单免扣
        assertEquals(-3840, noBombs.seatDeltas[2])
        assertEquals(0, noBombs.seatDeltas.sum())

        val partial = calcSettlement(0, intArrayOf(0, 5, 10))
        assertEquals(-600, partial.seatDeltas[1])  // 5 * 120
        assertEquals(-1200, partial.seatDeltas[2]) // 10 * 120
        assertEquals(1800, partial.seatDeltas[0])
        assertTrue(partial.shutoutSeats.isEmpty())

        val bomb = calcSettlement(0, intArrayOf(0, 1, 16), bombCounts = intArrayOf(1, 0, 0))
        assertEquals(3840 + 1200, bomb.seatDeltas[0]) // 赢家基础 3840 + 1 炸弹向两家各收 600
        assertEquals(-600, bomb.seatDeltas[1])
        assertEquals(-3840 - 600, bomb.seatDeltas[2])
        assertEquals(0, bomb.seatDeltas.sum())
    }
}
