package com.dianahilton.temper.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.sp
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.cardStyle

/**
 * The app's standard text input, ported from iOS `TemperTextField`
 * (SharedComponents.swift, lines 183-192): a plain text field with autocorrect
 * disabled, wrapped in [cardStyle] chrome. iOS renders the default 17pt system
 * body, so we use a 17sp regular style on `brown` with an `earth` placeholder.
 *
 * Char limits aren't enforced here — iOS applies them per-field via `.onChange`,
 * which the Add/Edit screen does at the call site. Pass [singleLine] = false with
 * a larger [minLines] for the multi-line notes field.
 */
@Composable
fun TemperTextField(
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    singleLine: Boolean = true,
    minLines: Int = 1,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        textStyle = TextStyle(fontFamily = FontFamily.Default, fontSize = 17.sp, color = Temper.colors.brown),
        cursorBrush = SolidColor(Temper.colors.green),
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = capitalization,
            autoCorrectEnabled = false,
        ),
        decorationBox = { innerTextField ->
            Box(Modifier.cardStyle()) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = TextStyle(fontFamily = FontFamily.Default, fontSize = 17.sp),
                        color = Temper.colors.earth.copy(alpha = 0.55f),
                    )
                }
                innerTextField()
            }
        },
    )
}
