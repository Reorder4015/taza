package kz.halalcheck.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kz.halalcheck.R
import kz.halalcheck.data.Status

@Composable
fun StatusPill(status: Status, modifier: Modifier = Modifier) {
    val tint = palette.of(status)
    Row(
        modifier.clip(CircleShape).background(tint.container).padding(start = 8.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(status.icon, contentDescription = null, tint = tint.content, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(stringResource(status.label), color = tint.content, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** A round icon on a tinted disc, used for verdicts and status badges. */
@Composable
fun IconDisc(icon: ImageVector, tint: Tint, size: Dp = 48.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(tint.content), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint.container, modifier = Modifier.size(size * 0.56f))
    }
}

/** The margin every page and row starts from. */
val Edge = 20.dp

/** The status as a ring in front of a row, where a to-do list has its checkbox. The row must also say the status in words. */
@Composable
fun StatusRing(status: Status, modifier: Modifier = Modifier) {
    val tint = palette.of(status)
    Box(modifier.size(24.dp).clip(CircleShape).background(tint.container).border(2.dp, tint.line, CircleShape), contentAlignment = Alignment.Center) {
        Icon(status.icon, contentDescription = null, tint = tint.content, modifier = Modifier.size(13.dp))
    }
}

/** One ingredient: ring, name, and a small line with the status in color and anything else in grey. [open] marks the one shown beside the list. */
@Composable
fun StatusRow(status: Status, title: AnnotatedString, detail: String?, modifier: Modifier = Modifier, detailLines: Int = 1, open: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().background(if (open) colors.surfaceContainerHigh else Color.Transparent).clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusRing(status)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = palette.of(status).content, fontWeight = FontWeight.SemiBold)) { append(stringResource(status.label)) }
                        if (detail != null) append("  ·  $detail")
                    },
                    Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = detailLines, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(Modifier.padding(start = Edge + 38.dp), color = colors.outlineVariant)
    }
}

/** A tinted box for a verdict or a warning. Everything else sits flat on the page. */
@Composable
fun Panel(color: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.padding(horizontal = Edge).fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = color) { Column(content = content) }
}

@Composable
fun RowDivider(start: Dp = Edge) = HorizontalDivider(Modifier.padding(start = start), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun SectionTitle(text: String, inset: Dp = Edge) = Text(
    text,
    Modifier.padding(start = inset, end = inset, top = 24.dp, bottom = 6.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.Bold,
)

@Composable
fun TopBar(title: String, onBack: () -> Unit, color: Color = MaterialTheme.colorScheme.onSurface, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.Back, stringResource(R.string.back), tint = color) }
        Text(title, Modifier.padding(start = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** How much room the phone's own bar takes at the bottom. Lists scroll under it, so they need this below the last row. */
@Composable
fun bottomBarHeight() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) =
    AppButton(text, onClick, modifier, icon, enabled, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) =
    AppButton(text, onClick, modifier, icon, enabled, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)

@Composable
private fun AppButton(text: String, onClick: () -> Unit, modifier: Modifier, icon: ImageVector?, enabled: Boolean, container: Color, content: Color) {
    Button(
        onClick,
        modifier.heightIn(min = 50.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** One choice in a list where exactly one can be picked. */
@Composable
fun OptionRow(title: String, selected: Boolean, onClick: () -> Unit, subtitle: String? = null) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = Edge, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Check, contentDescription = null, Modifier.padding(start = 12.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

/** A field that opens a list to pick from. [detail] is the small line under a name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropDown(label: String, options: List<T>, selected: T, recommended: T, name: (T) -> String, detail: @Composable (T) -> String?, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    ExposedDropdownMenuBox(open, { open = it }, Modifier.padding(horizontal = Edge)) {
        Row(
            Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .border(if (open) 2.dp else 1.dp, if (open) colors.primary else colors.outlineVariant, MaterialTheme.shapes.medium)
                .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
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
fun Tag(text: String, color: Color = MaterialTheme.colorScheme.primary) = Text(
    text,
    Modifier.clip(MaterialTheme.shapes.small).background(color.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 2.dp),
    color = color,
    maxLines = 1,
    style = MaterialTheme.typography.labelSmall,
    fontWeight = FontWeight.SemiBold,
)

/** Eight-point stars joined into a lattice. Kept faint, and used only on the intro screens. */
@Composable
fun StarLattice(modifier: Modifier = Modifier) {
    val color = palette.gold.copy(alpha = 0.10f)
    Canvas(modifier) {
        val step = 76.dp.toPx()
        val outer = step / 2
        val inner = outer * 0.7654f // Where two overlapping squares cross.
        val star = Path()
        var y = 0f
        while (y < size.height + step) {
            var x = 0f
            while (x < size.width + step) {
                for (i in 0 until 16) {
                    val radius = if (i % 2 == 0) outer else inner
                    val angle = i * PI / 8
                    val point = Offset(x + radius * cos(angle).toFloat(), y + radius * sin(angle).toFloat())
                    if (i == 0) star.moveTo(point.x, point.y) else star.lineTo(point.x, point.y)
                }
                star.close()
                x += step
            }
            y += step
        }
        drawPath(star, color, style = Stroke(1.2.dp.toPx()))
    }
}
