package kz.halalcheck.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kz.halalcheck.R

/** The icon is a drawing of 108 units, of which it shows the middle 72. The word and the bowl together are a little less high. */
private const val ICON_WIDTH = 72f
private const val ICON_HEIGHT = 64f

/** Where the band is: 0 is above the page, 1 reaches from there into the bowl, 2 is gone. */
private const val ABOVE = 0f
private const val REST = 1f
private const val GONE = 2f

/**
 * The app icon as a short loop: a long band with the word pours from above into the bowl, stands still for a moment, and runs out.
 * It is drawn from the icon itself, so the shapes and proportions are always the same.
 */
@Composable
fun PouringIcon(modifier: Modifier, bandColor: Color, wordColor: Color) {
    val icon = ImageVector.vectorResource(R.drawable.ic_launcher_foreground)
    // Written by scripts/build_icons.py in this order: inside of the bowl, band, word, front of the bowl.
    val shapes = remember(icon) { icon.root.filterIsInstance<VectorPath>().map { it.pathData.toPath() to (it.fill as SolidColor).value } }
    val (inside, band, word, front) = shapes
    val moves = remember { ValueAnimator.areAnimatorsEnabled() } // Off in the phone's accessibility settings: stand still.
    val stage by if (moves) rememberInfiniteTransition(label = "pouring").animateFloat(
        ABOVE, GONE,
        infiniteRepeatable(keyframes {
            durationMillis = 2400
            ABOVE at 0 using CubicBezierEasing(0.3f, 0f, 0.25f, 1f)
            REST at 950 using LinearEasing
            REST at 1500 using CubicBezierEasing(0.6f, 0f, 0.9f, 0.6f)
            GONE at 2250
        }),
        label = "stage",
    ) else remember { mutableFloatStateOf(REST) }

    Canvas(modifier.clipToBounds().clearAndSetSemantics {}) {
        val unit = minOf(270.dp.toPx() / ICON_WIDTH, size.width * 0.8f / ICON_WIDTH, size.height / ICON_HEIGHT)
        val bowl = front.first.getBounds()
        val stream = band.first.getBounds()
        // The bowl stands at the bottom of the canvas, and the band falls the whole way down from its top.
        withTransform({
            translate(size.width / 2 - bowl.center.x * unit, size.height - (bowl.bottom + 2f) * unit)
            scale(unit, unit, Offset.Zero)
        }) {
            val sky = (bowl.bottom + 2f) - size.height / unit // The top of the canvas, in icon units.
            val length = stream.bottom - sky
            val shift = length * (stage - REST)
            drawPath(inside.first, inside.second)
            clipRect(left = stream.left, top = sky, right = stream.right, bottom = stream.bottom) {
                translate(top = shift) {
                    drawRect(bandColor, Offset(stream.left, sky), Size(stream.width, length))
                    drawPath(word.first, wordColor)
                }
            }
            drawPath(front.first, front.second)
        }
    }
}
