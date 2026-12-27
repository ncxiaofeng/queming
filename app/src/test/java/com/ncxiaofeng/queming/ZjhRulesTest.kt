package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun mixed235BeatsAnyTripleButSameSuit235DoesNot() {
        val mixed235 = mixed(15, 3, 5)   // 不同花色 2-3-5 散牌
        val aaa = mixed(14, 14, 14)
        val kkk = sameSuit(13, 13, 13)
        val _222 = mixed(15, 15, 15)
        val flush235 = sameSuit(15, 3, 5) // 同花色 2-3-5 是金花，不触发吃豹子

        assertEquals(0, ZjhRules.eval(mixed235).cat)
        assertEquals(3, ZjhRules.eval(flush235).cat)
        assertTrue(ZjhRules.isSpecial235(mixed235))
        assertFalse(ZjhRules.isSpecial235(flush235))

        assertTrue("235 吃 AAA", ZjhRules.compareHands(mixed235, aaa) > 0)
        assertTrue("AAA 输给 235", ZjhRules.compareHands(aaa, mixed235) < 0)
        assertTrue("235 吃 KKK", ZjhRules.compareHands(mixed235, kkk) > 0)
        assertTrue("235 吃 222", ZjhRules.compareHands(mixed235, _222) > 0)
        assertTrue("同花色 235（金花）不触发吃豹子，仍输给 AAA", ZjhRules.compareHands(flush235, aaa) < 0)
    }

    @Test
    fun mixed235LosesToPairStraightFlushStraightFlushAndBiggerScatter() {
        val mixed235 = mixed(15, 3, 5)
        val pair = mixed(3, 3, 14)
        val straight = mixed(4, 3, 15)
        val flush = sameSuit(14, 12, 10)
        val straightFlush = sameSuit(14, 13, 12)
        val bigScatter = mixed(14, 13, 11)

        assertTrue("235 输给对子", ZjhRules.compareHands(mixed235, pair) < 0)
        assertTrue("235 输给顺子", ZjhRules.compareHands(mixed235, straight) < 0)
        assertTrue("235 输给金花", ZjhRules.compareHands(mixed235, flush) < 0)
        assertTrue("235 输给顺金", ZjhRules.compareHands(mixed235, straightFlush) < 0)
        assertTrue("235 按普通最小散牌输给大散牌", ZjhRules.compareHands(mixed235, bigScatter) < 0)
        assertTrue("大散牌胜 235", ZjhRules.compareHands(bigScatter, mixed235) > 0)
        assertTrue("同牌力平局", ZjhRules.compareHands(mixed235, mixed(5, 15, 3)) == 0)
        // 不破坏原有 eval 单张计分
        assertTrue(ZjhRules.eval(mixed235).score < ZjhRules.eval(pair).score)
    }

    @Test
    fun threeWayShowdownResolves235VersusTripleAndHigherHands() {
        val mixed235 = mixed(15, 3, 5)
        val aaa = mixed(14, 14, 14)
        val lowScatter = mixed(9, 7, 4)
        val pair = mixed(3, 3, 14)
        val straightFlush = sameSuit(14, 13, 12)

        // 235 与豹子同场且无人更大（另外两家仅为豹子或已弃牌）：235 胜出
        assertEquals(0, ZjhRules.resolveShowdown(listOf(mixed235, aaa, mixed(15, 15, 15))))
        assertEquals(2, ZjhRules.resolveShowdown(listOf(aaa, mixed(15, 15, 15), mixed235)))
        assertEquals(0, ZjhRules.resolveShowdown(listOf(mixed235, aaa, lowScatter), booleanArrayOf(false, false, true)))
        // 存在顺金/对子/更大散牌：先淘汰被 235 克制的豹子，再按传统顺位比较
        assertEquals(2, ZjhRules.resolveShowdown(listOf(mixed235, aaa, straightFlush)))
        assertEquals(1, ZjhRules.resolveShowdown(listOf(mixed235, pair, aaa)))
        assertEquals(0, ZjhRules.resolveShowdown(listOf(lowScatter, aaa, mixed235)))
        // 已弃牌座位不参与摊牌：顺金弃牌后仅剩 235 与豹子，235 胜
        assertEquals(0, ZjhRules.resolveShowdown(listOf(mixed235, aaa, straightFlush), booleanArrayOf(false, false, true)))
        // 235 弃牌后仅剩豹子与顺金，豹子按传统顺位胜出
        assertEquals(1, ZjhRules.resolveShowdown(listOf(mixed235, aaa, straightFlush), booleanArrayOf(true, false, false)))
    }
}
