package app.openpay.wallet.feature.wallet

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.max

/**
 * User-selected card art is center-cropped to the 1.586:1 card ratio and re-encoded as JPEG.
 * The original file is never copied or retained; only the cropped bytes are handed to the
 * encrypted face repository when the user saves the card.
 */
object CardImageCropper {
    const val CARD_RATIO = 1.586f
    private const val MAX_INPUT_BYTES = 8 * 1024 * 1024
    private const val TARGET_WIDTH = 1280
    private const val MAX_OUTPUT_BYTES = 1_500_000

    fun cropCenter(input: InputStream): ByteArray? {
        val sourceBytes = input.readLimited(MAX_INPUT_BYTES) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= TARGET_WIDTH) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, options) ?: return null
        try {
            val width = decoded.width
            val height = decoded.height
            if (width <= 0 || height <= 0) return null
            val cropWidth: Int
            val cropHeight: Int
            if (width.toFloat() / height > CARD_RATIO) {
                cropHeight = height
                cropWidth = (height * CARD_RATIO).toInt().coerceAtLeast(1)
            } else {
                cropWidth = width
                cropHeight = (width / CARD_RATIO).toInt().coerceAtLeast(1)
            }
            val cropped = Bitmap.createBitmap(
                decoded,
                (width - cropWidth) / 2,
                (height - cropHeight) / 2,
                cropWidth,
                cropHeight,
            )
            try {
                val scaled = if (cropped.width > TARGET_WIDTH) {
                    Bitmap.createScaledBitmap(
                        cropped,
                        TARGET_WIDTH,
                        (TARGET_WIDTH / CARD_RATIO).toInt(),
                        true,
                    )
                } else {
                    cropped
                }
                try {
                    val output = ByteArrayOutputStream()
                    if (!scaled.compress(Bitmap.CompressFormat.JPEG, 88, output)) return null
                    val result = output.toByteArray()
                    return if (result.isNotEmpty() && result.size <= MAX_OUTPUT_BYTES) result else null
                } finally {
                    if (scaled !== cropped) scaled.recycle()
                }
            } finally {
                if (cropped !== decoded) cropped.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    private fun InputStream.readLimited(maxBytes: Int): ByteArray? {
        val buffer = ByteArray(maxBytes + 1)
        var offset = 0
        while (offset < buffer.size) {
            val read = read(buffer, offset, buffer.size - offset)
            if (read < 0) break
            offset += read
        }
        if (offset > maxBytes) return null
        return buffer.copyOf(offset)
    }
}
