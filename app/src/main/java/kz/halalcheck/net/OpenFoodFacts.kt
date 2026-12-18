package kz.halalcheck.net

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kz.halalcheck.data.Analyzer
import kz.halalcheck.data.Language
import kz.halalcheck.data.Vegetarian
import kz.halalcheck.data.editDistance
import kz.halalcheck.data.normalize
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class Product(
    val barcode: String,
    val name: String,
    val brand: String,
    val imageUrl: String?,
    val ingredients: String,
    val codes: List<String>,
    val halalLabel: Boolean,
    val vegetarian: Vegetarian? = null,
) {
    val hasIngredients get() = ingredients.isNotBlank() || codes.isNotEmpty()
}

/** Free product database. No key, but it asks apps to identify themselves. */
class OpenFoodFacts(
    private val http: OkHttpClient,
    private val base: String = "https://world.openfoodfacts.org",
    private val searchBase: String = "https://search.openfoodfacts.org",
) {

    /** Null when the product isn't in the database. Throws [IOException] when it can't be reached. */
    suspend fun find(barcode: String, language: Language): Product? = withContext(Dispatchers.IO) {
        val url = "$base/api/v3/product/".toHttpUrl().newBuilder()
            .addPathSegment(barcode)
            .addQueryParameter("fields", fields(language))
            .build()
        val (code, body) = fetch(url)
        if (code == 404) return@withContext null
        if (code !in 200..299) throw IOException("HTTP $code")
        parse(barcode, body, language)
    }

    /**
     * Finds a product by the name and brand read off its package, for a photo without a barcode. Only a record that
     * names every word of it counts, so a guess never stands in for the product. Null when nothing fits.
     */
    suspend fun search(name: String, brand: String, language: Language): Product? = withContext(Dispatchers.IO) {
        val query = listOf(brand, name).filter(String::isNotBlank).joinToString(" ")
        if (normalize(name).isBlank()) return@withContext null
        try {
            val url = "$base/cgi/search.pl".toHttpUrl().newBuilder()
                .addQueryParameter("search_terms", query)
                .addQueryParameter("search_simple", "1")
                .addQueryParameter("action", "process")
                .addQueryParameter("json", "1")
                .addQueryParameter("page_size", "12")
                .addQueryParameter("fields", "code," + fields(language))
                .build()
            val found = get(url).let { body ->
                val list = Json.parseToJsonElement(body).jsonObject["products"]?.jsonArray.orEmpty()
                list.mapNotNull { (it as? JsonObject)?.let { item -> product(item.text("code"), item, language) } }
            }
            best(name, brand, found.filter { it.hasIngredients || it.halalLabel || it.vegetarian != null }) { "${it.name} ${it.brand}" }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // The old search is busy now and then. The new one only gives names, so the record is fetched after.
            val url = "$searchBase/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("page_size", "12")
                .addQueryParameter("fields", "code,product_name,brands")
                .build()
            val hits = Json.parseToJsonElement(get(url)).jsonObject["hits"]?.jsonArray.orEmpty().mapNotNull { it as? JsonObject }
            val hit = best(name, brand, hits) { hit ->
                val brands = (hit["brands"] as? JsonArray)?.joinToString(" ") { it.jsonPrimitive.content.substringAfter(':') }.orEmpty()
                hit.text("product_name") + " " + brands.replace('-', ' ')
            }
            hit?.text("code")?.takeIf(String::isNotBlank)?.let { find(it, language) }?.takeIf { it.hasIngredients || it.halalLabel || it.vegetarian != null }
        }
    }

    private suspend fun get(url: HttpUrl): String {
        val (code, body) = fetch(url)
        if (code !in 200..299) throw IOException("HTTP $code")
        return body
    }

    /** The status and the text of a page. Giving up on it stops the request itself, so a slow server can't hold up an answer. */
    private suspend fun fetch(url: HttpUrl): Pair<Int, String> = suspendCancellableCoroutine { waiting ->
        val call = http.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build())
        waiting.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resumeWith(Result.failure(e))
            override fun onResponse(call: Call, response: Response) = waiting.resumeWith(runCatching { response.use { it.code to it.body.string() } })
        })
    }

    companion object {
        const val USER_AGENT = "Taza/1.8 (Android; kz.halalcheck)"

        private fun fields(language: Language) = language.tag.let { tag ->
            "product_name,product_name_$tag,brands,image_front_small_url,ingredients_text,ingredients_text_$tag,ingredients_text_en,additives_tags,labels_tags"
        }

        internal fun parse(barcode: String, body: String, language: Language): Product? {
            val product = try {
                Json.parseToJsonElement(body).jsonObject["product"] as? JsonObject
            } catch (e: IllegalArgumentException) {
                throw IOException("Unexpected reply", e)
            } ?: return null
            return product(barcode, product, language)
        }

        private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

        private fun product(barcode: String, product: JsonObject, language: Language): Product {
            fun tags(key: String) = (product[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            // Every language version of the list is read, so a keyword missing in one can be caught in another.
            val lists = listOf("ingredients_text_${language.tag}", "ingredients_text", "ingredients_text_en").map { product.text(it) }.filter(String::isNotEmpty)
            val labels = tags("labels_tags").map { it.substringAfter(':').lowercase() }.filterNot { it.startsWith("non") || it.startsWith("not") || it.startsWith("no-") }
            return Product(
                barcode = barcode,
                name = product.text("product_name_${language.tag}").ifEmpty { product.text("product_name") },
                brand = product.text("brands").substringBefore(','),
                imageUrl = product.text("image_front_small_url").ifEmpty { null },
                ingredients = lists.distinct().joinToString("\n\n"),
                codes = tags("additives_tags").flatMap { Analyzer.extractCodes(it.substringAfter(':')) }.distinct(),
                halalLabel = labels.any { "halal" in it || "helal" in it || "халал" in it || "халяль" in it },
                vegetarian = when {
                    labels.any { veganTag.containsMatchIn(it) } -> Vegetarian.VEGAN
                    labels.any { vegetarianTag.containsMatchIn(it) && "rennet" !in it } -> Vegetarian.VEGETARIAN
                    else -> null
                },
            )
        }

        // Label tags in the languages Open Food Facts uses, such as "en:vegetarian-society-approved" or "da:vegansk".
        private val veganTag = Regex("vegan|веган")
        private val vegetarianTag = Regex("vegetari|вегетариан|vejetaryen")

        /**
         * The candidate that names every word of the product name (spelling slips allowed) and the brand, with the
         * fewest extra words. "Mature Cheddar" from Cathedral City picks their "Mature Cheddar", not the "Extra Mature".
         */
        internal fun <T> best(name: String, brand: String, candidates: List<T>, text: (T) -> String): T? {
            val brandWords = words(brand)
            val wanted = words(name).filter { it !in brandWords }
            if (wanted.isEmpty()) return null
            fun has(words: List<String>, word: String) = words.any { it == word || word.length >= 5 && editDistance(word, it, 1) <= 1 }
            return candidates.mapNotNull { candidate ->
                val have = words(text(candidate))
                if (!brandWords.all { has(have, it) } || !wanted.all { has(have, it) }) return@mapNotNull null
                candidate to have.count { word -> !has(wanted, word) && !has(brandWords, word) }
            }.minByOrNull { it.second }?.first
        }

        /** Words that tell products apart. Weights such as "400 g", short words and fillers such as "our" don't. */
        private fun words(text: String) = normalize(text).split(' ').filter { it.length >= 3 && !it.all(Char::isDigit) && it !in fillers }.distinct()

        private val fillers = setOf("our", "the", "and", "with", "for", "von", "mit", "und", "der", "die", "das", "les", "des", "avec", "для", "или", "ile", "veya")
    }
}
