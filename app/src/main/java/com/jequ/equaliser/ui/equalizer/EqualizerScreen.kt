package com.jequ.equaliser.ui.equalizer

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jequ.equaliser.audio.dsp.AudioMeterSnapshot
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FrequencyTables
import com.jequ.equaliser.player.PlayerUiState
import com.jequ.equaliser.player.TestSignalType
import com.jequ.equaliser.ui.components.HorizontalControlSliderWithSteppers
import com.jequ.equaliser.ui.components.VerticalEqSliderWithSteppers
import com.jequ.equaliser.ui.theme.MeterAmber
import com.jequ.equaliser.ui.theme.MeterClipRed
import com.jequ.equaliser.ui.theme.MeterGreen
import kotlin.math.max

private enum class EqSubPage(val label: String) {
  THREE("3-Band"),
  TEN("10-Band"),
  THIRTY_ONE("31-Band"),
  PARAMETRIC("Parametric"),
  EFFECTS("FX"),
}

@Composable
fun EqualizerScreen(
  viewModel: EqualizerViewModel,
  compactLayout: Boolean,
  modifier: Modifier = Modifier,
) {
  val config by viewModel.dspConfig.collectAsStateWithLifecycle()
  val presetName by viewModel.activePresetName.collectAsStateWithLifecycle()
  val meters by viewModel.meterSnapshot.collectAsStateWithLifecycle()
  val playerState by viewModel.playerState.collectAsStateWithLifecycle()
  val selectedParametricIdx by viewModel.selectedParametricIndex.collectAsStateWithLifecycle()

  var showEffectsPage by remember { mutableStateOf(false) }

  val activeTab = if (showEffectsPage) {
    EqSubPage.EFFECTS
  } else {
    when (config.eqMode) {
      EqMode.THREE_BAND -> EqSubPage.THREE
      EqMode.TEN_BAND -> EqSubPage.TEN
      EqMode.THIRTY_ONE_BAND -> EqSubPage.THIRTY_ONE
      EqMode.PARAMETRIC -> EqSubPage.PARAMETRIC
    }
  }

  val context = LocalContext.current
  val audioFilePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      }
      var title = uri.lastPathSegment ?: "Local Audio"
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIdx >= 0 && cursor.moveToFirst()) {
          title = cursor.getString(nameIdx) ?: title
        }
      }
      viewModel.playLocalFile(uri, title)
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = if (compactLayout) 8.dp else 12.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    // 1. Top Studio Header
    EqHeaderBar(
      masterEnabled = config.masterEnabled,
      presetName = presetName,
      precisionMode = config.precisionMode,
      onToggleMaster = viewModel::toggleMasterEnabled,
      onTogglePrecision = viewModel::togglePrecisionMode,
      onResetFlat = viewModel::resetActiveEqToFlat,
    )

    // 2. Internal Player + Real-time Input/Output Peak Meters + Clipping LED
    PlayerAndMetersStrip(
      playerState = playerState,
      meters = meters,
      autoHeadroomEnabled = config.autoHeadroomEnabled,
      onTogglePlay = viewModel::togglePlayPause,
      onSelectTestSignal = viewModel::selectTestSignal,
      onPickAudioFile = { audioFilePicker.launch(arrayOf("audio/*")) },
    )

    // 3. Mode Tabs: 3-Band | 10-Band | 31-Band | Parametric | FX
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
        .padding(3.dp),
      horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      EqSubPage.entries.forEach { tab ->
        val selected = activeTab == tab
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
            .clickable {
              if (tab == EqSubPage.EFFECTS) {
                showEffectsPage = true
              } else {
                showEffectsPage = false
                val targetMode = when (tab) {
                  EqSubPage.THREE -> EqMode.THREE_BAND
                  EqSubPage.TEN -> EqMode.TEN_BAND
                  EqSubPage.THIRTY_ONE -> EqMode.THIRTY_ONE_BAND
                  EqSubPage.PARAMETRIC -> EqMode.PARAMETRIC
                  EqSubPage.EFFECTS -> EqMode.TEN_BAND
                }
                viewModel.setEqMode(targetMode)
              }
            }
            .padding(vertical = 7.dp)
            .testTag("eq_tab_${tab.name.lowercase()}"),
        ) {
          Text(
            text = tab.label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
          )
        }
      }
    }

    // 4. Main Content Area
    when (activeTab) {
      EqSubPage.PARAMETRIC -> {
        ParametricEqSection(
          config = config,
          selectedIndex = selectedParametricIdx,
          onSelectBand = viewModel::selectParametricBand,
          onUpdateBand = viewModel::updateParametricBand,
          modifier = Modifier.weight(1f),
        )
      }
      EqSubPage.EFFECTS -> {
        EffectsSection(
          config = config,
          meters = meters,
          viewModel = viewModel,
          modifier = Modifier.weight(1f),
        )
      }
      EqSubPage.THREE, EqSubPage.TEN, EqSubPage.THIRTY_ONE -> {
        GraphicEqArea(
          config = config,
          compact = compactLayout,
          onBandChange = viewModel::setBandGain,
          modifier = Modifier.weight(1f),
        )

        // 5. Preamp & Master Output Volume Strip (always accessible with +/- buttons)
        PreampAndMasterStrip(
          config = config,
          autoHeadroomAttenuationDb = meters.autoHeadroomAttenuationDb,
          onPreampChange = viewModel::setPreampDb,
          onToggleAutoHeadroom = viewModel::toggleAutoHeadroom,
          onMasterVolumeChange = { viewModel.setMasterVolumePercent(it.toInt()) },
        )
      }
    }
  }
}

@Composable
private fun GraphicEqArea(
  config: DspConfig,
  compact: Boolean,
  onBandChange: (Int, Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val stepDb = if (config.precisionMode) 0.1f else 0.5f
  val listState31 = rememberLazyListState()

  val visibleFirst31 by remember {
    derivedStateOf { listState31.firstVisibleItemIndex.coerceIn(0, 30) }
  }
  val visibleLast31 by remember {
    derivedStateOf {
      val last = listState31.layoutInfo.visibleItemsInfo.lastOrNull()?.index
        ?: (listState31.firstVisibleItemIndex + 9)
      last.coerceIn(visibleFirst31, 30)
    }
  }

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    // Mini visualization ALWAYS directly above the Graphic EQ sliders
    MiniFrequencyGraph(
      config = config,
      visibleFirstIndex31 = visibleFirst31,
      visibleLastIndex31 = visibleLast31,
    )

    // Graphic EQ Sliders Container
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
      when (config.eqMode) {
        EqMode.THREE_BAND -> {
          Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceEvenly,
          ) {
            FrequencyTables.BANDS_3_LABELS.forEachIndexed { idx, label ->
              VerticalEqSliderWithSteppers(
                label = label,
                valueDb = config.bands3.getOrElse(idx) { 0f },
                minDb = DspConfig.EQ_MIN_DB,
                maxDb = DspConfig.EQ_MAX_DB,
                stepDb = stepDb,
                onValueChange = { onBandChange(idx, it) },
                tagPrefix = "eq3_band_$idx",
                compact = false,
                modifier = Modifier
                  .weight(1f)
                  .fillMaxHeight(),
              )
            }
          }
        }

        EqMode.TEN_BAND -> {
          // ALL 10 sliders visible simultaneously in portrait with zero scrolling
          Row(
            modifier = Modifier
              .fillMaxSize()
              .testTag("eq10_row"),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            FrequencyTables.BANDS_10_LABELS.forEachIndexed { idx, label ->
              VerticalEqSliderWithSteppers(
                label = label,
                valueDb = config.bands10.getOrElse(idx) { 0f },
                minDb = DspConfig.EQ_MIN_DB,
                maxDb = DspConfig.EQ_MAX_DB,
                stepDb = stepDb,
                onValueChange = { onBandChange(idx, it) },
                tagPrefix = "eq10_band_$idx",
                compact = true,
                modifier = Modifier
                  .weight(1f)
                  .fillMaxHeight(),
              )
            }
          }
        }

        EqMode.THIRTY_ONE_BAND -> {
          // Max 10 sliders visible at once; smooth horizontal scrolling across all 31 bands
          BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val slotWidth = maxWidth / 10f
            LazyRow(
              state = listState31,
              modifier = Modifier
                .fillMaxSize()
                .testTag("eq31_lazy_row"),
            ) {
              items(
                count = FrequencyTables.BANDS_31_LABELS.size,
                key = { it },
              ) { idx ->
                VerticalEqSliderWithSteppers(
                  label = FrequencyTables.BANDS_31_LABELS[idx],
                  valueDb = config.bands31.getOrElse(idx) { 0f },
                  minDb = DspConfig.EQ_MIN_DB,
                  maxDb = DspConfig.EQ_MAX_DB,
                  stepDb = stepDb,
                  onValueChange = { onBandChange(idx, it) },
                  tagPrefix = "eq31_band_$idx",
                  compact = true,
                  modifier = Modifier
                    .width(slotWidth)
                    .fillMaxHeight(),
                )
              }
            }
          }
        }

        EqMode.PARAMETRIC -> Unit
      }
    }
  }
}

@Composable
private fun EqHeaderBar(
  masterEnabled: Boolean,
  presetName: String,
  precisionMode: Boolean,
  onToggleMaster: () -> Unit,
  onTogglePrecision: () -> Unit,
  onResetFlat: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = "JEqu",
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
      ) {
        Text(
          text = presetName,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      // Precision step toggle: 0.1 dB vs 0.5 dB
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .background(
            if (precisionMode) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
          )
          .border(
            1.dp,
            if (precisionMode) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            RoundedCornerShape(8.dp),
          )
          .clickable(onClick = onTogglePrecision)
          .padding(horizontal = 8.dp, vertical = 6.dp)
          .testTag("precision_mode_toggle"),
      ) {
        Text(
          text = if (precisionMode) "0.1dB" else "0.5dB",
          style = MaterialTheme.typography.labelSmall,
          color = if (precisionMode) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      IconButton(
        onClick = onResetFlat,
        modifier = Modifier
          .size(34.dp)
          .testTag("reset_flat_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Refresh,
          contentDescription = "Reset active EQ to 0 dB",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
        )
      }

      // Master DSP ON/OFF pill
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
          .clip(RoundedCornerShape(20.dp))
          .background(
            if (masterEnabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceVariant,
          )
          .clickable(onClick = onToggleMaster)
          .padding(horizontal = 10.dp, vertical = 6.dp)
          .testTag("master_dsp_toggle"),
      ) {
        Icon(
          imageVector = Icons.Rounded.PowerSettingsNew,
          contentDescription = "Toggle DSP Equalizer",
          tint = if (masterEnabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(15.dp),
        )
        Text(
          text = if (masterEnabled) "ON" else "OFF",
          style = MaterialTheme.typography.labelSmall,
          color = if (masterEnabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun PlayerAndMetersStrip(
  playerState: PlayerUiState,
  meters: AudioMeterSnapshot,
  autoHeadroomEnabled: Boolean,
  onTogglePlay: () -> Unit,
  onSelectTestSignal: (TestSignalType) -> Unit,
  onPickAudioFile: () -> Unit,
) {
  var signalMenuExpanded by remember { mutableStateOf(false) }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
      .padding(horizontal = 10.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(34.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.primary)
          .clickable(onClick = onTogglePlay)
          .testTag("player_play_pause"),
      ) {
        Icon(
          imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
          contentDescription = if (playerState.isPlaying) "Pause Audio" else "Play Audio",
          tint = MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.size(20.dp),
        )
      }

      Box(modifier = Modifier.weight(1f)) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { signalMenuExpanded = true },
        ) {
          Text(
            text = playerState.trackTitle,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "Tap to switch test signal (${meters.sampleRateHz / 1000.0}kHz)",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        DropdownMenu(
          expanded = signalMenuExpanded,
          onDismissRequest = { signalMenuExpanded = false },
        ) {
          TestSignalType.entries.forEach { sig ->
            DropdownMenuItem(
              text = { Text(sig.label) },
              onClick = {
                signalMenuExpanded = false
                onSelectTestSignal(sig)
              },
            )
          }
        }
      }

      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceVariant)
          .clickable(onClick = onPickAudioFile)
          .padding(horizontal = 8.dp, vertical = 6.dp)
          .testTag("pick_audio_file_button"),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Icon(
            imageVector = Icons.Rounded.AudioFile,
            contentDescription = "Open audio file",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(15.dp),
          )
          Text("File", style = MaterialTheme.typography.labelSmall)
        }
      }
    }

    // Input & Output Peak Meters + Clipping LED + Auto Headroom status
    val inPeak = max(meters.inputPeakLeftDb, meters.inputPeakRightDb)
    val outPeak = max(meters.outputPeakLeftDb, meters.outputPeakRightDb)
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      PeakBarInline("IN", inPeak, Modifier.weight(1f))
      PeakBarInline("OUT", outPeak, Modifier.weight(1f))
      if (autoHeadroomEnabled && meters.autoHeadroomAttenuationDb > 0.05f) {
        Text(
          text = "AH -${"%.1f".format(meters.autoHeadroomAttenuationDb)}dB",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
          color = MeterAmber,
          modifier = Modifier.testTag("auto_headroom_badge"),
        )
      }
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(4.dp))
          .background(if (meters.isClipping) MeterClipRed else MaterialTheme.colorScheme.surfaceVariant)
          .padding(horizontal = 5.dp, vertical = 2.dp)
          .testTag("clipping_indicator"),
      ) {
        Text(
          text = "CLIP",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
          color = if (meters.isClipping) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun PeakBarInline(
  label: String,
  db: Float,
  modifier: Modifier = Modifier,
) {
  val norm = ((db + 60f) / 60f).coerceIn(0f, 1f)
  val barColor = when {
    db > -1f -> MeterClipRed
    db > -6f -> MeterAmber
    else -> MeterGreen
  }
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Box(
      modifier = Modifier
        .weight(1f)
        .height(5.dp)
        .clip(RoundedCornerShape(3.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
      Box(
        modifier = Modifier
          .fillMaxHeight()
          .fillMaxWidth(norm)
          .clip(RoundedCornerShape(3.dp))
          .background(barColor),
      )
    }
    Text(
      text = if (db <= -85f) "-∞" else "${"%.0f".format(db)}",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun PreampAndMasterStrip(
  config: DspConfig,
  autoHeadroomAttenuationDb: Float,
  onPreampChange: (Float) -> Unit,
  onToggleAutoHeadroom: () -> Unit,
  onMasterVolumeChange: (Float) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
      .padding(horizontal = 10.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      HorizontalControlSliderWithSteppers(
        label = "Preamp",
        valueText = "${if (config.preampDb >= 0) "+" else ""}${"%.1f".format(config.preampDb)} dB",
        value = config.preampDb,
        min = DspConfig.PREAMP_MIN_DB,
        max = DspConfig.PREAMP_MAX_DB,
        step = 0.5f,
        onValueChange = onPreampChange,
        tagPrefix = "preamp",
        modifier = Modifier.weight(1f),
      )

      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .background(
            if (config.autoHeadroomEnabled) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
          )
          .border(
            1.dp,
            if (config.autoHeadroomEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            RoundedCornerShape(8.dp),
          )
          .clickable(onClick = onToggleAutoHeadroom)
          .padding(horizontal = 8.dp, vertical = 8.dp)
          .testTag("auto_headroom_toggle"),
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = "Auto\nHeadroom",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
            color = if (config.autoHeadroomEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (config.autoHeadroomEnabled && autoHeadroomAttenuationDb > 0.05f) {
            Text(
              text = "-${"%.1f".format(autoHeadroomAttenuationDb)}dB",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
              color = MeterAmber,
            )
          }
        }
      }
    }

    HorizontalControlSliderWithSteppers(
      label = "Master Output Volume (App DSP)",
      valueText = "${config.masterVolumePercent}%",
      value = config.masterVolumePercent.toFloat(),
      min = DspConfig.VOLUME_MIN_PERCENT.toFloat(),
      max = DspConfig.VOLUME_MAX_PERCENT.toFloat(),
      step = 1f,
      onValueChange = onMasterVolumeChange,
      tagPrefix = "master_volume",
      accentColor = MaterialTheme.colorScheme.secondary,
    )
  }
}
