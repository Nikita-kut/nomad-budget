package ru.nomadbudget.data.local

import kotlinx.serialization.json.Json
import ru.nomadbudget.domain.repository.KeyValueStore
import ru.nomadbudget.domain.repository.StrategyDraft
import ru.nomadbudget.domain.repository.StrategyRepository

class StrategyStore(private val store: KeyValueStore, private val user: () -> String?) : StrategyRepository {
    private val prefix = "strategy:v1:"

    private fun checkOwner(owner: String) = check(owner.isNotBlank() && user() == owner)

    override fun list(owner: String): List<StrategyDraft> {
        checkOwner(owner)
        return store.keys(prefix).map { key ->
            Json.decodeFromString<StrategyDraft>(requireNotNull(store.get(key))).also {
                check(key == prefix + it.id)
            }
        }.sortedBy { it.name }
    }

    override fun save(owner: String, draft: StrategyDraft) {
        checkOwner(owner)
        require(draft.id.isNotBlank() && draft.name.isNotBlank())
        val value = Json.encodeToString(StrategyDraft.serializer(), draft)
        store.put(prefix + draft.id, value)
        check(store.get(prefix + draft.id) == value)
    }

    override fun delete(owner: String, id: String) {
        checkOwner(owner)
        store.remove(prefix + id)
        check(store.get(prefix + id) == null)
    }
}
