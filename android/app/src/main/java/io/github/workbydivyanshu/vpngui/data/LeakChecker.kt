package io.github.workbydivyanshu.vpngui.data

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.provider.Settings
import io.github.workbydivyanshu.vpngui.domain.CheckStatus
import io.github.workbydivyanshu.vpngui.domain.LeakCheckItem
import io.github.workbydivyanshu.vpngui.domain.LeakReport
import io.github.workbydivyanshu.vpngui.domain.PublicEndpoint
import io.github.workbydivyanshu.vpngui.domain.SystemDnsStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

class LeakChecker(
    private val context: Context,
    private val geoIp: EndpointLookup,
) : LeakProbeGateway {

    override fun readSystemDnsStatus(): SystemDnsStatus {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val linkProps = cm?.activeNetwork?.let { cm.getLinkProperties(it) }
        val activeDns = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        val privateActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProps?.isPrivateDnsActive == true
        } else {
            false
        }
        val privateHost = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProps?.privateDnsServerName
        } else {
            null
        }
        val privateMode = try {
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        } catch (_: Exception) {
            null
        }
        return SystemDnsStatus(
            activeDns = activeDns,
            privateDnsActive = privateActive,
            privateDnsHost = privateHost,
            privateDnsMode = privateMode,
        )
    }

    override suspend fun runSelfTest(
        isConnected: Boolean,
        baselineEndpoint: PublicEndpoint?,
        blockIpv6: Boolean,
        fullTunnelRoutes: Boolean,
        excludedCount: Int,
    ): LeakReport = withContext(Dispatchers.IO) {
        val items = ArrayList<LeakCheckItem>(5)

        val currentV4 = geoIp.fetch()
        items += when {
            !isConnected -> LeakCheckItem(
                name = "IPv4 exit",
                detail = currentV4?.let { "${it.ip} (${it.country}) · direct" } ?: "Unreachable",
                status = CheckStatus.SKIP,
            )
            currentV4 == null -> LeakCheckItem(
                name = "IPv4 exit",
                detail = "Lookup timed out",
                status = CheckStatus.FAIL,
            )
            baselineEndpoint != null && currentV4.ip == baselineEndpoint.ip -> LeakCheckItem(
                name = "IPv4 exit",
                detail = "Matches direct IP (${currentV4.ip})",
                status = CheckStatus.FAIL,
            )
            else -> LeakCheckItem(
                name = "IPv4 exit",
                detail = "${currentV4.ip} (${currentV4.country})",
                status = CheckStatus.PASS,
            )
        }

        val ipv6Reachable = probeIpv6Reachable()
        items += when {
            !isConnected -> LeakCheckItem(
                name = "IPv6 leak",
                detail = if (ipv6Reachable) "Direct IPv6 active (connect VPN to block)" else "No direct IPv6",
                status = if (ipv6Reachable && blockIpv6) CheckStatus.WARN else CheckStatus.PASS,
            )
            blockIpv6 && !ipv6Reachable -> LeakCheckItem(
                name = "IPv6 leak",
                detail = "Blocked (zero IPv6 egress)",
                status = CheckStatus.PASS,
            )
            blockIpv6 && ipv6Reachable -> LeakCheckItem(
                name = "IPv6 leak",
                detail = "IPv6 still reachable while blocked",
                status = CheckStatus.FAIL,
            )
            else -> LeakCheckItem(
                name = "IPv6 leak",
                detail = if (ipv6Reachable) "Allowed (IPv6 reachable)" else "No IPv6 egress",
                status = if (ipv6Reachable) CheckStatus.WARN else CheckStatus.PASS,
            )
        }

        val dnsStatus = readSystemDnsStatus()
        val hasV6Dns = dnsStatus.activeDns.any { it.contains(':') }
        items += when {
            dnsStatus.activeDns.isEmpty() -> LeakCheckItem(
                name = "DNS resolvers",
                detail = "None reported by system",
                status = CheckStatus.WARN,
            )
            isConnected && blockIpv6 && hasV6Dns -> LeakCheckItem(
                name = "DNS resolvers",
                detail = "IPv6 DNS present: ${dnsStatus.activeDns.joinToString(", ")}",
                status = CheckStatus.WARN,
            )
            else -> LeakCheckItem(
                name = "DNS resolvers",
                detail = dnsStatus.activeDns.joinToString(", "),
                status = CheckStatus.PASS,
            )
        }

        items += if (dnsStatus.isPrivateDnsOverriding) {
            val host = dnsStatus.privateDnsHost ?: dnsStatus.privateDnsMode ?: "active"
            LeakCheckItem(
                name = "Private DNS",
                detail = "System DoT ($host) may override tunnel DNS",
                status = CheckStatus.WARN,
            )
        } else {
            LeakCheckItem(
                name = "Private DNS",
                detail = "Off — tunnel DNS in control",
                status = CheckStatus.PASS,
            )
        }

        items += when {
            !isConnected -> LeakCheckItem(
                name = "WebRTC / STUN",
                detail = "Idle — connect VPN to capture UDP STUN",
                status = CheckStatus.SKIP,
            )
            !fullTunnelRoutes -> LeakCheckItem(
                name = "WebRTC / STUN",
                detail = "Partial AllowedIPs — UDP STUN may bypass",
                status = CheckStatus.WARN,
            )
            excludedCount > 0 -> LeakCheckItem(
                name = "WebRTC / STUN",
                detail = "Full tunnel ($excludedCount excluded apps bypass)",
                status = CheckStatus.WARN,
            )
            else -> LeakCheckItem(
                name = "WebRTC / STUN",
                detail = "All UDP/STUN routed into 0.0.0.0/0, ::/0",
                status = CheckStatus.PASS,
            )
        }

        LeakReport(items = items, checkedAtMillis = System.currentTimeMillis())
    }

    private fun probeIpv6Reachable(): Boolean {
        val target = try {
            InetAddress.getByName("2606:4700:4700::1111")
        } catch (_: Exception) {
            return false
        }
        if (target !is Inet6Address) return false
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(target, 443), 2_500)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
