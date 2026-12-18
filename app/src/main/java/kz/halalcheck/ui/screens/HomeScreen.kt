package kz.halalcheck.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.first
import kz.halalcheck.AppViewModel
import kz.halalcheck.R
import kz.halalcheck.ScanMode
import kz.halalcheck.Screen
import kz.halalcheck.data.Entry
import kz.halalcheck.data.Item
import kz.halalcheck.ui.ButtonWidth
import kz.halalcheck.ui.Edge
import kz.halalcheck.ui.Icons
import kz.halalcheck.ui.ListWithDetails
import kz.halalcheck.ui.PrimaryButton
import kz.halalcheck.ui.RowDivider
import kz.halalcheck.ui.SectionTitle
import kz.halalcheck.ui.StatusRow
import kz.halalcheck.ui.bottomBarHeight
import kz.halalcheck.ui.isLow
import kz.halalcheck.ui.label
import kz.halalcheck.ui.look
import kz.halalcheck.ui.palette

@Composable
fun HomeScreen(vm: AppViewModel) {
    val keyboard = LocalSoftwareKeyboardController.current
    val window = LocalWindowInfo.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focus = remember { FocusRequester() }
    // Codes are what people type most, so the number keyboard comes first. One tap switches to letters.
    var letters by remember { mutableStateOf(false) }

    LaunchedEffect(vm.focusRequests) {
        // Also after coming back from another app, not only on the first start.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            letters = vm.query.text.any(Char::isLetter)
            snapshotFlow { window.isWindowFocused }.first { it } // The keyboard can't open before the window has focus.
            focus.requestFocus()
            keyboard?.show()
        }
    }

    val low = isLow()
    val scan = { mode: ScanMode -> keyboard?.hide(); vm.startScan(mode) }
    val search = @Composable { modifier: Modifier ->
        SearchField(vm.query, letters, { letters = it; keyboard?.show() }, modifier.padding(vertical = 4.dp).focusRequester(focus), { keyboard?.show() }) { keyboard?.hide() }
    }
    val settings = @Composable { IconButton({ vm.open(Screen.Settings) }) { Icon(Icons.Settings, stringResource(R.string.settings), tint = MaterialTheme.colorScheme.onSurfaceVariant) } }

    ListWithDetails(vm) { open ->
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            // On its side a phone has no height to spare, so everything shares one line with the search.
            if (low) Row(Modifier.fillMaxWidth().padding(start = Edge, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                search(Modifier.weight(1f).padding(end = 4.dp))
                IconButton({ scan(ScanMode.BARCODE) }) { Icon(Icons.Barcode, stringResource(R.string.scan_barcode), tint = MaterialTheme.colorScheme.primary) }
                if (vm.aiProvider != null) IconButton({ scan(ScanMode.PHOTO) }) { Icon(Icons.Camera, stringResource(R.string.scan_photo), tint = MaterialTheme.colorScheme.primary) }
                settings()
            } else Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = Edge, end = 8.dp, top = 8.dp, bottom = 6.dp)) {
                    Text(
                        stringResource(R.string.app_name), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(vm.madhab.label),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                settings()
            }
            if (!low) search(Modifier.padding(horizontal = Edge))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    vm.query.text.isBlank() -> Start(vm, open) { keyboard?.hide() }
                    vm.results.isEmpty() && vm.ready -> NothingFound(vm, vm.query.text.trim().toString())
                    else -> Results(vm, open)
                }
            }
        }
        if (!low) ScanButtons(vm.aiProvider != null, Modifier.align(Alignment.BottomCenter), scan)
    }
}

@Composable
private fun SearchField(state: TextFieldState, letters: Boolean, onLetters: (Boolean) -> Unit, modifier: Modifier, onClear: () -> Unit, onDone: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val hint = stringResource(R.string.search_hint)
    BasicTextField(
        state,
        modifier.fillMaxWidth().semantics { contentDescription = hint },
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.onSurface, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(colors.primary),
        // No autocorrect, it fights with "e471".
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
            keyboardType = if (letters) KeyboardType.Text else KeyboardType.Number, imeAction = ImeAction.Search,
        ),
        onKeyboardAction = { onDone() },
        decorator = { field ->
            Row(
                Modifier.clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerHigh).heightIn(min = 52.dp).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Search, contentDescription = null, tint = colors.onSurfaceVariant)
                Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    if (state.text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (state.text.isNotEmpty()) IconButton({ state.clearText(); onClear() }) { Icon(Icons.Close, stringResource(R.string.clear), Modifier.size(20.dp), tint = colors.onSurfaceVariant) }
                val switch = stringResource(if (letters) R.string.keyboard_numbers else R.string.keyboard_letters)
                Box(
                    Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { onLetters(!letters) }
                        .size(52.dp, 44.dp).clearAndSetSemantics { contentDescription = switch; role = Role.Button; onClick { onLetters(!letters); true } },
                    contentAlignment = Alignment.Center,
                ) { Text(if (letters) "123" else stringResource(R.string.abc), style = MaterialTheme.typography.labelLarge, color = colors.primary, fontWeight = FontWeight.Bold) }
            }
        },
    )
}

/** Before anything is typed: the way to the full list, and a few entries to try. */
@Composable
private fun Start(vm: AppViewModel, open: Item?, onLeave: () -> Unit) {
    if (!vm.ready) return
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 104.dp + bottomBarHeight())) {
        item(key = "all") {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onLeave(); vm.open(Screen.Numbers) }.heightIn(min = 56.dp).padding(horizontal = Edge),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.List, contentDescription = null, tint = colors.primary)
                Text(stringResource(R.string.numbers_title), Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text("${vm.numbers.size}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Icon(Icons.Forward, contentDescription = null, Modifier.padding(start = 6.dp).size(18.dp), tint = colors.outline)
            }
            RowDivider(Edge + 38.dp)
        }
        item(key = "title") { SectionTitle(stringResource(R.string.examples)) }
        items(vm.examples, key = { it.id }) { entry -> EntryRow(entry, vm, open) }
    }
}

@Composable
private fun Results(vm: AppViewModel, open: Item?) {
    val list = rememberLazyListState()
    val results = vm.results
    LaunchedEffect(results) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = 4.dp, bottom = 104.dp + bottomBarHeight())) {
        items(results, key = { it.id }) { entry -> EntryRow(entry, vm, open, Modifier.animateItem()) }
        val typed = vm.query.text.toString()
        if (vm.canAsk(typed)) item(key = "ask") { AskRow(vm, typed.trim()) }
    }
}

@Composable
internal fun EntryRow(entry: Entry, vm: AppViewModel, open: Item?, modifier: Modifier = Modifier) {
    val title = buildAnnotatedString {
        entry.code?.let { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(it) }; append("  ") }
        append(entry.name(vm.language))
    }
    // "Modified starch" stands for sixteen codes, so name the others too.
    val others = if (entry.codes.size > 1) " · " + entry.codes.drop(1).sorted().joinToString(", ") else ""
    StatusRow(entry.status(vm.madhab).look(), title, stringResource(entry.category.label) + others, modifier, detailLines = 2, open = open?.entry == entry) { vm.show(entry) }
}

/** Under the results, for a word whose exact name the list doesn't have. */
@Composable
private fun AskRow(vm: AppViewModel, query: String) {
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { keyboard?.hide(); vm.askAi(query) }.padding(horizontal = Edge, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Sparkle, contentDescription = null, tint = colors.primary)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(stringResource(R.string.ask_ai_about, query), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.primary)
                Text(stringResource(R.string.ask_ai_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        AskStatus(vm, query, Modifier.padding(start = 38.dp, top = 8.dp))
    }
}

/** Waiting, or what went wrong. Nothing once the answer is open. */
@Composable
private fun AskStatus(vm: AppViewModel, query: String, modifier: Modifier = Modifier, center: Boolean = false) {
    val state = vm.asking?.takeIf { it.query == query } ?: return
    val align = if (center) TextAlign.Center else TextAlign.Start
    when {
        state.waiting -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.asking_ingredient), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.notFood -> Text(stringResource(R.string.ask_not_food), modifier, style = MaterialTheme.typography.bodyMedium, color = palette.mushbooh.content, textAlign = align)
        state.error != null -> {
            val message = state.error.message(state.provider)
            Text(stringResource(message.title) + ". " + message.text(state.detail), modifier, style = MaterialTheme.typography.bodyMedium, color = palette.haram.content, textAlign = align)
        }
    }
}

@Composable
private fun NothingFound(vm: AppViewModel, query: String) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 32.dp, end = 32.dp, top = 32.dp, bottom = 104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.no_results_title, query), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        // A number that isn't on the source list mustn't look harmless.
        val code = Regex("\\s*[eEеЕ]?\\s*\\d{3,4}[a-zA-Z]?\\s*").matches(query)
        val ask = vm.canAsk(query)
        Text(
            stringResource(if (code) R.string.no_results_code else if (ask) R.string.ask_ai_hint else R.string.no_results_text), Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (ask) {
            val keyboard = LocalSoftwareKeyboardController.current
            PrimaryButton(
                stringResource(R.string.ask_ai), { keyboard?.hide(); vm.askAi(query) }, Modifier.padding(top = 20.dp).widthIn(min = 200.dp), Icons.Sparkle,
                enabled = vm.asking?.takeIf { it.query == query }?.waiting != true,
            )
            AskStatus(vm, query, Modifier.padding(top = 14.dp), center = true)
        }
    }
}

/** One tap each. The photo check needs an AI key, so without one there is only the barcode. */
@Composable
private fun ScanButtons(photo: Boolean, modifier: Modifier, onPick: (ScanMode) -> Unit) {
    Box(modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp), contentAlignment = if (photo) Alignment.Center else Alignment.CenterEnd) {
        SideBySide { icons ->
            ScanButton(stringResource(R.string.scan_barcode), Icons.Barcode.takeIf { icons }) { onPick(ScanMode.BARCODE) }
            if (photo) ScanButton(stringResource(R.string.scan_photo), Icons.Camera.takeIf { icons }) { onPick(ScanMode.PHOTO) }
        }
    }
}

/**
 * One button is as wide as its text. Two are equally wide, and no wider than buttons should be. If half the room is too little for one of the
 * texts (a small phone, large letters), the first takes what it needs and leaves the rest to the second. If even that would break a word,
 * the icons go.
 */
@Composable
private fun SideBySide(buttons: @Composable (icons: Boolean) -> Unit) = SubcomposeLayout { constraints ->
    val gap = 12.dp.roundToPx()
    val half = (minOf(constraints.maxWidth, ButtonWidth.roundToPx()) - gap) / 2
    fun widths(items: List<Measurable>): List<Int>? {
        val needs = items.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        if (items.size == 1) return listOf(minOf(needs[0], constraints.maxWidth))
        if (needs.all { it <= half }) return listOf(half, half)
        val rest = 2 * half - needs[0]
        return if (rest >= items[1].minIntrinsicWidth(Constraints.Infinity)) listOf(needs[0], rest) else null
    }
    var items = subcompose("icons") { buttons(true) }
    val widths = widths(items) ?: run {
        items = subcompose("words") { buttons(false) }
        widths(items) ?: listOf(half, half)
    }
    val height = items.indices.maxOf { items[it].minIntrinsicHeight(widths[it]) }
    val placed = items.mapIndexed { i, item -> item.measure(Constraints.fixed(widths[i], height)) }
    layout(widths.sum() + gap * (items.size - 1), height) {
        var x = 0
        placed.forEach { it.placeRelative(x, 0); x += it.width + gap }
    }
}

@Composable
private fun ScanButton(text: String, icon: ImageVector?, onClick: () -> Unit) {
    Surface(onClick, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shadowElevation = 5.dp) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) Icon(icon, contentDescription = null, Modifier.padding(end = 10.dp).size(24.dp))
            Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), textAlign = if (icon == null) TextAlign.Center else null, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
