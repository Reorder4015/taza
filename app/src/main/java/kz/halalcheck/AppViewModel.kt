package kz.halalcheck

import android.app.Application
import android.net.Uri
import android.os.SystemClock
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
import kz.halalcheck.ai.WebSearch
import kz.halalcheck.data.Analyzer
import kz.halalcheck.data.Database
import kz.halalcheck.data.Entry
import kz.halalcheck.data.Item
import kz.halalcheck.data.Judge
import kz.halalcheck.data.Language
import kz.halalcheck.data.Madhab
import kz.halalcheck.data.Match
import kz.halalcheck.data.Offer
import kz.halalcheck.data.Report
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
     * [read] is the ingredient list so far, while a model is still reading the photo. [online] while its record is looked up.
     * [web] names the product while its ingredients are searched for on the internet.
     */
    data class Loading(val mode: ScanMode, val read: AiPrompt.Progress? = null, val online: Boolean = false, val web: String? = null) : ScanState
    data class NotFound(val product: Product?) : ScanState
    /**
     * [ai] is set when a model had its say. [aiPending] while it is still at work. For a photo, [product] is its online
     * record, and [found] says how it was found.
     */
    data class Done(
        val report: Report,
        val mode: ScanMode,
        val product: Product? = null,
        val ai: AiRun? = null,
        val aiPending: Boolean = false,
        val found: Found? = null,
        /** Set when the ingredients came from the internet or the model's memory, not from the package. */
        val web: WebAnswer? = null,
        /** The product's name, when the shopper may want to search the web for it themselves. */
        val searchFor: String? = null,
        /** Why the internet search didn't run, if it didn't. */
        val problem: SearchProblem? = null,
    ) : ScanState
    /** [detail] is the AI provider's own explanation, if it gave one. */
    data class Failed(val mode: ScanMode, val error: ScanError, val provider: Provider, val detail: String? = null) : ScanState
}

/** How a photo led to the product's online record: a barcode in the picture, or the name on the package. */
enum class Found { BARCODE, NAME }

/** Which model answered, and how long the whole check took. */
data class AiRun(val model: AiModel, val seconds: Float)

enum class ScanError { NO_KEY, INVALID_KEY, NO_INTERNET, LIMIT, MODEL_MISSING, NO_ANSWER, REJECTED, SERVER, BAD_PHOTO }

sealed interface KeyTest {
    data object Idle : KeyTest
    data object Running : KeyTest
    data object Passed : KeyTest
    data class Failed(val error: ScanError, val detail: String? = null) : KeyTest
}

data class SearchProblem(val error: ScanError, val provider: Provider, val detail: String?)

/** What a product is made of according to the internet or the model's memory, if either knew. */
private class LookUp(val web: WebAnswer?, val problem: SearchProblem? = null)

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
    private val ai by lazy { AiClient(app.http) }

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
    private var listJob: Job? = null
    private var startedAt = 0L

    init {
        viewModelScope.launch {
            database = app.database.await()
            analyzer = withContext(Dispatchers.Default) { Analyzer(app.database.await()) }
        }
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

    fun onPhoto(jpeg: ByteArray) = preparePhoto { jpeg }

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

    private suspend fun checkBarcode(code: String) {
        val product = try {
            products.find(code, language)
        } catch (_: IOException) {
            scan = ScanState.Failed(ScanMode.BARCODE, ScanError.NO_INTERNET, provider)
            return
        }
        if (product == null || !product.hasIngredients && !product.halalLabel) {
            scan = findByBarcode(code, product) ?: ScanState.NotFound(product)
            return
        }
        val judge = judge()
        val report = judge.judge(product.ingredients, product.codes, product.halalLabel, madhab, language, vegetarian = product.vegetarian)
        val provider = aiProvider
        val key = if (report.verdict == Verdict.DOUBTFUL && provider != null) settings.apiKey(provider) else null
        scan = ScanState.Done(report, ScanMode.BARCODE, product, aiPending = key != null)
        if (key == null || provider == null) return
        // Still unclear, and a key is set: ask for a second opinion. If that fails, the first answer stands.
        scan = try {
            val unknown = report.flagged.filter { it.unknownCode }.map { it.label }
            val request = AiPrompt.textRequest(listOf(product.brand, product.name).filter(String::isNotBlank).joinToString(" "), product.ingredients, unknown, product.vegetarian)
            val model = models.getValue(provider)
            // Marks come from the record only. The model has no package to look at.
            val answer = ai.ask(provider, model, key, madhab, language, request, jpeg = null).copy(certificateVisible = false, vegetarian = null)
            ScanState.Done(judge.judge(product.ingredients, product.codes, product.halalLabel, madhab, language, answer, product.vegetarian), ScanMode.BARCODE, product, ai = run(model))
        } catch (_: AiException) {
            ScanState.Done(report, ScanMode.BARCODE, product)
        }
    }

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
        refreshModels(provider, hours = 24)
        // A barcode in the picture leads to the product's own record, which is fetched while the model reads.
        val online = async { barcode.await()?.let { lookUp(it) } }
        var early: ScanState.Done? = null
        val answer = try {
            ai.ask(provider, model, key, madhab, language, AiPrompt.PHOTO_REQUEST, photo) { read ->
                if (early != null) return@ask
                // The database can already judge a finished list. A problem is shown at once. "Looks halal" has to
                // wait for the whole answer, because the model may still find something the database doesn't know.
                if (read.complete) early = judge.judge(read.ingredients, emptyList(), read.certificate, madhab, language, vegetarian = read.vegetarian, medicine = read.medicine)
                    .takeIf { it.flagged.isNotEmpty() }?.let { ScanState.Done(it, ScanMode.PHOTO, ai = run(model), aiPending = true) }
                scan = early ?: ScanState.Loading(ScanMode.PHOTO, read)
            }
        } catch (e: AiException) {
            online.cancel()
            if (e.error == AiError.MODEL_MISSING) refreshModels(provider, hours = 0) // The list is out of date.
            scan = early?.copy(aiPending = false) ?: ScanState.Failed(ScanMode.PHOTO, e.error.toScanError(), provider, e.detail)
            return@coroutineScope
        }

        var found: Found? = null
        var product = online.await()?.also { found = Found.BARCODE }
        // The model may read the number under a barcode the phone couldn't decode. Its check digit was verified.
        val digits = answer.barcode?.takeIf { it != barcode.await() }
        val hasList = answer.readable && answer.ingredientsText.isNotBlank()
        if (product == null && (digits != null || !hasList && answer.productName.isNotBlank())) {
            scan = early ?: ScanState.Loading(ScanMode.PHOTO, online = true)
            product = digits?.let { lookUp(it) }?.also { found = Found.BARCODE }
            // With no barcode and no ingredient list, the name on the package is the last way to the record.
            // Open Food Facts has no medicines, so a name match there could only be a wrong one.
            if (product == null && !hasList && !answer.medicine) product = search(answer.productName, answer.brand)?.also { found = Found.NAME }
        }
        val report = judge.judge(product?.ingredients.orEmpty(), product?.codes.orEmpty(), product?.halalLabel == true, madhab, language, answer, product?.vegetarian)
        // The list on the photo is what the shopper holds, so that one is shown.
        val done = ScanState.Done(report.copy(ingredientsText = answer.ingredientsText.ifBlank { report.ingredientsText }), ScanMode.PHOTO, product, run(model), found = found)
        // Only the outside was in the photo, and all there is so far is nothing or a guess: look for the ingredients on the internet.
        val name = listOf(answer.brand, answer.productName).filter(String::isNotBlank).distinct().joinToString(" ").ifBlank { answer.frontText.take(80) }
        val open = report.verdict == Verdict.UNKNOWN || report.flagged.isNotEmpty() && report.flagged.all { it.typical }
        if (hasList || product?.hasIngredients == true || !open || name.isBlank()) {
            scan = done
            return@coroutineScope
        }
        scan = ScanState.Loading(ScanMode.PHOTO, web = name)
        val request = AiPrompt.webRequest(answer.productName.ifBlank { name }, answer.brand, answer.frontText, answer.barcode.orEmpty(), answer.medicine)
        val lookUp = quietlyFindOnWeb(provider, request, memory = true)
        scan = if (lookUp.web == null) done.copy(ai = run(model), searchFor = name, problem = lookUp.problem) else
            ScanState.Done(judge.judge(lookUp.web, answer, madhab, language), ScanMode.PHOTO, product, run(model), found = found, web = lookUp.web, searchFor = name, problem = lookUp.problem)
    }

    /** For a barcode Open Food Facts has nothing on. Null without a key, or if the internet has nothing either. */
    private suspend fun findByBarcode(code: String, product: Product?): ScanState.Done? {
        val provider = aiProvider ?: return null
        val name = listOfNotNull(product?.brand, product?.name).filter(String::isNotBlank).distinct().joinToString(" ")
        scan = ScanState.Loading(ScanMode.BARCODE, web = name.ifBlank { code })
        // Nobody remembers barcodes, so a number alone is only worth a real search, and only an exact match counts.
        val lookUp = quietlyFindOnWeb(provider, AiPrompt.webRequest(name, barcode = code), memory = name.isNotBlank())
        val web = lookUp.web?.takeIf { name.isNotBlank() || it.match == Match.EXACT } ?: return null
        return ScanState.Done(judge().judge(web, null, madhab, language), ScanMode.BARCODE, product, run(models.getValue(provider)), web = web, searchFor = name.ifBlank { code }, problem = lookUp.problem)
    }

    private suspend fun checkName(name: String) {
        val provider = aiProvider ?: provider
        scan = ScanState.Loading(ScanMode.PHOTO, web = name)
        val product = search(name, "")?.takeIf { it.hasIngredients }
        if (product != null) {
            scan = ScanState.Done(judge().judge(product.ingredients, product.codes, product.halalLabel, madhab, language, vegetarian = product.vegetarian), ScanMode.PHOTO, product, found = Found.NAME)
            return
        }
        scan = try {
            val lookUp = findOnWeb(provider, AiPrompt.webRequest(name), memory = true)
            val report = lookUp.web?.let { judge().judge(it, null, madhab, language) } ?: Report(Verdict.UNKNOWN, emptyList(), emptyList())
            ScanState.Done(report, ScanMode.PHOTO, ai = run(models.getValue(provider)), web = lookUp.web, searchFor = name, problem = lookUp.problem)
        } catch (e: AiException) {
            ScanState.Failed(ScanMode.PHOTO, e.error.toScanError(), provider, e.detail)
        }
    }

    /**
     * The ingredients of a product that can't be read off its package. Each way to search the web is tried until the key
     * is allowed to use one. If none is, or the web has nothing, and [memory] is allowed, the model says what it knows.
     */
    private suspend fun findOnWeb(provider: Provider, request: String, memory: Boolean): LookUp {
        val key = settings.apiKey(provider) ?: throw AiException(AiError.NO_KEY)
        val model = models.getValue(provider)
        suspend fun judged(findings: Findings) = ai.judgeFindings(provider, model, key, madhab, language, request, findings).takeIf { it.match != Match.NONE }
        var remembered: Findings? = null
        var problem: AiException? = null
        for (search in provider.searches) {
            val refused = refusedSearches[provider to search]?.takeIf { SystemClock.elapsedRealtime() - it.first < 600_000 }
            if (refused != null) {
                problem = refused.second
                continue
            }
            val findings = try {
                ai.research(provider, model, key, request, search)
            } catch (e: AiException) {
                if (e.error == AiError.NO_INTERNET) throw e
                // Which of these a key without web search gets isn't documented anywhere.
                if (e.error in setOf(AiError.REJECTED, AiError.LIMIT, AiError.INVALID_KEY, AiError.MODEL_MISSING))
                    refusedSearches[provider to search] = SystemClock.elapsedRealtime() to e
                problem = e
                continue
            }
            problem = null
            // No pages: it answered without searching. The next way may do better.
            if (findings.pages.isEmpty()) remembered = findings else {
                judged(findings)?.let { return LookUp(it) }
                break
            }
        }
        val reason = problem?.let { SearchProblem(it.error.toScanError(), provider, it.detail) }
        if (!memory) return LookUp(null, reason)
        return LookUp(judged(remembered ?: ai.research(provider, model, key, request, search = null)), reason)
    }

    /** As [findOnWeb], for a check that has something to show without it. The reason for a failure is shown along. */
    private suspend fun quietlyFindOnWeb(provider: Provider, request: String, memory: Boolean) = try {
        findOnWeb(provider, request, memory)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        LookUp(null, SearchProblem((e as? AiException)?.error?.toScanError() ?: ScanError.NO_ANSWER, provider, (e as? AiException)?.detail))
    }

    /** Null when the product isn't there or can't be reached. The photo still gets its answer. */
    private suspend fun lookUp(code: String) = quietly { products.find(code, language) }

    private suspend fun search(name: String, brand: String) = quietly { withTimeoutOrNull(12_000) { products.search(name, brand, language) } }

    /** Extras that may fail without spoiling the check. */
    private inline fun <T> quietly(block: () -> T?): T? = try {
        block()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        null
    }

    private fun run(model: AiModel) = AiRun(model, (SystemClock.elapsedRealtime() - startedAt) / 1000f)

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
