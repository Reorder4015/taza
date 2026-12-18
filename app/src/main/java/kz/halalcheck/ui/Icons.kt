package kz.halalcheck.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** A small line-icon set on a 24 px grid, so the app doesn't ship a whole icon library. */
object Icons {
    val Search by icon("M11 4a7 7 0 1 0 0 14a7 7 0 0 0 0-14M16 16l4.5 4.5")
    val Close by icon("M6 6l12 12M18 6L6 18")
    val Back by icon("M19 12H5M11 5.5L4.5 12l6.5 6.5")
    val Forward by icon("M9.5 6l6 6l-6 6")
    val Settings by icon("M4 7h9M17 7h3M15 4.8a2.2 2.2 0 1 0 0 4.4a2.2 2.2 0 0 0 0-4.4M4 17h3M11 17h9M9 14.8a2.2 2.2 0 1 0 0 4.4a2.2 2.2 0 0 0 0-4.4")
    val List by icon("M8.5 6.5H20M8.5 12H20M8.5 17.5H20M4.2 6.5h0.010M4.2 12h0.010M4.2 17.5h0.010")
    val Barcode by icon("M4 6v12M8 6v12M11.5 6v12M15.5 6v12M20 6v12M18 6v12")
    val Camera by icon("M4.5 8h3L9 5.5h6L16.500 8h3A1.500 1.500 0 0 1 21 9.500v8A1.500 1.500 0 0 1 19.500 19h-15A1.500 1.500 0 0 1 3 17.500v-8A1.500 1.500 0 0 1 4.500 8M12 9.800a3.400 3.400 0 1 0 0 6.800a3.400 3.400 0 0 0 0-6.800")
    val Gallery by icon("M6 4.500h12A1.500 1.500 0 0 1 19.500 6v12a1.500 1.500 0 0 1-1.500 1.500H6A1.500 1.500 0 0 1 4.500 18V6A1.500 1.500 0 0 1 6 4.500M4.500 16l4.500-4.500l7.500 8M14 13.500l2-2l3.500 3.500M14.500 8h0.010")
    val Torch by icon("M13 3L5.500 13.500H11.500L11 21l7.500-10.500h-6z")
    val Check by icon("M5 12.500l4.500 4.500L19 7.500")
    val Cross by icon("M7 7l10 10M17 7L7 17")
    val Sparkle by icon("M12 3.5c0.9 4.4 3.6 7.1 8 8c-4.4 0.9-7.1 3.6-8 8c-0.9-4.4-3.6-7.1-8-8c4.4-0.9 7.1-3.6 8-8z")
    val Alert by icon("M12 5.5v8.5M12 18.5v0.01")
    val Question by icon("M8.500 8.800a3.500 3.500 0 1 1 5.400 3c-1.200 0.800-1.900 1.400-1.900 2.700M12 18.200h0.010")
    val Star by icon("M12 2.500l2.800 2.800h4v4L21.500 12l-2.700 2.800v4h-4L12 21.500l-2.800-2.700h-4v-4L2.500 12l2.700-2.700v-4h4zM8.500 12.200l2.500 2.500l4.500-5")
    val Globe by icon("M12 3.500a8.500 8.500 0 1 0 0 17a8.500 8.500 0 0 0 0-17M3.500 12h17M12 3.500c2.400 2.400 3.500 5.300 3.500 8.500s-1.100 6.100-3.500 8.500c-2.400-2.400-3.500-5.300-3.500-8.500s1.100-6.100 3.500-8.500")
    val Book by icon("M12 7c-1.800-1.400-4.200-2-7.500-2v13c3.300 0 5.700 0.600 7.500 2c1.800-1.400 4.200-2 7.500-2V5c-3.300 0-5.700 0.600-7.500 2zM12 7v13")
    val Key by icon("M8 11.500a4 4 0 1 0 0 8a4 4 0 0 0 0-8M11 12.700L19.500 4.200M16 7.700l2.700 2.700")
    val Info by icon("M12 3.500a8.500 8.500 0 1 0 0 17a8.500 8.500 0 0 0 0-17M12 11.200v5M12 7.800h0.010")
    val Palette by icon("M6 4.500h4v15H6zM14 4.500h4v6h-4zM14 14.500h4v5h-4z")
    val Cloud by icon("M4 4l16 16M8.200 8.500A5.500 5.500 0 0 0 7 19h10M19.800 17.200A4 4 0 0 0 17.500 10.600A6 6 0 0 0 11.500 6.500")
    val Cup by icon("M5 9h11v6.500a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4zM16 10.500h1.500a2.500 2.500 0 0 1 0 5H16M8.500 3.500v2.500M12.500 3.500v2.500")
    val Link by icon("M13 5h6v6M19 5l-8.500 8.500M10 6H6.500A1.500 1.500 0 0 0 5 7.500v10A1.500 1.500 0 0 0 6.500 19h10a1.500 1.500 0 0 0 1.500-1.500V14")

    private fun icon(path: String) = lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
    }
}
