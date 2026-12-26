package com.example.blocking

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.MainActivity
import com.example.data.GateLockDatabase
import com.example.data.LocalGateLockRepository
import com.example.data.PreferencesManager
import com.example.data.UnlockMode
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.GateLockTheme
import com.example.ui.theme.LockedCrimson
import com.example.ui.theme.LockedCrimsonDim
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LockOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        renderFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderFromIntent(intent)
    }

    private fun renderFromIntent(intent: Intent) {
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        val appName = intent.getStringExtra(EXTRA_APP_NAME).orEmpty().ifBlank { packageName }
        val usedMinutes = intent.getIntExtra(EXTRA_USED_MINUTES, 0)
        val unlockMode = UnlockMode.fromRaw(intent.getStringExtra(EXTRA_UNLOCK_MODE))
        val lockedUntilMillis = intent.getLongExtra(EXTRA_LOCKED_UNTIL, 0L)
        val isAntiBypass = intent.getBooleanExtra(EXTRA_IS_ANTI_BYPASS, false)

        setContent {
            GateLockTheme {
                LockOverlayScreen(
                    packageName = packageName,
                    appName = appName,
                    usedMinutes = usedMinutes,
                    unlockMode = unlockMode,
                    lockedUntilMillis = lockedUntilMillis,
                    isAntiBypass = isAntiBypass,
                    onGoHome = {
                        startActivity(PermissionHelper.goHomeIntent())
                        finish()
                    },
                    onOpenUnlockFlow = {
                        val openMain = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            putExtra(MainActivity.EXTRA_UNLOCK_PACKAGE, packageName)
                            putExtra(MainActivity.EXTRA_UNLOCK_APP_NAME, appName)
                        }
                        startActivity(openMain)
                        finish()
                    },
                    onEmergencyGranted = {
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_USED_MINUTES = "extra_used_minutes"
        const val EXTRA_UNLOCK_MODE = "extra_unlock_mode"
        const val EXTRA_LOCKED_UNTIL = "extra_locked_until"
        const val EXTRA_IS_ANTI_BYPASS = "extra_is_anti_bypass"
        const val EMERGENCY_WAIT_SECONDS = 600 // 10 continuous minutes
        const val EMERGENCY_MIN_CHARS = 150
    }
}

@Composable
fun LockOverlayScreen(
    packageName: String,
    appName: String,
    usedMinutes: Int,
    unlockMode: UnlockMode,
    lockedUntilMillis: Long,
    isAntiBypass: Boolean,
    onGoHome: () -> Unit,
    onOpenUnlockFlow: () -> Unit,
    onEmergencyGranted: () -> Unit
) {
    // Prevent accidental Back button returning to the blocked app
    BackHandler { onGoHome() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showEmergencyMode by remember { mutableStateOf(false) }

    // 10-minute continuous on-screen cooldown timer (pauses if user leaves screen)
    var remainingWaitSeconds by remember { mutableIntStateOf(LockOverlayActivity.EMERGENCY_WAIT_SECONDS) }
    var isScreenActive by remember { mutableStateOf(true) }
    var emergencySentence by remember { mutableStateOf("") }
    var isGranting by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isScreenActive = event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    LaunchedEffect(showEmergencyMode, isScreenActive) {
        while (showEmergencyMode && isScreenActive && remainingWaitSeconds > 0) {
            delay(1000L)
            if (isScreenActive) remainingWaitSeconds -= 1
        }
    }

    val remainingLockSeconds = if (lockedUntilMillis > nowMillis) {
        ((lockedUntilMillis - nowMillis) / 1000L).toInt()
    } else 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        LockedCrimsonDim.copy(alpha = 0.55f),
                        DeepCharcoal,
                        DeepCharcoal
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                color = LockedCrimsonDim,
                shape = CircleShape,
                border = BorderStroke(1.dp, LockedCrimson.copy(alpha = 0.45f))
            ) {
                Box(
                    modifier = Modifier.size(88.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isAntiBypass) Icons.Rounded.Shield else Icons.Rounded.Lock,
                        contentDescription = "App locked",
                        tint = LockedCrimson,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Surface(
                color = LockedCrimsonDim,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, LockedCrimson.copy(alpha = 0.4f))
            ) {
                Text(
                    text = if (isAntiBypass) "ANTI-BYPASS GUARD" else "ACCESS RESTRICTED",
                    style = MaterialTheme.typography.labelSmall,
                    color = LockedCrimson,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = appName,
                style = MaterialTheme.typography.displaySmall,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = if (isAntiBypass) {
                    "Android Settings is temporarily shielded while an active lock is running to prevent impulsive bypass."
                } else {
                    "You have used ${usedMinutes} min today. Step away or follow your unlock rule."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )

            if (remainingLockSeconds > 0) {
                Spacer(Modifier.height(20.dp))
                Surface(
                    color = SlateSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "TIME REMAINING",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = formatLockCountdown(remainingLockSeconds),
                            style = MaterialTheme.typography.displaySmall.copy(
                                color = LockedCrimson,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Mode: ${unlockMode.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            if (!showEmergencyMode) {
                Button(
                    onClick = onGoHome,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("overlay_back_home_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricMint,
                        contentColor = DeepCharcoal
                    )
                ) {
                    Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Back to Home", style = MaterialTheme.typography.labelLarge)
                }

                if (!isAntiBypass && unlockMode != UnlockMode.TIME_LOCK) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenUnlockFlow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("overlay_request_unlock_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, SubtleBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                    ) {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (unlockMode == UnlockMode.FRIEND) {
                                "Get Offline Friend Code"
                            } else {
                                "Start Offline Review"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                } else if (!isAntiBypass) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = SlateSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Strict Time-Lock is active. No early override button exists until the reset timer expires.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                if (!isAntiBypass) {
                    Spacer(Modifier.height(16.dp))
                    TextButton(
                        onClick = { showEmergencyMode = true },
                        modifier = Modifier.testTag("overlay_emergency_button")
                    ) {
                        Icon(
                            Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Offline Emergency Cooldown",
                            color = WarningAmber,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            } else {
                // Emergency Offline Fallback Card
                Surface(
                    color = SlateSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "Emergency Offline Cooldown",
                            style = MaterialTheme.typography.titleMedium,
                            color = WarningAmber
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Stay on this screen continuously for 10 minutes (timer pauses if you leave) and type at least 150 characters explaining why this offline unlock is urgent.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(14.dp))
                        val progress = 1f - (remainingWaitSeconds.toFloat() / LockOverlayActivity.EMERGENCY_WAIT_SECONDS)
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = WarningAmber,
                            trackColor = SubtleBorder
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isScreenActive) "Timer running" else "Timer paused",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isScreenActive) ElectricMint else WarningAmber
                            )
                            Text(
                                text = formatLockCountdown(remainingWaitSeconds),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = emergencySentence,
                            onValueChange = { emergencySentence = it },
                            placeholder = {
                                Text(
                                    "I understand I am bypassing my GateLock commitment and need this app urgently because...",
                                    color = TextMuted
                                )
                            },
                            minLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("emergency_sentence_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = WarningAmber,
                                unfocusedBorderColor = SubtleBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )
                        Spacer(Modifier.height(6.dp))
                        val charCount = emergencySentence.trim().length
                        Text(
                            text = "$charCount / ${LockOverlayActivity.EMERGENCY_MIN_CHARS} characters",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (charCount >= LockOverlayActivity.EMERGENCY_MIN_CHARS) ElectricMint else TextMuted
                        )
                        Spacer(Modifier.height(14.dp))
                        val canUnlock = remainingWaitSeconds <= 0 &&
                            charCount >= LockOverlayActivity.EMERGENCY_MIN_CHARS &&
                            !isGranting
                        Button(
                            onClick = {
                                isGranting = true
                                scope.launch {
                                    LocalGateLockRepository(
                                        GateLockDatabase.getInstance(context),
                                        PreferencesManager(context)
                                    ).grantGracePeriod(packageName, appName, 15)
                                    isGranting = false
                                    onEmergencyGranted()
                                }
                            },
                            enabled = canUnlock,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("emergency_confirm_unlock_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WarningAmber,
                                contentColor = DeepCharcoal
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Grant 15-Min Emergency Unlock", style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = { showEmergencyMode = false },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text("Cancel", color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

private fun formatLockCountdown(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
