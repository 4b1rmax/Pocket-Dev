package com.pocket.dev.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Reordering or editing a provider used to reset the active profile to the first row
 * because AppPreferences.saveProviderProfiles always wrote profiles.first().id.
 */
class ActiveProviderProfileTest {
    private fun profile(id: String, kind: ProviderKind = ProviderKind.CUSTOM) =
        ProviderProfile(kind = kind, id = id, name = id, baseUrl = "https://example.test", model = "m")

    @Test
    fun keepsTheCurrentActiveProfileAcrossAReorder() {
        val profiles = listOf(profile("a"), profile("b"), profile("c"))
        assertEquals("c", resolveActiveProviderProfileId(profiles, currentId = "c"))
    }

    @Test
    fun keepsTheCurrentActiveProfileAfterAnEdit() {
        val profiles = listOf(profile("a"), profile("b"))
        assertEquals("b", resolveActiveProviderProfileId(profiles, currentId = "b"))
    }

    @Test
    fun fallsBackToTheFirstProfileWhenTheActiveOneWasDeleted() {
        val profiles = listOf(profile("a"), profile("c"))
        assertEquals("a", resolveActiveProviderProfileId(profiles, currentId = "b"))
    }

    @Test
    fun usesTheExplicitFallbackWhenItStillExists() {
        val profiles = listOf(profile("a"), profile("c"))
        assertEquals("c", resolveActiveProviderProfileId(profiles, currentId = "b", fallbackId = "c"))
    }

    @Test
    fun ignoresAFallbackThatNoLongerExists() {
        val profiles = listOf(profile("a"))
        assertEquals("a", resolveActiveProviderProfileId(profiles, currentId = null, fallbackId = "gone"))
    }

    @Test
    fun returnsNullForAnEmptyList() {
        assertNull(resolveActiveProviderProfileId(emptyList(), currentId = "a"))
    }
}
