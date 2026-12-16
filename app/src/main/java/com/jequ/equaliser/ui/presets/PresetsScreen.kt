package com.jequ.equaliser.ui.presets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jequ.equaliser.data.database.PresetEntity
import com.jequ.equaliser.data.repository.BuiltInPresets
import com.jequ.equaliser.ui.theme.AmberAccent

@Composable
fun PresetsScreen(
  viewModel: PresetsViewModel,
  modifier: Modifier = Modifier,
) {
  val allPresets by viewModel.presets.collectAsStateWithLifecycle()
  val activePresetName by viewModel.activePresetName.collectAsStateWithLifecycle()
  val filter by viewModel.filter.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

  val filtered = remember(allPresets, filter) {
    when (filter) {
      PresetFilter.ALL -> allPresets
      PresetFilter.FAVORITES -> allPresets.filter { it.isFavorite }
      PresetFilter.BUILT_IN -> allPresets.filter { it.isBuiltIn }
      PresetFilter.USER -> allPresets.filter { !it.isBuiltIn }
    }
  }

  var showSaveDialog by remember { mutableStateOf(false) }
  var editingPreset by remember { mutableStateOf<PresetEntity?>(null) }
  var exportTarget by remember { mutableStateOf<PresetEntity?>(null) }
  var showImportDialog by remember { mutableStateOf(false) }

  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current

  val exportFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json"),
  ) { uri ->
    val target = exportTarget
    if (uri != null && target != null) {
      val json = viewModel.exportPresetJson(target)
      runCatching {
        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
      }
      exportTarget = null
    }
  }

  val importFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      val raw = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
      }.getOrNull()
      if (!raw.isNullOrBlank()) {
        viewModel.importPresetJson(raw)
      }
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Presets", style = MaterialTheme.typography.headlineSmall)
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
          onClick = { viewModel.resetAllToFlat() },
          modifier = Modifier.testTag("preset_reset_flat"),
        ) {
          Text("Flat")
        }
        OutlinedButton(
          onClick = { showImportDialog = true },
          modifier = Modifier.testTag("preset_import_button"),
        ) {
          Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Import")
        }
        Button(
          onClick = { showSaveDialog = true },
          modifier = Modifier.testTag("preset_save_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Save")
        }
      }
    }

    if (feedback != null) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.primaryContainer)
          .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(feedback.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Text(
          "OK",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.clickable { viewModel.clearMessage() },
        )
      }
    }

    // Filter chips
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      PresetFilter.entries.forEach { f ->
        FilterChip(
          selected = filter == f,
          onClick = { viewModel.setFilter(f) },
          label = { Text(f.label) },
        )
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(filtered, key = { it.id }) { preset ->
        val isActive = preset.name == activePresetName
        val cfg = remember(preset.configJson) { BuiltInPresets.decodeConfig(preset.configJson) }
        PresetCard(
          preset = preset,
          isActive = isActive,
          bandPreview = cfg.bands10,
          onApply = { viewModel.applyPreset(preset) },
          onToggleFavorite = { viewModel.toggleFavorite(preset) },
          onEdit = { editingPreset = preset },
          onDuplicate = { viewModel.duplicatePreset(preset) },
          onExport = {
            exportTarget = preset
            clipboard.setText(AnnotatedString(viewModel.exportPresetJson(preset)))
            exportFileLauncher.launch("${preset.name.lowercase().replace(' ', '_')}.jequ.json")
          },
          onDeleteOrReset = {
            if (preset.isBuiltIn) viewModel.resetBuiltIn(preset) else viewModel.deletePreset(preset)
          },
        )
      }
    }
  }

  if (showSaveDialog) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showSaveDialog = false },
      title = { Text("Save Current EQ as Preset") },
      text = {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Preset Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("preset_name_input"),
        )
      },
      confirmButton = {
        Button(onClick = {
          viewModel.saveCurrentAsNew(name.ifBlank { "My Custom EQ" })
          showSaveDialog = false
        }) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
      },
    )
  }

  editingPreset?.let { target ->
    var newName by remember(target.id) { mutableStateOf(target.name) }
    AlertDialog(
      onDismissRequest = { editingPreset = null },
      title = { Text("Edit Preset") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "Updates \"${target.name}\" with the current active EQ & FX configuration.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text("Preset Name") },
            singleLine = true,
            enabled = !target.isBuiltIn,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(onClick = {
          viewModel.updatePresetWithCurrentConfig(target, newName)
          editingPreset = null
        }) { Text("Update") }
      },
      dismissButton = {
        TextButton(onClick = { editingPreset = null }) { Text("Cancel") }
      },
    )
  }

  if (showImportDialog) {
    var jsonInput by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showImportDialog = false },
      title = { Text("Import Preset") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = {
              showImportDialog = false
              importFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Choose .json File")
          }
          OutlinedTextField(
            value = jsonInput,
            onValueChange = { jsonInput = it },
            label = { Text("Or paste preset JSON") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = jsonInput.isNotBlank(),
          onClick = {
            viewModel.importPresetJson(jsonInput)
            showImportDialog = false
          },
        ) { Text("Import JSON") }
      },
      dismissButton = {
        TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun PresetCard(
  preset: PresetEntity,
  isActive: Boolean,
  bandPreview: List<Float>,
  onApply: () -> Unit,
  onToggleFavorite: () -> Unit,
  onEdit: () -> Unit,
  onDuplicate: () -> Unit,
  onExport: () -> Unit,
  onDeleteOrReset: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
      .border(
        1.dp,
        if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        RoundedCornerShape(14.dp),
      )
      .clickable(onClick = onApply)
      .padding(horizontal = 12.dp, vertical = 10.dp)
      .testTag("preset_card_${preset.name}"),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = preset.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = if (preset.isBuiltIn) "Built-in" else "User",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Mini 10-band bar signature preview
      Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(22.dp),
      ) {
        bandPreview.take(10).forEach { db ->
          val hNorm = ((db + 12f) / 24f).coerceIn(0.15f, 1f)
          Box(
            modifier = Modifier
              .size(width = 4.dp, height = (20f * hNorm).dp)
              .clip(RoundedCornerShape(2.dp))
              .background(if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)),
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(34.dp)) {
          Icon(
            imageVector = if (preset.isFavorite) Icons.Rounded.Star else Icons.Outlined.StarBorder,
            contentDescription = "Favorite",
            tint = if (preset.isFavorite) AmberAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
          Icon(Icons.Rounded.Edit, contentDescription = "Edit preset", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDuplicate, modifier = Modifier.size(34.dp)) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate preset", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onExport, modifier = Modifier.size(34.dp)) {
          Icon(Icons.Rounded.FileDownload, contentDescription = "Export preset", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDeleteOrReset, modifier = Modifier.size(34.dp)) {
          Icon(
            imageVector = if (preset.isBuiltIn) Icons.Rounded.Refresh else Icons.Rounded.Delete,
            contentDescription = if (preset.isBuiltIn) "Reset preset" else "Delete preset",
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Text(
        text = if (isActive) "ACTIVE" else "TAP TO APPLY",
        style = MaterialTheme.typography.labelSmall,
        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
