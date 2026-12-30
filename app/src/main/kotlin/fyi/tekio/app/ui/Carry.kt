package fyi.tekio.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

// Rows put in order by hand: the sets of a lift, the sections of the menu.

/** The row in hand and how far it has been carried. */
internal class Carrying {
    var held by mutableStateOf<String?>(null)
    var by by mutableFloatStateOf(0f)

    /** From one row's top to the next one's, in pixels. */
    var step by mutableIntStateOf(1)

    fun places(keys: List<String>): Places {
        val from = keys.indexOf(held)
        return Places(from, if (from < 0) -1 else (from + (by / step).roundToInt()).coerceIn(keys.indices))
    }
}

/** Where the row in hand was, and where it would land; -1 with none. */
internal data class Places(val from: Int, val to: Int)

/** Draws row `i` where it is meanwhile: in the hand, or stepped aside. Let go,
 *  the rows are already in their new places, so nothing slides back. */
@Composable
internal fun Modifier.carried(carrying: Carrying, at: Places, i: Int): Modifier {
    val (from, to) = at
    val aside = when {
        from < 0 || i == from -> 0
        i in (from + 1)..to -> -carrying.step
        i in to until from -> carrying.step
        else -> 0
    }
    val shift by animateFloatAsState(aside.toFloat(), if (from < 0) snap() else spring(stiffness = 900f), label = "row")
    return zIndex(if (i == from) 1f else 0f).graphicsLayer { translationY = if (i == from) carrying.by else shift }
}

/** What a row is held by, for a moment and then dragged. The short hold keeps a
 *  scroll that starts here a scroll. */
@Composable
internal fun Grip(
    says: String, carrying: Carrying, keys: List<String>, i: Int, onMove: (Int, Int) -> Unit, modifier: Modifier, content: @Composable RowScope.() -> Unit,
) {
    // Asked when it is let go, not as it was last drawn.
    val drop by rememberUpdatedState { carrying.places(keys).let { (from, to) -> if (from >= 0 && to != from) onMove(from, to) } }
    val key = keys[i]
    val touch = LocalViewConfiguration.current
    val quick = remember(touch) { object : ViewConfiguration by touch { override val longPressTimeoutMillis = 200L } }
    CompositionLocalProvider(LocalViewConfiguration provides quick) {
        Row(
            modifier.semantics { contentDescription = says }.pointerInput(key) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { carrying.by = 0f; carrying.held = key },
                    onDragEnd = { drop(); carrying.held = null },
                    onDragCancel = { carrying.held = null },
                ) { change, by ->
                    change.consume()
                    carrying.by += by.y
                }
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally), content = content,
        )
    }
}
