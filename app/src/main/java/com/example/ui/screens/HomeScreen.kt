package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ServerProfileEntity
import com.example.data.UserSettings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.Mask53ThemeTokens
import com.example.vpn.ConnectionState
import com.example.vpn.CountryUtils
import com.example.vpn.Mask53VpnService
import com.example.vpn.PublicIpInfo
import com.example.vpn.TransportMode
import com.example.vpn.VpnMode
import com.example.vpn.VpnTelemetry
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    connectionState: ConnectionState,
    telemetry: VpnTelemetry,
    selectedProfile: ServerProfileEntity?,
    settings: UserSettings,
    publicIp: PublicIpInfo?,
    ipLoading: Boolean,
    alwaysOnActive: Boolean,
    onToggleVpn: () -> Unit,
    onRefreshIp: () -> Unit,
    onSelectTransport: (TransportMode) -> Unit,
    onToggleBlockTrackers: (Boolean) -> Unit,
    onToggleTheme: () -> Unit,
    onOpenServers: () -> Unit,
    onProbeSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = Mask53ThemeTokens.status
    val accentColor = when (connectionState) {
        is ConnectionState.Connected -> {
            if (connectionState.mode == VpnMode.OPENVPN_FULL) statusColors.connected else statusColors.protocolAccent
        }
        is ConnectionState.Connecting -> statusColors.connecting
        is ConnectionState.Error -> statusColors.danger
        ConnectionState.Disconnected -> MaterialTheme.colorScheme.outline
    }
    val softGlowColor = when (connectionState) {
        is ConnectionState.Connected -> {
            if (connectionState.mode == VpnMode.OPENVPN_FULL) statusColors.connectedSoft else statusColors.protocolAccentSoft
        }
        is ConnectionState.Connecting -> statusColors.connectingSoft
        is ConnectionState.Error -> statusColors.dangerSoft
        ConnectionState.Disconnected -> MaterialTheme.colorScheme.surfaceVariant
    }

    var elapsedSec by remember { mutableLongStateOf(0L) }
    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Connected) {
            while (true) {
                elapsedSec = ((System.currentTimeMillis() - connectionState.connectedAtMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedSec = 0L
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val previewPainter = if (LocalInspectionMode.current) {
            painterResource(R.drawable.img_network_grid_1798778555074)
        } else {
            null
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
        ) {
            AsyncImage(
                model = R.drawable.img_network_grid_1798778555074,
                contentDescription = stringResource(R.string.cd_network_backdrop),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                alpha = if (settings.darkTheme) 0.42f else 0.08f,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                                MaterialTheme.colorScheme.background,
                            )
                        )
                    )
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter),
        ) {
            // Top bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(statusColors.connectedSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = statusColors.connected,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Mask53",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "OPENVPN 3 • BITMASK UDP:53",
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColors.protocolAccent,
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("theme_toggle_button"),
                    ) {
                        Icon(
                            imageVector = if (settings.darkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                            contentDescription = "Alternar tema",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Centerpiece shield/power hero
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                ) {
                    PowerShieldOrb(
                        connectionState = connectionState,
                        accentColor = accentColor,
                        softColor = softGlowColor,
                        onClick = onToggleVpn,
                    )

                    Spacer(Modifier.height(14.dp))

                    AnimatedContent(
                        targetState = connectionState,
                        label = "vpn_status_label",
                    ) { state ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val titleText = when (state) {
                                is ConnectionState.Connected -> when (state.mode) {
                                    VpnMode.OPENVPN_FULL -> "VPN CONECTADA"
                                    VpnMode.FULL_TUNNEL_UDP53 -> "TÚNEL M5 ATIVO"
                                    VpnMode.DNS_SHIELD -> "SÓ DNS ATIVO"
                                }
                                is ConnectionState.Connecting -> "ESTABELECENDO…"
                                is ConnectionState.Error -> state.title.uppercase()
                                ConnectionState.Disconnected -> "DESCONECTADO"
                            }
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.headlineMedium,
                                color = if (state is ConnectionState.Disconnected) {
                                    MaterialTheme.colorScheme.onBackground
                                } else {
                                    accentColor
                                },
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(4.dp))
                            val subtitleText = when (state) {
                                is ConnectionState.Connected -> "${state.profileName} • ${formatDuration(elapsedSec)}"
                                is ConnectionState.Connecting -> state.detail
                                is ConnectionState.Error -> state.message
                                ConnectionState.Disconnected -> {
                                    if (selectedProfile?.isFullVpn == true) {
                                        "Pronto para túnel OpenVPN 3 em ${CountryUtils.countryNamePt(selectedProfile.countryCode, selectedProfile.name)}"
                                    } else {
                                        "Escolha um país em Servidores para mudar seu IP"
                                    }
                                }
                            }
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }

                    if (alwaysOnActive && connectionState is ConnectionState.Connected) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = statusColors.protocolAccentSoft,
                        ) {
                            Text(
                                text = "ALWAYS-ON ATIVO",
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColors.protocolAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            // REAL Public IP & Country Verification Card
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (connectionState is ConnectionState.Connected && connectionState.mode == VpnMode.OPENVPN_FULL) {
                            statusColors.connected.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("public_ip_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = publicIp?.let { CountryUtils.flagEmoji(it.countryCode) } ?: "🌐",
                            fontSize = 26.sp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (connectionState is ConnectionState.Connected && connectionState.mode == VpnMode.OPENVPN_FULL) {
                                    "IP PÚBLICO ATUAL (VERIFICADO)"
                                } else {
                                    "SEU IP PÚBLICO REAL"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = publicIp?.ip ?: if (ipLoading) "Consultando…" else "Toque em atualizar",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            if (publicIp != null) {
                                val loc = buildString {
                                    append(publicIp.countryName)
                                    if (publicIp.city.isNotBlank()) append(" • ${publicIp.city}")
                                }
                                Text(
                                    text = loc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(
                            onClick = onRefreshIp,
                            enabled = !ipLoading,
                            modifier = Modifier.testTag("refresh_ip_button"),
                        ) {
                            if (ipLoading) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Atualizar IP público",
                                    tint = statusColors.protocolAccent,
                                )
                            }
                        }
                    }
                }
            }

            // Active Server / Country Selector Card
            item {
                val activeProfile = selectedProfile
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    onClick = onOpenServers,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("active_server_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (activeProfile?.isFullVpn == true) {
                                        statusColors.connectedSoft
                                    } else {
                                        statusColors.protocolAccentSoft
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = activeProfile?.let { CountryUtils.flagEmoji(it.countryCode) } ?: "🌍",
                                fontSize = 24.sp,
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = activeProfile?.name ?: "Escolher país / servidor",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (activeProfile?.isFullVpn == true) {
                                        statusColors.connectedSoft
                                    } else {
                                        statusColors.connectingSoft
                                    },
                                ) {
                                    Text(
                                        text = if (activeProfile?.isFullVpn == true) {
                                            if (activeProfile.supportsUdp53) "UDP:53" else "OPENVPN"
                                        } else {
                                            "SÓ DNS"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (activeProfile?.isFullVpn == true) {
                                            statusColors.connected
                                        } else {
                                            statusColors.connecting
                                        },
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = activeProfile?.let {
                                    "${it.host}:${it.port} (${it.protocol.uppercase()}) • ${it.location}"
                                } ?: "Toque para ver servidores de vários países",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = onProbeSelected,
                            modifier = Modifier.testTag("home_probe_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NetworkCheck,
                                contentDescription = stringResource(R.string.cd_test_latency),
                                tint = statusColors.protocolAccent,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Real Telemetry Bento Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryStatCard(
                            label = "DOWNLOAD",
                            value = Mask53VpnService.formatBytesShort(telemetry.bytesRx),
                            subValue = "${Mask53VpnService.formatBytesShort(telemetry.rxRateBps)}/s",
                            icon = Icons.Rounded.ArrowDownward,
                            accent = statusColors.connected,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = "UPLOAD",
                            value = Mask53VpnService.formatBytesShort(telemetry.bytesTx),
                            subValue = "${Mask53VpnService.formatBytesShort(telemetry.txRateBps)}/s",
                            icon = Icons.Rounded.ArrowUpward,
                            accent = statusColors.protocolAccent,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val latencyText = telemetry.lastLatencyMs?.let { "${it} ms" }
                            ?: selectedProfile?.lastLatencyMs?.let { "${it} ms" }
                            ?: "—"
                        val speedSub = if (selectedProfile != null && selectedProfile.speedMbps >= 1.0) {
                            String.format("Link: %.0f Mbps", selectedProfile.speedMbps)
                        } else {
                            "Protocolo: ${selectedProfile?.protocol?.uppercase() ?: "UDP"}"
                        }
                        TelemetryStatCard(
                            label = "LATÊNCIA REAL",
                            value = latencyText,
                            subValue = speedSub,
                            icon = Icons.Outlined.NetworkCheck,
                            accent = statusColors.connecting,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = if (selectedProfile?.isFullVpn == true) "MOTOR" else "BLOQUEADOS",
                            value = if (selectedProfile?.isFullVpn == true) "OVPN 3" else telemetry.dnsBlocked.toString(),
                            subValue = if (selectedProfile?.isFullVpn == true) {
                                "Criptografia TLS/GCM"
                            } else {
                                "Consultas: ${telemetry.dnsQueries}"
                            },
                            icon = Icons.Rounded.VerifiedUser,
                            accent = statusColors.connected,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (telemetry.rateHistory.isNotEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "TRÁFEGO AO VIVO",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "↓↑ ${Mask53VpnService.formatBytesShort(telemetry.rxRateBps + telemetry.txRateBps)}/s",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = statusColors.connected,
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                ThroughputSparkline(
                                    samples = telemetry.rateHistory,
                                    lineColor = statusColors.connected,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Tracker blocking card (applies in DNS Shield mode)
            if (selectedProfile?.isFullVpn != true) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
                                tint = statusColors.connected,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Bloquear rastreadores e anúncios",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Ativo no modo Só DNS (UDP:53)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = settings.blockTrackers,
                                onCheckedChange = onToggleBlockTrackers,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.background,
                                    checkedTrackColor = statusColors.connected,
                                ),
                                modifier = Modifier.testTag("tracker_block_switch"),
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun PowerShieldOrb(
    connectionState: ConnectionState,
    accentColor: Color,
    softColor: Color,
    onClick: () -> Unit,
) {
    val toggleCd = stringResource(R.string.cd_toggle_vpn)
    val infiniteTransition = rememberInfiniteTransition(label = "orb_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_ring",
    )
    val spin by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spin_arc",
    )

    val isActive = connectionState is ConnectionState.Connected
    val isConnecting = connectionState is ConnectionState.Connecting
    val isError = connectionState is ConnectionState.Error

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(182.dp)
            .semantics { contentDescription = toggleCd }
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = accentColor),
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("vpn_power_button"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = if (isActive) 0.25f else 0.12f), Color.Transparent),
                    center = center,
                    radius = maxR,
                ),
                radius = maxR,
                center = center,
            )

            if (isActive || isConnecting) {
                val waveRadius = maxR * (0.64f + 0.34f * pulse)
                val waveAlpha = (1f - pulse) * 0.45f
                drawCircle(
                    color = accentColor.copy(alpha = waveAlpha),
                    radius = waveRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }

            drawCircle(
                color = accentColor.copy(alpha = 0.28f),
                radius = maxR * 0.72f,
                center = center,
                style = Stroke(width = 1.5.dp.toPx()),
            )

            if (isConnecting) {
                drawArc(
                    color = accentColor,
                    startAngle = spin,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(center.x - maxR * 0.72f, center.y - maxR * 0.72f),
                    size = androidx.compose.ui.geometry.Size(maxR * 1.44f, maxR * 1.44f),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = softColor,
            border = BorderStroke(2.5.dp, accentColor.copy(alpha = if (isActive) 0.95f else 0.55f)),
            tonalElevation = 6.dp,
            modifier = Modifier.size(120.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = when {
                        isActive -> Icons.Rounded.VerifiedUser
                        isError -> Icons.Rounded.ErrorOutline
                        else -> Icons.Rounded.PowerSettingsNew
                    },
                    contentDescription = null,
                    tint = if (connectionState is ConnectionState.Disconnected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        accentColor
                    },
                    modifier = Modifier.size(42.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        isActive -> "ON"
                        isConnecting -> "…"
                        isError -> "RETRY"
                        else -> "LIGAR"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (connectionState is ConnectionState.Disconnected) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        accentColor
                    },
                )
            }
        }
    }
}

@Composable
private fun TelemetryStatCard(
    label: String,
    value: String,
    subValue: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ThroughputSparkline(
    samples: List<Long>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val maxVal = (samples.maxOrNull() ?: 1L).coerceAtLeast(100L).toFloat()
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()

        samples.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value.toFloat() / maxVal).coerceIn(0f, 1f)
            val y = size.height - (normalized * (size.height - 6.dp.toPx())) - 3.dp.toPx()
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
