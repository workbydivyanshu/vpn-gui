package io.github.workbydivyanshu.vpngui.data

import io.github.workbydivyanshu.vpngui.domain.ProfileNaming
import io.github.workbydivyanshu.vpngui.domain.PublicEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class GeoIpClient : EndpointLookup {
    override suspend fun fetch(): PublicEndpoint? = withContext(Dispatchers.IO) {
        var conn: HttpsURLConnection? = null
        try {
            conn = (URL(ENDPOINT).openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4_000
                readTimeout = 4_000
                useCaches = false
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != HttpsURLConnection.HTTP_OK) return@withContext null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            ProfileNaming.parseGeoIpJson(body)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private companion object {
        const val ENDPOINT = "https://ipv4.geojs.io/v1/ip/geo.json"
    }
}
