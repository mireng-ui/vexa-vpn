package com.vexa.vpn

import android.net.TrafficStats
import android.os.Process

/**
 * Источник счётчиков трафика. Возвращает байты (up, down) с момента [reset].
 * Когда подключишь libbox — сделай реализацию поверх CommandClient
 * (uplinkTotal / downlinkTotal) и подставь её в MainViewModel.
 */
interface TrafficSource {
    fun reset()
    fun read(): Pair<Long, Long>
}

/**
 * Временная реализация: считает трафик сокетов самого приложения.
 * Пока ядро не подключено — значения будут около нуля. Когда ядро крутится
 * внутри приложения, это трафик до VPN-сервера (чуть больше реального из-за шифрования).
 */
class UidTrafficSource : TrafficSource {
    private val uid = Process.myUid()
    private var baseTx = 0L
    private var baseRx = 0L

    private fun tx() = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0)
    private fun rx() = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0)

    override fun reset() {
        baseTx = tx()
        baseRx = rx()
    }

    override fun read(): Pair<Long, Long> =
        (tx() - baseTx).coerceAtLeast(0) to (rx() - baseRx).coerceAtLeast(0)
}
