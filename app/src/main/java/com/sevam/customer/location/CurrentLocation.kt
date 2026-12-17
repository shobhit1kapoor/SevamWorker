package com.sevam.customer.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.SystemClock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

// A single fresh fix; cancellation and timeout always unregister the listener.
@SuppressLint("MissingPermission")
internal suspend fun currentLocation(context: Context): Location? = withTimeoutOrNull(15_000) {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        ?: return@withTimeoutOrNull null
    suspendCancellableCoroutine { continuation ->
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos > 30_000_000_000L) return
                manager.removeUpdates(this)
                if (continuation.isActive) continuation.resume(location)
            }
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) {
                manager.removeUpdates(this)
                if (continuation.isActive) continuation.resume(null)
            }
        }
        try {
            manager.requestLocationUpdates(provider, 0L, 0f, listener, android.os.Looper.getMainLooper())
            continuation.invokeOnCancellation { runCatching { manager.removeUpdates(listener) } }
        } catch (_: SecurityException) {
            if (continuation.isActive) continuation.resume(null)
        } catch (_: IllegalArgumentException) {
            if (continuation.isActive) continuation.resume(null)
        }
    }
}
