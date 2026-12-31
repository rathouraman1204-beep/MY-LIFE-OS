package life.os.mobile.places

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** One-shot location. Network is tried first. GPS is used only when the network fix is missing or too rough. */
object PlaceLocator {
    @Volatile var override: (suspend (Context) -> PlaceFix?)? = null

    fun fineGranted(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun backgroundGranted(context: Context) =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun locationOn(context: Context): Boolean {
        val manager = context.getSystemService(LocationManager::class.java) ?: return false
        return if (Build.VERSION.SDK_INT >= 28) manager.isLocationEnabled
        else manager.isProviderEnabled(LocationManager.GPS_PROVIDER) || manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    suspend fun current(context: Context, now: Long = System.currentTimeMillis()): PlaceFix? {
        override?.let { return it(context) }
        if (!fineGranted(context) || !locationOn(context)) return null
        lastFresh(context, now)?.let { return it }
        val network = request(context, LocationManager.NETWORK_PROVIDER)
        if (PlaceReading.usable(network, System.currentTimeMillis())) return network
        val gps = request(context, LocationManager.GPS_PROVIDER)
        return gps ?: network
    }

    private fun lastFresh(context: Context, now: Long): PlaceFix? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider ->
                try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
            }
            .map { it.toFix() }
            .filter { PlaceReading.usable(it, now) }
            .maxByOrNull { it.at }
    }

    @Suppress("DEPRECATION")
    private suspend fun request(context: Context, provider: String): PlaceFix? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        if (!runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)) return null
        return withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine { cont ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    try {
                        manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                            if (cont.isActive) cont.resume(location?.toFix())
                        }
                    } catch (_: SecurityException) {
                        if (cont.isActive) cont.resume(null)
                    }
                } else {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            manager.removeUpdates(this)
                            if (cont.isActive) cont.resume(location.toFix())
                        }
                    }
                    cont.invokeOnCancellation { runCatching { manager.removeUpdates(listener) } }
                    try {
                        manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    } catch (_: SecurityException) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }
    }

    private fun Location.toFix() = PlaceFix(latitude, longitude, if (hasAccuracy()) accuracy else 0f, time.takeIf { it > 0 } ?: System.currentTimeMillis())
}
