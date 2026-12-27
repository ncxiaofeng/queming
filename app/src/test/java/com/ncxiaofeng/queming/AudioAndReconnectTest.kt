package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioAndReconnectTest {

    // ==================== AudioSynth.encodeWavPcm16Mono ====================

    private fun ascii(bytes: ByteArray, offset: Int, len: Int): String =
        String(bytes, offset, len, Charsets.US_ASCII)

    private fun intLe(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun shortLe(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    @Test
    fun encodeWavPcm16MonoWritesStandardRiffHeaderAndPayload() {
        val sampleRate = 22050
        val pcm = shortArrayOf(0, 1234, -1234, Short.MAX_VALUE, Short.MIN_VALUE)
        val wav = AudioSynth.encodeWavPcm16Mono(pcm, sampleRate)

        assertEquals("RIFF", ascii(wav, 0, 4))
        assertEquals(36 + pcm.size * 2, intLe(wav, 4))
        assertEquals("WAVE", ascii(wav, 8, 4))
        assertEquals("fmt ", ascii(wav, 12, 4))
        assertEquals(16, intLe(wav, 16))
        assertEquals(1, shortLe(wav, 20)) // PCM
        assertEquals(1, shortLe(wav, 22)) // mono
        assertEquals(sampleRate, intLe(wav, 24))
        assertEquals(sampleRate * 2, intLe(wav, 28))
        assertEquals(2, shortLe(wav, 32))
        assertEquals(16, shortLe(wav, 34))
        assertEquals("data", ascii(wav, 36, 4))
        assertEquals(pcm.size * 2, intLe(wav, 40))
        assertEquals(44 + pcm.size * 2, wav.size)

        for (i in pcm.indices) {
            assertEquals("样本 $i 应逐字节小端写入", pcm[i].toInt() and 0xFFFF, shortLe(wav, 44 + i * 2))
        }
    }

    @Test
    fun encodeWavPcm16MonoHandlesEmptyAndCustomSampleRate() {
        val empty = AudioSynth.encodeWavPcm16Mono(shortArrayOf(), 44100)
        assertEquals(44, empty.size)
        assertEquals(36, intLe(empty, 4))
        assertEquals(44100, intLe(empty, 24))
        assertEquals(88200, intLe(empty, 28))
        assertEquals(0, intLe(empty, 40))

        val pcm = ShortArray(100) { it.toShort() }
        val stereoRate = AudioSynth.encodeWavPcm16Mono(pcm, 16000)
        assertEquals(44 + 100 * 2, stereoRate.size)
        assertEquals(16000, intLe(stereoRate, 24))
    }

    // ==================== AudioSynth.slidePitchRate ====================

    @Test
    fun slidePitchRateIsMonotonicAndWithinSoundPoolLegalRange() {
        var prev = 0f
        for (step in -20..40) {
            val rate = AudioSynth.slidePitchRate(step)
            assertTrue("速率必须在 [0.5f, 2.0f] 内: $rate", rate in 0.5f..2.0f)
            assertTrue("速率必须在 [1.0f, 1.8f] 内: $rate", rate in 1.0f..1.8f)
            assertTrue("速率应单调不减: step=$step", rate >= prev)
            prev = rate
        }
        for (step in 1..8) {
            assertTrue("有效滑牌区间应严格递增: step=$step", AudioSynth.slidePitchRate(step) > AudioSynth.slidePitchRate(step - 1))
        }
        assertEquals(1.0f, AudioSynth.slidePitchRate(0), 0.0001f)
        assertEquals(1.8f, AudioSynth.slidePitchRate(8), 0.0001f)
    }

    @Test
    fun slidePitchRateClampsNegativeAndHugeStepsSafely() {
        assertEquals(1.0f, AudioSynth.slidePitchRate(-1), 0.0001f)
        assertEquals(1.0f, AudioSynth.slidePitchRate(Int.MIN_VALUE), 0.0001f)
        assertEquals(1.8f, AudioSynth.slidePitchRate(9), 0.0001f)
        assertEquals(1.8f, AudioSynth.slidePitchRate(999), 0.0001f)
        assertEquals(1.8f, AudioSynth.slidePitchRate(Int.MAX_VALUE), 0.0001f)
    }

    // ==================== ReconnectPolicy ====================

    @Test
    fun reconnectPolicyUsesExponentialBackoff1000_2000_4000() {
        val policy = ReconnectPolicy()
        assertEquals(1000L, policy.nextDelayMs(1))
        assertEquals(2000L, policy.nextDelayMs(2))
        assertEquals(4000L, policy.nextDelayMs(3))
        assertNull("超过最大重试次数应返回 null", policy.nextDelayMs(4))
        assertNull("第 0 次重试非法", policy.nextDelayMs(0))
        assertNull("负数重试非法", policy.nextDelayMs(-1))
    }

    @Test
    fun reconnectPolicyClaimNextDelayStopsAfterMaxAttempts() {
        val policy = ReconnectPolicy(maxAttempts = 3)
        assertEquals(1000L, policy.nextDelayMs())
        assertEquals(2000L, policy.nextDelayMs())
        assertEquals(4000L, policy.nextDelayMs())
        assertEquals(3, policy.attemptCount)
        assertTrue(policy.isExhausted)
        assertNull(policy.nextDelayMs())
        assertNull(policy.nextDelayMs())
    }

    @Test
    fun reconnectPolicyCancelPreventsFurtherRetriesAndResetRestores() {
        val policy = ReconnectPolicy()
        assertEquals(1000L, policy.nextDelayMs())
        assertFalse(policy.isCancelled)
        policy.cancel()
        assertTrue(policy.isCancelled)
        assertTrue(policy.isExhausted)
        assertNull("手动取消后查询指定重试次数不再重试", policy.nextDelayMs(1))
        assertNull("手动取消后消费下一次重试返回 null", policy.nextDelayMs())

        policy.reset()
        assertFalse(policy.isCancelled)
        assertFalse(policy.isExhausted)
        assertEquals(0, policy.attemptCount)
        assertEquals(1000L, policy.nextDelayMs(1))
        assertEquals(1000L, policy.nextDelayMs())
    }
}
