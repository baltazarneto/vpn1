package com.example.data

import com.example.vpn.CountryUtils
import com.example.vpn.TransportMode
import com.example.vpn.VpnMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

data class LeapDiscoveryResult(
    val providerName: String,
    val domain: String,
    val gateways: List<ServerProfileEntity>,
    val hasClientCertificate: Boolean,
)

/**
 * Full Bitmask / LEAP Encryption Access Project bootstrap client:
 * 1) Fetches https://<domain>/provider.json
 * 2) Downloads the provider CA certificate (ca_cert_uri) and builds a CA-pinned SSL OkHttp client
 * 3) Downloads a real anonymous client certificate + RSA private key (/3/cert)
 * 4) Fetches /3/config/eip-service.json and builds COMPLETE real OpenVPN 3 (.ovpn) configs
 *    preferring UDP port 53 (exact Bitmask censorship-circumvention transport)!
 */
class LeapProviderClient {
    private val publicHttp = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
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
            // 1) provider.json
            val providerJson = fetchJson(publicHttp, "https://$domain/provider.json")
            val providerName = providerJson
                ?.optJSONObject("name")
                ?.let { names ->
                    if (names.has("en")) names.optString("en")
                    else if (names.keys().hasNext()) names.optString(names.keys().next())
                    else domain
                }
                ?.takeIf { it.isNotBlank() }
                ?: domain.substringBefore(".").replaceFirstChar { it.uppercase() }

            val apiUri = providerJson?.optString("api_uri")?.trimEnd('/')?.takeIf { it.isNotBlank() }
                ?: "https://api.black.$domain"
            val caCertUri = providerJson?.optString("ca_cert_uri")?.takeIf { it.isNotBlank() }
                ?: "https://black.$domain/ca.crt"

            // 2) Download real CA cert and build pinned OkHttpClient (like official Bitmask)
            val caPem = fetchText(publicHttp, caCertUri)?.trim().orEmpty()
            val apiHttp = if (caPem.contains("BEGIN CERTIFICATE")) {
                buildCaTrustedClient(caPem) ?: publicHttp
            } else {
                publicHttp
            }

            // 3) Fetch real anonymous client cert + key bundle from /3/cert
            val clientPem = fetchText(apiHttp, "$apiUri/3/cert")
                ?: fetchText(apiHttp, "$apiUri/1/cert")
                ?: ""
            val clientCert = extractPemBlock(clientPem, "CERTIFICATE")
            val clientKey = extractPemBlock(clientPem, "RSA PRIVATE KEY")
                ?: extractPemBlock(clientPem, "PRIVATE KEY")
                ?: extractPemBlock(clientPem, "EC PRIVATE KEY")
            val hasFullCerts = caPem.contains("BEGIN CERTIFICATE") && !clientCert.isNullOrBlank() && !clientKey.isNullOrBlank()

            // 4) Fetch EIP v3 service configuration JSON
            val eipUrls = listOf(
                "$apiUri/3/config/eip-service.json",
                "https://$domain/3/config/eip-service.json",
                "$apiUri/1/config/eip-service.json",
            )
            var eipJson: JSONObject? = null
            for (url in eipUrls) {
                eipJson = fetchJson(apiHttp, url) ?: fetchJson(publicHttp, url)
                if (eipJson != null && eipJson.has("gateways")) break
            }

            if (eipJson == null || !eipJson.has("gateways")) {
                return@withContext Result.failure(
                    Exception("Provedor '$domain' não respondeu ao endpoint EIP Bitmask.")
                )
            }

            // Read provider openvpn_configuration defaults
            val ovpnCfgObj = eipJson.optJSONObject("openvpn_configuration")
            val cipher = ovpnCfgObj?.optString("cipher")?.takeIf { it.isNotBlank() } ?: "AES-256-GCM"
            val auth = ovpnCfgObj?.optString("auth")?.takeIf { it.isNotBlank() } ?: "SHA512"

            val locationsMap = mutableMapOf<String, Pair<String, String>>()
            val locationsObj = eipJson.optJSONObject("locations")
            if (locationsObj != null) {
                val keys = locationsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val loc = locationsObj.optJSONObject(key) ?: continue
                    val city = loc.optString("name", key)
                    val cc = loc.optString("country_code", "GL").uppercase()
                    locationsMap[key] = city to cc
                }
            }

            val gatewaysArr = eipJson.optJSONArray("gateways")
                ?: return@withContext Result.failure(Exception("Lista de gateways vazia em $domain."))

            val results = mutableListOf<ServerProfileEntity>()
            val limit = minOf(gatewaysArr.length(), 24)
            for (i in 0 until limit) {
                val gw = gatewaysArr.optJSONObject(i) ?: continue
                val host = gw.optString("host").ifBlank { continue }
                val ip = gw.optString("ip_address").ifBlank { host }
                val locKey = gw.optString("location", "")
                val (city, cc) = locationsMap[locKey] ?: (locKey.ifBlank { host } to "GL")
                val countryPt = CountryUtils.countryNamePt(cc, city)

                // Find OpenVPN transport ports — prioritize UDP port 53 (Bitmask anti-censorship)!
                var hasUdp53 = false
                var chosenProto = "udp"
                var chosenPort = 53
                val allUdpPorts = mutableListOf<Int>()
                val allTcpPorts = mutableListOf<Int>()

                val transports = gw.optJSONObject("capabilities")?.optJSONArray("transport")
                if (transports != null) {
                    for (t in 0 until transports.length()) {
                        val tr = transports.optJSONObject(t) ?: continue
                        val trType = tr.optString("type", "")
                        if (!trType.equals("openvpn", ignoreCase = true) && trType.isNotBlank()) continue
                        val protocols = tr.optJSONArray("protocols") ?: continue
                        val ports = tr.optJSONArray("ports") ?: continue
                        val isUdp = (0 until protocols.length()).any {
                            protocols.optString(it).equals("udp", ignoreCase = true)
                        }
                        val isTcp = (0 until protocols.length()).any {
                            protocols.optString(it).equals("tcp", ignoreCase = true)
                        }
                        for (p in 0 until ports.length()) {
                            val pVal = ports.optString(p).toIntOrNull() ?: continue
                            if (isUdp) {
                                allUdpPorts.add(pVal)
                                if (pVal == 53) hasUdp53 = true
                            }
                            if (isTcp) {
                                allTcpPorts.add(pVal)
                            }
                        }
                    }
                }

                when {
                    hasUdp53 -> {
                        chosenProto = "udp"
                        chosenPort = 53
                    }
                    allUdpPorts.isNotEmpty() -> {
                        chosenProto = "udp"
                        chosenPort = allUdpPorts.first()
                    }
                    allTcpPorts.isNotEmpty() -> {
                        chosenProto = "tcp"
                        chosenPort = allTcpPorts.first()
                    }
                }

                val ovpnText = if (hasFullCerts) {
                    buildLeapOvpnConfig(
                        ip = ip,
                        host = host,
                        proto = chosenProto,
                        port = chosenPort,
                        fallbackPorts = (allUdpPorts.filter { it != chosenPort }.take(2) + allTcpPorts.take(1)),
                        cipher = cipher,
                        auth = auth,
                        caPem = caPem,
                        certPem = clientCert!!,
                        keyPem = clientKey!!,
                    )
                } else {
                    ""
                }

                results.add(
                    ServerProfileEntity(
                        name = "$providerName • $city",
                        providerDomain = domain,
                        countryCode = cc.take(2),
                        location = "$countryPt ($host)",
                        host = ip,
                        port = chosenPort,
                        modeName = if (hasFullCerts) VpnMode.OPENVPN_FULL.name else VpnMode.DNS_SHIELD.name,
                        transportName = if (chosenProto == "udp") TransportMode.UDP_53_RAW.name else TransportMode.TCP_443.name,
                        protocol = chosenProto,
                        ovpnConfig = ovpnText,
                        source = "LEAP",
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
                    hasClientCertificate = hasFullCerts,
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Erro ao consultar provedor $domain"))
        }
    }

    private fun buildLeapOvpnConfig(
        ip: String,
        host: String,
        proto: String,
        port: Int,
        fallbackPorts: List<Int>,
        cipher: String,
        auth: String,
        caPem: String,
        certPem: String,
        keyPem: String,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("client")
        sb.appendLine("dev tun")
        sb.appendLine("proto $proto")
        sb.appendLine("remote $ip $port")
        for (fb in fallbackPorts) {
            val fbProto = if (fb == 443) "tcp" else "udp"
            sb.appendLine("remote $ip $fb $fbProto")
        }
        sb.appendLine("resolv-retry 10")
        sb.appendLine("connect-retry 2 8")
        sb.appendLine("connect-retry-max 3")
        sb.appendLine("nobind")
        sb.appendLine("persist-key")
        sb.appendLine("persist-tun")
        sb.appendLine("remote-cert-tls server")
        sb.appendLine("verify-x509-name $host name")
        sb.appendLine("cipher $cipher")
        sb.appendLine("data-ciphers AES-256-GCM:AES-128-GCM:AES-256-CBC:AES-128-CBC")
        sb.appendLine("auth $auth")
        sb.appendLine("tls-client")
        sb.appendLine("tls-version-min 1.2")
        sb.appendLine("verb 3")
        sb.appendLine("<ca>")
        sb.appendLine(caPem.trim())
        sb.appendLine("</ca>")
        sb.appendLine("<cert>")
        sb.appendLine(certPem.trim())
        sb.appendLine("</cert>")
        sb.appendLine("<key>")
        sb.appendLine(keyPem.trim())
        sb.appendLine("</key>")
        return sb.toString()
    }

    private fun extractPemBlock(pem: String, label: String): String? {
        val begin = "-----BEGIN $label-----"
        val end = "-----END $label-----"
        val startIdx = pem.indexOf(begin)
        if (startIdx < 0) return null
        val endIdx = pem.indexOf(end, startIdx)
        if (endIdx < 0) return null
        return pem.substring(startIdx, endIdx + end.length).trim()
    }

    private fun buildCaTrustedClient(caPem: String): OkHttpClient? {
        return try {
            val cf = CertificateFactory.getInstance("X.509")
            val caCert = cf.generateCertificate(ByteArrayInputStream(caPem.toByteArray(Charsets.UTF_8)))
            val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                setCertificateEntry("leap_ca", caCert)
            }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(keyStore)
            }
            val trustManager = tmf.trustManagers.firstOrNull { it is X509TrustManager } as? X509TrustManager
                ?: return null
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(trustManager), null)
            }
            OkHttpClient.Builder()
                .sslSocketFactory(sslContext.socketFactory, trustManager)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .build()
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchJson(client: OkHttpClient, url: String): JSONObject? {
        val text = fetchText(client, url) ?: return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    private fun fetchText(client: OkHttpClient, url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "*/*")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }
}
