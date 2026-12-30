package com.example.mikasa.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.mikasa.ui.theme.MikasaAccent
import com.example.mikasa.ui.theme.MikasaAccentFg
import com.example.mikasa.ui.theme.MikasaBg
import com.example.mikasa.ui.theme.MikasaElevated
import com.example.mikasa.ui.theme.MikasaFg
import com.example.mikasa.ui.theme.MikasaLine
import com.example.mikasa.ui.theme.MikasaMuted
import com.example.mikasa.ui.theme.MikasaSubtle

@Composable
fun MikasaPanel(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MikasaElevated,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MikasaMuted,
            )
            content()
        }
    }
}

@Composable
fun MikasaFieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MikasaMuted,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

@Composable
fun MikasaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    isSecret: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = singleLine,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MikasaFg),
        placeholder = {
            if (placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MikasaMuted,
                )
            }
        },
        visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(10.dp),
        trailingIcon = trailingIcon,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MikasaBg,
            unfocusedContainerColor = MikasaBg,
            disabledContainerColor = MikasaBg.copy(alpha = 0.5f),
            focusedBorderColor = MikasaAccent,
            unfocusedBorderColor = MikasaLine,
            disabledBorderColor = MikasaLine.copy(alpha = 0.5f),
            focusedTextColor = MikasaFg,
            unfocusedTextColor = MikasaFg,
            disabledTextColor = MikasaMuted,
            cursorColor = MikasaAccent,
        ),
    )
}

@Composable
fun MikasaChoiceButton(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    val taggedModifier = if (testTag != null) modifier.testTag(testTag) else modifier
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) MikasaFg else MikasaBg,
        border = if (active) null else BorderStroke(1.dp, MikasaLine.copy(alpha = 0.6f)),
        modifier = taggedModifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) MikasaBg else MikasaMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun MikasaToggleRow(
    label: String,
    detail: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MikasaFg,
            )
            if (!detail.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MikasaMuted,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MikasaAccentFg,
                checkedTrackColor = MikasaAccent,
                uncheckedThumbColor = MikasaFg,
                uncheckedTrackColor = MikasaLine,
                uncheckedBorderColor = MikasaLine,
            ),
        )
    }
}

@Composable
fun MikasaSoftButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MikasaSubtle,
            contentColor = MikasaFg,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun MikasaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MikasaAccent,
            contentColor = MikasaAccentFg,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun MikasaOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MikasaLine),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MikasaFg),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun AccessibilityDisclosureDialog(
    onConfirm: () -> Unit,
    onOpenRestrictedSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MikasaElevated,
        titleContentColor = MikasaFg,
        textContentColor = MikasaMuted,
        title = {
            Text(
                text = "Enable Mikasa Accessibility",
                style = MaterialTheme.typography.titleLarge,
                color = MikasaFg,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Mikasa uses Android's AccessibilityService API to read visible screen labels, list controls in Map view, and execute voice navigation commands like \"back\" when you turn Access on.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Privacy: Screen content stays on your device and is only attached to your next prompt when you explicitly send a message.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "Android 13+ tip: If the toggle appears grayed out as \"Restricted setting\", tap App Info below, open the top-right 3-dot menu, and tap \"Allow restricted settings\" first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MikasaFg,
                )
            }
        },
        confirmButton = {
            MikasaPrimaryButton(
                text = "Open Settings",
                onClick = onConfirm,
                modifier = Modifier.testTag("a11y_disclosure_confirm"),
            )
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = onOpenRestrictedSettings,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("App Info", color = MikasaFg)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel", color = MikasaMuted)
                }
            }
        },
    )
}
