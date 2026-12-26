package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.InstalledAppUiModel
import com.example.data.PermissionHealth
import com.example.data.RequestStatus
import com.example.data.UiState
import com.example.data.UnlockMode
import com.example.data.UnlockRequest
import com.example.data.UserProfile
import com.example.ui.components.AppIconBadge
import com.example.ui.components.GateCard
import com.example.ui.components.ScreenTimeRing
import com.example.ui.components.ShimmerListPlaceholder
import com.example.ui.components.StatusPill
import com.example.ui.components.formatMinutesHuman
import com.example.ui.components.formatRemainingMillis
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.ElectricMintDim
import com.example.ui.theme.LockedCrimson
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.delay

@Composable
fun DashboardScreen(
    profileState: UiState<UserProfile?>,
    appsState: UiState<List<InstalledAppUiModel>>,
    myRequestsState: UiState<List<UnlockRequest>>,
    permissionHealth: PermissionHealth,
    onOpenPermissionWizard: () -> Unit,
    onQuickLockSession: (Set<String>, Int, UnlockMode) -> Unit,
    onRequestUnlock: (InstalledAppUiModel) -> Unit,
    onRefresh: () -> Unit,
    onOpenJuryTab: () -> Unit
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showQuickLockDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val profile = (profileState as? UiState.Success)?.data
    val apps = (appsState as? UiState.Success)?.data ?: emptyList()
    val myRequests = (myRequestsState as? UiState.Success)?.data ?: emptyList()
    val totalUsedMinutes = apps.sumOf { it.usedMinutesToday }
    val goalMinutes = (profile?.dailyGoalMinutes ?: 180L).toInt().coerceAtLeast(30)
    val lockedApps = apps.filter { it.isEffectivelyLocked(nowMillis) }
    val activeRequests = myRequests.filter { it.parsedStatus == RequestStatus.PENDING }
    val warningApps = apps.filter {
        it.trackingEnabled && !it.isEffectivelyLocked(nowMillis) && it.remainingMinutes() in 1..5
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepCharcoal),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "GateLock",
                            style = MaterialTheme.typography.displaySmall,
                            color = TextPrimary
                        )
                        StatusPill("OFFLINE", ElectricMint)
                    }
                    Text(
                        text = if (lockedApps.isEmpty()) "Focus shield armed locally" else "${lockedApps.size} app(s) currently locked",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lockedApps.isEmpty()) ElectricMint else LockedCrimson
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("dashboard_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh usage", tint = TextSecondary)
                }
            }
        }

        // Permission Warning Banner (if core permissions missing)
        if (!permissionHealth.coreReady) {
            item {
                GateCard(
                    borderColor = WarningAmber.copy(alpha = 0.5f),
                    containerColor = WarningAmber.copy(alpha = 0.08f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Complete setup (${permissionHealth.grantedCount}/4)",
                                style = MaterialTheme.typography.titleSmall,
                                color = WarningAmber
                            )
                            Text(
                                "Enable Usage Access & Display Over Apps to auto-block restricted apps.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenPermissionWizard,
                            border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.7f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("dashboard_fix_permissions_btn")
                        ) {
                            Text("Fix", color = WarningAmber)
                        }
                    }
                }
            }
        }

        // Screen Time Hero Ring Card
        item {
            GateCard(contentPadding = 20.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ScreenTimeRing(
                        usedMinutes = totalUsedMinutes,
                        goalMinutes = goalMinutes
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        DashboardMetric(
                            label = "LOCKED",
                            value = "${lockedApps.size}",
                            accent = if (lockedApps.isNotEmpty()) LockedCrimson else ElectricMint
                        )
                        DashboardMetric(
                            label = "PENDING",
                            value = "${activeRequests.size}",
                            accent = if (activeRequests.isNotEmpty()) WarningAmber else TextSecondary
                        )
                        DashboardMetric(
                            label = "REPUTATION",
                            value = "${profile?.reputationScore ?: 0}",
                            accent = ElectricMint
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { showQuickLockDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("quick_lock_session_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricMint,
                            contentColor = DeepCharcoal
                        )
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Quick Lock Session", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Almost Out Of Time Warning
        if (warningApps.isNotEmpty()) {
            item {
                Text(
                    "Under 5 Minutes Left",
                    style = MaterialTheme.typography.titleMedium,
                    color = WarningAmber
                )
            }
            items(warningApps, key = { "warn_${it.packageName}" }) { app ->
                GateCard(borderColor = WarningAmber.copy(alpha = 0.45f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppIconBadge(app.icon, app.appName, accentFallback = WarningAmber)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.appName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(
                                "${app.usedMinutesToday} / ${app.dailyLimitMinutes} min used",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        StatusPill("${app.remainingMinutes()}m left", WarningAmber)
                    }
                }
            }
        }

        // Locked Apps Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Currently Locked",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                StatusPill(
                    label = if (lockedApps.isEmpty()) "All clear" else "${lockedApps.size} active",
                    accent = if (lockedApps.isEmpty()) ElectricMint else LockedCrimson
                )
            }
        }

        if (appsState is UiState.Loading) {
            item { ShimmerListPlaceholder(count = 2) }
        } else if (lockedApps.isEmpty()) {
            item {
                GateCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = ElectricMint,
                            modifier = Modifier.size(28.dp)
                        )
                        Column {
                            Text("No apps locked right now", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(
                                "Set daily limits in App Limits or start a Quick Lock Session above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        } else {
            items(lockedApps, key = { "lock_${it.packageName}" }) { app ->
                val remainingText = if (app.lockedUntilMillis > nowMillis) {
                    formatRemainingMillis(app.lockedUntilMillis, nowMillis)
                } else {
                    "Daily limit reached"
                }
                GateCard(borderColor = LockedCrimson.copy(alpha = 0.45f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppIconBadge(app.icon, app.appName, accentFallback = LockedCrimson)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.appName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(
                                "${app.unlockMode.shortLabel} • $remainingText",
                                style = MaterialTheme.typography.labelMedium,
                                color = LockedCrimson
                            )
                        }
                        if (app.unlockMode != UnlockMode.TIME_LOCK) {
                            OutlinedButton(
                                onClick = { onRequestUnlock(app) },
                                border = BorderStroke(1.dp, SubtleBorder),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("dashboard_unlock_${app.packageName}")
                            ) {
                                Text("Unlock", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = "Strict time-lock",
                                tint = LockedCrimson,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }

        // Active Outgoing Unlock Requests
        if (activeRequests.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Active Unlock Requests",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    TextButton(onClick = onOpenJuryTab) {
                        Text("View All", color = ElectricMint)
                    }
                }
            }
            items(activeRequests, key = { "req_${it.id}" }) { req ->
                val required = req.requiredApprovals.coerceAtLeast(1L)
                val progress = req.approvalsCount.toFloat() / required.toFloat()
                GateCard(borderColor = WarningAmber.copy(alpha = 0.4f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(req.appName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        StatusPill(
                            label = if (req.parsedTargetType == com.example.data.RequestTargetType.FRIEND) {
                                "Code: ${req.challengeCode}"
                            } else {
                                "Local review"
                            },
                            accent = WarningAmber
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = ElectricMint,
                        trackColor = SubtleBorder
                    )
                    Spacer(Modifier.height(6.dp))
                    val expiry = if (req.expiresAtMillis > nowMillis) {
                        "Expires in ${formatRemainingMillis(req.expiresAtMillis, nowMillis)}"
                    } else "Expiring…"
                    Text(expiry, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }

        // Footer hint about total usage tracked
        item {
            GateCard(containerColor = SlateSurface.copy(alpha = 0.65f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = ElectricMint,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        "Tracking ${apps.count { it.trackingEnabled }} app(s) • Today total: ${formatMinutesHuman(totalUsedMinutes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showQuickLockDialog) {
        QuickLockSessionDialog(
            apps = apps,
            onDismiss = { showQuickLockDialog = false },
            onStart = { selected, minutes, mode ->
                showQuickLockDialog = false
                onQuickLockSession(selected, minutes, mode)
            }
        )
    }
}

@Composable
private fun DashboardMetric(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = accent
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
    }
}

@Composable
private fun QuickLockSessionDialog(
    apps: List<InstalledAppUiModel>,
    onDismiss: () -> Unit,
    onStart: (Set<String>, Int, UnlockMode) -> Unit
) {
    var selectedPackages by remember {
        mutableStateOf(
            apps.filter { it.trackingEnabled }.map { it.packageName }.toSet()
                .ifEmpty { apps.take(2).map { it.packageName }.toSet() }
        )
    }
    var selectedDuration by remember { mutableIntStateOf(60) }
    var selectedMode by remember { mutableStateOf(UnlockMode.TIME_LOCK) }
    val durations = listOf(30, 60, 120, 240)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        title = {
            Text("Start Quick Lock Session", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Duration", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    durations.forEach { mins ->
                        FilterChip(
                            selected = selectedDuration == mins,
                            onClick = { selectedDuration = mins },
                            label = { Text(formatMinutesHuman(mins)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricMintDim,
                                selectedLabelColor = ElectricMint
                            )
                        )
                    }
                }
                Text("Unlock Rule", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    UnlockMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.shortLabel) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricMintDim,
                                selectedLabelColor = ElectricMint
                            )
                        )
                    }
                }
                Text("Select Apps (${selectedPackages.size})", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    apps.take(5).forEach { app ->
                        val checked = app.packageName in selectedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedPackages = if (checked) selectedPackages - app.packageName
                                    else selectedPackages + app.packageName
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedPackages = if (isChecked) selectedPackages + app.packageName
                                    else selectedPackages - app.packageName
                                },
                                colors = CheckboxDefaults.colors(checkedColor = ElectricMint)
                            )
                            Text(app.appName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        }
                    }
                    if (apps.isEmpty()) {
                        Text(
                            "No launchable user apps found yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onStart(selectedPackages, selectedDuration, selectedMode) },
                enabled = selectedPackages.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = DeepCharcoal
                ),
                modifier = Modifier.testTag("confirm_quick_lock_btn")
            ) {
                Text("Lock Now")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}
