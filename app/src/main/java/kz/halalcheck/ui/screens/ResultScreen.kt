package kz.halalcheck.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kz.halalcheck.AppViewModel
import kz.halalcheck.Found
import kz.halalcheck.HalalApp
import kz.halalcheck.Links
import kz.halalcheck.Pending
import kz.halalcheck.R
import kz.halalcheck.ScanError
import kz.halalcheck.ScanMode
import kz.halalcheck.ScanState
import kz.halalcheck.Screen
import kz.halalcheck.SearchProblem
import kz.halalcheck.ai.Question
import kz.halalcheck.data.Item
import kz.halalcheck.data.Match
import kz.halalcheck.data.Status
import kz.halalcheck.data.Vegetarian
import kz.halalcheck.data.Verdict
import kz.halalcheck.data.WebPage
import kz.halalcheck.data.title
import kz.halalcheck.net.OpenFoodFacts
import kz.halalcheck.net.Product
import kz.halalcheck.ui.AppButton
import kz.halalcheck.ui.BigText
import kz.halalcheck.ui.ButtonWidth
import kz.halalcheck.ui.Card
import kz.halalcheck.ui.ClockShade
import kz.halalcheck.ui.Edge
import kz.halalcheck.ui.IconDisc
import kz.halalcheck.ui.Icons
import kz.halalcheck.ui.Inset
import kz.halalcheck.ui.ListWithDetails
import kz.halalcheck.ui.Margin
import kz.halalcheck.ui.PouringIcon
import kz.halalcheck.ui.PrimaryButton
import kz.halalcheck.ui.SecondaryButton
import kz.halalcheck.ui.SectionTitle
import kz.halalcheck.ui.StatusRow
import kz.halalcheck.ui.TopBar
import kz.halalcheck.ui.centered
import kz.halalcheck.ui.clearedText
import kz.halalcheck.ui.explanation
import kz.halalcheck.ui.foundText
import kz.halalcheck.ui.hasTwoPanes
import kz.halalcheck.ui.icon
import kz.halalcheck.ui.isLow
import kz.halalcheck.ui.isPhoneWide
import kz.halalcheck.ui.itemNote
import kz.halalcheck.ui.label
import kz.halalcheck.ui.look
import kz.halalcheck.ui.palette
import kz.halalcheck.ui.safeSides
import kz.halalcheck.ui.tint
import kz.halalcheck.ui.word
import okhttp3.Request

/** Takes care of the edges of the screen itself, because the color of the waiting page reaches them. */
@Composable
fun ResultScreen(vm: AppViewModel) {
    AnimatedContent(vm.scan, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) }, contentKey = { it::class }, label = "result") { state ->
        if (state is ScanState.Loading) return@AnimatedContent Loading(state, vm::back)
        // With room beside the result, the ingredient that matters most is open from the start.
        val item = vm.sheet ?: (state as? ScanState.Done)?.report?.run { flagged + fine }?.firstOrNull()
        Box(Modifier.safeSides()) {
            ListWithDetails(vm, hasTwoPanes() && item != null, item) { open ->
                if (state is ScanState.Done) Done(vm, state, open)
                else Column {
                    TopBar("", vm::back)
                    if (state is ScanState.NotFound) NotFound(vm, state)
                    if (state is ScanState.Failed) Failed(vm, state)
                }
            }
        }
    }
}

/** The word "halal" pours into the bowl, and below it the label appears word by word while the model reads it, so the wait is not a blank one. */
@Composable
private fun Loading(state: ScanState.Loading, onCancel: () -> Unit) {
    ClockShade(dark = false, bottom = true)
    val read = state.read
    val web = state.web
    val product = state.mode == ScanMode.BARCODE && web == null
    val words = read?.ingredients.orEmpty()
    val title = when {
        product -> R.string.checking_product
        web != null -> R.string.searching_web
        read?.complete == true -> R.string.checking_ingredients
        words.isNotBlank() -> R.string.reading_label
        else -> R.string.checking_photo
    }
    val text = @Composable { modifier: Modifier, lines: Int ->
        Column(modifier) {
            BigText(stringResource(title), 46, 3, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, color = palette.onForest)
            val cursor = palette.onForest
            Text(
                when {
                    web != null -> AnnotatedString(stringResource(R.string.searching_web_text, web))
                    words.isBlank() -> AnnotatedString(if (product) "" else stringResource(R.string.checking_photo_text))
                    else -> buildAnnotatedString { append(words); if (read?.complete != true) withStyle(SpanStyle(color = cursor)) { append(" |") } }
                },
                Modifier.padding(top = 14.dp).clearAndSetSemantics {}, minLines = 3, maxLines = lines, overflow = TextOverflow.StartEllipsis,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp), color = Color.White,
            )
        }
    }
    val cancel = @Composable { modifier: Modifier -> AppButton(stringResource(R.string.cancel), onCancel, modifier, null, true, palette.forestButton, Color.White, FontWeight.SemiBold) }
    Box(Modifier.fillMaxSize().background(palette.forest).safeSides()) {
        if (isLow()) Row(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 12.dp)) {
            PouringIcon(Modifier.weight(1f).fillMaxHeight(), palette.onForest, palette.forest)
            Column(Modifier.weight(1f).fillMaxHeight().statusBarsPadding().padding(end = Edge, top = 12.dp)) {
                text(Modifier.weight(1f).verticalScroll(rememberScrollState()), 5)
                cancel(Modifier.fillMaxWidth())
            }
        } else Column(Modifier.fillMaxSize().navigationBarsPadding().centered().padding(bottom = 12.dp)) {
            PouringIcon(Modifier.weight(1f).fillMaxWidth(), palette.onForest, palette.forest)
            text(Modifier.padding(horizontal = Edge).padding(top = 40.dp), 6)
            cancel(Modifier.padding(horizontal = Margin).padding(top = 24.dp).centered(ButtonWidth))
        }
    }
}

/** A centred icon, message and buttons. Used for every "nothing to show" case. */
@Composable
fun Message(icon: ImageVector, title: String, text: String, header: @Composable (() -> Unit)? = null, buttons: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().centered().padding(horizontal = 24.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        header?.invoke()
        Spacer(Modifier.height(40.dp))
        Box(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        BigText(title, 34, 4, Modifier.padding(top = 24.dp).semantics { heading() }, MaterialTheme.typography.displaySmall, align = TextAlign.Center)
        Text(text, Modifier.padding(top = 12.dp, bottom = 28.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Column(Modifier.centered(ButtonWidth), verticalArrangement = Arrangement.spacedBy(10.dp), content = buttons)
    }
}

@Composable
private fun NotFound(vm: AppViewModel, state: ScanState.NotFound) {
    val product = state.product
    val hasKey = vm.aiProvider != null
    val problem = state.problem?.let { problemText(it) }
    Message(
        Icons.Barcode,
        stringResource(if (product == null) R.string.not_found_title else R.string.no_ingredients_title),
        problem ?: stringResource(if (!hasKey) R.string.not_found_text_no_key else if (state.searched) R.string.web_nothing_text else R.string.not_found_text),
        header = product?.takeIf { it.name.isNotBlank() }?.let { { ProductTitle(it, null, MaterialTheme.colorScheme.onBackground) } },
    ) {
        val again = stringResource(R.string.scan_again)
        if (hasKey) {
            PrimaryButton(stringResource(R.string.scan_photo), { vm.startScan(ScanMode.PHOTO) }, Modifier.fillMaxWidth(), Icons.Camera)
            if (!state.searched || problem != null) AppButton(stringResource(R.string.search_deeper), vm::searchDeeper, Modifier.fillMaxWidth(), Icons.Sparkle, true, palette.ai.content, palette.ai.container, FontWeight.ExtraBold)
            SecondaryButton(again, { vm.startScan(ScanMode.BARCODE) }, Modifier.fillMaxWidth(), Icons.Barcode)
        } else {
            PrimaryButton(again, { vm.startScan(ScanMode.BARCODE) }, Modifier.fillMaxWidth(), Icons.Barcode)
            SecondaryButton(stringResource(R.string.add_key), { vm.open(Screen.Ai) }, Modifier.fillMaxWidth(), Icons.Key)
        }
    }
}

@Composable
private fun Failed(vm: AppViewModel, state: ScanState.Failed) {
    val message = state.error.message(state.provider)
    val icon = when (state.error) {
        ScanError.NO_KEY, ScanError.INVALID_KEY -> Icons.Key
        ScanError.NO_INTERNET, ScanError.SERVER -> Icons.Cloud
        else -> Icons.Question
    }
    Message(icon, stringResource(message.title), message.text(state.detail, "\n\n")) {
        when (state.error) {
            ScanError.NO_KEY -> PrimaryButton(stringResource(R.string.add_key), { vm.open(Screen.Ai) }, Modifier.fillMaxWidth(), Icons.Key)
            ScanError.INVALID_KEY -> PrimaryButton(stringResource(R.string.check_key), { vm.open(Screen.Ai) }, Modifier.fillMaxWidth(), Icons.Key)
            ScanError.MODEL_MISSING -> PrimaryButton(stringResource(R.string.settings), { vm.open(Screen.Ai) }, Modifier.fillMaxWidth(), Icons.Settings)
            ScanError.BAD_PHOTO -> PrimaryButton(stringResource(R.string.take_photo), { vm.startScan(ScanMode.PHOTO) }, Modifier.fillMaxWidth(), Icons.Camera)
            else -> {
                PrimaryButton(stringResource(R.string.retry), vm::retry, Modifier.fillMaxWidth())
                if (state.error == ScanError.REJECTED || state.error == ScanError.SERVER || state.error == ScanError.LIMIT)
                    SecondaryButton(stringResource(R.string.settings), { vm.open(Screen.Ai) }, Modifier.fillMaxWidth(), Icons.Settings)
                if (state.error == ScanError.NO_ANSWER) SecondaryButton(stringResource(R.string.take_photo), { vm.startScan(ScanMode.PHOTO) }, Modifier.fillMaxWidth(), Icons.Camera)
            }
        }
    }
}

@Composable
private fun Done(vm: AppViewModel, state: ScanState.Done, open: Item?) {
    val report = state.report
    val fromPhoto = state.mode == ScanMode.PHOTO
    val scroll = rememberScrollState()
    // On a phone the color of the verdict fills the top of the screen. The bar keeps it, and the verdict, when the rest is scrolled away.
    val filled = isPhoneWide()
    val tint = report.verdict.tint()
    if (filled) ClockShade(dark = true)
    var top by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val past by remember { derivedStateOf { scroll.value > top } }
    Column(Modifier.fillMaxSize()) {
        TopBar(
            if (past) stringResource(report.verdict.word) else "", vm::back, if (filled) Modifier.background(tint.bold) else Modifier,
            if (filled) palette.ink else MaterialTheme.colorScheme.onBackground,
            if (filled) Color.White else MaterialTheme.colorScheme.surface, if (filled) palette.ink else MaterialTheme.colorScheme.onSurface,
        )
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 8.dp)) {
            Answer(
                vm, state, front = fromPhoto && report.front != null,
                (if (filled) Modifier.clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)) else Modifier.padding(horizontal = Margin).clip(MaterialTheme.shapes.extraLarge))
                    .background(tint.bold).onSizeChanged { top = it.height * 2 / 3 }.padding(top = if (filled) 0.dp else 18.dp),
            )
            if (report.medicine && report.flagged.isNotEmpty()) MedicineNote()
            ItemCard(null, report.haram + report.likelyHaram + report.doubtful, vm, open)
            if (vm.aiProvider != null) DeeperSearch(vm, state)
            SearchNote(state)
            ItemCard(stringResource(R.string.status_ai_halal), report.fine.filter { it.byAi }, vm, open)
            ItemCard(stringResource(R.string.section_fine), report.fine.filterNot { it.byAi }, vm, open)
            if (report.ingredientsText.isNotBlank()) FoldingCard(stringResource(R.string.ingredients), report.ingredientsText)
            report.front?.text?.takeIf { fromPhoto && it.isNotBlank() }?.let { FoldingCard(stringResource(R.string.read_from_package), it) }
            val note = listOfNotNull(
                state.product?.let { stringResource(R.string.off_note) },
                state.ai?.let { stringResource(R.string.ai_note, it.model.label, it.seconds) },
                state.ai?.takeIf { it.busy }?.let { stringResource(R.string.ai_busy) },
            ).joinToString("\n\n")
            Text(note, Modifier.padding(horizontal = Edge, vertical = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.ai != null) ReportRow(state)
        }
        PrimaryButton(
            stringResource(R.string.scan_again),
            { vm.startScan(if (fromPhoto) ScanMode.PHOTO else ScanMode.BARCODE) },
            Modifier.navigationBarsPadding().padding(horizontal = Margin).padding(top = 8.dp, bottom = 12.dp).centered(ButtonWidth), if (fromPhoto) Icons.Camera else Icons.Barcode,
        )
    }
}

/** Opens an e-mail or a page on the project's site, filled in with what the app showed. The user reads it and decides to send it. */
@Composable
private fun ReportRow(state: ScanState.Done) {
    if (Links.EMAIL.isEmpty() && Links.SOURCE.isEmpty()) return
    val links = LocalUriHandler.current
    TextButton(
        {
            val report = state.report
            val name = state.name
            val title = Uri.encode("Wrong answer: $name".trim())
            val text = Uri.encode(
                listOf(
                    "What is wrong?", "", "",
                    "Product: $name", "Answer: ${report.verdict}", "Flagged: " + report.flagged.joinToString { it.label },
                    "Ingredients: " + report.ingredientsText.take(600), "Model: ${state.ai?.model?.id}",
                ).joinToString("\n"),
            )
            links.openSafely(if (Links.EMAIL.isNotEmpty()) "mailto:${Links.EMAIL}?subject=$title&body=$text" else "${Links.SOURCE}/issues/new?title=$title&body=$text")
        },
        Modifier.padding(start = Edge - 12.dp, bottom = 8.dp),
    ) { Text(stringResource(R.string.report_wrong)) }
}

/** The verdict in the largest letters, with the product above it and the reason below. */
@Composable
private fun Answer(vm: AppViewModel, state: ScanState.Done, front: Boolean, modifier: Modifier) {
    val report = state.report
    val ink = palette.ink
    // The photo didn't show the ingredients, but the product database may still have them.
    val open = report.verdict == Verdict.UNKNOWN && state.pending == Pending.RECORD
    // Nor is anything "not found" while the search is still running.
    val searching = report.verdict == Verdict.UNKNOWN && state.searching != null
    val title = when {
        open || searching -> null
        // Another product looks halal, which says less about the one in hand.
        report.verdict == Verdict.AI_HALAL -> if (state.web?.match == Match.SIMILAR) R.string.web_similar_fine else null
        // Nothing was read off the package and nothing was found either, or only the model's memory speaks for the product.
        report.verdict != Verdict.UNKNOWN || state.unknown == null -> report.verdict.label
        state.web != null -> R.string.memory_fine_title
        else -> R.string.web_nothing_title
    }
    Column(modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 8.dp, bottom = 22.dp).animateContentSize().semantics { liveRegion = LiveRegionMode.Polite }) {
        val product = state.product
        if (product != null) ProductTitle(product, state.found, ink)
        else state.name.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        BigText(
            stringResource(if (open) R.string.looking_online else report.verdict.word), if (open) 40 else 56, 3,
            Modifier.padding(top = 2.dp).fillMaxWidth().semantics { heading() }, color = ink,
        )
        if (title != null && !open) Text(stringResource(title), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = ink)
        val text = when {
            open || searching -> null
            report.verdict == Verdict.HARAM && report.certified -> stringResource(R.string.verdict_conflict_text)
            report.verdict == Verdict.CERTIFIED -> stringResource(R.string.verdict_certified_text)
            report.verdict == Verdict.UNKNOWN && state.searched != null -> stringResource(if (state.web != null) R.string.memory_fine_text else R.string.web_nothing_text)
            report.verdict == Verdict.UNKNOWN && report.medicine -> stringResource(R.string.medicine_front_text)
            report.verdict == Verdict.UNKNOWN && front -> stringResource(R.string.verdict_front_only_text)
            report.verdict == Verdict.UNKNOWN -> stringResource(R.string.verdict_unknown_text)
            report.verdict == Verdict.AI_HALAL -> listOfNotNull(stringResource(if (state.doubts == null) R.string.ai_halal_web_text else R.string.ai_halal_text), report.explanation).joinToString(" ")
            // "Best avoided" is no advice to give about a medicine. MedicineNote says what to do instead.
            report.verdict == Verdict.LIKELY_HARAM && report.medicine -> report.explanation
            report.verdict == Verdict.LIKELY_HARAM -> listOfNotNull(stringResource(R.string.verdict_likely_haram_text), report.explanation).joinToString(" ")
            report.verdict == Verdict.DOUBTFUL && state.doubts != null -> stringResource(R.string.still_doubtful_text)
            // The mark decided, so that is what the shopper should hear, whatever the model said.
            report.markDecided && report.verdict != Verdict.HARAM ->
                stringResource(if (report.vegetarian == Vegetarian.VEGAN) R.string.vegan_text else R.string.vegetarian_text)
            else -> report.explanation
        }
        if (text != null) Text(text, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = ink)
        Text(stringResource(R.string.madhab_value, stringResource(vm.madhab.label)), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = ink)
        if (state.pending != null) Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), color = ink, strokeWidth = 2.dp)
            Text(
                stringResource(if (open) R.string.checking_photo_text else if (state.pending == Pending.AI) R.string.ai_finishing else R.string.looking_online), Modifier.padding(start = 10.dp),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = ink,
            )
        }
    }
}

/** The button that sends AI to the internet for what the first answer left open, and the wait after pressing it. */
@Composable
private fun DeeperSearch(vm: AppViewModel, state: ScanState.Done) {
    val question = state.searching ?: state.question ?: return
    val about = question == Question.INGREDIENTS
    val waiting = state.searching != null
    val text = when {
        waiting -> if (about) R.string.searching_ingredients else R.string.searching_doubts
        else -> if (about) R.string.search_deeper_ingredients else R.string.search_deeper_doubts
    }
    val tint = palette.ai
    val place = Modifier.padding(horizontal = Margin).padding(top = 14.dp, bottom = 4.dp).fillMaxWidth()
    // In its own color and with a frame, so that it doesn't pass for one more card with facts.
    if (!waiting) Surface(vm::searchDeeper, place, shape = MaterialTheme.shapes.large, color = tint.container, contentColor = tint.content, border = BorderStroke(2.dp, tint.content)) {
        Column(Modifier.padding(14.dp)) {
            Text(stringResource(text), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium)
            Row(
                Modifier.padding(top = 12.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium).background(tint.content).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Sparkle, contentDescription = null, Modifier.size(22.dp), tint = tint.container)
                Text(stringResource(R.string.search_deeper), Modifier.weight(1f, fill = false), color = tint.container, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
            }
        }
    } else Surface(place, shape = MaterialTheme.shapes.large, color = tint.container, contentColor = tint.content) {
        Column(Modifier.animateContentSize().padding(Inset).semantics { liveRegion = LiveRegionMode.Polite }) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(28.dp), color = tint.content, trackColor = Color.Transparent, strokeWidth = 3.dp)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.searching_web), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(text), Modifier.padding(top = 1.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (state.known.isNotEmpty()) Text(stringResource(R.string.known_so_far), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleSmall)
            for ((name, words) in state.known) {
                if (name.isNotBlank()) Text(name, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.ExtraBold)
                Text(words, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** What a deeper search went by, with links to the pages, or why it found none and a way to search by hand. */
@Composable
private fun SearchNote(state: ScanState.Done) {
    val web = state.web
    val doubts = state.doubts
    if (web != null) {
        val found = listOf(web.answer.brand, web.answer.productName).filter(String::isNotBlank).distinct().joinToString(" ")
        val title = if (web.pages.isEmpty()) R.string.memory_title else if (web.match == Match.EXACT) R.string.web_exact else R.string.web_similar
        Sources(stringResource(title), found, stringResource(if (web.pages.isEmpty()) R.string.memory_note else R.string.web_note), web.pages, web.suggestions)
    }
    if (doubts != null) {
        val title = if (doubts.pages.isEmpty()) R.string.memory_title else R.string.doubts_title
        Sources(stringResource(title), "", stringResource(if (doubts.pages.isEmpty()) R.string.memory_note else R.string.doubts_note), doubts.pages, doubts.suggestions)
    }
    state.problem?.let { problem ->
        Card(Modifier.padding(top = 10.dp)) {
            Column(Modifier.padding(Inset)) {
                Text(
                    stringResource(if (problem.error == ScanError.NO_INTERNET) R.string.err_no_internet_title else if (problem.found != null) R.string.search_unread_title else R.string.search_failed_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(problemText(problem), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        problem.found?.let { Sources(stringResource(R.string.found_pages), "", stringResource(R.string.found_pages_note), it.pages, it.suggestions) }
    }
    if (state.searching == null && (state.searched != null || state.problem != null) && web?.pages.isNullOrEmpty() && doubts?.pages.isNullOrEmpty()) {
        val links = LocalUriHandler.current
        val query = if (state.unknown != null) state.name + " " + stringResource(R.string.search_web_word) else (listOf(state.name) + state.report.open.take(3).map { it.label } + "halal").joinToString(" ")
        SecondaryButton(
            stringResource(R.string.search_web), { links.openSafely("https://www.google.com/search?q=" + Uri.encode(query.trim())) },
            Modifier.padding(horizontal = Margin).padding(top = 10.dp).centered(), Icons.Link,
        )
    }
}

@Composable
private fun problemText(problem: SearchProblem): String {
    val text = when {
        problem.error == ScanError.NO_INTERNET -> stringResource(R.string.err_no_internet_text)
        problem.found != null -> stringResource(R.string.search_unread_text, problem.provider.label)
        else -> stringResource(R.string.search_failed_text, problem.provider.label)
    }
    return listOfNotNull(text, problem.detail?.let { stringResource(R.string.err_detail, problem.provider.label, it) }).joinToString("\n\n")
}

@Composable
private fun Sources(title: String, product: String, note: String, pages: List<WebPage>, suggestions: String?) {
    val links = LocalUriHandler.current
    Card(Modifier.padding(top = 10.dp)) {
        Column(Modifier.padding(vertical = 16.dp)) {
            val inset = Modifier.padding(horizontal = Inset)
            Text(title, inset, style = MaterialTheme.typography.titleMedium)
            if (product.isNotBlank()) Text(product, inset.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge)
            Text(note, inset.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
            for (page in pages) Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { links.openSafely(page.url) }.heightIn(min = 48.dp).padding(horizontal = Inset, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Link, contentDescription = null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(page.title, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            suggestions?.takeIf { pages.isNotEmpty() }?.let { SearchSuggestions(it, Modifier.padding(horizontal = 12.dp)) }
        }
    }
}

/** Google's terms ask for its search suggestions to be shown as they come, which is a strip of HTML. Links open in the browser. */
@Composable
private fun SearchSuggestions(html: String, modifier: Modifier) {
    val links = LocalUriHandler.current
    AndroidView(
        { context ->
            WebView(context).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        links.openSafely(request.url.toString())
                        return true
                    }
                }
            }
        },
        modifier.fillMaxWidth().height(64.dp),
    ) { it.loadDataWithBaseURL(null, html, "text/html", "utf-8", null) }
}

/** Shown with every finding in a medicine, so that nobody drops a prescription because of it. */
@Composable
private fun MedicineNote() {
    Card(Modifier.padding(top = 10.dp)) { Text(stringResource(R.string.medicine_note), Modifier.padding(Inset), style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun ItemCard(title: String?, items: List<Item>, vm: AppViewModel, open: Item?) {
    if (items.isEmpty()) return
    if (title != null) SectionTitle(title) else Spacer(Modifier.height(12.dp))
    Card {
        items.forEachIndexed { i, item ->
            val detail = foundText(item) ?: if (item.alcoholRemains) stringResource(R.string.alcohol_remains) else itemNote(item, vm.language)
            val printed = if (item.typical) stringResource(R.string.typical_item) else item.printed?.let { stringResource(R.string.on_label, it) }
            val shown = if (item.cleared != null) clearedText(item.cleared) else detail.takeIf { item.status != Status.HALAL || item.byAi }
            StatusRow(item.look(), item.label, listOfNotNull(printed, shown).joinToString(". ").ifEmpty { null }, last = i == items.lastIndex, open = item == open) { vm.sheet = item }
        }
    }
}

@Composable
private fun FoldingCard(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    Card(Modifier.padding(top = 10.dp)) {
        Column(Modifier.animateContentSize()) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.padding(horizontal = Inset, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Forward, contentDescription = null, Modifier.size(20.dp).rotate(if (open) -90f else 90f))
            }
            if (open) Text(text, Modifier.padding(start = Inset, end = Inset, bottom = 16.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The product's name with its picture. [found] says how a photo led to this record. A match by name may be another version of the product. */
@Composable
private fun ProductTitle(product: Product, found: Found?, color: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(product.name.ifBlank { product.barcode }, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (product.brand.isNotBlank()) Text(product.brand, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (found != null) Text(
                stringResource(if (found == Found.NAME) R.string.found_by_name else R.string.found_by_barcode), Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall, fontWeight = if (found == Found.NAME) FontWeight.SemiBold else null, color = color,
            )
        }
        product.imageUrl?.let { remotePicture(it) }?.let { picture ->
            Image(picture, contentDescription = null, Modifier.padding(start = 14.dp).size(64.dp).clip(MaterialTheme.shapes.small).background(Color.White).padding(4.dp), contentScale = ContentScale.Fit)
        }
    }
}

/** One small product picture doesn't need an image library. */
@Composable
private fun remotePicture(url: String): ImageBitmap? {
    val http = (LocalContext.current.applicationContext as HalalApp).http
    val picture by produceState<ImageBitmap?>(null, url) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(Request.Builder().url(url).header("User-Agent", OpenFoodFacts.USER_AGENT).build()).execute().use { response ->
                    val bytes = response.body.bytes()
                    if (response.isSuccessful) BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() else null
                }
            }.getOrNull()
        }
    }
    return picture
}
