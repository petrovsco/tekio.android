package fyi.tekio.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import fyi.tekio.app.AppModel
import fyi.tekio.app.Tab
import fyi.tekio.client.models.Section
import kotlinx.coroutines.delay

// What stands around every screen, as the web's AppShell, BottomNav and Drawer
// draw it.

private val glyphs = mapOf(
    Tab.Home to Glyph.Home, Tab.Weights to Glyph.Weights, Tab.Cardio to Glyph.Cardio, Tab.Mobility to Glyph.Mobility,
    Tab.Adaptations to Glyph.Adaptations, Tab.Profile to Glyph.Profile, Tab.Settings to Glyph.Settings,
)

private val sectionTabs = listOf(Tab.Weights, Tab.Cardio, Tab.Mobility)

/** The screen a section of the menu opens. A section the app no longer has is none. */
internal val Section.tab: Tab? get() = sectionTabs.find { it.title == sectionKey }

internal val Tab.glyph: Glyph get() = glyphs.getValue(this)

/** The screen's name between the menu and the profile. */
@Composable
fun Header(tab: Tab, onMenu: () -> Unit, onProfile: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink.card)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton(Glyph.Menu, "Open menu", onMenu)
            Text(
                tab.title.uppercase(),
                style = type(12, weight = FontWeight.Bold, line = XS, tracking = 0.1),
                modifier = Modifier.weight(1f).semantics { heading() },
                textAlign = TextAlign.Center,
            )
            if (tab == Tab.Profile) Spacer(Modifier.size(36.dp)) else GlyphButton(Glyph.Profile, "Profile", onProfile)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.chrome))
    }
}

@Composable
internal fun GlyphButton(glyph: Glyph, says: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = says },
        contentAlignment = Alignment.Center,
    ) { Icon(glyph, 18.dp, Ink.secondary) }
}

/** Home names the gap; Weights, Cardio and Mobility are where it gets closed,
 *  so all three sit one tap away. Adaptations stays behind More: it is detail
 *  on a read Home already carries. */
@Composable
fun BottomBar(tab: Tab, onGo: (Tab) -> Unit, onMore: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink.card)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.chrome))
        Row(Modifier.fillMaxWidth().navigationBarsPadding()) {
            for (t in listOf(Tab.Home, Tab.Weights, Tab.Cardio, Tab.Mobility)) BarItem(glyphs.getValue(t), t.title, tab == t) { onGo(t) }
            BarItem(Glyph.Menu, "More", false, onMore)
        }
    }
}

/** Where you are is not urgency, so the screen that is open is ink, never the
 *  accent (§1). */
@Composable
private fun RowScope.BarItem(glyph: Glyph, label: String, active: Boolean, onClick: () -> Unit) {
    val ink = if (active) Ink.primary else Ink.label
    Column(
        Modifier.weight(1f).clickable(role = Role.Tab, onClick = onClick).semantics { selected = active }.padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(glyph, 18.dp, ink)
        Text(label.uppercase(), style = Type.label(9, 0.1).copy(color = ink), maxLines = 1)
    }
}

/** Everything the app holds, from the left edge over a dimmed screen. */
@Composable
fun Menu(open: Boolean, model: AppModel, onClose: () -> Unit) {
    BackHandler(enabled = open, onBack = onClose)
    AnimatedVisibility(open, enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
        Box(
            Modifier.fillMaxSize().background(Ink.scrim)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close menu", onClick = onClose),
        )
    }
    val slide = tween<IntOffset>(250, easing = FastOutSlowInEasing)
    AnimatedVisibility(open, enter = slideInHorizontally(slide) { -it }, exit = slideOutHorizontally(slide) { -it }) {
        Row {
            Column(
                Modifier.width(279.dp).fillMaxHeight().background(Ink.card)
                    // A tap on the menu's own ground is not a tap on the screen behind it.
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {})
                    .statusBarsPadding().navigationBarsPadding(),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 7.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("TEKIŌ", style = Type.wordmark, modifier = Modifier.weight(1f))
                    GlyphButton(Glyph.Close, "Close menu", onClose)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.edge))
                val go = { to: Tab -> model.go(to); onClose() }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                    for (t in listOf(Tab.Home, Tab.Adaptations)) MenuItem(t, model.tab, go)
                    GroupLabel("LOG")
                    // In the person's own order, without what they hid; all three until that is known.
                    val logs = model.rows?.sections?.filter { it.showInMenu }?.mapNotNull { it.tab } ?: sectionTabs
                    for (t in logs) MenuItem(t, model.tab, go)
                }
                GroupLabel("ACCOUNT")
                model.email?.let {
                    Text(it, style = Type.meta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp))
                }
                for (t in listOf(Tab.Profile, Tab.Settings)) MenuItem(t, model.tab, go)
                MenuItem(Glyph.SignOut, if (model.signingOut) "Signing out…" else "Sign out", active = false, enabled = !model.signingOut, onClick = model::signOut)
                Spacer(Modifier.height(16.dp))
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.chrome))
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(text, style = Type.label(9, 0.14), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp))
}

@Composable
private fun MenuItem(to: Tab, at: Tab, onGo: (Tab) -> Unit) = MenuItem(glyphs.getValue(to), to.title, to == at) { onGo(to) }

@Composable
private fun MenuItem(glyph: Glyph, label: String, active: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = if (active) Ink.primary else Ink.secondary
    Row(
        Modifier.fillMaxWidth().height(38.dp).clickable(enabled, role = Role.Button, onClick = onClick).semantics { selected = active },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 2 px is kept for true emphasis (§6): here, the screen that is open.
        Box(Modifier.width(2.dp).height(26.dp).background(if (active) Ink.primary else Ink.card))
        Icon(glyph, 18.dp, ink, Modifier.padding(start = 14.dp))
        Text(
            label, style = type(12, ink, if (active) FontWeight.Bold else FontWeight.Normal, line = XS),
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** One sentence about a write that failed, gone by itself. */
@Composable
fun Toast(text: String, onSeen: () -> Unit) {
    LaunchedEffect(text) {
        delay(4000)
        onSeen()
    }
    Text(
        text,
        style = type(12, Ink.card, line = XS),
        modifier = Modifier
            .padding(16.dp)
            .background(Ink.primary, RoundedCornerShape(3.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}
