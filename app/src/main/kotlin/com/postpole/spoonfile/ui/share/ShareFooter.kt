package com.postpole.spoonfile.ui.share

/** Which of the three plain-text shares a footer link belongs to (the Play `utm_campaign`). */
enum class ShareSource(val id: String) {
    RECIPE("recipe"),
    SHOPPING_LIST("shopping_list"),
    MEAL_PLAN("meal_plan"),
    RECIPE_IMAGE("recipe_image"),
    MEAL_PLAN_IMAGE("meal_plan_image"),

    /** The Settings "Tell a friend" row: only the Play link's `utm_campaign`, not a `share` event content type. */
    TELL_A_FRIEND("tell_a_friend"),
}

/** The one "Shared from Spoonfile" line and Play link added after a shared text. */
object ShareFooter {
    fun link(applicationId: String, source: ShareSource): String =
        "https://play.google.com/store/apps/details?id=$applicationId" +
            "&referrer=utm_source%3Dspoonfile%26utm_medium%3Dshare%26utm_campaign%3D${source.id}"

    /** [text] trimmed at the end, a blank line, [footerLine], a newline and [link]. Blank text is returned unchanged. */
    fun append(text: String, footerLine: String, link: String): String {
        if (text.isBlank()) return text
        return text.trimEnd() + "\n\n" + footerLine + "\n" + link
    }
}
