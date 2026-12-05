package com.kieling.groceries

import android.util.Log

actual object Logger {
    actual fun d(
        tag: String,
        message: String,
    ) {
        try {
            Log.d(tag, message)
        } catch (e: Exception) {
            println("[$tag] DEBUG: $message (Fallback: ${e.message})")
        }
    }

    actual fun i(
        tag: String,
        message: String,
    ) {
        try {
            Log.i(tag, message)
        } catch (e: Exception) {
            println("[$tag] INFO: $message (Fallback: ${e.message})")
        }
    }

    actual fun w(
        tag: String,
        message: String,
    ) {
        try {
            Log.w(tag, message)
        } catch (e: Exception) {
            println("[$tag] WARN: $message (Fallback: ${e.message})")
        }
    }

    actual fun e(
        tag: String,
        message: String,
        throwable: Throwable?,
    ) {
        try {
            Log.e(tag, message, throwable)
        } catch (e: Exception) {
            println("[$tag] ERROR: $message: $throwable (Fallback: ${e.message})")
        }
    }
}
