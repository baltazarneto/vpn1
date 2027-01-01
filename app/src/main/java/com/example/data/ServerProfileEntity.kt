package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.vpn.TransportMode
import com.example.vpn.VpnMode

@Entity(tableName = "server_profiles")
data class ServerProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val providerDomain: String,
    val countryCode: String,
    val location: String,
    val host: String,
    val port: Int = 53,
    val dohUrl: String = "",
    val modeName: String = VpnMode.OPENVPN_FULL.name,
    val transportName: String = TransportMode.UDP_53_RAW.name,
    val protocol: String = "udp",
    val ovpnConfig: String = "",
    val source: String = "DNS", // LEAP | VPNGATE | CUSTOM | DNS
    val speedMbps: Double = 0.0,
    val score: Long = 0L,
    val psk: String = "",
    val supportsUdp53: Boolean = true,
    val isLeapDiscovered: Boolean = false,
    val isBuiltIn: Boolean = false,
    val lastLatencyMs: Long? = null,
    val lastError: String? = null,
    val lastCheckedMs: Long? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    val mode: VpnMode
        get() = runCatching { VpnMode.valueOf(modeName) }.getOrDefault(VpnMode.DNS_SHIELD)

    val transport: TransportMode
        get() = runCatching { TransportMode.valueOf(transportName) }.getOrDefault(TransportMode.UDP_53_RAW)

    val isFullVpn: Boolean
        get() = mode == VpnMode.OPENVPN_FULL && ovpnConfig.isNotBlank()
}
