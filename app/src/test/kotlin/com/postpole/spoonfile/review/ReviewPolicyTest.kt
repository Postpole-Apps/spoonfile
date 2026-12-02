package com.postpole.spoonfile.review

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReviewPolicyTest {
    @get:Rule val tmp = TemporaryFolder()

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day
    private val fresh = ReviewHistory()
    private val ready = ReviewContext(
        now = now,
        sessionCount = 2,
        recipeCount = 10,
        screen = ReviewScreen.RECIPES_LIST,
        atRestPoint = true,
        paywallShownThisSession = false,
        proPromptShownThisSession = false,
        interstitialShownThisSession = false,
    )

    private fun eval(history: ReviewHistory = fresh, ctx: ReviewContext = ready) = ReviewPolicy.evaluate(history, ctx)

    @Test fun requests_after10thRecipeAtRestPoint() {
        assertEquals(ReviewTrigger.RECIPES_10, eval())
        assertEquals("recipes_10", ReviewTrigger.RECIPES_10.id)
    }

    @Test fun notBefore10Recipes() {
        assertNull(eval(ctx = ready.copy(recipeCount = 9)))
    }

    @Test fun blockedInFirstSession() {
        assertNull(eval(ctx = ready.copy(sessionCount = 1)))
    }

    @Test fun blockedInCookModeAndOnRecipeDetail() {
        assertNull(eval(ctx = ready.copy(screen = ReviewScreen.COOK_MODE)))
        assertNull(eval(ctx = ready.copy(screen = ReviewScreen.RECIPE_DETAIL)))
        assertNull(eval(ctx = ready.copy(screen = ReviewScreen.OTHER)))
    }

    @Test fun blockedWhenNotAtRestPoint() {
        assertNull(eval(ctx = ready.copy(atRestPoint = false)))
    }

    @Test fun blockedByPaywallProPromptOrInterstitialInSession() {
        assertNull(eval(ctx = ready.copy(paywallShownThisSession = true)))
        assertNull(eval(ctx = ready.copy(proPromptShownThisSession = true)))
        assertNull(eval(ctx = ready.copy(interstitialShownThisSession = true)))
    }

    @Test fun cappedToOncePer90Days() {
        val last = now - 89 * day
        assertNull(eval(ReviewHistory(lastRequestedAt = last)))
        assertEquals(ReviewTrigger.RECIPES_10, eval(ReviewHistory(lastRequestedAt = now - 90 * day)))
    }

    @Test fun clockMovedBackwardsCountsAsTooSoon() {
        assertNull(eval(ReviewHistory(lastRequestedAt = now + day)))
    }

    @Test fun requestedOnlyOnce() {
        assertNull(eval(ReviewHistory(lastRequestedAt = now - 200 * day, recipes10Requested = true)))
    }

    @Test fun recordRequested_persistsCapAndOnceFlag() = runBlocking {
        val policy = ReviewPolicy(PreferenceDataStoreFactory.create { File(tmp.root, "r.preferences_pb") }, { now })
        assertEquals(ReviewHistory(), policy.history())
        policy.recordRequested(ReviewTrigger.RECIPES_10)
        assertEquals(ReviewHistory(lastRequestedAt = now, recipes10Requested = true), policy.history())
    }

    @Test fun paywallFlagIsSetByOnPaywallShown() {
        val policy = ReviewPolicy(PreferenceDataStoreFactory.create { File(tmp.root, "p.preferences_pb") }, { now })
        assertFalse(policy.paywallShownThisSession)
        policy.onPaywallShown()
        assertTrue(policy.paywallShownThisSession)
    }
}
