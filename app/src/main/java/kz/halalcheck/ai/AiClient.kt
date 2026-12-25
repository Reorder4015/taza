package kz.halalcheck.ai

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kz.halalcheck.data.AiAnswer
import kz.halalcheck.data.AiRuling
import kz.halalcheck.data.DoubtAnswer
import kz.halalcheck.data.Language
import kz.halalcheck.data.Madhab
import kz.halalcheck.data.WebAnswer
import kz.halalcheck.data.WebPage
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink
import okio.BufferedSource
import okio.ByteString

enum class AiError { NO_KEY, INVALID_KEY, NO_INTERNET, LIMIT, MODEL_MISSING, REFUSED, BAD_REPLY, REJECTED, SERVER }

/** [detail] is the provider's own explanation, with the key taken out, for the cases where ours would only be a guess. */
class AiException(val error: AiError, val detail: String? = null) : Exception(error.name)

/** What a look-up brought: the model's plain words, and the web pages behind them. No pages means it came from memory. */
class Findings(val text: String, val pages: List<WebPage>, val suggestions: String?)

/** Calls the chosen provider over plain HTTPS. The key goes into a request header and nowhere else. */
class AiClient(
    http: OkHttpClient,
    /** How long to wait before asking an overloaded service again, in milliseconds. */
    private val pauses: List<Long> = listOf(1_000, 3_000),
    /** How much has to be left out of a request before a model takes it, by model id. */
    plainer: Map<String, Int> = emptyMap(),
    /** Hears about a new entry for [plainer], so that the next start of the app doesn't run into the same refusal. */
    private val onPlainer: (String, Int) -> Unit = { _, _ -> },
    /**
     * How long the first words of an answer may take before another free model is asked as well, in milliseconds. That is
     * for a model nothing is known about yet, see [patienceWith].
     */
    private val patience: Long = 1_600,
    /** How long an answer that has begun may pause before another free model is asked as well, in milliseconds. */
    private val pause: Long = 1_500,
    /** Whether every question goes to both quick models at once. */
    private val together: Boolean = true,
    /** How long both of them may keep silent before they are asked again, in milliseconds. */
    private val silence: Long = 3_000,
    /** Hears how a check went, for finding faults: times, counts and refusals. Never the key, the product or the answer. */
    private val trace: (String) -> Unit = { },
    private val baseUrl: (Provider) -> String = Provider::baseUrl,
) {

    private val plainer = ConcurrentHashMap(plainer)

    /** How many times the last [ask] had to wait because the service was overloaded. */
    @Volatile var waits = 0
        private set

    /** The model that gave the last answer. Not the chosen one if that was overloaded. */
    @Volatile var answeredBy: AiModel? = null
        private set

    /** When a model was last found overloaded, by its id. For a while the others are asked first. */
    private val overloaded = ConcurrentHashMap<String, Long>()

    /** The quick model that gave the last answer, by its id. It is asked first next time. */
    @Volatile private var quickest: String? = null

    /** How long the last few answers took to begin after the request was out, in milliseconds, by model id. */
    private val starts = ConcurrentHashMap<String, List<Long>>()

    /** A model gets half as much time again as it usually needs. More would be waiting in vain, less would ask twice for nothing. */
    private fun patienceWith(model: AiModel): Long {
        val usual = starts[model.id]?.takeIf { it.size >= 3 }?.sorted() ?: return patience
        return (usual[usual.size / 2] * 3 / 2).coerceIn(patience / 2, patience * 2)
    }

    private val http = http.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .build()

    /**
     * [jpeg] is base64 without line breaks, or null for a text-only question. The reply is streamed, and
     * [onProgress] hears about the ingredient list as it grows, in the caller's context.
     */
    suspend fun ask(
        provider: Provider, model: AiModel, key: String, madhab: Madhab, language: Language, request: String, jpeg: String?,
        onProgress: (AiPrompt.Progress) -> Unit = {},
    ): AiAnswer = coroutineScope {
        waits = 0
        val progress = Channel<AiPrompt.Progress>(Channel.CONFLATED)
        val listener = launch { for (step in progress) onProgress(step) }
        val text = try {
            complete(provider, model, key, AiPrompt.system(madhab, language), AiPrompt.schema, request, jpeg) { AiPrompt.ingredientsSoFar(it)?.let { read -> progress.trySend(read.copy(answer = AiPrompt.answerSoFar(it))) } }
        } finally {
            progress.close()
        }
        listener.join()
        try {
            AiPrompt.parse(text)
        } catch (_: Exception) {
            throw AiException(AiError.BAD_REPLY)
        }
    }

    /** Asks about one ingredient the user searched for. Only the typed words are sent. */
    suspend fun askIngredient(provider: Provider, model: AiModel, key: String, madhab: Madhab, language: Language, query: String): AiRuling {
        val text = complete(provider, model, key, AiPrompt.ingredientSystem(madhab, language), AiPrompt.ingredientSchema, AiPrompt.ingredientRequest(query), null)
        return try {
            AiPrompt.parseIngredient(text)
        } catch (_: Exception) {
            throw AiException(AiError.BAD_REPLY)
        }
    }

    /**
     * Asks the chosen model, and if that is overloaded, used up or slow, the provider's other free ones. The two
     * quick ones are asked at once. [onText] hears the reply as it grows.
     */
    private suspend fun complete(
        provider: Provider, model: AiModel, key: String, system: String, schema: JsonObject?, request: String, jpeg: String?, web: WebPages? = null, onText: ((String) -> Unit)? = null,
    ): String {
        suspend fun ask(pauses: List<Long>, plain: Boolean = false) =
            insist(provider, model, key, system, schema, request, jpeg, web, pauses, plain, onSent = { }, onText).also { answeredBy = model }

        // A search has other ways to fall back on, so it doesn't wait as long.
        if (web != null) return ask(pauses.take(1))
        val backups = provider.backupsFor(model)
        if (backups.isEmpty()) return ask(pauses)

        val now = System.nanoTime()
        val together = together && model.strength == Strength.FASTEST
        val everyone = (listOf(model) + backups).sortedByDescending { together && it.id == quickest }
        val (tired, fresh) = everyone.partition { candidate -> overloaded[candidate.id]?.let { now - it < TIRED_FOR } == true }
        val reason = try {
            return withContext(Dispatchers.Default) {
                race(fresh + tired, model, together, { onText?.invoke(it) }) { candidate, onSent, onWords ->
                    insist(provider, candidate, key, system, schema, request, jpeg, null, emptyList(), false, onSent, onWords)
                }
            }
        } catch (e: Exhausted) {
            e.reason
        }
        if (reason.error != AiError.SERVER || pauses.isEmpty()) throw reason
        delay(pauses.last())
        return try { ask(emptyList(), plain = true) } catch (e: AiException) { throw if (e.error == AiError.NO_INTERNET) e else reason }
    }

    /** Every model was asked and none could answer. */
    private class Exhausted(val reason: AiException) : Exception()

    private sealed interface News {
        /** The whole request is on its way, photo and all. It took [upload] nanoseconds. */
        class Sent(val runner: Int, val upload: Long) : News
        class Words(val runner: Int, val text: String) : News
        class Finished(val runner: Int, val text: String) : News
        class Gave(val runner: Int, val problem: AiException) : News
    }

    /**
     * Asks the [candidates] one after the other, each at once when the one before gives up. If the first words are slow to
     * come, the next quick model is asked as well without calling off the first, and whoever speaks first gives the
     * answer. The clock starts when the request is out, so a slow connection isn't made slower by a second photo.
     *
     * [together] doesn't wait for that: the next quick model is asked as soon as the first request is out, and if both
     * keep silent, they are asked again. Measured with a free key on 25 December 2026: the same model takes 1.0 to 5.0 s
     * to begin, and now and then a request gets no answer at all while the next one is answered as usual.
     *
     * An answer that has begun can also get stuck. Then whoever else is done counts, and if nobody else was asked, the
     * next quick model is. [onText] keeps hearing the one that spoke first, so that nothing on the screen starts over.
     */
    @OptIn(ExperimentalCoroutinesApi::class) // For onTimeout.
    private suspend fun race(
        candidates: List<AiModel>, chosen: AiModel, together: Boolean, onText: (String) -> Unit, ask: suspend (AiModel, onSent: (Long) -> Unit, onText: (String) -> Unit) -> String,
    ): String = coroutineScope {
        val news = Channel<News>(Channel.UNLIMITED)
        val line = ArrayDeque(candidates)
        val asked = mutableListOf<AiModel>()
        val jobs = mutableListOf<Job>()
        val gaveUp = mutableSetOf<AiModel>()
        var speaker: Int? = null
        var stuck = false
        /** A finished answer that is only needed if the speaker doesn't make it. */
        var spare: News.Finished? = null
        var first: AiException? = null
        var waiting = 0
        var again = 0
        var deadline: Long? = null
        fun start(model: AiModel) {
            val runner = asked.size
            asked += model
            waiting++
            deadline = null
            jobs += launch {
                try {
                    news.trySend(News.Finished(runner, ask(model, { news.trySend(News.Sent(runner, it)) }, { news.trySend(News.Words(runner, it)) })))
                } catch (e: AiException) {
                    news.trySend(News.Gave(runner, e))
                }
            }
        }
        /** Someone who picked a stronger model wants its answer, even if it takes longer. */
        fun nextIsQuick() = chosen.strength == Strength.FASTEST && line.firstOrNull()?.strength == Strength.FASTEST
        /** Who can be asked a second time: a quick model that hasn't said no, the one asked last first. */
        fun oneMoreTime() = if (together && again < 2) asked.filter { it.strength == Strength.FASTEST && it !in gaveUp }.distinct().reversed().let { it.getOrNull(again) ?: it.firstOrNull() } else null
        fun callOffTheOthers(runner: Int) {
            answeredBy = asked[runner]
            jobs.forEachIndexed { i, job ->
                if (i == runner) return@forEachIndexed
                // It had a head start and still lost, so the next question goes to someone else first.
                if (!together && job.isActive && i < runner) { overloaded[asked[i].id] = System.nanoTime(); waits++ }
                job.cancel()
            }
        }
        var answer: String? = null
        fun take(finished: News.Finished) {
            callOffTheOthers(finished.runner)
            if (together) quickest = asked[finished.runner].id
            answer = finished.text
        }
        start(line.removeFirst())
        while (answer == null) {
            val limit = deadline?.takeIf { together || nextIsQuick() || speaker != null && (waiting > 1 || spare != null) }
            val item = select {
                news.onReceive { it }
                if (limit != null) onTimeout((limit - System.nanoTime()) / 1_000_000) { null }
            }
            when (item) {
                null -> {
                    deadline = null
                    val talking = speaker
                    val reserve = spare
                    val repeat = oneMoreTime()
                    if (talking != null) stuck = true
                    when {
                        talking != null && reserve != null -> { trace("${asked[talking].id} got stuck, ${asked[reserve.runner].id} is done"); take(reserve) }
                        nextIsQuick() && (talking == null || waiting == 1) -> {
                            if (talking != null || !together) trace("${asked[talking ?: asked.lastIndex].id} ${if (talking == null) "is slow to begin" else "got stuck"}, asking ${line.first().id} too")
                            start(line.removeFirst())
                        }
                        repeat != null -> { again++; trace("${if (talking == null) "Nobody has begun" else "${asked[talking].id} got stuck"}, asking ${repeat.id} again"); start(repeat) }
                        talking == null && line.isNotEmpty() -> start(line.removeFirst())
                        talking == null -> { jobs.forEach { it.cancel() }; throw Exhausted(first ?: AiException(AiError.SERVER, "${chosen.label}: no answer")) }
                    }
                }
                is News.Sent -> if (speaker == null) deadline = System.nanoTime() + when {
                    !together -> patienceWith(asked[item.runner]) * 1_000_000 + item.upload
                    nextIsQuick() -> 0
                    oneMoreTime() != null -> silence * 1_000_000
                    else -> silence * 5_000_000
                }
                is News.Words -> {
                    if (speaker == null) {
                        speaker = item.runner
                        answeredBy = asked[item.runner]
                        // Asked together, the others go on as a reserve.
                        if (!together) callOffTheOthers(item.runner)
                    }
                    if (speaker == item.runner) {
                        stuck = false
                        deadline = System.nanoTime() + pause * 1_000_000
                        onText(item.text)
                    }
                }
                is News.Finished -> if (speaker == null || speaker == item.runner || stuck) take(item) else {
                    waiting--
                    spare = item
                }
                is News.Gave -> {
                    val e = item.problem
                    val model = asked[item.runner]
                    gaveUp += model
                    waiting--
                    val reserve = spare
                    if (speaker == item.runner && reserve != null) {
                        take(reserve)
                        continue
                    }
                    if (speaker != null && waiting > 0) {
                        // Someone else may still make it, so the word is free again.
                        if (speaker == item.runner) { speaker = null; stuck = false }
                        continue
                    }
                    if (e.error == AiError.SERVER) overloaded[model.id] = System.nanoTime()
                    // What a backup stumbles over, such as being gone, says nothing about the chosen model.
                    val goOn = e.error == AiError.SERVER || e.error == AiError.LIMIT || model != chosen && e.error != AiError.NO_INTERNET && e.error != AiError.INVALID_KEY
                    if (speaker != null || !goOn) {
                        jobs.forEach { it.cancel() }
                        throw e
                    }
                    if (model == chosen || first == null) first = e
                    if (e.error == AiError.SERVER && (waiting == 0 || !together)) waits++
                    when {
                        // While another quick one is at it, the slower ones aren't bothered.
                        line.isNotEmpty() -> if (waiting == 0 || nextIsQuick() || !together) start(line.removeFirst())
                        waiting == 0 -> throw Exhausted(first ?: e)
                    }
                }
            }
        }
        answer!!
    }

    /**
     * Asks one model, and again where that can help: an overloaded service gets a little time, and a service that turns
     * the request down is asked without the enforced reply format, because how complex a format may be is nowhere written
     * down and can change. Then the format is described in the instructions, and the parser checks what comes back. That
     * is also how a [plain] request starts. Without a [schema] the reply is plain text.
     */
    private suspend fun insist(
        provider: Provider, model: AiModel, key: String, system: String, schema: JsonObject?, request: String, jpeg: String?, web: WebPages?,
        pauses: List<Long>, plain: Boolean, onSent: (Long) -> Unit, onText: ((String) -> Unit)?,
    ): String {
        // 0 is the full request, 1 has the format in words only, 2 also leaves the amount of thinking to the model.
        var level = maxOf(plainer[model.id] ?: 0, if (schema != null && !plain) 0 else 1)
        var rejected = false
        var waited = 0
        while (true) {
            var answering = false
            try {
                val instructions = if (schema == null || level == 0) system else system + "\n\n" + AiPrompt.formatInWords(schema)
                val asked = if (level == 2) model.copy(effort = null) else model
                val text = askOnce(provider, asked, key, instructions, schema.takeIf { level == 0 }, request, jpeg, web, json = schema != null, onSent) { if (onText != null) { answering = true; onText(it) } }
                if (rejected) { plainer[model.id] = level; onPlainer(model.id, level) }
                return text
            } catch (e: AiException) {
                when {
                    // With web search the search itself is the likeliest reason, and the caller has another way then.
                    e.error == AiError.REJECTED && web == null && level < (if (model.effort == null) 1 else 2) -> { level++; rejected = true }
                    e.error == AiError.SERVER && !answering && waited < pauses.size -> {
                        waits++
                        delay(pauses[waited++])
                        // Some services answer a format they can't handle with a server error.
                        if (waited > 1 && waited == pauses.size) level = maxOf(level, 1)
                    }
                    else -> throw e
                }
            }
        }
    }

    private suspend fun askOnce(
        provider: Provider, model: AiModel, key: String, system: String, schema: JsonObject?, request: String, jpeg: String?, web: WebPages?, json: Boolean,
        onSent: (Long) -> Unit, onText: (String) -> Unit,
    ): String {
        val (path, plain) = when (provider) {
            Provider.GEMINI -> "/models/${model.id}:streamGenerateContent?alt=sse" to geminiBody(model, system, request, jpeg, schema, json)
            Provider.CLAUDE -> "/messages" to claudeBody(model, system, request, jpeg, schema)
            Provider.OPENAI, Provider.GROK -> "/responses" to responsesBody(model, system, request, jpeg, schema)
        }
        val body = if (web == null) plain else JsonObject(plain + searchTool(provider))
        val start = System.nanoTime()
        fun passed() = (System.nanoTime() - start) / 1_000_000
        var sent = 0L
        var began = 0L
        try {
            val text = send(provider, key, path, body, { sent = passed(); onSent(it) }) { source ->
                readStream(provider, key, source, web) {
                    if (began == 0L) {
                        began = passed()
                        starts.merge(model.id, listOf(began - sent)) { known, new -> (known + new).takeLast(5) }
                    }
                    onText(it)
                }
            }
            trace("${model.id}: sent after $sent ms, first words after $began ms, all after ${passed()} ms, ${text.length} letters")
            return text
        } catch (e: AiException) {
            trace("${model.id}: sent after $sent ms, failed after ${passed()} ms: ${e.error} ${e.detail.orEmpty()}")
            throw e
        }
    }

    /** The models this key can use right now, the recommended one first. Costs nothing, so it also serves to check a key. */
    suspend fun models(provider: Provider, key: String): List<AiModel> {
        val body = send(provider, key, ModelList.path(provider), null) { it.readUtf8() }
        return try {
            ModelList.parse(provider, body)
        } catch (_: Exception) {
            throw AiException(AiError.BAD_REPLY)
        }
    }

    /**
     * The first step of a deeper search: what the web says, in plain text. See [judgeFindings] and [judgeDoubts] for the
     * second step. If the text is there before the links are, [onText] hears it early.
     */
    suspend fun research(provider: Provider, model: AiModel, key: String, question: Question, request: String, search: WebSearch, onText: (String) -> Unit = { }): Findings {
        val pages = WebPages()
        val system = AiPrompt.lookUpSystem(question, live = search == WebSearch.LIVE)
        val start = System.nanoTime()
        fun passed() = "${(System.nanoTime() - start) / 1_000_000} ms"
        val found = try {
            when (search) {
                WebSearch.MODEL -> Findings(complete(provider, model, key, system, null, request, null, pages), pages.best(), pages.suggestions)
                WebSearch.OLDER -> Findings(complete(provider, Provider.OLDER_SEARCH, key, system, null, request, null, pages), pages.best(), pages.suggestions)
                WebSearch.LIVE -> searchLive(key, question, system, request, pages, onText)
            }
        } catch (e: AiException) {
            trace("$search failed after ${passed()}: ${e.error} ${e.detail.orEmpty()}")
            throw e
        }
        trace("$search answered after ${passed()}: ${found.text.length} letters, ${found.pages.size} pages")
        if (found.text.isBlank()) throw AiException(AiError.BAD_REPLY)
        return found
    }

    /** The second step: what the [findings] mean for the shopper. Without any, it is what the model knows by itself. The pages are for the caller to add. */
    suspend fun judgeFindings(provider: Provider, model: AiModel, key: String, madhab: Madhab, language: Language, request: String, findings: String?): WebAnswer {
        val text = judged(provider, model, key, AiPrompt.webSystem(madhab, language, findings != null), AiPrompt.webSchema, request, findings)
        return try {
            AiPrompt.parseWeb(text).also { trace("Match: ${it.match}") }
        } catch (_: Exception) {
            throw AiException(AiError.BAD_REPLY)
        }
    }

    /** The same for doubtful ingredients. */
    suspend fun judgeDoubts(provider: Provider, model: AiModel, key: String, madhab: Madhab, language: Language, request: String, findings: String?): DoubtAnswer {
        val text = judged(provider, model, key, AiPrompt.doubtsJudge(madhab, language, findings != null), AiPrompt.doubtsSchema, request, findings)
        return try {
            AiPrompt.parseDoubts(text).also { trace("${it.findings.size} of the doubts") }
        } catch (_: Exception) {
            throw AiException(AiError.BAD_REPLY)
        }
    }

    private suspend fun judged(provider: Provider, model: AiModel, key: String, system: String, schema: JsonObject, request: String, findings: String?): String {
        val start = System.nanoTime()
        val text = complete(provider, model, key, system, schema, if (findings == null) request else AiPrompt.notesRequest(request, findings), null)
        trace("${if (findings == null) "Known" else "Judged"} by ${answeredBy?.id} after ${(System.nanoTime() - start) / 1_000_000} ms")
        return text
    }

    /**
     * Asks Google's live model, which may search the web with any key. It only speaks over a WebSocket and only answers
     * aloud, so it hands the list over as the arguments of a function call, and its voice is ignored.
     *
     * It sends the links only when it is done speaking, and it speaks as slowly as a person, so it is told to say no more
     * than a few words. Measured on 25 December 2026: findings after 2 to 6 s and links after 5 to 9 s, where a spoken
     * answer took 25 s. [onText] hears the findings before the links are there.
     *
     * It likes to answer from memory. If it is done and never searched, it is asked once more to search first. If it
     * still doesn't, its findings count as memory, and so do pages that turn up without new findings.
     */
    private suspend fun searchLive(key: String, question: Question, system: String, request: String, web: WebPages, onText: (String) -> Unit): Findings {
        val messages = Channel<JsonObject>(Channel.UNLIMITED)
        val handshake = try {
            Request.Builder().url(baseUrl(Provider.GEMINI).removeSuffix("/v1beta") + LIVE_PATH).header("x-goog-api-key", key).build()
        } catch (_: IllegalArgumentException) {
            throw AiException(AiError.INVALID_KEY)
        }
        val socket = http.newWebSocket(handshake, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { Json.parseToJsonElement(text).jsonObject }.onSuccess(messages::trySend)
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = onMessage(webSocket, bytes.utf8())
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                messages.close(if (code == 1000) null else AiException(closedFor(code, reason), "$code: $reason".replace(key, "...").take(260)))
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                // Not "no internet": another way may still work, and if there is none, that one will say so.
                messages.close(if (response == null) AiException(AiError.SERVER, "Connection lost") else AiException(errorFor(response.code, ""), response.code.toString()))
            }
        })
        val spoken = StringBuilder()
        var findings: String? = null
        /** Google says that it searched, even if there is no link. */
        var searched = false
        /** What it was told already. Everything is said once. */
        val told = mutableSetOf<String>()
        /** The findings came without a search and were asked for once more. */
        var stale = false
        val start = System.nanoTime()
        var deadline = start + LIVE_LIMIT * 1_000_000
        fun say(text: String) = socket.send(buildJsonObject { putJsonObject("realtimeInput") { put("text", text) } }.toString())
        try {
            socket.send(liveSetup(question, system).toString())
            while (findings == null || stale || web.best().isEmpty()) {
                val received = withTimeoutOrNull((deadline - System.nanoTime()) / 1_000_000) { messages.receiveCatching() } ?: break
                val message = received.getOrNull() ?: if (findings != null) break else throw received.exceptionOrNull() ?: AiException(AiError.BAD_REPLY)
                web.collect(message)
                liveTrace(message)?.let { trace("Live after ${(System.nanoTime() - start) / 1_000_000} ms: $it, ${web.best().size} pages") }
                if ("setupComplete" in message) say(request)
                message["toolCall"]?.jsonObject?.get("functionCalls")?.jsonArray?.firstOrNull()?.jsonObject?.let { call ->
                    val given = call["args"] as? JsonObject ?: JsonObject(emptyMap())
                    stale = !AiPrompt.liveSearched(given)
                    findings = AiPrompt.liveNotes(question, given).also { if (!stale) onText(it) }
                    // Only the links can still be missing. They are worth a moment, not more.
                    deadline = minOf(deadline, System.nanoTime() + LINKS_LIMIT * 1_000_000)
                    socket.send(liveReply(call, if (stale && told.add(AiPrompt.LIVE_SEARCH_FIRST)) AiPrompt.LIVE_SEARCH_FIRST else AiPrompt.LIVE_NAME_PAGES).toString())
                }
                val content = message["serverContent"]?.jsonObject ?: continue
                content["outputTranscription"]?.jsonObject?.text("text")?.let(spoken::append)
                // Reading the findings aloud would take half a minute.
                if (findings == null && spoken.length > 100 && told.add(AiPrompt.LIVE_HUSH)) say(AiPrompt.LIVE_HUSH)
                if (content["groundingMetadata"]?.jsonObject?.get("webSearchQueries") != null) searched = true
                val finished = content["turnComplete"]?.jsonPrimitive?.booleanOrNull == true && content.text("interactionStatus") != "IN_PROGRESS"
                if (!finished) continue
                if (findings != null && !searched) stale = true
                val next = if (findings == null) AiPrompt.LIVE_REMINDER else if (stale) AiPrompt.LIVE_SEARCH_FIRST else AiPrompt.LIVE_PAGES_AGAIN
                if (!told.add(next)) break
                deadline = minOf(start + LIVE_LIMIT * 1_000_000, System.nanoTime() + LINKS_LIMIT * 1_000_000)
                // It may also have said "one moment" and stopped there.
                say(next)
            }
        } finally {
            // Closes politely, and at once if the screen was left.
            if (!socket.close(1000, null)) socket.cancel()
        }
        val text = findings ?: spoken.toString().ifBlank { throw AiException(AiError.SERVER, "No answer from ${Provider.LIVE_SEARCH}") }
        return if (stale) Findings(text, emptyList(), null) else Findings(text, web.best(), web.suggestions)
    }

    /** Opens the connection early, so the photo doesn't have to wait for it. Sends neither the key nor any data. */
    suspend fun warmUp(provider: Provider) {
        withContext(Dispatchers.IO) {
            runCatching { http.newCall(Request.Builder().url(baseUrl(provider)).head().build()).execute().close() }
        }
    }

    private suspend fun <T> send(provider: Provider, key: String, path: String, body: JsonObject?, onSent: (Long) -> Unit = { }, read: suspend (BufferedSource) -> T): T = withContext(Dispatchers.IO) {
        val request = try {
            Request.Builder().url(baseUrl(provider) + path).apply {
                when (provider) {
                    Provider.GEMINI -> header("x-goog-api-key", key)
                    Provider.CLAUDE -> header("x-api-key", key).header("anthropic-version", "2026-10-21")
                    Provider.OPENAI, Provider.GROK -> header("Authorization", "Bearer $key")
                }
                // Compression could hold back pieces of a streamed reply.
                if (body != null) header("Accept-Encoding", "identity").post(Upload(body.toString().encodeToByteArray(), onSent))
            }.build()
        } catch (_: IllegalArgumentException) {
            // The pasted key has characters a header can't carry. Don't rethrow: the message would quote the key.
            throw AiException(AiError.INVALID_KEY)
        }
        val call = http.newCall(request)
        // Leaving the screen stops the request at once instead of letting it run on.
        var finished = false
        val watcher = launch { try { awaitCancellation() } finally { if (!finished) call.cancel() } }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val answer = response.body.string()
                    throw AiException(errorFor(response.code, answer), detailOf(response.code, answer, key))
                }
                read(response.body.source())
            }
        } catch (_: IOException) {
            ensureActive()
            throw AiException(AiError.NO_INTERNET)
        } finally {
            finished = true
            watcher.cancel()
        }
    }

    /** Collects the text of a server-sent event stream. All four providers send one JSON object per "data:" line. */
    private suspend fun readStream(provider: Provider, key: String, source: BufferedSource, web: WebPages?, onText: (String) -> Unit): String {
        val text = StringBuilder()
        while (true) {
            val line = source.readUtf8Line() ?: break
            currentCoroutineContext().ensureActive()
            if (!line.startsWith("data:")) continue
            val event = try {
                Json.parseToJsonElement(line.substring(5)).jsonObject
            } catch (_: Exception) {
                continue // Such as "[DONE]".
            }
            web?.collect(event)
            val piece = when (provider) {
                Provider.GEMINI -> geminiPiece(event, key)
                Provider.CLAUDE -> claudePiece(event)
                Provider.OPENAI, Provider.GROK -> responsesPiece(event)
            }
            if (piece.isNullOrEmpty()) continue
            text.append(piece)
            onText(text.toString())
        }
        return text.toString()
    }

    /** Tells how long it took to get the request out, in nanoseconds. */
    private class Upload(private val bytes: ByteArray, private val onSent: (Long) -> Unit) : RequestBody() {
        override fun contentType() = JSON
        override fun contentLength() = bytes.size.toLong()
        override fun writeTo(sink: BufferedSink) {
            val start = System.nanoTime()
            sink.write(bytes)
            sink.flush()
            onSent(System.nanoTime() - start)
        }
    }

    companion object {
        private val JSON = "application/json".toMediaType()

        internal fun errorFor(code: Int, body: String): AiError {
            val text = body.lowercase()
            // Gemini and xAI answer 400, not 401, to a wrong key.
            val keyComplaint = "api_key_invalid" in text || "api key" in text && ("incorrect" in text || "not valid" in text || "invalid" in text)
            val moneyComplaint = "credit" in text || "billing" in text || "quota" in text
            return when {
                code == 401 || code == 400 && keyComplaint -> AiError.INVALID_KEY
                code == 402 || code == 429 || code in 400..403 && moneyComplaint -> AiError.LIMIT
                code == 403 -> AiError.INVALID_KEY
                code == 404 -> AiError.MODEL_MISSING
                // Something is wrong with the request itself. Waiting doesn't help, so it must not look like an outage.
                code in 400..499 && code != 408 -> AiError.REJECTED
                else -> AiError.SERVER
            }
        }

        /** The provider's reason in its own words, such as "400 INVALID_ARGUMENT: ...". Wrong keys need no more words than ours. */
        internal fun detailOf(code: Int, body: String, key: String): String? {
            if (errorFor(code, body) == AiError.INVALID_KEY && code != 403) return null
            val error = runCatching { Json.parseToJsonElement(body).jsonObject["error"] }.getOrNull()
            val fields = error as? JsonObject
            val message = (fields?.get("message") ?: error as? JsonPrimitive)?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            val name = (fields?.get("status") ?: fields?.get("type"))?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            val text = "$code $name".trim() + if (message.isBlank()) "" else ": " + message.replace(Regex("\\s+"), " ").trim()
            return text.replace(key, "...").take(260)
        }

        /** WebSocket close codes are coarse, so the reason has to tell. Google puts the name of its error there. */
        internal fun closedFor(code: Int, reason: String): AiError {
            val text = reason.lowercase()
            return when {
                "quota" in text || "exhausted" in text || "billing" in text || "credit" in text -> AiError.LIMIT
                "api key" in text || "api_key" in text || "unregistered callers" in text -> AiError.INVALID_KEY
                "not found" in text || "not supported" in text || "permission" in text -> AiError.MODEL_MISSING
                code == 1007 || code == 1008 -> AiError.REJECTED
                else -> AiError.SERVER
            }
        }

        internal fun liveSetup(question: Question, system: String) = buildJsonObject {
            putJsonObject("setup") {
                put("model", "models/" + Provider.LIVE_SEARCH)
                putJsonObject("generationConfig") { putJsonArray("responseModalities") { add("AUDIO") } }
                putJsonObject("outputAudioTranscription") { }
                putJsonObject("systemInstruction") { putJsonArray("parts") { addJsonObject { put("text", system) } } }
                putJsonArray("tools") {
                    addJsonObject { putJsonObject("googleSearch") { } }
                    addJsonObject { putJsonArray("functionDeclarations") { add(AiPrompt.liveFunction(question)) } }
                }
            }
        }

        /** What kind of message this is, for [trace]. Null for plain pieces of speech, of which there are many. */
        private fun liveTrace(message: JsonObject): String? {
            val content = message["serverContent"] as? JsonObject
            val ground = content?.get("groundingMetadata") as? JsonObject
            val args = ((((message["toolCall"] as? JsonObject)?.get("functionCalls") as? JsonArray)?.firstOrNull() as? JsonObject)?.get("args") as? JsonObject)
            val parts = ((content?.get("modelTurn") as? JsonObject)?.get("parts") as? JsonArray).orEmpty().flatMap { (it as? JsonObject)?.keys.orEmpty() }
            val kinds = (message.keys - "serverContent" - "usageMetadata") + content?.keys.orEmpty().filter { it != "modelTurn" && it != "outputTranscription" } + (parts - "inlineData" - "text")
            if (kinds.isEmpty()) return null
            return kinds.joinToString(" ") +
                (if (ground == null) "" else " (${(ground["webSearchQueries"] as? JsonArray)?.size ?: 0} searches, ${(ground["groundingChunks"] as? JsonArray)?.size ?: 0} links, ${ground.keys.joinToString(" ")})") +
                (if (args == null) "" else " (found: ${args.text("found").orEmpty().take(20)}, ${args.values.sumOf { it.toString().length }} letters)")
        }

        private fun liveReply(call: JsonObject, result: String) = buildJsonObject {
            putJsonObject("toolResponse") {
                putJsonArray("functionResponses") {
                    addJsonObject {
                        call["id"]?.let { put("id", it) }
                        call["name"]?.let { put("name", it) }
                        putJsonObject("response") { put("result", result) }
                    }
                }
            }
        }

        /** Each provider's built-in web search. */
        private fun searchTool(provider: Provider) = buildJsonObject {
            putJsonArray("tools") {
                addJsonObject {
                    when (provider) {
                        Provider.GEMINI -> putJsonObject("googleSearch") { }
                        Provider.CLAUDE -> {
                            put("type", "web_search_20260318"); put("name", "web_search"); put("max_uses", 3)
                            putJsonArray("allowed_callers") { add("direct") } // No code execution for a simple look-up.
                        }
                        Provider.OPENAI, Provider.GROK -> put("type", "web_search")
                    }
                }
            }
            if (provider == Provider.OPENAI) putJsonArray("include") { add("web_search_call.action.sources") }
            if (provider == Provider.GROK) putJsonArray("include") { add("no_inline_citations") }
        }

        internal fun geminiBody(model: AiModel, system: String, request: String, jpeg: String?, schema: JsonObject? = AiPrompt.schema, json: Boolean = true) = buildJsonObject {
            putJsonObject("systemInstruction") { putJsonArray("parts") { addJsonObject { put("text", system) } } }
            putJsonArray("contents") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        if (jpeg != null) addJsonObject {
                            putJsonObject("inlineData") { put("mimeType", "image/jpeg"); put("data", jpeg) }
                        }
                        addJsonObject { put("text", request) }
                    }
                }
            }
            putJsonObject("generationConfig") {
                if (json) put("responseMimeType", "application/json")
                if (schema != null) put("responseSchema", AiPrompt.geminiSchema(schema))
                if (model.effort != null) putJsonObject("thinkingConfig") { put("thinkingLevel", model.effort) }
            }
        }

        internal fun claudeBody(model: AiModel, system: String, request: String, jpeg: String?, schema: JsonObject? = AiPrompt.schema) = buildJsonObject {
            put("model", model.id)
            put("stream", true)
            put("max_tokens", MAX_TOKENS)
            put("system", system)
            putJsonObject("output_config") {
                if (model.effort != null) put("effort", model.effort)
                if (schema != null) putJsonObject("format") { put("type", "json_schema"); put("schema", schema) }
            }
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        if (jpeg != null) addJsonObject {
                            put("type", "image")
                            putJsonObject("source") { put("type", "base64"); put("media_type", "image/jpeg"); put("data", jpeg) }
                        }
                        addJsonObject { put("type", "text"); put("text", request) }
                    }
                }
            }
        }

        /** OpenAI and xAI share the Responses API shape. */
        internal fun responsesBody(model: AiModel, system: String, request: String, jpeg: String?, schema: JsonObject? = AiPrompt.schema) = buildJsonObject {
            put("model", model.id)
            put("stream", true)
            put("store", false)
            put("max_output_tokens", MAX_TOKENS)
            if (model.effort != null) putJsonObject("reasoning") { put("effort", model.effort) }
            putJsonArray("input") {
                addJsonObject { put("role", "system"); put("content", system) }
                addJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        if (jpeg != null) addJsonObject {
                            put("type", "input_image")
                            put("image_url", "data:image/jpeg;base64,$jpeg")
                            put("detail", "high")
                        }
                        addJsonObject { put("type", "input_text"); put("text", request) }
                    }
                }
            }
            if (schema != null) putJsonObject("text") {
                putJsonObject("format") {
                    put("type", "json_schema"); put("name", "halal_check"); put("strict", true); put("schema", schema)
                }
            }
        }

        private fun geminiPiece(event: JsonObject, key: String): String? {
            event["error"]?.let {
                val code = it.jsonObject.text("code")?.toIntOrNull() ?: 500
                throw AiException(errorFor(code, it.toString()), detailOf(code, event.toString(), key))
            }
            if (event["promptFeedback"]?.jsonObject?.containsKey("blockReason") == true) throw AiException(AiError.REFUSED)
            return event["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject?.get("parts")?.jsonArray?.map { it.jsonObject }
                ?.filter { it["thought"]?.jsonPrimitive?.boolean != true }
                ?.mapNotNull { it.text("text") }?.joinToString("")
        }

        private fun claudePiece(event: JsonObject): String? {
            val delta = event["delta"]?.jsonObject
            when (event.text("type")) {
                "content_block_delta" -> if (delta?.text("type") == "text_delta") return delta.text("text")
                "message_delta" -> if (delta?.text("stop_reason") == "refusal") throw AiException(AiError.REFUSED)
                "error" -> throw AiException(AiError.SERVER)
            }
            return null
        }

        private fun responsesPiece(event: JsonObject): String? = when (event.text("type")) {
            "response.output_text.delta" -> event.text("delta")
            "response.refusal.delta", "response.refusal.done" -> throw AiException(AiError.REFUSED)
            "response.failed", "error" -> throw AiException(AiError.SERVER)
            else -> null
        }

        private fun Map<String, JsonElement>.text(key: String) = get(key)?.jsonPrimitive?.contentOrNull

        private const val LIVE_PATH = "/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        /** In milliseconds. */
        private const val LIVE_LIMIT = 30_000L
        private const val LINKS_LIMIT = 12_000L

        /** How long an overloaded model is asked last, in nanoseconds. */
        private const val TIRED_FOR = 120_000_000_000L

        /** Room for thinking plus a long ingredient list. */
        private const val MAX_TOKENS = 8000
    }
}
