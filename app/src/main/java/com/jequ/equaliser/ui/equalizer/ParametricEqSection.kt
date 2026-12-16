package com.jequ.equaliser.ui.equalizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.DspFrequencyResponse
import com.jequ.equaliser.audio.dsp.FilterType
import com.jequ.equaliser.audio.dsp.FrequencyTables
import com.jequ.equaliser.ui.components.HorizontalControlSliderWithSteppers
import kotlin.math.hypot
import kotlin.math.ln

@Composable
fun ParametricEqSection(
  config: DspConfig,
  selectedIndex: Int,
  onSelectBand: (Int) -> Unit,
  onUpdateBand: (index: Int, freq: Float?, gain: Float?, q: Float?, type: FilterType?, enabled: Boolean?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val bands = config.parametricBands.take(10)
  val selectedBand = bands.getOrElse(selectedIndex) { bands.first() }
  val sampleFreqs = remember { DspFrequencyResponse.logFrequencies(points = 140) }
  val curveDb = remember(config) {
    DspFrequencyResponse.evaluateCurveDb(config, sampleFreqs, includePreampAndHeadroom = false)
  }

  val currentSelectedIdx by rememberUpdatedState(selectedIndex)
  val currentBands by rememberUpdatedState(bands)
  val currentOnSelect by rememberUpdatedState(onSelectBand)
  val currentOnUpdate by rememberUpdatedState(onUpdateBand)

  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
  val zeroColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
  val stepGain = if (config.precisionMode) 0.1f else 0.5f

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Interactive Parametric Response Canvas
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(168.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
        .testTag("parametric_graph")
        .pointerInput(Unit) {
          detectTapGestures { offset ->
            val w = size.width.toFloat().coerceAtLeast(1f)
            val h = size.height.toFloat().coerceAtLeast(1f)
            var nearestIdx = currentSelectedIdx
            var nearestDist = Float.MAX_VALUE
            currentBands.forEachIndexed { idx, band ->
              val bx = DspFrequencyResponse.freqToNormalizedX(band.frequencyHz) * w
              val by = h * (1f - ((band.gainDb - DspConfig.EQ_MIN_DB) / (DspConfig.EQ_MAX_DB - DspConfig.EQ_MIN_DB)))
              val d = hypot(offset.x - bx, offset.y - by)
              if (d < nearestDist) {
                nearestDist = d
                nearestIdx = idx
              }
            }
            if (nearestDist < 54f) {
              currentOnSelect(nearestIdx)
            } else {
              val freq = DspFrequencyResponse.normalizedXToFreq((offset.x / w).coerceIn(0f, 1f))
              val gain = (DspConfig.EQ_MIN_DB + (1f - (offset.y / h).coerceIn(0f, 1f)) * (DspConfig.EQ_MAX_DB - DspConfig.EQ_MIN_DB))
              currentOnUpdate(currentSelectedIdx, freq, gain, null, null, null)
            }
          }
        }
        .pointerInput(Unit) {
          detectDragGestures { change, _ ->
            change.consume()
            val w = size.width.toFloat().coerceAtLeast(1f)
            val h = size.height.toFloat().coerceAtLeast(1f)
            val xNorm = (change.position.x / w).coerceIn(0f, 1f)
            val yNorm = (1f - (change.position.y / h)).coerceIn(0f, 1f)
            val freq = DspFrequencyResponse.normalizedXToFreq(xNorm)
            val gain = DspConfig.EQ_MIN_DB + yNorm * (DspConfig.EQ_MAX_DB - DspConfig.EQ_MIN_DB)
            currentOnUpdate(currentSelectedIdx, freq, gain, null, null, null)
          }
        },
    ) {
      Canvas(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 10.dp, vertical = 10.dp),
      ) {
        val w = size.width
        val h = size.height
        fun dbToY(db: Float): Float {
          val n = ((db - DspConfig.EQ_MIN_DB) / (DspConfig.EQ_MAX_DB - DspConfig.EQ_MIN_DB)).coerceIn(0f, 1f)
          return h * (1f - n)
        }

        listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f).forEach { f ->
          val x = DspFrequencyResponse.freqToNormalizedX(f) * w
          drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 0.8.dp.toPx())
        }
        val zeroY = dbToY(0f)
        drawLine(zeroColor, Offset(0f, zeroY), Offset(w, zeroY), strokeWidth = 1.2.dp.toPx())

        val strokePath = Path()
        val fillPath = Path()
        for (i in sampleFreqs.indices) {
          val x = DspFrequencyResponse.freqToNormalizedX(sampleFreqs[i]) * w
          val y = dbToY(curveDb[i])
          if (i == 0) {
            strokePath.moveTo(x, y)
            fillPath.moveTo(x, zeroY)
            fillPath.lineTo(x, y)
          } else {
            strokePath.lineTo(x, y)
            fillPath.lineTo(x, y)
          }
        }
        fillPath.lineTo(w, zeroY)
        fillPath.close()

        drawPath(
          fillPath,
          Brush.verticalGradient(listOf(primary.copy(alpha = 0.30f), primary.copy(alpha = 0.03f))),
        )
        drawPath(
          strokePath,
          color = primary,
          style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        bands.forEachIndexed { idx, band ->
          val x = DspFrequencyResponse.freqToNormalizedX(band.frequencyHz) * w
          val y = dbToY(band.gainDb)
          val isSel = idx == selectedIndex
          val color = when {
            !band.enabled -> gridColor
            isSel -> secondary
            else -> primary
          }
          drawCircle(color = color, radius = if (isSel) 7.dp.toPx() else 4.5.dp.toPx(), center = Offset(x, y))
          if (isSel) {
            drawCircle(
              color = color.copy(alpha = 0.35f),
              radius = 12.dp.toPx(),
              center = Offset(x, y),
              style = Stroke(width = 1.5.dp.toPx()),
            )
          }
        }
      }

      Text(
        text = "Drag point to tune Freq & Gain",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
          .align(Alignment.TopStart)
          .padding(8.dp),
      )
    }

    // Band selector chips 1..10
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      bands.forEachIndexed { idx, band ->
        val isSel = idx == selectedIndex
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
              when {
                isSel -> primary.copy(alpha = 0.22f)
                band.enabled -> MaterialTheme.colorScheme.surfaceVariant
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
              }
            )
            .border(
              1.dp,
              if (isSel) primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
              RoundedCornerShape(10.dp),
            )
            .clickable { onSelectBand(idx) }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("parametric_band_chip_$idx"),
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = "F${idx + 1}",
              style = MaterialTheme.typography.labelSmall,
              color = if (isSel) primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "${FrequencyTables.formatFrequency(band.frequencyHz)}Hz",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // Selected Parametric Filter Editor Card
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
        Text(
          text = "Filter ${selectedIndex + 1} (${selectedBand.filterType.displayName})",
          style = MaterialTheme.typography.titleSmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = if (selectedBand.enabled) "Active" else "Bypassed",
            style = MaterialTheme.typography.labelSmall,
            color = if (selectedBand.enabled) primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Switch(
            checked = selectedBand.enabled,
            onCheckedChange = { onUpdateBand(selectedIndex, null, null, null, null, it) },
            modifier = Modifier.testTag("parametric_enable_switch"),
          )
        }
      }

      // Filter Type chips
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FilterType.entries.forEach { type ->
          FilterChip(
            selected = selectedBand.filterType == type,
            onClick = { onUpdateBand(selectedIndex, null, null, null, type, null) },
            label = { Text(type.displayName, style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("parametric_type_${type.name.lowercase()}"),
          )
        }
      }

      // Logarithmic frequency slider (mapped 0..1 for smooth log tuning)
      val logPos = DspFrequencyResponse.freqToNormalizedX(selectedBand.frequencyHz)
      HorizontalControlSliderWithSteppers(
        label = "Frequency",
        valueText = "${selectedBand.frequencyHz.toInt()} Hz",
        value = logPos,
        min = 0f,
        max = 1f,
        step = 0.01f,
        onValueChange = { pos ->
          val hz = DspFrequencyResponse.normalizedXToFreq(pos)
          onUpdateBand(selectedIndex, hz, null, null, null, null)
        },
        tagPrefix = "parametric_freq",
        enabled = selectedBand.enabled,
      )

      val gainSupportsFilter = selectedBand.filterType == FilterType.PEAK ||
        selectedBand.filterType == FilterType.LOW_SHELF ||
        selectedBand.filterType == FilterType.HIGH_SHELF

      HorizontalControlSliderWithSteppers(
        label = "Gain",
        valueText = "${if (selectedBand.gainDb >= 0) "+" else ""}${"%.1f".format(selectedBand.gainDb)} dB",
        value = selectedBand.gainDb,
        min = DspConfig.EQ_MIN_DB,
        max = DspConfig.EQ_MAX_DB,
        step = stepGain,
        onValueChange = { g -> onUpdateBand(selectedIndex, null, g, null, null, null) },
        tagPrefix = "parametric_gain",
        enabled = selectedBand.enabled && gainSupportsFilter,
      )

      HorizontalControlSliderWithSteppers(
        label = "Q Factor",
        valueText = "%.2f".format(selectedBand.qFactor),
        value = selectedBand.qFactor,
        min = 0.1f,
        max = 16f,
        step = 0.1f,
        onValueChange = { q -> onUpdateBand(selectedIndex, null, null, q, null, null) },
        tagPrefix = "parametric_q",
        enabled = selectedBand.enabled,
      )
    }

    Spacer(modifier = Modifier.height(6.dp))
  }
}
