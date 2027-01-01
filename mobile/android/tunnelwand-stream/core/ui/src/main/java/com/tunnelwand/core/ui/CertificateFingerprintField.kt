package com.tunnelwand.core.ui

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.tunnelwand.core.common.CertificateFingerprint
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme

/**
 * Input for the desktop's 64-character certificate fingerprint.
 *
 * Takes the value however it is typed or pasted (spaces, colons, dashes, line
 * breaks, any case) and stores it as plain lowercase hex. It shows the whole
 * value in groups of four, matching the desktop's Pair screen, wraps over
 * several lines, and counts progress ("32 of 64 characters").
 *
 * This only makes the value easier to enter. Whether it is a valid pin is
 * still decided by [CertificateFingerprint.normalize] when pairing starts.
 */
@Composable
fun CertificateFingerprintField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    onDone: (() -> Unit)? = null,
) {
    val ext = TunnelWandTheme.extendedColors
    // Keeps the cursor where the user put it; the caller only stores the text.
    var fieldValue by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (fieldValue.text == value) fieldValue else TextFieldValue(value, TextRange(value.length))

    val count = CertificateFingerprint.hexDigitCount(value)
    val hasInvalid = CertificateFingerprint.hasInvalidCharacters(value)
    val isError = hasInvalid || count > CertificateFingerprint.HEX_LENGTH
    val supporting = if (hasInvalid) {
        stringResource(R.string.fingerprint_invalid_characters)
    } else {
        stringResource(R.string.fingerprint_progress, count, CertificateFingerprint.HEX_LENGTH)
    }

    OutlinedTextField(
        value = shown,
        onValueChange = { edited ->
            val (clean, cursor) = CertificateFingerprint.stripSeparators(edited.text, edited.selection.end)
            // Unchanged text keeps the keyboard's composing state intact.
            fieldValue = if (clean == edited.text) edited else TextFieldValue(clean, TextRange(cursor))
            if (clean != value) onValueChange(clean)
        },
        modifier = modifier,
        enabled = enabled,
        singleLine = false,
        minLines = 2,
        maxLines = 4,
        isError = isError,
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(text = it, color = ext.textMedium) } },
        supportingText = { Text(supporting) },
        visualTransformation = FingerprintGrouping,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = onDone?.let { { it() } }),
        shape = MaterialTheme.shapes.small,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            errorBorderColor = MaterialTheme.colorScheme.error,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        ),
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
    )
}

/** Shows "abcdef01…" as "abcd ef01 …" without changing the stored text. */
private object FingerprintGrouping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        return TransformedText(
            AnnotatedString(CertificateFingerprint.group(raw)),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int =
                    CertificateFingerprint.groupedOffset(offset)

                override fun transformedToOriginal(offset: Int): Int =
                    CertificateFingerprint.ungroupedOffset(offset, raw.length)
            },
        )
    }
}
