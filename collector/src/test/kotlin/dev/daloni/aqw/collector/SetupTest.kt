package dev.daloni.aqw.collector

import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SetupTest {
    @Test
    fun keepsReachableDestinationByDefault() {
        val prompts = mutableListOf<String>()
        val destination = chooseSetupSink(reachable = true) {
            prompts += it
            ""
        }

        assertEquals(SetupSink.KEEP, destination)
        assertEquals(1, prompts.size)
        assertTrue(prompts.single().startsWith("Keep"))
    }

    @Test
    fun defaultsToGistWhenNoDestinationIsReachable() {
        assertEquals(SetupSink.GIST, chooseSetupSink(reachable = false) { "" })
    }

    @Test
    fun acceptsNtfyAfterDecliningExistingDestinationAndCorrectingInvalidChoice() {
        val replies = listOf("n", "3", "2").iterator()
        assertEquals(SetupSink.NTFY, chooseSetupSink(reachable = true) { replies.next() })
    }

    @Test
    fun linksToClassicTokenFormWithOnlyGistScope() {
        val url = URI(GIST_TOKEN_URL)

        assertEquals("https", url.scheme)
        assertEquals("github.com", url.host)
        assertEquals("/settings/tokens/new", url.path)
        assertEquals("scopes=gist&description=aqw-collector", url.query)
    }
}
