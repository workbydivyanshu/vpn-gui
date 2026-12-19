package io.github.workbydivyanshu.vpngui.data

import io.github.workbydivyanshu.vpngui.domain.ProfileNaming
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class LatencyProber(
    private val store: ProfileRepository,
) : LatencyGateway {

    override suspend fun probeAll(profiles: List<VpnProfile>): Map<String, Int?> =
        withContext(Dispatchers.IO) {
            coroutineScope {
                profiles.map { profile ->
                    async {
                        val raw = store.readConfig(profile.storageId).getOrNull()
                        val target = raw?.let(ProfileNaming::extractEndpoint)
                        profile.storageId to target?.let { pingIcmpMs(it.host) ?: measureTcpRttMs(it.host, it.port) }
                    }
                }.awaitAll().toMap()
            }
        }

    private fun pingIcmpMs(host: String): Int? {
        if (!SAFE_HOST_REGEX.matches(host)) return null
        return try {
            val proc = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", host)
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            if (!proc.waitFor(2, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
                return null
            }
            if (proc.exitValue() != 0) return null
            val match = PING_TIME_REGEX.find(out) ?: return null
            match.groupValues[1].toDoubleOrNull()?.roundToInt()?.coerceAtLeast(1)
        } catch (_: Exception) {
            null
        }
    }

    private fun measureTcpRttMs(host: String, port: Int): Int? {
        val startNs = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), TIMEOUT_MS)
            }
            elapsedMs(startNs)
        } catch (e: ConnectException) {
            if (e.message?.contains("refused", ignoreCase = true) == true) {
                elapsedMs(startNs)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun elapsedMs(startNs: Long): Int {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(1)
    }

    private companion object {
        const val TIMEOUT_MS = 1_200
        val SAFE_HOST_REGEX = Regex("^[a-zA-Z0-9._:-]+$")
        val PING_TIME_REGEX = Regex("time=([0-9.]+)\\s*ms")
    }
}
