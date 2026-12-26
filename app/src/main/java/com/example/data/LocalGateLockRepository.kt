package com.example.data

import com.example.blocking.UsageStatsHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.util.UUID

class LocalGateLockRepository(
    private val db: GateLockDatabase,
    private val prefs: PreferencesManager
) {
    private val usageDao = db.appUsageDao()
    private val gatekeeperDao = db.gatekeeperDao()
    private val requestDao = db.unlockRequestDao()

    suspend fun ensureInitialized() {
        prefs.ensureLocalFriendCode()
    }

    fun observeProfile(): Flow<UserProfile> = combine(
        prefs.localProfileRaw,
        gatekeeperDao.observeAll()
    ) { rawProfile, gatekeepers ->
        rawProfile.copy(
            pairedGatekeepers = gatekeepers.map {
                PairedGatekeeper(
                    id = it.id,
                    name = it.name,
                    sharedCode = it.sharedCode,
                    pairedAtMillis = it.pairedAtMillis
                )
            }
        )
    }

    fun observeAppLimits(): Flow<List<AppUsageEntity>> = usageDao.observeAll()

    fun observeUnlockRequests(): Flow<List<UnlockRequest>> = requestDao.observeAll().map { rows ->
        rows.map { it.toDomain() }
    }

    fun observePendingReviewRequests(): Flow<List<UnlockRequest>> = observeUnlockRequests().map { all ->
        val now = System.currentTimeMillis()
        all.filter { req ->
            req.parsedStatus == RequestStatus.PENDING &&
                req.parsedTargetType == RequestTargetType.STRANGER_JURY &&
                (req.expiresAtMillis == 0L || req.expiresAtMillis > now)
        }
    }

    suspend fun upsertAppLimit(app: InstalledAppUiModel): Result<Unit> = runCatching {
        val now = System.currentTimeMillis()
        usageDao.upsert(
            AppUsageEntity(
                packageName = app.packageName,
                appName = app.appName.trim().ifBlank { app.packageName }.take(100),
                usedMinutesToday = app.usedMinutesToday.coerceIn(0, 1440),
                dateKey = UsageStatsHelper.todayDateKey(),
                trackingEnabled = app.trackingEnabled,
                dailyLimitMinutes = app.dailyLimitMinutes.coerceIn(5, 180),
                unlockMode = app.unlockMode.name,
                locked = app.locked,
                lockedUntilMillis = app.lockedUntilMillis.coerceAtLeast(0L),
                graceUntilMillis = app.graceUntilMillis.coerceAtLeast(0L),
                lastUpdatedMillis = now
            )
        )
    }

    suspend fun syncDailyUsageMap(usageMap: Map<String, Int>) {
        if (usageMap.isEmpty()) return
        val existing = usageDao.getAllOnce()
        if (existing.isEmpty()) return
        val now = System.currentTimeMillis()
        val dateKey = UsageStatsHelper.todayDateKey()
        val updated = existing.map { row ->
            val fresh = usageMap[row.packageName] ?: row.usedMinutesToday
            row.copy(
                usedMinutesToday = fresh,
                dateKey = dateKey,
                lastUpdatedMillis = now
            )
        }
        usageDao.upsertAll(updated)
    }

    suspend fun grantGracePeriod(packageName: String, appName: String, graceMinutes: Int): Result<Unit> = runCatching {
        val graceUntil = System.currentTimeMillis() + graceMinutes.coerceIn(5, 60) * 60_000L
        val existing = usageDao.getByPackage(packageName)
        if (existing != null) {
            usageDao.grantGrace(packageName, graceUntil)
        } else {
            usageDao.upsert(
                AppUsageEntity(
                    packageName = packageName,
                    appName = appName.ifBlank { packageName }.take(100),
                    usedMinutesToday = 0,
                    dateKey = UsageStatsHelper.todayDateKey(),
                    trackingEnabled = true,
                    dailyLimitMinutes = 30,
                    unlockMode = UnlockMode.STRANGER_JURY.name,
                    locked = false,
                    lockedUntilMillis = 0L,
                    graceUntilMillis = graceUntil,
                    lastUpdatedMillis = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun updateDisplayName(name: String) = prefs.setDisplayName(name)
    suspend fun updateDailyGoal(minutes: Int) = prefs.setDailyGoalMinutes(minutes.toLong())
    suspend fun setCooldownUntil(millis: Long) = prefs.setCooldownUntilMillis(millis)

    suspend fun pairGatekeeper(rawName: String, rawCode: String): Result<String> = runCatching {
        val code = OfflineGatekeeperCrypto.normalizeCode(rawCode)
        require(OfflineGatekeeperCrypto.isValidCode(code)) {
            "Enter a valid 6-character alphanumeric Gatekeeper key."
        }
        val current = gatekeeperDao.getAllOnce()
        if (current.any { it.sharedCode == code }) {
            return@runCatching "That Gatekeeper key is already paired."
        }
        require(current.size < 2) {
            "You can pair up to 2 Trusted Gatekeepers. Remove one first."
        }
        val name = rawName.trim().ifBlank { "Friend #${current.size + 1}" }.take(40)
        gatekeeperDao.upsert(
            PairedGatekeeperEntity(
                id = UUID.randomUUID().toString(),
                name = name,
                sharedCode = code,
                pairedAtMillis = System.currentTimeMillis()
            )
        )
        "Paired with $name ($code)"
    }

    suspend fun removeGatekeeper(id: String): Result<Unit> = runCatching {
        gatekeeperDao.deleteById(id)
    }

    fun generateApprovalCode(sharedKey: String, challengeCode: String): Result<String> = runCatching {
        val cleanKey = OfflineGatekeeperCrypto.normalizeCode(sharedKey)
        val cleanChallenge = OfflineGatekeeperCrypto.normalizeCode(challengeCode)
        require(OfflineGatekeeperCrypto.isValidCode(cleanKey)) {
            "Select or enter a valid 6-character shared key."
        }
        require(OfflineGatekeeperCrypto.isValidCode(cleanChallenge)) {
            "Enter the 6-character challenge code shown on your friend's phone."
        }
        OfflineGatekeeperCrypto.computeApprovalCode(cleanKey, cleanChallenge)
    }

    suspend fun submitUnlockRequest(
        targetType: RequestTargetType,
        appName: String,
        packageName: String,
        usedMinutesToday: Int,
        reasonText: String,
        graceMinutes: Int = 15
    ): Result<UnlockRequest> = runCatching {
        val cleanedReason = reasonText.trim()
        val minLen = if (targetType == RequestTargetType.STRANGER_JURY) 50 else 10
        require(cleanedReason.length >= minLen) {
            "Please write at least $minLen characters explaining why you need access."
        }
        if (targetType == RequestTargetType.FRIEND) {
            val paired = gatekeeperDao.getAllOnce()
            val ownCode = prefs.ensureLocalFriendCode()
            require(paired.isNotEmpty() || OfflineGatekeeperCrypto.isValidCode(ownCode)) {
                "Pair a Trusted Gatekeeper in Settings first."
            }
        }
        val now = System.currentTimeMillis()
        val challengeCode = OfflineGatekeeperCrypto.generateRandomCode()
        val entity = LocalUnlockRequestEntity(
            id = UUID.randomUUID().toString(),
            targetType = targetType.name,
            appName = appName.trim().ifBlank { packageName }.take(100),
            packageName = packageName,
            usedMinutesToday = usedMinutesToday.coerceIn(0, 1440).toLong(),
            reasonText = cleanedReason.take(600),
            status = RequestStatus.PENDING.name,
            challengeCode = challengeCode,
            approvalsCount = 0L,
            denialsCount = 0L,
            requiredApprovals = 1L,
            graceMinutes = graceMinutes.coerceIn(5, 60).toLong(),
            // Offline Accountability Review includes a brief 60-second cooling-off delay before voting
            reviewReadyAtMillis = if (targetType == RequestTargetType.STRANGER_JURY) now + 60_000L else now,
            expiresAtMillis = now + if (targetType == RequestTargetType.STRANGER_JURY) 15 * 60_000L else 120 * 60_000L,
            createdAtMillis = now,
            lastReasonChip = ""
        )
        requestDao.upsert(entity)
        entity.toDomain()
    }

    suspend fun redeemFriendUnlockCode(requestId: String, enteredCode: String): Result<UnlockRequest> = runCatching {
        val req = requestDao.getById(requestId)
            ?: throw IllegalStateException("Unlock request not found.")
        require(req.status == RequestStatus.PENDING.name) {
            "This request is already closed."
        }
        val ownCode = prefs.ensureLocalFriendCode()
        val pairedKeys = gatekeeperDao.getAllOnce().map { it.sharedCode }
        val candidates = (pairedKeys + ownCode).distinct()

        val valid = OfflineGatekeeperCrypto.verifyApprovalCode(
            enteredCode = enteredCode,
            challengeCode = req.challengeCode,
            candidateKeys = candidates
        )
        require(valid) {
            "Approval code didn't match. Make sure your friend used the exact 6-char pairing key and challenge code ${req.challengeCode}."
        }

        val updated = req.copy(
            status = RequestStatus.APPROVED.name,
            approvalsCount = req.approvalsCount + 1L,
            lastReasonChip = "Verified offline code"
        )
        requestDao.upsert(updated)
        requestDao.insertVote(
            LocalUnlockVoteEntity(
                id = UUID.randomUUID().toString(),
                requestId = req.id,
                decision = VoteDecision.APPROVE.name,
                reasonChip = "Verified offline code",
                createdAtMillis = System.currentTimeMillis()
            )
        )
        grantGracePeriod(req.packageName, req.appName, req.graceMinutes.toInt())
        prefs.incrementReputationScore()
        updated.toDomain()
    }

    suspend fun castLocalVote(
        requestId: String,
        decision: VoteDecision,
        reasonChip: String
    ): Result<RequestStatus> = runCatching {
        val req = requestDao.getById(requestId)
            ?: throw IllegalStateException("Request not found.")
        require(req.status == RequestStatus.PENDING.name) {
            "This request has already closed."
        }
        val now = System.currentTimeMillis()
        if (decision == VoteDecision.APPROVE && now < req.reviewReadyAtMillis) {
            val waitSec = ((req.reviewReadyAtMillis - now) / 1000L).coerceAtLeast(1L)
            throw IllegalStateException("Wait ${waitSec}s cooling-off before approving this reflection.")
        }
        val newApprovals = if (decision == VoteDecision.APPROVE) req.approvalsCount + 1L else req.approvalsCount
        val newDenials = if (decision == VoteDecision.DENY) req.denialsCount + 1L else req.denialsCount
        val newStatus = if (decision == VoteDecision.APPROVE) RequestStatus.APPROVED else RequestStatus.DENIED
        val chip = reasonChip.trim().take(80)

        requestDao.upsert(
            req.copy(
                approvalsCount = newApprovals,
                denialsCount = newDenials,
                status = newStatus.name,
                lastReasonChip = chip
            )
        )
        requestDao.insertVote(
            LocalUnlockVoteEntity(
                id = UUID.randomUUID().toString(),
                requestId = req.id,
                decision = decision.name,
                reasonChip = chip,
                createdAtMillis = now
            )
        )
        if (newStatus == RequestStatus.APPROVED) {
            grantGracePeriod(req.packageName, req.appName, req.graceMinutes.toInt())
        } else {
            prefs.setCooldownUntilMillis(now + 15 * 60_000L)
        }
        prefs.incrementReputationScore()
        newStatus
    }

    suspend fun cancelOrExpireRequest(requestId: String, newStatus: RequestStatus): Result<Unit> = runCatching {
        requestDao.updateStatus(requestId, newStatus.name)
    }

    private fun LocalUnlockRequestEntity.toDomain() = UnlockRequest(
        id = id,
        targetType = targetType,
        appName = appName,
        packageName = packageName,
        usedMinutesToday = usedMinutesToday,
        reasonText = reasonText,
        status = status,
        challengeCode = challengeCode,
        approvalsCount = approvalsCount,
        denialsCount = denialsCount,
        requiredApprovals = requiredApprovals,
        graceMinutes = graceMinutes,
        reviewReadyAtMillis = reviewReadyAtMillis,
        expiresAtMillis = expiresAtMillis,
        createdAtMillis = createdAtMillis,
        lastReasonChip = lastReasonChip
    )
}
