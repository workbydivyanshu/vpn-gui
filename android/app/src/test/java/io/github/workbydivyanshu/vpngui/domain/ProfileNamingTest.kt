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
        assertEquals("Netherlands", ProfileNaming.countryFor("vpn-nl-free-4"))
        assertEquals("", ProfileNaming.countryFor("office-gw"))
        assertEquals("TUN 9", ProfileNaming.labelFor("tun9"))
    }

    @Test
    fun sanitizeTunnelNameRespectsWireGuardRulesAndUniqueness() {
        val nameRegex = Regex("^[a-zA-Z0-9_=+.-]{1,15}$")
        val longName = ProfileNaming.sanitizeTunnelName("very-long-provider-name-123", emptySet())
        assertTrue(longName.length <= 15)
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
    fun parsesGeoIpJsonAndFormatsBytes() {
        val body = """{"ip":"198.51.100.23","country":"Netherlands","city":"Amsterdam"}"""
        assertEquals(PublicEndpoint("198.51.100.23", "Netherlands"), ProfileNaming.parseGeoIpJson(body))
        assertNull(ProfileNaming.parseGeoIpJson("""{"error":true}"""))
        assertEquals("512 B", ProfileNaming.formatBytes(512))
        assertEquals("2.0 KB", ProfileNaming.formatBytes(2048))
        assertEquals("1.5 MB", ProfileNaming.formatBytes(1536 * 1024L))
    }
}
