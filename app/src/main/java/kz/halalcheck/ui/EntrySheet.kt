package kz.halalcheck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
        containerColor = MaterialTheme.colorScheme.surface,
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
    val title = @Composable { text: String -> BigText(text, 34, 4, Modifier.fillMaxWidth().semantics { heading() }, MaterialTheme.typography.displaySmall, MaterialTheme.colorScheme.onSurface) }
    if (asked != null) {
        // An answer to a search: the word the user meant, and, if the list knew it after all, under which name.
        title(item.label)
        if (entry != null) Text(stringResource(R.string.ask_matched, entry.name(language)), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
    } else {
        // Soy lecithin has no number of its own, but it is an E322.
        entry?.run { codes.ifEmpty { resolves } }?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(", "), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleMedium, color = muted) }
        title(entry?.name(language) ?: item.label)
        if (entry != null) Text(stringResource(entry.category.label), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
    }
    Spacer(Modifier.height(16.dp))

    val look = item.look()
    val tint = look.tint
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(tint.bold).padding(horizontal = 18.dp, vertical = 16.dp)) {
        BigText(stringResource(look.label), 30, 2, Modifier.fillMaxWidth(), MaterialTheme.typography.headlineMedium, palette.ink)
        Text(stringResource(look.explanation), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = palette.ink)
        Text(stringResource(R.string.madhab_value, stringResource(madhab.label)), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = palette.ink)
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
                    Text(stringResource(other.label), Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleMedium)
                    StatusPill(entry.status(other).look())
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
