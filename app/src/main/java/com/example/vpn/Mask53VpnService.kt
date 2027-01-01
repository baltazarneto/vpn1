package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.SocketFactory

class Mask53VpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunnelJob: Job? = null
    private var telemetryJob: Job? = null

    @Volatile
    private var tunInterface: ParcelFileDescriptor? = null

    @Volatile
    private var activeChannel: DatagramChannel? = null

    private val writeMutex = Mutex()
    private val seqCounter = AtomicInteger(1)

    // Real session counters
    private val bytesTx = AtomicLong(0L)
    private val bytesRx = AtomicLong(0L)
    private val packetsTx = AtomicLong(0L)
    private val packetsRx = AtomicLong(0L)
    private val dnsQueries = AtomicLong(0L)
    private val dnsBlocked = AtomicLong(0L)
    private val latencySumMs = AtomicLong(0L)
    private val latencyCount = AtomicLong(0L)
    private val lastLatencyMs = AtomicLong(-1L)

    private val dohMediaType = "application/dns-message".toMediaType()
    private val dnsSemaphore = Semaphore(32)

    private val protectedDohClient: OkHttpClient by lazy {
        val protectedFactory = object : SocketFactory() {
            private val defaultFactory = getDefault()
            private fun protectAndReturn(s: Socket): Socket {
                protect(s)
                return s
            }
            override fun createSocket(): Socket = protectAndReturn(defaultFactory.createSocket())
            override fun createSocket(host: String?, port: Int): Socket =
                protectAndReturn(defaultFactory.createSocket(host, port))
            override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                protectAndReturn(defaultFactory.createSocket(host, port, localHost, localPort))
            override fun createSocket(host: InetAddress?, port: Int): Socket =
                protectAndReturn(defaultFactory.createSocket(host, port))
            override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                protectAndReturn(defaultFactory.createSocket(address, port, localAddress, localPort))
        }
        OkHttpClient.Builder()
            .socketFactory(protectedFactory)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                VpnRuntimeState.log(LogLevel.INFO, "SVC", "Desconexão solicitada pelo usuário.")
                stopTunnel(resetToDisconnected = true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val fromApp = intent.getBooleanExtra(EXTRA_FROM_APP, false)
                VpnRuntimeState.setAlwaysOn(!fromApp)
                val config = readConfigFromIntent(intent) ?: loadLastConfig(this)
                startForegroundWithStatus(
                    title = getString(R.string.vpn_status_connecting),
                    detail = "${config.profileName} • ${config.endpointDisplay}",
                )
                startTunnel(config)
                return START_STICKY
            }
            else -> {
                // Started by Android Always-On VPN
                VpnRuntimeState.setAlwaysOn(true)
                val config = loadLastConfig(this)
                VpnRuntimeState.log(LogLevel.INFO, "ALWAYS-ON", "Iniciado pelo sistema: ${config.profileName}")
                startForegroundWithStatus(
                    title = getString(R.string.vpn_status_connecting),
                    detail = "Always-On • ${config.endpointDisplay}",
                )
                startTunnel(config)
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        VpnRuntimeState.log(LogLevel.WARN, "SYS", "Permissão VPN revogada pelo sistema Android.")
        stopTunnel(resetToDisconnected = true)
        stopSelf()
    }

    override fun onDestroy() {
        stopTunnel(resetToDisconnected = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startTunnel(config: VpnConfig) {
        stopTunnel(resetToDisconnected = false)
        saveLastConfig(this, config)
        resetCounters()
        VpnRuntimeState.resetTelemetry()
        VpnRuntimeState.setActiveConfig(config)

        VpnRuntimeState.setState(
            ConnectionState.Connecting(
                profileName = config.profileName,
                detail = if (config.mode == VpnMode.DNS_SHIELD) {
                    "Preparando interface TUN local e ${config.transport.shortBadge}…"
                } else {
                    "Handshake ${config.transport.shortBadge} com ${config.host}:${config.port}…"
                }
            )
        )

        tunnelJob = serviceScope.launch {
            when (config.mode) {
                VpnMode.OPENVPN_FULL -> failAndStop(
                    "Use o motor OpenVPN 3",
                    "Este perfil é um túnel completo OpenVPN 3 gerenciado pelo serviço nativo."
                )
                VpnMode.DNS_SHIELD -> runDnsShieldLoop(config)
                VpnMode.FULL_TUNNEL_UDP53 -> runFullTunnelUdp53(config)
            }
        }
    }

    private suspend fun runDnsShieldLoop(config: VpnConfig) {
        try {
            val useDoh = config.transport == TransportMode.DOH_HTTPS
            val targetHost = config.host.trim()
            val targetPort = config.port.coerceIn(1, 65535)

            // Resolve upstream address before bringing TUN up
            val upstreamAddress = if (!useDoh) {
                try {
                    InetAddress.getByName(targetHost)
                } catch (e: Exception) {
                    failAndStop(
                        "Host inválido",
                        "Não foi possível resolver $targetHost: ${e.message ?: "erro de DNS"}"
                    )
                    return
                }
            } else {
                null
            }

            // Build local TUN interface routing only the virtual DNS endpoint 10.8.0.1/32
            val builder = Builder()
                .setSession("Mask53 • ${config.profileName}")
                .setMtu(config.mtu)
                .addAddress(VIRTUAL_CLIENT_IP, 32)
                .addDnsServer(VIRTUAL_DNS_IP)
                .addRoute(VIRTUAL_DNS_IP, 32)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }
            applySplitTunneling(builder, config)

            val pfd = builder.establish()
            if (pfd == null) {
                failAndStop("Permissão negada", "O sistema Android não liberou a interface VPN.")
                return
            }
            tunInterface = pfd

            val connectedAt = System.currentTimeMillis()
            val endpointLabel = if (useDoh) config.endpointDisplay else "$targetHost:$targetPort"
            VpnRuntimeState.setState(
                ConnectionState.Connected(
                    profileName = config.profileName,
                    mode = VpnMode.DNS_SHIELD,
                    transport = config.transport,
                    endpoint = endpointLabel,
                    localIp = VIRTUAL_CLIENT_IP,
                    connectedAtMs = connectedAt,
                    encrypted = useDoh,
                )
            )
            VpnRuntimeState.log(
                LogLevel.SUCCESS,
                "TUN",
                "Escudo DNS ativo ($VIRTUAL_DNS_IP -> $endpointLabel via ${config.transport.shortBadge})"
            )
            startTelemetryLoop(config)

            val input = FileInputStream(pfd.fileDescriptor)
            val output = FileOutputStream(pfd.fileDescriptor)
            val buffer = ByteArray(32767)

            while (serviceScope.isActive && tunInterface != null) {
                val len = try {
                    input.read(buffer)
                } catch (_: Exception) {
                    break
                }
                if (len <= 0) continue

                val parsed = IpUdpPacketCodec.parseIpv4Udp(buffer, len) ?: continue
                if (parsed.dstPort != DNS_PORT) continue

                bytesTx.addAndGet(len.toLong())
                packetsTx.incrementAndGet()
                val queryInfo = IpUdpPacketCodec.extractDnsQueryInfo(parsed.payload)
                dnsQueries.incrementAndGet()

                val domain = queryInfo?.domain ?: "consulta-desconhecida"
                val qTypeLabel = IpUdpPacketCodec.queryTypeLabel(queryInfo?.qType ?: 1)

                // Tracker/ad blocklist check
                if (config.blockTrackers && queryInfo != null && DnsAdBlocklist.isBlocked(domain)) {
                    val nxResp = IpUdpPacketCodec.buildDnsNxDomainResponse(parsed.payload)
                    if (nxResp != null) {
                        dnsBlocked.incrementAndGet()
                        val responsePacket = IpUdpPacketCodec.buildIpv4UdpResponse(
                            srcIp = parsed.dstIp,
                            dstIp = parsed.srcIp,
                            srcPort = parsed.dstPort,
                            dstPort = parsed.srcPort,
                            payload = nxResp,
                        )
                        writeTunPacket(output, responsePacket)
                        VpnRuntimeState.log(LogLevel.WARN, "BLOCK", "NXDOMAIN • $domain ($qTypeLabel)")
                        continue
                    }
                }

                // Forward DNS query asynchronously with bounded concurrency
                serviceScope.launch {
                    dnsSemaphore.withPermit {
                        val startNs = System.nanoTime()
                        val answerPayload = if (useDoh) {
                            forwardDnsOverHttps(config.dohUrl, parsed.payload)
                        } else {
                            forwardDnsOverUdp(upstreamAddress!!, targetPort, parsed.payload)
                        }
                        val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

                        if (answerPayload != null && answerPayload.size >= 12) {
                            lastLatencyMs.set(rttMs)
                            latencySumMs.addAndGet(rttMs)
                            latencyCount.incrementAndGet()

                            val responsePacket = IpUdpPacketCodec.buildIpv4UdpResponse(
                                srcIp = parsed.dstIp,
                                dstIp = parsed.srcIp,
                                srcPort = parsed.dstPort,
                                dstPort = parsed.srcPort,
                                payload = answerPayload,
                            )
                            writeTunPacket(output, responsePacket)
                            VpnRuntimeState.log(
                                LogLevel.PACKET,
                                if (useDoh) "DoH" else "UDP:$targetPort",
                                "$domain ($qTypeLabel) • ${rttMs}ms"
                            )
                        } else {
                            VpnRuntimeState.log(
                                LogLevel.ERROR,
                                "DNS",
                                "Falha ao resolver $domain ($qTypeLabel)"
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (serviceScope.isActive) {
                failAndStop("Erro no túnel DNS", e.message ?: "Exceção inesperada")
            }
        }
    }

    private suspend fun runFullTunnelUdp53(config: VpnConfig) {
        val targetHost = config.host.trim()
        val targetPort = config.port.coerceIn(1, 65535)
        val dnsFramed = config.transport == TransportMode.UDP_53_DNS_FRAMED
        val crypto = TunnelCrypto(config.psk)

        if (targetHost.isEmpty()) {
            failAndStop("Gateway vazio", "Informe o IP ou domínio de um servidor UDP:$targetPort.")
            return
        }

        try {
            val remoteIp = InetAddress.getByName(targetHost)
            val remoteAddress = InetSocketAddress(remoteIp, targetPort)

            val channel = DatagramChannel.open()
            if (!protect(channel.socket())) {
                channel.close()
                failAndStop("Proteção falhou", "Não foi possível proteger o socket UDP:$targetPort contra loop.")
                return
            }
            channel.socket().soTimeout = 4500
            channel.connect(remoteAddress)
            activeChannel = channel

            VpnRuntimeState.log(
                LogLevel.INFO,
                "HANDSHAKE",
                "Enviando SYN ${config.transport.shortBadge} para $targetHost:$targetPort (AES-GCM: ${if (crypto.isEnabled) "ON" else "OFF"})"
            )

            val helloRaw = "MASK53-HELLO-V1".toByteArray(Charsets.UTF_8)
            val helloBody = crypto.encrypt(helloRaw)
            val helloFrame = IpUdpPacketCodec.wrapTunnelFrame(
                type = TunnelFrameType.HANDSHAKE_INIT,
                sequence = seqCounter.getAndIncrement(),
                payload = helloBody,
                dnsFramed = dnsFramed,
            )

            val hsStartNs = System.nanoTime()
            channel.write(ByteBuffer.wrap(helloFrame))

            val rxPacketBuf = ByteArray(2048)
            val rxPacket = DatagramPacket(rxPacketBuf, rxPacketBuf.size)
            try {
                channel.socket().receive(rxPacket)
            } catch (_: SocketTimeoutException) {
                channel.close()
                activeChannel = null
                failAndStop(
                    "Gateway UDP:$targetPort sem resposta",
                    "Nenhum servidor Mask53 respondeu em $targetHost:$targetPort. Use o modo Escudo DNS para proteção imediata ou configure um endpoint compatível."
                )
                return
            }

            val hsRtt = ((System.nanoTime() - hsStartNs) / 1_000_000L).coerceAtLeast(1L)
            val ackFrame = IpUdpPacketCodec.unwrapTunnelFrame(rxPacket.data, rxPacket.length, dnsFramed)
            if (ackFrame == null || ackFrame.type != TunnelFrameType.HANDSHAKE_ACK) {
                channel.close()
                activeChannel = null
                failAndStop(
                    "Protocolo incompatível",
                    "O host $targetHost:$targetPort respondeu (${hsRtt}ms), mas não é um gateway Mask53 UDP:$targetPort válido."
                )
                return
            }

            val ackPayload = crypto.decrypt(ackFrame.payload)
            if (ackPayload == null) {
                channel.close()
                activeChannel = null
                failAndStop("Chave PSK inválida", "Falha na autenticação AES-256-GCM com o servidor.")
                return
            }

            lastLatencyMs.set(hsRtt)
            latencySumMs.addAndGet(hsRtt)
            latencyCount.incrementAndGet()
            VpnRuntimeState.log(LogLevel.SUCCESS, "HANDSHAKE", "ACK recebido de $targetHost:$targetPort em ${hsRtt}ms")

            val builder = Builder()
                .setSession("Mask53 Full • ${config.profileName}")
                .setMtu(config.mtu.coerceIn(1200, 1500))
                .addAddress(VIRTUAL_CLIENT_IP, 24)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("1.1.1.1")
                .addDnsServer("9.9.9.9")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }
            applySplitTunneling(builder, config)

            val pfd = builder.establish()
            if (pfd == null) {
                channel.close()
                activeChannel = null
                failAndStop("Permissão negada", "O sistema Android não liberou a interface TUN.")
                return
            }
            tunInterface = pfd
            channel.socket().soTimeout = 0

            VpnRuntimeState.setState(
                ConnectionState.Connected(
                    profileName = config.profileName,
                    mode = VpnMode.FULL_TUNNEL_UDP53,
                    transport = config.transport,
                    endpoint = "$targetHost:$targetPort",
                    localIp = VIRTUAL_CLIENT_IP,
                    connectedAtMs = System.currentTimeMillis(),
                    encrypted = crypto.isEnabled,
                )
            )
            startTelemetryLoop(config)

            val tunInput = FileInputStream(pfd.fileDescriptor)
            val tunOutput = FileOutputStream(pfd.fileDescriptor)

            // Keepalive job
            val keepaliveJob = serviceScope.launch {
                while (isActive && activeChannel != null) {
                    delay(15_000L)
                    try {
                        val kaFrame = IpUdpPacketCodec.wrapTunnelFrame(
                            type = TunnelFrameType.KEEPALIVE,
                            sequence = seqCounter.getAndIncrement(),
                            payload = crypto.encrypt(ByteArray(0)),
                            dnsFramed = dnsFramed,
                        )
                        channel.write(ByteBuffer.wrap(kaFrame))
                    } catch (_: Exception) {
                        break
                    }
                }
            }

            // Downlink: UDP:53 channel -> TUN
            val downlinkJob = serviceScope.launch {
                val readBuf = ByteBuffer.allocate(2048)
                while (isActive && tunInterface != null) {
                    try {
                        readBuf.clear()
                        val readBytes = channel.read(readBuf)
                        if (readBytes <= 0) continue
                        val raw = ByteArray(readBytes)
                        readBuf.flip()
                        readBuf.get(raw)

                        val frame = IpUdpPacketCodec.unwrapTunnelFrame(raw, readBytes, dnsFramed) ?: continue
                        if (frame.type != TunnelFrameType.IP_DATA) continue
                        val decrypted = crypto.decrypt(frame.payload) ?: continue
                        if (decrypted.isEmpty()) continue
                        writeTunPacket(tunOutput, decrypted)
                    } catch (_: Exception) {
                        break
                    }
                }
            }

            // Uplink: TUN -> UDP:53 channel
            val txBuf = ByteArray(32767)
            while (serviceScope.isActive && tunInterface != null) {
                val n = try {
                    tunInput.read(txBuf)
                } catch (_: Exception) {
                    break
                }
                if (n <= 0) continue
                val packet = txBuf.copyOf(n)
                val encrypted = crypto.encrypt(packet)
                val frame = IpUdpPacketCodec.wrapTunnelFrame(
                    type = TunnelFrameType.IP_DATA,
                    sequence = seqCounter.getAndIncrement(),
                    payload = encrypted,
                    dnsFramed = dnsFramed,
                )
                try {
                    channel.write(ByteBuffer.wrap(frame))
                    bytesTx.addAndGet(frame.size.toLong())
                    packetsTx.incrementAndGet()
                } catch (_: Exception) {
                    break
                }
            }

            keepaliveJob.cancel()
            downlinkJob.cancel()
        } catch (e: Exception) {
            if (serviceScope.isActive) {
                failAndStop("Falha no túnel UDP:$targetPort", e.message ?: "Erro de socket")
            }
        }
    }

    private fun forwardDnsOverUdp(upstream: InetAddress, port: Int, queryPayload: ByteArray): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            if (!protect(socket)) {
                return null
            }
            socket.soTimeout = 3000
            socket.send(DatagramPacket(queryPayload, queryPayload.size, upstream, port))
            val respBuf = ByteArray(4096)
            val respPacket = DatagramPacket(respBuf, respBuf.size)
            socket.receive(respPacket)
            respPacket.data.copyOf(respPacket.length)
        } catch (_: Exception) {
            null
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun forwardDnsOverHttps(dohUrl: String, queryPayload: ByteArray): ByteArray? {
        return try {
            val req = Request.Builder()
                .url(dohUrl)
                .header("Accept", "application/dns-message")
                .post(queryPayload.toRequestBody(dohMediaType))
                .build()
            protectedDohClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.bytes()
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun writeTunPacket(output: FileOutputStream, packet: ByteArray) {
        writeMutex.withLock {
            try {
                output.write(packet)
                bytesRx.addAndGet(packet.size.toLong())
                packetsRx.incrementAndGet()
            } catch (_: Exception) {
            }
        }
    }

    private fun applySplitTunneling(builder: Builder, config: VpnConfig) {
        if (config.splitMode == SplitMode.ALL_APPS || config.splitPackages.isEmpty()) return
        for (pkg in config.splitPackages) {
            try {
                packageManager.getPackageInfo(pkg, 0)
                when (config.splitMode) {
                    SplitMode.EXCLUDE_SELECTED -> builder.addDisallowedApplication(pkg)
                    SplitMode.INCLUDE_ONLY_SELECTED -> builder.addAllowedApplication(pkg)
                    SplitMode.ALL_APPS -> Unit
                }
            } catch (_: PackageManager.NameNotFoundException) {
            }
        }
    }

    private fun startTelemetryLoop(config: VpnConfig) {
        telemetryJob?.cancel()
        telemetryJob = serviceScope.launch {
            var prevTx = 0L
            var prevRx = 0L
            while (isActive && tunInterface != null) {
                delay(1000L)
                val curTx = bytesTx.get()
                val curRx = bytesRx.get()
                val txRate = (curTx - prevTx).coerceAtLeast(0L)
                val rxRate = (curRx - prevRx).coerceAtLeast(0L)
                prevTx = curTx
                prevRx = curRx

                val count = latencyCount.get()
                val avgLat = if (count > 0) latencySumMs.get() / count else null
                val lastLat = lastLatencyMs.get().takeIf { it >= 0 }

                VpnRuntimeState.updateTelemetry { prev ->
                    prev.copy(
                        bytesTx = curTx,
                        bytesRx = curRx,
                        txRateBps = txRate,
                        rxRateBps = rxRate,
                        packetsTx = packetsTx.get(),
                        packetsRx = packetsRx.get(),
                        dnsQueries = dnsQueries.get(),
                        dnsBlocked = dnsBlocked.get(),
                        lastLatencyMs = lastLat,
                        avgLatencyMs = avgLat,
                    )
                }
                VpnRuntimeState.appendRateSample(txRate + rxRate)

                val detail = "↓ ${formatBytesShort(curRx)}  ↑ ${formatBytesShort(curTx)} • ${config.endpointDisplay}"
                updateNotification(getString(R.string.vpn_status_connected), detail)
            }
        }
    }

    private fun failAndStop(title: String, message: String) {
        VpnRuntimeState.log(LogLevel.ERROR, title, message)
        stopTunnel(resetToDisconnected = false)
        VpnRuntimeState.setState(ConnectionState.Error(title, message))
        stopSelf()
    }

    private fun stopTunnel(resetToDisconnected: Boolean) {
        telemetryJob?.cancel()
        telemetryJob = null

        val job = tunnelJob
        tunnelJob = null
        job?.cancel()

        val ch = activeChannel
        activeChannel = null
        try {
            ch?.close()
        } catch (_: Exception) {
        }

        val tun = tunInterface
        tunInterface = null
        try {
            tun?.close()
        } catch (_: Exception) {
        }

        if (resetToDisconnected) {
            VpnRuntimeState.setState(ConnectionState.Disconnected)
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    private fun resetCounters() {
        bytesTx.set(0L)
        bytesRx.set(0L)
        packetsTx.set(0L)
        packetsRx.set(0L)
        dnsQueries.set(0L)
        dnsBlocked.set(0L)
        latencySumMs.set(0L)
        latencyCount.set(0L)
        lastLatencyMs.set(-1L)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.vpn_notification_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, detail: String): Notification {
        createNotificationChannel()
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, Mask53VpnService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Mask53 • $title")
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.vpn_action_disconnect), disconnectIntent)
            .build()
    }

    private fun startForegroundWithStatus(title: String, detail: String) {
        val notif = buildNotification(title, detail)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification(title: String, detail: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIF_ID, buildNotification(title, detail))
    }

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"

        private const val EXTRA_FROM_APP = "extra_from_app"
        private const val EXTRA_PROFILE_ID = "extra_profile_id"
        private const val EXTRA_PROFILE_NAME = "extra_profile_name"
        private const val EXTRA_MODE = "extra_mode"
        private const val EXTRA_TRANSPORT = "extra_transport"
        private const val EXTRA_HOST = "extra_host"
        private const val EXTRA_PORT = "extra_port"
        private const val EXTRA_PSK = "extra_psk"
        private const val EXTRA_DOH_URL = "extra_doh_url"
        private const val EXTRA_BLOCK_TRACKERS = "extra_block_trackers"
        private const val EXTRA_SPLIT_MODE = "extra_split_mode"
        private const val EXTRA_SPLIT_PACKAGES = "extra_split_packages"

        private const val CHANNEL_ID = "mask53_vpn_channel"
        private const val NOTIF_ID = 5301
        private const val DNS_PORT = 53
        private const val VIRTUAL_CLIENT_IP = "10.8.0.2"
        private const val VIRTUAL_DNS_IP = "10.8.0.1"
        private const val PREFS_NAME = "mask53_last_config"

        fun connect(context: Context, config: VpnConfig) {
            val intent = Intent(context, Mask53VpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_FROM_APP, true)
                putExtra(EXTRA_PROFILE_ID, config.profileId)
                putExtra(EXTRA_PROFILE_NAME, config.profileName)
                putExtra(EXTRA_MODE, config.mode.name)
                putExtra(EXTRA_TRANSPORT, config.transport.name)
                putExtra(EXTRA_HOST, config.host)
                putExtra(EXTRA_PORT, config.port)
                putExtra(EXTRA_PSK, config.psk)
                putExtra(EXTRA_DOH_URL, config.dohUrl)
                putExtra(EXTRA_BLOCK_TRACKERS, config.blockTrackers)
                putExtra(EXTRA_SPLIT_MODE, config.splitMode.name)
                putStringArrayListExtra(EXTRA_SPLIT_PACKAGES, ArrayList(config.splitPackages))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun disconnect(context: Context) {
            val intent = Intent(context, Mask53VpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            context.startService(intent)
        }

        private fun readConfigFromIntent(intent: Intent): VpnConfig? {
            val host = intent.getStringExtra(EXTRA_HOST) ?: return null
            val modeName = intent.getStringExtra(EXTRA_MODE) ?: VpnMode.DNS_SHIELD.name
            val transportName = intent.getStringExtra(EXTRA_TRANSPORT) ?: TransportMode.UDP_53_RAW.name
            val splitName = intent.getStringExtra(EXTRA_SPLIT_MODE) ?: SplitMode.ALL_APPS.name
            return VpnConfig(
                profileId = intent.getLongExtra(EXTRA_PROFILE_ID, 0L),
                profileName = intent.getStringExtra(EXTRA_PROFILE_NAME) ?: "Mask53",
                mode = runCatching { VpnMode.valueOf(modeName) }.getOrDefault(VpnMode.DNS_SHIELD),
                transport = runCatching { TransportMode.valueOf(transportName) }.getOrDefault(TransportMode.UDP_53_RAW),
                host = host,
                port = intent.getIntExtra(EXTRA_PORT, 53),
                psk = intent.getStringExtra(EXTRA_PSK) ?: "",
                dohUrl = intent.getStringExtra(EXTRA_DOH_URL) ?: "https://cloudflare-dns.com/dns-query",
                blockTrackers = intent.getBooleanExtra(EXTRA_BLOCK_TRACKERS, true),
                splitMode = runCatching { SplitMode.valueOf(splitName) }.getOrDefault(SplitMode.ALL_APPS),
                splitPackages = intent.getStringArrayListExtra(EXTRA_SPLIT_PACKAGES)?.toSet() ?: emptySet(),
            )
        }

        private fun saveLastConfig(context: Context, config: VpnConfig) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putLong(EXTRA_PROFILE_ID, config.profileId)
                .putString(EXTRA_PROFILE_NAME, config.profileName)
                .putString(EXTRA_MODE, config.mode.name)
                .putString(EXTRA_TRANSPORT, config.transport.name)
                .putString(EXTRA_HOST, config.host)
                .putInt(EXTRA_PORT, config.port)
                .putString(EXTRA_PSK, config.psk)
                .putString(EXTRA_DOH_URL, config.dohUrl)
                .putBoolean(EXTRA_BLOCK_TRACKERS, config.blockTrackers)
                .putString(EXTRA_SPLIT_MODE, config.splitMode.name)
                .putStringSet(EXTRA_SPLIT_PACKAGES, config.splitPackages)
                .apply()
        }

        private fun loadLastConfig(context: Context): VpnConfig {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return VpnConfig(
                profileId = prefs.getLong(EXTRA_PROFILE_ID, 0L),
                profileName = prefs.getString(EXTRA_PROFILE_NAME, "Cloudflare DNS") ?: "Cloudflare DNS",
                mode = runCatching {
                    VpnMode.valueOf(prefs.getString(EXTRA_MODE, VpnMode.DNS_SHIELD.name)!!)
                }.getOrDefault(VpnMode.DNS_SHIELD),
                transport = runCatching {
                    TransportMode.valueOf(prefs.getString(EXTRA_TRANSPORT, TransportMode.UDP_53_RAW.name)!!)
                }.getOrDefault(TransportMode.UDP_53_RAW),
                host = prefs.getString(EXTRA_HOST, "1.1.1.1") ?: "1.1.1.1",
                port = prefs.getInt(EXTRA_PORT, 53),
                psk = prefs.getString(EXTRA_PSK, "") ?: "",
                dohUrl = prefs.getString(EXTRA_DOH_URL, "https://cloudflare-dns.com/dns-query")
                    ?: "https://cloudflare-dns.com/dns-query",
                blockTrackers = prefs.getBoolean(EXTRA_BLOCK_TRACKERS, true),
                splitMode = runCatching {
                    SplitMode.valueOf(prefs.getString(EXTRA_SPLIT_MODE, SplitMode.ALL_APPS.name)!!)
                }.getOrDefault(SplitMode.ALL_APPS),
                splitPackages = prefs.getStringSet(EXTRA_SPLIT_PACKAGES, emptySet())?.toSet() ?: emptySet(),
            )
        }

        fun formatBytesShort(bytes: Long): String = when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format("%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
