package fyi.tekio.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A form over whatever is open: a title, its fields, and the two buttons that
 *  stay in place while the fields scroll. It has no handle, so a drag among
 *  typed numbers never throws them away. */
@Composable
fun Modal(title: String, onClose: () -> Unit, footer: (@Composable RowScope.() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    BoxWithConstraints(Modifier.fillMaxSize().imePadding().semantics { paneTitle = title }) {
        val wide = maxWidth >= 640.dp
        Box(
            Modifier.fillMaxSize().background(Ink.scrim)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = onClose),
        )
        val shape = if (wide) RoundedCornerShape(6.dp) else RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
        Column(
            Modifier
                .align(if (wide) Alignment.Center else Alignment.BottomCenter)
                .then(if (wide) Modifier.widthIn(max = 448.dp) else Modifier)
                .fillMaxWidth().heightIn(max = maxHeight * 0.92f)
                .clip(shape).background(if (wide) Ink.card else Ink.primary)
                .then(if (wide) Modifier.border(2.dp, Ink.primary, shape).padding(2.dp) else Modifier.padding(top = 1.dp).clip(shape).background(Ink.card))
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = type(17, weight = FontWeight.Bold, tracking = -0.01), modifier = Modifier.weight(1f).semantics { heading() })
                // 44 to a thumb, 28 to the layout.
                Box(Modifier.size(44.dp, 28.dp), contentAlignment = Alignment.CenterEnd) {
                    Box(
                        Modifier.requiredSize(44.dp).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Close" },
                        contentAlignment = Alignment.CenterEnd,
                    ) { Icon(Glyph.Close, 18.dp, Ink.secondary) }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.hairline))
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                    .then(if (footer == null) Modifier.navigationBarsPadding() else Modifier).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
            )
            if (footer != null) Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.hairline))
            if (footer != null) Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), content = footer,
            )
        }
    }
}
