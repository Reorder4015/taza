package kz.halalcheck.widget

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kz.halalcheck.HalalApp
import kz.halalcheck.MainActivity
import kz.halalcheck.R
import kz.halalcheck.data.localized

class SmallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = SmallWidget()
}

class MediumWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = MediumWidget()
}

suspend fun updateWidgets(context: Context) {
    SmallWidget().updateAll(context)
    MediumWidget().updateAll(context)
}

/** 2x1: one button that opens the search. Squeezed to a single cell it is just the icon. */
class SmallWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { SmallContent() }
}

/** 4x2: a search bar with the two scanners under it. One row high, they share a line. */
class MediumWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { MediumContent() }
}

// Phones hand out cells of very different sizes, and a widget can't measure itself or scroll. So every size below is worked out from
// the size the widget really got, and a label that would not fit is left out instead of being cut.

@Composable
internal fun SmallContent() = WidgetLook { text, colors ->
    val size = LocalSize.current
    val icon = minOf(size.height - 12.dp, size.width - 12.dp, 44.dp)
    val label = text(R.string.widget_search)
    val lines = LocalContext.current.linesOf(label, size.width - 28.dp - icon, size.height - 12.dp)
    Row(
        GlanceModifier.panel(colors).open(MainActivity.ACTION_SEARCH).padding(horizontal = if (lines == null) 0.dp else 10.dp),
        horizontalAlignment = if (lines == null) Alignment.CenterHorizontally else Alignment.Start, verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.size(icon).rounded(colors.accent, R.drawable.widget_round, icon / 2), contentAlignment = Alignment.Center) {
            Icon(R.drawable.widget_search, colors.onAccent, label.takeIf { lines == null })
        }
        if (lines != null) {
            Spacer(GlanceModifier.width(8.dp))
            Label(label, colors.text, lines)
        }
    }
}

@Composable
internal fun MediumContent() = WidgetLook { text, colors ->
    val context = LocalContext.current
    val size = LocalSize.current
    val stacked = size.height >= MIN_ROW * 2 + GAP + 12.dp
    val padding = ((size.height - if (stacked) MIN_ROW * 2 + GAP else MIN_ROW) / 2).coerceIn(4.dp, 12.dp)
    val width = size.width - padding * 2
    val height = size.height - padding * 2
    val row = minOf(if (stacked) (height - GAP) / 2 else height, 72.dp)

    val buttons = buildList {
        add(Scanner(text(R.string.scan_barcode), R.drawable.widget_barcode, MainActivity.ACTION_BARCODE))
        // The photo check needs an AI key. The widget is redrawn when a key is added or removed.
        if ((context.applicationContext as HalalApp).settings.aiProvider != null) add(Scanner(text(R.string.scan_photo), R.drawable.widget_camera, MainActivity.ACTION_PHOTO))
    }
    if (stacked) Column(GlanceModifier.panel(colors).padding(padding), verticalAlignment = Alignment.CenterVertically) {
        SearchBar(text(R.string.widget_search), colors, width, row)
        Spacer(GlanceModifier.height(GAP))
        // Equal halves, unless the labels break less when the first takes what it needs and leaves the rest. Icons alone always fit.
        fun lines(widths: List<Dp>) = buttons.indices.map { context.linesOf(buttons[it].label, widths[it] - ICON_AND_MARGINS, row) }
        val half = (width - GAP) / 2
        val first = context.widthOf(buttons[0].label) + ICON_AND_MARGINS
        val splits = if (buttons.size == 1) listOf(listOf(width)) else listOf(listOf(half, half), listOf(first, width - GAP - first))
        val widths = splits.filter { null !in lines(it) }.minByOrNull { lines(it).filterNotNull().sum() } ?: splits[0]
        val shown = lines(widths).takeIf { null !in it }
        Row(GlanceModifier.fillMaxWidth()) {
            buttons.forEachIndexed { i, button ->
                if (i > 0) Spacer(GlanceModifier.width(GAP))
                ScanButton(button, i == buttons.lastIndex, colors, widths[i], row, shown?.get(i))
            }
        }
    } else Row(GlanceModifier.panel(colors).padding(padding), verticalAlignment = Alignment.CenterVertically) {
        val fitting = buttons.take(((width - row) / (row + GAP)).toInt())
        SearchBar(text(R.string.widget_search), colors, width - (row + GAP) * fitting.size, row)
        for (button in fitting) {
            Spacer(GlanceModifier.width(GAP))
            ScanButton(button, button == buttons.last(), colors, row, row, lines = null)
        }
    }
}

/** Less than this is hard to hit with a finger. */
private val MIN_ROW = 40.dp
private val GAP = 8.dp
/** What a button needs besides its label: 12 on each side, the icon, and 8 between them. */
private val ICON_AND_MARGINS = 54.dp
private const val LABEL_SP = 14f

private class Scanner(val label: String, @param:DrawableRes val icon: Int, val action: String)

private class WidgetColors(val panel: ColorProvider, val bar: ColorProvider, val accent: ColorProvider, val onAccent: ColorProvider, val text: ColorProvider)

/** Gives the content its language and colors, and redraws it when either changes in the app. */
@Composable
private fun WidgetLook(content: @Composable (text: (Int) -> String, colors: WidgetColors) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as HalalApp
    val version by app.widgetLook.collectAsState()
    val localized = version.let { context.localized(app.settings.language) }
    GlanceTheme {
        val colors = if (app.settings.wallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            GlanceTheme.colors.run { WidgetColors(widgetBackground, secondaryContainer, primary, onPrimary, onSurface) }
        } else {
            WidgetColors(
                ColorProvider(R.color.widget_panel), ColorProvider(R.color.widget_bar), ColorProvider(R.color.widget_accent),
                ColorProvider(R.color.widget_on_accent), ColorProvider(R.color.widget_text),
            )
        }
        content(localized::getString, colors)
    }
}

@Composable
private fun SearchBar(label: String, colors: WidgetColors, width: Dp, height: Dp) {
    val lines = LocalContext.current.linesOf(label, width - ICON_AND_MARGINS, height)
    Row(
        GlanceModifier.size(width, height).rounded(colors.bar, R.drawable.widget_bar, CORNER).open(MainActivity.ACTION_SEARCH).padding(horizontal = if (lines == null) 0.dp else 12.dp),
        horizontalAlignment = if (lines == null) Alignment.CenterHorizontally else Alignment.Start, verticalAlignment = Alignment.CenterVertically,
    ) { IconAndLabel(R.drawable.widget_search, label, colors.text, lines) }
}

/** The [main] one is lime, as in the app. */
@Composable
private fun ScanButton(button: Scanner, main: Boolean, colors: WidgetColors, width: Dp, height: Dp, lines: Int?) = Row(
    GlanceModifier.size(width, height).rounded(if (main) colors.accent else colors.bar, if (main) R.drawable.widget_button else R.drawable.widget_bar, CORNER).open(button.action).padding(horizontal = if (lines == null) 0.dp else 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
) { IconAndLabel(button.icon, button.label, if (main) colors.onAccent else colors.text, lines) }

@Composable
private fun IconAndLabel(@DrawableRes icon: Int, label: String, color: ColorProvider, lines: Int?) {
    Icon(icon, color, label.takeIf { lines == null })
    if (lines != null) {
        Spacer(GlanceModifier.width(8.dp))
        Label(label, color, lines)
    }
}

/** [name] is read aloud when there is no label next to the icon. */
@Composable
private fun Icon(@DrawableRes icon: Int, tint: ColorProvider, name: String?) =
    Image(ImageProvider(icon), contentDescription = name, GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(tint))

@Composable
private fun Label(text: String, color: ColorProvider, lines: Int) =
    Text(text, style = TextStyle(color = color, fontSize = LABEL_SP.sp, fontWeight = FontWeight.Medium), maxLines = lines)

private fun Context.labelPaint() = Paint().apply {
    textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL_SP, resources.displayMetrics)
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

/** With a little to spare, because the home screen app may draw letters slightly wider. */
private fun Context.widthOf(text: String): Dp = (labelPaint().measureText(text) * 1.06f / resources.displayMetrics.density).dp

/** One or two lines, or null if the text doesn't fit without breaking a word. */
private fun Context.linesOf(text: String, width: Dp, height: Dp): Int? {
    var lines = 1
    var line = ""
    for (word in text.split(' ')) {
        if (widthOf(word) > width) return null
        val longer = if (line.isEmpty()) word else "$line $word"
        if (widthOf(longer) <= width) line = longer else { lines++; line = word }
    }
    val lineHeight = labelPaint().run { fontMetrics.bottom - fontMetrics.top } / resources.displayMetrics.density
    return lines.takeIf { it <= 2 && (lineHeight * it).dp <= height }
}

@Composable
private fun GlanceModifier.open(action: String): GlanceModifier =
    clickable(actionStartActivity(Intent(LocalContext.current, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)))

private fun GlanceModifier.panel(colors: WidgetColors) = fillMaxSize().run {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) background(colors.panel).cornerRadius(android.R.dimen.system_app_widget_background_radius)
    else background(ImageProvider(R.drawable.widget_panel))
}

private val CORNER = 18.dp

/** Rounded corners in widgets need Android 12. Older phones get a ready-made rounded shape. */
private fun GlanceModifier.rounded(color: ColorProvider, @DrawableRes fallback: Int, radius: Dp) =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) background(color).cornerRadius(radius) else background(ImageProvider(fallback))
