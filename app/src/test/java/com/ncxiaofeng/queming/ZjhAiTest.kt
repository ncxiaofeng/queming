package com.ncxiaofeng.queming

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZjhAiTest {
    private val suits = listOf("♠", "♥", "♣", "♦")

    /** rank 15 为牌桌中的「2」，14 为 A */
    private fun mixed(vararg ranks: Int): List<PlayingCard> =
        ranks.mapIndexed { i, r ->
            val suit = suits[i % suits.size]
            PlayingCard(i + 1, r, suit, suit == "♥" || suit == "♦")
        }

    private fun sameSuit(vararg ranks: Int, suit: String = "♠"): List<PlayingCard> =
        ranks.mapIndexed { i, r -> PlayingCard(i + 1, r, suit, suit == "♥" || suit == "♦") }

    @Test
    fun strongHandsNeverFoldAndHaveRaiseTendency() {
        val strongHands = listOf(
            mixed(9, 9, 9),                 // 豹子
            sameSuit(14, 13, 12),           // A-K-Q 顺金
            sameSuit(14, 12, 10),           // A-Q-10 金花
            mixed(14, 13, 12)               // A-K-Q 顺子
        )
        var raises = 0
        for (hand in strongHands) {
            for (round in 1..10) {
                for (bet in listOf(100, 200, 400, 800)) {
                    for (seed in 0 until 12) {
                        val d = ZjhAi.decideAction(
                            hand = hand, looked = true, round = round,
                            unitBet = bet, pot = bet * 3, aliveCount = 3, rng = Random(seed)
                        )
                        assertFalse("强牌绝不弃牌：${ZjhRules.eval(hand).name}", d.action == ZjhAiAction.FOLD)
                        if (round >= 3 && bet < 800 && d.action == ZjhAiAction.RAISE) raises++
                    }
                }
            }
        }
        assertTrue("中后期强牌应具备主动加注倾向", raises > 100)

        // 顺金/豹子等高牌力主动加注概率显著高于跟注
        val topRaises = (0 until 60).count {
            ZjhAi.decideAction(sameSuit(14, 13, 12), true, 4, 100, 600, 3, Random(it)).action == ZjhAiAction.RAISE
        }
        assertTrue("顺金在第 4 轮高频加注", topRaises >= 30)
    }

    @Test
    fun weakScatterFoldsUnderLateHighPressure() {
        val weak = mixed(9, 6, 4)
        var folds = 0
        val trials = 60
        for (seed in 0 until trials) {
            val d = ZjhAi.decideAction(
                hand = weak, looked = true, round = 7,
                unitBet = 400, pot = 1200, aliveCount = 2, rng = Random(seed)
            )
            if (d.action == ZjhAiAction.FOLD) folds++
        }
        assertTrue("弱散牌高轮次高注下倾向弃牌（$folds/$trials）", folds >= trials * 0.8)
    }

    @Test
    fun smallPairCanInitiateHeadsUpCompareInMidRounds() {
        val smallPair = mixed(6, 6, 14)
        var compares = 0
        for (seed in 0 until 80) {
            val d = ZjhAi.decideAction(
                hand = smallPair, looked = true, round = 5,
                unitBet = 100, pot = 400, aliveCount = 2, rng = Random(seed)
            )
            if (d.action == ZjhAiAction.COMPARE) compares++
        }
        assertTrue("小对子中后期应主动 1v1 比牌试探（$compares/80）", compares >= 6)
    }

    @Test
    fun blindPlayAllowsBlindCallAndLookInEarlyRounds() {
        val hidden = mixed(14, 11, 8)
        val actions = (0 until 60).map { seed ->
            ZjhAi.decideAction(hidden, false, 1, 100, 300, 3, Random(seed)).action
        }.toSet()
        assertTrue("低轮暗牌允许闷跟", actions.contains(ZjhAiAction.CALL))
        assertTrue("低轮暗牌允许看牌", actions.contains(ZjhAiAction.LOOK_AND_CALL))
        assertFalse("低轮暗牌不应直接加注", actions.contains(ZjhAiAction.RAISE))
        assertFalse("低轮暗牌不应直接弃牌", actions.contains(ZjhAiAction.FOLD))
    }

    @Test
    fun decisionInvariantsHoldAcrossAllHands() {
        for (seed in 0 until 100) {
            val rng = Random(seed)
            val hand = mixed(3 + rng.nextInt(13), 3 + rng.nextInt(13), 3 + rng.nextInt(13))
            val looked = seed % 2 == 0
            val alive = 1 + seed % 3
            val d = ZjhAi.decideAction(
                hand = hand, looked = looked, round = 1 + seed % 10,
                unitBet = 100 * (1 + seed % 8), pot = 300 + seed * 7,
                aliveCount = alive, rng = rng
            )
            if (d.action == ZjhAiAction.LOOK_AND_CALL) assertFalse("已看牌不可再看牌", looked)
            if (d.action == ZjhAiAction.COMPARE) assertTrue("比牌至少需 2 人未弃牌", alive >= 2)
        }
    }

    @Test
    fun zjhOnlineCompareTargetMappingIsBidirectional() {
        // 客户端本地左座 2（房主真人） -> 房主席位 0；客户端本地右座 1（补位 AI） -> 房主席位 2
        assertEquals(0, OnlineSeatMapper.zjhCompareTargetToHost(2, false, 3))
        assertEquals(2, OnlineSeatMapper.zjhCompareTargetToHost(1, false, 3))
        assertEquals(1, OnlineSeatMapper.zjhCompareTargetToHost(0, false, 3))

        // 反向映射：房主广播的 turn / winnerSeat / 比牌目标可无损还原为客户端本地席位
        assertEquals(2, OnlineSeatMapper.zjhCompareTargetToLocal(0, false, 3))
        assertEquals(1, OnlineSeatMapper.zjhCompareTargetToLocal(2, false, 3))
        assertEquals(0, OnlineSeatMapper.zjhCompareTargetToLocal(1, false, 3))
        for (hostSeat in 0..2) {
            val localSeat = OnlineSeatMapper.hostToLocal(hostSeat, false, 3)
            assertEquals("房主席位与客户端本地席位必须双向可逆", hostSeat,
                OnlineSeatMapper.zjhCompareTargetToHost(localSeat, false, 3))
        }
        // 房主视角本地席位即房主席位
        for (seat in 0..2) {
            assertEquals(seat, OnlineSeatMapper.zjhCompareTargetToHost(seat, true, 3))
            assertEquals(seat, OnlineSeatMapper.zjhCompareTargetToLocal(seat, true, 3))
        }
        assertEquals(-1, OnlineSeatMapper.zjhCompareTargetToHost(-1, false, 3))
        assertEquals(-1, OnlineSeatMapper.zjhCompareTargetToLocal(-1, false, 3))
    }

    @Test
    fun zjhOnlineSeatDisplayNameAlignsWithCompareTargets() {
        val me = "小雀"
        val peers = listOf("房主老张")
        fun name(localSeat: Int, online: Boolean, isHost: Boolean) = OnlineSeatMapper.seatDisplayName(
            localSeat = localSeat,
            isOnline = online,
            isHost = isHost,
            myName = me,
            peers = peers,
            defaultSeat1 = "龙哥",
            defaultSeat2 = "十三妹"
        )

        // 客户端：本地左座 2 映射房主席位 0，必须显示房主昵称；本地右座 1 映射房主席位 2，固定为补位 AI「十三妹」
        assertEquals(0, OnlineSeatMapper.zjhCompareTargetToHost(2, false, 3))
        assertEquals("房主老张", name(2, true, false))
        assertEquals(2, OnlineSeatMapper.zjhCompareTargetToHost(1, false, 3))
        assertEquals("十三妹", name(1, true, false))
        assertEquals(me, name(0, true, false))

        // 房主：本地 1 是远端真人（即客户端自己），本地 2 是房主侧补位 AI
        assertEquals(me, name(0, true, true))
        assertEquals("房主老张", name(1, true, true))
        assertEquals("十三妹", name(2, true, true))

        // 单机：无 peer 时沿用「龙哥」「十三妹」默认昵称，不退化
        assertEquals("龙哥", OnlineSeatMapper.seatDisplayName(1, false, false, me, emptyList(), "龙哥", "十三妹"))
        assertEquals("十三妹", OnlineSeatMapper.seatDisplayName(2, false, false, me, emptyList(), "龙哥", "十三妹"))
        assertEquals("房主", OnlineSeatMapper.seatDisplayName(2, true, false, me, emptyList(), "龙哥", "十三妹"))
    }
}
