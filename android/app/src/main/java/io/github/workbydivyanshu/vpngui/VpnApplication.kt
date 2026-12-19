package io.github.workbydivyanshu.vpngui

import android.app.Application
import io.github.workbydivyanshu.vpngui.data.GeoIpClient
import io.github.workbydivyanshu.vpngui.data.ProfileStore
import io.github.workbydivyanshu.vpngui.data.WireGuardController

class VpnApplication : Application() {
    val profileStore: ProfileStore by lazy { ProfileStore(this) }
    val wireGuard: WireGuardController by lazy { WireGuardController(this) }
    val geoIp: GeoIpClient by lazy { GeoIpClient() }
}
