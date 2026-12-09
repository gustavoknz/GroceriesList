package com.kieling.groceries.presentation.grocery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kieling.groceries.domain.model.AuthUser
import com.kieling.groceries.domain.model.GroceryItem
import com.kieling.groceries.domain.repository.GroceryRepository
import com.kieling.groceries.domain.usecase.AddGroceryItemUseCase
import com.kieling.groceries.domain.usecase.DeleteGroceryItemUseCase
import com.kieling.groceries.domain.usecase.GetGroceryItemsUseCase
import com.kieling.groceries.domain.usecase.ObserveCurrentUserUseCase
import com.kieling.groceries.domain.usecase.RenameGroupUseCase
import com.kieling.groceries.domain.usecase.ToggleGroceryItemUseCase
import com.kieling.groceries.presentation.model.GroceryGroupUi
import com.kieling.groceries.presentation.model.toUi
import com.kieling.groceries.stripAccents
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

sealed class DeletedEntity {
    data class Item(
        val item: GroceryItem,
    ) : DeletedEntity()

    data class Group(
        val groupName: String,
        val items: List<GroceryItem>,
    ) : DeletedEntity()

    val displayName: String
        get() =
            when (this) {
                is Item -> item.name
                is Group -> groupName
            }
}

class GroceryListViewModel(
    observeCurrentUserUseCase: ObserveCurrentUserUseCase,
    getGroceryItemsUseCase: GetGroceryItemsUseCase,
    private val addGroceryItemUseCase: AddGroceryItemUseCase,
    private val toggleGroceryItemUseCase: ToggleGroceryItemUseCase,
    private val deleteGroceryItemUseCase: DeleteGroceryItemUseCase,
    private val renameGroupUseCase: RenameGroupUseCase,
    private val groceryRepository: GroceryRepository,
    sharingStarted: SharingStarted = SharingStarted.WhileSubscribed(5000),
) : ViewModel() {
    private val deletedEntityFlow = MutableStateFlow<DeletedEntity?>(null)
    private var deleteUndoJob: Job? = null

    private val baseUiState: StateFlow<GroceryListUiState> =
        combine(
            observeCurrentUserUseCase(),
            getGroceryItemsUseCase(),
            groceryRepository.categoryOrder,
        ) { user: AuthUser?, items: List<GroceryItem>, categoryOrder: List<String> ->
            val uiItems = items.map { it.toUi() }
            val groupedItems = items.groupBy { it.group.ifBlank { "General" } }
            val allGroupNames = (categoryOrder + groupedItems.keys).distinct()
            val groups =
                allGroupNames
                    .map { groupName ->
                        val groupItems = groupedItems[groupName] ?: emptyList()
                        GroceryGroupUi(
                            name = groupName,
                            items = groupItems.map { it.toUi() }.toImmutableList(),
                        )
                    }.filter { it.items.isNotEmpty() || categoryOrder.contains(it.name) }
                    .toImmutableList()

            GroceryListUiState(
                currentUser = user?.toUi(),
                items = uiItems.toImmutableList(),
                groups = groups,
            )
        }.stateIn(
            scope = viewModelScope,
            started = sharingStarted,
            initialValue = GroceryListUiState(),
        )

    private val searchQueryFlow = MutableStateFlow("")

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    val uiState: StateFlow<GroceryListUiState> =
        combine(baseUiState, searchQueryFlow, deletedEntityFlow) { base, query, deleted ->
            val normalizedQuery = query.trim().stripAccents().lowercase()
            val filteredGroups =
                if (normalizedQuery.isBlank()) {
                    base.groups
                } else {
                    base.groups
                        .mapNotNull { group ->
                            val groupMatches =
                                group.name
                                    .stripAccents()
                                    .lowercase()
                                    .contains(normalizedQuery)
                            val matchingItems =
                                group.items.filter { item ->
                                    groupMatches ||
                                        item.name
                                            .stripAccents()
                                            .lowercase()
                                            .contains(normalizedQuery)
                                }
                            if (groupMatches || matchingItems.isNotEmpty()) {
                                group.copy(items = matchingItems.toImmutableList())
                            } else {
                                null
                            }
                        }.toImmutableList()
                }
            base.copy(
                groups = filteredGroups,
                searchQuery = query,
                lastDeletedName = deleted?.displayName,
            )
        }.stateIn(
            scope = viewModelScope,
            started = sharingStarted,
            initialValue = GroceryListUiState(),
        )

    fun toggleItem(id: Int) {
        viewModelScope.launch {
            toggleGroceryItemUseCase(id)
        }
    }

    fun deleteItem(id: Int) {
        val currentItems = groceryRepository.items.value
        val itemToDelete = currentItems.find { it.id == id }
        if (itemToDelete != null) {
            deletedEntityFlow.value = DeletedEntity.Item(itemToDelete)
            startUndoTimer()
            viewModelScope.launch {
                deleteGroceryItemUseCase(id)
            }
        }
    }

    fun deleteGroup(groupName: String) {
        val currentItems = groceryRepository.items.value
        val groupItems = currentItems.filter { it.group == groupName }
        deletedEntityFlow.value = DeletedEntity.Group(groupName, groupItems)
        startUndoTimer()
        viewModelScope.launch {
            groupItems.forEach { item ->
                deleteGroceryItemUseCase(item.id)
            }
        }
    }

    private fun startUndoTimer() {
        deleteUndoJob?.cancel()
        deleteUndoJob =
            viewModelScope.launch {
                delay(3000.milliseconds)
                deletedEntityFlow.value = null
            }
    }

    private fun getCurrentUserDisplayName(): String {
        val user = uiState.value.currentUser
        return user?.displayName?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore("@")?.replaceFirstChar { it.uppercase() }
            ?: "Usuário"
    }

    fun undoDelete() {
        val entity = deletedEntityFlow.value
        if (entity != null) {
            deletedEntityFlow.value = null
            deleteUndoJob?.cancel()
            viewModelScope.launch {
                val author = getCurrentUserDisplayName()
                when (entity) {
                    is DeletedEntity.Item -> {
                        addGroceryItemUseCase(
                            entity.item.name,
                            entity.item.group,
                            entity.item.addedBy.takeIf { it.isNotBlank() } ?: author,
                        )
                    }
                    is DeletedEntity.Group -> {
                        entity.items.forEach { item ->
                            addGroceryItemUseCase(
                                item.name,
                                item.group,
                                item.addedBy.takeIf { it.isNotBlank() } ?: author,
                            )
                        }
                    }
                }
            }
        }
    }

    fun renameGroup(
        oldName: String,
        newName: String,
    ) {
        val trimmed = newName.trim()
        if (trimmed.isNotBlank() && (trimmed != oldName)) {
            viewModelScope.launch {
                renameGroupUseCase(oldName, trimmed)
            }
        }
    }

    fun renameItem(
        id: Int,
        newName: String,
    ) {
        val trimmed = newName.trim()
        if (trimmed.isNotBlank()) {
            viewModelScope.launch {
                groceryRepository.renameItem(id, trimmed)
            }
        }
    }

    fun addItemToGroup(
        groupName: String,
        itemName: String,
    ) {
        val trimmed = itemName.trim()
        val targetGroup = groupName.trim().ifBlank { "General" }
        if (trimmed.isNotBlank()) {
            viewModelScope.launch {
                val author = getCurrentUserDisplayName()
                addGroceryItemUseCase(trimmed, targetGroup, author)
            }
        }
    }

    fun addCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotBlank()) {
            viewModelScope.launch {
                groceryRepository.addCategory(trimmed)
            }
        }
    }

    fun reorderCategories(newOrder: List<String>) {
        if (newOrder.isEmpty() || newOrder == groceryRepository.categoryOrder.value) return
        viewModelScope.launch {
            groceryRepository.reorderCategories(newOrder)
        }
    }

    fun moveItem(
        itemId: Int,
        targetGroup: String,
        targetIndexInGroup: Int,
    ) {
        val currentItems = groceryRepository.items.value
        val movingItem = currentItems.find { it.id == itemId } ?: return
        val normalizedTargetGroup = targetGroup.trim().ifBlank { "General" }

        val grouped =
            currentItems
                .groupBy { it.group.ifBlank { "General" } }
                .mapValues { it.value.toMutableList() }
                .toMutableMap()

        val sourceGroup = movingItem.group.ifBlank { "General" }
        val sourceList = grouped[sourceGroup]
        val oldIndex = sourceList?.indexOfFirst { it.id == itemId } ?: -1
        if (sourceGroup == normalizedTargetGroup && oldIndex == targetIndexInGroup) {
            return
        }

        sourceList?.removeAll { it.id == itemId }
        val targetList = grouped.getOrPut(normalizedTargetGroup) { mutableListOf() }
        val clampedIndex = targetIndexInGroup.coerceIn(0, targetList.size)
        targetList.add(clampedIndex, movingItem.copy(group = normalizedTargetGroup))

        val orderedGroupNames =
            (groceryRepository.categoryOrder.value + grouped.keys + normalizedTargetGroup).distinct()
        val reorderedItems = orderedGroupNames.flatMap { groupName -> grouped[groupName].orEmpty() }

        viewModelScope.launch {
            groceryRepository.reorderItems(reorderedItems)
        }
    }
}
