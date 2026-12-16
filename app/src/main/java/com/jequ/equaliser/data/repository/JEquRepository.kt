package com.jequ.equaliser.data.repository

import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.data.database.DeviceProfileEntity
import com.jequ.equaliser.data.database.JEquDao
import com.jequ.equaliser.data.database.PresetEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class FullBackupPayload(
  val version: Int = 1,
  val activeConfig: DspConfig,
  val settings: AppSettings,
  val userPresets: List<BackupPresetDto>,
  val deviceProfiles: List<BackupDeviceProfileDto>,
)

@Serializable
data class BackupPresetDto(
  val name: String,
  val isFavorite: Boolean,
  val config: DspConfig,
)

@Serializable
data class BackupDeviceProfileDto(
  val deviceKey: String,
  val deviceName: String,
  val deviceCategory: String,
  val presetName: String,
  val config: DspConfig,
)

class JEquRepository(
  private val dao: JEquDao,
  private val settingsStore: SettingsDataStore,
) {
  private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

  val presetsFlow: Flow<List<PresetEntity>> = dao.observeAllPresets()
  val deviceProfilesFlow: Flow<List<DeviceProfileEntity>> = dao.observeDeviceProfiles()
  val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

  suspend fun ensureSeeded() {
    if (dao.countPresets() == 0) {
      dao.insertPresets(BuiltInPresets.allBuiltInPresets())
    }
  }

  suspend fun loadInitialDspConfig(): DspConfig {
    ensureSeeded()
    val settings = settingsStore.settingsFlow.first()
    if (settings.restoreLastSettings) {
      settingsStore.getLastDspConfig()?.let { return it }
    }
    val defaultPreset = dao.getPresetByName(settings.defaultPresetName)
      ?: dao.getAllPresetsOnce().firstOrNull()
    val base = defaultPreset?.let { BuiltInPresets.decodeConfig(it.configJson) } ?: DspConfig()
    return base.copy(
      eqMode = settings.defaultEqMode,
      autoHeadroomEnabled = settings.autoHeadroomDefault,
      limiterEnabled = settings.limiterDefault,
      processingQuality = settings.processingQuality,
    )
  }

  suspend fun persistDspConfig(config: DspConfig) {
    settingsStore.saveLastDspConfig(config)
  }

  suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
    settingsStore.updateSettings(transform)
  }

  suspend fun saveNewPreset(name: String, config: DspConfig): Long {
    val cleanName = name.trim().ifEmpty { "Custom Preset" }
    val now = System.currentTimeMillis()
    return dao.insertPreset(
      PresetEntity(
        name = cleanName,
        isBuiltIn = false,
        isFavorite = false,
        configJson = BuiltInPresets.encodeConfig(config),
        createdAt = now,
        updatedAt = now,
      )
    )
  }

  suspend fun updatePreset(preset: PresetEntity, newName: String? = null, newConfig: DspConfig? = null) {
    dao.updatePreset(
      preset.copy(
        name = newName?.trim()?.ifEmpty { preset.name } ?: preset.name,
        configJson = newConfig?.let { BuiltInPresets.encodeConfig(it) } ?: preset.configJson,
        updatedAt = System.currentTimeMillis(),
      )
    )
  }

  suspend fun toggleFavorite(preset: PresetEntity) {
    dao.updatePreset(preset.copy(isFavorite = !preset.isFavorite, updatedAt = System.currentTimeMillis()))
  }

  suspend fun duplicatePreset(preset: PresetEntity): Long {
    val now = System.currentTimeMillis()
    return dao.insertPreset(
      PresetEntity(
        name = "${preset.name} Copy",
        isBuiltIn = false,
        isFavorite = preset.isFavorite,
        configJson = preset.configJson,
        createdAt = now,
        updatedAt = now,
      )
    )
  }

  suspend fun deletePreset(preset: PresetEntity) {
    if (!preset.isBuiltIn) {
      dao.deletePresetById(preset.id)
    }
  }

  suspend fun resetBuiltInPreset(preset: PresetEntity): DspConfig? {
    val fresh = BuiltInPresets.allBuiltInPresets().find { it.name == preset.name } ?: return null
    dao.updatePreset(preset.copy(configJson = fresh.configJson, updatedAt = System.currentTimeMillis()))
    return BuiltInPresets.decodeConfig(fresh.configJson)
  }

  fun exportSinglePresetJson(preset: PresetEntity): String {
    val dto = BackupPresetDto(
      name = preset.name,
      isFavorite = preset.isFavorite,
      config = BuiltInPresets.decodeConfig(preset.configJson),
    )
    return json.encodeToString(dto)
  }

  suspend fun importPresetJson(rawJson: String): Result<PresetEntity> = runCatching {
    val dto = json.decodeFromString<BackupPresetDto>(rawJson)
    val now = System.currentTimeMillis()
    val entity = PresetEntity(
      name = dto.name.trim().ifEmpty { "Imported Preset" },
      isBuiltIn = false,
      isFavorite = dto.isFavorite,
      configJson = BuiltInPresets.encodeConfig(dto.config),
      createdAt = now,
      updatedAt = now,
    )
    val id = dao.insertPreset(entity)
    entity.copy(id = id)
  }

  suspend fun saveDeviceProfile(
    deviceKey: String,
    deviceName: String,
    deviceCategory: String,
    presetName: String,
    config: DspConfig,
  ) {
    dao.upsertDeviceProfile(
      DeviceProfileEntity(
        deviceKey = deviceKey,
        deviceName = deviceName,
        deviceCategory = deviceCategory,
        presetName = presetName,
        configJson = BuiltInPresets.encodeConfig(config),
        updatedAt = System.currentTimeMillis(),
      )
    )
  }

  suspend fun getDeviceProfile(deviceKey: String): DeviceProfileEntity? =
    dao.getDeviceProfile(deviceKey)

  suspend fun deleteDeviceProfile(deviceKey: String) =
    dao.deleteDeviceProfile(deviceKey)

  suspend fun exportFullBackupJson(activeConfig: DspConfig): String {
    val settings = settingsStore.settingsFlow.first()
    val userPresets = dao.getAllPresetsOnce()
      .filter { !it.isBuiltIn }
      .map {
        BackupPresetDto(
          name = it.name,
          isFavorite = it.isFavorite,
          config = BuiltInPresets.decodeConfig(it.configJson),
        )
      }
    val profiles = dao.observeDeviceProfiles().first().map {
      BackupDeviceProfileDto(
        deviceKey = it.deviceKey,
        deviceName = it.deviceName,
        deviceCategory = it.deviceCategory,
        presetName = it.presetName,
        config = BuiltInPresets.decodeConfig(it.configJson),
      )
    }
    return json.encodeToString(
      FullBackupPayload(
        activeConfig = activeConfig,
        settings = settings,
        userPresets = userPresets,
        deviceProfiles = profiles,
      )
    )
  }

  suspend fun importFullBackupJson(rawJson: String): Result<DspConfig> = runCatching {
    val payload = json.decodeFromString<FullBackupPayload>(rawJson)
    settingsStore.updateSettings { payload.settings }
    settingsStore.saveLastDspConfig(payload.activeConfig)
    val now = System.currentTimeMillis()
    payload.userPresets.forEach { dto ->
      dao.insertPreset(
        PresetEntity(
          name = dto.name,
          isBuiltIn = false,
          isFavorite = dto.isFavorite,
          configJson = BuiltInPresets.encodeConfig(dto.config),
          createdAt = now,
          updatedAt = now,
        )
      )
    }
    payload.deviceProfiles.forEach { prof ->
      dao.upsertDeviceProfile(
        DeviceProfileEntity(
          deviceKey = prof.deviceKey,
          deviceName = prof.deviceName,
          deviceCategory = prof.deviceCategory,
          presetName = prof.presetName,
          configJson = BuiltInPresets.encodeConfig(prof.config),
          updatedAt = now,
        )
      )
    }
    payload.activeConfig
  }
}
