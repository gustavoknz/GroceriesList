package com.kieling.groceries

import kotlin.time.Clock

class WasmJsPlatform : Platform {
    override val name: String = "WasmJS"
}

actual fun getPlatform(): Platform = WasmJsPlatform()

actual fun getCurrentTimestamp(): Long = Clock.System.now().toEpochMilliseconds()
