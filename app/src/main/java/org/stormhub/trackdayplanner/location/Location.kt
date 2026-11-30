package org.stormhub.trackdayplanner.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface LocationState {
    data object Unknown : LocationState
    data object NoPermission : LocationState
    data object Loading : LocationState
    data object Unavailable : LocationState
    data class Found(val latitude: Double, val longitude: Double) : LocationState
}

fun hasLocationPermission(context: Context) =
    context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
fun lastKnownLocation(context: Context): Location? {
    if (!hasLocationPermission(context)) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    return try {
        manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
    } catch (e: SecurityException) {
        null
    }
}

/** Asks for a new position. Can take several seconds, so show [lastKnownLocation] meanwhile. */
@SuppressLint("MissingPermission")
suspend fun freshLocation(context: Context): Location? {
    if (!hasLocationPermission(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    return try {
        val providers = manager.getProviders(true)
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER).firstOrNull { it in providers } ?: return null
        withTimeoutOrNull(30_000) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                    if (cont.isActive) cont.resume(location)
                }
            }
        }
    } catch (e: SecurityException) {
        null
    }
}
