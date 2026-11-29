package com.kieling.groceries

class WasmJsPlatform : Platform {
    override val name: String = "WasmJS"
}

actual fun getPlatform(): Platform = WasmJsPlatform()

actual fun getCurrentTimestamp(): Long = 0L
