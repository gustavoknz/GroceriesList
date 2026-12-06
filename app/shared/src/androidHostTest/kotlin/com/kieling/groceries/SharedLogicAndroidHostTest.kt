package com.kieling.groceries

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SharedLogicAndroidHostTest {
    @Test
    fun testAndroidPlatformInfo() {
        val platform = getPlatform()
        assertNotNull(platform.name)
        assertTrue(platform.name.startsWith("Android"), "Platform name should start with 'Android'")
    }

    @Test
    fun testAndroidTimestampAndDateFormatting() {
        val timestamp = getCurrentTimestamp()
        assertTrue(timestamp > 0L, "Timestamp should be positive")

        val formattedDate = formatDate(timestamp)
        assertTrue(formattedDate.contains("/"), "Formatted date should contain '/' separators")
    }

    @Test
    fun testAndroidApiBaseUrl() {
        val url = getApiBaseUrl()
        assertNotNull(url)
        assertTrue(url.startsWith("http"), "API Base URL should be a valid HTTP/HTTPS URL")
    }
}
