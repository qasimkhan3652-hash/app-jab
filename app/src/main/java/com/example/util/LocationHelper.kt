package com.example.util

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.provider.Settings
import com.example.data.remote.awaitResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class GpsReading(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    val available: Boolean
)

object LocationHelper {

    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        return if (raw.isNullOrBlank()) "android-device-unknown" else "and-$raw"
    }

    @SuppressLint("MissingPermission")
    suspend fun captureCurrentGps(context: Context, hasPermission: Boolean): GpsReading {
        if (!hasPermission) {
            return GpsReading(0.0, 0.0, 0.0, available = false)
        }
        val client = LocationServices.getFusedLocationProviderClient(context)
        return try {
            val cts = CancellationTokenSource()
            val fresh: Location? = client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).awaitResult()
            val loc = fresh ?: client.lastLocation.awaitResult()
            if (loc != null) {
                GpsReading(
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    accuracyMeters = loc.accuracy.toDouble(),
                    available = true
                )
            } else {
                GpsReading(0.0, 0.0, 0.0, available = false)
            }
        } catch (_: Exception) {
            GpsReading(0.0, 0.0, 0.0, available = false)
        }
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        if ((lat1 == 0.0 && lon1 == 0.0) || (lat2 == 0.0 && lon2 == 0.0)) return 0.0
        val earthRadiusMeters = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusMeters * c
    }
}
