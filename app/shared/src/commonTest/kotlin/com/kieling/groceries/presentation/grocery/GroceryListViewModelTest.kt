package com.kieling.groceries.presentation.grocery

import com.kieling.groceries.data.AuthManager
import com.kieling.groceries.data.repository.AuthRepositoryImpl
import com.kieling.groceries.domain.FakeGroceryRepository
import com.kieling.groceries.domain.usecase.AddGroceryItemUseCase
import com.kieling.groceries.domain.usecase.DeleteGroceryItemUseCase
import com.kieling.groceries.domain.usecase.GetGroceryItemsUseCase
import com.kieling.groceries.domain.usecase.ObserveCurrentUserUseCase
import com.kieling.groceries.domain.usecase.RenameGroupUseCase
import com.kieling.groceries.domain.usecase.ToggleGroceryItemUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class GroceryListViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val groceryRepo = FakeGroceryRepository()
    private val authRepo = AuthRepositoryImpl(AuthManager())
    private lateinit var viewModel: GroceryListViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        viewModel =
            GroceryListViewModel(
                observeCurrentUserUseCase = ObserveCurrentUserUseCase(authRepo),
                getGroceryItemsUseCase = GetGroceryItemsUseCase(groceryRepo),
                addGroceryItemUseCase = AddGroceryItemUseCase(groceryRepo),
                toggleGroceryItemUseCase = ToggleGroceryItemUseCase(groceryRepo),
                deleteGroceryItemUseCase = DeleteGroceryItemUseCase(groceryRepo),
                renameGroupUseCase = RenameGroupUseCase(groceryRepo),
                groceryRepository = groceryRepo,
                sharingStarted = SharingStarted.Eagerly,
            )
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialItemsLoaded() =
        runTest {
            val items = viewModel.uiState.value.items
            assertTrue(items.isNotEmpty())
            val groups = viewModel.uiState.value.groups
            assertTrue(groups.isNotEmpty())
        }

    @Test
    fun testAddGroceryItem() =
        runTest {
            viewModel.addItemToGroup("Produce", "Bananas")
            advanceUntilIdle()

            val items = viewModel.uiState.value.items
            assertTrue(items.any { it.name == "Bananas" && it.group == "Produce" })

            val groups = viewModel.uiState.value.groups
            assertTrue(groups.any { it.name == "Produce" })
        }

    @Test
    fun testAddGroceryItemCaseInsensitiveAndTrimmed() =
        runTest {
            viewModel.addItemToGroup("Beverages", "  coffee  ")
            advanceUntilIdle()

            // Add duplicate with different casing and spaces: " COFFEE "
            viewModel.addItemToGroup("Beverages", " COFFEE ")
            advanceUntilIdle()

            val items = viewModel.uiState.value.items
            val coffeeItems = items.filter { it.name.trim().lowercase() == "coffee" }
            assertEquals(1, coffeeItems.size, "Should not create duplicate item for case-insensitive/trimmed match")
            assertEquals("COFFEE", coffeeItems.first().name)
        }

    @Test
    fun testRenameGroup() =
        runTest {
            viewModel.addItemToGroup("Veg", "Carrots")
            advanceUntilIdle()

            viewModel.renameGroup("Veg", "Vegetables")
            advanceUntilIdle()

            val groups = viewModel.uiState.value.groups
            assertTrue(groups.any { it.name == "Vegetables" })
            assertFalse(groups.any { it.name == "Veg" })

            val items = viewModel.uiState.value.items
            assertTrue(items.any { it.name == "Carrots" && it.group == "Vegetables" })
        }

    @Test
    fun testToggleGroceryItem() =
        runTest {
            val initialItem =
                viewModel.uiState.value.items
                    .first()
            val initialChecked = initialItem.isChecked

            viewModel.toggleItem(initialItem.id)
            advanceUntilIdle()

            val updatedItem =
                viewModel.uiState.value.items
                    .first { it.id == initialItem.id }
            assertEquals(!initialChecked, updatedItem.isChecked)
        }

    @Test
    fun testDeleteGroceryItem() =
        runTest {
            val targetItem =
                viewModel.uiState.value.items
                    .first()
            viewModel.deleteItem(targetItem.id)
            advanceUntilIdle()

            val items = viewModel.uiState.value.items
            assertFalse(items.any { it.id == targetItem.id })
        }

    @Test
    fun testCategoryReorderingAndCreation() =
        runTest {
            viewModel.addCategory("Snacks")
            advanceUntilIdle()

            val groupsBefore = viewModel.uiState.value.groups
            assertTrue(groupsBefore.any { it.name == "Snacks" })

            viewModel.reorderCategories(listOf("Snacks", "Fruits", "Dairy", "Bakery", "Beverages", "General"))
            advanceUntilIdle()

            val groupsAfter = viewModel.uiState.value.groups
            assertEquals("Snacks", groupsAfter.first().name)
        }

    @Test
    fun testDeleteAndUndoGroceryItem() =
        runTest {
            val targetItem =
                viewModel.uiState.value.items
                    .first()
            val itemName = targetItem.name
            val itemGroup = targetItem.group

            viewModel.deleteItem(targetItem.id)

            assertEquals(itemName, viewModel.uiState.value.lastDeletedName)

            viewModel.undoDelete()
            advanceUntilIdle()

            val items = viewModel.uiState.value.items
            assertTrue(items.any { it.name == itemName && it.group == itemGroup })
        }

    @Test
    fun testSearchQueryFiltering() =
        runTest {
            viewModel.addItemToGroup("Produce", "UniqueApple")
            viewModel.addItemToGroup("Dairy", "FreshMilk")
            advanceUntilIdle()

            viewModel.updateSearchQuery("UniqueApple")
            advanceUntilIdle()

            val groups = viewModel.uiState.value.groups
            assertEquals(1, groups.size)
            assertEquals(
                "UniqueApple",
                groups
                    .first()
                    .items
                    .first()
                    .name,
            )

            viewModel.updateSearchQuery("")
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.groups.size > 1)
        }

    @Test
    fun testSearchQueryAccentInsensitive() =
        runTest {
            viewModel.addItemToGroup("Açougue", "Pão")
            viewModel.addItemToGroup("Açougue", "Maçã")
            advanceUntilIdle()

            // Search unaccented "maca" matches "Maçã"
            viewModel.updateSearchQuery("maca")
            advanceUntilIdle()
            val groups1 = viewModel.uiState.value.groups
            assertEquals(1, groups1.size)
            assertEquals(
                "Maçã",
                groups1
                    .first()
                    .items
                    .first()
                    .name,
            )

            // Search unaccented "acougue" matches "Açougue" group
            viewModel.updateSearchQuery("acougue")
            advanceUntilIdle()
            val groups2 = viewModel.uiState.value.groups
            assertEquals(1, groups2.size)
            assertEquals("Açougue", groups2.first().name)
        }

    @Test
    fun testSearchQueryNoMatches() =
        runTest {
            viewModel.updateSearchQuery("NonExistentItem12345")
            advanceUntilIdle()

            val groups = viewModel.uiState.value.groups
            assertTrue(groups.isEmpty())
        }

    @Test
    fun testDeleteAndUndoGroup() =
        runTest {
            viewModel.addItemToGroup("Bakery", "Croissant")
            viewModel.addItemToGroup("Bakery", "Baguette")
            advanceUntilIdle()

            viewModel.deleteGroup("Bakery")

            assertEquals("Bakery", viewModel.uiState.value.lastDeletedName)

            viewModel.undoDelete()
            advanceUntilIdle()

            assertTrue(
                viewModel.uiState.value.items
                    .any { it.name == "Croissant" && it.group == "Bakery" },
            )
            assertTrue(
                viewModel.uiState.value.items
                    .any { it.name == "Baguette" && it.group == "Bakery" },
            )
        }

    @Test
    fun testRenameItem() =
        runTest {
            val item =
                viewModel.uiState.value.items
                    .first()
            viewModel.renameItem(item.id, "Renamed Product")
            advanceUntilIdle()

            val updated =
                viewModel.uiState.value.items
                    .first { it.id == item.id }
            assertEquals("Renamed Product", updated.name)
        }

    @Test
    fun testRenameItemBlankNoOp() =
        runTest {
            val item =
                viewModel.uiState.value.items
                    .first()
            val originalName = item.name
            viewModel.renameItem(item.id, "   ")
            advanceUntilIdle()

            val updated =
                viewModel.uiState.value.items
                    .first { it.id == item.id }
            assertEquals(originalName, updated.name)
        }

    @Test
    fun testRenameGroupBlankOrSameNoOp() =
        runTest {
            viewModel.addItemToGroup("Dairy", "Butter")
            advanceUntilIdle()

            viewModel.renameGroup("Dairy", "   ")
            advanceUntilIdle()
            assertTrue(
                viewModel.uiState.value.groups
                    .any { it.name == "Dairy" },
            )

            viewModel.renameGroup("Dairy", "Dairy")
            advanceUntilIdle()
            assertTrue(
                viewModel.uiState.value.groups
                    .any { it.name == "Dairy" },
            )
        }

    @Test
    fun testAddItemToGroupBlankNameNoOp() =
        runTest {
            val countBefore = viewModel.uiState.value.items.size
            viewModel.addItemToGroup("Fruits", "   ")
            advanceUntilIdle()

            assertEquals(countBefore, viewModel.uiState.value.items.size)
        }

    @Test
    fun testAddItemToGroupBlankGroupFallbackToGeneral() =
        runTest {
            viewModel.addItemToGroup("   ", "Oranges")
            advanceUntilIdle()

            val oranges =
                viewModel.uiState.value.items
                    .find { it.name == "Oranges" }
            assertEquals("General", oranges?.group)
        }

    @Test
    fun testAddCategoryBlankNoOp() =
        runTest {
            val countBefore = viewModel.uiState.value.groups.size
            viewModel.addCategory("   ")
            advanceUntilIdle()

            assertEquals(countBefore, viewModel.uiState.value.groups.size)
        }

    @Test
    fun testUndoTimerExpiration() =
        runTest {
            val targetItem =
                viewModel.uiState.value.items
                    .first()
            viewModel.deleteItem(targetItem.id)
            assertEquals(targetItem.name, viewModel.uiState.value.lastDeletedName)

            advanceTimeBy(3001.milliseconds)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.lastDeletedName)
        }
}
