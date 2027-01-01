package fyi.tekio.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import fyi.tekio.api.PlanKind
import fyi.tekio.app.AppModel
import fyi.tekio.app.BuildConfig
import fyi.tekio.app.Sheet
import fyi.tekio.app.Tab

/** Signed out, the one sign-in screen; signed in, the shell and its screens. */
@Composable
fun App(model: AppModel) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Ink.paper)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
    ) {
        val offer = model.offer
        when {
            offer != null -> OfferPasskey(model, offer)
            model.signedIn -> Shell(model)
            model.deleted -> AccountDeleted(model)
            else -> SignInScreen(model)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Shell(model: AppModel) {
    var menu by rememberSaveable { mutableStateOf(false) }
    val tab = model.tab
    // Back leaves a screen for Home, and Home for the phone.
    BackHandler(enabled = tab != Tab.Home) { model.go(Tab.Home) }

    val sheet = model.sheet
    val asks = tab == Tab.Weights && model.log.asks
    // The bar leaves while somebody types, so it does not ride up on the keyboard.
    val typing = WindowInsets.isImeVisible
    Column(Modifier.fillMaxSize().covered(menu || sheet != null || asks || model.editing.isNotEmpty() || model.asking != null).imePadding()) {
        Column(Modifier.weight(1f).statusBarsPadding()) {
            if (BuildConfig.STAGING) StagingBanner()
            // Home carries its own header, the wordmark; the shell's would double it.
            if (tab != Tab.Home) Header(tab, onMenu = { menu = true }, onProfile = { model.go(Tab.Profile) })
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
                    when (tab) {
                        Tab.Home -> HomeScreen(model)
                        Tab.Weights -> WeightsScreen(model)
                        Tab.Cardio -> CardioScreen(model)
                        Tab.Mobility -> MobilityScreen(model)
                        Tab.Adaptations -> AdaptationsScreen(model)
                        Tab.Account -> AccountScreen(model)
                        Tab.Profile -> ProfileScreen(model)
                        Tab.Settings -> SettingsScreen(model)
                    }
                }
            }
        }
        if (!typing) BottomBar(tab, model::go, onMore = { menu = true })
    }
    Menu(menu, model, onClose = { menu = false })
    Box(Modifier.covered(model.editing.isNotEmpty() || model.asking != null)) {
        key(sheet) {
            when (sheet) {
                null -> {}
                Sheet.Readiness -> ReadinessSheet(model)
                is Sheet.Muscle -> MuscleSheet(model, sheet)
                is Sheet.Quality -> QualitySheet(model, sheet)
                is Sheet.HowTo -> HowToSheet(model, sheet.quality)
                is Sheet.Muscles -> MusclesSheet(model, sheet.quality)
                is Sheet.Fold -> FoldSheet(model, sheet.kind)
                Sheet.Export -> ExportSheet(model)
                Sheet.Import -> ImportSheet(model)
                Sheet.Terms -> TermsSheet(model)
                is Sheet.HealthConsent -> HealthConsentSheet(sheet.form, model::closeSheet)
                is Sheet.ChangeEmail -> ChangeEmailSheet(model, sheet.form)
                is Sheet.AddPasskey -> AddPasskeySheet(model, sheet.form)
                is Sheet.RenamePasskey -> RenamePasskeySheet(model, sheet.form, sheet.passkey)
                is Sheet.RemovePasskey -> RemovePasskeySheet(model, sheet.form, sheet.passkey)
                is Sheet.DeleteAccount -> DeleteAccountSheet(model, sheet.form)
                Sheet.Week -> WeekSheet(model, tab.adds)
                is Sheet.Lift -> PlanSheet(model, sheet)
                is Sheet.Session -> SessionPlanSheet(model, sheet)
            }
        }
    }
    if (tab == Tab.Weights) LogQuestions(model)
    Box(Modifier.covered(model.asking != null)) {
        model.editing.let { if (it.isNotEmpty()) key(it) { EditSheet(model, it) } }
    }
    model.asking?.let { HealthConsentSheet(it, onClose = { model.answered(false) }) }
    // Over every sheet: a refused write is usually said from inside one.
    model.toast?.let {
        Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) { Toast(it, model::toastSeen) }
    }
}

/** What each tab can add to a day of the week, in its own sheet. */
private val Tab.adds: List<Pair<String, (String) -> Sheet>> get() = when (this) {
    Tab.Weights -> listOf("Lift" to { Sheet.Lift(day = it) })
    Tab.Cardio -> sessions(PlanKind.Cardio, PlanKind.Sport)
    Tab.Mobility -> sessions(PlanKind.Mobility)
    else -> emptyList()
}

private fun sessions(vararg kinds: PlanKind) = kinds.map { kind -> kind.label to { day: String -> Sheet.Session(kind, day = day) } }

/** Under something that is open: a screen reader stays with what is on top. */
private fun Modifier.covered(by: Boolean): Modifier = if (by) clearAndSetSemantics { } else this

/** Said out loud when this build is not the one people install (0037): staging
 *  shares its database with production, so what is logged here is real. */
@Composable
private fun StagingBanner() {
    Box(Modifier.fillMaxWidth().height(24.dp).background(Ink.primary), contentAlignment = Alignment.Center) {
        Text("STAGING · WRITES TO THE LIVE DATABASE", style = Type.label(10, 0.14).copy(color = Ink.paper), maxLines = 1)
    }
}
