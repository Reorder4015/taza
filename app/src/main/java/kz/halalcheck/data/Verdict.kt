package kz.halalcheck.data

/** The outcomes the result screen can show. */
enum class Verdict(val status: Status?) {
    CERTIFIED(Status.HALAL), LOOKS_HALAL(Status.HALAL),
    /** The list alone couldn't say so. AI found the missing facts on the internet, and the screen names it as the source. */
    AI_HALAL(Status.HALAL),
    DOUBTFUL(Status.MUSHBOOH), LIKELY_HARAM(Status.LIKELY_HARAM), HARAM(Status.HARAM), UNKNOWN(null)
}

/** Where the model saw a flagged ingredient. */
enum class Seen {
    INGREDIENTS,
    /** Elsewhere on the package, such as "pork" in the product name. */
    PACKAGE,
    /** Not on the photo at all. Products of this kind usually contain it. */
    TYPICAL,
}

/** What worries the model about an ingredient. */
enum class Concern { PIG, ANIMAL, ALCOHOL, OTHER }

/** A line on the result screen. [entry] is null when only the AI knows about it. */
data class Item(
    val label: String,
    val status: Status,
    val entry: Entry? = null,
    val reason: String? = null,
    /** An E-number that neither the database nor the AI could place. */
    val unknownCode: Boolean = false,
    /** The words on the label this was taken from, when only the AI could read them. */
    val printed: String? = null,
    /** Set when a vegetarian or vegan mark settled a doubt about an animal source. */
    val cleared: Vegetarian? = null,
    /** The mark ruled out an animal source here, and what keeps this doubtful is alcohol. */
    val alcoholRemains: Boolean = false,
    /** Not seen on the package. The model expects it in products of this kind. */
    val typical: Boolean = false,
    /** Set when this answers a search the list had nothing for. */
    val asked: Asked? = null,
    /** What a deeper search found out about this doubtful ingredient. */
    val found: Finding? = null,
) {
    /** Halal only because AI found out where it comes from, not because of the list. Never shown like the list's own halal. */
    val byAi get() = found != null && status == Status.HALAL
}

/** What a deeper search says about one ingredient. [aboutProduct]: in this very product, not just in general. */
data class Finding(val status: Status, val reason: String, val aboutProduct: Boolean)

/** [findings] by place in the list of doubts that was asked about. Without [pages] they are only what the model remembers. */
data class DoubtAnswer(val findings: Map<Int, Finding>, val explanation: String, val pages: List<WebPage> = emptyList(), val suggestions: String? = null)

/**
 * [matched] means the model named something the list knows, such as shellfish for scallop, and the list's ruling is
 * shown. Otherwise the ruling is the model's own.
 */
data class Asked(val query: String, val model: String, val haramIf: String, val matched: Boolean)

/** What a model said about one ingredient the user searched for. Mirrors AiPrompt.ingredientSchema. */
data class AiRuling(
    val food: Boolean,
    val name: String,
    val english: String,
    val kindOf: String,
    val code: String?,
    val status: Status?,
    val explanation: String,
    val haramIf: String,
    /** The words name a ready product, so there is no single ruling. Its ingredients have to be looked up. */
    val product: Boolean = false,
)

/** How close the product found on the web, or in the model's memory, is to the one in hand. */
enum class Match { EXACT, SIMILAR, NONE }

data class WebPage(val title: String, val url: String)

/** Ingredients that didn't come from the package. Without [pages] they are only what the model remembers. */
data class WebAnswer(val answer: AiAnswer, val match: Match, val pages: List<WebPage> = emptyList(), val suggestions: String? = null)

data class Report(
    val verdict: Verdict,
    val flagged: List<Item>,
    val fine: List<Item>,
    val certified: Boolean = false,
    val explanation: String? = null,
    val ingredientsText: String = "",
    val vegetarian: Vegetarian? = null,
    /** What the model read on the outside of the package. Null when it read nothing there. */
    val front: Front? = null,
    /** A medicine, vitamin or supplement. It gets advice of its own: nobody should drop a prescription over this app. */
    val medicine: Boolean = false,
) {
    val haram get() = flagged.filter { it.status == Status.HARAM }
    val likelyHaram get() = flagged.filter { it.status == Status.LIKELY_HARAM }
    val doubtful get() = flagged.filter { it.status == Status.MUSHBOOH }
    /** How many doubts the vegetarian mark settled. */
    val cleared get() = fine.count { it.cleared != null }
    /** What a deeper search could clear up. Alcohol is never cleared, and what was only expected in the product isn't known to be in it. */
    val open get() = if (verdict == Verdict.HARAM || verdict == Verdict.CERTIFIED) emptyList() else flagged.filter { !it.typical && it.entry?.category != Category.ALCOHOL }
    /** The mark can be quoted as the reason, unless the label names something from a slaughtered animal all the same. */
    val markDecided get() = cleared > 0 && flagged.none { it.entry?.category == Category.ANIMAL }
}

data class Front(val name: String, val text: String)

/** What an AI model reported. Mirrors the JSON schema in AiPrompt. */
data class AiAnswer(
    val readable: Boolean,
    val ingredientsText: String,
    val certificateVisible: Boolean,
    val additives: List<AiAdditive>,
    val flagged: List<AiFlag>,
    /** Null when the model answered CANNOT_DETERMINE. */
    val verdict: Status?,
    val explanation: String,
    /** What the package says, for finding its online record. Empty when not visible. */
    val productName: String = "",
    val brand: String = "",
    /** A barcode number whose check digit is right, read off the photo. */
    val barcode: String? = null,
    val vegetarian: Vegetarian? = null,
    /** Words printed outside the ingredient list, such as the flavour and claims on the front. */
    val frontText: String = "",
    val medicine: Boolean = false,
) {
    val hasList: Boolean get() = readable && ingredientsText.isNotBlank()
    /** The model read something off the package, even if not the ingredient list. */
    val readFront: Boolean get() = productName.isNotBlank() || brand.isNotBlank() || frontText.isNotBlank()
}

/** [name] is copied from the label, [english] says the same in English, and [code] is the model's idea of its E-number. */
data class AiAdditive(val name: String, val english: String, val code: String?, val status: Status)

data class AiFlag(val name: String, val english: String, val code: String?, val status: Status, val reason: String, val seen: Seen = Seen.INGREDIENTS, val concern: Concern = Concern.OTHER)

/**
 * Combines the local database with an optional AI answer. The model reads, the app judges: for anything the
 * database knows, the model's opinion is dropped.
 *
 * Models read labels well but mix up E-numbers. One called soy lecithin E476, and the app then warned about an
 * emulsifier that wasn't on the label. So the printed words decide what an ingredient is. The model's number only
 * counts where the app has no word for it, and an additive the label doesn't mention doesn't count at all.
 */
class Judge(private val analyzer: Analyzer, private val database: Database) {

    private sealed interface Claim {
        class Is(val entry: Entry) : Claim
        /** Nothing the database can help with, so the model's own word stands. */
        data object Own : Claim
        data object Wrong : Claim
        /** Its E-number is printed on the label, so the app has it already. */
        data object Listed : Claim
    }

    private fun trace(name: String, english: String, code: String?, label: String, codes: Set<String>, madhab: Madhab): Claim {
        val printed = label.isBlank() || analyzer.isPrinted(name, label)
        val known = analyzer.identify(name, madhab) ?: analyzer.identify(english, madhab)
        if (known != null) return when {
            known.entry == null -> Claim.Wrong
            // Meat and alcohol get the benefit of the doubt. Missing one is worse than a warning too many.
            !printed && known.entry.isAdditive -> Claim.Wrong
            else -> Claim.Is(known.entry)
        }
        if (code == null) return Claim.Own
        if (code in codes) return Claim.Listed
        if (!printed) return Claim.Wrong
        val entry = database.byCode(code, madhab)
        return if (entry != null && analyzer.resembles(english, entry)) Claim.Is(entry) else Claim.Own
    }

    /**
     * Something only the model named. With an E-number that isn't on the source list it stays doubtful at best,
     * because the list is what the app goes by. A number that is on the list but doesn't fit the words is the
     * model's mistake, so then only its opinion counts.
     */
    private fun stranger(name: String, code: String?, status: Status, reason: String?, madhab: Madhab): Item? = when {
        code != null && database.byCode(code, madhab) == null ->
            Item(if (name.contains(code, ignoreCase = true)) name else "$code $name", maxOf(status, Status.MUSHBOOH), reason = reason, unknownCode = true)
        status == Status.HALAL -> null
        else -> Item(name, status, reason = reason)
    }

    /**
     * Turns the model's answer about a searched word into a line the details panel can show. The list decides
     * wherever it can: by the model's E-number if the name fits it, then by the English name, then by the wider group.
     * An E-number that isn't on the list stays doubtful at best. Null when the model says it isn't food.
     */
    fun rule(query: String, ruling: AiRuling, madhab: Madhab, language: Language, model: String): Item? {
        if (!ruling.food) return null
        val label = ruling.name.ifBlank { query.trim() }
        val listed = ruling.code?.let { database.byCode(it, madhab) }
        val entry = listed?.takeIf { analyzer.resembles(ruling.english, it) || analyzer.resembles(label, it) }
            ?: listOf(ruling.english, ruling.kindOf, label).filter(String::isNotBlank).firstNotNullOfOrNull { analyzer.identify(it, madhab)?.entry }
        if (entry != null) return Item(label, entry.status(madhab), entry, asked = Asked(query, model, "", matched = true))
        val offList = ruling.code != null && listed == null
        val status = ruling.status ?: Status.MUSHBOOH
        return Item(
            if (offList && !label.contains(ruling.code!!, ignoreCase = true)) "${ruling.code} $label" else label,
            if (offList) maxOf(status, Status.MUSHBOOH) else status,
            reason = ruling.explanation, unknownCode = offList,
            asked = Asked(query, model, ruling.haramIf.takeIf { status != Status.HARAM }.orEmpty(), matched = false),
        )
    }

    /**
     * Judges ingredients that came from the web or from the model's memory. [photo] is what the package itself showed.
     * Something nobody can look up is at most "most likely haram", and never halal.
     */
    fun judge(web: WebAnswer, photo: AiAnswer?, madhab: Madhab, language: Language): Report {
        val answer = web.answer.copy(
            readable = true, certificateVisible = false, vegetarian = photo?.vegetarian, frontText = photo?.frontText.orEmpty(),
            medicine = web.answer.medicine || photo?.medicine == true,
            flagged = photo?.flagged.orEmpty().filter { it.seen == Seen.PACKAGE } + web.answer.flagged,
        )
        val report = judge("", emptyList(), false, madhab, language, answer).copy(
            front = photo?.takeIf { it.readFront }?.let { Front(listOf(it.brand, it.productName).filter(String::isNotBlank).distinct().joinToString(" "), it.frontText) },
        )
        // The list found nothing in these ingredients, but it was AI that found the ingredients.
        if (web.pages.isNotEmpty()) return if (report.verdict == Verdict.LOOKS_HALAL) report.copy(verdict = Verdict.AI_HALAL) else report
        val flagged = report.flagged.map { it.copy(status = minOf(it.status, Status.LIKELY_HARAM)) }
        val verdict = when (report.verdict) {
            Verdict.HARAM -> Verdict.LIKELY_HARAM
            Verdict.LOOKS_HALAL, Verdict.CERTIFIED -> Verdict.UNKNOWN
            else -> report.verdict
        }
        return report.copy(verdict = verdict, flagged = flagged, explanation = report.explanation.takeIf { verdict != Verdict.UNKNOWN })
    }

    /** Puts what a deeper search found out about the [doubts] of a report into it. */
    fun settle(report: Report, doubts: List<Item>, answer: DoubtAnswer): Report {
        val confirmed = answer.pages.isNotEmpty()
        val items = report.flagged.map { item -> answer.findings[doubts.indexOf(item)]?.let { settle(item, it, confirmed) } ?: item }
        val flagged = items.filter { it.status != Status.HALAL }.sortedByDescending { it.status }
        val verdict = when (flagged.maxOfOrNull { it.status }) {
            Status.HARAM -> Verdict.HARAM
            Status.LIKELY_HARAM -> Verdict.LIKELY_HARAM
            Status.MUSHBOOH -> Verdict.DOUBTFUL
            else -> Verdict.AI_HALAL
        }
        // Its summary is only worth showing if the app went along with every one of its findings.
        val agreed = confirmed && items.all { it.found == null || it.status == it.found.status }
        return report.copy(verdict = verdict, flagged = flagged, fine = items.filter { it.byAi } + report.fine, explanation = answer.explanation.takeIf { agreed && it.isNotBlank() })
    }

    /**
     * Only web pages can clear an ingredient. What the list calls doubtful depends on the source, so there the pages have
     * to be about this very product. For something that isn't on the list, knowing what it is always made from is enough.
     * Alcohol is never cleared. Without pages it is the model's memory, which can only add a warning.
     */
    private fun settle(item: Item, finding: Finding, confirmed: Boolean): Item {
        val clears = confirmed && finding.status == Status.HALAL && item.entry?.category != Category.ALCOHOL &&
            (finding.aboutProduct || item.entry == null && item.status == Status.MUSHBOOH)
        val status = when {
            clears -> Status.HALAL
            confirmed && finding.aboutProduct -> maxOf(item.status, finding.status)
            else -> maxOf(item.status, minOf(finding.status, Status.LIKELY_HARAM))
        }
        return item.copy(status = status, found = finding)
    }

    fun judge(
        text: String,
        codes: List<String>,
        halalLabel: Boolean,
        madhab: Madhab,
        language: Language,
        ai: AiAnswer? = null,
        /** A vegetarian or vegan label in the product's online record. */
        vegetarian: Vegetarian? = null,
        medicine: Boolean = ai?.medicine == true,
    ): Report {
        val label = listOfNotNull(text, ai?.ingredientsText).distinct().joinToString("\n").trim()
        val mark = listOfNotNull(vegetarian, ai?.vegetarian).maxOrNull() ?: ai?.let { Vegetarian.claimedIn(it.frontText) }
        val analysis = analyzer.analyze(label, codes, madhab)
        val found = LinkedHashMap<String, Entry>()
        analysis.found.associateByTo(found) { it.id }
        /** Entry id to the words the model read, for what the app couldn't read by itself. */
        val readByAi = HashMap<String, String>()
        val own = LinkedHashMap<String, Item>()
        var overruled = 0
        /** Entries that gave way to what the model knows about a medicine. */
        val replaced = HashSet<String>()

        fun add(name: String, claim: Claim, item: () -> Item?) {
            when (claim) {
                is Claim.Is -> if (claim.entry.id !in found && claim.entry.id !in replaced) { found[claim.entry.id] = claim.entry; readByAi[claim.entry.id] = name }
                Claim.Own -> item()?.let { own.getOrPut(normalize(name)) { it } }
                Claim.Wrong -> overruled++
                Claim.Listed -> Unit
            }
        }
        // A product record found online counts as read, even when the photo showed only the front of the package.
        val online = text.isNotBlank() || codes.isNotEmpty()
        // Words on the front count as printed for what the model says it saw there, but the database doesn't scan them:
        // the front also says things like "no pork" and "alcohol free".
        val printed = listOfNotNull(label, ai?.productName, ai?.frontText).filter(String::isNotBlank).joinToString("\n")
        // "Might be halal, but in medicines this is made from pigs" is more than a doubt.
        val flags = ai?.flagged.orEmpty().map { if (medicine && it.concern == Concern.PIG) it.copy(status = maxOf(it.status, Status.LIKELY_HARAM)) else it }
        for (flag in flags) {
            if (flag.seen == Seen.TYPICAL) {
                // A guess from the kind of product. Only worth showing when there is no ingredient list to go by,
                // and a vegetarian mark rules out the animal ones.
                val alcohol = flag.concern == Concern.ALCOHOL ||
                    analyzer.identify(flag.name, madhab)?.entry?.category == Category.ALCOHOL || analyzer.identify(flag.english, madhab)?.entry?.category == Category.ALCOHOL
                if (label.isBlank() && !online && (mark == null || alcohol)) {
                    // What a medicine is made from is public knowledge, so there the model may say "most likely haram".
                    val status = if (medicine && flag.status > Status.MUSHBOOH) Status.LIKELY_HARAM else Status.MUSHBOOH
                    own.getOrPut(normalize(flag.name)) { Item(flag.name, status, reason = flag.reason, typical = true) }
                }
                continue
            }
            var claim = trace(flag.name, flag.english, flag.code, printed, analysis.codes, madhab)
            // The list has pancreatin as an enzyme that may be halal. In a medicine it comes from pigs, and the model knows that.
            val listed = (claim as? Claim.Is)?.entry
            if (medicine && flag.concern == Concern.PIG && listed != null && !listed.isAdditive && listed.statusOnLabel(madhab) == Status.MUSHBOOH && flag.status > Status.MUSHBOOH) {
                found -= listed.id
                replaced += listed.id
                claim = Claim.Own
            }
            if (claim is Claim.Is && claim.entry.statusOnLabel(madhab) == Status.HALAL) overruled++
            add(flag.name, claim) {
                val item = stranger(flag.name, flag.code, flag.status, flag.reason, madhab)
                // The model worried about an animal source without putting the mark and the ingredient together.
                val settles = mark != null && (flag.concern == Concern.ANIMAL || flag.concern == Concern.PIG) && item != null && !item.unknownCode && item.status < Status.HARAM
                if (settles) item?.copy(status = Status.HALAL, cleared = mark) else item
            }
        }
        for (additive in ai?.additives.orEmpty()) {
            add(additive.name, trace(additive.name, additive.english, additive.code, printed, analysis.codes, madhab)) {
                stranger(additive.name, additive.code, additive.status, null, madhab)
            }
        }

        val settled = analyzer.settle(found.values)
        overruled += found.size - settled.size
        val known = settled.map { entry ->
            val status = entry.statusOnLabel(madhab)
            // A vegetarian mark rules out animal rennet, enzymes, fats and shells. It says nothing about alcohol.
            val cleared = mark?.takeIf { status == Status.MUSHBOOH && entry.clearedBy != null && it >= entry.clearedBy }
            Item(
                entry.title(language), if (cleared != null) Status.HALAL else status, entry, printed = readByAi[entry.id], cleared = cleared,
                alcoholRemains = mark != null && status == Status.MUSHBOOH && entry.alcoholRemains,
            )
        }
        // An E-number that isn't on the source list is never called halal, whatever the model thinks of it.
        val strangers = analysis.unknownCodes.map { code ->
            val flag = ai?.flagged?.firstOrNull { it.code == code }
            val opinion = flag?.status ?: ai?.additives?.firstOrNull { it.code == code }?.status
            Item(code, maxOf(opinion ?: Status.MUSHBOOH, Status.MUSHBOOH), reason = flag?.reason, unknownCode = true)
        }

        val certified = halalLabel || ai?.certificateVisible == true
        val items = known + strangers + own.values
        val flagged = items.filter { it.status != Status.HALAL }.sortedByDescending { it.status }
        val fine = items.filter { it.status == Status.HALAL }
        // The mark answered what the model was worried about, so its overall doubt no longer stands.
        if (fine.any { it.cleared != null }) overruled++
        val readSomething = label.isNotBlank() || codes.isNotEmpty() || flagged.isNotEmpty()
        val worst = flagged.maxOfOrNull { it.status }
        val verdict = when {
            // A haram ingredient outranks a halal label: labels follow one school, the user may follow another.
            worst == Status.HARAM -> Verdict.HARAM
            certified -> Verdict.CERTIFIED
            worst == Status.LIKELY_HARAM -> Verdict.LIKELY_HARAM
            worst == Status.MUSHBOOH -> Verdict.DOUBTFUL
            ai != null && !online && (!ai.readable || ai.verdict == null && known.isEmpty()) -> Verdict.UNKNOWN
            !readSomething -> Verdict.UNKNOWN
            // The AI is worried but named nothing, and the database didn't overrule it.
            ai?.verdict != null && ai.verdict > Status.HALAL && overruled == 0 && ai.flagged.isEmpty() -> Verdict.DOUBTFUL
            else -> Verdict.LOOKS_HALAL
        }
        return Report(
            verdict = verdict,
            flagged = flagged,
            fine = fine,
            certified = certified,
            // When the database overruled the AI, its explanation would contradict the verdict.
            explanation = ai?.explanation?.takeIf { it.isNotBlank() && overruled == 0 && ai.verdict == verdict.status },
            ingredientsText = text.ifBlank { ai?.ingredientsText.orEmpty() },
            vegetarian = mark,
            front = ai?.takeIf { it.readFront }?.let { answer ->
                Front(listOf(answer.brand, answer.productName).filter(String::isNotBlank).distinct().joinToString(" "), answer.frontText)
            },
            medicine = medicine,
        )
    }
}

/** Soy lecithin has no E-number of its own, but people look for the E322 it is printed as. */
fun Entry.title(language: Language) = listOfNotNull(code ?: resolves.firstOrNull(), name(language)).joinToString(" ")
