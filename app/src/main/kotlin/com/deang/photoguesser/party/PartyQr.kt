package com.deang.photoguesser.party

import android.graphics.Bitmap
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Join-by-QR: the tablet shows `photoguesser://join?code=4821`. Scanning it with the phone camera opens the app
 * straight into joining; the in-app scanner reads the same link (or a bare 4-digit code).
 */
object PartyQr {
    const val SCHEME = "photoguesser"
    const val HOST = "join"

    fun newCode(): String = (1000..9999).random().toString()

    fun link(code: String) = "$SCHEME://$HOST?code=$code"

    /** Unified QR URL for Wi-Fi parties: iPhone camera opens Safari; Android in-app scanner reads ?code=. */
    fun webLink(hostIp: String, port: Int, code: String) = "http://$hostIp:$port/?code=$code"

    /** Party code from a scanned/opened link (photoguesser://, http(s)://…/?code=4821, or bare 4 digits). */
    fun parse(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val t = text.trim()
        if (Regex("\\d{4}").matches(t)) return t
        val uri = runCatching { Uri.parse(t) }.getOrNull() ?: return null
        val validOrigin = (uri.scheme == SCHEME && uri.host == HOST) || uri.scheme == "http" || uri.scheme == "https"
        if (!validOrigin) return null
        return uri.getQueryParameter("code")?.takeIf { Regex("\\d{4}").matches(it) }
    }

    /** The advertised Nearby name carries the code, e.g. "Host · 4821". */
    fun advertisedName(hostName: String, code: String) = "$hostName · $code"
    fun codeOf(advertisedName: String): String? = advertisedName.substringAfterLast("· ", "").takeIf { Regex("\\d{4}").matches(it) }

    fun bitmap(text: String, sizePx: Int, dark: Int = 0xFF010102.toInt(), light: Int = 0xFFFCFCFF.toInt()): Bitmap {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx,
            mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
        val pixels = IntArray(matrix.width * matrix.height) { i -> if (matrix.get(i % matrix.width, i / matrix.width)) dark else light }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }
}