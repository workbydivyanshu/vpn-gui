package io.github.workbydivyanshu.vpngui.ui.theme

import androidx.compose.ui.graphics.Color

data class CountryPalette(
    val code: String,
    val background: Color,
    val glowTop: Color,
    val glowSecondary: Color,
    val cardActive: Color,
    val accent: Color,
    val accentDeep: Color,
)

object CountryPalettes {
    val Idle = CountryPalette(
        code = "WG",
        background = Color(0xFF0E1110),
        glowTop = Color(0xFF1A221F),
        glowSecondary = Color(0xFF121615),
        cardActive = Color(0xFF16221B),
        accent = Color(0xFF3DDC97),
        accentDeep = Color(0xFF1D3A2C),
    )

    private val BY_CODE: Map<String, CountryPalette> = mapOf(
        "CH" to CountryPalette(
            code = "CH",
            background = Color(0xFF0F0C0D),
            glowTop = Color(0xFF561B22),
            glowSecondary = Color(0xFF2B1216),
            cardActive = Color(0xFF231518),
            accent = Color(0xFFF0646D),
            accentDeep = Color(0xFF3D1C20),
        ),
        "RO" to CountryPalette(
            code = "RO",
            background = Color(0xFF0C1017),
            glowTop = Color(0xFF1B3A6E),
            glowSecondary = Color(0xFF3A3016),
            cardActive = Color(0xFF141E2E),
            accent = Color(0xFF5FA2FF),
            accentDeep = Color(0xFF1A2E4D),
        ),
        "DE" to CountryPalette(
            code = "DE",
            background = Color(0xFF100F0C),
            glowTop = Color(0xFF4C3914),
            glowSecondary = Color(0xFF2E1E14),
            cardActive = Color(0xFF211C13),
            accent = Color(0xFFE5B14A),
            accentDeep = Color(0xFF3A2D15),
        ),
        "NL" to CountryPalette(
            code = "NL",
            background = Color(0xFF100D0C),
            glowTop = Color(0xFF542818),
            glowSecondary = Color(0xFF162442),
            cardActive = Color(0xFF221613),
            accent = Color(0xFFEB7B4E),
            accentDeep = Color(0xFF3E2016),
        ),
        "FR" to CountryPalette(
            code = "FR",
            background = Color(0xFF0C0F16),
            glowTop = Color(0xFF1B305B),
            glowSecondary = Color(0xFF381A22),
            cardActive = Color(0xFF141C2B),
            accent = Color(0xFF6B98F8),
            accentDeep = Color(0xFF1B2B4B),
        ),
        "SE" to CountryPalette(
            code = "SE",
            background = Color(0xFF0B1115),
            glowTop = Color(0xFF153E59),
            glowSecondary = Color(0xFF3D3418),
            cardActive = Color(0xFF12202A),
            accent = Color(0xFF58B4EB),
            accentDeep = Color(0xFF173245),
        ),
        "IS" to CountryPalette(
            code = "IS",
            background = Color(0xFF0B1016),
            glowTop = Color(0xFF183A5E),
            glowSecondary = Color(0xFF162F3A),
            cardActive = Color(0xFF13202D),
            accent = Color(0xFF63B3F2),
            accentDeep = Color(0xFF17314A),
        ),
        "GB" to CountryPalette(
            code = "GB",
            background = Color(0xFF0D0E15),
            glowTop = Color(0xFF252D5C),
            glowSecondary = Color(0xFF3B1A22),
            cardActive = Color(0xFF161A2A),
            accent = Color(0xFF7B93F5),
            accentDeep = Color(0xFF1F2746),
        ),
        "US" to CountryPalette(
            code = "US",
            background = Color(0xFF0C0F15),
            glowTop = Color(0xFF1C2E52),
            glowSecondary = Color(0xFF3B1A1F),
            cardActive = Color(0xFF141C2A),
            accent = Color(0xFF6B9BF2),
            accentDeep = Color(0xFF1B2A47),
        ),
        "JP" to CountryPalette(
            code = "JP",
            background = Color(0xFF0F0D0E),
            glowTop = Color(0xFF4F1E28),
            glowSecondary = Color(0xFF26161A),
            cardActive = Color(0xFF221519),
            accent = Color(0xFFEA7282),
            accentDeep = Color(0xFF3D1D24),
        ),
        "SG" to CountryPalette(
            code = "SG",
            background = Color(0xFF0C1210),
            glowTop = Color(0xFF174535),
            glowSecondary = Color(0xFF2D171B),
            cardActive = Color(0xFF14241E),
            accent = Color(0xFF3DDC97),
            accentDeep = Color(0xFF1B3B2E),
        ),
    )

    fun forCountryCode(code: String?): CountryPalette {
        if (code.isNullOrBlank()) return Idle
        return BY_CODE[code.uppercase()] ?: Idle
    }
}
