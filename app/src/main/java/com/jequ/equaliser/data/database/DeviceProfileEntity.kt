package com.jequ.equaliser.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "device_profiles")
data class DeviceProfileEntity(
  @PrimaryKey val deviceKey: String,
  val deviceName: String,
  val deviceCategory: String,
  val configJson: String,
  val presetName: String = "Custom",
  val updatedAt: Long = System.currentTimeMillis(),
)
