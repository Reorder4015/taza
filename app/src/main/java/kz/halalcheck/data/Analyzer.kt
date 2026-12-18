package kz.halalcheck.data

/** What the local database found in a list of ingredients. [codes] are the E-numbers printed on it. */
class Analysis(val found: List<Entry>, val unknownCodes: List<String>, val codes: Set<String>)

/** What a name stands for. [entry] is null for phrases that are known to be harmless, such as "vegetable gelatin". */
class Known(val entry: Entry?)

/** Reads E-numbers and known ingredients out of label text in any of the supported languages. */
class Analyzer(private val database: Database) {

    private class Phrase(val words: List<String>, val prefix: Boolean, val entry: Entry?)

    // Longest first, so "wine vinegar" wins over "wine" and "alcohol free" over "alcohol".
    private val phrases: List<Phrase> = buildList {
        fun phrase(text: String, entry: Entry?) =
            add(Phrase(normalize(text).split(' '), prefix = text.endsWith('*'), entry))
        database.neutralPhrases.forEach { phrase(it, null) }
        database.entries.forEach { entry -> entry.keywords.forEach { phrase(it, entry) } }
    }.sortedWith(compareByDescending<Phrase> { it.words.size }.thenBy { it.prefix }.thenByDescending { it.words.last().length })

    private val plantLecithin = database.entries.firstOrNull { "E322" in it.resolves }

    fun analyze(text: String, extraCodes: List<String> = emptyList(), madhab: Madhab): Analysis {
        val label = dropTraceWarnings(text)
        val found = LinkedHashMap<String, Entry>()
        val unknown = LinkedHashSet<String>()
        val codes = (extractCodes(label) + extraCodes).toSet()
        for (code in codes) {
            val entry = database.byCode(code, madhab)
            if (entry != null) found[entry.id] = entry else unknown += code
        }
        // A word broken over two lines is read both ways, because "mono-" at the end of a line is not a broken word.
        for (version in setOf(label, lineBreak.replace(label, ""))) hits(version).forEach { hit -> hit.entry?.let { found[it.id] = it } }
        // Labels name the source in many ways: "lecithins (from soya)", "E322 (подсолнечный)", "lecytyna sojowa".
        if (plantLecithin != null && label.split(separator).any { isPlantLecithin(normalize(it)) }) found[plantLecithin.id] = plantLecithin
        return Analysis(settle(found.values), unknown.toList(), codes)
    }

    /** "Soy lecithin" on the label settles the doubt about E322. */
    fun settle(found: Collection<Entry>): List<Entry> {
        val settled = found.flatMap { it.resolves }.toSet()
        return found.filter { entry -> entry.codes.none { it in settled } }
    }

    /** Places a single ingredient name, as an AI model gave it. Words count for more than an E-number next to them. */
    fun identify(name: String, madhab: Madhab): Known? {
        if (isPlantLecithin(normalize(name))) return Known(plantLecithin)
        val hits = hits(name)
        return hits.firstOrNull { it.entry != null }?.let { Known(it.entry) }
            ?: hits.firstOrNull()?.let { Known(null) }
            ?: extractCodes(name).firstNotNullOfOrNull { database.byCode(it, madhab) }?.let(::Known)
    }

    /** The entry that [text] names as a whole, such as mussels for "scallop". Null when it names only a part, as in "beef jerky". */
    fun named(text: String): Entry? {
        val words = normalize(text).split(' ')
        return phrases.firstOrNull { it.entry != null && it.words.size == words.size && it.matches(words, 0) }?.entry
            ?: database.entries.firstOrNull { entry -> (entry.allNames + entry.aliases).any { normalize(it) == words.joinToString(" ") } }
    }

    /** Whether [name] can be found in [text], allowing for line breaks and small slips. */
    fun isPrinted(name: String, text: String): Boolean {
        val wanted = normalize(name)
        val label = normalize(text)
        if (wanted.length < 2) return false
        if (wanted.replace(" ", "") in label.replace(" ", "")) return true
        val words = label.split(' ')
        val long = wanted.split(' ').filter { it.length >= 4 }
        return long.isNotEmpty() && long.all { word -> words.any { similar(word, it) } }
    }

    /** Whether a name shares a telling word with an entry, such as "polyricinoleat" with "polyricinoleate". */
    fun resembles(name: String, entry: Entry): Boolean {
        val known = (entry.allNames + entry.aliases).flatMap { normalize(it).split(' ') }.filter { it.length >= 5 }
        return normalize(name).split(' ').filter { it.length >= 5 }.any { word -> known.any { similar(word, it) } }
    }

    private fun similar(a: String, b: String): Boolean {
        val limit = if (a.length >= 8) 2 else 1
        return editDistance(a, b, limit) <= limit
    }

    private fun isPlantLecithin(text: String) = plantLecithin != null && lecithin.containsMatchIn(text) && plant.containsMatchIn(text)

    /** A phrase never reaches over a comma: "gelatin, fish oil" is not fish gelatin. */
    private fun hits(text: String): List<Phrase> = text.split(separator).flatMap(::hitsInOne)

    private fun hitsInOne(ingredient: String): List<Phrase> {
        val words = normalize(ingredient).split(' ')
        val result = mutableListOf<Phrase>()
        var i = 0
        while (i < words.size) {
            val hit = phrases.firstOrNull { it.matches(words, i) }
            if (hit != null) result += hit
            i += hit?.words?.size ?: 1
        }
        return result
    }

    private fun Phrase.matches(text: List<String>, at: Int): Boolean {
        if (at + words.size > text.size) return false
        for (j in 0 until words.lastIndex) if (text[at + j] != words[j]) return false
        val last = text[at + words.lastIndex]
        return if (prefix) last.startsWith(words.last()) else last == words.last()
    }

    companion object {
        // Accepts Latin and Cyrillic "E", INS numbers, "E-150d", "Е 322" and "E322(i)".
        private val codes = Regex(
            "(?<![\\p{L}\\p{N}])(?:[EЕ]|INS|SIN)[\\s\\-–.]{0,2}(\\d{3,4})\\s?([a-hабвгдесф](?![\\p{L}\\p{N}]))?",
            RegexOption.IGNORE_CASE,
        )
        // Russian labels mix look-alike letters (Е472е) with alphabetical ones (Е150г).
        private const val CYRILLIC = "абвгдесф"
        private const val LATIN = "abcddecf"

        fun extractCodes(text: String): List<String> = codes.findAll(text).map { match ->
            val letter = match.groupValues[2].lowercase().map { c ->
                CYRILLIC.indexOf(c).let { if (it >= 0) LATIN[it] else c }
            }.joinToString("")
            "E" + match.groupValues[1] + letter
        }.distinct().toList()

        private val lineBreak = Regex("(?<=\\p{L})[-\u00AD]\\s*\\n\\s*(?=\\p{Ll})")
        private val separator = Regex("[;•]|,(?!\\d)|\\.\\s")
        // Both are compared with normalized text, hence "ayc", "кунбагыс" and the rest.
        private val lecithin = Regex("lecit|lecyt|lesit|letsit|лецит|лецет|(?<![\\p{L}\\p{N}])[eе] ?322")
        private val plant = Regex(
            "(?<!\\p{L})(soy|soj|soi|soia|сои|соя|соев|соєв|sunflower|sonnenblum|tournesol|girasol|zonnebloem|solros|s[lł]onecznik|slunecnic|slnecnic|" +
                "napraforgo|floarea|подсолн|соняшник|кунбагыс|aycice|rapeseed|raps|canola|kanola|colza|рапс)"
        )

        private val sentenceEnd = Regex("(?<=[.!;])\\s+|\\n+")
        private val traceStart = Regex(
            "may contain|contains? traces|traces of|produced in a (facility|factory)|made in a (facility|factory)|" +
                "может содержать|возможно (наличие|содержание|присутствие)|возможны следы|содержит следы|следы |може містити|" +
                "kann ([^.]{0,80} )?enthalten|peut contenir|może zawierać|puede contener|può contenere|může obsahovat|pode conter|kan sporen",
            RegexOption.IGNORE_CASE,
        )
        private val traceMention = Regex("eser miktarda|içerebilir|болуы мүмкін|іздері", RegexOption.IGNORE_CASE)

        /**
         * "May contain traces of crustaceans" is an allergy note, not an ingredient. Turkish and Kazakh put the
         * verb last, so there the whole sentence goes, but only if it is short and stands alone: losing a real
         * ingredient is far worse than showing one warning too many.
         */
        internal fun dropTraceWarnings(text: String): String {
            val sentences = text.split(sentenceEnd)
            return sentences.mapNotNull { sentence ->
                val shortNote = sentences.size > 1 && sentence.split(' ').size <= 12
                when {
                    shortNote && traceMention.containsMatchIn(sentence) -> null
                    else -> traceStart.find(sentence)?.let { sentence.substring(0, it.range.first) } ?: sentence
                }
            }.joinToString("\n")
        }
    }
}
