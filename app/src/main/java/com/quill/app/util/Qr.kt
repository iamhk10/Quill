package com.quill.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** QR codes: scanning uses Google's built-in scanner screen (no camera permission needed), drawing uses ZXing. */
object Qr {
    /** Opens the scanner. [onError] gets a short message, e.g. when Google Play services is missing. */
    fun scan(ctx: Context, onResult: (String) -> Unit, onError: (String) -> Unit) {
        try {
            val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
            GmsBarcodeScanning.getClient(ctx, options).startScan()
                .addOnSuccessListener { code ->
                    val v = code.rawValue
                    if (v.isNullOrBlank()) onError("That QR code is empty.") else onResult(v)
                }
                .addOnFailureListener { onError("Could not open the QR scanner. It needs Google Play services and an up to date Google app.") }
        } catch (_: Throwable) {
            onError("Could not open the QR scanner on this phone.")
        }
    }

    /** Draws [text] as a black on white QR bitmap, or null if it does not fit. */
    fun bitmap(text: String, size: Int = 640): Bitmap? = try {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1)
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val px = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) px[y * size + x] = if (m.get(x, y)) Color.BLACK else Color.WHITE
        Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    } catch (_: Exception) {
        null
    }
}
