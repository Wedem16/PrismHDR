package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ExportState
import com.example.data.MainTab
import com.example.ui.components.AppBackdrop
import com.example.ui.components.AppearanceSettingsSheet
import com.example.ui.components.ExportStatusModalCard
import com.example.ui.components.OutputSettingsSheet
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.DeviceScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.PrismHdrTheme
import com.example.viewmodel.StudioViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            val viewModel: StudioViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (uiState.appearance.themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> systemDark
            }

            LaunchedEffect(effectiveDark) {
                val style = if (effectiveDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    )
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            PrismHdrTheme(themeMode = uiState.appearance.themeMode) {
                PrismHdrApp(viewModel = viewModel)
            }
        }
    }
}

private data class NavDestination(
    val tab: MainTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val NAV_ITEMS = listOf(
    NavDestination(
        tab = MainTab.STUDIO,
        label = "Studio",
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_tab_studio",
    ),
    NavDestination(
        tab = MainTab.CAMERA,
        label = "Camera",
        selectedIcon = Icons.Rounded.Videocam,
        unselectedIcon = Icons.Outlined.Videocam,
        testTag = "nav_tab_camera",
    ),
    NavDestination(
        tab = MainTab.LIBRARY,
        label = "Library",
        selectedIcon = Icons.Rounded.VideoLibrary,
        unselectedIcon = Icons.Outlined.VideoLibrary,
        testTag = "nav_tab_library",
    ),
    NavDestination(
        tab = MainTab.DEVICE,
        label = "Device",
        selectedIcon = Icons.Rounded.Memory,
        unselectedIcon = Icons.Outlined.Memory,
        testTag = "nav_tab_device",
    ),
)

@Composable
fun PrismHdrApp(
    viewModel: StudioViewModel,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val historyRecords by viewModel.historyRecords.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.onVideoSelected(uri)
        }
    }

    val backgroundPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.setCustomBackgroundImage(uri)
        }
    }

    val openVideoPicker = {
        videoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
        )
    }

    val openBackgroundPicker = {
        backgroundPhotoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    val shareVideoUri: (String) -> Unit = { uriString ->
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, Uri.parse(uriString))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share HDR Master"))
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    BackHandler(enabled = uiState.activeTab != MainTab.STUDIO) {
        viewModel.selectTab(MainTab.STUDIO)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        // Global custom background / theme gradient layer
        AppBackdrop(appearance = uiState.appearance)

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        NAV_ITEMS.forEach { item ->
                            val selected = uiState.activeTab == item.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                    )
                                },
                                label = { Text(item.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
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
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        NAV_ITEMS.forEach { item ->
                            val selected = uiState.activeTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                    )
                                },
                                label = { Text(item.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    AnimatedContent(
                        targetState = uiState.activeTab,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "tabTransition",
                    ) { tab ->
                        when (tab) {
                            MainTab.STUDIO -> StudioScreen(
                                uiState = uiState,
                                onPickVideo = openVideoPicker,
                                onSelectProfile = viewModel::selectProfile,
                                onResetGrade = viewModel::resetGradingToProfile,
                                onUpdateSettings = viewModel::updateGradeSettings,
                                onSplitChange = viewModel::setSplitRatio,
                                onPreviewModeChange = viewModel::setPreviewMode,
                                onScrubTime = viewModel::scrubPreviewTime,
                                onOpenOutputSettings = { viewModel.setShowOutputSheet(true) },
                                onOpenAppearance = { viewModel.setShowAppearanceSheet(true) },
                                onExportClick = viewModel::startExport,
                            )

                            MainTab.CAMERA -> CameraScreen(
                                capabilities = uiState.capabilities,
                                config = uiState.cameraConfig,
                                onUpdateConfig = viewModel::updateCameraConfig,
                                onRecordingSaved = viewModel::saveCameraRecording,
                            )

                            MainTab.LIBRARY -> LibraryScreen(
                                records = historyRecords,
                                onGoToStudio = { viewModel.selectTab(MainTab.STUDIO) },
                                onPreviewRecord = viewModel::loadExportedVideoForPreview,
                                onShareRecord = { shareVideoUri(it.outputUri) },
                                onDeleteRecord = viewModel::deleteHistoryRecord,
                                onClearAll = viewModel::clearHistory,
                            )

                            MainTab.DEVICE -> DeviceScreen(
                                capabilities = uiState.capabilities,
                                visionPqBypassEnabled = uiState.settings.visionPqBypass,
                                appearance = uiState.appearance,
                                onToggleVisionPqBypass = viewModel::toggleVisionPqBypass,
                                onSelectThemeMode = viewModel::updateThemeMode,
                                onSelectBackgroundStyle = viewModel::updateBackgroundStyle,
                                onPickBackgroundPhoto = openBackgroundPicker,
                                onClearBackgroundPhoto = viewModel::clearCustomBackground,
                                onBackgroundOpacityChange = viewModel::updateBackgroundOpacity,
                            )
                        }
                    }
                }
            }
        }

        // Output settings sheet (codec, resolution, FPS, nits, Vision PQ bypass)
        if (uiState.showOutputSheet) {
            OutputSettingsSheet(
                settings = uiState.settings,
                capabilities = uiState.capabilities,
                onSelectCodec = viewModel::updateCodec,
                onSelectResolution = viewModel::updateResolution,
                onSelectFps = viewModel::updateOutputFps,
                onSelectNits = viewModel::updateTargetNits,
                onToggleVisionPqBypass = viewModel::toggleVisionPqBypass,
                onToggleKeepAudio = { keep ->
                    viewModel.updateGradeSettings { it.copy(keepAudio = keep) }
                },
                onTogglePrefer10Bit = { pref ->
                    viewModel.updateGradeSettings { it.copy(prefer10BitHdr = pref) }
                },
                onDismiss = { viewModel.setShowOutputSheet(false) },
            )
        }

        // Appearance settings sheet (Dark / Light / Auto + background styles & custom photo)
        if (uiState.showAppearanceSheet) {
            AppearanceSettingsSheet(
                appearance = uiState.appearance,
                onSelectThemeMode = viewModel::updateThemeMode,
                onSelectBackgroundStyle = viewModel::updateBackgroundStyle,
                onPickBackgroundPhoto = openBackgroundPicker,
                onClearBackgroundPhoto = viewModel::clearCustomBackground,
                onOpacityChange = viewModel::updateBackgroundOpacity,
                onDismiss = { viewModel.setShowAppearanceSheet(false) },
            )
        }

        // Full-screen export overlay when preparing, exporting, completed, or failed
        if (uiState.exportState !is ExportState.Idle) {
            ExportStatusModalCard(
                exportState = uiState.exportState,
                onCancel = viewModel::cancelExport,
                onDismiss = viewModel::dismissExportState,
                onShare = shareVideoUri,
                onOpenLibrary = {
                    viewModel.dismissExportState()
                    viewModel.selectTab(MainTab.LIBRARY)
                },
            )
        }
    }
}
