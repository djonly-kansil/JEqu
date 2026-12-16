package com.jequ.equaliser.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JEquDao {
  @Query("SELECT * FROM presets ORDER BY isFavorite DESC, isBuiltIn DESC, id ASC")
  fun observeAllPresets(): Flow<List<PresetEntity>>

  @Query("SELECT * FROM presets ORDER BY id ASC")
  suspend fun getAllPresetsOnce(): List<PresetEntity>

  @Query("SELECT * FROM presets WHERE id = :id LIMIT 1")
  suspend fun getPresetById(id: Long): PresetEntity?

  @Query("SELECT * FROM presets WHERE name = :name LIMIT 1")
  suspend fun getPresetByName(name: String): PresetEntity?

  @Query("SELECT COUNT(*) FROM presets")
  suspend fun countPresets(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPreset(preset: PresetEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPresets(presets: List<PresetEntity>)

  @Update
  suspend fun updatePreset(preset: PresetEntity)

  @Query("DELETE FROM presets WHERE id = :id")
  suspend fun deletePresetById(id: Long)

  @Query("SELECT * FROM device_profiles ORDER BY updatedAt DESC")
  fun observeDeviceProfiles(): Flow<List<DeviceProfileEntity>>

  @Query("SELECT * FROM device_profiles WHERE deviceKey = :deviceKey LIMIT 1")
  suspend fun getDeviceProfile(deviceKey: String): DeviceProfileEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDeviceProfile(profile: DeviceProfileEntity)

  @Query("DELETE FROM device_profiles WHERE deviceKey = :deviceKey")
  suspend fun deleteDeviceProfile(deviceKey: String)
}
