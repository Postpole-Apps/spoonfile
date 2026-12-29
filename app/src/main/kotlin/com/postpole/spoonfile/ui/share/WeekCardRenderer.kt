package com.postpole.spoonfile.ui.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils

/** One day on the week card. [titles] are already trimmed and shortened; [moreCount] counts the ones left out. */
data class WeekCardRow(val weekday: String, val titles: List<String>, val moreCount: Int) {
    val isEmpty: Boolean get() = titles.isEmpty()
}

/** What the week card shows. No Android types, so it is easy to test. */
data class WeekCardContent(val heading: String, val rows: List<WeekCardRow>) {
    companion object {
        const val DAYS = 7
        const val MAX_TITLES_PER_DAY = 3
        const val MAX_TITLE_CHARS = 40

        /** Blank-collapsed [title] cut to [max] characters with an ellipsis, never splitting a surrogate pair. */
        fun shorten(title: String, max: Int = MAX_TITLE_CHARS): String {
            val clean = title.trim().replace(Regex("\\s+"), " ")
            if (clean.length <= max) return clean
            var end = (max - 1).coerceAtLeast(0)
            if (end > 0 && Character.isHighSurrogate(clean[end - 1])) end--
            return clean.take(end).trimEnd() + "…"
        }

        /** Seven rows at most, in the order given; days with no (non-blank) titles are kept as empty rows. */
        fun from(heading: String, days: List<Pair<String, List<String>>>): WeekCardContent =
            WeekCardContent(
                heading = heading.trim(),
                rows = days.take(DAYS).map { (weekday, titles) ->
                    val clean = titles.map { shorten(it) }.filter { it.isNotEmpty() }
                    WeekCardRow(
                        weekday = weekday.trim(),
                        titles = clean.take(MAX_TITLES_PER_DAY),
                        moreCount = (clean.size - MAX_TITLES_PER_DAY).coerceAtLeast(0),
                    )
                },
            )
    }
}

/** Text drawn on the week card, already translated. */
class WeekCardLabels(
    val more: (Int) -> String,
    val footer: String,
)

/** Draws a [WeekCardContent] as a 1080 px wide card in the recipe card's light style. Share plumbing is [RecipeCardRenderer]'s. */
object WeekCardRenderer {
    const val CACHE_PREFIX = "week-card"
    private const val LABEL_WIDTH = 300
    private const val ROW_PAD = 22
    private const val GAP = 24

    private fun layout(text: String, paint: TextPaint, width: Int, maxLines: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    fun render(content: WeekCardContent, labels: WeekCardLabels): Bitmap {
        val pad = RecipeCardRenderer.PAD
        val width = RecipeCardRenderer.WIDTH
        val fullWidth = width - 2 * pad
        val textWidth = fullWidth - LABEL_WIDTH

        val heading = layout(content.heading.ifBlank { labels.footer }, RecipeCardRenderer.paint(56f, RecipeCardRenderer.INK, bold = true), fullWidth, 2)
        val footer = layout(labels.footer, RecipeCardRenderer.paint(52f, RecipeCardRenderer.ACCENT, bold = true), fullWidth, 1)
        val dayPaint = RecipeCardRenderer.paint(42f, RecipeCardRenderer.ACCENT, bold = true)
        val mealPaint = RecipeCardRenderer.paint(44f, RecipeCardRenderer.INK)
        val emptyPaint = RecipeCardRenderer.paint(44f, RecipeCardRenderer.MUTED)
        val morePaint = RecipeCardRenderer.paint(40f, RecipeCardRenderer.ACCENT, bold = true)

        class Row(val day: StaticLayout, val meals: StaticLayout, val more: StaticLayout?) {
            val height get() = maxOf(day.height, meals.height + (more?.height ?: 0)) + 2 * ROW_PAD
        }

        val rows = content.rows.map { r ->
            Row(
                day = layout(r.weekday, dayPaint, LABEL_WIDTH - GAP, 1),
                meals = if (r.isEmpty) layout("—", emptyPaint, textWidth, 1) else layout(r.titles.joinToString("\n"), mealPaint, textWidth, r.titles.size * 2),
                more = if (r.moreCount > 0) layout(labels.more(r.moreCount), morePaint, textWidth, 1) else null,
            )
        }

        val height = pad + heading.height + GAP + rows.sumOf { it.height + 2 } + 2 * GAP + 2 + GAP + footer.height + pad
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(RecipeCardRenderer.BACKGROUND)
        val line = Paint().apply { color = RecipeCardRenderer.MUTED; alpha = 90 }
        var y = pad.toFloat()
        fun draw(l: StaticLayout, x: Int) {
            canvas.save()
            canvas.translate(x.toFloat(), y)
            l.draw(canvas)
            canvas.restore()
        }
        draw(heading, pad)
        y += heading.height + GAP
        rows.forEach { row ->
            canvas.drawRect(pad.toFloat(), y, (width - pad).toFloat(), y + 2, line)
            y += 2 + ROW_PAD
            draw(row.day, pad)
            draw(row.meals, pad + LABEL_WIDTH)
            row.more?.let {
                y += row.meals.height
                draw(it, pad + LABEL_WIDTH)
                y -= row.meals.height
            }
            y += row.height - ROW_PAD // the content height plus the bottom padding
        }
        y += 2 * GAP
        canvas.drawRect(pad.toFloat(), y, (width - pad).toFloat(), y + 2, Paint().apply { color = RecipeCardRenderer.MUTED })
        y += 2 + GAP
        draw(footer, pad)
        return bitmap
    }
}
