package com.example.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

object VpnRuntimeState {
    private const val MAX_LOGS = 250
    private const val MAX_HISTORY = 24
    private val nextLogId = AtomicLong(1L)

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _telemetry = MutableStateFlow(VpnTelemetry())
    val telemetry: StateFlow<VpnTelemetry> = _telemetry.asStateFlow()

    private val _logs = MutableStateFlow<List<VpnLogEntry>>(emptyList())
    val logs: StateFlow<List<VpnLogEntry>> = _logs.asStateFlow()

    private val _activeConfig = MutableStateFlow<VpnConfig?>(null)
    val activeConfig: StateFlow<VpnConfig?> = _activeConfig.asStateFlow()

    private val _alwaysOnActive = MutableStateFlow(false)
    val alwaysOnActive: StateFlow<Boolean> = _alwaysOnActive.asStateFlow()

    fun setState(state: ConnectionState) {
        _connectionState.value = state
    }

    fun setActiveConfig(config: VpnConfig?) {
        _activeConfig.value = config
    }

    fun setAlwaysOn(active: Boolean) {
        _alwaysOnActive.value = active
    }

    fun resetTelemetry() {
        _telemetry.value = VpnTelemetry()
    }

    fun updateTelemetry(transform: (VpnTelemetry) -> VpnTelemetry) {
        _telemetry.update(transform)
    }

    fun appendRateSample(totalBytesPerSec: Long) {
        _telemetry.update { current ->
            val updated = (current.rateHistory + totalBytesPerSec).takeLast(MAX_HISTORY)
            current.copy(rateHistory = updated)
        }
    }

    fun log(level: LogLevel, tag: String, message: String) {
        val entry = VpnLogEntry(
            id = nextLogId.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message,
        )
        _logs.update { current ->
            (listOf(entry) + current).take(MAX_LOGS)
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}
