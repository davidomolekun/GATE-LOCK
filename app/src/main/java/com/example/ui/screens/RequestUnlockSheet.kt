package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.InstalledAppUiModel
import com.example.data.RequestTargetType
import com.example.data.UnlockMode
import com.example.data.UserProfile
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.ElectricMintDim
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestUnlockSheet(
    app: InstalledAppUiModel,
    profile: UserProfile?,
    onSubmit: (RequestTargetType, String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasFriend = !profile?.pairedGatekeepers.isNullOrEmpty()
    val initialTarget = if (app.unlockMode == UnlockMode.FRIEND) {
        RequestTargetType.FRIEND
    } else {
        RequestTargetType.STRANGER_JURY
    }
    var selectedTarget by remember { mutableStateOf(initialTarget) }
    var reason by remember { mutableStateOf("") }

    val minChars = if (selectedTarget == RequestTargetType.STRANGER_JURY) 50 else 10
    val charCount = reason.trim().length
    val canSubmit = charCount >= minChars

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Request Unlock • ${app.appName}",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Used ${app.usedMinutesToday} min today. Runs 100% offline — grants 15 minutes once approved.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = selectedTarget == RequestTargetType.STRANGER_JURY,
                    onClick = { selectedTarget = RequestTargetType.STRANGER_JURY },
                    label = { Text("Offline Review") },
                    leadingIcon = {
                        Icon(Icons.Rounded.SelfImprovement, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricMintDim,
                        selectedLabelColor = ElectricMint,
                        selectedLeadingIconColor = ElectricMint
                    ),
                    modifier = Modifier.testTag("unlock_target_stranger")
                )
                FilterChip(
                    selected = selectedTarget == RequestTargetType.FRIEND,
                    onClick = { selectedTarget = RequestTargetType.FRIEND },
                    label = { Text("Friend Code") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricMintDim,
                        selectedLabelColor = ElectricMint,
                        selectedLeadingIconColor = ElectricMint
                    ),
                    modifier = Modifier.testTag("unlock_target_friend")
                )
            }

            Spacer(Modifier.height(10.dp))
            Surface(
                color = DeepCharcoal,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (selectedTarget == RequestTargetType.FRIEND) Icons.Rounded.Key else Icons.Rounded.SelfImprovement,
                        contentDescription = null,
                        tint = ElectricMint,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (selectedTarget == RequestTargetType.FRIEND) {
                            if (hasFriend) {
                                "Generates an offline 6-char challenge code. Your paired friend enters it in their GateLock app to compute your approval code with zero internet."
                            } else {
                                "Generates an offline 6-char challenge code using your personal Gatekeeper key (you can also pair up to 2 friends in Settings)."
                            }
                        } else {
                            "Stored strictly on this device. After a 60-second cooling-off timer, review your reflection honestly in Jury & Approvals to approve or deny."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = reason,
                onValueChange = { if (it.length <= 600) reason = it },
                label = { Text("Honest reason for needing ${app.appName}") },
                placeholder = {
                    Text(
                        "e.g., Need WhatsApp right now to confirm a delivery gate code with the courier.",
                        color = TextMuted
                    )
                },
                minLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("unlock_reason_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricMint,
                    unfocusedBorderColor = SubtleBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$charCount / $minChars min chars",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (charCount >= minChars) ElectricMint else WarningAmber
                )
                Text(
                    text = if (selectedTarget == RequestTargetType.STRANGER_JURY) "60s cool-off • 15m window" else "Offline HMAC-SHA256 code",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { onSubmit(selectedTarget, reason.trim()) },
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("submit_unlock_request_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = DeepCharcoal
                )
            ) {
                Text("Create Offline Request", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
