package com.jequ.equaliser.ui.equalizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.DspFrequencyResponse
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FrequencyTables

/**
 * Real-time mini frequency response graph positioned directly above the Graphic EQ sliders.
 * - Logarithmic 20 Hz .. 20 kHz scale with 0 dB reference line
 * - Combined active filter curve evaluated analytically from DSP filters
 * - Band dots for ALL bands (3, 10, or all 31 bands simultaneously without cropping)
 * - In 31-Band mode, renders a visible viewport bracket showing which 10 sliders are visible below.
 */
@Composable
fun MiniFrequencyGraph(
  config: DspConfig,
  visibleFirstIndex31: Int,
  visibleLastIndex31: Int,
  modifier: Modifier = Modifier,
) {
  val sampleFreqs = remember { DspFrequencyResponse.logFrequencies(points = 120) }
  val curveDb = remember(config) {
    DspFrequencyResponse.evaluateCurveDb(config, sampleFreqs, includePreampAndHeadroom = false)
  }

  val bandFreqs = when (config.eqMode) {
    EqMode.THREE_BAND -> FrequencyTables.BANDS_3_FREQS
    EqMode.TEN_BAND -> FrequencyTables.BANDS_10_FREQS
    EqMode.THIRTY_ONE_BAND -> FrequencyTables.BANDS_31_FREQS
    EqMode.PARAMETRIC -> config.parametricBands.map { it.frequencyHz }.toFloatArray()
  }
  val bandGains = when (config.eqMode) {
    EqMode.THREE_BAND -> config.bands3
    EqMode.TEN_BAND -> config.bands10
    EqMode.THIRTY_ONE_BAND -> config.bands31
    EqMode.PARAMETRIC -> config.parametricBands.map { it.gainDb }
  }

  val primaryColor = MaterialTheme.colorScheme.primary
  val secondaryColor = MaterialTheme.colorScheme.secondary
  val surfaceBg = MaterialTheme.colorScheme.surface
  val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
  val zeroLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(86.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(surfaceBg)
      .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
      .testTag("mini_frequency_graph"),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
      val w = size.width
      val h = size.height
      val minDb = -14f
      val maxDb = 14f

      fun dbToY(db: Float): Float {
        val norm = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
        return h * (1f - norm)
      }

      // Logarithmic vertical grid lines
      listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f).forEach { f ->
        val x = DspFrequencyResponse.freqToNormalizedX(f) * w
        drawLine(
          color = gridColor,
          start = Offset(x, 0f),
          end = Offset(x, h),
          strokeWidth = 0.8.dp.toPx(),
        )
      }

      // +6dB, 0dB, -6dB reference lines
      val zeroY = dbToY(0f)
      drawLine(
        color = zeroLineColor,
        start = Offset(0f, zeroY),
        end = Offset(w, zeroY),
        strokeWidth = 1.2.dp.toPx(),
      )
      listOf(-6f, 6f).forEach { refDb ->
        val y = dbToY(refDb)
        drawLine(
          color = gridColor,
          start = Offset(0f, y),
          end = Offset(w, y),
          strokeWidth = 0.7.dp.toPx(),
        )
      }

      // 31-Band visible slider window indicator
      if (config.eqMode == EqMode.THIRTY_ONE_BAND) {
        val firstIdx = visibleFirstIndex31.coerceIn(0, 30)
        val lastIdx = visibleLastIndex31.coerceIn(firstIdx, 30)
        val xStart = (DspFrequencyResponse.freqToNormalizedX(FrequencyTables.BANDS_31_FREQS[firstIdx]) * w - 4.dp.toPx())
          .coerceAtLeast(0f)
        val xEnd = (DspFrequencyResponse.freqToNormalizedX(FrequencyTables.BANDS_31_FREQS[lastIdx]) * w + 4.dp.toPx())
          .coerceAtMost(w)
        drawRoundRect(
          color = primaryColor.copy(alpha = 0.14f),
          topLeft = Offset(xStart, 0f),
          size = Size((xEnd - xStart).coerceAtLeast(8.dp.toPx()), h),
          cornerRadius = CornerRadius(4.dp.toPx()),
        )
        drawRoundRect(
          color = primaryColor.copy(alpha = 0.55f),
          topLeft = Offset(xStart, 0f),
          size = Size((xEnd - xStart).coerceAtLeast(8.dp.toPx()), h),
          cornerRadius = CornerRadius(4.dp.toPx()),
          style = Stroke(width = 1.dp.toPx()),
        )
      }

      // Combined frequency response curve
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
        path = fillPath,
        brush = Brush.verticalGradient(
          colors = listOf(primaryColor.copy(alpha = 0.30f), primaryColor.copy(alpha = 0.03f)),
        ),
      )

      drawPath(
        path = strokePath,
        color = if (config.masterEnabled) primaryColor else primaryColor.copy(alpha = 0.4f),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
      )

      // Band nodes for ALL bands (3, 10, or all 31)
      bandFreqs.forEachIndexed { idx, freq ->
        val gain = bandGains.getOrElse(idx) { 0f }
        val x = DspFrequencyResponse.freqToNormalizedX(freq) * w
        val y = dbToY(gain)
        val inViewport = config.eqMode != EqMode.THIRTY_ONE_BAND ||
          (idx in visibleFirstIndex31..visibleLastIndex31)
        val dotRadius = when {
          config.eqMode == EqMode.THIRTY_ONE_BAND -> if (inViewport) 3.0.dp.toPx() else 2.1.dp.toPx()
          else -> 3.6.dp.toPx()
        }
        drawCircle(
          color = if (inViewport) secondaryColor else primaryColor.copy(alpha = 0.5f),
          radius = dotRadius,
          center = Offset(x, y),
        )
      }
    }

    Text(
      text = "20Hz–20kHz • ${config.eqMode.label}",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(end = 8.dp, top = 3.dp),
    )
  }
}
