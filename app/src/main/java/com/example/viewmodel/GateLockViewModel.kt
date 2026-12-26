package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.blocking.PermissionHelper
import com.example.blocking.ScreenTimeMonitorService
import com.example.blocking.UsageStatsHelper
import com.example.data.InstalledAppUiModel
import com.example.data.LocalGateLockRepository
import com.example.data.PermissionHealth
import com.example.data.PreferencesManager
import com.example.data.RequestStatus
import com.example.data.RequestTargetType
import com.example.data.UiState
import com.example.data.UnlockMode
import com.example.data.UnlockRequest
import com.example.data.UserProfile
import com.example.data.VoteDecision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GateLockViewModel(
    private val appContext: Context,
    private val repository: LocalGateLockRepository,
    private val prefs: PreferencesManager
) : ViewModel() {

    private val _installedAppsRaw = MutableStateFlow<List<InstalledAppUiModel>>(emptyList())
    private val _todayUsageMap = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _isLoadingApps = MutableStateFlow(true)
    private val _permissionHealth = MutableStateFlow(PermissionHelper.getHealth(appContext))
    val permissionHealth: StateFlow<PermissionHealth> = _permissionHealth.asStateFlow()

    val onboardingDone: StateFlow<Boolean> = prefs.onboardingDone
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val antiBypassGraceUntil: StateFlow<Long> = prefs.antiBypassGraceUntil
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0L)

    val monitorEnabled: StateFlow<Boolean> = prefs.monitorEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeProfile()
        .map<UserProfile, UiState<UserProfile?>> { UiState.Success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private val appLimitsFlow = repository.observeAppLimits()

    val appsState: StateFlow<UiState<List<InstalledAppUiModel>>> = combine(
        _installedAppsRaw,
        _todayUsageMap,
        appLimitsFlow,
        _isLoadingApps
    ) { rawApps, usageMap, limits, loading ->
        if (loading && rawApps.isEmpty()) {
            UiState.Loading
        } else {
            val limitsByPkg = limits.associateBy { it.packageName }
            val merged = rawApps.map { app ->
                val cfg = limitsByPkg[app.packageName]
                val minutes = usageMap[app.packageName] ?: cfg?.usedMinutesToday ?: 0
                app.copy(
                    usedMinutesToday = minutes,
                    trackingEnabled = cfg?.trackingEnabled ?: false,
                    dailyLimitMinutes = cfg?.dailyLimitMinutes ?: 30,
                    unlockMode = UnlockMode.fromRaw(cfg?.unlockMode),
                    locked = cfg?.locked ?: false,
                    lockedUntilMillis = cfg?.lockedUntilMillis ?: 0L,
                    graceUntilMillis = cfg?.graceUntilMillis ?: 0L
                )
            }
            val missingFromLauncher = limits
                .filter { cfg -> rawApps.none { it.packageName == cfg.packageName } }
                .map { cfg ->
                    InstalledAppUiModel(
                        packageName = cfg.packageName,
                        appName = cfg.appName,
                        icon = null,
                        usedMinutesToday = usageMap[cfg.packageName] ?: cfg.usedMinutesToday,
                        trackingEnabled = cfg.trackingEnabled,
                        dailyLimitMinutes = cfg.dailyLimitMinutes,
                        unlockMode = UnlockMode.fromRaw(cfg.unlockMode),
                        locked = cfg.locked,
                        lockedUntilMillis = cfg.lockedUntilMillis,
                        graceUntilMillis = cfg.graceUntilMillis
                    )
                }
            val all = (merged + missingFromLauncher)
                .sortedWith(
                    compareByDescending<InstalledAppUiModel> { it.locked }
                        .thenByDescending { it.trackingEnabled }
                        .thenByDescending { it.usedMinutesToday }
                        .thenBy { it.appName.lowercase() }
                )
            UiState.Success(all)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val incomingRequestsState: StateFlow<UiState<List<UnlockRequest>>> =
        repository.observePendingReviewRequests()
            .map<List<UnlockRequest>, UiState<List<UnlockRequest>>> { UiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val myRequestsState: StateFlow<UiState<List<UnlockRequest>>> =
        repository.observeUnlockRequests()
            .map<List<UnlockRequest>, UiState<List<UnlockRequest>>> { UiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    init {
        viewModelScope.launch {
            repository.ensureInitialized()
        }
        refreshDeviceData()
        observeActiveLockCount()
        expireStaleRequests()
    }

    private fun observeActiveLockCount() {
        viewModelScope.launch {
            appLimitsFlow.collect { entities ->
                val now = System.currentTimeMillis()
                val activeCount = entities.count {
                    it.graceUntilMillis <= now &&
                        ((it.locked && (it.lockedUntilMillis == 0L || it.lockedUntilMillis > now)) ||
                            (it.trackingEnabled && it.usedMinutesToday >= it.dailyLimitMinutes))
                }
                prefs.setActiveLockCount(activeCount.toLong())
            }
        }
    }

    private fun expireStaleRequests() {
        viewModelScope.launch {
            repository.observeUnlockRequests().collect { requests ->
                val now = System.currentTimeMillis()
                requests.forEach { req ->
                    if (req.parsedStatus == RequestStatus.PENDING && req.expiresAtMillis in 1L..now) {
                        repository.cancelOrExpireRequest(req.id, RequestStatus.EXPIRED)
                        if (req.parsedTargetType == RequestTargetType.STRANGER_JURY) {
                            repository.setCooldownUntil(now + 15 * 60_000L)
                        }
                    }
                }
            }
        }
    }

    fun refreshPermissions() {
        val health = PermissionHelper.getHealth(appContext)
        _permissionHealth.value = health
        if (health.usageAccessGranted) {
            ScreenTimeMonitorService.start(appContext)
        }
        refreshDeviceData()
    }

    fun refreshDeviceData() {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingApps.value = true
            val apps = UsageStatsHelper.queryLaunchableUserApps(appContext)
            val usage = UsageStatsHelper.queryTodayUsageMinutes(appContext)
            _installedAppsRaw.value = apps
            _todayUsageMap.value = usage
            repository.syncDailyUsageMap(usage)
            _isLoadingApps.value = false
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            prefs.setOnboardingDone(true)
            if (PermissionHelper.hasUsageAccess(appContext)) {
                ScreenTimeMonitorService.start(appContext)
            }
        }
    }

    fun toggleTracking(app: InstalledAppUiModel, enabled: Boolean) {
        saveAppConfig(
            app.copy(trackingEnabled = enabled),
            if (enabled) "Tracking enabled for ${app.appName}" else "Tracking paused for ${app.appName}"
        )
    }

    fun updateDailyLimit(app: InstalledAppUiModel, minutes: Int) {
        saveAppConfig(app.copy(dailyLimitMinutes = minutes.coerceIn(5, 180)), null)
    }

    fun updateUnlockMode(app: InstalledAppUiModel, mode: UnlockMode) {
        saveAppConfig(app.copy(unlockMode = mode), "${app.appName} unlock rule: ${mode.shortLabel}")
    }

    fun triggerHardLock(app: InstalledAppUiModel, durationMinutes: Int, mode: UnlockMode) {
        val until = System.currentTimeMillis() + durationMinutes * 60_000L
        saveAppConfig(
            app.copy(
                trackingEnabled = true,
                unlockMode = mode,
                locked = true,
                lockedUntilMillis = until,
                graceUntilMillis = 0L
            ),
            "${app.appName} locked for ${formatDurationBrief(durationMinutes)}"
        )
        if (PermissionHelper.hasUsageAccess(appContext)) {
            ScreenTimeMonitorService.start(appContext)
        }
    }

    fun startQuickLockSession(selectedPackages: Set<String>, durationMinutes: Int, mode: UnlockMode) {
        val apps = (appsState.value as? UiState.Success)?.data ?: return
        val targets = apps.filter { it.packageName in selectedPackages }
        if (targets.isEmpty()) {
            _messages.tryEmit("Select at least one app to lock.")
            return
        }
        val until = System.currentTimeMillis() + durationMinutes * 60_000L
        viewModelScope.launch {
            targets.forEach { app ->
                repository.upsertAppLimit(
                    app.copy(
                        trackingEnabled = true,
                        unlockMode = mode,
                        locked = true,
                        lockedUntilMillis = until,
                        graceUntilMillis = 0L
                    )
                )
            }
            if (PermissionHelper.hasUsageAccess(appContext)) {
                ScreenTimeMonitorService.start(appContext)
            }
            _messages.tryEmit("Quick Lock active on ${targets.size} app(s) for ${formatDurationBrief(durationMinutes)}")
        }
    }

    private fun saveAppConfig(app: InstalledAppUiModel, toast: String?) {
        viewModelScope.launch {
            repository.upsertAppLimit(app)
                .onSuccess {
                    if (!toast.isNullOrBlank()) _messages.tryEmit(toast)
                }
                .onFailure {
                    _messages.tryEmit("Couldn't save limit: ${it.localizedMessage ?: "error"}")
                }
        }
    }

    fun submitUnlockRequest(
        app: InstalledAppUiModel,
        targetType: RequestTargetType,
        reasonText: String,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val profile = (profileState.value as? UiState.Success)?.data
            val now = System.currentTimeMillis()
            if (targetType == RequestTargetType.STRANGER_JURY &&
                profile != null && profile.cooldownUntilMillis > now
            ) {
                val minsLeft = ((profile.cooldownUntilMillis - now) / 60_000L).coerceAtLeast(1L)
                _messages.tryEmit("Review cooldown active: wait $minsLeft more min.")
                onComplete(false)
                return@launch
            }

            repository.submitUnlockRequest(
                targetType = targetType,
                appName = app.appName,
                packageName = app.packageName,
                usedMinutesToday = app.usedMinutesToday,
                reasonText = reasonText,
                graceMinutes = 15
            ).onSuccess { req ->
                val msg = if (targetType == RequestTargetType.FRIEND) {
                    "Challenge code ${req.challengeCode} ready — ask your Gatekeeper for an approval code."
                } else {
                    "Offline review created. Review after the 60s cooling-off timer."
                }
                _messages.tryEmit(msg)
                onComplete(true)
            }.onFailure {
                _messages.tryEmit(it.localizedMessage ?: "Could not create unlock request.")
                onComplete(false)
            }
        }
    }

    fun redeemFriendUnlockCode(requestId: String, approvalCode: String) {
        viewModelScope.launch {
            repository.redeemFriendUnlockCode(requestId, approvalCode)
                .onSuccess { req ->
                    _messages.tryEmit("Code verified! ${req.appName} unlocked for ${req.graceMinutes} min.")
                }
                .onFailure {
                    _messages.tryEmit(it.localizedMessage ?: "Invalid approval code.")
                }
        }
    }

    fun generateApprovalCode(sharedKey: String, challengeCode: String): Result<String> =
        repository.generateApprovalCode(sharedKey, challengeCode)

    fun castVote(requestId: String, decision: VoteDecision, reasonChip: String) {
        viewModelScope.launch {
            repository.castLocalVote(requestId, decision, reasonChip)
                .onSuccess { newStatus ->
                    val msg = if (newStatus == RequestStatus.APPROVED) {
                        "Approved — app unlocked for 15 min (+1 reputation)"
                    } else {
                        "Denied — lock stays active (+1 reputation)"
                    }
                    _messages.tryEmit(msg)
                }
                .onFailure {
                    _messages.tryEmit(it.localizedMessage ?: "Could not record vote.")
                }
        }
    }

    fun cancelRequest(requestId: String) {
        viewModelScope.launch {
            repository.cancelOrExpireRequest(requestId, RequestStatus.DENIED)
                .onSuccess { _messages.tryEmit("Request cancelled.") }
        }
    }

    fun pairGatekeeper(name: String, code: String) {
        viewModelScope.launch {
            repository.pairGatekeeper(name, code)
                .onSuccess { msg -> _messages.tryEmit(msg) }
                .onFailure { _messages.tryEmit(it.localizedMessage ?: "Pairing failed.") }
        }
    }

    fun removeGatekeeper(id: String) {
        viewModelScope.launch {
            repository.removeGatekeeper(id)
                .onSuccess { _messages.tryEmit("Gatekeeper removed.") }
        }
    }

    fun toggleAntiBypass(enabled: Boolean) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val apps = (appsState.value as? UiState.Success)?.data ?: emptyList()
            val hasLocks = apps.any { it.isEffectivelyLocked(now) }
            prefs.setAntiBypassEnabled(enabled, hasLocks)
            if (!enabled && hasLocks) {
                _messages.tryEmit("Anti-Bypass off: 60-second grace window started.")
            } else {
                _messages.tryEmit(if (enabled) "Anti-Bypass Guard enabled." else "Anti-Bypass Guard disabled.")
            }
        }
    }

    fun toggleMonitorService(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setMonitorEnabled(enabled)
            if (enabled && PermissionHelper.hasUsageAccess(appContext)) {
                ScreenTimeMonitorService.start(appContext)
                _messages.tryEmit("Background monitor started.")
            } else {
                ScreenTimeMonitorService.stop(appContext)
                _messages.tryEmit("Background monitor paused.")
            }
        }
    }

    fun updateDisplayName(name: String) {
        viewModelScope.launch {
            repository.updateDisplayName(name)
            _messages.tryEmit("Profile name updated.")
        }
    }

    fun updateDailyGoal(minutes: Int) {
        viewModelScope.launch {
            repository.updateDailyGoal(minutes)
        }
    }

    private fun formatDurationBrief(minutes: Int): String = when {
        minutes >= 60 && minutes % 60 == 0 -> "${minutes / 60}h"
        minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
        else -> "${minutes}m"
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5000L
    }
}
