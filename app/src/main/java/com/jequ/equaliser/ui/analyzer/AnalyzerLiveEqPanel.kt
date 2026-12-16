package com.jequ.equaliser.ui.analyzer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FrequencyTables
import com.jequ.equaliser.data.database.PresetEntity
import com.jequ.equaliser.platform.service.ExternalAudioSessionInfo
import com.jequ.equaliser.ui.components.HorizontalControlSliderWithSteppers
import com.jequ.equaliser.ui.components.VerticalEqSliderWithSteppers
import kotlin.math.roundToInt

/**
 * Compact, real-time Equalizer Control Panel embedded right inside the Analyzer screen
 * so users can tune presets, gains, tone, and EQ bands while watching external or internal audio.
 */
@Composable
fun AnalyzerLiveEqPanel(
  config: DspConfig,
  activePresetName: String,
  presets: List<PresetEntity>,
  externalSessions: List<ExternalAudioSessionInfo>,
  onToggleMaster: () -> Unit,
  onSelectEqMode: (EqMode) -> Unit,
  onApplyPreset: (PresetEntity) -> Unit,
  onPreampChange: (Float) -> Unit,
  onVolumeChange: (Int) -> Unit,
  onBassBoostChange: (Float) -> Unit,
  onTrebleBoostChange: (Float) -> Unit,
  onBandGainChange: (Int, Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val stepDb = if (config.precisionMode) 0.1f else 0.5f
  val activeSessionSummary = externalSessions.firstOrNull { it.effectAttached }?.let {
    "${it.appName} • ${it.dspTier}"
  } ?: "System routing idle"

  Column(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
      .padding(12.dp)
      .testTag("analyzer_live_eq_panel"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("Live Equalizer Control", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(
          text = "$activePresetName • $activeSessionSummary",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Switch(
        checked = config.masterEnabled,
        onCheckedChange = { onToggleMaster() },
        modifier = Modifier.testTag("analyzer_eq_master_switch"),
      )
    }

    // Mode Selector
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      EqMode.entries.forEach { mode ->
        FilterChip(
          selected = config.eqMode == mode,
          onClick = { onSelectEqMode(mode) },
          label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
        )
      }
    }

    // Quick Presets Strip
    if (presets.isNotEmpty()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        presets.take(12).forEach { preset ->
          FilterChip(
            selected = activePresetName.equals(preset.name, ignoreCase = true),
            onClick = { onApplyPreset(preset) },
            label = { Text(preset.name, style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("analyzer_preset_${preset.name.lowercase().replace(" ", "_")}"),
          )
        }
      }
    }

    // Live Vertical Band Faders for active mode
    val bandPairs: List<Pair<String, Float>> = when (config.eqMode) {
      EqMode.THREE_BAND -> FrequencyTables.BANDS_3_LABELS.mapIndexed { i, lbl -> lbl to config.bands3.getOrElse(i) { 0f } }
      EqMode.TEN_BAND -> FrequencyTables.BANDS_10_LABELS.mapIndexed { i, lbl -> lbl to config.bands10.getOrElse(i) { 0f } }
      EqMode.THIRTY_ONE_BAND -> FrequencyTables.BANDS_31_LABELS.mapIndexed { i, lbl -> lbl to config.bands31.getOrElse(i) { 0f } }
      EqMode.PARAMETRIC -> config.parametricBands.map { band ->
        val lbl = if (band.frequencyHz >= 1000f) "${"%.1f".format(band.frequencyHz / 1000f)}k" else "${band.frequencyHz.toInt()}"
        lbl to band.gainDb
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(175.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
        .padding(horizontal = 6.dp, vertical = 6.dp)
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      bandPairs.forEachIndexed { idx, (label, gain) ->
        val slotWidth = when (config.eqMode) {
          EqMode.THREE_BAND -> 76.dp
          EqMode.TEN_BAND, EqMode.PARAMETRIC -> 46.dp
          EqMode.THIRTY_ONE_BAND -> 40.dp
        }
        VerticalEqSliderWithSteppers(
          label = label,
          valueDb = gain,
          minDb = DspConfig.EQ_MIN_DB,
          maxDb = DspConfig.EQ_MAX_DB,
          stepDb = stepDb,
          onValueChange = { newVal -> onBandGainChange(idx, newVal) },
          tagPrefix = "analyzer_band_$idx",
          compact = config.eqMode == EqMode.THIRTY_ONE_BAND,
          modifier = Modifier
            .width(slotWidth)
            .fillMaxHeight(),
        )
      }
    }

    // Quick Preamp, Master Output, Bass & Treble
    HorizontalControlSliderWithSteppers(
      label = "Preamp",
      valueText = "${if (config.preampDb >= 0f) "+" else ""}${"%.1f".format(config.preampDb)} dB",
      value = config.preampDb,
      min = DspConfig.PREAMP_MIN_DB,
      max = DspConfig.PREAMP_MAX_DB,
      step = stepDb,
      onValueChange = onPreampChange,
      tagPrefix = "analyzer_preamp",
    )

    HorizontalControlSliderWithSteppers(
      label = "Master Output",
      valueText = "${config.masterVolumePercent}%",
      value = config.masterVolumePercent.toFloat(),
      min = 0f,
      max = 100f,
      step = 1f,
      onValueChange = { onVolumeChange(it.roundToInt()) },
      tagPrefix = "analyzer_volume",
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      HorizontalControlSliderWithSteppers(
        label = "Bass Boost",
        valueText = "+${"%.1f".format(if (config.bassBoostEnabled) config.bassBoostDb else 0f)} dB",
        value = if (config.bassBoostEnabled) config.bassBoostDb else 0f,
        min = 0f,
        max = 12f,
        step = 0.5f,
        onValueChange = onBassBoostChange,
        tagPrefix = "analyzer_bass",
        modifier = Modifier.weight(1f),
      )
      HorizontalControlSliderWithSteppers(
        label = "Treble Boost",
        valueText = "+${"%.1f".format(if (config.trebleBoostEnabled) config.trebleBoostDb else 0f)} dB",
        value = if (config.trebleBoostEnabled) config.trebleBoostDb else 0f,
        min = 0f,
        max = 12f,
        step = 0.5f,
        onValueChange = onTrebleBoostChange,
        tagPrefix = "analyzer_treble",
        modifier = Modifier.weight(1f),
      )
    }

    Text(
      text = "Changes apply simultaneously to internal DSP and active system-wide sessions.",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
