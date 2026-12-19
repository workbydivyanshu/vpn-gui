package io.github.workbydivyanshu.vpngui.data

import android.content.Context
import io.github.workbydivyanshu.vpngui.domain.AppSettings
import io.github.workbydivyanshu.vpngui.domain.DnsPresets
import io.github.workbydivyanshu.vpngui.domain.ProfileNaming
import io.github.workbydivyanshu.vpngui.domain.VpnProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

class ProfileStore(
    context: Context,
    private val crypto: KeystoreCrypto = KeystoreCrypto(),
) : ProfileRepository {
    private val dir = File(context.noBackupFilesDir, "profiles").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val settingsFile = File(dir, "settings.json")

    override suspend fun getSettings(): AppSettings = withContext(Dispatchers.IO) {
        readSettings()
    }

    override suspend fun setGlobalDns(servers: String?): Result<AppSettings> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = servers?.let(DnsPresets::normalizeDnsList)?.takeIf { it.isNotEmpty() }
            if (normalized != null) {
                require(DnsPresets.isValidDnsList(normalized)) {
                    "Enter valid comma-separated IPv4 or IPv6 DNS addresses"
                }
            }
            val next = readSettings().copy(globalDns = normalized)
            writeSettings(next)
            next
        }
    }

    override suspend fun setExcludedPackages(packages: Set<String>): Result<AppSettings> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleaned = packages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                val next = readSettings().copy(excludedPackages = cleaned)
                writeSettings(next)
                next
            }
        }

    override suspend fun setLastActiveStorageId(storageId: String?): AppSettings = withContext(Dispatchers.IO) {
        val next = readSettings().copy(lastActiveStorageId = storageId)
        writeSettings(next)
        next
    }

    override suspend fun setBlockIpv6(enabled: Boolean): Result<AppSettings> = withContext(Dispatchers.IO) {
        runCatching {
            val next = readSettings().copy(blockIpv6 = enabled)
            writeSettings(next)
            next
        }
    }

    override suspend fun setAutoFallback(enabled: Boolean): Result<AppSettings> = withContext(Dispatchers.IO) {
        runCatching {
            val next = readSettings().copy(autoFallback = enabled)
            writeSettings(next)
            next
        }
    }

    private fun readSettings(): AppSettings {
        if (!settingsFile.exists()) return AppSettings()
        return runCatching {
            val o = JSONObject(settingsFile.readText(StandardCharsets.UTF_8))
            val dns = if (o.isNull("globalDns")) null else o.optString("globalDns").takeIf { it.isNotBlank() }
            val last = if (o.isNull("lastActiveStorageId")) null else o.optString("lastActiveStorageId").takeIf { it.isNotBlank() }
            val blockIpv6 = o.optBoolean("blockIpv6", true)
            val autoFallback = o.optBoolean("autoFallback", false)
            val excluded = buildSet {
                val arr = o.optJSONArray("excludedPackages")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val pkg = arr.optString(i).trim()
                        if (pkg.isNotEmpty()) add(pkg)
                    }
                }
            }
            AppSettings(
                globalDns = dns,
                excludedPackages = excluded,
                lastActiveStorageId = last,
                blockIpv6 = blockIpv6,
                autoFallback = autoFallback,
            )
        }.getOrElse { AppSettings() }
    }

    private fun writeSettings(settings: AppSettings) {
        val excludedArr = JSONArray()
        settings.excludedPackages.sorted().forEach { excludedArr.put(it) }
        val obj = JSONObject().apply {
            put("globalDns", settings.globalDns ?: JSONObject.NULL)
            put("excludedPackages", excludedArr)
            put("lastActiveStorageId", settings.lastActiveStorageId ?: JSONObject.NULL)
            put("blockIpv6", settings.blockIpv6)
            put("autoFallback", settings.autoFallback)
        }
        writeAtomic(settingsFile, obj.toString().toByteArray(StandardCharsets.UTF_8))
    }

    override suspend fun list(): List<VpnProfile> = withContext(Dispatchers.IO) {
        readIndex()
    }

    override suspend fun importConfig(displayName: String, rawConfig: String): Result<VpnProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(ProfileNaming.isValidWireGuardConfig(rawConfig)) {
                    "Not a valid WireGuard config (needs [Interface] and [Peer] sections)"
                }
                val current = readIndex()
                val baseId = ProfileNaming.stripConfExtension(displayName)
                val existingTunnels = current.map { it.tunnelName }.toSet()
                val tunnelName = ProfileNaming.sanitizeTunnelName(baseId, existingTunnels)
                val summary = ProfileNaming.parseConfigSummary(rawConfig)
                val storageId = UUID.randomUUID().toString()
                val profile = VpnProfile(
                    storageId = storageId,
                    id = baseId,
                    label = ProfileNaming.labelFor(baseId),
                    country = ProfileNaming.countryFor(baseId),
                    tunnelName = tunnelName,
                    address = summary.address,
                    dns = summary.dns,
                    configMtu = summary.mtu,
                    mtuOverride = null,
                )
                writeAtomic(blobFile(storageId), crypto.encrypt(rawConfig.toByteArray(StandardCharsets.UTF_8)))
                writeIndex(current + profile)
                profile
            }
        }

    override suspend fun readConfig(storageId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = blobFile(storageId)
            require(file.exists()) { "Profile config file missing" }
            String(crypto.decrypt(file.readBytes()), StandardCharsets.UTF_8)
        }
    }

    override suspend fun updateProfile(
        storageId: String,
        newLabel: String,
        newMtuOverride: Int?,
        newDnsOverride: String?,
    ): Result<List<VpnProfile>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanLabel = newLabel.trim()
            require(cleanLabel.isNotEmpty()) { "Label cannot be empty" }
            if (newMtuOverride != null) {
                require(newMtuOverride in 576..9000) { "MTU must be between 576 and 9000" }
            }
            val cleanDns = newDnsOverride?.let(DnsPresets::normalizeDnsList)?.takeIf { it.isNotEmpty() }
            if (cleanDns != null) {
                require(DnsPresets.isValidDnsList(cleanDns)) {
                    "Enter valid comma-separated IPv4 or IPv6 DNS addresses"
                }
            }
            val updated = readIndex().map { profile ->
                if (profile.storageId == storageId) {
                    profile.copy(
                        label = cleanLabel,
                        mtuOverride = newMtuOverride,
                        dnsOverride = cleanDns,
                    )
                } else {
                    profile
                }
            }
            writeIndex(updated)
            updated
        }
    }

    override suspend fun delete(storageId: String): Result<List<VpnProfile>> = withContext(Dispatchers.IO) {
        runCatching {
            val updated = readIndex().filterNot { it.storageId == storageId }
            val file = blobFile(storageId)
            if (file.exists()) file.delete()
            writeIndex(updated)
            updated
        }
    }

    private fun blobFile(storageId: String): File = File(dir, "$storageId.wg")

    private fun readIndex(): List<VpnProfile> {
        if (!indexFile.exists()) return emptyList()
        val array = JSONArray(indexFile.readText(StandardCharsets.UTF_8))
        val out = ArrayList<VpnProfile>(array.length())
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            val id = o.getString("id")
            out.add(
                VpnProfile(
                    storageId = o.getString("storageId"),
                    id = id,
                    label = o.getString("label"),
                    country = o.optString("country", "").ifBlank { ProfileNaming.countryFor(id) },
                    tunnelName = o.getString("tunnelName"),
                    address = o.optString("address", ""),
                    dns = o.optString("dns", ""),
                    configMtu = if (o.isNull("configMtu")) null else o.optInt("configMtu"),
                    mtuOverride = if (o.isNull("mtuOverride")) null else o.optInt("mtuOverride"),
                    dnsOverride = if (o.isNull("dnsOverride")) null else o.optString("dnsOverride").takeIf { it.isNotBlank() },
                ),
            )
        }
        return out
    }

    private fun writeIndex(profiles: List<VpnProfile>) {
        val array = JSONArray()
        for (p in profiles) {
            array.put(
                JSONObject().apply {
                    put("storageId", p.storageId)
                    put("id", p.id)
                    put("label", p.label)
                    put("country", p.country)
                    put("tunnelName", p.tunnelName)
                    put("address", p.address)
                    put("dns", p.dns)
                    put("configMtu", p.configMtu ?: JSONObject.NULL)
                    put("mtuOverride", p.mtuOverride ?: JSONObject.NULL)
                    put("dnsOverride", p.dnsOverride ?: JSONObject.NULL)
                },
            )
        }
        writeAtomic(indexFile, array.toString().toByteArray(StandardCharsets.UTF_8))
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }
}
