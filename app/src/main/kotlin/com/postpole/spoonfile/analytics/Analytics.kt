package com.postpole.spoonfile.analytics

/** Event and parameter names. Values mirror Firebase's standard names where one exists. */
object AnalyticsEvents {
    const val APP_OPEN = "app_open"
    const val FIRST_LAUNCH = "first_launch"
    const val SCREEN_VIEW = "screen_view"
    const val PRO_SCREEN_VIEW = "pro_screen_view"
    const val PURCHASE_STARTED = "purchase_started"
    const val PURCHASE = "purchase"
    const val PURCHASE_RESTORED = "purchase_restored"
    const val BACKUP_EXPORTED = "backup_exported"
    const val BACKUP_IMPORTED = "backup_imported"

    /** A Restore was rejected. Params: REASON only (a BackupRejection id). */
    const val BACKUP_IMPORT_REJECTED = "backup_import_rejected"

    // --- Remove ads (see docs/ads-analytics.md). Params: PRODUCT_ID, PRICE_MICROS, CURRENCY only. ---

    /** The Remove ads offer was shown to the user. */
    const val REMOVE_ADS_PAYWALL_VIEW = "remove_ads_paywall_view"

    /** The Play purchase sheet for `remove_ads` was launched. */
    const val REMOVE_ADS_PURCHASE_START = "remove_ads_purchase_start"

    /** A fresh `remove_ads` purchase completed. Never logged for Restore / refresh. */
    const val REMOVE_ADS_PURCHASE_SUCCESS = "remove_ads_purchase_success"

    /** Cancelled, errored or could-not-launch purchase flow. Adds [AnalyticsParams.RESULT]. */
    const val REMOVE_ADS_PURCHASE_FAIL = "remove_ads_purchase_fail"

    /** Entry point into the Remove ads offer. Param: [AnalyticsParams.SOURCE] (an [AdPaywallSource] value). */
    const val AD_PAYWALL_ENTRY = "ad_paywall_entry"

    /** Params: [AnalyticsParams.IMPORT_SOURCE] and [AnalyticsParams.RESULT] only. Never a URL, domain or recipe text. */
    const val RECIPE_IMPORT = "recipe_import"

    // --- Meal plan (Pro). Params: ITEM_COUNT only. Never recipe ids / titles, ingredient text or dates. ---

    /** A Pro user opened the meal plan. [AnalyticsParams.ITEM_COUNT] = entries in the visible week. */
    const val MEAL_PLAN_VIEW = "meal_plan_view"

    /** A recipe was added to the plan. */
    const val MEAL_PLAN_ADD = "meal_plan_add"

    /** A planned recipe was moved to another day. No params. */
    const val MEAL_PLAN_MOVE = "meal_plan_move"

    /** Undo was tapped after removing a planned recipe. No params. */
    const val MEAL_PLAN_REMOVE_UNDO = "meal_plan_remove_undo"

    /** A recipe was duplicated from its detail menu. [AnalyticsParams.HAS_PHOTO] says whether the copy has a photo. */
    const val RECIPE_DUPLICATED = "recipe_duplicated"

    /** Plan ingredients were added to the shopping list. [AnalyticsParams.ITEM_COUNT] = lines added. */
    const val MEAL_PLAN_SHOP = "meal_plan_shop"

    // --- Today's plan card on the Recipes list (Pro). Params: TARGET only; never recipe ids, titles or dates. ---

    /** A tap on the Today's plan card. [AnalyticsParams.TARGET] is a [TodayPlanTarget] value. */
    const val TODAY_PLAN_TAP = "today_plan_tap"

    /** A tap on a card in the Recipes tab's "Cook again" row. No params: never recipe ids or titles. */
    const val COOK_AGAIN_TAP = "cook_again_tap"

    /** "Surprise me" or "Try another" produced a pick on the Recipes tab. No params: never recipe ids or titles. */
    const val RECIPE_PICK = "recipe_pick"

    /** A Recipes-tab filter chip was switched on. [AnalyticsParams.TARGET] is a [FilterTarget] value; no recipe data. */
    const val FILTER_USED = "filter_used"

    /** The top-bar "N of 75 recipes" counter was tapped. No params; the Pro view it opens carries TRIGGER `pro_meter`. */
    const val PRO_METER_TAP = "pro_meter_tap"

    /** A button on the first-run Recipes empty state was tapped. [AnalyticsParams.TARGET] is an [EmptyStateTarget] value. */
    const val EMPTY_STATE_ACTION = "empty_state_action"

    /** Cook feedback sheet saved something. [AnalyticsParams.FIELDS] is a [CookFeedbackFields] value. */
    const val COOK_FEEDBACK_SAVED = "cook_feedback_saved"

    /** Cook feedback sheet closed without saving. [AnalyticsParams.METHOD] is a [CookFeedbackDismissMethod] value. */
    const val COOK_FEEDBACK_SKIPPED = "cook_feedback_skipped"

    /** Cook mode text size changed. [AnalyticsParams.VALUE] is a `CookTextSize.analyticsValue`; no recipe data. */
    const val COOK_TEXT_SIZE = "cook_text_size"

    // --- Automatic Pro prompts. Params: TRIGGER and SURFACE (and METHOD on dismiss); enums only. ---

    /** An automatic Pro prompt (card or sheet) was put on screen. */
    const val PRO_PROMPT_SHOWN = "pro_prompt_shown"

    /** The prompt was dismissed. Adds [AnalyticsParams.METHOD] (a [ProPromptDismissMethod] value). */
    const val PRO_PROMPT_DISMISSED = "pro_prompt_dismissed"

    /** The prompt's call to action (open the Pro screen) was tapped. */
    const val PRO_PROMPT_CTA_TAP = "pro_prompt_cta_tap"

    /** The Play In-App Review flow was requested. Param: [AnalyticsParams.TRIGGER] (`recipes_10`) only. */
    const val REVIEW_PROMPT_REQUESTED = "review_prompt_requested"

    // --- Shopping list remove / undo. Params: SOURCE (a [ShoppingRemoveSource] value) and ITEM_COUNT only. ---

    /** One row was removed, or checked rows were cleared. [AnalyticsParams.ITEM_COUNT] = rows removed. */
    const val SHOPPING_ITEMS_REMOVED = "shopping_items_removed"

    /** The Undo after a remove / clear was tapped. [AnalyticsParams.ITEM_COUNT] = rows restored. */
    const val SHOPPING_REMOVE_UNDONE = "shopping_remove_undone"

    /** A quick-add suggestion on the Shopping list was tapped. No params: never item text. */
    const val SHOPPING_SUGGESTION_TAP = "shopping_suggestion_tap"

    /** "Share list" was chosen in the Shopping list menu. No params: never item text. */
    const val SHOPPING_LIST_SHARE = "shopping_list_share"

    // --- Share footer. Params: CONTENT_TYPE and FOOTER only. Never recipe data. ---

    /** The share chooser was launched (the standard GA4 name). Params: [AnalyticsParams.CONTENT_TYPE], [AnalyticsParams.FOOTER]. */
    const val SHARE = "share"

    /** The Settings switch really changed. Param: [AnalyticsParams.FOOTER] (`on` | `off`). */
    const val SHARE_FOOTER_TOGGLED = "share_footer_toggled"

    /** The Settings "Tell a friend" row was tapped. No params. */
    const val SHARE_APP = "share_app"
}

object AnalyticsParams {
    const val SCREEN_NAME = "screen_name"
    const val VALUE = "value"
    const val CURRENCY = "currency"
    const val ITEM_ID = "item_id"
    const val ITEM_COUNT = "item_count"
    const val FORMAT = "format"
    const val IMPORT_SOURCE = "import_source"
    const val RESULT = "result"
    const val REASON = "reason"
    const val PRODUCT_ID = "product_id"
    const val PRICE_MICROS = "price_micros"

    /**
     * An [AdPaywallSource] value on `ad_paywall_entry`; a [ShoppingRemoveSource] value on
     * `shopping_items_removed` and `shopping_remove_undone`.
     */
    const val SOURCE = "source"

    /**
     * Why the Pro screen was opened: `auto_<trigger>` for an automatic prompt, or the bare trigger on `pro_prompt_*`
     * events. Triggers: `recipes_milestone`, `cook_or_save_milestone`, `recipe_cap_near`, `imports_3`.
     * Free user's Meal plan example week: `meal_plan_preview` (on the Pro screen view).
     * "See Pro" on a Paprika import result that stopped at the free limit: `import_limit` (on the Pro screen view).
     * On `review_prompt_requested`: `recipes_10`.
     */
    const val TRIGGER = "trigger"

    /** `card` or `sheet`. */
    const val SURFACE = "surface"

    /** A [ProPromptDismissMethod] or [CookFeedbackDismissMethod] value. */
    const val METHOD = "method"

    /** A [CookFeedbackFields] value on `cook_feedback_saved`. */
    const val FIELDS = "fields"

    /** A [TodayPlanTarget] value on `today_plan_tap`. */
    const val TARGET = "target"

    /** Boolean on `recipe_duplicated`: the copy has a photo. */
    const val HAS_PHOTO = "has_photo"

    /** `recipe` | `shopping_list` | `meal_plan` | `recipe_image` | `meal_plan_image` on `share`. */
    const val CONTENT_TYPE = "content_type"

    /** `on` | `off` on `share` and `share_footer_toggled`. */
    const val FOOTER = "footer"
}

/** Values for [AnalyticsParams.TARGET] on `today_plan_tap`. */
object TodayPlanTarget {
    const val RECIPE = "recipe"
    const val COOK = "cook"
    const val WEEK = "week"
}

/** Values for [AnalyticsParams.TARGET] on `empty_state_action`. */
object EmptyStateTarget {
    const val LINK = "link"
    const val SCAN = "scan"
    const val PAPRIKA = "paprika"
    const val MANUAL = "manual"
}

/** Values for [AnalyticsParams.TARGET] on `filter_used`. */
object FilterTarget {
    const val QUICK = "quick"
    const val UNCOOKED = "uncooked"
}

/** Values for [AnalyticsParams.METHOD] on `pro_prompt_dismissed`. */
object ProPromptDismissMethod {
    const val CLOSE = "close"
    const val NOT_NOW = "not_now"

    /** Scrim tap or system back. */
    const val SWIPE = "swipe"
}

/** Values for [AnalyticsParams.FIELDS] on `cook_feedback_saved`. */
object CookFeedbackFields {
    const val RATING = "rating"
    const val NOTE = "note"
    const val RATING_AND_NOTE = "rating_and_note"
}

/** Values for [AnalyticsParams.METHOD] on `cook_feedback_skipped`. */
object CookFeedbackDismissMethod {
    const val SKIP = "skip"

    /** Scrim tap, swipe down or system back. */
    const val SWIPE = "swipe"
}

/** Values for [AnalyticsParams.SOURCE] on `ad_paywall_entry`. Only the settings row exists today. */
object AdPaywallSource {
    const val SETTINGS_ROW = "settings_row"
    const val INTERSTITIAL_CLOSE = "interstitial_close"
    const val BANNER_OVERFLOW = "banner_overflow"
}

/** Values for [AnalyticsParams.SOURCE] on `shopping_items_removed` and `shopping_remove_undone`. */
object ShoppingRemoveSource {
    const val ROW = "row"
    const val CLEAR_CHECKED = "clear_checked"
}

/** Values for [AnalyticsParams.RESULT] on `remove_ads_purchase_fail`. */
object PurchaseFailResult {
    const val CANCELED = "canceled"
    const val ERROR = "error"
    const val LAUNCH_FAILED = "launch_failed"
}

/**
 * App-facing analytics + crash reporting seam. Backed by Firebase when the app has a
 * google-services.json, otherwise [NoOpAnalytics]. Never put personal data in params.
 */
interface Analytics {
    /** Values may be String, Long, Int, Double or Boolean. */
    fun logEvent(name: String, params: Map<String, Any> = emptyMap())

    fun setUserProperty(name: String, value: String?)

    fun logScreenView(screenName: String)

    /** Records a handled exception (Crashlytics non-fatal). */
    fun recordNonFatal(throwable: Throwable)
}

/** Used when Firebase isn't configured: every call is safe and does nothing. */
object NoOpAnalytics : Analytics {
    override fun logEvent(name: String, params: Map<String, Any>) = Unit
    override fun setUserProperty(name: String, value: String?) = Unit
    override fun logScreenView(screenName: String) = Unit
    override fun recordNonFatal(throwable: Throwable) = Unit
}
