package ui.components.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import core.security.Totp
import kotlinx.coroutines.delay
import ui.components.copySecret
import ui.theme.SvColors
import ui.theme.SvSpace
import ui.theme.SvType

/**
 * Live one-time code for a TOTP secret: grouped digits, a countdown ring and copy.
 * Recomputes every second; shows nothing for an invalid secret.
 */
@Composable
fun TotpCode(secret: String, onCopied: (() -> Unit)? = null, large: Boolean = true) {
    val config = remember(secret) { Totp.parse(secret) } ?: return
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(config) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000 - now % 1000)
        }
    }
    LaunchedEffect(copied) {
        if (copied) { delay(1500); copied = false }
    }

    val code = Totp.code(config, now)
    val remaining = Totp.secondsRemaining(config, now)
    val urgent = remaining <= 5
    val grouped = if (code.length == 6) code.chunked(3).joinToString(" ") else code.chunked(4).joinToString(" ")

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.md)) {
        Text(
            grouped,
            style = SvType.mono.copy(
                color = if (urgent) SvColors.warning else SvColors.textPrimary,
                fontSize = if (large) 26.sp else 18.sp,
                letterSpacing = 2.sp
            )
        )
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(32.dp)) {
            CircularProgressIndicator(
                progress = { remaining / config.period.toFloat() },
                color = if (urgent) SvColors.warning else SvColors.highlight,
                trackColor = SvColors.elevated,
                strokeWidth = 3.dp,
                strokeCap = StrokeCap.Round,
                modifier = Modifier.size(28.dp)
            )
            Text("$remaining", style = SvType.caption.copy(color = SvColors.textSecondary, fontSize = 10.sp))
        }
        SvIconButton(
            if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
            if (copied) "Copied" else "Copy code",
            onClick = {
                copySecret(code)
                copied = true
                onCopied?.invoke()
            },
            tint = if (copied) SvColors.success else SvColors.textPrimary,
            size = 32,
            tile = true
        )
    }
}
