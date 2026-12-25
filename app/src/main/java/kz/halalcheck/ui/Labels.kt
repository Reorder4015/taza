package kz.halalcheck.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import kz.halalcheck.R
import kz.halalcheck.ai.Price
import kz.halalcheck.ai.Provider
import kz.halalcheck.ai.Strength
import kz.halalcheck.data.Category
import kz.halalcheck.data.Item
import kz.halalcheck.data.Madhab
import kz.halalcheck.data.Status
import kz.halalcheck.data.Verdict

@get:StringRes
val Status.label get() = when (this) {
    Status.HALAL -> R.string.status_halal
    Status.MUSHBOOH -> R.string.status_mushbooh
    Status.LIKELY_HARAM -> R.string.status_likely_haram
    Status.HARAM -> R.string.status_haram
}

@get:StringRes
val Status.explanation get() = when (this) {
    Status.HALAL -> R.string.status_halal_text
    Status.MUSHBOOH -> R.string.status_mushbooh_text
    Status.LIKELY_HARAM -> R.string.status_likely_haram_text
    Status.HARAM -> R.string.status_haram_text
}

val Status.icon get() = when (this) {
    Status.HALAL -> Icons.Check
    Status.MUSHBOOH -> Icons.Question
    Status.LIKELY_HARAM -> Icons.Alert
    Status.HARAM -> Icons.Cross
}

/** How a status is drawn and what it is called. */
@Immutable
class Look(val tint: Tint, val icon: ImageVector, @get:StringRes val label: Int, @get:StringRes val explanation: Int)

@Composable
fun Status.look() = Look(palette.of(this), icon, label, explanation)

/** What only AI calls halal has a name and a colour of its own. */
@Composable
fun Item.look() = if (byAi) Look(palette.ai, Icons.Sparkle, R.string.status_ai_halal, R.string.status_ai_halal_text) else status.look()

@get:StringRes
val Madhab.label get() = when (this) {
    Madhab.HANAFI -> R.string.madhab_hanafi
    Madhab.SHAFII -> R.string.madhab_shafii
    Madhab.MALIKI -> R.string.madhab_maliki
    Madhab.HANBALI -> R.string.madhab_hanbali
}

@get:StringRes
val Madhab.where get() = when (this) {
    Madhab.HANAFI -> R.string.madhab_hanafi_where
    Madhab.SHAFII -> R.string.madhab_shafii_where
    Madhab.MALIKI -> R.string.madhab_maliki_where
    Madhab.HANBALI -> R.string.madhab_hanbali_where
}

@get:StringRes
val Category.label get() = when (this) {
    Category.COLOR -> R.string.category_color
    Category.PRESERVATIVE -> R.string.category_preservative
    Category.ACIDITY -> R.string.category_acidity
    Category.ANTIOXIDANT -> R.string.category_antioxidant
    Category.THICKENER -> R.string.category_thickener
    Category.EMULSIFIER -> R.string.category_emulsifier
    Category.SWEETENER -> R.string.category_sweetener
    Category.MINERAL -> R.string.category_mineral
    Category.ANTICAKING -> R.string.category_anticaking
    Category.FLAVOUR -> R.string.category_flavour
    Category.GLAZING -> R.string.category_glazing
    Category.FLOUR -> R.string.category_flour
    Category.ANIMAL -> R.string.category_animal
    Category.SEAFOOD -> R.string.category_seafood
    Category.ALCOHOL -> R.string.category_alcohol
    Category.DAIRY -> R.string.category_dairy
    Category.ENZYME -> R.string.category_enzyme
    Category.OTHER -> R.string.category_other
}

@get:StringRes
val Verdict.label get() = when (this) {
    Verdict.CERTIFIED -> R.string.verdict_certified
    Verdict.LOOKS_HALAL -> R.string.verdict_looks_halal
    Verdict.AI_HALAL -> R.string.status_ai_halal
    Verdict.DOUBTFUL -> R.string.verdict_doubtful
    Verdict.LIKELY_HARAM -> R.string.verdict_likely_haram
    Verdict.HARAM -> R.string.verdict_haram
    Verdict.UNKNOWN -> R.string.verdict_unknown
}

/** The verdict in a word or two, for the largest letters in the app. [label] says it in a sentence. */
@get:StringRes
val Verdict.word get() = when (this) {
    Verdict.CERTIFIED -> R.string.status_halal
    Verdict.LOOKS_HALAL -> R.string.word_looks_halal
    Verdict.AI_HALAL -> R.string.status_ai_halal
    Verdict.DOUBTFUL -> R.string.status_mushbooh
    Verdict.LIKELY_HARAM -> R.string.status_likely_haram
    Verdict.HARAM -> R.string.status_haram
    Verdict.UNKNOWN -> R.string.word_unknown
}

@Composable
fun Verdict.tint() = when (this) {
    Verdict.CERTIFIED, Verdict.LOOKS_HALAL -> palette.halal
    Verdict.AI_HALAL -> palette.ai
    Verdict.DOUBTFUL -> palette.mushbooh
    Verdict.LIKELY_HARAM -> palette.likelyHaram
    Verdict.HARAM -> palette.haram
    Verdict.UNKNOWN -> palette.neutral
}

@get:StringRes
val Provider.steps get() = when (this) {
    Provider.GEMINI -> R.string.steps_gemini
    Provider.CLAUDE -> R.string.steps_claude
    Provider.OPENAI -> R.string.steps_openai
    Provider.GROK -> R.string.steps_grok
}

@get:StringRes
val Strength.label get() = when (this) {
    Strength.FASTEST -> R.string.strength_fastest
    Strength.BALANCED -> R.string.strength_balanced
    Strength.STRONGEST -> R.string.strength_strongest
}

@get:StringRes
val Price.label get() = when (this) {
    Price.FREE_TIER -> R.string.price_free
    Price.UNDER_A_CENT -> R.string.price_low
    Price.FEW_CENTS -> R.string.price_high
}
