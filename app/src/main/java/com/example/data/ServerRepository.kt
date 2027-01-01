package com.example.data

import com.example.vpn.TransportMode
import com.example.vpn.Udp53Probe
import com.example.vpn.VpnMode
import kotlinx.coroutines.flow.Flow

class ServerRepository(
    private val dao: ServerProfileDao,
    private val leapClient: LeapProviderClient,
    private val vpnGateClient: VpnGateClient,
) {
    val allProfiles: Flow<List<ServerProfileEntity>> = dao.observeAll()

    suspend fun ensureSeeded() {
        if (dao.count() > 0) return
        val defaults = listOf(
            ServerProfileEntity(
                name = "Cloudflare DNS",
                providerDomain = "one.one.one.one",
                countryCode = "GL",
                location = "Só DNS • UDP:53 / DoH",
                host = "1.1.1.1",
                port = 53,
                dohUrl = "https://cloudflare-dns.com/dns-query",
                modeName = VpnMode.DNS_SHIELD.name,
                transportName = TransportMode.UDP_53_RAW.name,
                source = "DNS",
                supportsUdp53 = true,
                isBuiltIn = true,
            ),
            ServerProfileEntity(
                name = "Quad9 Privacidade",
                providerDomain = "quad9.net",
                countryCode = "CH",
                location = "Só DNS • Sem logs",
                host = "9.9.9.9",
                port = 53,
                dohUrl = "https://dns.quad9.net/dns-query",
                modeName = VpnMode.DNS_SHIELD.name,
                transportName = TransportMode.UDP_53_RAW.name,
                source = "DNS",
                supportsUdp53 = true,
                isBuiltIn = true,
            ),
            ServerProfileEntity(
                name = "AdGuard DNS",
                providerDomain = "adguard-dns.io",
                countryCode = "CY",
                location = "Só DNS • Filtro de anúncios",
                host = "94.140.14.14",
                port = 53,
                dohUrl = "https://dns.adguard-dns.com/dns-query",
                modeName = VpnMode.DNS_SHIELD.name,
                transportName = TransportMode.UDP_53_RAW.name,
                source = "DNS",
                supportsUdp53 = true,
                isBuiltIn = true,
            ),
        )
        dao.insertAll(defaults)
    }

    suspend fun hasFullVpnServers(): Boolean {
        return dao.countBySource("VPNGATE") > 0 || dao.countBySource("LEAP") > 0
    }

    suspend fun refreshVpnGateCountries(maxServers: Int = 40): Result<Int> {
        val result = vpnGateClient.fetchCountryServers(maxServers)
        return result.map { list ->
            dao.deleteBySource("VPNGATE")
            dao.insertAll(list)
            list.size
        }
    }

    suspend fun discoverLeapProvider(domain: String): Result<LeapDiscoveryResult> {
        val result = leapClient.discover(domain)
        result.onSuccess { discovery ->
            dao.deleteByLeapProvider(discovery.domain)
            dao.insertAll(discovery.gateways)
        }
        return result
    }

    suspend fun addProfile(profile: ServerProfileEntity): Long = dao.insert(profile)

    suspend fun deleteProfile(id: Long) = dao.deleteById(id)

    suspend fun probeProfile(profile: ServerProfileEntity): Result<Long> {
        val result = when {
            profile.mode == VpnMode.DNS_SHIELD &&
                profile.transport == TransportMode.DOH_HTTPS &&
                profile.dohUrl.isNotBlank() -> {
                Udp53Probe.probeDoh(profile.dohUrl)
            }
            profile.mode == VpnMode.OPENVPN_FULL && profile.protocol.equals("tcp", ignoreCase = true) -> {
                probeTcpPort(profile.host, profile.port)
            }
            else -> Udp53Probe.probeUdpDns(profile.host, profile.port)
        }
        val now = System.currentTimeMillis()
        result.onSuccess { ms ->
            dao.updateProbeResult(profile.id, ms, null, now)
        }.onFailure { err ->
            dao.updateProbeResult(profile.id, null, err.message, now)
        }
        return result
    }

    private suspend fun probeTcpPort(host: String, port: Int, timeoutMs: Int = 3000): Result<Long> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val startNs = System.nanoTime()
                java.net.Socket().use { sock ->
                    sock.connect(java.net.InetSocketAddress(host.trim(), port), timeoutMs)
                }
                val rtt = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                Result.success(rtt)
            } catch (e: Exception) {
                Result.failure(Exception("TCP:$port inacessível"))
            }
        }
}
