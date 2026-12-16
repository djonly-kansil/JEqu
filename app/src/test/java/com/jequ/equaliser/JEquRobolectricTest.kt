package com.jequ.equaliser

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.data.database.JEquDatabase
import com.jequ.equaliser.data.repository.BuiltInPresets
import com.jequ.equaliser.data.repository.JEquRepository
import com.jequ.equaliser.data.repository.SettingsDataStore
import com.jequ.equaliser.ui.theme.JEquTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Keep pinned to 36; Robolectric 4.16.1 does not support API 37
class JEquRobolectricTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `app name and package match JEqu specification`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("JEqu", context.getString(R.string.app_name))
    assertEquals("com.jequ.equaliser", context.packageName)
  }

  @Test
  fun `Room seeds all 16 built-in presets and persists user preset and backup restore`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, JEquDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    val repo = JEquRepository(db.jequDao(), SettingsDataStore(context))
    repo.ensureSeeded()

    val presets = repo.presetsFlow.first()
    assertEquals(16, presets.size)
    assertTrue(presets.any { it.name == "Flat" })
    assertTrue(presets.any { it.name == "Deep Bass" })
    assertTrue(presets.any { it.name == "Podcast" })

    val customCfg = DspConfig(
      eqMode = EqMode.THIRTY_ONE_BAND,
      bands31 = List(31) { 4.5f },
      preampDb = -2.5f,
      masterVolumePercent = 72,
    )
    repo.saveNewPreset("Studio Warm", customCfg)
    val afterSave = repo.presetsFlow.first()
    assertEquals(17, afterSave.size)
    val saved = afterSave.first { it.name == "Studio Warm" }
    val decoded = BuiltInPresets.decodeConfig(saved.configJson)
    assertEquals(EqMode.THIRTY_ONE_BAND, decoded.eqMode)
    assertEquals(4.5f, decoded.bands31[0], 0.01f)
    assertEquals(-2.5f, decoded.preampDb, 0.01f)
    assertEquals(72, decoded.masterVolumePercent)

    val backupJson = repo.exportFullBackupJson(customCfg)
    val restored = repo.importFullBackupJson(backupJson)
    assertTrue(restored.isSuccess)
    assertEquals(72, restored.getOrThrow().masterVolumePercent)
    db.close()
  }

  @Test
  fun `UI displays all 10-band sliders and + - buttons update state accurately`() {
    val app = ApplicationProvider.getApplicationContext<JEquApplication>()
    composeRule.setContent {
      JEquTheme {
        JEquRootApp(container = app.container, compactLayout = false)
      }
    }
    composeRule.waitForIdle()

    // Verify Mini Graph and all 10 sliders are displayed simultaneously
    composeRule.onNodeWithTag("mini_frequency_graph").assertIsDisplayed()
    for (i in 0..9) {
      composeRule.onNodeWithTag("eq10_band_${i}_slider").assertIsDisplayed()
    }

    // Tap + on band 0 (0.5 dB step)
    composeRule.onNodeWithTag("eq10_band_0_plus").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("eq10_band_0_value").assertTextContains("+0.5")

    // Enable precision mode (0.1 dB step) and tap +
    composeRule.onNodeWithTag("precision_mode_toggle").performClick()
    composeRule.onNodeWithTag("eq10_band_0_plus").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("eq10_band_0_value").assertTextContains("+0.6")

    // Preamp + and Master Volume - buttons
    composeRule.onNodeWithTag("preamp_plus").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("preamp_value").assertTextContains("+0.5 dB")

    composeRule.onNodeWithTag("master_volume_minus").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("master_volume_value").assertTextContains("84%")
  }

  @Test
  fun `31-band mode scrolls horizontally to band 30 while mini graph stays visible`() {
    val app = ApplicationProvider.getApplicationContext<JEquApplication>()
    composeRule.setContent {
      JEquTheme {
        JEquRootApp(container = app.container, compactLayout = false)
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("eq_tab_thirty_one").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("mini_frequency_graph").assertIsDisplayed()
    composeRule.onNodeWithTag("eq31_lazy_row").performScrollToIndex(30)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("eq31_band_30_plus").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("eq31_band_30_value").assertTextContains("+0.5")
  }

  @Test
  fun `bottom navigation switches across all 5 pages cleanly`() {
    val app = ApplicationProvider.getApplicationContext<JEquApplication>()
    composeRule.setContent {
      JEquTheme {
        JEquRootApp(container = app.container, compactLayout = false)
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("nav_analyzer").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("spectrum_canvas").assertIsDisplayed()

    composeRule.onNodeWithTag("nav_presets").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("preset_save_button").assertIsDisplayed()

    composeRule.onNodeWithTag("nav_output").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("auto_profile_switch").assertIsDisplayed()

    composeRule.onNodeWithTag("nav_settings").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("settings_open_permissions").assertIsDisplayed()
  }
}
