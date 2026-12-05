package com.kieling.groceries

import kotlinx.browser.window

actual fun getApiBaseUrl(): String =
    try {
        window.location.origin.takeIf { (it.isNotBlank()) && (it != "null") }
            ?: DEFAULT_API_BASE_URL
    } catch (_: Throwable) {
        DEFAULT_API_BASE_URL
    }
