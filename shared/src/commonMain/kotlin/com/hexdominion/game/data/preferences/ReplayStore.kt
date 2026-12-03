package com.hexdominion.game.data.preferences

import com.hexdominion.game.core.replay.*
import kotlinx.datetime.LocalDate

internal class ReplayStore(private val local: KeyValueStore, private val files: BlobStore, private val codec: ReplayCodec) {
    private fun slot(mode: ReplayMode) = "replay-${mode.name.lowercase()}.bin"

    @JvmSynchronized fun available(): Set<ReplayMode> =
        ReplayMode.entries.filter { it.persistent && files.exists(slot(it)) }.toSet()

    @JvmSynchronized fun read(mode: ReplayMode): ReplayCheckpoint? {
        val bytes = files.read(slot(mode)) ?: return null
        if (bytes.size > ReplayCodec.MAX_BYTES) return null
        return codec.decode(bytes, mode)
    }

    @JvmSynchronized fun save(checkpoint: ReplayCheckpoint): Boolean =
        files.write(slot(checkpoint.run.mode), codec.encode(checkpoint))

    @JvmSynchronized fun clear(mode: ReplayMode) = files.delete(slot(mode))

    fun best(mode: ReplayMode): Long = local.getLong(recordKey(mode))?.coerceAtLeast(0) ?: 0

    @JvmSynchronized fun record(mode: ReplayMode, score: Long): Boolean {
        if (score <= best(mode)) return false
        local.edit { putLong(recordKey(mode), score) }
        return true
    }

    fun daily(): DailyHistory {
        val records = mutableMapOf<LocalDate, DailyRecord>()
        for (key in local.keys()) {
            if (!key.startsWith(DAILY_PREFIX)) continue
            val raw = local.getString(key) ?: continue
            val date = try { LocalDate.parse(key.removePrefix(DAILY_PREFIX)) }
                catch (_: IllegalArgumentException) { continue }
            val fields = raw.split(',')
            val score = fields.getOrNull(1)?.toLongOrNull()?.takeIf { it >= 0 } ?: continue
            if (fields.size == 2 && fields[0] in listOf("0", "1")) records[date] = DailyRecord(fields[0] == "1", score)
        }
        return DailyHistory(records)
    }

    fun saveDaily(day: LocalDate, record: DailyRecord) =
        local.edit { putString(DAILY_PREFIX + day, "${if (record.won) 1 else 0},${record.bestScore}") }

    fun personal(): PersonalRecords = PersonalRecords.decode(
        local.keys().filter { it.startsWith(PERSONAL_PREFIX) }
            .associate { it.removePrefix(PERSONAL_PREFIX) to local.getString(it) }
    )

    @JvmSynchronized fun savePersonal(records: PersonalRecords) = local.edit {
        records.encode().forEach { (key, value) -> putString(PERSONAL_PREFIX + key, value) }
    }

    private fun recordKey(mode: ReplayMode) = "v1.best.${mode.name.lowercase()}"

    private companion object {
        const val DAILY_PREFIX = "v1.utc."
        const val PERSONAL_PREFIX = "v1.personal."
    }
}
