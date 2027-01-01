package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ServerProfileEntity
import com.example.ui.theme.Mask53ThemeTokens
import com.example.vpn.CountryUtils
import com.example.vpn.TransportMode
import com.example.vpn.VpnMode

private enum class ServerFilter(val label: String) {
    ALL("Todos"),
    UDP53("UDP:53"),
    COUNTRIES("Países"),
    BITMASK("Bitmask"),
    DNS("Só DNS"),
}

@Composable
fun ServersScreen(
    profiles: List<ServerProfileEntity>,
    selectedProfileId: Long?,
    probingIds: Set<Long>,
    isDiscovering: Boolean,
    isRefreshingCountries: Boolean,
    onSelectProfile: (ServerProfileEntity) -> Unit,
    onProbeProfile: (ServerProfileEntity) -> Unit,
    onRefreshCountries: () -> Unit,
    onDiscoverLeap: (String) -> Unit,
    onImportOvpn: (name: String, ovpnText: String) -> Unit,
    onAddCustomServer: (
        name: String,
        host: String,
        port: Int,
        mode: VpnMode,
        transport: TransportMode,
        psk: String,
        dohUrl: String,
    ) -> Unit,
    onDeleteProfile: (ServerProfileEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = Mask53ThemeTokens.status
    var leapDomain by remember { mutableStateOf("riseup.net") }
    var activeFilter by remember { mutableStateOf(ServerFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filteredProfiles = remember(profiles, activeFilter) {
        when (activeFilter) {
            ServerFilter.ALL -> profiles
            ServerFilter.UDP53 -> profiles.filter { it.supportsUdp53 }
            ServerFilter.COUNTRIES -> profiles.filter { it.source == "VPNGATE" || it.source == "CUSTOM" && it.isFullVpn }
            ServerFilter.BITMASK -> profiles.filter { it.isLeapDiscovered }
            ServerFilter.DNS -> profiles.filter { it.mode == VpnMode.DNS_SHIELD }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Países & Servidores",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "OpenVPN 3 real: Bitmask UDP:53 + VPN Gate global",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onRefreshCountries,
                        enabled = !isRefreshingCountries,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("refresh_countries_button"),
                    ) {
                        if (isRefreshingCountries) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Países", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Bitmask / LEAP Real OpenVPN3 UDP:53 Bootstrap Card
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.TravelExplore,
                                contentDescription = null,
                                tint = statusColors.connected,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Bitmask / Riseup (UDP porta 53)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Baixa CA, certificado TLS real (/3/cert) e gateways OpenVPN 3 em UDP:53",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = leapDomain,
                                onValueChange = { leapDomain = it },
                                placeholder = { Text("riseup.net") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("leap_domain_input"),
                            )
                            Button(
                                onClick = {
                                    onDiscoverLeap(leapDomain.trim().ifBlank { "riseup.net" })
                                },
                                enabled = !isDiscovering,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = statusColors.connected,
                                    contentColor = MaterialTheme.colorScheme.background,
                                ),
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("leap_discover_button"),
                            ) {
                                if (isDiscovering) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.background,
                                        modifier = Modifier.size(18.dp),
                                    )
                                } else {
                                    Text("Carregar")
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("riseup.net", "calyx.net").forEach { preset ->
                                AssistChip(
                                    onClick = {
                                        leapDomain = preset
                                        onDiscoverLeap(preset)
                                    },
                                    label = {
                                        Text(
                                            text = preset,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Filter Chips
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    ServerFilter.entries.forEach { f ->
                        FilterChip(
                            selected = activeFilter == f,
                            onClick = { activeFilter = f },
                            label = { Text(f.label, maxLines = 1) },
                            modifier = Modifier.testTag("server_filter_${f.name.lowercase()}"),
                        )
                    }
                }
            }

            if (filteredProfiles.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Nenhum servidor neste filtro",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Toque em 'Países' para baixar servidores ao vivo ou em '+' para importar um arquivo .ovpn.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(filteredProfiles, key = { it.id }) { profile ->
                    ServerProfileCard(
                        profile = profile,
                        isSelected = profile.id == selectedProfileId,
                        isProbing = probingIds.contains(profile.id),
                        onSelect = { onSelectProfile(profile) },
                        onProbe = { onProbeProfile(profile) },
                        onDelete = if (!profile.isBuiltIn) ({ onDeleteProfile(profile) }) else null,
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = statusColors.connected,
            contentColor = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("add_server_fab"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = stringResource(R.string.cd_add_server),
            )
        }
    }

    if (showAddDialog) {
        AddOrImportDialog(
            onDismiss = { showAddDialog = false },
            onImportOvpn = { name, ovpn ->
                onImportOvpn(name, ovpn)
                showAddDialog = false
            },
            onSaveCustom = { name, host, port, mode, transport, psk, dohUrl ->
                onAddCustomServer(name, host, port, mode, transport, psk, dohUrl)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun ServerProfileCard(
    profile: ServerProfileEntity,
    isSelected: Boolean,
    isProbing: Boolean,
    onSelect: () -> Unit,
    onProbe: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val statusColors = Mask53ThemeTokens.status
    val borderColor = if (isSelected) statusColors.connected else MaterialTheme.colorScheme.outlineVariant

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) statusColors.connectedSoft.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("server_card_${profile.id}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (profile.isFullVpn) statusColors.connectedSoft else statusColors.protocolAccentSoft
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = CountryUtils.flagEmoji(profile.countryCode),
                    fontSize = 22.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isSelected) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Selecionado",
                            tint = statusColors.connected,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = profile.location,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (profile.supportsUdp53) {
                        MiniBadge(
                            text = "UDP:53",
                            fg = statusColors.protocolAccent,
                            bg = statusColors.protocolAccentSoft,
                        )
                    }
                    when {
                        profile.isLeapDiscovered -> MiniBadge(
                            text = "BITMASK",
                            fg = statusColors.connected,
                            bg = statusColors.connectedSoft,
                        )
                        profile.source == "VPNGATE" -> MiniBadge(
                            text = "OPENVPN 3",
                            fg = statusColors.connected,
                            bg = statusColors.connectedSoft,
                        )
                        profile.mode == VpnMode.DNS_SHIELD -> MiniBadge(
                            text = "SÓ DNS",
                            fg = statusColors.connecting,
                            bg = statusColors.connectingSoft,
                        )
                    }
                    val latMs = profile.lastLatencyMs
                    when {
                        latMs != null -> MiniBadge(
                            text = "${latMs} ms",
                            fg = when {
                                latMs < 80L -> statusColors.connected
                                latMs < 180L -> statusColors.connecting
                                else -> statusColors.danger
                            },
                            bg = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        profile.lastError != null -> MiniBadge(
                            text = "Off",
                            fg = statusColors.danger,
                            bg = statusColors.dangerSoft,
                        )
                    }
                }
            }

            IconButton(
                onClick = onProbe,
                enabled = !isProbing,
                modifier = Modifier.testTag("probe_server_${profile.id}"),
            ) {
                if (isProbing) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(
                        imageVector = Icons.Outlined.NetworkCheck,
                        contentDescription = stringResource(R.string.cd_test_latency),
                        tint = statusColors.protocolAccent,
                    )
                }
            }
            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_server_${profile.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_server),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniBadge(
    text: String,
    fg: androidx.compose.ui.graphics.Color,
    bg: androidx.compose.ui.graphics.Color,
) {
    Surface(shape = RoundedCornerShape(6.dp), color = bg) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun AddOrImportDialog(
    onDismiss: () -> Unit,
    onImportOvpn: (name: String, ovpnText: String) -> Unit,
    onSaveCustom: (
        name: String,
        host: String,
        port: Int,
        mode: VpnMode,
        transport: TransportMode,
        psk: String,
        dohUrl: String,
    ) -> Unit,
) {
    var importTab by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var ovpnText by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("53") }
    var psk by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Dns, contentDescription = null) },
        title = { Text("Adicionar VPN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = importTab,
                        onClick = { importTab = true },
                        label = { Text("Importar .ovpn") },
                    )
                    FilterChip(
                        selected = !importTab,
                        onClick = { importTab = false },
                        label = { Text("DNS / M5") },
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do perfil") },
                    placeholder = { Text("Meu Servidor UDP:53") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_name_input"),
                )

                if (importTab) {
                    OutlinedTextField(
                        value = ovpnText,
                        onValueChange = { ovpnText = it },
                        label = { Text("Conteúdo do arquivo .ovpn") },
                        placeholder = { Text("client\ndev tun\nproto udp\nremote ip 53\n...") },
                        minLines = 4,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("dialog_ovpn_input"),
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it },
                            label = { Text("Host ou IP") },
                            placeholder = { Text("1.1.1.1") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("dialog_host_input"),
                        )
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                            label = { Text("Porta") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(88.dp).testTag("dialog_port_input"),
                        )
                    }
                    OutlinedTextField(
                        value = psk,
                        onValueChange = { psk = it },
                        label = { Text("Chave PSK (opcional para túnel M5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (importTab) {
                        onImportOvpn(name, ovpnText)
                    } else {
                        val port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 53
                        val mode = if (psk.isNotBlank()) VpnMode.FULL_TUNNEL_UDP53 else VpnMode.DNS_SHIELD
                        onSaveCustom(name, host, port, mode, TransportMode.UDP_53_RAW, psk, "")
                    }
                },
                enabled = if (importTab) ovpnText.isNotBlank() else host.isNotBlank(),
                modifier = Modifier.testTag("dialog_save_server_button"),
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
