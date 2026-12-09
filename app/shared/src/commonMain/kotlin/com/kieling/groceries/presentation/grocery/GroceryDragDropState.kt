package com.kieling.groceries.presentation.grocery

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.kieling.groceries.presentation.model.GroceryGroupUi
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.abs

internal fun groupHeaderKey(groupName: String): String = "group_header_$groupName"

internal fun addItemKey(groupName: String): String = "add_item_to_$groupName"

internal fun reorderGroupList(
    groups: List<GroceryGroupUi>,
    fromIndex: Int,
    toIndex: Int,
): List<GroceryGroupUi> {
    if (fromIndex == toIndex || fromIndex !in groups.indices || toIndex !in groups.indices) {
        return groups
    }
    val mutable = groups.toMutableList()
    val moved = mutable.removeAt(fromIndex)
    mutable.add(toIndex, moved)
    return mutable
}

internal fun findItemPosition(
    groups: List<GroceryGroupUi>,
    itemId: Int,
): Pair<Int, Int>? {
    groups.forEachIndexed { groupIndex, group ->
        val itemIndex = group.items.indexOfFirst { it.id == itemId }
        if (itemIndex != -1) {
            return groupIndex to itemIndex
        }
    }
    return null
}

internal fun moveItemInGroups(
    groups: List<GroceryGroupUi>,
    itemId: Int,
    targetGroupIndex: Int,
    targetItemIndex: Int,
): List<GroceryGroupUi> {
    if (targetGroupIndex !in groups.indices) return groups
    val sourcePos = findItemPosition(groups, itemId) ?: return groups
    val (sourceGroupIndex, sourceItemIndex) = sourcePos
    if (sourceGroupIndex == targetGroupIndex && sourceItemIndex == targetItemIndex) {
        return groups
    }

    val movingItem = groups[sourceGroupIndex].items[sourceItemIndex]
    val targetGroupName = groups[targetGroupIndex].name

    return groups.mapIndexed { gIndex, group ->
        when {
            sourceGroupIndex == targetGroupIndex && gIndex == sourceGroupIndex -> {
                val mutable = group.items.toMutableList()
                val removed = mutable.removeAt(sourceItemIndex)
                val clamped = targetItemIndex.coerceIn(0, mutable.size)
                mutable.add(clamped, removed)
                group.copy(items = mutable.toImmutableList())
            }
            gIndex == sourceGroupIndex -> {
                val mutable = group.items.toMutableList()
                mutable.removeAt(sourceItemIndex)
                group.copy(items = mutable.toImmutableList())
            }
            gIndex == targetGroupIndex -> {
                val mutable = group.items.toMutableList()
                val clamped = targetItemIndex.coerceIn(0, mutable.size)
                mutable.add(clamped, movingItem.copy(group = targetGroupName))
                group.copy(items = mutable.toImmutableList())
            }
            else -> group
        }
    }
}

sealed interface DragResult {
    data class GroupReorder(
        val groupNames: List<String>,
    ) : DragResult

    data class ItemMove(
        val itemId: Int,
        val targetGroup: String,
        val targetIndexInGroup: Int,
    ) : DragResult
}

@Stable
class GroceryDragDropState(
    val lazyListState: LazyListState,
) {
    var workingGroups by mutableStateOf<List<GroceryGroupUi>>(emptyList())
        private set

    var draggingItemId by mutableStateOf<Int?>(null)
        private set

    var draggingGroupName by mutableStateOf<String?>(null)
        private set

    var groupDragTopSpacerPx by mutableFloatStateOf(0f)
        private set

    var pendingGroupScrollIndex by mutableIntStateOf(0)
        private set

    var pendingGroupScrollOffset by mutableIntStateOf(0)
        private set

    val isDragging: Boolean
        get() = draggingItemId != null || draggingGroupName != null

    val isDraggingGroup: Boolean
        get() = draggingGroupName != null

    private var anchorViewportY by mutableFloatStateOf(0f)
    private var totalDragDeltaY by mutableFloatStateOf(0f)
    private var draggedItemSizePx by mutableIntStateOf(0)
    private var awaitingLayout by mutableStateOf(false)
    private var hasMoved by mutableStateOf(false)

    val desiredViewportY: Float
        get() = anchorViewportY + totalDragDeltaY

    fun clearPendingGroupScroll() {
        pendingGroupScrollIndex = 0
        pendingGroupScrollOffset = 0
    }

    fun translationYForItem(itemId: Int): Float {
        if (draggingItemId != itemId) return 0f
        val info = lazyListState.layoutInfo.visibleItemsInfo.find { it.key == itemId } ?: return 0f
        return desiredViewportY - info.offset
    }

    fun translationYForGroup(groupName: String): Float {
        if (draggingGroupName != groupName) return 0f
        val key = groupHeaderKey(groupName)
        val info = lazyListState.layoutInfo.visibleItemsInfo.find { it.key == key } ?: return 0f
        return desiredViewportY - info.offset
    }

    fun startItemDrag(
        itemId: Int,
        currentGroups: List<GroceryGroupUi>,
    ): Boolean {
        val info = lazyListState.layoutInfo.visibleItemsInfo.find { it.key == itemId } ?: return false
        workingGroups = currentGroups
        draggingGroupName = null
        draggingItemId = itemId
        groupDragTopSpacerPx = 0f
        clearPendingGroupScroll()
        anchorViewportY = info.offset.toFloat()
        totalDragDeltaY = 0f
        draggedItemSizePx = info.size
        awaitingLayout = false
        hasMoved = false
        return true
    }

    fun startGroupDrag(
        groupName: String,
        currentGroups: List<GroceryGroupUi>,
    ): Boolean {
        val gIdx = currentGroups.indexOfFirst { it.name == groupName }
        if (gIdx == -1) return false
        val key = groupHeaderKey(groupName)
        val info = lazyListState.layoutInfo.visibleItemsInfo.find { it.key == key } ?: return false

        workingGroups = currentGroups
        draggingItemId = null
        draggingGroupName = groupName
        anchorViewportY = info.offset.toFloat()
        totalDragDeltaY = 0f
        draggedItemSizePx = info.size
        awaitingLayout = false
        hasMoved = false

        val headerHeight = info.size.coerceAtLeast(1)
        val rawSpacer = info.offset - gIdx * headerHeight
        if (rawSpacer >= 0) {
            groupDragTopSpacerPx = rawSpacer.toFloat()
            clearPendingGroupScroll()
        } else {
            groupDragTopSpacerPx = 0f
            val targetScroll = -rawSpacer
            pendingGroupScrollIndex = 1 + (targetScroll / headerHeight)
            pendingGroupScrollOffset = targetScroll % headerHeight
        }
        return true
    }

    fun onDrag(deltaY: Float) {
        if (!isDragging) return
        totalDragDeltaY += deltaY
        if (abs(totalDragDeltaY) > 1f) {
            hasMoved = true
        }
        if (!awaitingLayout) {
            checkForSwaps()
        }
    }

    fun onLayoutUpdated() {
        if (!isDragging) return
        val activeKey: Any? =
            draggingItemId ?: draggingGroupName?.let { groupHeaderKey(it) }
        if (activeKey != null) {
            lazyListState.layoutInfo.visibleItemsInfo
                .find { it.key == activeKey }
                ?.let { draggedItemSizePx = it.size }
        }
        awaitingLayout = false
        checkForSwaps()
    }

    fun calculateAutoScrollDelta(
        edgeThresholdPx: Float,
        maxSpeedPx: Float = 18f,
    ): Float {
        if (!isDragging || !hasMoved) return 0f
        val layoutInfo = lazyListState.layoutInfo
        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
        val viewportHeight = viewportEnd - viewportStart
        if (viewportHeight <= 0f) return 0f

        val effectiveThreshold = minOf(edgeThresholdPx, viewportHeight * 0.22f)
        if (effectiveThreshold <= 0f) return 0f

        val draggedTop = desiredViewportY
        val draggedBottom = draggedTop + draggedItemSizePx

        return when {
            draggedTop < viewportStart + effectiveThreshold && lazyListState.canScrollBackward -> {
                val ratio = ((viewportStart + effectiveThreshold - draggedTop) / effectiveThreshold).coerceIn(0f, 1f)
                -(maxSpeedPx * ratio).coerceAtLeast(2f)
            }
            draggedBottom > viewportEnd - effectiveThreshold && lazyListState.canScrollForward -> {
                val ratio = ((draggedBottom - (viewportEnd - effectiveThreshold)) / effectiveThreshold).coerceIn(0f, 1f)
                (maxSpeedPx * ratio).coerceAtLeast(2f)
            }
            else -> 0f
        }
    }

    fun checkForSwaps() {
        if (awaitingLayout) return
        val itemId = draggingItemId
        if (itemId != null) {
            checkItemSwap(itemId)
            return
        }
        val groupName = draggingGroupName
        if (groupName != null) {
            checkGroupSwap(groupName)
        }
    }

    private fun checkItemSwap(itemId: Int) {
        val visibleByKey = lazyListState.layoutInfo.visibleItemsInfo.associateBy { it.key }
        val draggedInfo = visibleByKey[itemId] ?: return
        val draggedCenterY = desiredViewportY + draggedInfo.size / 2f
        val pos = findItemPosition(workingGroups, itemId) ?: return
        val (gIdx, iIdx) = pos

        // Check moving up
        if (iIdx > 0) {
            val prevItem = workingGroups[gIdx].items[iIdx - 1]
            val prevInfo = visibleByKey[prevItem.id]
            if (prevInfo != null && draggedCenterY < prevInfo.offset + prevInfo.size / 2f) {
                workingGroups = moveItemInGroups(workingGroups, itemId, gIdx, iIdx - 1)
                awaitingLayout = true
                return
            }
        } else if (gIdx > 0) {
            val currentHeaderInfo = visibleByKey[groupHeaderKey(workingGroups[gIdx].name)]
            if (currentHeaderInfo != null && draggedCenterY < currentHeaderInfo.offset + currentHeaderInfo.size / 2f) {
                val prevGroupIndex = gIdx - 1
                val insertIndex = workingGroups[prevGroupIndex].items.size
                workingGroups = moveItemInGroups(workingGroups, itemId, prevGroupIndex, insertIndex)
                awaitingLayout = true
                return
            }
        }

        // Check moving down
        if (iIdx < workingGroups[gIdx].items.lastIndex) {
            val nextItem = workingGroups[gIdx].items[iIdx + 1]
            val nextInfo = visibleByKey[nextItem.id]
            if (nextInfo != null && draggedCenterY > nextInfo.offset + nextInfo.size / 2f) {
                workingGroups = moveItemInGroups(workingGroups, itemId, gIdx, iIdx + 1)
                awaitingLayout = true
                return
            }
        } else if (gIdx < workingGroups.lastIndex) {
            val nextHeaderInfo = visibleByKey[groupHeaderKey(workingGroups[gIdx + 1].name)]
            if (nextHeaderInfo != null && draggedCenterY > nextHeaderInfo.offset + nextHeaderInfo.size / 2f) {
                workingGroups = moveItemInGroups(workingGroups, itemId, gIdx + 1, 0)
                awaitingLayout = true
                return
            }
        }
    }

    private fun checkGroupSwap(groupName: String) {
        val visibleByKey = lazyListState.layoutInfo.visibleItemsInfo.associateBy { it.key }
        val draggedInfo = visibleByKey[groupHeaderKey(groupName)] ?: return
        val draggedCenterY = desiredViewportY + draggedInfo.size / 2f
        val gIdx = workingGroups.indexOfFirst { it.name == groupName }
        if (gIdx == -1) return

        // Check moving up
        if (gIdx > 0) {
            val prevGroup = workingGroups[gIdx - 1]
            val prevInfo = visibleByKey[groupHeaderKey(prevGroup.name)]
            if (prevInfo != null && draggedCenterY < prevInfo.offset + prevInfo.size / 2f) {
                workingGroups = reorderGroupList(workingGroups, gIdx, gIdx - 1)
                awaitingLayout = true
                return
            }
        }

        // Check moving down
        if (gIdx < workingGroups.lastIndex) {
            val nextGroup = workingGroups[gIdx + 1]
            val nextInfo = visibleByKey[groupHeaderKey(nextGroup.name)]
            if (nextInfo != null && draggedCenterY > nextInfo.offset + nextInfo.size / 2f) {
                workingGroups = reorderGroupList(workingGroups, gIdx, gIdx + 1)
                awaitingLayout = true
                return
            }
        }
    }

    fun finishDrag(): DragResult? {
        val result =
            when {
                draggingGroupName != null -> {
                    DragResult.GroupReorder(workingGroups.map { it.name })
                }
                draggingItemId != null -> {
                    val itemId = draggingItemId!!
                    val pos = findItemPosition(workingGroups, itemId)
                    if (pos != null) {
                        val (gIdx, iIdx) = pos
                        DragResult.ItemMove(
                            itemId = itemId,
                            targetGroup = workingGroups[gIdx].name,
                            targetIndexInGroup = iIdx,
                        )
                    } else {
                        null
                    }
                }
                else -> null
            }
        resetState()
        return result
    }

    fun cancelDrag() {
        resetState()
    }

    private fun resetState() {
        draggingItemId = null
        draggingGroupName = null
        workingGroups = emptyList()
        groupDragTopSpacerPx = 0f
        clearPendingGroupScroll()
        anchorViewportY = 0f
        totalDragDeltaY = 0f
        draggedItemSizePx = 0
        awaitingLayout = false
        hasMoved = false
    }
}

@Composable
fun rememberGroceryDragDropState(lazyListState: LazyListState): GroceryDragDropState = remember(lazyListState) { GroceryDragDropState(lazyListState) }
