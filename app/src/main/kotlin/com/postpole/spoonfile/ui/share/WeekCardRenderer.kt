package com.postpole.spoonfile.ui.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils

/** One day row of the week card. [titles] is empty for a day with no meals. */
data class WeekCardRow(val weekday: String, val titles: List<String>, val moreCount: Int)

/** What the week card shows. Built from the week on screen; contains no Android types so it is easy to test. */
data class WeekCardContent(val heading: String, val rows: List<WeekCardRow>) {
    /** True when no day has a meal. The Share as image action is disabled then. */
    val isEmpty: Boolean get() = rows.all { it.titles.isEmpty() }

    companion object {
        const val MAX_TITLE_CHARS = 36
        const val MAX_TITLES_PER_DAY = 3

        /**
         * One row per entry of [days] (always the 7 days, in order), blank titles dropped. Each title is cut to
         * [MAX_TITLE_CHARS] with an ellipsis; only the first [MAX_TITLES_PER_DAY] are kept and the rest counted.
         */
        fun from(heading: String, days: List<Pair<String, List<String>>>): WeekCardContent =
            WeekCardContent(
                heading = heading,
                rows = days.map { (weekday, titles) ->
                    val clean = titles.map { it.trim() }.filter { it.isNotEmpty() }
                    WeekCardRow(
                        weekday = weekday,
                        titles = clean.take(MAX_TITLES_PER_DAY).map { truncate(it) },
                        moreCount = (clean.size - MAX_TITLES_PER_DAY).coerceAtLeast(0),
                    )
                },
            )

        internal fun truncate(title: String, max: Int = MAX_TITLE_CHARS): String =
            if (title.length <= max) title else title.take(max - 1).trimEnd() + "…"
    }
}

/** Text drawn on the week card, already translated. [empty] is drawn on a day with no meals. */
class WeekCardLabels(val appName: String, val empty: String, val more: (Int) -> String)

/** Draws a [WeekCardContent] to a 1080 px wide bitmap in the same light style as the recipe card. */
object WeekCardRenderer {
    const val WIDTH = RecipeCardRenderer.WIDTH
    private const val PAD = 64
    private const val DAY_WIDTH = 320
    private const val ROW_PAD = 22
    private const val MAX_TITLE_LINES = 2

    private val BACKGROUND = Color.rgb(0xFF, 0xFB, 0xF5)
    private val INK = Color.rgb(0x2B, 0x24, 0x1E)
    private val MUTED = Color.rgb(0x6B, 0x5F, 0x55)
    private val ACCENT = Color.rgb(0xB5, 0x4A, 0x1F)

    private fun paint(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun layout(text: String, paint: TextPaint, width: Int, maxLines: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    fun render(content: WeekCardContent, labels: WeekCardLabels): Bitmap {
        val full = WIDTH - 2 * PAD
        val titleWidth = full - DAY_WIDTH
        val name = layout(labels.appName, paint(64f, ACCENT, bold = true), full, 1)
        val heading = layout(content.heading, paint(44f, MUTED), full, 2)
        val dayPaint = paint(42f, INK, bold = true)
        val itemPaint = paint(44f, INK)
        val mutedPaint = paint(44f, MUTED)
        val morePaint = paint(40f, ACCENT, bold = true)

        class Row(val day: StaticLayout, val lines: List<StaticLayout>) {
            val height = maxOf(day.height, lines.sumOf { it.height + 6 } - 6) + 2 * ROW_PAD
        }
        val rows = content.rows.map { row ->
            val lines = if (row.titles.isEmpty()) {
                listOf(layout(labels.empty, mutedPaint, titleWidth, 1))
            } else {
                row.titles.map { layout(it, itemPaint, titleWidth, MAX_TITLE_LINES) } +
                    listOfNotNull(if (row.moreCount > 0) layout(labels.more(row.moreCount), morePaint, titleWidth, 1) else null)
            }
            Row(layout(row.weekday, dayPaint, DAY_WIDTH - 24, 1), lines)
        }
        val footer = layout(labels.appName, paint(52f, ACCENT, bold = true), full, 1)

        val gap = 24
        val height = PAD + name.height + gap / 2 + heading.height + gap +
            rows.sumOf { it.height + 2 } + 2 * gap + footer.height + PAD

        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)
        var y = PAD.toFloat()
        fun draw(l: StaticLayout, x: Float = PAD.toFloat(), top: Float = y) {
            canvas.save()
            canvas.translate(x, top)
            l.draw(canvas)
            canvas.restore()
        }
        draw(name); y += name.height + gap / 2
        draw(heading); y += heading.height + gap
        val line = Paint().apply { color = MUTED; alpha = 80 }
        rows.forEach { row ->
            canvas.drawRect(PAD.toFloat(), y, (WIDTH - PAD).toFloat(), y + 2, line)
            y += 2
            draw(row.day, top = y + ROW_PAD)
            var ly = y + ROW_PAD
            row.lines.forEach { l -> draw(l, x = (PAD + DAY_WIDTH).toFloat(), top = ly); ly += l.height + 6 }
            y += row.height
        }
        y += 2 * gap
        draw(footer)
        return bitmap
    }
}
