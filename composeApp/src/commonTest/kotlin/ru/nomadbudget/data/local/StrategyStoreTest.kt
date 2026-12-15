package ru.nomadbudget.data.local

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategyRange
import ru.nomadbudget.domain.repository.StrategyDraft

class StrategyStoreTest {
    @Test
    fun staleSessionCannotReadOverwriteOrDeleteDrafts() {
        var owner: String? = "first"
        val raw = InMemoryStore()
        val store = StrategyStore(UserScopedStore(raw) { owner }) { owner }
        val draft = StrategyDraft("a", "Plan", "2026-10-01", "USD", 2,
            StrategySettings(locks = setOf("order"), ranges = mapOf("expenses" to StrategyRange(0, 1234))))
        store.save("first", draft)
        assertEquals(listOf(draft), store.list("first"))
        owner = "second"
        assertTrue(store.list("second").isEmpty())
        assertFails { store.list("first") }
        assertFails { store.save("first", draft) }
        assertFails { store.delete("first", "a") }
        store.save("second", draft.copy(name = "B"))
        store.delete("second", "a")
        owner = "first"
        assertEquals(listOf(draft), store.list("first"))
        owner = null
        assertFails { store.list("first") }
    }
}
