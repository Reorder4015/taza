package kz.halalcheck.net

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

/** Reads product barcodes on the device. Calls [onCode] once, on the main thread. */
class BarcodeAnalyzer(private val onCode: (String) -> Unit) : ImageAnalysis.Analyzer, AutoCloseable {
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E).build()
    )
    private var last: String? = null
    private var done = false

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val image = proxy.image ?: return proxy.close()
        scanner.process(InputImage.fromMediaImage(image, proxy.imageInfo.rotationDegrees))
            .addOnSuccessListener { found ->
                val code = found.firstNotNullOfOrNull { barcode ->
                    barcode.rawValue?.let { if (barcode.format == Barcode.FORMAT_UPC_E) expandUpcE(it) else it }
                }
                // The same code twice in a row rules out a misread from a blurred frame.
                if (!done && code != null && code == last) {
                    done = true
                    onCode(code)
                }
                last = code
            }
            .addOnCompleteListener { proxy.close() }
    }

    override fun close() {
        done = true
        scanner.close()
    }
}

/** Short US codes drop zeros to save space. Product databases list the full 12 digits. */
internal fun expandUpcE(code: String): String {
    if (code.length != 8 || code.any { !it.isDigit() }) return code
    val (system, a, b, c, d) = code.toList()
    val e = code[5]
    val last = code[6]
    val body = when (last) {
        '0', '1', '2' -> "$a$b${last}0000$c$d$e"
        '3' -> "$a$b${c}00000$d$e"
        '4' -> "$a$b$c${d}00000$e"
        else -> "$a$b$c$d${e}0000$last"
    }
    return "$system$body${code[7]}"
}

/** Whether [digits] is an EAN-8, UPC-A or EAN-13 number with the right check digit, which catches most misread digits. */
internal fun isProductCode(digits: String): Boolean {
    if (digits.length !in setOf(8, 12, 13) || digits.any { !it.isDigit() }) return false
    val body = digits.dropLast(1).reversed()
    val sum = body.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
    return (10 - sum % 10) % 10 == digits.last() - '0'
}
