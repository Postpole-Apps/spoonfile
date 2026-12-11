package com.postpole.spoonfile.ui.shopping

import android.content.res.Resources
import androidx.annotation.StringRes
import com.postpole.spoonfile.R
import com.postpole.spoonfile.domain.Aisle
import com.postpole.spoonfile.domain.AisleClassifier

/** Android resources for the store sections: keyword lists (translatable) and header labels. */
internal object AisleKeywords {
    fun load(resources: Resources): AisleClassifier = AisleClassifier(
        mapOf(
            Aisle.PRODUCE to resources.getStringArray(R.array.aisle_keywords_produce).toList(),
            Aisle.DAIRY to resources.getStringArray(R.array.aisle_keywords_dairy).toList(),
            Aisle.MEAT_FISH to resources.getStringArray(R.array.aisle_keywords_meat_fish).toList(),
            Aisle.BAKERY to resources.getStringArray(R.array.aisle_keywords_bakery).toList(),
            Aisle.PANTRY to resources.getStringArray(R.array.aisle_keywords_pantry).toList(),
            Aisle.FROZEN to resources.getStringArray(R.array.aisle_keywords_frozen).toList(),
        ),
    )

    @StringRes
    fun label(aisle: Aisle): Int = when (aisle) {
        Aisle.PRODUCE -> R.string.shopping_aisle_produce
        Aisle.DAIRY -> R.string.shopping_aisle_dairy
        Aisle.MEAT_FISH -> R.string.shopping_aisle_meat_fish
        Aisle.BAKERY -> R.string.shopping_aisle_bakery
        Aisle.PANTRY -> R.string.shopping_aisle_pantry
        Aisle.FROZEN -> R.string.shopping_aisle_frozen
        Aisle.OTHER -> R.string.shopping_other
    }
}
