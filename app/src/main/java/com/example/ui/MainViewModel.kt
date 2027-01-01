package com.example.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.Mask53Application
import com.example.data.ServerProfileEntity
import com.example.data.UserSettings
import com.example.vpn.ConnectionState
import com.example.vpn.LogLevel
import com.example.vpn.Mask53VpnService
import com.example.vpn.OpenVpnEngineManager
import com.example.vpn.PublicIpChecker
import com.example.vpn.PublicIpInfo
import com.example.vpn.SplitMode
import com.example.vpn.TransportMode
import com.example.vpn.VpnConfig
import com.example.vpn.VpnLogEntry
import com.example.vpn.VpnMode
import com.example.vpn.VpnRuntimeState
import com.example.vpn.VpnTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
)

data class FeedbackBanner(
    val message: String,
    val isError: Boolean,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as Mask53Application
    private val serverRepo = app.container.serverRepository
    private val prefsRepo = app.container.preferencesRepository

    val connectionState: StateFlow<ConnectionState> = VpnRuntimeState.connectionState
    val telemetry: StateFlow<VpnTelemetry> = VpnRuntimeState.telemetry
    val logs: StateFlow<List<VpnLogEntry>> = VpnRuntimeState.logs
    val alwaysOnActive: StateFlow<Boolean> = VpnRuntimeState.alwaysOnActive

    val profiles: StateFlow<List<ServerProfileEntity>> = serverRepo.allProfiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<UserSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val selectedProfile: StateFlow<ServerProfileEntity?> = combine(profiles, settings) { list, prefs ->
        list.firstOrNull { it.id == prefs.selectedProfileId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _publicIp = MutableStateFlow<PublicIpInfo?>(null)
    val publicIp: StateFlow<PublicIpInfo?> = _publicIp.asStateFlow()

    private val _ipLoading = MutableStateFlow(false)
    val ipLoading: StateFlow<Boolean> = _ipLoading.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _probingIds = MutableStateFlow<Set<Long>>(emptySet())
    val probingIds: StateFlow<Set<Long>> = _probingIds.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _isRefreshingCountries = MutableStateFlow(false)
    val isRefreshingCountries: StateFlow<Boolean> = _isRefreshingCountries.asStateFlow()

    private val _feedback = MutableStateFlow<FeedbackBanner?>(null)
    val feedback: StateFlow<FeedbackBanner?> = _feedback.asStateFlow()

    init {
        viewModelScope.launch {
            serverRepo.ensureSeeded()
            // Auto-fetch real Bitmask/Riseup UDP:53 + VPNGate country servers on first launch
            if (!serverRepo.hasFullVpnServers()) {
                refreshCountryServers(silent = true)
                discoverLeapProvider("riseup.net", silent = true)
            }
        }
        refreshPublicIp()
        loadInstalledApps()

        // Automatically re-check real public IP when VPN transitions to Connected or Disconnected
        viewModelScope.launch {
            var lastWasConnected = false
            connectionState.collect { state ->
                val isConnected = state is ConnectionState.Connected
                if (isConnected != lastWasConnected) {
                    lastWasConnected = isConnected
                    delay(1800L)
                    refreshPublicIp()
                }
            }
        }
    }

    fun clearFeedback() {
        _feedback.value = null
    }

    fun refreshPublicIp() {
        if (_ipLoading.value) return
        viewModelScope.launch {
            _ipLoading.value = true
            PublicIpChecker.fetchPublicIp()
                .onSuccess { info ->
                    _publicIp.value = info
                }
                .onFailure { err ->
                    VpnRuntimeState.log(LogLevel.WARN, "IP", "Falha ao verificar IP público: ${err.message}")
                }
            _ipLoading.value = false
        }
    }

    fun buildCurrentVpnConfig(): VpnConfig? {
        val profile = selectedProfile.value ?: return null
        val prefs = settings.value
        val effectiveTransport = when (profile.mode) {
            VpnMode.OPENVPN_FULL -> if (profile.protocol.equals("udp", ignoreCase = true)) {
                TransportMode.UDP_53_RAW
            } else {
                TransportMode.TCP_443
            }
            VpnMode.DNS_SHIELD -> {
                if (prefs.preferredTransport == TransportMode.DOH_HTTPS && profile.dohUrl.isBlank()) {
                    TransportMode.UDP_53_RAW
                } else {
                    prefs.preferredTransport
                }
            }
            VpnMode.FULL_TUNNEL_UDP53 -> {
                if (prefs.preferredTransport == TransportMode.DOH_HTTPS ||
                    prefs.preferredTransport == TransportMode.TCP_443
                ) {
                    TransportMode.UDP_53_DNS_FRAMED
                } else {
                    prefs.preferredTransport
                }
            }
        }
        return VpnConfig(
            profileId = profile.id,
            profileName = profile.name,
            mode = profile.mode,
            transport = effectiveTransport,
            host = profile.host,
            port = profile.port,
            psk = profile.psk,
            dohUrl = profile.dohUrl.ifBlank { "https://cloudflare-dns.com/dns-query" },
            ovpnConfig = profile.ovpnConfig,
            blockTrackers = prefs.blockTrackers,
            splitMode = prefs.splitMode,
            splitPackages = prefs.splitPackages,
        )
    }

    fun startVpnConnection() {
        val profile = selectedProfile.value ?: run {
            _feedback.value = FeedbackBanner("Selecione um servidor primeiro.", true)
            return
        }
        if (profile.isFullVpn) {
            // Stop DNS Shield service if it happens to be running
            Mask53VpnService.disconnect(app)
            val transport = if (profile.protocol.equals("udp", ignoreCase = true)) {
                if (profile.port == 53) TransportMode.UDP_53_RAW else TransportMode.UDP_53_DNS_FRAMED
            } else {
                TransportMode.TCP_443
            }
            OpenVpnEngineManager.connect(
                profileName = profile.name,
                endpoint = "${profile.host}:${profile.port} (${profile.protocol.uppercase()})",
                ovpnConfig = profile.ovpnConfig,
                transport = transport,
            )
        } else {
            OpenVpnEngineManager.disconnect()
            val config = buildCurrentVpnConfig() ?: return
            Mask53VpnService.connect(app, config)
        }
    }

    fun stopVpnConnection() {
        OpenVpnEngineManager.disconnect()
        Mask53VpnService.disconnect(app)
    }

    fun selectProfile(profile: ServerProfileEntity) {
        viewModelScope.launch {
            prefsRepo.selectProfile(profile.id)
            VpnRuntimeState.log(
                LogLevel.INFO,
                "CFG",
                "Perfil ativo: ${profile.name} (${profile.host}:${profile.port} • ${profile.mode.labelPt})"
            )
        }
    }

    fun selectTransport(transport: TransportMode) {
        viewModelScope.launch {
            prefsRepo.setPreferredTransport(transport)
            VpnRuntimeState.log(LogLevel.INFO, "CFG", "Transporte alterado para ${transport.labelPt}")
        }
    }

    fun toggleBlockTrackers(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBlockTrackers(enabled)
        }
    }

    fun toggleDarkTheme() {
        viewModelScope.launch {
            prefsRepo.setDarkTheme(!settings.value.darkTheme)
        }
    }

    fun setSplitMode(mode: SplitMode) {
        viewModelScope.launch {
            prefsRepo.setSplitMode(mode)
        }
    }

    fun toggleSplitPackage(pkg: String) {
        viewModelScope.launch {
            prefsRepo.toggleSplitPackage(pkg)
        }
    }

    fun clearSplitPackages() {
        viewModelScope.launch {
            prefsRepo.clearSplitPackages()
        }
    }

    fun probeProfile(profile: ServerProfileEntity) {
        if (_probingIds.value.contains(profile.id)) return
        viewModelScope.launch {
            _probingIds.value = _probingIds.value + profile.id
            val result = serverRepo.probeProfile(profile)
            result.onSuccess { ms ->
                _feedback.value = FeedbackBanner("${profile.name}: ${ms} ms", false)
            }.onFailure { err ->
                _feedback.value = FeedbackBanner("${profile.name}: ${err.message ?: "sem resposta"}", true)
            }
            _probingIds.value = _probingIds.value - profile.id
        }
    }

    fun probeAllProfiles() {
        profiles.value.take(12).forEach { profile ->
            probeProfile(profile)
        }
    }

    fun refreshCountryServers(silent: Boolean = false) {
        if (_isRefreshingCountries.value) return
        viewModelScope.launch {
            _isRefreshingCountries.value = true
            VpnRuntimeState.log(LogLevel.INFO, "PAÍSES", "Buscando servidores OpenVPN públicos (VPN Gate)…")
            serverRepo.refreshVpnGateCountries(maxServers = 40)
                .onSuccess { count ->
                    VpnRuntimeState.log(LogLevel.SUCCESS, "PAÍSES", "$count servidores de vários países carregados.")
                    if (!silent) {
                        _feedback.value = FeedbackBanner("$count servidores de países atualizados!", false)
                    }
                }
                .onFailure { err ->
                    VpnRuntimeState.log(LogLevel.WARN, "PAÍSES", "Falha ao atualizar países: ${err.message}")
                    if (!silent) {
                        _feedback.value = FeedbackBanner(err.message ?: "Falha ao buscar países", true)
                    }
                }
            _isRefreshingCountries.value = false
        }
    }

    fun discoverLeapProvider(domain: String, silent: Boolean = false) {
        if (_isDiscovering.value) return
        viewModelScope.launch {
            _isDiscovering.value = true
            VpnRuntimeState.log(LogLevel.INFO, "LEAP", "Baixando CA, certificado e gateways UDP:53 de $domain…")
            val result = serverRepo.discoverLeapProvider(domain)
            result.onSuccess { discovery ->
                val count = discovery.gateways.size
                val udp53Count = discovery.gateways.count { it.supportsUdp53 }
                val certStatus = if (discovery.hasClientCertificate) "OpenVPN 3 pronto!" else "sem cert"
                val msg = "${discovery.providerName}: $count gateways ($udp53Count UDP:53) • $certStatus"
                VpnRuntimeState.log(LogLevel.SUCCESS, "LEAP", msg)
                if (!silent) {
                    _feedback.value = FeedbackBanner(msg, false)
                }
                // Automatically select a UDP:53 LEAP gateway if none selected yet
                if (silent && discovery.hasClientCertificate) {
                    discovery.gateways.firstOrNull { it.supportsUdp53 }?.let { gw ->
                        // Find its inserted row by collecting current profiles later, or let list order float it to top
                        VpnRuntimeState.log(LogLevel.INFO, "LEAP", "Recomendado: ${gw.name} (${gw.host}:53)")
                    }
                }
            }.onFailure { err ->
                VpnRuntimeState.log(LogLevel.ERROR, "LEAP", err.message ?: "Falha ao consultar $domain")
                if (!silent) {
                    _feedback.value = FeedbackBanner(err.message ?: "Falha na descoberta LEAP", true)
                }
            }
            _isDiscovering.value = false
        }
    }

    fun importOvpnProfile(name: String, ovpnText: String) {
        val trimmed = ovpnText.trim()
        if (!trimmed.contains("remote ")) {
            _feedback.value = FeedbackBanner("Arquivo .ovpn inválido: diretiva 'remote' ausente.", true)
            return
        }
        viewModelScope.launch {
            var host = "servidor.ovpn"
            var port = 53
            var proto = "udp"
            for (rawLine in trimmed.lineSequence()) {
                val line = rawLine.trim()
                if (line.startsWith("proto ")) proto = line.removePrefix("proto ").trim().take(3).lowercase()
                if (line.startsWith("remote ")) {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 2) host = parts[1]
                    if (parts.size >= 3) port = parts[2].toIntOrNull() ?: port
                }
            }
            val entity = ServerProfileEntity(
                name = name.trim().ifBlank { "OpenVPN $host" },
                providerDomain = host,
                countryCode = "GL",
                location = "Importado .ovpn • $proto:$port",
                host = host,
                port = port,
                modeName = VpnMode.OPENVPN_FULL.name,
                transportName = if (proto == "udp") TransportMode.UDP_53_RAW.name else TransportMode.TCP_443.name,
                protocol = proto,
                ovpnConfig = trimmed,
                source = "CUSTOM",
                supportsUdp53 = proto == "udp" && port == 53,
                isBuiltIn = false,
            )
            val id = serverRepo.addProfile(entity)
            prefsRepo.selectProfile(id)
            _feedback.value = FeedbackBanner("Perfil '${entity.name}' importado!", false)
            VpnRuntimeState.log(LogLevel.SUCCESS, "OVPN", "Importado ${entity.name} ($host:$port/$proto)")
        }
    }

    fun addCustomServer(
        name: String,
        host: String,
        port: Int,
        mode: VpnMode,
        transport: TransportMode,
        psk: String,
        dohUrl: String,
    ) {
        viewModelScope.launch {
            val cleanHost = host.trim()
            val cleanPort = port.coerceIn(1, 65535)
            val entity = ServerProfileEntity(
                name = name.trim().ifBlank { "$cleanHost:$cleanPort" },
                providerDomain = cleanHost,
                countryCode = "GL",
                location = if (mode == VpnMode.FULL_TUNNEL_UDP53) "Gateway customizado UDP:$cleanPort" else "Só DNS customizado",
                host = cleanHost,
                port = cleanPort,
                dohUrl = dohUrl.trim(),
                modeName = mode.name,
                transportName = transport.name,
                source = "CUSTOM",
                psk = psk.trim(),
                supportsUdp53 = cleanPort == 53,
                isBuiltIn = false,
            )
            val newId = serverRepo.addProfile(entity)
            prefsRepo.selectProfile(newId)
            _feedback.value = FeedbackBanner("Perfil '${entity.name}' salvo.", false)
            VpnRuntimeState.log(LogLevel.INFO, "SRV", "Adicionado ${entity.name} ($cleanHost:$cleanPort)")
        }
    }

    fun deleteProfile(profile: ServerProfileEntity) {
        viewModelScope.launch {
            serverRepo.deleteProfile(profile.id)
            _feedback.value = FeedbackBanner("Removido: ${profile.name}", false)
        }
    }

    fun clearLogs() {
        VpnRuntimeState.clearLogs()
    }

    private fun loadInstalledApps() {
        viewModelScope.launch {
            _appsLoading.value = true
            val list = withContext(Dispatchers.IO) {
                val pm = app.packageManager
                val selfPkg = app.packageName
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                resolved
                    .mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        if (pkg == selfPkg) return@mapNotNull null
                        val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
                        val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                        InstalledAppItem(packageName = pkg, label = label, icon = icon)
                    }
                    .distinctBy { it.packageName }
                    .sortedBy { it.label.lowercase() }
            }
            _installedApps.value = list
            _appsLoading.value = false
        }
    }
}
