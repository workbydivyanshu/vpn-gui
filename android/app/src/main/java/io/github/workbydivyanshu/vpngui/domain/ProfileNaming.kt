package io.github.workbydivyanshu.vpngui.domain

import java.util.Locale

object ProfileNaming {
    private const val MAX_TUNNEL_NAME = 15
    private val TUNNEL_NAME_REGEX = Regex("^[a-zA-Z0-9_=+.-]{1,15}$")
    private val COUNTRY_PREFIXES: List<Pair<String, String>> = listOf(
        "ch" to "Switzerland",
        "ro" to "Romania",
        "de" to "Germany",
        "nl" to "Netherlands",
        "fr" to "France",
        "se" to "Sweden",
        "is" to "Iceland",
        "gb" to "United Kingdom",
        "uk" to "United Kingdom",
        "us" to "United States",
        "jp" to "Japan",
        "sg" to "Singapore",
    )

    fun stripConfExtension(fileName: String): String {
        val base = fileName.substringAfterLast('/').substringAfterLast('\\').trim()
        val stripped = if (base.lowercase(Locale.ROOT).endsWith(".conf")) {
            base.dropLast(5)
        } else {
            base
        }
        return stripped.trim().ifEmpty { "tunnel" }
    }

    fun countryFor(id: String): String {
        val lower = id.lowercase(Locale.ROOT)
        val head = lower.takeWhile { it in 'a'..'z' }
        COUNTRY_PREFIXES.firstOrNull { it.first == head }?.let { return it.second }
        if (head.startsWith("wg") && head.length == 4) {
            val suffix = head.substring(2)
            COUNTRY_PREFIXES.firstOrNull { it.first == suffix }?.let { return it.second }
        }
        val segment = lower.split('-', '_', ' ').getOrNull(1)
        if (segment != null) {
            COUNTRY_PREFIXES.firstOrNull { it.first == segment }?.let { return it.second }
        }
        return ""
    }

    fun countryCodeFor(nameOrId: String): String {
        val lower = nameOrId.lowercase(Locale.ROOT)
        return when {
            lower == "switzerland" || lower.startsWith("ch") -> "CH"
            lower == "romania" || lower.startsWith("ro") -> "RO"
            lower == "germany" || lower.startsWith("de") -> "DE"
            lower == "netherlands" || lower.startsWith("nl") -> "NL"
            lower == "france" || lower.startsWith("fr") -> "FR"
            lower == "sweden" || lower.startsWith("se") -> "SE"
            lower == "iceland" || lower.startsWith("is") -> "IS"
            lower == "united kingdom" || lower.startsWith("gb") || lower.startsWith("uk") -> "GB"
            lower == "united states" || lower.startsWith("us") -> "US"
            lower == "japan" || lower.startsWith("jp") -> "JP"
            lower == "singapore" || lower.startsWith("sg") -> "SG"
            else -> {
                val fromCountry = countryFor(nameOrId)
                if (fromCountry.isNotEmpty()) countryCodeFor(fromCountry) else "WG"
            }
        }
    }

    fun labelFor(id: String): String {
        val country = countryFor(id)
        if (country.isNotEmpty() && id.contains('-')) {
            val number = id.substringAfterLast('-').takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            if (number != null) {
                return "$country $number"
            }
        }
        val split = id.indexOfFirst { it.isDigit() }.let { if (it < 0) id.length else it }
        val head = id.substring(0, split)
        val tail = id.substring(split)
        if (country.isNotEmpty() && tail.isNotEmpty() && head.length <= 3 && head.all { it in 'a'..'z' || it in 'A'..'Z' }) {
            return "$country $tail"
        }
        if (head.isEmpty() || tail.isEmpty()) {
            return id
        }
        return "${head.uppercase(Locale.ROOT)} $tail"
    }

    fun sanitizeTunnelName(id: String, existing: Set<String>): String {
        val cleaned = id
            .map { ch -> if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '=' || ch == '+' || ch == '.' || ch == '-') ch else '-' }
            .joinToString("")
            .trim('-')
            .ifEmpty { "wg" }
        val base = if (cleaned.length <= MAX_TUNNEL_NAME) {
            cleaned
        } else {
            val tailDigits = Regex("-[0-9]{1,4}$").find(cleaned)?.value
            if (tailDigits != null) {
                cleaned.take(MAX_TUNNEL_NAME - tailDigits.length).trimEnd('-') + tailDigits
            } else {
                cleaned.take(MAX_TUNNEL_NAME)
            }
        }.ifEmpty { "wg" }
        if (base !in existing && TUNNEL_NAME_REGEX.matches(base)) {
            return base
        }
        var n = 1
        while (true) {
            val suffix = "-$n"
            val candidate = base.take((MAX_TUNNEL_NAME - suffix.length).coerceAtLeast(1)) + suffix
            if (candidate !in existing && TUNNEL_NAME_REGEX.matches(candidate)) {
                return candidate
            }
            n += 1
        }
    }

    fun parseConfigSummary(rawConfig: String): ConfigSummary {
        var inInterface = false
        var address = ""
        var dns = ""
        var mtu: Int? = null
        for (rawLine in rawConfig.lineSequence()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) continue
            if (line.startsWith('[') && line.endsWith(']')) {
                inInterface = line.equals("[Interface]", ignoreCase = true)
                continue
            }
            if (!inInterface) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim().lowercase(Locale.ROOT)
            val value = line.substring(eq + 1).trim()
            when (key) {
                "address" -> if (address.isEmpty()) address = value.substringBefore(',').trim()
                "dns" -> if (dns.isEmpty()) dns = value.substringBefore(',').trim()
                "mtu" -> mtu = value.toIntOrNull()?.takeIf { it in 576..9000 }
            }
        }
        return ConfigSummary(address = address, dns = dns, mtu = mtu)
    }

    fun applyMtuOverride(rawConfig: String, mtuOverride: Int?): String {
        if (mtuOverride == null) return rawConfig
        return upsertInterfaceField(rawConfig, "MTU", mtuOverride.coerceIn(576, 9000).toString())
    }

    fun applyDnsOverride(rawConfig: String, dnsOverride: String?): String {
        val normalized = dnsOverride?.let(DnsPresets::normalizeDnsList).orEmpty()
        if (normalized.isEmpty()) return rawConfig
        return upsertInterfaceField(rawConfig, "DNS", normalized)
    }

    fun applyExcludedApps(rawConfig: String, excludedPackages: Set<String>): String {
        val cleaned = excludedPackages
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.contains(',') && !it.contains(' ') }
            .sorted()
        if (cleaned.isEmpty()) return removeInterfaceField(rawConfig, "ExcludedApplications")
        return upsertInterfaceField(rawConfig, "ExcludedApplications", cleaned.joinToString(", "))
    }

    fun applyBlockIpv6(rawConfig: String, blockIpv6: Boolean): String {
        if (!blockIpv6) return rawConfig
        val lines = rawConfig.replace("\r\n", "\n").split('\n')
        var section = ""
        val out = ArrayList<String>(lines.size + 1)
        var sawAllowedIpsInPeer = false
        for (rawLine in lines) {
            val trimmed = rawLine.substringBefore('#').trim()
            if (trimmed.startsWith('[') && trimmed.endsWith(']')) {
                if (section.equals("[Peer]", ignoreCase = true) && !sawAllowedIpsInPeer) {
                    out.add("AllowedIPs = 0.0.0.0/0, ::/0")
                }
                section = trimmed
                sawAllowedIpsInPeer = false
                out.add(rawLine)
                continue
            }
            val eq = trimmed.indexOf('=')
            if (eq > 0 && section.equals("[Interface]", ignoreCase = true)) {
                val key = trimmed.substring(0, eq).trim().lowercase(Locale.ROOT)
                val value = trimmed.substring(eq + 1).trim()
                if (key == "address") {
                    val v4 = value.split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.contains(':') }
                    if (v4.isNotEmpty()) {
                        out.add("Address = ${v4.joinToString(", ")}")
                    } else {
                        out.add(rawLine)
                    }
                    continue
                }
                if (key == "dns") {
                    val v4 = value.split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.contains(':') }
                    if (v4.isNotEmpty()) {
                        out.add("DNS = ${v4.joinToString(", ")}")
                    }
                    continue
                }
            }
            if (eq > 0 && section.equals("[Peer]", ignoreCase = true)) {
                val key = trimmed.substring(0, eq).trim().lowercase(Locale.ROOT)
                val value = trimmed.substring(eq + 1).trim()
                if (key == "allowedips") {
                    sawAllowedIpsInPeer = true
                    val entries = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
                    if (entries.none { it == "::/0" }) {
                        entries.add("::/0")
                    }
                    out.add("AllowedIPs = ${entries.joinToString(", ")}")
                    continue
                }
            }
            out.add(rawLine)
        }
        if (section.equals("[Peer]", ignoreCase = true) && !sawAllowedIpsInPeer) {
            out.add("AllowedIPs = 0.0.0.0/0, ::/0")
        }
        return out.joinToString("\n")
    }

    private fun removeInterfaceField(rawConfig: String, key: String): String {
        val lines = rawConfig.replace("\r\n", "\n").split('\n')
        var inInterface = false
        return lines.filterNot { rawLine ->
            val trimmed = rawLine.substringBefore('#').trim()
            if (trimmed.startsWith('[') && trimmed.endsWith(']')) {
                inInterface = trimmed.equals("[Interface]", ignoreCase = true)
                false
            } else if (inInterface) {
                val eq = trimmed.indexOf('=')
                eq > 0 && trimmed.substring(0, eq).trim().equals(key, ignoreCase = true)
            } else {
                false
            }
        }.joinToString("\n")
    }

    private fun upsertInterfaceField(rawConfig: String, key: String, value: String): String {
        val lines = rawConfig.replace("\r\n", "\n").split('\n').toMutableList()
        var interfaceStart = -1
        var interfaceEnd = lines.size
        var existingIndex = -1
        for (i in lines.indices) {
            val trimmed = lines[i].substringBefore('#').trim()
            if (trimmed.startsWith('[') && trimmed.endsWith(']')) {
                if (interfaceStart == -1 && trimmed.equals("[Interface]", ignoreCase = true)) {
                    interfaceStart = i
                } else if (interfaceStart != -1) {
                    interfaceEnd = i
                    break
                }
            } else if (interfaceStart != -1) {
                val eq = trimmed.indexOf('=')
                if (eq > 0 && trimmed.substring(0, eq).trim().equals(key, ignoreCase = true)) {
                    existingIndex = i
                }
            }
        }
        if (interfaceStart == -1) return rawConfig
        val entry = "$key = $value"
        if (existingIndex != -1) {
            lines[existingIndex] = entry
        } else {
            val insertAt = if (interfaceEnd > interfaceStart + 1 && lines[interfaceEnd - 1].isBlank()) {
                interfaceEnd - 1
            } else {
                interfaceEnd
            }
            lines.add(insertAt, entry)
        }
        return lines.joinToString("\n")
    }

    fun isValidWireGuardConfig(rawConfig: String): Boolean {
        val hasInterface = rawConfig.lineSequence().any { it.trim().equals("[Interface]", ignoreCase = true) }
        val hasPeer = rawConfig.lineSequence().any { it.trim().equals("[Peer]", ignoreCase = true) }
        return hasInterface && hasPeer
    }

    fun parseGeoIpJson(body: String): PublicEndpoint? {
        val ip = extractJsonString(body, "ip") ?: return null
        val country = extractJsonString(body, "country").orEmpty()
        return PublicEndpoint(ip = ip, country = country)
    }

    private fun extractJsonString(body: String, key: String): String? {
        val regex = Regex(""""$key"\s*:\s*"([^"]+)"""")
        return regex.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L) return "$safe B"
        val kb = safe / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatDuration(elapsedMillis: Long): String {
        val totalSeconds = (elapsedMillis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    const val HANDSHAKE_STALE_MS: Long = 180_000L

    fun formatHandshakeAge(latestHandshakeMillis: Long, nowMillis: Long): String {
        if (latestHandshakeMillis <= 0L) return "waiting"
        val ageMs = (nowMillis - latestHandshakeMillis).coerceAtLeast(0L)
        val seconds = ageMs / 1000L
        val text = when {
            seconds < 60L -> "${seconds}s ago"
            seconds < 3600L -> "${seconds / 60L}m ago"
            else -> "${seconds / 3600L}h ago"
        }
        return if (ageMs >= HANDSHAKE_STALE_MS) "stale · $text" else text
    }

    fun isHandshakeStale(latestHandshakeMillis: Long, nowMillis: Long): Boolean {
        return latestHandshakeMillis > 0L && (nowMillis - latestHandshakeMillis) >= HANDSHAKE_STALE_MS
    }

    fun nextFallbackProfile(profiles: List<VpnProfile>, failedStorageId: String): VpnProfile? {
        if (profiles.size <= 1) return null
        val idx = profiles.indexOfFirst { it.storageId == failedStorageId }
        val nextIdx = if (idx < 0) 0 else (idx + 1) % profiles.size
        return profiles[nextIdx].takeIf { it.storageId != failedStorageId }
    }

    fun extractEndpoint(rawConfig: String): EndpointTarget? {
        var inPeer = false
        for (rawLine in rawConfig.lineSequence()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) continue
            if (line.startsWith('[') && line.endsWith(']')) {
                inPeer = line.equals("[Peer]", ignoreCase = true)
                continue
            }
            if (!inPeer) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim()
            if (!key.equals("Endpoint", ignoreCase = true)) continue
            val value = line.substring(eq + 1).trim()
            return parseEndpointValue(value)
        }
        return null
    }

    private fun parseEndpointValue(value: String): EndpointTarget? {
        if (value.startsWith('[')) {
            val close = value.indexOf(']')
            if (close <= 1 || close + 2 >= value.length || value[close + 1] != ':') return null
            val host = value.substring(1, close).trim()
            val port = value.substring(close + 2).trim().toIntOrNull() ?: return null
            return if (host.isNotEmpty() && port in 1..65535) EndpointTarget(host, port) else null
        }
        val colon = value.lastIndexOf(':')
        if (colon <= 0 || colon + 1 >= value.length) return null
        val host = value.substring(0, colon).trim()
        val port = value.substring(colon + 1).trim().toIntOrNull() ?: return null
        return if (host.isNotEmpty() && port in 1..65535) EndpointTarget(host, port) else null
    }

    fun hasFullTunnelRoutes(rawConfig: String): Boolean {
        var inPeer = false
        var hasV4 = false
        var hasV6 = false
        for (rawLine in rawConfig.lineSequence()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) continue
            if (line.startsWith('[') && line.endsWith(']')) {
                inPeer = line.equals("[Peer]", ignoreCase = true)
                continue
            }
            if (!inPeer) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            if (!line.substring(0, eq).trim().equals("AllowedIPs", ignoreCase = true)) continue
            val items = line.substring(eq + 1).split(',').map { it.trim() }
            if ("0.0.0.0/0" in items) hasV4 = true
            if ("::/0" in items) hasV6 = true
        }
        return hasV4 && hasV6
    }
}
