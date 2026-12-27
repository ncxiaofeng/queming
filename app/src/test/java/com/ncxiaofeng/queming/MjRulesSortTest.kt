package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Test

class MjRulesSortTest {
    private var nextId = 1

    private fun t(suit: String, v: Int): MjTile = MjTile(nextId++, suit, v, "${suit}_$v")

    private fun hand(vararg specs: Pair<String, Int>): MutableList<MjTile> =
        specs.map { t(it.first, it.second) }.toMutableList()

    private fun codes(hand: List<MjTile>): List<String> = hand.map { it.code }

    @Test
    fun sortWithoutQueUsesDefaultSuitOrder() {
        val h = hand("tiao" to 2, "wan" to 3, "zi" to 5, "tong" to 1, "wan" to 1, "tiao" to 9)
        // 旧 2 参调用保持兼容：万→条→筒→字，同花色点数升序
        assertEquals(
            listOf("wan_1", "wan_3", "tiao_2", "tiao_9", "tong_1", "zi_5"),
            codes(MjRules.sortHand(h, null))
        )
    }

    @Test
    fun sortWithQueWanMovesWanToRight() {
        val h = hand("wan" to 7, "tiao" to 6, "wan" to 2, "tong" to 3, "zi" to 5, "wan" to 5)
        assertEquals(
            listOf("tiao_6", "tong_3", "zi_5", "wan_2", "wan_5", "wan_7"),
            codes(MjRules.sortHand(h, null, "wan"))
        )
    }

    @Test
    fun sortWithQueTiaoMovesTiaoToRight() {
        val h = hand("tiao" to 8, "wan" to 4, "tong" to 2, "tiao" to 1, "tiao" to 5, "wan" to 1)
        assertEquals(
            listOf("wan_1", "wan_4", "tong_2", "tiao_1", "tiao_5", "tiao_8"),
            codes(MjRules.sortHand(h, null, "tiao"))
        )
    }

    @Test
    fun sortWithQueTongMovesTongToRight() {
        val h = hand("tong" to 9, "tong" to 1, "wan" to 5, "tiao" to 3, "zi" to 1, "tong" to 4)
        assertEquals(
            listOf("wan_5", "tiao_3", "zi_1", "tong_1", "tong_4", "tong_9"),
            codes(MjRules.sortHand(h, null, "tong"))
        )
    }

    @Test
    fun laiziLeftmostCoexistsWithQueRightmost() {
        val h = hand(
            "wan" to 8, "zi" to 5, "tiao" to 4, "wan" to 2,
            "tong" to 6, "zi" to 1, "wan" to 5, "tiao" to 9, "zi" to 5
        )
        assertEquals(
            listOf("zi_5", "zi_5", "tiao_4", "tiao_9", "tong_6", "zi_1", "wan_2", "wan_5", "wan_8"),
            codes(MjRules.sortHand(h, "zi_5", "wan"))
        )
    }

    @Test
    fun laiziLeftmostWithoutQueKeepsDefaultOrder() {
        val h = hand("tong" to 2, "zi" to 5, "wan" to 3, "tiao" to 1)
        assertEquals(
            listOf("zi_5", "wan_3", "tiao_1", "tong_2"),
            codes(MjRules.sortHand(h, "zi_5"))
        )
    }
}
