package com.vexa.vpn

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket

class MainViewModel : ViewModel() {
    val servers = MutableStateFlow<List<Server>>(emptyList())
    val selectedId = MutableStateFlow<String?>(null)
    val state = MutableStateFlow(ConnState.Disconnected)

    /** Сколько секунд длится текущее подключение. */
    val elapsedSec = MutableStateFlow(0L)

    /** Трафик текущей сессии. */
    val traffic = MutableStateFlow(Traffic())

    private val _requestVpnStart = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val requestVpnStart = _requestVpnStart.asSharedFlow()

    private val trafficSource: TrafficSource = UidTrafficSource()
    private var sessionJob: Job? = null
    private var appContext: Context? = null

    init {
        viewModelScope.launch {
            SingBoxVpnService.serviceState.collect { svcState ->
                state.value = svcState
                when (svcState) {
                    ConnState.Connected -> startSession()
                    ConnState.Disconnected -> stopSession()
                    ConnState.Connecting -> Unit
                }
            }
        }
    }

    fun import(text: String): Int {
        val list = KeyParser.parseMany(text)
        servers.value = servers.value + list
        if (selectedId.value == null) selectedId.value = list.firstOrNull()?.id
        return list.size
    }

    fun select(id: String) {
        selectedId.value = id
    }

    fun toggle() {
        when (state.value) {
            ConnState.Disconnected -> {
                if (selectedId.value == null) return
                state.value = ConnState.Connecting
                _requestVpnStart.tryEmit(Unit)
            }
            ConnState.Connecting, ConnState.Connected -> {
                appContext?.let { SingBoxVpnService.stop(it) }
                stopSession()
                state.value = ConnState.Disconnected
            }
        }
    }

    fun onVpnPermissionGranted(context: Context) {
        appContext = context.applicationContext
        val server = servers.value.firstOrNull { it.id == selectedId.value } ?: run {
            state.value = ConnState.Disconnected
            return
        }
        val configJson = KeyParser.buildConfig(server)
        SingBoxVpnService.start(context.applicationContext, configJson, server.name)
    }

    fun onVpnPermissionDenied() {
        state.value = ConnState.Disconnected
    }

    private fun startSession() {
        if (sessionJob?.isActive == true) return
        trafficSource.reset()
        elapsedSec.value = 0
        traffic.value = Traffic()
        val start = SystemClock.elapsedRealtime()
        sessionJob = viewModelScope.launch {
            var prevUp = 0L
            var prevDown = 0L
            var prevAt = start
            while (true) {
                delay(1000)
                val now = SystemClock.elapsedRealtime()
                val (up, down) = trafficSource.read()
                val dt = ((now - prevAt) / 1000.0).coerceAtLeast(0.001)
                traffic.value = Traffic(
                    upBytes = up,
                    downBytes = down,
                    upSpeed = ((up - prevUp) / dt).toLong().coerceAtLeast(0),
                    downSpeed = ((down - prevDown) / dt).toLong().coerceAtLeast(0),
                )
                elapsedSec.value = (now - start) / 1000
                prevUp = up
                prevDown = down
                prevAt = now
            }
        }
    }

    private fun stopSession() {
        sessionJob?.cancel()
        sessionJob = null
        elapsedSec.value = 0
        traffic.value = Traffic()
    }

    fun pingAll() {
        viewModelScope.launch(Dispatchers.IO) {
            servers.value = servers.value.map { s -> async { s.copy(pingMs = tcpPing(s.host, s.port)) } }.awaitAll()
        }
    }

    private fun tcpPing(host: String, port: Int): Int? = try {
        val t = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(host, port), 3000) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    } catch (e: Exception) {
        null
    }
}
