package kz.halalcheck.data

import java.text.Normalizer

private val marks = Regex("\\p{Mn}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")

/**
 * Folds text so that different keyboards and spellings meet: lower case, no accents, "ё" as "е",
 * Turkish "ı" as "i", Kazakh letters as their closest Russian ones, punctuation as single spaces.
 */
fun normalize(text: String): String {
    val stripped = marks.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), "")
    val folded = buildString(stripped.length) {
        for (c in stripped) append(
            when (c) {
                'ı' -> 'i'
                'қ' -> 'к'
                'ғ' -> 'г'
                'ң' -> 'н'
                'ө' -> 'о'
                'ұ', 'ү' -> 'у'
                'ә' -> 'а'
                'һ' -> 'х'
                'і' -> 'и'
                else -> c
            }
        )
    }
    return separators.replace(folded, " ").trim()
}

/** Edit distance, giving up early once it is clearly above [limit]. */
internal fun editDistance(a: String, b: String, limit: Int): Int {
    if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        var best = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            best = minOf(best, current[j])
        }
        if (best > limit) return limit + 1
        val swap = previous
        previous = current
        current = swap
    }
    return previous[b.length]
}
