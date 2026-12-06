package com.kieling.groceries

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SharedLogicDesktopTest {
    @Test
    fun testJvmPlatformInfo() {
        val platform = getPlatform()
        assertNotNull(platform.name)
        assertTrue(platform.name.startsWith("Java"), "Platform name should start with 'Java'")
    }

    @Test
    fun testJvmTimestampAndDateFormatting() {
        val timestamp = getCurrentTimestamp()
        assertTrue(timestamp > 0L, "Timestamp should be positive")

        val formattedDate = formatDate(timestamp)
        assertTrue(formattedDate.contains("/"), "Formatted date should contain '/' separators")
    }

    @Test
    fun testJvmApiBaseUrl() {
        val url = getApiBaseUrl()
        assertNotNull(url)
        assertTrue(url.startsWith("http"), "API Base URL should be a valid HTTP/HTTPS URL")
    }

    @Test
    fun testDateFormatterEdgeCases() {
        val dateStr = formatDate(1700000000000L)
        assertTrue(dateStr.contains("/"), "Formatted date string should be formatted as D/M/YY")
    }
}
