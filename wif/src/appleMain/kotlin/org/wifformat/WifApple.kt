package org.wifformat

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy

/** Reads WIF file contents from Swift: `WifReader(extensions: []).read(data: data)`. */
@OptIn(ExperimentalForeignApi::class)
public fun WifReader.read(data: NSData): WifDocument {
    val size = data.length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
    return read(bytes)
}

/** The written file as UTF-8 `Data` for Swift: `try result.data.write(to: url)`. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
public val WifWriteResult.data: NSData
    get() {
        val bytes = bytes
        if (bytes.isEmpty()) return NSData()
        return bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
    }
