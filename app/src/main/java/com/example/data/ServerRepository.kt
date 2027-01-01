package com.example.data

import com.example.vpn.TransportMode
import com.example.vpn.Udp53Probe
import com.example.vpn.VpnMode
import kotlinx.coroutines.flow.Flow

class ServerRepository(
    private val dao: ServerProfileDao,
    private val leapClient: LeapProviderClient,
) {
    val allProfiles: Flow<List<ServerProfileEntity>> = dao.observeAll()

    suspend fun ensureSeeded() {
        if (dao.count() > 0) return
        val defaults = listOf(
            ServerProfileEntity(
                name = "Cloudflare DNS",
                providerDomain = "one.one.one.one",
                countryCode = "GL",
                location = "Anycast Global • UDP:53 / DoH",
                host = "1.1.1.1",
                port = 53,
                dohUrl = "https://cloudflare-dns.com/dns-query",
                modeName = VpnMode.DNS_SHIELD.name,
                transportName = TransportMode.UDP_53_RAW.name,
                supportsUdp53 = true,
                isBuiltIn = true,
            ),
            ServerProfileEntity(
                name = "Quad9 Privacidade",
                providerDomain = "quad9.net",
                countryCode = "CH",
                location = "Suíça / Anycast • Sem logs",
                host = "9.9.9.9",
                port = 53,
                dohUrl = "https://dns.quad9.net/dns-query",
                modeName = VpnMode.DNS_SHIELD.name,
                transportName = TransportMode.UDP_53_RAW.name,
                supportsUdp53 = true,
                isBuiltIn = true,
            ),
            ServerProfileEntity(
                name = "Mullvad DNS",
                providerDomain = "mullvad.net",
                countryCode = "SE",
                location = "Suécia / Anycast • Sem censura",
                host = "194.242.2.2",
                port = 53,
                dohUrl = "https://dns.mullvad.net/dns-query",
                modeName = VpnMode.DNS_SHIELD.name,
                transportName = TransportMode.DOH_HTTPS.name,
                supportsUdp53 = true,
                isBuiltIn = true,
            ),
            ServerProfileEntity(
                name = "AdGuard DNS",
                providerDomain = "adguard-dns.io",
                countryCode = "CY",
                location = "Anycast • Filtro de anúncios",
                host = "94.140.14.14",
                port = 53,
                dohUrl = "https://dns.adguard-dns.com/dns-query",
                modeName = VpnMode.DNS_SHIELD.name,
                transportName = TransportMode.UDP_53_RAW.name,
                supportsUdp53 = true,
                isBuiltIn = true,
            ),
        )
        dao.insertAll(defaults)
    }

    suspend fun addProfile(profile: ServerProfileEntity): Long = dao.insert(profile)

    suspend fun updateProfile(profile: ServerProfileEntity) = dao.update(profile)

    suspend fun deleteProfile(id: Long) = dao.deleteById(id)

    suspend fun discoverLeapProvider(domain: String): Result<LeapDiscoveryResult> {
        val result = leapClient.discover(domain)
        result.onSuccess { discovery ->
            dao.deleteByLeapProvider(discovery.domain)
            dao.insertAll(discovery.gateways)
        }
        return result
    }

    suspend fun probeProfile(profile: ServerProfileEntity): Result<Long> {
        val result = if (profile.mode == VpnMode.DNS_SHIELD &&
            profile.transport == TransportMode.DOH_HTTPS &&
            profile.dohUrl.isNotBlank()
        ) {
            Udp53Probe.probeDoh(profile.dohUrl)
        } else {
            Udp53Probe.probeUdpDns(profile.host, profile.port)
        }
        val now = System.currentTimeMillis()
        result.onSuccess { ms ->
            dao.updateProbeResult(profile.id, ms, null, now)
        }.onFailure { err ->
            dao.updateProbeResult(profile.id, null, err.message, now)
        }
        return result
    }
}
