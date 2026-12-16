package com.jequ.equaliser.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [PresetEntity::class, DeviceProfileEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class JEquDatabase : RoomDatabase() {
  abstract fun jequDao(): JEquDao

  companion object {
    @Volatile private var INSTANCE: JEquDatabase? = null

    fun getInstance(context: Context): JEquDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          JEquDatabase::class.java,
          "jequ_audio.db",
        ).build().also { INSTANCE = it }
      }
    }
  }
}
