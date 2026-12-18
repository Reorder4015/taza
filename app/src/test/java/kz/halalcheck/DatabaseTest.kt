package kz.halalcheck

import java.io.File
import kz.halalcheck.data.Database
import kz.halalcheck.data.Language
import kz.halalcheck.data.Madhab
import kz.halalcheck.data.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

val database: Database by lazy { Database.parse(File("src/main/assets/db.json").readText()) }

class DatabaseTest {
    private fun first(query: String) = database.search(query).firstOrNull()?.id

    @Test fun `finds by code in every common spelling`() {
        for (query in listOf("120", "e120", "E120", "E-120", "e 120", "Е120", "е120")) assertEquals(query, "E120", first(query))
        assertEquals("E150", first("150d"))
        assertEquals("gelatin", first("441"))
        assertEquals(listOf("E100", "E101", "E102"), database.search("10").take(3).map { it.id })
    }

    @Test fun `finds by name and alias in every language`() {
        val expected = mapOf(
            "carmine" to "E120", "cochineal" to "E120", "кармин" to "E120", "koşnil" to "E120", "kosnil" to "E120",
            "gelatin" to "gelatin", "желатин" to "gelatin", "jelatin" to "gelatin", "lecithin" to "E322", "лецитин" to "E322",
            "msg" to "E621", "глутамат натрия" to "E621", "лимонная" to "E330", "лимон қышқылы" to "E330", "лимон кышкылы" to "E330",
            "pork" to "pork", "шошқа" to "pork", "domuz" to "pork", "peynir" to "cheese", "curcumin" to "E100",
        )
        for ((query, id) in expected) assertEquals(query, id, first(query))
    }

    @Test fun `tolerates typos`() {
        for ((query, id) in mapOf("carmnie" to "E120", "gelatine" to "gelatin", "gellatin" to "gelatin", "lecitin" to "E322", "tartrazin" to "E102", "желотин" to "gelatin"))
            assertTrue("$query -> ${database.search(query).take(3).map { it.id }}", database.search(query).take(3).any { it.id == id })
        assertTrue(database.search("zzzzqqq").isEmpty())
        assertTrue(database.search("  ").isEmpty())
    }

    @Test fun `falls back from sub codes`() {
        val m = Madhab.HANAFI
        assertEquals("E472", database.byCode("E472e", m)?.id)
        assertEquals("E450", database.byCode("E452", m)?.id)
        assertEquals("E407", database.byCode("E407a", m)?.id)
        assertEquals("E160 takes the strictest variant", Status.MUSHBOOH, database.byCode("E160", m)?.status(m))
        assertNull(database.byCode("E999", m))
    }

    @Test fun `madhabs differ where they should`() {
        val carmine = database.byCode("E120", Madhab.HANAFI)!!
        assertEquals(listOf(Status.HARAM, Status.LIKELY_HARAM, Status.LIKELY_HARAM, Status.HARAM), Madhab.entries.map(carmine::status))
        val squid = database.entries.first { it.id == "squid" }
        assertEquals(listOf(Status.HARAM, Status.HALAL, Status.HALAL, Status.HALAL), Madhab.entries.map(squid::status))
    }

    @Test fun `every entry is complete in every language`() {
        assertEquals(273, database.entries.size)
        for (entry in database.entries) for (language in Language.entries) {
            assertTrue("${entry.id} $language", entry.name(language).isNotBlank())
            val needsNote = Madhab.entries.any { entry.status(it) != Status.HALAL }
            if (needsNote) assertTrue("${entry.id} note $language", !entry.note(language).isNullOrBlank())
        }
    }

    @Test fun `search stays far below 50 ms`() {
        val queries = listOf("1", "e4", "carm", "gelatn", "моно и диглицериды", "polyglycerol esters", "xyzxyzxyz")
        repeat(30) { queries.forEach(database::search) }
        for (query in queries) {
            val start = System.nanoTime()
            repeat(10) { database.search(query) }
            val ms = (System.nanoTime() - start) / 10 / 1e6
            println("search \"$query\": %.2f ms".format(ms))
            assertTrue("$query took $ms ms", ms < 10)
        }
    }

    @Test fun `the full list is in number order and names its source`() {
        val numbers = database.numbered
        assertEquals(numbers.map { it.number }.sorted(), numbers.map { it.number })
        assertEquals("E100", numbers.first().code)
        assertEquals("codes from the source table", 238, numbers.count { it.fromTable })
        assertEquals(false, database.entries.single { it.id == "gelatin" }.fromTable)
    }
}
