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
import com.example.vpn.SplitMode
import com.example.vpn.TransportMode
import com.example.vpn.VpnConfig
import com.example.vpn.VpnLogEntry
import com.example.vpn.VpnMode
import com.example.vpn.VpnRuntimeState
import com.example.vpn.VpnTelemetry
import kotlinx.coroutines.Dispatchers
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

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _probingIds = MutableStateFlow<Set<Long>>(emptySet())
    val probingIds: StateFlow<Set<Long>> = _probingIds.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _feedback = MutableStateFlow<FeedbackBanner?>(null)
    val feedback: StateFlow<FeedbackBanner?> = _feedback.asStateFlow()

    init {
        viewModelScope.launch {
            serverRepo.ensureSeeded()
        }
        loadInstalledApps()
    }

    fun clearFeedback() {
        _feedback.value = null
    }

    fun buildCurrentVpnConfig(): VpnConfig? {
        val profile = selectedProfile.value ?: return null
        val prefs = settings.value
        val effectiveTransport = if (profile.mode == VpnMode.DNS_SHIELD) {
            if (prefs.preferredTransport == TransportMode.DOH_HTTPS && profile.dohUrl.isBlank()) {
                TransportMode.UDP_53_RAW
            } else {
                prefs.preferredTransport
            }
        } else {
            if (prefs.preferredTransport == TransportMode.DOH_HTTPS) {
                TransportMode.UDP_53_DNS_FRAMED
            } else {
                prefs.preferredTransport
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
            blockTrackers = prefs.blockTrackers,
            splitMode = prefs.splitMode,
            splitPackages = prefs.splitPackages,
        )
    }

    fun startVpnConnection() {
        val config = buildCurrentVpnConfig() ?: return
        Mask53VpnService.connect(app, config)
    }

    fun stopVpnConnection() {
        Mask53VpnService.disconnect(app)
    }

    fun selectProfile(profile: ServerProfileEntity) {
        viewModelScope.launch {
            prefsRepo.selectProfile(profile.id)
            if (profile.mode == VpnMode.FULL_TUNNEL_UDP53 &&
                settings.value.preferredTransport == TransportMode.DOH_HTTPS
            ) {
                prefsRepo.setPreferredTransport(TransportMode.UDP_53_DNS_FRAMED)
            }
            VpnRuntimeState.log(LogLevel.INFO, "CFG", "Perfil ativo: ${profile.name} (${profile.host}:${profile.port})")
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
                _feedback.value = FeedbackBanner("${profile.name}: ${ms} ms (UDP:${profile.port})", false)
            }.onFailure { err ->
                _feedback.value = FeedbackBanner("${profile.name}: ${err.message ?: "sem resposta"}", true)
            }
            _probingIds.value = _probingIds.value - profile.id
        }
    }

    fun probeAllProfiles() {
        val current = profiles.value
        current.forEach { profile ->
            probeProfile(profile)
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
                countryCode = "CU",
                location = if (mode == VpnMode.FULL_TUNNEL_UDP53) "Gateway customizado UDP:$cleanPort" else "Resolver DNS customizado",
                host = cleanHost,
                port = cleanPort,
                dohUrl = dohUrl.trim(),
                modeName = mode.name,
                transportName = transport.name,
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

    fun discoverLeapProvider(domain: String) {
        if (_isDiscovering.value) return
        viewModelScope.launch {
            _isDiscovering.value = true
            VpnRuntimeState.log(LogLevel.INFO, "LEAP", "Consultando EIP Bitmask em $domain…")
            val result = serverRepo.discoverLeapProvider(domain)
            result.onSuccess { discovery ->
                val count = discovery.gateways.size
                _feedback.value = FeedbackBanner(
                    "${discovery.providerName}: $count gateway(s) importado(s).",
                    false,
                )
                VpnRuntimeState.log(
                    LogLevel.SUCCESS,
                    "LEAP",
                    "Importados $count gateways de ${discovery.domain} (${discovery.gateways.count { it.supportsUdp53 }} com UDP:53)"
                )
                discovery.gateways.firstOrNull { it.supportsUdp53 }?.let {
                    // Leave selection to user or highlight
                }
            }.onFailure { err ->
                _feedback.value = FeedbackBanner(err.message ?: "Falha na descoberta LEAP", true)
                VpnRuntimeState.log(LogLevel.ERROR, "LEAP", err.message ?: "Falha ao consultar $domain")
            }
            _isDiscovering.value = false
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
