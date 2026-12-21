package com.fabiocati.firenzebus.shared.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.TimeZone

private class AndroidBinaryHttpClient : BinaryHttpClient {
    override suspend fun getBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", "FirenzeBus-KMP/1.0")
            setRequestProperty("Accept", "application/x-protobuf, application/octet-stream, */*")
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code fetching $url")
            }
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }
}

actual fun createPlatformHttpClient(): BinaryHttpClient = AndroidBinaryHttpClient()

actual fun currentEpochSeconds(): Long = System.currentTimeMillis() / 1000L

actual fun currentEpochSecondsDouble(): Double = System.currentTimeMillis() / 1000.0

private val florenceTimeZone: TimeZone = TimeZone.getTimeZone("Europe/Rome")

actual fun epochSecondsToFlorenceMinutesOfDay(epochSeconds: Long): Int {
    val calendar = Calendar.getInstance(florenceTimeZone)
    calendar.timeInMillis = epochSeconds * 1000L
    return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
}
