package kz.halalcheck.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kz.halalcheck.AppViewModel
import kz.halalcheck.R
import kz.halalcheck.data.Item

/** Longer lines than this are hard to read, so on a big screen a page is a column in the middle. */
val PageWidth = 640.dp

/** Any wider, and a button stops looking like one. */
val ButtonWidth = 440.dp

/** Room for two columns: a tablet, an opened foldable, or a phone on its side. */
@Composable
fun hasTwoPanes() = LocalWindowInfo.current.containerDpSize.width >= 840.dp

/** A phone on its side: so little height that bars have to share a line. */
@Composable
fun isLow() = LocalWindowInfo.current.containerDpSize.height < 480.dp

/** On a phone the colored top of an answer reaches the edges of the screen. On anything wider it is a card like the others. */
@Composable
fun isPhoneWide() = LocalWindowInfo.current.containerDpSize.width <= PageWidth

private var clockOwner: Any? = null

/** On a page that looks different from the rest of the app at the top: [dark] draws the clock and battery in black. [bottom] is for the phone's own bar. */
@Composable
fun ClockShade(dark: Boolean, bottom: Boolean = false) {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    val night = isSystemInDarkTheme()
    DisposableEffect(dark, bottom, night) {
        val me = Any()
        val bars = WindowCompat.getInsetsController(window, view)
        clockOwner = me
        bars.isAppearanceLightStatusBars = dark
        bars.isAppearanceLightNavigationBars = if (bottom) dark else !night
        // While one page fades into the next both are there, and the one that is leaving mustn't have the last word.
        onDispose {
            if (clockOwner === me) {
                bars.isAppearanceLightStatusBars = !night
                bars.isAppearanceLightNavigationBars = !night
            }
        }
    }
}

/** As wide as there is room for, up to [width], and in the middle of what is left. */
fun Modifier.centered(width: Dp = PageWidth) = fillMaxWidth().wrapContentWidth().widthIn(max = width).fillMaxWidth()

/** Keeps clear of the camera hole and the phone's own bar when they are at the side. */
@Composable
fun Modifier.safeSides() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

/** A page that is one scrolling column, such as the settings. */
@Composable
fun Page(title: String, onBack: () -> Unit, horizontalAlignment: Alignment.Horizontal = Alignment.Start, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(title, onBack, modifier = Modifier.centered())
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().centered().padding(bottom = 32.dp), horizontalAlignment = horizontalAlignment, content = content)
    }
}

/**
 * A list of ingredients. With room for two columns, the chosen one is shown next to the list instead of in a sheet over it.
 * Both halves are equally wide, so the fold of a foldable falls between them. The list is told which row is open beside it.
 */
@Composable
fun ListWithDetails(vm: AppViewModel, two: Boolean = hasTwoPanes(), item: Item? = vm.sheet, list: @Composable BoxScope.(open: Item?) -> Unit) {
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = PageWidth).fillMaxSize()) { list(item.takeIf { two }) }
        }
        if (two) {
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.weight(1f).fillMaxHeight().statusBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
                if (item == null) Text(
                    stringResource(R.string.pick_ingredient), Modifier.padding(40.dp),
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                ) else key(item) { // Starts at the top again for every ingredient.
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().centered().padding(horizontal = 28.dp, vertical = 24.dp)) {
                        EntryDetails(item, vm.madhab, vm.language)
                    }
                }
            }
        }
    }
}
