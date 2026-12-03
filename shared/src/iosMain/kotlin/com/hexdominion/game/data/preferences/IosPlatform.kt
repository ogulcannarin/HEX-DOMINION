@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.hexdominion.game.data.preferences

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

/** iOS storage: NSUserDefaults for records and settings, Application Support for save slots. */
class IosPlatform : GamePlatform {
    override fun store(name: String): KeyValueStore = DefaultsStore("$name.")
    override val blobs: BlobStore = FileBlobStore()
}

/** One NSUserDefaults domain shared by every store, each store keeping its own key prefix. */
private class DefaultsStore(private val prefix: String) : KeyValueStore {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun keys(): Set<String> = defaults.dictionaryRepresentation().keys
        .mapNotNull { (it as? String)?.takeIf { key -> key.startsWith(prefix) }?.removePrefix(prefix) }
        .toSet()

    private fun present(key: String) = defaults.objectForKey(prefix + key) != null

    override fun getString(key: String): String? = defaults.objectForKey(prefix + key) as? String
    override fun getLong(key: String): Long? = if (present(key)) defaults.integerForKey(prefix + key) else null
    override fun getBoolean(key: String, default: Boolean) = if (present(key)) defaults.boolForKey(prefix + key) else default
    override fun getFloat(key: String, default: Float) = if (present(key)) defaults.floatForKey(prefix + key) else default

    override fun edit(block: KeyValueStore.Editor.() -> Unit) {
        object : KeyValueStore.Editor {
            override fun putString(key: String, value: String) = defaults.setObject(value, prefix + key)
            override fun putLong(key: String, value: Long) = defaults.setInteger(value, prefix + key)
            override fun putBoolean(key: String, value: Boolean) = defaults.setBool(value, prefix + key)
            override fun putFloat(key: String, value: Float) = defaults.setFloat(value, prefix + key)
        }.block()
    }
}

private class FileBlobStore : BlobStore {
    private val directory: String by lazy {
        val base = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true)
            .first() as String
        NSFileManager.defaultManager.createDirectoryAtPath(base, withIntermediateDirectories = true,
            attributes = null, error = null)
        base
    }

    private fun path(name: String) = "$directory/$name"

    override fun exists(name: String): Boolean = NSFileManager.defaultManager.fileExistsAtPath(path(name))

    override fun read(name: String): ByteArray? = NSData.dataWithContentsOfFile(path(name))?.toByteArray()

    // writeToFile(atomically = true) writes a temporary file and renames it, like Android's AtomicFile.
    override fun write(name: String, bytes: ByteArray): Boolean = bytes.toNSData().writeToFile(path(name), atomically = true)

    override fun delete(name: String) {
        NSFileManager.defaultManager.removeItemAtPath(path(name), error = null)
    }
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}
