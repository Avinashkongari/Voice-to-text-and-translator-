package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.domain.logic.PermissionSnapshot
import com.example.domain.model.OfflineModelStatus
import com.example.domain.model.SpeechEngineMode
import com.example.domain.model.SpeechLanguage
import com.example.domain.model.ThemePreference
import com.example.domain.model.TranslationLanguage
import com.example.domain.model.UserSettings
import com.example.ui.components.AxionSelectorChip

@Composable
fun SettingsScreen(
    settings: UserSettings,
    permissions: PermissionSnapshot,
    offlineModels: List<OfflineModelStatus>,
    speechPackStatus: String?,
    onSelectSpeechLanguage: (SpeechLanguage) -> Unit,
    onSelectSpeechEngine: (SpeechEngineMode) -> Unit,
    onSelectTargetLanguage: (TranslationLanguage) -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onDownloadTranslationModel: (TranslationLanguage) -> Unit,
    onDeleteTranslationModel: (TranslationLanguage) -> Unit,
    onDownloadOfflineSpeechPack: (SpeechLanguage) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onClearTranslationHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = "Offline models, speech engines, theme & privacy",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Theme Selection
        item {
            SettingsCard(title = "Appearance") {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemePreference.entries.forEachIndexed { idx, pref ->
                        SegmentedButton(
                            selected = settings.themePreference == pref,
                            onClick = { onSelectTheme(pref) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = ThemePreference.entries.size
                            ),
                            modifier = Modifier.testTag("theme_${pref.name.lowercase()}")
                        ) {
                            Text(pref.label)
                        }
                    }
                }
            }
        }

        // Defaults: Speech Language, Engine, Target Translation Language
        item {
            SettingsCard(title = "Language & Speech Engine") {
                AxionSelectorChip(
                    label = "DEFAULT SPEECH LANGUAGE",
                    selectedText = settings.defaultSpeechLanguage.displayName,
                    options = SpeechLanguage.entries,
                    optionLabel = { it.displayName },
                    optionSubtitle = { it.subtitle },
                    onSelected = onSelectSpeechLanguage,
                    testTag = "settings_speech_lang"
                )
                Spacer(modifier = Modifier.height(10.dp))
                AxionSelectorChip(
                    label = "DEFAULT TRANSLATION TARGET",
                    selectedText = "${settings.defaultTargetLanguage.displayName} (${settings.defaultTargetLanguage.nativeLabel})",
                    options = TranslationLanguage.targetOptions,
                    optionLabel = { "${it.displayName} (${it.nativeLabel})" },
                    onSelected = onSelectTargetLanguage,
                    testTag = "settings_target_lang"
                )
                Spacer(modifier = Modifier.height(10.dp))
                AxionSelectorChip(
                    label = "SPEECH RECOGNITION ENGINE",
                    selectedText = settings.speechEngineMode.title,
                    options = SpeechEngineMode.entries,
                    optionLabel = { it.title },
                    optionSubtitle = { it.description },
                    onSelected = onSelectSpeechEngine,
                    testTag = "settings_speech_engine"
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onDownloadOfflineSpeechPack(SpeechLanguage.HINDI) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("download_hindi_speech_pack")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("HI Speech Pack")
                    }
                    OutlinedButton(
                        onClick = { onDownloadOfflineSpeechPack(SpeechLanguage.ENGLISH_IN) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("download_english_speech_pack")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("EN-IN Speech Pack")
                    }
                }
                if (speechPackStatus != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = speechPackStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Background Recording & Battery Guidance
        item {
            SettingsCard(title = "Background Recording & Battery") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Keep Screen Awake While Recording", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Helps prevent OEM background throttling during long sessions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.keepScreenOnWhileRecording,
                        onCheckedChange = onToggleKeepScreenOn,
                        modifier = Modifier.testTag("keep_screen_on_switch")
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Android manages background services strictly to conserve battery. AXION runs a visible foreground microphone notification during recording, but aggressive OEM battery savers may still interrupt unlimited background sessions. Set AXION to Unrestricted in battery settings for best reliability.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = onOpenBatterySettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("battery_optimization_button")
                ) {
                    Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (permissions.isIgnoringBatteryOptimizations) {
                            "Battery Optimization Unrestricted ✓"
                        } else {
                            "Open Battery Optimization Settings"
                        }
                    )
                }
            }
        }

        // ML Kit Offline Translation Models Header
        item {
            Column {
                Text(
                    text = "Offline Translation Models (ML Kit)",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "Each model uses ~30 MB of local storage. Once installed, screen & text translation works 100% offline with zero API keys.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(offlineModels, key = { it.language.name }) { model ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${model.language.displayName} (${model.language.nativeLabel})",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = when {
                                model.isDownloading -> "Downloading (~${model.estimatedSizeMb} MB)…"
                                model.isDownloaded -> "Installed offline (~${model.estimatedSizeMb} MB)"
                                else -> "Not downloaded (~${model.estimatedSizeMb} MB)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (model.isDownloaded) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    when {
                        model.isDownloading -> {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                        model.isDownloaded -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Installed",
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                IconButton(
                                    onClick = { onDeleteTranslationModel(model.language) },
                                    modifier = Modifier.testTag("delete_model_${model.language.shortCode}")
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Remove ${model.language.displayName} model",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                        else -> {
                            FilledTonalButton(
                                onClick = { onDownloadTranslationModel(model.language) },
                                modifier = Modifier.testTag("download_model_${model.language.shortCode}")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Get")
                            }
                        }
                    }
                }
            }
        }

        // Privacy & Data Controls
        item {
            SettingsCard(title = "Privacy & Local Data") {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "• Notes are stored locally in Room SQLite and never uploaded automatically.\n• No background recording without an active notification.\n• Screen capture occurs strictly when you tap the floating bubble.\n• Protected/FLAG_SECURE apps are respected and never bypassed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onClearTranslationHistory,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_clear_history_button")
                ) {
                    Text("Clear Translation History & Cache")
                }
            }
        }

        // App Information
        item {
            SettingsCard(title = "Application Info") {
                Text(
                    text = "AXION Voice & Screen Translator",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Package: ${BuildConfig.APPLICATION_ID}\nVersion: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\nOCR & Translation: Google ML Kit On-Device (Free, No Paid API)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}
