package kz.halalcheck.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The bundled additive and ingredient list, with instant search. Immutable after loading. */
class Database(
    val entries: List<Entry>,
    /** Phrases that must never trigger a warning, such as "alcohol free". */
    val neutralPhrases: List<String>,
) {
    private val byCode = HashMap<String, Entry>()

    init {
        for (entry in entries) for (code in entry.codes) byCode[code.uppercase()] = entry
        // Aliases such as "e150d" or "e451" also resolve to their entry.
        for (entry in entries) for (alias in entry.aliases) {
            val code = alias.uppercase()
            if (codePattern.matches(code)) byCode.getOrPut(code) { entry }
        }
    }

    /** [phrases] holds names first, then aliases, as indices into [vocabulary]. */
    private class Indexed(val entry: Entry, val digits: List<String>, val phrases: List<Phrase>)

    /** [length] counts the words before any bracket: "Carmine (Cochineal, Carminic Acid)" is one word long. */
    private class Phrase(val words: IntArray, val length: Int)

    private val wordIds = HashMap<String, Int>()

    private fun wordIds(text: String) =
        normalize(text).split(' ').map { word -> wordIds.getOrPut(word) { wordIds.size } }.toIntArray()

    private val index: List<Indexed> = entries.map { entry ->
        Indexed(
            entry = entry,
            digits = (entry.codes + entry.aliases.filter { codePattern.matches(it.uppercase()) })
                .map { it.drop(1).lowercase() },
            phrases = (entry.allNames + entry.aliases).map { Phrase(wordIds(it), normalize(it.substringBefore('(')).split(' ').size) },
        )
    }

    /** Everything with an E-number, in number order. An entry with several codes is listed under its first. */
    val numbered: List<Entry> = entries.filter { it.code != null }
        .sortedWith(compareBy({ it.number }, { it.code }))

    private val vocabulary: List<String> = wordIds.entries.sortedBy { it.value }.map { it.key }

    /** Finds "E472e" through E472, and "E160" through the strictest of E160a to E160f. */
    fun byCode(code: String, madhab: Madhab): Entry? {
        val key = code.uppercase()
        byCode[key]?.let { return it }
        val base = key.trimEnd { it.isLetter() }
        byCode[base]?.let { return it }
        return byCode.entries
            .filter { it.key.startsWith(base) && it.key.length == base.length + 1 && it.key.last().isLetter() }
            .maxByOrNull { it.value.status(madhab) }?.value
    }

    fun search(query: String, limit: Int = 60): List<Entry> {
        val text = normalize(query)
        if (text.isEmpty()) return emptyList()
        numericQuery.matchEntire(text.replace(" ", ""))?.let { match ->
            val wanted = match.groupValues[1]
            return index
                .mapNotNull { item -> item.digits.filter { it.startsWith(wanted) }.minByOrNull { it.length }?.let { it to item.entry } }
                .sortedWith(compareBy({ it.first.length }, { it.first }))
                .take(limit).map { it.second }
        }
        // Score each distinct word once, then look the scores up. This keeps long queries fast.
        val scores = text.split(' ').map { word -> IntArray(vocabulary.size) { scoreWord(word, vocabulary[it]) } }
        return index
            .mapNotNull { item -> score(scores, item).takeIf { it > 0 }?.let { it to item.entry } }
            .sortedByDescending { it.first }
            .take(limit).map { it.second }
    }

    private fun score(query: List<IntArray>, item: Indexed): Int {
        var best = 0
        item.phrases.forEachIndexed { i, phrase ->
            var total = 0
            for ((position, scores) in query.withIndex()) {
                var word = 0
                for ((at, id) in phrase.words.withIndex()) {
                    val score = scores[id]
                    if (score > 0) word = maxOf(word, score + if (at == position) 4 else 0)
                }
                if (word == 0) return@forEachIndexed // Every typed word has to match something.
                total += word
            }
            // Prefer names over aliases and short phrases over long ones.
            best = maxOf(best, total * 10 / query.size + (if (i < Language.entries.size) 5 else 0) - minOf(phrase.length, 5))
        }
        return best
    }

    private fun scoreWord(word: String, candidate: String): Int = when {
        candidate == word -> 40
        candidate.startsWith(word) -> 30
        word.length >= 3 && candidate.contains(word) -> 15
        word.length >= 4 -> {
            val limit = if (word.length >= 7) 2 else 1
            // Compare with the same-length start of the candidate, so typos match while typing.
            val distance = minOf(
                editDistance(word, candidate.take(word.length), limit),
                editDistance(word, candidate, limit),
            )
            if (distance <= limit) 12 - 4 * distance else 0
        }
        else -> 0
    }

    companion object {
        internal val codePattern = Regex("E\\d{3,4}[A-Z]?")
        private val numericQuery = Regex("[eе]?(\\d{1,4}[a-z]?)")
        private val json = Json { ignoreUnknownKeys = true }

        fun load(context: Context): Database =
            context.assets.open("db.json").use { parse(it.readBytes().decodeToString()) }

        fun parse(text: String): Database {
            val raw = json.decodeFromString<RawDatabase>(text)
            return Database(
                entries = raw.entries.map {
                    Entry(
                        id = it.id, codes = it.e, names = it.n, aliases = it.a, category = Category.valueOf(it.c),
                        statuses = it.s, notes = it.t?.let(raw.notes::getValue), descriptions = it.d?.let(raw.descs::getValue),
                        keywords = it.k, resolves = it.r, needsSlaughter = it.m,
                        clearedBy = Vegetarian.entries.getOrNull(it.v - 1), alcoholRemains = it.w,
                    )
                },
                neutralPhrases = raw.neutral,
            )
        }
    }
}

/** Compact shape written by scripts/normalize.py. */
@Serializable
private class RawDatabase(
    val notes: Map<String, List<String>>,
    val descs: Map<String, List<String>>,
    val neutral: List<String>,
    val entries: List<RawEntry>,
)

@Serializable
private class RawEntry(
    val id: String,
    val n: List<String>,
    val a: List<String>,
    val c: String,
    val s: String,
    val e: List<String> = emptyList(),
    val t: String? = null,
    val d: String? = null,
    val k: List<String> = emptyList(),
    val r: List<String> = emptyList(),
    val m: Boolean = false,
    /** 1 when any vegetarian mark clears it, 2 when only a vegan one does. */
    val v: Int = 0,
    val w: Boolean = false,
)
