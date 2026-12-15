package ru.nomadbudget.domain.repository

import kotlinx.serialization.Serializable
import ru.nomadbudget.domain.logic.StrategySettings

@Serializable
data class StrategyDraft(
    val id: String,
    val name: String,
    val date: String,
    val base: String,
    val precision: Int,
    val settings: StrategySettings,
)

interface StrategyRepository {
    fun list(owner: String): List<StrategyDraft>
    fun save(owner: String, draft: StrategyDraft)
    fun delete(owner: String, id: String)
}
