package com.llsl.viper4android

import com.llsl.viper4android.effect.DynamicEqState
import com.llsl.viper4android.effect.EffectState
import com.llsl.viper4android.effect.deserializeEffectPrefs
import com.llsl.viper4android.effect.serializeEffectPrefs
import com.llsl.viper4android.viper.ViperParamsLayout
import com.llsl.viper4android.viper.ViperParamsSerializer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DynamicEqTest {
    private val mixed =
        EffectState(
            dynamicEq =
                DynamicEqState(
                    enable = true,
                    detectorModes = listOf(2, 0, 1),
                    detectorLowHz = listOf(9000, 60, 200),
                    detectorHighHz = listOf(15000, 300, 5000),
                ),
        )

    @Test
    fun presetRoundTripKeepsIndependentRanges() {
        val json = JSONObject(serializeEffectPrefs(mixed).toString())
        assertEquals(mixed.dynamicEq, deserializeEffectPrefs(json, EffectState()).dynamicEq)
    }

    @Test
    fun legacyPresetResetsCustomDetectorsWithoutRescalingCurrentUnits() {
        val old = JSONObject("""{"schemaVersion":2.1,"dynamicEq":{"bandCount":4,"gains":[-6,0,0,0]}}""")
        val state = deserializeEffectPrefs(old, mixed)
        assertEquals(-6f, state.dynamicEq.gains.first())
        assertEquals(List(4) { 0 }, state.dynamicEq.detectorModes)
        assertEquals(List(4) { 9000 }, state.dynamicEq.detectorLowHz)
        assertEquals(List(4) { 15000 }, state.dynamicEq.detectorHighHz)
        val legacy = ViperParamsSerializer.toDriverByteArray(state)
        assertEquals(1156, legacy.size)
        assertArrayEquals(ViperParamsSerializer.toByteArray(state).copyOf(legacy.size), legacy)

        val v2 = JSONObject("""{"schemaVersion":2,"dynamicEq":{"bandCount":1,"gains":[-60],"qs":[120]}}""")
        val migrated = deserializeEffectPrefs(v2, mixed).dynamicEq
        assertEquals(listOf(0), migrated.detectorModes)
        assertEquals(listOf(-6f), migrated.gains)
        assertEquals(listOf(1.2f), migrated.qs)
    }

    @Test
    fun partialDetectorListsStayInBounds() {
        val json =
            JSONObject(
                """{"dynamicEq":{"bandCount":12,"detectorModes":[2,9],"detectorLowHz":[20000],"detectorHighHz":[1]}}""",
            )
        val eq = deserializeEffectPrefs(json, mixed).dynamicEq
        assertEquals(10, eq.bandCount)
        assertEquals(listOf(2) + List(9) { 0 }, eq.detectorModes)
        assertEquals(19999, eq.detectorLowHz.first())
        assertEquals(20000, eq.detectorHighHz.first())
        assertEquals(9000, eq.detectorLowHz.last())
        assertEquals(15000, eq.detectorHighHz.last())
    }

    @Test
    fun appendsDetectorsAfterAllTenLegacyBands() {
        val bytes = ViperParamsSerializer.toDriverByteArray(mixed)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1276, bytes.size)
        assertEquals(1276, ViperParamsLayout.SIZE)
        assertEquals(3, buf.getInt(868 + 4))
        for (i in 0..2) {
            assertEquals(mixed.dynamicEq.freqs[i].toFloat(), buf.getFloat(868 + 8 + 28 * i))
            val base = 1156 + 12 * i
            assertEquals(mixed.dynamicEq.detectorModes[i], buf.getInt(base))
            assertEquals(mixed.dynamicEq.detectorLowHz[i], buf.getInt(base + 4))
            assertEquals(mixed.dynamicEq.detectorHighHz[i], buf.getInt(base + 8))
        }
    }
}
