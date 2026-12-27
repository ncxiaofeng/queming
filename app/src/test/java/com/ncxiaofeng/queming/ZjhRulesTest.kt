package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZjhRulesTest {
    private val suits = listOf("♠", "♥", "♣", "♦")

    /** rank 15 为牌桌中的「2」，ZjhRules 会映射为 2；14 为 A */
    private fun mixed(vararg ranks: Int): List<PlayingCard> =
        ranks.mapIndexed { i, r ->
            val suit = suits[i % suits.size]
            PlayingCard(i + 1, r, suit, suit == "♥" || suit == "♦")
        }

    private fun sameSuit(vararg ranks: Int, suit: String = "♠"): List<PlayingCard> =
        ranks.mapIndexed { i, r -> PlayingCard(i + 1, r, suit, suit == "♥" || suit == "♦") }

    @Test
    fun straightOrderAceHighDownToA32Wheel() {
        val akq = ZjhRules.eval(mixed(14, 13, 12))
        val kqj = ZjhRules.eval(mixed(13, 12, 11))
        val s432 = ZjhRules.eval(mixed(4, 3, 15))
        val a32 = ZjhRules.eval(mixed(14, 3, 15))

        assertEquals(2, akq.cat)
        assertEquals(2, kqj.cat)
        assertEquals(2, s432.cat)
        assertEquals(2, a32.cat)
        assertEquals("顺子", akq.name)
        assertTrue("A-K-Q > K-Q-J", akq.score > kqj.score)
        assertTrue("K-Q-J > 4-3-2", kqj.score > s432.score)
        assertTrue("4-3-2 > A-3-2 (A-3-2 按 3-2-1 计分)", s432.score > a32.score)
    }

    @Test
    fun straightFlushOrderAceHighDownToA32Wheel() {
        val akq = ZjhRules.eval(sameSuit(14, 13, 12))
        val kqj = ZjhRules.eval(sameSuit(13, 12, 11))
        val s432 = ZjhRules.eval(sameSuit(4, 3, 15))
        val a32 = ZjhRules.eval(sameSuit(14, 3, 15))

        assertEquals(4, akq.cat)
        assertEquals(4, kqj.cat)
        assertEquals(4, s432.cat)
        assertEquals(4, a32.cat)
        assertEquals("顺金！", akq.name)
        assertTrue("A-K-Q 顺金 > K-Q-J 顺金", akq.score > kqj.score)
        assertTrue("K-Q-J 顺金 > 4-3-2 顺金", kqj.score > s432.score)
        assertTrue("4-3-2 顺金 > A-3-2 顺金", s432.score > a32.score)
    }

    @Test
    fun wheelStraightFlushBeatsWheelStraightAndBestPair() {
        val wheelFlush = ZjhRules.eval(sameSuit(14, 3, 15))
        val wheelStraight = ZjhRules.eval(mixed(14, 3, 15))
        val bestPair = ZjhRules.eval(mixed(13, 13, 14))

        assertEquals(4, wheelFlush.cat)
        assertEquals(2, wheelStraight.cat)
        assertTrue(wheelFlush.score > wheelStraight.score)
        assertTrue(wheelStraight.score > bestPair.score)
    }

    @Test
    fun pairComparesPairRankBeforeKicker() {
        val pairK2 = ZjhRules.eval(mixed(13, 13, 15))
        val pairKA = ZjhRules.eval(mixed(13, 13, 14))
        val pair5A = ZjhRules.eval(mixed(5, 5, 14))
        val pair52 = ZjhRules.eval(mixed(5, 5, 15))
        val pair3 = ZjhRules.eval(mixed(3, 3, 14))
        val pair22 = ZjhRules.eval(mixed(15, 15, 14))

        listOf(pairK2, pairKA, pair5A, pair52, pair3, pair22).forEach {
            assertEquals(1, it.cat)
            assertEquals("对子", it.name)
        }
        assertTrue("对 K 带 2 > 对 5 带 A", pairK2.score > pair5A.score)
        assertTrue("同对子比散牌：对 K 带 A > 对 K 带 2", pairKA.score > pairK2.score)
        assertTrue("同对子比散牌：对 5 带 A > 对 5 带 2", pair5A.score > pair52.score)
        assertTrue("对 3 > 对 2（rank 15 映射为 2）", pair3.score > pair22.score)
    }

    @Test
    fun categoryHierarchyTripleToHighCard() {
        val triple = ZjhRules.eval(mixed(9, 9, 9))
        val straightFlush = ZjhRules.eval(sameSuit(14, 13, 12))
        val flush = ZjhRules.eval(sameSuit(14, 12, 10))
        val straight = ZjhRules.eval(mixed(14, 13, 12))
        val pair = ZjhRules.eval(mixed(13, 13, 15))
        val highCard = ZjhRules.eval(mixed(14, 12, 10))

        assertEquals(5, triple.cat); assertEquals("豹子！", triple.name)
        assertEquals(4, straightFlush.cat); assertEquals("顺金！", straightFlush.name)
        assertEquals(3, flush.cat); assertEquals("金花！", flush.name)
        assertEquals(2, straight.cat); assertEquals("顺子", straight.name)
        assertEquals(1, pair.cat); assertEquals("对子", pair.name)
        assertEquals(0, highCard.cat); assertEquals("单张", highCard.name)

        assertTrue(triple.score > straightFlush.score)
        assertTrue(straightFlush.score > flush.score)
        assertTrue(flush.score > straight.score)
        assertTrue(straight.score > pair.score)
        assertTrue(pair.score > highCard.score)
    }
}
