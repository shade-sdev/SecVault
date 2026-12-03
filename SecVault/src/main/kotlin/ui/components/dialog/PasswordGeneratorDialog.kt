package ui.components.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import core.security.PasswordGenerator
import ui.components.design.*
import ui.screens.StrengthMeter
import ui.theme.*

/**
 * Pick generator options, preview the result, and use it.
 */
@Composable
fun PasswordGeneratorDialog(
    onUse: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var options by remember { mutableStateOf(PasswordGenerator.Options()) }
    var password by remember { mutableStateOf(PasswordGenerator.generate(options)) }

    fun update(newOptions: PasswordGenerator.Options) {
        options = newOptions
        password = PasswordGenerator.generate(newOptions)
    }

    SvDialog(
        title = "Generate password",
        icon = Icons.Default.AutoAwesome,
        onDismiss = onDismiss,
        width = 500.dp,
        actions = {
            SvButton("Cancel", onClick = onDismiss, style = SvButtonStyle.Secondary)
            SvButton("Use password", onClick = { onUse(password) }, icon = Icons.Default.Check)
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(SvShapes.md).background(SvColors.elevated)
                .border(1.dp, SvColors.border, SvShapes.md).padding(start = SvSpace.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SelectionContainer(Modifier.weight(1f).padding(vertical = SvSpace.md)) {
                Text(password, style = SvType.mono.copy(color = SvColors.textPrimary, fontSize = 15.sp))
            }
            SvIconButton(Icons.Default.Refresh, "Generate another", onClick = { password = PasswordGenerator.generate(options) })
        }
        StrengthMeter(password)

        Column(verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Length", style = SvType.label.copy(color = SvColors.textSecondary), modifier = Modifier.weight(1f))
                Text("${options.length} characters", style = SvType.label.copy(color = SvColors.textPrimary))
            }
            Slider(
                value = options.length.toFloat(),
                onValueChange = { update(options.copy(length = it.toInt())) },
                valueRange = PasswordGenerator.MIN_LENGTH.toFloat()..PasswordGenerator.MAX_LENGTH.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = SvColors.accent,
                    activeTrackColor = SvColors.accent,
                    inactiveTrackColor = SvColors.elevated
                )
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
            SvChip("a–z", options.lowercase, onClick = { update(options.copy(lowercase = !options.lowercase)) })
            SvChip("A–Z", options.uppercase, onClick = { update(options.copy(uppercase = !options.uppercase)) })
            SvChip("0–9", options.digits, onClick = { update(options.copy(digits = !options.digits)) })
            SvChip("!@#", options.symbols, onClick = { update(options.copy(symbols = !options.symbols)) })
            SvChip("No look-alikes", options.avoidAmbiguous, onClick = { update(options.copy(avoidAmbiguous = !options.avoidAmbiguous)) })
        }
    }
}
