package com.ncxiaofeng.queming

import kotlin.math.floor

/** 单机牌局断点存档的 JSON schema 版本；不兼容版本一律安全丢弃。 */
const val CURRENT_SCHEMA_VERSION = 1

/** 三类单机牌局快照的公共契约。 */
sealed class GameCheckpoint {
    abstract val schemaVersion: Int
    abstract val mode: String
    abstract val savedAtMs: Long
}

/** 斗地主三模式与跑得快的核心牌局断点。 */
data class CardCheckpoint(
    override val schemaVersion: Int,
    override val mode: String,
    override val savedAtMs: Long,
    val hands: List<List<PlayingCard>>,
    val dipai: List<PlayingCard>,
    val phase: String,
    val landlord: Int,
    val turn: Int,
    val baseScore: Int,
    val multiplier: Int,
    val laiziRank: Int?,
    val lastCombo: CardCombo?,
    val lastPlayer: Int,
    val passCount: Int,
    val playedCards: List<List<PlayingCard>?>,
    val passedFlags: List<Boolean>,
    val firstPdk: Boolean,
    val seenCounts: List<Int>,
    val playCounts: List<Int>,
    val myBombsPlayed: Int,
    val mingpai: Boolean,
    val bidScore: Int = 0,
    val autoPlay: Boolean = false,
    // 叫分/加倍状态机字段：均带默认值，旧版 schemaVersion=1 存档缺失时安全回退
    val bidStartSeat: Int = 0,
    val highestBid: Int = 0,
    val highestBidder: Int = -1,
    val bidsTaken: Int = 0,
    val seatBids: List<Int> = listOf(-1, -1, -1),
    val doubledCount: Int = 0,
    val seatDoubles: List<Int> = listOf(0, 0, 0),
    val winningBid: Int = 0,
    val mingpaiMultiplier: Int = 1
) : GameCheckpoint()

/** 川麻 / 红中 / 广麻的核心牌局断点。 */
data class MahjongCheckpoint(
    override val schemaVersion: Int,
    override val mode: String,
    override val savedAtMs: Long,
    val wall: List<MjTile>,
    val hands: List<List<MjTile>>,
    val melds: List<List<MjMeld>>,
    val discards: List<List<MjTile>>,
    val que: List<String?>,
    val phase: String,
    val turn: Int,
    val laiziCode: String?,
    val winners: List<Int>,
    val lastDiscardSeat: Int,
    val swapSelectedIds: List<Int> = emptyList(),
    val pendingTile: MjTile? = null,
    val pendingSeat: Int = -1,
    val pendingCanHu: Boolean = false,
    val pendingCanPong: Boolean = false,
    val pendingCanKong: Boolean = false,
    val pendingChiOptions: List<Pair<MjTile, MjTile>> = emptyList()
) : GameCheckpoint()

/** 欢乐炸金花的核心牌局断点。 */
data class ZjhCheckpoint(
    override val schemaVersion: Int,
    override val mode: String,
    override val savedAtMs: Long,
    val hands: List<List<PlayingCard>>,
    val bets: List<Int>,
    val looked: List<Boolean>,
    val folded: List<Boolean>,
    val pot: Int,
    val unitBet: Int,
    val round: Int,
    val log: String = ""
) : GameCheckpoint()

/** 经典掼蛋 4 人 2v2 升级赛的核心牌局断点。 */
data class GuandanCheckpoint(
    override val schemaVersion: Int,
    override val mode: String,
    override val savedAtMs: Long,
    val levelRank: Int,
    val teamLevels: List<Int>,
    val hands: List<List<PlayingCard>>,
    val playedCards: List<List<PlayingCard>?>,
    val passedFlags: List<Boolean>,
    val finishOrder: List<Int> = emptyList(),
    val turn: Int = 0,
    val lastPlayer: Int = -1,
    val phase: String = "playing"
) : GameCheckpoint()

/**
 * 纯 Kotlin 轻量 JSON 编解码器：不依赖 org.json / android.*，可在本地 JVM 单测中完整往返。
 * 任何损坏、缺字段、版本不兼容或未知玩法的输入都安全返回 null，绝不抛出未捕获异常。
 */
object SessionCheckpointCodec {
    private const val TYPE_CARD = "card"
    private const val TYPE_MAHJONG = "mahjong"
    private const val TYPE_ZJH = "zjh"
    private const val TYPE_GUANDAN = "guandan"
    private const val MAX_DEPTH = 64

    private val CARD_MODES = setOf("ddz-classic", "ddz-laizi", "ddz-noshuffle", "pdk-classic")
    private val MAHJONG_MODES = setOf("mj-sichuan", "mj-guangdong", "mj-hongzhong")
    private val ZJH_MODES = setOf("zjh-classic")
    private val GUANDAN_MODES = setOf("gd-classic")

    private class BadJson(message: String = "invalid checkpoint json") : Exception(message)

    fun encode(cp: GameCheckpoint): String = serialize(cp.toJsonMap())

    fun decode(json: String): GameCheckpoint? {
        return try {
            val root = JsonReader(json).parse().asObj()
            val version = root.reqInt("schemaVersion")
            if (version != CURRENT_SCHEMA_VERSION) return null
            val mode = root.reqStr("mode")
            val savedAtMs = root.reqLong("savedAtMs")
            val declaredType = root.optStr("type")
            when (mode) {
                in CARD_MODES -> {
                    if (declaredType != null && declaredType != TYPE_CARD) null
                    else decodeCard(root, version, mode, savedAtMs)
                }
                in MAHJONG_MODES -> {
                    if (declaredType != null && declaredType != TYPE_MAHJONG) null
                    else decodeMahjong(root, version, mode, savedAtMs)
                }
                in ZJH_MODES -> {
                    if (declaredType != null && declaredType != TYPE_ZJH) null
                    else decodeZjh(root, version, mode, savedAtMs)
                }
                in GUANDAN_MODES -> {
                    if (declaredType != null && declaredType != TYPE_GUANDAN) null
                    else decodeGuandan(root, version, mode, savedAtMs)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    // ==================== 编码 ====================

    private fun GameCheckpoint.toJsonMap(): Map<String, Any?> = when (this) {
        is CardCheckpoint -> linkedMapOf(
            "schemaVersion" to schemaVersion,
            "mode" to mode,
            "savedAtMs" to savedAtMs,
            "type" to TYPE_CARD,
            "hands" to hands.map { seat -> seat.map(::cardMap) },
            "dipai" to dipai.map(::cardMap),
            "phase" to phase,
            "landlord" to landlord,
            "turn" to turn,
            "baseScore" to baseScore,
            "multiplier" to multiplier,
            "laiziRank" to laiziRank,
            "lastCombo" to lastCombo?.let(::comboMap),
            "lastPlayer" to lastPlayer,
            "passCount" to passCount,
            "playedCards" to playedCards.map { seat -> seat?.map(::cardMap) },
            "passedFlags" to passedFlags,
            "firstPdk" to firstPdk,
            "seenCounts" to seenCounts,
            "playCounts" to playCounts,
            "myBombsPlayed" to myBombsPlayed,
            "mingpai" to mingpai,
            "bidScore" to bidScore,
            "autoPlay" to autoPlay,
            "bidStartSeat" to bidStartSeat,
            "highestBid" to highestBid,
            "highestBidder" to highestBidder,
            "bidsTaken" to bidsTaken,
            "seatBids" to seatBids,
            "doubledCount" to doubledCount,
            "seatDoubles" to seatDoubles,
            "winningBid" to winningBid,
            "mingpaiMultiplier" to mingpaiMultiplier
        )
        is MahjongCheckpoint -> linkedMapOf(
            "schemaVersion" to schemaVersion,
            "mode" to mode,
            "savedAtMs" to savedAtMs,
            "type" to TYPE_MAHJONG,
            "wall" to wall.map(::tileMap),
            "hands" to hands.map { seat -> seat.map(::tileMap) },
            "melds" to melds.map { seat -> seat.map(::meldMap) },
            "discards" to discards.map { seat -> seat.map(::tileMap) },
            "que" to que,
            "phase" to phase,
            "turn" to turn,
            "laiziCode" to laiziCode,
            "winners" to winners,
            "lastDiscardSeat" to lastDiscardSeat,
            "swapSelectedIds" to swapSelectedIds,
            "pendingTile" to pendingTile?.let(::tileMap),
            "pendingSeat" to pendingSeat,
            "pendingCanHu" to pendingCanHu,
            "pendingCanPong" to pendingCanPong,
            "pendingCanKong" to pendingCanKong,
            "pendingChiOptions" to pendingChiOptions.map { (a, b) -> listOf(tileMap(a), tileMap(b)) }
        )
        is ZjhCheckpoint -> linkedMapOf(
            "schemaVersion" to schemaVersion,
            "mode" to mode,
            "savedAtMs" to savedAtMs,
            "type" to TYPE_ZJH,
            "hands" to hands.map { seat -> seat.map(::cardMap) },
            "bets" to bets,
            "looked" to looked,
            "folded" to folded,
            "pot" to pot,
            "unitBet" to unitBet,
            "round" to round,
            "log" to log
        )
        is GuandanCheckpoint -> linkedMapOf(
            "schemaVersion" to schemaVersion,
            "mode" to mode,
            "savedAtMs" to savedAtMs,
            "type" to TYPE_GUANDAN,
            "levelRank" to levelRank,
            "teamLevels" to teamLevels,
            "hands" to hands.map { seat -> seat.map(::cardMap) },
            "playedCards" to playedCards.map { seat -> seat?.map(::cardMap) },
            "passedFlags" to passedFlags,
            "finishOrder" to finishOrder,
            "turn" to turn,
            "lastPlayer" to lastPlayer,
            "phase" to phase
        )
    }

    private fun cardMap(c: PlayingCard) = linkedMapOf<String, Any?>(
        "id" to c.id, "rank" to c.rank, "suit" to c.suit, "red" to c.isRed
    )

    private fun comboMap(c: CardCombo) = linkedMapOf<String, Any?>(
        "type" to c.type, "main" to c.main, "len" to c.len, "label" to c.label
    )

    private fun tileMap(t: MjTile) = linkedMapOf<String, Any?>(
        "id" to t.id, "suit" to t.suit, "v" to t.v, "code" to t.code
    )

    private fun meldMap(m: MjMeld) = linkedMapOf<String, Any?>(
        "type" to m.type, "tiles" to m.tiles.map(::tileMap)
    )

    // ==================== 解码 ====================

    private fun decodeCard(
        root: Map<String, Any?>, version: Int, mode: String, savedAtMs: Long
    ): CardCheckpoint {
        val hands = root.req("hands").asArr().map { it.asArr().cards() }
        requireExactly(3, hands.size, "hands")
        val playedCards = root.req("playedCards").asArr().map { seat ->
            if (seat == null) null else seat.asArr().cards()
        }
        requireExactly(3, playedCards.size, "playedCards")
        val passedFlags = root.req("passedFlags").asArr().bools()
        requireExactly(3, passedFlags.size, "passedFlags")
        val seenCounts = root.req("seenCounts").asArr().ints()
        requireExactly(18, seenCounts.size, "seenCounts")
        val playCounts = root.req("playCounts").asArr().ints()
        requireExactly(3, playCounts.size, "playCounts")
        return CardCheckpoint(
            schemaVersion = version,
            mode = mode,
            savedAtMs = savedAtMs,
            hands = hands,
            dipai = root.req("dipai").asArr().cards(),
            phase = root.reqStr("phase"),
            landlord = root.reqInt("landlord"),
            turn = root.reqInt("turn"),
            baseScore = root.reqInt("baseScore"),
            multiplier = root.reqInt("multiplier"),
            laiziRank = root.optInt("laiziRank"),
            lastCombo = root.opt("lastCombo")?.let { obj ->
                obj.asObj().run {
                    CardCombo(reqStr("type"), reqDouble("main"), reqInt("len"), reqStr("label"))
                }
            },
            lastPlayer = root.reqInt("lastPlayer"),
            passCount = root.reqInt("passCount"),
            playedCards = playedCards,
            passedFlags = passedFlags,
            firstPdk = root.reqBool("firstPdk"),
            seenCounts = seenCounts,
            playCounts = playCounts,
            myBombsPlayed = root.reqInt("myBombsPlayed"),
            mingpai = root.reqBool("mingpai"),
            bidScore = root.optInt("bidScore") ?: 0,
            autoPlay = root.optBool("autoPlay") ?: false,
            bidStartSeat = root.optInt("bidStartSeat") ?: 0,
            highestBid = root.optInt("highestBid") ?: 0,
            highestBidder = root.optInt("highestBidder") ?: -1,
            bidsTaken = root.optInt("bidsTaken") ?: 0,
            seatBids = root.opt("seatBids")?.asArr()?.ints()?.takeIf { it.size == 3 } ?: listOf(-1, -1, -1),
            doubledCount = root.optInt("doubledCount") ?: 0,
            seatDoubles = root.opt("seatDoubles")?.asArr()?.ints()?.takeIf { it.size == 3 } ?: listOf(0, 0, 0),
            winningBid = root.optInt("winningBid") ?: 0,
            mingpaiMultiplier = root.optInt("mingpaiMultiplier") ?: 1
        )
    }

    private fun decodeMahjong(
        root: Map<String, Any?>, version: Int, mode: String, savedAtMs: Long
    ): MahjongCheckpoint {
        val hands = root.req("hands").asArr().map { it.asArr().tiles() }
        requireExactly(4, hands.size, "hands")
        val melds = root.req("melds").asArr().map { seat ->
            seat.asArr().map { m -> m.asObj().run { MjMeld(reqStr("type"), req("tiles").asArr().tiles()) } }
        }
        requireExactly(4, melds.size, "melds")
        val discards = root.req("discards").asArr().map { it.asArr().tiles() }
        requireExactly(4, discards.size, "discards")
        val que = root.req("que").asArr().map { if (it == null) null else it as? String ?: throw BadJson("bad que") }
        requireExactly(4, que.size, "que")
        return MahjongCheckpoint(
            schemaVersion = version,
            mode = mode,
            savedAtMs = savedAtMs,
            wall = root.req("wall").asArr().tiles(),
            hands = hands,
            melds = melds,
            discards = discards,
            que = que,
            phase = root.reqStr("phase"),
            turn = root.reqInt("turn"),
            laiziCode = root.optStr("laiziCode"),
            winners = root.req("winners").asArr().ints(),
            lastDiscardSeat = root.reqInt("lastDiscardSeat"),
            swapSelectedIds = root.opt("swapSelectedIds")?.asArr()?.ints() ?: emptyList(),
            pendingTile = root.opt("pendingTile")?.let { it.asObj().tile() },
            pendingSeat = root.optInt("pendingSeat") ?: -1,
            pendingCanHu = root.optBool("pendingCanHu") ?: false,
            pendingCanPong = root.optBool("pendingCanPong") ?: false,
            pendingCanKong = root.optBool("pendingCanKong") ?: false,
            pendingChiOptions = root.opt("pendingChiOptions")?.asArr()?.map { pair ->
                val arr = pair.asArr()
                requireExactly(2, arr.size, "pendingChiOptions.entry")
                arr[0].asObj().tile() to arr[1].asObj().tile()
            } ?: emptyList()
        )
    }

    private fun decodeZjh(
        root: Map<String, Any?>, version: Int, mode: String, savedAtMs: Long
    ): ZjhCheckpoint {
        val hands = root.req("hands").asArr().map { it.asArr().cards() }
        requireExactly(3, hands.size, "hands")
        val bets = root.req("bets").asArr().ints()
        requireExactly(3, bets.size, "bets")
        val looked = root.req("looked").asArr().bools()
        requireExactly(3, looked.size, "looked")
        val folded = root.req("folded").asArr().bools()
        requireExactly(3, folded.size, "folded")
        return ZjhCheckpoint(
            schemaVersion = version,
            mode = mode,
            savedAtMs = savedAtMs,
            hands = hands,
            bets = bets,
            looked = looked,
            folded = folded,
            pot = root.reqInt("pot"),
            unitBet = root.reqInt("unitBet"),
            round = root.reqInt("round"),
            log = root.optStr("log") ?: ""
        )
    }

    private fun decodeGuandan(
        root: Map<String, Any?>, version: Int, mode: String, savedAtMs: Long
    ): GuandanCheckpoint {
        val teamLevels = root.req("teamLevels").asArr().ints()
        requireExactly(2, teamLevels.size, "teamLevels")
        val hands = root.req("hands").asArr().map { it.asArr().cards() }
        requireExactly(4, hands.size, "hands")
        val playedCards = root.req("playedCards").asArr().map { seat ->
            if (seat == null) null else seat.asArr().cards()
        }
        requireExactly(4, playedCards.size, "playedCards")
        val passedFlags = root.req("passedFlags").asArr().bools()
        requireExactly(4, passedFlags.size, "passedFlags")
        val finishOrder = root.opt("finishOrder")?.asArr()?.ints() ?: emptyList()
        if (finishOrder.size > 3 || finishOrder.any { it !in 0..3 } || finishOrder.toSet().size != finishOrder.size) {
            throw BadJson("bad finishOrder")
        }
        return GuandanCheckpoint(
            schemaVersion = version,
            mode = mode,
            savedAtMs = savedAtMs,
            levelRank = root.reqInt("levelRank"),
            teamLevels = teamLevels,
            hands = hands,
            playedCards = playedCards,
            passedFlags = passedFlags,
            finishOrder = finishOrder,
            turn = root.optInt("turn") ?: 0,
            lastPlayer = root.optInt("lastPlayer") ?: -1,
            phase = root.optStr("phase") ?: "playing"
        )
    }

    // ==================== 字段读取helpers ====================

    private fun requireExactly(expected: Int, actual: Int, name: String) {
        if (actual != expected) throw BadJson("bad array length for $name")
    }

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asObj(): Map<String, Any?> = this as? Map<String, Any?> ?: throw BadJson("expected object")
    private fun Any?.asArr(): List<Any?> = this as? List<Any?> ?: throw BadJson("expected array")
    private fun Map<String, Any?>.req(key: String): Any? = this[key] ?: throw BadJson("missing $key")
    private fun Map<String, Any?>.opt(key: String): Any? = this[key]
    private fun Map<String, Any?>.reqStr(key: String): String = req(key) as? String ?: throw BadJson("bad string $key")
    private fun Map<String, Any?>.optStr(key: String): String? = opt(key)?.let { it as? String ?: throw BadJson("bad string $key") }
    private fun Map<String, Any?>.reqBool(key: String): Boolean = req(key) as? Boolean ?: throw BadJson("bad bool $key")
    private fun Map<String, Any?>.optBool(key: String): Boolean? = opt(key)?.let { it as? Boolean ?: throw BadJson("bad bool $key") }
    private fun Map<String, Any?>.reqNum(key: String): Number = req(key) as? Number ?: throw BadJson("bad number $key")
    private fun Map<String, Any?>.reqInt(key: String): Int = reqNum(key).intExact()
    private fun Map<String, Any?>.reqLong(key: String): Long = reqNum(key).longExact()
    private fun Map<String, Any?>.reqDouble(key: String): Double = reqNum(key).toDouble()
    private fun Map<String, Any?>.optInt(key: String): Int? = opt(key)?.let { (it as? Number ?: throw BadJson("bad number $key")).intExact() }

    private fun Number.intExact(): Int = when (this) {
        is Int -> this
        is Long -> if (this in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) toInt() else throw BadJson("int overflow")
        is Double -> if (isFinite() && this == floor(this) && this >= Int.MIN_VALUE && this <= Int.MAX_VALUE) toInt() else throw BadJson("bad int")
        else -> throw BadJson("bad int")
    }

    private fun Number.longExact(): Long = when (this) {
        is Long -> this
        is Int -> toLong()
        is Double -> if (isFinite() && this == floor(this)) toLong() else throw BadJson("bad long")
        else -> throw BadJson("bad long")
    }

    private fun List<Any?>.ints(): List<Int> = map { (it as? Number ?: throw BadJson("bad int")).intExact() }
    private fun List<Any?>.bools(): List<Boolean> = map { it as? Boolean ?: throw BadJson("bad bool") }
    private fun List<Any?>.cards(): List<PlayingCard> = map { it.asObj().run {
        PlayingCard(reqInt("id"), reqInt("rank"), reqStr("suit"), reqBool("red"))
    } }
    private fun List<Any?>.tiles(): List<MjTile> = map { it.asObj().tile() }
    private fun Map<String, Any?>.tile(): MjTile = MjTile(reqInt("id"), reqStr("suit"), reqInt("v"), reqStr("code"))

    // ==================== 纯 Kotlin JSON 序列化 / 解析 ====================

    private fun serialize(value: Any?): String {
        val sb = StringBuilder()
        writeValue(sb, value, 0)
        return sb.toString()
    }

    private fun writeValue(sb: StringBuilder, value: Any?, depth: Int) {
        if (depth > MAX_DEPTH) throw BadJson("json too deep")
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is Int, is Long, is Short, is Byte -> sb.append(value.toString())
            is Double -> {
                if (!value.isFinite()) throw BadJson("non-finite double")
                sb.append(value.toString())
            }
            is Float -> {
                val d = value.toDouble()
                if (!d.isFinite()) throw BadJson("non-finite float")
                sb.append(d.toString())
            }
            is String -> writeString(sb, value)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    if (k !is String) throw BadJson("non-string key")
                    if (!first) sb.append(',') else first = false
                    writeString(sb, k)
                    sb.append(':')
                    writeValue(sb, v, depth + 1)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (item in value) {
                    if (!first) sb.append(',') else first = false
                    writeValue(sb, item, depth + 1)
                }
                sb.append(']')
            }
            else -> throw BadJson("unsupported value type")
        }
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') {
                    sb.append("\\u")
                    sb.append(c.code.toString(16).padStart(4, '0'))
                } else sb.append(c)
            }
        }
        sb.append('"')
    }

    private class JsonReader(private val src: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWs()
            val value = readValue(0)
            skipWs()
            if (pos != src.length) throw BadJson("trailing data")
            return value
        }

        private fun readValue(depth: Int): Any? {
            if (depth > MAX_DEPTH) throw BadJson("json too deep")
            skipWs()
            if (pos >= src.length) throw BadJson("unexpected end")
            return when (src[pos]) {
                '{' -> readObject(depth + 1)
                '[' -> readArray(depth + 1)
                '"' -> readString()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> readNumber()
            }
        }

        private fun literal(text: String, value: Any?): Any? {
            if (!src.startsWith(text, pos)) throw BadJson("bad literal")
            pos += text.length
            return value
        }

        private fun readObject(depth: Int): Map<String, Any?> {
            pos++ // '{'
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return out
            }
            while (true) {
                skipWs()
                val key = readString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') throw BadJson("expected colon")
                pos++
                out[key] = readValue(depth)
                skipWs()
                if (pos >= src.length) throw BadJson("unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> { pos++; return out }
                    else -> throw BadJson("expected comma or '}'")
                }
            }
        }

        private fun readArray(depth: Int): List<Any?> {
            pos++ // '['
            val out = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return out
            }
            while (true) {
                out.add(readValue(depth))
                skipWs()
                if (pos >= src.length) throw BadJson("unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> { pos++; return out }
                    else -> throw BadJson("expected comma or ']'")
                }
            }
        }

        private fun readString(): String {
            if (pos >= src.length || src[pos] != '"') throw BadJson("expected string")
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == '"') return sb.toString()
                if (c == '\\') {
                    if (pos >= src.length) throw BadJson("unterminated escape")
                    when (src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) throw BadJson("bad unicode escape")
                            val hex = src.substring(pos, pos + 4)
                            sb.append((hex.toIntOrNull(16) ?: throw BadJson("bad unicode hex")).toChar())
                            pos += 4
                        }
                        else -> throw BadJson("bad escape")
                    }
                } else if (c < ' ') throw BadJson("unescaped control char")
                else sb.append(c)
            }
            throw BadJson("unterminated string")
        }

        private fun readNumber(): Number {
            val start = pos
            if (pos < src.length && src[pos] == '-') pos++
            if (pos >= src.length) throw BadJson("bad number")
            when (src[pos]) {
                '0' -> {
                    pos++
                    if (pos < src.length && src[pos] in '0'..'9') throw BadJson("leading zero")
                }
                in '1'..'9' -> while (pos < src.length && src[pos] in '0'..'9') pos++
                else -> throw BadJson("bad number")
            }
            var floating = false
            if (pos < src.length && src[pos] == '.') {
                floating = true
                pos++
                val ds = pos
                while (pos < src.length && src[pos] in '0'..'9') pos++
                if (pos == ds) throw BadJson("bad fraction")
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                floating = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                val ds = pos
                while (pos < src.length && src[pos] in '0'..'9') pos++
                if (pos == ds) throw BadJson("bad exponent")
            }
            val text = src.substring(start, pos)
            return if (floating) text.toDoubleOrNull() ?: throw BadJson("bad double")
            else text.toLongOrNull() ?: text.toDoubleOrNull() ?: throw BadJson("bad integer")
        }

        private fun skipWs() {
            while (pos < src.length) {
                val c = src[pos]
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++ else break
            }
        }
    }
}
