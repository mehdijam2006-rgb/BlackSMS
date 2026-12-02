package com.example

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.example.ui.components.DirectionalTextHelper
import com.example.ui.i18n.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectionalTextUnitTest {

    @Test
    fun `empty or neutral text respects default UI language direction`() {
        assertTrue(DirectionalTextHelper.isRtlText("", defaultIsRtl = true))
        assertFalse(DirectionalTextHelper.isRtlText("", defaultIsRtl = false))

        assertEquals(TextDirection.Rtl, DirectionalTextHelper.resolveTextDirection("", AppLanguage.FA))
        assertEquals(TextAlign.Right, DirectionalTextHelper.resolveTextAlign("", AppLanguage.FA))

        assertEquals(TextDirection.Ltr, DirectionalTextHelper.resolveTextDirection("", AppLanguage.EN))
        assertEquals(TextAlign.Left, DirectionalTextHelper.resolveTextAlign("", AppLanguage.EN))

        // Pure digits/punctuation follow default language
        assertEquals(TextDirection.Rtl, DirectionalTextHelper.resolveTextDirection("12345", AppLanguage.FA))
        assertEquals(TextDirection.Ltr, DirectionalTextHelper.resolveTextDirection("12345", AppLanguage.EN))
    }

    @Test
    fun `persian text always starts RTL regardless of app language`() {
        assertEquals(TextDirection.Rtl, DirectionalTextHelper.resolveTextDirection("سلام خوبی؟", AppLanguage.FA))
        assertEquals(TextAlign.Right, DirectionalTextHelper.resolveTextAlign("سلام خوبی؟", AppLanguage.FA))

        assertEquals(TextDirection.Rtl, DirectionalTextHelper.resolveTextDirection("سلام Hello", AppLanguage.EN))
        assertEquals(TextAlign.Right, DirectionalTextHelper.resolveTextAlign("سلام Hello", AppLanguage.EN))

        // Digits or punctuation before Persian keep RTL
        assertEquals(TextDirection.Rtl, DirectionalTextHelper.resolveTextDirection("123 سلام", AppLanguage.EN))
    }

    @Test
    fun `english text always starts LTR regardless of app language`() {
        assertEquals(TextDirection.Ltr, DirectionalTextHelper.resolveTextDirection("Hello world", AppLanguage.EN))
        assertEquals(TextAlign.Left, DirectionalTextHelper.resolveTextAlign("Hello world", AppLanguage.EN))

        assertEquals(TextDirection.Ltr, DirectionalTextHelper.resolveTextDirection("Hello سلام", AppLanguage.FA))
        assertEquals(TextAlign.Left, DirectionalTextHelper.resolveTextAlign("Hello سلام", AppLanguage.FA))

        // Digits or punctuation before English keep LTR
        assertEquals(TextDirection.Ltr, DirectionalTextHelper.resolveTextDirection("123 Hello", AppLanguage.FA))

        // International phone numbers remain LTR even in Persian UI
        assertEquals(TextDirection.Ltr, DirectionalTextHelper.resolveTextDirection("+989123456789", AppLanguage.FA))
    }
}
