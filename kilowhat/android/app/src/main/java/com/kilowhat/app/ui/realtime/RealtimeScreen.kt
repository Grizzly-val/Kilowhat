package com.kilowhat.app.ui.realtime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Contactless
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kilowhat.app.R
import com.kilowhat.app.data.ble.BleState
import com.kilowhat.app.data.ble.KilowhatBleClient
import com.kilowhat.app.ui.ConnectionSource
import com.kilowhat.app.ui.RealtimeUiState
import com.kilowhat.app.ui.theme.AmberOnWarningContainer
import com.kilowhat.app.ui.theme.AmberWarning
import com.kilowhat.app.ui.theme.AmberWarningContainer
import com.kilowhat.app.ui.theme.JetBrainsMono
import com.kilowhat.app.ui.theme.SparkCyan
import com.kilowhat.app.ui.theme.SparkCyanFixed
import com.kilowhat.app.ui.theme.SparkCyanFixedDim
import com.kilowhat.app.ui.theme.SparkNavy
import com.kilowhat.app.ui.theme.SparkNavyMuted
import com.kilowhat.app.ui.theme.SparkOnCyanFixedVariant
import com.kilowhat.app.ui.theme.SparkTelemetry
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

private val exactNumberFormatter = DecimalFormat("0.####", DecimalFormatSymbols(Locale.US))

private fun formatTelemetryNumber(value: Double): String =
    exactNumberFormatter.format(value)

/**
 * Display-only rebrand of the advertised BLE name. The ESP32 still advertises with the
 * [KilowhatBleClient.DEVICE_NAME_PREFIX] prefix, and scanning relies on it, so only the label changes.
 */
private fun displayDeviceName(name: String): String =
    if (name.startsWith(KilowhatBleClient.DEVICE_NAME_PREFIX)) {
        "SPARK_" + name.removePrefix(KilowhatBleClient.DEVICE_NAME_PREFIX)
    } else {
        name
    }

private val CardShape = RoundedCornerShape(16.dp)
private const val SPARKLINE_CAPACITY = 40

@Composable
fun RealtimeScreen(
    state: RealtimeUiState,
    onNfcClick: () -> Unit,
    onManualBluetoothClick: () -> Unit,
    onConnectDemoScript: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onEditOutletClick: () -> Unit,
    onDismissEditOutlet: () -> Unit,
    onSaveOutletName: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.isEditOutletDialogOpen) {
        OutletRenameDialog(
            outletId = state.outletId,
            initialCustomName = state.outletCustomName,
            isSaving = state.isSavingOutletName,
            errorMessage = state.outletDialogError,
            onDismiss = onDismissEditOutlet,
            onConfirm = onSaveOutletName
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!state.isConnected) {
            DisconnectedRealtimeContent(
                state = state,
                onNfcClick = onNfcClick,
                onManualBluetoothClick = onManualBluetoothClick,
                onConnectDemoScript = onConnectDemoScript,
                onDisconnect = onDisconnect,
                onOpenAppSettings = onOpenAppSettings
            )
        } else {
            ConnectedRealtimeContent(
                state = state,
                onManualBluetoothClick = onManualBluetoothClick,
                onConnectDemoScript = onConnectDemoScript,
                onEditOutletClick = onEditOutletClick,
                onDisconnect = onDisconnect
            )
        }
    }
}

@Composable
private fun DisconnectedRealtimeContent(
    state: RealtimeUiState,
    onNfcClick: () -> Unit,
    onManualBluetoothClick: () -> Unit,
    onConnectDemoScript: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val (statusDotColor, statusPillContainer, statusTextColor, statusLabel) = when {
        state.connectionSource == ConnectionSource.BLE && state.bleState is BleState.Scanning ->
            StatusBadgeStyle(
                dotColor = SparkCyan,
                containerColor = SparkCyanFixed,
                textColor = SparkOnCyanFixedVariant,
                label = "Scanning"
            )
        state.connectionSource == ConnectionSource.BLE && state.bleState is BleState.Connecting ->
            StatusBadgeStyle(
                dotColor = SparkCyan,
                containerColor = SparkCyanFixed,
                textColor = SparkOnCyanFixedVariant,
                label = "Connecting"
            )
        state.connectionSource == ConnectionSource.BLE && state.bleState is BleState.Reconnecting ->
            StatusBadgeStyle(
                dotColor = AmberWarning,
                containerColor = AmberWarningContainer,
                textColor = AmberWarning,
                label = "Reconnecting (attempt ${state.bleState.attempt})"
            )
        state.isPairing ->
            StatusBadgeStyle(
                dotColor = SparkCyan,
                containerColor = SparkCyanFixed,
                textColor = SparkOnCyanFixedVariant,
                label = "Connecting"
            )
        !state.connectionError.isNullOrBlank() || state.bleState is BleState.Error ->
            StatusBadgeStyle(
                dotColor = MaterialTheme.colorScheme.error,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                textColor = MaterialTheme.colorScheme.onErrorContainer,
                label = "Error"
            )
        else ->
            StatusBadgeStyle(
                dotColor = MaterialTheme.colorScheme.outline,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                label = "DISCONNECTED"
            )
    }

    // Hero instructions card
    SparkCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SparkNavy),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.spark_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 52.dp, height = 28.dp)
                    )
                }
                Column {
                    Surface(
                        color = statusPillContainer,
                        shape = CircleShape
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            StatusDot(color = statusDotColor)
                            Spacer(modifier = Modifier.width(6.dp))
                            LabelCaps(text = statusLabel, color = statusTextColor)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Connect to a Smart Outlet",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Text(
                text = "Pair with a SPARK smart outlet adapter over BLE or the Demo Python script to stream real-time power draw (Watts, Volts, Amperes) and automatically identify plugged-in appliances by their RFID tag.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    // BLE active connection progress card (Scanning, Connecting, Reconnecting)
    AnimatedVisibility(
        visible = state.isBleBusy,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        val progressMessage = when (val bleState = state.bleState) {
            is BleState.Scanning -> "Scanning for SPARK adapter…"
            is BleState.Connecting -> "Connecting to SPARK adapter…"
            is BleState.Reconnecting -> "Reconnecting to adapter (attempt ${bleState.attempt})…"
            else -> "Connecting…"
        }
        val dotColor = if (state.bleState is BleState.Reconnecting) {
            AmberWarning
        } else {
            MaterialTheme.colorScheme.primary
        }

        SparkCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp,
                    color = dotColor
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusDot(color = dotColor)
                        LabelCaps(text = statusLabel, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Text(
                        text = progressMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    shape = CircleShape
                ) {
                    Text("Cancel")
                }
            }
        }
    }

    // Error alert banner with Retry (and Open Settings when permissions were denied)
    AnimatedVisibility(
        visible = !state.connectionError.isNullOrBlank(),
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Card(
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusDot(color = MaterialTheme.colorScheme.error)
                            LabelCaps(text = "Error", color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = state.connectionError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.isPermissionDenied) {
                        OutlinedButton(
                            onClick = onOpenAppSettings,
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("App Settings")
                        }
                    }

                    Button(
                        onClick = {
                            if (state.connectionSource == ConnectionSource.DEMO_SCRIPT) {
                                onConnectDemoScript()
                            } else {
                                onManualBluetoothClick()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
            }
        }
    }

    // Connection methods card
    SparkCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Choose Connection Method",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )

            Button(
                onClick = onConnectDemoScript,
                enabled = !state.isPairing,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SparkNavy,
                    contentColor = SparkCyan
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (state.isPairing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = SparkCyan
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Connecting to Simulator…", color = Color.White)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Terminal,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Demo PY Script",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }

            FilledTonalButton(
                onClick = onNfcClick,
                enabled = false,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Nfc,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Connect thru NFC",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            OutlinedButton(
                onClick = onManualBluetoothClick,
                enabled = !state.isPairing && !state.isBleBusy,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (state.isBleBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    val busyLabel = when (val bleState = state.bleState) {
                        is BleState.Scanning -> "Scanning…"
                        is BleState.Connecting -> "Connecting…"
                        is BleState.Reconnecting -> "Reconnecting (attempt ${bleState.attempt})…"
                        else -> "Connecting…"
                    }
                    Text(
                        text = busyLabel,
                        style = MaterialTheme.typography.labelLarge
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Bluetooth,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Manual Bluetooth Connection",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectedRealtimeContent(
    state: RealtimeUiState,
    onManualBluetoothClick: () -> Unit,
    onConnectDemoScript: () -> Unit,
    onEditOutletClick: () -> Unit,
    onDisconnect: () -> Unit
) {
    val isBleSource = state.connectionSource == ConnectionSource.BLE
    val connectedDeviceName = displayDeviceName(
        when (val bleState = state.bleState) {
            is BleState.Connected -> bleState.deviceName
            else -> if (state.outletId.isNotBlank()) {
                "${KilowhatBleClient.DEVICE_NAME_PREFIX}${state.outletId}"
            } else {
                KilowhatBleClient.DEFAULT_DEVICE_NAME
            }
        }
    )

    val isHeaderWarning = isBleSource &&
        (state.bleState is BleState.Reconnecting || state.isStreamStale)
    val headerStatusText = when {
        isBleSource && state.bleState is BleState.Reconnecting ->
            "Reconnecting (attempt ${state.bleState.attempt})"
        isBleSource && state.isStreamStale ->
            "Connected to $connectedDeviceName • No data from adapter"
        isBleSource ->
            "Connected to $connectedDeviceName"
        else ->
            "LIVE STREAM • 1 Hz"
    }

    // 1. Connected outlet card with edit button
    SparkCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isHeaderWarning) {
                        StatusDot(color = AmberWarning)
                    } else {
                        PulsingDot(color = MaterialTheme.colorScheme.primary, haloColor = SparkCyanFixedDim)
                    }
                    LabelCaps(
                        text = headerStatusText,
                        color = if (isHeaderWarning) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                Text(
                    text = state.resolvedOutletTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (state.hasCustomOutletName && state.outletId.isNotBlank()) {
                    Text(
                        text = state.outletId,
                        style = SparkTelemetry.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(
                onClick = onEditOutletClick,
                enabled = state.outletId.isNotBlank(),
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Edit Outlet Name",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    // Stale stream or Reconnecting banner while viewing live telemetry
    AnimatedVisibility(
        visible = isBleSource && (state.isStreamStale || state.bleState is BleState.Reconnecting),
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        val bannerText = when (val bleState = state.bleState) {
            is BleState.Reconnecting ->
                "Connection interrupted. Reconnecting (attempt ${bleState.attempt})…"
            else ->
                "No data from adapter"
        }

        Card(
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = AmberWarningContainer
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.bleState is BleState.Reconnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = AmberWarning
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = AmberWarning,
                        modifier = Modifier.size(20.dp)
                    )
                }
                StatusDot(color = AmberWarning)
                Text(
                    text = bannerText,
                    style = MaterialTheme.typography.labelLarge,
                    color = AmberOnWarningContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 2. Hero real-time power draw card
    HeroPowerCard(state = state, isBleSource = isBleSource)

    // 3. Volts & Amperes grid
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val isHighVoltage = state.voltage >= 242.0
        TelemetryMetricCard(
            label = "Volts",
            unit = "V",
            value = formatTelemetryNumber(state.voltage),
            caption = if (isHighVoltage) "High voltage" else "Nominal",
            isHighlighted = isHighVoltage,
            modifier = Modifier.weight(1f)
        )
        TelemetryMetricCard(
            label = "Amperes",
            unit = "A",
            value = formatTelemetryNumber(state.current),
            caption = if (state.watts > 0.0) "Load active" else "Idle",
            isHighlighted = false,
            modifier = Modifier.weight(1f)
        )
    }

    // 4. Active appliance card
    ActiveApplianceCard(state = state)

    // 5. Connection controls
    SparkCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column {
                Text(
                    text = "Connection Controls",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(
                        imageVector = if (isBleSource) Icons.Outlined.Bluetooth else Icons.Outlined.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isBleSource) "BLE • $connectedDeviceName" else "Demo script • 1 Hz",
                        style = SparkTelemetry.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainer)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onDisconnect,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    elevation = null,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LinkOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Disconnect", style = MaterialTheme.typography.labelLarge)
                }

                Button(
                    onClick = onManualBluetoothClick,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SparkCyanFixed,
                        contentColor = SparkOnCyanFixedVariant
                    ),
                    elevation = null,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBleSource) "Re-sync BLE" else "Connect BLE",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            if (isBleSource) {
                TextButton(
                    onClick = onConnectDemoScript,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Terminal,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Switch to Demo PY Script")
                }
            }
        }
    }
}

@Composable
private fun HeroPowerCard(state: RealtimeUiState, isBleSource: Boolean) {
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = SparkNavy),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Soft ambient cyan glows (top-right and bottom-left)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(SparkCyan.copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(size.width + 20f, -20f),
                            radius = size.width * 0.55f
                        ),
                        radius = size.width * 0.55f,
                        center = Offset(size.width + 20f, -20f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(SparkCyanFixedDim.copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(size.width * 0.35f, size.height + 30f),
                            radius = size.width * 0.5f
                        ),
                        radius = size.width * 0.5f,
                        center = Offset(size.width * 0.35f, size.height + 30f)
                    )
                }
                .padding(20.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Bolt,
                            contentDescription = null,
                            tint = SparkCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        LabelCaps(text = "Real-Time Power Draw", color = SparkCyan)
                    }

                    if (state.isGridSurgeWarning) {
                        Surface(
                            color = AmberWarningContainer,
                            shape = CircleShape
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = AmberWarning,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                LabelCaps(text = "Grid Surge", color = AmberWarning)
                            }
                        }
                    } else {
                        Surface(
                            color = Color.White.copy(alpha = 0.10f),
                            shape = CircleShape
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                StatusDot(color = SparkCyan, size = 6)
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (isBleSource) "BLE Stream" else "1 Hz Demo",
                                    style = SparkTelemetry.Small.copy(fontWeight = FontWeight.SemiBold),
                                    color = SparkCyanFixed
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = formatTelemetryNumber(state.watts),
                        style = SparkTelemetry.Large.copy(
                            fontSize = 44.sp,
                            lineHeight = 52.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "W",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        ),
                        color = SparkCyan,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }

                LabelCaps(text = "Watts", color = SparkNavyMuted)

                Spacer(modifier = Modifier.height(12.dp))

                PowerSparkline(
                    watts = state.watts,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                )

                if (state.energyWh != null && state.frequency != null && state.powerFactor != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = Color.White.copy(alpha = 0.05f),
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HeroMetaText(label = "Energy: ", value = String.format(Locale.US, "%.3f Wh", state.energyWh))
                            HeroMetaText(label = "", value = "•", valueColor = SparkNavyMuted)
                            HeroMetaText(label = "", value = String.format(Locale.US, "%.1f Hz", state.frequency))
                            HeroMetaText(label = "", value = "•", valueColor = SparkNavyMuted)
                            HeroMetaText(label = "PF: ", value = String.format(Locale.US, "%.2f", state.powerFactor))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetaText(label: String, value: String, valueColor: Color = Color.White) {
    Row {
        if (label.isNotEmpty()) {
            Text(text = label, style = SparkTelemetry.Small, color = SparkNavyMuted)
        }
        Text(text = value, style = SparkTelemetry.Small, color = valueColor)
    }
}

/**
 * Live area sparkline of recent watts readings. The sample buffer is UI-local only:
 * it is fed from the existing [RealtimeUiState.watts] value and is not persisted anywhere.
 */
@Composable
private fun PowerSparkline(watts: Double, modifier: Modifier = Modifier) {
    val samples = remember { mutableStateListOf<Float>() }

    LaunchedEffect(watts) {
        samples.add(watts.toFloat())
        while (samples.size > SPARKLINE_CAPACITY) {
            samples.removeAt(0)
        }
    }

    val headPulse = rememberInfiniteTransition(label = "sparkHead")
    val haloRadius by headPulse.animateFloat(
        initialValue = 3.5f,
        targetValue = 9f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1000), RepeatMode.Restart),
        label = "sparkHeadRadius"
    )

    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas

        val maxValue = samples.max()
        val minValue = samples.min()
        val range = (maxValue - minValue).takeIf { it > 0.0001f } ?: 1f
        val verticalPadding = size.height * 0.15f
        val usableHeight = size.height - verticalPadding * 2
        val stepX = size.width / (SPARKLINE_CAPACITY - 1)
        val startX = size.width - stepX * (samples.size - 1)

        fun pointAt(index: Int): Offset {
            val normalized = if (maxValue == minValue) 0.5f else (samples[index] - minValue) / range
            return Offset(
                x = startX + stepX * index,
                y = verticalPadding + usableHeight * (1f - normalized)
            )
        }

        val linePath = Path()
        val first = pointAt(0)
        linePath.moveTo(first.x, first.y)
        for (i in 1 until samples.size) {
            val prev = pointAt(i - 1)
            val current = pointAt(i)
            val midX = (prev.x + current.x) / 2f
            linePath.cubicTo(midX, prev.y, midX, current.y, current.x, current.y)
        }

        val head = pointAt(samples.size - 1)
        val areaPath = Path().apply {
            addPath(linePath)
            lineTo(head.x, size.height)
            lineTo(first.x, size.height)
            close()
        }

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                colors = listOf(SparkCyan.copy(alpha = 0.45f), SparkCyan.copy(alpha = 0f))
            )
        )
        drawPath(
            path = linePath,
            color = SparkCyan,
            style = Stroke(
                width = 2.5.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
        drawCircle(
            color = SparkCyan.copy(alpha = 0.75f * (1f - (haloRadius - 3.5f) / 5.5f)),
            radius = haloRadius.dp.toPx(),
            center = head
        )
        drawCircle(color = Color.White, radius = 3.dp.toPx(), center = head)
    }
}

@Composable
private fun ActiveApplianceCard(state: RealtimeUiState) {
    SparkCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Power,
                    contentDescription = null,
                    tint = if (state.isAppliancePluggedIn) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    modifier = Modifier.size(26.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    LabelCaps(text = "Active Appliance", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = CircleShape
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Contactless,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "RFID",
                                style = SparkTelemetry.Small.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!state.isAppliancePluggedIn) {
                    Text(
                        text = "No appliance plugged in",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val customName = state.activeApplianceDisplayName?.takeIf { it.isNotBlank() }
                    val displayName = customName ?: state.activeApplianceRfid
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.activeApplianceRfid,
                        style = SparkTelemetry.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val statusPill = when {
                        state.watts == 0.0 -> "Standby"
                        customName == null || customName == state.activeApplianceRfid -> "Unattributed load"
                        else -> null
                    }
                    if (statusPill != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                StatusDot(color = MaterialTheme.colorScheme.outline, size = 6)
                                Spacer(modifier = Modifier.width(6.dp))
                                LabelCaps(
                                    text = statusPill,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class StatusBadgeStyle(
    val dotColor: Color,
    val containerColor: Color,
    val textColor: Color,
    val label: String
)

@Composable
private fun TelemetryMetricCard(
    label: String,
    unit: String,
    value: String,
    caption: String,
    isHighlighted: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (isHighlighted) {
                AmberWarningContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LabelCaps(
                    text = label,
                    color = if (isHighlighted) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = "RMS",
                        style = SparkTelemetry.Small.copy(fontSize = 10.sp, lineHeight = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = SparkTelemetry.Large.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold),
                    color = if (isHighlighted) AmberOnWarningContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = unit,
                    style = SparkTelemetry.Medium.copy(fontWeight = FontWeight.Bold),
                    color = if (isHighlighted) AmberWarning else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusDot(
                    color = if (isHighlighted) AmberWarning else MaterialTheme.colorScheme.primary,
                    size = 6
                )
                Text(
                    text = caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ---- Shared SPARK building blocks -------------------------------------------------------------

@Composable
private fun SparkCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
        content = content
    )
}

@Composable
private fun LabelCaps(text: String, color: Color, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text = text.uppercase(Locale.US),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun StatusDot(color: Color, size: Int = 8) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(color)
    )
}

/** Solid dot with an expanding, fading halo (the design's "animate-ping"). */
@Composable
private fun PulsingDot(color: Color, haloColor: Color) {
    val ping = rememberInfiniteTransition(label = "ping")
    val progress by ping.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1000), RepeatMode.Restart),
        label = "pingProgress"
    )
    Box(modifier = Modifier.size(8.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .graphicsLayer {
                    scaleX = 1f + progress
                    scaleY = 1f + progress
                    alpha = 0.75f * (1f - progress)
                }
                .clip(CircleShape)
                .background(haloColor)
        )
        StatusDot(color = color)
    }
}
