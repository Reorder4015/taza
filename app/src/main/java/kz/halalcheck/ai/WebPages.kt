package kz.halalcheck.ai

import java.net.URI
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kz.halalcheck.data.WebPage

/**
 * The web pages behind an answer, gathered from what the provider itself reports while the reply streams in. Links
 * the model writes into its text are never used, because models make up addresses.
 */
class WebPages {
    private val cited = LinkedHashMap<String, WebPage>()
    private val seen = LinkedHashMap<String, WebPage>()

    /** Google's terms ask for its search suggestions to be shown along with the answer. This is their HTML. */
    var suggestions: String? = null
        private set

    /** Pages the answer quotes come first. If none is quoted, the pages that were searched have to do. */
    fun best(): List<WebPage> = cited.values.ifEmpty { seen.values }.take(4)

    fun collect(event: JsonElement) {
        when (event) {
            is JsonObject -> {
                when {
                    // Claude: quoted passages, and the results of each search.
                    event.text("type") == "web_search_result_location" -> add(cited, event.text("url"), event.text("title"))
                    event.text("type") == "web_search_result" -> add(seen, event.text("url"), event.text("title"))
                    // OpenAI and xAI: quoted passages, and the pages a search opened.
                    event.text("type") == "url_citation" -> add(cited, event.text("url"), event.text("title"))
                    event.text("type") == "url" -> add(seen, event.text("url"), "")
                }
                // Gemini.
                (event["web"] as? JsonObject)?.let { add(cited, it.text("uri"), it.text("title")) }
                event.text("renderedContent")?.let { suggestions = it }
                (event["citations"] as? JsonArray)?.forEach { if (it is JsonPrimitive) add(seen, it.contentOrNull, "") }
                event.values.forEach(::collect)
            }
            is JsonArray -> event.forEach(::collect)
            else -> Unit
        }
    }

    private fun add(into: MutableMap<String, WebPage>, url: String?, title: String?) {
        if (url == null || !url.startsWith("https://") && !url.startsWith("http://")) return
        // xAI numbers its quotes instead of naming the page.
        val name = title?.trim()?.takeIf { it.isNotEmpty() && !it.all(Char::isDigit) }
            ?: runCatching { URI(url).host.removePrefix("www.") }.getOrNull() ?: return
        into.getOrPut(url) { WebPage(name, url) }
    }

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
}
