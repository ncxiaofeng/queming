package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 标准三人斗地主叫分抢地主 + 轮流加倍状态机与 AI 策略的纯 JVM 单测。 */
class DdzFlowTest {

    @Test
    fun randomFirstBidSeatInitializesCleanBiddingState() {
        repeat(30) {
            val flow = DdzBiddingFlow()
            assertTrue(flow.startSeat in 0..2)
            assertEquals("bidding", flow.phase)
            assertEquals(flow.startSeat, flow.turn)
            assertEquals(0, flow.highestBid)
            assertEquals(-1, flow.highestBidder)
            assertEquals(0, flow.bidsTaken)
            assertEquals(listOf(-1, -1, -1), flow.seatBids.toList())
            assertEquals(-1, flow.landlord)
            assertEquals(0, flow.winningBid)
            assertEquals(1, flow.multiplier)
            assertEquals(0, flow.doubledCount)
            assertEquals(listOf(0, 0, 0), flow.seatDoubles.toList())
        }
    }

    @Test
    fun threeSeatsBidClockwiseAfterRandomStartAndHighestBidderBecomesLandlord() {
        // 契约示例：首叫 seat 1 叫 1 分 → seat 2 叫 2 分 → seat 0 不叫 → seat 2 以 2 分成地主
        val flow = DdzBiddingFlow(startSeat = 1)
        assertEquals(1, flow.turn)

        val first = flow.applyBid(1, 1)!!
        assertEquals(1, first.validScore)
        assertFalse(first.biddingEnded)
        assertEquals(2, flow.turn)
        assertEquals(1, flow.highestBid)
        assertEquals(1, flow.highestBidder)
        assertEquals(1, flow.bidsTaken)

        val second = flow.applyBid(2, 2)!!
        assertEquals(2, second.validScore)
        assertFalse(second.biddingEnded)
        assertEquals(0, flow.turn)
        assertEquals(2, flow.highestBid)
        assertEquals(2, flow.highestBidder)
        assertEquals(2, flow.bidsTaken)

        // seat 0 试图叫 2 分（不高于当前最高分）自动修正为 0（不叫）
        val third = flow.applyBid(0, 2)!!
        assertEquals("非法叫分应自动修正为不叫", 0, third.validScore)
        assertTrue(third.biddingEnded)
        assertEquals(2, flow.landlord)
        assertEquals(2, flow.winningBid)
        assertEquals(2, flow.multiplier)
        assertEquals("doubling", flow.phase)
        assertEquals(2, flow.turn)
        assertEquals(0, flow.doubledCount)
        assertEquals(listOf(0, 0, 0), flow.seatDoubles.toList())
        assertEquals(listOf(0, 1, 2), flow.seatBids.toList())
        assertEquals(3, flow.bidsTaken)
        assertNull("叫分结束后不可再叫分", flow.applyBid(0, 3))
    }

    @Test
    fun clockwiseBidOrderIsConsistentForAllThreePossibleStartSeats() {
        for (start in 0..2) {
            val flow = DdzBiddingFlow(startSeat = start)
            val expectedOrder = listOf(start, (start + 1) % 3, (start + 2) % 3)
            val seen = mutableListOf<Int>()
            repeat(3) {
                val seat = flow.turn
                seen.add(seat)
                assertEquals(expectedOrder[it], seat)
                assertNull("非当前轮次席位不得叫分", flow.applyBid((seat + 1) % 3, 1))
                // 每一家依次叫 1/2/0 分，最后一家（第二叫分者）成为地主
                val score = when (it) { 0 -> 1; 1 -> 2; else -> 0 }
                flow.applyBid(seat, score)
            }
            assertEquals(expectedOrder, seen)
            assertEquals("doubling", flow.phase)
            assertEquals(expectedOrder[1], flow.landlord)
            assertEquals(2, flow.winningBid)
            assertEquals(expectedOrder[1], flow.turn)
        }
    }

    @Test
    fun bidThreeImmediatelyLocksLandlordAndEntersDoubling() {
        for (start in 0..2) {
            for (turnsBeforeThree in 0 until start + 1) {
                val flow = DdzBiddingFlow(startSeat = start)
                repeat(turnsBeforeThree) { flow.applyBid(flow.turn, 0) }
                val bidder = flow.turn
                val result = flow.applyBid(bidder, 3)!!
                assertTrue(result.biddingEnded)
                assertEquals(turnsBeforeThree + 1, flow.bidsTaken)
                assertEquals(bidder, flow.landlord)
                assertEquals(3, flow.winningBid)
                assertEquals(3, flow.multiplier)
                assertEquals("doubling", flow.phase)
                assertEquals(bidder, flow.turn)
                assertEquals(0, flow.doubledCount)
                assertEquals(listOf(0, 0, 0), flow.seatDoubles.toList())
                assertNull(flow.applyDouble((bidder + 1) % 3, 2))
            }
        }
    }

    @Test
    fun allPassFallsBackToStartSeatAsOneBidLandlord() {
        for (start in 0..2) {
            val flow = DdzBiddingFlow(startSeat = start)
            for (i in 0..2) {
                val result = flow.applyBid((start + i) % 3, 0)!!
                assertEquals(0, result.validScore)
                assertEquals(i == 2, result.biddingEnded)
            }
            assertEquals(0, flow.highestBid)
            assertEquals(-1, flow.highestBidder)
            assertEquals(start, flow.landlord)
            assertEquals(1, flow.winningBid)
            assertEquals(1, flow.multiplier)
            assertEquals("doubling", flow.phase)
            assertEquals(start, flow.turn)
            assertEquals(listOf(0, 0, 0), flow.seatBids.toList())
            assertEquals(3, flow.bidsTaken)
        }
    }

    @Test
    fun doublingRotatesClockwiseAccumulatesMultiplierAndHandsTurnToLandlord() {
        val flow = DdzBiddingFlow(startSeat = 2)
        assertEquals(3, flow.applyBid(2, 3)!!.validScore)
        assertEquals("doubling", flow.phase)
        assertEquals(2, flow.turn)

        // 地主 seat 2 ×2 → seat 0 超级加倍 ×4 → seat 1 不加倍 ×1
        val d0 = flow.applyDouble(2, 2)!!
        assertEquals(2, d0.validFactor)
        assertEquals(6, d0.multiplier)
        assertFalse(d0.doublingEnded)
        assertEquals(0, flow.turn)
        assertEquals(1, flow.doubledCount)

        assertNull("非轮次席位不得加倍", flow.applyDouble(2, 4))
        val d1 = flow.applyDouble(0, 4)!!
        assertEquals(4, d1.validFactor)
        assertEquals(24, d1.multiplier)
        assertFalse(d1.doublingEnded)
        assertEquals(1, flow.turn)
        assertEquals(2, flow.doubledCount)

        val d2 = flow.applyDouble(1, 1)!!
        assertEquals(1, d2.validFactor)
        assertEquals(24, d2.multiplier)
        assertTrue(d2.doublingEnded)
        assertEquals("playing", flow.phase)
        assertEquals("3 家表态完后地主先出牌", 2, flow.turn)
        assertEquals(2, flow.landlord)
        assertEquals(3, flow.doubledCount)
        assertEquals(listOf(4, 1, 2), flow.seatDoubles.toList())
        assertNull("加倍结束后不可再加倍", flow.applyDouble(2, 2))
    }

    @Test
    fun illegalBidAndDoubleScoresAreNormalized() {
        assertEquals(0, DdzBiddingFlow.normalizeBid(-2, 0))
        assertEquals(0, DdzBiddingFlow.normalizeBid(2, 2))
        assertEquals(0, DdzBiddingFlow.normalizeBid(1, 3))
        assertEquals(1, DdzBiddingFlow.normalizeBid(1, 0))
        assertEquals(3, DdzBiddingFlow.normalizeBid(9, 2))
        assertFalse(DdzBiddingFlow.isLegalBid(1, 1))
        assertFalse(DdzBiddingFlow.isLegalBid(2, 3))
        assertTrue(DdzBiddingFlow.isLegalBid(0, 3))
        assertTrue(DdzBiddingFlow.isLegalBid(3, 2))

        assertEquals(1, DdzBiddingFlow.normalizeDouble(-5))
        assertEquals(1, DdzBiddingFlow.normalizeDouble(0))
        assertEquals(1, DdzBiddingFlow.normalizeDouble(1))
        assertEquals(2, DdzBiddingFlow.normalizeDouble(2))
        assertEquals(2, DdzBiddingFlow.normalizeDouble(3))
        assertEquals(4, DdzBiddingFlow.normalizeDouble(4))
        assertEquals(4, DdzBiddingFlow.normalizeDouble(99))
    }

    @Test
    fun mingpaiMultiplierIsCarriedIntoDoubling() {
        val flow = DdzBiddingFlow(startSeat = 0)
        flow.setMingpai()
        assertEquals(3, flow.mingpaiMultiplier)
        val bid = flow.applyBid(0, 3)!!
        assertEquals(9, bid.multiplier)
        assertEquals(9, flow.multiplier)
        assertEquals(18, flow.applyDouble(0, 2)!!.multiplier)
    }

    @Test
    fun aiBidAndDoubleSuggestionsRespectHandStrengthAndHighestBid() {
        val strong = listOf(17, 16, 15, 15, 15, 15, 14, 14, 14, 14) +
            (3..13).toList() + listOf(5, 6, 7) // 王炸 + 四个2 + 四个A + 一个炸弹
        val weak = (3..10).toList() + listOf(4, 5, 6, 7, 8, 9, 10)

        assertEquals(3, DdzBiddingFlow.suggestBid(strong, 0))
        assertEquals(0, DdzBiddingFlow.suggestBid(strong, 3))
        assertEquals(0, DdzBiddingFlow.suggestBid(weak, 0))
        assertEquals(2, DdzBiddingFlow.suggestDouble(strong))
        assertEquals(1, DdzBiddingFlow.suggestDouble(weak))

        // 任意最高分下，AI 叫分永远为 0 或严格高于最高分
        for (highest in 0..3) {
            for (hand in listOf(strong, weak)) {
                val s = DdzBiddingFlow.suggestBid(hand, highest)
                assertTrue(s == 0 || s > highest)
            }
        }
    }

    @Test
    fun stateRoundTripAndClientSeatMappingStayConsistent() {
        val host = DdzBiddingFlow(startSeat = 1)
        host.applyBid(1, 0)
        host.applyBid(2, 2)
        host.applyBid(0, 0)
        host.applyDouble(2, 2)
        host.applyDouble(0, 4)
        host.applyDouble(1, 1)
        val restored = DdzBiddingFlow(startSeat = 0)
        restored.restore(host.state())
        assertEquals(host.state(), restored.state())

        // 客户端视角：所有席位相关字段经 OnlineSeatMapper 映射后可无损还原房主席位
        for (hostSeat in 0..2) {
            val local = OnlineSeatMapper.hostToLocal(hostSeat, false, 3)
            assertEquals(hostSeat, OnlineSeatMapper.localToHost(local, false, 3))
        }
        assertEquals(
            host.startSeat,
            OnlineSeatMapper.localToHost(OnlineSeatMapper.hostToLocal(host.startSeat, false, 3), false, 3)
        )
        assertEquals(
            host.landlord,
            OnlineSeatMapper.localToHost(OnlineSeatMapper.hostToLocal(host.landlord, false, 3), false, 3)
        )
    }

    @Test
    fun cardCheckpointFlowFieldsRoundTripAndLegacyArchiveFallsBack() {
        val cp = CardCheckpoint(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            mode = "ddz-classic",
            savedAtMs = 1766880000999L,
            hands = listOf(listOf(PlayingCard(1, 15, "♠", false)), emptyList(), emptyList()),
            dipai = emptyList(),
            phase = "doubling",
            landlord = 2,
            turn = 2,
            baseScore = 100,
            multiplier = 6,
            laiziRank = null,
            lastCombo = null,
            lastPlayer = -1,
            passCount = 0,
            playedCards = listOf(null, null, null),
            passedFlags = listOf(false, false, false),
            firstPdk = false,
            seenCounts = IntArray(18).toList(),
            playCounts = listOf(0, 0, 0),
            myBombsPlayed = 0,
            mingpai = false,
            bidStartSeat = 1,
            highestBid = 2,
            highestBidder = 2,
            bidsTaken = 3,
            seatBids = listOf(0, 1, 2),
            doubledCount = 1,
            seatDoubles = listOf(0, 0, 2),
            winningBid = 2,
            mingpaiMultiplier = 1
        )
        val json = SessionCheckpointCodec.encode(cp)
        assertEquals(cp, SessionCheckpointCodec.decode(json))

        // 旧版 schemaVersion=1 存档不含新增字段时必须安全回退默认值
        var legacy = json
        for (key in listOf("bidStartSeat", "highestBid", "highestBidder", "bidsTaken", "seatBids", "doubledCount", "seatDoubles", "winningBid", "mingpaiMultiplier")) {
            legacy = removeTopLevelField(legacy, key)
        }
        val decoded = SessionCheckpointCodec.decode(legacy) as? CardCheckpoint
        assertEquals("旧存档必须仍能解码", cp.schemaVersion, decoded?.schemaVersion)
        assertEquals(0, decoded?.bidStartSeat)
        assertEquals(0, decoded?.highestBid)
        assertEquals(-1, decoded?.highestBidder)
        assertEquals(0, decoded?.bidsTaken)
        assertEquals(listOf(-1, -1, -1), decoded?.seatBids)
        assertEquals(0, decoded?.doubledCount)
        assertEquals(listOf(0, 0, 0), decoded?.seatDoubles)
        assertEquals(0, decoded?.winningBid)
        assertEquals(1, decoded?.mingpaiMultiplier)
    }

    @Test
    fun resetClearsAllBiddingAndDoublingState() {
        val flow = DdzBiddingFlow(startSeat = 0)
        flow.applyBid(0, 3)
        flow.applyDouble(0, 4)
        flow.applyDouble(1, 2)
        flow.applyDouble(2, 1)
        assertEquals("playing", flow.phase)

        flow.reset(2)
        assertEquals("bidding", flow.phase)
        assertEquals(2, flow.startSeat)
        assertEquals(2, flow.turn)
        assertEquals(0, flow.highestBid)
        assertEquals(-1, flow.highestBidder)
        assertEquals(0, flow.bidsTaken)
        assertEquals(listOf(-1, -1, -1), flow.seatBids.toList())
        assertEquals(-1, flow.landlord)
        assertEquals(0, flow.winningBid)
        assertEquals(1, flow.multiplier)
        assertEquals(0, flow.doubledCount)
        assertEquals(listOf(0, 0, 0), flow.seatDoubles.toList())
        assertEquals(1, flow.mingpaiMultiplier)
    }

    /** 从顶层 JSON 对象中完整剥离指定字段（含嵌套数组），模拟旧版存档。 */
    private fun removeTopLevelField(json: String, key: String): String {
        val needle = "\"$key\":"
        val keyPos = json.indexOf(needle)
        assertTrue("应存在字段 $key", keyPos >= 0)
        var start = keyPos
        var p = keyPos - 1
        while (p >= 0 && json[p] == ' ') p--
        if (p >= 0 && json[p] == ',') start = p
        var idx = keyPos + needle.length
        var depth = 0
        var inString = false
        var escaped = false
        while (idx < json.length) {
            val ch = json[idx]
            if (inString) {
                if (escaped) escaped = false
                else when (ch) {
                    '\\' -> escaped = true
                    '"' -> inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '[', '{' -> depth++
                    ']', '}' -> depth--
                    ',' -> if (depth == 0) return json.substring(0, start) + json.substring(idx + 1)
                }
                if (depth < 0) return json.substring(0, start) + json.substring(idx)
            }
            idx++
        }
        return json.substring(0, start) + "}"
    }
}
