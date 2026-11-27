package com.eudero.maplib

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import org.osmdroid.views.overlay.mylocation.IMyLocationConsumer
import org.osmdroid.views.overlay.mylocation.IMyLocationProvider

/** 내 위치 표시용 위치 제공자: GPS 위주 + 필터(정확도·튀는 점·칼만). 네트워크 위치는 GPS가 한동안 없을 때만 쓴다. */
class SmoothLocationProvider(ctx: Context) : IMyLocationProvider, LocationListener {
    private val lm = ctx.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val filter = LocationFilter()
    private var consumer: IMyLocationConsumer? = null
    private var last: Location? = null
    private var lastGpsAt = 0L

    @SuppressLint("MissingPermission")
    override fun startLocationProvider(c: IMyLocationConsumer?): Boolean {
        consumer = c
        var ok = false
        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, this, Looper.getMainLooper()); ok = true }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000L, 8f, this, Looper.getMainLooper()); ok = true }
        } catch (_: SecurityException) { }
        return ok
    }

    override fun stopLocationProvider() { consumer = null; runCatching { lm.removeUpdates(this) } }
    override fun getLastKnownLocation(): Location? = last
    override fun destroy() { stopLocationProvider() }

    override fun onLocationChanged(l: Location) {
        val now = System.currentTimeMillis()
        if (l.provider == LocationManager.GPS_PROVIDER) lastGpsAt = now
        else if (now - lastGpsAt < 15000) return                 // GPS가 살아있으면 네트워크 위치는 무시 (튐의 주범)
        val f = filter.process(l) ?: return
        last = f; consumer?.onLocationChanged(f, this)
    }
    @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
    override fun onProviderEnabled(p: String) {}
    override fun onProviderDisabled(p: String) {}
}
