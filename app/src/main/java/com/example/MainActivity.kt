package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.GateLockDatabase
import com.example.data.InstalledAppUiModel
import com.example.data.LocalGateLockRepository
import com.example.data.PreferencesManager
import com.example.data.UiState
import com.example.ui.screens.AppLimitsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.JuryScreen
import com.example.ui.screens.PermissionWizardDialog
import com.example.ui.screens.RequestUnlockSheet
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.ElectricMintDim
import com.example.ui.theme.GateLockTheme
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.GateLockViewModel
import kotlinx.coroutines.launch

private data class GateLockTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    private var pendingUnlockPkg = mutableStateOf<String?>(null)
    private var pendingUnlockAppName = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureUnlockExtras(intent)

        setContent {
            GateLockTheme {
                GateLockOfflineApp(
                    pendingUnlockPkg = pendingUnlockPkg.value,
                    pendingUnlockAppName = pendingUnlockAppName.value,
                    onConsumeUnlockExtras = {
                        pendingUnlockPkg.value = null
                        pendingUnlockAppName.value = null
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureUnlockExtras(intent)
    }

    private fun captureUnlockExtras(intent: Intent?) {
        val pkg = intent?.getStringExtra(EXTRA_UNLOCK_PACKAGE)
        val name = intent?.getStringExtra(EXTRA_UNLOCK_APP_NAME)
        if (!pkg.isNullOrBlank()) {
            pendingUnlockPkg.value = pkg
            pendingUnlockAppName.value = name ?: pkg
        }
    }

    companion object {
        const val EXTRA_UNLOCK_PACKAGE = "extra_unlock_package"
        const val EXTRA_UNLOCK_APP_NAME = "extra_unlock_app_name"
    }
}

@Composable
private fun GateLockOfflineApp(
    pendingUnlockPkg: String?,
    pendingUnlockAppName: String?,
    onConsumeUnlockExtras: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val viewModel: GateLockViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val prefs = PreferencesManager(app)
                val db = GateLockDatabase.getInstance(app)
                GateLockViewModel(
                    appContext = app,
                    repository = LocalGateLockRepository(db, prefs),
                    prefs = prefs
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val appsState by viewModel.appsState.collectAsStateWithLifecycle()
    val incomingState by viewModel.incomingRequestsState.collectAsStateWithLifecycle()
    val myRequestsState by viewModel.myRequestsState.collectAsStateWithLifecycle()
    val permissionHealth by viewModel.permissionHealth.collectAsStateWithLifecycle()
    val onboardingDone by viewModel.onboardingDone.collectAsStateWithLifecycle()
    val monitorEnabled by viewModel.monitorEnabled.collectAsStateWithLifecycle()
    val antiBypassGraceUntil by viewModel.antiBypassGraceUntil.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showPermissionWizard by remember { mutableStateOf(false) }
    var unlockSheetTarget by remember { mutableStateOf<InstalledAppUiModel?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(onboardingDone, permissionHealth.coreReady) {
        if (!onboardingDone && !permissionHealth.coreReady) {
            showPermissionWizard = true
        }
    }

    LaunchedEffect(pendingUnlockPkg, appsState) {
        if (!pendingUnlockPkg.isNullOrBlank()) {
            val apps = (appsState as? UiState.Success)?.data ?: emptyList()
            val match = apps.firstOrNull { it.packageName == pendingUnlockPkg }
                ?: InstalledAppUiModel(
                    packageName = pendingUnlockPkg,
                    appName = pendingUnlockAppName ?: pendingUnlockPkg
                )
            unlockSheetTarget = match
            onConsumeUnlockExtras()
        }
    }

    val tabs = remember {
        listOf(
            GateLockTab("Dashboard", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
            GateLockTab("App Limits", Icons.Rounded.Apps, Icons.Outlined.Apps, "nav_limits"),
            GateLockTab("Approvals", Icons.Rounded.Gavel, Icons.Outlined.Gavel, "nav_jury"),
            GateLockTab("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = DeepCharcoal,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = SlateSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val selected = selectedTab == index
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricMint,
                                    selectedTextColor = ElectricMint,
                                    indicatorColor = ElectricMintDim,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = SlateSurface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val selected = selectedTab == index
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElectricMint,
                                    selectedTextColor = ElectricMint,
                                    indicatorColor = ElectricMintDim,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        0 -> DashboardScreen(
                            profileState = profileState,
                            appsState = appsState,
                            myRequestsState = myRequestsState,
                            permissionHealth = permissionHealth,
                            onOpenPermissionWizard = { showPermissionWizard = true },
                            onQuickLockSession = viewModel::startQuickLockSession,
                            onRequestUnlock = { unlockSheetTarget = it },
                            onRefresh = viewModel::refreshDeviceData,
                            onOpenJuryTab = { selectedTab = 2 }
                        )
                        1 -> AppLimitsScreen(
                            appsState = appsState,
                            onToggleTracking = viewModel::toggleTracking,
                            onUpdateDailyLimit = viewModel::updateDailyLimit,
                            onUpdateUnlockMode = viewModel::updateUnlockMode,
                            onTriggerHardLock = viewModel::triggerHardLock
                        )
                        2 -> JuryScreen(
                            profileState = profileState,
                            incomingState = incomingState,
                            myRequestsState = myRequestsState,
                            onGenerateApprovalCode = viewModel::generateApprovalCode,
                            onRedeemApprovalCode = viewModel::redeemFriendUnlockCode,
                            onCastVote = viewModel::castVote,
                            onCancelRequest = viewModel::cancelRequest
                        )
                        3 -> SettingsScreen(
                            profileState = profileState,
                            permissionHealth = permissionHealth,
                            monitorEnabled = monitorEnabled,
                            antiBypassGraceUntil = antiBypassGraceUntil,
                            onRefreshPermissions = viewModel::refreshPermissions,
                            onToggleMonitor = viewModel::toggleMonitorService,
                            onToggleAntiBypass = viewModel::toggleAntiBypass,
                            onUpdateDisplayName = viewModel::updateDisplayName,
                            onUpdateDailyGoal = viewModel::updateDailyGoal,
                            onPairGatekeeper = viewModel::pairGatekeeper,
                            onRemoveGatekeeper = viewModel::removeGatekeeper,
                            onNotify = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showPermissionWizard) {
        PermissionWizardDialog(
            health = permissionHealth,
            onRefresh = viewModel::refreshPermissions,
            onDismiss = {
                showPermissionWizard = false
                viewModel.completeOnboarding()
            }
        )
    }

    unlockSheetTarget?.let { target ->
        val profile = (profileState as? UiState.Success)?.data
        RequestUnlockSheet(
            app = target,
            profile = profile,
            onSubmit = { type, reason ->
                viewModel.submitUnlockRequest(target, type, reason) { ok ->
                    if (ok) unlockSheetTarget = null
                }
            },
            onDismiss = { unlockSheetTarget = null }
        )
    }
}
