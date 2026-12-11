package com.postpole.spoonfile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CookTextSizeTest {
    @Test
    fun normal_isAlwaysOne() {
        for (system in listOf(0.85f, 1f, 1.5f, 2f, 3f)) {
            assertEquals(1f, CookTextSize.effectiveMultiplier(system, CookTextSize.NORMAL), 0.0001f)
        }
    }

    @Test
    fun atDefaultSystemScale_levelMultiplierApplies() {
        for (size in CookTextSize.entries) {
            assertEquals(size.multiplier, CookTextSize.effectiveMultiplier(1f, size), 0.0001f)
        }
    }

    @Test
    fun combinedScaleIsClampedToTwo() {
        for (system in listOf(1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)) {
            for (size in CookTextSize.entries) {
                val combined = system * CookTextSize.effectiveMultiplier(system, size)
                assertTrue("system=$system size=$size combined=$combined", combined <= CookTextSize.MAX_COMBINED_SCALE + 0.0001f)
            }
        }
    }

    @Test
    fun largestAtSystemTwo_addsNothing() {
        assertEquals(1f, CookTextSize.effectiveMultiplier(2f, CookTextSize.LARGEST), 0.0001f)
    }

    @Test
    fun systemScaleAboveTwo_isNeverShrunk() {
        assertEquals(1f, CookTextSize.effectiveMultiplier(3f, CookTextSize.LARGEST), 0.0001f)
    }

    @Test
    fun levelsGrowInOrder() {
        val multipliers = CookTextSize.entries.map { it.multiplier }
        assertEquals(multipliers.sorted(), multipliers)
        assertEquals(multipliers.distinct(), multipliers)
    }

    @Test
    fun fromStored_unknownIsNormal() {
        assertEquals(CookTextSize.NORMAL, CookTextSize.fromStored(null))
        assertEquals(CookTextSize.NORMAL, CookTextSize.fromStored("nope"))
        assertEquals(CookTextSize.LARGER, CookTextSize.fromStored("LARGER"))
    }
}
