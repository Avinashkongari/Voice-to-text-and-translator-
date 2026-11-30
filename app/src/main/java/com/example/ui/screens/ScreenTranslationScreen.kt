package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.TranslationRecordEntity
import com.example.domain.logic.PermissionSnapshot
import com.example.domain.model.OcrStatus
import com.example.domain.model.TranslationLanguage
import com.example.service.ScreenTranslationSessionState
import com.example.ui.components.AxionSelectorChip
import com.example.ui.components.ErrorBanner
import com.example.ui.components.PermissionCheckRow
import com.example.ui.components.StatusPill
import com.example.ui.viewmodel.QuickTranslateUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScreenTranslationScreen(
    screenState: ScreenTranslationSessionState,
    permissions: PermissionSnapshot,
    quickTranslate: QuickTranslateUiState,
    history: List<TranslationRecordEntity>,
    onToggleOverlay: (Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onTriggerCaptureNow: () -> Unit,
    onPickImageForOcr: () -> Unit,
    onSelectSourceLanguage: (TranslationLanguage) -> Unit,
    onSelectTargetLanguage: (TranslationLanguage) -> Unit,
    onQuickInputChange: (String) -> Unit,
    onRunQuickTranslate: () -> Unit,
    onSaveAsNote: (source: String, translated: String, targetCode: String) -> Unit,
    onDeleteHistoryRecord: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onCopiedNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Status Pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Screen Translation",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "ML Kit OCR + On-Device Translation",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    label = if (screenState.isOverlayServiceActive) "BUBBLE ACTIVE" else "BUBBLE OFF",
                    dotColor = if (screenState.isOverlayServiceActive) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    pulsing = screenState.isOverlayServiceActive
                )
            }
        }

        // Primary ON/OFF Switch Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (screenState.isOverlayServiceActive) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Layers,
                                contentDescription = "Floating bubble overlay",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Floating Translation Overlay",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Captures screen only when you explicitly tap the bubble.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = screenState.isOverlayServiceActive,
                            onCheckedChange = onToggleOverlay,
                            modifier = Modifier.testTag("screen_translation_toggle")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Source & Target Language Selectors
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AxionSelectorChip(
                            label = "SOURCE LANGUAGE",
                            selectedText = screenState.sourceLanguage.displayName,
                            options = TranslationLanguage.sourceOptions,
                            optionLabel = { "${it.displayName} (${it.nativeLabel})" },
                            onSelected = onSelectSourceLanguage,
                            testTag = "screen_source_lang_selector",
                            modifier = Modifier.weight(1f)
                        )
                        AxionSelectorChip(
                            label = "TARGET LANGUAGE",
                            selectedText = "${screenState.targetLanguage.displayName} (${screenState.targetLanguage.nativeLabel})",
                            options = TranslationLanguage.targetOptions,
                            optionLabel = { "${it.displayName} (${it.nativeLabel})" },
                            onSelected = onSelectTargetLanguage,
                            testTag = "screen_target_lang_selector",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Primary Start / Stop CTA + Repeat Capture
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!screenState.isOverlayServiceActive) {
                            Button(
                                onClick = { onToggleOverlay(true) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("start_screen_translation_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Start Screen Translation")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onTriggerCaptureNow,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("capture_now_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Translate Now")
                            }
                            Button(
                                onClick = { onToggleOverlay(false) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("stop_screen_translation_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Stop")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // OCR Status Line
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (screenState.ocrStatus == OcrStatus.CAPTURING ||
                            screenState.ocrStatus == OcrStatus.PROCESSING_OCR ||
                            screenState.ocrStatus == OcrStatus.TRANSLATING
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        }
                        Text(
                            text = "OCR Status: ${screenState.statusMessage}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Error Banner if any
        if (screenState.errorMessage != null) {
            item {
                ErrorBanner(message = screenState.errorMessage)
            }
        }

        // Permissions Checklist
        if (!permissions.hasOverlayPermission || !permissions.hasPostNotifications) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Overlay Permissions",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        PermissionCheckRow(
                            title = "Display Over Other Apps",
                            subtitle = "Required to render the draggable floating translation bubble.",
                            granted = permissions.hasOverlayPermission,
                            actionLabel = "Grant",
                            onActionClick = onRequestOverlayPermission,
                            testTag = "grant_overlay_permission_button"
                        )
                        PermissionCheckRow(
                            title = "Foreground Notifications",
                            subtitle = "Shows persistent Stop control while Screen Capture is active.",
                            granted = permissions.hasPostNotifications,
                            actionLabel = "Allow",
                            onActionClick = onRequestNotificationPermission,
                            testTag = "grant_notif_permission_button"
                        )
                    }
                }
            }
        }

        // Latest Screen / Image OCR Result Card
        if (screenState.lastTranslatedText.isNotBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Latest Translation (${screenState.lastDetectedLanguage} → ${screenState.targetLanguage.shortCode})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        copyToClipboard(context, screenState.lastTranslatedText)
                                        onCopiedNotice("Translated text copied.")
                                    },
                                    modifier = Modifier.testTag("copy_latest_translation_button")
                                ) {
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = "Copy translation",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onSaveAsNote(
                                            screenState.lastDetectedText,
                                            screenState.lastTranslatedText,
                                            screenState.targetLanguage.shortCode
                                        )
                                    },
                                    modifier = Modifier.testTag("save_latest_translation_button")
                                ) {
                                    Icon(
                                        Icons.Filled.BookmarkAdd,
                                        contentDescription = "Save translation as note",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = screenState.lastTranslatedText,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        if (screenState.lastDetectedText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "OCR Source: ${screenState.lastDetectedText}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Screenshot / Photo OCR + Quick Text Translator
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Photo OCR & Direct Translate",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedButton(
                            onClick = onPickImageForOcr,
                            modifier = Modifier.testTag("pick_image_ocr_button")
                        ) {
                            Icon(Icons.Filled.ImageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick Image")
                        }
                    }

                    OutlinedTextField(
                        value = quickTranslate.inputText,
                        onValueChange = onQuickInputChange,
                        label = { Text("Paste or type text to translate (${screenState.sourceLanguage.shortCode} → ${screenState.targetLanguage.shortCode})") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quick_translate_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = quickTranslate.errorText ?: quickTranslate.statusText.ifBlank { "Uses on-device ML Kit models" },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (quickTranslate.errorText != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = onRunQuickTranslate,
                            enabled = !quickTranslate.isTranslating,
                            modifier = Modifier.testTag("quick_translate_submit_button")
                        ) {
                            if (quickTranslate.isTranslating) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Translate")
                        }
                    }

                    if (quickTranslate.outputText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "${quickTranslate.detectedLanguage} → ${screenState.targetLanguage.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = quickTranslate.outputText,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }
                }
            }
        }

        // Translation History Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Translation History (${history.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                if (history.isNotEmpty()) {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("clear_translation_history_button")
                    ) {
                        Text("Clear All")
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                Text(
                    text = "Screen captures, image OCR scans, and direct translations will be logged locally here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(history, key = { it.id }) { record ->
                TranslationHistoryItem(
                    record = record,
                    onCopy = {
                        copyToClipboard(context, record.translatedText)
                        onCopiedNotice("Copied to clipboard.")
                    },
                    onSaveAsNote = {
                        onSaveAsNote(record.sourceText, record.translatedText, record.targetLanguage)
                    },
                    onDelete = { onDeleteHistoryRecord(record.id) }
                )
            }
        }
    }
}

@Composable
private fun TranslationHistoryItem(
    record: TranslationRecordEntity,
    onCopy: () -> Unit,
    onSaveAsNote: () -> Unit,
    onDelete: () -> Unit
) {
    val timeLabel = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(record.createdAt))
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${record.sourceLanguage} → ${record.targetLanguage}  •  $timeLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row {
                    IconButton(onClick = onCopy) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onSaveAsNote) {
                        Icon(Icons.Filled.BookmarkAdd, contentDescription = "Save as note", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete record", modifier = Modifier.size(18.dp))
                    }
                }
            }
            Text(
                text = record.translatedText,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = record.sourceText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("AXION Translation", text))
}
