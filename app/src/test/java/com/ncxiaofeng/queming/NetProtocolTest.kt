package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetProtocolTest {

    // ==================== 短码编解码 ====================

    @Test
    fun ipToShortCodeMatchesOriginalBase36Algorithm() {
        assertEquals("000000", NetProtocol.ipToShortCode("0.0.0.0"))
        assertEquals("000001", NetProtocol.ipToShortCode("0.0.0.1"))
        assertEquals("1HGE135", NetProtocol.ipToShortCode("192.168.1.1"))
        assertEquals("1Z141Z3", NetProtocol.ipToShortCode("255.255.255.255"))
    }

    @Test
    fun shortCodeRoundTripAcrossBoundaryIps() {
        val ips = listOf(
            "0.0.0.0", "0.0.0.1", "10.0.0.1", "127.0.0.1",
            "172.16.254.3", "192.168.1.1", "192.168.43.207", "255.255.255.254", "255.255.255.255"
        )
        for (ip in ips) {
            val code = NetProtocol.ipToShortCode(ip)
            assertEquals("短码应能还原 IP: $ip", ip, NetProtocol.decodeCodeOrIp(code))
        }
    }

    @Test
    fun decodeCodeOrIpAcceptsLowercaseAndWhitespace() {
        assertEquals("192.168.1.1", NetProtocol.decodeCodeOrIp("  1hge135  "))
        assertEquals("192.168.1.1", NetProtocol.decodeCodeOrIp(" 192.168.1.1 "))
        assertEquals("0.0.0.0", NetProtocol.decodeCodeOrIp("000000"))
        assertEquals("37.45.31.246", NetProtocol.decodeCodeOrIp("ABCD12"))
    }

    @Test
    fun decodeCodeOrIpRejectsOverflowAndIllegalCharacters() {
        val invalid = listOf(
            "", "   ", "ZZZZZZZ", "1Z141Z4", "00000000000",
            "!!!!!!", "12-34", "+12345", "1.2.3.999",
            "1.2.3", "1.2.3.4.5", "1.2.3.-1", "999.0.0.1", "a.b.c.d", "...."
        )
        for (input in invalid) {
            assertNull("非法输入应返回 null: '$input'", NetProtocol.decodeCodeOrIp(input))
        }
    }

    @Test
    fun ipToShortCodeFallsBackToOriginalOnInvalidIp() {
        assertEquals("999.1.1.1", NetProtocol.ipToShortCode("999.1.1.1"))
        assertEquals("1.2.3", NetProtocol.ipToShortCode("1.2.3"))
        assertEquals("bad-ip", NetProtocol.ipToShortCode("  bad-ip  "))
    }

    @Test
    fun isValidIpv4ChecksOctetBoundsAndLeadingZeros() {
        assertTrue(NetProtocol.isValidIpv4("192.168.0.255"))
        assertTrue(NetProtocol.isValidIpv4("0.0.0.0"))
        assertFalse(NetProtocol.isValidIpv4("256.0.0.1"))
        assertFalse(NetProtocol.isValidIpv4("001.2.3.4"))
        assertFalse(NetProtocol.isValidIpv4("192.168.1."))
        assertFalse(NetProtocol.isValidIpv4(""))
    }

    // ==================== UDP 广播帧 ====================

    @Test
    fun formatAndParseUdpBeaconRoundTrip() {
        val code = NetProtocol.ipToShortCode("192.168.1.1")
        val frame = NetProtocol.formatUdpBeacon("小雀", code, "192.168.1.1")
        assertEquals("QUEMING|小雀|1HGE135|192.168.1.1", frame)
        val room = NetProtocol.parseUdpBeacon(frame)
        assertEquals(LanRoomInfo("小雀", code, "192.168.1.1"), room)
    }

    @Test
    fun formatUdpBeaconStripsPipeFromNickname() {
        val frame = NetProtocol.formatUdpBeacon("阿|雀|王", "ABC123", "10.0.0.8")
        assertEquals("QUEMING|阿雀王|ABC123|10.0.0.8", frame)
        assertEquals("阿雀王", NetProtocol.parseUdpBeacon(frame)?.hostName)
    }

    @Test
    fun parseUdpBeaconRejectsMalformedFrames() {
        val invalid = listOf(
            "", "HELLO|小雀|ABC123|192.168.1.1", "QUEMING|小雀|ABC123",
            "QUEMING||ABC123|192.168.1.1", "QUEMING|小雀||192.168.1.1",
            "QUEMING|小雀|ABC123|999.168.1.1", "QUEMING|小雀|ABC123|not-an-ip"
        )
        for (frame in invalid) {
            assertNull("非法广播帧应返回 null: '$frame'", NetProtocol.parseUdpBeacon(frame))
        }
    }

    @Test
    fun formatUdpBeaconWithModeTitleAppendsFifthSegment() {
        val frame = NetProtocol.formatUdpBeacon("小雀", "1HGE135", "192.168.1.1", "经典三人斗地主")
        assertEquals("QUEMING|小雀|1HGE135|192.168.1.1|经典三人斗地主", frame)
        // 3 参旧调用仍生成 4 段格式
        assertEquals("QUEMING|小雀|1HGE135|192.168.1.1", NetProtocol.formatUdpBeacon("小雀", "1HGE135", "192.168.1.1"))
        assertEquals("QUEMING|小雀|1HGE135|192.168.1.1", NetProtocol.formatUdpBeacon("小雀", "1HGE135", "192.168.1.1", ""))
    }

    @Test
    fun parseUdpBeaconWithModeTitleRoundTrip() {
        val frame = NetProtocol.formatUdpBeacon("阿雀", "ABCD12", "10.0.0.8", "四川血战到底")
        assertEquals(frame, "QUEMING|阿雀|ABCD12|10.0.0.8|四川血战到底")
        assertEquals(LanRoomInfo("阿雀", "ABCD12", "10.0.0.8", "四川血战到底"), NetProtocol.parseUdpBeacon(frame))
        // 3 参构造保持 modeTitle = "" 的向后兼容
        assertEquals(LanRoomInfo("阿雀", "ABCD12", "10.0.0.8"), NetProtocol.parseUdpBeacon("QUEMING|阿雀|ABCD12|10.0.0.8"))
    }

    @Test
    fun formatUdpBeaconStripsPipeFromModeTitle() {
        val frame = NetProtocol.formatUdpBeacon("阿|雀", "ABC123", "10.0.0.8", "斗地主|不洗牌")
        assertEquals("QUEMING|阿雀|ABC123|10.0.0.8|斗地主不洗牌", frame)
        val room = NetProtocol.parseUdpBeacon(frame)
        assertEquals("阿雀", room?.hostName)
        assertEquals("斗地主不洗牌", room?.modeTitle)
    }

    @Test
    fun parseUdpBeaconSupportsLegacyFourSegmentAndBlankModeTitle() {
        val legacy = NetProtocol.parseUdpBeacon("QUEMING|老K|1HGE135|192.168.1.1")
        assertEquals(LanRoomInfo("老K", "1HGE135", "192.168.1.1", ""), legacy)
        assertEquals("", legacy?.modeTitle)
        val blankTitle = NetProtocol.parseUdpBeacon("QUEMING|老K|1HGE135|192.168.1.1|  ")
        assertEquals(LanRoomInfo("老K", "1HGE135", "192.168.1.1", ""), blankTitle)
        val withTitle = NetProtocol.parseUdpBeacon("QUEMING|老K|1HGE135|192.168.1.1|  经典跑得快  ")
        assertEquals("经典跑得快", withTitle?.modeTitle)
    }

    @Test
    fun parseUdpBeaconWithModeTitleRejectsInvalidBaseFields() {
        val invalid = listOf(
            "QUEMING||ABC123|192.168.1.1|经典三人斗地主",
            "QUEMING|小雀||192.168.1.1|经典三人斗地主",
            "QUEMING|小雀|ABC123|999.168.1.1|经典三人斗地主",
            "HELLO|小雀|ABC123|192.168.1.1|经典三人斗地主"
        )
        for (frame in invalid) {
            assertNull("非法带玩法名广播帧应返回 null: '$frame'", NetProtocol.parseUdpBeacon(frame))
        }
    }

    // ==================== PeerRegistry 连接状态机 ====================

    @Test
    fun registerBindsInitialLabelPerConnection() {
        val reg = PeerRegistry()
        reg.register("c1", "📡 192.168.1.2")
        reg.register("c2", "🔵 蓝牙牌友")
        assertEquals(2, reg.size())
        assertEquals(listOf("📡 192.168.1.2", "🔵 蓝牙牌友"), reg.peers.toList())
        assertTrue(reg.isOnline)
    }

    @Test
    fun helloAndWelcomeBindNicknameToExactConnId() {
        val reg = PeerRegistry()
        reg.register("lan-a", "📡 192.168.1.2")
        reg.register("bt-b", "🔵 蓝牙牌友")

        assertTrue(reg.bindNickname("lan-a", "阿雀"))
        assertTrue(reg.bindNickname("bt-b", "老K"))
        assertEquals(listOf("阿雀", "老K"), reg.peers.toList())
        assertEquals("阿雀", reg.labelOf("lan-a"))
        assertEquals("老K", reg.labelOf("bt-b"))
        assertTrue(reg.isOnline)
    }

    @Test
    fun disconnectRemovesOnlyThatConnectionLabelAndNickname() {
        val reg = PeerRegistry()
        reg.register("c1", "📡 192.168.1.2")
        reg.register("c2", "📡 192.168.1.3")
        reg.register("c3", "🔵 蓝牙牌友")
        reg.bindNickname("c1", "阿雀")
        reg.bindNickname("c2", "小凤")
        reg.bindNickname("c3", "老K")

        // 模拟 c2 正常 EOF / 异常 I/O 断开后的 finally 清理
        reg.unregister("c2")
        assertEquals(listOf("阿雀", "老K"), reg.peers.toList())
        assertNull(reg.labelOf("c2"))
        assertTrue(reg.isOnline)

        reg.unregister("c1")
        assertEquals(listOf("老K"), reg.peers.toList())
        reg.unregister("c3")
        assertTrue(reg.peers.isEmpty())
        assertFalse(reg.isOnline)
    }

    @Test
    fun duplicateNicknameOnDifferentConnectionsNeverOrphansOtherPeer() {
        val reg = PeerRegistry()
        reg.register("c1", "📡 192.168.1.2")
        reg.register("c2", "🔵 同名牌友")
        reg.bindNickname("c1", "雅客")
        reg.bindNickname("c2", "雅客")

        assertEquals(listOf("雅客"), reg.peers.toList())
        assertEquals(2, reg.size())

        reg.unregister("c2")
        // c1 仍在线，同名标签必须保留，不可被误删
        assertEquals(listOf("雅客"), reg.peers.toList())
        assertTrue(reg.isOnline)

        reg.unregister("c1")
        assertTrue(reg.peers.isEmpty())
        assertFalse(reg.isOnline)
    }

    @Test
    fun bindNicknameIgnoresUnknownConnIdAndBlankName() {
        val reg = PeerRegistry()
        reg.register("c1", "📡 192.168.1.2")
        assertFalse(reg.bindNickname("ghost", "幽灵节点"))
        assertFalse(reg.bindNickname("c1", "  "))
        assertEquals(listOf("📡 192.168.1.2"), reg.peers.toList())
        reg.unregister("ghost")
        assertEquals(1, reg.size())
    }

    @Test
    fun clearResetsAllConnectionsAndOnlineState() {
        val reg = PeerRegistry()
        reg.register("c1", "📡 192.168.1.2")
        reg.register("c2", "🔵 蓝牙牌友")
        reg.bindNickname("c1", "阿雀")
        reg.clear()
        assertTrue(reg.peers.isEmpty())
        assertFalse(reg.isOnline)
        assertEquals(0, reg.size())
    }
}
