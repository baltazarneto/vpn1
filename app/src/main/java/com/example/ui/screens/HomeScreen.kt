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
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ServerProfileEntity
import com.example.data.UserSettings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.Mask53ThemeTokens
import com.example.vpn.ConnectionState
import com.example.vpn.Mask53VpnService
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
    alwaysOnActive: Boolean,
    onToggleVpn: () -> Unit,
    onSelectTransport: (TransportMode) -> Unit,
    onToggleBlockTrackers: (Boolean) -> Unit,
    onToggleTheme: () -> Unit,
    onOpenServers: () -> Unit,
    onProbeSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = Mask53ThemeTokens.status
    val accentColor = when (connectionState) {
        is ConnectionState.Connected -> statusColors.connected
        is ConnectionState.Connecting -> statusColors.connecting
        is ConnectionState.Error -> statusColors.danger
        ConnectionState.Disconnected -> MaterialTheme.colorScheme.outline
    }
    val softGlowColor = when (connectionState) {
        is ConnectionState.Connected -> statusColors.connectedSoft
        is ConnectionState.Connecting -> statusColors.connectingSoft
        is ConnectionState.Error -> statusColors.dangerSoft
        ConnectionState.Disconnected -> MaterialTheme.colorScheme.surfaceVariant
    }

    // Live session timer when connected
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
        // Subtle atmospheric network mesh header backdrop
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter),
        ) {
            // Top bar: Brand + UDP:53 badge + Theme switch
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
                                text = "PRIVACIDADE • PORTA 53",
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
                            contentDescription = "Alternar tema claro ou escuro",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Centerpiece Bitmask-inspired shield/power hero
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                ) {
                    PowerShieldOrb(
                        connectionState = connectionState,
                        accentColor = accentColor,
                        softColor = softGlowColor,
                        onClick = onToggleVpn,
                    )

                    Spacer(Modifier.height(18.dp))

                    AnimatedContent(
                        targetState = connectionState,
                        label = "vpn_status_label",
                    ) { state ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val titleText = when (state) {
                                is ConnectionState.Connected -> if (state.mode == VpnMode.DNS_SHIELD) "ESCUDO ATIVO" else "TÚNEL PROTEGIDO"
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
                            Spacer(Modifier.height(6.dp))
                            val subtitleText = when (state) {
                                is ConnectionState.Connected -> "${state.transport.shortBadge} • ${state.endpoint} • ${formatDuration(elapsedSec)}"
                                is ConnectionState.Connecting -> state.detail
                                is ConnectionState.Error -> state.message
                                ConnectionState.Disconnected -> "Toque no escudo para iniciar o túnel real UDP:53"
                            }
                            Text(
                                text = subtitleText,
                                style = if (state is ConnectionState.Connected) {
                                    MaterialTheme.typography.labelMedium
                                } else {
                                    MaterialTheme.typography.bodyMedium
                                },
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

            // Active Gateway Selector Card (Bitmask location row)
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
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(statusColors.protocolAccentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = activeProfile?.countryCode ?: "53",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                ),
                                color = statusColors.protocolAccent,
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = activeProfile?.name ?: "Selecionar gateway",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (activeProfile?.mode == VpnMode.FULL_TUNNEL_UDP53) {
                                    Spacer(Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = statusColors.connectedSoft,
                                    ) {
                                        Text(
                                            text = "FULL",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColors.connected,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = activeProfile?.let { "${it.host}:${it.port} • ${it.mode.labelPt}" }
                                    ?: "Toque para escolher ou descobrir provedor LEAP",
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

            // Transport selector chips (UDP:53 Raw, DNS-53 Framed, DoH)
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "TRANSPORTE / PORTA 53",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    val availableTransports = if (selectedProfile?.mode == VpnMode.FULL_TUNNEL_UDP53) {
                        listOf(TransportMode.UDP_53_RAW, TransportMode.UDP_53_DNS_FRAMED)
                    } else {
                        TransportMode.entries
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        availableTransports.forEach { mode ->
                            val isSelected = settings.preferredTransport == mode ||
                                (selectedProfile?.mode == VpnMode.FULL_TUNNEL_UDP53 &&
                                    settings.preferredTransport == TransportMode.DOH_HTTPS &&
                                    mode == TransportMode.UDP_53_DNS_FRAMED)
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectTransport(mode) },
                                label = {
                                    Text(
                                        text = mode.shortBadge,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = when (mode) {
                                            TransportMode.UDP_53_RAW -> Icons.Outlined.Dns
                                            TransportMode.UDP_53_DNS_FRAMED -> Icons.Outlined.Security
                                            TransportMode.DOH_HTTPS -> Icons.Outlined.Lock
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = statusColors.protocolAccentSoft,
                                    selectedLabelColor = statusColors.protocolAccent,
                                    selectedLeadingIconColor = statusColors.protocolAccent,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("transport_chip_${mode.name.lowercase()}"),
                            )
                        }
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
                        val avgSub = telemetry.avgLatencyMs?.let { "Média: ${it} ms" }
                            ?: "Consultas: ${telemetry.dnsQueries}"
                        TelemetryStatCard(
                            label = "LATÊNCIA UDP:53",
                            value = latencyText,
                            subValue = avgSub,
                            icon = Icons.Outlined.NetworkCheck,
                            accent = statusColors.connecting,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = "RASTREADORES",
                            value = telemetry.dnsBlocked.toString(),
                            subValue = "Pacotes: ${telemetry.packetsRx + telemetry.packetsTx}",
                            icon = Icons.Rounded.VerifiedUser,
                            accent = statusColors.connected,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Live throughput sparkline card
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
                                        text = "TRÁFEGO REAL (TUN)",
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
                                        .height(52.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Tracker blocking toggle card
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
                                text = "Retorna NXDOMAIN no Escudo DNS UDP:53",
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
            .size(188.dp)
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

            // Subtle ambient radial glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = if (isActive) 0.24f else 0.12f), Color.Transparent),
                    center = center,
                    radius = maxR,
                ),
                radius = maxR,
                center = center,
            )

            // Pulsing radar wave when connected or connecting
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

            // Outer technical ring
            drawCircle(
                color = accentColor.copy(alpha = 0.28f),
                radius = maxR * 0.72f,
                center = center,
                style = Stroke(width = 1.5.dp.toPx()),
            )

            // Spinning connecting arc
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

        // Core tactile orb
        Surface(
            shape = CircleShape,
            color = softColor,
            border = BorderStroke(2.5.dp, accentColor.copy(alpha = if (isActive) 0.95f else 0.55f)),
            tonalElevation = 6.dp,
            modifier = Modifier.size(124.dp),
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
                    modifier = Modifier.size(44.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        isActive -> "ON"
                        isConnecting -> "…"
                        isError -> "RETRY"
                        else -> "OFF"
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
