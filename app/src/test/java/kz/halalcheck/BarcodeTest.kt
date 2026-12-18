package kz.halalcheck

import kz.halalcheck.net.expandUpcE
import kz.halalcheck.net.isProductCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeTest {
    private fun checkDigit(code: String) = code.dropLast(1).reversed()
        .mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 3 else 1 }.sum().let { (10 - it % 10) % 10 }

    @Test fun `expands short US codes to full length`() {
        assertEquals("042100005264", expandUpcE("04252614"))
        assertEquals("012345000058", expandUpcE("01234558"))
        // The check digit is worked out from the long form, so it proves the expansion.
        for (code in listOf("04252614", "01234558")) {
            val full = expandUpcE(code)
            assertEquals(12, full.length)
            assertEquals(full.last().digitToInt(), checkDigit(full))
        }
        assertEquals("4006381333931", expandUpcE("4006381333931"))
    }

    @Test fun `numbers read off a photo must pass the check digit`() {
        for (code in listOf("4006381333931", "96385074", "036000291452", "5000295142893")) assertTrue(code, isProductCode(code))
        for (code in listOf("4006381333932", "400638133393", "abc", "", "40063813339311")) assertFalse(code, isProductCode(code))
    }
}
