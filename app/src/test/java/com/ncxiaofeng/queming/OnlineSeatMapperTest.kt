package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 纯 Kotlin 联机席位映射与 AI 归属一致性验证。
 * 协议坐标统一为房主绝对席位：0=房主、1=远端真人、2=房主侧补位 AI。
 */
class OnlineSeatMapperTest {

    @Test
    fun hostMappingIsIdentityForHost() {
        for (seatCount in listOf(3, 4)) {
            for (seat in 0 until seatCount) {
                assertEquals(seat, OnlineSeatMapper.hostToLocal(seat, true, seatCount))
                assertEquals(seat, OnlineSeatMapper.localToHost(seat, true, seatCount))
            }
        }
        assertEquals(-1, OnlineSeatMapper.hostToLocal(-1, true, 3))
        assertEquals(-1, OnlineSeatMapper.localToHost(-1, true, 3))
    }

    @Test
    fun clientMappingIsBijectiveAndReversibleForThreeAndFourSeats() {
        for (seatCount in listOf(3, 4)) {
            val locals = (0 until seatCount).map { OnlineSeatMapper.hostToLocal(it, false, seatCount) }
            assertEquals("本地席位必须是 0..n-1 的一个排列", (0 until seatCount).toList(), locals.sorted())
            for (hostSeat in 0 until seatCount) {
                val local = OnlineSeatMapper.hostToLocal(hostSeat, false, seatCount)
                assertEquals("hostToLocal/localToHost 必须可逆", hostSeat, OnlineSeatMapper.localToHost(local, false, seatCount))
            }
        }
        // 3 人局：本地0=房主1，本地1=房主2(AI)，本地2=房主0(房主)
        assertEquals(0, OnlineSeatMapper.hostToLocal(1, false, 3))
        assertEquals(1, OnlineSeatMapper.hostToLocal(2, false, 3))
        assertEquals(2, OnlineSeatMapper.hostToLocal(0, false, 3))
        assertEquals(1, OnlineSeatMapper.localToHost(0, false, 3))
        assertEquals(2, OnlineSeatMapper.localToHost(1, false, 3))
        assertEquals(0, OnlineSeatMapper.localToHost(2, false, 3))
    }

    @Test
    fun invalidSeatsPassThroughUnchanged() {
        for (isHost in listOf(true, false)) {
            for (seatCount in listOf(3, 4)) {
                assertEquals(-1, OnlineSeatMapper.hostToLocal(-1, isHost, seatCount))
                assertEquals(-1, OnlineSeatMapper.localToHost(-1, isHost, seatCount))
                assertEquals(-2, OnlineSeatMapper.hostToLocal(-2, isHost, seatCount))
                assertEquals(-2, OnlineSeatMapper.localToHost(-2, isHost, seatCount))
            }
        }
    }

    @Test
    fun landlordReferenceMatchesAcrossHostAndClientViews() {
        for (hostLandlord in 0..2) {
            val clientLandlord = OnlineSeatMapper.hostToLocal(hostLandlord, false, 3)
            assertEquals("客户端地主必须能还原为同一房主席位", hostLandlord, OnlineSeatMapper.localToHost(clientLandlord, false, 3))
            assertEquals(hostLandlord, OnlineSeatMapper.hostToLocal(hostLandlord, true, 3))
        }
        assertEquals(-1, OnlineSeatMapper.hostToLocal(-1, false, 3))
        // 真实联机场景：房主席位 2（补位 AI）当地主时，客户端看到的是本地 1
        assertEquals(1, OnlineSeatMapper.hostToLocal(2, false, 3))
    }

    @Test
    fun turnRotationZeroToOneToTwoToZeroIsConsistentAcrossViews() {
        val hostTurns = mutableListOf<Int>()
        val clientTurns = mutableListOf<Int>()
        var turn = 0
        repeat(4) {
            hostTurns.add(turn)
            clientTurns.add(OnlineSeatMapper.hostToLocal(turn, false, 3))
            turn = OnlineSeatMapper.nextHostSeat(turn, 3)
        }
        assertEquals(listOf(0, 1, 2, 0), hostTurns)
        assertEquals(listOf(2, 0, 1, 2), clientTurns)
        for (i in hostTurns.indices) {
            assertEquals(hostTurns[i], OnlineSeatMapper.localToHost(clientTurns[i], false, 3))
        }
    }

    @Test
    fun hostDrivesOnlySeatTwoAiAndClientNeverDrivesAi() {
        for (turn in 0..2) {
            // 房主只驱动 seat 2；seat 0 是房主自己，seat 1 是远端真实玩家
            assertEquals(turn == 2, OnlineSeatMapper.isHostAiSeat(turn, true, 3))
            assertEquals(turn == 1, OnlineSeatMapper.isRemoteHumanSeat(turn, true, 3))
            // 客户端不驱动任何 AI
            assertFalse(OnlineSeatMapper.shouldClientRunAi(false))
            assertFalse(OnlineSeatMapper.isHostAiSeat(turn, false, 3))
            assertFalse(OnlineSeatMapper.isRemoteHumanSeat(turn, false, 3))
        }
        assertFalse(OnlineSeatMapper.shouldClientRunAi(true))
        // 4 人局扩展：房主侧补位 AI 为 seat 2、3
        assertFalse(OnlineSeatMapper.isHostAiSeat(0, true, 4))
        assertFalse(OnlineSeatMapper.isHostAiSeat(1, true, 4))
        assertTrue(OnlineSeatMapper.isHostAiSeat(2, true, 4))
        assertTrue(OnlineSeatMapper.isHostAiSeat(3, true, 4))
    }

    @Test
    fun seatDisplayNameAlignsNamesAcrossSingleHostAndClientViews() {
        val me = "测试玩家"
        val peers = listOf("房主老张", "青衣居士")

        // 单机视角：local 1/2 依次为 peers[0]/peers[1]，缺昵称时使用默认名
        assertEquals(me, OnlineSeatMapper.seatDisplayName(0, false, false, me, peers))
        assertEquals("房主老张", OnlineSeatMapper.seatDisplayName(1, false, false, me, peers))
        assertEquals("青衣居士", OnlineSeatMapper.seatDisplayName(2, false, false, me, peers))
        assertEquals("竹林散人", OnlineSeatMapper.seatDisplayName(1, false, false, me, emptyList()))
        assertEquals("青衣居士", OnlineSeatMapper.seatDisplayName(2, false, false, me, emptyList()))

        // 房主视角：本地席位即房主席位，1=远端真人、2=房主侧补位 AI
        assertEquals(me, OnlineSeatMapper.seatDisplayName(0, true, true, me, peers))
        assertEquals("房主老张", OnlineSeatMapper.seatDisplayName(1, true, true, me, peers))
        assertEquals("青衣居士", OnlineSeatMapper.seatDisplayName(2, true, true, me, peers))

        // 客户端视角：local 0=自己，local 1=房主侧补位 AI(房主席位 2)，local 2=房主真人(房主席位 0)
        assertEquals(me, OnlineSeatMapper.seatDisplayName(0, true, false, me, peers))
        assertEquals("青衣居士", OnlineSeatMapper.seatDisplayName(1, true, false, me, peers))
        assertEquals("房主老张", OnlineSeatMapper.seatDisplayName(2, true, false, me, peers))
        // 客户端 peers 通常仅含房主昵称：右座必须是补位 AI，不能误显示房主昵称
        assertEquals("青衣居士", OnlineSeatMapper.seatDisplayName(1, true, false, me, listOf("房主老张")))
        assertEquals("房主老张", OnlineSeatMapper.seatDisplayName(2, true, false, me, listOf("房主老张")))
        assertEquals("房主", OnlineSeatMapper.seatDisplayName(2, true, false, me, emptyList()))
        assertEquals("青衣居士", OnlineSeatMapper.seatDisplayName(1, true, false, me, emptyList()))
        // 自定义默认昵称生效
        assertEquals("左座默认", OnlineSeatMapper.seatDisplayName(1, false, false, me, emptyList(), "左座默认", "右座默认"))
        assertEquals("右座默认", OnlineSeatMapper.seatDisplayName(1, true, false, me, emptyList(), "左座默认", "右座默认"))
    }
}
