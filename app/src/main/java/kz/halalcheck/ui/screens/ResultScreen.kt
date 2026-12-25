package kz.halalcheck.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import kz.halalcheck.ai.AiPrompt
import kz.halalcheck.ai.Question
import kz.halalcheck.data.Front
import kz.halalcheck.data.Item
import kz.halalcheck.data.Match
import kz.halalcheck.data.Report
import kz.halalcheck.data.Status
import kz.halalcheck.data.Vegetarian
import kz.halalcheck.data.Verdict
import kz.halalcheck.data.WebPage
import kz.halalcheck.data.title
import kz.halalcheck.net.OpenFoodFacts
import kz.halalcheck.net.Product
import kz.halalcheck.ui.ButtonWidth
import kz.halalcheck.ui.Edge
import kz.halalcheck.ui.IconDisc
import kz.halalcheck.ui.Icons
import kz.halalcheck.ui.ListWithDetails
import kz.halalcheck.ui.Panel
import kz.halalcheck.ui.PouringIcon
import kz.halalcheck.ui.PrimaryButton
import kz.halalcheck.ui.RowDivider
import kz.halalcheck.ui.SecondaryButton
import kz.halalcheck.ui.SectionTitle
import kz.halalcheck.ui.StatusRow
import kz.halalcheck.ui.TopBar
import kz.halalcheck.ui.centered
import kz.halalcheck.ui.clearedText
import kz.halalcheck.ui.foundText
import kz.halalcheck.ui.hasTwoPanes
import kz.halalcheck.ui.icon
import kz.halalcheck.ui.isLow
import kz.halalcheck.ui.itemNote
import kz.halalcheck.ui.label
import kz.halalcheck.ui.look
import kz.halalcheck.ui.palette
import okhttp3.Request

@Composable
fun ResultScreen(vm: AppViewModel) {
    // With room beside the result, the ingredient that matters most is open from the start.
    val item = vm.sheet ?: (vm.scan as? ScanState.Done)?.report?.run { flagged + fine }?.firstOrNull()
    ListWithDetails(vm, hasTwoPanes() && item != null, item) { open -> Result(vm, open) }
}

@Composable
private fun Result(vm: AppViewModel, open: Item?) {
    Column(Modifier.fillMaxSize()) {
        TopBar("", vm::back)
        AnimatedContent(vm.scan, transitionSpec = { fadeIn() togetherWith fadeOut() }, contentKey = { it::class }, label = "result") { state ->
            when (state) {
                is ScanState.Loading -> if (state.mode == ScanMode.BARCODE && state.web == null) LoadingProduct() else LoadingPhoto(state.read, state.web)
                is ScanState.NotFound -> NotFound(vm, state)
                is ScanState.Failed -> Failed(vm, state)
                is ScanState.Done -> Done(vm, state, open)
            }
        }
    }
}

@Composable
private fun LoadingProduct() {
    Column(Modifier.fillMaxSize().padding(bottom = 96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(Modifier.size(44.dp), strokeWidth = 3.dp)
        Text(stringResource(R.string.checking_product), Modifier.padding(top = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun LoadingPhoto(read: AiPrompt.Progress?, web: String?) {
    val text = @Composable { modifier: Modifier, arrangement: Arrangement.Vertical ->
        Column(modifier.padding(horizontal = 32.dp), arrangement, Alignment.CenterHorizontally) {
            Text(
                stringResource(if (web != null) R.string.searching_web else if (read?.complete == true) R.string.checking_ingredients else R.string.checking_photo),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            )
            // The label appears word by word while the model reads it, so the wait is not a blank one.
            Text(
                web?.let { stringResource(R.string.searching_web_text, it) } ?: read?.ingredients?.takeIf(String::isNotBlank) ?: stringResource(R.string.checking_photo_text),
                Modifier.padding(top = 10.dp).clearAndSetSemantics {}, maxLines = 10, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
    }
    if (isLow()) Row(Modifier.fillMaxSize().navigationBarsPadding()) {
        PouringIcon(Modifier.weight(1f).fillMaxHeight().padding(bottom = 16.dp))
        text(Modifier.weight(1f).fillMaxHeight(), Arrangement.Center)
    } else Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        PouringIcon(Modifier.weight(1f).fillMaxWidth())
        text(Modifier.weight(0.8f).fillMaxWidth().padding(top = 20.dp), Arrangement.Top)
    }
}

/** A centred icon, message and buttons. Used for every "nothing to show" case. */
@Composable
fun Message(icon: ImageVector, title: String, text: String, header: @Composable (() -> Unit)? = null, buttons: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().centered().padding(horizontal = 24.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        header?.invoke()
        Spacer(Modifier.height(56.dp))
        Box(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(title, Modifier.padding(top = 24.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(top = 8.dp, bottom = 28.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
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
        header = product?.takeIf { it.name.isNotBlank() }?.let { { ProductHeader(it) } },
    ) {
        val again = stringResource(R.string.scan_again)
        if (hasKey) {
            PrimaryButton(stringResource(R.string.scan_photo), { vm.startScan(ScanMode.PHOTO) }, Modifier.fillMaxWidth(), Icons.Camera)
            if (!state.searched || problem != null) SecondaryButton(stringResource(R.string.search_deeper), vm::searchDeeper, Modifier.fillMaxWidth(), Icons.Sparkle)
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
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            state.product?.let { ProductHeader(it, state.found) } ?: report.front?.takeIf { fromPhoto }?.let { FrontHeader(it) }
            VerdictCard(vm, state, front = fromPhoto && report.front != null)
            if (vm.aiProvider != null) DeeperSearch(vm, state)
            SearchNote(state)
            if (report.medicine && report.flagged.isNotEmpty()) MedicineNote()
            ItemSection(stringResource(R.string.section_haram), report.haram, vm, open)
            ItemSection(stringResource(R.string.section_likely_haram), report.likelyHaram, vm, open)
            ItemSection(stringResource(R.string.section_doubtful), report.doubtful, vm, open)
            ItemSection(stringResource(R.string.status_ai_halal), report.fine.filter { it.byAi }, vm, open)
            ItemSection(stringResource(R.string.section_fine), report.fine.filterNot { it.byAi }, vm, open)
            if (report.ingredientsText.isNotBlank()) IngredientsCard(report.ingredientsText)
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
            Modifier.padding(horizontal = Edge, vertical = 12.dp).centered(ButtonWidth), if (fromPhoto) Icons.Camera else Icons.Barcode,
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

@Composable
private fun VerdictCard(vm: AppViewModel, state: ScanState.Done, front: Boolean) {
    val report = state.report
    val (tint, icon) = when (report.verdict) {
        Verdict.CERTIFIED -> palette.halal to Icons.Star
        Verdict.LOOKS_HALAL -> palette.halal to Icons.Check
        Verdict.AI_HALAL -> palette.ai to Icons.Sparkle
        Verdict.DOUBTFUL -> palette.mushbooh to Icons.Question
        Verdict.LIKELY_HARAM -> palette.likelyHaram to Icons.Alert
        Verdict.HARAM -> palette.haram to Icons.Cross
        Verdict.UNKNOWN -> palette.neutral to Icons.Question
    }
    // The photo didn't show the ingredients, but the product database may still have them.
    val open = report.verdict == Verdict.UNKNOWN && state.pending == Pending.RECORD
    val title = when {
        open -> R.string.looking_online
        // Another product looks halal, which says less about the one in hand.
        report.verdict == Verdict.AI_HALAL && state.web?.match == Match.SIMILAR -> R.string.web_similar_fine
        // Nothing was read off the package and nothing was found either, or only the model's memory speaks for the product.
        report.verdict != Verdict.UNKNOWN || state.unknown == null -> report.verdict.label
        state.web != null -> R.string.memory_fine_title
        else -> R.string.web_nothing_title
    }
    Panel(tint.container) {
        Column(Modifier.padding(18.dp).animateContentSize().semantics { liveRegion = LiveRegionMode.Polite }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconDisc(icon, tint, 48.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = tint.content)
                    Text(stringResource(R.string.madhab_value, stringResource(vm.madhab.label)), style = MaterialTheme.typography.bodySmall, color = tint.content)
                }
            }
            val text = when {
                open -> null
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
            if (text != null) Text(text, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyLarge, color = tint.content)
            if (state.pending != null) Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), color = tint.content, strokeWidth = 2.dp)
                Text(stringResource(if (open) R.string.checking_photo_text else if (state.pending == Pending.AI) R.string.ai_finishing else R.string.looking_online), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = tint.content)
            }
        }
    }
}

/** The button that sends AI to the internet for what the first answer left open, and the wait after pressing it. */
@Composable
private fun DeeperSearch(vm: AppViewModel, state: ScanState.Done) {
    val question = state.searching ?: state.question ?: return
    val about = question == Question.INGREDIENTS
    if (state.searching != null) Panel(palette.ai.container, Modifier.padding(top = 10.dp)) {
        Row(Modifier.padding(18.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), color = palette.ai.content, strokeWidth = 2.5.dp)
            Column(Modifier.padding(start = 14.dp)) {
                Text(stringResource(R.string.searching_web), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.ai.content)
                Text(stringResource(if (about) R.string.searching_ingredients else R.string.searching_doubts), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = palette.ai.content)
            }
        }
    } else Column(Modifier.padding(horizontal = Edge).padding(top = 14.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SecondaryButton(stringResource(R.string.search_deeper), vm::searchDeeper, Modifier.centered(ButtonWidth), Icons.Sparkle)
        Text(
            stringResource(if (about) R.string.search_deeper_ingredients else R.string.search_deeper_doubts), Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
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
        Panel(palette.neutral.container, Modifier.padding(top = 10.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text(
                    stringResource(if (problem.error == ScanError.NO_INTERNET) R.string.err_no_internet_title else if (problem.found != null) R.string.search_unread_title else R.string.search_failed_title),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.neutral.content,
                )
                Text(problemText(problem), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = palette.neutral.content)
            }
        }
        problem.found?.let { Sources(stringResource(R.string.found_pages), "", stringResource(R.string.found_pages_note), it.pages, it.suggestions) }
    }
    if (state.searching == null && (state.searched != null || state.problem != null) && web?.pages.isNullOrEmpty() && doubts?.pages.isNullOrEmpty()) {
        val links = LocalUriHandler.current
        val query = if (state.unknown != null) state.name + " " + stringResource(R.string.search_web_word) else (listOf(state.name) + state.report.open.take(3).map { it.label } + "halal").joinToString(" ")
        SecondaryButton(
            stringResource(R.string.search_web), { links.openSafely("https://www.google.com/search?q=" + Uri.encode(query.trim())) },
            Modifier.padding(horizontal = Edge, vertical = 12.dp).centered(ButtonWidth), Icons.Link,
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
    Panel(palette.neutral.container, Modifier.padding(top = 10.dp)) {
        Column(Modifier.padding(vertical = 18.dp)) {
            val inset = Modifier.padding(horizontal = 18.dp)
            Text(title, inset, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.neutral.content)
            if (product.isNotBlank()) Text(product, inset.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = palette.neutral.content)
            Text(note, inset.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = palette.neutral.content)
            for (page in pages) Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { links.openSafely(page.url) }.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Link, contentDescription = null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(page.title, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
    Panel(palette.neutral.container, Modifier.padding(top = 10.dp)) {
        Text(stringResource(R.string.medicine_note), Modifier.padding(18.dp), style = MaterialTheme.typography.bodyMedium, color = palette.neutral.content)
    }
}

@Composable
private fun ItemSection(title: String, items: List<Item>, vm: AppViewModel, open: Item?) {
    if (items.isEmpty()) return
    SectionTitle(title)
    for (item in items) {
        val detail = foundText(item) ?: if (item.alcoholRemains) stringResource(R.string.alcohol_remains) else itemNote(item, vm.language)
        val printed = if (item.typical) stringResource(R.string.typical_item) else item.printed?.let { stringResource(R.string.on_label, it) }
        val shown = if (item.cleared != null) clearedText(item.cleared) else detail.takeIf { item.status != Status.HALAL || item.byAi }
        StatusRow(item.look(), AnnotatedString(item.label), listOfNotNull(printed, shown).joinToString(". ").ifEmpty { null }, detailLines = 7, open = item == open) { vm.sheet = item }
    }
}

@Composable
private fun IngredientsCard(text: String) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 12.dp).animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.padding(horizontal = Edge, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.ingredients), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Icon(Icons.Forward, contentDescription = null, Modifier.size(20.dp).rotate(if (open) -90f else 90f), tint = MaterialTheme.colorScheme.outline)
        }
        if (open) Text(text, Modifier.padding(start = Edge, end = Edge, bottom = 16.dp), style = MaterialTheme.typography.bodyMedium)
        RowDivider()
    }
}

/** What the model read off a package when there is no product record: the name, the brand and the words on the front. */
@Composable
private fun FrontHeader(front: Front) {
    Column(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, bottom = 16.dp)) {
        Text(stringResource(R.string.read_from_package), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (front.name.isNotBlank()) Text(front.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (front.text.isNotBlank()) Text(front.text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** [found] says how a photo led to this record. A match by name may be another version of the product. */
@Composable
private fun ProductHeader(product: Product, found: Found? = null) {
    Column(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, bottom = 16.dp)) {
        ProductTitle(product)
        if (found != null) Text(
            stringResource(if (found == Found.NAME) R.string.found_by_name else R.string.found_by_barcode),
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
            color = if (found == Found.NAME) palette.mushbooh.content else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProductTitle(product: Product) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val picture = product.imageUrl?.let { remotePicture(it) }
        if (picture != null) {
            Image(picture, contentDescription = null, Modifier.size(64.dp).clip(MaterialTheme.shapes.small).background(Color.White), contentScale = ContentScale.Fit)
            Spacer(Modifier.width(14.dp))
        }
        Column {
            Text(product.name.ifBlank { product.barcode }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (product.brand.isNotBlank()) Text(product.brand, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
