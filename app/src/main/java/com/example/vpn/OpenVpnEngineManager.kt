package com.example.vpn

import android.app.Application
import android.net.TrafficStats
import com.tim.basevpn.vpn.api.VpnClientApi
import com.tim.basevpn.vpn.api.VpnClients
import com.tim.basevpn.vpn.api.VpnConfig as OvpnRawConfig
import com.tim.basevpn.vpn.api.VpnLogger
import com.tim.basevpn.vpn.api.VpnState
import com.tim.openvpn.OpenVpnProtocol
import com.tim.openvpn.init.initializeOpenVpnLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Manages real OpenVPN 3 C++ tunnels (libovpn3.so) via io.github.tim06:vpnprotocols-openvpn.
 * Supports Riseup/Bitmask UDP:53, VPNGate country .ovpn profiles, and custom .ovpn configs.
 */
object OpenVpnEngineManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var initialized = false

    @Volatile
    private var client: VpnClientApi? = null

    private var stateJob: Job? = null
    private var trafficJob: Job? = null
    private var timeoutJob: Job? = null

    @Volatile
    private var activeProfileName: String = "OpenVPN 3"

    @Volatile
    private var activeEndpoint: String = ""

    @Volatile
    private var activeTransport: TransportMode = TransportMode.UDP_53_RAW

    @Volatile
    private var isOpenVpnSessionActive: Boolean = false

    fun initialize(application: Application) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val logger = object : VpnLogger {
                override fun log(level: VpnLogger.Level, tag: String, message: String, throwable: Throwable?) {
                    val mapped = when (level) {
                        VpnLogger.Level.ERROR -> LogLevel.ERROR
                        VpnLogger.Level.WARNING -> LogLevel.WARN
                        VpnLogger.Level.INFO -> LogLevel.INFO
                        VpnLogger.Level.DEBUG, VpnLogger.Level.VERBOSE -> LogLevel.PACKET
                    }
                    val cleanMsg = if (throwable != null) {
                        "$message (${throwable.message ?: throwable.javaClass.simpleName})"
                    } else {
                        message
                    }
                    VpnRuntimeState.log(mapped, "OVPN3", cleanMsg.take(240))
                }
            }
            runCatching {
                application.initializeOpenVpnLibrary(
                    onMainProcess = {
                        VpnRuntimeState.log(LogLevel.SUCCESS, "OVPN3", "Motor OpenVPN 3 C++ inicializado.")
                    },
                    vpnLogger = logger,
                )
                val api = VpnClients.create(
                    context = application,
                    scope = scope,
                    descriptor = OpenVpnProtocol.descriptor,
                )
                client = api
                observeEngineState(api)
                initialized = true
            }.onFailure { err ->
                VpnRuntimeState.log(LogLevel.ERROR, "OVPN3", "Falha ao iniciar OpenVPN3: ${err.message}")
            }
        }
    }

    fun connect(
        profileName: String,
        endpoint: String,
        ovpnConfig: String,
        transport: TransportMode,
    ) {
        val api = client
        if (api == null) {
            VpnRuntimeState.setState(
                ConnectionState.Error(
                    title = "OpenVPN 3 indisponível",
                    message = "O motor nativo não foi inicializado neste dispositivo."
                )
            )
            return
        }

        activeProfileName = profileName
        activeEndpoint = endpoint
        activeTransport = transport
        isOpenVpnSessionActive = true

        VpnRuntimeState.resetTelemetry()
        VpnRuntimeState.setState(
            ConnectionState.Connecting(
                profileName = profileName,
                detail = "Negociando TLS/OpenVPN 3 com $endpoint…",
            )
        )
        VpnRuntimeState.log(LogLevel.INFO, "OVPN3", "Conectando a $profileName ($endpoint) via OpenVPN 3…")

        // Real timeout watchdog: never hang forever or fake connection
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(28_000L)
            if (isOpenVpnSessionActive && VpnRuntimeState.connectionState.value is ConnectionState.Connecting) {
                VpnRuntimeState.log(
                    LogLevel.ERROR,
                    "TIMEOUT",
                    "Sem resposta TLS/UDP de $endpoint em 28s. Tente outro país ou porta."
                )
                disconnectInternal(api)
                VpnRuntimeState.setState(
                    ConnectionState.Error(
                        title = "Tempo esgotado",
                        message = "O servidor $endpoint não concluiu o handshake OpenVPN. Escolha outro servidor ou verifique a rede."
                    )
                )
            }
        }

        scope.launch {
            try {
                api.connect(OvpnRawConfig(raw = ovpnConfig))
            } catch (e: Exception) {
                timeoutJob?.cancel()
                isOpenVpnSessionActive = false
                VpnRuntimeState.log(LogLevel.ERROR, "OVPN3", "Erro ao iniciar túnel: ${e.message}")
                VpnRuntimeState.setState(
                    ConnectionState.Error(
                        title = "Falha OpenVPN 3",
                        message = e.message ?: "Não foi possível abrir o túnel.",
                    )
                )
            }
        }
    }

    fun disconnect() {
        val api = client ?: return
        timeoutJob?.cancel()
        stopTrafficPolling()
        scope.launch {
            disconnectInternal(api)
            VpnRuntimeState.setState(ConnectionState.Disconnected)
        }
    }

    private suspend fun disconnectInternal(api: VpnClientApi) {
        isOpenVpnSessionActive = false
        runCatching { api.disconnect() }
            .onFailure { VpnRuntimeState.log(LogLevel.WARN, "OVPN3", "Aviso ao desconectar: ${it.message}") }
    }

    private fun observeEngineState(api: VpnClientApi) {
        stateJob?.cancel()
        stateJob = scope.launch {
            api.observeState().collect { ovpnState ->
                if (!isOpenVpnSessionActive && ovpnState.status == VpnState.Status.DISCONNECTED) {
                    return@collect
                }
                when (ovpnState.status) {
                    VpnState.Status.CONNECTING_IPC -> {
                        if (isOpenVpnSessionActive) {
                            VpnRuntimeState.setState(
                                ConnectionState.Connecting(
                                    profileName = activeProfileName,
                                    detail = "Iniciando serviço OpenVPN 3…",
                                )
                            )
                        }
                    }
                    VpnState.Status.CONNECTING -> {
                        if (isOpenVpnSessionActive) {
                            VpnRuntimeState.setState(
                                ConnectionState.Connecting(
                                    profileName = activeProfileName,
                                    detail = "Handshake criptográfico com $activeEndpoint…",
                                )
                            )
                        }
                    }
                    VpnState.Status.CONNECTED -> {
                        timeoutJob?.cancel()
                        isOpenVpnSessionActive = true
                        VpnRuntimeState.log(
                            LogLevel.SUCCESS,
                            "OVPN3",
                            "Túnel REAL conectado: $activeProfileName ($activeEndpoint)"
                        )
                        VpnRuntimeState.setState(
                            ConnectionState.Connected(
                                profileName = activeProfileName,
                                mode = VpnMode.OPENVPN_FULL,
                                transport = activeTransport,
                                endpoint = activeEndpoint,
                                localIp = "TUN OpenVPN 3",
                                connectedAtMs = System.currentTimeMillis(),
                                encrypted = true,
                            )
                        )
                        startTrafficPolling()
                    }
                    VpnState.Status.DISCONNECTING -> {
                        stopTrafficPolling()
                        VpnRuntimeState.log(LogLevel.INFO, "OVPN3", "Encerrando túnel OpenVPN 3…")
                    }
                    VpnState.Status.DISCONNECTED -> {
                        timeoutJob?.cancel()
                        stopTrafficPolling()
                        val wasConnecting = VpnRuntimeState.connectionState.value is ConnectionState.Connecting
                        isOpenVpnSessionActive = false
                        if (wasConnecting) {
                            VpnRuntimeState.setState(
                                ConnectionState.Error(
                                    title = "Conexão recusada",
                                    message = "O gateway $activeEndpoint encerrou o handshake OpenVPN. Veja o Console ou tente outro servidor."
                                )
                            )
                        } else if (VpnRuntimeState.connectionState.value !is ConnectionState.Error) {
                            VpnRuntimeState.setState(ConnectionState.Disconnected)
                        }
                    }
                }
            }
        }
    }

    private fun startTrafficPolling() {
        trafficJob?.cancel()
        trafficJob = scope.launch {
            val baseRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
            val baseTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
            var prevRx = baseRx
            var prevTx = baseTx
            while (isActive && isOpenVpnSessionActive) {
                delay(1000L)
                val nowRx = TrafficStats.getTotalRxBytes().coerceAtLeast(baseRx)
                val nowTx = TrafficStats.getTotalTxBytes().coerceAtLeast(baseTx)
                val rxRate = (nowRx - prevRx).coerceAtLeast(0L)
                val txRate = (nowTx - prevTx).coerceAtLeast(0L)
                prevRx = nowRx
                prevTx = nowTx
                VpnRuntimeState.updateTelemetry { prev ->
                    prev.copy(
                        bytesRx = (nowRx - baseRx).coerceAtLeast(0L),
                        bytesTx = (nowTx - baseTx).coerceAtLeast(0L),
                        rxRateBps = rxRate,
                        txRateBps = txRate,
                    )
                }
                VpnRuntimeState.appendRateSample(rxRate + txRate)
            }
        }
    }

    private fun stopTrafficPolling() {
        trafficJob?.cancel()
        trafficJob = null
    }
}
