package dev.daloni.aqw.providers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BuiltInProvidersTest {
    @Test
    fun providersHaveUniqueIdsAndRequiredCredentials() {
        val registry = BuiltInProviders.registry()
        assertEquals(BuiltInProviders.all.size, registry.all.map { it.id }.toSet().size)
        assertTrue(registry.all.all { provider -> provider.credentialSpec.fields.any { it.required } })
    }
}
