package com.example.myapplication.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

class ThousandsVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        val formatted = buildString {
            val len = raw.length
            for (i in 0 until len) {
                if (i > 0 && (len - i) % 3 == 0) {
                    append('.')
                }
                append(raw[i])
            }
        }
        val totalSeps = (raw.length - 1) / 3
        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val clamped = offset.coerceIn(0, raw.length)
                val digitsRight = raw.length - clamped
                val sepsBefore = (totalSeps - (digitsRight / 3)).coerceAtLeast(0)
                return (clamped + sepsBefore).coerceIn(0, formatted.length)
            }

            override fun transformedToOriginal(offset: Int): Int {
                val clamped = offset.coerceIn(0, formatted.length)
                return formatted.take(clamped).count { it != '.' }.coerceIn(0, raw.length)
            }
        }
        return TransformedText(AnnotatedString(formatted), offsetMapping)
    }
}
