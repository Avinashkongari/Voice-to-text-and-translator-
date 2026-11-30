package com.example.ui.navigation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.domain.logic.PermissionHelper
import com.example.domain.model.RecordingStatus
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NoteDetailScreen
import com.example.ui.screens.NotesScreen
import com.example.ui.screens.ScreenTranslationScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceNotesScreen
import com.example.ui.viewmodel.AxionViewModel
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object VoiceRoute
@Serializable data object ScreenTranslateRoute
@Serializable data object NotesRoute
@Serializable data object SettingsRoute
@Serializable data class NoteDetailRoute(val noteId: Long)

private data class TopLevelDestination(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topLevelDestinations = listOf(
    TopLevelDestination(HomeRoute, "Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    TopLevelDestination(VoiceRoute, "Voice", Icons.Filled.Mic, Icons.Outlined.MicNone, "nav_voice"),
    TopLevelDestination(ScreenTranslateRoute, "Screen", Icons.Filled.Translate, Icons.Outlined.Translate, "nav_screen"),
    TopLevelDestination(NotesRoute, "Notes", Icons.Filled.Description, Icons.Outlined.Description, "nav_notes"),
    TopLevelDestination(SettingsRoute, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
fun AxionAppScaffold(
    viewModel: AxionViewModel,
    onKeepScreenOnChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val recentNotes by viewModel.recentNotes.collectAsStateWithLifecycle()
    val draftNote by viewModel.latestDraftNote.collectAsStateWithLifecycle()
    val filteredNotes by viewModel.filteredNotes.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val translationHistory by viewModel.translationHistory.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val offlineModels by viewModel.offlineModels.collectAsStateWithLifecycle()
    val speechPackStatus by viewModel.speechPackStatus.collectAsStateWithLifecycle()
    val quickTranslate by viewModel.quickTranslate.collectAsStateWithLifecycle()

    var pendingVoiceResumeId by remember { mutableStateOf<Long?>(null) }

    // Keep screen awake during active recording if enabled in Settings
    val isActivelyRecording = voiceState.status == RecordingStatus.RECORDING ||
        voiceState.status == RecordingStatus.RECOVERING
    LaunchedEffect(isActivelyRecording, settings.keepScreenOnWhileRecording) {
        onKeepScreenOnChanged(isActivelyRecording && settings.keepScreenOnWhileRecording)
    }

    // Refresh permissions whenever user returns from system settings (e.g., overlay / battery)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                viewModel.refreshOfflineModels()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Collect transient feedback messages
    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Runtime Permission Launchers
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        viewModel.refreshPermissions()
        val audioGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            PermissionHelper.snapshot(context).hasRecordAudio
        if (audioGranted) {
            viewModel.startVoiceRecording(resumeNoteId = pendingVoiceResumeId)
            pendingVoiceResumeId = null
        } else {
            viewModel.emitMessage("Microphone permission denied. Enable it in Settings to record voice notes.")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.startScreenTranslationOverlay(result.resultCode, result.data!!)
        } else {
            viewModel.emitMessage("Screen capture permission was cancelled.")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.translateImageFromUri(uri)
        }
    }

    fun requestMicAndStartRecording(resumeId: Long? = null) {
        pendingVoiceResumeId = resumeId
        val snap = PermissionHelper.snapshot(context)
        val needed = buildList {
            if (!snap.hasRecordAudio) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !snap.hasPostNotifications) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            viewModel.startVoiceRecording(resumeNoteId = resumeId)
            pendingVoiceResumeId = null
        } else {
            micPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    fun toggleScreenOverlay(enable: Boolean) {
        if (!enable) {
            viewModel.stopScreenTranslationOverlay()
            return
        }
        val snap = PermissionHelper.snapshot(context)
        if (!snap.hasOverlayPermission) {
            viewModel.emitMessage("Grant 'Display over other apps' permission for the floating bubble.")
            context.startActivity(PermissionHelper.buildOverlaySettingsIntent(context))
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !snap.hasPostNotifications) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val mpManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mpManager.createScreenCaptureIntent())
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showTopLevelNav = currentDestination?.hasRoute<NoteDetailRoute>() != true

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail && showTopLevelNav) {
                NavigationRail {
                    topLevelDestinations.forEach { dest ->
                        val selected = currentDestination?.hasRoute(dest.route::class) == true
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopLevel(dest.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = dest.label
                                )
                            },
                            label = { Text(dest.label) },
                            modifier = Modifier.testTag(dest.testTag)
                        )
                    }
                }
            }

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useNavigationRail && showTopLevelNav) {
                        NavigationBar(windowInsets = WindowInsets.navigationBars) {
                            topLevelDestinations.forEach { dest ->
                                val selected = currentDestination?.hasRoute(dest.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        composable<HomeRoute> {
                            HomeScreen(
                                voiceState = voiceState,
                                screenState = screenState,
                                recentNotes = recentNotes,
                                draftNote = draftNote,
                                settings = settings,
                                onOpenVoiceNotes = { navigateTopLevel(VoiceRoute) },
                                onOpenScreenTranslation = { navigateTopLevel(ScreenTranslateRoute) },
                                onOpenNotesLibrary = { navigateTopLevel(NotesRoute) },
                                onOpenNoteDetail = { id -> navController.navigate(NoteDetailRoute(id)) },
                                onOpenSettings = { navigateTopLevel(SettingsRoute) },
                                onResumeDraft = { draftId ->
                                    navigateTopLevel(VoiceRoute)
                                    requestMicAndStartRecording(resumeId = draftId)
                                }
                            )
                        }

                        composable<VoiceRoute> {
                            VoiceNotesScreen(
                                voiceState = voiceState,
                                permissions = permissions,
                                onRequestMicAndStart = { requestMicAndStartRecording() },
                                onPause = { viewModel.pauseVoiceRecording() },
                                onResume = { viewModel.resumeVoiceRecording() },
                                onStopAndSave = { viewModel.stopAndSaveVoiceRecording() },
                                onStartFreshNote = {
                                    viewModel.clearVoiceWorkspace()
                                    requestMicAndStartRecording(resumeId = null)
                                },
                                onSelectLanguage = { viewModel.selectSpeechLanguage(it) },
                                onSelectEngineMode = { viewModel.selectSpeechEngineMode(it) },
                                onToggleAutoTranslate = { viewModel.toggleAutoTranslateSpeech(it) },
                                onOpenSavedNote = { id -> navController.navigate(NoteDetailRoute(id)) },
                                onDismissError = { viewModel.clearVoiceError() }
                            )
                        }

                        composable<ScreenTranslateRoute> {
                            ScreenTranslationScreen(
                                screenState = screenState,
                                permissions = permissions,
                                quickTranslate = quickTranslate,
                                history = translationHistory,
                                onToggleOverlay = { toggleScreenOverlay(it) },
                                onRequestOverlayPermission = {
                                    context.startActivity(PermissionHelper.buildOverlaySettingsIntent(context))
                                },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onTriggerCaptureNow = { viewModel.triggerOverlayCaptureNow() },
                                onPickImageForOcr = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onSelectSourceLanguage = { viewModel.selectSourceLanguage(it) },
                                onSelectTargetLanguage = { viewModel.selectTargetLanguage(it) },
                                onQuickInputChange = { viewModel.updateQuickTranslateInput(it) },
                                onRunQuickTranslate = { viewModel.runQuickTextTranslation() },
                                onSaveAsNote = { src, tr, code ->
                                    viewModel.saveTranslationAsNote(src, tr, code)
                                },
                                onDeleteHistoryRecord = { viewModel.deleteTranslationRecord(it) },
                                onClearHistory = { viewModel.clearTranslationHistory() },
                                onCopiedNotice = { viewModel.emitMessage(it) }
                            )
                        }

                        composable<NotesRoute> {
                            NotesScreen(
                                notes = filteredNotes,
                                searchQuery = searchQuery,
                                sortOrder = sortOrder,
                                onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                                onSortOrderChange = { viewModel.updateSortOrder(it) },
                                onCreateNewNote = {
                                    viewModel.createBlankNote { id ->
                                        navController.navigate(NoteDetailRoute(id))
                                    }
                                },
                                onOpenNote = { id -> navController.navigate(NoteDetailRoute(id)) },
                                onRenameNote = { id, title -> viewModel.renameNote(id, title) },
                                onDeleteNote = { id -> viewModel.deleteNote(id) }
                            )
                        }

                        composable<NoteDetailRoute> { entry ->
                            val args = entry.toRoute<NoteDetailRoute>()
                            val note by viewModel.observeNote(args.noteId)
                                .collectAsStateWithLifecycle(initialValue = null)
                            val segments by viewModel.observeSegments(args.noteId)
                                .collectAsStateWithLifecycle(initialValue = emptyList())

                            NoteDetailScreen(
                                note = note,
                                segments = segments,
                                onBack = { navController.popBackStack() },
                                onSaveContent = { id, content -> viewModel.updateNoteContent(id, content) },
                                onRename = { id, newTitle -> viewModel.renameNote(id, newTitle) },
                                onDelete = { id -> viewModel.deleteNote(id) },
                                onContinueRecording = { id ->
                                    navController.popBackStack()
                                    navigateTopLevel(VoiceRoute)
                                    requestMicAndStartRecording(resumeId = id)
                                },
                                onExportTxt = { n, uri -> viewModel.exportNoteToTxt(n, uri) },
                                onExportPdf = { n, uri -> viewModel.exportNoteToPdf(n, uri) },
                                onNotify = { viewModel.emitMessage(it) }
                            )
                        }

                        composable<SettingsRoute> {
                            SettingsScreen(
                                settings = settings,
                                permissions = permissions,
                                offlineModels = offlineModels,
                                speechPackStatus = speechPackStatus,
                                onSelectSpeechLanguage = { viewModel.selectSpeechLanguage(it) },
                                onSelectSpeechEngine = { viewModel.selectSpeechEngineMode(it) },
                                onSelectTargetLanguage = { viewModel.selectTargetLanguage(it) },
                                onSelectTheme = { viewModel.setThemePreference(it) },
                                onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) },
                                onDownloadTranslationModel = { viewModel.downloadOfflineTranslationModel(it) },
                                onDeleteTranslationModel = { viewModel.deleteOfflineTranslationModel(it) },
                                onDownloadOfflineSpeechPack = { viewModel.triggerAndroidOfflineSpeechPackDownload(it) },
                                onOpenBatterySettings = {
                                    context.startActivity(PermissionHelper.buildBatterySettingsIntent(context))
                                },
                                onClearTranslationHistory = { viewModel.clearTranslationHistory() }
                            )
                        }
                    }
                }
            }
        }
    }
}
