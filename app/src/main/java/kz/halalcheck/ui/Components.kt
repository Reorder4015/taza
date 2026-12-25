package kz.halalcheck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.halalcheck.R

/**
 * A few words as large as they fit: no word is ever broken, and there are at most [lines] lines. Russian and Kazakh words
 * are long, so the same line that fills the page in English comes out smaller there.
 */
@Composable
fun BigText(
    text: String, max: Int, lines: Int, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.displayLarge,
    color: Color = MaterialTheme.colorScheme.onBackground, align: TextAlign = TextAlign.Start,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val fitting = remember(text, width, max, lines, style, density) {
            val ratio = style.lineHeight.value / style.fontSize.value
            fun at(size: Int) = style.copy(fontSize = size.sp, lineHeight = (size * ratio).sp, textAlign = align, lineBreak = LineBreak.Heading)
            // A hair to spare, because a line is drawn a little wider than it is measured.
            fun fits(size: Int) = text.split(' ', '\n').all { measurer.measure(it, at(size), softWrap = false).size.width <= width * 0.98f } &&
                measurer.measure(text, at(size), constraints = Constraints(maxWidth = width)).lineCount <= lines
            at((max downTo 8).firstOrNull(::fits) ?: 8)
        }
        Text(text, style = fitting, color = color)
    }
}

@Composable
fun StatusPill(look: Look, modifier: Modifier = Modifier) = Text(
    stringResource(look.label), modifier.clip(CircleShape).background(look.tint.container).padding(horizontal = 11.dp, vertical = 5.dp),
    color = look.tint.content, style = MaterialTheme.typography.labelMedium, maxLines = 1,
)

/** A round icon on a tinted disc, used for verdicts and status badges. */
@Composable
fun IconDisc(icon: ImageVector, tint: Tint, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(tint.container), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint.content, modifier = Modifier.size(size * 0.56f))
    }
}

/** Where text on the page starts. */
val Edge = 20.dp

/** Where cards start. Their own text is [Inset] further in. */
val Margin = 16.dp
val Inset = 18.dp

/** A white sheet on the page. Rows inside bring their own [Inset]. */
@Composable
fun Card(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surface, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.padding(horizontal = Margin).fillMaxWidth(), shape = MaterialTheme.shapes.large, color = color) { Column(content = content) }
}

/** One row of a card that is too long to be drawn in one piece. Together the rows look like a [Card]. */
@Composable
fun Modifier.cardPart(first: Boolean, last: Boolean): Modifier {
    val round = 24.dp
    val none = 0.dp
    return padding(horizontal = Margin).clip(RoundedCornerShape(if (first) round else none, if (first) round else none, if (last) round else none, if (last) round else none))
        .background(MaterialTheme.colorScheme.surface)
}

/** An entry of the list: its number or name, a line about it, and the status in a pill. [open] marks the one shown beside the list. */
@Composable
fun EntryLine(look: Look, title: String, detail: String, modifier: Modifier = Modifier, last: Boolean = false, open: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // With very large letters the pill would leave no room for the name, so it moves below.
    val below = LocalDensity.current.fontScale > 1.35f
    Column(modifier.fillMaxWidth().background(if (open) colors.surfaceContainerHigh else Color.Transparent).clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Inset, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (below) StatusPill(look, Modifier.padding(top = 6.dp))
            }
            if (!below) StatusPill(look, Modifier.padding(start = 10.dp))
        }
        if (!last) RowDivider()
    }
}

/** One ingredient of a product: disc, name, and below it the status in words and what there is to say about it. */
@Composable
fun StatusRow(look: Look, title: String, detail: String?, last: Boolean = false, open: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(if (open) colors.surfaceContainerHigh else Color.Transparent).clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Inset, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconDisc(look.icon, look.tint, 38.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.SemiBold)) { append(stringResource(look.label)) }
                        if (detail != null) append(". $detail")
                    },
                    Modifier.padding(top = 1.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 7, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!last) RowDivider()
    }
}

/** A line inside a card, from text to edge. */
@Composable
fun RowDivider(start: Dp = Inset) = HorizontalDivider(Modifier.padding(start = start, end = Inset), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun SectionTitle(text: String, inset: Dp = Edge) = Text(
    text, Modifier.padding(start = inset, end = inset, top = 22.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
)

@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.surface, content: Color = MaterialTheme.colorScheme.onSurface) {
    // A finger needs 48, the eye is happy with 44.
    IconButton(onClick, modifier.size(48.dp).padding(2.dp).clip(CircleShape).background(container)) { Icon(icon, label, tint = content) }
}

/** [color] is for the title. The round button behind the arrow is white, unless the page says otherwise. */
@Composable
fun TopBar(
    title: String, onBack: () -> Unit, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onBackground,
    button: Color = MaterialTheme.colorScheme.surface, arrow: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 60.dp).padding(horizontal = Margin), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.Back, stringResource(R.string.back), onBack, container = button, content = arrow)
        if (title.isNotEmpty()) Text(
            title, Modifier.padding(start = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
            color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How much room the phone's own bar takes at the bottom. Lists scroll under it, so they need this below the last row. */
@Composable
fun bottomBarHeight() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) =
    AppButton(text, onClick, modifier, icon, enabled, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, FontWeight.ExtraBold)

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) =
    AppButton(text, onClick, modifier, icon, enabled, MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface, FontWeight.SemiBold)

@Composable
fun AppButton(text: String, onClick: () -> Unit, modifier: Modifier, icon: ImageVector?, enabled: Boolean, container: Color, content: Color, weight: FontWeight) {
    Button(
        onClick,
        modifier.heightIn(min = 56.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = weight, textAlign = TextAlign.Center)
    }
}

/** One choice in a list where exactly one can be picked. */
@Composable
fun OptionRow(title: String, selected: Boolean, onClick: () -> Unit, subtitle: String? = null, last: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = Inset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Box(Modifier.padding(start = 12.dp).size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Check, contentDescription = null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
    if (!last) RowDivider()
}

/** A field that opens a list to pick from. [detail] is the small line under a name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropDown(label: String, options: List<T>, selected: T, recommended: T, name: (T) -> String, detail: @Composable (T) -> String?, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    ExposedDropdownMenuBox(open, { open = it }, Modifier.padding(horizontal = Margin)) {
        Row(
            Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth().clip(MaterialTheme.shapes.large).background(colors.surface)
                .border(1.5.dp, if (open) colors.onSurface else Color.Transparent, MaterialTheme.shapes.large)
                .heightIn(min = 64.dp).padding(horizontal = Inset, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Choice(name(selected), detail(selected), selected == recommended, strong = true)
            }
            Icon(Icons.Forward, contentDescription = null, Modifier.padding(start = 12.dp).size(20.dp).rotate(if (open) -90f else 90f), tint = colors.onSurfaceVariant)
        }
        ExposedDropdownMenu(open, { open = false }, shape = MaterialTheme.shapes.medium, containerColor = colors.surfaceContainerLow) {
            for (option in options) DropdownMenuItem(
                text = { Choice(name(option), detail(option), option == recommended, strong = option == selected) },
                onClick = { open = false; onPick(option) },
                trailingIcon = if (option == selected) ({ Icon(Icons.Check, contentDescription = null, tint = colors.primary) }) else null,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun Choice(name: String, detail: String?, recommended: Boolean, strong: Boolean) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
            if (recommended) Tag(stringResource(R.string.recommended))
        }
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Tag(text: String) = Text(
    text,
    Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 9.dp, vertical = 3.dp),
    color = MaterialTheme.colorScheme.onPrimaryContainer,
    maxLines = 1,
    style = MaterialTheme.typography.labelSmall,
)
