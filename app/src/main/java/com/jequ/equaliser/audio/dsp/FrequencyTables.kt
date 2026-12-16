package com.jequ.equaliser.audio.dsp

object FrequencyTables {
  val BANDS_3_FREQS = floatArrayOf(100f, 1000f, 8000f)
  val BANDS_3_LABELS = listOf("Low\nBass", "Mid\nVocal", "High\nTreble")
  val BANDS_3_SHORT_LABELS = listOf("Bass", "Vocal", "Treble")

  val BANDS_10_FREQS =
    floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
  val BANDS_10_LABELS =
    listOf("31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")

  val BANDS_31_FREQS = floatArrayOf(
    20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f,
    200f, 250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f,
    2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f,
    20000f,
  )
  val BANDS_31_LABELS = listOf(
    "20", "25", "31.5", "40", "50", "63", "80", "100", "125", "160",
    "200", "250", "315", "400", "500", "630", "800", "1K", "1.25K", "1.6K",
    "2K", "2.5K", "3.15K", "4K", "5K", "6.3K", "8K", "10K", "12.5K", "16K",
    "20K",
  )

  const val Q_3_BAND = 0.85f
  const val Q_10_BAND = 1.414f
  const val Q_31_BAND = 4.318f

  fun formatFrequency(freqHz: Float): String = when {
    freqHz >= 1000f -> {
      val k = freqHz / 1000f
      if (k == k.toInt().toFloat()) "${k.toInt()}K" else "${"%.2f".format(k).trimEnd('0').trimEnd('.')}K"
    }
    freqHz == freqHz.toInt().toFloat() -> "${freqHz.toInt()}"
    else -> "%.1f".format(freqHz)
  }
}
