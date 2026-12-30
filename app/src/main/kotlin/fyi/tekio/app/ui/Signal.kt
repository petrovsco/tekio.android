package fyi.tekio.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// The SIGNAL language (tekio.rfcs/design-system.md), as the phone draws it.
// One CSS pixel on the web is one dp here, so every size reads as the web's.

object Ink {
    /** Primary · secondary · labels · asides (§3). That is the whole set. */
    val primary = Color(0xFF1A1A1A)
    val secondary = Color(0xFF6B6B6B)
    val label = Color(0xFF8A8A8A)
    val aside = Color(0xFFA8A8A8)

    /** The one accent: action lives here (§1). */
    val accent = Color(0xFFC2410C)

    /** Ground and surfaces (§2). */
    val paper = Color(0xFFFAF9F7)
    val card = Color(0xFFFFFFFF)
    val edge = Color(0xFFE2E2E0)
    val hairline = Color(0xFFEEEEEC)
    val chrome = Color(0xFFD6D6D4)
    val invertLine = Color(0xFF4A4A4A)

    /** The stimulus ramp, under 10 % to the top band (§4). */
    val ramp = listOf(Color(0xFFECECEA), Color(0xFFC9C9C7), Color(0xFF8F8F8F), Color(0xFF1F1F1F))
    val noData = Color(0xFFEEEEEC)
    val outline = Color(0xFFC9C9C7)

    /** A chart's second line (§9); there is no third. */
    val second = Color(0xFFC9C9C7)

    /** Planned, not done yet (RFC 0098): an edge and a ground, never a fill. */
    val planned = Color(0xFFD4A017)
    val plannedTint = Color(0xFFFDF6DC)

    /** Over the screen while the menu is open. */
    val scrim = Color(0x571A1A1A)
}

/**
 * A size of type as the web sets it. A line is half as tall again as its type
 * unless `line` says otherwise, and keeps that height at the first and last
 * line too, as CSS does and Compose by default does not.
 */
fun type(
    size: Number,
    color: Color = Ink.primary,
    weight: FontWeight = FontWeight.Normal,
    line: Double = 1.5,
    tracking: Double = 0.0,
    family: FontFamily? = null,
    align: TextAlign = TextAlign.Unspecified,
) = TextStyle(
    fontSize = size.toDouble().sp,
    lineHeight = (size.toDouble() * line).sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    color = color, fontWeight = weight, letterSpacing = tracking.em, fontFamily = family, textAlign = align,
)

/** The line height of the web's `text-xs`: 12 px on 16. */
const val XS = 16.0 / 12.0

/** A border as CSS draws it: around the padding, not over it. */
fun Modifier.framed(ink: Color, shape: Shape, width: Dp = 1.dp): Modifier = border(width, ink, shape).padding(width)

/** Lets a box reach past its parent's padding on both sides. */
fun Modifier.outset(by: Dp): Modifier = layout { it, limits ->
    val more = by.roundToPx() * 2
    val box = it.measure(limits.copy(minWidth = limits.minWidth + more, maxWidth = limits.maxWidth + more))
    layout(box.width - more, box.height) { box.place(-more / 2, 0) }
}

/** Text that wraps like the web's `text-pretty`: no lone last word. */
val pretty = TextStyle(lineBreak = LineBreak.Paragraph)

/** Two faces (§5): the sans for everything, the serif for the verdict only. */
object Type {
    val wordmark = type(15, weight = FontWeight.Bold, tracking = 0.14)
    val verdict = type(28, Ink.accent, FontWeight.Bold, line = 1.12, tracking = -0.01, family = FontFamily.Serif)
    val body = type(12, line = 1.4)
    val sub = body.copy(color = Ink.secondary)
    val meta = type(11, Ink.secondary)

    /** Section labels: 9–10 px, bold, uppercase, tracked, in the label ink. */
    fun label(size: Int = 9, tracking: Double = 0.14) = type(size, Ink.label, FontWeight.Bold, tracking = tracking)

    val note = type(9, Ink.aside)
}
