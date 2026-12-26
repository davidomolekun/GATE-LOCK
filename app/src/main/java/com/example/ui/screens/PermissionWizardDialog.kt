package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.blocking.PermissionHelper
import com.example.data.PermissionHealth
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.ElectricMintDim
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun PermissionWizardDialog(
    health: PermissionHealth,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { onRefresh() }
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            color = SlateSurface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, SubtleBorder)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Text(
                    text = "Protection Setup",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Grant these system permissions so GateLock can measure daily usage and automatically shield locked apps.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(16.dp))

                PermissionStepCard(
                    icon = Icons.Rounded.QueryStats,
                    title = "Usage Access",
                    reason = "Reads today's per-app screen time via UsageStatsManager.",
                    granted = health.usageAccessGranted,
                    buttonTag = "wizard_usage_btn",
                    onGrant = { context.startActivity(PermissionHelper.usageAccessIntent()) }
                )
                Spacer(Modifier.height(10.dp))
                PermissionStepCard(
                    icon = Icons.Rounded.Layers,
                    title = "Display Over Other Apps",
                    reason = "Brings the GateLock blocking screen forward when a limit hits.",
                    granted = health.overlayGranted,
                    buttonTag = "wizard_overlay_btn",
                    onGrant = { context.startActivity(PermissionHelper.overlayPermissionIntent(context)) }
                )
                Spacer(Modifier.height(10.dp))
                PermissionStepCard(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifications",
                    reason = "Shows the foreground monitor status and lock alert prompts.",
                    granted = health.notificationsGranted,
                    buttonTag = "wizard_notif_btn",
                    onGrant = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onRefresh()
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                PermissionStepCard(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Unrestricted Battery",
                    reason = "Keeps the 1.5s monitoring service reliable in the background.",
                    granted = health.batteryUnrestricted,
                    buttonTag = "wizard_battery_btn",
                    onGrant = {
                        try {
                            context.startActivity(PermissionHelper.batteryOptimizationIntent(context))
                        } catch (_: Exception) {
                            context.startActivity(PermissionHelper.appDetailsIntent(context))
                        }
                    }
                )

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Uses UsageStatsManager foreground monitoring (Google Play Creator Program compliant — no Accessibility Service).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(18.dp))

                Button(
                    onClick = {
                        onRefresh()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("wizard_done_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricMint,
                        contentColor = DeepCharcoal
                    )
                ) {
                    Text(
                        text = if (health.allGranted) "Finish Setup" else "Continue to GateLock",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = onRefresh,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Refresh Status", color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun PermissionStepCard(
    icon: ImageVector,
    title: String,
    reason: String,
    granted: Boolean,
    buttonTag: String,
    onGrant: () -> Unit
) {
    Surface(
        color = DeepCharcoal,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (granted) ElectricMint.copy(alpha = 0.45f) else SubtleBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (granted) ElectricMint else TextSecondary,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(reason, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            if (!granted) {
                OutlinedButton(
                    onClick = onGrant,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ElectricMint.copy(alpha = 0.6f)),
                    modifier = Modifier.testTag(buttonTag)
                ) {
                    Text("Grant", color = ElectricMint, style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Surface(
                    color = ElectricMintDim,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        "ON",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricMint,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}
