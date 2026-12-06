package com.kieling.groceries

import com.kieling.groceries.data.AuthManager
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedLogicWebTest {
    @Test
    fun testWebPlatformProperties() {
        val platform = getPlatform()
        assertNotNull(platform.name)
        assertTrue(platform.name.isNotBlank())
    }

    @Test
    fun testWebTimestampAndDateFormatting() {
        val timestamp = getCurrentTimestamp()
        assertTrue(timestamp > 0L)

        val formattedDate = formatDate(timestamp)
        assertTrue(formattedDate.contains("/"))
    }

    @Test
    fun testWebAuthManagerFlow() =
        runTest {
            val authManager = AuthManager()
            val result = authManager.signInWithEmail("webuser@example.com", "password123")
            assertTrue(result.isSuccess)

            val user = result.getOrNull()
            assertNotNull(user)
            assertEquals("webuser@example.com", user.email)
            assertEquals("webuser", user.displayName)

            authManager.signOut()
            assertNull(authManager.currentUser.value)
        }
}
