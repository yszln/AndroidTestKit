package com.yszln.android.androidkit.wireless.model

data class AdbMdnsServiceEntry(
    val instanceName: String,
    val serviceType: String,
    val host: String,
    val port: Int
) {
    val endpoint: String get() = "$host:$port"
}

data class QrCodeMatrix(
    val width: Int,
    val height: Int,
    val rows: List<BooleanArray>
) {
    fun get(x: Int, y: Int): Boolean = rows[y][x]
}

sealed interface QrPairingState {
    data object Idle : QrPairingState

    data class WaitingForScan(
        val serviceName: String,
        val password: String,
        val qrPayload: String,
        val matrix: QrCodeMatrix,
        val localLanIps: List<String>
    ) : QrPairingState

    data class Pairing(
        val endpoint: String,
        val matrix: QrCodeMatrix
    ) : QrPairingState

    data class Connecting(
        val host: String,
        val matrix: QrCodeMatrix
    ) : QrPairingState

    data class PairedSuccess(
        val endpoint: String,
        val message: String
    ) : QrPairingState

    data class Failed(
        val message: String
    ) : QrPairingState
}
