package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.gateLockDataStore: DataStore<Preferences> by preferencesDataStore(name = "gatelock_prefs")

class PreferencesManager(private val context: Context) {
    private val onboardingDoneKey = booleanPreferencesKey("onboarding_done")
    private val antiBypassEnabledKey = booleanPreferencesKey("anti_bypass_enabled")
    private val antiBypassGraceUntilKey = longPreferencesKey("anti_bypass_grace_until")
    private val monitorEnabledKey = booleanPreferencesKey("monitor_enabled")
    private val lastActiveLockCountKey = longPreferencesKey("last_active_lock_count")

    // Offline user profile fields
    private val displayNameKey = stringPreferencesKey("local_display_name")
    private val friendCodeKey = stringPreferencesKey("local_friend_code")
    private val dailyGoalMinutesKey = longPreferencesKey("local_daily_goal_minutes")
    private val reputationScoreKey = longPreferencesKey("local_reputation_score")
    private val cooldownUntilKey = longPreferencesKey("local_cooldown_until")

    val onboardingDone: Flow<Boolean> = context.gateLockDataStore.data.map { it[onboardingDoneKey] ?: false }
    val antiBypassEnabled: Flow<Boolean> = context.gateLockDataStore.data.map { it[antiBypassEnabledKey] ?: false }
    val antiBypassGraceUntil: Flow<Long> = context.gateLockDataStore.data.map { it[antiBypassGraceUntilKey] ?: 0L }
    val monitorEnabled: Flow<Boolean> = context.gateLockDataStore.data.map { it[monitorEnabledKey] ?: true }

    val localProfileRaw: Flow<UserProfile> = context.gateLockDataStore.data.map { prefs ->
        UserProfile(
            displayName = prefs[displayNameKey] ?: "Local Focus Profile",
            friendCode = prefs[friendCodeKey] ?: "",
            reputationScore = prefs[reputationScoreKey] ?: 0L,
            dailyGoalMinutes = prefs[dailyGoalMinutesKey] ?: 180L,
            antiBypassEnabled = prefs[antiBypassEnabledKey] ?: false,
            cooldownUntilMillis = prefs[cooldownUntilKey] ?: 0L
        )
    }

    suspend fun ensureLocalFriendCode(): String {
        val current = context.gateLockDataStore.data.first()[friendCodeKey].orEmpty()
        if (OfflineGatekeeperCrypto.isValidCode(current)) return current
        val generated = OfflineGatekeeperCrypto.generateRandomCode()
        context.gateLockDataStore.edit { prefs ->
            prefs[friendCodeKey] = generated
        }
        return generated
    }

    suspend fun setDisplayName(name: String) {
        val cleaned = name.trim().ifBlank { "Local Focus Profile" }.take(60)
        context.gateLockDataStore.edit { it[displayNameKey] = cleaned }
    }

    suspend fun setDailyGoalMinutes(minutes: Long) {
        context.gateLockDataStore.edit { it[dailyGoalMinutesKey] = minutes.coerceIn(30L, 720L) }
    }

    suspend fun setCooldownUntilMillis(untilMillis: Long) {
        context.gateLockDataStore.edit { it[cooldownUntilKey] = untilMillis.coerceAtLeast(0L) }
    }

    suspend fun incrementReputationScore() {
        context.gateLockDataStore.edit { prefs ->
            val current = prefs[reputationScoreKey] ?: 0L
            prefs[reputationScoreKey] = current + 1L
        }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.gateLockDataStore.edit { it[onboardingDoneKey] = done }
    }

    suspend fun setAntiBypassEnabled(enabled: Boolean, hasActiveLocks: Boolean) {
        context.gateLockDataStore.edit { prefs ->
            prefs[antiBypassEnabledKey] = enabled
            if (!enabled && hasActiveLocks) {
                prefs[antiBypassGraceUntilKey] = System.currentTimeMillis() + 60_000L
            } else if (enabled) {
                prefs[antiBypassGraceUntilKey] = 0L
            }
        }
    }

    suspend fun isAntiBypassActiveNow(): Boolean {
        val prefs = context.gateLockDataStore.data.first()
        val enabled = prefs[antiBypassEnabledKey] ?: false
        val graceUntil = prefs[antiBypassGraceUntilKey] ?: 0L
        if (!enabled) return false
        return System.currentTimeMillis() >= graceUntil
    }

    suspend fun setActiveLockCount(count: Long) {
        context.gateLockDataStore.edit { it[lastActiveLockCountKey] = count }
    }

    suspend fun setMonitorEnabled(enabled: Boolean) {
        context.gateLockDataStore.edit { it[monitorEnabledKey] = enabled }
    }
}
