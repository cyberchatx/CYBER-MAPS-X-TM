package com.example.ui.mobile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AndroidAutoDiagnostics
import com.example.data.CarConnectionStatus
import com.example.data.CyberMapsConfig
import com.example.data.LocationStatus
import com.example.data.MapRenderState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CyberMapsStatusSheet(
    uiState: CyberMapsUiState,
    onDismiss: () -> Unit,
    onRequestLocation: () -> Unit,
    onRequestBluetooth: () -> Unit,
    onOpenAndroidAuto: () -> Unit,
    onCopyAdbCommand: () -> Unit,
    onReload: () -> Unit,
    onGoHome: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onShareUrl: () -> Unit,
    onClearCache: () -> Unit,
    onClearDestination: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("cyber_maps_status_sheet"),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val isWide = maxWidth >= 560.dp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isWide) 24.dp else 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header using user's uploaded Cyber Maps X logo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(width = 76.dp, height = 46.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black)
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(10.dp),
                                ),
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_cyber_maps_banner),
                                contentDescription = stringResource(R.string.app_name),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = CyberMapsConfig.HOST_LABEL,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_status_sheet_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_sheet),
                        )
                    }
                }

                // Responsive card grid: 2 columns on wide/landscape car displays, stacked on narrow phones
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AndroidAutoStatusCard(
                            uiState = uiState,
                            modifier = Modifier.weight(1f),
                        )
                        GpsStatusCard(
                            uiState = uiState,
                            onRequestLocation = onRequestLocation,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    AndroidAutoStatusCard(
                        uiState = uiState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GpsStatusCard(
                        uiState = uiState,
                        onRequestLocation = onRequestLocation,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Bluetooth Head Unit Detection Card
                BluetoothStatusCard(
                    uiState = uiState,
                    onRequestBluetooth = onRequestBluetooth,
                    onOpenAndroidAuto = onOpenAndroidAuto,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Android Auto Installer Visibility Diagnostic Card
                AndroidAutoInstallerCard(
                    isFromPlayStore = uiState.diagnostics.isInstalledFromPlayStore,
                    onCopyAdbCommand = onCopyAdbCommand,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Active Destination Card (if active via Android Auto or geo: intent)
                val destination = uiState.activeDestination
                if (destination != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Navigation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.active_destination_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = destination.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = onClearDestination,
                                modifier = Modifier.testTag("clear_destination_button"),
                            ) {
                                Text(stringResource(R.string.action_clear_destination))
                            }
                        }
                    }
                }

                // Quick Actions
                Text(
                    text = stringResource(R.string.section_quick_actions),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SheetActionButton(
                            icon = Icons.Rounded.Refresh,
                            label = stringResource(R.string.action_reload),
                            onClick = {
                                onReload()
                                onDismiss()
                            },
                            testTag = "sheet_reload_button",
                            modifier = Modifier.weight(1f),
                        )
                        SheetActionButton(
                            icon = Icons.Rounded.Home,
                            label = stringResource(R.string.action_home),
                            onClick = onGoHome,
                            testTag = "sheet_home_button",
                            modifier = Modifier.weight(1f),
                        )
                        SheetActionButton(
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                            label = stringResource(R.string.action_open_browser),
                            onClick = {
                                onOpenInBrowser()
                                onDismiss()
                            },
                            testTag = "sheet_open_browser_button",
                            modifier = Modifier.weight(1f),
                        )
                        SheetActionButton(
                            icon = Icons.Rounded.Share,
                            label = stringResource(R.string.action_share_link),
                            onClick = {
                                onShareUrl()
                                onDismiss()
                            },
                            testTag = "sheet_share_button",
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SheetActionButton(
                            icon = Icons.Rounded.Refresh,
                            label = stringResource(R.string.action_reload),
                            onClick = {
                                onReload()
                                onDismiss()
                            },
                            testTag = "sheet_reload_button",
                            modifier = Modifier.weight(1f),
                        )
                        SheetActionButton(
                            icon = Icons.Rounded.Home,
                            label = stringResource(R.string.action_home),
                            onClick = onGoHome,
                            testTag = "sheet_home_button",
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SheetActionButton(
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                            label = stringResource(R.string.action_open_browser),
                            onClick = {
                                onOpenInBrowser()
                                onDismiss()
                            },
                            testTag = "sheet_open_browser_button",
                            modifier = Modifier.weight(1f),
                        )
                        SheetActionButton(
                            icon = Icons.Rounded.Share,
                            label = stringResource(R.string.action_share_link),
                            onClick = {
                                onShareUrl()
                                onDismiss()
                            },
                            testTag = "sheet_share_button",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        onClearCache()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sheet_clear_cache_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_clear_cache))
                }
            }
        }
    }
}

@Composable
private fun AndroidAutoStatusCard(
    uiState: CyberMapsUiState,
    modifier: Modifier = Modifier,
) {
    val isConnected = uiState.carConnectionStatus != CarConnectionStatus.NOT_CONNECTED
    val autoTitle = when (uiState.carConnectionStatus) {
        CarConnectionStatus.ANDROID_AUTO -> stringResource(R.string.status_auto_connected)
        CarConnectionStatus.AUTOMOTIVE_OS -> stringResource(R.string.status_auto_automotive)
        CarConnectionStatus.NOT_CONNECTED -> stringResource(R.string.status_auto_ready)
    }
    val autoSubtitle = if (isConnected) {
        stringResource(R.string.status_auto_subtitle_connected)
    } else {
        stringResource(R.string.status_auto_subtitle_ready)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isConnected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        tonalElevation = 2.dp,
        modifier = modifier.border(
            width = 1.dp,
            color = if (isConnected) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.outline
            },
            shape = RoundedCornerShape(16.dp),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isConnected) {
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            }
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = null,
                        tint = if (isConnected) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.section_android_auto),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = autoTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Text(
                text = autoSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val surfaceStatusRes = when (uiState.carMapState) {
                MapRenderState.NO_SURFACE -> R.string.car_surface_no_surface
                MapRenderState.LOADING -> R.string.car_surface_loading
                MapRenderState.READY -> R.string.car_surface_ready
                MapRenderState.ERROR -> R.string.car_surface_error
                MapRenderState.RENDER_PROCESS_GONE -> R.string.car_surface_crashed
            }
            val surfaceStatusColor = when (uiState.carMapState) {
                MapRenderState.READY -> MaterialTheme.colorScheme.secondary
                MapRenderState.ERROR,
                MapRenderState.RENDER_PROCESS_GONE -> MaterialTheme.colorScheme.error
                MapRenderState.LOADING -> MaterialTheme.colorScheme.primary
                MapRenderState.NO_SURFACE -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = "${stringResource(R.string.car_info_surface_title)}: ${stringResource(surfaceStatusRes)}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = surfaceStatusColor,
                modifier = Modifier.testTag("car_surface_status_text"),
            )
            Text(
                text = stringResource(R.string.android_auto_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun GpsStatusCard(
    uiState: CyberMapsUiState,
    onRequestLocation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val gpsStatus = if (!uiState.hasLocationPermission) {
                LocationStatus.PERMISSION_DENIED
            } else {
                uiState.locationStatus
            }
            val isGpsHealthy = gpsStatus == LocationStatus.ACTIVE
            val isGpsError = gpsStatus == LocationStatus.PERMISSION_DENIED ||
                gpsStatus == LocationStatus.GPS_DISABLED ||
                gpsStatus == LocationStatus.LOST
            val gpsTitle = when (gpsStatus) {
                LocationStatus.PERMISSION_DENIED -> stringResource(R.string.status_location_denied)
                LocationStatus.GPS_DISABLED -> stringResource(R.string.car_gps_disabled)
                LocationStatus.LOST -> stringResource(R.string.car_gps_lost)
                LocationStatus.SEARCHING -> stringResource(R.string.label_waiting_gps)
                LocationStatus.ACTIVE -> stringResource(R.string.status_location_granted)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = if (isGpsError) {
                        Icons.Rounded.GpsOff
                    } else {
                        Icons.Rounded.GpsFixed
                    },
                    contentDescription = null,
                    tint = when {
                        isGpsHealthy -> MaterialTheme.colorScheme.secondary
                        isGpsError -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = gpsTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("gps_status_title"),
                    )
                    val loc = uiState.location
                    if (uiState.hasLocationPermission && loc != null) {
                        val subtitleText = if (loc.hasSpeed) {
                            String.format(
                                Locale.GERMANY,
                                "%.4f, %.4f  •  %.0f km/h",
                                loc.latitude,
                                loc.longitude,
                                loc.speedKmh,
                            )
                        } else {
                            String.format(
                                Locale.GERMANY,
                                "%.4f, %.4f",
                                loc.latitude,
                                loc.longitude,
                            )
                        }
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (uiState.hasLocationPermission && gpsStatus == LocationStatus.SEARCHING) {
                        Text(
                            text = stringResource(R.string.label_waiting_gps),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (!uiState.hasLocationPermission) {
                Button(
                    onClick = onRequestLocation,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("grant_location_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_grant_location))
                }
            }
        }
    }
}

@Composable
private fun BluetoothStatusCard(
    uiState: CyberMapsUiState,
    onRequestBluetooth: () -> Unit,
    onOpenAndroidAuto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val diag = uiState.diagnostics
    val btConnected = diag.isBluetoothAudioConnected
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (btConnected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        modifier = modifier.border(
            width = 1.dp,
            color = if (btConnected) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.outline
            },
            shape = RoundedCornerShape(16.dp),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = if (btConnected) {
                        Icons.Rounded.BluetoothConnected
                    } else {
                        Icons.Rounded.Bluetooth
                    },
                    contentDescription = null,
                    tint = if (btConnected) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.section_bt_status),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = when {
                            !diag.hasBluetoothPermission -> stringResource(R.string.status_bt_permission_needed)
                            btConnected -> stringResource(R.string.status_bt_connected)
                            else -> stringResource(R.string.status_bt_disconnected)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Text(
                text = stringResource(R.string.diag_bluetooth_wireless_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!diag.hasBluetoothPermission) {
                    FilledTonalButton(
                        onClick = onRequestBluetooth,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("grant_bluetooth_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_grant_bluetooth),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                OutlinedButton(
                    onClick = onOpenAndroidAuto,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_android_auto_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_open_android_auto),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AndroidAutoInstallerCard(
    isFromPlayStore: Boolean,
    onCopyAdbCommand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isFromPlayStore) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        },
        modifier = modifier.border(
            width = 1.dp,
            color = if (isFromPlayStore) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            },
            shape = RoundedCornerShape(16.dp),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = if (isFromPlayStore) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Text(
                    text = if (isFromPlayStore) {
                        stringResource(R.string.diag_play_ok)
                    } else {
                        stringResource(R.string.diag_sideload_title)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (!isFromPlayStore) {
                Text(
                    text = stringResource(R.string.diag_sideload_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = AndroidAutoDiagnostics.ADB_INSTALL_COMMAND,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                OutlinedButton(
                    onClick = onCopyAdbCommand,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("copy_adb_command_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_copy_adb))
                }
            }
        }
    }
}

@Composable
private fun SheetActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(52.dp)
            .testTag(testTag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
