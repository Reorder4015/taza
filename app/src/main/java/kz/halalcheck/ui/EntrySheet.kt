package kz.halalcheck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kz.halalcheck.R
import kz.halalcheck.data.Item
import kz.halalcheck.data.Language
import kz.halalcheck.data.Madhab
import kz.halalcheck.data.Status
import kz.halalcheck.data.Vegetarian

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntrySheet(item: Item, madhab: Madhab, language: Language, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = expandedSheetState(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Edge).padding(bottom = 24.dp)) {
            EntryDetails(item, madhab, language)
        }
    }
}

/** Opens fully, without a half-height stop. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun expandedSheetState() = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

/** The database note, or what the model said. A number off the source list says so first, unless a deeper search settled it. */
@Composable
fun itemNote(item: Item, language: Language): String? {
    item.entry?.note(language)?.let { return it }
    val unknown = if (item.unknownCode && !item.byAi) stringResource(R.string.unknown_code) else null
    return listOfNotNull(unknown, item.reason?.takeIf(String::isNotBlank)).joinToString(" ").ifEmpty { null }
}

/** Why an ingredient counts as halal although it is doubtful in the database. */
@Composable
fun clearedText(mark: Vegetarian) = stringResource(if (mark == Vegetarian.VEGAN) R.string.cleared_vegan else R.string.cleared_vegetarian)

/** What a deeper search found out, and why that wasn't enough if the ingredient stays doubtful all the same. */
@Composable
fun foundText(item: Item): String? {
    val found = item.found?.takeIf { it.reason.isNotBlank() } ?: return null
    return if (found.status == Status.HALAL && !item.byAi) found.reason + " " + stringResource(R.string.found_not_enough) else found.reason
}

@Composable
fun EntryDetails(item: Item, madhab: Madhab, language: Language) {
    val entry = item.entry
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val asked = item.asked
    if (asked != null) {
        // An answer to a search: the word the user meant, and, if the list knew it after all, under which name.
        Text(item.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        if (entry != null) Text(stringResource(R.string.ask_matched, entry.name(language)), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
    } else {
        // Soy lecithin has no number of its own, but it is an E322.
        entry?.run { codes.ifEmpty { resolves } }?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(", "), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
        Text(entry?.name(language) ?: item.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        if (entry != null) Text(stringResource(entry.category.label), style = MaterialTheme.typography.bodyMedium, color = muted)
    }
    Spacer(Modifier.height(18.dp))

    val look = item.look()
    val tint = look.tint
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(tint.container).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconDisc(look.icon, tint)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(stringResource(look.label), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = tint.content)
            Text(stringResource(look.explanation), style = MaterialTheme.typography.bodyMedium, color = tint.content)
            Text(stringResource(R.string.madhab_value, stringResource(madhab.label)), style = MaterialTheme.typography.bodySmall, color = tint.content)
        }
    }

    item.cleared?.let {
        Spacer(Modifier.height(18.dp))
        Text(clearedText(it), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
    if (item.alcoholRemains) {
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.alcohol_remains), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
    if (item.typical) {
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.typical_item), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
    foundText(item)?.let {
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.ai_found), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge)
    }
    itemNote(item, language)?.let {
        Spacer(Modifier.height(18.dp))
        Text(it, style = MaterialTheme.typography.bodyLarge)
    }
    asked?.haramIf?.takeIf(String::isNotBlank)?.let {
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.haram_if_label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.haram.content)
        Text(it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge)
    }
    entry?.description(language)?.let {
        Spacer(Modifier.height(10.dp))
        Text(it, style = MaterialTheme.typography.bodyMedium, color = muted)
    }

    if (entry != null) {
        if (entry.madhabsDiffer) {
            SectionTitle(stringResource(R.string.other_madhabs), inset = 0.dp)
            for (other in Madhab.entries.filter { it != madhab }) {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusRing(entry.status(other).look())
                    Text(stringResource(other.label), Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(entry.status(other).label), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = palette.of(entry.status(other)).content)
                }
                RowDivider(38.dp)
            }
        } else {
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.same_in_all), style = MaterialTheme.typography.bodyMedium, color = muted)
        }
    }
    val source = when {
        entry == null && asked != null -> stringResource(R.string.source_ai_answer, asked.model)
        entry == null -> if (item.reason != null) stringResource(R.string.source_ai) else null
        entry.fromTable -> stringResource(R.string.source_mcg)
        else -> stringResource(R.string.source_app)
    }
    source?.let {
        Spacer(Modifier.height(20.dp))
        Text(it, style = MaterialTheme.typography.bodySmall, color = muted)
    }
}
