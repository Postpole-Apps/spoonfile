package com.postpole.spoonfile.pro

import org.junit.Assert.assertEquals
import org.junit.Test

class ProPromptConfigTest {
    private fun cooked(v: Long) = ProPromptConfig.of(true, 3, 15, 3, cookedWeekCount = v).cookedWeekCount

    @Test fun cookedWeekCount_defaultsToThree() {
        assertEquals(3, ProPromptConfig.DEFAULTS.cookedWeekCount)
        assertEquals(3, ProPromptConfig.of(true, 3, 15, 3).cookedWeekCount)
    }

    @Test fun cookedWeekCount_isClampedToTwoThroughSeven() {
        assertEquals(2, cooked(1))
        assertEquals(2, cooked(2))
        assertEquals(7, cooked(7))
        assertEquals(7, cooked(8))
        assertEquals(2, cooked(-5))
        assertEquals(7, cooked(Long.MAX_VALUE))
    }

    @Test fun defaultsMap_containsTheNewKey_asLong() {
        val value = ProPromptConfig.DEFAULTS.toDefaultsMap()["pro_prompt_cooked_week_count"]
        assertEquals(3L, value)
    }

    @Test fun existingKeysAndBounds_areUnchanged() {
        val map = ProPromptConfig.DEFAULTS.toDefaultsMap()
        assertEquals(true, map["pro_auto_prompt_enabled"])
        assertEquals(3L, map["pro_auto_prompt_min_session"])
        assertEquals(15L, map["pro_prompt_recipe_count"])
        assertEquals(3L, map["pro_prompt_cook_or_import_count"])
        assertEquals(65L, map["pro_prompt_cap_near_count"])
        assertEquals(3L, map["pro_prompt_import_count"])
        assertEquals(7, map.size)
        assertEquals(ProPromptConfig(true, 2, 10, 2), ProPromptConfig.of(true, 0, 0, 0))
        assertEquals(ProPromptConfig(true, 9, 40, 10), ProPromptConfig.of(true, 9, 500, 99))
        assertEquals(55, ProPromptConfig.of(true, 3, 15, 3, capNearCount = 0).capNearCount)
        assertEquals(72, ProPromptConfig.of(true, 3, 15, 3, capNearCount = 75).capNearCount)
        assertEquals(2, ProPromptConfig.of(true, 3, 15, 3, importCount = 0).importCount)
        assertEquals(10, ProPromptConfig.of(true, 3, 15, 3, importCount = 99).importCount)
    }
}
