package com.postpole.spoonfile.ui.pro

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.postpole.spoonfile.R
import com.postpole.spoonfile.data.Limits

/**
 * A feature that really differs between Free and Pro. Every entry must be backed by a real check in the code
 * (see `ProComparisonGatingTest`); do not add one that is not gated.
 */
enum class ProFeature {
    /** `Limits.FREE_RECIPE_LIMIT` via `RecipeRepository.canAdd`. */
    RECIPES,

    /** Hard-gated in `MealPlanViewModel`. */
    MEAL_PLAN,

    /** `AdEligibility`: Pro sets `adsRemoved`. */
    ADS,
}

data class ProComparisonRow(
    val feature: ProFeature,
    @StringRes val label: Int,
    /** Resource plus an optional numeric argument (the free recipe limit). */
    @StringRes val free: Int,
    @StringRes val pro: Int,
    val freeArg: Int? = null,
)

/** The rows of the Free vs Pro table. Ads are left out for people who already bought Remove ads. */
fun proComparisonRows(removeAdsOwned: Boolean): List<ProComparisonRow> = buildList {
    add(ProComparisonRow(ProFeature.RECIPES, R.string.pro_compare_recipes, R.string.pro_compare_recipes_free, R.string.pro_compare_recipes_pro, Limits.FREE_RECIPE_LIMIT))
    add(ProComparisonRow(ProFeature.MEAL_PLAN, R.string.pro_compare_meal_plan, R.string.pro_compare_not_included, R.string.pro_compare_included))
    if (!removeAdsOwned) {
        add(ProComparisonRow(ProFeature.ADS, R.string.pro_compare_ads, R.string.pro_compare_ads_free, R.string.pro_compare_ads_pro))
    }
}

/**
 * Compact Free / Pro comparison. Each feature has its name on its own line and the two values below it, so
 * long translations and large font scales wrap instead of clipping.
 */
@Composable
fun ProComparison(
    removeAdsOwned: Boolean,
    recipeCount: Int?,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.pro_compare_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (recipeCount != null) {
                Text(
                    stringResource(R.string.pro_compare_count, recipeCount, Limits.FREE_RECIPE_LIMIT),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.pro_compare_free),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.pro_compare_pro),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
            }
            proComparisonRows(removeAdsOwned).forEach { row ->
                HorizontalDivider()
                Text(stringResource(row.label), style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        row.freeArg?.let { stringResource(row.free, it) } ?: stringResource(row.free),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(row.pro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            HorizontalDivider()
            Text(
                stringResource(R.string.pro_compare_never_locked),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
