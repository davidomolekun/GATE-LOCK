package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.blocking.PermissionHelper
import com.example.data.PermissionHealth
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.GateCard
import com.example.ui.components.StatusPill
import com.example.ui.components.formatMinutesHuman
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.ElectricMintDim
import com.example.ui.theme.LockedCrimson
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber

@Composable
fun SettingsScreen(
    profileState: UiState<UserProfile?>,
    permissionHealth: PermissionHealth,
    monitorEnabled: Boolean,
    antiBypassGraceUntil: Long,
    onRefreshPermissions: () -> Unit,
    onToggleMonitor: (Boolean) -> Unit,
    onToggleAntiBypass: (Boolean) -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onUpdateDailyGoal: (Int) -> Unit,
    onPairGatekeeper: (String, String) -> Unit,
    onRemoveGatekeeper: (String) -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val profile = (profileState as? UiState.Success)?.data
    var nameInput by remember(profile?.displayName) { mutableStateOf(profile?.displayName ?: "") }
    var friendNameInput by remember { mutableStateOf("") }
    var friendCodeInput by remember { mutableStateOf("") }
    var goalSlider by remember(profile?.dailyGoalMinutes) {
        mutableFloatStateOf((profile?.dailyGoalMinutes ?: 180L).toFloat())
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { onRefreshPermissions() }
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepCharcoal),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary
                )
                StatusPill("100% OFFLINE", ElectricMint)
            }
            Text(
                text = "All limits, usage stats, and approvals stay securely on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        // Offline Mode Status & Local Profile
        item {
            GateCard(borderColor = ElectricMint.copy(alpha = 0.35f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = ElectricMint,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text("Offline-Only Vault Active", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "No sign-in or internet required. Data is saved locally in SQLite + DataStore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { if (it.length <= 60) nameInput = it },
                        label = { Text("Profile name") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("local_profile_name_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricMint,
                            unfocusedBorderColor = SubtleBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                    IconButton(
                        onClick = { onUpdateDisplayName(nameInput) },
                        modifier = Modifier.testTag("save_profile_name_btn")
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = "Save name", tint = ElectricMint)
                    }
                }
            }
        }

        // Permission Health Checklist
        item {
            GateCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Permission Health", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    StatusPill(
                        label = "${permissionHealth.grantedCount}/4 ready",
                        accent = if (permissionHealth.allGranted) ElectricMint else WarningAmber
                    )
                }
                Spacer(Modifier.height(12.dp))
                PermissionChecklistRow(
                    title = "Usage Access",
                    subtitle = "Measures daily foreground time per app",
                    granted = permissionHealth.usageAccessGranted,
                    onClick = { context.startActivity(PermissionHelper.usageAccessIntent()) }
                )
                Spacer(Modifier.height(8.dp))
                PermissionChecklistRow(
                    title = "Display Over Other Apps",
                    subtitle = "Brings the lock overlay forward when triggered",
                    granted = permissionHealth.overlayGranted,
                    onClick = { context.startActivity(PermissionHelper.overlayPermissionIntent(context)) }
                )
                Spacer(Modifier.height(8.dp))
                PermissionChecklistRow(
                    title = "Notifications",
                    subtitle = "Foreground monitor and lock alerts",
                    granted = permissionHealth.notificationsGranted,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else onRefreshPermissions()
                    }
                )
                Spacer(Modifier.height(8.dp))
                PermissionChecklistRow(
                    title = "Battery Optimization",
                    subtitle = "Prevents OS from pausing the 1.5s monitor",
                    granted = permissionHealth.batteryUnrestricted,
                    onClick = {
                        try {
                            context.startActivity(PermissionHelper.batteryOptimizationIntent(context))
                        } catch (_: Exception) {
                            context.startActivity(PermissionHelper.appDetailsIntent(context))
                        }
                    }
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Background Monitor Service", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "UsageStatsManager engine (Play Creator compliant — no Accessibility Service)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    Switch(
                        checked = monitorEnabled,
                        onCheckedChange = onToggleMonitor,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = DeepCharcoal,
                            checkedTrackColor = ElectricMint
                        ),
                        modifier = Modifier.testTag("toggle_monitor_service")
                    )
                }
            }
        }

        // Anti-Bypass Guard & Daily Goal
        item {
            GateCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Security,
                                contentDescription = null,
                                tint = ElectricMint,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Protect Android Settings",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Shields com.android.settings during active locks (60s grace window if toggled off).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        val graceLeft = ((antiBypassGraceUntil - System.currentTimeMillis()) / 1000L)
                        if (graceLeft > 0) {
                            Text(
                                "Grace window active: ${graceLeft}s remaining",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarningAmber
                            )
                        }
                    }
                    Switch(
                        checked = profile?.antiBypassEnabled ?: false,
                        onCheckedChange = onToggleAntiBypass,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = DeepCharcoal,
                            checkedTrackColor = ElectricMint
                        ),
                        modifier = Modifier.testTag("toggle_anti_bypass")
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Daily Screen Time Goal", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        formatMinutesHuman(goalSlider.toInt()),
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricMint
                    )
                }
                Slider(
                    value = goalSlider,
                    onValueChange = { goalSlider = it },
                    onValueChangeFinished = { onUpdateDailyGoal(goalSlider.toInt()) },
                    valueRange = 30f..480f,
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricMint,
                        activeTrackColor = ElectricMint,
                        inactiveTrackColor = SubtleBorder
                    )
                )
            }
        }

        // Offline Gatekeeper Pairing
        item {
            GateCard {
                Text("Offline Gatekeeper Pairing", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Exchange your 6-character pairing key with up to 2 trusted friends in person. Both phones generate matching HMAC-SHA256 unlock codes with zero internet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(12.dp))

                val myCode = profile?.friendCode?.ifBlank { "------" } ?: "------"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ElectricMintDim.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("MY PAIRING KEY", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Text(myCode, style = MaterialTheme.typography.headlineMedium, color = ElectricMint)
                    }
                    IconButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("GateLock Pairing Key", myCode))
                            onNotify("Pairing key $myCode copied!")
                        },
                        modifier = Modifier.testTag("copy_friend_code_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy pairing key", tint = ElectricMint)
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = friendNameInput,
                    onValueChange = { if (it.length <= 40) friendNameInput = it },
                    label = { Text("Friend label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricMint,
                        unfocusedBorderColor = SubtleBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = friendCodeInput,
                        onValueChange = { if (it.length <= 6) friendCodeInput = it.uppercase() },
                        label = { Text("Friend's 6-char key") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pair_friend_code_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricMint,
                            unfocusedBorderColor = SubtleBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                    Button(
                        onClick = {
                            onPairGatekeeper(friendNameInput, friendCodeInput)
                            friendNameInput = ""
                            friendCodeInput = ""
                        },
                        enabled = friendCodeInput.trim().length == 6,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("pair_friend_submit_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricMint,
                            contentColor = DeepCharcoal
                        )
                    ) {
                        Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pair")
                    }
                }

                val paired = profile?.pairedGatekeepers ?: emptyList()
                if (paired.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Paired Gatekeepers (${paired.size}/2)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(6.dp))
                    paired.forEach { keeper ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(keeper.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Text("Key: ${keeper.sharedCode}", style = MaterialTheme.typography.labelSmall, color = ElectricMint)
                            }
                            IconButton(onClick = { onRemoveGatekeeper(keeper.id) }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove gatekeeper",
                                    tint = LockedCrimson
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PermissionChecklistRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DeepCharcoal, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (granted) ElectricMint else WarningAmber,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        if (!granted) {
            OutlinedButton(
                onClick = onClick,
                border = BorderStroke(1.dp, ElectricMint.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Enable", color = ElectricMint)
            }
        } else {
            Text("ON", style = MaterialTheme.typography.labelSmall, color = ElectricMint)
        }
    }
}
