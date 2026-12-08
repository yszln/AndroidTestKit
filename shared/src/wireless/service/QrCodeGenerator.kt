package com.yszln.android.androidkit.wireless.service

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.yszln.android.androidkit.wireless.model.QrCodeMatrix
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlin.random.Random

object QrCodeGenerator {

    fun buildAdbWifiQrPayload(serviceName: String, password: String): String {
        return "WIFI:T:ADB;S:$serviceName;P:$password;;"
    }

    fun encodeQrMatrix(content: String, size: Int = 65): QrCodeMatrix {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1
        )
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        val w = bitMatrix.width
        val h = bitMatrix.height
        val rows = List(h) { y -> BooleanArray(w) { x -> bitMatrix.get(x, y) } }
        return QrCodeMatrix(w, h, rows)
    }

    fun randomToken(length: Int): String {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        return buildString(length) { repeat(length) { append(chars[Random.nextInt(chars.length)]) } }
    }

    fun detectBindableLanInetAddresses(): List<Inet4Address> {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { iface ->
                    runCatching {
                        iface.isUp && !iface.isLoopback && !iface.isVirtual &&
                            !iface.displayName.contains("Hyper-V", true) &&
                            !iface.displayName.contains("WSL", true) &&
                            !iface.displayName.contains("VMware", true) &&
                            !iface.displayName.contains("VirtualBox", true)
                    }.getOrDefault(false)
                }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .filter { addr ->
                    !addr.isLoopbackAddress && !addr.isLinkLocalAddress && !addr.hostAddress.startsWith("198.18.")
                }
                .distinctBy { it.hostAddress }
        }.getOrDefault(emptyList())
    }
}
