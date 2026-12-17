package com.pocket.dev.ui

import com.pocket.dev.model.AgentKind
import com.pocket.dev.model.ProviderKind
import com.pocket.dev.model.ProviderProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The provider screen splits saved profiles into "Your providers" (connect accounts)
 * and "Manual" (custom endpoints). A custom profile must appear once, in Manual only.
 */
class ProviderSectionsTest {
    private fun profile(id: String, kind: ProviderKind) =
        ProviderProfile(kind = kind, id = id, name = id)

    @Test
    fun customProfilesAreOnlyListedInManual() {
        val profiles = listOf(
            profile("openrouter", ProviderKind.LLM_ROUTER),
            profile("custom-1", ProviderKind.CUSTOM),
            profile("deepseek", ProviderKind.DEEPSEEK),
        )
        assertEquals(listOf("custom-1"), ProviderSections.manual(profiles).map { it.id })
    }

    @Test
    fun accountsSkipCustomProfilesButKeepSavedOrder() {
        val profiles = listOf(
            profile("openrouter", ProviderKind.LLM_ROUTER),
            profile("custom-1", ProviderKind.CUSTOM),
            profile("deepseek", ProviderKind.DEEPSEEK),
        )
        assertEquals(listOf("openrouter", "deepseek"), ProviderSections.accounts(profiles).map { it.id })
    }

    @Test
    fun connectGridHidesCustomAndHasNoDuplicates() {
        val kinds = ProviderSections.connectKinds(AgentKind.CLAUDE_CODE)
        assertFalse(kinds.contains(ProviderKind.CUSTOM))
        assertEquals(kinds.size, kinds.distinct().size)
    }
}
