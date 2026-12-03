package com.hexdominion.game.data.preferences

import android.content.Context
import android.content.SharedPreferences
import android.util.AtomicFile
import java.io.File
import java.io.IOException

/** Android storage: the same preference files and save slots the app used before. */
class AndroidPlatform(context: Context) : GamePlatform {
    private val app = context.applicationContext

    override fun store(name: String): KeyValueStore = SharedPreferenceStore(app.getSharedPreferences(name, Context.MODE_PRIVATE))

    override val blobs: BlobStore = AtomicBlobStore(app.filesDir)
}

private class SharedPreferenceStore(private val preferences: SharedPreferences) : KeyValueStore {
    override fun keys(): Set<String> = preferences.all.keys
    override fun getString(key: String): String? = preferences.all[key] as? String
    override fun getLong(key: String): Long? = preferences.all[key] as? Long
    override fun getBoolean(key: String, default: Boolean) = preferences.getBoolean(key, default)
    override fun getFloat(key: String, default: Float) = preferences.getFloat(key, default)

    override fun edit(block: KeyValueStore.Editor.() -> Unit) {
        val editor = preferences.edit()
        object : KeyValueStore.Editor {
            override fun putString(key: String, value: String) { editor.putString(key, value) }
            override fun putLong(key: String, value: Long) { editor.putLong(key, value) }
            override fun putBoolean(key: String, value: Boolean) { editor.putBoolean(key, value) }
            override fun putFloat(key: String, value: Float) { editor.putFloat(key, value) }
        }.block()
        editor.apply()
    }
}

private class AtomicBlobStore(private val directory: File) : BlobStore {
    private fun file(name: String) = AtomicFile(File(directory, name))

    override fun exists(name: String): Boolean {
        val base = File(directory, name)
        return base.exists() || File(base.path + ".bak").exists()
    }

    override fun read(name: String): ByteArray? = try {
        file(name).readFully()
    } catch (_: IOException) {
        null
    }

    override fun write(name: String, bytes: ByteArray): Boolean {
        val slot = file(name)
        val output = try { slot.startWrite() } catch (_: IOException) { return false }
        return try {
            output.write(bytes)
            slot.finishWrite(output)
            true
        } catch (_: IOException) {
            slot.failWrite(output)
            false
        }
    }

    override fun delete(name: String) = file(name).delete()
}
