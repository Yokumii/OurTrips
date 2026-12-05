package cn.yokumi.ourtrips.feature.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.geo.LatLng

/**
 * 轻量的按需 GPS 定位控制器（对齐 iOS `MapLocationController`）：
 * 基于系统 `LocationManagerCompat`，无 GMS 依赖，仅在用户主动点击「定位到我的位置」时请求权限并获取一次位置。
 */
@Stable
internal class MapLocationController(private val context: Context) {
    var isLocating by mutableStateOf(false)
        private set

    var lastCoordinate by mutableStateOf<LatLng?>(null)
        private set

    var hasLocatedOnce by mutableStateOf(false)
        private set

    private var activeCancellation: CancellationSignal? = null
    private var pendingOnLocated: ((LatLng) -> Unit)? = null
    private var pendingOnError: ((String) -> Unit)? = null

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    fun requestCurrentLocation(
        launchPermissionRequest: () -> Unit,
        onLocated: (LatLng) -> Unit,
        onError: (String) -> Unit,
    ) {
        pendingOnLocated = onLocated
        pendingOnError = onError

        if (hasLocationPermission()) {
            fetchCurrentLocation()
        } else {
            isLocating = true
            launchPermissionRequest()
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (!isLocating) return
        if (granted || hasLocationPermission()) {
            fetchCurrentLocation()
        } else {
            finishWithError(context.getString(R.string.map_location_permission_denied))
        }
    }

    fun cancel() {
        activeCancellation?.cancel()
        activeCancellation = null
        isLocating = false
        pendingOnLocated = null
        pendingOnError = null
    }

    @SuppressLint("MissingPermission")
    private fun fetchCurrentLocation() {
        val manager = context.getSystemService(LocationManager::class.java)
        if (manager == null) {
            finishWithError(context.getString(R.string.map_location_unavailable))
            return
        }

        val provider = pickProvider(manager)
        if (provider == null) {
            finishWithError(context.getString(R.string.map_location_disabled))
            return
        }

        activeCancellation?.cancel()
        val signal = CancellationSignal()
        activeCancellation = signal
        isLocating = true

        runCatching {
            LocationManagerCompat.getCurrentLocation(
                manager,
                provider,
                signal,
                ContextCompat.getMainExecutor(context),
            ) { location ->
                activeCancellation = null
                val resolved = location ?: lastKnownBestLocation(manager)
                if (resolved != null) {
                    finishWithLocation(LatLng(latitude = resolved.latitude, longitude = resolved.longitude))
                } else {
                    finishWithError(context.getString(R.string.map_location_unavailable))
                }
            }
        }.onFailure { err ->
            activeCancellation = null
            val fallback = lastKnownBestLocation(manager)
            if (fallback != null) {
                finishWithLocation(LatLng(latitude = fallback.latitude, longitude = fallback.longitude))
            } else {
                finishWithError(
                    context.getString(R.string.map_location_failed, err.localizedMessage.orEmpty()),
                )
            }
        }
    }

    private fun pickProvider(manager: LocationManager): String? {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return candidates.firstOrNull { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
    }

    @SuppressLint("MissingPermission")
    private fun lastKnownBestLocation(manager: LocationManager): Location? {
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        return providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    private fun finishWithLocation(coord: LatLng) {
        isLocating = false
        lastCoordinate = coord
        hasLocatedOnce = true
        val callback = pendingOnLocated
        pendingOnLocated = null
        pendingOnError = null
        callback?.invoke(coord)
    }

    private fun finishWithError(message: String) {
        isLocating = false
        val callback = pendingOnError
        pendingOnLocated = null
        pendingOnError = null
        callback?.invoke(message)
    }
}

@Composable
internal fun rememberMapLocationController(): Pair<MapLocationController, () -> Unit> {
    val context = LocalContext.current.applicationContext
    val controller = remember(context) { MapLocationController(context) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants.values.any { it }
        controller.onPermissionResult(granted)
    }
    val launchRequest = remember(launcher) {
        {
            launcher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        }
    }
    return controller to launchRequest
}
