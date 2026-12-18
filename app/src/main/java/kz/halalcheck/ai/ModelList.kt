package kz.halalcheck.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/**
 * Turns a provider's own list of models into the ones worth offering here: they read photos, answer in text, and are
 * not special editions. No provider says which model is best at a job, so [recommended] goes by a rule instead: the
 * newest finished model of the quick, cheap line. That is enough for reading a label, and it keeps the wait short.
 */
object ModelList {
    private const val MOST = 12

    /** Where the list is. Both page sizes are the largest allowed, so there is never a second page to fetch. */
    fun path(provider: Provider) = when (provider) {
        Provider.GEMINI -> "/models?pageSize=1000"
        Provider.CLAUDE -> "/models?limit=1000"
        Provider.OPENAI -> "/models"
        Provider.GROK -> "/language-models"
    }

    fun parse(provider: Provider, body: String): List<AiModel> {
        val json = Json.parseToJsonElement(body).jsonObject
        val rows = ((json["models"] ?: json["data"]) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val models = rows.mapNotNull {
            when (provider) {
                Provider.GEMINI -> gemini(it)
                Provider.CLAUDE -> claude(it)
                Provider.OPENAI -> openAi(it)
                Provider.GROK -> grok(it)
            }
        }.distinctBy { it.id }.map { model ->
            // What was looked up by hand beats what a name suggests.
            provider.known(model.id)?.copy(released = model.released) ?: model
        }
        val newestFirst = models.sortedWith(compareByDescending<AiModel> { it.released }.thenByDescending { version(it.id) }.thenBy { it.strength })
        val best = recommended(provider, newestFirst) ?: return emptyList()
        return (listOf(best) + (newestFirst - best)).take(MOST)
    }

    /** Null only for an empty list. */
    fun recommended(provider: Provider, models: List<AiModel>): AiModel? {
        val finished = models.filterNot { "preview" in it.id || "exp" in it.id.split('-') }.ifEmpty { models }
        val quick = provider.quick?.let { line -> finished.filter { line in it.id }.maxByOrNull { version(it.id) } }
        return quick ?: finished.firstOrNull { it.id == provider.recommendedModel.id }
            ?: finished.firstOrNull { it.strength == Strength.FASTEST } ?: finished.firstOrNull { it.price == Price.UNDER_A_CENT } ?: finished.firstOrNull()
    }

    private val geminiSpecial = setOf(
        "tts", "audio", "live", "image", "embedding", "robotics", "computer", "research", "transcribe", "translate", "customtools", "omni", "decision", "latest", "exp", "video", "music",
    )

    private fun gemini(row: JsonObject): AiModel? {
        val id = row.text("name").removePrefix("models/")
        val words = id.split('-')
        if (!id.startsWith("gemini-") || "generateContent" !in (row["supportedGenerationMethods"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull }) return null
        // "gemini-3.6-flash-001" is gemini-3.6-flash once more.
        if (words.any { it in geminiSpecial } || words.last().matches(Regex("\\d{3}"))) return null
        val number = version(id)
        // Models before Gemini 3 take no thinking level, and the quick line hardly thinks by itself.
        val effort = "LOW".takeIf { row.flag("thinking") && number >= 300 && "lite" !in words }
        return AiModel(id, row.text("displayName").ifBlank { title(id) }, strength(words), null, effort)
    }

    private fun claude(row: JsonObject): AiModel? {
        val id = row.text("id")
        val can = row["capabilities"] as? JsonObject
        if (!id.startsWith("claude-") || row.text("lifecycle").let { it.isNotEmpty() && it != "active" } || can.supports("image_input") == false) return null
        val low = can?.get("effort") as? JsonObject
        val effort = "low".takeIf { low.supports("low") == true }
        return AiModel(id, row.text("display_name").ifBlank { title(id) }, strength(id.split('-')), null, effort, seconds(row.text("created_at")))
    }

    private val openAiName = Regex("gpt-([5-9]|\\d{2,})(\\.\\d+)?(-[a-z]+)?")
    private val openAiSpecial = setOf("pro", "cyber", "codex", "image", "audio", "realtime", "live", "transcribe", "tts", "search", "chat", "instruct", "turbo", "oss")

    private fun openAi(row: JsonObject): AiModel? {
        val id = row.text("id")
        if (!openAiName.matches(id) || id.substringAfterLast('-') in openAiSpecial || row.text("shutdown_date").isNotEmpty()) return null
        return AiModel(id, title(id), strength(id.split('-')), null, "low", row.number("created"))
    }

    private fun grok(row: JsonObject): AiModel? {
        val id = row.text("id")
        fun lists(key: String, value: String) = (row[key] as? JsonArray).orEmpty().any { (it as? JsonPrimitive)?.contentOrNull == value }
        if (!lists("input_modalities", "image") || !lists("output_modalities", "text") || "multi-agent" in id) return null
        val efforts = ((row["capabilities"] as? JsonObject)?.get("reasoning_effort") as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull }
        // Prices are in US cents per 100 million tokens. A photo check is about 5,000 tokens in and 800 out.
        val dollars = (row.price("prompt_text_token_price") * 5_000 + row.price("completion_text_token_price") * 800) / 10_000 / 1_000_000
        val price = if (dollars <= 0) null else if (dollars < 0.01) Price.UNDER_A_CENT else Price.FEW_CENTS
        return AiModel(id, title(id), null, price, "low".takeIf { it in efforts }, row.number("created"))
    }

    private val quickWords = setOf("lite", "haiku", "luna", "mini", "nano", "fast")
    private val middleWords = setOf("flash", "hydrogen", "helium", "sonnet", "sol", "terra")
    private val strongWords = setOf("carbon", "neon", "pro", "opus", "fable", "mythos", "astra")

    private fun strength(words: List<String>) = when {
        words.any { it in quickWords } -> Strength.FASTEST
        words.any { it in strongWords } -> Strength.STRONGEST
        words.any { it in middleWords } -> Strength.BALANCED
        else -> null
    }

    private val date = Regex("-(\\d{8}|\\d{4}-\\d{2}-\\d{2}|\\d{2}-\\d{4})$")
    private val number = Regex("(\\d+)(?:[.-](\\d{1,2})(?!\\d))?")

    /** 3.5 is 305 and 4 is 400, so versions can be compared. A name without a number, such as gemini-helium, counts as new. */
    internal fun version(id: String): Int {
        val match = number.find(date.replace(id, "")) ?: return Int.MAX_VALUE
        return match.groupValues[1].take(4).toInt() * 100 + (match.groupValues[2].toIntOrNull() ?: 0)
    }

    /** "gpt-6.2-sol" is written "GPT-6.2 Sol", "grok-4.7" is "Grok 4.7". */
    internal fun title(id: String): String {
        val words = id.split('-').map { word -> word.replaceFirstChar(Char::uppercase) }
        return if (words.first() == "Gpt") ("GPT-" + words.drop(1).joinToString(" ")) else words.joinToString(" ")
    }

    private fun seconds(time: String) = runCatching { java.time.Instant.parse(time).epochSecond }.getOrDefault(0)

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.number(key: String) = (get(key) as? JsonPrimitive)?.longOrNull ?: 0
    private fun JsonObject.price(key: String) = (get(key) as? JsonPrimitive)?.doubleOrNull ?: 0.0
    private fun JsonObject.flag(key: String) = (get(key) as? JsonPrimitive)?.booleanOrNull == true
    private fun JsonObject?.supports(key: String) = ((this?.get(key) as? JsonObject)?.get("supported") as? JsonPrimitive)?.booleanOrNull
}
