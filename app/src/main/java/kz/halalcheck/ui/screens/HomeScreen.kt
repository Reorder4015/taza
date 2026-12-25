package kz.halalcheck.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kz.halalcheck.AppViewModel
import kz.halalcheck.R
import kz.halalcheck.ScanMode
import kz.halalcheck.Screen
import kz.halalcheck.data.Entry
import kz.halalcheck.data.Item
import kz.halalcheck.ui.BigText
import kz.halalcheck.ui.Card
import kz.halalcheck.ui.Edge
import kz.halalcheck.ui.EntryLine
import kz.halalcheck.ui.IconDisc
import kz.halalcheck.ui.Icons
import kz.halalcheck.ui.Inset
import kz.halalcheck.ui.ListWithDetails
import kz.halalcheck.ui.Margin
import kz.halalcheck.ui.PageWidth
import kz.halalcheck.ui.PrimaryButton
import kz.halalcheck.ui.RoundButton
import kz.halalcheck.ui.bottomBarHeight
import kz.halalcheck.ui.cardPart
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
        SearchField(vm.query, letters, { letters = it; keyboard?.show() }, modifier.focusRequester(focus), { keyboard?.show() }) { keyboard?.hide() }
    }
    val settings = @Composable { RoundButton(Icons.Settings, stringResource(R.string.settings), { vm.open(Screen.Settings) }) }
    val question = stringResource(R.string.home_question)

    ListWithDetails(vm) { open ->
        var room by remember { mutableStateOf(0.dp) }
        val density = LocalDensity.current
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().onSizeChanged { room = with(density) { it.height.toDp() } }) {
            // On its side a phone has no height to spare, so everything shares one line with the search.
            if (low) {
                Row(Modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    search(Modifier.weight(1f))
                    RoundButton(Icons.Barcode, stringResource(R.string.scan_barcode), { scan(ScanMode.BARCODE) })
                    if (vm.aiProvider != null) RoundButton(
                        Icons.Camera, stringResource(R.string.scan_photo), { scan(ScanMode.PHOTO) },
                        container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    settings()
                }
                Box(Modifier.weight(1f).fillMaxWidth()) { Content(vm, open) { keyboard?.hide() } }
                return@Column
            }
            val tall = !typing() && room >= 540.dp
            val large = tall && vm.query.text.isBlank()
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = Edge, end = Margin), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                settings()
            }
            Column(Modifier.animateContentSize()) {
                // On a small phone the keyboard leaves so little that the results need the place.
                if (tall || room >= 420.dp) BigText(
                    if (large) question else question.replace('\n', ' '), if (large) 56 else 34, if (large) 2 else 1,
                    Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = if (large) 6.dp else 0.dp, bottom = if (large) 18.dp else 12.dp).semantics { heading() },
                )
            }
            search(Modifier.padding(horizontal = Margin))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Content(vm, open) { keyboard?.hide() }
                val page = MaterialTheme.colorScheme.background
                Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(16.dp).background(Brush.verticalGradient(listOf(page.copy(alpha = 0f), page))))
            }
            ScanTiles(vm.aiProvider != null, tall, scan)
        }
    }
}

/**
 * Whether the keyboard takes up half of the screen. The app opens with it, so for the first moment, until it has slid in, the answer
 * is yes: otherwise everything would be drawn large and shrink at once.
 */
@Composable
private fun typing(): Boolean {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val open by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    var arriving by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        withTimeoutOrNull(900) { snapshotFlow { ime.getBottom(density) > 0 }.first { it } }
        arriving = false
    }
    return open || arriving
}

@Composable
private fun Content(vm: AppViewModel, open: Item?, onLeave: () -> Unit) = when {
    vm.query.text.isBlank() -> Start(vm, open, onLeave)
    vm.results.isEmpty() && vm.ready -> NothingFound(vm, vm.query.text.trim().toString())
    else -> Results(vm, open)
}

@Composable
private fun SearchField(state: TextFieldState, letters: Boolean, onLetters: (Boolean) -> Unit, modifier: Modifier, onClear: () -> Unit, onDone: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val hint = stringResource(R.string.search_hint)
    BasicTextField(
        state,
        modifier.fillMaxWidth().semantics { contentDescription = hint },
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface, fontWeight = FontWeight.SemiBold),
        cursorBrush = SolidColor(colors.primary),
        // No autocorrect, it fights with "e471".
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
            keyboardType = if (letters) KeyboardType.Text else KeyboardType.Number, imeAction = ImeAction.Search,
        ),
        onKeyboardAction = { onDone() },
        decorator = { field ->
            Row(
                Modifier.clip(MaterialTheme.shapes.large).background(colors.surface).border(1.5.dp, colors.onSurface, MaterialTheme.shapes.large).heightIn(min = 58.dp).padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Search, contentDescription = null, tint = colors.onSurface)
                Box(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp)) {
                    if (state.text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (state.text.isNotEmpty()) IconButton({ state.clearText(); onClear() }) { Icon(Icons.Close, stringResource(R.string.clear), Modifier.size(20.dp), tint = colors.onSurfaceVariant) }
                val switch = stringResource(if (letters) R.string.keyboard_numbers else R.string.keyboard_letters)
                Box(
                    Modifier.clip(CircleShape).clickable(role = Role.Button) { onLetters(!letters) }
                        .size(52.dp, 44.dp).clearAndSetSemantics { contentDescription = switch; role = Role.Button; onClick { onLetters(!letters); true } },
                    contentAlignment = Alignment.Center,
                ) { Text(if (letters) "123" else stringResource(R.string.abc), style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), color = colors.onSurface, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
            }
        },
    )
}

/** On its side a phone has no buttons under the list, so the list itself has to clear the phone's own bar. */
@Composable
private fun belowList() = if (isLow()) 16.dp + bottomBarHeight() else 16.dp

/** Before anything is typed: the way to the full list, and a few entries to try. */
@Composable
private fun Start(vm: AppViewModel, open: Item?, onLeave: () -> Unit) {
    if (!vm.ready) return
    val examples = vm.examples
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = belowList())) {
        item(key = "all") {
            Row(
                Modifier.padding(horizontal = 8.dp).fillMaxWidth().clip(CircleShape).clickable(role = Role.Button) { onLeave(); vm.open(Screen.Numbers) }
                    .heightIn(min = 52.dp).padding(horizontal = Edge - 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.numbers_title), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text("${vm.numbers.size}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(Icons.Forward, contentDescription = null, Modifier.padding(start = 6.dp).size(20.dp))
            }
        }
        itemsIndexed(examples, key = { _, it -> it.id }) { i, entry -> EntryRow(entry, vm, open, first = i == 0, last = i == examples.lastIndex) }
    }
}

@Composable
private fun Results(vm: AppViewModel, open: Item?) {
    val list = rememberLazyListState()
    val results = vm.results
    LaunchedEffect(results) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = 12.dp, bottom = belowList())) {
        itemsIndexed(results, key = { _, it -> it.id }) { i, entry -> EntryRow(entry, vm, open, first = i == 0, last = i == results.lastIndex, modifier = Modifier.animateItem()) }
        val typed = vm.query.text.toString()
        if (vm.canAsk(typed)) item(key = "ask") { AskRow(vm, typed.trim()) }
    }
}

@Composable
internal fun EntryRow(entry: Entry, vm: AppViewModel, open: Item?, first: Boolean, last: Boolean, modifier: Modifier = Modifier) {
    // "Modified starch" stands for sixteen codes, so name the others too.
    val others = if (entry.codes.size > 1) " · " + entry.codes.drop(1).sorted().joinToString(", ") else ""
    val name = entry.name(vm.language)
    val code = entry.code
    EntryLine(
        entry.status(vm.madhab).look(), code ?: name, if (code != null) name + others else stringResource(entry.category.label),
        modifier.cardPart(first, last), last, open = open?.entry == entry,
    ) { vm.show(entry) }
}

/** Under the results, for a word whose exact name the list doesn't have. */
@Composable
private fun AskRow(vm: AppViewModel, query: String) {
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    Card(Modifier.padding(top = 10.dp)) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { keyboard?.hide(); vm.askAi(query) }.padding(horizontal = Inset, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconDisc(Icons.Sparkle, palette.ai, 38.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(stringResource(R.string.ask_ai_about, query), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.ask_ai_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            AskStatus(vm, query, Modifier.padding(start = 50.dp, top = 8.dp))
        }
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
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp).padding(top = 28.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.no_results_title, query), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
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

/** One tap each. The photo check needs an AI key, so without one there is only the barcode. With the keyboard open they are low. */
@Composable
private fun ScanTiles(photo: Boolean, tall: Boolean, onPick: (ScanMode) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val letters = LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    val height by animateDpAsState((if (tall) 112.dp else 60.dp) * letters, label = "tiles")
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(start = Margin, end = Margin, bottom = 12.dp).widthIn(max = PageWidth).height(height),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScanTile(stringResource(R.string.scan_barcode), Icons.Barcode, colors.surface, colors.onSurface, tall, Modifier.weight(1f)) { onPick(ScanMode.BARCODE) }
        if (photo) ScanTile(stringResource(R.string.scan_photo), Icons.Camera, colors.primaryContainer, colors.onPrimaryContainer, tall, Modifier.weight(1f)) { onPick(ScanMode.PHOTO) }
    }
}

@Composable
private fun ScanTile(text: String, icon: ImageVector, container: Color, content: Color, tall: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 20.sp, letterSpacing = (-0.02).em)
    Surface(onClick, modifier.fillMaxHeight(), shape = MaterialTheme.shapes.large, color = container, contentColor = content) {
        if (tall) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, contentDescription = null, Modifier.size(28.dp))
            BigText(text, 18, 2, Modifier.fillMaxWidth(), style, content)
        } else Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, Modifier.padding(end = 10.dp).size(24.dp))
            BigText(text, 16, 2, Modifier.weight(1f), style, content)
        }
    }
}
