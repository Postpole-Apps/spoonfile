package com.postpole.spoonfile.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedDestinationTest {
    @Test
    fun editingFromItsOwnDetail_popsBack() {
        assertTrue(savedReturnsToDetail(Routes.RECIPE, 7L, 7L))
    }

    @Test
    fun savingADuplicate_opensTheCopy_notTheOriginalDetailBelow() {
        assertFalse(savedReturnsToDetail(Routes.RECIPE, 7L, 8L))
    }

    @Test
    fun newRecipeFromTheList_opensItsDetail() {
        assertFalse(savedReturnsToDetail(Routes.RECIPES, null, 9L))
    }
}
