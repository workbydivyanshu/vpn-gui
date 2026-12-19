package io.github.workbydivyanshu.vpngui

import android.app.Application
import com.wireguard.android.backend.GoBackend
import io.github.workbydivyanshu.vpngui.data.GeoIpClient
import io.github.workbydivyanshu.vpngui.data.InstalledAppsProvider
import io.github.workbydivyanshu.vpngui.data.LatencyProber
import io.github.workbydivyanshu.vpngui.data.LeakChecker
import io.github.workbydivyanshu.vpngui.data.ProfileStore
import io.github.workbydivyanshu.vpngui.data.WireGuardController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VpnApplication : Application() {
    val profileStore: ProfileStore by lazy { ProfileStore(this) }
    val wireGuard: WireGuardController by lazy { WireGuardController(this) }
    val geoIp: GeoIpClient by lazy { GeoIpClient() }
    val installedApps: InstalledAppsProvider by lazy { InstalledAppsProvider(this) }
    val leakChecker: LeakChecker by lazy { LeakChecker(this, geoIp) }
    val latencyProber: LatencyProber by lazy { LatencyProber(profileStore) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        GoBackend.setAlwaysOnCallback {
            appScope.launch {
                reconnectLastProfile()
            }
        }
    }

    suspend fun reconnectLastProfile() {
        if (wireGuard.prepareIntent() != null) return
        val profiles = profileStore.list()
        if (profiles.isEmpty()) return
        val settings = profileStore.getSettings()
        val target = settings.lastActiveStorageId
            ?.let { id -> profiles.firstOrNull { it.storageId == id } }
            ?: profiles.first()
        val raw = profileStore.readConfig(target.storageId).getOrNull() ?: return
        wireGuard.connect(target, raw, settings.globalDns, settings.excludedPackages, settings.blockIpv6) {}
    }
}
