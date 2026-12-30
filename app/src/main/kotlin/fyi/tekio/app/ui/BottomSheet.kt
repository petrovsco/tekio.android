package fyi.tekio.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private const val CLOSE_MS = 180
private const val SETTLE_MS = 200

/** Past this much travel up, a release opens the sheet full screen. */
private val OPEN_FULL = 48.dp

/** A release this fast downward closes, whatever the distance (per second). */
private val FLICK = 600.dp

/**
 * The sheet every capture and drill-in opens in (design-system §§2, 8), over a
 * scrim, so the read under it never moves.
 *
 * The handle drags (RFC 0100): the panel follows the finger, a release past a
 * quarter of its height or a flick closes it, and a drag up opens it full
 * screen, only when its content is taller than the panel. On a screen wider
 * than a phone it is a card in the middle, with no handle.
 *
 * @param footer pinned under the content, so its action is always on screen.
 */
@Composable
fun BottomSheet(
    label: String,
    onClose: () -> Unit,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    /** How far the finger has pulled the panel, down positive, in pixels. */
    val pulled = remember { Animatable(0f) }
    var height by remember { mutableIntStateOf(0) }
    var full by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val fits = scroll.maxValue == 0 || scroll.maxValue == Int.MAX_VALUE
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                pulled.animateTo(height.toFloat(), tween(CLOSE_MS))
                onClose()
            }
        }
    }
    BackHandler(onBack = close)

    BoxWithConstraints(Modifier.fillMaxSize().imePadding().semantics { paneTitle = label }) {
        val wide = maxWidth >= 640.dp
        val down = max(0f, pulled.value)
        val up = with(density) { max(0f, -pulled.value).toDp() }
        val rest = maxHeight * 0.85f
        val most by animateDpAsState(
            if (full) maxHeight - WindowInsets.statusBars.asPaddingValues().calculateTopPadding() else rest,
            tween(SETTLE_MS), label = "height",
        )
        Box(
            Modifier.fillMaxSize()
                .alpha(if (closing && height > 0) 1 - down / height else 1 - (down / density.density / 600).coerceAtMost(0.7f))
                .background(Ink.scrim)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = close),
        )
        val shape = when {
            wide -> RoundedCornerShape(6.dp)
            full -> RoundedCornerShape(0.dp)
            else -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
        }
        Column(
            Modifier
                .align(if (wide) Alignment.Center else Alignment.BottomCenter)
                .then(if (wide) Modifier.padding(16.dp).widthIn(max = 480.dp) else Modifier)
                .fillMaxWidth()
                // A panel whose content already fits only gives a little.
                .heightIn(max = min(most + if (fits) min(up / 4, 24.dp) else up, maxHeight))
                .offset { IntOffset(0, down.roundToInt()) }
                .onSizeChanged { height = it.height }
                .clip(shape)
                .background(if (wide) Ink.card else Ink.primary)
                .then(if (wide) Modifier.border(2.dp, Ink.primary, shape) else Modifier.padding(top = 1.dp).clip(shape).background(Ink.card))
                // A tap on the sheet's own ground is not a tap on the scrim.
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            if (!wide) {
                Box(
                    Modifier.fillMaxWidth().height(28.dp).draggable(
                        rememberDraggableState { d -> scope.launch { pulled.snapTo(pulled.value + d) } },
                        Orientation.Vertical,
                        enabled = !closing,
                        onDragStopped = { speed ->
                            val moved = pulled.value
                            val step = with(density) { OPEN_FULL.toPx() }
                            val flick = moved > with(density) { 12.dp.toPx() } && speed > with(density) { FLICK.toPx() }
                            when {
                                // Full screen steps down to the resting size first; only a
                                // long drag or a flick goes straight to closed.
                                flick || moved > height / (if (full) 2f else 4f) -> return@draggable close()
                                full && moved > step -> full = false
                                !full && moved < -step && !fits -> full = true
                            }
                            scope.launch { pulled.animateTo(0f, tween(SETTLE_MS)) }
                        },
                    ),
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(34.dp, 3.dp).background(Ink.chrome, RoundedCornerShape(2.dp))) }
            }
            Column(
                Modifier.weight(1f, fill = full).fillMaxWidth().verticalScroll(scroll)
                    .padding(start = 16.dp, end = 16.dp, top = if (wide) 16.dp else 0.dp)
                    .then(if (footer == null) Modifier.navigationBarsPadding().padding(bottom = 16.dp) else Modifier.padding(bottom = 12.dp)),
            ) { content(close) }
            if (footer != null) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.edge))
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp), content = footer)
            }
        }
    }
}

/** What every sheet opens with: what this is, and the way out. */
@Composable
fun SheetHeader(onClose: () -> Unit, modifier: Modifier = Modifier, eyebrow: String? = null, title: String? = null, sub: String? = null) {
    val stacked = listOfNotNull(eyebrow, title, sub).size > 1
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = if (stacked) Alignment.Top else Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            eyebrow?.let { Text(it, style = Type.label(9, 0.14)) }
            title?.let {
                Text(
                    it, style = type(19, weight = FontWeight.Bold, line = 1.25, tracking = -0.02),
                    modifier = Modifier.padding(top = if (eyebrow != null) 2.dp else 0.dp).semantics { heading() },
                )
            }
            sub?.let { Text(it, style = type(12, Ink.secondary, line = XS), modifier = Modifier.padding(top = 2.dp)) }
        }
        // 44 to a thumb, 20 to the layout (§8).
        Box(Modifier.size(44.dp, 20.dp), contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier.requiredSize(44.dp).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Close" },
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(Glyph.Close, 18.dp, Ink.secondary) }
        }
    }
}
