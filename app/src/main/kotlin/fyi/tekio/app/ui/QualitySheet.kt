package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.Sheet
import fyi.tekio.client.models.QualitySessionRow

/** What a tap on a VO₂MAX, ANAEROBIC or ENDURANCE tile opens: the sessions in
 *  the coverage window that credited it, as the API prints them. */
@Composable
fun QualitySheet(model: AppModel, sheet: Sheet.Quality) {
    val ask = Ask.Quality(sheet.quality)
    val (view, failed) = model.shown(ask)
    BottomSheet(sheet.name, model::closeSheet) { close ->
        SheetHeader(close, Modifier.padding(bottom = 8.dp), eyebrow = view?.eyebrow ?: sheet.name, title = view?.title, sub = view?.sub)
        if (failed) ReadFailed("These sessions", { model.read(ask) }, Modifier.padding(top = 4.dp, bottom = 12.dp))
        if (view == null) return@BottomSheet
        if (view.rows.isNotEmpty()) {
            Hairline()
            view.rows.forEach { SessionRow(model, it) }
        }
        view.last?.let {
            Text(it.label, style = Type.label(9, 0.1), modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            Hairline()
            SessionRow(model, it.row)
        }
        Text(
            "Cardio and sport sessions, classified the way the tile counts them. Tap one to correct it.",
            style = type(9, Ink.label).merge(pretty), modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun SessionRow(model: AppModel, r: QualitySessionRow) {
    // What it corrects is the log's own row, once that is here.
    val entry = model.logged(r.kind == QualitySessionRow.Kind.SPORT, r.id)
    Row(Modifier.fillMaxWidth().clickable(entry != null, role = Role.Button) { entry?.let(model::edit) }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).alignByBaseline()) {
            Text(r.name, style = type(12, weight = FontWeight.SemiBold, line = XS), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildAnnotatedString {
                    append(r.facts)
                    r.also?.let { withStyle(SpanStyle(color = Ink.label)) { append(" · also $it") } }
                },
                style = type(9, Ink.secondary), modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(r.day, style = type(10, Ink.secondary), modifier = Modifier.alignByBaseline())
    }
    Hairline()
}

/** The line between rows, and above the first. */
@Composable
internal fun Hairline(modifier: Modifier = Modifier, ink: Color = Ink.edge) {
    Box(modifier.fillMaxWidth().height(1.dp).background(ink))
}
