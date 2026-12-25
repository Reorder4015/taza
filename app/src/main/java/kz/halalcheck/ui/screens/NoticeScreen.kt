package kz.halalcheck.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kz.halalcheck.AppViewModel
import kz.halalcheck.R
import kz.halalcheck.ui.BigText
import kz.halalcheck.ui.ButtonWidth
import kz.halalcheck.ui.Card
import kz.halalcheck.ui.Edge
import kz.halalcheck.ui.IconDisc
import kz.halalcheck.ui.Icons
import kz.halalcheck.ui.Inset
import kz.halalcheck.ui.Margin
import kz.halalcheck.ui.PrimaryButton
import kz.halalcheck.ui.RowDivider
import kz.halalcheck.ui.SectionTitle
import kz.halalcheck.ui.centered
import kz.halalcheck.ui.palette

/** Shown once to people who set the app up before this notice existed. New users meet it during setup. */
@Composable
fun NoticeScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).centered().padding(top = 32.dp, bottom = 20.dp)) { Notice() }
        PrimaryButton(stringResource(R.string.notice_accept), vm::acceptNotice, Modifier.padding(horizontal = Margin).padding(top = 8.dp, bottom = 12.dp).centered(ButtonWidth))
    }
}

/** What the app can't promise, and who decides in the end. */
@Composable
fun Notice() {
    BigText(stringResource(R.string.notice_title), 40, 3, Modifier.padding(horizontal = Edge).fillMaxWidth().semantics { heading() })
    Spacer(Modifier.height(16.dp))
    Card(color = palette.mushbooh.container) {
        Text(stringResource(R.string.notice_intro), Modifier.padding(Inset), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = palette.mushbooh.content)
    }
    SectionTitle(stringResource(R.string.notice_aware))
    Card { NoticePoints() }
    Text(
        stringResource(R.string.notice_hadith), Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 16.dp),
        style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center,
    )
    Text(
        stringResource(R.string.notice_hadith_source), Modifier.fillMaxWidth().padding(top = 4.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
}

@Composable
fun NoticePoints() = Column {
    val points = listOf(
        Triple(Icons.Question, R.string.notice_wrong_title, R.string.notice_wrong_text),
        Triple(Icons.Search, R.string.notice_check_title, R.string.notice_check_text),
        Triple(Icons.Check, R.string.notice_yours_title, R.string.notice_yours_text),
    )
    points.forEachIndexed { i, (icon, title, text) ->
        if (i > 0) RowDivider()
        Row(Modifier.padding(horizontal = Inset, vertical = 14.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconDisc(icon, palette.mushbooh, 38.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(text), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
