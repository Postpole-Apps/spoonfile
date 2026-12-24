package com.postpole.spoonfile.ui.recipe

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.postpole.spoonfile.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** How a last-cooked stamp is shown relative to today. */
sealed interface LastCookedLabel {
    data object Today : LastCookedLabel
    data object Yesterday : LastCookedLabel
    data class On(val date: LocalDate) : LastCookedLabel
}

/** Classifies [lastCookedAt] (epoch ms) as today, yesterday or a calendar date in [zone]. */
fun lastCookedLabel(lastCookedAt: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): LastCookedLabel {
    val day = Instant.ofEpochMilli(lastCookedAt).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    return when (day) {
        today -> LastCookedLabel.Today
        today.minusDays(1) -> LastCookedLabel.Yesterday
        else -> LastCookedLabel.On(day)
    }
}

/** Locale-formatted medium date, e.g. "Nov 3, 2026". */
fun formatCookedDate(date: LocalDate, locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)

/** The "Last cooked ..." text for a stamp, or null when the recipe was never cooked. */
@Composable
fun lastCookedText(lastCookedAt: Long?): String? {
    if (lastCookedAt == null) return null
    return when (val label = lastCookedLabel(lastCookedAt, System.currentTimeMillis())) {
        LastCookedLabel.Today -> stringResource(R.string.detail_last_cooked_today)
        LastCookedLabel.Yesterday -> stringResource(R.string.detail_last_cooked_yesterday)
        is LastCookedLabel.On -> stringResource(R.string.detail_last_cooked, formatCookedDate(label.date))
    }
}

/** The rating and note from the last cook, shown on the detail card and the Cook mode hint. */
data class LastTime(val rating: Int, val note: String?)

/** The newest note entry: the last blank-line-separated block of [notes] (cook entries are appended that way). */
fun lastTimeNote(notes: String?): String? =
    notes?.split(Regex("\n\\s*\n"))?.map { it.trim() }?.lastOrNull { it.isNotEmpty() }

/** What to show for "last time", or null when never cooked or there is neither a rating nor a note. */
fun lastTime(lastCookedAt: Long?, rating: Int, notes: String?): LastTime? {
    if (lastCookedAt == null) return null
    val stars = rating.coerceIn(0, 5)
    val note = lastTimeNote(notes)
    return if (stars == 0 && note == null) null else LastTime(stars, note)
}

private const val LAST_TIME_COLLAPSED_LINES = 3

/** Compact "Last time" card for the detail screen. Long notes are truncated with a Show more / Show less control. */
@Composable
fun LastTimeCard(lastTime: LastTime, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflows by remember { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth().testTag("last_time_card"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.last_time_title), style = MaterialTheme.typography.titleSmall)
            if (lastTime.rating > 0) {
                val cd = stringResource(R.string.detail_rating_stars, lastTime.rating)
                Text(
                    ratingStars(lastTime.rating),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.semantics { contentDescription = cd },
                )
            }
            lastTime.note?.let { note ->
                Text(
                    note,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = if (expanded) Int.MAX_VALUE else LAST_TIME_COLLAPSED_LINES,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
                    modifier = Modifier.testTag("last_time_note"),
                )
                if (overflows || expanded) {
                    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(if (expanded) R.string.last_time_show_less else R.string.last_time_show_more))
                    }
                }
            }
        }
    }
}

/** One-line, dismissible reminder shown on the first Cook mode step. Dismissing only hides it; the note is kept. */
@Composable
fun LastTimeHint(lastTime: LastTime, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val summary = listOfNotNull(
        ratingStars(lastTime.rating).takeIf { lastTime.rating > 0 },
        lastTime.note,
    ).joinToString("  ")
    Row(modifier.fillMaxWidth().testTag("last_time_hint"), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.last_time_hint, summary),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.last_time_dismiss))
        }
    }
}
