package com.kieling.groceries

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.kieling.groceries.presentation.grocery.EmptyGroceryState
import com.kieling.groceries.presentation.grocery.GroceryListContent
import com.kieling.groceries.presentation.grocery.GroceryListUiState
import com.kieling.groceries.presentation.grocery.UndoBanner
import com.kieling.groceries.presentation.model.GroceryGroupUi
import com.kieling.groceries.presentation.model.GroceryItemUi
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GroceryListUiTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun testEmptyGroceryStateUi() {
        composeTestRule.setContent {
            MaterialTheme {
                EmptyGroceryState()
            }
        }
        composeTestRule.onNodeWithText("Sua lista está vazia").assertIsDisplayed()
        composeTestRule.onNodeWithText("Adicione um grupo ou item abaixo para começar!").assertIsDisplayed()
    }

    @Test
    fun testUndoBannerUi() {
        composeTestRule.setContent {
            MaterialTheme {
                UndoBanner(
                    deletedName = "Apples",
                    onUndo = {},
                )
            }
        }
        composeTestRule.onNodeWithText("Excluído \"Apples\"").assertIsDisplayed()
        composeTestRule.onNodeWithText("Desfazer").assertIsDisplayed()
    }

    @Test
    fun testDragHandlesVisibilityDuringSearch() {
        val groups =
            persistentListOf(
                GroceryGroupUi(
                    name = "Frutas",
                    items =
                        persistentListOf(
                            GroceryItemUi(1, "Maçã", false, "Frutas"),
                            GroceryItemUi(2, "Banana", false, "Frutas"),
                        ),
                ),
                GroceryGroupUi(
                    name = "Padaria",
                    items =
                        persistentListOf(
                            GroceryItemUi(3, "Pão", false, "Padaria"),
                        ),
                ),
            )

        composeTestRule.setContent {
            MaterialTheme {
                GroceryListContent(
                    uiState =
                        GroceryListUiState(
                            groups = groups,
                            searchQuery = "",
                        ),
                )
            }
        }
        // 2 group headers + 3 items = 5 drag handles
        composeTestRule.onAllNodesWithContentDescription("Arrastar para reordenar").assertCountEquals(5)
    }

    @Test
    fun testDragHandlesHiddenWhenSearching() {
        val groups =
            persistentListOf(
                GroceryGroupUi(
                    name = "Frutas",
                    items =
                        persistentListOf(
                            GroceryItemUi(1, "Maçã", false, "Frutas"),
                        ),
                ),
            )

        composeTestRule.setContent {
            MaterialTheme {
                GroceryListContent(
                    uiState =
                        GroceryListUiState(
                            groups = groups,
                            searchQuery = "Maçã",
                        ),
                )
            }
        }
        composeTestRule.onAllNodesWithContentDescription("Arrastar para reordenar").assertCountEquals(0)
    }

    @Test
    fun testDragAndDropItemReordersWithinGroup() {
        var movedItem: Triple<Int, String, Int>? = null
        val items =
            persistentListOf(
                GroceryItemUi(1, "Maçã", false, "Frutas"),
                GroceryItemUi(2, "Banana", false, "Frutas"),
            )
        val groups =
            persistentListOf(
                GroceryGroupUi(name = "Frutas", items = items),
            )

        composeTestRule.setContent {
            MaterialTheme {
                GroceryListContent(
                    uiState = GroceryListUiState(items = items, groups = groups),
                    onMoveItem = { id, group, index ->
                        movedItem = Triple(id, group, index)
                    },
                )
            }
        }

        // Handle index 0 belongs to "Maçã" (only 1 group, so group header has no drag handle)
        composeTestRule.onAllNodesWithContentDescription("Arrastar para reordenar")[0].performTouchInput {
            down(center)
            moveBy(Offset(0f, 180f))
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(Triple(1, "Frutas", 1), movedItem)
    }

    @Test
    fun testDragAndDropGroupReordersGroups() {
        var reorderedGroups: List<String>? = null
        val items =
            persistentListOf(
                GroceryItemUi(1, "Maçã", false, "Frutas"),
                GroceryItemUi(2, "Pão", false, "Padaria"),
            )
        val groups =
            persistentListOf(
                GroceryGroupUi(
                    name = "Frutas",
                    items = persistentListOf(items[0]),
                ),
                GroceryGroupUi(
                    name = "Padaria",
                    items = persistentListOf(items[1]),
                ),
            )

        composeTestRule.setContent {
            MaterialTheme {
                GroceryListContent(
                    uiState = GroceryListUiState(items = items, groups = groups),
                    onReorderGroups = { reorderedGroups = it },
                )
            }
        }

        // Handles: 0 = Frutas header, 1 = Maçã item, 2 = Padaria header, 3 = Pão item
        composeTestRule.onAllNodesWithContentDescription("Arrastar para reordenar")[0].performTouchInput {
            down(center)
            moveBy(Offset(0f, 180f))
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(listOf("Padaria", "Frutas"), reorderedGroups)
    }
}
