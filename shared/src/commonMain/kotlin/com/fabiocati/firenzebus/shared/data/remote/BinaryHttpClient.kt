package com.fabiocati.firenzebus.shared.data.remote

/**
 * Minimal multiplatform binary HTTP client for fetching GTFS-RT Protocol Buffers feeds
 * from Regione Toscana Open Data (https://dati.toscana.it/dataset/rt-oraritr).
 */
interface BinaryHttpClient {
    suspend fun getBytes(url: String): ByteArray
}

expect fun createPlatformHttpClient(): BinaryHttpClient

expect fun currentEpochSeconds(): Long

expect fun currentEpochSecondsDouble(): Double

/**
 * Converts a Unix timestamp (seconds) into minutes since midnight in Europe/Rome (Florence local time).
 */
expect fun epochSecondsToFlorenceMinutesOfDay(epochSeconds: Long): Int
