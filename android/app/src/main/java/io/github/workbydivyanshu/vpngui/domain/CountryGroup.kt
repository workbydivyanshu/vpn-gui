package io.github.workbydivyanshu.vpngui.domain

data class CountryGroup(
    val code: String,
    val name: String,
    val profiles: List<VpnProfile>,
)

object CountryGrouping {
    fun groupByCountry(profiles: List<VpnProfile>): List<CountryGroup> {
        return profiles
            .groupBy { it.countryCode }
            .map { (code, items) ->
                val displayName = items.firstNotNullOfOrNull { it.country.takeIf(String::isNotBlank) }
                    ?: if (code == "WG") "Other" else code
                CountryGroup(code = code, name = displayName, profiles = items)
            }
            .sortedBy { it.name.lowercase() }
    }

    fun bestLatencyMs(group: CountryGroup, latenciesMs: Map<String, Int?>): Int? {
        return group.profiles
            .mapNotNull { latenciesMs[it.storageId] }
            .filter { it > 0 }
            .minOrNull()
    }

    fun fastestProfile(group: CountryGroup, latenciesMs: Map<String, Int?>): VpnProfile {
        return group.profiles
            .filter { (latenciesMs[it.storageId] ?: Int.MAX_VALUE) > 0 }
            .minByOrNull { latenciesMs[it.storageId] ?: Int.MAX_VALUE }
            ?: group.profiles.first()
    }
}
