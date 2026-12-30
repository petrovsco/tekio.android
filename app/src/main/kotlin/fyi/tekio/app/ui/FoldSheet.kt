package fyi.tekio.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Days
import fyi.tekio.api.Entry
import fyi.tekio.api.dayAmongOthers
import fyi.tekio.api.logged
import fyi.tekio.api.oneDecimal
import fyi.tekio.app.AppModel
import fyi.tekio.client.models.DonationEntry
import fyi.tekio.client.models.FoldTile
import fyi.tekio.client.models.StartRows

// The two folded captures (WEIGHT / BLOOD). Blood is a readiness input, weight
// is a Home stat: neither is a destination (doctrine P3).

@Composable
fun FoldSheet(model: AppModel, kind: FoldTile.Kind) {
    val title = when (kind) {
        FoldTile.Kind.WEIGHT -> "LOG WEIGHT"
        FoldTile.Kind.BLOOD -> "LOG BLOOD"
    }
    BottomSheet(title, model::closeSheet) { close ->
        SheetHeader(close, Modifier.padding(bottom = 8.dp), eyebrow = title)
        WithRows(model) { rows ->
            when (kind) {
                FoldTile.Kind.WEIGHT -> Weight(model, rows, close)
                FoldTile.Kind.BLOOD -> Blood(model, rows, close)
            }
        }
    }
}

@Composable
private fun Weight(model: AppModel, rows: StartRows, close: () -> Unit) {
    val last = rows.bodyweight.firstOrNull()
    StepperCapture(
        initial = last?.weight ?: 80.0, unit = "kg", steps = listOf(-1.0, -0.1, 0.1, 1.0),
        logLabel = { "Log $it kg" }, busy = model.writing,
        onLog = { kg -> model.write({ it.add(Entry.Weight(Days.today(), kg)) }) { close() } },
    ) {
        Recent(rows.bodyweight.take(4).map { "${dayAmongOthers(it.date)} · ${oneDecimal(it.weight)}" to it.logged() }, model::edit)
        Text(
            last?.let { "prefilled from ${dayAmongOthers(it.date, midSentence = true)} (${oneDecimal(it.weight)} kg) — step to today, then log" }
                ?: "no entries yet — step to today, then log",
            style = type(9, Ink.label), modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun Blood(model: AppModel, rows: StartRows, close: () -> Unit) {
    Chip(
        if (model.writing) "Saving…" else "Full donation — today",
        { model.write({ it.add(Entry.Donation(Days.today(), DonationEntry.Type.FULL_BLOOD)) }) { close() } },
        solid = true, enabled = !model.writing,
    )
    Recent(rows.donations.take(3).map { "${dayAmongOthers(it.date)} · ${it.type.value}" to it.logged() }, model::edit)
    // What logging it does to the reads, in the API's words.
    model.home?.folds?.firstOrNull { it.kind == FoldTile.Kind.BLOOD }?.logNote?.let {
        Text(it, style = type(9, Ink.label).merge(pretty), modifier = Modifier.padding(top = 8.dp))
    }
}
