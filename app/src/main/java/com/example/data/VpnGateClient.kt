package com.example.data

import android.util.Base64
import com.example.vpn.CountryUtils
import com.example.vpn.TransportMode
import com.example.vpn.VpnMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Fetches live public OpenVPN volunteer country servers from VPN Gate (University of Tsukuba):
 * https://www.vpngate.net/api/iphone/
 * Returns real servers across Japan, USA, Korea, Germany, UK, Netherlands, Canada, etc.
 * with real speed, ping, active sessions, and ready-to-connect Base64 .ovpn configs!
 */
class VpnGateClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchCountryServers(maxServers: Int = 40): Result<List<ServerProfileEntity>> =
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url("https://www.vpngate.net/api/iphone/")
                    .header("User-Agent", "Mask53-Android/1.0")
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(Exception("VPN Gate HTTP ${resp.code}"))
                    }
                    val csv = resp.body?.string()
                        ?: return@withContext Result.failure(Exception("Resposta vazia do VPN Gate"))

                    val parsed = parseCsv(csv, maxServers)
                    if (parsed.isEmpty()) {
                        return@withContext Result.failure(Exception("Nenhum servidor OpenVPN ativo encontrado"))
                    }
                    Result.success(parsed)
                }
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: "Erro ao buscar servidores por país"))
            }
        }

    private fun parseCsv(csv: String, maxServers: Int): List<ServerProfileEntity> {
        val lines = csv.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("*") && !it.startsWith("#HostName") }
            .toList()

        val servers = mutableListOf<ServerProfileEntity>()
        val perCountryCount = mutableMapOf<String, Int>()

        for (line in lines) {
            val cols = line.split(",")
            if (cols.size < 15) continue

            val hostName = cols[0].trim()
            val ip = cols[1].trim()
            val score = cols[2].trim().toLongOrNull() ?: 0L
            val pingMs = cols[3].trim().toLongOrNull()?.takeIf { it > 0 }
            val speedBps = cols[4].trim().toLongOrNull() ?: 0L
            val countryLong = cols[5].trim()
            val countryShort = cols[6].trim().uppercase().take(2)
            val numSessions = cols[7].trim().toIntOrNull() ?: 0
            val b64Config = cols[14].trim()

            if (ip.isBlank() || b64Config.isBlank() || countryShort.length != 2) continue

            // Keep diversity of countries (max 5 servers per country so user gets broad country coverage)
            val countForCountry = perCountryCount.getOrDefault(countryShort, 0)
            if (countForCountry >= 5 && servers.size > 15) continue

            val rawOvpn = try {
                String(Base64.decode(b64Config, Base64.DEFAULT), Charsets.UTF_8)
            } catch (_: Exception) {
                continue
            }
            if (!rawOvpn.contains("remote ") || !rawOvpn.contains("<ca>")) continue

            val (proto, port) = extractRemoteProtoPort(rawOvpn)
            val enhancedOvpn = enhanceForOpenVpn3(rawOvpn)
            val speedMbps = (speedBps / 1_000_000.0)
            val countryPt = CountryUtils.countryNamePt(countryShort, countryLong)
            val speedLabel = if (speedMbps >= 1.0) String.format("%.0f Mbps", speedMbps) else "<1 Mbps"

            servers.add(
                ServerProfileEntity(
                    name = "$countryPt #${countForCountry + 1}",
                    providerDomain = "vpngate.net",
                    countryCode = countryShort,
                    location = "$speedLabel • $numSessions ativos • $proto:$port",
                    host = ip,
                    port = port,
                    modeName = VpnMode.OPENVPN_FULL.name,
                    transportName = if (proto.equals("udp", ignoreCase = true)) {
                        TransportMode.UDP_53_RAW.name
                    } else {
                        TransportMode.TCP_443.name
                    },
                    protocol = proto.lowercase(),
                    ovpnConfig = enhancedOvpn,
                    source = "VPNGATE",
                    speedMbps = speedMbps,
                    score = score,
                    supportsUdp53 = port == 53 && proto.equals("udp", ignoreCase = true),
                    isLeapDiscovered = false,
                    isBuiltIn = false,
                    lastLatencyMs = pingMs,
                )
            )
            perCountryCount[countryShort] = countForCountry + 1
            if (servers.size >= maxServers) break
        }

        return servers.sortedByDescending { it.speedMbps }
    }

    private fun extractRemoteProtoPort(ovpn: String): Pair<String, Int> {
        var proto = "tcp"
        var port = 443
        for (rawLine in ovpn.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("proto ")) {
                proto = line.removePrefix("proto ").trim().take(3)
            } else if (line.startsWith("remote ")) {
                val parts = line.split(Regex("\\s+"))
                if (parts.size >= 3) {
                    port = parts[2].toIntOrNull() ?: port
                }
            }
        }
        return proto to port
    }

    /**
     * VPNGate configs often specify legacy AES-128-CBC; OpenVPN 3 C++ needs explicit data-ciphers fallback.
     */
    private fun enhanceForOpenVpn3(raw: String): String {
        val cleaned = raw.lineSequence()
            .filterNot { it.trim().startsWith("block-outside-dns") }
            .filterNot { it.trim().startsWith("setenv opt ") }
            .joinToString("\n")
        val additions = buildString {
            if (!cleaned.contains("data-ciphers")) {
                appendLine("data-ciphers AES-256-GCM:AES-128-GCM:AES-128-CBC:AES-256-CBC:CHACHA20-POLY1305")
                appendLine("data-ciphers-fallback AES-128-CBC")
            }
            if (!cleaned.contains("connect-retry-max")) {
                appendLine("connect-retry-max 3")
            }
            if (!cleaned.contains("auth-nocache")) {
                appendLine("auth-nocache")
            }
        }
        return "$additions\n$cleaned"
    }
}
