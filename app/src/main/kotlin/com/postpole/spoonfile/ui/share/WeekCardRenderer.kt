package com.postpole.spoonfile.ui.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils

/** One row of the week card: a weekday label and the meal titles planned on it (already truncated). */
data class WeekCardDay(val weekday: String, val titles: List<String>, val moreCount: Int)

/** What the week card shows. No Android types, so the layout rules are easy to test. */
data class WeekCardContent(val heading: String, val days: List<WeekCardDay>) {
    val isEmpty: Boolean get() = days.all { it.titles.isEmpty() }

    companion object {
        const val DAYS = 7
        const val MAX_TITLE_CHARS = 40
        const val MAX_TITLES_PER_DAY = 3

        /**
         * Builds exactly [DAYS] rows from [days] (weekday label to titles). Titles are trimmed, blanks dropped and long
         * ones cut at [MAX_TITLE_CHARS] with an ellipsis; each day shows [MAX_TITLES_PER_DAY] titles and counts the rest.
         * Missing days are added as empty rows, extra ones dropped.
         */
        fun from(heading: String, days: List<Pair<String, List<String>>>): WeekCardContent {
            val rows = days.take(DAYS).map { (weekday, titles) ->
                val clean = titles.map { it.trim() }.filter { it.isNotEmpty() }
                WeekCardDay(
                    weekday = weekday,
                    titles = clean.take(MAX_TITLES_PER_DAY).map { truncate(it) },
                    moreCount = (clean.size - MAX_TITLES_PER_DAY).coerceAtLeast(0),
                )
            }
            val padded = rows + List(DAYS - rows.size) { WeekCardDay("", emptyList(), 0) }
            return WeekCardContent(heading.trim(), padded)
        }

        internal fun truncate(title: String): String =
            if (title.length <= MAX_TITLE_CHARS) title else title.take(MAX_TITLE_CHARS).trimEnd() + "…"
    }
}

/** Text drawn on the week card, already translated. */
class WeekCardLabels(
    val more: (Int) -> String,
    val footer: String,
)

/** Draws a [WeekCardContent] to a 1080 px wide bitmap in the recipe card's light style. */
object WeekCardRenderer {
    private const val WIDTH = RecipeCardRenderer.WIDTH
    private const val PAD = 64
    private const val LABEL_WIDTH = 300
    private const val GAP = 24
    private const val ROW_PAD = 20
    private const val EMPTY_DAY = "—"

    private fun layout(text: String, paint: TextPaint, width: Int, maxLines: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    fun render(content: WeekCardContent, labels: WeekCardLabels): Bitmap {
        val ink = RecipeCardRenderer.INK
        val titleWidth = WIDTH - 2 * PAD
        val heading = layout(content.heading.ifBlank { labels.footer }, RecipeCardRenderer.paint(60f, ink, true), titleWidth, 2)
        val bodyWidth = WIDTH - 2 * PAD - LABEL_WIDTH
        val dayPaint = RecipeCardRenderer.paint(44f, RecipeCardRenderer.ACCENT, true)
        val mealPaint = RecipeCardRenderer.paint(44f, ink)
        val emptyPaint = RecipeCardRenderer.paint(44f, RecipeCardRenderer.MUTED)
        val morePaint = RecipeCardRenderer.paint(40f, RecipeCardRenderer.ACCENT, true)
        val footer = layout(labels.footer, RecipeCardRenderer.paint(52f, RecipeCardRenderer.ACCENT, true), titleWidth, 1)

        class Row(val label: StaticLayout, val lines: List<StaticLayout>) {
            val height = maxOf(label.height, lines.sumOf { it.height }) + 2 * ROW_PAD
        }
        val rows = content.days.map { day ->
            val lines = if (day.titles.isEmpty()) {
                listOf(layout(EMPTY_DAY, emptyPaint, bodyWidth, 1))
            } else {
                day.titles.map { layout(it, mealPaint, bodyWidth, 1) } +
                    listOfNotNull(day.moreCount.takeIf { it > 0 }?.let { layout(labels.more(it), morePaint, bodyWidth, 1) })
            }
            Row(layout(day.weekday, dayPaint, LABEL_WIDTH - GAP, 1), lines)
        }

        val height = PAD + heading.height + GAP + rows.sumOf { it.height + 2 } + 2 * GAP + footer.height + PAD
        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(RecipeCardRenderer.BACKGROUND)
        val rule = Paint().apply { color = RecipeCardRenderer.MUTED; alpha = 80 }
        var y = PAD.toFloat()
        fun draw(l: StaticLayout, x: Float, top: Float) {
            canvas.save()
            canvas.translate(x, top)
            l.draw(canvas)
            canvas.restore()
        }
        draw(heading, PAD.toFloat(), y)
        y += heading.height + GAP
        rows.forEach { row ->
            canvas.drawRect(PAD.toFloat(), y, (WIDTH - PAD).toFloat(), y + 2, rule)
            y += 2
            draw(row.label, PAD.toFloat(), y + ROW_PAD)
            var lineY = y + ROW_PAD
            row.lines.forEach { draw(it, (PAD + LABEL_WIDTH).toFloat(), lineY); lineY += it.height }
            y += row.height
        }
        y += 2 * GAP
        draw(footer, PAD.toFloat(), y)
        return bitmap
    }
}
