package com.ncxiaofeng.queming

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * 单步动作：严格打包为 4 字节 Int —— seat(2bit) + actionCode(6bit) + payloadCode(24bit)。
 * payloadCode 可承载牌型/张数/点数、麻将牌码、叫分/加注倍数等简明摘要。
 */
data class ReplayStep(val seat: Int, val actionCode: Int, val payloadCode: Int)

/** 一局牌谱：头部为固定紧凑二进制，步进流每步仅 4 字节。 */
data class ReplayRecord(
    val version: Int = 1,
    val modeCode: Int,
    val timestampMs: Long,
    val won: Boolean,
    val delta: Int,
    val summary: String,
    val steps: List<ReplayStep>
)

/**
 * 《雀鸣》纯 Kotlin 紧凑二进制牌谱编解码器（零 android.* / org.json 依赖，可直接 JVM 单测）。
 *
 * 二进制布局（小端序）：
 *   magic "QMRP"(4) | version(1) | modeCode(1) | flags(1) | stepCount(2 unsigned)
 *   timestampMs(8) | delta(4) | summaryLen(2 unsigned) | UTF-8 summary(summaryLen)
 *   stepCount * 4 字节步进流
 */
object ReplayCodec {
    const val VERSION = 1
    private const val HEADER_SIZE = 23
    private const val STEP_SIZE = 4
    private const val FLAG_WON = 0x01
    private val MAGIC = byteArrayOf('Q'.code.toByte(), 'M'.code.toByte(), 'R'.code.toByte(), 'P'.code.toByte())

    // 全部 9 大玩法与 GAME_CATALOG 顺序一一对应
    const val MODE_DDZ_CLASSIC = 1
    const val MODE_DDZ_LAIZI = 2
    const val MODE_DDZ_NOSHUFFLE = 3
    const val MODE_MJ_SICHUAN = 4
    const val MODE_MJ_GUANGDONG = 5
    const val MODE_MJ_HONGZHONG = 6
    const val MODE_PDK_CLASSIC = 7
    const val MODE_ZJH_CLASSIC = 8
    const val MODE_GD_CLASSIC = 9

    // 动作码（6 bit，0..63）
    const val ACTION_PASS = 0
    const val ACTION_PLAY = 1
    const val ACTION_BID = 2
    const val ACTION_DOUBLE = 3
    const val ACTION_DISCARD = 4
    const val ACTION_CHI = 5
    const val ACTION_PONG = 6
    const val ACTION_KONG = 7
    const val ACTION_HU = 8
    const val ACTION_SELF_DRAW_HU = 9
    const val ACTION_ROB_KONG_HU = 10
    const val ACTION_LOOK = 11
    const val ACTION_CALL = 12
    const val ACTION_RAISE = 13
    const val ACTION_COMPARE = 14
    const val ACTION_FOLD = 15
    const val ACTION_SHOWDOWN = 16
    const val ACTION_TRIBUTE = 17
    const val ACTION_AN_KONG = 18
    const val ACTION_BU_KONG = 19
    const val ACTION_DINGQUE = 20
    const val ACTION_MINGPAI = 21
    const val ACTION_WIN = 22
    const val ACTION_LOSE = 23

    // 斗地主 / 跑得快牌型码（与 CardCombo.type 一一对应）
    private const val CARD_SINGLE = 0
    private const val CARD_PAIR = 1
    private const val CARD_TRIPLE = 2
    private const val CARD_TRIPLE1 = 3
    private const val CARD_TRIPLE2 = 4
    private const val CARD_STRAIGHT = 5
    private const val CARD_PAIR_STRAIGHT = 6
    private const val CARD_PLANE = 7
    private const val CARD_PLANE1 = 8
    private const val CARD_PLANE2 = 9
    private const val CARD_FOUR2 = 10
    private const val CARD_BOMB = 11
    private const val CARD_ROCKET = 12
    private const val CARD_PLANE_TAIL = 13

    private val CARD_COMBO_CODES = mapOf(
        "single" to CARD_SINGLE,
        "pair" to CARD_PAIR,
        "triple" to CARD_TRIPLE,
        "triple1" to CARD_TRIPLE1,
        "triple2" to CARD_TRIPLE2,
        "straight" to CARD_STRAIGHT,
        "pairStraight" to CARD_PAIR_STRAIGHT,
        "plane" to CARD_PLANE,
        "plane1" to CARD_PLANE1,
        "plane2" to CARD_PLANE2,
        "four2" to CARD_FOUR2,
        "bomb" to CARD_BOMB,
        "rocket" to CARD_ROCKET,
        "planeTail" to CARD_PLANE_TAIL
    )

    private val CARD_COMBO_NAMES = arrayOf(
        "单张", "对子", "三张", "三带一", "三带二", "顺子", "连对",
        "飞机", "飞机带单", "飞机带对", "四带二", "炸弹", "王炸", "飞机带翅膀"
    )

    // 掼蛋牌型码（与 GuandanComboType 顺序一一对应）
    private val GUANDAN_COMBO_NAMES = arrayOf(
        "单张", "对子", "三张", "三带二", "顺子", "木板", "钢板", "炸弹", "同花顺", "四大天王"
    )

    fun modeIdToCode(modeId: String): Int = when (modeId) {
        "ddz-classic" -> MODE_DDZ_CLASSIC
        "ddz-laizi" -> MODE_DDZ_LAIZI
        "ddz-noshuffle" -> MODE_DDZ_NOSHUFFLE
        "mj-sichuan" -> MODE_MJ_SICHUAN
        "mj-guangdong" -> MODE_MJ_GUANGDONG
        "mj-hongzhong" -> MODE_MJ_HONGZHONG
        "pdk-classic" -> MODE_PDK_CLASSIC
        "zjh-classic" -> MODE_ZJH_CLASSIC
        "gd-classic" -> MODE_GD_CLASSIC
        else -> 0
    }

    fun modeCodeToTitle(code: Int): String = when (code) {
        MODE_DDZ_CLASSIC -> "经典三人斗地主"
        MODE_DDZ_LAIZI -> "天地癞子斗地主"
        MODE_DDZ_NOSHUFFLE -> "不洗牌·炸弹场"
        MODE_MJ_SICHUAN -> "四川血战到底"
        MODE_MJ_GUANGDONG -> "广东推倒胡"
        MODE_MJ_HONGZHONG -> "红中癞子麻将"
        MODE_PDK_CLASSIC -> "经典跑得快"
        MODE_ZJH_CLASSIC -> "欢乐炸金花"
        MODE_GD_CLASSIC -> "经典掼蛋"
        else -> "未知玩法"
    }

    /** seat(2) << 30 | actionCode(6) << 24 | payloadCode(24) */
    fun packStep(step: ReplayStep): Int =
        ((step.seat and 0x3) shl 30) or
            ((step.actionCode and 0x3F) shl 24) or
            (step.payloadCode and 0xFFFFFF)

    fun unpackStep(raw: Int): ReplayStep = ReplayStep(
        seat = (raw ushr 30) and 0x3,
        actionCode = (raw ushr 24) and 0x3F,
        payloadCode = raw and 0xFFFFFF
    )

    /** 通用出牌摘要：牌型码(8bit) + 张数(6bit) + 主点数(10bit)，共 24bit。 */
    fun encodePlayPayload(comboType: Int, cardCount: Int, rank: Int): Int =
        ((comboType and 0xFF) shl 16) or ((cardCount and 0x3F) shl 10) or (rank and 0x3FF)

    fun playPayloadType(payload: Int): Int = (payload ushr 16) and 0xFF
    fun playPayloadCount(payload: Int): Int = (payload ushr 10) and 0x3F
    fun playPayloadRank(payload: Int): Int = payload and 0x3FF

    /** 将 CardCombo.type 映射为牌型码；未知牌型回落到 0xFF。 */
    fun cardComboCode(type: String): Int = CARD_COMBO_CODES[type] ?: 0xFF

    /** 将 GuandanComboType 映射为牌型码。 */
    fun guandanComboCode(type: GuandanComboType): Int = type.ordinal and 0xFF

    /** 将麻将牌码（如 wan_5 / tiao_2 / tong_9 / zi_5）压入 24bit：suit(8) << 8 | v(8)。 */
    fun encodeMjTile(code: String): Int {
        val parts = code.split('_')
        if (parts.size != 2) return 0
        val suit = when (parts[0]) {
            "wan" -> 1; "tiao" -> 2; "tong" -> 3; "zi" -> 4; else -> 0
        }
        val v = parts[1].toIntOrNull() ?: 0
        return (suit shl 8) or (v and 0xFF)
    }

    private fun mjTileLabel(payload: Int): String {
        val suit = (payload ushr 8) and 0xFF
        val v = payload and 0xFF
        if (v < 1 || v > 9) return "牌"
        val cnNum = arrayOf("", "一", "二", "三", "四", "五", "六", "七", "八", "九")
        return when (suit) {
            1 -> "${cnNum[v]}万"
            2 -> "${v}条"
            3 -> "${v}筒"
            4 -> when (v) {
                1 -> "东"; 2 -> "南"; 3 -> "西"; 4 -> "北"
                5 -> "中"; 6 -> "发"; 7 -> "白"
                else -> "字牌"
            }
            else -> "牌"
        }
    }

    fun encode(record: ReplayRecord): ByteArray {
        val summaryBytes = safeTruncateUtf8(record.summary.toByteArray(StandardCharsets.UTF_8), 0xFFFF)
        val stepCount = record.steps.size.coerceIn(0, 0xFFFF)
        val out = ByteArray(HEADER_SIZE + summaryBytes.size + stepCount * STEP_SIZE)
        System.arraycopy(MAGIC, 0, out, 0, 4)
        out[4] = (record.version and 0xFF).toByte()
        out[5] = (record.modeCode and 0xFF).toByte()
        out[6] = (if (record.won) FLAG_WON else 0).toByte()
        putU16(out, 7, stepCount)
        putI64(out, 9, record.timestampMs)
        putI32(out, 17, record.delta)
        putU16(out, 21, summaryBytes.size)
        System.arraycopy(summaryBytes, 0, out, HEADER_SIZE, summaryBytes.size)
        var off = HEADER_SIZE + summaryBytes.size
        for (i in 0 until stepCount) {
            putI32(out, off, packStep(record.steps[i]))
            off += STEP_SIZE
        }
        return out
    }

    /** 任何魔数错误、版本不兼容、长度截断或非法内容一律安全返回 null，绝不抛未捕获异常。 */
    fun decode(bytes: ByteArray): ReplayRecord? {
        return try {
            if (bytes.size < HEADER_SIZE) return null
            for (i in 0..3) if (bytes[i] != MAGIC[i]) return null
            val version = bytes[4].toInt() and 0xFF
            if (version != VERSION) return null
            val modeCode = bytes[5].toInt() and 0xFF
            if (modeCode !in 1..9) return null
            val flags = bytes[6].toInt() and 0xFF
            if (flags and 0xFE != 0) return null
            val stepCount = getU16(bytes, 7)
            val timestampMs = getI64(bytes, 9)
            val delta = getI32(bytes, 17)
            val summaryLen = getU16(bytes, 21)
            val expected = HEADER_SIZE + summaryLen + stepCount * STEP_SIZE
            if (bytes.size != expected) return null

            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val summary = decoder.decode(ByteBuffer.wrap(bytes, HEADER_SIZE, summaryLen)).toString()
            var off = HEADER_SIZE + summaryLen
            val steps = ArrayList<ReplayStep>(stepCount)
            repeat(stepCount) {
                steps.add(unpackStep(getI32(bytes, off)))
                off += STEP_SIZE
            }
            ReplayRecord(
                version = version,
                modeCode = modeCode,
                timestampMs = timestampMs,
                won = (flags and FLAG_WON) != 0,
                delta = delta,
                summary = summary,
                steps = steps
            )
        } catch (_: Exception) {
            null
        }
    }

    /** 将 4 字节动作还原为人类可读中文步进描述，如「席位1 · 出牌 · 顺子(5张)」。 */
    fun formatStep(modeCode: Int, step: ReplayStep): String {
        val p = step.payloadCode
        val action = when (step.actionCode) {
            ACTION_PASS -> "过牌"
            ACTION_PLAY -> "出牌 · ${playComboName(modeCode, playPayloadType(p))}(${playPayloadCount(p)}张)"
            ACTION_BID -> if (p == 0) "不叫" else "叫${p}分"
            ACTION_DOUBLE -> if (p >= 4) "超级加倍×$p" else "加倍×$p"
            ACTION_DISCARD -> "打出【${mjTileLabel(p)}】"
            ACTION_CHI -> "吃【${mjTileLabel(p)}】"
            ACTION_PONG -> "碰【${mjTileLabel(p)}】"
            ACTION_KONG -> "明杠【${mjTileLabel(p)}】"
            ACTION_AN_KONG -> "暗杠【${mjTileLabel(p)}】"
            ACTION_BU_KONG -> "补杠【${mjTileLabel(p)}】"
            ACTION_HU -> "胡牌【${mjTileLabel(p)}】"
            ACTION_SELF_DRAW_HU -> "自摸胡"
            ACTION_ROB_KONG_HU -> "抢杠胡"
            ACTION_LOOK -> "看牌"
            ACTION_CALL -> if (p == 1) "跟注" else "闷跟"
            ACTION_RAISE -> if (p > 0) "加注至$p" else "加注"
            ACTION_COMPARE -> if (p in 1..3) "与席位${p - 1}比牌" else "比牌"
            ACTION_FOLD -> "弃牌"
            ACTION_SHOWDOWN -> "开牌比牌"
            ACTION_TRIBUTE -> if (p == 1) "还贡" else "进贡"
            ACTION_DINGQUE -> "定缺"
            ACTION_MINGPAI -> "明牌"
            ACTION_WIN -> "本局获胜"
            ACTION_LOSE -> "本局落败"
            else -> "动作${step.actionCode}"
        }
        return "席位${step.seat} · $action"
    }

    private fun playComboName(modeCode: Int, type: Int): String = when (modeCode) {
        MODE_GD_CLASSIC -> GUANDAN_COMBO_NAMES.getOrElse(type) { "牌型" }
        MODE_DDZ_CLASSIC, MODE_DDZ_LAIZI, MODE_DDZ_NOSHUFFLE, MODE_PDK_CLASSIC ->
            CARD_COMBO_NAMES.getOrElse(type) { "牌型" }
        else -> if (type < GUANDAN_COMBO_NAMES.size) GUANDAN_COMBO_NAMES[type] else "牌型"
    }

    private fun safeTruncateUtf8(src: ByteArray, maxLen: Int): ByteArray {
        if (src.size <= maxLen) return src
        var end = maxLen
        while (end > 0 && (src[end].toInt() and 0xC0) == 0x80) end--
        return src.copyOf(end)
    }

    private fun putU16(out: ByteArray, off: Int, v: Int) {
        out[off] = (v and 0xFF).toByte()
        out[off + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    private fun getU16(src: ByteArray, off: Int): Int =
        (src[off].toInt() and 0xFF) or ((src[off + 1].toInt() and 0xFF) shl 8)

    private fun putI32(out: ByteArray, off: Int, v: Int) {
        out[off] = (v and 0xFF).toByte()
        out[off + 1] = ((v ushr 8) and 0xFF).toByte()
        out[off + 2] = ((v ushr 16) and 0xFF).toByte()
        out[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun getI32(src: ByteArray, off: Int): Int =
        (src[off].toInt() and 0xFF) or
            ((src[off + 1].toInt() and 0xFF) shl 8) or
            ((src[off + 2].toInt() and 0xFF) shl 16) or
            ((src[off + 3].toInt() and 0xFF) shl 24)

    private fun putI64(out: ByteArray, off: Int, v: Long) {
        for (i in 0..7) out[off + i] = ((v ushr (i * 8)) and 0xFFL).toByte()
    }

    private fun getI64(src: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0..7) v = v or ((src[off + i].toLong() and 0xFFL) shl (i * 8))
        return v
    }
}
