package com.ncxiaofeng.queming

import java.util.concurrent.CopyOnWriteArrayList

/** 纯 Kotlin 局域网房间信息与蓝牙设备信息，可供 JVM 单测直接引用。 */
data class LanRoomInfo(val hostName: String, val code: String, val ip: String, val modeTitle: String = "")
data class BtDeviceInfo(val name: String, val address: String, val bonded: Boolean)

/**
 * 纯 Kotlin 协议编解码：短房号、UDP 广播帧、mDNS 服务标识。
 * 不依赖任何 Android Framework 类，便于 JVM 单元测试。
 */
object NetProtocol {
    const val UDP_BEACON_PREFIX = "QUEMING|"
    const val NSD_SERVICE_TYPE = "_queming._tcp."
    private const val MAX_IPV4_VALUE = 0xFFFFFFFFL

    /** 严格校验点分十进制 IPv4（每段 0..255，不允许前导空白/符号）。 */
    fun isValidIpv4(ip: String): Boolean {
        val parts = ip.trim().split(".")
        if (parts.size != 4) return false
        return parts.all { part ->
            if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return@all false
            if (part.length > 1 && part[0] == '0') return@all false
            val v = part.toInt()
            v in 0..255
        }
    }

    /** 将合法 IPv4 编码为 base36 短房号；非法输入原样返回（保留历史降级行为）。 */
    fun ipToShortCode(ip: String): String {
        val trimmed = ip.trim()
        if (!isValidIpv4(trimmed)) return trimmed
        val p = trimmed.split(".")
        val v = ((p[0].toLong() and 0xFFL) shl 24) or
            ((p[1].toLong() and 0xFFL) shl 16) or
            ((p[2].toLong() and 0xFFL) shl 8) or
            (p[3].toLong() and 0xFFL)
        return v.toString(36).uppercase().padStart(6, '0')
    }

    /** 解码 6 位短房号为 IPv4，或直接返回合法 IPv4；非法输入返回 null。 */
    fun decodeCodeOrIp(input: String): String? {
        val s = input.trim().uppercase()
        if (s.isEmpty()) return null
        if (s.contains(".")) return if (isValidIpv4(s)) s else null
        // 合法 IPv4 的 base36 短码最多 7 位（255.255.255.255 -> 1Z141Z3）
        if (s.length > 7) return null
        if (!s.all { it in '0'..'9' || it in 'A'..'Z' }) return null
        val v = try {
            s.toLong(36)
        } catch (_: NumberFormatException) {
            return null
        }
        if (v < 0 || v > MAX_IPV4_VALUE) return null
        return "${(v shr 24) and 0xFF}.${(v shr 16) and 0xFF}.${(v shr 8) and 0xFF}.${v and 0xFF}"
    }

    /**
     * 组装 UDP 广播帧：QUEMING|昵称|短房号|IP[|玩法名]（昵称与玩法名中的 '|' 被剔除）。
     * [modeTitle] 为空时保持旧版 4 段格式，向后兼容旧客户端。
     */
    fun formatUdpBeacon(nickname: String, code: String, ip: String, modeTitle: String = ""): String {
        val safe = nickname.replace("|", "")
        val base = "$UDP_BEACON_PREFIX$safe|$code|$ip"
        val title = modeTitle.replace("|", "").trim()
        return if (title.isEmpty()) base else "$base|$title"
    }

    /** 解析 UDP 广播帧，兼容旧版 4 段与新版 5 段（第 5 段为玩法名），非法帧返回 null。 */
    fun parseUdpBeacon(raw: String): LanRoomInfo? {
        if (!raw.startsWith(UDP_BEACON_PREFIX)) return null
        val parts = raw.split("|")
        if (parts.size < 4) return null
        val name = parts[1]
        val code = parts[2]
        val ip = parts[3]
        if (name.isBlank() || code.isBlank() || !isValidIpv4(ip)) return null
        val title = if (parts.size >= 5) parts[4].trim() else ""
        return LanRoomInfo(name, code, ip, title)
    }
}

/**
 * 按连接唯一 ID 登记/绑定/清理在线 peer 标签的状态机。
 * 每条连接独立持有初始标签与昵称；任一连接断开时仅移除该连接对应的条目，
 * 绝不会误删其他仍在线的连接，且全部断开后 [peers] 为空、[isOnline] 为 false。
 */
class PeerRegistry {
    private class Entry(val initialLabel: String, var nickname: String? = null) {
        fun display(): String = nickname ?: initialLabel
    }

    private val entries = LinkedHashMap<String, Entry>()
    val peers = CopyOnWriteArrayList<String>()

    val isOnline: Boolean get() = peers.isNotEmpty()

    @Synchronized
    fun register(connId: String, initialLabel: String) {
        if (connId.isBlank() || initialLabel.isBlank()) return
        entries[connId] = Entry(initialLabel)
        refreshPeers()
    }

    /** 收到 hello / welcome 时把昵称绑定到指定连接；未知连接或空昵称忽略。 */
    @Synchronized
    fun bindNickname(connId: String, nickname: String): Boolean {
        if (nickname.isBlank()) return false
        val entry = entries[connId] ?: return false
        if (entry.nickname == nickname) return true
        entry.nickname = nickname
        refreshPeers()
        return true
    }

    @Synchronized
    fun unregister(connId: String) {
        if (entries.remove(connId) != null) refreshPeers()
    }

    @Synchronized
    fun clear() {
        entries.clear()
        peers.clear()
    }

    @Synchronized
    fun labelOf(connId: String): String? = entries[connId]?.display()

    @Synchronized
    fun size(): Int = entries.size

    private fun refreshPeers() {
        val next = LinkedHashSet<String>()
        for (entry in entries.values) {
            next.add(entry.display())
        }
        peers.clear()
        peers.addAll(next)
    }
}

/**
 * 纯 Kotlin 断线指数退避重连策略：最多 3 次，退避 1000 / 2000 / 4000 ms。
 * 线程安全，可供 JVM 单测直接验证；[cancel] 后立即停止后续重试。
 */
class ReconnectPolicy(val maxAttempts: Int = 3) {
    companion object {
        private const val BASE_DELAY_MS = 1000L
        const val FALLBACK_MESSAGE = "联机已断开，可继续单机或开启托管"
    }

    @Volatile private var used = 0
    @Volatile private var cancelled = false

    val attemptCount: Int get() = used
    val isCancelled: Boolean get() = cancelled
    val isExhausted: Boolean get() = cancelled || used >= maxAttempts

    /** 查询第 [attempt] 次（1-based）重试的退避时延；超限或已取消返回 null。 */
    @Synchronized
    fun nextDelayMs(attempt: Int): Long? {
        if (cancelled || attempt < 1 || attempt > maxAttempts) return null
        return BASE_DELAY_MS shl (attempt - 1)
    }

    /** 消费下一次重试配额并返回应等待的退避时延；取消或耗尽返回 null。 */
    @Synchronized
    fun nextDelayMs(): Long? {
        if (cancelled || used >= maxAttempts) return null
        val next = used + 1
        val delay = nextDelayMs(next) ?: return null
        used = next
        return delay
    }

    @Synchronized
    fun cancel() {
        cancelled = true
    }

    @Synchronized
    fun reset() {
        cancelled = false
        used = 0
    }
}
