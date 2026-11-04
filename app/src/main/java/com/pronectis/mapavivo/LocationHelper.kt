package com.pronectis.mapavivo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Handler
import android.os.Looper
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

object LocationHelper {

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * Pide una ubicación con consumo balanceado (wifi/antenas, GPS solo si hace falta).
     * Llama a [done] una sola vez, en el hilo principal: con la ubicación, o null si no hay
     * permiso, falla o tarda más de [timeoutMs].
     */
    @SuppressLint("MissingPermission")
    fun current(context: Context, timeoutMs: Long = 15_000, done: (Location?) -> Unit) {
        if (!hasPermission(context)) { done(null); return }
        val handler = Handler(Looper.getMainLooper())
        val cancel = CancellationTokenSource()
        var finished = false
        fun finish(location: Location?) {
            if (finished) return
            finished = true
            handler.removeCallbacksAndMessages(null)
            done(location)
        }
        val client = LocationServices.getFusedLocationProviderClient(context)
        handler.postDelayed({
            cancel.cancel()
            // Si no llegó una ubicación nueva a tiempo, la última conocida sirve.
            client.lastLocation
                .addOnSuccessListener { finish(it) }
                .addOnFailureListener { finish(null) }
            handler.postDelayed({ finish(null) }, 3_000)
        }, timeoutMs)
        try {
            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancel.token)
                .addOnSuccessListener { location ->
                    if (location != null) finish(location)
                    else client.lastLocation
                        .addOnSuccessListener { finish(it) }
                        .addOnFailureListener { finish(null) }
                }
                .addOnFailureListener { finish(null) }
        } catch (_: SecurityException) {
            finish(null)
        }
    }
}
