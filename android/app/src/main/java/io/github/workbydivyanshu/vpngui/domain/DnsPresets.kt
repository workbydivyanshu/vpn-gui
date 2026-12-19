package io.github.workbydivyanshu.vpngui.domain

data class DnsPreset(
    val id: String,
    val name: String,
    val servers: String,
    val note: String,
)

object DnsPresets {
    const val DEFAULT_ID = "default"
    const val CUSTOM_ID = "custom"

    val ALL: List<DnsPreset> = listOf(
        DnsPreset(
            id = DEFAULT_ID,
            name = "Config default",
            servers = "",
            note = "Uses each profile's DNS (safest against leaks)",
        ),
        DnsPreset(
            id = "cloudflare",
            name = "Cloudflare",
            servers = "1.1.1.1, 1.0.0.1",
            note = "Fast, no-log public resolver",
        ),
        DnsPreset(
            id = "quad9",
            name = "Quad9",
            servers = "9.9.9.9, 149.112.112.112",
            note = "Malware blocking, Swiss nonprofit",
        ),
        DnsPreset(
            id = "adguard",
            name = "AdGuard DNS",
            servers = "94.140.14.14, 94.140.15.15",
            note = "Blocks ads and trackers",
        ),
        DnsPreset(
            id = "mullvad",
            name = "Mullvad DNS",
            servers = "194.242.2.2",
            note = "Privacy-focused, no-log resolver",
        ),
        DnsPreset(
            id = "google",
            name = "Google",
            servers = "8.8.8.8, 8.8.4.4",
            note = "Global fallback resolver",
        ),
    )

    fun presetForServers(servers: String?): DnsPreset? {
        val normalized = normalizeDnsList(servers.orEmpty())
        if (normalized.isEmpty()) return ALL.first()
        return ALL.firstOrNull { normalizeDnsList(it.servers) == normalized }
    }

    fun shortDisplayName(servers: String?): String {
        val full = displayName(servers)
        return when (full) {
            "Config default" -> "Default"
            "AdGuard DNS" -> "AdGuard"
            "Mullvad DNS" -> "Mullvad"
            else -> full
        }
    }

    fun displayName(servers: String?): String {
        val trimmed = servers?.trim().orEmpty()
        if (trimmed.isEmpty()) return "Config default"
        return presetForServers(trimmed)?.name ?: "Custom"
    }

    fun normalizeDnsList(input: String): String {
        return input
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ")
    }

    fun isValidDnsList(input: String): Boolean {
        val items = input.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (items.isEmpty()) return false
        return items.all { isValidIpLiteral(it) }
    }

    private fun isValidIpLiteral(value: String): Boolean {
        return isValidIpv4(value) || isValidIpv6(value)
    }

    private fun isValidIpv4(value: String): Boolean {
        val parts = value.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return@all false
            if (part.length > 1 && part.startsWith('0')) return@all false
            val num = part.toIntOrNull() ?: return@all false
            num in 0..255
        }
    }

    private fun isValidIpv6(value: String): Boolean {
        if (!value.contains(':') || value.contains(":::")) return false
        val halves = value.split("::")
        if (halves.size > 2) return false
        val left = if (halves[0].isEmpty()) emptyList() else halves[0].split(':')
        val right = if (halves.size == 2 && halves[1].isNotEmpty()) halves[1].split(':') else emptyList()
        val groups = left + right
        val hexValid = groups.all { g -> g.length in 1..4 && g.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } }
        if (!hexValid) return false
        return if (halves.size == 2) groups.size < 8 else groups.size == 8
    }
}
