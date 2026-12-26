package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.RequestStatus
import com.example.data.RequestTargetType
import com.example.data.UiState
import com.example.data.UnlockRequest
import com.example.data.UserProfile
import com.example.data.VoteDecision
import com.example.ui.components.GateCard
import com.example.ui.components.ShimmerListPlaceholder
import com.example.ui.components.StatusPill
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
fun JuryScreen(
    profileState: UiState<UserProfile?>,
    incomingState: UiState<List<UnlockRequest>>,
    myRequestsState: UiState<List<UnlockRequest>>,
    onGenerateApprovalCode: (String, String) -> Result<String>,
    onRedeemApprovalCode: (String, String) -> Unit,
    onCastVote: (String, VoteDecision, String) -> Unit,
    onCancelRequest: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val profile = (profileState as? UiState.Success)?.data

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepCharcoal)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Approvals",
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary
                )
                StatusPill("OFFLINE", ElectricMint)
            }
            Text(
                text = "Approve friend challenge codes or review offline reflections locally.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = SlateSurface,
            contentColor = ElectricMint,
            indicator = { tabPositions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                    color = ElectricMint
                )
            }
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Review & Verify") },
                modifier = Modifier.testTag("jury_tab_incoming")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("My Requests") },
                modifier = Modifier.testTag("jury_tab_mine")
            )
        }

        if (selectedTab == 0) {
            IncomingAndVerifyTab(
                profile = profile,
                state = incomingState,
                nowMillis = nowMillis,
                onGenerateApprovalCode = onGenerateApprovalCode,
                onCastVote = onCastVote
            )
        } else {
            MyRequestsList(
                state = myRequestsState,
                nowMillis = nowMillis,
                onRedeemApprovalCode = onRedeemApprovalCode,
                onCancelRequest = onCancelRequest
            )
        }
    }
}

@Composable
private fun IncomingAndVerifyTab(
    profile: UserProfile?,
    state: UiState<List<UnlockRequest>>,
    nowMillis: Long,
    onGenerateApprovalCode: (String, String) -> Result<String>,
    onCastVote: (String, VoteDecision, String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Offline Friend Code Generator Card
        item {
            OfflineFriendVerifierCard(
                profile = profile,
                onGenerateApprovalCode = onGenerateApprovalCode
            )
        }

        item {
            Text(
                text = "Local Review Queue",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }

        when (state) {
            is UiState.Loading -> item { ShimmerListPlaceholder(count = 2) }
            is UiState.Error -> item {
                GateCard(borderColor = LockedCrimson.copy(alpha = 0.45f)) {
                    Text(state.message, color = LockedCrimson)
                }
            }
            is UiState.Success -> {
                if (state.data.isEmpty()) {
                    item {
                        GateCard {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_jury_empty),
                                    contentDescription = "Empty review queue",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth(0.7f)
                                        .height(140.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "No pending local reviews",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "When you submit an Offline Review reflection on a locked app, it waits here for the 60s cooling-off check.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(state.data, key = { it.id }) { req ->
                        OfflineReviewCard(
                            request = req,
                            nowMillis = nowMillis,
                            onCastVote = onCastVote
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineFriendVerifierCard(
    profile: UserProfile?,
    onGenerateApprovalCode: (String, String) -> Result<String>
) {
    val availableKeys = remember(profile) {
        buildList {
            profile?.pairedGatekeepers?.forEach { add(it.name to it.sharedCode) }
            val own = profile?.friendCode.orEmpty()
            if (own.length == 6 && none { it.second == own }) {
                add("My Key" to own)
            }
        }
    }
    var selectedKey by remember(availableKeys) { mutableStateOf(availableKeys.firstOrNull()?.second.orEmpty()) }
    var challengeInput by remember { mutableStateOf("") }
    var generatedCode by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    GateCard(borderColor = ElectricMint.copy(alpha = 0.4f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.Key, contentDescription = null, tint = ElectricMint, modifier = Modifier.size(20.dp))
            Text(
                "Generate Friend Approval Code",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Enter the 6-char challenge code from a paired friend's locked phone to produce their offline unlock code.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        if (availableKeys.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(availableKeys) { (label, key) ->
                    FilterChip(
                        selected = selectedKey == key,
                        onClick = {
                            selectedKey = key
                            generatedCode = null
                            errorMsg = null
                        },
                        label = { Text("$label ($key)", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricMintDim,
                            selectedLabelColor = ElectricMint
                        )
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = challengeInput,
                onValueChange = { if (it.length <= 6) challengeInput = it.uppercase() },
                label = { Text("Challenge code") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("verifier_challenge_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricMint,
                    unfocusedBorderColor = SubtleBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )
            Button(
                onClick = {
                    onGenerateApprovalCode(selectedKey, challengeInput)
                        .onSuccess {
                            generatedCode = it
                            errorMsg = null
                        }
                        .onFailure {
                            generatedCode = null
                            errorMsg = it.localizedMessage ?: "Invalid input"
                        }
                },
                enabled = challengeInput.trim().length == 6 && selectedKey.length == 6,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("verifier_generate_btn"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = DeepCharcoal
                )
            ) {
                Text("Generate")
            }
        }

        if (generatedCode != null) {
            Spacer(Modifier.height(12.dp))
            Surface(
                color = ElectricMintDim,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ElectricMint.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("SHARE THIS APPROVAL CODE", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        generatedCode ?: "",
                        style = MaterialTheme.typography.headlineMedium,
                        color = ElectricMint
                    )
                }
            }
        }
        if (errorMsg != null) {
            Spacer(Modifier.height(8.dp))
            Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall, color = LockedCrimson)
        }
    }
}

@Composable
private fun OfflineReviewCard(
    request: UnlockRequest,
    nowMillis: Long,
    onCastVote: (String, VoteDecision, String) -> Unit
) {
    val reasonChips = listOf("Urgent need", "Work/Delivery", "Stay focused", "Impulse check")
    var selectedChip by remember(request.id) { mutableStateOf("") }
    val coolOffLeft = (request.reviewReadyAtMillis - nowMillis).coerceAtLeast(0L)
    val canApprove = coolOffLeft == 0L

    GateCard(borderColor = if (canApprove) ElectricMint.copy(alpha = 0.4f) else WarningAmber.copy(alpha = 0.4f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SelfImprovement,
                    contentDescription = null,
                    tint = WarningAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "OFFLINE REVIEW",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarningAmber
                )
            }
            if (coolOffLeft > 0L) {
                StatusPill("WAIT ${(coolOffLeft / 1000L) + 1}s", WarningAmber)
            } else {
                val timeLeft = if (request.expiresAtMillis > nowMillis) {
                    formatRemainingMillis(request.expiresAtMillis, nowMillis)
                } else "ending"
                StatusPill(timeLeft, ElectricMint)
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(request.appName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Text(
            text = "Spent ${request.usedMinutesToday} min today • Review honestly before deciding",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "“${request.reasonText}”",
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary
        )

        Spacer(Modifier.height(12.dp))
        Text("Optional 1-tap reason", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(reasonChips) { chip ->
                FilterChip(
                    selected = selectedChip == chip,
                    onClick = { selectedChip = if (selectedChip == chip) "" else chip },
                    label = { Text(chip, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricMintDim,
                        selectedLabelColor = ElectricMint
                    )
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { onCastVote(request.id, VoteDecision.DENY, selectedChip) },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("deny_request_${request.id}"),
                border = BorderStroke(1.dp, LockedCrimson.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = LockedCrimson, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Deny", color = LockedCrimson)
            }
            Button(
                onClick = { onCastVote(request.id, VoteDecision.APPROVE, selectedChip) },
                enabled = canApprove,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("approve_request_${request.id}"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = DeepCharcoal
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = if (canApprove) Icons.Rounded.Check else Icons.Rounded.Timer,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (canApprove) "Approve" else "${(coolOffLeft / 1000L) + 1}s")
            }
        }
    }
}

@Composable
private fun MyRequestsList(
    state: UiState<List<UnlockRequest>>,
    nowMillis: Long,
    onRedeemApprovalCode: (String, String) -> Unit,
    onCancelRequest: (String) -> Unit
) {
    when (state) {
        is UiState.Loading -> ShimmerListPlaceholder(modifier = Modifier.padding(16.dp))
        is UiState.Error -> {
            GateCard(
                modifier = Modifier.padding(16.dp),
                borderColor = LockedCrimson.copy(alpha = 0.45f)
            ) {
                Text(state.message, color = LockedCrimson)
            }
        }
        is UiState.Success -> {
            if (state.data.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GateCard {
                        Text("No unlock requests yet", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "When a Friend Code or Offline Review app is locked, submit a request to track it and enter approval codes here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.data, key = { it.id }) { req ->
                        MyRequestCard(
                            req = req,
                            nowMillis = nowMillis,
                            onRedeemApprovalCode = onRedeemApprovalCode,
                            onCancelRequest = onCancelRequest
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MyRequestCard(
    req: UnlockRequest,
    nowMillis: Long,
    onRedeemApprovalCode: (String, String) -> Unit,
    onCancelRequest: (String) -> Unit
) {
    var codeEntry by remember(req.id) { mutableStateOf("") }
    val statusColor = when (req.parsedStatus) {
        RequestStatus.APPROVED -> ElectricMint
        RequestStatus.PENDING -> WarningAmber
        RequestStatus.DENIED, RequestStatus.EXPIRED -> LockedCrimson
    }
    val required = req.requiredApprovals.coerceAtLeast(1L)

    GateCard(borderColor = statusColor.copy(alpha = 0.4f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(req.appName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            StatusPill(req.parsedStatus.name, statusColor)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (req.parsedTargetType == RequestTargetType.FRIEND) {
                "Offline Friend Code • Challenge: ${req.challengeCode}"
            } else {
                "Offline Review • ${req.approvalsCount}/$required approved"
            },
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { (req.approvalsCount.toFloat() / required.toFloat()).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = statusColor,
            trackColor = SubtleBorder
        )
        Spacer(Modifier.height(8.dp))
        Text(req.reasonText, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        if (req.lastReasonChip.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            StatusPill(req.lastReasonChip, statusColor)
        }

        if (req.parsedStatus == RequestStatus.PENDING && req.parsedTargetType == RequestTargetType.FRIEND) {
            Spacer(Modifier.height(12.dp))
            Surface(
                color = DeepCharcoal,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        "Give challenge code ${req.challengeCode} to your Gatekeeper, then enter their approval code:",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = codeEntry,
                            onValueChange = { if (it.length <= 6) codeEntry = it.uppercase() },
                            label = { Text("Approval code") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("redeem_code_input_${req.id}"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricMint,
                                unfocusedBorderColor = SubtleBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )
                        Button(
                            onClick = {
                                onRedeemApprovalCode(req.id, codeEntry)
                                codeEntry = ""
                            },
                            enabled = codeEntry.trim().length == 6,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("redeem_code_btn_${req.id}"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricMint,
                                contentColor = DeepCharcoal
                            )
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Unlock")
                        }
                    }
                }
            }
        }

        if (req.parsedStatus == RequestStatus.PENDING) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (req.expiresAtMillis > nowMillis) {
                        "Expires in ${formatRemainingMillis(req.expiresAtMillis, nowMillis)}"
                    } else "Expired",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                TextButton(onClick = { onCancelRequest(req.id) }) {
                    Text("Cancel", color = LockedCrimson)
                }
            }
        }
    }
}
