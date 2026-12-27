package com.ncxiaofeng.queming

/**
 * 纯 Kotlin 联机席位映射与 AI 归属判定（零 Android 依赖，可供 JVM 单测直接引用）。
 *
 * 统一网络协议坐标系为**房主绝对席位**：
 * - 3 人局：0 = 房主，1 = 远端真实玩家，2 = 房主侧补位 AI；
 * - 4 人局（麻将 / 掼蛋）：0 = 房主，1 = 远端真实玩家，2/3 = 房主侧补位 AI。
 *
 * 客户端本地视角则始终是「本地 0 = 自己 = 房主席位 1」，其余座位按
 * `hostToLocal` 顺时针旋转，因此客户端本地 1/2 对应房主侧 AI 与房主。
 */
object OnlineSeatMapper {

    /** 房主绝对席位 -> 指定视角的本地席位；-1 等无效席位原样返回。 */
    fun hostToLocal(hostSeat: Int, isHost: Boolean, seatCount: Int = 3): Int {
        if (hostSeat < 0 || isHost || seatCount < 2) return hostSeat
        return (hostSeat + seatCount - 1) % seatCount
    }

    /** 指定视角的本地席位 -> 房主绝对席位；-1 等无效席位原样返回。 */
    fun localToHost(localSeat: Int, isHost: Boolean, seatCount: Int = 3): Int {
        if (localSeat < 0 || isHost || seatCount < 2) return localSeat
        return (localSeat + 1) % seatCount
    }

    /** 房主坐标系下的下一个轮转席位。 */
    fun nextHostSeat(hostSeat: Int, seatCount: Int = 3): Int {
        if (hostSeat < 0 || seatCount < 2) return hostSeat
        return (hostSeat + 1) % seatCount
    }

    /** 联机时房主是否应驱动该房主席位的本地 AI（仅 >=2 的补位 AI，绝不驱动远端真人 seat 1）。 */
    fun isHostAiSeat(hostSeat: Int, isHost: Boolean, seatCount: Int = 3): Boolean {
        return isHost && hostSeat >= 2 && hostSeat < seatCount
    }

    /** 联机时房主是否正在等待远端真实玩家（房主席位 1）操作。 */
    fun isRemoteHumanSeat(hostSeat: Int, isHost: Boolean, seatCount: Int = 3): Boolean {
        return isHost && hostSeat == 1 && seatCount >= 2
    }

    /** 客户端永不驱动任何本地 AI；所有 AI 均由房主唯一运行并广播权威状态。 */
    @Suppress("UNUSED_PARAMETER")
    fun shouldClientRunAi(isHost: Boolean): Boolean = false

    /**
     * 指定视角本地席位的显示昵称。
     * 联机客户端本地 0 = 自己（房主席位 1），本地 1 = 房主侧补位 AI（房主席位 2），
     * 本地 2 = 房主真人（房主席位 0）；单机/房主视角则本地 1/2 依次为 peers[0]/peers[1]。
     */
    fun seatDisplayName(
        localSeat: Int,
        isOnline: Boolean,
        isHost: Boolean,
        myName: String,
        peers: List<String>,
        defaultSeat1: String = "竹林散人",
        defaultSeat2: String = "青衣居士"
    ): String {
        if (localSeat == 0) return myName
        if (isOnline && !isHost) {
            val hostSeat = localToHost(localSeat, false, 3)
            if (hostSeat == 0) return peers.getOrNull(0) ?: "房主"
            if (hostSeat == 2) return defaultSeat2
        }
        return when (localSeat) {
            1 -> peers.getOrNull(0) ?: defaultSeat1
            else -> peers.getOrNull(1) ?: defaultSeat2
        }
    }

    /**
     * 4 人局掼蛋（2v2）的显示昵称映射。
     *
     * 房主绝对席位 0=房主、1=远端真人、2=房主对家（队友 AI）、3=房主左家（对手 AI）；
     * 客户端本地 0=自己（房主席位 1）、1=房主席位 2、2=自己队友（房主席位 3）、3=房主（房主席位 0）。
     * 客户端仅把 peers[0] 用于左座（房主），其余 AI 席位固定使用国风默认称呼，绝不串台。
     */
    fun seatDisplayName4(
        localSeat: Int,
        isOnline: Boolean,
        isHost: Boolean,
        myName: String,
        peers: List<String>,
        defaultSeat1: String = "墨客",
        defaultSeat2: String = "青衣",
        defaultSeat3: String = "竹隐"
    ): String {
        if (localSeat == 0) return myName
        if (isOnline && !isHost) {
            return when (localToHost(localSeat, false, 4)) {
                0 -> peers.getOrNull(0) ?: "房主"
                2 -> defaultSeat1
                3 -> defaultSeat2
                else -> defaultSeat3
            }
        }
        if (isOnline && isHost) {
            return when (localSeat) {
                1 -> peers.getOrNull(0) ?: defaultSeat1
                2 -> defaultSeat2
                3 -> defaultSeat3
                else -> myName
            }
        }
        return when (localSeat) {
            1 -> peers.getOrNull(0) ?: defaultSeat1
            2 -> peers.getOrNull(1) ?: defaultSeat2
            3 -> peers.getOrNull(2) ?: defaultSeat3
            else -> myName
        }
    }

    /**
     * 炸金花 1v1 比牌目标席位映射：客户端本地目标 -> 房主绝对席位。
     * 客户端本地左座 2（房主真人）映射为房主席位 0；本地右座 1（房主侧补位 AI）映射为房主席位 2。
     */
    fun zjhCompareTargetToHost(localTarget: Int, isHost: Boolean = false, seatCount: Int = 3): Int =
        localToHost(localTarget, isHost, seatCount)

    /** 炸金花 1v1 比牌目标席位映射：房主绝对席位 -> 客户端本地目标。 */
    fun zjhCompareTargetToLocal(hostTarget: Int, isHost: Boolean = false, seatCount: Int = 3): Int =
        hostToLocal(hostTarget, isHost, seatCount)
}
