package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Speed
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
import com.example.R
import com.example.data.ServerProfileEntity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.Mask53ThemeTokens
import com.example.vpn.TransportMode
import com.example.vpn.VpnMode

@Composable
fun ServersScreen(
    profiles: List<ServerProfileEntity>,
    selectedProfileId: Long?,
    probingIds: Set<Long>,
    isDiscovering: Boolean,
    onSelectProfile: (ServerProfileEntity) -> Unit,
    onProbeProfile: (ServerProfileEntity) -> Unit,
    onProbeAll: () -> Unit,
    onDiscoverLeap: (String) -> Unit,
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
    var leapDomain by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val dnsProfiles = remember(profiles) { profiles.filter { it.mode == VpnMode.DNS_SHIELD } }
    val tunnelProfiles = remember(profiles) { profiles.filter { it.mode == VpnMode.FULL_TUNNEL_UDP53 } }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                            text = "Servidores & Provedores",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Resolvers UDP:53 reais e descoberta Bitmask/LEAP",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onProbeAll,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("probe_all_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Speed,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Ping", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Bitmask / LEAP Provider Discovery Card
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
                                tint = statusColors.protocolAccent,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Provedor Bitmask / LEAP",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Busca real de gateways em /provider.json e /3/config/eip-service.json",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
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
                                    val target = leapDomain.trim().ifBlank { "riseup.net" }
                                    onDiscoverLeap(target)
                                },
                                enabled = !isDiscovering,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = statusColors.protocolAccent,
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
                                    Text("Buscar")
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
                                    modifier = Modifier.testTag("leap_preset_${preset.substringBefore('.')}"),
                                )
                            }
                        }
                    }
                }
            }

            // Section: DNS Shield presets (immediate working UDP:53 / DoH)
            if (dnsProfiles.isNotEmpty()) {
                item {
                    SectionLabel(
                        title = "ESCUDO DNS (PROTEÇÃO IMEDIATA)",
                        count = dnsProfiles.size,
                    )
                }
                items(dnsProfiles, key = { it.id }) { profile ->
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

            // Section: Full Tunnel UDP:53 gateways
            item {
                SectionLabel(
                    title = "GATEWAYS TÚNEL UDP:53",
                    count = tunnelProfiles.size,
                )
            }
            if (tunnelProfiles.isEmpty()) {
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
                                text = "Nenhum gateway UDP:53 customizado ainda",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Busque um provedor Bitmask/LEAP acima ou toque em + para adicionar seu servidor UDP porta 53.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(tunnelProfiles, key = { it.id }) { profile ->
                    ServerProfileCard(
                        profile = profile,
                        isSelected = profile.id == selectedProfileId,
                        isProbing = probingIds.contains(profile.id),
                        onSelect = { onSelectProfile(profile) },
                        onProbe = { onProbeProfile(profile) },
                        onDelete = { onDeleteProfile(profile) },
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
        AddServerDialog(
            onDismiss = { showAddDialog = false },
            onSave = { name, host, port, mode, transport, psk, dohUrl ->
                onAddCustomServer(name, host, port, mode, transport, psk, dohUrl)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun SectionLabel(title: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 4.dp, end = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (profile.mode == VpnMode.FULL_TUNNEL_UDP53) {
                            statusColors.connectedSoft
                        } else {
                            statusColors.protocolAccentSoft
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = profile.countryCode.take(2),
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = if (profile.mode == VpnMode.FULL_TUNNEL_UDP53) {
                        statusColors.connected
                    } else {
                        statusColors.protocolAccent
                    },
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
                    text = "${profile.host}:${profile.port} • ${profile.location}",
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
                    if (profile.isLeapDiscovered) {
                        MiniBadge(
                            text = "LEAP/EIP",
                            fg = statusColors.connected,
                            bg = statusColors.connectedSoft,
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
                            text = "Sem resposta",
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
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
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
private fun AddServerDialog(
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        host: String,
        port: Int,
        mode: VpnMode,
        transport: TransportMode,
        psk: String,
        dohUrl: String,
    ) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("53") }
    var mode by remember { mutableStateOf(VpnMode.FULL_TUNNEL_UDP53) }
    var transport by remember { mutableStateOf(TransportMode.UDP_53_DNS_FRAMED) }
    var psk by remember { mutableStateOf("") }
    var dohUrl by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Dns, contentDescription = null) },
        title = { Text("Novo servidor / UDP:53") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VpnMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = {
                                mode = m
                                if (m == VpnMode.FULL_TUNNEL_UDP53 && transport == TransportMode.DOH_HTTPS) {
                                    transport = TransportMode.UDP_53_DNS_FRAMED
                                }
                            },
                            label = { Text(m.labelPt, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do perfil") },
                    placeholder = { Text("Meu Gateway BR") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_name_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host ou IP") },
                        placeholder = { Text("198.51.100.10") },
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
                if (mode == VpnMode.FULL_TUNNEL_UDP53) {
                    OutlinedTextField(
                        value = psk,
                        onValueChange = { psk = it },
                        label = { Text("Chave PSK AES-256-GCM (opcional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedTextField(
                        value = dohUrl,
                        onValueChange = { dohUrl = it },
                        label = { Text("URL DoH (opcional)") },
                        placeholder = { Text("https://dns.exemplo/dns-query") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 53
                    onSave(name, host, port, mode, transport, psk, dohUrl)
                },
                enabled = host.isNotBlank(),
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
