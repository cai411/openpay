package app.openpay.wallet.designsystem.secure

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.openpay.wallet.designsystem.glass.GlassHairline
import app.openpay.wallet.designsystem.glass.GlassSurface
import app.openpay.wallet.designsystem.theme.OpenPayPalette

/**
 * CVV entry lives entirely inside this composable. It has no callback that exposes its buffer,
 * no clipboard entry, no IME binding, no save path and no network path. Digits are painted from
 * a CharArray as seven-segment paths; they never become a String.
 *
 * [digitCount] is supplied by the card scheme configuration (3 for CVV2/CVC2, 4 for Amex CID).
 * Cleared on: page disposal, lifecycle ON_STOP (background / lock), manual clear, and whenever
 * the configured digit count changes (the old buffer is disposed and overwritten).
 * Pointer release only re-masks the display; it does not discard the digits.
 */
@Composable
fun MaskedCvvField(digitCount: Int, modifier: Modifier = Modifier) {
    require(digitCount in 3..4) { "CVV digit count must be 3 or 4" }
    val buffer = remember(digitCount) { EphemeralCvvBuffer(digitCount) }
    var revision by remember(digitCount) { mutableIntStateOf(0) }
    var revealed by remember(digitCount) { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, buffer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                buffer.clear()
                revealed = false
                revision++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            buffer.clear()
        }
    }

    // Reading revision in composition makes edits and lifecycle wipes recompose the display.
    val entered = revision.let { buffer.length }
    val slots = digitCount
    val stateDescription = "CVV 已输入 $entered 位，共 $slots 位，默认隐藏；按住遮蔽区可临时查看"
    val shape = RoundedCornerShape(16.dp)
    val slotShape = RoundedCornerShape(18.dp)

    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "CVV / CVC",
                        style = MaterialTheme.typography.titleMedium,
                        color = OpenPayPalette.Ink,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = OpenPayPalette.Positive,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "仅本次输入 · 不保存 · 不联网 · 离开即清",
                            style = MaterialTheme.typography.labelMedium,
                            color = OpenPayPalette.Positive,
                        )
                    }
                }
                Text(
                    text = "$slots 位安全码",
                    style = MaterialTheme.typography.labelMedium,
                    color = OpenPayPalette.InkSoft,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .clip(slotShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(width = 1.dp, brush = SolidColor(GlassHairline), shape = slotShape)
                    .semantics { contentDescription = stateDescription }
                    .pointerInput(buffer) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            revealed = true
                            try {
                                waitForUpOrCancellation()
                            } finally {
                                revealed = false
                            }
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (index in 0 until slots) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        CvvSlotCanvas(
                            digit = if (index < entered) buffer.digitAt(index) else null,
                            masked = !revealed,
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                        )
                    }
                }
            }
            Text(
                text = if (revealed) "松开即重新遮挡" else "按住遮蔽区可临时查看 · 松开仅重新遮挡 · 离开页面或进入后台即清空",
                style = MaterialTheme.typography.bodySmall,
                color = OpenPayPalette.Muted,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )

            val keyShape = RoundedCornerShape(14.dp)
            val keyBackground = MaterialTheme.colorScheme.surfaceContainerHigh
            val digitRows = listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))
            digitRows.forEach { rowDigits ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowDigits.forEach { digit ->
                        CvvKey(
                            modifier = Modifier.weight(1f),
                            description = "输入数字 $digit（仅内存，不保存）",
                            shape = keyShape,
                            background = keyBackground,
                            onClick = {
                                if (buffer.append(digit)) revision++
                            },
                        ) {
                            Text(
                                text = digit.toString(),
                                style = MaterialTheme.typography.titleLarge,
                                color = OpenPayPalette.Ink,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CvvKey(
                    modifier = Modifier.weight(1f),
                    description = "清空临时 CVV",
                    shape = keyShape,
                    background = keyBackground,
                    onClick = {
                        buffer.clear()
                        revealed = false
                        revision++
                    },
                ) {
                    Text(
                        text = "清空",
                        style = MaterialTheme.typography.labelLarge,
                        color = OpenPayPalette.InkSoft,
                    )
                }
                CvvKey(
                    modifier = Modifier.weight(1f),
                    description = "输入数字 0（仅内存，不保存）",
                    shape = keyShape,
                    background = keyBackground,
                    onClick = {
                        if (buffer.append(0)) revision++
                    },
                ) {
                    Text(
                        text = "0",
                        style = MaterialTheme.typography.titleLarge,
                        color = OpenPayPalette.Ink,
                        fontWeight = FontWeight.Medium,
                    )
                }
                CvvKey(
                    modifier = Modifier.weight(1f),
                    description = "删除最后一位 CVV",
                    shape = keyShape,
                    background = keyBackground,
                    onClick = {
                        if (buffer.backspace()) revision++
                    },
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Backspace,
                        contentDescription = null,
                        tint = OpenPayPalette.InkSoft,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CvvKey(
    modifier: Modifier,
    description: String,
    shape: RoundedCornerShape,
    background: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(shape)
            .background(background)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .semantics { contentDescription = description }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun CvvSlotCanvas(digit: Int?, masked: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        when {
            digit == null -> {
                val half = 5.dp.toPx()
                drawLine(
                    color = OpenPayPalette.Ink.copy(alpha = 0.20f),
                    start = Offset(center.x - half, center.y),
                    end = Offset(center.x + half, center.y),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            masked -> {
                drawCircle(color = OpenPayPalette.Ink.copy(alpha = 0.84f), radius = 4.6.dp.toPx(), center = center)
            }
            else -> drawSevenSegmentDigit(
                digit = digit,
                center = center,
                width = 17.dp.toPx(),
                height = 30.dp.toPx(),
                color = OpenPayPalette.Ink,
                thickness = 3.0.dp.toPx(),
            )
        }
    }
}

// Bit order: a=1, b=2, c=4, d=8, e=16, f=32, g=64.
private val SEGMENTS = intArrayOf(63, 6, 91, 79, 102, 109, 125, 7, 127, 111)

/** Paints a single digit as seven rounded segments; no text/String APIs are used. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSevenSegmentDigit(
    digit: Int,
    center: Offset,
    width: Float,
    height: Float,
    color: Color,
    thickness: Float,
) {
    if (digit !in 0..9) return
    val mask = SEGMENTS[digit]
    val left = center.x - width / 2f
    val right = center.x + width / 2f
    val top = center.y - height / 2f
    val bottom = center.y + height / 2f
    val middle = center.y
    val halfStroke = thickness * 0.42f
    fun horizontal(y: Float, on: Boolean) {
        if (!on) return
        drawLine(
            color = color,
            start = Offset(left + halfStroke, y),
            end = Offset(right - halfStroke, y),
            strokeWidth = thickness,
            cap = StrokeCap.Round,
        )
    }
    fun vertical(x: Float, startY: Float, endY: Float, on: Boolean) {
        if (!on) return
        drawLine(
            color = color,
            start = Offset(x, startY + halfStroke),
            end = Offset(x, endY - halfStroke),
            strokeWidth = thickness,
            cap = StrokeCap.Round,
        )
    }
    horizontal(top, mask and 1 != 0)
    vertical(right, top, middle, mask and 2 != 0)
    vertical(right, middle, bottom, mask and 4 != 0)
    horizontal(bottom, mask and 8 != 0)
    vertical(left, middle, bottom, mask and 16 != 0)
    vertical(left, top, middle, mask and 32 != 0)
    horizontal(middle, mask and 64 != 0)
}
