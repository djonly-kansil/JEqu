package com.jequ.equaliser

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.jequ.equaliser.data.repository.AppSettings
import com.jequ.equaliser.platform.service.JEquAudioService
import com.jequ.equaliser.ui.analyzer.AnalyzerScreen
import com.jequ.equaliser.ui.analyzer.AnalyzerViewModel
import com.jequ.equaliser.ui.equalizer.EqualizerScreen
import com.jequ.equaliser.ui.equalizer.EqualizerViewModel
import com.jequ.equaliser.ui.output.OutputScreen
import com.jequ.equaliser.ui.output.OutputViewModel
import com.jequ.equaliser.ui.presets.PresetsScreen
import com.jequ.equaliser.ui.presets.PresetsViewModel
import com.jequ.equaliser.ui.settings.SettingsScreen
import com.jequ.equaliser.ui.settings.SettingsViewModel
import com.jequ.equaliser.ui.theme.JEquTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object EqualizerRoute
@Serializable object AnalyzerRoute
@Serializable object PresetsRoute
@Serializable object OutputRoute
@Serializable object SettingsRoute

private data class NavDestinationItem(
  val label: String,
  val route: Any,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

class MainActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val container = (application as JEquApplication).container
    handleControlPanelIntent(intent, container)

    lifecycleScope.launch {
      val settings = container.repository.settingsFlow.first()
      if (settings.enableOnStartup) {
        JEquAudioService.start(this@MainActivity)
      }
    }

    setContent {
      val settings by container.repository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
      JEquTheme(
        themeMode = settings.themeMode,
        accentTheme = settings.accentTheme,
      ) {
        JEquRootApp(
          container = container,
          compactLayout = settings.compactLayout,
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    val container = (application as JEquApplication).container
    handleControlPanelIntent(intent, container)
  }

  private fun handleControlPanelIntent(intent: Intent?, container: JEquContainer) {
    if (intent?.action == AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL) {
      val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
      val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME).orEmpty()
      if (sessionId > 0) {
        container.externalSessionController.onSessionOpened(sessionId, pkg, source = "ControlPanel")
      }
      JEquAudioService.start(this)
    }
  }
}

@Composable
fun JEquRootApp(
  container: JEquContainer,
  compactLayout: Boolean,
) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  var showPermissionsPage by rememberSaveable { mutableStateOf(false) }

  val eqVm: EqualizerViewModel = viewModel(factory = EqualizerViewModel.Factory(container))
  val analyzerVm: AnalyzerViewModel = viewModel(factory = AnalyzerViewModel.Factory(container))
  val presetsVm: PresetsViewModel = viewModel(factory = PresetsViewModel.Factory(container))
  val outputVm: OutputViewModel = viewModel(factory = OutputViewModel.Factory(container))
  val settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))

  val items = listOf(
    NavDestinationItem("Equalizer", EqualizerRoute, Icons.Rounded.Equalizer, Icons.Outlined.Equalizer, "nav_equalizer"),
    NavDestinationItem("Analyzer", AnalyzerRoute, Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq, "nav_analyzer"),
    NavDestinationItem("Presets", PresetsRoute, Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_presets"),
    NavDestinationItem("Output", OutputRoute, Icons.Rounded.Headphones, Icons.Outlined.Headphones, "nav_output"),
    NavDestinationItem("Settings", SettingsRoute, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings"),
  )

  fun navigateTo(route: Any) {
    showPermissionsPage = false
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) {
        saveState = true
      }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      containerColor = MaterialTheme.colorScheme.background,
      bottomBar = {
        if (!useRail) {
          NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
          ) {
            items.forEach { item ->
              val selected = backStackEntry?.destination?.hasRoute(item.route::class) == true
              NavigationBarItem(
                selected = selected,
                onClick = { navigateTo(item.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = item.label,
                  )
                },
                label = { Text(item.label, maxLines = 1) },
                modifier = Modifier.testTag(item.testTag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useRail) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
          ) {
            items.forEach { item ->
              val selected = backStackEntry?.destination?.hasRoute(item.route::class) == true
              NavigationRailItem(
                selected = selected,
                onClick = { navigateTo(item.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = item.label,
                  )
                },
                label = { Text(item.label) },
                modifier = Modifier.testTag(item.testTag),
              )
            }
          }
        }

        NavHost(
          navController = navController,
          startDestination = EqualizerRoute,
          modifier = Modifier.weight(1f).fillMaxSize(),
        ) {
          composable<EqualizerRoute> {
            EqualizerScreen(viewModel = eqVm, compactLayout = compactLayout)
          }
          composable<AnalyzerRoute> {
            AnalyzerScreen(viewModel = analyzerVm)
          }
          composable<PresetsRoute> {
            PresetsScreen(viewModel = presetsVm)
          }
          composable<OutputRoute> {
            OutputScreen(
              viewModel = outputVm,
              onOpenPermissions = {
                showPermissionsPage = true
                navController.navigate(SettingsRoute) {
                  popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                  launchSingleTop = true
                  restoreState = true
                }
              },
            )
          }
          composable<SettingsRoute> {
            SettingsScreen(
              viewModel = settingsVm,
              permissionManager = container.permissionManager,
              showPermissionsPage = showPermissionsPage,
              onShowPermissionsChange = { showPermissionsPage = it },
            )
          }
        }
      }
    }
  }
}
