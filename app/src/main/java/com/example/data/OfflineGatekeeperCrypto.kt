package com.example.data

import java.nio.charset.StandardCharsets
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/**
 * Pure offline challenge-response code generator using HMAC-SHA256.
 * Two phones paired with the same 6-character Gatekeeper key can generate
 * and verify unlock approval codes with zero internet access.
 */
object OfflineGatekeeperCrypto {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val CODE_LENGTH = 6

    fun generateRandomCode(): String = buildString(CODE_LENGTH) {
        repeat(CODE_LENGTH) {
            append(ALPHABET[Random.nextInt(ALPHABET.length)])
        }
    }

    fun normalizeCode(raw: String): String =
        raw.trim().uppercase().filter { it.isLetterOrDigit() }

    fun isValidCode(raw: String): Boolean {
        val code = normalizeCode(raw)
        return code.length == CODE_LENGTH && code.all { it in 'A'..'Z' || it in '0'..'9' }
    }

    /**
     * Computes a deterministic 6-character approval code from a shared Gatekeeper key
     * and the requester's 6-character challenge code.
     */
    fun computeApprovalCode(sharedKey: String, challengeCode: String): String {
        val cleanKey = normalizeCode(sharedKey)
        val cleanChallenge = normalizeCode(challengeCode)
        val mac = Mac.getInstance("HmacSHA256")
        val secretKey = SecretKeySpec(
            "GATELOCK_V1:$cleanKey".toByteArray(StandardCharsets.UTF_8),
            "HmacSHA256"
        )
        mac.init(secretKey)
        val digest = mac.doFinal("UNLOCK:$cleanChallenge".toByteArray(StandardCharsets.UTF_8))
        return buildString(CODE_LENGTH) {
            for (i in 0 until CODE_LENGTH) {
                val idx = (digest[i].toInt() and 0xFF) % ALPHABET.length
                append(ALPHABET[idx])
            }
        }
    }

    /**
     * Verifies a user-entered approval code against the device's own code and all paired keys.
     */
    fun verifyApprovalCode(
        enteredCode: String,
        challengeCode: String,
        candidateKeys: List<String>
    ): Boolean {
        val normalizedEntered = normalizeCode(enteredCode)
        if (normalizedEntered.length != CODE_LENGTH) return false
        return candidateKeys
            .map { normalizeCode(it) }
            .filter { it.length == CODE_LENGTH }
            .any { key ->
                constantTimeEquals(normalizedEntered, computeApprovalCode(key, challengeCode))
            }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }
}
