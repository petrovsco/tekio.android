package fyi.tekio.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp

/** The web's line icons (src/components/ui/Icon.tsx): one path each on a
 *  24-unit square, stroked 1.8 with round ends. Only the ones a phone screen
 *  draws are here. */
enum class Glyph(val d: String) {
    Home("M3 10.5 12 3.5l9 7M5.5 9v11h13V9M10 20v-6h4v6"),
    Weights("M3 9v6M6.5 6.5v11M17.5 6.5v11M21 9v6M6.5 12h11"),
    Cardio("M3 12h4l2.5-6 4 12 2.5-6h5"),
    Sport("M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17M12 3.5v4.2M20 9.6l-4 2.9M17 19.4l-1.5-4.6M7 19.4l1.5-4.6M4 9.6l4 2.9M12 7.7l4 2.8-1.5 4.3h-5L8 10.5Z"),
    Menu("M4 7h16M4 12h16M4 17h16"),
    List("M8.5 7h11.5M8.5 12H20M8.5 17H20M4.5 7h.01M4.5 12h.01M4.5 17h.01"),
    Export("M12 15V3.5M8.5 7 12 3.5 15.5 7M4.5 14v5a1.5 1.5 0 0 0 1.5 1.5h12a1.5 1.5 0 0 0 1.5-1.5v-5"),
    Import("M12 3.5V15M8.5 11.5 12 15l3.5-3.5M4.5 14v5a1.5 1.5 0 0 0 1.5 1.5h12a1.5 1.5 0 0 0 1.5-1.5v-5"),
    Info("M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17M12 11v5M12 7.6h.01"),
    ChevronLeft("M14.5 6 8.5 12l6 6"),
    ChevronRight("M9.5 6l6 6-6 6"),
    Mobility("M13.9 5.2a1.9 1.9 0 1 1-3.8 0 1.9 1.9 0 0 1 3.8 0M12 7.1v5.4M7.6 10.6 12 9.1l4.4 1.5M12 12.5 8 20M12 12.5l4 4.2-1 3.3"),
    Adaptations("M9.5 8.5a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9ZM14.5 6.5a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9Z"),
    Profile("M12 3.5a4 4 0 1 0 0 8 4 4 0 0 0 0-8ZM4.5 20.5c0-3.6 3.4-6 7.5-6s7.5 2.4 7.5 6"),
    Settings("M4 7.5h9M17 7.5h3M15 5.5v4M4 16.5h3M11 16.5h9M9 14.5v4"),
    Account("M8 8.5a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9M12.5 13H21M17.5 13v3.5M20.5 13v2.5"),
    SignOut("M14 4.5H6.5v15H14M10.5 12H20M16.5 8.5 20 12l-3.5 3.5"),
    Close("M6 6l12 12M18 6 6 18"),
    Heart("M12 21s-7-4.6-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 11c0 5.4-7 10-7 10z"),
    Pause("M9 6v12M15 6v12"),
    ArrowRight("M5 12h14M13 6l6 6-6 6"),
    Ring("M12 6.5a5.5 5.5 0 1 0 0 11 5.5 5.5 0 0 0 0-11Z"),
    Dash("M5 12h14"),
    Tick("M5 12l5 5L19 7"),
    Edit("M4 20h4l10.5-10.5a2 2 0 0 0-2.8-2.8L5 17.5ZM15 6.5l2.5 2.5"),
    Trash("M4 6.5h16M9.5 6.5V4h5v2.5M6.5 6.5 7.5 20h9l1-13.5M10.5 10v6M13.5 10v6"),
    Check("M5 12.5 10 17.5 19 7"),
    Drag("M7 9.5h10M7 14.5h10"),
    ChevronDown("M6 9.5 12 15.5l6-6"),
    ChevronUp("M6 14.5 12 8.5l6 6"),
    Plus("M12 5v14M5 12h14"),
    Search("M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14M20 20l-4-4"),
    Spinner("M21 12a9 9 0 1 1-9-9"),
    Sync("M20 11a8 8 0 0 0-14.3-4.9L4 8M4 4v4h4M4 13a8 8 0 0 0 14.3 4.9L20 16M20 20v-4h-4"),
}

@Composable
fun Icon(glyph: Glyph, size: Dp, color: Color, modifier: Modifier = Modifier) {
    val path = remember(glyph) { PathParser().parsePathString(glyph.d).toPath() }
    Canvas(modifier.size(size)) {
        val k = this.size.width / 24f
        scale(k, k, pivot = Offset.Zero) {
            drawPath(path, color, style = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** A wait: three quarters of a ring, turning once a second. */
@Composable
fun Spinner(size: Dp, color: Color, modifier: Modifier = Modifier) {
    val turn by rememberInfiniteTransition(label = "spinner").animateFloat(
        0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "turn",
    )
    Icon(Glyph.Spinner, size, color, modifier.graphicsLayer { rotationZ = turn })
}
