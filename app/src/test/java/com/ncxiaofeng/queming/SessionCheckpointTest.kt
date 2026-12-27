package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCheckpointTest {

    private fun c(id: Int, rank: Int = id, suit: String = "♠", red: Boolean = false) =
        PlayingCard(id, rank, suit, red)

    private fun t(id: Int, suit: String = "wan", v: Int = id % 9 + 1, code: String = "${suit}_$v") =
        MjTile(id, suit, v, code)

    private fun sampleCard(mode: String = "ddz-laizi") = CardCheckpoint(
        schemaVersion = CURRENT_SCHEMA_VERSION,
        mode = mode,
        savedAtMs = 1766880000123L,
        hands = listOf(
            listOf(c(1, 3, "♠"), c(2, 5, "♥", true), c(3, 15, "♣")),
            listOf(c(4, 7, "♦", true)),
            emptyList()
        ),
        dipai = listOf(c(50, 14, "♠"), c(51, 16, "♠"), c(52, 17, "♥", true)),
        phase = "playing",
        landlord = 0,
        turn = 1,
        baseScore = 200,
        multiplier = 8,
        laiziRank = 9,
        lastCombo = CardCombo("straight", 9.5, 5, "顺子！\"\\ \n\t 9到K"),
        lastPlayer = 0,
        passCount = 1,
        playedCards = listOf(listOf(c(1, 3, "♠"), c(2, 5, "♥", true)), null, emptyList()),
        passedFlags = listOf(false, true, false),
        firstPdk = false,
        seenCounts = IntArray(18) { it * 2 }.toList(),
        playCounts = listOf(3, 1, 0),
        myBombsPlayed = 1,
        mingpai = true,
        bidScore = 3,
        autoPlay = true
    )

    private fun sampleMahjong(mode: String = "mj-sichuan") = MahjongCheckpoint(
        schemaVersion = CURRENT_SCHEMA_VERSION,
        mode = mode,
        savedAtMs = 1766880000456L,
        wall = listOf(t(100, "tiao", 4), t(101, "zi", 5, "zi_5\"\\\n")),
        hands = listOf(
            listOf(t(1, "wan", 1), t(2, "wan", 2), t(3, "tiao", 8)),
            listOf(t(4, "tong", 3)),
            emptyList(),
            listOf(t(7, "zi", 5, "zi_5"))
        ),
        melds = listOf(
            listOf(MjMeld("pong", listOf(t(11, "wan", 3), t(12, "wan", 3), t(13, "wan", 3))), MjMeld("ankong", emptyList())),
            emptyList(),
            listOf(MjMeld("kong", listOf(t(21, "tong", 9)))),
            listOf(MjMeld("chi", listOf(t(31, "tiao", 2), t(32, "tiao", 3), t(33, "tiao", 4))))
        ),
        discards = listOf(
            listOf(t(40, "wan", 9)),
            emptyList(),
            listOf(t(42, "tong", 1), t(43, "tong", 2)),
            listOf()
        ),
        que = listOf("tiao", null, "wan", "tong"),
        phase = "player_claim",
        turn = 2,
        laiziCode = "zi_5",
        winners = listOf(3),
        lastDiscardSeat = 1,
        swapSelectedIds = listOf(1, 2, 3),
        pendingTile = t(77, "tiao", 6, "tiao_6\"\\"),
        pendingSeat = 1,
        pendingCanHu = true,
        pendingCanPong = false,
        pendingCanKong = true,
        pendingChiOptions = listOf(t(60, "tiao", 4) to t(61, "tiao", 5))
    )

    private fun sampleZjh() = ZjhCheckpoint(
        schemaVersion = CURRENT_SCHEMA_VERSION,
        mode = "zjh-classic",
        savedAtMs = 1766880000789L,
        hands = listOf(
            listOf(c(1, 14, "♠\"\\", true), c(2, 15, "♥"), c(3, 3, "♣")),
            listOf(c(4, 8, "♦", true), c(5, 8, "♠"), c(6, 10, "\n\t")),
            emptyList()
        ),
        bets = listOf(400, 200, 100),
        looked = listOf(true, false, true),
        folded = listOf(false, true, false),
        pot = 700,
        unitBet = 200,
        round = 4,
        log = "你加注至单注 200，\"龙哥\"已跟进\n\t第三轮 ☀️ \\ 特殊字符 \u0001"
    )

    private fun sampleGuandan() = GuandanCheckpoint(
        schemaVersion = CURRENT_SCHEMA_VERSION,
        mode = "gd-classic",
        savedAtMs = 1766880000999L,
        levelRank = 15,
        teamLevels = listOf(15, 13),
        hands = listOf(
            listOf(c(1, 15, "♥", true), c(2, 16, "🃏"), c(3, 3, "♠\"\\")),
            listOf(c(4, 17, "👑", true), c(5, 10, "♦", true)),
            listOf(c(6, 15, "♣"), c(7, 9, "\n\t")),
            emptyList()
        ),
        playedCards = listOf(
            listOf(c(1, 15, "♥", true), c(2, 16, "🃏")),
            null,
            listOf(c(6, 15, "♣")),
            emptyList()
        ),
        passedFlags = listOf(false, true, false, false),
        finishOrder = listOf(0, 2),
        turn = 3,
        lastPlayer = 0,
        phase = "playing"
    )

    // ==================== CardCheckpoint 往返 ====================

    @Test
    fun cardCheckpointRoundTripPreservesAllFieldsAndSpecialChars() {
        val cp = sampleCard()
        val json = SessionCheckpointCodec.encode(cp)
        assertTrue(json.contains("\"schemaVersion\":1"))
        assertTrue(json.contains("\"type\":\"card\""))
        assertEquals(cp, SessionCheckpointCodec.decode(json))
    }

    @Test
    fun cardCheckpointRoundTripAcrossAllModesAndEmptyBranches() {
        val modes = listOf("ddz-classic", "ddz-laizi", "ddz-noshuffle", "pdk-classic")
        for (mode in modes) {
            val cp = sampleCard(mode).copy(
                laiziRank = null,
                lastCombo = null,
                dipai = emptyList(),
                playedCards = listOf(null, null, null),
                seenCounts = List(18) { 0 },
                playCounts = listOf(0, 0, 0),
                hands = listOf(emptyList(), emptyList(), emptyList()),
                mingpai = false,
                autoPlay = false,
                bidScore = 0
            )
            assertEquals("mode=$mode 应完整往返", cp, SessionCheckpointCodec.decode(SessionCheckpointCodec.encode(cp)))
        }
    }

    @Test
    fun cardCheckpointPreservesFractionalComboMain() {
        val cp = sampleCard().copy(lastCombo = CardCombo("plane", 0.125, 4, "飞机"))
        assertEquals(cp, SessionCheckpointCodec.decode(SessionCheckpointCodec.encode(cp)))
    }

    // ==================== MahjongCheckpoint 往返 ====================

    @Test
    fun mahjongCheckpointRoundTripPreservesWallMeldsQueAndClaims() {
        val cp = sampleMahjong()
        val json = SessionCheckpointCodec.encode(cp)
        assertTrue(json.contains("\"type\":\"mahjong\""))
        assertEquals(cp, SessionCheckpointCodec.decode(json))
    }

    @Test
    fun mahjongCheckpointRoundTripAcrossAllModesAndEmptyBranches() {
        for (mode in listOf("mj-sichuan", "mj-guangdong", "mj-hongzhong")) {
            val cp = sampleMahjong(mode).copy(
                wall = emptyList(),
                hands = listOf(emptyList(), emptyList(), emptyList(), emptyList()),
                melds = listOf(emptyList(), emptyList(), emptyList(), emptyList()),
                discards = listOf(emptyList(), emptyList(), emptyList(), emptyList()),
                que = listOf(null, null, null, null),
                laiziCode = null,
                winners = emptyList(),
                swapSelectedIds = emptyList(),
                pendingTile = null,
                pendingChiOptions = emptyList(),
                pendingCanHu = false,
                pendingCanPong = false,
                pendingCanKong = false
            )
            assertEquals("mode=$mode 应完整往返", cp, SessionCheckpointCodec.decode(SessionCheckpointCodec.encode(cp)))
        }
    }

    // ==================== ZjhCheckpoint 往返 ====================

    @Test
    fun zjhCheckpointRoundTripPreservesBetsFlagsAndSpecialChars() {
        val cp = sampleZjh()
        val json = SessionCheckpointCodec.encode(cp)
        assertTrue(json.contains("\"type\":\"zjh\""))
        assertEquals(cp, SessionCheckpointCodec.decode(json))
    }

    @Test
    fun zjhCheckpointRoundTripWithEmptyHandsAndZeroValues() {
        val cp = sampleZjh().copy(
            hands = listOf(emptyList(), emptyList(), emptyList()),
            bets = listOf(0, 0, 0),
            looked = listOf(false, false, false),
            folded = listOf(false, false, false),
            pot = 0,
            unitBet = 0,
            round = 0,
            log = ""
        )
        assertEquals(cp, SessionCheckpointCodec.decode(SessionCheckpointCodec.encode(cp)))
    }

    // ==================== GuandanCheckpoint 往返与缺字段兜底 ====================

    @Test
    fun guandanCheckpointRoundTripPreservesAllFieldsAndSpecialChars() {
        val cp = sampleGuandan()
        val json = SessionCheckpointCodec.encode(cp)
        assertTrue(json.contains("\"schemaVersion\":1"))
        assertTrue(json.contains("\"type\":\"guandan\""))
        assertTrue(json.contains("\"mode\":\"gd-classic\""))
        assertEquals(cp, SessionCheckpointCodec.decode(json))
    }

    @Test
    fun guandanCheckpointRoundTripWithEmptyBranchesAndThreeFinishes() {
        val cp = sampleGuandan().copy(
            hands = listOf(emptyList(), emptyList(), emptyList(), emptyList()),
            playedCards = listOf(null, null, null, null),
            passedFlags = listOf(false, false, false, false),
            finishOrder = listOf(1, 3, 0),
            turn = 2,
            lastPlayer = -1,
            phase = "over",
            teamLevels = listOf(15, 15)
        )
        assertEquals(cp, SessionCheckpointCodec.decode(SessionCheckpointCodec.encode(cp)))
    }

    @Test
    fun guandanCheckpointMissingOptionalFieldsFallsBackToDefaults() {
        val base = SessionCheckpointCodec.encode(sampleGuandan())
        val stripped = listOf("finishOrder", "turn", "lastPlayer", "phase")
            .fold(base) { json, key -> removeTopLevelField(json, key) }
        val expected = sampleGuandan().copy(finishOrder = emptyList(), turn = 0, lastPlayer = -1, phase = "playing")
        assertEquals(expected, SessionCheckpointCodec.decode(stripped))
        // 必填字段缺失仍必须安全拒绝
        for (key in listOf("levelRank", "teamLevels", "hands", "playedCards", "passedFlags")) {
            assertNull("缺少必填字段 $key 必须返回 null", SessionCheckpointCodec.decode(removeTopLevelField(base, key)))
        }
        assertNull(SessionCheckpointCodec.decode(base.replaceFirst("\"finishOrder\":[0,2]", "\"finishOrder\":[0,0]")))
    }

    // ==================== 损坏与版本兜底 ====================

    @Test
    fun decodeReturnsNullForEmptyAndMalformedJson() {
        val valid = SessionCheckpointCodec.encode(sampleCard())
        val invalid = listOf(
            "", "   ", "\n\t", "{", "}", "[]", "null", "123", "\"abc\"", "tru",
            "{\"schemaVersion\":", valid.dropLast(1), valid.substring(0, valid.length / 2),
            valid + " trailing", valid.replace("\"phase\":\"playing\"", "\"phase\":playing"),
            valid.replace("\"landlord\":0", "\"landlord\":01"),
            valid.replace("\"mode\":\"ddz-laizi\"", "\"mode\":\"ddz-laizi\\x\""),
            valid.replace("\"mode\":\"ddz-laizi\"", "\"mode\":\"ddz-laizi\\u12\""),
            "{\"schemaVersion\":1,\"mode\":\"ddz-laizi\",\"savedAtMs\":1,\"bad\":\u0001}"
        )
        for (raw in invalid) {
            assertNull("非法 JSON 应安全返回 null: '$raw'", SessionCheckpointCodec.decode(raw))
        }
    }

    @Test
    fun decodeReturnsNullForUnsupportedSchemaVersions() {
        val samples = listOf(
            SessionCheckpointCodec.encode(sampleCard()),
            SessionCheckpointCodec.encode(sampleMahjong()),
            SessionCheckpointCodec.encode(sampleZjh()),
            SessionCheckpointCodec.encode(sampleGuandan())
        )
        for (base in samples) {
            for (bad in listOf(0, 2, 99, -1)) {
                val json = base.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":$bad")
                assertNull("schemaVersion=$bad 必须拒绝", SessionCheckpointCodec.decode(json))
            }
            for (badLiteral in listOf("\"1\"", "1.5", "null", "true")) {
                val json = base.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":$badLiteral")
                assertNull("schemaVersion=$badLiteral 必须拒绝", SessionCheckpointCodec.decode(json))
            }
        }
    }

    @Test
    fun decodeReturnsNullForUnknownOrMismatchedMode() {
        val cardJson = SessionCheckpointCodec.encode(sampleCard())
        val mjJson = SessionCheckpointCodec.encode(sampleMahjong())
        val zjhJson = SessionCheckpointCodec.encode(sampleZjh())
        val gdJson = SessionCheckpointCodec.encode(sampleGuandan())
        val badModes = listOf("", "unknown", "ddz", "mj-bad", "zjh-other", "ddz-laizi-extra", "gd-bad")
        for (base in listOf(cardJson, mjJson, zjhJson, gdJson)) {
            for (bad in badModes) {
                val json = base.replaceFirst("\"mode\":\"${checkpointMode(base)}\"", "\"mode\":\"$bad\"")
                assertNull("未知 mode=$bad 必须拒绝", SessionCheckpointCodec.decode(json))
            }
        }
        // mode 与数据结构不匹配
        assertNull(SessionCheckpointCodec.decode(cardJson.replaceFirst("\"mode\":\"ddz-laizi\"", "\"mode\":\"mj-sichuan\"")))
        assertNull(SessionCheckpointCodec.decode(mjJson.replaceFirst("\"mode\":\"mj-sichuan\"", "\"mode\":\"zjh-classic\"")))
        assertNull(SessionCheckpointCodec.decode(zjhJson.replaceFirst("\"mode\":\"zjh-classic\"", "\"mode\":\"ddz-classic\"")))
        assertNull(SessionCheckpointCodec.decode(gdJson.replaceFirst("\"mode\":\"gd-classic\"", "\"mode\":\"zjh-classic\"")))
        // 声明的 type 与 mode 冲突
        assertNull(SessionCheckpointCodec.decode(cardJson.replaceFirst("\"type\":\"card\"", "\"type\":\"zjh\"")))
        assertNull(SessionCheckpointCodec.decode(gdJson.replaceFirst("\"type\":\"guandan\"", "\"type\":\"zjh\"")))
    }

    @Test
    fun decodeReturnsNullWhenRequiredFieldsAreMissing() {
        val cases = listOf(
            SessionCheckpointCodec.encode(sampleCard()) to listOf(
                "schemaVersion", "mode", "savedAtMs", "type", "hands", "dipai", "phase",
                "landlord", "turn", "baseScore", "multiplier", "lastCombo", "lastPlayer",
                "passCount", "playedCards", "passedFlags", "firstPdk", "seenCounts",
                "playCounts", "myBombsPlayed", "mingpai"
            ),
            SessionCheckpointCodec.encode(sampleMahjong()) to listOf(
                "wall", "hands", "melds", "discards", "que", "phase", "turn", "laiziCode",
                "winners", "lastDiscardSeat", "pendingTile"
            ),
            SessionCheckpointCodec.encode(sampleZjh()) to listOf(
                "hands", "bets", "looked", "folded", "pot", "unitBet", "round"
            ),
            SessionCheckpointCodec.encode(sampleGuandan()) to listOf(
                "levelRank", "teamLevels", "hands", "playedCards", "passedFlags"
            )
        )
        for ((base, keys) in cases) {
            for (key in keys) {
                val stripped = removeTopLevelField(base, key)
                assertNull("缺少必填字段 $key 必须返回 null", SessionCheckpointCodec.decode(stripped))
            }
        }
    }

    @Test
    fun decodeReturnsNullForWrongFieldTypesAndArrayLengths() {
        val card = SessionCheckpointCodec.encode(sampleCard())
        assertNull(SessionCheckpointCodec.decode(card.replaceFirst("\"savedAtMs\":1766880000123", "\"savedAtMs\":\"1766880000123\"")))
        assertNull(SessionCheckpointCodec.decode(card.replaceFirst("\"firstPdk\":false", "\"firstPdk\":0")))
        assertNull(SessionCheckpointCodec.decode(card.replaceFirst("\"hands\":[", "\"hands\":[[],[]],\"ignored\":[")))
        val zjh = SessionCheckpointCodec.encode(sampleZjh())
        assertNull(SessionCheckpointCodec.decode(zjh.replaceFirst("\"bets\":[400,200,100]", "\"bets\":[400,200]")))
        assertNull(SessionCheckpointCodec.decode(zjh.replaceFirst("\"pot\":700", "\"pot\":null")))
        val gd = SessionCheckpointCodec.encode(sampleGuandan())
        assertNull(SessionCheckpointCodec.decode(gd.replaceFirst("\"hands\":[", "\"hands\":[[],[],[]],\"ignored\":[")))
        assertNull(SessionCheckpointCodec.decode(gd.replaceFirst("\"passedFlags\":[false,true,false,false]", "\"passedFlags\":[false,true]")))
        assertNull(SessionCheckpointCodec.decode(gd.replaceFirst("\"levelRank\":15", "\"levelRank\":null")))
    }

    private fun checkpointMode(json: String): String = when {
        json.contains("\"type\":\"card\"") -> "ddz-laizi"
        json.contains("\"type\":\"mahjong\"") -> "mj-sichuan"
        json.contains("\"type\":\"guandan\"") -> "gd-classic"
        else -> "zjh-classic"
    }

    /** 从顶层 JSON 对象中剥离指定 key 及其值（含嵌套数组/对象），用于验证必填字段校验。 */
    private fun removeTopLevelField(json: String, key: String): String {
        val needle = "\"$key\":"
        val keyPos = json.indexOf(needle)
        assertTrue("测试中应存在字段 $key", keyPos >= 0)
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
        throw AssertionError("未找到字段结束位置: $key")
    }
}
