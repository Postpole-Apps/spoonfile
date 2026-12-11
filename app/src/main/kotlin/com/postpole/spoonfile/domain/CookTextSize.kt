package com.postpole.spoonfile.domain

/** Cook mode text size, applied on top of the system font scale. [analyticsValue] carries no user data. */
enum class CookTextSize(val multiplier: Float, val analyticsValue: String) {
    NORMAL(1.0f, "normal"),
    LARGE(1.2f, "large"),
    LARGER(1.4f, "larger"),
    LARGEST(1.6f, "largest"),
    ;

    companion object {
        /** Combined (system x level) scale never goes past the 2.0 layouts verified in the large-font tests. */
        const val MAX_COMBINED_SCALE = 2.0f

        /** Unknown or missing stored values read as [NORMAL]. */
        fun fromStored(name: String?): CookTextSize = entries.firstOrNull { it.name == name } ?: NORMAL

        /**
         * The extra factor to apply for [level] given the [systemFontScale]: the level's multiplier, reduced so that
         * system x factor stays within [MAX_COMBINED_SCALE]. Never below 1 (the system scale is never shrunk).
         */
        fun effectiveMultiplier(systemFontScale: Float, level: CookTextSize): Float {
            val system = if (systemFontScale > 0f) systemFontScale else 1f
            return minOf(level.multiplier, MAX_COMBINED_SCALE / system).coerceAtLeast(1f)
        }
    }
}
