package com.example.data

import com.example.vpn.TransportMode
import com.example.vpn.VpnMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class LeapDiscoveryResult(
    val providerName: String,
    val domain: String,
    val gateways: List<ServerProfileEntity>,
)

/**
 * Fetches real Bitmask / LEAP Encryption Access Project metadata:
 * 1) https://<domain>/provider.json
 * 2) https://api.black.<domain>/3/config/eip-service.json (or api_uri from provider.json)
 */
class LeapProviderClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun discover(rawDomain: String): Result<LeapDiscoveryResult> = withContext(Dispatchers.IO) {
        val domain = rawDomain.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .lowercase()

        if (domain.isBlank() || !domain.contains(".")) {
            return@withContext Result.failure(Exception("Informe um domínio válido (ex.: riseup.net)"))
        }

        try {
            // Step 1: fetch provider.json
            val providerUrl = "https://$domain/provider.json"
            val providerJson = fetchJson(providerUrl)
            val providerName = providerJson
                ?.optJSONObject("name")
                ?.let { names -> names.optString("en").ifBlank { names.optString(names.keys().next()) } }
                ?.takeIf { it.isNotBlank() }
                ?: domain

            val apiUri = providerJson?.optString("api_uri")?.trimEnd('/')?.takeIf { it.isNotBlank() }
                ?: "https://api.black.$domain"

            // Step 2: fetch EIP service JSON (tries v3 then v1 fallback)
            val eipUrls = listOf(
                "$apiUri/3/config/eip-service.json",
                "https://$domain/3/config/eip-service.json",
                "$apiUri/1/config/eip-service.json",
            )
            var eipJson: JSONObject? = null
            for (url in eipUrls) {
                eipJson = fetchJson(url)
                if (eipJson != null && eipJson.has("gateways")) break
            }

            if (eipJson == null || !eipJson.has("gateways")) {
                return@withContext Result.failure(
                    Exception("Provedor '$domain' não respondeu ao endpoint EIP Bitmask/LEAP.")
                )
            }

            val locationsMap = mutableMapOf<String, Pair<String, String>>()
            val locationsObj = eipJson.optJSONObject("locations")
            if (locationsObj != null) {
                val keys = locationsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val loc = locationsObj.optJSONObject(key) ?: continue
                    val city = loc.optString("name", key)
                    val cc = loc.optString("country_code", "XX").uppercase()
                    locationsMap[key] = city to cc
                }
            }

            val gatewaysArr = eipJson.optJSONArray("gateways")
                ?: return@withContext Result.failure(Exception("Lista de gateways vazia em $domain."))

            val results = mutableListOf<ServerProfileEntity>()
            val limit = minOf(gatewaysArr.length(), 20)
            for (i in 0 until limit) {
                val gw = gatewaysArr.optJSONObject(i) ?: continue
                val host = gw.optString("host").ifBlank { continue }
                val ip = gw.optString("ip_address").ifBlank { host }
                val locKey = gw.optString("location", "")
                val (city, cc) = locationsMap[locKey] ?: (locKey.ifBlank { host } to "GL")

                // Inspect transport ports for UDP port 53 support
                var hasUdp53 = false
                var chosenPort = 53
                val transports = gw.optJSONObject("capabilities")?.optJSONArray("transport")
                if (transports != null) {
                    val fallbackPorts = mutableListOf<Int>()
                    for (t in 0 until transports.length()) {
                        val tr = transports.optJSONObject(t) ?: continue
                        val protocols = tr.optJSONArray("protocols") ?: continue
                        val ports = tr.optJSONArray("ports") ?: continue
                        val hasUdp = (0 until protocols.length()).any {
                            protocols.optString(it).equals("udp", ignoreCase = true)
                        }
                        if (hasUdp) {
                            for (p in 0 until ports.length()) {
                                val pVal = ports.optString(p).toIntOrNull() ?: continue
                                fallbackPorts.add(pVal)
                                if (pVal == 53) hasUdp53 = true
                            }
                        }
                    }
                    if (!hasUdp53 && fallbackPorts.isNotEmpty()) {
                        chosenPort = fallbackPorts.first()
                    }
                }

                results.add(
                    ServerProfileEntity(
                        name = "$providerName • $city",
                        providerDomain = domain,
                        countryCode = cc.take(2),
                        location = "$city ($host)",
                        host = ip,
                        port = chosenPort,
                        modeName = VpnMode.FULL_TUNNEL_UDP53.name,
                        transportName = TransportMode.UDP_53_DNS_FRAMED.name,
                        supportsUdp53 = hasUdp53,
                        isLeapDiscovered = true,
                        isBuiltIn = false,
                    )
                )
            }

            if (results.isEmpty()) {
                return@withContext Result.failure(Exception("Nenhum gateway utilizável encontrado em $domain."))
            }

            Result.success(
                LeapDiscoveryResult(
                    providerName = providerName,
                    domain = domain,
                    gateways = results,
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Erro ao consultar provedor $domain"))
        }
    }

    private fun fetchJson(url: String): JSONObject? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                JSONObject(body)
            }
        } catch (_: Exception) {
            null
        }
    }
}
