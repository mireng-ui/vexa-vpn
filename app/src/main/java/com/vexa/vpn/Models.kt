package com.vexa.vpn

import java.util.UUID

enum class Proto(val label: String) {
    VLESS("VLESS"), HYSTERIA2("Hysteria2"), TROJAN("Trojan"), VMESS("VMess"), SHADOWSOCKS("Shadowsocks")
}

enum class ConnState { Disconnected, Connecting, Connected }

data class Server(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val proto: Proto,
    val host: String,
    val port: Int,
    val raw: String,
    val pingMs: Int? = null,
)

/** Трафик текущей сессии: всего байт и текущая скорость (байт/с). */
data class Traffic(
    val upBytes: Long = 0,
    val downBytes: Long = 0,
    val upSpeed: Long = 0,
    val downSpeed: Long = 0,
)
