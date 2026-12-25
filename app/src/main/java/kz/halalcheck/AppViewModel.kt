package kz.halalcheck

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kz.halalcheck.ai.AiClient
import kz.halalcheck.ai.AiError
import kz.halalcheck.ai.AiException
import kz.halalcheck.ai.AiModel
import kz.halalcheck.ai.AiPrompt
import kz.halalcheck.ai.Findings
import kz.halalcheck.ai.Provider
import kz.halalcheck.ai.Question
import kz.halalcheck.ai.WebSearch
import kz.halalcheck.data.AiAnswer
import kz.halalcheck.data.Analyzer
import kz.halalcheck.data.Database
import kz.halalcheck.data.DoubtAnswer
import kz.halalcheck.data.Entry
import kz.halalcheck.data.Item
import kz.halalcheck.data.Judge
import kz.halalcheck.data.Language
import kz.halalcheck.data.Madhab
import kz.halalcheck.data.Match
import kz.halalcheck.data.Offer
import kz.halalcheck.data.Report
import kz.halalcheck.data.Status
import kz.halalcheck.data.Verdict
import kz.halalcheck.data.WebAnswer
import kz.halalcheck.data.title
import kz.halalcheck.net.OpenFoodFacts
import kz.halalcheck.net.PhotoPrep
import kz.halalcheck.net.Product
import kz.halalcheck.widget.updateWidgets

enum class ScanMode { BARCODE, PHOTO }

sealed interface Screen {
    data object Home : Screen
    data class Scan(val mode: ScanMode) : Screen
    data object Result : Screen
    data object Settings : Screen
    data object Ai : Screen
    data object About : Screen
    /** Every E-number in one list. */
    data object Numbers : Screen
}

sealed interface ScanState {
    /**
     * [read] is the ingredient list so far, while a model is still reading the photo.
     * [web] names the product while its ingredients are searched for on the internet.
     */
    data class Loading(val mode: ScanMode, val read: AiPrompt.Progress? = null, val web: String? = null) : ScanState
    /** [searched] when AI has looked for it on the internet too, and [problem] if it couldn't. */
    data class NotFound(val product: Product?, val barcode: String, val searched: Boolean = false, val problem: SearchProblem? = null) : ScanState
    /**
     * [ai] is set when a model had its say, and [pending] while something can still be added to this first answer. For a
     * photo, [product] is its online record, and [found] says how it was found.
     */
    data class Done(
        val report: Report,
        val mode: ScanMode,
        val product: Product? = null,
        val ai: AiRun? = null,
        val pending: Pending? = null,
        val found: Found? = null,
        /** What the model read in the photo. A deeper search starts from it. */
        val photo: AiAnswer? = null,
        /** The product's name when its ingredients are unknown, so that they can be searched for. */
        val unknown: String? = null,
        /** The deeper search that is running now. */
        val searching: Question? = null,
        /** What the model already knows while it searches: an ingredient or a product, and what it says about it. Nothing has confirmed it. */
        val known: List<Pair<String, String>> = emptyList(),
        /** The last deeper search that came to an end, with or without an answer. */
        val searched: Question? = null,
        /** Set when the ingredients came from the internet or the model's memory, not from the package. */
        val web: WebAnswer? = null,
        /** Set when the doubtful ingredients were looked into. */
        val doubts: DoubtAnswer? = null,
        /** Why the internet search didn't run, if it didn't. */
        val problem: SearchProblem? = null,
    ) : ScanState {
        /** What a deeper search could still find out, or null if there is nothing to ask. */
        val question: Question? get() = when {
            pending != null || searching != null -> null
            unknown != null && web?.pages.isNullOrEmpty() -> Question.INGREDIENTS
            report.open.isNotEmpty() && doubts?.pages.isNullOrEmpty() -> Question.DOUBTS
            else -> null
        }?.takeIf { it != searched || problem != null }
        val name: String get() = unknown ?: report.front?.name?.ifBlank { null } ?: product?.run { listOf(brand, name).filter(String::isNotBlank).distinct().joinToString(" ") }.orEmpty()
    }
    /** [detail] is the AI provider's own explanation, if it gave one. */
    data class Failed(val mode: ScanMode, val error: ScanError, val provider: Provider, val detail: String? = null) : ScanState
}

/** How a photo led to the product's online record: a barcode in the picture, or the name on the package. */
enum class Found { BARCODE, NAME }

/** What a first answer is still waiting for: the rest of the model's reply, or the product's online record. */
enum class Pending { AI, RECORD }

/** Which model answered, and how long the whole check took. [busy] if it had to wait for an overloaded service. */
data class AiRun(val model: AiModel, val seconds: Float, val busy: Boolean)

/** For finding faults in a search: `adb shell setprop log.tag.Taza DEBUG`. Off unless someone turns it on that way. */
private const val LOG = "Taza"

enum class ScanError { NO_KEY, INVALID_KEY, NO_INTERNET, LIMIT, MODEL_MISSING, NO_ANSWER, REJECTED, SERVER, BAD_PHOTO }

sealed interface KeyTest {
    data object Idle : KeyTest
    data object Running : KeyTest
    data object Passed : KeyTest
    data class Failed(val error: ScanError, val detail: String? = null) : KeyTest
}

/** [found] is null when the search itself failed. Otherwise the search worked, and only the model that should judge what it found didn't answer. */
data class SearchProblem(val error: ScanError, val provider: Provider, val detail: String?, val found: Findings? = null)

/**
 * What a deeper search brought back from the internet or from the model's memory, if either knew. [problem] says why the
 * internet couldn't be searched, and [failed] that there wasn't even an answer from memory.
 */
private class LookUp<T>(val answer: T?, val problem: SearchProblem? = null, val failed: Boolean = false)

/** A search the list has no answer for, while the AI is asked about it, or after that went wrong. */
data class Asking(val query: String, val provider: Provider, val error: ScanError? = null, val notFood: Boolean = false, val detail: String? = null) {
    val waiting get() = error == null && !notFood
}

private val CODE = Regex("[eEеЕ]?\\s*\\d{3,4}[a-zA-Z]?")

private val EXAMPLES = listOf("E120", "E471", "gelatin", "whey")

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as HalalApp
    private val settings = app.settings
    private val products by lazy { OpenFoodFacts(app.http) }
    private val ai by lazy { AiClient(app.http, plainer = settings.plainer(), onPlainer = settings::setPlainer, trace = ::trace) }

    var language by mutableStateOf(settings.language)
        private set
    var madhab by mutableStateOf(settings.madhab)
        private set
    var provider by mutableStateOf(settings.provider)
        private set
    var models by mutableStateOf(Provider.entries.associateWith(settings::model))
        private set
    /** What each provider offers. Shorter and older until its list has been loaded with a key. */
    var offers by mutableStateOf(Provider.entries.associateWith(settings::offered))
        private set
    var onboarded by mutableStateOf(settings.onboarded)
        private set
    var noticeAccepted by mutableStateOf(settings.noticeAccepted)
        private set
    var wallpaperColors by mutableStateOf(settings.wallpaperColors)
        private set
    var providersWithKey by mutableStateOf(Provider.entries.filter(settings::hasApiKey).toSet())
        private set

    /** Who reads photos. Null without a key, and then nothing in the app offers a photo check. */
    val aiProvider get() = provider.takeIf { it in providersWithKey } ?: Provider.entries.firstOrNull { it in providersWithKey }

    private var database by mutableStateOf<Database?>(null)
    private var analyzer by mutableStateOf<Analyzer?>(null)
    val query = TextFieldState()
    val results: List<Entry> by derivedStateOf { database?.search(query.text.toString()).orEmpty() }
    val ready get() = database != null
    val numbers get() = database?.numbered.orEmpty()
    /** A few entries to start from while nothing is typed. */
    val examples by derivedStateOf { database?.entries.orEmpty().filter { it.id in EXAMPLES }.sortedBy { EXAMPLES.indexOf(it.id) } }

    private val stack = mutableStateListOf<Screen>(Screen.Home)
    val screen get() = stack.last()
    val canGoBack get() = stack.size > 1
    /** Goes up whenever the search field should take the keyboard. */
    var focusRequests by mutableIntStateOf(0)
        private set

    var scan by mutableStateOf<ScanState>(ScanState.Loading(ScanMode.BARCODE))
        private set
    var keyTest by mutableStateOf<KeyTest>(KeyTest.Idle)
        private set
    /** The entry or ingredient whose details are open. */
    var sheet by mutableStateOf<Item?>(null)
    var asking by mutableStateOf<Asking?>(null)
        private set
    private var askJob: Job? = null
    /** Answers already given in this session, so asking twice costs nothing. Null means "not food". */
    private val answers = HashMap<String, Item?>()
    private var job: Job? = null
    private var lastBarcode: String? = null
    /** The last photo as taken, for trying again. */
    private var lastPhoto: ByteArray? = null
    /** The last product looked up by name alone. */
    private var lastName: String? = null
    /** Ways to search the web that a key was refused, such as Google's own search with a free key, and when that was. Tried again ten minutes later. */
    private val refusedSearches = HashMap<Pair<Provider, WebSearch>, Pair<Long, AiException>>()

    /** What the last search found and nobody has judged yet, with the question it was for. Free searches are few, so none is done twice. */
    private var unjudged: Pair<Any, Findings>? = null
    private var listJob: Job? = null
    private var startedAt = 0L

    init {
        viewModelScope.launch {
            database = app.database.await()
            analyzer = withContext(Dispatchers.Default) { Analyzer(app.database.await()) }
        }
    }

    private fun trace(text: String) {
        if (Log.isLoggable(LOG, Log.DEBUG)) Log.d(LOG, text)
    }

    // Navigation

    fun open(screen: Screen) {
        if (screen == this.screen) return // A quick double tap must not open a page twice.
        sheet = null
        stack += screen
    }

    fun back() {
        if (!canGoBack) return
        sheet = null
        val left = stack.removeAt(stack.lastIndex)
        if (left == Screen.Result) job?.cancel()
        if (left == Screen.Ai) {
            // Back on a failed photo check with a working key: carry on from where it stopped.
            if (keyTest == KeyTest.Passed && screen == Screen.Result) retry()
            keyTest = KeyTest.Idle
        }
    }

    private fun home() {
        job?.cancel()
        sheet = null
        while (canGoBack) stack.removeAt(stack.lastIndex)
    }

    fun show(entry: Entry) {
        sheet = Item(entry.title(language), entry.status(madhab), entry)
    }

    /** "Ask AI" fits a word, not a number (only numbers on the list count), and only if nothing on the list has that very name. */
    fun canAsk(query: String): Boolean {
        val typed = query.trim()
        if (aiProvider == null || typed.count(Char::isLetter) < 2 || CODE.matches(typed)) return false
        return analyzer?.named(typed) == null
    }

    /** Asks the AI about a word the list doesn't know. The answer opens like any entry. */
    fun askAi(query: String) {
        val provider = aiProvider ?: return
        val typed = query.trim()
        val model = models.getValue(provider)
        val remembered = listOf(typed.lowercase(), madhab, language, model.id).joinToString("|")
        if (remembered in answers) {
            val item = answers[remembered]
            asking = if (item == null) Asking(typed, provider, notFood = true) else null
            sheet = item
            return
        }
        askJob?.cancel()
        asking = Asking(typed, provider)
        askJob = viewModelScope.launch {
            val key = settings.apiKey(provider)
            asking = if (key == null) Asking(typed, provider, ScanError.NO_KEY) else try {
                val ruling = ai.askIngredient(provider, model, key, madhab, language, typed)
                if (ruling.product) {
                    // "Nutella" has no ruling of its own. Its ingredients do.
                    asking = null
                    onName(typed)
                    return@launch
                }
                val item = judge().rule(typed, ruling, madhab, language, model.label)
                answers[remembered] = item
                if (item == null) Asking(typed, provider, notFood = true) else {
                    sheet = item
                    null
                }
            } catch (e: AiException) {
                Asking(typed, provider, e.error.toScanError(), detail = e.detail)
            }
        }
    }

    private fun replaceTop(screen: Screen) {
        sheet = null
        stack[stack.lastIndex] = screen
    }

    /** Entry points for the widgets. */
    fun openSearch() {
        home()
        query.clearText()
        focusRequests++
    }

    fun openScan(mode: ScanMode) {
        home()
        startScan(mode)
    }

    fun startScan(mode: ScanMode) {
        lastPhoto = null
        lastName = null
        if (mode == ScanMode.PHOTO && aiProvider == null) {
            scan = ScanState.Failed(mode, ScanError.NO_KEY, provider)
            showResult()
        } else if (screen == Screen.Result || screen is Screen.Scan) {
            replaceTop(Screen.Scan(mode))
            warmUp(mode)
        } else {
            open(Screen.Scan(mode))
            warmUp(mode)
        }
    }

    private fun warmUp(mode: ScanMode) {
        val reader = aiProvider
        if (mode == ScanMode.PHOTO && reader != null) viewModelScope.launch { ai.warmUp(reader) }
    }

    private fun showResult() {
        if (screen == Screen.Result) return
        if (screen is Screen.Scan) replaceTop(Screen.Result) else open(Screen.Result)
    }

    // Settings

    fun choose(language: Language) {
        settings.language = language
        this.language = language
        refreshWidgets()
    }

    fun choose(madhab: Madhab) {
        settings.madhab = madhab
        this.madhab = madhab
    }

    fun choose(provider: Provider) {
        settings.provider = provider
        this.provider = provider
    }

    fun choose(model: AiModel) {
        settings.setModel(provider, model)
        models = models + (provider to model)
    }

    fun useWallpaperColors(on: Boolean) {
        settings.wallpaperColors = on
        wallpaperColors = on
        refreshWidgets()
    }

    private fun refreshWidgets() {
        app.widgetLook.value++
        app.scope.launch { updateWidgets(app) }
    }

    fun acceptNotice() {
        settings.noticeAccepted = true
        noticeAccepted = true
    }

    fun finishOnboarding() {
        settings.onboarded = true
        onboarded = true
        focusRequests++
    }

    // API keys

    fun testKey(provider: Provider, typed: String) {
        val key = typed.trim().ifEmpty { settings.apiKey(provider).orEmpty() }
        if (key.isEmpty() || keyTest == KeyTest.Running) return
        keyTest = KeyTest.Running
        viewModelScope.launch {
            keyTest = try {
                val offered = ai.models(provider, key)
                withContext(Dispatchers.IO) { settings.setApiKey(provider, key) }
                refusedSearches.keys.removeAll { it.first == provider }
                settings.setSearch(provider, null)
                offer(provider, offered)
                providersWithKey = providersWithKey + provider
                choose(provider)
                refreshWidgets() // The widget has a photo button only when there is a key.
                KeyTest.Passed
            } catch (e: AiException) {
                KeyTest.Failed(e.error.toScanError(), e.detail)
            }
        }
    }

    private fun offer(provider: Provider, offered: List<AiModel>) {
        if (offered.isEmpty()) return // Better an older list than none.
        val offer = Offer(offered, System.currentTimeMillis())
        settings.setOffered(provider, offer)
        offers = offers + (provider to offer)
        models = models + (provider to settings.model(provider))
    }

    /** Asks the provider which models it has now, if the last answer is older than [hours]. Costs nothing, and a failure changes nothing. */
    fun refreshModels(provider: Provider, hours: Int) {
        val age = System.currentTimeMillis() - offers.getValue(provider).loadedAt
        if (provider !in providersWithKey || age in 0 until hours * 3_600_000L || listJob?.isActive == true) return
        listJob = viewModelScope.launch {
            quietly { settings.apiKey(provider)?.let { offer(provider, ai.models(provider, it)) } }
        }
    }

    /** The last characters of a saved key, so that its owner can tell which one it is. */
    fun keyEnding(provider: Provider): String = settings.apiKey(provider)?.takeIf { it.length > 12 }?.takeLast(4).orEmpty()

    fun resetKeyTest() {
        if (keyTest != KeyTest.Running) keyTest = KeyTest.Idle
    }

    fun removeKey(provider: Provider) {
        settings.setApiKey(provider, null)
        providersWithKey = providersWithKey - provider
        keyTest = KeyTest.Idle
        refreshWidgets()
    }

    // Scanning

    fun onBarcode(code: String) {
        lastBarcode = code
        lastPhoto = null
        run(ScanMode.BARCODE) { checkBarcode(code) }
    }

    fun onPhoto(uri: Uri) = preparePhoto { PhotoPrep.read(app, uri) }

    /** [shutter] is how long the camera took to hand the picture over, in milliseconds. */
    fun onPhoto(jpeg: ByteArray, shutter: Long) {
        trace("Camera took $shutter ms, ${jpeg.size / 1024} KB")
        preparePhoto { jpeg }
    }

    fun onCameraError() {
        scan = ScanState.Failed(ScanMode.PHOTO, ScanError.BAD_PHOTO, provider)
        showResult()
    }

    /** Looks a product up by the name typed in search. */
    private fun onName(name: String) {
        lastName = name
        run(ScanMode.PHOTO) { checkName(name) }
    }

    private fun preparePhoto(read: suspend () -> ByteArray?) = run(ScanMode.PHOTO) {
        coroutineScope {
            val bytes = withContext(Dispatchers.IO) { read() }
            lastPhoto = bytes
            lastName = null
            // The barcode is looked for in the full picture, while a smaller copy goes to the AI.
            val barcode = async(Dispatchers.Default) { bytes?.let { quietly { PhotoPrep.barcode(it) } } }
            val photo = bytes?.let { withContext(Dispatchers.Default) { PhotoPrep.fromJpeg(it) } }
            if (photo == null) {
                barcode.cancel()
                scan = ScanState.Failed(ScanMode.PHOTO, ScanError.BAD_PHOTO, provider)
            } else {
                trace("Photo ready after ${SystemClock.elapsedRealtime() - startedAt} ms, ${photo.length / 1024} KB to send")
                checkPhoto(photo, barcode)
            }
        }
    }

    fun retry() {
        val failed = scan as? ScanState.Failed ?: return
        val barcode = lastBarcode
        val photo = lastPhoto
        val name = lastName
        when {
            failed.mode == ScanMode.PHOTO && name != null -> onName(name)
            failed.mode == ScanMode.BARCODE && barcode != null -> onBarcode(barcode)
            failed.mode == ScanMode.PHOTO && photo != null -> preparePhoto { photo }
            else -> startScan(failed.mode)
        }
    }

    private fun run(mode: ScanMode, block: suspend () -> Unit) {
        job?.cancel()
        startedAt = SystemClock.elapsedRealtime()
        scan = ScanState.Loading(mode)
        showResult()
        job = viewModelScope.launch { block() }
    }

    private suspend fun judge(): Judge {
        val database = app.database.await()
        return withContext(Dispatchers.Default) { Judge(analyzer ?: Analyzer(database), database) }
    }

    /** The product's online record alone, with nothing read off the package. */
    private fun Judge.judge(product: Product) = judge(product.ingredients, product.codes, product.halalLabel, madhab, language, vegetarian = product.vegetarian)

    private suspend fun checkBarcode(code: String) {
        val product = try {
            products.find(code, language)
        } catch (_: IOException) {
            scan = ScanState.Failed(ScanMode.BARCODE, ScanError.NO_INTERNET, provider)
            return
        }
        scan = if (product == null || !product.hasIngredients && !product.halalLabel) ScanState.NotFound(product, code)
            else ScanState.Done(judge().judge(product), ScanMode.BARCODE, product)
    }

    /**
     * Every answer is shown the moment it is there. The product's online record is looked up while the model reads, and
     * what it adds comes after. Nothing here searches the internet any further: that is up to [searchDeeper].
     */
    @OptIn(ExperimentalCoroutinesApi::class) // For getCompleted.
    private suspend fun checkPhoto(photo: String, barcode: Deferred<String?>) = coroutineScope {
        val provider = aiProvider ?: provider
        val key = settings.apiKey(provider)
        if (key == null) {
            barcode.cancel()
            scan = ScanState.Failed(ScanMode.PHOTO, ScanError.NO_KEY, provider)
            return@coroutineScope
        }
        val judge = judge()
        val model = models.getValue(provider)
        val record = async { barcode.await()?.let { lookUp(it) } }
        var byName: Deferred<Product?>? = null
        var early: ScanState.Done? = null
        // A problem is shown at once. Anything halal has to wait for the model's verdict, because it may still find
        // something the database doesn't know.
        fun warn(report: Report, product: Product? = null) {
            if (report.flagged.isEmpty() || report.verdict.status == Status.HALAL) return
            if (early == null) trace("First warning after ${SystemClock.elapsedRealtime() - startedAt} ms")
            early = ScanState.Done(report, ScanMode.PHOTO, product, pending = Pending.AI, found = Found.BARCODE.takeIf { product != null }).also { scan = it }
        }
        fun judge(read: AiPrompt.Progress, list: String) = judge.judge(list, emptyList(), read.certificate, madhab, language, vegetarian = read.vegetarian, medicine = read.medicine)
        /** How much of the unfinished list has been judged, and whether the finished one was. */
        var judged = 0
        var judgedAll = false
        val recordFirst = launch { record.await()?.takeIf { it.hasIngredients && early == null }?.let { warn(judge.judge(it), it) } }
        fun done(answer: AiAnswer, run: AiRun, product: Product?, found: Found?, pending: Pending? = null): ScanState.Done {
            val report = judge.judge(product?.ingredients.orEmpty(), product?.codes.orEmpty(), product?.halalLabel == true, madhab, language, answer, product?.vegetarian)
            // Nothing is known about the ingredients so far, or no more than a guess.
            val open = !answer.hasList && product?.hasIngredients != true && (report.verdict == Verdict.UNKNOWN || report.flagged.isNotEmpty() && report.flagged.all { it.typical })
            val name = listOf(answer.brand, answer.productName).filter(String::isNotBlank).distinct().joinToString(" ").ifBlank { answer.frontText.take(80) }
            // The list on the photo is what the shopper holds, so that one is shown.
            return ScanState.Done(
                report.copy(ingredientsText = answer.ingredientsText.ifBlank { report.ingredientsText }), ScanMode.PHOTO, product, run, pending,
                found.takeIf { product != null }, answer, unknown = name.takeIf { open && it.isNotBlank() },
            )
        }
        var first: AiRun? = null
        val answer = try {
            ai.ask(provider, model, key, madhab, language, AiPrompt.PHOTO_REQUEST, photo) { read ->
                if (first != null) return@ask
                val (name, brand) = read.name ?: ("" to "")
                // Only the outside is in the photo. The name is the way to the record then, and it arrives before the rest.
                if (byName == null && read.ingredients.isBlank() && name.isNotBlank() && !read.medicine) byName = async { if (record.await() == null) search(name, brand) else null }
                val verdict = read.answer
                if (verdict != null) {
                    // This is what the shopper came for. The explanation joins it when it is written.
                    recordFirst.cancel()
                    val now = run(model)
                    first = now
                    trace("Verdict after ${SystemClock.elapsedRealtime() - startedAt} ms by ${now.model.id}")
                    scan = done(verdict, now, record.takeIf { it.isCompleted }?.getCompleted(), Found.BARCODE, Pending.RECORD.takeIf { !record.isCompleted })
                    return@ask
                }
                // Half a list is enough for a warning. The full one can only add to it.
                if (read.complete && !judgedAll) {
                    judgedAll = true
                    warn(judge(read, read.ingredients))
                } else if (!read.complete && early == null) {
                    val list = AiPrompt.settledPart(read.ingredients)
                    if (list.length > judged) {
                        judged = list.length
                        warn(judge(read, list))
                    }
                }
                if (early == null) scan = ScanState.Loading(ScanMode.PHOTO, read)
            }
        } catch (e: AiException) {
            coroutineContext.cancelChildren()
            if (e.error == AiError.MODEL_MISSING) refreshModels(provider, hours = 0) // The list is out of date.
            scan = (scan as? ScanState.Done)?.copy(pending = null) ?: ScanState.Failed(ScanMode.PHOTO, e.error.toScanError(), provider, e.detail)
            return@coroutineScope
        }
        recordFirst.cancel()
        val shown = first ?: run(model)
        trace("Answer after ${SystemClock.elapsedRealtime() - startedAt} ms by ${shown.model.id}")
        refreshModels(provider, hours = 24) // Not earlier, so that nothing competes with the photo.
        // The model may read the number under a barcode the phone couldn't decode. Its check digit was verified.
        val digits = answer.barcode?.takeIf { it != barcode.await() }
        fun done(product: Product?, found: Found?, pending: Pending? = null) = done(answer, shown, product, found, pending)

        val ready = if (record.isCompleted) record.await() else null
        if (answer.hasList) {
            if (ready == null && (barcode.await() != null || digits != null)) {
                scan = done(null, null, Pending.RECORD)
                scan = done(record.await() ?: digits?.let { lookUp(it) }, Found.BARCODE)
            } else scan = done(ready, Found.BARCODE)
            return@coroutineScope
        }
        // What the model said is shown right away. The product database can take many seconds more, and often has nothing.
        if (ready == null && (barcode.await() != null || digits != null || !answer.medicine && answer.productName.isNotBlank())) scan = done(null, null, Pending.RECORD)
        val byBarcode = ready ?: record.await() ?: digits?.let { lookUp(it) }
        // With no barcode and no ingredient list, the name on the package is the last way to the record.
        // Open Food Facts has no medicines, so a name match there could only be a wrong one.
        val named = if (byBarcode != null || answer.medicine || answer.productName.isBlank()) null else (byName ?: async { search(answer.productName, answer.brand) }).await()
        byName?.cancel()
        scan = done(byBarcode ?: named, if (byBarcode != null) Found.BARCODE else Found.NAME)
    }

    private suspend fun checkName(name: String) {
        val provider = aiProvider ?: provider
        scan = ScanState.Loading(ScanMode.PHOTO, web = name)
        val product = search(name, "")?.takeIf { it.hasIngredients }
        if (product != null) {
            scan = ScanState.Done(judge().judge(product), ScanMode.PHOTO, product, found = Found.NAME)
            return
        }
        val lookUp = findOnWeb(provider, AiPrompt.webRequest(name), memory = true) { scan = nothingYet(ScanMode.PHOTO, name, null, it) }
        // There is nothing else to show, so a failure gets the whole page and a button to try again.
        scan = if (lookUp.failed && lookUp.problem != null) ScanState.Failed(ScanMode.PHOTO, lookUp.problem.error, provider, lookUp.problem.detail) else
            ScanState.Done(Report(Verdict.UNKNOWN, emptyList(), emptyList()), ScanMode.PHOTO, ai = run(models.getValue(provider)), unknown = name).with(lookUp)
    }

    private suspend fun ScanState.Done.with(lookUp: LookUp<WebAnswer>) = copy(
        report = lookUp.answer?.let { judge().judge(it, photo, madhab, language) } ?: report,
        searching = null, known = emptyList(), searched = Question.INGREDIENTS.takeIf { !lookUp.failed }, web = lookUp.answer, problem = lookUp.problem,
    )

    /** For a product that is only a name so far: the answer page, with what the model knows and the search still running. */
    private fun nothingYet(mode: ScanMode, name: String, product: Product?, known: WebAnswer) =
        ScanState.Done(Report(Verdict.UNKNOWN, emptyList(), emptyList()), mode, product, unknown = name, searching = Question.INGREDIENTS, known = known.inWords())

    private fun WebAnswer.inWords() = listOf(
        listOf(answer.brand, answer.productName).filter(String::isNotBlank).distinct().joinToString(" ") to
            listOf(answer.explanation, answer.ingredientsText).filter(String::isNotBlank).joinToString("\n"),
    )

    /** The button on the answer page: lets AI search the internet for what the first answer had to leave open. */
    fun searchDeeper() {
        val state = scan
        val provider = aiProvider ?: return
        if (state is ScanState.NotFound) {
            if (state.problem != null && state.problem.found == null) allowSearches(provider)
            run(ScanMode.BARCODE) { findByBarcode(provider, state) }
            return
        }
        val question = (state as? ScanState.Done)?.question ?: return
        if (state.problem != null && state.problem.found == null) allowSearches(provider)
        sheet = null
        job?.cancel()
        val searching = state.copy(searching = question, problem = null)
        scan = searching
        job = viewModelScope.launch {
            scan = if (question == Question.INGREDIENTS) findIngredients(provider, searching) else lookIntoDoubts(provider, searching)
        }
    }

    /** Someone who presses the button again after a refusal may have changed something, so every way is tried again. */
    private fun allowSearches(provider: Provider) = refusedSearches.keys.removeAll { it.first == provider }

    private suspend fun findIngredients(provider: Provider, state: ScanState.Done): ScanState.Done {
        val name = state.unknown.orEmpty()
        val request = state.photo?.let { AiPrompt.webRequest(it.productName.ifBlank { name }, it.brand, it.frontText, it.barcode.orEmpty(), it.medicine) } ?: AiPrompt.webRequest(name)
        return state.with(findOnWeb(provider, request, memory = true) { scan = state.copy(known = it.inWords()) })
    }

    private suspend fun lookIntoDoubts(provider: Provider, state: ScanState.Done): ScanState.Done {
        val report = state.report
        val doubts = report.open
        val names = doubts.map { item -> listOfNotNull(item.entry?.title(Language.EN) ?: item.label, item.printed?.let { "(on the label: $it)" }).joinToString(" ") }
        val request = AiPrompt.doubtsRequest(state.name, report.ingredientsText.ifBlank { state.product?.ingredients.orEmpty() }, names, report.vegetarian)
        fun show(known: DoubtAnswer) {
            scan = state.copy(known = doubts.mapIndexedNotNull { i, item -> known.findings[i]?.reason?.takeIf(String::isNotBlank)?.let { item.label to it } })
        }
        val lookUp = goDeeper(
            provider, Question.DOUBTS, request, memory = true, ::show,
            Judging({ model, key, notes -> ai.judgeDoubts(provider, model, key, madhab, language, request, notes).takeIf { it.findings.isNotEmpty() } }) { answer, found ->
                answer.copy(pages = found.pages, suggestions = found.suggestions)
            },
        )
        val settled = lookUp.answer?.let { judge().settle(report, doubts, it) } ?: report
        return state.copy(report = settled, searching = null, known = emptyList(), searched = Question.DOUBTS.takeIf { !lookUp.failed }, doubts = lookUp.answer, problem = lookUp.problem)
    }

    /** For a barcode Open Food Facts has nothing on. */
    private suspend fun findByBarcode(provider: Provider, state: ScanState.NotFound) {
        val product = state.product
        val name = listOfNotNull(product?.brand, product?.name).filter(String::isNotBlank).distinct().joinToString(" ")
        scan = ScanState.Loading(ScanMode.BARCODE, web = name.ifBlank { state.barcode })
        // Nobody remembers barcodes, so a number alone is only worth a real search, and only an exact match counts.
        val lookUp = findOnWeb(provider, AiPrompt.webRequest(name, barcode = state.barcode), memory = name.isNotBlank()) { scan = nothingYet(ScanMode.BARCODE, name, product, it) }
        val web = lookUp.answer?.takeIf { name.isNotBlank() || it.match == Match.EXACT }
        scan = if (web == null) state.copy(searched = !lookUp.failed, problem = lookUp.problem) else ScanState.Done(
            judge().judge(web, null, madhab, language), ScanMode.BARCODE, product, run(models.getValue(provider)),
            unknown = name.ifBlank { state.barcode }, searched = Question.INGREDIENTS, web = web, problem = lookUp.problem,
        )
    }

    private suspend fun findOnWeb(provider: Provider, request: String, memory: Boolean, onKnown: (WebAnswer) -> Unit) = goDeeper(
        provider, Question.INGREDIENTS, request, memory, onKnown,
        Judging({ model, key, notes -> ai.judgeFindings(provider, model, key, madhab, language, request, notes).takeIf { it.match != Match.NONE } }) { answer, found ->
            answer.copy(pages = found.pages, suggestions = found.suggestions)
        },
    )

    /** The two steps after a search: what the notes mean, or without any what the model knows by itself, and which pages speak for it. */
    private class Judging<T>(val judge: suspend (AiModel, String, String?) -> T?, val cite: (T, Findings) -> T)

    /**
     * Each way to search the web is tried until the key is allowed to use one. That takes a while, so with [memory] the
     * model is asked at the same time what it knows by itself, and [onKnown] hears it. The best there is comes back:
     * what pages say, or else what a search said without naming a page, or else what the model knows.
     * Never throws for a failed search: the reason comes back along with what there is.
     */
    private suspend fun <T : Any> goDeeper(
        provider: Provider, question: Question, request: String, memory: Boolean, onKnown: (T) -> Unit, judging: Judging<T>,
    ): LookUp<T> = coroutineScope {
        val model = models.getValue(provider)
        val key = settings.apiKey(provider) ?: return@coroutineScope LookUp(null, SearchProblem(ScanError.NO_KEY, provider, null), failed = true)
        /** Never fails, so that it doesn't take the others down with it. */
        fun judge(notes: String?) = async {
            try { Result.success(judging.judge(model, key, notes)) } catch (e: AiException) { Result.failure(e) }
        }
        val known = async { if (memory) judge(null).await().onSuccess { if (it != null) onKnown(it) } else null }
        /** Notes are judged as soon as they are there, while the links are still on their way. */
        var verdict: Pair<String, Deferred<Result<T?>>>? = null
        fun verdictOn(notes: String) = verdict?.takeIf { it.first == notes }?.second ?: judge(notes).also { verdict?.second?.cancel(); verdict = notes to it }
        val about = Triple(provider, question, request)
        var found = unjudged?.takeIf { it.first == about }?.second
        var unlinked: Findings? = null
        var nothing = false
        var failed = false
        var problem: AiException? = null
        try {
            if (found == null) for (search in settings.searches(provider)) {
                val refused = refusedSearches[provider to search]?.takeIf { SystemClock.elapsedRealtime() - it.first < 600_000 }
                if (refused != null) {
                    problem = refused.second
                    continue
                }
                val findings = try {
                    ai.research(provider, model, key, question, request, search) { verdictOn(it) }
                } catch (e: AiException) {
                    if (e.error == AiError.NO_INTERNET) throw e
                    // Which of these a key without web search gets isn't documented anywhere.
                    if (e.error in setOf(AiError.REJECTED, AiError.LIMIT, AiError.INVALID_KEY, AiError.MODEL_MISSING))
                        refusedSearches[provider to search] = SystemClock.elapsedRealtime() to e
                    problem = e
                    continue
                }
                problem = null
                settings.setSearch(provider, search)
                if (findings.pages.isEmpty()) {
                    // The next way may do better.
                    unlinked = findings
                    continue
                }
                found = findings
                unjudged = about to findings
                break
            }
            val pages = found
            val answer = pages?.let { verdictOn(it.text).await().getOrThrow() }
            nothing = pages != null
            found = null
            unjudged = null
            if (answer != null) {
                known.cancel()
                return@coroutineScope LookUp(judging.cite(answer, pages))
            }
        } catch (e: AiException) {
            failed = true
            // The first refusal says more about the search than what went wrong after it.
            if (found != null || problem == null || e.error == AiError.NO_INTERNET) problem = e
        }
        val unconfirmed = unlinked?.takeIf { memory }?.let { verdictOn(it.text).await().getOrNull() }
        val remembered = known.await()
        val unknown = remembered?.exceptionOrNull() as? AiException
        val best = unconfirmed ?: remembered?.getOrNull()
        // The search went well but nobody on the web knew. That the model didn't answer either changes nothing.
        if (best == null && !nothing && problem == null) problem = unknown
        LookUp(best, problem?.let { SearchProblem(it.error.toScanError(), provider, it.detail, found) }, failed = best == null && !nothing && (failed || unknown != null))
    }

    /** Null when the product isn't there or can't be reached. The photo still gets its answer. */
    private suspend fun lookUp(code: String) = quietly { withTimeoutOrNull(6_000) { products.find(code, language) } }

    private suspend fun search(name: String, brand: String) = quietly { withTimeoutOrNull(6_000) { products.search(name, brand, language) } }

    /** Extras that may fail without spoiling the check. */
    private inline fun <T> quietly(block: () -> T?): T? = try {
        block()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        null
    }

    private fun run(model: AiModel) = AiRun(ai.answeredBy ?: model, (SystemClock.elapsedRealtime() - startedAt) / 1000f, ai.waits > 0)

    private fun AiError.toScanError() = when (this) {
        AiError.NO_KEY -> ScanError.NO_KEY
        AiError.INVALID_KEY -> ScanError.INVALID_KEY
        AiError.NO_INTERNET -> ScanError.NO_INTERNET
        AiError.LIMIT -> ScanError.LIMIT
        AiError.MODEL_MISSING -> ScanError.MODEL_MISSING
        AiError.REFUSED, AiError.BAD_REPLY -> ScanError.NO_ANSWER
        AiError.REJECTED -> ScanError.REJECTED
        AiError.SERVER -> ScanError.SERVER
    }
}
