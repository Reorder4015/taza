package kz.halalcheck.data

enum class Madhab { HANAFI, SHAFII, MALIKI, HANBALI }

/** Ordered from best to worst, so the worst of several findings is their maximum. */
enum class Status {
    /** LIKELY_HARAM is a doubt that the source or most scholars lean towards haram, such as gelatin or plain alcohol. */
    HALAL, MUSHBOOH, LIKELY_HARAM, HARAM;

    companion object {
        fun of(letter: Char) = when (letter) {
            'H' -> HALAL
            'L' -> LIKELY_HARAM
            'X' -> HARAM
            else -> MUSHBOOH
        }
    }
}

enum class Category {
    COLOR, PRESERVATIVE, ACIDITY, ANTIOXIDANT, THICKENER, EMULSIFIER, SWEETENER, MINERAL, ANTICAKING,
    FLAVOUR, GLAZING, FLOUR, ANIMAL, SEAFOOD, ALCOHOL, DAIRY, ENZYME, OTHER
}

/** Order matches the language columns in db.json. */
enum class Language(val tag: String, val label: String, val english: String) {
    EN("en", "English", "English"),
    RU("ru", "Русский", "Russian"),
    KK("kk", "Қазақша", "Kazakh"),
    TR("tr", "Türkçe", "Turkish");

    companion object {
        fun of(tag: String?) = entries.firstOrNull { it.tag == tag }
    }
}

/** A vegetarian or vegan mark on the package, or in its Open Food Facts record. Ordered from the weaker to the stricter. */
enum class Vegetarian {
    VEGETARIAN, VEGAN;

    companion object {
        private val vegan = listOf(
            "vegan", "100% vegan", "certified vegan", "vegan certified", "vegan product", "vegan friendly", "vegan society", "suitable for vegans",
            "suitable for vegans and vegetarians", "suitable for vegetarians and vegans", "веган", "100% веган", "веганский продукт", "для веганов",
            "подходит для веганов", "подходит веганам", "вегандық", "вегандық өнім", "вегандарға арналған", "vegan ürün", "veganlar için uygundur", "veganlara uygundur",
        ).map(::normalize).toSet()
        private val vegetarian = listOf(
            "vegetarian", "100% vegetarian", "vegetarian product", "vegetarian society", "vegetarian society approved", "suitable for vegetarians",
            "вегетарианский продукт", "для вегетарианцев", "подходит для вегетарианцев", "подходит вегетарианцам", "вегетариандық", "вегетариандық өнім",
            "вегетариандарға арналған", "vejetaryen", "vejetaryen ürün", "vejetaryenler için uygundur", "vejetaryenlere uygundur",
        ).map(::normalize).toSet()
        private val separator = Regex("[,;.!|•\n]")

        /**
         * The mark in words, for when a model copied "Suitable for vegans" off the package but reported no mark. The claim
         * has to stand alone, so "not suitable for vegetarians", "vegetarian rennet" and "vegetarian fed hens" don't count.
         */
        fun claimedIn(words: String): Vegetarian? {
            val claims = words.split(separator).map(::normalize)
            return if (claims.any { it in vegan }) VEGAN else if (claims.any { it in vegetarian }) VEGETARIAN else null
        }
    }
}

/** One additive or ingredient from the bundled database. */
class Entry(
    val id: String,
    /** E-numbers this entry answers to. Empty for plain ingredients such as pork. */
    val codes: List<String>,
    private val names: List<String>,
    val aliases: List<String>,
    val category: Category,
    private val statuses: String,
    private val notes: List<String>?,
    private val descriptions: List<String>?,
    val keywords: List<String>,
    /** E-numbers this entry settles, e.g. "soy lecithin" settles E322. */
    val resolves: List<String>,
    /** Meat that is halal only if slaughtered by Islamic rules. */
    val needsSlaughter: Boolean = false,
    /** Doubtful only because it might come from an animal. The weakest mark that rules this out, or null when none does. */
    val clearedBy: Vegetarian? = null,
    /** A mark rules out the animal half of the doubt, but alcohol is still open. */
    val alcoholRemains: Boolean = false,
) {
    val code: String? get() = codes.firstOrNull()
    /** The digits of the first code, for sorting. Zero without a code. */
    val number: Int get() = code?.filter(Char::isDigit)?.toInt() ?: 0
    val allNames: List<String> get() = names
    /** A technical additive, as opposed to meat, fish or alcohol that happens to have an E-number. */
    val isAdditive: Boolean get() = (code != null || resolves.isNotEmpty()) && category !in setOf(Category.ANIMAL, Category.ALCOHOL, Category.SEAFOOD)
    /** Taken from the E-number table. The others were added for this app, even if they carry a code. */
    val fromTable: Boolean get() = id == code

    fun name(language: Language) = names[language.ordinal]
    fun note(language: Language) = notes?.get(language.ordinal)
    fun description(language: Language) = descriptions?.get(language.ordinal)
    fun status(madhab: Madhab) = Status.of(statuses[madhab.ordinal])
    /** On a product nobody can see how an animal was slaughtered, so halal meat stays doubtful there. */
    fun statusOnLabel(madhab: Madhab) = if (needsSlaughter) maxOf(status(madhab), Status.MUSHBOOH) else status(madhab)
    val madhabsDiffer: Boolean get() = statuses.toSet().size > 1
}
