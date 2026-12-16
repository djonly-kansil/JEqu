package com.jequ.equaliser.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.round

/**
 * Repeatable +/- stepper button supporting single tap (1 step) and press-and-hold repeat.
 */
@Composable
fun StepperButton(
  icon: ImageVector,
  contentDescription: String,
  enabled: Boolean,
  onStep: () -> Unit,
  modifier: Modifier = Modifier,
  buttonWidth: Dp = 30.dp,
  buttonHeight: Dp = 28.dp,
) {
  val currentOnStep by rememberUpdatedState(onStep)
  val currentEnabled by rememberUpdatedState(enabled)
  val scope = rememberCoroutineScope()
  val interactionSource = remember { MutableInteractionSource() }
  val shape = RoundedCornerShape(7.dp)

  val bg = if (enabled) {
    MaterialTheme.colorScheme.surfaceVariant
  } else {
    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
  }
  val fg = if (enabled) {
    MaterialTheme.colorScheme.primary
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
  }

  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .size(width = buttonWidth, height = buttonHeight)
      .clip(shape)
      .background(bg)
      .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = if (enabled) 0.7f else 0.2f), shape)
      .indication(interactionSource, ripple(bounded = true))
      .semantics {
        this.contentDescription = contentDescription
        this.role = Role.Button
      }
      .pointerInput(Unit) {
        detectTapGestures(
          onPress = {
            if (!currentEnabled) return@detectTapGestures
            currentOnStep()
            val repeatJob = scope.launch {
              delay(320L)
              while (currentEnabled) {
                currentOnStep()
                delay(75L)
              }
            }
            tryAwaitRelease()
            repeatJob.cancel()
          },
        )
      },
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = fg,
      modifier = Modifier.size(16.dp),
    )
  }
}

/**
 * Vertical Graphic EQ fader with (+) above, tactile vertical slider in middle, (-) below,
 * live numeric gain readout, and frequency label.
 */
@Composable
fun VerticalEqSliderWithSteppers(
  label: String,
  valueDb: Float,
  minDb: Float,
  maxDb: Float,
  stepDb: Float,
  onValueChange: (Float) -> Unit,
  tagPrefix: String,
  modifier: Modifier = Modifier,
  compact: Boolean = false,
) {
  val currentValue by rememberUpdatedState(valueDb)
  val currentOnChange by rememberUpdatedState(onValueChange)
  val canIncrement = valueDb < maxDb - 0.001f
  val canDecrement = valueDb > minDb + 0.001f

  val primaryColor = MaterialTheme.colorScheme.primary
  val trackBgColor = MaterialTheme.colorScheme.surfaceVariant
  val zeroLineColor = MaterialTheme.colorScheme.outline
  val thumbRingColor = MaterialTheme.colorScheme.onPrimary

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = modifier.padding(horizontal = 1.dp),
  ) {
    val formatted = when {
      abs(valueDb) < 0.05f -> "0.0"
      valueDb > 0f -> "+${"%.1f".format(valueDb)}"
      else -> "%.1f".format(valueDb)
    }

    Text(
      text = formatted,
      style = MaterialTheme.typography.labelSmall.copy(
        fontSize = if (compact) 9.sp else 10.sp,
      ),
      color = if (abs(valueDb) >= 0.05f) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      softWrap = false,
      textAlign = TextAlign.Center,
      modifier = Modifier.testTag("${tagPrefix}_value"),
    )

    Spacer(modifier = Modifier.height(3.dp))

    StepperButton(
      icon = Icons.Rounded.Add,
      contentDescription = "Increase $label by $stepDb dB",
      enabled = canIncrement,
      onStep = {
        val next = quantize((currentValue + stepDb).coerceIn(minDb, maxDb), stepDb)
        currentOnChange(next)
      },
      buttonWidth = if (compact) 26.dp else 30.dp,
      buttonHeight = if (compact) 24.dp else 28.dp,
      modifier = Modifier.testTag("${tagPrefix}_plus"),
    )

    // Custom vertical slider track & thumb
    var dragRatio by remember { mutableFloatStateOf(0f) }
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(vertical = 4.dp)
        .testTag("${tagPrefix}_slider")
        .pointerInput(minDb, maxDb, stepDb) {
          detectTapGestures { offset ->
            val h = size.height.toFloat().coerceAtLeast(1f)
            val norm = (1f - (offset.y / h)).coerceIn(0f, 1f)
            val raw = minDb + norm * (maxDb - minDb)
            currentOnChange(quantize(raw, stepDb).coerceIn(minDb, maxDb))
          }
        }
        .pointerInput(minDb, maxDb, stepDb) {
          detectVerticalDragGestures(
            onDragStart = { startOffset ->
              val h = size.height.toFloat().coerceAtLeast(1f)
              dragRatio = (1f - (startOffset.y / h)).coerceIn(0f, 1f)
            },
            onVerticalDrag = { change, dragAmount ->
              change.consume()
              val h = size.height.toFloat().coerceAtLeast(1f)
              dragRatio = (dragRatio - (dragAmount / h)).coerceIn(0f, 1f)
              val raw = minDb + dragRatio * (maxDb - minDb)
              currentOnChange(quantize(raw, stepDb).coerceIn(minDb, maxDb))
            },
          )
        },
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val trackW = 5.dp.toPx()
        val padY = 10.dp.toPx()
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
        val cx = size.width / 2f
        val zeroY = padY + usableH * (1f - (0f - minDb) / (maxDb - minDb))
        val norm = ((valueDb - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
        val thumbY = padY + usableH * (1f - norm)

        // Background track
        drawRoundRect(
          color = trackBgColor,
          topLeft = Offset(cx - trackW / 2f, padY),
          size = Size(trackW, usableH),
          cornerRadius = CornerRadius(trackW / 2f),
        )

        // 0 dB tick
        drawLine(
          color = zeroLineColor,
          start = Offset(cx - 10.dp.toPx(), zeroY),
          end = Offset(cx + 10.dp.toPx(), zeroY),
          strokeWidth = 1.2.dp.toPx(),
        )

        // Active fill from 0 dB line to thumb
        val fillTop = minOf(zeroY, thumbY)
        val fillHeight = abs(thumbY - zeroY)
        if (fillHeight > 0.5f) {
          drawRoundRect(
            color = primaryColor,
            topLeft = Offset(cx - trackW / 2f, fillTop),
            size = Size(trackW, fillHeight),
            cornerRadius = CornerRadius(trackW / 2f),
          )
        }

        // Thumb cap
        val thumbRadius = 8.dp.toPx()
        drawCircle(
          color = primaryColor,
          radius = thumbRadius,
          center = Offset(cx, thumbY),
        )
        drawCircle(
          color = thumbRingColor,
          radius = 3.dp.toPx(),
          center = Offset(cx, thumbY),
        )
      }
    }

    StepperButton(
      icon = Icons.Rounded.Remove,
      contentDescription = "Decrease $label by $stepDb dB",
      enabled = canDecrement,
      onStep = {
        val next = quantize((currentValue - stepDb).coerceIn(minDb, maxDb), stepDb)
        currentOnChange(next)
      },
      buttonWidth = if (compact) 26.dp else 30.dp,
      buttonHeight = if (compact) 24.dp else 28.dp,
      modifier = Modifier.testTag("${tagPrefix}_minus"),
    )

    Spacer(modifier = Modifier.height(3.dp))

    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(
        fontSize = if (compact) 8.5.sp else 9.5.sp,
      ),
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 2,
      lineHeight = 10.sp,
      textAlign = TextAlign.Center,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/**
 * Horizontal control slider with dedicated (-) and (+) stepper buttons and numeric readout.
 * Used for Preamp, Master Output Volume, Bass Boost, Treble Boost, Balance, Parametric controls, etc.
 */
@Composable
fun HorizontalControlSliderWithSteppers(
  label: String,
  valueText: String,
  value: Float,
  min: Float,
  max: Float,
  step: Float,
  onValueChange: (Float) -> Unit,
  tagPrefix: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  accentColor: Color = MaterialTheme.colorScheme.primary,
  subtitle: String? = null,
) {
  val currentValue by rememberUpdatedState(value)
  val currentOnChange by rememberUpdatedState(onValueChange)
  val canIncrement = enabled && value < max - (step * 0.1f)
  val canDecrement = enabled && value > min + (step * 0.1f)

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = label,
          style = MaterialTheme.typography.titleSmall,
          color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Text(
        text = valueText,
        style = MaterialTheme.typography.labelMedium,
        color = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("${tagPrefix}_value"),
      )
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      StepperButton(
        icon = Icons.Rounded.Remove,
        contentDescription = "Decrease $label",
        enabled = canDecrement,
        onStep = {
          val next = quantize((currentValue - step).coerceIn(min, max), step)
          currentOnChange(next)
        },
        buttonWidth = 34.dp,
        buttonHeight = 32.dp,
        modifier = Modifier.testTag("${tagPrefix}_minus"),
      )

      Slider(
        value = value.coerceIn(min, max),
        onValueChange = { raw ->
          currentOnChange(quantize(raw, step).coerceIn(min, max))
        },
        enabled = enabled,
        valueRange = min..max,
        colors = SliderDefaults.colors(
          thumbColor = accentColor,
          activeTrackColor = accentColor,
          inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        modifier = Modifier
          .weight(1f)
          .testTag("${tagPrefix}_slider"),
      )

      StepperButton(
        icon = Icons.Rounded.Add,
        contentDescription = "Increase $label",
        enabled = canIncrement,
        onStep = {
          val next = quantize((currentValue + step).coerceIn(min, max), step)
          currentOnChange(next)
        },
        buttonWidth = 34.dp,
        buttonHeight = 32.dp,
        modifier = Modifier.testTag("${tagPrefix}_plus"),
      )
    }
  }
}

fun quantize(value: Float, step: Float): Float {
  if (step <= 0f) return value
  return round(value / step) * step
}
