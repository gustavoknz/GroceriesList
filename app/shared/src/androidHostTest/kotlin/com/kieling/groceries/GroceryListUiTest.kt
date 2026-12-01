package com.kieling.groceries

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.kieling.groceries.presentation.grocery.EmptyGroceryState
import com.kieling.groceries.presentation.grocery.UndoBanner
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
}
