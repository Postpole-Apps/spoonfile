package com.postpole.spoonfile.review

import android.app.Activity
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import com.postpole.spoonfile.ads.AdsController
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.pro.ProPromptController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** What caused a review request. [id] is the GA4 `trigger` enum on `review_prompt_requested`. */
enum class ReviewTrigger(val id: String) { RECIPES_10("recipes_10") }

/** Where the user is when the review flow would start. Only [RECIPES_LIST] is a rest point. */
enum class ReviewScreen { RECIPES_LIST, RECIPE_DETAIL, COOK_MODE, OTHER }

/** What the 90-day cap and the once-only rule need to remember between launches (persisted in DataStore). */
data class ReviewHistory(
    val lastRequestedAt: Long? = null,
    /** The `recipes_10` request was already made (it is made once, ever). */
    val recipes10Requested: Boolean = false,
)

/** The live situation the policy is asked about. */
data class ReviewContext(
    val now: Long,
    /** App sessions (process starts), including the current one. */
    val sessionCount: Int,
    val recipeCount: Int,
    val screen: ReviewScreen,
    /** The user came back to the Recipes list from another screen (never a cold start). */
    val atRestPoint: Boolean,
    /** The Pro screen (paywall) was shown in this session. */
    val paywallShownThisSession: Boolean,
    /** An automatic Pro prompt (#72) was shown in this session. */
    val proPromptShownThisSession: Boolean,
    val interstitialShownThisSession: Boolean,
)

/**
 * Decides when to ask for a Play In-App Review: once, after the 10th saved recipe, at a rest point on the Recipes
 * list, at most once per 90 days, never in the first session, cook mode or recipe detail, and never in a session
 * that already showed a paywall, an automatic Pro prompt or an interstitial. Persists the cap in DataStore.
 */
@Singleton
class ReviewPolicy(
    private val dataStore: DataStore<Preferences>,
    private val clock: () -> Long,
) {
    @Inject
    constructor(dataStore: DataStore<Preferences>) : this(dataStore, System::currentTimeMillis)

    /** The paywall (Pro screen) was shown in this process. */
    @Volatile
    var paywallShownThisSession: Boolean = false
        private set

    fun onPaywallShown() {
        paywallShownThisSession = true
    }

    suspend fun history(): ReviewHistory {
        val prefs = dataStore.data.first()
        return ReviewHistory(
            lastRequestedAt = prefs[LAST_REQUESTED]?.takeIf { it > 0 },
            recipes10Requested = prefs[RECIPES_10_REQUESTED] ?: false,
        )
    }

    /** Records that the flow is being requested now; the cap holds even if the flow then fails or doesn't show. */
    suspend fun recordRequested(trigger: ReviewTrigger) {
        dataStore.edit {
            it[LAST_REQUESTED] = clock()
            when (trigger) {
                ReviewTrigger.RECIPES_10 -> it[RECIPES_10_REQUESTED] = true
            }
        }
    }

    companion object {
        const val RECIPES_TARGET = 10
        const val MIN_INTERVAL_DAYS = 90L
        val MIN_INTERVAL_MS: Long = TimeUnit.DAYS.toMillis(MIN_INTERVAL_DAYS)

        // Same key the earlier "N positive actions" rule used, so a recent request still counts toward the cap.
        private val LAST_REQUESTED = longPreferencesKey("review_last_prompt")
        private val RECIPES_10_REQUESTED = booleanPreferencesKey("review_recipes_10_requested")

        /** The trigger to request now, or null. Pure: drive it with [ReviewContext.now]. */
        fun evaluate(history: ReviewHistory, ctx: ReviewContext): ReviewTrigger? {
            if (ctx.sessionCount <= 1) return null
            if (ctx.screen != ReviewScreen.RECIPES_LIST || !ctx.atRestPoint) return null
            if (ctx.paywallShownThisSession || ctx.proPromptShownThisSession || ctx.interstitialShownThisSession) {
                return null
            }
            val last = history.lastRequestedAt
            // A clock that moved backwards counts as "too soon".
            if (last != null && ctx.now - last < MIN_INTERVAL_MS) return null
            if (history.recipes10Requested || ctx.recipeCount < RECIPES_TARGET) return null
            return ReviewTrigger.RECIPES_10
        }
    }
}

/**
 * Gathers the live situation for [ReviewPolicy] when the user lands on the Recipes list and, if it says yes,
 * starts the Play flow. No custom UI, no pre-question; the app carries on whatever the result.
 */
@Singleton
class ReviewPrompter @Inject constructor(
    private val policy: ReviewPolicy,
    private val recipes: RecipeRepository,
    private val ads: AdsController,
    private val proPrompts: ProPromptController,
    private val analytics: Analytics,
) {
    fun onPaywallShown() = policy.onPaywallShown()

    /**
     * The Recipes list was entered. [interstitialAttempted] is true when the after-recipe interstitial was just
     * shown; [currentScreen] is read last, so a tap during the settle delay cancels the request.
     */
    suspend fun onListArrival(
        activity: Activity,
        atRestPoint: Boolean,
        interstitialAttempted: Boolean,
        currentScreen: () -> ReviewScreen,
    ) {
        if (!atRestPoint || interstitialAttempted) return
        delay(SETTLE_DELAY_MS)
        val ctx = ReviewContext(
            now = System.currentTimeMillis(),
            sessionCount = ads.sessionCount(),
            recipeCount = recipes.count().first(),
            screen = currentScreen(),
            atRestPoint = atRestPoint,
            paywallShownThisSession = policy.paywallShownThisSession,
            proPromptShownThisSession = proPrompts.shownThisSession,
            interstitialShownThisSession = ads.interstitialShownThisSession(),
        )
        val trigger = ReviewPolicy.evaluate(policy.history(), ctx) ?: return
        val resumed = (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
        if (!resumed || activity.isFinishing) return
        // Navigating away cancels the caller; the cap must still be recorded once the request is made.
        withContext(NonCancellable) {
            policy.recordRequested(trigger)
            // A Pro prompt or interstitial must not follow in the same session.
            proPrompts.suppressForSession()
        }
        analytics.logEvent(AnalyticsEvents.REVIEW_PROMPT_REQUESTED, mapOf(AnalyticsParams.TRIGGER to trigger.id))
        launchInAppReview(activity)
    }

    private companion object {
        const val SETTLE_DELAY_MS = 1_500L
    }
}

/** Shows the Play In-App Review sheet. Play decides whether it actually appears (quota); failures are ignored. */
suspend fun launchInAppReview(activity: Activity, onError: (Throwable) -> Unit = {}) {
    try {
        val manager = ReviewManagerFactory.create(activity)
        manager.launchReview(activity, manager.requestReview())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError(e)
    }
}
