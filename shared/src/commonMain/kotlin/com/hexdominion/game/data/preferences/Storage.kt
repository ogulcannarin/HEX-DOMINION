package com.hexdominion.game.data.preferences

/** A named key-value store: SharedPreferences on Android, NSUserDefaults on iOS. */
interface KeyValueStore {
    fun keys(): Set<String>
    fun getString(key: String): String?
    fun getLong(key: String): Long?
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getFloat(key: String, default: Float): Float
    fun edit(block: Editor.() -> Unit)

    interface Editor {
        fun putString(key: String, value: String)
        fun putLong(key: String, value: Long)
        fun putBoolean(key: String, value: Boolean)
        fun putFloat(key: String, value: Float)
    }
}

/** Small files replaced atomically, so a crash mid-write keeps the previous version. */
interface BlobStore {
    fun exists(name: String): Boolean
    fun read(name: String): ByteArray?
    fun write(name: String, bytes: ByteArray): Boolean
    fun delete(name: String)
}

/** What a platform provides to the shared game. */
interface GamePlatform {
    fun store(name: String): KeyValueStore
    val blobs: BlobStore
}
