package com.aitap.data.room.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import com.aitap.data.room.entities.QrDebugPhoto

/**
 * Data Access Object per [QrDebugPhoto].
 *
 * Gestisce le foto QR conservate quando l'utente abilita il toggle
 * "Conserva foto QR per debug" nelle impostazioni.
 */
@Dao
interface QrDebugPhotoDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(photo: QrDebugPhoto)
}
