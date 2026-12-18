package kz.halalcheck

import kz.halalcheck.data.AiAdditive
import kz.halalcheck.data.AiAnswer
import kz.halalcheck.data.AiFlag
import kz.halalcheck.data.AiRuling
import kz.halalcheck.data.Analyzer
import kz.halalcheck.data.Concern
import kz.halalcheck.data.DoubtAnswer
import kz.halalcheck.data.Finding
import kz.halalcheck.data.Judge
import kz.halalcheck.data.Language
import kz.halalcheck.data.Madhab
import kz.halalcheck.data.Match
import kz.halalcheck.data.Report
import kz.halalcheck.data.Seen
import kz.halalcheck.data.Status
import kz.halalcheck.data.Vegetarian
import kz.halalcheck.data.Verdict
import kz.halalcheck.data.WebAnswer
import kz.halalcheck.data.WebPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyzerTest {
    private val analyzer = Analyzer(database)
    private val judge = Judge(analyzer, database)

    private fun ids(text: String, madhab: Madhab = Madhab.HANAFI) = analyzer.analyze(text, emptyList(), madhab).found.map { it.id }.toSet()
    private fun flagged(text: String) = analyzer.analyze(text, emptyList(), Madhab.HANAFI).found
        .filter { it.status(Madhab.HANAFI) != Status.HALAL }.map { it.id }.toSet()
    private fun report(text: String, madhab: Madhab = Madhab.HANAFI, codes: List<String> = emptyList(), label: Boolean = false, ai: AiAnswer? = null): Report =
        judge.judge(text, codes, label, madhab, Language.EN, ai)

    private fun answer(
        text: String = "", verdict: Status? = Status.HALAL, additives: List<AiAdditive> = emptyList(),
        flags: List<AiFlag> = emptyList(), certificate: Boolean = false, readable: Boolean = true,
    ) = AiAnswer(readable, text, certificate, additives, flags, verdict, "")

    @Test fun `reads codes the way labels print them`() {
        assertEquals(
            listOf("E150d", "E322", "E471", "E160a", "E330", "E472e"),
            Analyzer.extractCodes("colour (E-150d), Е 322, E471; e160a(ii), INS 330, E 472е"),
        )
        assertEquals(emptyList<String>(), Analyzer.extractCodes("Vitamin E 12 mg, E1, 8690504018506, ABE120"))
    }

    @Test fun `finds haram and doubtful words in four languages`() {
        assertTrue("pork" in flagged("Beef, pork fat, salt"))
        assertTrue("pork_gelatin" in flagged("Sugar, gelatin (pork), E330"))
        assertTrue("E120" in flagged("сахар, краситель кармин, вода"))
        assertTrue("pork" in flagged("свинина, соль, специи"))
        assertTrue("pork" in flagged("шошқа еті, тұз"))
        assertTrue("gelatin" in flagged("Şeker, su, jelatin, sitrik asit"))
        assertTrue("wine" in flagged("onion, white wine, butter"))
        assertTrue("E471" in flagged("эмульгатор (моно- и диглицериды жирных кислот)"))
        assertTrue("whey" in flagged("сыворотка молочная сухая"))
    }

    @Test fun `does not raise false alarms`() {
        assertEquals(emptySet<String>(), flagged("Water, ham şeker, tuz, alkolsüz aroma"))
        assertEquals(emptySet<String>(), flagged("alcohol-free malt, sugar alcohols, oyster mushrooms"))
        assertEquals(emptySet<String>(), flagged("Вода, сахар, яйца куриные, безалкогольный напиток"))
        assertEquals(setOf("vinegar"), ids("spirit vinegar"))
        assertEquals(emptySet<String>(), flagged("Sugar, gelatin-free jelly, vegetable gelatin"))
        assertEquals("Turkish yeast is not beer", emptySet<String>(), flagged("un, su, bira mayası, tuz"))
        assertEquals("Indigo carmine is not carmine", setOf("E132"), flagged("colour: indigo carmine"))
        assertEquals("Ponceau is not cochineal", setOf("E124"), flagged("cochineal red A"))
    }

    @Test fun `a plant source settles the doubt`() {
        assertEquals(emptySet<String>(), flagged("emulsifiers: lecithins (SOYA), vanillin"))
        assertEquals(emptySet<String>(), flagged("эмульгатор лецитин соевый E322"))
        assertEquals(setOf("E322"), flagged("emulsifier: lecithin"))
    }

    @Test fun `allergy notes are skipped but never hide ingredients`() {
        assertEquals(emptySet<String>(), flagged("Wheat flour, salt. May contain traces of crustaceans and fish."))
        assertEquals(emptySet<String>(), flagged("Un, tuz. Eser miktarda kabuklu deniz ürünleri içerebilir."))
        assertTrue("E120" in flagged("Şeker, E120, tuz, eser miktarda fındık içerebilir"))
        assertTrue("E120" in flagged("Сахар, E120, может содержать следы орехов"))
    }

    private fun veg(text: String) = judge.judge(text, emptyList(), false, Madhab.HANAFI, Language.EN, vegetarian = Vegetarian.VEGETARIAN)

    @Test fun `a vegetarian mark clears animal rennet, enzymes and fats`() {
        val cheese = "Pasteurised cows' milk, salt, starter culture, rennet"
        assertEquals(Verdict.DOUBTFUL, report(cheese).verdict)
        assertEquals(Verdict.LOOKS_HALAL, veg(cheese).verdict)
        assertEquals(listOf(Vegetarian.VEGETARIAN), veg(cheese).fine.mapNotNull { it.cleared })
        // Seen by the model on the package.
        val photo = report("", ai = answer(cheese, Status.MUSHBOOH, flags = listOf(AiFlag("rennet", "rennet", null, Status.MUSHBOOH, "May be animal"))).copy(vegetarian = Vegetarian.VEGETARIAN))
        assertEquals(Verdict.LOOKS_HALAL, photo.verdict)
        assertEquals(Vegetarian.VEGETARIAN, photo.vegetarian)
        for (label in listOf("Milk, E471, whey powder, enzymes", "Молоко, сычужный фермент, E471", "Süt, peynir mayası, E422", "Ірімшік, тұз")) {
            assertEquals(label, Verdict.DOUBTFUL, report(label).verdict)
            assertEquals(label, Verdict.LOOKS_HALAL, veg(label).verdict)
        }
    }

    @Test fun `a vegetarian mark says nothing about alcohol or insects`() {
        for (label in listOf("Cheese, white wine", "Yoghurt, gelatin", "Milk, vanilla extract", "Bread, E920", "Sweets, E120", "Cake, E102", "Cheese, pork")) {
            assertEquals(label, report(label).verdict, veg(label).verdict)
            val kept = label.substringAfter(", ")
            assertEquals(label, report(kept).flagged.map { it.entry?.id }, veg(label).flagged.map { it.entry?.id })
        }
    }

    /** A vegan product with calcium carbonate came back as doubtful, because the source page also worries about a solvent. */
    @Test fun `a vegan or vegetarian mark clears calcium carbonate`() {
        for (label in listOf("Oat drink: water, oats, calcium carbonate, salt", "Вода, овёс, карбонат кальция, соль", "Су, сұлы, кальций карбонаты, тұз", "Su, yulaf, kalsiyum karbonat, tuz", "Water, oats, E170")) {
            assertEquals(label, Verdict.DOUBTFUL, report("", ai = answer(label)).verdict)
            for (mark in Vegetarian.entries) {
                // The model read the mark, and still flagged the carbonate.
                val photo = report("", ai = answer(label, Status.MUSHBOOH, flags = listOf(AiFlag("calcium carbonate", "calcium carbonate", "E170", Status.MUSHBOOH, "May be from shells", concern = Concern.ANIMAL))).copy(vegetarian = mark))
                assertEquals(label, Verdict.LOOKS_HALAL, photo.verdict)
                assertEquals(label, emptyList<Any>(), photo.flagged)
                assertEquals(label, mark, photo.fine.single { it.entry?.id == "E170" }.cleared)
                assertTrue(photo.markDecided)
            }
        }
        // E621 and E311 are doubtful only for their source too. Hair and feathers need a vegan mark.
        fun marked(text: String, mark: Vegetarian) = judge.judge(text, emptyList(), false, Madhab.HANAFI, Language.EN, vegetarian = mark)
        assertEquals(Verdict.LOOKS_HALAL, marked("Salt, E621, E311", Vegetarian.VEGETARIAN).verdict)
        assertEquals(Verdict.DOUBTFUL, marked("Bread, E920", Vegetarian.VEGETARIAN).verdict)
        assertEquals(Verdict.LOOKS_HALAL, marked("Bread, E920", Vegetarian.VEGAN).verdict)
        // A dye may still have been dissolved in alcohol, and then the app says that this is all that is left.
        val dye = marked("Crisps, E160c", Vegetarian.VEGAN)
        assertEquals(Verdict.DOUBTFUL, dye.verdict)
        assertTrue(dye.flagged.single().alcoholRemains)
        assertTrue(report("Crisps, E160c").flagged.single().run { !alcoholRemains })
    }

    @Test fun `a vegan mark settles what only the model worries about`() {
        val flavor = AiFlag("natural flavourings", "natural flavourings", null, Status.MUSHBOOH, "May be from animals", concern = Concern.ANIMAL)
        val label = "Water, sugar, natural flavourings"
        assertEquals(Verdict.DOUBTFUL, report("", ai = answer(label, Status.MUSHBOOH, flags = listOf(flavor))).verdict)
        val vegan = report("", ai = answer(label, Status.MUSHBOOH, flags = listOf(flavor)).copy(vegetarian = Vegetarian.VEGAN))
        assertEquals(Verdict.LOOKS_HALAL, vegan.verdict)
        assertEquals(Vegetarian.VEGAN, vegan.fine.single().cleared)
        assertEquals(Verdict.LOOKS_HALAL, report("", ai = answer(label, Status.MUSHBOOH, flags = listOf(flavor.copy(concern = Concern.PIG))).copy(vegetarian = Vegetarian.VEGAN)).verdict)
        assertEquals("a pig source printed on the package stays haram", Verdict.HARAM, report("", ai = answer(label, Status.HARAM, flags = listOf(flavor.copy(concern = Concern.PIG, status = Status.HARAM))).copy(vegetarian = Vegetarian.VEGAN)).verdict)
        // Not when the worry is alcohol, and not for a number that is off the source list.
        assertEquals(Verdict.DOUBTFUL, report("", ai = answer(label, Status.MUSHBOOH, flags = listOf(flavor.copy(concern = Concern.ALCOHOL))).copy(vegetarian = Vegetarian.VEGAN)).verdict)
        assertEquals(Verdict.DOUBTFUL, report("", ai = answer("Water, E951", Status.MUSHBOOH, flags = listOf(AiFlag("E951", "Aspartame", "E951", Status.MUSHBOOH, "?", concern = Concern.ANIMAL))).copy(vegetarian = Vegetarian.VEGAN)).verdict)
    }

    @Test fun `the mark also counts when it is only written out`() {
        for (words in listOf("Oat drink, suitable for vegans", "Barista. VEGAN", "Подходит для веганов", "100% веган, без сахара", "Veganlar için uygundur", "Вегандық өнім"))
            assertEquals(words, Vegetarian.VEGAN, Vegetarian.claimedIn(words))
        for (words in listOf("Cheddar, Suitable for vegetarians", "Для вегетарианцев", "Vejetaryen", "Вегетариандық"))
            assertEquals(words, Vegetarian.VEGETARIAN, Vegetarian.claimedIn(words))
        for (words in listOf("", "Not suitable for vegetarians", "Made with vegetarian rennet", "Eggs from vegetarian fed hens", "Не подходит для веганов", "Vegan recipe ideas inside", "Non-vegan"))
            assertEquals(words, null, Vegetarian.claimedIn(words))
        assertEquals(Verdict.LOOKS_HALAL, report("", ai = answer("Water, oats, E170").copy(frontText = "Oat drink, vegan")).verdict)
    }

    @Test fun `a medicine is checked like food`() {
        fun medicine(text: String, vararg flags: AiFlag, name: String = "", madhab: Madhab = Madhab.HANAFI) =
            report("", madhab, ai = answer(text, if (text.isBlank()) null else if (flags.isEmpty()) Status.HALAL else Status.HARAM, flags = flags.toList(), readable = text.isNotBlank()).copy(productName = name, medicine = true))
        // The list calls pancreatin a doubtful enzyme. In a medicine the model knows it comes from pigs.
        val creon = "Панкреатин 150 мг, макрогол 4000, гипромеллозы фталат, цетиловый спирт, триэтилцитрат, диметикон, желатин, титана диоксид"
        val pig = AiFlag("Панкреатин", "Pancreatin", null, Status.MUSHBOOH, "Made from pig pancreas", concern = Concern.PIG)
        val read = medicine(creon, pig)
        assertTrue(read.medicine)
        assertEquals(Verdict.LIKELY_HARAM, read.verdict)
        assertEquals("cetyl alcohol is no drinking alcohol", setOf("Панкреатин", "E441 Gelatin"), read.flagged.map { it.label }.toSet())
        assertEquals("Made from pig pancreas", read.flagged.single { it.entry == null }.reason)
        // In food the list keeps the last word.
        assertEquals(Verdict.DOUBTFUL, report("", ai = answer("Wheat flour, pancreatin", flags = listOf(pig.copy(name = "pancreatin")))).verdict)
        // Printed on the package: haram, with or without the model.
        for (label in listOf("Панкреатин из поджелудочной железы свиней", "Pancreas powder (porcine)", "Pancreatin from pig pancreas", "Гепарин натрия, свиного происхождения"))
            assertEquals(label, Verdict.HARAM, medicine(label).verdict)
        // Only the front of the box: what the model knows about this medicine, marked as not seen in the photo.
        val box = medicine("", pig.copy(seen = Seen.TYPICAL, status = Status.HARAM), name = "Creon 10000")
        assertEquals(Verdict.LIKELY_HARAM, box.verdict)
        assertTrue(box.flagged.single().typical)
        assertEquals(Verdict.UNKNOWN, medicine("", name = "Unknownol").verdict)
        // Other alcohols in creams and tablets are not ethanol, but tinctures are.
        for (label in listOf("Water, cetostearyl alcohol, benzyl alcohol, polyvinyl alcohol", "Вода, цетостеариловый спирт, спирт бензиловый, поливиниловый спирт", "Su, setil alkol, benzil alkol", "Су, бензил спирті"))
            assertEquals(label, Verdict.LOOKS_HALAL, medicine(label).verdict)
        assertEquals(Verdict.LIKELY_HARAM, medicine("Экстракт валерианы, этанол 70%").verdict)
        assertEquals(Verdict.HARAM, medicine("Valerian extract, ethanol 70%", madhab = Madhab.SHAFII).verdict)
        // A plain tablet.
        assertEquals(Verdict.LOOKS_HALAL, medicine("Paracetamol 500 mg, maize starch, talc").verdict)
    }

    @Test fun `a photo of the front is judged by the product's record`() {
        val front = answer("", verdict = null, readable = false)
        assertEquals(Verdict.UNKNOWN, report("", ai = front).verdict)
        assertEquals(Verdict.DOUBTFUL, report("Milk, salt, rennet", ai = front).verdict)
        assertEquals(Verdict.LOOKS_HALAL, judge.judge("Milk, salt, rennet", emptyList(), false, Madhab.HANAFI, Language.EN, front.copy(vegetarian = Vegetarian.VEGETARIAN)).verdict)
    }

    @Test fun `verdicts without AI`() {
        assertEquals(Verdict.LOOKS_HALAL, report("Water, sugar, E330").verdict)
        assertEquals(Verdict.DOUBTFUL, report("Water, E471").verdict)
        assertEquals(Verdict.HARAM, report("Water, lard, E471").verdict)
        assertEquals(Verdict.UNKNOWN, report("").verdict)
        assertEquals(Verdict.CERTIFIED, report("Water, E471", label = true).verdict)
        assertEquals("haram outranks a label", Verdict.HARAM, report("Water, pork", label = true).verdict)
        assertEquals("unknown codes are never waved through", Verdict.DOUBTFUL, report("Water", codes = listOf("E521")).verdict)
        assertEquals(Verdict.HARAM, report("squid, salt", Madhab.HANAFI).verdict)
        assertEquals(Verdict.LOOKS_HALAL, report("squid, salt", Madhab.SHAFII).verdict)
    }

    @Test fun `a barcode and a photo agree on calcium carbonate`() {
        val barcode = report("wheat flour, calcium carbonate", codes = listOf("E170"))
        assertEquals(Verdict.DOUBTFUL, barcode.verdict)
        for (label in listOf(
            "Wheat flour, calcium carbonate, iron", "Мука, карбонат кальция, соль", "Мука, кальция карбонат, соль", "Мука, кальций углекислый",
            "Ұн, кальций карбонаты, тұз", "Un, kalsiyum karbonat, tuz", "Weizenmehl, Calciumcarbonat", "Farine, carbonate de calcium",
        )) {
            val photo = report("", ai = answer(label))
            assertEquals(label, barcode.verdict, photo.verdict)
            assertEquals(label, listOf("E170"), photo.flagged.map { it.entry?.id })
        }
        // Printed in a script the app has no word for: the AI's E-number settles it.
        assertEquals(Verdict.DOUBTFUL, report("", ai = answer("小麦粉,碳酸钙", additives = listOf(AiAdditive("碳酸钙", "Calcium carbonate", "E170", Status.HALAL)))).verdict)
    }

    @Test fun `meat is halal in search but needs a certificate on a product`() {
        for (id in listOf("horse", "meat")) {
            val entry = database.entries.single { it.id == id }
            assertEquals(Status.HALAL, entry.status(Madhab.HANAFI))
            assertEquals(Status.MUSHBOOH, entry.statusOnLabel(Madhab.HANAFI))
        }
        val horse = database.entries.single { it.id == "horse" }
        assertEquals(listOf(Status.HALAL, Status.HALAL, Status.MUSHBOOH, Status.HALAL), Madhab.entries.map(horse::status))
        for (label in listOf("конина, соль", "жылқы еті, тұз", "horse meat, salt", "at eti, tuz", "beef, salt")) {
            assertEquals(label, Verdict.DOUBTFUL, report(label).verdict)
            assertEquals(label, Verdict.CERTIFIED, report(label, label = true).verdict)
        }
    }

    /** A model read "soy lecithin" off the label correctly, then called it E476. The app warned about E476. */
    @Test fun `an E-number the label does not show is not believed`() {
        for (label in listOf("Sugar, cocoa butter, emulsifier: soy lecithin, vanilla", "Сахар, какао-масло, эмульгатор: лецитин соевый", "Қант, какао майы, эмульгатор: соя лецитині", "Şeker, kakao yağı, emülgatör: soya lesitini")) {
            val words = label.substringAfterLast(": ").substringBefore(',')
            val wrong = answer(
                label, Status.MUSHBOOH, listOf(AiAdditive(words, "Soy lecithin", "E476", Status.MUSHBOOH)),
                listOf(AiFlag(words, "Soy lecithin", "E476", Status.MUSHBOOH, "May be animal fat")),
            ).copy(explanation = "E476 may be animal fat.")
            val photo = report("", ai = wrong)
            assertEquals(label, Verdict.LOOKS_HALAL, photo.verdict)
            assertEquals(label, emptyList<Any>(), photo.flagged)
            assertEquals(label, listOf("soy_lecithin"), photo.fine.map { it.entry?.id })
            assertEquals("the same answer as for the barcode", report(label, codes = listOf("E322")).verdict, photo.verdict)
            assertEquals("the explanation was about E476", null, photo.explanation)
        }
        // Not even on the label: a guess from what chocolate usually contains.
        val guess = answer("Sugar, cocoa butter, soy lecithin", Status.MUSHBOOH, listOf(AiAdditive("polyglycerol polyricinoleate", "PGPR", "E476", Status.MUSHBOOH)), listOf(AiFlag("E476", "PGPR", "E476", Status.MUSHBOOH, "?")))
        assertEquals(Verdict.LOOKS_HALAL, report("", ai = guess).verdict)
    }

    @Test fun `an additive that is on the label is never lost`() {
        assertEquals(listOf("E476"), report("", ai = answer("Sugar, soy lecithin, E476")).flagged.map { it.entry?.id })
        assertEquals(listOf("E476"), report("", ai = answer("sucre, émulsifiants: lécithine de soja, polyglycerol poly-\nricinoleate")).flagged.map { it.entry?.id })
        // Words the app doesn't know. The model's English name or its E-number fills in.
        val chinese = report("", ai = answer("白砂糖,可可脂,聚甘油蓖麻醇酯", additives = listOf(AiAdditive("聚甘油蓖麻醇酯", "Polyglycerol polyricinoleate", "E322", Status.HALAL))))
        assertEquals(listOf("E476"), chinese.flagged.map { it.entry?.id })
        assertEquals("聚甘油蓖麻醇酯", chinese.flagged.single().printed)
        val hungarian = report("", ai = answer("cukor, poliglicerin-poliricinoleát", additives = listOf(AiAdditive("poliglicerin-poliricinoleát", "Polyglycerin polyricinoleat", "E476", Status.MUSHBOOH))))
        assertEquals(listOf("E476"), hungarian.flagged.map { it.entry?.id })
        // Pork stays, even if the model forgot to copy it.
        assertEquals(Verdict.HARAM, report("", ai = answer("Sugar, 明胶", flags = listOf(AiFlag("猪明胶", "Pork gelatin", "E441", Status.HARAM, "Pork")))).verdict)
        // An emulsifier without a name is a fair worry, but it has no E-number.
        val vague = report("", ai = answer("Sugar, emulsifier", Status.MUSHBOOH, flags = listOf(AiFlag("emulsifier", "Emulsifier", "E471", Status.MUSHBOOH, "Source not stated"))))
        assertEquals(listOf("emulsifier"), vague.flagged.map { it.label })
    }

    @Test fun `lecithin with a plant source is halal however it is printed`() {
        for (label in listOf(
            "emulsifier (lecithins (from soya))", "E322 (soya)", "эмульгатор E322 (соевый)", "лецитины (из подсолнечника)", "emulgator: lecytyna sojowa", "Emulgator Lecithine (Sonnenblumen)",
            "emulsionante: lecitina de soja", "emülgatör (ayçiçek lesitini E322)", "эмульгатор соєвий лецитин", "soy lecitine",
        )) assertEquals(label, emptySet<String>(), flagged(label))
        for (label in listOf("soybean oil, lecithin", "соевая мука, лецитин", "lecithin, soy protein")) assertEquals(label, setOf("E322"), flagged(label))
    }

    @Test fun `words on both sides of a comma are not one ingredient`() {
        assertEquals(setOf("gelatin"), flagged("gelatin, fish oil"))
        assertEquals(setOf("gelatin"), flagged("желатин, рыбный жир"))
        assertEquals(emptySet<String>(), flagged("malt drink, 0,0% alcohol"))
    }

    @Test fun `every additive is known by its name as well as its number`() {
        for (entry in database.entries.filter { it.code != null && it.keywords.isNotEmpty() }) for (name in entry.allNames) {
            val words = name.substringBefore(" (")
            val known = analyzer.identify(words, Madhab.HANAFI)
            if (known != null) assertEquals("$words of ${entry.id}", entry.id, known.entry?.id ?: entry.id)
        }
        assertEquals(setOf("E330", "E211", "E415", "E500"), ids("лимонная кислота, бензоат натрия, ксантановая камедь, гидрокарбонат натрия"))
        assertEquals(setOf("E330", "E202"), ids("Su, sitrik asit, potasyum sorbat"))
    }

    @Test fun `an unreadable photo is not called halal`() =
        assertEquals(Verdict.UNKNOWN, report("", ai = answer("citric acid", Status.HALAL, readable = false)).verdict)

    @Test fun `the database wins over the AI`() {
        val lax = report("", ai = answer("Sugar, E120", additives = listOf(AiAdditive("E120", "Carmine", "E120", Status.HALAL))))
        assertEquals(Verdict.HARAM, lax.verdict)
        val strict = report("", ai = answer("Sugar, E330", Status.HARAM, listOf(AiAdditive("E330", "Citric acid", "E330", Status.HARAM)), listOf(AiFlag("citric acid", "Citric acid", "E330", Status.HARAM, "wrong"))))
        assertEquals(Verdict.LOOKS_HALAL, strict.verdict)
        assertEquals(emptyList<Any>(), strict.flagged)
    }

    @Test fun `the AI fills the gaps the database leaves`() {
        // E521 isn't on the source list, so it stays doubtful even when the model calls it halal.
        val stranger = report("Water", codes = listOf("E521"), ai = answer("Water", additives = listOf(AiAdditive("E521", "Aluminium sodium sulphate", "E521", Status.HALAL))))
        assertEquals(Verdict.DOUBTFUL, stranger.verdict)
        assertTrue(stranger.flagged.single().unknownCode)
        val extra = report("", ai = answer("Duck confit", Status.MUSHBOOH, flags = listOf(AiFlag("Duck confit", "Duck confit", null, Status.MUSHBOOH, "No certificate"))))
        assertEquals(Verdict.DOUBTFUL, extra.verdict)
        assertEquals("No certificate", extra.flagged.single().reason)
        assertEquals(Verdict.CERTIFIED, report("", ai = answer("Water", certificate = true)).verdict)
        assertEquals(Verdict.UNKNOWN, report("", ai = answer(verdict = null, readable = false)).verdict)
    }

    @Test fun `numbers off the source list are never halal`() {
        assertEquals(null, database.byCode("E951", Madhab.HANAFI))
        assertEquals(Verdict.DOUBTFUL, report("Water, sweetener E951").verdict)
        // Printed only as a word, with the number from the model.
        val sweet = report("", ai = answer("Water, aspartame", additives = listOf(AiAdditive("aspartame", "aspartame", "E951", Status.HALAL))))
        assertEquals(Verdict.DOUBTFUL, sweet.verdict)
        assertEquals("E951 aspartame", sweet.flagged.single().label)
        // A wrong number for a known word is the model's mistake, not a stranger.
        val lecithin = report("", ai = answer("Sugar, soy lecithin", additives = listOf(AiAdditive("soy lecithin", "soy lecithin", "E476", Status.HALAL))))
        assertEquals(Verdict.LOOKS_HALAL, lecithin.verdict)
    }

    @Test fun `the source's haram list and alcohol are most likely haram`() {
        for (code in listOf("E441", "E542", "E904")) assertEquals(code, Status.LIKELY_HARAM, database.byCode(code, Madhab.SHAFII)!!.status(Madhab.SHAFII))
        assertEquals(Verdict.LIKELY_HARAM, report("Sugar, gelatin, citric acid").verdict)
        assertEquals(Verdict.LIKELY_HARAM, report("Sugar, E904").verdict)
        assertEquals(Verdict.LIKELY_HARAM, report("Cream, alcohol").verdict)
        assertEquals(Verdict.HARAM, report("Cream, alcohol", Madhab.SHAFII).verdict)
        assertEquals(Verdict.HARAM, report("Sugar, gelatin, carmine").verdict)
        assertEquals(Verdict.CERTIFIED, report("Sugar, gelatin", label = true).verdict)
        assertEquals(listOf("gelatin"), report("Sugar, gelatin, E471").likelyHaram.map { it.entry?.id })
    }

    @Test fun `doubtful notes say when it would be haram`() {
        for (entry in database.entries.filter { it.status(Madhab.HANAFI) == Status.MUSHBOOH || it.status(Madhab.HANAFI) == Status.LIKELY_HARAM }) {
            val note = entry.note(Language.EN) ?: continue
            if (entry.id in setOf("horse", "wine_vinegar", "shrimp", "seafood", "crab")) continue
            assertTrue("${entry.id}: $note", "haram" in note.lowercase() || "doubtful" in note.lowercase())
        }
        assertTrue(database.byCode("E170", Madhab.HANAFI)!!.note(Language.EN)!!.contains("Haram if"))
    }

    @Test fun `the front of the package counts`() {
        fun front(name: String, text: String, vararg flags: AiFlag, mark: Vegetarian? = null) =
            report("", ai = AiAnswer(false, "", false, emptyList(), flags.toList(), null, "", productName = name, frontText = text, vegetarian = mark))
        val pork = front("Pork sausages", "", AiFlag("Pork", "Pork", null, Status.HARAM, "Pork", Seen.PACKAGE))
        assertEquals(Verdict.HARAM, pork.verdict)
        val gummies = front("Gummy bears", "Fruit flavour", AiFlag("Gelatin", "Gelatin", null, Status.MUSHBOOH, "Usually made with gelatin", Seen.TYPICAL))
        assertEquals(Verdict.DOUBTFUL, gummies.verdict)
        assertTrue(gummies.flagged.single().typical)
        assertEquals("Gummy bears", gummies.front?.name)
        // A vegetarian mark rules out the animal guesses, but not alcohol.
        assertEquals(Verdict.UNKNOWN, front("Gummy bears", "", AiFlag("Gelatin", "Gelatin", null, Status.MUSHBOOH, "", Seen.TYPICAL), mark = Vegetarian.VEGETARIAN).verdict)
        assertEquals(Verdict.DOUBTFUL, front("Tiramisu", "", AiFlag("Alcohol", "Alcohol", null, Status.MUSHBOOH, "", Seen.TYPICAL), mark = Vegetarian.VEGETARIAN).verdict)
        // With a real ingredient list the guesses don't count.
        val listed = report("Sugar, glucose syrup, pectin", ai = answer("Sugar, glucose syrup, pectin", flags = listOf(AiFlag("Gelatin", "Gelatin", null, Status.MUSHBOOH, "", Seen.TYPICAL))))
        assertEquals(Verdict.LOOKS_HALAL, listed.verdict)
        // Nothing worrying on the front, and no list: the app can't say.
        val water = front("Still water", "Natural mineral water")
        assertEquals(Verdict.UNKNOWN, water.verdict)
        assertEquals("Natural mineral water", water.front?.text)
    }

    @Test fun `a searched word the list doesn't have`() {
        fun ruling(english: String, kind: String = "", code: String? = null, status: Status = Status.HALAL, haramIf: String = "") =
            AiRuling(true, english.replaceFirstChar(Char::uppercase), english, kind, code, status, "Because.", haramIf)
        // The list decides by the wider group: abalone is shellfish.
        val abalone = judge.rule("abalone", ruling("abalone", "shellfish", status = Status.HALAL), Madhab.HANAFI, Language.EN, "Model")!!
        assertEquals("shellfish", abalone.entry?.id)
        assertEquals(Status.HARAM, abalone.status)
        assertEquals(Status.HALAL, judge.rule("abalone", ruling("abalone", "shellfish"), Madhab.SHAFII, Language.EN, "Model")!!.status)
        assertTrue(abalone.asked!!.matched)
        assertEquals("Abalone", abalone.label)
        // Words the list already has whole get no "Ask AI". Parts of a name do.
        assertEquals("mussels", analyzer.named("Scallop")?.id)
        assertEquals("crab", analyzer.named("краб")?.id)
        assertEquals("gelatin", analyzer.named("Gelatin")?.id)
        assertEquals(null, analyzer.named("beef jerky"))
        assertEquals(null, analyzer.named("abalone"))
        // Bacon by its English name.
        assertEquals("pork", judge.rule("бекон", ruling("bacon"), Madhab.HANAFI, Language.EN, "Model")!!.entry?.id)
        // Nothing on the list: the model's own ruling, with when it would be haram.
        val quinoa = judge.rule("kinoa", ruling("quinoa", "grain", haramIf = "Never."), Madhab.HANAFI, Language.EN, "Model")!!
        assertEquals(null, quinoa.entry)
        assertEquals(Status.HALAL, quinoa.status)
        assertEquals("Because.", quinoa.reason)
        assertEquals("Never.", quinoa.asked!!.haramIf)
        // A number off the list is never halal.
        val sweet = judge.rule("aspartame", ruling("aspartame", code = "E951"), Madhab.HANAFI, Language.EN, "Model")!!
        assertEquals(Status.MUSHBOOH, sweet.status)
        assertTrue(sweet.unknownCode)
        assertEquals("E951 Aspartame", sweet.label)
        // A number on the list decides when the name fits it.
        assertEquals("E120", judge.rule("cochineal", ruling("carmine", code = "E120"), Madhab.HANAFI, Language.EN, "Model")!!.entry?.id)
        assertEquals(null, judge.rule("asdf", AiRuling(false, "", "", "", null, Status.MUSHBOOH, "", ""), Madhab.HANAFI, Language.EN, "Model"))
    }

    @Test fun `an overruled AI explanation is not shown`() {
        val wrong = answer("sugar, carmine", verdict = Status.HALAL).copy(explanation = "Looks fine.")
        assertEquals(Verdict.HARAM, report("", ai = wrong).verdict)
        assertEquals(null, report("", ai = wrong).explanation)
        assertEquals("Looks fine.", report("", ai = wrong.copy(ingredientsText = "sugar, water")).explanation)
    }

    private fun web(text: String, match: Match = Match.EXACT, pages: Int = 1, verdict: Status = Status.HALAL, flags: List<AiFlag> = emptyList(), medicine: Boolean = false) =
        WebAnswer(answer(text, verdict, flags = flags).copy(productName = "Product", medicine = medicine), match, List(pages) { WebPage("shop.kz", "https://shop.kz/$it") })

    @Test fun `ingredients from the internet are judged like a label`() {
        assertEquals("AI found the list, so AI is named", Verdict.AI_HALAL, judge.judge(web("sugar, water, salt"), null, Madhab.HANAFI, Language.EN).verdict)
        assertEquals(Verdict.HARAM, judge.judge(web("sugar, carmine"), null, Madhab.HANAFI, Language.EN).verdict)
        // The list decides even when the model calls it halal.
        assertTrue(judge.judge(web("ibuprofen, glycerol, gelatin", medicine = true), null, Madhab.HANAFI, Language.EN).verdict in setOf(Verdict.DOUBTFUL, Verdict.LIKELY_HARAM))
    }

    @Test fun `what AI only remembers is never green and never certain`() {
        val fine = judge.judge(web("sugar, water, salt", pages = 0), null, Madhab.HANAFI, Language.EN)
        assertEquals(Verdict.UNKNOWN, fine.verdict)
        assertEquals(null, fine.explanation)
        val bad = judge.judge(web("sugar, carmine", pages = 0), null, Madhab.HANAFI, Language.EN)
        assertEquals(Verdict.LIKELY_HARAM, bad.verdict)
        assertTrue(bad.flagged.isNotEmpty() && bad.flagged.none { it.status == Status.HARAM })
    }

    @Test fun `a web page can't lend its halal mark to the package`() {
        val certified = web("sugar, water").let { it.copy(answer = it.answer.copy(certificateVisible = true)) }
        assertEquals(Verdict.AI_HALAL, judge.judge(certified, null, Madhab.HANAFI, Language.EN).verdict)
    }

    private fun found(report: Report, vararg findings: Finding, pages: Int = 1) =
        judge.settle(report, report.open, DoubtAnswer(findings.withIndex().associate { it.index to it.value }, "All clear.", List(pages) { WebPage("maker.com", "https://maker.com") }))
    private fun general(status: Status) = Finding(status, "From rapeseed oil.", aboutProduct = false)
    private fun inProduct(status: Status) = Finding(status, "The maker says it is from plants.", aboutProduct = true)

    @Test fun `AI can clear a number that isn't on the list, under its own label`() {
        val freddo = veg("Sugar, cocoa butter, milk, emulsifiers (E442, E476)")
        assertEquals(Verdict.DOUBTFUL, freddo.verdict)
        assertEquals(listOf("E442"), freddo.open.map { it.label })
        val settled = found(freddo, general(Status.HALAL))
        assertEquals("never the list's own halal", Verdict.AI_HALAL, settled.verdict)
        assertTrue(settled.flagged.isEmpty())
        assertEquals(listOf("E442"), settled.fine.filter { it.byAi }.map { it.label })
        assertEquals("All clear.", settled.explanation)
        assertTrue("the list's own are not marked as AI's", settled.fine.any { !it.byAi })
    }

    @Test fun `what the list calls doubtful needs a page about this product`() {
        val cake = report("Flour, sugar, E471")
        val general = found(cake, general(Status.HALAL))
        assertEquals(Verdict.DOUBTFUL, general.verdict)
        assertEquals("the reason is still shown", "From rapeseed oil.", general.flagged.single().found?.reason)
        assertEquals("a summary that says otherwise is not", null, general.explanation)
        assertEquals(Verdict.AI_HALAL, found(cake, inProduct(Status.HALAL)).verdict)
        assertEquals(Verdict.HARAM, found(cake, inProduct(Status.HARAM)).verdict)
        assertEquals(Verdict.LIKELY_HARAM, found(cake, general(Status.HARAM)).verdict)
        assertEquals("one answer is missing", Verdict.DOUBTFUL, found(report("E471, E442"), inProduct(Status.HALAL)).verdict)
    }

    @Test fun `memory and alcohol never turn halal`() {
        val sweets = report("Sugar, E442")
        assertEquals(Verdict.DOUBTFUL, found(sweets, inProduct(Status.HALAL), pages = 0).verdict)
        assertEquals(Verdict.LIKELY_HARAM, found(sweets, inProduct(Status.HARAM), pages = 0).verdict)
        val drink = report("Water, alcohol, E442")
        assertEquals(listOf("E442"), drink.open.map { it.label })
        assertTrue(found(drink, inProduct(Status.HALAL)).verdict in setOf(Verdict.LIKELY_HARAM, Verdict.HARAM))
        assertTrue("nothing to ask about a haram product", report("Pork, E442").open.isEmpty())
    }
}
