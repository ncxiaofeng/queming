package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MahjongAiTest {
    private var nextId = 1

    private fun t(suit: String, v: Int): MjTile = MjTile(nextId++, suit, v, "${suit}_$v")

    private fun h(spec: String): MutableList<MjTile> = spec.split(" ").filter { it.isNotEmpty() }.map {
        val p = it.split("_")
        t(p[0], p[1].toInt())
    }.toMutableList()

    private fun codes(tiles: List<MjTile>): List<String> = tiles.map { it.code }

    // ==================== computeShanten ====================

    @Test
    fun computeShantenStandardWinTenpaiAndOneAway() {
        val win = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 wan_7 wan_8 wan_9 tiao_1 tiao_2 tiao_3 zi_5 zi_5")
        assertEquals(-1, MahjongAi.computeShanten(win))

        val tenpai = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 wan_7 wan_8 wan_9 tiao_1 tiao_2 zi_5 zi_5")
        assertEquals(0, MahjongAi.computeShanten(tenpai))

        val oneAway = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 tiao_1 tiao_2 tiao_8 tiao_8 zi_5 zi_5 zi_1")
        assertEquals(1, MahjongAi.computeShanten(oneAway))
    }

    @Test
    fun computeShantenSevenPairs() {
        val sevenPairs = h("wan_1 wan_1 wan_5 wan_5 wan_9 wan_9 tiao_1 tiao_1 tiao_5 tiao_5 tong_9 tong_9 zi_1 zi_1")
        assertEquals(-1, MahjongAi.computeShanten(sevenPairs))

        val sixPairs = h("wan_1 wan_1 wan_5 wan_5 wan_9 wan_9 tiao_1 tiao_1 tiao_5 tiao_5 tong_9 tong_9 zi_1 zi_7")
        assertEquals(0, MahjongAi.computeShanten(sixPairs))

        val fivePairs = h("wan_1 wan_1 wan_5 wan_5 wan_9 wan_9 tiao_1 tiao_1 tiao_5 tiao_5 tong_9 zi_1 zi_7")
        assertEquals(1, MahjongAi.computeShanten(fivePairs))
    }

    @Test
    fun computeShantenWithMelds() {
        // 2 副露 + 手牌 2 面子 + 雀头 => 已胡
        val win = h("wan_1 wan_2 wan_3 tiao_4 tiao_5 tiao_6 zi_5 zi_5")
        assertEquals(-1, MahjongAi.computeShanten(win, meldCount = 2))

        // 2 副露 + 手牌 1 面子 + 1 搭子 + 雀头 => 听牌
        val tenpai = h("wan_1 wan_2 wan_3 tiao_4 tiao_5 zi_5 zi_5")
        assertEquals(0, MahjongAi.computeShanten(tenpai, meldCount = 2))

        // 4 副露 + 单雀头 => 已胡
        assertEquals(-1, MahjongAi.computeShanten(h("zi_5 zi_5"), meldCount = 4))
    }

    @Test
    fun computeShantenWithHongZhongLaizi() {
        val lz = "zi_5"
        val winWithWildPair = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 wan_7 wan_8 wan_9 tiao_1 tiao_2 tiao_3 zi_5 zi_5")
        assertEquals(-1, MahjongAi.computeShanten(winWithWildPair, laiziCode = lz))

        val tenpaiWithWild = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 wan_7 wan_8 wan_9 tiao_1 tiao_2 zi_5 zi_5")
        // 3 面子 + 12 条搭子 + 癞子雀头 => 听牌
        assertEquals(0, MahjongAi.computeShanten(tenpaiWithWild, laiziCode = lz))
        // 3 面子 + 单张 1 条 + 3 癞子：其中 2 癞作雀头、1 癞配 1 条成搭子 => 听牌
        val tenpaiWithThreeWild = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 wan_7 wan_8 wan_9 tiao_1 zi_5 zi_5 zi_5")
        assertEquals(0, MahjongAi.computeShanten(tenpaiWithThreeWild, laiziCode = lz))

        // 3 面子 + 5 万对子 + 3 张癞子：癞子凑第四套面子即可胡牌
        val wildHeavy = h("wan_1 wan_2 wan_3 tiao_1 tiao_2 tiao_3 tong_1 tong_2 tong_3 wan_5 wan_5 zi_5 zi_5 zi_5")
        assertEquals(-1, MahjongAi.computeShanten(wildHeavy, laiziCode = lz))
    }

    // ==================== chooseDiscard ====================

    @Test
    fun chooseDiscardSichuanQueSuitFirstPrefersIsolated() {
        val hand = h("wan_1 wan_5 wan_6 tiao_1 tiao_2 tiao_3 tiao_5 tiao_6 tiao_7 tong_2 tong_3 tong_4 zi_2 zi_2")
        val pick = MahjongAi.chooseDiscard(hand, 0, "wan", null, emptyMap(), emptyList())
        assertEquals("wan_1", pick.code)
    }

    @Test
    fun chooseDiscardKeepsRyanmenAndDiscardsIsolated() {
        // 3-4 两面搭 vs 孤张 9 筒；切 9 筒与切 3 万向听/进张接近，但切孤张保留两面搭更优
        val hand = h("wan_1 wan_2 wan_3 wan_4 wan_8 tiao_2 tiao_3 tiao_7 tiao_8 tong_5 tong_5 tong_9 zi_2 zi_2")
        val pick = MahjongAi.chooseDiscard(hand, 0, null, null, emptyMap(), emptyList())
        assertEquals("tong_9", pick.code)
    }

    @Test
    fun chooseDiscardNeverDiscardsLaiziUnlessAllLaizi() {
        val lz = "zi_5"
        val hand = h("wan_1 wan_2 wan_3 wan_4 wan_5 tiao_2 tiao_3 tiao_7 tong_8 tong_9 zi_5 zi_5 zi_2")
        val pick = MahjongAi.chooseDiscard(hand, 0, null, lz, emptyMap(), emptyList())
        assertNotEquals(lz, pick.code)

        val allLaizi = h("zi_5 zi_5 zi_5 zi_5")
        assertEquals("zi_5", MahjongAi.chooseDiscard(allLaizi, 0, null, lz, emptyMap(), emptyList()).code)
    }

    @Test
    fun chooseDiscardPrefersSafeTileUnderEqualEfficiency() {
        // 两张孤张字牌：zi_1 为牌河现物熟张，zi_7 为生张，牌效相同应切熟张
        val hand = h("wan_1 wan_2 wan_3 wan_4 wan_5 tiao_2 tiao_3 tiao_7 tong_8 tong_9 zi_2 zi_2 zi_1 zi_7")
        val seen = mapOf("zi_1" to 3, "zi_7" to 0)
        val river = listOf(t("zi", 1))
        val pick = MahjongAi.chooseDiscard(hand, 0, null, null, seen, river)
        assertEquals("zi_1", pick.code)
    }

    @Test
    fun chooseDiscardPrefersGenbutsuBySeenCountsAlone() {
        val hand = h("wan_1 wan_2 wan_3 wan_4 wan_5 tiao_2 tiao_3 tiao_7 tong_8 tong_9 zi_2 zi_2 zi_1 zi_7")
        val pick = MahjongAi.chooseDiscard(hand, 0, null, null, mapOf("zi_1" to 3), emptyList())
        assertEquals("zi_1", pick.code)
    }

    @Test
    fun chooseDiscardCompletesTenpaiWhenOneDiscardAway() {
        // 切孤张 7 字后即听 2 字，向听权重最高
        val hand = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 tiao_3 tiao_4 tiao_5 zi_5 zi_5 zi_2 zi_2 zi_7")
        val pick = MahjongAi.chooseDiscard(hand, 0, null, null, emptyMap(), emptyList())
        assertEquals("zi_7", pick.code)
        assertEquals(0, MahjongAi.computeShanten(hand.filter { it.id != pick.id }))
    }

    @Test
    fun chooseDiscardRunsFastForFourteenTiles() {
        val hand = h("wan_1 wan_2 wan_4 wan_6 wan_7 wan_9 tiao_1 tiao_3 tiao_4 tiao_8 tong_2 tong_5 tong_7 zi_5")
        val start = System.nanoTime()
        repeat(12) { MahjongAi.chooseDiscard(hand, 0, null, "zi_5", emptyMap(), emptyList()) }
        val avgMs = (System.nanoTime() - start) / 1_000_000.0 / 12
        assertTrue("单次 chooseDiscard 期望在个位数毫秒内，实测 $avgMs ms", avgMs < 80.0)
    }

    // ==================== shouldPong / shouldKong ====================

    @Test
    fun shouldPongOnlyWhenShantenStrictlyImproves() {
        // 已有 4 万对子 + 123/567 万 + 234 条 + 5 万单张：碰 4 万组成刻子并成听牌
        val improving = h("wan_4 wan_4 wan_1 wan_2 wan_3 wan_5 wan_6 wan_7 tiao_2 tiao_3 tiao_4 zi_5 zi_1")
        assertTrue(MahjongAi.shouldPong(improving, 0, t("wan", 4), null, null))

        // 无脑乱碰：4 万刻子已作面子，碰掉两张后向听数不变（仍为 1），不应碰
        val noImprove = h("wan_4 wan_4 wan_4 wan_1 wan_2 wan_3 tiao_5 tiao_6 tiao_7 tong_2 tong_3 zi_5 zi_1")
        assertFalse(MahjongAi.shouldPong(noImprove, 0, t("wan", 4), null, null))

        // 定缺花色不碰、癞子不碰
        assertFalse(MahjongAi.shouldPong(improving, 0, t("wan", 4), "wan", null))
        val withLaizi = h("zi_5 zi_5 wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 tiao_2 tiao_3 tiao_4 zi_2 zi_7")
        assertFalse(MahjongAi.shouldPong(withLaizi, 0, t("zi", 5), null, "zi_5"))

        // 碰后维持 0 向听听牌也允许碰（4 面子 + 浮张 → 碰后仍为 0 向听）
        val stayTenpai = h("wan_4 wan_4 wan_4 wan_1 wan_2 wan_3 tiao_5 tiao_6 tiao_7 tong_2 tong_3 tong_4 zi_5")
        assertEquals(0, MahjongAi.computeShanten(stayTenpai))
        assertTrue(MahjongAi.shouldPong(stayTenpai, 0, t("wan", 4), null, null))
    }

    @Test
    fun shouldKongRespectsQueAndShanten() {
        val hand = h("wan_5 wan_5 wan_5 wan_1 wan_2 wan_3 wan_6 wan_7 wan_8 tiao_2 tiao_3 tiao_4 zi_5")
        assertTrue(MahjongAi.shouldKong(hand, 0, t("wan", 5), null, null))
        assertFalse(MahjongAi.shouldKong(hand, 0, t("wan", 5), "wan", null))

        // 补杠（巴杠）：手里 1 张 5 万 + 已有 1 副碰，不破坏听牌可补杠
        val buKongHand = h("wan_5 wan_1 wan_2 wan_3 wan_6 wan_7 wan_8 tiao_2 tiao_3 tiao_4 zi_5 zi_5")
        assertTrue(MahjongAi.shouldKong(buKongHand, 1, t("wan", 5), null, null, isBuKong = true))

        // 暗杠：手里 4 张同牌，不破坏向听即可杠；癞子不杠
        val anKongHand = h("wan_5 wan_5 wan_5 wan_5 wan_1 wan_2 wan_3 tiao_2 tiao_3 tiao_4 zi_5 zi_5 zi_7")
        assertTrue(MahjongAi.shouldKong(anKongHand, 0, t("wan", 5), null, null))
        val laiziHand = h("zi_5 zi_5 zi_5 zi_5 wan_1 wan_2 wan_3 tiao_2 tiao_3 tiao_4 zi_2 zi_7 zi_1")
        assertFalse(MahjongAi.shouldKong(laiziHand, 0, t("zi", 5), null, "zi_5"))
    }

    // ==================== findMultiHuSeats ====================

    @Test
    fun findMultiHuSeatsDoubleAndTripleInClockwiseOrder() {
        val ready = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 wan_7 wan_8 wan_9 tiao_1 tiao_2 zi_5 zi_5")
        val hands = listOf(emptyList<MjTile>(), ready, ready, ready)
        val tile = t("tiao", 3)
        assertEquals(listOf(1, 2, 3), MahjongAi.findMultiHuSeats(0, tile, hands, emptySet(), listOf(null, null, null, null), null))
        // 跳过已胡席位
        assertEquals(listOf(1, 3), MahjongAi.findMultiHuSeats(0, tile, hands, setOf(2), listOf(null, null, null, null), null))
        // 顺时针从小家下家起：放炮者 2 -> 3, 0, 1
        val hands2 = listOf(ready, ready, emptyList(), ready)
        assertEquals(listOf(3, 0, 1), MahjongAi.findMultiHuSeats(2, tile, hands2, emptySet(), listOf(null, null, null, null), null))
    }

    @Test
    fun findMultiHuSeatsExcludesQueSuitAndDiscarder() {
        val ready = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 wan_7 wan_8 wan_9 tiao_1 tiao_2 zi_5 zi_5")
        val hands = listOf(ready, ready, ready, ready)
        val tile = t("tiao", 3)
        val que = listOf<String?>(null, "tiao", null, null)
        assertEquals(listOf(2, 3), MahjongAi.findMultiHuSeats(0, tile, hands, emptySet(), que, null))
    }

    @Test
    fun findMultiHuSeatsForRobKong() {
        // 补杠牌 tiao_3，席位 1 与 3 均可抢杠胡
        val ready = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 wan_7 wan_8 wan_9 tiao_1 tiao_2 zi_5 zi_5")
        val hands = listOf(h("tiao_3 tiao_3 tiao_3 wan_9"), ready, h("tiao_5 wan_2"), ready)
        assertEquals(listOf(1, 3), MahjongAi.findMultiHuSeats(0, t("tiao", 3), hands, emptySet(), listOf(null, null, null, null), null))
    }

    @Test
    fun findMultiHuSeatsHonorsLaizi() {
        val ready = h("wan_1 wan_2 wan_3 wan_4 wan_5 wan_6 wan_7 wan_8 wan_9 tiao_1 tiao_2 zi_5 zi_5")
        val hands = listOf(emptyList(), ready, ready, emptyList())
        assertEquals(listOf(1, 2), MahjongAi.findMultiHuSeats(0, t("tiao", 3), hands, emptySet(), listOf(null, null, null, null), "zi_5"))
    }
}
