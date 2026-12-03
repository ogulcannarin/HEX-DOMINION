package com.hexdominion.game.data.preferences

import com.hexdominion.game.core.campaign.CampaignProgress
import com.hexdominion.game.core.campaign.LevelRecord

internal class CampaignStore(private val storage: KeyValueStore) {
    fun read(): CampaignProgress = CampaignProgress(buildMap {
        for (id in 1..200) LevelRecord.decode(storage.getString(key(id)))?.let { put(id, it) }
    })

    fun save(id: Int, record: LevelRecord) = storage.edit { putString(key(id), record.encode()) }

    companion object {
        private fun key(id: Int) = "v1.level.$id"
    }
}
