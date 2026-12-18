package kz.halalcheck.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kz.halalcheck.AppViewModel
import kz.halalcheck.R
import kz.halalcheck.data.Language
import kz.halalcheck.data.Madhab
import kz.halalcheck.data.Status
import kz.halalcheck.ui.ButtonWidth
import kz.halalcheck.ui.Edge
import kz.halalcheck.ui.IconDisc
import kz.halalcheck.ui.Icons
import kz.halalcheck.ui.OptionRow
import kz.halalcheck.ui.PrimaryButton
import kz.halalcheck.ui.RowDivider
import kz.halalcheck.ui.StarLattice
import kz.halalcheck.ui.StatusPill
import kz.halalcheck.ui.centered
import kz.halalcheck.ui.icon
import kz.halalcheck.ui.label
import kz.halalcheck.ui.palette
import kz.halalcheck.ui.where

private const val LANGUAGE = 0
private const val NOTICE = 1
private const val MADHAB = 5
private const val PAGES = 7

@Composable
fun OnboardingScreen(vm: AppViewModel) {
    // Nothing past the notice can be reached, by button or by swipe, before it is accepted.
    val pager = rememberPagerState { if (vm.noticeAccepted) PAGES else NOTICE + 1 }
    val scope = rememberCoroutineScope()
    fun go(page: Int) = scope.launch {
        // Right after the notice is accepted, the next page exists only once the pager has been laid out again.
        if (page > pager.currentPage) snapshotFlow { pager.canScrollForward }.first { it }
        pager.animateScrollToPage(page)
    }
    val page = pager.currentPage
    val intro = page in NOTICE + 1..<MADHAB
    BackHandler(page > 0) { go(page - 1) }

    Box(Modifier.fillMaxSize()) {
        if (intro) StarLattice(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                val keyStep = page == PAGES - 1
                if (intro) TextButton({ go(MADHAB) }) { Text(stringResource(R.string.skip)) }
                else if (keyStep && vm.provider !in vm.providersWithKey) TextButton({ vm.finishOnboarding() }) { Text(stringResource(R.string.skip)) }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { shown ->
                when (shown) {
                    LANGUAGE -> Step(R.string.setup_language_title) {
                        for (language in Language.entries) {
                            OptionRow(language.label, vm.language == language, { vm.choose(language) })
                            RowDivider()
                        }
                    }
                    NOTICE -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).centered().padding(bottom = 20.dp)) { Notice() }
                    2 -> Intro(R.string.intro_search_title, R.string.intro_search_text, subtitle = true) { SearchPicture() }
                    3 -> Intro(R.string.intro_barcode_title, R.string.intro_barcode_text) { BarcodePicture() }
                    4 -> Intro(R.string.intro_photo_title, R.string.intro_photo_text) { PhotoPicture() }
                    MADHAB -> Step(R.string.setup_madhab_title, R.string.setup_madhab_text) {
                        for (madhab in Madhab.entries) {
                            OptionRow(stringResource(madhab.label), vm.madhab == madhab, { vm.choose(madhab) }, stringResource(madhab.where))
                            RowDivider()
                        }
                    }
                    else -> Step(R.string.setup_key_title, R.string.setup_key_text) { AiSetup(vm) }
                }
            }
            Dots(page)
            val last = page == PAGES - 1
            PrimaryButton(
                stringResource(if (last) R.string.start else if (page == NOTICE) R.string.notice_accept else R.string.next),
                {
                    if (page == NOTICE) vm.acceptNotice()
                    if (last) vm.finishOnboarding() else go(page + 1)
                },
                Modifier.padding(horizontal = Edge, vertical = 16.dp).centered(ButtonWidth),
            )
        }
    }
}

@Composable
private fun Dots(page: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        repeat(PAGES) { i ->
            val width by animateDpAsState(if (i == page) 22.dp else 7.dp, label = "dot")
            val color by animateColorAsState(if (i == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "dot")
            Box(Modifier.size(width, 7.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun Intro(title: Int, text: Int, subtitle: Boolean = false, picture: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).centered(ButtonWidth).padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (subtitle) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.app_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
        }
        Box(Modifier.height(240.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) { picture() }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Step(title: Int, text: Int? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).centered().padding(bottom = 20.dp)) {
        Text(stringResource(title), Modifier.padding(horizontal = Edge).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        if (text != null) Text(stringResource(text), Modifier.padding(start = Edge, end = Edge, top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        content()
    }
}

// Intro illustrations

private val pictureShape = RoundedCornerShape(20.dp)

@Composable
private fun SearchPicture() {
    Column(Modifier.width(264.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val card = Modifier.fillMaxWidth().shadow(10.dp, pictureShape, ambientColor = MaterialTheme.colorScheme.primary, spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        Row(card.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("E120", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge)
            Box(Modifier.padding(start = 3.dp).size(2.dp, 24.dp).background(palette.gold))
        }
        Row(card.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("E120", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Box(Modifier.size(72.dp, 8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
            }
            StatusPill(Status.HARAM)
        }
    }
}

@Composable
private fun BarcodePicture() {
    val ink = MaterialTheme.colorScheme.onSurface
    val corner = palette.gold
    Box(Modifier.size(250.dp, 190.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(206.dp, 146.dp).shadow(10.dp, pictureShape, spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)).background(MaterialTheme.colorScheme.surfaceContainerLowest))
        Canvas(Modifier.size(150.dp, 86.dp)) {
            val unit = size.width / 41
            var x = 0f
            // Bar, gap, bar, gap... in units.
            listOf(1, 1, 1, 2, 3, 1, 1, 2, 2, 1, 1, 3, 1, 1, 2, 2, 1, 1, 3, 1, 1, 2, 2, 1, 1, 1, 1).forEachIndexed { i, width ->
                if (i % 2 == 0) drawRect(ink, Offset(x, 0f), Size(width * unit, size.height))
                x += width * unit
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val arm = 30.dp.toPx()
            val r = 14.dp.toPx()
            val path = Path()
            for ((cx, cy) in listOf(0f to 0f, size.width to 0f, size.width to size.height, 0f to size.height)) {
                val dx = if (cx == 0f) 1 else -1
                val dy = if (cy == 0f) 1 else -1
                path.moveTo(cx + dx * arm, cy)
                path.lineTo(cx + dx * r, cy)
                path.quadraticTo(cx, cy, cx, cy + dy * r)
                path.lineTo(cx, cy + dy * arm)
            }
            drawPath(path, corner, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Box(Modifier.align(Alignment.BottomEnd).offset((-6).dp, (-2).dp)) { IconDisc(Icons.Check, palette.halal, 52.dp) }
    }
}

@Composable
private fun PhotoPicture() {
    Box(Modifier.size(230.dp, 220.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(186.dp).shadow(10.dp, pictureShape, spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            for ((width, status) in listOf(98 to Status.HALAL, 78 to Status.HALAL, 108 to Status.MUSHBOOH, 64 to Status.HALAL)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Box(Modifier.size(width.dp, 9.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
                    val tint = palette.of(status)
                    Box(Modifier.size(24.dp).clip(CircleShape).background(tint.container), contentAlignment = Alignment.Center) {
                        Icon(status.icon, contentDescription = null, Modifier.size(15.dp), tint = tint.content)
                    }
                }
            }
        }
        Box(
            Modifier.align(Alignment.BottomEnd).offset(6.dp, 16.dp).size(64.dp).border(4.dp, MaterialTheme.colorScheme.background, CircleShape).padding(4.dp)
                .clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Camera, contentDescription = null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimary) }
    }
}
