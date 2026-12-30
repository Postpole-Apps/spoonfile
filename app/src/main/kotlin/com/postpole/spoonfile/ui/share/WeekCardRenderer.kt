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

/** One day row of the week card. [titles] is empty for a day with nothing planned. */
data class WeekCardRow(val weekday: String, val titles: List<String>)

/** What the week card shows: always 7 rows. No Android types, so it is easy to test. */
data class WeekCardContent(val heading: String, val rows: List<WeekCardRow>) {
    val isEmpty: Boolean get() = rows.all { it.titles.isEmpty() }

    companion object {
        const val DAYS = 7
        const val MAX_TITLE_CHARS = 40

        /** [title] trimmed and cut to [max] characters plus an ellipsis when longer. */
        fun truncate(title: String, max: Int = MAX_TITLE_CHARS): String {
            val t = title.trim()
            return if (t.length <= max) t else t.take(max).trimEnd() + "…"
        }

        /** Seven rows from [days] (weekday label to recipe titles): blank titles dropped, long ones truncated. */
        fun from(heading: String, days: List<Pair<String, List<String>>>): WeekCardContent {
            val rows = days.take(DAYS).map { (weekday, titles) ->
                WeekCardRow(weekday, titles.filter { it.isNotBlank() }.map { truncate(it) })
            }
            val padded = rows + List((DAYS - rows.size).coerceAtLeast(0)) { WeekCardRow("", emptyList()) }
            return WeekCardContent(heading, padded)
        }
    }
}

/** Text drawn on the card, already translated. [link] is the short Play address shown under the app name. */
class WeekCardLabels(val appName: String, val link: String)

/** Draws a [WeekCardContent] to a [WIDTH]-wide bitmap in the same light style as the recipe card. */
object WeekCardRenderer {
    const val WIDTH = RecipeCardRenderer.WIDTH
    private const val PAD = 64
    private const val DAY_COLUMN = 300
    private const val ROW_PAD = 20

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

    private const val MIN_DAY_SIZE = 24f

    /** Largest size from [start] down in 2 px steps (not below [min]) for which [fits] is true. Pure, no Paint. */
    internal fun fitSize(start: Float, min: Float = MIN_DAY_SIZE, fits: (Float) -> Boolean): Float {
        var size = start
        while (size > min && !fits(size)) size -= 2f
        return size
    }

    /** Copy of [base] with its text size reduced until [text] fits [width] on one line (down to [MIN_DAY_SIZE]). */
    internal fun fitted(text: String, base: TextPaint, width: Int): TextPaint {
        val start = base.textSize
        val p = TextPaint(base)
        p.textSize = fitSize(start) { s ->
            p.textSize = s
            p.measureText(text) <= width
        }
        return p
    }

    fun render(content: WeekCardContent, labels: WeekCardLabels): Bitmap {
        val full = WIDTH - 2 * PAD
        val titleWidth = full - DAY_COLUMN
        val heading = layout(content.heading, paint(56f, INK, bold = true), full, 2)
        val dayPaint = paint(46f, ACCENT, bold = true)
        val mealPaint = paint(44f, INK)
        val rows = content.rows.map { row ->
            val day = layout(row.weekday, fitted(row.weekday, dayPaint, DAY_COLUMN - 24), DAY_COLUMN - 24, 1)
            val meals = row.titles.takeIf { it.isNotEmpty() }?.let { layout(it.joinToString(", "), mealPaint, titleWidth, 3) }
            day to meals
        }
        val name = layout(labels.appName, paint(52f, ACCENT, bold = true), full, 1)
        val link = layout(labels.link, paint(32f, MUTED), full, 2)

        val rowHeights = rows.map { (d, m) -> maxOf(d.height, m?.height ?: 0) + 2 * ROW_PAD }
        val gap = 24
        val height = PAD + heading.height + gap + rowHeights.sum() + 2 + 2 * gap + name.height + 8 + link.height + PAD

        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)
        val rule = Paint().apply { color = MUTED; alpha = 90 }
        var y = PAD.toFloat()
        fun draw(l: StaticLayout, x: Float) {
            canvas.save()
            canvas.translate(x, y)
            l.draw(canvas)
            canvas.restore()
        }
        draw(heading, PAD.toFloat())
        y += heading.height + gap
        rows.forEachIndexed { i, (day, meals) ->
            canvas.drawRect(PAD.toFloat(), y, (WIDTH - PAD).toFloat(), y + 2, rule)
            y += ROW_PAD
            draw(day, PAD.toFloat())
            if (meals != null) draw(meals, (PAD + DAY_COLUMN).toFloat())
            y += rowHeights[i] - ROW_PAD
        }
        canvas.drawRect(PAD.toFloat(), y, (WIDTH - PAD).toFloat(), y + 2, rule)
        y += 2 + 2 * gap
        draw(name, PAD.toFloat())
        y += name.height + 8
        draw(link, PAD.toFloat())
        return bitmap
    }
}
