package kz.halalcheck.ui.screens

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kz.halalcheck.AppViewModel
import kz.halalcheck.Links
import kz.halalcheck.R
import kz.halalcheck.Screen
import kz.halalcheck.data.Language
import kz.halalcheck.data.Madhab
import kz.halalcheck.ui.BigText
import kz.halalcheck.ui.Card
import kz.halalcheck.ui.Edge
import kz.halalcheck.ui.Icons
import kz.halalcheck.ui.Inset
import kz.halalcheck.ui.OptionRow
import kz.halalcheck.ui.Page
import kz.halalcheck.ui.Palette
import kz.halalcheck.ui.RowDivider
import kz.halalcheck.ui.expandedSheetState
import kz.halalcheck.ui.label
import kz.halalcheck.ui.palette
import kz.halalcheck.ui.where

private enum class Picker { LANGUAGE, MADHAB }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    var picker by remember { mutableStateOf<Picker?>(null) }
    Page(stringResource(R.string.settings), vm::back) {
        Card(Modifier.padding(top = 8.dp)) {
            SettingRow(Icons.Globe, stringResource(R.string.language), vm.language.label) { picker = Picker.LANGUAGE }
            RowDivider(TextStart)
            SettingRow(Icons.Book, stringResource(R.string.madhab), stringResource(vm.madhab.label)) { picker = Picker.MADHAB }
            RowDivider(TextStart)
            val reader = vm.aiProvider
            SettingRow(Icons.Camera, stringResource(R.string.scan_photo), if (reader == null) stringResource(R.string.ai_off) else "${reader.label} · ${vm.models.getValue(reader).label}") { vm.open(Screen.Ai) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Card(Modifier.padding(top = 10.dp)) {
            Row(
                Modifier.fillMaxWidth().toggleable(vm.wallpaperColors, role = Role.Switch, onValueChange = vm::useWallpaperColors).heightIn(min = 68.dp).padding(horizontal = Inset, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowIcon(Icons.Palette)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(stringResource(R.string.widget), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.widget_colors), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(vm.wallpaperColors, onCheckedChange = null)
            }
        }
        Card(Modifier.padding(top = 10.dp)) {
            if (Links.SUPPORT.isNotEmpty()) {
                val links = LocalUriHandler.current
                SettingRow(Icons.Cup, stringResource(R.string.support_title), stringResource(R.string.support_text)) { links.openSafely(Links.SUPPORT) }
                RowDivider(TextStart)
            }
            SettingRow(Icons.Info, stringResource(R.string.about), stringResource(R.string.app_name)) { vm.open(Screen.About) }
        }
    }
    picker?.let { open ->
        ModalBottomSheet({ picker = null }, sheetState = expandedSheetState(), containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
                when (open) {
                    Picker.LANGUAGE -> Language.entries.forEach { OptionRow(it.label, vm.language == it, { picker = null; vm.choose(it) }, last = it == Language.entries.last()) }
                    Picker.MADHAB -> {
                        Text(stringResource(R.string.setup_madhab_text), Modifier.padding(horizontal = Inset, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Madhab.entries.forEach { OptionRow(stringResource(it.label), vm.madhab == it, { picker = null; vm.choose(it) }, stringResource(it.where), it == Madhab.entries.last()) }
                    }
                }
            }
        }
    }
}

/** Where the text of a row with an icon starts, and so the line under it. */
private val TextStart = Inset + 54.dp

@Composable
private fun RowIcon(icon: ImageVector) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, Modifier.size(22.dp))
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 68.dp).padding(horizontal = Inset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Forward, contentDescription = null, Modifier.size(20.dp))
    }
}

@Composable
fun AboutScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Page(stringResource(R.string.about), vm::back, Alignment.CenterHorizontally) {
        Spacer(Modifier.height(8.dp))
        AppMark()
        BigText(stringResource(R.string.app_name), 32, 2, Modifier.padding(top = 14.dp, bottom = 4.dp, start = Edge, end = Edge), MaterialTheme.typography.headlineLarge, align = TextAlign.Center)
        Text(stringResource(R.string.app_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.version, version), Modifier.padding(top = 2.dp, bottom = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(color = palette.mushbooh.container) {
            Text(stringResource(R.string.about_disclaimer), Modifier.padding(Inset), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = palette.mushbooh.content)
        }
        Card(Modifier.padding(top = 10.dp)) { NoticePoints() }
        Card(Modifier.padding(top = 10.dp)) {
            LinkRow(stringResource(R.string.about_source)) { links.openSafely("https://special.worldofislam.info/Food/numbers.html") }
            RowDivider()
            LinkRow(stringResource(R.string.about_products)) { links.openSafely("https://world.openfoodfacts.org") }
            for ((text, link) in listOf(R.string.source_code to Links.SOURCE, R.string.privacy_policy to Links.PRIVACY)) if (link.isNotEmpty()) {
                RowDivider()
                LinkRow(stringResource(text)) { links.openSafely(link) }
            }
        }
        Text(stringResource(R.string.about_privacy), Modifier.padding(horizontal = Edge, vertical = 16.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The launcher icon. Adaptive icons carry a margin for masking, hence the zoom. */
@Composable
private fun AppMark() {
    Box(Modifier.size(88.dp).clip(MaterialTheme.shapes.large)) {
        for (layer in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
            Image(painterResource(layer), contentDescription = null, Modifier.fillMaxSize().scale(1.5f))
        }
    }
}

@Composable
private fun LinkRow(text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = Inset, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Icon(Icons.Link, contentDescription = null, Modifier.size(20.dp))
    }
}
