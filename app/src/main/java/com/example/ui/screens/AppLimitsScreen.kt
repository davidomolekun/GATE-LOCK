package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.InstalledAppUiModel
import com.example.data.UiState
import com.example.data.UnlockMode
import com.example.ui.components.AppIconBadge
import com.example.ui.components.GateCard
import com.example.ui.components.ShimmerListPlaceholder
import com.example.ui.components.StatusPill
import com.example.ui.components.formatMinutesHuman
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

@Composable
fun AppLimitsScreen(
    appsState: UiState<List<InstalledAppUiModel>>,
    onToggleTracking: (InstalledAppUiModel, Boolean) -> Unit,
    onUpdateDailyLimit: (InstalledAppUiModel, Int) -> Unit,
    onUpdateUnlockMode: (InstalledAppUiModel, UnlockMode) -> Unit,
    onTriggerHardLock: (InstalledAppUiModel, Int, UnlockMode) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var hardLockTarget by remember { mutableStateOf<InstalledAppUiModel?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepCharcoal)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Text(
            text = "App Limits",
            style = MaterialTheme.typography.displaySmall,
            color = TextPrimary
        )
        Text(
            text = "Configure daily allowances, Hard Locks, and unlock rules.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search installed apps…", color = TextMuted) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("app_limits_search_input"),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SlateSurface,
                unfocusedContainerColor = SlateSurface,
                focusedBorderColor = ElectricMint,
                unfocusedBorderColor = SubtleBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            )
        )

        Spacer(Modifier.height(12.dp))

        when (appsState) {
            is UiState.Loading -> ShimmerListPlaceholder(count = 5)
            is UiState.Error -> {
                GateCard(borderColor = LockedCrimson.copy(alpha = 0.45f)) {
                    Text(appsState.message, color = LockedCrimson, style = MaterialTheme.typography.bodyMedium)
                }
            }
            is UiState.Success -> {
                val filtered = remember(appsState.data, searchQuery) {
                    val q = searchQuery.trim().lowercase()
                    if (q.isEmpty()) appsState.data
                    else appsState.data.filter {
                        it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                    }
                }
                if (filtered.isEmpty()) {
                    GateCard {
                        Text(
                            text = "No matching apps found.",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "Try clearing your search filter.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            AppLimitRowCard(
                                app = app,
                                onToggleTracking = { enabled -> onToggleTracking(app, enabled) },
                                onUpdateDailyLimit = { mins -> onUpdateDailyLimit(app, mins) },
                                onUpdateUnlockMode = { mode -> onUpdateUnlockMode(app, mode) },
                                onOpenHardLock = { hardLockTarget = app }
                            )
                        }
                    }
                }
            }
        }
    }

    hardLockTarget?.let { target ->
        HardLockConfigDialog(
            app = target,
            onDismiss = { hardLockTarget = null },
            onConfirm = { mins, mode ->
                hardLockTarget = null
                onTriggerHardLock(target, mins, mode)
            }
        )
    }
}

@Composable
private fun AppLimitRowCard(
    app: InstalledAppUiModel,
    onToggleTracking: (Boolean) -> Unit,
    onUpdateDailyLimit: (Int) -> Unit,
    onUpdateUnlockMode: (UnlockMode) -> Unit,
    onOpenHardLock: () -> Unit
) {
    val now = System.currentTimeMillis()
    val isLocked = app.isEffectivelyLocked(now)
    val isLow = app.trackingEnabled && !isLocked && app.remainingMinutes() <= 5
    var sliderValue by remember(app.packageName, app.dailyLimitMinutes) {
        mutableFloatStateOf(app.dailyLimitMinutes.toFloat())
    }

    GateCard(
        borderColor = when {
            isLocked -> LockedCrimson.copy(alpha = 0.5f)
            isLow -> WarningAmber.copy(alpha = 0.45f)
            app.trackingEnabled -> ElectricMint.copy(alpha = 0.35f)
            else -> SubtleBorder
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIconBadge(
                icon = app.icon,
                appName = app.appName,
                accentFallback = if (isLocked) LockedCrimson else ElectricMint
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(app.appName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Spacer(Modifier.height(2.dp))
                val usageText = "Used ${app.usedMinutesToday}m today"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(usageText, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    if (isLocked) {
                        StatusPill("LOCKED", LockedCrimson)
                    } else if (isLow) {
                        StatusPill("${app.remainingMinutes()}m left", WarningAmber)
                    }
                }
            }
            Switch(
                checked = app.trackingEnabled,
                onCheckedChange = onToggleTracking,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = DeepCharcoal,
                    checkedTrackColor = ElectricMint,
                    uncheckedThumbColor = TextSecondary,
                    uncheckedTrackColor = SubtleBorder
                ),
                modifier = Modifier.testTag("toggle_track_${app.packageName}")
            )
        }

        if (app.trackingEnabled) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Daily Limit", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Text(
                    "${sliderValue.toInt()} min",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricMint
                )
            }
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { onUpdateDailyLimit(sliderValue.toInt()) },
                valueRange = 5f..180f,
                colors = SliderDefaults.colors(
                    thumbColor = ElectricMint,
                    activeTrackColor = ElectricMint,
                    inactiveTrackColor = SubtleBorder
                ),
                modifier = Modifier.testTag("slider_limit_${app.packageName}")
            )

            Text("Unlock Rule", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                UnlockMode.entries.forEach { mode ->
                    FilterChip(
                        selected = app.unlockMode == mode,
                        onClick = { onUpdateUnlockMode(mode) },
                        label = { Text(mode.shortLabel, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricMintDim,
                            selectedLabelColor = ElectricMint
                        ),
                        modifier = Modifier.testTag("mode_${mode.name}_${app.packageName}")
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenHardLock,
                border = BorderStroke(1.dp, LockedCrimson.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("hard_lock_${app.packageName}")
            ) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = LockedCrimson,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isLocked) "Extend Hard Lock" else "Trigger Hard Lock",
                    color = LockedCrimson,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun HardLockConfigDialog(
    app: InstalledAppUiModel,
    onDismiss: () -> Unit,
    onConfirm: (Int, UnlockMode) -> Unit
) {
    var durationMinutes by remember { mutableIntStateOf(60) }
    var selectedMode by remember { mutableStateOf(app.unlockMode) }
    val presets = listOf(30, 60, 120, 480)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        title = {
            Text("Hard Lock ${app.appName}", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Immediately blocks ${app.appName} and kicks you back to Home if opened.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Text("Lock Duration", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { mins ->
                        FilterChip(
                            selected = durationMinutes == mins,
                            onClick = { durationMinutes = mins },
                            label = { Text(formatMinutesHuman(mins)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LockedCrimson.copy(alpha = 0.2f),
                                selectedLabelColor = LockedCrimson
                            )
                        )
                    }
                }
                Text("Unlock Mode", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    UnlockMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text("${mode.label} — ${mode.description}") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricMintDim,
                                selectedLabelColor = ElectricMint
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(durationMinutes, selectedMode) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = LockedCrimson,
                    contentColor = TextPrimary
                ),
                modifier = Modifier.testTag("confirm_hard_lock_button")
            ) {
                Text("Activate Hard Lock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}
