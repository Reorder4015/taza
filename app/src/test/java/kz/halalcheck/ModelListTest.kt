package kz.halalcheck

import kz.halalcheck.ai.ModelList
import kz.halalcheck.ai.Price
import kz.halalcheck.ai.Provider
import kz.halalcheck.ai.Strength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Replies in the shape each provider's docs describe, cut down to what matters. */
class ModelListTest {
    private fun gemini(vararg ids: String, method: String = "generateContent") =
        """{"models":[${ids.joinToString { """{"name":"models/$it","displayName":"${ModelList.title(it)}","supportedGenerationMethods":["$method","countTokens"],"thinking":true}""" }}]}"""

    private fun ids(provider: Provider, body: String) = ModelList.parse(provider, body).map { it.id }

    @Test fun `gemini list keeps photo readers and recommends the newest quick one`() {
        val models = ModelList.parse(
            Provider.GEMINI,
            gemini(
                "gemini-2.5-flash-lite", "gemini-3.5-flash-lite", "gemini-4-carbon", "gemini-4-hydrogen", "gemini-helium", "gemini-3.6-flash", "gemini-3.6-flash-001",
                "gemini-flash-lite-latest", "gemini-3.8-flash-tts", "gemini-live-1", "gemini-3.1-flash-image", "gemini-embedding-2", "gemini-robotics-er-2-preview", "gemma-4-27b-it",
            ),
        )
        val ids = models.map { it.id }
        assertEquals("gemini-3.5-flash-lite", ids.first())
        assertEquals(setOf("gemini-2.5-flash-lite", "gemini-3.5-flash-lite", "gemini-4-carbon", "gemini-4-hydrogen", "gemini-helium", "gemini-3.6-flash"), ids.toSet())
        assertTrue("newest first", ids.indexOf("gemini-4-carbon") < ids.indexOf("gemini-3.6-flash") && ids.indexOf("gemini-3.6-flash") < ids.indexOf("gemini-2.5-flash-lite"))
        assertEquals("known prices are kept", Price.FREE_TIER, models.first().price)
        assertEquals("LOW", models.single { it.id == "gemini-3.6-flash" }.effort)
        assertEquals("no thinking level before Gemini 3", null, models.single { it.id == "gemini-2.5-flash-lite" }.effort)
        assertEquals(emptyList<String>(), ids(Provider.GEMINI, gemini("gemini-3.5-flash-lite", method = "bidiGenerateContent")))
    }

    @Test fun `a newer quick model takes over the recommendation by itself`() {
        assertEquals("gemini-4.5-flash-lite", ids(Provider.GEMINI, gemini("gemini-3.5-flash-lite", "gemini-4.5-flash-lite", "gemini-5-flash-lite-preview", "gemini-5-carbon")).first())
        assertEquals("without one, the known one stays", "gemini-5-flash", ids(Provider.GEMINI, gemini("gemini-5-flash")).first())
    }

    @Test fun `claude list reads capabilities`() {
        fun row(id: String, name: String, date: String, lifecycle: String = "active", image: Boolean = true, low: Boolean = true) =
            """{"type":"model","id":"$id","display_name":"$name","created_at":"$date","lifecycle":"$lifecycle","capabilities":{"image_input":{"supported":$image},"effort":{"supported":$low,"low":{"supported":$low}}}}"""
        val models = ModelList.parse(
            Provider.CLAUDE,
            """{"data":[${listOf(
                row("claude-opus-5-5", "Claude Opus 5.5", "2026-09-21T00:00:00Z"), row("claude-haiku-5-5", "Claude Haiku 5.5", "2026-10-15T00:00:00Z"),
                row("claude-haiku-4-5-20251001", "Claude Haiku 4.5", "2025-10-01T00:00:00Z", low = false), row("claude-opus-4-6", "Claude Opus 4.6", "2026-02-01T00:00:00Z", lifecycle = "deprecated"),
                row("claude-text-1", "Claude Text", "2026-11-01T00:00:00Z", image = false),
            ).joinToString()}],"has_more":false}""",
        )
        assertEquals(listOf("claude-haiku-5-5", "claude-opus-5-5", "claude-haiku-4-5-20251001"), models.map { it.id })
        assertEquals(null, models.last().effort)
        assertEquals(Strength.STRONGEST, models[1].strength)
    }

    @Test fun `openai list leaves out special editions and dated copies`() {
        val names = listOf("gpt-6-luna", "gpt-6-luna-2026-08-01", "gpt-6.3-astra", "gpt-6.2-sol", "gpt-5-mini", "gpt-4.1", "gpt-realtime-2.1", "gpt-6-cyber", "gpt-image-2.6-flare", "gpt-5.1-codex", "o4-mini", "text-embedding-4", "gpt-5-pro")
        val body = """{"object":"list","data":[${names.mapIndexed { i, id -> """{"id":"$id","object":"model","created":${1_790_000_000 - i},"owned_by":"openai"}""" }.joinToString()}]}"""
        val models = ModelList.parse(Provider.OPENAI, body)
        assertEquals(listOf("gpt-6-luna", "gpt-6.3-astra", "gpt-6.2-sol", "gpt-5-mini"), models.map { it.id })
        assertEquals("GPT-5 Mini", models.last().label)
    }

    @Test fun `grok list goes by price`() {
        fun row(id: String, input: Int, output: Int, modalities: String = "\"text\",\"image\"") =
            """{"id":"$id","created":1,"input_modalities":[$modalities],"output_modalities":["text"],"prompt_text_token_price":$input,"completion_text_token_price":$output,"capabilities":{"reasoning_effort":["low","high"]}}"""
        val models = ModelList.parse(Provider.GROK, """{"models":[${row("grok-5", 20_000, 60_000)},${row("grok-5-fast", 2_000, 5_000)},${row("grok-code", 2_000, 5_000, "\"text\"")}]}""")
        assertEquals(listOf("grok-5-fast", "grok-5"), models.map { it.id })
        assertEquals(listOf(Price.UNDER_A_CENT, Price.FEW_CENTS), models.map { it.price })
        assertFalse("grok-code" in models.map { it.id })
    }

    @Test fun `versions can be compared`() {
        assertEquals(listOf(305, 400, 505, 405, 602), listOf("gemini-3.5-flash-lite", "gemini-4-carbon", "claude-haiku-5-5", "claude-haiku-4-5-20251001", "gpt-6.2-sol").map(ModelList::version))
        assertTrue(ModelList.version("gemini-helium") > ModelList.version("gemini-4-carbon"))
    }
}
