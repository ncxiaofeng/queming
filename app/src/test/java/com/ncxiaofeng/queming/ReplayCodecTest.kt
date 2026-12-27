package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 Kotlin 紧凑二进制牌谱编解码与九大玩法步进描述的 JVM 单测。 */
class ReplayCodecTest {

    private fun build100StepRecord(): ReplayRecord {
        val steps = (0 until 100).map { i ->
            val seat = i % 4
            val action = when (i % 5) {
                0 -> ReplayCodec.ACTION_PLAY
                1 -> ReplayCodec.ACTION_PASS
                2 -> ReplayCodec.ACTION_BID
                3 -> ReplayCodec.ACTION_DOUBLE
                else -> ReplayCodec.ACTION_DISCARD
            }
            val payload = when (action) {
                ReplayCodec.ACTION_PLAY -> ReplayCodec.encodePlayPayload(ReplayCodec.cardComboCode("straight"), 5, 12)
                ReplayCodec.ACTION_BID -> (i % 3) + 1
                ReplayCodec.ACTION_DOUBLE -> if (i % 2 == 0) 2 else 4
                ReplayCodec.ACTION_DISCARD -> ReplayCodec.encodeMjTile("wan_${(i % 9) + 1}")
                else -> 0
            }
            ReplayStep(seat, action, payload)
        }
        return ReplayRecord(
            version = 1,
            modeCode = ReplayCodec.MODE_DDZ_CLASSIC,
            timestampMs = 1766845680123L,
            won = true,
            delta = 800,
            summary = "地主席位1以顺子收官，三家血战收官！",
            steps = steps
        )
    }

    @Test
    fun encodeDecode100StepRoundTripIsExactAndCompact() {
        val record = build100StepRecord()
        val bytes = ReplayCodec.encode(record)
        assertTrue("100 步牌谱应小于 600 字节，实际 ${bytes.size}", bytes.size < 600)
        assertEquals("QMRP", String(bytes.copyOfRange(0, 4), Charsets.UTF_8))
        assertEquals(23 + 100 * 4 + record.summary.toByteArray(Charsets.UTF_8).size, bytes.size)

        val decoded = ReplayCodec.decode(bytes)
        assertNotNull(decoded)
        assertEquals(record, decoded)
        assertEquals(100, decoded!!.steps.size)
        assertEquals(record.timestampMs, decoded.timestampMs)
        assertEquals(record.delta, decoded.delta)
        assertTrue(decoded.won)
    }

    @Test
    fun stepPackingUses2BitSeat6BitAction24BitPayload() {
        val step = ReplayStep(3, 63, 0xFFFFFF)
        assertEquals(-1, ReplayCodec.packStep(step))
        assertEquals(step, ReplayCodec.unpackStep(ReplayCodec.packStep(step)))

        val sample = ReplayStep(2, ReplayCodec.ACTION_PLAY, 0x123456)
        assertEquals(sample, ReplayCodec.unpackStep(ReplayCodec.packStep(sample)))
        assertEquals(2, (ReplayCodec.packStep(sample) ushr 30) and 0x3)
    }

    @Test
    fun malformedMagicVersionAndEmptyInputReturnNullSafely() {
        val valid = ReplayCodec.encode(build100StepRecord())

        assertNull(ReplayCodec.decode(ByteArray(0)))
        assertNull(ReplayCodec.decode(byteArrayOf('Q'.code.toByte(), 'M'.code.toByte())))

        val badMagic = valid.copyOf()
        badMagic[0] = 'X'.code.toByte()
        assertNull(ReplayCodec.decode(badMagic))

        val badVersion = valid.copyOf()
        badVersion[4] = 99
        assertNull(ReplayCodec.decode(badVersion))
        badVersion[4] = 0
        assertNull(ReplayCodec.decode(badVersion))

        val badMode = valid.copyOf()
        badMode[5] = 88
        assertNull(ReplayCodec.decode(badMode))

        val badFlags = valid.copyOf()
        badFlags[6] = 0x80.toByte()
        assertNull(ReplayCodec.decode(badFlags))
    }

    @Test
    fun truncatedAndCorruptedByteArraysReturnNullWithoutThrowing() {
        val valid = ReplayCodec.encode(build100StepRecord())
        for (cut in intArrayOf(1, 4, 8, 22, 23, 40, valid.size / 2, valid.size - 1)) {
            assertNull("截断至 $cut 字节应返回 null", ReplayCodec.decode(valid.copyOf(cut)))
        }
        val appended = valid + byteArrayOf(0)
        assertNull(ReplayCodec.decode(appended))

        // 破坏 summary 的 UTF-8 编码（头部 23 字节后紧跟 summary）
        val badUtf8 = valid.copyOf()
        badUtf8[23] = 0xFF.toByte()
        badUtf8[24] = 0xFE.toByte()
        assertNull(ReplayCodec.decode(badUtf8))

        // 篡改 summaryLen 使其与总长度不符
        val badLen = valid.copyOf()
        badLen[21] = 0x7F
        assertNull(ReplayCodec.decode(badLen))
    }

    @Test
    fun allNineModesHaveCompleteCodeAndTitleMapping() {
        val expected = listOf(
            "ddz-classic" to "经典三人斗地主",
            "ddz-laizi" to "天地癞子斗地主",
            "ddz-noshuffle" to "不洗牌·炸弹场",
            "mj-sichuan" to "四川血战到底",
            "mj-guangdong" to "广东推倒胡",
            "mj-hongzhong" to "红中癞子麻将",
            "pdk-classic" to "经典跑得快",
            "zjh-classic" to "欢乐炸金花",
            "gd-classic" to "经典掼蛋"
        )
        assertEquals(9, expected.size)
        expected.forEachIndexed { idx, (modeId, title) ->
            val code = idx + 1
            assertEquals(code, ReplayCodec.modeIdToCode(modeId))
            assertEquals(title, ReplayCodec.modeCodeToTitle(code))
            assertEquals(title, GAME_CATALOG[idx].title)
        }
        assertEquals(0, ReplayCodec.modeIdToCode("unknown-mode"))
        assertEquals("未知玩法", ReplayCodec.modeCodeToTitle(0))
        assertEquals("未知玩法", ReplayCodec.modeCodeToTitle(99))
    }

    @Test
    fun formatStepProducesReadableChineseDescriptionForAllNineModes() {
        val sampleSteps = listOf(
            ReplayStep(1, ReplayCodec.ACTION_PLAY,
                ReplayCodec.encodePlayPayload(ReplayCodec.cardComboCode("straight"), 5, 11)),
            ReplayStep(0, ReplayCodec.ACTION_SELF_DRAW_HU, ReplayCodec.encodeMjTile("tiao_7")),
            ReplayStep(2, ReplayCodec.ACTION_RAISE, 200),
            ReplayStep(0, ReplayCodec.ACTION_PASS, 0),
            ReplayStep(3, ReplayCodec.ACTION_PLAY,
                ReplayCodec.encodePlayPayload(ReplayCodec.guandanComboCode(GuandanComboType.STRAIGHT_FLUSH), 5, 12)),
            ReplayStep(1, ReplayCodec.ACTION_DISCARD, ReplayCodec.encodeMjTile("zi_5")),
            ReplayStep(99, 99, 0) // 越界字段也应安全输出非空描述
        )
        for (modeCode in 1..9) {
            sampleSteps.forEach { step ->
                val text = ReplayCodec.formatStep(modeCode, step)
                assertTrue("modeCode=$modeCode step=$step 输出应非空", text.isNotBlank())
                assertTrue("应包含席位前缀: $text", text.startsWith("席位"))
                assertFalse("不应包含原始英文动作码: $text", text.contains("ACTION_"))
            }
        }
        assertEquals("席位1 · 出牌 · 顺子(5张)", ReplayCodec.formatStep(1, sampleSteps[0]))
        assertEquals("席位0 · 自摸胡", ReplayCodec.formatStep(4, sampleSteps[1]))
        assertTrue(ReplayCodec.formatStep(8, sampleSteps[2]).contains("加注"))
        assertEquals("席位3 · 出牌 · 同花顺(5张)", ReplayCodec.formatStep(9, sampleSteps[4]))
        assertEquals("席位1 · 打出【中】", ReplayCodec.formatStep(4, sampleSteps[5]))
        assertEquals("席位0 · 打出【7条】", ReplayCodec.formatStep(
            4, ReplayStep(0, ReplayCodec.ACTION_DISCARD, ReplayCodec.encodeMjTile("tiao_7"))
        ))
    }

    @Test
    fun negativeDeltaAndUnicodeSummarySurviveRoundTrip() {
        val record = ReplayRecord(
            modeCode = ReplayCodec.MODE_GD_CLASSIC,
            timestampMs = 0L,
            won = false,
            delta = -1250,
            summary = "掼蛋双下·我方打2-3·🏁 队友接风",
            steps = listOf(ReplayStep(0, ReplayCodec.ACTION_FOLD, 0))
        )
        assertEquals(record, ReplayCodec.decode(ReplayCodec.encode(record)))
    }
}
