package com.fabiocati.firenzebus.shared.data.remote

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSTimeZone
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSession
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneWithName
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private class IosBinaryHttpClient : BinaryHttpClient {
    override suspend fun getBytes(url: String): ByteArray =
        getConditional(url).bytes ?: ByteArray(0)

    @OptIn(ExperimentalForeignApi::class)
    override suspend fun getConditional(
        url: String,
        ifNoneMatch: String?,
        ifModifiedSince: String?,
    ): BinaryHttpResponse = suspendCancellableCoroutine { cont ->
        val nsUrl = NSURL.URLWithString(url)
        if (nsUrl == null) {
            cont.resumeWithException(IllegalArgumentException("Invalid URL: $url"))
            return@suspendCancellableCoroutine
        }
        val request = NSMutableURLRequest.requestWithURL(
            URL = nsUrl,
            cachePolicy = NSURLRequestReloadIgnoringLocalCacheData,
            timeoutInterval = 15.0,
        ).apply {
            setHTTPMethod("GET")
            setValue("FirenzeBus-KMP/1.0", forHTTPHeaderField = "User-Agent")
            setValue("application/x-protobuf, application/octet-stream, */*", forHTTPHeaderField = "Accept")
            setValue("no-cache", forHTTPHeaderField = "Cache-Control")
            if (!ifNoneMatch.isNullOrBlank()) {
                setValue(ifNoneMatch, forHTTPHeaderField = "If-None-Match")
            }
            if (!ifModifiedSince.isNullOrBlank()) {
                setValue(ifModifiedSince, forHTTPHeaderField = "If-Modified-Since")
            }
        }

        val task = NSURLSession.sharedSession.dataTaskWithRequest(request) { data, response, error ->
            if (!cont.isActive) return@dataTaskWithRequest
            if (error != null) {
                cont.resumeWithException(RuntimeException(error.localizedDescription))
                return@dataTaskWithRequest
            }
            val httpResponse = response as? NSHTTPURLResponse
            val statusCode = httpResponse?.statusCode?.toInt() ?: 0
            val eTag = httpResponse?.headerIgnoreCase("ETag") ?: ifNoneMatch
            val lastMod = httpResponse?.headerIgnoreCase("Last-Modified") ?: ifModifiedSince
            if (statusCode == 304) {
                cont.resume(
                    BinaryHttpResponse(
                        bytes = null,
                        notModified = true,
                        eTag = eTag,
                        lastModified = lastMod,
                    ),
                )
                return@dataTaskWithRequest
            }
            if (statusCode !in 200..299) {
                cont.resumeWithException(RuntimeException("HTTP $statusCode fetching $url"))
                return@dataTaskWithRequest
            }
            cont.resume(
                BinaryHttpResponse(
                    bytes = data?.toByteArray() ?: ByteArray(0),
                    notModified = false,
                    eTag = eTag,
                    lastModified = lastMod,
                ),
            )
        }

        cont.invokeOnCancellation { task.cancel() }
        task.resume()
    }

    private fun NSHTTPURLResponse.headerIgnoreCase(name: String): String? {
        val target = name.lowercase()
        for ((k, v) in allHeaderFields) {
            if ((k as? String)?.lowercase() == target) {
                return v as? String
            }
        }
        return null
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun NSData.toByteArray(): ByteArray {
        val size = length.toInt()
        if (size == 0) return ByteArray(0)
        val result = ByteArray(size)
        val src = bytes ?: return ByteArray(0)
        result.usePinned { pinned ->
            memcpy(pinned.addressOf(0), src, length)
        }
        return result
    }
}

actual fun createPlatformHttpClient(): BinaryHttpClient = IosBinaryHttpClient()

actual fun currentEpochSeconds(): Long = NSDate().timeIntervalSince1970.toLong()

actual fun currentEpochSecondsDouble(): Double = NSDate().timeIntervalSince1970

private val florenceTimeZone: NSTimeZone? = NSTimeZone.timeZoneWithName("Europe/Rome")

actual fun epochSecondsToFlorenceMinutesOfDay(epochSeconds: Long): Int {
    val calendar = NSCalendar.currentCalendar.copy() as NSCalendar
    florenceTimeZone?.let { calendar.timeZone = it }
    val date = NSDate.dateWithTimeIntervalSince1970(epochSeconds.toDouble())
    val components = calendar.components(NSCalendarUnitHour or NSCalendarUnitMinute, fromDate = date)
    return (components.hour.toInt() * 60) + components.minute.toInt()
}
