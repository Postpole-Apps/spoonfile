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

/** One row of the week card: the weekday name and the (already shortened) titles planned that day. */
data class WeekCardDay(val weekday: String, val titles: List<String>)

/**
 * What the week card shows: a heading and always exactly [DAYS] rows. Contains no Android types so it is easy to
 * test. Days without meals keep an empty list; the renderer draws them as empty.
 */
data class WeekCardContent(val heading: String, val days: List<WeekCardDay>) {
    val hasMeals: Boolean get() = days.any { it.titles.isNotEmpty() }

    companion object {
        const val DAYS = 7
        const val MAX_TITLE_CHARS = 36
        const val MAX_TITLES_PER_DAY = 3

        /** [title] trimmed and cut to [MAX_TITLE_CHARS] characters plus an ellipsis when longer. */
        fun shorten(title: String): String {
            val t = title.trim()
            return if (t.length <= MAX_TITLE_CHARS) t else t.take(MAX_TITLE_CHARS).trimEnd() + "…"
        }

        /** Builds the content from `weekday to titles` pairs. Blank titles are dropped; the list is padded or cut to 7 days. */
        fun from(heading: String, days: List<Pair<String, List<String>>>): WeekCardContent {
            val rows = days.take(DAYS).map { (weekday, titles) ->
                WeekCardDay(weekday, titles.map(::shorten).filter { it.isNotEmpty() }.take(MAX_TITLES_PER_DAY))
            }
            return WeekCardContent(heading.trim(), rows + List((DAYS - rows.size).coerceAtLeast(0)) { WeekCardDay("", emptyList()) })
        }
    }
}

/** Text drawn on the card, already translated. */
class WeekCardLabels(val appName: String, val emptyDay: String)

/** Draws a [WeekCardContent] to a 1080 px wide bitmap in the same light style as the recipe card. */
object WeekCardRenderer {
    const val WIDTH = RecipeCardRenderer.WIDTH
    private const val PAD = 64
    private const val LABEL_WIDTH = 300
    private const val ROW_PAD = 22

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
        val titleWidth = full - LABEL_WIDTH
        val heading = layout(labels.appName, paint(72f, INK, bold = true), full, 1)
        val sub = layout(content.heading, paint(44f, MUTED), full, 2)
        val rows = content.days.map { day ->
            val label = layout(day.weekday, paint(44f, ACCENT, bold = true), LABEL_WIDTH - 24, 1)
            val body = if (day.titles.isEmpty()) {
                listOf(layout(labels.emptyDay, paint(46f, MUTED), titleWidth, 1))
            } else {
                day.titles.map { layout(it, paint(46f, INK), titleWidth, 1) }
            }
            label to body
        }
        val gap = 24
        val rowHeights = rows.map { (l, b) -> maxOf(l.height, b.sumOf { it.height }) + 2 * ROW_PAD }
        val height = PAD + heading.height + gap / 2 + sub.height + 2 * gap + rowHeights.sum() + PAD

        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)
        var y = PAD.toFloat()
        fun draw(l: StaticLayout, x: Float, top: Float) {
            canvas.save()
            canvas.translate(x, top)
            l.draw(canvas)
            canvas.restore()
        }
        draw(heading, PAD.toFloat(), y); y += heading.height + gap / 2
        draw(sub, PAD.toFloat(), y); y += sub.height + 2 * gap
        val line = Paint().apply { color = MUTED; alpha = 90 }
        rows.forEachIndexed { i, (label, body) ->
            canvas.drawRect(PAD.toFloat(), y, (WIDTH - PAD).toFloat(), y + 2, line)
            draw(label, PAD.toFloat(), y + ROW_PAD)
            var by = y + ROW_PAD
            body.forEach { draw(it, (PAD + LABEL_WIDTH).toFloat(), by); by += it.height }
            y += rowHeights[i]
        }
        return bitmap
    }
}
