package kz.halalcheck.ai

import kotlinx.serialization.Serializable

/** What a model is good at, in the words the app uses. Fastest first. */
enum class Strength { FASTEST, BALANCED, STRONGEST }

/** Rough price of one photo check. */
enum class Price { FREE_TIER, UNDER_A_CENT, FEW_CENTS }

/**
 * [effort] is the lowest amount of "thinking" the model accepts that still reads labels well. Null keeps the
 * model's own default. [strength] and [price] are null when nobody told us. [released] is in seconds, 0 if unknown.
 */
@Serializable
data class AiModel(
    val id: String, val label: String, val strength: Strength? = null, val price: Price? = null, val effort: String? = null, val released: Long = 0,
)

/**
 * Ways to search the web. [MODEL] is the chosen model with its provider's search. Google refuses that to keys without
 * billing, but has two models whose search is free: an [OLDER] one, only for accounts that used it before (500 searches
 * a day), and the [LIVE] one made for talking (20 a day). Both as of 18 December 2026, aistudio.google.com/docs/pricing
 * and /docs/rate-limits.
 */
enum class WebSearch { MODEL, OLDER, LIVE }

/**
 * The models the app starts with. Checked against each provider's docs on 18 December 2026. The first model of each
 * provider is the recommended one: reading a label is an easy job, so speed matters more than strength.
 *
 * With a key the app asks the provider which models it offers right now and shows that list instead (ModelList.kt).
 * The names in [Provider.models] and [Provider.others] still supply what those lists don't say: price and strength.
 *
 *  Model                   Input / output per 1M tokens   Source
 *  gemini-3.5-flash-lite   $0.30 / $2.50, free tier       aistudio.google.com/docs/models and /docs/pricing
 *  gemini-4-hydrogen       $1.50 / $7.50, free tier
 *  gemini-4-carbon         $4 / $20, no free tier
 *  gemini-helium           $1.50 / $7.50
 *  gemini-4-neon           $3 / $15
 *  claude-haiku-5-5        $0.10 / $0.50                  platform.claude.com/docs/en/about-claude/pricing
 *  claude-sonnet-5-5       $2 / $10
 *  claude-opus-5-5         $4 / $20
 *  gpt-6-luna              $0.10 / $0.50                  developers.openai.com/api/docs/models
 *  gpt-6.1-terra           $1 / $5
 *  gpt-6.2-sol             $2 / $10
 *  gpt-6.3-astra           $8 / $40
 *  grok-4.3                $1.25 / $2.50                  docs.grok.com/developers/models
 *  grok-4.7                $2 / $6
 */
enum class Provider(
    val label: String,
    val models: List<AiModel>,
    val baseUrl: String,
    val keyPage: String,
    val keyHint: String,
    /** The name of the provider's quick and cheap line. Its newest member is the one to recommend. Null: the cheapest model. */
    val quick: String?,
    /** More models with a known price. */
    val others: List<AiModel> = emptyList(),
    /** Tried in this order until the key is allowed to use one. */
    val searches: List<WebSearch> = listOf(WebSearch.MODEL),
    /**
     * Who takes over when the chosen model is overloaded or used up, in this order. The first two quick ones are
     * always asked at once, see AiClient.race. Only for a provider that has several
     * models in its free tier: nobody should pay for a model they didn't choose.
     */
    private val backups: List<AiModel> = emptyList(),
) {
    GEMINI(
        label = "Google Gemini",
        models = listOf(
            AiModel("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", Strength.FASTEST, Price.FREE_TIER, effort = null), // Already "minimal".
            AiModel("gemini-4-hydrogen", "Gemini 4 Hydrogen", Strength.BALANCED, Price.FREE_TIER, effort = "LOW"),
            AiModel("gemini-4-carbon", "Gemini 4 Carbon", Strength.STRONGEST, Price.FEW_CENTS, effort = "LOW"),
        ),
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        keyPage = "https://aistudio.google.com/api-keys",
        keyHint = "AIza…",
        quick = "flash-lite",
        others = listOf(
            AiModel("gemini-helium", "Gemini Helium", Strength.BALANCED, Price.FEW_CENTS, effort = "LOW"),
            AiModel("gemini-4-neon", "Gemini 4 Neon", Strength.STRONGEST, Price.FEW_CENTS, effort = "LOW"),
        ),
        searches = WebSearch.entries,
        // Each has its own load and its own free limit. 3.1 is served until 7 May 2027, aistudio.google.com/docs/deprecations.
        backups = listOf(
            AiModel("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", Strength.FASTEST, Price.FREE_TIER),
            AiModel("gemini-3.1-flash-lite", "Gemini 3.1 Flash-Lite", Strength.FASTEST, Price.FREE_TIER),
            AiModel("gemini-4-hydrogen", "Gemini 4 Hydrogen", Strength.BALANCED, Price.FREE_TIER, effort = "LOW"),
        ),
    ),
    CLAUDE(
        label = "Anthropic Claude",
        models = listOf(
            AiModel("claude-haiku-5-5", "Claude Haiku 5.5", Strength.FASTEST, Price.UNDER_A_CENT, effort = "low"),
            AiModel("claude-sonnet-5-5", "Claude Sonnet 5.5", Strength.BALANCED, Price.FEW_CENTS, effort = "low"),
            AiModel("claude-opus-5-5", "Claude Opus 5.5", Strength.STRONGEST, Price.FEW_CENTS, effort = "low"),
        ),
        baseUrl = "https://api.anthropic.com/v1",
        keyPage = "https://platform.claude.com/settings/keys",
        keyHint = "sk-ant-…",
        quick = "haiku",
    ),
    OPENAI(
        label = "OpenAI ChatGPT",
        models = listOf(
            AiModel("gpt-6-luna", "GPT-6 Luna", Strength.FASTEST, Price.UNDER_A_CENT, effort = "low"),
            AiModel("gpt-6.2-sol", "GPT-6.2 Sol", Strength.BALANCED, Price.FEW_CENTS, effort = "low"),
            AiModel("gpt-6.3-astra", "GPT-6.3 Astra", Strength.STRONGEST, Price.FEW_CENTS, effort = "low"),
        ),
        baseUrl = "https://api.openai.com/v1",
        keyPage = "https://platform.openai.com/api-keys",
        keyHint = "sk-…",
        quick = "luna",
        others = listOf(AiModel("gpt-6.1-terra", "GPT-6.1 Terra", Strength.BALANCED, Price.UNDER_A_CENT, effort = "low")),
    ),
    GROK(
        label = "xAI Grok",
        models = listOf(
            AiModel("grok-4.3", "Grok 4.3", Strength.FASTEST, Price.UNDER_A_CENT, effort = "low"),
            AiModel("grok-4.7", "Grok 4.7", Strength.STRONGEST, Price.FEW_CENTS, effort = "low"),
        ),
        baseUrl = "https://api.x.ai/v1",
        keyPage = "https://console.x.ai",
        keyHint = "xai-…",
        quick = null,
    );

    val recommendedModel get() = models.first()
    fun backupsFor(model: AiModel) = backups.filter { it.id != model.id }
    fun known(id: String) = (models + others).firstOrNull { it.id == id }

    companion object {
        /** See [WebSearch]. */
        val OLDER_SEARCH = AiModel("gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite")
        const val LIVE_SEARCH = "gemini-live-1"

        /** Free tier without a card, reads photos, and the model is built for speed. */
        val recommended = GEMINI
    }
}
