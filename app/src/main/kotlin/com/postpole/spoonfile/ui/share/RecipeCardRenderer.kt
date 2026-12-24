package com.postpole.spoonfile.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.data.writeAtomically
import java.io.File
import java.io.IOException

/** What a recipe card shows. Built from a recipe; contains no Android types so it is easy to test. */
data class RecipeCardContent(
    val title: String,
    val servings: String?,
    val totalMinutes: Int?,
    val ingredients: List<String>,
    val moreCount: Int,
) {
    companion object {
        const val MAX_INGREDIENTS = 6

        /** Ingredient lines only (headers skipped, blanks skipped); the first 6 are shown, the rest counted. */
        fun from(details: RecipeWithDetails): RecipeCardContent {
            val r = details.recipe
            val lines = details.ingredients
                .filter { !it.isHeader && it.text.isNotBlank() }
                .map { it.text.trim() }
            val servings = r.servingsText?.trim()?.takeIf { it.isNotEmpty() }
                ?: r.servings?.let { if (it == Math.floor(it)) it.toLong().toString() else it.toString() }
            val total = r.totalMinutes?.takeIf { it > 0 }
                ?: ((r.prepMinutes ?: 0) + (r.cookMinutes ?: 0)).takeIf { it > 0 }
            return RecipeCardContent(
                title = r.title.trim(),
                servings = servings,
                totalMinutes = total,
                ingredients = lines.take(MAX_INGREDIENTS),
                moreCount = (lines.size - MAX_INGREDIENTS).coerceAtLeast(0),
            )
        }
    }
}

/** Text drawn on the card, already translated. */
class RecipeCardLabels(
    val servings: String,
    val total: String,
    val minutes: (Int) -> String,
    val more: (Int) -> String,
    val footer: String,
)

/** Draws a [RecipeCardContent] to a fixed-width bitmap, and hands the PNG to the share sheet. */
object RecipeCardRenderer {
    const val WIDTH = 1080
    private const val PAD = 64
    private const val PHOTO_HEIGHT = 560
    private const val MAX_TITLE_LINES = 3
    private const val CARD_DIR = "cards"

    private val BACKGROUND = Color.rgb(0xFF, 0xFB, 0xF5)
    private val INK = Color.rgb(0x2B, 0x24, 0x1E)
    private val MUTED = Color.rgb(0x6B, 0x5F, 0x55)
    private val ACCENT = Color.rgb(0xB5, 0x4A, 0x1F)

    private fun paint(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun layout(text: String, paint: TextPaint, maxLines: Int): StaticLayout {
        val width = WIDTH - 2 * PAD
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }

    /** Renders the card. [photo] may be null (no photo, or one that could not be loaded). */
    fun render(content: RecipeCardContent, photo: Bitmap?, labels: RecipeCardLabels): Bitmap {
        val title = layout(content.title.ifBlank { labels.footer }, paint(72f, INK, bold = true), MAX_TITLE_LINES)
        val meta = listOfNotNull(
            content.servings?.let { "${labels.servings}: $it" },
            content.totalMinutes?.let { "${labels.total}: ${labels.minutes(it)}" },
        ).joinToString("  ·  ").takeIf { it.isNotEmpty() }?.let { layout(it, paint(44f, MUTED), 1) }
        val ingredientPaint = paint(46f, INK)
        val items = content.ingredients.map { layout("•  $it", ingredientPaint, 1) }
        val more = if (content.moreCount > 0) layout(labels.more(content.moreCount), paint(44f, ACCENT, bold = true), 1) else null
        val footer = layout(labels.footer, paint(52f, ACCENT, bold = true), 1)

        val gap = 24
        var height = PAD
        if (photo != null) height += PHOTO_HEIGHT - PAD
        height += title.height
        if (meta != null) height += gap + meta.height
        if (items.isNotEmpty()) height += 2 * gap + items.sumOf { it.height + 12 }
        if (more != null) height += gap / 2 + more.height
        height += 2 * gap + 2 + gap + footer.height + PAD

        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)
        var y = 0f
        if (photo != null && photo.width > 0 && photo.height > 0) {
            canvas.drawBitmap(photo, centerCrop(photo, WIDTH, PHOTO_HEIGHT), Rect(0, 0, WIDTH, PHOTO_HEIGHT), Paint(Paint.FILTER_BITMAP_FLAG))
            y = PHOTO_HEIGHT.toFloat() + PAD
        } else {
            y = PAD.toFloat()
        }
        fun draw(l: StaticLayout) {
            canvas.save()
            canvas.translate(PAD.toFloat(), y)
            l.draw(canvas)
            canvas.restore()
            y += l.height
        }
        draw(title)
        if (meta != null) { y += gap; draw(meta) }
        if (items.isNotEmpty()) {
            y += 2 * gap
            items.forEach { draw(it); y += 12 }
        }
        if (more != null) { y += gap / 2; draw(more) }
        y += 2 * gap
        canvas.drawRect(PAD.toFloat(), y, (WIDTH - PAD).toFloat(), y + 2, Paint().apply { color = MUTED })
        y += 2 + gap
        draw(footer)
        return bitmap
    }

    /**
     * Renders [details] as a card. The photo comes from [loadPhoto]; if it is missing, revoked, unreadable or the
     * loader throws, the card is drawn without one.
     */
    suspend fun renderRecipe(
        details: RecipeWithDetails,
        labels: RecipeCardLabels,
        loadPhoto: suspend (name: String) -> Bitmap?,
    ): Bitmap {
        val photo = details.recipe.imageFile?.let { name ->
            try {
                loadPhoto(name)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        return render(RecipeCardContent.from(details), photo, labels)
    }

    /** The source rect that fills [w] x [h] without distortion. */
    private fun centerCrop(src: Bitmap, w: Int, h: Int): Rect {
        val target = w.toFloat() / h
        val have = src.width.toFloat() / src.height
        return if (have > target) {
            val cropW = (src.height * target).toInt().coerceAtLeast(1)
            val left = (src.width - cropW) / 2
            Rect(left, 0, left + cropW, src.height)
        } else {
            val cropH = (src.width / target).toInt().coerceAtLeast(1)
            val top = (src.height - cropH) / 2
            Rect(0, top, src.width, top + cropH)
        }
    }

    /** Deletes every earlier card from the cache, then writes [bitmap] as a PNG there. Returns the new file. */
    @Throws(IOException::class)
    fun writeToCache(cacheDir: File, bitmap: Bitmap, prefix: String = "recipe-card"): File =
        writeToCache(cacheDir, prefix) { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }

    /** As above, with the encoder passed in ([encode] returns false on failure), so tests can make the stream fail. */
    @Throws(IOException::class)
    internal fun writeToCache(cacheDir: File, prefix: String, encode: (java.io.OutputStream) -> Boolean): File {
        val dir = File(cacheDir, CARD_DIR)
        try {
            dir.listFiles()?.forEach { it.delete() }
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create the card folder")
            val file = File(dir, prefix + "-" + System.currentTimeMillis() + ".png")
            // Through a temp file, so a full disk never leaves a truncated PNG that the share sheet would send.
            writeAtomically(file) { out ->
                if (!encode(out)) throw IOException("PNG encode failed")
            }
            return file
        } catch (e: SecurityException) {
            throw IOException("Cache write not allowed", e)
        }
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** The `ACTION_SEND` for the card. [text] is optional (the Play link text); null leaves out `EXTRA_TEXT`. */
    fun shareIntent(uri: Uri, subject: String, text: String?): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            if (text != null) putExtra(Intent.EXTRA_TEXT, text)
            clipData = android.content.ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
}
