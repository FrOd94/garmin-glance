package com.personal.garminglance.data

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

object JwtUtils {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Reads the `exp` claim (epoch seconds) from a JWT without verifying the signature.
     * Garmin's server always performs signature verification; this is solely for cache TTL.
     */
    fun extractExpiryEpochSeconds(jwt: String): Long? {
        val parts = jwt.trim().split('.')
        if (parts.size != 3) return null
        return runCatching {
            val payloadBytes = Base64.getUrlDecoder().decode(padBase64Url(parts[1]))
            val payload = String(payloadBytes, Charsets.UTF_8)
            json.parseToJsonElement(payload)
                .jsonObject["exp"]
                ?.jsonPrimitive
                ?.longOrNull
        }.getOrNull()
    }

    /**
     * Returns true when the token should be refreshed (missing, expired, or < [minRemainingSeconds] left).
     */
    fun shouldRefreshToken(
        expiresAtEpochSeconds: Long,
        nowEpochSeconds: Long,
        minRemainingSeconds: Long = 3600L,
    ): Boolean {
        return (expiresAtEpochSeconds - nowEpochSeconds) <= minRemainingSeconds
    }

    private fun padBase64Url(input: String): String {
        val remainder = input.length % 4
        return if (remainder == 0) input else input + "=".repeat(4 - remainder)
    }
}
