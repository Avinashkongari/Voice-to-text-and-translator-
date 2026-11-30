package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.example.domain.logic.PermissionSnapshot
import com.example.domain.logic.TranscriptMerger
import com.example.domain.model.RecordingStatus
import com.example.domain.model.SpeechEngineMode
import com.example.domain.model.SpeechLanguage
import com.example.service.VoiceSessionState
import com.example.ui.components.AxionSelectorChip
import com.example.ui.components.AxionWaveformCanvas
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusPill

@Composable
fun VoiceNotesScreen(
    voiceState: VoiceSessionState,
    permissions: PermissionSnapshot,
    onRequestMicAndStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStopAndSave: () -> Unit,
    onStartFreshNote: () -> Unit,
    onSelectLanguage: (SpeechLanguage) -> Unit,
    onSelectEngineMode: (SpeechEngineMode) -> Unit,
    onToggleAutoTranslate: (Boolean) -> Unit,
    onOpenSavedNote: (Long) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRecording = voiceState.status == RecordingStatus.RECORDING ||
        voiceState.status == RecordingStatus.RECOVERING
    val isPaused = voiceState.status == RecordingStatus.PAUSED
    var showTimestamps by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "mic_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isRecording) 1.12f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mic_scale"
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Engine status badge
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Voice-to-Notes",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = voiceState.statusDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                StatusPill(
                    label = when (voiceState.status) {
                        RecordingStatus.RECORDING -> "LIVE REC"
                        RecordingStatus.RECOVERING -> "RECOVERING"
                        RecordingStatus.PAUSED -> "PAUSED"
                        RecordingStatus.ERROR -> "STOPPED"
                        RecordingStatus.IDLE -> if (voiceState.engineMode.requiresInternet) "ONLINE / HYBRID" else "ON-DEVICE"
                    },
                    dotColor = when (voiceState.status) {
                        RecordingStatus.RECORDING -> MaterialTheme.colorScheme.error
                        RecordingStatus.RECOVERING, RecordingStatus.PAUSED -> MaterialTheme.colorScheme.secondary
                        RecordingStatus.ERROR -> MaterialTheme.colorScheme.error
                        RecordingStatus.IDLE -> MaterialTheme.colorScheme.primary
                    },
                    pulsing = isRecording
                )
            }
        }

        // Error Banner
        if (voiceState.errorMessage != null) {
            item {
                ErrorBanner(
                    message = voiceState.errorMessage,
                    onDismiss = onDismissError
                )
            }
        }

        // Language & Engine Selectors
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AxionSelectorChip(
                    label = "SPEECH LANGUAGE",
                    selectedText = voiceState.language.displayName,
                    options = SpeechLanguage.entries,
                    optionLabel = { it.displayName },
                    optionSubtitle = { it.subtitle },
                    onSelected = onSelectLanguage,
                    testTag = "voice_language_selector",
                    modifier = Modifier.weight(1f)
                )
                AxionSelectorChip(
                    label = "RECOGNITION ENGINE",
                    selectedText = voiceState.engineMode.badge,
                    options = SpeechEngineMode.entries,
                    optionLabel = { it.title },
                    optionSubtitle = { it.description },
                    onSelected = onSelectEngineMode,
                    testTag = "voice_engine_selector",
                    modifier = Modifier.weight(0.75f)
                )
            }
        }

        // Engine Connectivity Notice
        item {
            val requiresNet = voiceState.engineMode.requiresInternet
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (requiresNet) Icons.Outlined.CloudQueue else Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = if (requiresNet && !permissions.isNetworkConnected) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (requiresNet) {
                            if (permissions.isNetworkConnected) {
                                "Hybrid SpeechRecognizer active (internet available). Preserves original Hinglish & technical terms."
                            } else {
                                "Offline detected — Hybrid engine may fail without internet. Switch to On-Device Offline if speech pack is installed."
                            }
                        } else {
                            if (permissions.isOnDeviceSpeechAvailable) {
                                "Strict On-Device Offline mode active. Audio stays 100% local."
                            } else {
                                "On-Device SpeechRecognizer unavailable on this device. Download offline speech pack in Settings or use Hybrid mode."
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Central Microphone Console + Live Waveform + Timer
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (isRecording) {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Timer & Counters
                    Text(
                        text = TranscriptMerger.formatDuration(voiceState.elapsedSeconds),
                        style = MaterialTheme.typography.displayMedium,
                        color = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${voiceState.wordCount} words  •  ${voiceState.charCount} chars  •  Autosave ON",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Live Acoustic Waveform
                    AxionWaveformCanvas(
                        amplitudes = voiceState.waveformHistory,
                        isActive = isRecording,
                        isPaused = isPaused
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Large Primary Mic / Pause / Resume / Stop Controls
                    if (!isRecording && !isPaused) {
                        Box(contentAlignment = Alignment.Center) {
                            Surface(
                                onClick = onRequestMicAndStart,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .size(84.dp)
                                    .testTag("voice_start_button")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    MaterialTheme.colorScheme.primary,
                                                    MaterialTheme.colorScheme.secondary
                                                )
                                            )
                                        )
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Mic,
                                        contentDescription = "Start Recording",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (voiceState.fullTranscript.isNotBlank()) {
                                "Tap to continue recording into this note"
                            } else {
                                "Tap microphone to start continuous recording"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (voiceState.fullTranscript.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onStartFreshNote,
                                    modifier = Modifier.testTag("voice_new_note_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("New Blank Note")
                                }
                                voiceState.activeNoteId?.let { noteId ->
                                    FilledTonalButton(
                                        onClick = { onOpenSavedNote(noteId) },
                                        modifier = Modifier.testTag("voice_open_saved_note_button")
                                    ) {
                                        Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Edit / Export")
                                    }
                                }
                            }
                        }
                    } else {
                        // Active Recording Controls: Pause / Resume + Stop & Save
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(
                                    if (isRecording) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = "Microphone active",
                                tint = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (isPaused) {
                                FilledTonalButton(
                                    onClick = onResume,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("voice_resume_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Resume")
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = onPause,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("voice_pause_button")
                                ) {
                                    Icon(Icons.Filled.Pause, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Pause")
                                }
                            }

                            Button(
                                onClick = onStopAndSave,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("voice_stop_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Stop & Save")
                            }
                        }
                    }
                }
            }
        }

        // Optional Speech Translation Toggle (Explicitly OFF by default)
        item {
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
                            text = "Optional Live Translation Preview",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "OFF by default so original Hindi/English/Hinglish speech is preserved unchanged.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = voiceState.autoTranslateEnabled,
                        onCheckedChange = onToggleAutoTranslate,
                        modifier = Modifier.testTag("voice_auto_translate_switch")
                    )
                }
            }
        }

        // Live Transcription Panel
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Live Transcript",
                            style = MaterialTheme.typography.titleMedium
                        )
                        TextButton(
                            onClick = { showTimestamps = !showTimestamps },
                            modifier = Modifier.testTag("voice_toggle_timestamps_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (showTimestamps) "Full Text" else "Timestamps (${voiceState.segments.size})")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (!showTimestamps) {
                        if (voiceState.fullTranscript.isBlank() && voiceState.partialTranscript.isBlank()) {
                            Text(
                                text = "Your live speech transcription will appear here without overwriting previous sentences. Try speaking Hinglish like: \"Aaj hum ek new AI application banayenge...\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            if (voiceState.fullTranscript.isNotBlank()) {
                                Text(
                                    text = voiceState.fullTranscript,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            AnimatedVisibility(visible = voiceState.partialTranscript.isNotBlank()) {
                                Text(
                                    text = voiceState.partialTranscript,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }

                    if (voiceState.autoTranslateEnabled && voiceState.translatedPreview.isNotBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "TRANSLATION PREVIEW",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = voiceState.translatedPreview,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // Timestamped segments list when toggled ON
        if (showTimestamps && voiceState.segments.isNotEmpty()) {
            items(voiceState.segments) { segment ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = TranscriptMerger.formatDuration(segment.elapsedSeconds),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = segment.text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
