package com.example.vpn

enum class VpnMode(val labelPt: String, val subtitlePt: String) {
    OPENVPN_FULL(
        labelPt = "VPN Completa",
        subtitlePt = "OpenVPN 3 real — muda seu IP, país e criptografa 100% do tráfego"
    ),
    DNS_SHIELD(
        labelPt = "Só DNS",
        subtitlePt = "Intercepta UDP:53 local e bloqueia rastreadores (não muda o IP)"
    ),
    FULL_TUNNEL_UDP53(
        labelPt = "Túnel M5 UDP:53",
        subtitlePt = "Gateway customizado UDP porta 53 com AES-256-GCM"
    )
}

enum class TransportMode(val labelPt: String, val shortBadge: String) {
    UDP_53_RAW("UDP:53 Direto", "UDP:53"),
    UDP_53_DNS_FRAMED("UDP:53 Disfarce DNS", "DNS-53"),
    TCP_443("TCP:443 / OpenVPN", "TCP:443"),
    DOH_HTTPS("DNS-over-HTTPS (RFC 8484)", "DoH")
}

enum class SplitMode(val labelPt: String) {
    ALL_APPS("Todos os apps"),
    EXCLUDE_SELECTED("Ignorar selecionados"),
    INCLUDE_ONLY_SELECTED("Somente selecionados")
}

sealed interface ConnectionState {
    data object Disconnected : ConnectionState

    data class Connecting(
        val profileName: String,
        val detail: String,
    ) : ConnectionState

    data class Connected(
        val profileName: String,
        val mode: VpnMode,
        val transport: TransportMode,
        val endpoint: String,
        val localIp: String,
        val connectedAtMs: Long,
        val encrypted: Boolean,
    ) : ConnectionState

    data class Error(
        val title: String,
        val message: String,
    ) : ConnectionState
}

data class VpnTelemetry(
    val bytesTx: Long = 0L,
    val bytesRx: Long = 0L,
    val txRateBps: Long = 0L,
    val rxRateBps: Long = 0L,
    val packetsTx: Long = 0L,
    val packetsRx: Long = 0L,
    val dnsQueries: Long = 0L,
    val dnsBlocked: Long = 0L,
    val lastLatencyMs: Long? = null,
    val avgLatencyMs: Long? = null,
    val rateHistory: List<Long> = emptyList(),
)

enum class LogLevel {
    INFO,
    PACKET,
    SUCCESS,
    WARN,
    ERROR,
}

data class VpnLogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
)

data class VpnConfig(
    val profileId: Long = 0L,
    val profileName: String = "Cloudflare DNS",
    val mode: VpnMode = VpnMode.DNS_SHIELD,
    val transport: TransportMode = TransportMode.UDP_53_RAW,
    val host: String = "1.1.1.1",
    val port: Int = 53,
    val psk: String = "",
    val dohUrl: String = "https://cloudflare-dns.com/dns-query",
    val ovpnConfig: String = "",
    val blockTrackers: Boolean = true,
    val splitMode: SplitMode = SplitMode.ALL_APPS,
    val splitPackages: Set<String> = emptySet(),
    val mtu: Int = 1500,
) {
    val endpointDisplay: String
        get() = if (transport == TransportMode.DOH_HTTPS && mode == VpnMode.DNS_SHIELD) {
            dohUrl.removePrefix("https://").substringBefore("/")
        } else {
            "$host:$port"
        }
}
