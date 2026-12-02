package com.example.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalStrings

object DirectionalTextHelper {

    /**
     * Resolves whether [text] should use RTL writing direction.
     * - Scans for the first strong directional Unicode character (Persian/Arabic/Hebrew -> RTL, Latin/LTR -> LTR).
     * - Ignores leading spaces, punctuation, and digits so `"123 سلام"` stays RTL and `"123 Hello"` stays LTR.
     * - Keeps international phone numbers like `"+98912..."` LTR when no RTL letter exists.
     * - Falls back to [defaultIsRtl] when [text] is empty or has only neutral characters.
     */
    fun isRtlText(text: String, defaultIsRtl: Boolean): Boolean {
        if (text.isEmpty()) return defaultIsRtl

        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            when (Character.getDirectionality(cp).toInt()) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT.toInt(),
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC.toInt(),
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING.toInt(),
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE.toInt() -> return true

                Character.DIRECTIONALITY_LEFT_TO_RIGHT.toInt(),
                Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING.toInt(),
                Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE.toInt() -> return false
            }
            index += Character.charCount(cp)
        }

        val trimmed = text.trimStart()
        if (trimmed.startsWith("+") && trimmed.drop(1).any { it.isDigit() }) {
            return false
        }

        return defaultIsRtl
    }

    fun resolveTextDirection(text: String, defaultLanguage: AppLanguage): TextDirection {
        return if (isRtlText(text, defaultLanguage == AppLanguage.FA)) {
            TextDirection.Rtl
        } else {
            TextDirection.Ltr
        }
    }

    fun resolveTextAlign(text: String, defaultLanguage: AppLanguage): TextAlign {
        return if (isRtlText(text, defaultLanguage == AppLanguage.FA)) {
            TextAlign.Right
        } else {
            TextAlign.Left
        }
    }
}

@Composable
fun rememberDirectionalTextStyle(
    text: String,
    baseStyle: TextStyle = LocalTextStyle.current,
    defaultLanguage: AppLanguage = LocalStrings.current.language
): TextStyle {
    return remember(text, baseStyle, defaultLanguage) {
        val isRtl = DirectionalTextHelper.isRtlText(text, defaultLanguage == AppLanguage.FA)
        baseStyle.merge(
            TextStyle(
                textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr,
                textAlign = if (isRtl) TextAlign.Right else TextAlign.Left
            )
        )
    }
}
