package com.example

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.collectAsState
import android.Manifest
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AppDestination
import com.example.ui.Sq11ViewModel
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.MonitorScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.Sq11ProTheme

class MainActivity : ComponentActivity() {

    private val viewModel: Sq11ViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            Sq11ProTheme {
                Sq11ProApp(
                    viewModel = viewModel,
                    onFullscreenChanged = { fullscreen ->
                        requestedOrientation = if (fullscreen) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
                        if (fullscreen) {
                            ctrl.systemBarsBehavior =
                                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            ctrl.hide(WindowInsetsCompat.Type.systemBars())
                        } else {
                            ctrl.show(WindowInsetsCompat.Type.systemBars())
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun Sq11ProApp(
    viewModel: Sq11ViewModel,
    onFullscreenChanged: (Boolean) -> Unit
) {
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val isFullscreen by viewModel.isFullscreen.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val cameraStatus by viewModel.cameraStatus.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val networkInfo by viewModel.networkInfo.collectAsStateWithLifecycle()
    val sdMedia by viewModel.sdMedia.collectAsStateWithLifecycle()
    val localMedia by viewModel.localMedia.collectAsStateWithLifecycle()
    val isLoadingSd by viewModel.isLoadingSdMedia.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val scanResults by viewModel.scanResults.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val localView = LocalView.current

    // Keep screen awake during live viewfinder streaming
    DisposableEffect(settings.keepScreenOn, telemetry.isStreaming, isFullscreen) {
        val shouldKeepOn = settings.keepScreenOn && (telemetry.isStreaming || isFullscreen)
        localView.keepScreenOn = shouldKeepOn
        onDispose { localView.keepScreenOn = false }
    }

    LaunchedEffect(isFullscreen) {
        onFullscreenChanged(isFullscreen)
    }

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Back gesture returns from sub-screens to Monitor
    BackHandler(enabled = currentTab != AppDestination.MONITOR && !isFullscreen) {
        viewModel.selectTab(AppDestination.MONITOR)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsState()
    }

    fun requestRequiredNetworkPermissions() {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= 36) {
                add("android.permission.ACCESS_LOCAL_NETWORK")
            }
        }
        if (perms.isNotEmpty()) {
            permissionLauncher.launch(perms.toTypedArray())
        } else {
            viewModel.refreshPermissionsState()
        }
    }

    val navItems = listOf(
        Triple(AppDestination.MONITOR, R.string.nav_monitor, Pair(Icons.Filled.Videocam, Icons.Outlined.Videocam)),
        Triple(AppDestination.GALLERY, R.string.nav_gallery, Pair(Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary)),
        Triple(AppDestination.SETTINGS, R.string.nav_settings, Pair(Icons.Filled.Tune, Icons.Outlined.Tune)),
        Triple(AppDestination.DIAGNOSTICS, R.string.nav_diagnostics, Pair(Icons.Filled.Terminal, Icons.Outlined.Terminal))
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useRail = maxWidth >= 600.dp && !isFullscreen

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = if (isFullscreen) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail && !isFullscreen) {
                    com.example.ui.components.FloatingDock(
                        items = navItems.map { (dest, labelRes, icons) ->
                            stringResource(labelRes) to (if (dest == currentTab) icons.first else icons.second)
                        },
                        selected = navItems.indexOfFirst { it.first == currentTab },
                        onSelect = { viewModel.selectTab(navItems[it].first) }
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        navItems.forEach { (dest, labelRes, icons) ->
                            val selected = currentTab == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = stringResource(labelRes)
                                    )
                                },
                                label = { Text(stringResource(labelRes), maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }

                androidx.compose.foundation.layout.Column(Modifier.weight(1f).fillMaxSize()) {
                if (currentTab == AppDestination.MONITOR && !isFullscreen && connectionState is com.example.core.ConnectionState.Connected) {
                    val cardGb by viewModel.cardGb.collectAsState()
                    com.example.ui.components.StatusDeck(cameraStatus, sdMedia, cardGb, viewModel::cycleCardSize, viewModel::toggleInfrared)
                }

                if (connectionState != com.example.core.ConnectionState.Disconnected && !isFullscreen) {
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End
                    ) {
                        androidx.compose.material3.TextButton(onClick = { viewModel.connectToCamera() }) { Text("↻ Sambung ulang") }
                        androidx.compose.material3.Button(
                            onClick = viewModel::disconnect,
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = androidx.compose.ui.graphics.Color(0xFFD32F2F),
                                contentColor = androidx.compose.ui.graphics.Color.White
                            )
                        ) { Text("Putuskan") }
                    }
                }

                val photo by viewModel.photo.collectAsState()
                photo?.let { bmp ->
                    androidx.compose.ui.window.Dialog(onDismissRequest = viewModel::closePhoto) {
                        androidx.compose.foundation.Image(bmp.asImageBitmap(), "Foto", Modifier.fillMaxWidth())
                    }
                }
                val playing by viewModel.playing.collectAsState()
                playing?.let {
                    com.example.ui.components.SdPlayer(it.name, viewModel::attachFrameRenderer,
                        viewModel::detachFrameRenderer, viewModel::pausePlayback, viewModel::stopPlayback)
                }

                when (currentTab) {
                    AppDestination.MONITOR -> MonitorScreen(
                        connectionState = connectionState,
                        settings = settings,
                        cameraStatus = cameraStatus,
                        telemetry = telemetry,
                        networkInfo = networkInfo,
                        isFullscreen = isFullscreen,
                        isScanning = isScanning,
                        onAttachRenderer = viewModel::attachFrameRenderer,
                        onDetachRenderer = viewModel::detachFrameRenderer,
                        onScanAndConnect = viewModel::scanAndAutoConnect,
                        onDirectConnect = { viewModel.connectToCamera() },
                        onDisconnect = viewModel::disconnect,
                        onOpenWifiSettings = viewModel::openSystemWifiPanel,
                        onConnectPrefix = viewModel::connectWithWifiSpecifier,
                        onModeChange = viewModel::setCameraMode,
                        onShutterPressed = viewModel::onShutterPressed,
                        onLocalSnapshot = viewModel::saveLocalSnapshot,
                        onCycleGrid = viewModel::cycleGridMode,
                        onToggleFlipH = viewModel::toggleFlipHorizontal,
                        onToggleFlipV = viewModel::toggleFlipVertical,
                        onRotate90 = viewModel::rotateView90,
                        onToggleAudio = viewModel::toggleAudio,
                        onSyncClock = viewModel::syncCameraClock,
                        onToggleFullscreen = viewModel::setFullscreen,
                        modifier = Modifier.weight(1f)
                    )

                    AppDestination.GALLERY -> GalleryScreen(
                        sdMedia = sdMedia,
                        localMedia = localMedia,
                        isLoadingSd = isLoadingSd,
                        downloadProgress = downloadProgress,
                        onRefreshSd = viewModel::loadCameraSdMedia,
                        onRefreshLocal = viewModel::refreshLocalMedia,
                        onDownloadSdItem = viewModel::downloadMediaItem,
                        onPlaySdItem = viewModel::playSdItem,
                        onDeleteSdItem = viewModel::deleteSdMediaItem,
                        onDeleteLocalItem = viewModel::deleteLocalMediaItem,
                        modifier = Modifier.weight(1f)
                    )

                    AppDestination.SETTINGS -> SettingsScreen(
                        settings = settings,
                        cameraStatus = cameraStatus,
                        networkInfo = networkInfo,
                        isConnected = connectionState is com.example.core.ConnectionState.Connected,
                        onUpdateConfig = viewModel::updateConfig,
                        onToggleBindWifi = viewModel::updateBindWifi,
                        onRequestPermissions = { requestRequiredNetworkPermissions() },
                        onSyncClock = viewModel::syncCameraClock,
                        onCameraMenuChange = viewModel::setCameraMenuSetting,
                        onFormatSd = viewModel::formatSdCard,
                        onPowerOff = viewModel::powerOffCamera,
                        modifier = Modifier.weight(1f)
                    )

                    AppDestination.DIAGNOSTICS -> DiagnosticsScreen(
                        telemetry = telemetry,
                        networkInfo = networkInfo,
                        scanResults = scanResults,
                        isScanning = isScanning,
                        logs = logs,
                        onRunScan = viewModel::runDiagnosticScan,
                        onSelectHostIp = { ip ->
                            viewModel.updateConfig { it.copy(hostIp = ip) }
                            viewModel.selectTab(AppDestination.MONITOR)
                            viewModel.connectToCamera(ip)
                        },
                        onClearLogs = viewModel::clearLogs,
                        onExportLogs = viewModel::exportLogsText,
                        modifier = Modifier.weight(1f)
                    )
                }
                }
            }
        }
    }
}
