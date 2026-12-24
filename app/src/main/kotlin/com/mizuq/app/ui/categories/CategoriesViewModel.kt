package com.mizuq.app.ui.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategoryKind
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.stats.CategoryBreakdownItem
import com.mizuq.domain.stats.DateRange
import com.mizuq.domain.stats.GetBasicStatsUseCase
import com.mizuq.domain.stats.StatsQuery
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

data class CategoriesUiState(
    val categories: List<Category> = emptyList(),
    val expenseBreakdown: List<CategoryBreakdownItem> = emptyList(),
    val incomeBreakdown: List<CategoryBreakdownItem> = emptyList(),
    val showArchived: Boolean = false,
    val isEditorOpen: Boolean = false,
    val editingCategory: Category? = null,
    val draftName: String = "",
    val draftKind: CategoryKind = CategoryKind.EXPENSE,
    val draftColor: String = "#64B5F6",
)

@HiltViewModel
class CategoriesViewModel
    @Inject
    constructor(
        private val categoryRepository: CategoryRepository,
        private val basicStatsUseCase: GetBasicStatsUseCase,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(CategoriesUiState())
        val state: StateFlow<CategoriesUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                categoryRepository.observeCategories(includeArchived = true).collect { all ->
                    val zone = ZoneId.systemDefault()
                    val today = LocalDate.now(zone)
                    val month = YearMonth.from(today)
                    val stats =
                        basicStatsUseCase(
                            query =
                                StatsQuery(
                                    range = DateRange(month.atDay(1), month.plusMonths(1).atDay(1)),
                                    accountIds = null,
                                    zone = zone,
                                    today = today,
                                ),
                        )
                    mutableState.update { current ->
                        current.copy(
                            categories = all,
                            expenseBreakdown = stats.expenseByCategory,
                            incomeBreakdown = stats.incomeByCategory,
                        )
                    }
                }
            }
        }

        fun toggleShowArchived() {
            mutableState.update { it.copy(showArchived = !it.showArchived) }
        }

        fun openNew(kind: CategoryKind = CategoryKind.EXPENSE) {
            mutableState.update {
                it.copy(
                    isEditorOpen = true,
                    editingCategory = null,
                    draftName = "",
                    draftKind = kind,
                    draftColor = "#64B5F6",
                )
            }
        }

        fun openEdit(category: Category) {
            mutableState.update {
                it.copy(
                    isEditorOpen = true,
                    editingCategory = category,
                    draftName = category.name,
                    draftKind = category.kind,
                    draftColor = category.color ?: "#64B5F6",
                )
            }
        }

        fun dismissEditor() {
            mutableState.update { it.copy(isEditorOpen = false, editingCategory = null) }
        }

        fun updateName(name: String) {
            mutableState.update { it.copy(draftName = name) }
        }

        fun updateKind(kind: CategoryKind) {
            mutableState.update { it.copy(draftKind = kind) }
        }

        fun updateColor(hex: String) {
            mutableState.update { it.copy(draftColor = hex) }
        }

        fun saveCategory() {
            val snapshot = mutableState.value
            val trimmed = snapshot.draftName.trim()
            if (trimmed.isEmpty()) return
            viewModelScope.launch(Dispatchers.IO) {
                val existing = snapshot.editingCategory
                val id = existing?.id ?: CategoryId(slugify(trimmed))
                val updated =
                    Category(
                        id = id,
                        name = trimmed,
                        kind = existing?.kind ?: snapshot.draftKind,
                        icon = existing?.icon,
                        color = snapshot.draftColor,
                        builtin = existing?.builtin ?: false,
                        archived = existing?.archived ?: false,
                    )
                categoryRepository.upsertCategory(updated)
                mutableState.update { it.copy(isEditorOpen = false, editingCategory = null) }
            }
        }

        fun setArchived(
            category: Category,
            archived: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                categoryRepository.setArchived(category.id, archived)
            }
        }

        private fun slugify(name: String): String {
            val base =
                name
                    .lowercase(Locale.ROOT)
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')
                    .ifEmpty { "custom" }
            val existingIds = mutableState.value.categories.mapTo(mutableSetOf()) { it.id.value }
            if (base !in existingIds) return base
            var suffix = 2
            while ("${base}_$suffix" in existingIds) suffix++
            return "${base}_$suffix"
        }
    }
