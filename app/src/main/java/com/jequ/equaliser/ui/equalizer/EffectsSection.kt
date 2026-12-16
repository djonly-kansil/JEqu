package com.jequ.equaliser.ui.equalizer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.jequ.equaliser.audio.dsp.AudioMeterSnapshot
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.ui.components.HorizontalControlSliderWithSteppers
import kotlin.math.roundToInt

@Composable
fun EffectsSection(
  config: DspConfig,
  meters: AudioMeterSnapshot,
  viewModel: EqualizerViewModel,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // 1. Bass & Treble Boost
    EffectCard(
      title = "Bass Boost",
      subtitle = "Low-shelf warm punch @ 90 Hz",
      checked = config.bassBoostEnabled,
      onCheckedChange = { viewModel.toggleBassBoost() },
      switchTag = "fx_bass_switch",
    ) {
      HorizontalControlSliderWithSteppers(
        label = "Bass Boost Gain",
        valueText = "+${"%.1f".format(config.bassBoostDb)} dB",
        value = config.bassBoostDb,
        min = 0f,
        max = 12f,
        step = 0.5f,
        onValueChange = viewModel::setBassBoostDb,
        tagPrefix = "fx_bass",
        enabled = config.bassBoostEnabled,
      )
    }

    EffectCard(
      title = "Treble Boost",
      subtitle = "High-shelf clarity & air @ 8.5 kHz",
      checked = config.trebleBoostEnabled,
      onCheckedChange = { viewModel.toggleTrebleBoost() },
      switchTag = "fx_treble_switch",
    ) {
      HorizontalControlSliderWithSteppers(
        label = "Treble Boost Gain",
        valueText = "+${"%.1f".format(config.trebleBoostDb)} dB",
        value = config.trebleBoostDb,
        min = 0f,
        max = 12f,
        step = 0.5f,
        onValueChange = viewModel::setTrebleBoostDb,
        tagPrefix = "fx_treble",
        enabled = config.trebleBoostEnabled,
      )
    }

    // 2. Loudness
    EffectCard(
      title = "Loudness Contour",
      subtitle = "Fletcher-Munson low/high compensation",
      checked = config.loudnessEnabled,
      onCheckedChange = { viewModel.toggleLoudness() },
      switchTag = "fx_loudness_switch",
    ) {
      HorizontalControlSliderWithSteppers(
        label = "Intensity",
        valueText = "${(config.loudnessLevel * 100).roundToInt()}%",
        value = config.loudnessLevel * 100f,
        min = 0f,
        max = 100f,
        step = 5f,
        onValueChange = { viewModel.setLoudnessLevel(it / 100f) },
        tagPrefix = "fx_loudness",
        enabled = config.loudnessEnabled,
      )
    }

    // 3. Stereo Imaging: Balance, Mono, Stereo Width, Crossfeed
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text("Stereo & Spatial Field", style = MaterialTheme.typography.titleSmall)
          Text("Balance, Mono sum, M/S Width, Crossfeed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Mono", style = MaterialTheme.typography.labelSmall)
          Switch(
            checked = config.monoEnabled,
            onCheckedChange = { viewModel.toggleMono() },
            modifier = Modifier.testTag("fx_mono_switch"),
          )
        }
      }

      val balPct = (config.balance * 100).roundToInt()
      val balLabel = when {
        balPct == 0 -> "Center"
        balPct < 0 -> "L ${-balPct}%"
        else -> "R $balPct%"
      }
      HorizontalControlSliderWithSteppers(
        label = "Balance Left / Right",
        valueText = balLabel,
        value = config.balance * 100f,
        min = -100f,
        max = 100f,
        step = 5f,
        onValueChange = { viewModel.setBalance(it / 100f) },
        tagPrefix = "fx_balance",
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Stereo Width (M/S)", style = MaterialTheme.typography.titleSmall)
        Switch(
          checked = config.stereoWidthEnabled,
          onCheckedChange = { viewModel.toggleStereoWidth() },
          modifier = Modifier.testTag("fx_width_switch"),
        )
      }
      HorizontalControlSliderWithSteppers(
        label = "Width",
        valueText = "${(config.stereoWidth * 100).roundToInt()}%",
        value = config.stereoWidth * 100f,
        min = 0f,
        max = 200f,
        step = 5f,
        onValueChange = { viewModel.setStereoWidth(it / 100f) },
        tagPrefix = "fx_width",
        enabled = config.stereoWidthEnabled && !config.monoEnabled,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Headphone Crossfeed", style = MaterialTheme.typography.titleSmall)
        Switch(
          checked = config.crossfeedEnabled,
          onCheckedChange = { viewModel.toggleCrossfeed() },
          modifier = Modifier.testTag("fx_crossfeed_switch"),
        )
      }
      HorizontalControlSliderWithSteppers(
        label = "Crossfeed Mix",
        valueText = "${(config.crossfeedLevel * 100).roundToInt()}%",
        value = config.crossfeedLevel * 100f,
        min = 0f,
        max = 100f,
        step = 5f,
        onValueChange = { viewModel.setCrossfeedLevel(it / 100f) },
        tagPrefix = "fx_crossfeed",
        enabled = config.crossfeedEnabled,
      )
    }

    // 4. Dynamics: Compressor & Limiter
    EffectCard(
      title = "Compressor",
      subtitle = "GR: -${"%.1f".format(meters.compressorGainReductionDb)} dB",
      checked = config.compressorEnabled,
      onCheckedChange = { viewModel.toggleCompressor() },
      switchTag = "fx_compressor_switch",
    ) {
      HorizontalControlSliderWithSteppers(
        label = "Threshold",
        valueText = "${"%.1f".format(config.compressorThresholdDb)} dB",
        value = config.compressorThresholdDb,
        min = -40f,
        max = 0f,
        step = 1f,
        onValueChange = viewModel::setCompressorThreshold,
        tagPrefix = "fx_comp_thresh",
        enabled = config.compressorEnabled,
      )
      HorizontalControlSliderWithSteppers(
        label = "Ratio",
        valueText = "${"%.1f".format(config.compressorRatio)}:1",
        value = config.compressorRatio,
        min = 1f,
        max = 20f,
        step = 0.5f,
        onValueChange = viewModel::setCompressorRatio,
        tagPrefix = "fx_comp_ratio",
        enabled = config.compressorEnabled,
      )
      HorizontalControlSliderWithSteppers(
        label = "Makeup Gain",
        valueText = "+${"%.1f".format(config.compressorMakeupDb)} dB",
        value = config.compressorMakeupDb,
        min = 0f,
        max = 12f,
        step = 0.5f,
        onValueChange = viewModel::setCompressorMakeup,
        tagPrefix = "fx_comp_makeup",
        enabled = config.compressorEnabled,
      )
    }

    EffectCard(
      title = "Brickwall Limiter",
      subtitle = "GR: -${"%.1f".format(meters.limiterGainReductionDb)} dB • Clip protection",
      checked = config.limiterEnabled,
      onCheckedChange = { viewModel.toggleLimiter() },
      switchTag = "fx_limiter_switch",
    ) {
      HorizontalControlSliderWithSteppers(
        label = "Ceiling",
        valueText = "${"%.1f".format(config.limiterCeilingDb)} dBFS",
        value = config.limiterCeilingDb,
        min = -6f,
        max = 0f,
        step = 0.1f,
        onValueChange = viewModel::setLimiterCeiling,
        tagPrefix = "fx_limiter_ceiling",
        enabled = config.limiterEnabled,
      )
    }

    Spacer(modifier = Modifier.height(8.dp))
  }
}

@Composable
private fun EffectCard(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  switchTag: String,
  content: @Composable () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.testTag(switchTag),
      )
    }
    content()
  }
}
