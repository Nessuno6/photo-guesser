package com.deang.photoguesser.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.deang.photoguesser.party.PartyQr
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/**
 * Returns a function that opens Google's code scanner (no camera permission needed: Google Play services
 * shows the camera) and calls [onCode] with the party code from a Photo Guesser QR.
 */
@Composable
fun rememberQrScanner(onCode: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scanner = remember {
        GmsBarcodeScanning.getClient(context, GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
    }
    return remember(scanner) {
        {
            scanner.startScan()
                .addOnSuccessListener { code ->
                    val party = PartyQr.parse(code.rawValue)
                    if (party != null) onCode(party)
                    else Toast.makeText(context, "That isn't a Photo Guesser party QR.", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener { Toast.makeText(context, "Couldn't open the scanner: ${it.message}", Toast.LENGTH_SHORT).show() }
        }
    }
}