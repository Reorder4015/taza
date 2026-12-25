package kz.halalcheck.ui.screens

import android.content.ActivityNotFoundException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.drop
import kz.halalcheck.AppViewModel
import kz.halalcheck.KeyTest
import kz.halalcheck.R
import kz.halalcheck.ai.Price
import kz.halalcheck.ai.Provider
import kz.halalcheck.ui.Card
import kz.halalcheck.ui.DropDown
import kz.halalcheck.ui.Edge
import kz.halalcheck.ui.IconDisc
import kz.halalcheck.ui.Icons
import kz.halalcheck.ui.Inset
import kz.halalcheck.ui.Margin
import kz.halalcheck.ui.Page
import kz.halalcheck.ui.PrimaryButton
import kz.halalcheck.ui.SecondaryButton
import kz.halalcheck.ui.SectionTitle
import kz.halalcheck.ui.Tint
import kz.halalcheck.ui.centered
import kz.halalcheck.ui.label
import kz.halalcheck.ui.palette
import kz.halalcheck.ui.steps

@Composable
fun AiScreen(vm: AppViewModel) {
    Page(stringResource(R.string.scan_photo), vm::back) {
        Text(stringResource(R.string.ai_provider_text), Modifier.padding(start = Edge, end = Edge, bottom = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        AiSetup(vm)
    }
}

/** Pick a provider, paste a key, test it. Shared by onboarding and Settings. */
@Composable
fun AiSetup(vm: AppViewModel) {
    val provider = vm.provider
    val hasKey = provider in vm.providersWithKey
    DropDown(
        stringResource(R.string.ai_service), Provider.entries, provider, Provider.recommended, { it.label },
        { if (it in vm.providersWithKey) stringResource(R.string.key_saved) else null },
    ) { vm.choose(it); vm.resetKeyTest() }
    Spacer(Modifier.height(10.dp))
    val model = vm.models.getValue(provider)
    val offer = vm.offers.getValue(provider)
    LaunchedEffect(provider, hasKey) { vm.refreshModels(provider, hours = 1) }
    DropDown(
        stringResource(R.string.ai_model), offer.models, model, offer.models.first(), { it.label },
        { listOfNotNull(it.strength?.label, it.price?.label).map { text -> stringResource(text) }.joinToString("\n").ifEmpty { null } },
    ) { vm.choose(it); vm.resetKeyTest() }
    val notes = listOfNotNull(
        if (offer.loadedAt == 0L) stringResource(R.string.models_no_key)
        else stringResource(R.string.models_live, provider.label, DateFormat.getDateInstance(DateFormat.LONG, Locale.forLanguageTag(vm.language.tag)).format(Date(offer.loadedAt)).removeSuffix(".")),
        if (model.price == Price.FREE_TIER) stringResource(R.string.cost_free) else null,
        stringResource(if (provider == Provider.GEMINI) R.string.web_cost_gemini else R.string.web_cost),
    )
    Text(
        notes.joinToString("\n\n"), Modifier.padding(start = Edge, end = Edge, top = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))

    // Kept only in memory: never in saved state, so a typed key isn't written to disk in plain text.
    val typed = remember(provider) { TextFieldState() }
    LaunchedEffect(typed) { snapshotFlow { typed.text.toString() }.drop(1).collect { if (it.isNotEmpty()) vm.resetKeyTest() } }
    val keyboard = LocalSoftwareKeyboardController.current
    val test = { keyboard?.hide(); vm.testKey(provider, typed.text.toString()) }
    val running = vm.keyTest == KeyTest.Running
    // With a key saved, an empty box would look as if there was none. It only opens to put another key in.
    var replacing by remember(provider, hasKey) { mutableStateOf(false) }
    LaunchedEffect(vm.keyTest) {
        if (vm.keyTest == KeyTest.Passed) {
            typed.clearText()
            replacing = false
        }
    }
    if (hasKey && !replacing) SavedKey(provider.label, remember(provider, vm.keyTest) { vm.keyEnding(provider) })
    else OutlinedSecureTextField(
        typed,
        Modifier.fillMaxWidth().padding(horizontal = Margin),
        label = { Text(stringResource(R.string.paste_key)) },
        placeholder = { Text(provider.keyHint) },
        enabled = !running,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        onKeyboardAction = { test() },
        shape = MaterialTheme.shapes.large,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            disabledContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
    Row(Modifier.padding(start = Margin, end = Margin, top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton(stringResource(R.string.test_key), test, enabled = !running && (typed.text.isNotBlank() || hasKey && !replacing))
        if (running) CircularProgressIndicator(Modifier.padding(start = 8.dp).size(24.dp), strokeWidth = 2.5.dp)
        if (hasKey && !running) {
            TextButton({ typed.clearText(); vm.resetKeyTest(); replacing = !replacing }) { Text(stringResource(if (replacing) R.string.cancel else R.string.replace_key)) }
            if (!replacing) TextButton({ typed.clearText(); vm.removeKey(provider) }) { Text(stringResource(R.string.remove_key)) }
        }
    }
    when (val result = vm.keyTest) {
        KeyTest.Passed -> TestResult(Icons.Check, palette.halal, stringResource(R.string.key_works))
        is KeyTest.Failed -> {
            val message = result.error.message(provider)
            TestResult(Icons.Cross, palette.haram, stringResource(message.title) + ". " + message.text(result.detail))
        }
        else -> Unit
    }
    Text(stringResource(R.string.key_privacy), Modifier.padding(horizontal = Edge, vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    SectionTitle(stringResource(R.string.how_to_get_key))
    Card {
        Column(Modifier.padding(Inset), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            stringResource(provider.steps).lines().forEachIndexed { i, step ->
                Row {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text(step, Modifier.padding(start = 12.dp, top = 3.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    val links = LocalUriHandler.current
    SecondaryButton(stringResource(R.string.open_key_page), { links.openSafely(provider.keyPage) }, Modifier.padding(horizontal = Margin).padding(top = 10.dp).centered(), Icons.Link)
}

/** Stands where the key would be typed, so that a saved key is plain to see. Only its last characters are shown. */
@Composable
private fun SavedKey(service: String, ending: String) {
    Row(
        Modifier.padding(horizontal = Margin).fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface).padding(horizontal = Inset, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconDisc(Icons.Check, palette.halal, 40.dp)
        Column(Modifier.padding(start = 14.dp)) {
            Text(stringResource(R.string.key_saved_for, service), style = MaterialTheme.typography.titleMedium)
            Text("\u2022".repeat(10) + " " + ending, Modifier.clearAndSetSemantics { contentDescription = ending }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

fun androidx.compose.ui.platform.UriHandler.openSafely(url: String) {
    try {
        openUri(url)
    } catch (_: IllegalArgumentException) { // No browser installed.
    } catch (_: ActivityNotFoundException) {
    }
}

@Composable
private fun TestResult(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Tint, text: String) {
    Row(
        Modifier.padding(start = Margin, end = Margin, top = 12.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium).background(tint.container).heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(22.dp), tint = tint.content)
        Text(text, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = tint.content)
    }
}
