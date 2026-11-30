package com.kilowhat.app.ui.devices

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.PowerOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kilowhat.app.data.model.ApplianceSummaryDto
import com.kilowhat.app.data.model.GroupSummaryDto
import com.kilowhat.app.ui.ApplianceDetailUiState
import com.kilowhat.app.ui.DevicesUiState
import com.kilowhat.app.ui.NamingDialogUiState
import com.kilowhat.app.ui.theme.JetBrainsMono
import com.kilowhat.app.ui.theme.SparkCyan
import com.kilowhat.app.ui.theme.SparkCyanFixed
import com.kilowhat.app.ui.theme.SparkCyanFixedDim
import com.kilowhat.app.ui.theme.SparkNavy
import com.kilowhat.app.ui.theme.SparkTelemetry
import com.kilowhat.app.util.TimeFormatters
import java.util.Locale

private fun groupStorageKey(group: GroupSummaryDto): String =
    group.groupId?.toString() ?: "unassigned"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    devicesState: DevicesUiState,
    detailState: ApplianceDetailUiState,
    namingDialogState: NamingDialogUiState,
    onScreenVisible: () -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onApplianceClick: (ApplianceSummaryDto) -> Unit,
    onDetailRetry: () -> Unit,
    onDetailDismiss: () -> Unit,
    onFabClick: () -> Unit,
    onManualInputChoiceClick: () -> Unit,
    onCreateGroupChoiceClick: () -> Unit,
    onNamingRfidChange: (String) -> Unit,
    onNamingCustomNameChange: (String) -> Unit,
    onNamingSubmit: () -> Unit,
    onGroupNameChange: (String) -> Unit,
    onToggleGroupDevice: (String) -> Unit,
    onRetryLoadGroupDevices: () -> Unit,
    onCreateGroupSubmit: () -> Unit,
    onNamingDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Store expanded state by group key (group_id or "unassigned") across refreshes and rotations.
    var expandedGroupKeys: Set<String> by rememberSaveable(
        stateSaver = listSaver<Set<String>, String>(
            save = { set: Set<String> -> set.toList() },
            restore = { list: List<String> -> list.toSet() }
        )
    ) {
        mutableStateOf(emptySet<String>())
    }

    // Reload summary whenever the Devices tab becomes visible
    LaunchedEffect(Unit) {
        onScreenVisible()
    }

    if (detailState.isOpen) {
        DeviceDetailSheet(
            state = detailState,
            onRetry = onDetailRetry,
            onDismiss = onDetailDismiss
        )
    }

    RegisterApplianceDialogs(
        state = namingDialogState,
        onManualInputChoiceClick = onManualInputChoiceClick,
        onCreateGroupChoiceClick = onCreateGroupChoiceClick,
        onRfidChange = onNamingRfidChange,
        onCustomNameChange = onNamingCustomNameChange,
        onManualSubmit = onNamingSubmit,
        onGroupNameChange = onGroupNameChange,
        onToggleGroupDevice = onToggleGroupDevice,
        onRetryLoadGroupDevices = onRetryLoadGroupDevices,
        onCreateGroupSubmit = onCreateGroupSubmit,
        onDismiss = onNamingDismiss
    )

    Box(modifier = modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = devicesState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            when {
                devicesState.isLoading && devicesState.groups.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = "Loading devices ledger…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                !devicesState.error.isNullOrBlank() && devicesState.groups.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = devicesState.error,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Button(onClick = onRetry) {
                                Text("Retry")
                            }
                        }
                    }
                }

                devicesState.groups.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DevicesOther,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(52.dp)
                            )
                            Text(
                                text = "No devices yet",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Run a session from the simulator or tap the + button below to register an appliance or create a group.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 16.dp,
                            bottom = 96.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(key = "system_metrics_header") {
                            SystemMetricsCard(totalWhConsumed = devicesState.totalWhConsumed)
                        }

                        item(key = "household_section_header") {
                            HouseholdSectionHeader(nodeCount = devicesState.groups.size)
                        }

                        items(
                            items = devicesState.groups,
                            key = { group -> "group_${groupStorageKey(group)}" }
                        ) { group ->
                            val key = groupStorageKey(group)
                            val isExpanded = key in expandedGroupKeys
                            ExpandableGroupCard(
                                group = group,
                                isExpanded = isExpanded,
                                onToggleExpand = {
                                    expandedGroupKeys = if (isExpanded) {
                                        expandedGroupKeys - key
                                    } else {
                                        expandedGroupKeys + key
                                    }
                                },
                                onApplianceClick = onApplianceClick
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onFabClick,
            shape = RoundedCornerShape(16.dp),
            containerColor = SparkNavy,
            contentColor = SparkCyan,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = "Add appliance or group",
                modifier = Modifier.size(28.dp)
            )
        }
    }
}


@Composable
private fun SystemMetricsCard(totalWhConsumed: Double) {
    val formattedTotal = String.format(Locale.US, "%.3f", totalWhConsumed)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = SparkCyanFixed.copy(alpha = 0.3f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Soft cyan glow blob in the bottom-right corner
                    val center = Offset(size.width - 10.dp.toPx(), size.height - 10.dp.toPx())
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(SparkCyanFixedDim.copy(alpha = 0.25f), Color.Transparent),
                            center = center,
                            radius = 80.dp.toPx()
                        ),
                        radius = 80.dp.toPx(),
                        center = center
                    )
                }
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "System Metrics",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = "Total household consumption",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 36.dp, top = 2.dp, bottom = 8.dp)
            )

            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(start = 36.dp)
            ) {
                Text(
                    text = formattedTotal,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "WH",
                    style = SparkTelemetry.Medium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun HouseholdSectionHeader(nodeCount: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
    ) {
        Text(
            text = "Household Attribution",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = CircleShape
        ) {
            Text(
                text = (if (nodeCount == 1) "1 Node" else "$nodeCount Nodes").uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun ExpandableGroupCard(
    group: GroupSummaryDto,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onApplianceClick: (ApplianceSummaryDto) -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        label = "chevronRotation"
    )
    val formattedGroupTotal = String.format(Locale.US, "%.3f Wh", group.totalWhConsumed)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header row: avatar + group name on left (single line, ellipsized), group total + chevron on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (group.groupId == null) {
                                Icons.Outlined.DevicesOther
                            } else {
                                Icons.Outlined.Person
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = group.groupName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = formattedGroupTotal,
                        style = SparkTelemetry.Medium,
                        color = if (group.totalWhConsumed > 0.0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Collapse group" else "Expand group",
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(chevronRotation)
                    )
                }
            }

            // Expandable body
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                if (group.appliances.isEmpty()) {
                    Text(
                        text = "No appliances in this group",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        group.appliances.forEach { item ->
                            ApplianceSummaryRowItem(
                                item = item,
                                onClick = { onApplianceClick(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApplianceSummaryRowItem(
    item: ApplianceSummaryDto,
    onClick: () -> Unit
) {
    // Exact row label format: "<display_name> | <total_wh_consumed> Wh" (3 decimals, Locale.US)
    val formattedWh = String.format(Locale.US, "%.3f Wh", item.totalWhConsumed)
    val isActive = item.totalWhConsumed > 0.0
    val accentColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val formattedLine = buildAnnotatedString {
        append("${item.displayName} | ")
        withStyle(
            SpanStyle(
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Medium,
                color = accentColor
            )
        ) {
            append(formattedWh)
        }
    }

    val lastUsedFormatted = TimeFormatters.formatLastUsed(item.lastUsed)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isActive) Icons.Outlined.Power else Icons.Outlined.PowerOff,
                contentDescription = null,
                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .size(20.dp)
                    .align(Alignment.Top)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = formattedLine,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!item.customName.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = item.applianceRfid,
                                style = SparkTelemetry.Small.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }

                    val sessionsLabel = if (item.sessionCount == 1L) "1 session" else "${item.sessionCount} sessions"
                    Text(
                        text = if (lastUsedFormatted != null) {
                            "$sessionsLabel • Last used $lastUsedFormatted"
                        } else {
                            "$sessionsLabel • Never used"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "View sessions",
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
