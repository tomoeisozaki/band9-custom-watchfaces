/*  Copyright (C) 2023-2024 José Rebelo, Yoran Vulker  (Gadgetbridge XiaomiHealthService)
 *  Copyright (C) 2026 kidneyweakx                     (Kotlin port)
 *  Modified 2026 for Band 9 Companion EN: Handler timers, no separate GPS service.
 *  AGPL-3.0-or-later. See LICENSE-AGPL-3.0.
 */
package com.pimentel.band9uploader.health

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper

/**
 * Feeds phone GPS to a workout started on the band. Main thread only.
 *
 * It runs inside the always-on companion service, which was not started as a location service,
 * so Android only delivers fixes with the screen off if location access is "Allow all the time".
 */
class WorkoutGps(private val context: Context, private val io: Io) {
    interface Io {
        val enabled: Boolean
        fun reply(a: Int, b: Int, c: Int)
        fun send(location: Location)
        fun log(message: String)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val manager = context.getSystemService(LocationManager::class.java)
    private val stopRunnable = Runnable {
        io.log("Workout GPS: stopped, the band did not start or was out of reach.")
        stop()
    }
    private var listening = false
    private var fixed = false
    private var started = false

    private val listener = LocationListener { location ->
        if (!fixed) {
            fixed = true
            io.reply(0, 2, 2) // GPS is ready
        }
        if (started) io.send(location)
    }

    @SuppressLint("MissingPermission")
    fun onOpened() {
        if (!io.enabled || !hasPermission(context) || !manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            io.reply(3, 2, 10) // no phone GPS
            return
        }
        if (!listening) {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, listener, Looper.getMainLooper())
            listening = true
            io.log("Workout GPS: on")
        }
        // The band repeats this message while its start screen is open.
        if (!started) stopIn(START_TIMEOUT_MS)
    }

    /** Returns true when a workout just ended. */
    fun onStatus(status: Int): Boolean {
        when (status) {
            STARTED -> {
                handler.removeCallbacks(stopRunnable)
                started = true
            }
            FINISHED -> {
                stop()
                return true
            }
        }
        return false
    }

    fun onConnected() {
        if (started) handler.removeCallbacks(stopRunnable)
    }

    fun onDisconnected() {
        if (listening) stopIn(DISCONNECT_GRACE_MS)
    }

    fun stop() {
        handler.removeCallbacks(stopRunnable)
        if (listening) manager.removeUpdates(listener)
        listening = false
        fixed = false
        started = false
    }

    private fun stopIn(delayMs: Long) {
        handler.removeCallbacks(stopRunnable)
        handler.postDelayed(stopRunnable, delayMs)
    }

    companion object {
        private const val STARTED = 0
        private const val FINISHED = 3
        private const val START_TIMEOUT_MS = 5_000L
        private const val DISCONNECT_GRACE_MS = 120_000L

        fun hasPermission(context: Context): Boolean =
            listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }
}
