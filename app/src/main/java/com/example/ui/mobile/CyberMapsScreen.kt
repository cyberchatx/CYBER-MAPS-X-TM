package com.example.ui.mobile

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.ValueCallback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AndroidAutoDiagnostics
import com.example.data.CarConnectionStatus
import com.example.data.CyberMapsConfig
import com.example.data.CyberMapsNavigationState
import com.example.data.LocationTracker

@Composable
fun CyberMapsScreen(
    viewModel: CyberMapsViewModel,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val locationTracker = remember(context) { LocationTracker.getInstance(context) }
    val liveLocation by locationTracker.location.collectAsStateWithLifecycle()
    val liveLocationStatus by locationTracker.status.collectAsStateWithLifecycle()
    val carMapState by CyberMapsNavigationState.carMapState.collectAsStateWithLifecycle()
    val activeDestination by CyberMapsNavigationState.activeDestination.collectAsStateWithLifecycle()

    val cacheClearedMsg = stringResource(R.string.cache_cleared_message)
    val adbCopiedMsg = stringResource(R.string.adb_copied_message)
    val rendererCrashedMsg = stringResource(R.string.renderer_crashed_message)
    val shareChooserTitle = stringResource(R.string.share_url_chooser)

    var pendingGeoResultCallback by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(granted)
        pendingGeoResultCallback?.invoke(granted)
        pendingGeoResultCallback = null
    }

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onBluetoothPermissionResult(granted)
    }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        pendingFileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else emptyArray())
        pendingFileCallback = null
    }

    // Track real location updates while screen is active
    DisposableEffect(Unit) {
        viewModel.startLocationUpdates()
        onDispose {
            viewModel.stopLocationUpdates()
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
        }
    }

    LaunchedEffect(liveLocation, liveLocationStatus) {
        viewModel.syncLocation(liveLocation, liveLocationStatus)
    }

    LaunchedEffect(carMapState) {
        viewModel.syncCarMapState(carMapState)
    }

    LaunchedEffect(activeDestination) {
        viewModel.syncActiveDestination(activeDestination)
    }

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessage()
    }

    // Navigate WebView history back before exiting app
    BackHandler(enabled = uiState.canGoBack && !uiState.isStatusSheetOpen) {
        viewModel.goBack()
    }

    val requestLocationFlow: ((Boolean) -> Unit) -> Unit = { callback ->
        pendingGeoResultCallback = callback
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            )
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
        ) {
            // Exact full-screen Cyber Maps X Web App
            CyberMapsWebView(
                commands = viewModel.commands,
                hasLocationPermission = uiState.hasLocationPermission,
                onRequestLocationPermission = requestLocationFlow,
                onRequestFileChooser = { mimeType, callback ->
                    pendingFileCallback?.onReceiveValue(null)
                    pendingFileCallback = callback
                    fileChooserLauncher.launch(mimeType)
                },
                onProgressChanged = viewModel::onProgressChanged,
                onPageStarted = viewModel::onPageStarted,
                onPageFinished = viewModel::onPageFinished,
                onPageError = viewModel::onPageError,
                onRendererGone = { viewModel.onRendererGone(rendererCrashedMsg) },
                onHistoryUpdated = viewModel::onHistoryUpdated,
                modifier = Modifier.fillMaxSize(),
            )

            // Slim loading bar only while page loads
            AnimatedVisibility(
                visible = uiState.isLoading && !uiState.isPageError,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                LinearProgressIndicator(
                    progress = { (uiState.loadingProgress / 100f).coerceIn(0.05f, 1f) },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .testTag("webview_loading_indicator"),
                )
            }

            // Offline / Load Error Overlay
            AnimatedVisibility(
                visible = uiState.isPageError,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                CyberMapsErrorOverlay(
                    detail = uiState.errorDescription,
                    onRetry = viewModel::reload,
                )
            }

            // Compact unobtrusive Android Auto status / menu button (48.dp touch target)
            val isAutoConnected = uiState.carConnectionStatus != CarConnectionStatus.NOT_CONNECTED ||
                uiState.diagnostics.isBluetoothAudioConnected
            Surface(
                onClick = {
                    viewModel.refreshDiagnostics()
                    viewModel.setStatusSheetOpen(true)
                },
                shape = CircleShape,
                color = if (isAutoConnected) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
                } else {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                },
                tonalElevation = 4.dp,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 10.dp, end = 10.dp)
                    .size(48.dp)
                    .border(
                        width = 1.dp,
                        color = if (isAutoConnected) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        },
                        shape = CircleShape,
                    )
                    .testTag("android_auto_status_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = stringResource(R.string.cd_car_menu_button),
                        tint = if (isAutoConnected) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }

    if (uiState.isStatusSheetOpen) {
        CyberMapsStatusSheet(
            uiState = uiState,
            onDismiss = { viewModel.setStatusSheetOpen(false) },
            onRequestLocation = { requestLocationFlow {} },
            onRequestBluetooth = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    viewModel.refreshDiagnostics()
                }
            },
            onOpenAndroidAuto = {
                AndroidAutoDiagnostics.openAndroidAutoSettings(context)
            },
            onCopyAdbCommand = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(
                    ClipData.newPlainText(
                        "ADB Command",
                        AndroidAutoDiagnostics.ADB_INSTALL_COMMAND,
                    )
                )
                viewModel.showMessage(adbCopiedMsg)
            },
            onReload = viewModel::reload,
            onGoHome = viewModel::goHome,
            onOpenInBrowser = {
                val target = uiState.currentUrl.takeIf { it.startsWith("https://") }
                    ?: CyberMapsConfig.BASE_URL
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(target))
                    )
                }
            },
            onShareUrl = {
                val target = uiState.currentUrl.takeIf { it.startsWith("https://") }
                    ?: CyberMapsConfig.BASE_URL
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
                    putExtra(Intent.EXTRA_TEXT, target)
                }
                context.startActivity(Intent.createChooser(shareIntent, shareChooserTitle))
            },
            onClearCache = {
                viewModel.clearCache()
                viewModel.showMessage(cacheClearedMsg)
            },
            onClearDestination = viewModel::clearDestination,
        )
    }
}

@Composable
private fun CyberMapsErrorOverlay(
    detail: String?,
    onRetry: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
            .testTag("cyber_maps_error_overlay"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 180.dp, height = 104.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(androidx.compose.ui.graphics.Color.Black)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(18.dp),
                    ),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_cyber_maps_banner),
                    contentDescription = stringResource(R.string.app_name),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Icon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = stringResource(R.string.error_load_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.error_load_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("error_retry_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.cd_retry_connection),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}
