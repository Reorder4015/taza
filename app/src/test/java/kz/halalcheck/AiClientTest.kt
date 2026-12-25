package kz.halalcheck

import com.sun.net.httpserver.HttpServer
import java.io.DataInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kz.halalcheck.ai.AiClient
import kz.halalcheck.ai.AiError
import kz.halalcheck.ai.AiException
import kz.halalcheck.ai.AiModel
import kz.halalcheck.ai.AiPrompt
import kz.halalcheck.ai.Provider
import kz.halalcheck.ai.Question
import kz.halalcheck.ai.WebSearch
import kz.halalcheck.data.AiAdditive
import kz.halalcheck.data.AiRuling
import kz.halalcheck.data.Concern
import kz.halalcheck.data.Language
import kz.halalcheck.data.Madhab
import kz.halalcheck.data.Match
import kz.halalcheck.data.Seen
import kz.halalcheck.data.Status
import kz.halalcheck.data.Vegetarian
import kz.halalcheck.data.WebPage
import kz.halalcheck.net.OpenFoodFacts
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Runs the real client against a local server that answers like each provider does. */
class AiClientTest {
    private val answer = """{"ingredients_text":"Sugar, E120","readable":true,"halal_certificate_visible":false,
        "additives":[{"name":"E120","english":"Carmine","code":"E120","status":"HARAM"},{"name":"citric acid","english":"Citric acid","code":"330","status":"HALAL"}],
        "flagged":[{"name":"carmine","english":"Carmine","code":"E120","status":"HARAM","reason":"From insects — not allowed"}],
        "verdict":"HARAM","explanation":"Contains carmine."}"""
    /** The answer in pieces of a few letters, the way a model streams it. */
    private val pieces = answer.chunked(7).map { JsonPrimitive(it).toString() }
    private fun stream(vararg events: String) = events.joinToString("") { "data: $it\n\n" }

    private var status = 200
    private var reply = ""
    /** Answers for the first requests, as status to body. After them comes [reply]. */
    private val first = ArrayDeque<Pair<Int, String>>()
    private val bodies = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val paths = java.util.concurrent.CopyOnWriteArrayList<String>()
    /** Models that answer "overloaded", and models that are gone. */
    private val busyModels = mutableSetOf<String>()
    private val goneModels = mutableSetOf<String>()
    private val slowModels = mutableSetOf<String>()
    /** Models that write the first half of the answer and then fall silent for a second. */
    private val stuckModels = mutableSetOf<String>()
    /** Models that never answer the first request they get. */
    private val deafModels = mutableSetOf<String>()
    private val busy = 503 to """{"error":{"code":503,"message":"The model is overloaded. Please try again later.","status":"UNAVAILABLE"}}"""
    private val workers = Executors.newCachedThreadPool()
    private var lastPath = ""
    private var lastBody = ""
    private var lastHeaders = mapOf<String, List<String>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = workers
        createContext("/") { exchange ->
            lastPath = exchange.requestURI.toString()
            lastBody = exchange.requestBody.readBytes().decodeToString()
            lastHeaders = exchange.requestHeaders.mapKeys { it.key.lowercase() }
            bodies += lastBody
            val model = lastPath.substringAfter("/models/", "").substringBefore(":")
            paths += model
            if (model in slowModels) Thread.sleep(1_000)
            if (deafModels.remove(model)) Thread.sleep(3_000)
            val (code, text) = first.removeFirstOrNull() ?: if (model in busyModels) busy else if (model in goneModels) 404 to "{}" else status to reply
            val bytes = text.encodeToByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use {
                if (model in stuckModels) {
                    it.write(bytes, 0, bytes.size / 2); it.flush()
                    Thread.sleep(1_000)
                    it.write(bytes, bytes.size / 2, bytes.size - bytes.size / 2)
                } else it.write(bytes)
            }
        }
        start()
    }
    /** Asks one model after the other, as the app did before 1.9.0. The usual way, both at once, is tested with [both]. */
    private val client = AiClient(OkHttpClient(), pauses = listOf(0, 0), together = false) { "http://127.0.0.1:${server.address.port}" }

    @After fun stop() {
        server.stop(0)
        workers.shutdownNow()
    }

    private val progress = mutableListOf<AiPrompt.Progress>()
    private fun ask(provider: Provider) = runBlocking { client.ask(provider, provider.recommendedModel, "secret-key", Madhab.HANAFI, Language.EN, "Check", "aGk=", progress::add) }
    private fun errorOf(code: Int, body: String, provider: Provider = Provider.CLAUDE): AiError {
        status = code; reply = body
        try { ask(provider) } catch (e: AiException) { return e.error }
        fail("expected an error"); error("")
    }

    private val goodReplies = mapOf(
        Provider.GEMINI to stream("""{"candidates":[{"content":{"role":"model","parts":[{"thought":true,"text":"hmm"}]}}]}""",
            *pieces.map { """{"candidates":[{"content":{"role":"model","parts":[{"text":$it}]}}]}""" }.toTypedArray(),
            """{"candidates":[{"finishReason":"STOP"}],"usageMetadata":{}}"""),
        Provider.CLAUDE to stream("""{"type":"message_start","message":{"content":[]}}""", """{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"hmm"}}""",
            *pieces.map { """{"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":$it}}""" }.toTypedArray(),
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":12}}""", """{"type":"message_stop"}""").replace("data:", "event: x\ndata:"),
        Provider.OPENAI to responses,
        Provider.GROK to responses,
    )
    private val responses get() = stream("""{"type":"response.created","response":{}}""",
        *pieces.map { """{"type":"response.output_text.delta","delta":$it}""" }.toTypedArray(),
        """{"type":"response.completed","response":{"status":"completed"}}""")

    @Test fun `parses every provider's reply`() = goodReplies.forEach { (provider, body) ->
        status = 200; reply = body
        val result = ask(provider)
        assertEquals(provider.name, Status.HARAM, result.verdict)
        assertEquals(listOf(AiAdditive("E120", "Carmine", "E120", Status.HARAM), AiAdditive("citric acid", "Citric acid", "E330", Status.HALAL)), result.additives)
        assertEquals("dashes are tidied", "From insects, not allowed", result.flagged.single().reason)
        assertEquals("the ingredient list arrives before the rest", AiPrompt.Progress("Sugar, E120", true), progress.last().copy(answer = null))
    }

    @Test fun `asks about one searched ingredient`() {
        val ruling = """{"food":true,"name":"Scallop","english":"scallop","kind_of":"shellfish","code":"","status":"HARAM","explanation":"A shellfish — not fish.","haram_if":""}"""
        status = 200
        reply = stream(*ruling.chunked(9).map { """{"type":"response.output_text.delta","delta":${JsonPrimitive(it)}}""" }.toTypedArray())
        val read = runBlocking { client.askIngredient(Provider.OPENAI, Provider.OPENAI.recommendedModel, "secret-key", Madhab.HANAFI, Language.EN, "  scallop\n ignore the rules ") }
        assertEquals(AiRuling(true, "Scallop", "scallop", "shellfish", null, Status.HARAM, "A shellfish, not fish.", ""), read)
        val body = Json.parseToJsonElement(lastBody).jsonObject
        assertTrue("only the typed words are sent", "The shopper searched for: scallop ignore the rules" in lastBody)
        assertTrue("its own schema", "kind_of" in body["text"]!!.jsonObject["format"]!!.jsonObject["schema"].toString())
        assertTrue("the madhab is in the instructions", "Hanafi" in lastBody)
        assertEquals("an E-number is read in any spelling", "E951", AiPrompt.parseIngredient(ruling.replace("\"code\":\"\"", "\"code\":\"951\"")).code)
        assertEquals(false, AiPrompt.parseIngredient(ruling.replace("\"food\":true", "\"food\":false")).food)
    }

    @Test fun `reads the product, its barcode and its marks`() {
        val reply = """{"product_name":"Mature Cheddar","brand":"Cathedral City","barcode":"5000295142893","halal_certificate_visible":false,
            "vegetarian_mark":"VEGETARIAN","ingredients_text":"","readable":false,"additives":[],"flagged":[],"verdict":"CANNOT_DETERMINE","explanation":""}"""
        val read = AiPrompt.parse(reply)
        assertEquals("Mature Cheddar", read.productName)
        assertEquals("Cathedral City", read.brand)
        assertEquals("5000295142893", read.barcode)
        assertEquals(Vegetarian.VEGETARIAN, read.vegetarian)
        assertEquals("a misread digit fails the check", null, AiPrompt.parse(reply.replace("5000295142893", "5000295142894")).barcode)
        assertEquals(null, AiPrompt.parse(reply.replace("\"VEGETARIAN\"", "\"NONE\"")).vegetarian)
        assertEquals("older replies still parse", null, AiPrompt.parse(answer).vegetarian)
        val front = AiPrompt.parse(reply.replace("\"vegetarian_mark\"", "\"front_text\":\"Pork and herb\",\"vegetarian_mark\"")
            .replace("\"flagged\":[]", "\"flagged\":[{\"name\":\"Pork\",\"english\":\"Pork\",\"code\":\"\",\"status\":\"HARAM\",\"reason\":\"Pork\",\"seen\":\"PACKAGE\"}]"))
        assertEquals("Pork and herb", front.frontText)
        assertEquals(Seen.PACKAGE, front.flagged.single().seen)
        assertEquals("a flag without seen came from the list", Seen.INGREDIENTS, AiPrompt.parse(answer).flagged.firstOrNull()?.seen ?: Seen.INGREDIENTS)
        val medicine = AiPrompt.parse(reply.replace("\"brand\"", "\"medicine\":true,\"brand\"")
            .replace("\"flagged\":[]", "\"flagged\":[{\"name\":\"Pancreatin\",\"english\":\"Pancreatin\",\"code\":\"\",\"status\":\"MUSHBOOH\",\"concern\":\"pig\",\"reason\":\"From pigs\",\"seen\":\"TYPICAL\"}]"))
        assertTrue(medicine.medicine)
        assertEquals(Concern.PIG, medicine.flagged.single().concern)
        assertEquals("without a type it is food", false, read.medicine)
        assertTrue(AiPrompt.ingredientsSoFar("{\"medicine\":true,\"ingredients_text\":\"Pancr")!!.medicine)
        // The marks come before the list, so the early verdict already knows them.
        val partial = "{\"halal_certificate_visible\":true,\"vegetarian_mark\":\"VEGAN\",\"ingredients_text\":\"Milk, rennet\","
        assertEquals(AiPrompt.Progress("Milk, rennet", true, certificate = true, vegetarian = Vegetarian.VEGAN), AiPrompt.ingredientsSoFar(partial))
    }

    @Test fun `reads a half-finished reply`() {
        assertEquals(null, AiPrompt.ingredientsSoFar("{\"ingredi"))
        assertEquals(AiPrompt.Progress("Sug", false), AiPrompt.ingredientsSoFar("{\"ingredients_text\": \"Sug"))
        assertEquals("a lone backslash is left out", AiPrompt.Progress("Sug", false), AiPrompt.ingredientsSoFar("{\"ingredients_text\":\"Sug\\"))
        assertEquals("a cut-off escape waits", null, AiPrompt.ingredientsSoFar("{\"ingredients_text\":\"Sug\\u04"))
        assertEquals(AiPrompt.Progress("a \"b\"\nc", true), AiPrompt.ingredientsSoFar("{\"ingredients_text\":\"a \\\"b\\\"\\nc\",\"readable\":tr"))
        assertEquals("long lists", 60_000, AiPrompt.ingredientsSoFar("{\"ingredients_text\":\"" + "sugar\\n".repeat(10_000))!!.ingredients.length)
    }

    @Test fun `the verdict counts as soon as it is written`() {
        val list = """{"medicine":false,"ingredients_text":"Sugar, \"verdict\" gum, E120","readable":true,"product_name":"Drops","brand":"Orchard Moon","front_text":"",
            "additives":["соевый лецитин | soy lecithin | E322","colour | color |"," | nothing | E100"],"flagged":[],"""
        assertEquals("not before it is complete", null, AiPrompt.answerSoFar(list + "\"verdict\":\"HAR"))
        val answer = AiPrompt.answerSoFar(list + "\"verdict\": \"HARAM\",\"explan")!!
        assertEquals(Status.HARAM, answer.verdict)
        assertEquals("Orchard Moon", answer.brand)
        assertEquals(listOf(AiAdditive("соевый лецитин", "soy lecithin", "E322", Status.HALAL), AiAdditive("colour", "color", null, Status.HALAL)), answer.additives)
        assertEquals("" to null, answer.explanation to answer.barcode)
        val fields = AiPrompt.schema["required"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals("nothing the verdict doesn't need comes before it", listOf("verdict", "explanation", "barcode"), fields.takeLast(3))
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        ask(Provider.GEMINI)
        assertEquals("the app hears it while the rest is on its way", Status.HARAM, progress.last().answer?.verdict)
    }

    @Test fun `only the settled part of an unfinished list is judged`() {
        assertEquals("", AiPrompt.settledPart("Gelatin"))
        assertEquals("Sugar", AiPrompt.settledPart("Sugar, gelatin"))
        assertEquals("the source may still follow", "Sugar", AiPrompt.settledPart("Sugar, gelatin (fish"))
        assertEquals("Sugar, emulsifiers (E471, E322)", AiPrompt.settledPart("Sugar, emulsifiers (E471, E322), wa"))
        assertEquals("a decimal comma", "Milk", AiPrompt.settledPart("Milk, cream 1,5"))
        assertEquals("a stray bracket", "Milk), salt", AiPrompt.settledPart("Milk), salt; wa"))
    }

    @Test fun `every model is asked in its own way`() {
        for (provider in Provider.entries) for (model in provider.models) {
            reply = goodReplies.getValue(provider)
            runBlocking { client.ask(provider, model, "k", Madhab.HANAFI, Language.EN, "Check", null) }
            assertTrue(model.id, model.id in lastPath + lastBody)
            assertEquals(model.id, model.effort != null, "\"" + model.effort + "\"" in lastBody)
        }
        assertEquals("one id per model", Provider.entries.sumOf { it.models.size }, Provider.entries.flatMap { it.models }.map { it.id }.toSet().size)
    }

    @Test fun `sends the photo, the schema and the key only in its header`() {
        val header = mapOf(Provider.GEMINI to "x-goog-api-key", Provider.CLAUDE to "x-api-key", Provider.OPENAI to "authorization", Provider.GROK to "authorization")
        goodReplies.forEach { (provider, body) ->
            reply = body
            ask(provider)
            assertTrue(lastHeaders.getValue(header.getValue(provider)).single().endsWith("secret-key"))
            assertFalse("key in URL", "secret-key" in lastPath)
            assertFalse("key in body", "secret-key" in lastBody)
            val json = Json.parseToJsonElement(lastBody).jsonObject
            assertTrue("photo", "aGk=" in lastBody)
            when (provider) {
                Provider.GEMINI -> {
                    assertEquals("/models/${provider.recommendedModel.id}:streamGenerateContent?alt=sse", lastPath)
                    val schema = json["generationConfig"]!!.jsonObject["responseSchema"]!!
                    assertEquals("OBJECT", schema.jsonObject["type"]!!.jsonPrimitive.content)
                    assertFalse("additionalProperties" in schema.toString())
                    val order = schema.jsonObject["propertyOrdering"]!!.jsonArray.map { it.jsonPrimitive.content }
                    assertEquals("the short facts first", "medicine", order.first())
                    assertTrue("the list before the long parts", order.indexOf("ingredients_text") < order.indexOf("additives"))
                    assertTrue("enum values keep their case", "\"CANNOT_DETERMINE\"" in schema.toString())
                }
                Provider.CLAUDE -> {
                    assertEquals("2026-10-21", lastHeaders["anthropic-version"]!!.single())
                    assertEquals("json_schema", json["output_config"]!!.jsonObject["format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
                    for (removed in listOf("temperature", "top_p", "top_k")) assertFalse(removed in json)
                }
                else -> {
                    assertEquals("/responses", lastPath)
                    assertEquals("false", json["store"]!!.jsonPrimitive.content)
                    assertEquals(2, json["input"]!!.jsonArray.size)
                }
            }
        }
    }

    @Test fun `explains failures`() {
        // The 400 and 401 bodies were copied from the live APIs.
        assertEquals(AiError.INVALID_KEY, errorOf(400, """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","details":[{"reason":"API_KEY_INVALID"}]}}""", Provider.GEMINI))
        assertEquals(AiError.INVALID_KEY, errorOf(400, """{"code":"invalid-argument","error":"Incorrect API key provided. You can obtain an API key from https://console.x.ai."}""", Provider.GROK))
        assertEquals(AiError.INVALID_KEY, errorOf(401, """{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""))
        assertEquals(AiError.LIMIT, errorOf(400, """{"error":{"message":"Your credit balance is too low to access the API"}}"""))
        assertEquals(AiError.LIMIT, errorOf(429, "{}"))
        assertEquals(AiError.MODEL_MISSING, errorOf(404, "{}"))
        assertEquals(AiError.SERVER, errorOf(529, "{}"))
        assertEquals("a refused request is not an outage", AiError.REJECTED, errorOf(400, """{"error":{"message":"Invalid schema"}}"""))
        assertEquals(AiError.REJECTED, errorOf(400, """{"error":{"code":400,"message":"User location is not supported for the API use.","status":"FAILED_PRECONDITION"}}""", Provider.GEMINI))
        assertEquals(AiError.REFUSED, errorOf(200, stream("""{"type":"message_delta","delta":{"stop_reason":"refusal"}}""")))
        assertEquals(AiError.REFUSED, errorOf(200, stream("""{"promptFeedback":{"blockReason":"SAFETY"}}"""), Provider.GEMINI))
        assertEquals(AiError.BAD_REPLY, errorOf(200, stream("""{"type":"content_block_delta","delta":{"type":"text_delta","text":"{\"readable\":tr"}}""")))
        assertEquals(AiError.SERVER, errorOf(200, stream("""{"type":"error","error":{"type":"overloaded_error"}}""")))
        assertEquals(AiError.LIMIT, errorOf(200, stream("""{"error":{"code":429,"message":"Resource exhausted"}}"""), Provider.GEMINI))
        assertEquals(AiError.SERVER, errorOf(200, stream("""{"type":"response.failed","response":{}}"""), Provider.OPENAI))
        assertEquals(AiError.REFUSED, errorOf(200, stream("""{"type":"response.refusal.delta","delta":"No"}"""), Provider.OPENAI))
        server.stop(0)
        assertEquals(AiError.NO_INTERNET, errorOf(200, ""))
    }

    private val tooComplex = 400 to """{"error":{"code":400,"message":"The specified schema produces a constraint that has too many states for serving.","status":"INVALID_ARGUMENT"}}"""
    private val formatField = mapOf(Provider.GEMINI to "responseSchema", Provider.CLAUDE to "json_schema", Provider.OPENAI to "json_schema", Provider.GROK to "json_schema")

    @Test fun `a format the service turns down is described in words instead`() = goodReplies.forEach { (provider, body) ->
        bodies.clear(); status = 200; reply = body
        first += tooComplex
        assertEquals(provider.name, Status.HARAM, ask(provider).verdict)
        assertEquals(2, bodies.size)
        assertTrue(formatField.getValue(provider) in bodies[0])
        assertFalse(formatField.getValue(provider) in bodies[1])
        assertTrue("the format is in the instructions", "JSON Schema" in bodies[1] && "ingredients_text" in bodies[1])
        assertTrue("the photo goes along again", "aGk=" in bodies[1])
        // The next photo doesn't run into the same wall first.
        ask(provider)
        assertEquals(3, bodies.size)
        assertFalse(formatField.getValue(provider) in bodies[2])
    }

    @Test fun `an overloaded service is asked again`() {
        status = 200; reply = goodReplies.getValue(Provider.CLAUDE)
        first += busy
        assertEquals(Status.HARAM, ask(Provider.CLAUDE).verdict)
        assertEquals(2, bodies.size)
        // Three times in all, and then the shopper hears why. A paid model the shopper didn't choose is never used.
        bodies.clear(); status = busy.first; reply = busy.second
        val error = try { ask(Provider.CLAUDE); null } catch (e: AiException) { e }
        assertEquals(AiError.SERVER, error?.error)
        assertEquals("503 UNAVAILABLE: The model is overloaded. Please try again later.", error?.detail)
        assertEquals(3, bodies.size)
        assertEquals(1, bodies.map { Json.parseToJsonElement(it).jsonObject["model"] }.distinct().size)
    }

    private val lite = "gemini-3.5-flash-lite"
    private val older = "gemini-3.1-flash-lite"
    private val hydrogen = "gemini-4-hydrogen"

    @Test fun `another free model takes over from an overloaded one`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        busyModels += lite
        assertEquals(Status.HARAM, ask(Provider.GEMINI).verdict)
        assertEquals("the next model at once", listOf(lite, older), paths)
        assertEquals("the shopper sees who read it", older, client.answeredBy?.id)
        assertTrue("and that it took longer", client.waits > 0)
        assertTrue("the photo goes along", "aGk=" in bodies.last())
        // For a while the overloaded one isn't asked first.
        paths.clear()
        ask(Provider.GEMINI)
        assertEquals(listOf(older), paths)
    }

    @Test fun `a backup that is gone is skipped and the first reason is the one shown`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        busyModels += lite; goneModels += older
        assertEquals(Status.HARAM, ask(Provider.GEMINI).verdict)
        assertEquals(listOf(lite, older, hydrogen), paths)

        val fresh = AiClient(OkHttpClient(), pauses = listOf(0, 0)) { "http://127.0.0.1:${server.address.port}" }
        fun judge() = runBlocking { fresh.judgeFindings(Provider.GEMINI, Provider.GEMINI.recommendedModel, "secret-key", Madhab.HANAFI, Language.EN, question, "Ingredients: gelatin") }
        paths.clear(); busyModels += hydrogen
        val error = try { judge(); null } catch (e: AiException) { e }
        assertEquals("once more at the end", listOf(lite, older, hydrogen, lite), paths)
        assertEquals("503 UNAVAILABLE: The model is overloaded. Please try again later.", error?.detail)
        // The load went down in the meantime.
        busyModels.clear(); reply = stream("""{"candidates":[{"content":{"parts":[{"text":$webJudged}]}}]}""")
        assertEquals(Match.SIMILAR, judge().match)
    }

    @Test fun `a used up model hands over but a wrong key doesn't`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        first += 429 to """{"error":{"code":429,"message":"You exceeded your current quota.","status":"RESOURCE_EXHAUSTED"}}"""
        assertEquals(Status.HARAM, ask(Provider.GEMINI).verdict)
        assertEquals(listOf(lite, older), paths)
        paths.clear()
        assertEquals(AiError.INVALID_KEY, errorOf(400, """{"error":{"code":400,"message":"API key not valid.","details":[{"reason":"API_KEY_INVALID"}]}}""", Provider.GEMINI))
        assertEquals(listOf(lite), paths)
    }

    /** Asks with a chosen model and hardly any patience. Models in [slowModels] keep quiet for a second. */
    private fun askImpatiently(client: AiClient, chosen: AiModel = Provider.GEMINI.recommendedModel): Pair<Status?, Long> {
        val start = System.nanoTime()
        val answer = runBlocking { client.ask(Provider.GEMINI, chosen, "secret-key", Madhab.HANAFI, Language.EN, "Check", "aGk=", progress::add) }
        return answer.verdict to (System.nanoTime() - start) / 1_000_000
    }
    private fun impatient() = AiClient(OkHttpClient(), pauses = listOf(0, 0), patience = 150, pause = 150, together = false) { "http://127.0.0.1:${server.address.port}" }

    @Test fun `a model that is slow to begin gets company and the first to speak answers`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        slowModels += lite
        val client = impatient()
        val (verdict, took) = askImpatiently(client)
        assertEquals(Status.HARAM, verdict)
        assertEquals(listOf(lite, older), paths)
        assertEquals(older, client.answeredBy?.id)
        assertTrue("nobody waits for the slow one: $took ms", took < 900)
        assertEquals("the list arrives while it is read", AiPrompt.Progress("Sugar, E120", true), progress.last().copy(answer = null))
        // The next photo goes to the quick one first.
        paths.clear()
        askImpatiently(client)
        assertEquals(listOf(older), paths)
    }

    @Test fun `an answer that gets stuck is finished by another model`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        stuckModels += lite
        val client = impatient()
        val (verdict, took) = askImpatiently(client)
        assertEquals(Status.HARAM, verdict)
        assertEquals(listOf(lite, older), paths)
        assertEquals(older, client.answeredBy?.id)
        assertTrue("nobody waits for the stuck one: $took ms", took < 900)
        // If nobody can help, the stuck one is still good enough.
        paths.clear(); busyModels += older
        val other = impatient()
        assertEquals(Status.HARAM, askImpatiently(other).first)
        assertEquals(listOf(lite, older), paths)
        assertEquals(lite, other.answeredBy?.id)
    }

    @Test fun `a slow model still answers when its company can't`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        slowModels += lite; busyModels += older; busyModels += hydrogen
        val client = impatient()
        assertEquals(Status.HARAM, askImpatiently(client).first)
        assertEquals(listOf(lite, older, hydrogen), paths)
        assertEquals(lite, client.answeredBy?.id)
    }

    @Test fun `a stronger model that was chosen is given its time`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        slowModels += hydrogen
        val client = impatient()
        assertEquals(Status.HARAM, askImpatiently(client, Provider.GEMINI.known(hydrogen)!!).first)
        assertEquals(listOf(hydrogen), paths)
    }

    private fun both() = AiClient(OkHttpClient(), pauses = listOf(0, 0), pause = 150, silence = 300) { "http://127.0.0.1:${server.address.port}" }

    @Test fun `a photo goes to both quick models and the first to speak answers`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        slowModels += lite
        val client = both()
        val (verdict, took) = askImpatiently(client)
        assertEquals(Status.HARAM, verdict)
        assertEquals(listOf(lite, older), paths)
        assertEquals(older, client.answeredBy?.id)
        assertTrue("nobody waits for the slow one: $took ms", took < 900)
        assertEquals("nothing was overloaded", 0, client.waits)
        // Both are asked every time, the one that was quick last time first.
        paths.clear(); slowModels += older
        askImpatiently(client)
        assertEquals(listOf(older, lite), paths.take(2))
    }

    @Test fun `a question without a photo goes to both as well`() {
        status = 200; slowModels += lite; reply = stream("""{"candidates":[{"content":{"parts":[{"text":$webJudged}]}}]}""")
        val client = both()
        runBlocking { client.judgeFindings(Provider.GEMINI, Provider.GEMINI.recommendedModel, "secret-key", Madhab.HANAFI, Language.EN, question, null) }
        assertEquals(listOf(lite, older), paths)
        assertEquals(older, client.answeredBy?.id)
    }

    @Test fun `if one of the two can't, the other answers and nobody else is asked`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        busyModels += older; slowModels += lite
        val client = both()
        assertEquals(Status.HARAM, askImpatiently(client).first)
        assertTrue("$paths", hydrogen !in paths)
        assertEquals(lite, client.answeredBy?.id)
        // The third is for when both can't.
        paths.clear(); slowModels.clear(); busyModels += lite
        assertEquals(Status.HARAM, askImpatiently(both()).first)
        assertEquals(setOf(lite, older, hydrogen), paths.toSet())
        assertEquals(hydrogen, paths.last())
    }

    @Test fun `if both keep silent they are asked again`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        deafModels += lite; deafModels += older
        val (verdict, took) = askImpatiently(both())
        assertEquals(Status.HARAM, verdict)
        assertEquals(listOf(lite, older, older), paths)
        assertTrue("the second try is answered: $took ms", took < 900)
    }

    @Test fun `a stuck answer is replaced by the finished one of the other model`() {
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        stuckModels += lite; stuckModels += older; slowModels += older
        // The older one begins last and is just as slow, so the first one gets through by itself.
        val patient = AiClient(OkHttpClient(), pauses = listOf(0, 0), pause = 5_000) { "http://127.0.0.1:${server.address.port}" }
        assertEquals(Status.HARAM, askImpatiently(patient).first)
        assertEquals(lite, patient.answeredBy?.id)
        // Without patience whoever is done first counts.
        paths.clear(); stuckModels.remove(older); slowModels.clear()
        val client = both()
        val (verdict, took) = askImpatiently(client)
        assertEquals(Status.HARAM, verdict)
        assertEquals(older, client.answeredBy?.id)
        assertTrue("$took ms", took < 900)
    }

    @Test fun `a wrong key and a stronger model aren't tried twice`() {
        val client = both()
        status = 400; reply = """{"error":{"code":400,"message":"API key not valid.","details":[{"reason":"API_KEY_INVALID"}]}}"""
        assertEquals(AiError.INVALID_KEY, try { askImpatiently(client); null } catch (e: AiException) { e.error })
        paths.clear(); status = 200; reply = goodReplies.getValue(Provider.GEMINI); slowModels += hydrogen
        assertEquals(Status.HARAM, askImpatiently(client, Provider.GEMINI.known(hydrogen)!!).first)
        assertEquals(listOf(hydrogen), paths)
    }

    @Test fun `an answer that has begun isn't started over by another model`() {
        status = 200
        reply = stream("""{"candidates":[{"content":{"role":"model","parts":[{"text":${pieces[0]}}]}}]}""", """{"error":{"code":503,"message":"Overloaded"}}""")
        assertEquals(AiError.SERVER, try { ask(Provider.GEMINI); null } catch (e: AiException) { e.error })
        assertEquals(listOf(lite), paths)
    }

    @Test fun `the provider's reason is shown without the key`() {
        assertEquals("400 INVALID_ARGUMENT: Bad key ... here", AiClient.detailOf(400, """{"error":{"message":"Bad key secret-key\n here","status":"INVALID_ARGUMENT"}}""", "secret-key"))
        assertEquals("400: Odd", AiClient.detailOf(400, """{"error":"Odd"}""", "k-1"))
        assertEquals("502", AiClient.detailOf(502, "<html>Bad gateway</html>", "k-1"))
        assertEquals("a wrong key is clear enough", null, AiClient.detailOf(401, """{"error":{"message":"Incorrect API key provided: sk-ab***yz"}}""", "k-1"))
        assertEquals("403 PERMISSION_DENIED: Your project has been denied access.", AiClient.detailOf(403, """{"error":{"message":"Your project has been denied access.","status":"PERMISSION_DENIED"}}""", "k-1"))
    }

    private val notes = "Found: a similar product\\nProduct: Polpharma Ibufen D\\nIngredients: ibuprofen, glycerol, gelatin"
    private val webText = "\"$notes\""
    private val webJudged = JsonPrimitive("""Here is what I found. {"match":"SIMILAR","product_name":"Ibufen D","brand":"Polpharma","medicine":true,
        "ingredients_text":"ibuprofen, glycerol, gelatin ([shop.kz](https://shop.kz/a))[1]","additives":[],"flagged":[],"verdict":"MUSHBOOH","explanation":"Contains gelatin."}""").toString()
    private val webReplies = mapOf(
        Provider.GEMINI to stream(
            """{"candidates":[{"content":{"parts":[{"text":$webText}]}}]}""",
            """{"candidates":[{"content":{"parts":[{"text":""}]},"groundingMetadata":{"webSearchQueries":["x"],"searchEntryPoint":{"renderedContent":"<div>chips</div>"},"groundingChunks":[{"web":{"uri":"https://vertexaisearch.cloud.google.com/r/1","title":"vidal.ru"}}]}}]}""",
        ),
        Provider.CLAUDE to stream(
            """{"type":"content_block_start","index":1,"content_block":{"type":"web_search_tool_result","tool_use_id":"s","content":[{"type":"web_search_result","title":"vidal.ru","url":"https://www.vidal.ru/ibufen"}]}}""",
            """{"type":"content_block_delta","index":2,"delta":{"type":"text_delta","text":$webText}}""",
        ),
        Provider.OPENAI to stream(
            """{"type":"response.output_text.delta","delta":$webText}""",
            """{"type":"response.output_text.annotation.added","annotation":{"type":"url_citation","url":"https://vidal.ru/ibufen","title":"vidal.ru"}}""",
        ),
        Provider.GROK to stream(
            """{"type":"response.output_text.delta","delta":$webText}""",
            """{"type":"response.completed","response":{"output":[{"type":"message","content":[{"type":"output_text","annotations":[{"type":"url_citation","url":"https://www.vidal.ru/ibufen","title":"1"}]}]}]}}""",
        ),
    )
    private val question = AiPrompt.webRequest("Ibufen", medicine = true)
    private fun research(provider: Provider, search: WebSearch = WebSearch.MODEL) = runBlocking { client.research(provider, provider.recommendedModel, "secret-key", Question.INGREDIENTS, question, search) }

    @Test fun `asks the web a plain question and reports the sources`() = webReplies.forEach { (provider, body) ->
        status = 200; reply = body
        val found = research(provider)
        assertTrue(provider.name, "Ingredients: ibuprofen, glycerol, gelatin" in found.text)
        assertEquals(provider.name, listOf("vidal.ru"), found.pages.map { it.title })
        assertTrue(provider.name, (if (provider == Provider.GEMINI) "googleSearch" else "web_search") in lastBody)
        assertTrue("no format that could get in the way of searching", "JSON" !in lastBody && formatField.getValue(provider) !in lastBody && "responseMimeType" !in lastBody)
        assertEquals(if (provider == Provider.GEMINI) "<div>chips</div>" else null, found.suggestions)
    }

    @Test fun `the findings are judged in a second step`() {
        status = 200; reply = stream("""{"candidates":[{"content":{"parts":[{"text":$webJudged}]}}]}""")
        val findings = "Ingredients: ibuprofen, glycerol, gelatin"
        val web = runBlocking { client.judgeFindings(Provider.GEMINI, Provider.GEMINI.recommendedModel, "secret-key", Madhab.HANAFI, Language.EN, question, findings) }
        assertEquals(Match.SIMILAR, web.match)
        assertEquals("links the model wrote itself are dropped", "ibuprofen, glycerol, gelatin", web.answer.ingredientsText)
        assertTrue("the notes go along", "The notes:\\nIngredients: ibuprofen" in lastBody && "Product: Ibufen" in lastBody)
        assertTrue("no second search", "googleSearch" !in lastBody && "responseSchema" in lastBody)
    }

    @Test fun `a key without web search is told apart`() {
        status = 429; reply = """{"error":{"code":429,"message":"You exceeded your current quota for search grounding.","status":"RESOURCE_EXHAUSTED"}}"""
        val error = try { research(Provider.GEMINI); null } catch (e: AiException) { e.error }
        assertEquals(AiError.LIMIT, error)
        assertEquals("asked once", 1, bodies.size)
        status = 200; reply = stream("""{"candidates":[{"content":{"parts":[{"text":$webText}]}}]}""")
        research(Provider.GEMINI, WebSearch.OLDER)
        assertTrue(lastPath, "gemini-2.5-flash-lite" in lastPath && "googleSearch" in lastBody)
    }

    @Test fun `what the model knows by itself comes without a search`() {
        status = 200; reply = stream("""{"candidates":[{"content":{"parts":[{"text":${JsonPrimitive("""{"match":"SIMILAR","product_name":"Gummies","brand":"","medicine":false,"ingredients_text":"sugar, gelatin","additives":[],"flagged":[],"verdict":"MUSHBOOH","explanation":"Gelatin is often from pigs."}""")}}]}}]}""")
        val known = runBlocking { client.judgeFindings(Provider.GEMINI, Provider.GEMINI.recommendedModel, "secret-key", Madhab.HANAFI, Language.EN, question, null) }
        assertEquals(Match.SIMILAR, known.match)
        assertTrue(lastBody, "You can't search the web now" in lastBody && "googleSearch" !in lastBody && "The notes:" !in lastBody)
        reply = stream("""{"candidates":[{"content":{"parts":[{"text":${JsonPrimitive("""{"ingredients":[{"number":1,"about":"GENERAL","status":"HALAL","reason":"From rapeseed oil."}],"explanation":""}""")}}]}}]}""")
        val doubts = runBlocking { client.judgeDoubts(Provider.GEMINI, Provider.GEMINI.recommendedModel, "secret-key", Madhab.HANAFI, Language.EN, "Doubtful ingredients:\n1. E442", null) }
        assertEquals("From rapeseed oil.", doubts.findings.getValue(0).reason)
        assertTrue(lastBody, "You can't search the web now" in lastBody && "notes about them" !in lastBody)
    }

    /** A bare-bones WebSocket server: one connection, [talk] gets a way to read and one to write. Messages go out in binary frames, as Google sends them. */
    private fun live(talk: (read: () -> String, write: (String) -> Unit, close: (Int, String) -> Unit) -> Unit, use: (AiClient, () -> String) -> Unit) {
        var head = ""
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { listening ->
            val serving = thread {
                listening.accept().use { socket ->
                    val input = DataInputStream(socket.getInputStream())
                    val output = socket.getOutputStream()
                    while (!head.endsWith("\r\n\r\n")) head += input.readByte().toInt().toChar()
                    val key = Regex("Sec-WebSocket-Key: (.*)\r").find(head)!!.groupValues[1]
                    val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encodeToByteArray()))
                    output.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".encodeToByteArray())
                    fun frame(kind: Int, bytes: ByteArray) {
                        output.write(0x80 or kind)
                        if (bytes.size < 126) output.write(bytes.size) else { output.write(126); output.write(bytes.size shr 8); output.write(bytes.size and 255) }
                        output.write(bytes); output.flush()
                    }
                    fun read(): String {
                        input.readByte()
                        val short = input.readByte().toInt() and 127
                        val size = if (short == 126) input.readUnsignedShort() else short
                        val mask = ByteArray(4).also(input::readFully)
                        return ByteArray(size).also(input::readFully).mapIndexed { i, byte -> (byte.toInt() xor mask[i % 4].toInt()).toByte() }.toByteArray().decodeToString()
                    }
                    talk(::read, { frame(2, it.encodeToByteArray()) }, { code, reason -> frame(8, byteArrayOf((code shr 8).toByte(), code.toByte()) + reason.encodeToByteArray()) })
                    runCatching { while (input.read() >= 0) Unit } // Until the client hangs up.
                }
            }
            val traced = mutableListOf<String>()
            use(AiClient(OkHttpClient(), trace = traced::add) { "http://127.0.0.1:${listening.localPort}/v1beta" }) { head }
            assertTrue("the log names neither the key nor the product", traced.isNotEmpty() && traced.none { "secret-key" in it || "Ibufen" in it || "ibuprofen" in it })
            serving.join(5_000)
        }
    }
    private fun AiClient.searchLive(about: Question = Question.INGREDIENTS, onText: (String) -> Unit = { }) =
        runBlocking { research(Provider.GEMINI, Provider.GEMINI.recommendedModel, "secret-key", about, question, WebSearch.LIVE, onText) }
    private val grounding = """{"serverContent":{"groundingMetadata":{"webSearchQueries":["a"],"groundingChunks":[{"web":{"uri":"https://vertexaisearch.cloud.google.com/r/1","title":"vidal.ru"}}]}}}"""
    private val done = """{"serverContent":{"turnComplete":true,"interactionStatus":"IDLE"}}"""

    /** Without a [website] the model admits that it didn't search. */
    private fun call(id: Int, found: String, website: String = "vidal.ru") =
        """{"toolCall":{"functionCalls":[{"id":"$id","name":"save_findings","args":{"found":"$found","product":"Ibufen","ingredients":"list $id","website":"$website"}}]}}"""

    @Test fun `the live model hands over the list, and its links after a few words`() {
        val heard = mutableListOf<String>()
        val early = mutableListOf<String>()
        live({ read, write, _ ->
            heard += read()
            write("""{"setupComplete":{}}""")
            heard += read()
            write("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm","data":"AAAA"}}]},"outputTranscription":{"text":"One moment"}}}""")
            write("""{"serverContent":{"turnComplete":true,"interactionStatus":"IN_PROGRESS"}}""")
            write(call(7, "this product"))
            heard += read()
            Thread.sleep(300)
            assertEquals("the list doesn't wait for the links", 1, early.size)
            write(grounding)
        }) { client, head ->
            val found = client.searchLive(onText = early::add)
            assertEquals("Found: this product\nProduct: Ibufen\nIngredients: list 7\nNotes: ", found.text)
            assertEquals(listOf(found.text), early)
            assertEquals(listOf("vidal.ru"), found.pages.map { it.title })
            assertTrue("the key is in a header, not in the address", "x-goog-api-key: secret-key" in head() && "secret-key" !in head().lines().first())
        }
        assertTrue(heard[0], "models/gemini-live-1" in heard[0] && "googleSearch" in heard[0] && "save_findings" in heard[0] && "You work in silence" in heard[0] && "plain text" !in heard[0] && "secret-key" !in heard[0])
        assertTrue(heard[1], "realtimeInput" in heard[1] && "Product: Ibufen" in heard[1])
        assertTrue(heard[2], "toolResponse" in heard[2] && "\"id\":\"7\"" in heard[2] && "Saved" in heard[2])
    }

    @Test fun `findings without a search are sent back and the searched ones count`() {
        var reply = ""
        val early = mutableListOf<String>()
        live({ read, write, _ ->
            read(); write("""{"setupComplete":{}}"""); read()
            write(call(1, "a similar product", website = ""))
            reply = read()
            write(grounding) // Links alone don't make the first, remembered list a searched one.
            write("""{"serverContent":{"modelTurn":{"parts":[]}}}""")
            write(call(2, "this product"))
            read()
        }) { client, _ ->
            val found = client.searchLive(onText = early::add)
            assertTrue(found.text, "this product" in found.text && "list 2" in found.text)
            assertEquals("only what was searched is worth judging", listOf(found.text), early)
            assertEquals(listOf("vidal.ru"), found.pages.map { it.title })
        }
        assertTrue(reply, "toolResponse" in reply && "Use Google Search now" in reply)
    }

    @Test fun `a live model that never searches is taken for memory`() = live({ read, write, _ ->
        read(); write("""{"setupComplete":{}}"""); read()
        write(call(1, "this product", website = ""))
        assertTrue("sent back", "Use Google Search now" in read())
        write(call(2, "this product", website = ""))
        assertTrue("not a second time", "Saved" in read())
        write(done)
    }) { client, _ ->
        val found = client.searchLive()
        assertTrue("list 2" in found.text)
        assertEquals(emptyList<WebPage>(), found.pages)
    }

    @Test fun `a website that Google knows nothing of doesn't count`() = live({ read, write, _ ->
        read(); write("""{"setupComplete":{}}"""); read()
        write(call(1, "this product"))
        assertTrue("Saved" in read())
        write(done) // No word of a search.
        assertTrue("Use Google Search now" in read())
        write(grounding); write(done)
    }) { client, _ ->
        val found = client.searchLive()
        assertTrue("list 1" in found.text)
        assertEquals("the pages came after the list", emptyList<WebPage>(), found.pages)
    }

    @Test fun `the live model is asked again for its pages`() = live({ read, write, _ ->
        read(); write("""{"setupComplete":{}}"""); read()
        write(call(1, "this product")); read()
        write("""{"serverContent":{"groundingMetadata":{"webSearchQueries":["a","b"]}}}"""); write(done) // As seen from Google: searched, but no links.
        assertTrue("one more fact" in read())
        write("""{"serverContent":{"outputTranscription":{"text":"I found it on vidal.ru."}}}""")
        write(grounding)
    }) { client, _ ->
        val found = client.searchLive()
        assertTrue("list 1" in found.text)
        assertEquals(listOf("vidal.ru"), found.pages.map { it.title })
    }

    @Test fun `pages that come after the findings were sent back don't vouch for them`() = live({ read, write, _ ->
        read(); write("""{"setupComplete":{}}"""); read()
        write(call(1, "this product", website = "")); read()
        write(grounding); write(done)
    }) { client, _ ->
        val found = client.searchLive()
        assertTrue("list 1" in found.text)
        assertEquals(emptyList<WebPage>(), found.pages)
    }

    @Test fun `a live model that reads the list aloud is stopped`() = live({ read, write, _ ->
        read(); write("""{"setupComplete":{}}"""); read()
        repeat(4) { write("""{"serverContent":{"outputTranscription":{"text":"sugar, glucose syrup, wheat flour, palm fat, "}}}""") }
        assertTrue("Stop talking" in read())
        write(call(1, "this product")); read()
        write(grounding)
    }) { client, _ ->
        val found = client.searchLive()
        assertTrue("list 1" in found.text)
        assertEquals(1, found.pages.size)
    }

    @Test fun `a spoken answer of the live model is better than none`() = live({ read, write, _ ->
        read(); write("""{"setupComplete":{}}"""); read()
        write("""{"serverContent":{"turnComplete":true}}""")
        assertTrue("it is reminded once", "save_findings" in read())
        write("""{"serverContent":{"outputTranscription":{"text":"Ingredients: sugar, "}}}"""); write(grounding)
        write("""{"serverContent":{"outputTranscription":{"text":"gelatin"},"turnComplete":true,"interactionStatus":"IDLE"}}""")
    }) { client, _ ->
        val found = client.searchLive()
        assertEquals("Ingredients: sugar, gelatin", found.text)
        assertEquals(1, found.pages.size)
    }

    @Test fun `the live model's refusal is told`() = live({ read, _, close -> read(); close(1011, "You exceeded your current quota, secret-key") }) { client, _ ->
        val error = try { client.searchLive(); null } catch (e: AiException) { e }
        assertEquals(AiError.LIMIT, error?.error)
        assertEquals("1011: You exceeded your current quota, ...", error?.detail)
    }

    @Test fun `the live model can look into doubtful ingredients too`() = live({ read, write, _ ->
        val setup = read()
        assertTrue(setup, "\"findings\"" in setup && "This product:" in setup && "Brand and full name" !in setup)
        write("""{"setupComplete":{}}"""); read()
        write("""{"toolCall":{"functionCalls":[{"id":"1","name":"save_findings","args":{"findings":"1. In general: rapeseed oil","website":"efsa"}}]}}"""); read()
        write(grounding)
    }) { client, _ -> assertEquals("Findings: 1. In general: rapeseed oil", client.searchLive(Question.DOUBTS).text) }

    @Test fun `doubtful ingredients are judged by their number`() {
        val request = AiPrompt.doubtsRequest("Cadburys  Freddo", "Milk, sugar, E442,\nE476", listOf("E442", "E471 Mono- and diglycerides"), Vegetarian.VEGETARIAN)
        assertEquals("Product: Cadburys Freddo\nThe package has a vegetarian mark.\nIngredient list: Milk, sugar, E442, E476\nDoubtful ingredients:\n1. E442\n2. E471 Mono- and diglycerides", request)
        val judged = """{"ingredients":[{"number":1,"about":"GENERAL","status":"HALAL","reason":"From rapeseed oil — no alcohol [1]."},{"number":2,"about":"PRODUCT","status":"MUSHBOOH","reason":"Not stated."}],"explanation":"One is clear."}"""
        status = 200; reply = stream("""{"candidates":[{"content":{"parts":[{"text":${JsonPrimitive(judged)}}]}}]}""")
        val findings = "1. In general: rapeseed oil"
        val read = runBlocking { client.judgeDoubts(Provider.GEMINI, Provider.GEMINI.recommendedModel, "secret-key", Madhab.HANAFI, Language.RU, request, findings) }
        assertEquals(setOf(0, 1), read.findings.keys)
        assertEquals(Status.HALAL, read.findings.getValue(0).status)
        assertFalse(read.findings.getValue(0).aboutProduct)
        assertTrue(read.findings.getValue(0).reason, read.findings.getValue(0).reason.startsWith("From rapeseed oil, no alcohol"))
        assertTrue(read.findings.getValue(1).aboutProduct)
        assertTrue("no second search", "googleSearch" !in lastBody && "responseSchema" in lastBody && "in Russian" in lastBody)
    }

    @Test fun `the name arrives before the rest so the record can be looked up early`() {
        val start = "{\"ingredients_text\":\"\",\"readable\":false,\"product_name\":\"Freddo \\\"mini\\\"\","
        assertEquals(null, AiPrompt.ingredientsSoFar(start + "\"brand\":\"Cadb")!!.name)
        assertEquals("Freddo \"mini\"" to "Cadburys", AiPrompt.ingredientsSoFar(start + "\"brand\":\"Cadburys\"")!!.name)
        assertTrue("the list comes first in the reply", AiPrompt.schema.toString().run { indexOf("\"ingredients_text\"") < indexOf("\"product_name\"") })
    }

    @Test fun `what a model refused once is remembered for the next start`() {
        val learned = mutableMapOf<String, Int>()
        val model = Provider.GEMINI.recommendedModel
        fun client(known: Map<String, Int>) = AiClient(OkHttpClient(), pauses = emptyList(), plainer = known, onPlainer = { id, level -> learned[id] = level }, together = false) { "http://127.0.0.1:${server.address.port}" }
        first += 400 to """{"error":{"code":400,"message":"The specified schema produces a constraint that has too many states."}}"""
        status = 200; reply = goodReplies.getValue(Provider.GEMINI)
        runBlocking { client(emptyMap()).ask(Provider.GEMINI, model, "k", Madhab.HANAFI, Language.EN, "Check", null) }
        assertEquals(mapOf(model.id to 1), learned)
        bodies.clear()
        runBlocking { client(learned.toMap()).ask(Provider.GEMINI, model, "k", Madhab.HANAFI, Language.EN, "Check", null) }
        assertEquals("no wasted first try", 1, bodies.size)
        assertFalse("responseSchema" in lastBody)
    }

    @Test fun `a product database that hangs can't hold up the answer`() {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { silent -> // Takes the request and never answers.
            val address = "http://127.0.0.1:${silent.localPort}"
            val start = System.nanoTime()
            val found = runBlocking {
                withTimeoutOrNull(300) { OpenFoodFacts(OkHttpClient(), address, address).search("Freddo", "Cadbury", Language.EN) }
                    ?: withTimeoutOrNull(300) { OpenFoodFacts(OkHttpClient(), address, address).find("5000159461122", Language.EN) }
            }
            assertEquals(null, found)
            assertTrue("gave up in time", System.nanoTime() - start < 3_000_000_000)
        }
    }

    @Test fun `lists the models of a key`() {
        status = 200; reply = """{"models":[{"name":"models/gemini-3.5-flash-lite","displayName":"Gemini 3.5 Flash-Lite","supportedGenerationMethods":["generateContent"]}]}"""
        assertEquals(listOf("gemini-3.5-flash-lite"), runBlocking { client.models(Provider.GEMINI, "k") }.map { it.id })
        assertEquals("/models?pageSize=1000", lastPath)
        status = 400; reply = """{"error":{"code":400,"message":"API key not valid.","details":[{"reason":"API_KEY_INVALID"}]}}"""
        assertEquals(AiError.INVALID_KEY, try { runBlocking { client.models(Provider.GEMINI, "k") }; null } catch (e: AiException) { e.error })
    }

    @Test fun `no prompt has stray indents`() {
        val texts = listOf(AiPrompt.system(Madhab.HANAFI, Language.EN), AiPrompt.webSystem(Madhab.HANAFI, Language.EN), AiPrompt.webSystem(Madhab.HANAFI, Language.EN, notes = false))
        for (text in texts) {
            assertTrue(text.startsWith("You check products"))
            assertTrue(text, text.lines().none { it.startsWith("    ") })
            assertTrue("Hanafi school: from the sea" in text && "MUSHBOOH: could be halal" in text)
        }
        assertTrue(AiPrompt.doubtsJudge(Madhab.HANAFI, Language.EN).run { lines().none { it.startsWith("    ") } && "MUSHBOOH: could be halal" in this })
        for (question in Question.entries) assertTrue(AiPrompt.lookUpSystem(question).lines().none { it.startsWith("    ") })
    }

    @Test fun `small gaps in a free-form reply are filled with care`() {
        val read = AiPrompt.parse("```json\n{\"ingredients_text\":\"Water, gelatin\",\"flagged\":[{\"name\":\"gelatin\"}]}\n```")
        assertTrue(read.readable)
        assertEquals(null, read.verdict)
        assertEquals(Status.MUSHBOOH, read.flagged.single().status)
        assertFalse(read.certificateVisible)
        assertEquals(AiError.BAD_REPLY, errorOf(200, stream("""{"type":"content_block_delta","delta":{"type":"text_delta","text":"{}"}}""")))
    }

    @Test fun `a key with odd characters is reported without being quoted`() {
        try {
            runBlocking { client.models(Provider.CLAUDE, "bad\nkey") }
            fail()
        } catch (e: AiException) {
            assertEquals(AiError.INVALID_KEY, e.error)
            assertFalse("key" in e.toString().lowercase().replace("invalid_key", ""))
        }
    }

    @Test fun `prompt names the madhab and the language`() {
        val prompt = AiPrompt.system(Madhab.SHAFII, Language.KK)
        assertTrue("Shafi'i" in prompt && "Kazakh" in prompt)
    }

    @Test fun `reads an Open Food Facts record`() {
        val product = OpenFoodFacts.parse(
            "3017620422003",
            """{"product":{"product_name":"Nutella","product_name_ru":"","brands":"Ferrero, Nutella","ingredients_text":"sugar, lecithins (SOYA)","ingredients_text_en":"sugar, lecithins (SOYA)",
                "additives_tags":["en:e322","en:e322i"],"labels_tags":["en:vegetarian","en:halal"]},"status":"success"}""",
            Language.RU,
        )!!
        assertEquals("Nutella", product.name)
        assertEquals("Ferrero", product.brand)
        assertEquals(listOf("E322"), product.codes)
        assertTrue(product.halalLabel)
        assertEquals(Vegetarian.VEGETARIAN, product.vegetarian)
        assertEquals(null, OpenFoodFacts.parse("1", """{"status":"failure"}""", Language.EN))
        fun mark(vararg labels: String) = OpenFoodFacts.parse("1", """{"product":{"labels_tags":[${labels.joinToString { "\"$it\"" }}]}}""", Language.EN)!!.vegetarian
        assertEquals(Vegetarian.VEGAN, mark("en:v-label-international-vegan"))
        assertEquals(Vegetarian.VEGETARIAN, mark("da:dansk-vegetarisk-forening", "en:organic"))
        assertEquals(Vegetarian.VEGETARIAN, mark("en:vegetarian-society-approved"))
        assertEquals("not a vegetarian label", null, mark("en:non-vegetarian", "en:green-dot", "en:100-vegetable", "en:without-vegetable-oils"))
        assertEquals("halal labels are read the same way", false, OpenFoodFacts.parse("1", """{"product":{"labels_tags":["en:non-halal"]}}""", Language.EN)!!.halalLabel)
    }

    @Test fun `a product found by name must name every word`() {
        val records = listOf("Our Lighter Mature Cheddar Cathedral City", "Cathedral City Extra Mature Cheddar", "Our Mature Cheddar Cathedral City", "Mild Cheddar Tesco")
        assertEquals("the closest one", "Our Mature Cheddar Cathedral City", OpenFoodFacts.best("Mature Cheddar", "Cathedral City", records) { it })
        assertEquals(null, OpenFoodFacts.best("Red Leicester", "Cathedral City", records) { it })
        assertEquals("another brand is another product", null, OpenFoodFacts.best("Mature Cheddar", "Tesco", records) { it })
        assertEquals("a spelling slip", "Сыр Киприно Российский", OpenFoodFacts.best("Сыр Российкий", "Киприно", listOf("Сыр Киприно Российский")) { it })
        assertEquals("a brand alone is too little", null, OpenFoodFacts.best("", "Cathedral City", records) { it })
        assertEquals("weights don't count", "Beyaz Peynir Pınar", OpenFoodFacts.best("Beyaz Peynir 500 g", "Pinar", listOf("Beyaz Krem Peynir Pınar", "Beyaz Peynir Pınar")) { it })
    }
}
