package com.kieling.groceries.presentation.grocery

import com.kieling.groceries.presentation.model.GroceryGroupUi
import com.kieling.groceries.presentation.model.GroceryItemUi
import kotlinx.collections.immutable.persistentListOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GroceryDragDropStateTest {
    private val sampleGroups =
        listOf(
            GroceryGroupUi(
                name = "Produce",
                items =
                    persistentListOf(
                        GroceryItemUi(1, "Apples", false, "Produce"),
                        GroceryItemUi(2, "Bananas", false, "Produce"),
                    ),
            ),
            GroceryGroupUi(
                name = "Dairy",
                items =
                    persistentListOf(
                        GroceryItemUi(3, "Milk", false, "Dairy"),
                    ),
            ),
            GroceryGroupUi(
                name = "Bakery",
                items = persistentListOf(),
            ),
        )

    @Test
    fun testReorderGroupList() {
        val reordered = reorderGroupList(sampleGroups, fromIndex = 0, toIndex = 2)
        assertEquals(listOf("Dairy", "Bakery", "Produce"), reordered.map { it.name })

        // Out-of-bounds or same index is a no-op
        assertEquals(sampleGroups, reorderGroupList(sampleGroups, fromIndex = 1, toIndex = 1))
        assertEquals(sampleGroups, reorderGroupList(sampleGroups, fromIndex = -1, toIndex = 1))
    }

    @Test
    fun testFindItemPosition() {
        assertEquals(0 to 1, findItemPosition(sampleGroups, 2))
        assertEquals(1 to 0, findItemPosition(sampleGroups, 3))
        assertNull(findItemPosition(sampleGroups, 999))
    }

    @Test
    fun testMoveItemWithinSameGroup() {
        val updated = moveItemInGroups(sampleGroups, itemId = 1, targetGroupIndex = 0, targetItemIndex = 1)
        assertEquals(listOf("Bananas", "Apples"), updated[0].items.map { it.name })
    }

    @Test
    fun testMoveItemToAnotherGroupAndEmptyGroup() {
        val movedToDairy = moveItemInGroups(sampleGroups, itemId = 1, targetGroupIndex = 1, targetItemIndex = 0)
        assertEquals(listOf("Bananas"), movedToDairy[0].items.map { it.name })
        assertEquals(listOf("Apples", "Milk"), movedToDairy[1].items.map { it.name })
        assertEquals("Dairy", movedToDairy[1].items[0].group)

        val movedToEmpty = moveItemInGroups(movedToDairy, itemId = 3, targetGroupIndex = 2, targetItemIndex = 0)
        assertEquals(listOf("Apples"), movedToEmpty[1].items.map { it.name })
        assertEquals(listOf("Milk"), movedToEmpty[2].items.map { it.name })
        assertEquals("Bakery", movedToEmpty[2].items[0].group)
    }
}
