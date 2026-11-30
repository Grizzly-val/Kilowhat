package com.kilowhat.app.ui

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.kilowhat.app.ui.settings.ServerSettingsDialog
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kilowhat.app.R
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kilowhat.app.data.ble.BleState
import com.kilowhat.app.data.ble.KilowhatBleClient
import com.kilowhat.app.ui.devices.DevicesScreen
import com.kilowhat.app.ui.realtime.RealtimeScreen
import com.kilowhat.app.ui.theme.AmberWarning
import com.kilowhat.app.ui.theme.AmberWarningContainer
import com.kilowhat.app.ui.theme.SparkCyan
import com.kilowhat.app.ui.theme.SparkCyanFixed
import com.kilowhat.app.ui.theme.SparkOnCyanFixed

enum class KilowhatTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    REALTIME(
        route = "realtime",
        label = "Real-Time",
        selectedIcon = Icons.Filled.Bolt,
        unselectedIcon = Icons.Outlined.Bolt
    ),
    DEVICES(
        route = "devices",
        label = "Devices",
        selectedIcon = Icons.Filled.Power,
        unselectedIcon = Icons.Outlined.Power
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KilowhatApp(viewModel: KilowhatViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val realtimeState by viewModel.realtimeState.collectAsStateWithLifecycle()
    val devicesState by viewModel.devicesState.collectAsStateWithLifecycle()
    val detailState by viewModel.detailState.collectAsStateWithLifecycle()
    val namingDialogState by viewModel.namingDialogState.collectAsStateWithLifecycle()
    val serverConfig by viewModel.serverConfig.collectAsStateWithLifecycle()
    var isServerSettingsOpen by rememberSaveable { mutableStateOf(false) }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK ||
            KilowhatBleClient.isBluetoothAdapterEnabled(context)
        ) {
            viewModel.connectManualBluetooth()
        } else {
            viewModel.onBluetoothEnableDeclined()
        }
    }

    val proceedWithBluetoothCheck: () -> Unit = {
        if (KilowhatBleClient.isBluetoothAdapterEnabled(context)) {
            viewModel.connectManualBluetooth()
        } else {
            val enableIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            runCatching {
                enableBluetoothLauncher.launch(enableIntent)
            }.onFailure {
                viewModel.onBluetoothEnableDeclined()
            }
        }
    }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissionsMap ->
        val allGranted = permissionsMap.isNotEmpty() &&
            permissionsMap.values.all { it } &&
            KilowhatBleClient.hasRequiredPermissions(context)
        if (allGranted) {
            proceedWithBluetoothCheck()
        } else {
            viewModel.onBlePermissionDenied()
        }
    }

    val startManualBluetoothFlow: () -> Unit = {
        when {
            !KilowhatBleClient.hasBleHardware(context) -> {
                viewModel.onBleHardwareUnavailable()
            }
            !KilowhatBleClient.hasRequiredPermissions(context) -> {
                blePermissionLauncher.launch(KilowhatBleClient.requiredPermissions())
            }
            else -> {
                proceedWithBluetoothCheck()
            }
        }
    }

    val openAppSettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    if (isServerSettingsOpen) {
        ServerSettingsDialog(
            currentConfig = serverConfig,
            onDismiss = { isServerSettingsOpen = false },
            onSave = { config ->
                viewModel.updateServerConfig(config)
                isServerSettingsOpen = false
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                shadowElevation = 1.dp
            ) {
                TopAppBar(
                    title = {
                        // The logo PNG is square with transparent padding around the wordmark,
                        // so crop to a wide box to show the mark at header height.
                        Image(
                            painter = painterResource(id = R.drawable.spark_logo),
                            contentDescription = "SPARK logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .height(32.dp)
                                .width(72.dp)
                        )
                    },
                    actions = {
                        if (realtimeState.isConnected) {
                            val isWarningState = realtimeState.connectionSource == ConnectionSource.BLE &&
                                (realtimeState.bleState is BleState.Reconnecting || realtimeState.isStreamStale)
                            val badgeText = when {
                                realtimeState.connectionSource == ConnectionSource.BLE &&
                                    realtimeState.bleState is BleState.Reconnecting -> "Reconnecting"
                                realtimeState.connectionSource == ConnectionSource.BLE &&
                                    realtimeState.isStreamStale -> "No Data"
                                realtimeState.connectionSource == ConnectionSource.BLE -> "BLE Live"
                                else -> "Paired"
                            }

                            LiveStatusPill(
                                text = badgeText,
                                isWarning = isWarningState,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }

                        IconButton(onClick = { isServerSettingsOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "Server settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 0.dp
            ) {
                KilowhatTab.entries.forEach { tab ->
                    val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = KilowhatTab.REALTIME.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(KilowhatTab.REALTIME.route) {
                RealtimeScreen(
                    state = realtimeState,
                    onNfcClick = viewModel::showDemoPlaceholderSnackbar,
                    onManualBluetoothClick = startManualBluetoothFlow,
                    onConnectDemoScript = viewModel::connectDemoScript,
                    onDisconnect = viewModel::disconnect,
                    onOpenAppSettings = openAppSettings,
                    onEditOutletClick = viewModel::openEditOutletDialog,
                    onDismissEditOutlet = viewModel::dismissEditOutletDialog,
                    onSaveOutletName = viewModel::saveOutletName
                )
            }

            composable(KilowhatTab.DEVICES.route) {
                DevicesScreen(
                    devicesState = devicesState,
                    detailState = detailState,
                    namingDialogState = namingDialogState,
                    onScreenVisible = { viewModel.loadDevicesSummary(isRefresh = false) },
                    onRefresh = { viewModel.loadDevicesSummary(isRefresh = true) },
                    onRetry = { viewModel.loadDevicesSummary(isRefresh = false) },
                    onApplianceClick = viewModel::openApplianceDetail,
                    onDetailRetry = viewModel::retryApplianceDetail,
                    onDetailDismiss = viewModel::closeApplianceDetail,
                    onFabClick = {
                        // Prefill with the currently active RFID on the Real-Time stream if one is plugged in
                        val prefill = if (realtimeState.isConnected && realtimeState.isAppliancePluggedIn) {
                            realtimeState.activeApplianceRfid
                        } else {
                            ""
                        }
                        viewModel.openNamingChoiceDialog(prefillRfid = prefill)
                    },
                    onManualInputChoiceClick = viewModel::proceedToManualNamingForm,
                    onCreateGroupChoiceClick = viewModel::proceedToCreateGroupForm,
                    onNamingRfidChange = viewModel::updateNamingRfidInput,
                    onNamingCustomNameChange = viewModel::updateNamingCustomNameInput,
                    onNamingSubmit = viewModel::submitApplianceName,
                    onGroupNameChange = viewModel::updateGroupNameInput,
                    onToggleGroupDevice = viewModel::toggleGroupDeviceSelection,
                    onRetryLoadGroupDevices = viewModel::loadCreateGroupDevices,
                    onCreateGroupSubmit = viewModel::submitCreateGroup,
                    onNamingDismiss = viewModel::dismissNamingDialog
                )
            }
        }
    }
}

/** Header connection pill: pulsing cyan dot + label-caps text (amber when degraded). */
@Composable
private fun LiveStatusPill(
    text: String,
    isWarning: Boolean,
    modifier: Modifier = Modifier
) {
    val pulse = rememberInfiniteTransition(label = "livePulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 750), RepeatMode.Reverse),
        label = "livePulseAlpha"
    )
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 750), RepeatMode.Reverse),
        label = "livePulseScale"
    )

    val containerColor = if (isWarning) AmberWarningContainer else SparkCyanFixed
    val dotColor = if (isWarning) AmberWarning else SparkCyan
    val textColor = if (isWarning) AmberWarning else SparkOnCyanFixed

    Surface(
        color = containerColor,
        shape = CircleShape,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .scale(pulseScale)
                    .graphicsLayer { alpha = pulseAlpha }
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall,
                color = textColor
            )
        }
    }
}
