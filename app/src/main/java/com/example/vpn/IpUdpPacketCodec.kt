package com.example.vpn

import java.nio.ByteBuffer
import kotlin.random.Random

data class ParsedUdpPacket(
    val headerLength: Int,
    val srcIp: ByteArray,
    val dstIp: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val payload: ByteArray,
)

data class DnsQueryInfo(
    val transactionId: Int,
    val domain: String,
    val qType: Int,
)

enum class TunnelFrameType(val code: Byte) {
    HANDSHAKE_INIT(0x01),
    HANDSHAKE_ACK(0x02),
    IP_DATA(0x03),
    KEEPALIVE(0x04),
    DISCONNECT(0x05),
    ;

    companion object {
        fun fromCode(code: Byte): TunnelFrameType? = entries.firstOrNull { it.code == code }
    }
}

data class TunnelFrame(
    val type: TunnelFrameType,
    val sequence: Int,
    val payload: ByteArray,
)

object IpUdpPacketCodec {
    private const val PROTO_UDP = 17
    private const val IPV4_HEADER_SIZE = 20
    private const val UDP_HEADER_SIZE = 8
    private val MAGIC = byteArrayOf(0x4D, 0x35) // "M5"

    fun parseIpv4Udp(buffer: ByteArray, length: Int): ParsedUdpPacket? {
        if (length < IPV4_HEADER_SIZE + UDP_HEADER_SIZE) return null
        val version = (buffer[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (buffer[0].toInt() and 0x0F) * 4
        if (ihl < IPV4_HEADER_SIZE || length < ihl + UDP_HEADER_SIZE) return null
        val protocol = buffer[9].toInt() and 0xFF
        if (protocol != PROTO_UDP) return null

        val srcIp = buffer.copyOfRange(12, 16)
        val dstIp = buffer.copyOfRange(16, 20)

        val srcPort = readUInt16(buffer, ihl)
        val dstPort = readUInt16(buffer, ihl + 2)
        val udpLen = readUInt16(buffer, ihl + 4)
        if (udpLen < UDP_HEADER_SIZE || ihl + udpLen > length) return null

        val payloadStart = ihl + UDP_HEADER_SIZE
        val payloadEnd = ihl + udpLen
        val payload = buffer.copyOfRange(payloadStart, payloadEnd)

        return ParsedUdpPacket(
            headerLength = ihl,
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            payload = payload,
        )
    }

    fun buildIpv4UdpResponse(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
    ): ByteArray {
        val udpLength = UDP_HEADER_SIZE + payload.size
        val totalLength = IPV4_HEADER_SIZE + udpLength
        val packet = ByteArray(totalLength)

        // IPv4 header
        packet[0] = 0x45.toByte() // Version 4, IHL 5 (20 bytes)
        packet[1] = 0x00 // DSCP/ECN
        writeUInt16(packet, 2, totalLength)
        val ipId = Random.nextInt(0, 0xFFFF)
        writeUInt16(packet, 4, ipId)
        packet[6] = 0x40.toByte() // Don't Fragment
        packet[7] = 0x00
        packet[8] = 64.toByte() // TTL
        packet[9] = PROTO_UDP.toByte()
        // Checksum bytes 10..11 filled below
        System.arraycopy(srcIp, 0, packet, 12, 4)
        System.arraycopy(dstIp, 0, packet, 16, 4)

        val ipChecksum = onesComplementChecksum(packet, 0, IPV4_HEADER_SIZE)
        writeUInt16(packet, 10, ipChecksum)

        // UDP header
        writeUInt16(packet, IPV4_HEADER_SIZE, srcPort)
        writeUInt16(packet, IPV4_HEADER_SIZE + 2, dstPort)
        writeUInt16(packet, IPV4_HEADER_SIZE + 4, udpLength)
        // Payload
        System.arraycopy(payload, 0, packet, IPV4_HEADER_SIZE + UDP_HEADER_SIZE, payload.size)

        // UDP checksum over IPv4 pseudo-header + UDP header + payload
        val udpChecksum = computeUdpChecksum(srcIp, dstIp, packet, IPV4_HEADER_SIZE, udpLength)
        writeUInt16(packet, IPV4_HEADER_SIZE + 6, if (udpChecksum == 0) 0xFFFF else udpChecksum)

        return packet
    }

    fun extractDnsQueryInfo(dnsPayload: ByteArray): DnsQueryInfo? {
        if (dnsPayload.size < 13) return null
        val txId = readUInt16(dnsPayload, 0)
        val qdCount = readUInt16(dnsPayload, 4)
        if (qdCount < 1) return null

        val labels = mutableListOf<String>()
        var idx = 12
        var guard = 0
        while (idx < dnsPayload.size && guard < 64) {
            val len = dnsPayload[idx].toInt() and 0xFF
            if (len == 0) {
                idx++
                break
            }
            if ((len and 0xC0) != 0) return null // compressed pointer unexpected in query
            if (idx + 1 + len > dnsPayload.size) return null
            labels.add(String(dnsPayload, idx + 1, len, Charsets.US_ASCII))
            idx += 1 + len
            guard++
        }
        val qType = if (idx + 2 <= dnsPayload.size) readUInt16(dnsPayload, idx) else 0
        val domain = labels.joinToString(".").lowercase()
        if (domain.isBlank()) return null
        return DnsQueryInfo(transactionId = txId, domain = domain, qType = qType)
    }

    fun buildDnsNxDomainResponse(queryPayload: ByteArray): ByteArray? {
        if (queryPayload.size < 12) return null
        val resp = queryPayload.copyOf()
        // QR = 1 (response), RD copied, RA = 1, RCODE = 3 (NXDOMAIN)
        val rd = queryPayload[2].toInt() and 0x01
        resp[2] = (0x80 or rd).toByte()
        resp[3] = 0x83.toByte()
        // ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
        resp[6] = 0; resp[7] = 0
        resp[8] = 0; resp[9] = 0
        resp[10] = 0; resp[11] = 0
        return resp
    }

    fun buildMinimalDnsProbeQuery(domain: String = "example.com", txId: Int = Random.nextInt(1, 0xFFFF)): ByteArray {
        val labels = domain.trim('.').split('.').filter { it.isNotEmpty() }
        val size = 12 + labels.sumOf { it.length + 1 } + 1 + 4
        val buf = ByteBuffer.allocate(size)
        buf.putShort(txId.toShort())
        buf.putShort(0x0100.toShort()) // Standard query, RD=1
        buf.putShort(1.toShort()) // QDCOUNT=1
        buf.putShort(0.toShort())
        buf.putShort(0.toShort())
        buf.putShort(0.toShort())
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            buf.put(bytes.size.toByte())
            buf.put(bytes)
        }
        buf.put(0.toByte()) // terminator
        buf.putShort(1.toShort()) // QTYPE=A
        buf.putShort(1.toShort()) // QCLASS=IN
        return buf.array()
    }

    fun wrapTunnelFrame(
        type: TunnelFrameType,
        sequence: Int,
        payload: ByteArray,
        dnsFramed: Boolean,
    ): ByteArray {
        return if (dnsFramed) {
            // Encapsulates inside a DNS-like 12-byte RFC 1035 header so UDP:53 middleboxes classify it as DNS traffic
            val total = 12 + 2 + 1 + 2 + payload.size
            val buf = ByteBuffer.allocate(total)
            buf.putShort((sequence and 0xFFFF).toShort()) // DNS TxID
            buf.putShort(0x0100.toShort()) // DNS standard query flags
            buf.putShort(1.toShort()) // QDCOUNT=1
            buf.putShort(0.toShort())
            buf.putShort(0.toShort())
            buf.putShort(0.toShort())
            buf.put(MAGIC)
            buf.put(type.code)
            buf.putShort(payload.size.toShort())
            buf.put(payload)
            buf.array()
        } else {
            val buf = ByteBuffer.allocate(2 + 1 + 4 + 2 + payload.size)
            buf.put(MAGIC)
            buf.put(type.code)
            buf.putInt(sequence)
            buf.putShort(payload.size.toShort())
            buf.put(payload)
            buf.array()
        }
    }

    fun unwrapTunnelFrame(data: ByteArray, length: Int, dnsFramed: Boolean): TunnelFrame? {
        if (dnsFramed) {
            if (length < 17) return null
            val seq = readUInt16(data, 0)
            if (data[12] != MAGIC[0] || data[13] != MAGIC[1]) return null
            val type = TunnelFrameType.fromCode(data[14]) ?: return null
            val payloadLen = readUInt16(data, 15)
            if (17 + payloadLen > length) return null
            return TunnelFrame(type, seq, data.copyOfRange(17, 17 + payloadLen))
        } else {
            if (length < 9) return null
            if (data[0] != MAGIC[0] || data[1] != MAGIC[1]) return null
            val type = TunnelFrameType.fromCode(data[2]) ?: return null
            val seq = ByteBuffer.wrap(data, 3, 4).int
            val payloadLen = readUInt16(data, 7)
            if (9 + payloadLen > length) return null
            return TunnelFrame(type, seq, data.copyOfRange(9, 9 + payloadLen))
        }
    }

    fun queryTypeLabel(qType: Int): String = when (qType) {
        1 -> "A"
        2 -> "NS"
        5 -> "CNAME"
        15 -> "MX"
        16 -> "TXT"
        28 -> "AAAA"
        33 -> "SRV"
        64 -> "SVCB"
        65 -> "HTTPS"
        else -> "T$qType"
    }

    private fun readUInt16(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    }

    private fun writeUInt16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }

    private fun onesComplementChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += readUInt16(data, i)
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv() and 0xFFFF
    }

    private fun computeUdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        packet: ByteArray,
        udpOffset: Int,
        udpLength: Int,
    ): Int {
        var sum = 0
        sum += readUInt16(srcIp, 0)
        sum += readUInt16(srcIp, 2)
        sum += readUInt16(dstIp, 0)
        sum += readUInt16(dstIp, 2)
        sum += PROTO_UDP
        sum += udpLength

        var i = udpOffset
        val end = udpOffset + udpLength
        while (i + 1 < end) {
            // Skip checksum field itself (bytes 6..7 of UDP header)
            if (i != udpOffset + 6) {
                sum += readUInt16(packet, i)
            }
            i += 2
        }
        if (i < end) {
            sum += (packet[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv() and 0xFFFF
    }
}
