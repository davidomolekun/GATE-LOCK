package com.example.data

import android.graphics.drawable.Drawable

enum class UnlockMode(val label: String, val shortLabel: String, val description: String) {
    TIME_LOCK(
        label = "Strict Time-Lock",
        shortLabel = "Time-Lock",
        description = "No override until reset timer expires."
    ),
    FRIEND(
        label = "Trusted Gatekeeper",
        shortLabel = "Friend Code",
        description = "Unlock with a paired friend's offline 6-char code."
    ),
    STRANGER_JURY(
        label = "Accountability Review",
        shortLabel = "Review",
        description = "50-char reflection + offline review cooldown."
    );

    companion object {
        fun fromRaw(raw: String?): UnlockMode =
            entries.firstOrNull { it.name == raw } ?: TIME_LOCK
    }
}

enum class RequestTargetType {
    FRIEND,
    STRANGER_JURY;

    companion object {
        fun fromRaw(raw: String?): RequestTargetType =
            entries.firstOrNull { it.name == raw } ?: STRANGER_JURY
    }
}

enum class RequestStatus {
    PENDING,
    APPROVED,
    DENIED,
    EXPIRED;

    companion object {
        fun fromRaw(raw: String?): RequestStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class VoteDecision {
    APPROVE,
    DENY
}

data class UserProfile(
    val displayName: String = "GateLock User",
    val friendCode: String = "",
    val pairedGatekeepers: List<PairedGatekeeper> = emptyList(),
    val reputationScore: Long = 0L,
    val dailyGoalMinutes: Long = 180L,
    val antiBypassEnabled: Boolean = false,
    val cooldownUntilMillis: Long = 0L
)

data class PairedGatekeeper(
    val id: String,
    val name: String,
    val sharedCode: String,
    val pairedAtMillis: Long
)

data class UnlockRequest(
    val id: String,
    val targetType: String,
    val appName: String,
    val packageName: String,
    val usedMinutesToday: Long,
    val reasonText: String,
    val status: String,
    val challengeCode: String,
    val approvalsCount: Long,
    val denialsCount: Long,
    val requiredApprovals: Long,
    val graceMinutes: Long,
    val reviewReadyAtMillis: Long,
    val expiresAtMillis: Long,
    val createdAtMillis: Long,
    val lastReasonChip: String = ""
) {
    val parsedTargetType: RequestTargetType get() = RequestTargetType.fromRaw(targetType)
    val parsedStatus: RequestStatus get() = RequestStatus.fromRaw(status)
}

data class InstalledAppUiModel(
    val packageName: String,
    val appName: String,
    val icon: Drawable? = null,
    val usedMinutesToday: Int = 0,
    val trackingEnabled: Boolean = false,
    val dailyLimitMinutes: Int = 30,
    val unlockMode: UnlockMode = UnlockMode.TIME_LOCK,
    val locked: Boolean = false,
    val lockedUntilMillis: Long = 0L,
    val graceUntilMillis: Long = 0L
) {
    fun isEffectivelyLocked(nowMillis: Long): Boolean {
        if (graceUntilMillis > nowMillis) return false
        if (locked && (lockedUntilMillis == 0L || lockedUntilMillis > nowMillis)) return true
        return trackingEnabled && usedMinutesToday >= dailyLimitMinutes
    }

    fun remainingMinutes(): Int = (dailyLimitMinutes - usedMinutesToday).coerceAtLeast(0)
}

data class PermissionHealth(
    val usageAccessGranted: Boolean = false,
    val overlayGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false
) {
    val coreReady: Boolean get() = usageAccessGranted && overlayGranted
    val allGranted: Boolean get() = usageAccessGranted && overlayGranted && notificationsGranted && batteryUnrestricted
    val grantedCount: Int
        get() = listOf(usageAccessGranted, overlayGranted, notificationsGranted, batteryUnrestricted).count { it }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
