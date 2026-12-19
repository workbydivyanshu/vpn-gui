package io.github.workbydivyanshu.vpngui.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileNamingTest {
    @Test
    fun stripsConfExtensionAndPaths() {
        assertEquals("de-free-7", ProfileNaming.stripConfExtension("primary:/Download/de-free-7.conf"))
        assertEquals("sample", ProfileNaming.stripConfExtension("sample.CONF"))
        assertEquals("tunnel", ProfileNaming.stripConfExtension("  .conf  "))
    }

    @Test
    fun genericCountryAndLabelMapping() {
        assertEquals("Germany", ProfileNaming.countryFor("de7"))
        assertEquals("Germany 7", ProfileNaming.labelFor("de7"))
        assertEquals("Switzerland", ProfileNaming.countryFor("wgch9"))
        assertEquals("Netherlands", ProfileNaming.countryFor("vpn-nl-free-4"))
        assertEquals("Netherlands 4", ProfileNaming.labelFor("vpn-nl-free-4"))
        assertEquals("", ProfileNaming.countryFor("office-gw"))
        assertEquals("TUN 9", ProfileNaming.labelFor("tun9"))
    }

    @Test
    fun sanitizeTunnelNameRespectsWireGuardRulesAndUniqueness() {
        val nameRegex = Regex("^[a-zA-Z0-9_=+.-]{1,15}$")
        val longName = ProfileNaming.sanitizeTunnelName("very-long-provider-name-123", emptySet())
        assertTrue(longName.length <= 15)
        assertTrue(longName.endsWith("-123"))
        assertTrue(nameRegex.matches(longName))

        val dup = ProfileNaming.sanitizeTunnelName("de7", setOf("de7"))
        assertEquals("de7-1", dup)
        assertTrue(nameRegex.matches(dup))

        val spaced = ProfileNaming.sanitizeTunnelName("my home tunnel!", emptySet())
        assertTrue(nameRegex.matches(spaced))
    }

    @Test
    fun parsesConfigSummaryWithoutLeakingPrivateKey() {
        val sample = """
            [Interface]
            PrivateKey = FAKE_TEST_KEY_NOT_REAL=
            Address = 192.0.2.2/32, 2001:db8::2/128
            DNS = 192.0.2.1, 198.51.100.1
            MTU = 1280

            [Peer]
            PublicKey = FAKE_PEER_KEY=
            Endpoint = 198.51.100.10:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()
        val summary = ProfileNaming.parseConfigSummary(sample)
        assertEquals("192.0.2.2/32", summary.address)
        assertEquals("192.0.2.1", summary.dns)
        assertEquals(1280, summary.mtu)
        assertFalse(summary.toString().contains("FAKE_TEST_KEY"))
        assertTrue(ProfileNaming.isValidWireGuardConfig(sample))
        assertFalse(ProfileNaming.isValidWireGuardConfig("just random text"))
    }

    @Test
    fun applyMtuOverrideReplacesOrInserts() {
        val base = "[Interface]\nAddress = 192.0.2.2/32\n\n[Peer]\nEndpoint = 198.51.100.10:51820"
        val inserted = ProfileNaming.applyMtuOverride(base, 1240)
        assertEquals(1240, ProfileNaming.parseConfigSummary(inserted).mtu)
        assertTrue(inserted.contains("[Peer]"))

        val replaced = ProfileNaming.applyMtuOverride(inserted, 1320)
        assertEquals(1320, ProfileNaming.parseConfigSummary(replaced).mtu)
        assertEquals(1, Regex("(?i)^MTU\\s*=", RegexOption.MULTILINE).findAll(replaced).count())

        assertEquals(base, ProfileNaming.applyMtuOverride(base, null))
    }

    @Test
    fun applyDnsOverrideAndValidation() {
        val base = "[Interface]\nPrivateKey = FAKE=\nAddress = 192.0.2.2/32\nDNS = 192.0.2.1\n\n[Peer]\nEndpoint = 198.51.100.10:51820"
        val replaced = ProfileNaming.applyDnsOverride(base, "1.1.1.1, 1.0.0.1")
        assertEquals("1.1.1.1", ProfileNaming.parseConfigSummary(replaced).dns)
        assertTrue(replaced.contains("DNS = 1.1.1.1, 1.0.0.1"))
        assertEquals(1, Regex("(?i)^DNS\\s*=", RegexOption.MULTILINE).findAll(replaced).count())
        assertTrue(replaced.contains("PrivateKey = FAKE="))

        val noDns = "[Interface]\nAddress = 192.0.2.2/32\n\n[Peer]\nEndpoint = 198.51.100.10:51820"
        val inserted = ProfileNaming.applyDnsOverride(noDns, "9.9.9.9")
        assertEquals("9.9.9.9", ProfileNaming.parseConfigSummary(inserted).dns)
        assertEquals(base, ProfileNaming.applyDnsOverride(base, null))

        assertTrue(DnsPresets.isValidDnsList("1.1.1.1, 1.0.0.1"))
        assertTrue(DnsPresets.isValidDnsList("2606:4700:4700::1111"))
        assertFalse(DnsPresets.isValidDnsList("999.1.1.1"))
        assertFalse(DnsPresets.isValidDnsList("not-an-ip"))
        assertFalse(DnsPresets.isValidDnsList(""))
        assertEquals("Cloudflare", DnsPresets.displayName("1.1.1.1,1.0.0.1"))
        assertEquals("Quad9", DnsPresets.displayName("9.9.9.9, 149.112.112.112"))
        assertEquals("Custom", DnsPresets.displayName("192.0.2.53"))
        assertEquals("Config default", DnsPresets.displayName(null))
        assertEquals("AdGuard", DnsPresets.shortDisplayName("94.140.14.14, 94.140.15.15"))
        assertEquals("Default", DnsPresets.shortDisplayName(null))
    }

    @Test
    fun parsesGeoIpJsonAndFormatsBytes() {
        val body = """{"ip":"198.51.100.23","country":"Netherlands","city":"Amsterdam"}"""
        assertEquals(PublicEndpoint("198.51.100.23", "Netherlands"), ProfileNaming.parseGeoIpJson(body))
        assertNull(ProfileNaming.parseGeoIpJson("""{"error":true}"""))
        assertEquals("512 B", ProfileNaming.formatBytes(512))
        assertEquals("2.0 KB", ProfileNaming.formatBytes(2048))
        assertEquals("1.5 MB", ProfileNaming.formatBytes(1536 * 1024L))
        assertEquals("00:00", ProfileNaming.formatDuration(0L))
        assertEquals("04:09", ProfileNaming.formatDuration(249_000L))
        assertEquals("01:02:03", ProfileNaming.formatDuration(3_723_000L))
    }

    @Test
    fun countryCodesAndExcludedAppsOverride() {
        assertEquals("CH", ProfileNaming.countryCodeFor("Switzerland"))
        assertEquals("RO", ProfileNaming.countryCodeFor("vpn-ro-7"))
        assertEquals("DE", ProfileNaming.countryCodeFor("de7"))
        assertEquals("WG", ProfileNaming.countryCodeFor("office-gw"))

        val base = "[Interface]\nPrivateKey = FAKE=\nAddress = 192.0.2.2/32\n\n[Peer]\nEndpoint = 198.51.100.10:51820"
        val withExcl = ProfileNaming.applyExcludedApps(base, setOf("com.example.two", "com.example.one"))
        assertTrue(withExcl.contains("ExcludedApplications = com.example.one, com.example.two"))
        assertTrue(withExcl.contains("PrivateKey = FAKE="))
        assertTrue(withExcl.contains("[Peer]"))

        val replaced = ProfileNaming.applyExcludedApps(withExcl, setOf("com.example.three"))
        assertTrue(replaced.contains("ExcludedApplications = com.example.three"))
        assertFalse(replaced.contains("com.example.one"))

        val cleared = ProfileNaming.applyExcludedApps(replaced, emptySet())
        assertFalse(cleared.contains("ExcludedApplications"))
    }

    @Test
    fun applyBlockIpv6StripsV6AndEnsuresBlackholeRoute() {
        val dual = """
            [Interface]
            PrivateKey = FAKE=
            Address = 192.0.2.2/32, 2001:db8::2/128
            DNS = 192.0.2.1, 2001:db8::53

            [Peer]
            PublicKey = FAKEPEER=
            AllowedIPs = 0.0.0.0/0
            Endpoint = 198.51.100.10:51820
        """.trimIndent()
        val blocked = ProfileNaming.applyBlockIpv6(dual, true)
        assertTrue(blocked.contains("Address = 192.0.2.2/32"))
        assertFalse(blocked.contains("2001:db8::2"))
        assertTrue(blocked.contains("DNS = 192.0.2.1"))
        assertFalse(blocked.contains("2001:db8::53"))
        assertTrue(blocked.contains("AllowedIPs = 0.0.0.0/0, ::/0"))
        assertTrue(blocked.contains("PrivateKey = FAKE="))

        val idempotent = ProfileNaming.applyBlockIpv6(blocked, true)
        assertEquals(1, Regex("::/0").findAll(idempotent).count())

        assertEquals(dual, ProfileNaming.applyBlockIpv6(dual, false))
    }

    @Test
    fun endpointFallbackRoutesAndHandshakeHelpers() {
        val sample = "[Interface]\nAddress = 192.0.2.2/32\n[Peer]\nAllowedIPs = 0.0.0.0/0, ::/0\nEndpoint = 198.51.100.10:51820"
        assertEquals(EndpointTarget("198.51.100.10", 51820), ProfileNaming.extractEndpoint(sample))
        val v6Ep = "[Peer]\nEndpoint = [2001:db8::1]:51820\nAllowedIPs = 0.0.0.0/0"
        assertEquals(EndpointTarget("2001:db8::1", 51820), ProfileNaming.extractEndpoint(v6Ep))
        assertTrue(ProfileNaming.hasFullTunnelRoutes(sample))
        assertFalse(ProfileNaming.hasFullTunnelRoutes(v6Ep))

        assertEquals("waiting", ProfileNaming.formatHandshakeAge(0L, 10_000L))
        assertEquals("12s ago", ProfileNaming.formatHandshakeAge(10_000L, 22_000L))
        assertEquals("stale · 4m ago", ProfileNaming.formatHandshakeAge(0L + 1L, 240_001L))
        assertTrue(ProfileNaming.isHandshakeStale(1_000L, 200_000L))
        assertFalse(ProfileNaming.isHandshakeStale(100_000L, 150_000L))

        val p1 = VpnProfile("s1", "ch1", "CH 1", "Switzerland", "ch1", "", "", null, null)
        val p2 = VpnProfile("s2", "ro2", "RO 2", "Romania", "ro2", "", "", null, null)
        assertEquals("s2", ProfileNaming.nextFallbackProfile(listOf(p1, p2), "s1")?.storageId)
        assertEquals("s1", ProfileNaming.nextFallbackProfile(listOf(p1, p2), "s2")?.storageId)
        assertNull(ProfileNaming.nextFallbackProfile(listOf(p1), "s1"))
    }

    @Test
    fun countryGroupingAndFastestSelection() {
        val ch1 = VpnProfile("s1", "ch1", "Switzerland 1", "Switzerland", "ch1", "", "", null, null)
        val ch2 = VpnProfile("s2", "ch2", "Switzerland 2", "Switzerland", "ch2", "", "", null, null)
        val ro1 = VpnProfile("s3", "ro1", "Romania 1", "Romania", "ro1", "", "", null, null)
        val groups = CountryGrouping.groupByCountry(listOf(ch1, ro1, ch2))
        assertEquals(listOf("RO", "CH"), groups.map { it.code })
        val chGroup = groups.first { it.code == "CH" }
        assertEquals(2, chGroup.profiles.size)
        val lats = mapOf("s1" to 120, "s2" to 42)
        assertEquals(42, CountryGrouping.bestLatencyMs(chGroup, lats))
        assertEquals("s2", CountryGrouping.fastestProfile(chGroup, lats).storageId)
        assertEquals("s1", CountryGrouping.fastestProfile(chGroup, mapOf("s1" to null, "s2" to null)).storageId)
    }
}
