package com.fabiocati.firenzebus.shared.data.remote

/**
 * Result of a conditional HTTP GET supporting `ETag` / `Last-Modified` (`304 Not Modified`).
 */
class BinaryHttpResponse(
    val bytes: ByteArray? = null,
    val notModified: Boolean = false,
    val eTag: String? = null,
    val lastModified: String? = null,
)

/**
 * Minimal multiplatform binary HTTP client for fetching GTFS-RT Protocol Buffers feeds
 * from Regione Toscana Open Data (https://dati.toscana.it/dataset/rt-oraritr).
 */
interface BinaryHttpClient {
    suspend fun getBytes(url: String): ByteArray

    suspend fun getConditional(
        url: String,
        ifNoneMatch: String? = null,
        ifModifiedSince: String? = null,
    ): BinaryHttpResponse = BinaryHttpResponse(bytes = getBytes(url))
}

expect fun createPlatformHttpClient(): BinaryHttpClient

expect fun currentEpochSeconds(): Long

expect fun currentEpochSecondsDouble(): Double

/**
 * Converts a Unix timestamp (seconds) into minutes since midnight in Europe/Rome (Florence local time).
 */
expect fun epochSecondsToFlorenceMinutesOfDay(epochSeconds: Long): Int
