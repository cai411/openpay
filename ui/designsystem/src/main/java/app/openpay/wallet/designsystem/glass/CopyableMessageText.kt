package app.openpay.wallet.designsystem.glass

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.openpay.wallet.designsystem.theme.OpenPayPalette

/**
 * Diagnostic and status messages are plain, non-secret text (never card data or keys). They are
 * selectable and can be copied with one tap so a user can report an error without retyping it.
 * Do not use this component for CVV, PAN, TOTP seeds or other sensitive values.
 */
@Composable
fun CopyableMessageText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = OpenPayPalette.InkSoft,
    style: TextStyle? = null,
) {
    val context = LocalContext.current
    var copied by remember(text) { mutableStateOf(false) }
    val resolvedStyle = style ?: MaterialTheme.typography.bodySmall
    Column(modifier = modifier) {
        SelectionContainer {
            Text(text = text, style = resolvedStyle, color = color)
        }
        TextButton(
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("OpenPay 提示", text))
                    copied = true
                }
            },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = OpenPayPalette.AccentBlue),
            modifier = Modifier
                .align(Alignment.End)
                .heightIn(min = 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (copied) "已复制" else "复制提示",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}
