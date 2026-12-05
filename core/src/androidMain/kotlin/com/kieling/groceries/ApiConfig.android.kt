package com.kieling.groceries

actual fun getApiBaseUrl(): String =
    try {
        System.getenv("API_BASE_URL")?.takeIf { it.isNotBlank() }
            ?: System.getProperty("api.base.url")?.takeIf { it.isNotBlank() }
            ?: DEFAULT_API_BASE_URL
    } catch (_: Throwable) {
        DEFAULT_API_BASE_URL
    }
