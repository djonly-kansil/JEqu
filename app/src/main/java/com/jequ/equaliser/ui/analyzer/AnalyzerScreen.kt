package com.jequ.equaliser.ui.analyzer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jequ.equaliser.audio.analyzer.AnalyzerFrame
import com.jequ.equaliser.audio.dsp.AnalyzerTab
import com.jequ.equaliser.audio.dsp.AudioMeterSnapshot
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.DspFrequencyResponse
import com.jequ.equaliser.audio.dsp.FftSizeOption
import com.jequ.equaliser.audio.dsp.SpectrumStyle
import com.jequ.equaliser.data.repository.AppSettings
import com.jequ.equaliser.ui.components.HorizontalControlSliderWithSteppers
import com.jequ.equaliser.ui.theme.MeterAmber
import com.jequ.equaliser.ui.theme.MeterClipRed
import com.jequ.equaliser.ui.theme.MeterGreen

@Composable
fun AnalyzerScreen(
  viewModel: AnalyzerViewModel,
  modifier: Modifier = Modifier,
) {
  val frame by viewModel.analyzerFrame.collectAsStateWithLifecycle()
  val meters by viewModel.meterSnapshot.collectAsStateWithLifecycle()
  val config by viewModel.dspConfig.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 12.dp, vertical = 8.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Text("Audio Analyzer", style = MaterialTheme.typography.headlineSmall)

    // 3 Visualizer Tabs: Spectrum | Frequency Response | Stereo VU
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
        .padding(3.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      AnalyzerTab.entries.forEach { tab ->
        val selected = tab == selectedTab
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
            .clickable { viewModel.selectTab(tab) }
            .padding(vertical = 8.dp)
            .testTag("analyzer_tab_${tab.name.lowercase()}"),
        ) {
          Text(
            text = tab.label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    when (selectedTab) {
      AnalyzerTab.SPECTRUM -> SpectrumAnalyzerCard(
        frame = frame,
        settings = settings,
        onStyleChange = viewModel::setSpectrumStyle,
        onFftSizeChange = viewModel::setFftSize,
        onSensitivityChange = viewModel::setSensitivity,
        onDecayChange = viewModel::setDecaySpeed,
        onTogglePeakHold = viewModel::togglePeakHold,
        onPlayTestNoise = viewModel::playTestNoise,
      )
      AnalyzerTab.RESPONSE -> FrequencyResponseCard(
        config = config,
        sampleRateHz = meters.sampleRateHz,
      )
      AnalyzerTab.VU_METER -> StereoVuMeterCard(meters = meters)
    }
  }
}

@Composable
private fun SpectrumAnalyzerCard(
  frame: AnalyzerFrame,
  settings: AppSettings,
  onStyleChange: (SpectrumStyle) -> Unit,
  onFftSizeChange: (FftSizeOption) -> Unit,
  onSensitivityChange: (Float) -> Unit,
  onDecayChange: (Float) -> Unit,
  onTogglePeakHold: () -> Unit,
  onPlayTestNoise: () -> Unit,
) {
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(230.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
        .testTag("spectrum_canvas"),
    ) {
      Canvas(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 12.dp, vertical = 14.dp),
      ) {
        val w = size.width
        val h = size.height

        // Gridlines
        listOf(0.25f, 0.5f, 0.75f).forEach { yFrac ->
          drawLine(gridColor, Offset(0f, h * yFrac), Offset(w, h * yFrac), strokeWidth = 0.8.dp.toPx())
        }
        listOf(31f, 125f, 500f, 1000f, 4000f, 16000f).forEach { f ->
          val x = DspFrequencyResponse.freqToNormalizedX(f) * w
          drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 0.8.dp.toPx())
        }

        val bands = frame.spectrumBands
        val peaks = frame.peakHoldBands
        val count = bands.size.coerceAtLeast(1)

        if (settings.analyzerStyle == SpectrumStyle.BARS) {
          val slotW = w / count
          val barW = (slotW * 0.68f).coerceAtLeast(2.dp.toPx())
          for (i in 0 until count) {
            val mag = bands[i].coerceIn(0f, 1f)
            val barH = mag * h
            val x = i * slotW + (slotW - barW) / 2f
            val color = when {
              mag > 0.85f -> MeterClipRed
              mag > 0.68f -> MeterAmber
              else -> primary
            }
            if (barH > 1f) {
              drawRoundRect(
                color = color,
                topLeft = Offset(x, h - barH),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(2.dp.toPx()),
              )
            }
            if (settings.analyzerPeakHold) {
              val pk = peaks[i].coerceIn(0f, 1f)
              val pkY = h - pk * h
              if (pk > 0.01f) {
                drawLine(
                  color = secondary,
                  start = Offset(x, pkY),
                  end = Offset(x + barW, pkY),
                  strokeWidth = 1.6.dp.toPx(),
                )
              }
            }
          }
        } else {
          val path = Path()
          val fill = Path()
          for (i in 0 until count) {
            val x = (i.toFloat() / (count - 1)) * w
            val y = h - bands[i].coerceIn(0f, 1f) * h
            if (i == 0) {
              path.moveTo(x, y)
              fill.moveTo(x, h)
              fill.lineTo(x, y)
            } else {
              path.lineTo(x, y)
              fill.lineTo(x, y)
            }
          }
          fill.lineTo(w, h)
          fill.close()
          drawPath(fill, Brush.verticalGradient(listOf(primary.copy(alpha = 0.32f), primary.copy(alpha = 0.02f))))
          drawPath(path, primary, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

          if (settings.analyzerPeakHold) {
            val peakPath = Path()
            for (i in 0 until count) {
              val x = (i.toFloat() / (count - 1)) * w
              val y = h - peaks[i].coerceIn(0f, 1f) * h
              if (i == 0) peakPath.moveTo(x, y) else peakPath.lineTo(x, y)
            }
            drawPath(peakPath, secondary.copy(alpha = 0.8f), style = Stroke(width = 1.2.dp.toPx()))
          }
        }
      }

      if (!frame.isReceivingSignal) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.align(Alignment.Center),
        ) {
          Text(
            text = "Internal DSP Tap Idle — Play audio or test signal",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(onClick = onPlayTestNoise, modifier = Modifier.testTag("analyzer_play_pink_noise")) {
            Text("Play Pink Noise")
          }
        }
      }

      Text(
        text = "FFT ${settings.analyzerFftSize.label} • ${frame.sampleRateHz / 1000.0}kHz • Internal PCM",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(8.dp),
      )
    }

    // Frequency Axis Labels
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      listOf("20Hz", "62Hz", "250Hz", "1kHz", "4kHz", "16kHz").forEach { lbl ->
        Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }

    // Controls Card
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
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SpectrumStyle.entries.forEach { st ->
            FilterChip(
              selected = settings.analyzerStyle == st,
              onClick = { onStyleChange(st) },
              label = { Text(st.label, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FftSizeOption.entries.forEach { sz ->
            FilterChip(
              selected = settings.analyzerFftSize == sz,
              onClick = { onFftSizeChange(sz) },
              label = { Text(sz.label, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Peak Hold", style = MaterialTheme.typography.titleSmall)
        Switch(checked = settings.analyzerPeakHold, onCheckedChange = { onTogglePeakHold() })
      }

      HorizontalControlSliderWithSteppers(
        label = "Sensitivity",
        valueText = "${"%.2f".format(settings.analyzerSensitivity)}x",
        value = settings.analyzerSensitivity,
        min = 0.4f,
        max = 2.5f,
        step = 0.1f,
        onValueChange = onSensitivityChange,
        tagPrefix = "analyzer_sensitivity",
      )

      HorizontalControlSliderWithSteppers(
        label = "Decay Speed",
        valueText = "${"%.2f".format(settings.analyzerDecaySpeed)}",
        value = settings.analyzerDecaySpeed,
        min = 0.05f,
        max = 0.70f,
        step = 0.05f,
        onValueChange = onDecayChange,
        tagPrefix = "analyzer_decay",
      )
    }
  }
}

@Composable
private fun FrequencyResponseCard(
  config: DspConfig,
  sampleRateHz: Int,
) {
  val freqs = remember { DspFrequencyResponse.logFrequencies(points = 160) }
  val eqCurve = remember(config, sampleRateHz) {
    DspFrequencyResponse.evaluateCurveDb(config, freqs, sampleRateHz.toDouble(), includePreampAndHeadroom = false)
  }
  val totalCurve = remember(config, sampleRateHz) {
    DspFrequencyResponse.evaluateCurveDb(config, freqs, sampleRateHz.toDouble(), includePreampAndHeadroom = true)
  }

  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
  val zeroColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(260.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
        .testTag("frequency_response_canvas"),
    ) {
      Canvas(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 12.dp, vertical = 14.dp),
      ) {
        val w = size.width
        val h = size.height
        val minDb = -18f
        val maxDb = 18f

        fun dbToY(db: Float): Float = h * (1f - ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f))

        listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f).forEach { f ->
          val x = DspFrequencyResponse.freqToNormalizedX(f) * w
          drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 0.8.dp.toPx())
        }
        listOf(-12f, -6f, 6f, 12f).forEach { db ->
          drawLine(gridColor, Offset(0f, dbToY(db)), Offset(w, dbToY(db)), strokeWidth = 0.8.dp.toPx())
        }
        val zeroY = dbToY(0f)
        drawLine(zeroColor, Offset(0f, zeroY), Offset(w, zeroY), strokeWidth = 1.4.dp.toPx())

        val eqPath = Path()
        val totalPath = Path()
        for (i in freqs.indices) {
          val x = DspFrequencyResponse.freqToNormalizedX(freqs[i]) * w
          val y1 = dbToY(eqCurve[i])
          val y2 = dbToY(totalCurve[i])
          if (i == 0) {
            eqPath.moveTo(x, y1)
            totalPath.moveTo(x, y2)
          } else {
            eqPath.lineTo(x, y1)
            totalPath.lineTo(x, y2)
          }
        }
        drawPath(eqPath, primary, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(totalPath, secondary.copy(alpha = 0.85f), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
      }

      Text(
        text = "Cyan: Filter Curve • Amber: With Preamp/Auto-Headroom",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
          .align(Alignment.TopStart)
          .padding(8.dp),
      )
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      listOf("20Hz", "62Hz", "250Hz", "1kHz", "4kHz", "20kHz").forEach { lbl ->
        Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

@Composable
private fun StereoVuMeterCard(meters: AudioMeterSnapshot) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
      .padding(14.dp)
      .testTag("stereo_vu_meter"),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Stereo Output VU & Peak", style = MaterialTheme.typography.titleMedium)
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(6.dp))
          .background(if (meters.isClipping) MeterClipRed else MaterialTheme.colorScheme.surfaceVariant)
          .padding(horizontal = 8.dp, vertical = 4.dp),
      ) {
        Text(
          text = if (meters.isClipping) "CLIPPING" else "HEADROOM OK",
          style = MaterialTheme.typography.labelSmall,
          color = if (meters.isClipping) Color.White else MeterGreen,
        )
      }
    }

    VuChannelRow(
      channel = "LEFT",
      rmsDb = meters.rmsLeftDb,
      peakDb = meters.outputPeakLeftDb,
    )
    VuChannelRow(
      channel = "RIGHT",
      rmsDb = meters.rmsRightDb,
      peakDb = meters.outputPeakRightDb,
    )

    Spacer(modifier = Modifier.height(4.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(
        text = "Auto Headroom: -${"%.1f".format(meters.autoHeadroomAttenuationDb)} dB",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "Comp GR: -${"%.1f".format(meters.compressorGainReductionDb)} dB | Lim GR: -${"%.1f".format(meters.limiterGainReductionDb)} dB",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun VuChannelRow(
  channel: String,
  rmsDb: Float,
  peakDb: Float,
) {
  val segments = 24
  val rmsNorm = ((rmsDb + 60f) / 60f).coerceIn(0f, 1f)
  val peakNorm = ((peakDb + 60f) / 60f).coerceIn(0f, 1f)
  val activeSegments = (rmsNorm * segments).toInt()
  val peakSegment = (peakNorm * segments).toInt().coerceIn(0, segments - 1)

  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(channel, style = MaterialTheme.typography.labelMedium)
      Text(
        text = "RMS ${if (rmsDb <= -85f) "-∞" else "%.1f".format(rmsDb)} dB  •  PK ${if (peakDb <= -85f) "-∞" else "%.1f".format(peakDb)} dB",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(16.dp),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      for (i in 0 until segments) {
        val ratio = i.toFloat() / segments
        val litColor = when {
          ratio > 0.85f -> MeterClipRed
          ratio > 0.65f -> MeterAmber
          else -> MeterGreen
        }
        val isLit = i < activeSegments || (peakNorm > 0.02f && i == peakSegment)
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(2.dp))
            .background(if (isLit) litColor else MaterialTheme.colorScheme.surfaceVariant),
        )
      }
    }
  }
}
