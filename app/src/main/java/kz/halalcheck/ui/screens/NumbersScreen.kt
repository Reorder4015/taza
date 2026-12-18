package kz.halalcheck.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kz.halalcheck.AppViewModel
import kz.halalcheck.R
import kz.halalcheck.data.Status
import kz.halalcheck.ui.Edge
import kz.halalcheck.ui.ListWithDetails
import kz.halalcheck.ui.TopBar
import kz.halalcheck.ui.bottomBarHeight
import kz.halalcheck.ui.label
import kz.halalcheck.ui.palette

/** Every E-number in order, with a filter by status. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NumbersScreen(vm: AppViewModel) = ListWithDetails(vm) { open ->
    var filter by rememberSaveable { mutableStateOf<Status?>(null) }
    val all = vm.numbers
    val counts = remember(all, vm.madhab) { all.groupingBy { it.status(vm.madhab) }.eachCount() }
    // Grouped by hundreds, the way E-numbers are: E100 to E199 are colors, and so on.
    val groups = remember(all, vm.madhab, filter) {
        all.filter { filter == null || it.status(vm.madhab) == filter }.groupBy { it.number / 100 }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.numbers_title), vm::back)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("${stringResource(R.string.filter_all)} ${all.size}", filter == null, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer) { filter = null }
            for (status in Status.entries) {
                val tint = palette.of(status)
                FilterChip("${stringResource(status.label)} ${counts[status] ?: 0}", filter == status, tint.container, tint.content) { filter = status }
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(), rememberSaveable(filter, saver = LazyListState.Saver) { LazyListState() },
            contentPadding = PaddingValues(bottom = 24.dp + bottomBarHeight()),
        ) {
            groups.forEach { (hundred, entries) ->
                stickyHeader(key = hundred) {
                    Text(
                        "E${hundred}00 - E${hundred}99",
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = Edge, top = 16.dp, bottom = 6.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    )
                }
                items(entries, key = { it.id }) { entry -> EntryRow(entry, vm, open) }
            }
        }
    }
}

@Composable
private fun FilterChip(text: String, selected: Boolean, container: Color, content: Color, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(
        text,
        Modifier.clip(MaterialTheme.shapes.small).background(if (selected) container else Color.Transparent)
            .border(1.dp, if (selected) container else colors.outlineVariant, MaterialTheme.shapes.small)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 36.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium, color = if (selected) content else colors.onSurface,
    )
}
