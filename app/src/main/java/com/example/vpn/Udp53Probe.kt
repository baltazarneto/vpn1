package com.example.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

object Udp53Probe {
    private val dohMediaType = "application/dns-message".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    suspend fun probeUdpDns(host: String, port: Int, timeoutMs: Int = 2500): Result<Long> =
        withContext(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            try {
                val target = InetAddress.getByName(host.trim())
                val query = IpUdpPacketCodec.buildMinimalDnsProbeQuery("example.com")
                socket = DatagramSocket().apply { soTimeout = timeoutMs }

                val startNs = System.nanoTime()
                socket.send(DatagramPacket(query, query.size, target, port))
                val rxBuf = ByteArray(1500)
                val rxPacket = DatagramPacket(rxBuf, rxBuf.size)
                socket.receive(rxPacket)
                val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                Result.success(rttMs)
            } catch (_: SocketTimeoutException) {
                Result.failure(Exception("Tempo esgotado em $host:$port (UDP)"))
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: "Falha ao alcançar $host:$port"))
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
        }

    suspend fun probeDoh(dohUrl: String): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val query = IpUdpPacketCodec.buildMinimalDnsProbeQuery("example.com")
            val request = Request.Builder()
                .url(dohUrl)
                .header("Accept", "application/dns-message")
                .post(query.toRequestBody(dohMediaType))
                .build()
            val startNs = System.nanoTime()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
                }
                val body = response.body?.bytes()
                if (body == null || body.size < 12) {
                    return@withContext Result.failure(Exception("Resposta DoH inválida"))
                }
                val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                Result.success(rttMs)
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Falha DoH"))
        }
    }
}
